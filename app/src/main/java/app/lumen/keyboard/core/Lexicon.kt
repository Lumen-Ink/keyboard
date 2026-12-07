package app.lumen.keyboard.core

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.pow

/** Woher ein Wortbestand kommt; die Angaben stehen auch unter „Lizenzen“. */
data class SourceInfo(val id: String, val language: String, val license: String)

/**
 * Wortbaum in flachen Feldern: Die Wörter liegen nach ihrer Kleinschreibung sortiert, ein Knoten ist der
 * Bereich aller Wörter mit demselben Anfang. Geschrieben wird das Format vom Bauschritt in app/build.gradle.kts.
 */
class Lexicon private constructor(
    val info: SourceInfo,
    private val offsets: IntArray,
    private val frequencies: ByteArray,
    private val chars: CharArray,
) {
    val size: Int get() = frequencies.size

    /** Aufsummierte Gewichte, damit die Summe eines Bereichs sofort da ist. */
    private val weights = DoubleArray(frequencies.size + 1).also { sums ->
        val table = DoubleArray(256) { 10.0.pow(it / 50.0) }
        for (i in frequencies.indices) sums[i + 1] = sums[i] + table[frequency(i)]
    }

    fun length(i: Int): Int = offsets[i + 1] - offsets[i]
    fun word(i: Int): String = String(chars, offsets[i], length(i))
    fun frequency(i: Int): Int = frequencies[i].toInt() and 0xFF

    /** Kleingeschriebenes Zeichen an Stelle [at] des Worts [i]. */
    fun lower(i: Int, at: Int): Char = chars[offsets[i] + at].lowercaseChar()

    fun weight(from: Int, to: Int): Double = weights[to] - weights[from]

    /** Erster Eintrag in [from, to), dessen Zeichen an Stelle [depth] größer als [c] ist. Alle sind länger als [depth]. */
    private fun after(from: Int, to: Int, depth: Int, c: Char): Int {
        var low = from
        var high = to
        while (low < high) {
            val mid = (low + high) ushr 1
            if (lower(mid, depth) <= c) low = mid + 1 else high = mid
        }
        return low
    }

    /** Ende der Wörter in [from, to), die genau [depth] Zeichen haben; sie stehen am Anfang des Bereichs. */
    fun endOfExact(from: Int, to: Int, depth: Int): Int {
        var i = from
        while (i < to && length(i) == depth) i++
        return i
    }

    /** Die Zweige eines Knotens: nächstes Zeichen und sein Bereich. */
    inline fun children(from: Int, to: Int, depth: Int, visit: (Char, Int, Int) -> Unit) {
        var i = endOfExact(from, to, depth)
        while (i < to) {
            val c = lower(i, depth)
            val end = branchEnd(i, to, depth, c)
            visit(c, i, end)
            i = end
        }
    }

    fun branchEnd(from: Int, to: Int, depth: Int, c: Char): Int = after(from, to, depth, c)

    /** Bereich aller Wörter, die (ohne Rücksicht auf Groß/Klein) mit [prefix] beginnen; leer = keine. */
    fun range(prefix: CharSequence): IntRange {
        var from = 0
        var to = size
        for (depth in prefix.indices) {
            from = endOfExact(from, to, depth)
            val c = prefix[depth].lowercaseChar()
            val start = after(from, to, depth, c - 1)
            to = after(start, to, depth, c)
            from = start
            if (from >= to) return IntRange.EMPTY
        }
        return from until to
    }

    /** Alle Schreibweisen dieses Worts (Groß/Klein). */
    fun entries(word: CharSequence): IntRange {
        val range = range(word)
        if (range.isEmpty()) return IntRange.EMPTY
        return range.first until endOfExact(range.first, range.last + 1, word.length)
    }

    companion object {
        private const val MAGIC = 0x4C4C5831

        fun read(info: SourceInfo, stream: InputStream): Lexicon = DataInputStream(stream).use { input ->
            require(input.readInt() == MAGIC) { "Kein Lumen-Wortbaum" }
            val count = input.readInt()
            val length = input.readInt()
            // In kleinen Stücken lesen: keine zweite Kopie der ganzen Liste im Speicher.
            val buffer = ByteArray(1 shl 14)
            fun chunks(total: Int, width: Int, take: (ByteBuffer, Int, Int) -> Unit) {
                var done = 0
                while (done < total) {
                    val n = minOf(buffer.size / width, total - done)
                    input.readFully(buffer, 0, n * width)
                    take(ByteBuffer.wrap(buffer, 0, n * width), done, n)
                    done += n
                }
            }
            val offsets = IntArray(count + 1)
            chunks(count + 1, 4) { bytes, at, n -> bytes.asIntBuffer().get(offsets, at, n) }
            val frequencies = ByteArray(count)
            input.readFully(frequencies)
            val chars = CharArray(length)
            chunks(length, 2) { bytes, at, n -> bytes.asCharBuffer().get(chars, at, n) }
            Lexicon(info, offsets, frequencies, chars)
        }

        /** Für Tests: aus einer Liste im Speicher. */
        fun of(words: Map<String, Int>, info: SourceInfo = SourceInfo("test", "de", "-")): Lexicon {
            fun fold(word: String) = String(CharArray(word.length) { word[it].lowercaseChar() })
            val sorted = words.keys.sortedWith(compareBy<String> { fold(it) }.thenBy { it })
            val offsets = IntArray(sorted.size + 1)
            sorted.forEachIndexed { i, word -> offsets[i + 1] = offsets[i] + word.length }
            return Lexicon(info, offsets, ByteArray(sorted.size) { words.getValue(sorted[it]).toByte() }, sorted.joinToString("").toCharArray())
        }
    }
}
