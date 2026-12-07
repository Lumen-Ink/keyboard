package app.lumen.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.lumen.keyboard.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FunctionsTest {

    private class Memory : ClipStorage {
        var stored = emptyList<ClipItem>()
        override fun load() = stored
        override fun save(items: List<ClipItem>) {
            stored = items
        }
    }

    private val storage = Memory()
    private val history = ClipboardHistory(storage, maxItems = 3, maxLength = 10, lifetimeMs = 1_000)
    private val text = Field.of(InputType.TYPE_CLASS_TEXT, 0)

    private fun keyboard(editor: FakeEditor, field: Field = text) =
        KeyboardController(editor, history).apply {
            configure(OneHanded.OFF, clipboardEnabled = true, voiceAvailable = false)
            start(field, false)
        }

    @Test
    fun clipboardHistoryIsOffUntilSwitchedOn() {
        assertFalse(CLIPBOARD_DEFAULT)
        val k = KeyboardController(FakeEditor(), history).apply { start(text, false) }
        assertFalse(k.state.value.clipboardEnabled)
        assertFalse(k.recordsClipboard(false))
        k.clipboardChanged("geheim", false)
        assertTrue(storage.stored.isEmpty())
        // Reste aus einem früheren Stand verschwinden, solange der Verlauf aus ist.
        storage.stored = listOf(ClipItem(1, "alt", 0))
        k.configure(OneHanded.OFF, clipboardEnabled = false, voiceAvailable = false)
        assertTrue(storage.stored.isEmpty())
        k.handle(KeyAction.ClipboardEnabled(true), 0)
        k.clipboardChanged("neu", false)
        assertEquals(listOf("neu"), storage.stored.map { it.text })
    }

    private fun variation(v: Int) = Field.of(InputType.TYPE_CLASS_TEXT or v, 0)

    private fun letter(c: String) = keyboardRows(Page.LETTERS, Field(), false, false).flatten().first { it.label == c }

    @Test
    fun hintsShowTheFirstLongPressChoice() {
        "qwertzuiop".forEachIndexed { i, c -> assertEquals(((i + 1) % 10).toString(), letter(c.toString()).hint) }
        mapOf("s" to "ß", "n" to ",", "m" to ".", "v" to "!", "b" to "?").forEach { (key, hint) ->
            assertEquals(hint, letter(key).hint)
            assertEquals(hint, letter(key).alternatives.first())
        }
    }

    @Test
    fun thirdRowKeepsSharpSAndAddressFieldsKeepTheirKeys() {
        val rows = keyboardRows(Page.LETTERS, Field(), false, false)
        assertEquals(listOf("y", "x", "c", "v", "b", "n", "m", "ß"), rows[2].map { it.label }.filter { it.isNotEmpty() })
        assertEquals(listOf("?123", "", "☺", "", ""), rows[3].map { it.label })
        val mail = keyboardRows(Page.LETTERS, variation(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS), false, false)
        assertTrue(mail[3].map { it.label }.containsAll(listOf("@", ".")))
    }

    @Test
    fun doubleSpaceMakesAFullStopOnlyInText() {
        fun twice(start: String, field: Field, gap: Long = 200): String {
            val editor = FakeEditor(start)
            val k = keyboard(editor, field)
            k.handle(KeyAction.Space, 5_000)
            k.handle(KeyAction.Space, 5_000 + gap)
            return editor.text
        }
        assertEquals("Hallo. ", twice("Hallo", text))
        assertEquals("Hallo  ", twice("Hallo", text, gap = 2_000))
        assertEquals("Hi.  ", twice("Hi.", text))
        listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
        ).forEach { assertEquals("ab  ", twice("ab", variation(it))) }
    }

    @Test
    fun clipboardKeepsLittleAndForgets() {
        assertTrue(history.add("eins", 0, secret = false, enabled = true))
        assertFalse(history.add("geheim", 1, secret = true, enabled = true))
        assertFalse(history.add("aus", 1, secret = false, enabled = false))
        assertFalse(history.add("viel zu langer Text", 1, secret = false, enabled = true))
        listOf("zwei", "drei", "vier").forEachIndexed { i, t -> history.add(t, 10L + i, false, true) }
        assertEquals(listOf("vier", "drei", "zwei"), history.items(20).map { it.text })
        history.add("zwei", 30, false, true)
        assertEquals(listOf("zwei", "vier", "drei"), history.items(30).map { it.text })
        assertEquals(listOf("zwei"), history.items(1_020).map { it.text })
        assertTrue(history.items(5_000).isEmpty())
        assertTrue(storage.stored.isEmpty())
    }

    @Test
    fun nothingIsRecordedFromPasswordSensitiveOrIncognito() {
        val k = keyboard(FakeEditor())
        k.clipboardChanged("a", sensitive = true)
        k.start(variation(InputType.TYPE_TEXT_VARIATION_PASSWORD), false)
        k.clipboardChanged("b", sensitive = false)
        k.start(text, false)
        k.handle(KeyAction.Tool(ToolAction.INCOGNITO), 0)
        k.clipboardChanged("c", sensitive = false)
        assertFalse(k.state.value.showPreview)
        k.start(text, false)
        assertTrue("bleibt über Felder", k.state.value.incognito)
        k.handle(KeyAction.Tool(ToolAction.INCOGNITO), 0)
        k.start(Field.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING), false)
        assertTrue(k.state.value.incognitoActive)
        k.clipboardChanged("d", sensitive = false)
        assertTrue(storage.stored.isEmpty())
    }

    @Test
    fun locksFollowTheRunningInputNotTheLastView() {
        val k = keyboard(FakeEditor())
        val private = Field.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        // Neue Eingabe ohne sichtbare Tastatur: Die Sperre gilt sofort ...
        k.inputStarted(private)
        assertFalse(k.recordsClipboard(false))
        k.inputStarted(variation(InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertFalse(k.recordsClipboard(false))
        // ... und bleibt nach einem privaten Feld mit Tastatur nicht hängen.
        k.start(private, false)
        k.inputStarted(text)
        assertTrue(k.recordsClipboard(false))
        k.inputStarted(private)
        k.inputFinished()
        assertTrue(k.recordsClipboard(false))
    }

    @Test
    fun lockedDeviceNeitherShowsPastesNorRecords() {
        val editor = FakeEditor()
        val k = keyboard(editor)
        k.clipboardChanged("Hallo", false)
        k.handle(KeyAction.Tool(ToolAction.CLIPBOARD), 0)
        val id = k.state.value.clips.single().id
        editor.locked = true
        k.handle(KeyAction.PasteClip(id), 0)
        assertEquals("", editor.text)
        assertTrue(k.state.value.clips.isEmpty() && k.state.value.clipsLocked)
        k.clipboardChanged("neu", false)
        assertEquals(listOf("Hallo"), storage.stored.map { it.text })
        editor.locked = false
        k.handle(KeyAction.Tool(ToolAction.CLIPBOARD), 0)
        k.handle(KeyAction.Tool(ToolAction.CLIPBOARD), 0)
        assertEquals("Hallo", k.state.value.clips.single().text)
        assertFalse(k.state.value.clipsLocked)
    }

    @Test
    fun upAndDownOnlyInMultiLineFields() {
        fun keys(field: Field): List<Int> {
            val editor = FakeEditor("ab").apply { cursor = 1 }
            val k = keyboard(editor, field)
            k.handle(KeyAction.Edit(EditAction.UP), 0)
            k.handle(KeyAction.Edit(EditAction.DOWN), 0)
            return editor.keys
        }
        assertTrue(keys(text).isEmpty())
        assertEquals(listOf(Codes.DPAD_UP, Codes.DPAD_DOWN), keys(variation(InputType.TYPE_TEXT_FLAG_MULTI_LINE)))
        assertEquals(2, keys(Field.of(InputType.TYPE_NULL, 0)).size)
    }

    @Test
    fun passwordTextIsNotReadForShift() {
        val editor = FakeEditor("geheim")
        val k = keyboard(editor, variation(InputType.TYPE_TEXT_VARIATION_PASSWORD))
        k.handle(KeyAction.Shift, 10_000)
        k.handle(KeyAction.Shift, 20_000)
        k.selectionChanged()
        k.handle(KeyAction.Type("x"), 30_000)
        assertEquals(0, editor.reads)
    }

    @Test
    fun clipboardPanelPastesAndSwitchingOffClears() {
        val editor = FakeEditor()
        val k = keyboard(editor)
        k.clipboardChanged("Hallo", false)
        k.handle(KeyAction.Tool(ToolAction.CLIPBOARD), 0)
        k.handle(KeyAction.PasteClip(k.state.value.clips.single().id), 0)
        assertEquals("Hallo", editor.text)
        assertEquals(Panel.NONE, k.state.value.panel)
        k.handle(KeyAction.ClipboardEnabled(false), 0)
        assertTrue(storage.stored.isEmpty())
    }

    @Test
    fun cursorToolsMoveSelectAndRespectEdges() {
        val editor = FakeEditor("ab cd")
        val k = keyboard(editor)
        k.handle(KeyAction.Edit(EditAction.RIGHT), 0)
        assertTrue("am Ende nichts senden", editor.keys.isEmpty())
        k.handle(KeyAction.Edit(EditAction.SELECT), 0)
        k.handle(KeyAction.Edit(EditAction.WORD_LEFT), 0)
        assertEquals(Codes.CTRL or Codes.SHIFT, editor.metas.last())
        k.handle(KeyAction.Edit(EditAction.COPY), 0)
        assertEquals(listOf(FieldCommand.COPY), editor.commands)
        assertFalse(k.state.value.selecting)
    }

    @Test
    fun toolsOneHandedVoiceSettingsEmoji() {
        val editor = FakeEditor()
        val k = keyboard(editor)
        k.handle(KeyAction.Tool(ToolAction.ONE_HANDED), 0)
        assertEquals(OneHanded.RIGHT, editor.savedSide)
        k.handle(KeyAction.Tool(ToolAction.VOICE), 0)
        assertEquals("ohne Spracheingabe passiert nichts", 0, editor.voice)
        k.configure(OneHanded.LEFT, true, voiceAvailable = true)
        k.handle(KeyAction.Tool(ToolAction.VOICE), 0)
        k.handle(KeyAction.Tool(ToolAction.SETTINGS), 0)
        assertEquals(1, editor.voice)
        assertEquals(1, editor.settings)
        k.handle(KeyAction.Tool(ToolAction.EMOJI), 0)
        assertEquals(Page.EMOJI, k.state.value.page)
    }
}
