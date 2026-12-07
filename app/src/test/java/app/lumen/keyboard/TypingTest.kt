package app.lumen.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.lumen.keyboard.core.*
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Läuft gegen die echten, vom Bauschritt erzeugten Wortlisten. */
class TypingTest {

    companion object {
        private fun load(name: String) =
            Lexicon.read(SourceInfo(name, name, "Apache-2.0"), File(System.getProperty("lexicon.dir"), "$name.bin").inputStream().buffered())

        val german by lazy { load("de") }
        val suggester by lazy { Suggester(listOf(german)) }
    }

    private fun correct(word: String, start: Boolean = false) = suggester.analyze(WordRequest(word, sentenceStart = start)).correction

    private fun shown(word: String) = suggester.analyze(WordRequest(word)).suggestions.map { it.word }

    @Test
    fun lexiconFindsWordsAndPrefixes() {
        assertTrue(german.size > 200_000)
        listOf("und", "Straße", "über", "Haus", "Tschüss", "WhatsApp").forEach { assertTrue(it, !german.entries(it).isEmpty()) }
        assertTrue(german.entries("qxqxq").isEmpty())
        assertTrue(german.range("Stra").count() > 50)
        val next = suggester.nextLetters("sch")!!
        assertEquals(1f, next.values.sum(), 0.01f)
        assertNull(suggester.nextLetters("qxqx"))
    }

    @Test
    fun correctsTypicalSlips() {
        val cases = mapOf(
            "nciht" to "nicht", "udn" to "und", "fur" to "für", "uber" to "über", "Strase" to "Straße",
            "gestwrn" to "gestern", "vielleichr" to "vielleicht", "komen" to "kommen", "daß" to "dass", "mochte" to null,
            "haus" to "Haus", "schön" to null, "schon" to null,
        )
        val wrong = cases.mapNotNull { (typed, wanted) ->
            val got = correct(typed, start = typed[0].isUpperCase())
            if (got == wanted) null else "$typed: erwartet $wanted, war $got ${shown(typed)}"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun leavesKnownCompoundsNamesAndOddThingsAlone() {
        val keep = listOf(
            // bekannt, auch gebeugt
            "gehst", "Häuser", "gegangen", "Berlin", "okay", "cool", "gucken",
            // Zusammensetzungen, die so nicht in der Liste stehen
            "Haustürschlüssel", "Gartenzwergsammlung", "Küchenfensterbank", "Wochenendausflugsziel",
            // Namen und Unbekanntes mitten im Satz
            "Vanderwei", "Xylia", "Kaczmarek", "Lumen",
            // Mischschreibung, Großbuchstaben, Kurzes, Zeichensalat
            "iPhone", "ABC", "McFly", "xq", "hmpf", "qwrtz", "brrr",
        )
        val changed = keep.mapNotNull { word -> correct(word)?.let { "$word -> $it" } }
        assertTrue(changed.joinToString("\n"), changed.isEmpty())
    }

    @Test
    fun suggestsAndCompletes() {
        assertEquals("Vorsch", shown("Vorsch").first())
        assertTrue(shown("viellei").toString(), "vielleicht" in shown("viellei"))
        assertTrue(shown("Entschu").toString(), shown("Entschu").any { it.startsWith("Entschu") && it.length > 7 })
        assertTrue(shown("fü").toString(), "für" in shown("fü"))
        assertTrue(shown("NICH").toString(), shown("NICH").drop(1).all { it == it.uppercase() })
        assertTrue(correct("fur") == "für")
    }

    // ---------- Eingabelogik ----------

    private val small = Suggester(listOf(Lexicon.of(mapOf("nicht" to 200, "und" to 210, "Haus" to 150, "hallo" to 100, "für" to 190))))
    private val engine = TypingEngine({ it() }, { it() }).apply { suggester = small }
    private val sentences = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

    private fun keyboard(text: String = "", type: Int = InputType.TYPE_CLASS_TEXT, options: Int = 0): Pair<FakeEditor, KeyboardController> {
        val editor = FakeEditor(text)
        return editor to KeyboardController(editor, engine = engine).apply { start(Field.of(type, options), false) }
    }

    private var clock = 0L
    private fun KeyboardController.write(text: String) = text.forEach {
        clock += 1_000
        handle(if (it == ' ') KeyAction.Space else KeyAction.Type(it.toString()), clock)
    }

    private fun KeyboardController.press(action: KeyAction) {
        clock += 1_000
        handle(action, clock)
    }

    @Test
    fun spaceCorrectsAndDeleteRestores() {
        val (editor, keyboard) = keyboard()
        keyboard.write("nciht ")
        assertEquals("nicht ", editor.text)
        keyboard.press(KeyAction.Delete)
        assertEquals("nciht ", editor.text)
        keyboard.press(KeyAction.Delete)
        keyboard.write(" ")
        assertEquals("zurückgenommen bleibt", "nciht ", editor.text)
        keyboard.write("udn.")
        assertEquals("nciht und.", editor.text)
        keyboard.write(" udn")
        keyboard.press(KeyAction.Type("!"))
        keyboard.write("x")
        keyboard.press(KeyAction.Delete)
        assertEquals("nach weiterem Tippen löscht Löschen nur ein Zeichen", "nciht und. und!", editor.text)
    }

    @Test
    fun suggestionBarPicksAndKeeps() {
        val (editor, keyboard) = keyboard()
        keyboard.write("nich")
        val words = keyboard.state.value.suggestions
        assertTrue(words.first().literal)
        keyboard.press(KeyAction.Pick(words.indexOfFirst { it.word == "nicht" }))
        assertEquals("nicht ", editor.text)
        keyboard.write(" ")
        assertEquals("kein zweites Leerzeichen", "nicht ", editor.text)
        keyboard.write("udn")
        keyboard.press(KeyAction.Pick(0))
        assertEquals("nicht udn ", editor.text)
        keyboard.press(KeyAction.Type(","))
        assertEquals("nicht udn,", editor.text)
        assertTrue(keyboard.state.value.suggestions.isEmpty())
    }

    @Test
    fun noHelpWhereItDoesNotBelong() {
        listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_NULL,
        ).forEach { type ->
            val (editor, keyboard) = keyboard(type = type)
            editor.reads = 0
            keyboard.write("udn")
            assertTrue(keyboard.state.value.suggestions.isEmpty())
            assertNull(keyboard.nextLetters)
            if (type and InputType.TYPE_TEXT_VARIATION_PASSWORD != 0 && type and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_PASSWORD) {
                assertEquals("Passwort wird nicht gelesen", 0, editor.reads)
            }
            keyboard.write(" ")
            assertEquals("udn ", editor.text)
        }
        // Inkognito lernt ohnehin nichts: Hilfe bleibt.
        val (private, keyboard) = keyboard(options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        keyboard.write("udn ")
        assertEquals("und ", private.text)
    }

    @Test
    fun switchesWorkSeparately() {
        val (editor, keyboard) = keyboard()
        keyboard.configureTyping(TypingOptions(suggestions = true, autocorrect = false, adaptTouch = false))
        keyboard.write("udn")
        assertTrue(keyboard.state.value.suggestions.isNotEmpty())
        assertTrue(keyboard.state.value.suggestions.none { it.automatic })
        assertNull(keyboard.nextLetters)
        keyboard.write(" ")
        assertEquals("udn ", editor.text)
        keyboard.configureTyping(TypingOptions(suggestions = false, autocorrect = true, adaptTouch = true))
        keyboard.write("u")
        assertTrue(keyboard.state.value.suggestions.isEmpty())
        assertNotNull(keyboard.nextLetters)
        keyboard.write("dn ")
        assertEquals("udn und ", editor.text)
    }

    @Test
    fun cursorSelectionAndPartsOfAddressesAreSafe() {
        // Cursor mitten im Wort, Auswahl, Teil einer Adresse: nichts ersetzen.
        val (middle, first) = keyboard("udnxyz")
        middle.cursor = 3
        first.write(" ")
        assertEquals("udn xyz", middle.text)
        val (selected, second) = keyboard("udn Rest")
        selected.cursor = 4
        selected.selection = 4
        second.selectionChanged(4, 8)
        assertTrue(second.state.value.suggestions.isEmpty())
        val (address, third) = keyboard("www.")
        third.write("udn ")
        assertEquals("www.udn ", address.text)
    }

    @Test
    fun lateAnswersDoNotDamageMovedText() {
        val waiting = ArrayList<() -> Unit>()
        val slow = TypingEngine({ waiting += it }, { it() }).apply { suggester = small }
        fun fresh(): Pair<FakeEditor, KeyboardController> {
            waiting.clear()
            val editor = FakeEditor()
            return editor to KeyboardController(editor, engine = slow).apply { start(Field.of(InputType.TYPE_CLASS_TEXT, 0), false) }
        }
        fun answer() = waiting.toList().also { waiting.clear() }.forEach { it() }

        val (typedOn, first) = fresh()
        first.write("udn d")
        answer()
        assertEquals("ein Zeichen weiter: noch ersetzt", "und d", typedOn.text)
        val (moved, second) = fresh()
        second.write("udn ")
        moved.cursor = 1
        answer()
        assertEquals("udn ", moved.text)
        val (other, third) = fresh()
        third.write("udn ")
        third.start(Field.of(InputType.TYPE_CLASS_TEXT, 0), false)
        answer()
        assertEquals("anderes Feld", "udn ", other.text)
    }

    @Test
    fun sentenceStartDecidesAboutCapitals() {
        val (editor, keyboard) = keyboard(type = sentences)
        keyboard.press(KeyAction.Type("U"))
        keyboard.write("dn ")
        assertEquals("Und ", editor.text)
        keyboard.press(KeyAction.Type("U"))
        keyboard.write("dn ")
        assertEquals("mitten im Satz groß: Absicht", "Und Udn ", editor.text)
    }

    // ---------- Review-Fälle ----------

    @Test
    fun colloquialShortAndCapitalWordsStay() {
        val loose = listOf("gibts", "gehts", "nö", "vllt", "btw", "biste", "lol", "haste", "wars", "grad", "iwie", "nix")
        val names = listOf("Finja", "Thore", "Kiran", "Lio", "Nele", "Juna", "Marlo", "Enno")
        val changed = loose.mapNotNull { w -> correct(w)?.let { "$w -> $it" } } +
            names.mapNotNull { w -> correct(w, start = true)?.let { "$w -> $it" } }
        assertTrue(changed.joinToString("\n"), changed.isEmpty())
        assertEquals("Und", correct("Udn", start = true))
        assertEquals("Nicht", correct("Nciht", start = true))
    }

    @Test
    fun hiddenWordsAreKnownButNeverOffered() {
        val hidden = german.entries("porno")
        assertTrue(!hidden.isEmpty())
        assertTrue(hidden.all { german.frequency(it) == 0 })
        assertNull(correct("porno"))
        assertTrue(shown("pirno").drop(1).none { it.equals("porno", true) })
        assertEquals("kommen", correct("komen"))
        val zero = Suggester(listOf(Lexicon.of(mapOf("abcde" to 0, "hallo" to 100))))
        assertNull(zero.analyze(WordRequest("abcfe")).correction)
        assertEquals(1, zero.analyze(WordRequest("abcd")).suggestions.size)
        assertNull(zero.analyze(WordRequest("abcde")).correction)
    }

    /** Meldet wie Android die Lage nach jeder Änderung. */
    private fun FakeEditor.report(keyboard: KeyboardController) = keyboard.selectionChanged(cursor, cursor + selection)

    private fun tracked(text: String = ""): Pair<FakeEditor, KeyboardController> {
        val editor = FakeEditor(text)
        return editor to KeyboardController(editor, engine = engine)
            .apply { start(Field.of(InputType.TYPE_CLASS_TEXT, 0), false, editor.cursor) }
    }

    @Test
    fun foreignCursorMovesDropUndoAndAutoSpace() {
        // Eigene, verspätete Meldungen lassen das Zurücknehmen bestehen.
        val (own, first) = tracked()
        first.write("udn ")
        listOf(1, 2, 3, 4).forEach { first.selectionChanged(it, it) }
        own.report(first)
        first.press(KeyAction.Delete)
        assertEquals("udn ", own.text)
        // Anderswo steht derselbe Text: Löschen nimmt dort nichts zurück.
        val (twice, second) = tracked("und ")
        second.write("udn ")
        assertEquals("und und ", twice.text)
        twice.cursor = 4
        twice.report(second)
        second.press(KeyAction.Delete)
        assertEquals("undund ", twice.text)
        // Nach übernommenem Vorschlag und Cursorsprung: Leerzeichen und Satzzeichen wie gewohnt.
        val (jump, third) = tracked("ab cd ")
        third.write("nich")
        third.press(KeyAction.Pick(third.state.value.suggestions.indexOfFirst { it.word == "nicht" }))
        jump.cursor = 2
        jump.report(third)
        third.write(" ")
        assertEquals("ab  cd nicht ", jump.text)
        third.press(KeyAction.Type(","))
        assertEquals("ab , cd nicht ", jump.text)
    }

    @Test
    fun staleSuggestionsAreNotApplied() {
        val waiting = ArrayList<() -> Unit>()
        val slow = TypingEngine({ waiting += it }, { it() }).apply { suggester = small }
        val editor = FakeEditor()
        val keyboard = KeyboardController(editor, engine = slow).apply { start(Field.of(InputType.TYPE_CLASS_TEXT, 0), false) }
        keyboard.write("nich")
        waiting.toList().also { waiting.clear() }.forEach { it() }
        val index = keyboard.state.value.suggestions.indexOfFirst { it.word == "nicht" }
        keyboard.write("x")
        keyboard.press(KeyAction.Pick(index))
        assertEquals("nichx", editor.text)
    }

    @Test
    fun noAutocorrectForNamesAddressesAndFilters() {
        listOf(
            InputType.TYPE_TEXT_VARIATION_PERSON_NAME, InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_FILTER,
        ).forEach { variation ->
            val (editor, keyboard) = keyboard(type = InputType.TYPE_CLASS_TEXT or variation)
            keyboard.write("udn")
            assertTrue(keyboard.state.value.suggestions.none { it.automatic })
            keyboard.write(" ")
            assertEquals("udn ", editor.text)
        }
    }

    @Test
    fun belowTheKeysOnlyNearAndNeverEnter() {
        val end = rects.maxOf { it.bottom }
        val enter = rects.first { it.key.action == KeyAction.Enter }
        fun at(x: Float, y: Float) = pickKey(rects, x, y, TOUCH_OFFSET, null, 50f)?.rect?.key?.action
        assertEquals(KeyAction.Space, at(550f, end + 40f))
        assertNull(at(550f, end + 60f))
        assertNull(at(enter.centerX, end + 10f))
        assertEquals(KeyAction.Enter, at(enter.centerX, end - 10f))
        assertTrue(!Field.of(InputType.TYPE_CLASS_NUMBER, 0).offsetsTouch)
        assertTrue(!Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0).offsetsTouch)
    }

    // ---------- Trefferflächen ----------

    private val rects = placeKeys(keyboardRows(Page.LETTERS, Field(), false, false), 1100f, 100f)
    private fun rect(c: String) = rects.first { it.key.label == c }
    private fun label(x: Float, y: Float, next: Map<Char, Float>? = null, offset: Float = TOUCH_OFFSET) =
        pickKey(rects, x, y, offset, next)!!.rect.key.label

    @Test
    fun likelyLetterWinsNearTheEdgeOnly() {
        val e = rect("e")
        val r = rect("r")
        val y = (e.top + e.bottom) / 2 + 7f
        val onlyR = mapOf('r' to 0.9f, 'e' to 0.001f)
        assertEquals("e", label(e.right - 5f, y))
        assertEquals("r", label(e.right - 5f, y, onlyR))
        assertEquals("im Anker bleibt es", "e", label(e.centerX + 20f, y, onlyR))
        assertEquals("r", label(r.left + 2f, y))
        assertEquals("nie weiter als ein Stück über die Grenze", "e", label(e.right - 40f, y, onlyR))
    }

    @Test
    fun everyKeyStaysReachableAgainstAnyModel() {
        val letters = rects.mapNotNull { it.key.label.singleOrNull()?.takeIf(Char::isLetter) }
        rects.forEach { target ->
            // Alle anderen Buchstaben maximal wahrscheinlich.
            val against = letters.filter { it.toString() != target.key.label }.associateWith { 1f }
            val w = target.right - target.left
            for (dx in listOf(-0.24f, 0f, 0.24f)) for (dy in listOf(-0.24f, 0f, 0.24f)) {
                val hit = pickKey(rects, target.centerX + dx * w, (target.top + target.bottom) / 2 + (dy + TOUCH_OFFSET) * 100f, TOUCH_OFFSET, against)!!
                assertEquals(target.key, hit.rect.key)
            }
        }
    }

    @Test
    fun edgesOffsetSlideAndSpaceSwipe() {
        assertEquals("knapp über der ersten Zeile", "q", label(5f, -8f))
        assertEquals("links daneben", "q", label(-3f, 50f))
        assertTrue(pickKey(rects, 550f, 460f, TOUCH_OFFSET, null)!!.rect.key.action == KeyAction.Space)
        assertEquals("knapp unter der Grenze zählt zur oberen Zeile", "e", label(rect("e").centerX, 104f))
        val e = rect("e")
        assertNull(slideTarget(rects, e, e.centerX, 50f, e.right + 5f, 50f))
        assertEquals("r", slideTarget(rects, e, e.centerX, 50f, e.right + 50f, 50f)?.key?.label)
        val tracker = TouchTracker(9f, 28f)
        val space = Key(KeyAction.Space)
        tracker.down(1, space, 100f)
        assertTrue(tracker.move(1, 150f, held = 60).isEmpty())
        assertEquals(listOf(KeyAction.Space), tracker.up(1))
        tracker.down(2, space, 100f)
        assertTrue(tracker.move(2, 120f, held = 300).isEmpty())
        assertEquals(listOf(KeyAction.MoveCursor(1)), tracker.move(2, 130f, held = 320))
    }

    @Test
    fun tapsTravelWithTheLetter() {
        val tracker = TouchTracker(9f)
        tracker.down(1, Key(KeyAction.Type("a"), "a"), 0f, Tap(0.4f, 0f))
        assertEquals(listOf(KeyAction.Type("a", Tap(0.4f, 0f))), tracker.up(1))
    }
}
