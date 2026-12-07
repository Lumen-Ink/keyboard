package app.lumen.keyboard.core

/* Tastenbelegung als reine Daten. Die Oberfläche zeichnet nur, was hier steht. */

enum class Page { LETTERS, SYMBOLS, SYMBOLS_MORE, EMOJI, NUMBER, PHONE }

sealed interface KeyAction {
    /** [tap] = wo der Finger lag (nur für Wortsuche im laufenden Wort). */
    data class Type(val text: String, val tap: Tap? = null) : KeyAction
    /** Vorschlag Nummer [index] aus der Leiste übernehmen. */
    data class Pick(val index: Int) : KeyAction
    data object Shift : KeyAction
    data object Delete : KeyAction
    data object Enter : KeyAction
    data object Space : KeyAction
    data class Show(val page: Page) : KeyAction
    /** Zur nächsten Tastatur (nur, wenn Android das verlangt). */
    data object NextKeyboard : KeyAction
    data object KeyboardPicker : KeyAction
    /** Cursor um [steps] Zeichen, negativ = nach links. */
    data class MoveCursor(val steps: Int) : KeyAction
    data class Tool(val tool: ToolAction) : KeyAction
    data class Edit(val edit: EditAction) : KeyAction
    data object ClosePanel : KeyAction
    data class PasteClip(val id: Long) : KeyAction
    data class RemoveClip(val id: Long) : KeyAction
    data object ClearClips : KeyAction
    data class ClipboardEnabled(val on: Boolean) : KeyAction
}

data class Key(
    val action: KeyAction,
    /** Beschriftung; bei Sondertasten leer, dann wählt die Oberfläche ein Symbol. */
    val label: String = "",
    /** Zeichen beim langen Drücken; das erste ist vorgewählt. */
    val alternatives: List<String> = emptyList(),
    /** Breite in Einheiten; eine Buchstabentaste = 1. */
    val weight: Float = 1f,
    /** Klein auf der Taste gezeigtes Zusatzzeichen (die erste Wahl beim langen Drücken). */
    val hint: String = "",
)

/** Großbuchstabe wie auf deutschen Tastaturen: ß wird ẞ (nicht "SS"). */
fun upper(text: String): String = if (text == "ß") "ẞ" else text.uppercase()

private val longPress: Map<String, List<String>> = mapOf(
    "q" to listOf("1"), "w" to listOf("2"), "e" to listOf("3", "é", "è", "ê", "ë", "€"), "r" to listOf("4"),
    "t" to listOf("5"), "z" to listOf("6", "ž"), "u" to listOf("7", "ú", "ù", "û"), "i" to listOf("8", "í", "ì", "î", "ï"),
    "o" to listOf("9", "ó", "ò", "ô", "õ", "ø", "œ"), "p" to listOf("0"),
    "a" to listOf("@", "à", "á", "â", "å", "æ", "ã"), "s" to listOf("ß", "ś", "š", "$"), "d" to listOf("€"),
    "f" to listOf("%"), "g" to listOf("&"), "h" to listOf("-", "–", "_"), "j" to listOf("+"),
    "k" to listOf("(", "[", "{"), "l" to listOf(")", "]", "}"),
    "y" to listOf("*", "ý", "ÿ"), "x" to listOf("\"", "„", "“"), "c" to listOf("'", "ç", "ć", "č"),
    "v" to listOf("!"), "b" to listOf("?"), "n" to listOf(",", "ñ", "ń", ";"), "m" to listOf(".", ":", "…"),
    "." to listOf(",", "?", "!", ":", ";", "-", "'", "\""), "-" to listOf("–", "—", "_"), "€" to listOf("$", "£", "¥"),
    "\"" to listOf("„", "“", "‚", "‘"), "0" to listOf("°"),
)

private fun char(text: String, shifted: Boolean = false, weight: Float = 1f): Key {
    val alternatives = longPress[text].orEmpty()
    fun case(s: String) = if (shifted) upper(s) else s
    val hint = if (text.length == 1 && text[0].isLetter()) alternatives.firstOrNull().orEmpty() else ""
    return Key(KeyAction.Type(case(text)), case(text), alternatives.map(::case), weight, hint)
}

private fun chars(text: String, shifted: Boolean = false) = text.map { char(it.toString(), shifted) }

private val delete = Key(KeyAction.Delete, weight = 1.5f)
private val enter = Key(KeyAction.Enter, weight = 1.5f)
private fun page(target: Page, label: String, weight: Float = 1.5f) = Key(KeyAction.Show(target), label, weight = weight)

private const val WIDTH = 11f

private val emojis = listOf(
    "😀", "😂", "🙂", "😉", "😊", "😍", "😘", "😎",
    "🤔", "😅", "😭", "😢", "😡", "😴", "🥳", "🤯",
    "👍", "👎", "👌", "🙏", "👏", "💪", "👋", "🤝",
    "❤️", "💔", "🔥", "✨", "🎉", "☕", "🌞", "🌙",
)

fun keyboardRows(page: Page, field: Field, shifted: Boolean, offerSwitch: Boolean): List<List<Key>> {
    // Die Globus-Taste ist immer da: Verlangt Android den Wechsel, springt sie weiter, sonst öffnet sie die Auswahl.
    val globe = Key(if (offerSwitch) KeyAction.NextKeyboard else KeyAction.KeyboardPicker)
    fun bottom(left: Key, extra: Key?, period: Key?): List<Key> {
        val fixed = listOfNotNull(left, extra, globe, page(Page.EMOJI, "☺", 1f))
        val used = fixed.sumOf { it.weight.toDouble() }.toFloat() + (period?.weight ?: 0f) + enter.weight
        return fixed + listOfNotNull(Key(KeyAction.Space, weight = WIDTH - used), period, enter)
    }
    return when (page) {
        Page.LETTERS -> {
            // Komma und Punkt liegen auf N und M; E-Mail- und Adressfelder behalten eigene Tasten.
            val address = field.kind == FieldKind.EMAIL || field.kind == FieldKind.URL
            val extra = if (address) char(if (field.kind == FieldKind.EMAIL) "@" else "/") else null
            val period = if (address) char(".").copy(alternatives = listOf(".de", ".com", ".org", "-", "_")) else null
            listOf(
                chars("qwertzuiopü", shifted),
                chars("asdfghjklöä", shifted),
                listOf(Key(KeyAction.Shift, weight = 1.5f)) + chars("yxcvbnmß", shifted) + delete,
                bottom(page(Page.SYMBOLS, "?123"), extra, period),
            )
        }
        Page.SYMBOLS -> listOf(
            chars("1234567890"),
            chars("@#€%&-+()/"),
            listOf(page(Page.SYMBOLS_MORE, "=\\<")) + chars("*\"':;!?_") + delete,
            bottom(page(Page.LETTERS, "ABC"), char(","), char(".")),
        )
        Page.SYMBOLS_MORE -> listOf(
            chars("~`|•√π÷×¶∆"),
            chars("£¥$¢^°={}\\"),
            listOf(page(Page.SYMBOLS, "?123")) + chars("©®™✓[]<>") + delete,
            bottom(page(Page.LETTERS, "ABC"), char(","), char(".")),
        )
        Page.EMOJI -> emojis.chunked(8).map { row -> row.map { Key(KeyAction.Type(it), it) } } +
            listOf(listOf(page(Page.LETTERS, "ABC"), Key(KeyAction.Space, weight = 5f), delete, enter))
        Page.NUMBER, Page.PHONE -> {
            val phone = page == Page.PHONE
            val date = !phone && field.dateTime
            val space = Key(KeyAction.Space)
            // Datum/Uhrzeit brauchen "/" und Leerzeichen: beide teilen sich eine Taste.
            val side = if (date) listOf(char("/", weight = 0.5f), space.copy(weight = 0.5f)) else listOf(space)
            val bottomLeft = char(if (phone) "*" else if (date) ":" else ",")
            // Die Globus-Taste nimmt nie die Leertaste weg, sondern teilt sich den Platz unten links.
            val left = if (offerSwitch) listOf(Key(KeyAction.NextKeyboard, weight = 0.5f), bottomLeft.copy(weight = 0.5f)) else listOf(bottomLeft)
            listOf(
                chars("123") + char(if (phone) "+" else "-"),
                chars("456") + side,
                chars("789") + Key(KeyAction.Delete),
                left + listOf(char("0"), char(if (phone) "#" else "."), Key(KeyAction.Enter)),
            )
        }
    }
}
