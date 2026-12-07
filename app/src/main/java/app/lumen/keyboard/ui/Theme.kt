package app.lumen.keyboard.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import app.lumen.keyboard.R
import app.lumen.keyboard.theme.LumenColors

/* Farben und Schrift nach DESIGN.md: flache Farbplatten und Tintenschwarz. */
internal object Lumen {
    val Ink = Color(0xFF111111)
    val Night = Color(0xFF161616)
    val Cream = Color(0xFFF3EEE3)
    val Paper = Color(0xFFE6E1D4)
    val Heavy by lazy { FontFamily(Font(R.font.archivo_black)) }
}

/** Schriftfarbe auf einer gefüllten Fläche. */
internal fun inkOn(fill: Color): Color = if (fill.luminance() < 0.18f) Lumen.Cream else Lumen.Ink

/** So hell, dass die Platte auf hellem Grund wie eine Buchstabentaste aussähe. */
private fun pale(color: Color) = color.luminance() > 0.8f

/** Farben der Tastatur für das gültige Theme und Hell/Dunkel. */
internal data class Palette(
    val dark: Boolean,
    val background: Color,
    val text: Color,
    /** Buchstaben, Zeichen, Leertaste. */
    val letter: Color,
    val letterInk: Color,
    val letterLine: Color,
    /** Löschen, ?123, Globus, Emoji. */
    val function: Color,
    val shift: Color,
    val enter: Color,
    /** Vorschau und Auswahlblase. */
    val accent: Color,
    val menu: Color,
    val mic: Color,
    /** Eingeschaltetes: mit Tinte (auf Nacht: Creme) gefüllt. */
    val active: Color,
    val activeInk: Color,
    /** Grund der Werkzeugpille und der Felder in den Bereichen. */
    val well: Color,
    /** Plattenfarben des Themes für Kacheln. */
    val plates: List<Color>,
    val wordmark: String,
)

/** [systemDark] gilt, solange der Launcher nichts vorgibt. */
internal fun palette(theme: LumenColors, systemDark: Boolean): Palette {
    val dark = theme.darkStack ?: systemDark
    val top = Color(theme.top)
    val middle = Color(theme.middle)
    val bottom = Color(theme.bottom)
    fun plate(wanted: Color, others: List<Color>) =
        if (!dark && pale(wanted)) others.firstOrNull { !pale(it) } ?: bottom else wanted
    val function = plate(middle, listOf(top, bottom))
    // Umschalten wird „an“ mit Creme bzw. Tinte gefüllt; eine blasse Platte sähe auch auf Nacht schon so aus.
    val shift = if (pale(top)) listOf(middle, bottom).firstOrNull { !pale(it) } ?: bottom else top
    val text = if (dark) Lumen.Cream else Lumen.Ink
    val background = if (dark) Lumen.Night else Lumen.Paper
    return Palette(
        dark, background, text,
        letter = if (dark) Lumen.Cream.copy(alpha = 0.13f).compositeOver(Lumen.Night) else Lumen.Cream,
        letterInk = text,
        letterLine = if (dark) Color.Transparent else Lumen.Ink,
        function = function, shift = shift, enter = bottom, accent = top, menu = shift, mic = bottom,
        active = text,
        activeInk = if (dark) Lumen.Ink else Lumen.Cream,
        well = text.copy(alpha = 0.09f).compositeOver(background),
        plates = theme.slabs.map { Color(it) }.ifEmpty { listOf(top, middle, bottom) },
        wordmark = theme.wordmark,
    )
}
