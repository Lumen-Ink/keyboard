package app.lumen.keyboard.theme

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate

data class ThemeState(
    /** [LumenCatalog.LAUNCHER] oder die Kennung eines eigenen Themes. */
    val selection: String,
    val bridge: BridgeStatus,
    /** Das Theme, das jetzt gelten soll. */
    val colors: LumenColors,
)

/**
 * Auswahl und Brücke zum Lumen Launcher. Beobachtet nur zwischen [start] und [stop] (sichtbar bzw.
 * Tastatur offen) und liest beim Öffnen neu. Kein Dienst, kein Polling. Nur auf dem Hauptthread benutzen.
 *
 * @param initialSelection Auswahl aus der Zeit vor der Brücke; null = "Wie im Launcher".
 */
class ThemeRepository(context: Context, initialSelection: () -> String? = { null }) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("lumen_theme", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var reading: Job? = null
    private var users = 0
    private var observing = false

    private var selection: String
    private var ownChoice: String

    init {
        val before = initialSelection()
        selection = prefs.getString(SELECTION, null) ?: before ?: LumenCatalog.LAUNCHER
        ownChoice = prefs.getString(OWN, null) ?: before ?: LumenCatalog.DEFAULT_OWN
    }

    private var status = bridgeStatus()
    private var fresh: LumenColors? = null

    private val _state = MutableStateFlow(current())
    val state: StateFlow<ThemeState> = _state.asStateFlow()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    fun start() {
        users++
        status = bridgeStatus()
        if (!observing && status == BridgeStatus.AVAILABLE) {
            observing = runCatching { app.contentResolver.registerContentObserver(URI, false, observer) }.isSuccess
        }
        refresh()
    }

    fun stop() {
        if (users == 0 || --users > 0) return
        if (observing) app.contentResolver.unregisterContentObserver(observer)
        observing = false
    }

    fun select(id: String) {
        selection = id
        if (id != LumenCatalog.LAUNCHER) ownChoice = id
        prefs.edit().putString(SELECTION, selection).putString(OWN, ownChoice).apply()
        publish()
        refresh()
    }

    fun refresh() {
        reading?.cancel()
        reading = scope.launch {
            status = bridgeStatus()
            fresh = if (status == BridgeStatus.AVAILABLE) withContext(Dispatchers.IO) { read() } else null
            fresh?.let { prefs.edit().putString(CACHE, JSONObject(it.toRow()).toString()).apply() }
            publish()
        }
    }

    private fun publish() {
        _state.value = current()
    }

    private fun current() = ThemeState(selection, status, resolveTheme(selection, ownChoice, status, fresh, cached(), LocalDate.now()))

    private fun cached(): LumenColors? = runCatching {
        val json = JSONObject(prefs.getString(CACHE, null) ?: return null)
        parseLauncherTheme(json.keys().asSequence().associateWith { json.getString(it) })
    }.getOrNull()

    /** Nur ein gleich signierter Launcher, dem die Adresse wirklich gehört, wird gelesen. */
    private fun bridgeStatus(): BridgeStatus {
        val packages = app.packageManager
        val provider = packages.resolveContentProvider(AUTHORITY, 0) ?: return BridgeStatus.MISSING
        if (provider.packageName != LAUNCHER_PACKAGE) return BridgeStatus.UNTRUSTED
        return if (packages.checkSignatures(app.packageName, LAUNCHER_PACKAGE) == PackageManager.SIGNATURE_MATCH) {
            BridgeStatus.AVAILABLE
        } else {
            BridgeStatus.UNTRUSTED
        }
    }

    private fun read(): LumenColors? = runCatching {
        app.contentResolver.query(URI, null, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            parseLauncherTheme(cursor.columnNames.indices.associate { cursor.getColumnName(it) to cursor.getString(it) })
        }
    }.getOrNull()

    private companion object {
        const val LAUNCHER_PACKAGE = "app.lumen.launcher"
        const val AUTHORITY = "app.lumen.launcher.theme"
        val URI: Uri get() = Uri.parse("content://$AUTHORITY/current")
        const val SELECTION = "selection"
        const val OWN = "own"
        const val CACHE = "launcher_theme"
    }
}
