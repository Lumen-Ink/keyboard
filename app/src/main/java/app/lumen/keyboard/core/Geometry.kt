package app.lumen.keyboard.core

/* Wo die Tasten liegen und was ein Finger trifft – reine Rechnung. */

data class KeyRect(val key: Key, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX: Float get() = (left + right) / 2
}

/** Alle Zeilen teilen sich dieselbe Einheit; schmalere Zeilen stehen mittig. */
fun placeKeys(rows: List<List<Key>>, width: Float, rowHeight: Float): List<KeyRect> {
    val widest = rows.maxOfOrNull { row -> row.sumOf { it.weight.toDouble() } }?.toFloat() ?: return emptyList()
    if (widest <= 0f) return emptyList()
    val unit = width / widest
    return rows.flatMapIndexed { line, row ->
        var x = (width - row.sumOf { it.weight.toDouble() }.toFloat() * unit) / 2
        row.map { key ->
            KeyRect(key, x, line * rowHeight, x + key.weight * unit, (line + 1) * rowHeight).also { x = it.right }
        }
    }
}

/** Die getroffene Taste; Berührungen knapp daneben zählen zur nächsten Taste der Zeile. */
fun hitKey(rects: List<KeyRect>, x: Float, y: Float): KeyRect? {
    if (rects.isEmpty()) return null
    val lines = rects.map { it.top }.distinct().sorted()
    val line = lines.lastOrNull { it <= y } ?: lines.first()
    return rects.filter { it.top == line }.minByOrNull {
        when {
            x < it.left -> it.left - x
            x >= it.right -> x - it.right + 0.001f
            else -> 0f
        }
    }
}

/** Linke Kante der Auswahlblase: über der Taste beginnend, aber ganz im Bild. */
fun popupLeft(key: KeyRect, optionWidth: Float, count: Int, width: Float): Float =
    (key.centerX - optionWidth / 2).coerceAtMost(width - optionWidth * count).coerceAtLeast(0f)

/**
 * Gewählte Alternative. Solange der Finger kaum bewegt wurde, bleibt die erste gewählt – auch wenn die
 * Blase am Rand nach links gerückt ist.
 */
fun popupIndex(x: Float, downX: Float, popupLeft: Float, optionWidth: Float, count: Int): Int {
    if (count <= 1 || kotlin.math.abs(x - downX) < optionWidth / 2) return 0
    return ((x - popupLeft) / optionWidth).toInt().coerceIn(0, count - 1)
}
