package app.lumen.keyboard.ime

import android.inputmethodservice.InputMethodService
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype

/** Spracheingabe nur als Wechsel zu einer vorhandenen Eingabemethode – Lumen nimmt selbst nichts auf. */
internal object VoiceInput {
    private fun find(service: InputMethodService): Pair<InputMethodInfo, InputMethodSubtype>? {
        val manager = service.getSystemService(InputMethodManager::class.java)
        manager.enabledInputMethodList.filter { it.packageName != service.packageName }.forEach { method ->
            val voice = manager.getEnabledInputMethodSubtypeList(method, true).firstOrNull { it.mode == "voice" }
            if (voice != null) return method to voice
        }
        return null
    }

    fun available(service: InputMethodService): Boolean = runCatching { find(service) != null }.getOrDefault(false)

    fun switch(service: InputMethodService) {
        runCatching { find(service)?.let { (method, subtype) -> service.switchInputMethod(method.id, subtype) } }
    }
}
