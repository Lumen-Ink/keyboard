package app.lumen.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.lumen.keyboard.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FakeEditor(var text: String = "", var cursor: Int = text.length) : Editor {
    var selection = 0
    val keys = mutableListOf<Int>()
    var action: Int? = null
    override fun textBefore(max: Int) = text.substring(0, cursor).takeLast(max).also { reads++ }
    override fun textAfter(max: Int) = text.substring(cursor + selection).take(max)
    override fun selectedText() = text.substring(cursor, cursor + selection)
    override fun commit(text: String) {
        this.text = this.text.substring(0, cursor) + text + this.text.substring(cursor + selection)
        cursor += text.length
        selection = 0
    }
    override fun deleteBefore(length: Int) {
        text = text.removeRange(cursor - length, cursor)
        cursor -= length
    }
    val metas = mutableListOf<Int>()
    val commands = mutableListOf<FieldCommand>()
    var time = 1_000_000L
    var voice = 0
    var settings = 0
    var savedSide: OneHanded? = null
    override fun fieldCommand(command: FieldCommand) {
        commands += command
    }
    override fun openSettings() {
        settings++
    }
    override fun switchToVoice() {
        voice++
    }
    override fun saveOneHanded(side: OneHanded) {
        savedSide = side
    }
    override fun saveClipboardEnabled(on: Boolean) = Unit
    override fun now() = time
    var locked = false
    var reads = 0
    override fun deviceLocked() = locked
    override fun sendKey(keyCode: Int, meta: Int) {
        metas += meta
        keys += keyCode
        if (keyCode == Codes.DPAD_LEFT) cursor--
        if (keyCode == Codes.DPAD_RIGHT) cursor++
    }
    override fun performAction(action: Int) {
        this.action = action
    }
    override fun nextKeyboard() = Unit
    override fun showKeyboardPicker() = Unit
}

private const val SENTENCES = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

class CoreTest {

    private fun field(type: Int = SENTENCES, options: Int = 0) = Field.of(type, options)

    private fun start(text: String = "", field: Field = field()): Pair<FakeEditor, KeyboardController> {
        val editor = FakeEditor(text)
        return editor to KeyboardController(editor).apply { start(field, false) }
    }

    private fun KeyboardController.tap(vararg actions: KeyAction) = actions.forEach { handle(it, 10_000) }

    private fun labels(state: KeyboardState) = state.rows.flatten().map { it.label }

    @Test
    fun germanLayoutHasUmlautsAndSharpS() {
        val letters = labels(KeyboardState())
        assertTrue(letters.containsAll(listOf("q", "z", "y", "ä", "ö", "ü", "ß")))
        assertFalse("," in letters || "." in letters)
        assertTrue(letters.indexOf("z") < letters.indexOf("y"))
        assertTrue(labels(KeyboardState(shift = ShiftState.ONCE)).containsAll(listOf("Ä", "ẞ")))
        Page.entries.forEach { page ->
            keyboardRows(page, Field(), false, true).forEach { row -> assertTrue("$page zu breit", row.sumOf { it.weight.toDouble() } <= 11.01) }
        }
    }

    @Test
    fun globeSwitchesOrOpensThePicker() {
        val plain = keyboardRows(Page.LETTERS, Field(), false, false).flatten().map { it.action }
        assertTrue(KeyAction.KeyboardPicker in plain && KeyAction.NextKeyboard !in plain)
        assertTrue(keyboardRows(Page.LETTERS, Field(), false, true).flatten().any { it.action == KeyAction.NextKeyboard })
    }

    @Test
    fun autoCapitalisationFollowsTheField() {
        val f = field()
        listOf("", "Hallo. ", "Wirklich?  ", "Zeile\n", "(gut.) ").forEach { assertTrue(it, autoCapitalize(f, it)) }
        listOf("Hallo ", "Hallo.", "3.5").forEach { assertFalse(it, autoCapitalize(f, it)) }
        assertFalse(autoCapitalize(field(InputType.TYPE_CLASS_TEXT), ""))
        assertTrue(autoCapitalize(field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS), "Anna "))
        assertFalse(autoCapitalize(field(SENTENCES or InputType.TYPE_TEXT_VARIATION_PASSWORD), ""))
    }

    @Test
    fun shiftOnceThenLockAndRelease() {
        val (editor, keyboard) = start()
        assertEquals(ShiftState.ONCE, keyboard.state.value.shift)
        keyboard.tap(KeyAction.Type("H"))
        assertEquals(ShiftState.OFF, keyboard.state.value.shift)
        keyboard.handle(KeyAction.Shift, 20_000)
        keyboard.handle(KeyAction.Shift, 20_200)
        assertEquals(ShiftState.LOCKED, keyboard.state.value.shift)
        keyboard.tap(KeyAction.Type("A"), KeyAction.Space)
        assertEquals(ShiftState.LOCKED, keyboard.state.value.shift)
        keyboard.handle(KeyAction.Shift, 30_000)
        assertEquals(ShiftState.OFF, keyboard.state.value.shift)
        assertEquals("HA ", editor.text)
    }

    @Test
    fun manualShiftSurvivesSelectionUpdates() {
        val (_, keyboard) = start("abc")
        keyboard.tap(KeyAction.Shift)
        keyboard.selectionChanged()
        assertEquals(ShiftState.ONCE, keyboard.state.value.shift)
    }

    @Test
    fun deleteRemovesOneVisibleCharacter() {
        mapOf(
            "ab" to "a", "a😀" to "a", "a👍🏽" to "a", "a👨‍👩‍👧" to "a", "a❤️" to "a",
            "🇩🇪🇫🇷" to "🇩🇪", "xe\u0301" to "x", "1\uFE0F\u20E3" to "",
        ).forEach { (before, after) ->
            val (editor, keyboard) = start(before)
            keyboard.tap(KeyAction.Delete)
            assertEquals(before, after, editor.text)
        }
    }

    @Test
    fun deleteRemovesSelectionAndFallsBackToKeyEvent() {
        val (editor, keyboard) = start("Hallo Welt")
        editor.cursor = 5
        editor.selection = 5
        keyboard.tap(KeyAction.Delete)
        assertEquals("Hallo", editor.text)
        val (empty, other) = start("")
        other.tap(KeyAction.Delete)
        assertEquals(listOf(Codes.DEL), empty.keys)
    }

    @Test
    fun enterFollowsImeOptions() {
        val search = field(options = EditorInfo.IME_ACTION_SEARCH)
        assertEquals(EnterKind.SEARCH, search.enter)
        val (editor, keyboard) = start("x", search)
        keyboard.tap(KeyAction.Enter)
        assertEquals(EditorInfo.IME_ACTION_SEARCH, editor.action)
        val multi = field(options = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION)
        val (lines, second) = start("x", multi)
        second.tap(KeyAction.Enter)
        assertEquals("x\n", lines.text)
        assertNull(lines.action)
        assertEquals(EnterKind.CUSTOM, Field.of(SENTENCES, 0, "Los", 7).enter)
        val (raw, third) = start("", Field.of(InputType.TYPE_NULL, 0))
        third.tap(KeyAction.Enter)
        assertEquals(listOf(Codes.ENTER), raw.keys)
    }

    @Test
    fun fieldKindsPickFittingLayouts() {
        assertEquals(Page.NUMBER, field(InputType.TYPE_CLASS_NUMBER).startPage)
        assertEquals(Page.PHONE, field(InputType.TYPE_CLASS_PHONE).startPage)
        val mail = field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        assertTrue("@" in labels(KeyboardState(mail)))
        val url = field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        assertTrue("/" in labels(KeyboardState(url)))
        assertTrue(field(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD).password)
        assertFalse(KeyboardState(field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)).showPreview)
    }

    @Test
    fun cursorStopsAtTheEdges() {
        val (editor, keyboard) = start("ab")
        keyboard.tap(KeyAction.MoveCursor(-5))
        assertEquals(0, editor.cursor)
        assertEquals(2, editor.keys.size)
        keyboard.tap(KeyAction.MoveCursor(9))
        assertEquals(2, editor.cursor)
    }

    private val a = Key(KeyAction.Type("a"), "a", listOf("à", "á"))
    private val b = Key(KeyAction.Type("b"), "b")
    private val space = Key(KeyAction.Space)

    @Test
    fun rolloverKeepsOrderWithTwoFingers() {
        val tracker = TouchTracker(10f)
        assertEquals(emptyList<KeyAction>(), tracker.down(1, a, 0f))
        assertEquals(listOf(a.action), tracker.down(2, b, 0f))
        assertEquals(listOf(b.action), tracker.up(2))
        assertEquals(emptyList<KeyAction>(), tracker.up(1))
    }

    @Test
    fun longPressDeleteAndSpaceSwipe() {
        val tracker = TouchTracker(10f)
        tracker.down(1, a, 0f)
        tracker.longPress(1)
        tracker.choose(1, 1)
        assertEquals(listOf(KeyAction.Type("á")), tracker.up(1))
        val delete = Key(KeyAction.Delete)
        assertEquals(listOf(KeyAction.Delete), tracker.down(2, delete, 0f))
        assertEquals(listOf(KeyAction.Delete), tracker.repeat(2))
        assertEquals(emptyList<KeyAction>(), tracker.up(2))
        assertEquals(emptyList<KeyAction>(), tracker.repeat(2))
        tracker.down(3, space, 100f)
        assertEquals(emptyList<KeyAction>(), tracker.move(3, 112f))
        assertEquals(listOf(KeyAction.MoveCursor(1)), tracker.move(3, 125f))
        assertEquals(listOf(KeyAction.MoveCursor(-2)), tracker.move(3, 104f))
        assertEquals("nach dem Wischen kein Leerzeichen", emptyList<KeyAction>(), tracker.up(3))
        tracker.down(4, space, 100f)
        assertEquals(listOf(KeyAction.Space), tracker.up(4))
    }

    @Test
    fun geometryHitsNearestKeyAndPopupStaysOnScreen() {
        val rects = placeKeys(listOf(listOf(a, b), listOf(space)), 200f, 50f)
        assertEquals(b, hitKey(rects, 150f, 10f)?.key)
        assertEquals("unterhalb zählt die letzte Zeile", space, hitKey(rects, 5f, 500f)?.key)
        val right = rects[1]
        val left = popupLeft(right, 40f, 4, 200f)
        assertEquals(40f, left, 0.01f)
        assertEquals(0, popupIndex(150f, 150f, left, 40f, 4))
        assertEquals(0, popupIndex(45f, 150f, left, 40f, 4))
        assertEquals(3, popupIndex(199f, 150f, left, 40f, 4))
    }

    private class FakeTimer : KeyTimer {
        val pending = mutableListOf<Pair<Long, () -> Unit>>()
        override fun after(delayMs: Long, task: () -> Unit): () -> Unit {
            val entry = delayMs to task
            pending += entry
            return { pending.remove(entry) }
        }
        fun fire() = pending.removeAt(0).second()
    }

    private fun session(keyboard: KeyboardController, timer: FakeTimer) =
        TouchSession(TouchTracker(10f), timer, { keyboard.handle(it, 10_000) }, {})

    private fun find(keyboard: KeyboardController, label: String? = null, action: KeyAction? = null) = {
        placeKeys(keyboard.state.value.rows, 1100f, 50f).first { if (label != null) it.key.label.lowercase() == label else it.key.action == action }
    }

    @Test
    fun cancelledOrReleasedDeleteStopsRepeating() {
        val (editor, keyboard) = start("abcdefgh")
        val timer = FakeTimer()
        val touches = session(keyboard, timer)
        touches.down(1, 0f, find(keyboard, action = KeyAction.Delete))
        timer.fire()
        timer.fire()
        assertEquals("abcde", editor.text)
        touches.cancel(1)
        assertTrue(timer.pending.isEmpty())
        touches.down(2, 0f, find(keyboard, action = KeyAction.Delete))
        touches.releaseAll()
        assertTrue(timer.pending.isEmpty())
        assertEquals("abcd", editor.text)
        touches.down(3, 0f, find(keyboard, "a"))
        touches.cancel(3)
        touches.up(3)
        assertEquals("abgebrochen schreibt nichts", "abcd", editor.text)
    }

    @Test
    fun releaseSignalReachesListenersUntilRemoved() {
        val signal = ReleaseSignal()
        var calls = 0
        val stop = signal.listen { calls++ }
        signal.fire()
        stop()
        signal.fire()
        assertEquals(1, calls)
    }

    @Test
    fun secondFingerUsesTheCaseAfterTheFirstLetter() {
        val (editor, keyboard) = start("")
        val touches = session(keyboard, FakeTimer())
        touches.down(1, 0f, find(keyboard, "h"))
        touches.down(2, 0f, find(keyboard, "a"))
        touches.up(1)
        touches.down(3, 0f, find(keyboard, "l"))
        touches.up(2)
        touches.up(3)
        assertEquals("Hal", editor.text)
    }

    @Test
    fun dateAndTimeFieldsHaveSeparators() {
        listOf(InputType.TYPE_DATETIME_VARIATION_NORMAL, InputType.TYPE_DATETIME_VARIATION_DATE, InputType.TYPE_DATETIME_VARIATION_TIME).forEach {
            val keys = labels(KeyboardState(field(InputType.TYPE_CLASS_DATETIME or it), Page.NUMBER))
            assertTrue(keys.containsAll(listOf(":", "/", ".", "-")))
        }
    }

    @Test
    fun numberPadsKeepSpaceNextToTheSwitchKey() {
        val fields = listOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME).map { field(it) }
        fields.forEach { f ->
            listOf(true, false).forEach { offer ->
                val rows = keyboardRows(f.startPage, f, false, offer)
                assertTrue(rows.flatten().any { it.action == KeyAction.Space })
                assertEquals(offer, rows.flatten().any { it.action == KeyAction.NextKeyboard })
                rows.forEach { row -> assertEquals(4.0, row.sumOf { it.weight.toDouble() }, 0.001) }
            }
        }
    }

    @Test
    fun switchedOffShiftStaysOffUntilTheTextChanges() {
        val (editor, keyboard) = start("Ende. ")
        assertEquals(ShiftState.ONCE, keyboard.state.value.shift)
        keyboard.tap(KeyAction.Shift)
        keyboard.selectionChanged()
        keyboard.selectionChanged()
        assertEquals(ShiftState.OFF, keyboard.state.value.shift)
        editor.cursor = 0
        keyboard.selectionChanged()
        assertEquals("andere Stelle: wieder automatisch", ShiftState.ONCE, keyboard.state.value.shift)
    }
}
