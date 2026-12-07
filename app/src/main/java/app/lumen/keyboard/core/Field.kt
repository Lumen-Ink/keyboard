package app.lumen.keyboard.core

import android.text.InputType
import android.view.inputmethod.EditorInfo

/* Was das Eingabefeld verlangt – aus inputType und imeOptions. Nur Konstanten, daher ohne Gerät testbar. */

enum class FieldKind { TEXT, EMAIL, URL, NUMBER, PHONE, RAW }

enum class EnterKind { NEWLINE, GO, SEARCH, SEND, NEXT, DONE, PREVIOUS, CUSTOM }

data class Field(
    val kind: FieldKind = FieldKind.TEXT,
    val password: Boolean = false,
    val inputType: Int = InputType.TYPE_CLASS_TEXT,
    val enter: EnterKind = EnterKind.NEWLINE,
    /** Android-Aktion zur Eingabetaste; null = normale Eingabetaste. */
    val enterAction: Int? = null,
    /** Beschriftung, falls das Feld eine eigene vorgibt. */
    val enterLabel: String? = null,
    /** Das Feld bittet, nichts zu lernen oder zu merken (z. B. privates Surfen). */
    val noLearning: Boolean = false,
) {
    /** Vorschläge, Korrektur und angepasste Trefferflächen: nur in gewöhnlichen Textfeldern. */
    val assisted: Boolean
        get() = kind == FieldKind.TEXT && !password && inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

    /** Ersetzt beim Leerzeichen: nicht bei Namen, Anschriften und Filtern. */
    val autocorrects: Boolean
        get() = assisted && inputType and InputType.TYPE_MASK_VARIATION !in listOf(
            InputType.TYPE_TEXT_VARIATION_PERSON_NAME,
            InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_FILTER,
        )

    /** Versatzausgleich beim Treffen: nicht in Passwort-, Zahlen- und Telefonfeldern. */
    val offsetsTouch: Boolean get() = !password && kind != FieldKind.NUMBER && kind != FieldKind.PHONE

    /** Mehrzeiliges Textfeld. */
    val multiLine: Boolean
        get() = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            inputType and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0

    /** Datum oder Uhrzeit: Der Zahlenblock braucht dann auch ":" und "/". */
    val dateTime: Boolean get() = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_DATETIME

    val startPage: Page
        get() = when (kind) {
            FieldKind.NUMBER -> Page.NUMBER
            FieldKind.PHONE -> Page.PHONE
            else -> Page.LETTERS
        }

    companion object {
        fun of(inputType: Int, imeOptions: Int, actionLabel: String? = null, actionId: Int = 0): Field =
            read(inputType, imeOptions, actionLabel, actionId)
                .copy(noLearning = imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)

        private fun read(inputType: Int, imeOptions: Int, actionLabel: String?, actionId: Int): Field {
            val type = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val kind = when (type) {
                InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> FieldKind.NUMBER
                InputType.TYPE_CLASS_PHONE -> FieldKind.PHONE
                InputType.TYPE_CLASS_TEXT -> when (variation) {
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> FieldKind.EMAIL
                    InputType.TYPE_TEXT_VARIATION_URI -> FieldKind.URL
                    else -> FieldKind.TEXT
                }
                else -> FieldKind.RAW // TYPE_NULL, z. B. Terminals: nur Tastendrücke
            }
            val password = when (type) {
                InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
            val action = imeOptions and EditorInfo.IME_MASK_ACTION
            val plain = imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
            return when {
                plain -> Field(kind, password, inputType)
                actionLabel != null -> Field(kind, password, inputType, EnterKind.CUSTOM, actionId, actionLabel)
                else -> {
                    val enter = when (action) {
                        EditorInfo.IME_ACTION_GO -> EnterKind.GO
                        EditorInfo.IME_ACTION_SEARCH -> EnterKind.SEARCH
                        EditorInfo.IME_ACTION_SEND -> EnterKind.SEND
                        EditorInfo.IME_ACTION_NEXT -> EnterKind.NEXT
                        EditorInfo.IME_ACTION_DONE -> EnterKind.DONE
                        EditorInfo.IME_ACTION_PREVIOUS -> EnterKind.PREVIOUS
                        else -> EnterKind.NEWLINE
                    }
                    Field(kind, password, inputType, enter, action.takeIf { enter != EnterKind.NEWLINE })
                }
            }
        }
    }
}

/** Soll das nächste Zeichen groß sein? Richtet sich nur nach dem, was das Feld verlangt. */
fun autoCapitalize(field: Field, before: CharSequence): Boolean {
    if (field.password || field.kind != FieldKind.TEXT) return false
    val type = field.inputType
    if (type and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS != 0) return true
    val atWordStart = before.isEmpty() || before.last().isWhitespace()
    if (type and InputType.TYPE_TEXT_FLAG_CAP_WORDS != 0) return atWordStart
    if (type and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES == 0) return false
    if (!atWordStart) return false
    val trimmed = before.trimEnd(' ', '\t')
    return trimmed.isEmpty() || trimmed.last() == '\n' || trimmed.trimEnd('"', ')', '“', '’').lastOrNull() in listOf('.', '!', '?')
}
