package app.lumen.keyboard.core

/*
 * Verlauf der Zwischenablage: die einzige Stelle, an der Lumen Inhalte speichert (siehe docs/FUNKTIONEN.md).
 * Reine Regeln, mit Tests.
 */

/** Standard aus: Kopiertes kann ein Passwort sein. Wer den Verlauf will, schaltet ihn ein. */
const val CLIPBOARD_DEFAULT = false

data class ClipItem(val id: Long, val text: String, val time: Long)

/** Dauerhafte Ablage; Tests nutzen eine im Speicher. */
interface ClipStorage {
    fun load(): List<ClipItem>
    fun save(items: List<ClipItem>)
}

class ClipboardHistory(
    private val storage: ClipStorage,
    private val maxItems: Int = 20,
    private val maxLength: Int = 5_000,
    private val lifetimeMs: Long = 60 * 60_000L,
) {
    /**
     * Neuer Inhalt in der Zwischenablage.
     * @param secret Passwortfeld, Inkognito oder als sensibel markiert: dann wird nichts aufgenommen.
     * @return ob gespeichert wurde.
     */
    fun add(text: String, now: Long, secret: Boolean, enabled: Boolean): Boolean {
        if (secret || !enabled || text.isBlank() || text.length > maxLength) return false
        val rest = items(now).filterNot { it.text == text }
        val id = maxOf(now, (rest.maxOfOrNull { it.id } ?: 0L) + 1)
        storage.save((listOf(ClipItem(id, text, now)) + rest).take(maxItems))
        return true
    }

    /** Neueste zuerst; Abgelaufenes wird dabei gelöscht. */
    fun items(now: Long): List<ClipItem> {
        val all = storage.load()
        val valid = all.filter { now - it.time in 0 until lifetimeMs }.take(maxItems)
        if (valid.size != all.size) storage.save(valid)
        return valid
    }

    fun remove(id: Long) = storage.save(storage.load().filterNot { it.id == id })

    fun clear() = storage.save(emptyList())
}
