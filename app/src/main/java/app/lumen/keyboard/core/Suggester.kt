package app.lumen.keyboard.core

import kotlin.math.hypot
import kotlin.math.min

/*
 * Wörter vorschlagen und vorsichtig korrigieren – reine Rechnung auf dem Wortbaum.
 * Gemerkt wird nichts: Jede Anfrage steht für sich.
 */

/** Berührpunkt relativ zur Mitte der getroffenen Taste, in Tasteneinheiten (Breite bzw. Zeilenhöhe). */
data class Tap(val dx: Float, val dy: Float)

/** Lage der Buchstaben auf der deutschen Belegung, in Einheiten. */
object KeyMap {
    private val positions: Map<Char, Pair<Float, Float>> = buildMap {
        "qwertzuiopü".forEachIndexed { i, c -> put(c, i + 0.5f to 0.5f) }
        "asdfghjklöä".forEachIndexed { i, c -> put(c, i + 0.5f to 1.5f) }
        "yxcvbnmß".forEachIndexed { i, c -> put(c, i + 2.0f to 2.5f) }
    }

    /** Abstand vom Berührpunkt der getippten Taste zur Mitte der gemeinten; null = unbekannte Zeichen. */
    fun distance(typed: Char, tap: Tap?, meant: Char): Float? {
        val from = positions[typed] ?: return null
        val to = positions[meant] ?: return null
        return hypot(from.first + (tap?.dx ?: 0f) - to.first, from.second + (tap?.dy ?: 0f) - to.second)
    }
}

private const val MAX_COST = 1.7f
private const val FAR = 2.0f
private const val FOLD = 0.2f
private const val SHARP_S = 0.15f
/** Wer ß tippt, meint selten ein einzelnes s (eher „ss“). */
private const val SINGLE_S = 0.5f
private const val INSERT = 0.9f
private const val INSERT_DOUBLE = 0.6f
private const val OMIT = 0.9f
private const val OMIT_DOUBLE = 0.55f
private const val OMIT_APOSTROPHE = 0.3f
private const val SWAP = 0.75f
private const val FIRST_LETTER = 0.4f
private const val MAX_WORD = 32
private const val SHORT_FREQUENCY = 150
private const val FOUR_FREQUENCY = 110
private const val CAPITAL_FREQUENCY = 130
private const val VOWELS = "aeiouyäöü"
/** Ab dieser Länge ist ein großer Anfang selten ein Name, der nur knapp neben einem Wort liegt. */
private const val LONG_NAME = 7

/** Gleiche Taste mit Umlaut, Akzent oder ß/s. */
private fun folded(a: Char, b: Char): Boolean = base(a) == base(b)

private fun base(c: Char): Char = when (c) {
    'ä', 'à', 'á', 'â' -> 'a'
    'ö', 'ò', 'ó', 'ô' -> 'o'
    'ü', 'ù', 'ú', 'û' -> 'u'
    'é', 'è', 'ê' -> 'e'
    'ß' -> 's'
    else -> c
}

private fun substitution(typed: Char, tap: Tap?, meant: Char): Float {
    if (typed == meant) return 0f
    if (typed == 'ß' && meant == 's') return SINGLE_S
    if (folded(typed, meant)) return FOLD
    val distance = KeyMap.distance(typed, tap, meant) ?: return FAR
    return if (distance > 1.8f) FAR else min(FAR, 0.3f + 0.35f * distance * distance)
}

data class Candidate(val word: String, val cost: Float, val frequency: Int, val completion: Int) {
    /** Kleiner ist besser. */
    val score: Float
        get() = cost * 3f - frequency / 255f * 3f + if (completion > 0) 0.7f + 0.08f * completion else 0f
}

/** Ein Vorschlag in der Leiste. [literal] = das Getippte selbst, [automatic] = ersetzt beim Leerzeichen. */
data class Suggestion(val word: String, val literal: Boolean = false, val automatic: Boolean = false)

data class WordRequest(
    val word: String,
    /** Ein Eintrag je Zeichen oder leer. */
    val taps: List<Tap?> = emptyList(),
    /** Das Wort steht am Satzanfang; sonst ist ein großer Anfangsbuchstabe Absicht (oft ein Name). */
    val sentenceStart: Boolean = false,
)

data class Analysis(val suggestions: List<Suggestion>, val correction: String?)

class Suggester(private val lexicons: List<Lexicon>) {

    fun analyze(request: WordRequest): Analysis {
        val word = request.word
        if (word.isEmpty() || word.length > MAX_WORD) return Analysis(emptyList(), null)
        val found = search(request)
        val correction = correction(request, found)
        val shown = LinkedHashSet<String>()
        correction?.let { shown += it }
        found.asSequence().sortedBy { it.score }.forEach { candidate ->
            if (shown.size < 2) {
                val cased = withCase(word, candidate.word)
                if (cased != word) shown += cased
            }
        }
        val suggestions = listOf(Suggestion(word, literal = true)) + shown.map { Suggestion(it, automatic = it == correction) }
        return Analysis(suggestions, correction)
    }

    /** Alle Wörter in erreichbarer Nähe und die häufigsten Vervollständigungen. */
    fun search(request: WordRequest): List<Candidate> {
        val typed = String(CharArray(request.word.length) { request.word[it].lowercaseChar() })
        val taps = request.taps.takeIf { it.size == typed.length }.orEmpty()
        val best = HashMap<String, Candidate>()
        fun offer(candidate: Candidate) {
            // Häufigkeit 0: bekannt, wird aber nie angeboten.
            if (candidate.frequency == 0) return
            val old = best[candidate.word]
            if (old == null || candidate.score < old.score) best[candidate.word] = candidate
        }
        lexicons.forEach { Walk(it, typed, taps, ::offer).run() }
        return best.values.toList()
    }

    private class Walk(
        private val lexicon: Lexicon,
        private val typed: String,
        private val taps: List<Tap?>,
        private val offer: (Candidate) -> Unit,
    ) {
        private val n = typed.length
        private val rows = Array(MAX_WORD + 4) { FloatArray(n + 1) }
        private val path = CharArray(MAX_WORD + 4)

        fun run() {
            for (i in 1..n) rows[0][i] = rows[0][i - 1] + INSERT
            visit(0, lexicon.size, 0, completed = false)
        }

        private fun visit(from: Int, to: Int, depth: Int, completed: Boolean) {
            val row = rows[depth]
            if (row[n] <= MAX_COST && depth > 0) {
                for (i in from until lexicon.endOfExact(from, to, depth)) {
                    offer(Candidate(lexicon.word(i), row[n], lexicon.frequency(i), 0))
                }
            }
            var done = completed
            // Der getippte Anfang passt (bis auf Umlaute): häufigste längere Wörter darunter.
            if (!done && n >= 2 && depth >= n - 1 && depth > 0 && row[n] <= 0.45f) {
                complete(from, to, depth, row[n])
                done = true
            }
            if (depth >= MAX_WORD || depth >= n + 2) return
            lexicon.children(from, to, depth) { c, start, end ->
                if (fill(depth + 1, c)) visit(start, end, depth + 1, done)
            }
        }

        /** Nächste Zeile der gewichteten Editierdistanz; false = hier unten ist nichts mehr zu holen. */
        private fun fill(depth: Int, c: Char): Boolean {
            path[depth - 1] = c
            val row = rows[depth]
            val above = rows[depth - 1]
            val omit = when {
                c == '\'' -> OMIT_APOSTROPHE
                depth >= 2 && path[depth - 2] == c -> OMIT_DOUBLE
                else -> OMIT
            }
            row[0] = above[0] + omit
            var lowest = row[0]
            for (i in 1..n) {
                val t = typed[i - 1]
                val first = if (i == 1 && depth == 1 && !folded(t, c)) FIRST_LETTER else 0f
                var cost = above[i - 1] + substitution(t, taps.getOrNull(i - 1), c) + first
                cost = min(cost, above[i] + omit)
                cost = min(cost, row[i - 1] + if (i >= 2 && typed[i - 2] == t) INSERT_DOUBLE else INSERT)
                if (i >= 2 && depth >= 2) {
                    val before = rows[depth - 2]
                    if (t == path[depth - 2] && typed[i - 2] == c && t != c) cost = min(cost, before[i - 2] + SWAP)
                }
                if (depth >= 2 && c == 's' && path[depth - 2] == 's' && t == 'ß') cost = min(cost, rows[depth - 2][i - 1] + SHARP_S)
                if (i >= 2 && c == 'ß' && t == 's' && typed[i - 2] == 's') cost = min(cost, above[i - 2] + SHARP_S)
                row[i] = cost
                lowest = min(lowest, cost)
            }
            return lowest <= MAX_COST
        }

        private fun complete(from: Int, to: Int, depth: Int, cost: Float) {
            val top = IntArray(3) { -1 }
            for (i in from until to) {
                if (lexicon.length(i) <= maxOf(n, depth) || lexicon.frequency(i) == 0) continue
                var index = i
                for (slot in top.indices) {
                    if (top[slot] < 0 || lexicon.frequency(index) > lexicon.frequency(top[slot])) {
                        val moved = top[slot]
                        top[slot] = index
                        if (moved < 0) break
                        index = moved
                    }
                }
            }
            top.filter { it >= 0 }.forEach {
                offer(Candidate(lexicon.word(it), cost, lexicon.frequency(it), lexicon.length(it) - n))
            }
        }
    }

    /** Ist das Wort in genau dieser oder anderer Schreibweise bekannt? */
    private fun spellings(word: String): List<Pair<String, Int>> = lexicons.flatMap { lexicon ->
        lexicon.entries(word).map { lexicon.word(it) to lexicon.frequency(it) }
    }

    /** Zusammengesetzte Wörter aus bekannten Teilen (mit Fugenlaut) werden nicht angetastet. */
    fun isCompound(word: String, parts: Int = 3): Boolean {
        val lower = word.lowercase()
        for (cut in 3..lower.length - 3) {
            val head = lower.substring(0, cut)
            if (!isPart(head)) continue
            for (joint in listOf("", "s", "es", "n", "en")) {
                if (!lower.startsWith(joint, cut)) continue
                val tail = lower.substring(cut + joint.length)
                if (tail.length >= 3 && (isPart(tail) || (parts > 2 && isCompound(tail, parts - 1)))) return true
            }
        }
        return false
    }

    private fun isPart(part: String): Boolean {
        val needed = if (part.length >= 4) 30 else 100
        return spellings(part).any { it.second >= needed }
    }

    /**
     * Wodurch das Getippte beim Leerzeichen ersetzt wird; null = stehen lassen. Im Zweifel stehen lassen:
     * bekannte Wörter, Namen (groß mitten im Satz), Mischschreibung, Zusammensetzungen, Unklares.
     */
    private fun correction(request: WordRequest, found: List<Candidate>): String? {
        val word = request.word
        if (word.length < 2 || word.any { !it.isLetter() && it != '\'' }) return null
        if (word.drop(1).any { it.isUpperCase() }) return null
        val known = spellings(word)
        if (known.isNotEmpty()) {
            if (known.any { it.first == word }) return null
            if (word[0].isUpperCase()) return null // Satzanfang oder Absicht
            // Nur großgeschrieben bekannt: Nomen. Seltene Einträge sind oft Namen oder Kürzel.
            if (known.any { it.first[0].isLowerCase() }) return null
            val noun = known.maxBy { it.second }
            return noun.first.takeIf { word.length >= 3 && noun.second >= 100 }
        }
        val capital = word[0].isUpperCase()
        if (capital && !request.sentenceStart) return null
        // Ohne Vokal ist es eher ein Kürzel.
        if (word.none { it.lowercaseChar() in VOWELS }) return null
        if (word.length >= 7 && isCompound(word)) return null
        val ranked = found.filter { it.completion == 0 }.sortedBy { it.score }
        val best = ranked.firstOrNull() ?: return null
        val typed = word.lowercase()
        val meant = best.word.lowercase()
        // Bewusst getippte Umlaute bleiben.
        if ("äöü".any { umlaut -> typed.count { it == umlaut } > meant.count { it == umlaut } }) return null
        // Angehängtes „s“ oder „e“ ist oft Umgangssprache (gibts, haste).
        if (typed.length == meant.length + 1 && typed.startsWith(meant) && typed.last() in "se" && typed.last() != meant.last()) return null
        // Nur Umlaute/ß fehlen: sicher genug, auch bei kurzen Wörtern.
        val onlyFold = best.cost <= 0.45f && sameLetters(word, best.word)
        val swapped = typed.length == meant.length && typed.toList().sorted() == meant.toList().sorted()
        // Kurze Wörter und große Anfänge (oft Namen) nur bei sehr naheliegenden Fehlern.
        if (!onlyFold) {
            if (typed.length <= 3 && !swapped && best.frequency < SHORT_FREQUENCY) return null
            if (typed.length == 4 && !swapped && best.frequency < FOUR_FREQUENCY) return null
            if (capital && typed.length < LONG_NAME && (typed.length != meant.length || best.frequency < CAPITAL_FREQUENCY)) return null
        }
        val limit = when {
            onlyFold -> 0.45f
            word.length <= 2 -> 0f
            word.length == 3 -> 0.8f
            word.length <= 6 -> 0.95f
            else -> 1.4f
        }
        if (best.cost > limit || best.frequency < if (onlyFold) 40 else 75) return null
        val second = ranked.getOrNull(1)
        if (second != null && !onlyFold && second.score - best.score < 0.4f && !second.word.equals(best.word, ignoreCase = true)) return null
        return withCase(word, best.word).takeIf { it != word }
    }

    private fun sameLetters(typed: String, meant: String): Boolean {
        fun plain(text: String) = text.lowercase().replace("ß", "ss").map(::base).joinToString("")
        return plain(typed) == plain(meant)
    }

    /** Wie wahrscheinlich ist welcher nächste Buchstabe nach [prefix]? null = Anfang unbekannt. */
    fun nextLetters(prefix: String): Map<Char, Float>? {
        val sums = HashMap<Char, Double>()
        var total = 0.0
        lexicons.forEach { lexicon ->
            val range = lexicon.range(prefix)
            if (range.isEmpty()) return@forEach
            lexicon.children(range.first, range.last + 1, prefix.length) { c, from, to ->
                val weight = lexicon.weight(from, to)
                sums[c] = (sums[c] ?: 0.0) + weight
                total += weight
            }
        }
        if (total <= 0.0) return null
        return sums.mapValues { (it.value / total).toFloat() }
    }
}

/** Groß/Klein des Getippten auf den Vorschlag übertragen; Nomen bleiben groß. */
fun withCase(typed: String, word: String): String = when {
    typed.length > 1 && typed.all { !it.isLowerCase() } && typed.any { it.isUpperCase() } -> word.uppercase().replace("SS", if ('ß' in word) "ẞ" else "SS")
    typed.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercaseChar() }
    else -> word
}
