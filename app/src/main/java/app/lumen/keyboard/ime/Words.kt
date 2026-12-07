package app.lumen.keyboard.ime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import app.lumen.keyboard.core.Lexicon
import app.lumen.keyboard.core.SourceInfo
import app.lumen.keyboard.core.Suggester
import app.lumen.keyboard.core.TypingEngine
import java.util.concurrent.Executors

/** Lädt die Wortlisten aus den Assets und rechnet auf einem eigenen Thread. Nichts davon verlässt das Gerät. */
class Words(private val context: Context, private val loaded: () -> Unit) {
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
            task.run()
        }, "lumen-words")
    }
    private val handler = Handler(Looper.getMainLooper())
    private var english: Boolean? = null
    @Volatile
    private var closed = false

    val engine = TypingEngine(
        background = { task -> if (!closed) worker.execute { runCatching(task) } },
        main = { task -> handler.post { if (!closed) task() } },
    )

    /** Lädt beim ersten Mal und wenn sich die Sprachwahl ändert; bis dahin ist die Tastatur normal benutzbar. */
    fun load(withEnglish: Boolean) {
        if (english == withEnglish || closed) return
        english = withEnglish
        worker.execute {
            // Ein kaputtes Asset darf die Tastatur nicht beenden: dann eben ohne Wörter.
            val search = runCatching {
                val german = read(SourceInfo("aosp-de", "de", "Apache-2.0"), "lexicon/de.bin")
                val extra = if (withEnglish) listOf(read(SourceInfo("aosp-en", "en", "Apache-2.0"), "lexicon/en.bin")) else emptyList()
                Suggester(listOf(german) + extra)
            }.getOrNull()
            engine.suggester = search
            handler.post { if (!closed) loaded() }
        }
    }

    private fun read(info: SourceInfo, path: String) = context.assets.open(path).use { Lexicon.read(info, it.buffered()) }

    fun close() {
        closed = true
        engine.suggester = null
        worker.shutdownNow()
    }
}
