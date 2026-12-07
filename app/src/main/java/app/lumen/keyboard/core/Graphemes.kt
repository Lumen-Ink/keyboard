package app.lumen.keyboard.core

private const val ZWJ = 0x200D

private fun isExtender(cp: Int): Boolean {
    val type = Character.getType(cp)
    return type == Character.NON_SPACING_MARK.toInt() || type == Character.ENCLOSING_MARK.toInt() ||
        type == Character.COMBINING_SPACING_MARK.toInt() ||
        cp in 0xFE00..0xFE0F || // Darstellungsvarianten
        cp in 0x1F3FB..0x1F3FF || // Hautfarben
        cp in 0xE0020..0xE007F // Flaggen-Anhängsel
}

private fun isRegional(cp: Int) = cp in 0x1F1E6..0x1F1FF

/**
 * Länge (in UTF-16-Zeichen) dessen, was ein Druck auf Löschen am Ende von [before] entfernen soll:
 * ein sichtbares Zeichen – auch zusammengesetzte Emojis, Flaggen und Buchstaben mit Akzentzeichen.
 */
fun lastGraphemeLength(before: CharSequence): Int {
    if (before.isEmpty()) return 0
    if (before.endsWith("\r\n")) return 2
    var index = before.length
    fun peek(): Int = Character.codePointBefore(before, index)
    fun take(): Int = peek().also { index -= Character.charCount(it) }

    while (true) {
        var cp = take()
        while (isExtender(cp) && index > 0) cp = take()
        if (isRegional(cp)) {
            // Flaggen bestehen aus Paaren: bei ungerader Zahl davor gehört genau eines dazu.
            var count = 0
            var i = index
            while (i > 0 && isRegional(Character.codePointBefore(before, i))) {
                i -= Character.charCount(Character.codePointBefore(before, i))
                count++
            }
            if (count % 2 == 1) take()
        }
        if (index > 0 && peek() == ZWJ) {
            take()
            if (index > 0) continue
        }
        return before.length - index
    }
}
