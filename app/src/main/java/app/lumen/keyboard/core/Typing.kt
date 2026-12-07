package app.lumen.keyboard.core

/** Getrennt abschaltbar. */
data class TypingOptions(val suggestions: Boolean = true, val autocorrect: Boolean = true, val adaptTouch: Boolean = true)

/**
 * Verbindet die Eingabelogik mit der Suche. [background] rechnet abseits des Oberflächen-Threads,
 * [main] liefert dort wieder ab. Bis die Wörter geladen sind, passiert einfach nichts.
 */
class TypingEngine(private val background: (() -> Unit) -> Unit, private val main: (() -> Unit) -> Unit) {
    @Volatile
    var suggester: Suggester? = null

    /** Nur die jüngste Anzeige-Anfrage wird noch gerechnet. */
    @Volatile
    private var latest = 0

    fun suggest(request: WordRequest, done: (Analysis) -> Unit) {
        val number = ++latest
        run(request, { number == latest }, done)
    }

    /** Für die Korrektur eines abgeschlossenen Worts: wird immer gerechnet. */
    fun check(request: WordRequest, done: (Analysis) -> Unit) = run(request, { true }, done)

    private fun run(request: WordRequest, wanted: () -> Boolean, done: (Analysis) -> Unit) {
        val search = suggester ?: return
        background {
            if (wanted()) {
                val result = search.analyze(request)
                main { done(result) }
            }
        }
    }

    /** Läuft beim Antippen mit: nur ein paar binäre Suchen, keine Kandidatensuche. */
    fun nextLetters(prefix: String): Map<Char, Float>? = suggester?.nextLetters(prefix)
}
