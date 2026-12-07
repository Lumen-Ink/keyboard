package app.lumen.keyboard.ime

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import app.lumen.keyboard.core.ClipboardHistory
import app.lumen.keyboard.core.FieldCommand
import app.lumen.keyboard.core.KeyAction
import app.lumen.keyboard.core.OneHanded
import app.lumen.keyboard.ui.SetupActivity
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.lumen.keyboard.BottomGap
import app.lumen.keyboard.KeyHeight
import app.lumen.keyboard.KeyboardSettings
import app.lumen.keyboard.LongPress
import app.lumen.keyboard.core.Editor
import app.lumen.keyboard.core.Field
import app.lumen.keyboard.core.KeyboardController
import app.lumen.keyboard.core.ReleaseSignal
import app.lumen.keyboard.ui.KeyboardScreen

/**
 * Die Tastatur. Ein InputMethodService ist keine Activity, deshalb bringt er für Compose eigene
 * Lifecycle-, ViewModelStore- und SavedState-Besitzer mit. Nichts Getipptes wird gespeichert oder protokolliert.
 */
class LumenKeyboardService : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private val clipboard by lazy { ClipboardHistory(ClipFile(this)) }

    private val words by lazy { Words(applicationContext) { controller.selectionChanged() } }

    private val controller: KeyboardController by lazy { KeyboardController(object : Editor {
        private val connection get() = currentInputConnection

        override fun textBefore(max: Int): CharSequence? = connection?.getTextBeforeCursor(max, 0)
        override fun textAfter(max: Int): CharSequence? = connection?.getTextAfterCursor(max, 0)
        override fun selectedText(): CharSequence? = connection?.getSelectedText(0)
        override fun commit(text: String) {
            connection?.commitText(text, 1)
        }
        override fun deleteBefore(length: Int) {
            connection?.deleteSurroundingText(length, 0)
        }
        override fun replaceBefore(length: Int, text: String) {
            val target = connection ?: return
            target.beginBatchEdit()
            // Eine laufende Hervorhebung fremder Eingabe (WebViews) vorher abschließen.
            target.finishComposingText()
            target.deleteSurroundingText(length, 0)
            target.commitText(text, 1)
            target.endBatchEdit()
        }
        override fun sendKey(keyCode: Int, meta: Int) {
            if (meta == 0) return sendDownUpKeyEvents(keyCode)
            val time = SystemClock.uptimeMillis()
            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach {
                connection?.sendKeyEvent(KeyEvent(time, time, it, keyCode, 0, meta))
            }
        }
        override fun fieldCommand(command: FieldCommand) {
            connection?.performContextMenuAction(
                when (command) {
                    FieldCommand.SELECT_ALL -> android.R.id.selectAll
                    FieldCommand.COPY -> android.R.id.copy
                    FieldCommand.CUT -> android.R.id.cut
                    FieldCommand.PASTE -> android.R.id.paste
                }
            )
        }
        override fun openSettings() {
            startActivity(Intent(this@LumenKeyboardService, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        override fun switchToVoice() = VoiceInput.switch(this@LumenKeyboardService)
        override fun saveOneHanded(side: OneHanded) {
            KeyboardSettings.setOneHanded(this@LumenKeyboardService, side)
        }
        override fun saveClipboardEnabled(on: Boolean) {
            KeyboardSettings.setClipboard(this@LumenKeyboardService, on)
        }
        override fun now(): Long = System.currentTimeMillis()
        override fun deviceLocked(): Boolean = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        override fun performAction(action: Int) {
            connection?.performEditorAction(action)
        }
        override fun nextKeyboard() {
            if (Build.VERSION.SDK_INT >= 28) switchToNextInputMethod(false)
        }
        override fun showKeyboardPicker() {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }
    }, clipboard, words.engine) }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        val manager = getSystemService(ClipboardManager::class.java)
        // Zuerst nur die Beschreibung: Gesperrtes oder Sensibles wird nicht gelesen.
        val description = manager.primaryClipDescription ?: return@OnPrimaryClipChangedListener
        val sensitive = description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
        if (!controller.recordsClipboard(sensitive)) return@OnPrimaryClipChangedListener
        val text = manager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        if (text != null) controller.clipboardChanged(text, sensitive)
    }

    private val release = ReleaseSignal()
    /** Theme-Auswahl und Brücke; angewendet werden die Farben von der Oberfläche (docs/THEMES.md). */
    internal val themes by lazy { SharedThemes.of(this) }
    private var themesStarted = false

    private fun watchThemes(on: Boolean) {
        if (on == themesStarted) return
        themesStarted = on
        if (on) themes.start() else themes.stop()
    }

    private var haptics = true
    /** Aussehen aus den Einstellungen; beim nächsten Öffnen der Tastatur neu gelesen. */
    private var bottomGap by mutableStateOf(BottomGap.NORMAL)
    private var keyHeight by mutableStateOf(KeyHeight.NORMAL)
    private var longPress by mutableStateOf(LongPress.NORMAL)

    override fun onCreate() {
        super.onCreate()
        savedState.performRestore(null)
        configure()
        words.load(KeyboardSettings.english(this))
        getSystemService(ClipboardManager::class.java).addPrimaryClipChangedListener(clipListener)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onCreateInputView(): View {
        // Der Recomposer von Compose sucht die Besitzer an der Wurzel des Fensters.
        window?.window?.decorView?.let { attachOwners(it) }
        return ComposeView(this).also { view ->
            attachOwners(view)
            view.setContent {
                val theme by themes.state.collectAsState()
                val systemDark = isSystemInDarkTheme()
                // Symbole der Navigationsleiste unter der Tastatur passend zum Grund.
                SideEffect { matchNavigationBar(theme.colors.darkStack ?: systemDark) }
                KeyboardScreen(
                    state = controller.state,
                    onAction = { controller.handle(it, SystemClock.uptimeMillis()) },
                    onTouchDown = { if (haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) },
                    theme = theme.colors,
                    keyHeight = keyHeight,
                    bottomGap = bottomGap,
                    release = release,
                    nextLetters = { controller.nextLetters },
                    longPressMs = longPress.ms,
                )
            }
        }
    }

    private fun attachOwners(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
    }

    private fun configure() =
        controller.configure(KeyboardSettings.oneHanded(this), KeyboardSettings.clipboard(this), VoiceInput.available(this))

    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        super.onStartInput(info, restarting)
        controller.inputStarted(Field.of(info.inputType, info.imeOptions))
        controller.expireClips()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        watchThemes(false) // bei neuem Feld neu lesen
        watchThemes(true)
        if (!restarting) release.fire() // kein Finger und kein Löschen aus dem vorigen Feld mitnehmen
        haptics = KeyboardSettings.haptics(this)
        bottomGap = KeyboardSettings.bottomGap(this)
        keyHeight = KeyboardSettings.keyHeight(this)
        longPress = KeyboardSettings.longPress(this)
        words.load(KeyboardSettings.english(this))
        val offerSwitch = Build.VERSION.SDK_INT >= 28 && shouldOfferSwitchingToNextInputMethod()
        configure()
        controller.start(Field.of(info.inputType, info.imeOptions, info.actionLabel?.toString(), info.actionId), offerSwitch, info.initialSelStart, info.initialSelEnd)
        controller.configureTyping(KeyboardSettings.typing(this))
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        controller.selectionChanged(newSelStart, newSelEnd)
    }

    private fun matchNavigationBar(dark: Boolean) {
        val keyboardWindow = window?.window ?: return
        WindowCompat.getInsetsController(keyboardWindow, keyboardWindow.decorView).isAppearanceLightNavigationBars = !dark
    }

    /** Auch quer keine Vollbild-Eingabe: Die App bleibt sichtbar. */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onWindowShown() {
        super.onWindowShown()
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        release.fire()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        controller.inputFinished()
        super.onFinishInput()
    }

    override fun onWindowHidden() {
        watchThemes(false)
        release.fire()
        super.onWindowHidden()
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }

    override fun onDestroy() {
        watchThemes(false)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        getSystemService(ClipboardManager::class.java).removePrimaryClipChangedListener(clipListener)
        viewModelStore.clear()
        words.close()
        super.onDestroy()
    }
}
