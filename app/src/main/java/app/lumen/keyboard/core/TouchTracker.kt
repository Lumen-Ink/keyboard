package app.lumen.keyboard.core

/** Ein abrollender Daumen auf der Leertaste ist in dieser Zeit noch kein Wischen. */
private const val SWIPE_ARM_MS = 130L

/**
 * Verfolgt alle Finger. Beim schnellen Schreiben liegt der nächste oft schon, bevor der vorige weg ist:
 * Dann wird der vorige sofort geschrieben, damit nichts verloren geht und die Reihenfolge stimmt.
 * Ergebnisse sind die auszuführenden Aktionen. Zeitgeber (langes Drücken, Wiederholen) stellt die Oberfläche.
 */
class TouchTracker(
    private val swipeStep: Float,
    /** Weg bis zum ersten Cursorschritt; darunter bleibt es ein Leerzeichen. */
    private val swipeStart: Float = swipeStep * 2,
) {

    class Touch internal constructor(key: Key, val downX: Float, internal var tap: Tap?) {
        var key: Key = key
            internal set
        /** Schon ausgeführt oder verbraucht – beim Loslassen passiert nichts mehr. */
        var done = false
            internal set
        /** Nicht null = Auswahlblase offen, Index der gewählten Alternative. */
        var choice: Int? = null
            internal set
        var swiped = false
            internal set
        internal var anchorX = downX
    }

    private val touches = LinkedHashMap<Long, Touch>()

    val active: Map<Long, Touch> get() = touches

    /** Schreibt, was bei liegenden Fingern noch aussteht. */
    fun flush(): List<KeyAction> = touches.values.flatMap { finish(it) }

    fun down(id: Long, key: Key, x: Float, tap: Tap? = null): List<KeyAction> {
        val actions = ArrayList<KeyAction>(flush())
        val touch = Touch(key, x, tap)
        touches[id] = touch
        // Löschen und Umschalten wirken sofort.
        if (key.action == KeyAction.Delete || key.action == KeyAction.Shift) {
            touch.done = true
            actions += key.action
        }
        return actions
    }

    /** Der Finger liegt lange genug. */
    fun longPress(id: Long): List<KeyAction> {
        val touch = touches[id] ?: return emptyList()
        if (touch.done || touch.swiped) return emptyList()
        if (touch.key.action == KeyAction.NextKeyboard) {
            touch.done = true
            return listOf(KeyAction.KeyboardPicker)
        }
        if (touch.key.alternatives.isNotEmpty()) touch.choice = 0
        return emptyList()
    }

    /** Löschtaste gehalten: noch einmal, solange sie liegt. */
    fun repeat(id: Long): List<KeyAction> =
        if (touches[id]?.key?.action == KeyAction.Delete) listOf(KeyAction.Delete) else emptyList()

    fun choose(id: Long, index: Int) {
        val touch = touches[id] ?: return
        if (touch.choice != null) touch.choice = index.coerceIn(0, touch.key.alternatives.lastIndex)
    }

    /** Der Finger ist auf eine andere Buchstabentaste geglitten; false = bleibt, wie er war. */
    fun retarget(id: Long, key: Key): Boolean {
        val touch = touches[id] ?: return false
        if (touch.done || touch.swiped || touch.choice != null || touch.key.action !is KeyAction.Type) return false
        touch.key = key
        touch.tap = null
        return true
    }

    /** Waagerechtes Wischen auf der Leertaste bewegt den Cursor – erst nach kurzem Liegen ([held] in ms). */
    fun move(id: Long, x: Float, held: Long = Long.MAX_VALUE): List<KeyAction> {
        val touch = touches[id] ?: return emptyList()
        if (touch.done || touch.key.action != KeyAction.Space) return emptyList()
        if (!touch.swiped && held < SWIPE_ARM_MS) return emptyList()
        // Der erste Schritt braucht etwas mehr Weg, damit ein normaler Tipp nicht als Wischen zählt.
        val threshold = if (touch.swiped) swipeStep else swipeStart
        val distance = x - touch.anchorX
        if (kotlin.math.abs(distance) < threshold) return emptyList()
        val steps = if (touch.swiped) (distance / swipeStep).toInt() else if (distance > 0) 1 else -1
        touch.anchorX = if (touch.swiped) touch.anchorX + steps * swipeStep else x
        touch.swiped = true
        return listOf(KeyAction.MoveCursor(steps))
    }

    fun up(id: Long): List<KeyAction> {
        val touch = touches.remove(id) ?: return emptyList()
        return finish(touch)
    }

    fun cancel(id: Long) {
        touches.remove(id)
    }

    fun clear() = touches.clear()

    private fun finish(touch: Touch): List<KeyAction> {
        if (touch.done || touch.swiped) return emptyList()
        touch.done = true
        val choice = touch.choice
        touch.choice = null
        if (choice != null) return listOf(KeyAction.Type(touch.key.alternatives[choice]))
        val action = touch.key.action
        return listOf(if (action is KeyAction.Type && touch.tap != null) action.copy(tap = touch.tap) else action)
    }
}
