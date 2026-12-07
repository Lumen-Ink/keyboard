package app.lumen.keyboard.core

/** Zeitgeber der Oberfläche: führt [task] nach [delayMs] aus; der Rückgabewert bricht ab. */
fun interface KeyTimer {
    fun after(delayMs: Long, task: () -> Unit): () -> Unit
}

/** Damit der Dienst alle Finger loslassen kann (neues Feld, Tastatur ausgeblendet) – sofort, nicht erst beim Zeichnen. */
class ReleaseSignal {
    private val listeners = LinkedHashSet<() -> Unit>()

    fun listen(listener: () -> Unit): () -> Unit {
        listeners += listener
        return { listeners -= listener }
    }

    fun fire() = listeners.toList().forEach { it() }
}

private const val REPEAT_START_MS = 400L
private const val REPEAT_MS = 55L

/**
 * Finger samt ihrer Zeitgeber (langes Drücken, Löschen wiederholen). Jeder Zeitgeber endet mit seinem
 * Finger: beim Loslassen, beim Abbruch durch Android und bei [releaseAll].
 */
class TouchSession(
    private val tracker: TouchTracker,
    private val timer: KeyTimer,
    private val perform: (KeyAction) -> Unit,
    /** Nach Änderungen, die ein Zeitgeber ausgelöst hat, und nach [releaseAll]. */
    private val changed: () -> Unit,
    private val longPressMs: () -> Long = { 400L },
) {
    private val timers = HashMap<Long, () -> Unit>()

    /**
     * Ein neuer Finger. Erst wird geschrieben, was noch aussteht; [hit] sucht die Taste danach – so gilt
     * schon die neue Belegung (Groß/Klein, Seite), auch wenn sie noch nicht gezeichnet ist.
     */
    fun down(id: Long, x: Float, hit: () -> KeyRect?, tap: () -> Tap? = { null }): KeyRect? {
        tracker.flush().forEach(perform)
        val rect = hit() ?: return null
        tracker.down(id, rect.key, x, tap()).forEach(perform)
        timers.remove(id)?.invoke()
        if (id in tracker.active) {
            if (rect.key.action == KeyAction.Delete) repeatLater(id, REPEAT_START_MS)
            else longPressLater(id)
        }
        return rect
    }

    private fun longPressLater(id: Long) {
        timers[id] = timer.after(longPressMs()) {
            tracker.longPress(id).forEach(perform)
            changed()
        }
    }

    /** Auf eine andere Buchstabentaste geglitten: Sie zählt, und langes Drücken beginnt von vorn. */
    fun slide(id: Long, key: Key): Boolean {
        if (!tracker.retarget(id, key)) return false
        timers.remove(id)?.invoke()
        longPressLater(id)
        return true
    }

    private fun repeatLater(id: Long, delayMs: Long) {
        timers[id] = timer.after(delayMs) {
            tracker.repeat(id).forEach(perform)
            // Beim Ausführen kann alles losgelassen worden sein.
            if (id in tracker.active) repeatLater(id, REPEAT_MS)
            changed()
        }
    }

    fun move(id: Long, x: Float, held: Long = Long.MAX_VALUE) = tracker.move(id, x, held).forEach(perform)

    fun up(id: Long) {
        timers.remove(id)?.invoke()
        tracker.up(id).forEach(perform)
    }

    /** Android hat die Berührung abgebrochen: nichts mehr schreiben. */
    fun cancel(id: Long) {
        timers.remove(id)?.invoke()
        tracker.cancel(id)
    }

    fun releaseAll() {
        timers.values.toList().forEach { it() }
        timers.clear()
        tracker.clear()
        changed()
    }
}
