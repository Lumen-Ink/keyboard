package app.lumen.keyboard.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Was die Eingabelogik vom Feld braucht. Die Android-Umsetzung steht im Dienst; Tests bauen eine eigene. */
interface Editor {
    fun textBefore(max: Int): CharSequence?
    fun textAfter(max: Int): CharSequence?
    fun selectedText(): CharSequence?
    fun commit(text: String)
    fun deleteBefore(length: Int)
    /** Die letzten [length] Zeichen vor dem Cursor in einem Zug durch [text] ersetzen. */
    fun replaceBefore(length: Int, text: String) {
        deleteBefore(length)
        commit(text)
    }
    fun sendKey(keyCode: Int, meta: Int = 0)
    fun fieldCommand(command: FieldCommand)
    fun openSettings()
    fun switchToVoice()
    fun saveOneHanded(side: OneHanded)
    fun saveClipboardEnabled(on: Boolean)
    fun now(): Long
    /** Sperrbildschirm aktiv: Dann bleibt der Verlauf der Zwischenablage zu. */
    fun deviceLocked(): Boolean
    fun performAction(action: Int)
    fun nextKeyboard()
    fun showKeyboardPicker()
}

enum class ShiftState { OFF, ONCE, LOCKED }

data class KeyboardState(
    val field: Field = Field(),
    val page: Page = Page.LETTERS,
    val shift: ShiftState = ShiftState.OFF,
    val offerSwitch: Boolean = false,
    val panel: Panel = Panel.NONE,
    val oneHanded: OneHanded = OneHanded.OFF,
    /** Vom Nutzer eingeschaltet; wirksam ist [incognitoActive]. */
    val incognito: Boolean = false,
    /** Markieren-Modus der Cursor-Werkzeuge. */
    val selecting: Boolean = false,
    val voiceAvailable: Boolean = false,
    val clipboardEnabled: Boolean = CLIPBOARD_DEFAULT,
    /** Nur gefüllt, solange die Zwischenablage offen ist. */
    val clips: List<ClipItem> = emptyList(),
    /** Zwischenablage offen, aber das Gerät ist gesperrt. */
    val clipsLocked: Boolean = false,
    val typing: TypingOptions = TypingOptions(),
    /** Vorschläge zum Wort am Cursor; leer = Werkzeuge zeigen. */
    val suggestions: List<Suggestion> = emptyList(),
) {
    val incognitoActive: Boolean get() = incognito || this.field.noLearning

    val rows: List<List<Key>> get() = keyboardRows(page, this.field, shift != ShiftState.OFF, offerSwitch)

    /** In Passwortfeldern keine vergrößerte Tastenvorschau. */
    val showPreview: Boolean get() = !this.field.password && !incognitoActive
}

/** Android-Tastencodes (android.view.KeyEvent), hier als Zahlen, damit die Logik ohne Android läuft. */
object Codes {
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val ENTER = 66
    const val DEL = 67
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val MOVE_HOME = 122
    const val MOVE_END = 123
    const val SHIFT = 0x1 or 0x40 // META_SHIFT_ON | META_SHIFT_LEFT_ON
    const val CTRL = 0x1000 or 0x2000 // META_CTRL_ON | META_CTRL_LEFT_ON
}

private const val DOUBLE_SPACE_MS = 700L

private const val DOUBLE_TAP_MS = 350L
private const val LOOKBACK = 64
private const val MAX_TYPED = 32
private const val MAX_PENDING = 16
private const val SEPARATORS = ".,!?;:"
/** Vor einem Wort darf nichts oder eines davon stehen; sonst ist es Teil von Adresse, Zahl oder Kürzel. */
private const val OPENERS = "(\"„“‚‘»«([{-–"

/** Eine gerade ausgeführte Korrektur; Löschen direkt danach nimmt sie zurück. */
private data class Undo(val typed: String, val corrected: String, val after: String)

/**
 * Die ganze Eingabelogik. Merkt sich nichts Getipptes: Gelesen wird nur kurz der Text um den Cursor,
 * um Großschreibung, Löschen und Cursorbewegung zu entscheiden.
 */
class KeyboardController(
    private val editor: Editor,
    private val clipboard: ClipboardHistory? = null,
    private val engine: TypingEngine? = null,
) {
    private var lastSpace = Long.MIN_VALUE / 2

    private val _state = MutableStateFlow(KeyboardState())
    val state: StateFlow<KeyboardState> = _state.asStateFlow()

    private var autoShift = false
    private var lastShiftTap = Long.MIN_VALUE / 2
    /** Von Hand ausgeschaltet an dieser Stelle (nur eine Prüfzahl des Textes davor, nicht der Text). */
    private var dismissedAt: Int? = null

    private val current get() = _state.value

    /* Alles Folgende gilt nur für das laufende Feld und bleibt im Speicher. */
    private val typed = StringBuilder()
    private val taps = ArrayList<Tap?>()
    private val rejected = HashSet<String>()
    private var undo: Undo? = null
    /** Nach einem übernommenen Vorschlag steht schon ein Leerzeichen. */
    private var autoSpace = false
    private var generation = 0
    private var fieldNumber = 0
    /** Zu welchem Wort die angezeigten Vorschläge gehören. */
    private var suggestedFor: String? = null
    /** Wo die Auswahl nach den eigenen Eingaben steht; null = unbekannt. */
    private var cursor: Pair<Int, Int>? = null
    /** Eigene Änderungen, deren Meldung noch aussteht. */
    private val expected = ArrayDeque<Pair<Int, Int>>()
    private var moves = 0

    private fun commit(text: String) {
        editor.commit(text)
        moved(cursor?.let { minOf(it.first, it.second) + text.length })
    }

    private fun deleteBefore(length: Int) {
        editor.deleteBefore(length)
        moved(cursor?.let { it.first - length })
    }

    private fun replaceBefore(length: Int, text: String) {
        editor.replaceBefore(length, text)
        moved(cursor?.let { it.first - length + text.length })
    }

    private fun moved(to: Int?) {
        cursor = to?.let { it to it }
        cursor?.let { expected.addLast(it) }
        while (expected.size > MAX_PENDING) expected.removeFirst()
    }

    /** Tasten und Feldbefehle verschieben unvorhersehbar. */
    private fun lost() {
        cursor = null
        expected.clear()
    }

    private fun sendKey(code: Int, meta: Int = 0) {
        editor.sendKey(code, meta)
        lost()
    }

    /** true = diese Meldung stammt nicht von einer eigenen Eingabe. */
    private fun foreign(at: Pair<Int, Int>): Boolean {
        val own = expected.indexOf(at)
        if (own >= 0) {
            repeat(own + 1) { expected.removeFirst() }
            return false
        }
        if (at == cursor) return false
        cursor = at
        expected.clear()
        return true
    }

    /** Für die Trefferflächen: wahrscheinlicher nächster Buchstabe, null = nur Geometrie. */
    var nextLetters: Map<Char, Float>? = null
        private set

    fun configureTyping(options: TypingOptions) {
        _state.value = current.copy(typing = options)
        refreshTyping()
    }

    /** Beide müssen es erlauben: die sichtbare Belegung und die schon laufende neue Eingabe. */
    private val assisted: Boolean get() = current.field.assisted && inputField.assisted
    private val autocorrects: Boolean get() = current.field.autocorrects && inputField.autocorrects

    private fun forgetTyping() {
        typed.clear()
        taps.clear()
        rejected.clear()
        undo = null
        autoSpace = false
        suggestedFor = null
        nextLetters = null
        generation++
        fieldNumber++
        if (current.suggestions.isNotEmpty()) _state.value = current.copy(suggestions = emptyList())
    }

    /** Feld der laufenden Eingabe; kommt schon vor der sichtbaren Tastatur. */
    private var inputField = Field()

    /** Neue Eingabe (auch ohne sichtbare Tastatur): Ab jetzt gelten die Sperren dieses Felds. */
    fun inputStarted(field: Field) {
        inputField = field
        if (!field.assisted) forgetTyping()
    }

    /** Eingabe beendet: keine Sperre und nichts Gemerktes bleibt hängen. */
    fun inputFinished() {
        inputField = Field()
        dismissedAt = null
        forgetTyping()
    }

    fun start(field: Field, offerSwitch: Boolean, selectionStart: Int = -1, selectionEnd: Int = selectionStart) {
        expected.clear()
        cursor = if (selectionStart >= 0 && selectionEnd >= 0) selectionStart to selectionEnd else null
        inputField = field
        autoShift = false
        dismissedAt = null
        lastShiftTap = Long.MIN_VALUE / 2
        lastSpace = Long.MIN_VALUE / 2
        // Inkognito, Einhand und Schalter bleiben über Felder hinweg.
        _state.value = current.copy(
            field = field, page = field.startPage, shift = ShiftState.OFF, offerSwitch = offerSwitch,
            panel = Panel.NONE, selecting = false, clips = emptyList(), clipsLocked = false,
        )
        forgetTyping()
        updateAutoShift()
        refreshTyping()
    }

    /** Einstellungen und Möglichkeiten des Geräts. */
    fun configure(oneHanded: OneHanded, clipboardEnabled: Boolean, voiceAvailable: Boolean) {
        _state.value = current.copy(oneHanded = oneHanded, clipboardEnabled = clipboardEnabled, voiceAvailable = voiceAvailable)
        // Ist der Verlauf aus, bleibt auch nichts aus früheren Ständen liegen.
        if (!clipboardEnabled) clipboard?.clear()
    }

    /** Darf neuer Inhalt aufgenommen werden? Vorher wird er gar nicht erst gelesen. */
    fun recordsClipboard(sensitive: Boolean): Boolean =
        current.clipboardEnabled && !sensitive && !current.incognito && !inputField.noLearning && !inputField.password &&
            !editor.deviceLocked()

    /** Neuer Inhalt in Androids Zwischenablage. */
    fun clipboardChanged(text: String, sensitive: Boolean) {
        val secret = !recordsClipboard(sensitive)
        if (clipboard?.add(text, editor.now(), secret, current.clipboardEnabled) == true) refreshClips()
    }

    /** Abgelaufenes auch ohne offene Ablage löschen. */
    fun expireClips() {
        clipboard?.items(editor.now())
    }


    /** Cursor oder Auswahl haben sich geändert. Von Hand Gewähltes bleibt. */
    fun selectionChanged(start: Int = -1, end: Int = start) {
        if (start >= 0 && foreign(start to end)) {
            // Anderswo: nichts zurücknehmen, kein Leerzeichen verschlucken, keine späte Korrektur.
            undo = null
            autoSpace = false
            typed.clear()
            taps.clear()
            suggestedFor = null
            moves++
            if (current.suggestions.isNotEmpty()) _state.value = current.copy(suggestions = emptyList())
        }
        // Ohne Lage (z. B. Wörter geladen) wird nur neu ausgewertet.
        updateAutoShift()
        refreshTyping()
    }

    fun handle(action: KeyAction, now: Long) {
        val spaced = autoSpace
        if (action != KeyAction.Shift && action !is KeyAction.Show) autoSpace = false
        if (action == KeyAction.Delete && revert()) return
        if (action != KeyAction.Shift && action !is KeyAction.Show) undo = null
        dispatch(action, now, spaced)
        refreshTyping()
    }

    private fun dispatch(action: KeyAction, now: Long, spaced: Boolean) {
        when (action) {
            is KeyAction.Type -> {
                // Satzzeichen rücken an das übernommene Wort heran.
                if (spaced && action.text.length == 1 && action.text[0] in SEPARATORS && editor.textBefore(1)?.toString() == " ") {
                    deleteBefore(1)
                }
                remember(action)
                separate(action.text)
            }
            is KeyAction.Pick -> pick(action.index)
            // Das Leerzeichen nach einem Vorschlag ist schon da.
            KeyAction.Space -> if (spaced) lastSpace = now else space(now)
            KeyAction.Delete -> {
                if (typed.isNotEmpty()) {
                    typed.deleteCharAt(typed.lastIndex)
                    taps.removeAt(taps.lastIndex)
                }
                delete()
            }
            KeyAction.Enter -> enter()
            KeyAction.Shift -> shift(now)
            is KeyAction.Show -> _state.value = current.copy(page = action.page)
            is KeyAction.MoveCursor -> moveCursor(action.steps)
            KeyAction.NextKeyboard -> editor.nextKeyboard()
            KeyAction.KeyboardPicker -> editor.showKeyboardPicker()
            is KeyAction.Tool -> tool(action.tool)
            is KeyAction.Edit -> edit(action.edit)
            KeyAction.ClosePanel -> show(Panel.NONE)
            is KeyAction.PasteClip -> paste(action.id)
            is KeyAction.RemoveClip -> {
                clipboard?.remove(action.id)
                refreshClips()
            }
            KeyAction.ClearClips -> {
                clipboard?.clear()
                refreshClips()
            }
            is KeyAction.ClipboardEnabled -> {
                // Ausschalten löscht auch, was schon gespeichert ist.
                if (!action.on) clipboard?.clear()
                editor.saveClipboardEnabled(action.on)
                _state.value = current.copy(clipboardEnabled = action.on)
                refreshClips()
            }
        }
    }

    private fun refreshClips() {
        val open = current.panel == Panel.CLIPBOARD
        val locked = open && editor.deviceLocked()
        val clips = if (open && !locked) clipboard?.items(editor.now()).orEmpty() else emptyList()
        _state.value = current.copy(clips = clips, clipsLocked = locked)
    }

    private fun paste(id: Long) {
        if (editor.deviceLocked()) return refreshClips()
        val clip = clipboard?.items(editor.now())?.firstOrNull { it.id == id } ?: return
        commit(clip.text)
        show(Panel.NONE)
        updateAutoShift()
    }

    private fun show(panel: Panel) {
        _state.value = current.copy(panel = panel, selecting = false)
        refreshClips()
    }

    private fun toggle(panel: Panel) = show(if (current.panel == panel) Panel.NONE else panel)

    private fun tool(tool: ToolAction) {
        when (tool) {
            ToolAction.MENU -> toggle(Panel.MENU)
            ToolAction.CLIPBOARD -> toggle(Panel.CLIPBOARD)
            ToolAction.CURSOR -> toggle(Panel.EDIT)
            ToolAction.EMOJI -> {
                show(Panel.NONE)
                _state.value = current.copy(page = if (current.page == Page.EMOJI) current.field.startPage else Page.EMOJI)
            }
            ToolAction.ONE_HANDED -> {
                val next = OneHanded.entries[(current.oneHanded.ordinal + 1) % OneHanded.entries.size]
                editor.saveOneHanded(next)
                _state.value = current.copy(oneHanded = next)
            }
            ToolAction.INCOGNITO -> _state.value = current.copy(incognito = !current.incognito)
            ToolAction.SETTINGS -> {
                show(Panel.NONE)
                editor.openSettings()
            }
            ToolAction.VOICE -> if (current.voiceAvailable) editor.switchToVoice()
        }
    }

    private fun edit(action: EditAction) {
        when (action) {
            EditAction.LEFT -> cursor(Codes.DPAD_LEFT, back = true)
            EditAction.RIGHT -> cursor(Codes.DPAD_RIGHT, back = false)
            EditAction.UP -> cursor(Codes.DPAD_UP, back = true)
            EditAction.DOWN -> cursor(Codes.DPAD_DOWN, back = false)
            EditAction.WORD_LEFT -> cursor(Codes.DPAD_LEFT, back = true, meta = Codes.CTRL)
            EditAction.WORD_RIGHT -> cursor(Codes.DPAD_RIGHT, back = false, meta = Codes.CTRL)
            EditAction.START -> cursor(Codes.MOVE_HOME, back = true, meta = Codes.CTRL)
            EditAction.END -> cursor(Codes.MOVE_END, back = false, meta = Codes.CTRL)
            EditAction.SELECT -> _state.value = current.copy(selecting = !current.selecting)
            EditAction.SELECT_ALL -> {
                editor.fieldCommand(FieldCommand.SELECT_ALL)
                lost()
            }
            EditAction.COPY -> command(FieldCommand.COPY)
            EditAction.CUT -> command(FieldCommand.CUT)
            EditAction.PASTE -> command(FieldCommand.PASTE)
        }
        updateAutoShift()
    }

    /** Am Rand nichts senden, sonst springt der Fokus aus dem Feld. */
    private fun cursor(code: Int, back: Boolean, meta: Int = 0) {
        // In einzeiligen Feldern würde Hoch/Runter den Fokus aus dem Feld schieben.
        val vertical = code == Codes.DPAD_UP || code == Codes.DPAD_DOWN
        if (vertical && current.field.kind != FieldKind.RAW && !current.field.multiLine) return
        if (current.field.kind != FieldKind.RAW) {
            val next = if (back) editor.textBefore(1) else editor.textAfter(1)
            if (next.isNullOrEmpty() && editor.selectedText().isNullOrEmpty()) return
        }
        sendKey(code, meta or if (current.selecting) Codes.SHIFT else 0)
    }

    private fun command(command: FieldCommand) {
        editor.fieldCommand(command)
        lost()
        _state.value = current.copy(selecting = false)
    }

    /** Zweimal Leertaste nach einem Wort schreibt ". " – nicht in Passwort-, E-Mail- oder Adressfeldern. */
    private fun space(now: Long) {
        val quick = now - lastSpace <= DOUBLE_SPACE_MS
        lastSpace = now
        if (quick && current.field.kind == FieldKind.TEXT && !current.field.password && editor.selectedText().isNullOrEmpty()) {
            val before = editor.textBefore(2)
            if (before != null && before.length == 2 && before[1] == ' ' && (before[0].isLetterOrDigit() || before[0] in ")\"“")) {
                lastSpace = Long.MIN_VALUE / 2
                deleteBefore(1)
                separate(". ")
                return
            }
        }
        separate(" ")
    }

    /** Schreibt [text]; schließt er ein Wort ab, wird dieses danach geprüft und gegebenenfalls ersetzt. */
    private fun separate(text: String) {
        val closes = text == " " || text == ". " || (text.length == 1 && text[0] in SEPARATORS)
        val word = if (closes && current.typing.autocorrect && autocorrects) currentWord() else null
        val request = word?.takeIf { it.lowercase() !in rejected }?.let { request(it) }
        type(text)
        if (request == null) return
        val field = fieldNumber
        val place = moves
        engine?.check(request) { result ->
            val correction = result.correction
            if (field == fieldNumber && place == moves && correction != null) apply(request.word, text, correction)
        }
    }

    /** Ersetzt nur, wenn der Text noch genau so dasteht (Cursor nicht versetzt, höchstens zwei Zeichen weiter). */
    private fun apply(word: String, separator: String, correction: String) {
        if (!autocorrects || !current.typing.autocorrect || !editor.selectedText().isNullOrEmpty()) return
        val expected = word + separator
        val before = editor.textBefore(expected.length + 2)?.toString() ?: return
        val extra = (0..2).firstOrNull {
            before.length >= expected.length + it && before.dropLast(it).endsWith(expected) && before.takeLast(it).all(Char::isLetter)
        } ?: return
        val tail = before.takeLast(extra)
        replaceBefore(expected.length + extra, correction + separator + tail)
        undo = if (extra == 0) Undo(word, correction, separator) else null
        updateAutoShift()
        refreshTyping()
    }

    private fun revert(): Boolean {
        val last = undo ?: return false
        undo = null
        val expected = last.corrected + last.after
        if (!editor.selectedText().isNullOrEmpty() || editor.textBefore(expected.length)?.toString() != expected) return false
        replaceBefore(expected.length, last.typed + last.after)
        rejected += last.typed.lowercase()
        updateAutoShift()
        refreshTyping()
        return true
    }

    private fun pick(index: Int) {
        val suggestion = current.suggestions.getOrNull(index) ?: return
        val word = currentWord() ?: return
        // Die Leiste kann noch zum vorigen Stand gehören.
        if (word != suggestedFor) return
        if (suggestion.literal) {
            rejected += word.lowercase()
            type(" ")
        } else {
            replaceBefore(word.length, suggestion.word + " ")
            updateAutoShift()
        }
        autoSpace = true
    }

    private fun remember(action: KeyAction.Type) {
        if (!assisted) return
        if (action.text.length == 1 && (action.text[0].isLetter() || action.text[0] == '\'')) {
            if (typed.length >= MAX_TYPED) {
                typed.deleteCharAt(0)
                taps.removeAt(0)
            }
            typed.append(action.text.lowercase())
            taps += action.tap
        } else {
            typed.clear()
            taps.clear()
        }
    }

    /** Das Wort direkt vor dem Cursor, frisch aus dem Feld gelesen; null = hier wird nicht geholfen. */
    private fun currentWord(): String? {
        if (!assisted || !editor.selectedText().isNullOrEmpty()) return null
        val before = editor.textBefore(LOOKBACK)?.toString() ?: return null
        val tail = before.takeLastWhile { it.isLetter() || it == '\'' }
        val word = tail.trimStart('\'')
        if (word.isEmpty() || word.length > MAX_TYPED) return null
        val previous = before.dropLast(word.length).lastOrNull()
        if (previous != null && !previous.isWhitespace() && previous !in OPENERS && previous != '\'') return null
        // Mitten im Wort wird nichts angeboten.
        if (editor.textAfter(1)?.firstOrNull()?.isLetterOrDigit() == true) return null
        return word
    }

    private fun request(word: String): WordRequest {
        val lower = word.lowercase()
        // Berührpunkte nur, wenn sie noch zum Text passen (sonst wurde der Cursor versetzt).
        val points = if (typed.endsWith(lower)) taps.takeLast(lower.length) else emptyList()
        val before = editor.textBefore(LOOKBACK)?.toString().orEmpty().removeSuffix(word)
        val trimmed = before.trimEnd(' ', '\t')
        val start = trimmed.isEmpty() || trimmed.last() == '\n' || trimmed.trimEnd('"', ')', '“', '’', '(', '„').lastOrNull().let { it == null || it in ".!?" }
        return WordRequest(word, points, start)
    }

    private fun refreshTyping() {
        val number = ++generation
        val options = current.typing
        val helping = engine != null && assisted
        val word = if (helping && (options.suggestions || options.adaptTouch)) currentWord() else null
        nextLetters = when {
            !helping || !options.adaptTouch || current.page != Page.LETTERS -> null
            word != null -> engine?.nextLetters(word)
            editor.textBefore(1).let { it.isNullOrEmpty() || it.last().isWhitespace() } -> engine?.nextLetters("")
            else -> null
        }
        if (word == null || !options.suggestions) {
            if (current.suggestions.isNotEmpty()) _state.value = current.copy(suggestions = emptyList())
            return
        }
        engine?.suggest(request(word)) { result ->
            if (number == generation) {
                suggestedFor = word
                val marked = if (current.typing.autocorrect && autocorrects && word.lowercase() !in rejected) result.suggestions
                else result.suggestions.map { it.copy(automatic = false) }
                _state.value = current.copy(suggestions = marked)
            }
        }
    }

    private fun type(text: String) {
        if (text != " ") lastSpace = Long.MIN_VALUE / 2
        commit(text)
        dismissedAt = null
        if (current.shift == ShiftState.ONCE) {
            autoShift = false
            _state.value = current.copy(shift = ShiftState.OFF)
        }
        updateAutoShift()
    }

    private fun delete() {
        val selected = editor.selectedText()
        if (!selected.isNullOrEmpty()) {
            commit("")
        } else {
            val before = if (current.field.kind == FieldKind.RAW) null else editor.textBefore(LOOKBACK)
            // Ohne lesbaren Text (Terminal, ganz am Anfang) entscheidet das Feld selbst über die Löschtaste.
            if (before.isNullOrEmpty()) sendKey(Codes.DEL) else deleteBefore(lastGraphemeLength(before))
        }
        updateAutoShift()
    }

    private fun enter() {
        val action = current.field.enterAction
        when {
            action != null -> {
                editor.performAction(action)
                lost()
            }
            current.field.kind == FieldKind.RAW -> sendKey(Codes.ENTER)
            else -> commit("\n")
        }
        updateAutoShift()
    }

    private fun shift(now: Long) {
        val double = now - lastShiftTap <= DOUBLE_TAP_MS
        lastShiftTap = if (double) Long.MIN_VALUE / 2 else now
        autoShift = false
        _state.value = current.copy(
            shift = when {
                current.shift == ShiftState.LOCKED -> ShiftState.OFF
                double -> ShiftState.LOCKED
                current.shift == ShiftState.OFF -> ShiftState.ONCE
                else -> ShiftState.OFF
            }
        )
        dismissedAt = if (current.shift == ShiftState.OFF && !current.field.password) textBefore().hashCode() else null
    }

    private fun textBefore(): String = editor.textBefore(LOOKBACK)?.toString().orEmpty()

    private fun moveCursor(steps: Int) {
        val left = steps < 0
        repeat(kotlin.math.abs(steps)) {
            // Am Rand nichts senden, sonst springt der Fokus aus dem Feld.
            if (current.field.kind != FieldKind.RAW) {
                val next = if (left) editor.textBefore(1) else editor.textAfter(1)
                if (next.isNullOrEmpty() && editor.selectedText().isNullOrEmpty()) return
            }
            sendKey(if (left) Codes.DPAD_LEFT else Codes.DPAD_RIGHT)
        }
    }

    private fun updateAutoShift() {
        val state = current
        // Passwörter werden hierfür gar nicht gelesen; dort gibt es keine automatische Großschreibung.
        if (state.field.password || inputField.password) return
        if (state.shift == ShiftState.LOCKED || (state.shift == ShiftState.ONCE && !autoShift)) return
        val before = textBefore()
        // Späte Meldungen zur selben Stelle schalten das Abgewählte nicht wieder ein.
        if (dismissedAt == before.hashCode()) return
        dismissedAt = null
        val wanted = autoCapitalize(state.field, before)
        autoShift = wanted
        _state.value = state.copy(shift = if (wanted) ShiftState.ONCE else ShiftState.OFF)
    }
}
