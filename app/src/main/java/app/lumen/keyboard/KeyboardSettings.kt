package app.lumen.keyboard

import android.content.Context
import app.lumen.keyboard.core.CLIPBOARD_DEFAULT
import app.lumen.keyboard.core.OneHanded
import app.lumen.keyboard.core.TypingOptions

/** Tastenhöhe in dp (Hochformat). */
enum class KeyHeight(val dp: Int, val title: String) {
    LOW(50, "Flach"),
    NORMAL(58, "Normal"),
    HIGH(66, "Hoch"),
}

/** Mindestabstand unter der Tastatur in dp (Hochformat), für die Symbole des Systems. */
enum class BottomGap(val dp: Int, val title: String) {
    SMALL(40, "Klein"),
    NORMAL(52, "Normal"),
    LARGE(68, "Groß"),
}

/** Wie lange gedrückt werden muss, bis die Zusatzzeichen erscheinen. */
enum class LongPress(val ms: Long, val title: String) {
    SHORT(300, "Kurz"),
    NORMAL(400, "Normal"),
    LONG(550, "Lang"),
}

/** Nur Einstellungen – nie Getipptes. */
object KeyboardSettings {
    private const val HAPTICS = "haptics"
    private const val THEME = "theme"
    private const val HEIGHT = "height"
    private const val BOTTOM_GAP = "bottom_gap"
    private const val ONE_HANDED = "one_handed"
    private const val CLIPBOARD = "clipboard"
    private const val SUGGESTIONS = "suggestions"
    private const val AUTOCORRECT = "autocorrect"
    private const val ADAPT_TOUCH = "adapt_touch"
    private const val ENGLISH = "english"
    private const val LONG_PRESS = "long_press"

    private fun prefs(context: Context) = context.getSharedPreferences("lumen_keyboard", Context.MODE_PRIVATE)

    fun haptics(context: Context): Boolean = prefs(context).getBoolean(HAPTICS, true)

    fun setHaptics(context: Context, on: Boolean) = prefs(context).edit().putBoolean(HAPTICS, on).apply()

    /** Theme-Wahl aus der Zeit vor ThemeRepository; dient nur noch als Startwert. */
    fun theme(context: Context): String? = prefs(context).getString(THEME, null)

    fun bottomGap(context: Context): BottomGap =
        BottomGap.entries.firstOrNull { it.name == prefs(context).getString(BOTTOM_GAP, null) } ?: BottomGap.NORMAL

    fun setBottomGap(context: Context, gap: BottomGap) = prefs(context).edit().putString(BOTTOM_GAP, gap.name).apply()

    fun keyHeight(context: Context): KeyHeight =
        KeyHeight.entries.firstOrNull { it.name == prefs(context).getString(HEIGHT, null) } ?: KeyHeight.NORMAL

    fun oneHanded(context: Context): OneHanded =
        OneHanded.entries.firstOrNull { it.name == prefs(context).getString(ONE_HANDED, null) } ?: OneHanded.OFF

    fun setOneHanded(context: Context, side: OneHanded) = prefs(context).edit().putString(ONE_HANDED, side.name).apply()

    /** Verlauf der Zwischenablage. Standard: aus. */
    fun clipboard(context: Context): Boolean = prefs(context).getBoolean(CLIPBOARD, CLIPBOARD_DEFAULT)

    fun setClipboard(context: Context, on: Boolean) = prefs(context).edit().putBoolean(CLIPBOARD, on).apply()

    fun typing(context: Context): TypingOptions = prefs(context).run {
        TypingOptions(getBoolean(SUGGESTIONS, true), getBoolean(AUTOCORRECT, true), getBoolean(ADAPT_TOUCH, true))
    }

    fun setTyping(context: Context, options: TypingOptions) = prefs(context).edit()
        .putBoolean(SUGGESTIONS, options.suggestions).putBoolean(AUTOCORRECT, options.autocorrect)
        .putBoolean(ADAPT_TOUCH, options.adaptTouch).apply()

    /** Englische Wörter zusätzlich zu den deutschen. */
    fun english(context: Context): Boolean = prefs(context).getBoolean(ENGLISH, false)

    fun setEnglish(context: Context, on: Boolean) = prefs(context).edit().putBoolean(ENGLISH, on).apply()

    fun longPress(context: Context): LongPress =
        LongPress.entries.firstOrNull { it.name == prefs(context).getString(LONG_PRESS, null) } ?: LongPress.NORMAL

    fun setLongPress(context: Context, value: LongPress) = prefs(context).edit().putString(LONG_PRESS, value.name).apply()

    fun setKeyHeight(context: Context, height: KeyHeight) = prefs(context).edit().putString(HEIGHT, height.name).apply()
}
