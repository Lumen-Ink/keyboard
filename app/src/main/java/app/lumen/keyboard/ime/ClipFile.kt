package app.lumen.keyboard.ime

import android.content.Context
import android.util.AtomicFile
import app.lumen.keyboard.core.ClipItem
import app.lumen.keyboard.core.ClipStorage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Der Verlauf liegt nur im App-Speicher, in noBackup (kein Cloud-Backup, kein Geräteumzug). */
class ClipFile(context: Context) : ClipStorage {
    private val file = File(context.noBackupFilesDir, "clipboard.json")
    private val atomic = AtomicFile(file)

    override fun load(): List<ClipItem> = runCatching {
        val array = JSONArray(atomic.readFully().decodeToString())
        (0 until array.length()).map { array.getJSONObject(it) }
            .map { ClipItem(it.getLong("id"), it.getString("text"), it.getLong("time")) }
    }.getOrDefault(emptyList())

    override fun save(items: List<ClipItem>) {
        if (items.isEmpty()) {
            atomic.delete()
            return
        }
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text).put("time", it.time)) }
        val out = runCatching { atomic.startWrite() }.getOrNull() ?: return
        runCatching {
            out.write(array.toString().toByteArray())
            atomic.finishWrite(out)
        }.onFailure { atomic.failWrite(out) }
    }
}
