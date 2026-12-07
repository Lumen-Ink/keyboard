package app.lumen.keyboard.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max

/* Welche Taste gemeint war: Versatz des Fingers, wahrscheinlicher nächster Buchstabe, fester Anker. */

/** Finger treffen etwas unter dem Ziel; Anteil der Zeilenhöhe. Am Gerät nachzumessen. */
const val TOUCH_OFFSET = 0.07f

/** Der innere Teil jeder Taste (halbe Breite und Höhe) liefert immer diese Taste. */
private const val ANCHOR = 0.25f
/** So weit (in Tastenbreiten) darf eine wahrscheinliche Nachbartaste über ihre Grenze hinausreichen. */
private const val REACH = 0.3f
private const val SIGMA = 0.55f
private const val LANGUAGE = 0.5f

private val KeyRect.letter: Char?
    get() = (key.action as? KeyAction.Type)?.text?.singleOrNull()?.takeIf { it.isLetter() }?.lowercaseChar()

private val KeyRect.centerY: Float get() = (top + bottom) / 2

data class Hit(val rect: KeyRect, val tap: Tap)

/**
 * @param offset Versatzausgleich in Zeilenhöhen (0 = aus).
 * @param next Wahrscheinlichkeit des nächsten Buchstabens; null = nur Geometrie.
 * @param bottomReach So weit unter der letzten Zeile zählt eine Berührung noch; die Eingabetaste dort nie.
 */
fun pickKey(
    rects: List<KeyRect>, x: Float, y: Float, offset: Float, next: Map<Char, Float>?,
    bottomReach: Float = Float.MAX_VALUE,
): Hit? {
    val end = rects.maxOfOrNull { it.bottom } ?: return null
    if (y > end + bottomReach) return null
    val height = rects.firstOrNull()?.let { it.bottom - it.top } ?: return null
    val adjusted = y - offset * height
    val base = hitKey(rects, x, adjusted) ?: return null
    val chosen = if (next == null || base.letter == null || inAnchor(base, x, adjusted)) base else likeliest(rects, base, x, adjusted, next)
    // Neben den Systemsymbolen darf nichts abgeschickt werden.
    if (y > end && chosen.key.action == KeyAction.Enter) return null
    val width = chosen.right - chosen.left
    return Hit(
        chosen,
        Tap(((x - chosen.centerX) / width).coerceIn(-1f, 1f), ((adjusted - chosen.centerY) / height).coerceIn(-1f, 1f)),
    )
}

private fun inAnchor(rect: KeyRect, x: Float, y: Float): Boolean =
    abs(x - rect.centerX) <= ANCHOR * (rect.right - rect.left) && abs(y - rect.centerY) <= ANCHOR * (rect.bottom - rect.top)

private fun likeliest(rects: List<KeyRect>, base: KeyRect, x: Float, y: Float, next: Map<Char, Float>): KeyRect {
    val width = base.right - base.left
    fun score(rect: KeyRect): Float {
        val dx = (x - rect.centerX) / (SIGMA * (rect.right - rect.left))
        val dy = (y - rect.centerY) / (SIGMA * (rect.bottom - rect.top))
        return -0.5f * (dx * dx + dy * dy) + LANGUAGE * ln((next[rect.letter] ?: 0f) + 0.01f)
    }
    return rects.filter {
        it.letter != null &&
            hypot(max(0f, max(it.left - x, x - it.right)), max(0f, max(it.top - y, y - it.bottom))) <= REACH * width
    }.plus(base).maxBy(::score)
}

/**
 * Hinübergleiten: Ist der Finger deutlich von seiner Buchstabentaste auf eine andere gewandert, zählt diese.
 * Kleines Wackeln und Abrollen ändern nichts.
 */
fun slideTarget(rects: List<KeyRect>, origin: KeyRect, downX: Float, downY: Float, x: Float, y: Float): KeyRect? {
    if (origin.letter == null) return null
    val width = origin.right - origin.left
    val margin = 0.2f * width
    if (hypot(x - downX, y - downY) < 0.6f * width) return null
    if (x >= origin.left - margin && x <= origin.right + margin && y >= origin.top - margin && y <= origin.bottom + margin) return null
    return hitKey(rects, x, y)?.takeIf { it.letter != null && it.key != origin.key }
}
