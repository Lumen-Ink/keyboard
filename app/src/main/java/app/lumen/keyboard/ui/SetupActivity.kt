package app.lumen.keyboard.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.keyboard.BottomGap
import app.lumen.keyboard.KeyHeight
import app.lumen.keyboard.KeyboardSettings
import app.lumen.keyboard.LongPress
import app.lumen.keyboard.core.TypingOptions
import app.lumen.keyboard.R
import app.lumen.keyboard.ime.SharedThemes
import app.lumen.keyboard.theme.BridgeStatus
import app.lumen.keyboard.theme.LumenCatalog
import app.lumen.keyboard.theme.LumenColors
import app.lumen.keyboard.theme.ThemeState
import java.time.LocalDate

/** Einrichtung: öffnet nur Androids Einstellungen und die Tastaturauswahl, ändert selbst nichts am System. */
class SetupActivity : ComponentActivity() {

    /** Nach Rückkehr (auch aus der Auswahlliste) Zustand neu lesen. */
    private var focus by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge() // Symbole der Systemleisten folgen Hell/Dunkel
        setContent { Setup(focus) }
    }

    override fun onStart() {
        super.onStart()
        SharedThemes.of(this).start()
    }

    override fun onStop() {
        SharedThemes.of(this).stop()
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) focus++
    }
}

private fun Context.keyboardEnabled(): Boolean =
    getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName }

private fun Context.keyboardSelected(): Boolean =
    Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true

@Composable
private fun Setup(focus: Int) {
    val context = LocalContext.current
    val themes = remember { SharedThemes.of(context) }
    val theme by themes.state.collectAsState()
    val colors = palette(theme.colors, isSystemInDarkTheme())
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val bars = WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = !colors.dark
        bars.isAppearanceLightNavigationBars = !colors.dark
    }
    var licenses by rememberSaveable { mutableStateOf(false) }
    val screen = Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(horizontal = 16.dp)

    if (licenses) {
        BackHandler { licenses = false }
        Licenses(colors, screen) { licenses = false }
        return
    }

    val enabled = remember(focus) { context.keyboardEnabled() }
    val selected = remember(focus) { context.keyboardSelected() }
    var haptics by remember { mutableStateOf(KeyboardSettings.haptics(context)) }
    var height by remember { mutableStateOf(KeyboardSettings.keyHeight(context)) }
    var gap by remember { mutableStateOf(KeyboardSettings.bottomGap(context)) }
    var typing by remember { mutableStateOf(KeyboardSettings.typing(context)) }
    var english by remember { mutableStateOf(KeyboardSettings.english(context)) }
    var longPress by remember { mutableStateOf(KeyboardSettings.longPress(context)) }
    val onOff = listOf(stringResource(R.string.on), stringResource(R.string.off))
    fun change(options: TypingOptions) {
        typing = options
        KeyboardSettings.setTyping(context, options)
    }

    Column(
        screen.imePadding().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(colors.accent).padding(20.dp)) {
            Text(colors.wordmark.uppercase() + " · TASTATUR", Lumen.Ink, labelStyle)
            Text(stringResource(R.string.headline), Lumen.Ink, TextStyle(fontFamily = Lumen.Heavy, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-1.4).sp))
            Text(stringResource(R.string.privacy), Lumen.Ink, bodyStyle)
        }

        Step("1", stringResource(if (enabled) R.string.step_enabled else R.string.step_enable), enabled, colors.function) {
            context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        Step("2", stringResource(if (selected) R.string.step_selected else R.string.step_select), selected, colors.enter) {
            context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }

        Heading(stringResource(R.string.try_out), colors)
        TestField(stringResource(R.string.test_text), KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), false)

        Heading(stringResource(R.string.suggestions), colors)
        Segments(onOff, if (typing.suggestions) 0 else 1, colors) { change(typing.copy(suggestions = it == 0)) }
        Heading(stringResource(R.string.autocorrect), colors)
        Segments(onOff, if (typing.autocorrect) 0 else 1, colors) { change(typing.copy(autocorrect = it == 0)) }
        Heading(stringResource(R.string.adapt_touch), colors)
        Segments(onOff, if (typing.adaptTouch) 0 else 1, colors) { change(typing.copy(adaptTouch = it == 0)) }
        Heading(stringResource(R.string.english), colors)
        Segments(onOff, if (english) 0 else 1, colors) {
            english = it == 0
            KeyboardSettings.setEnglish(context, english)
        }
        Heading(stringResource(R.string.long_press), colors)
        Segments(LongPress.entries.map { it.title }, longPress.ordinal, colors) {
            longPress = LongPress.entries[it]
            KeyboardSettings.setLongPress(context, longPress)
        }

        Heading(stringResource(R.string.look), colors)
        Themes(theme, colors, themes::select)
        Heading(stringResource(R.string.key_height), colors)
        Segments(KeyHeight.entries.map { it.title }, height.ordinal, colors) {
            height = KeyHeight.entries[it]
            KeyboardSettings.setKeyHeight(context, height)
        }
        Heading(stringResource(R.string.bottom_gap), colors)
        Segments(BottomGap.entries.map { it.title }, gap.ordinal, colors) {
            gap = BottomGap.entries[it]
            KeyboardSettings.setBottomGap(context, gap)
        }
        Heading(stringResource(R.string.haptics), colors)
        Segments(listOf(stringResource(R.string.on), stringResource(R.string.off)), if (haptics) 0 else 1, colors) {
            haptics = it == 0
            KeyboardSettings.setHaptics(context, haptics)
        }

        Heading(stringResource(R.string.more_fields), colors)
        TestField(stringResource(R.string.test_email), KeyboardOptions(keyboardType = KeyboardType.Email), true)
        TestField(stringResource(R.string.test_number), KeyboardOptions(keyboardType = KeyboardType.Number), true)
        TestField(stringResource(R.string.test_password), KeyboardOptions(keyboardType = KeyboardType.Password), true, secret = true)

        Spacer(Modifier.height(4.dp))
        Outline(stringResource(R.string.licenses), colors) { licenses = true }
    }
}

private val labelStyle = TextStyle(fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.3.sp)
private val bodyStyle = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp)
private val boldStyle = bodyStyle.copy(fontWeight = FontWeight.Bold)

@Composable
private fun Text(text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style.copy(color = color))

@Composable
private fun Symbol(icon: ImageVector, color: Color) =
    Image(icon, contentDescription = null, modifier = Modifier.size(22.dp), colorFilter = ColorFilter.tint(color))

/** Druck ohne Ripple: die Fläche gibt federnd nach. */
@Composable
private fun Modifier.pressable(role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    return graphicsLayer { val s = if (pressed) 0.96f else 1f; scaleX = s; scaleY = s }
        .clickable(interactionSource = source, indication = null, role = role, onClick = onClick)
}

@Composable
private fun Heading(text: String, colors: Palette) =
    Text(text.uppercase(), colors.text.copy(alpha = 0.65f), labelStyle, Modifier.padding(top = 8.dp, start = 4.dp))

@Composable
private fun Step(number: String, text: String, done: Boolean, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).clip(RoundedCornerShape(22.dp)).background(color)
            .border(1.6.dp, Lumen.Ink, RoundedCornerShape(22.dp)).heightIn(min = 72.dp).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Lumen.Ink), contentAlignment = Alignment.Center) {
            if (done) Symbol(Icons.Rounded.Check, color) else Text(number, color, TextStyle(fontFamily = Lumen.Heavy, fontSize = 18.sp))
        }
        Spacer(Modifier.width(14.dp))
        Text(text, Lumen.Ink, boldStyle, Modifier.weight(1f))
    }
}

/** „Wie im Launcher“, darunter die Farb- und Saison-Themes; jedes als drei Bänder. */
@Composable
private fun Themes(state: ThemeState, colors: Palette, onChoose: (String) -> Unit) {
    val available = state.bridge == BridgeStatus.AVAILABLE
    val following = available && state.selection == LumenCatalog.LAUNCHER
    // Ohne Brücke gilt die letzte eigene Wahl – die wird dann markiert.
    val chosen = if (following) null else state.colors.id
    val today = remember { LocalDate.now() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shape = RoundedCornerShape(20.dp)
        Row(
            Modifier.fillMaxWidth()
                .semantics {
                    selected = following
                    if (!available) disabled()
                }
                .then(if (available) Modifier.pressable(Role.RadioButton) { onChoose(LumenCatalog.LAUNCHER) } else Modifier)
                .border(if (following) 3.dp else 1.5.dp, colors.text.copy(alpha = if (following) 1f else 0.25f), shape)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.theme_launcher), colors.text.copy(alpha = if (available) 1f else 0.7f), boldStyle)
                val hint = when (state.bridge) {
                    BridgeStatus.AVAILABLE -> R.string.theme_launcher_hint
                    BridgeStatus.MISSING -> R.string.theme_launcher_missing
                    BridgeStatus.UNTRUSTED -> R.string.theme_launcher_untrusted
                }
                Text(stringResource(hint), colors.text.copy(alpha = 0.7f), TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
            }
            if (following) {
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(30.dp).clip(CircleShape).background(colors.text), contentAlignment = Alignment.Center) {
                    Symbol(Icons.Rounded.Check, colors.background)
                }
            }
        }
        ThemeGrid(LumenCatalog.colorThemes, chosen, colors, onChoose)
        Heading(stringResource(R.string.seasons), colors)
        ThemeGrid(LumenCatalog.seasons.map { LumenCatalog.own(it.id, today) }, chosen, colors, onChoose)
    }
}

@Composable
private fun ThemeGrid(list: List<LumenColors>, chosen: String?, colors: Palette, onChoose: (String) -> Unit) {
    list.chunked(3).forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { theme ->
                val on = theme.id == chosen
                val shape = RoundedCornerShape(18.dp)
                // Weihnachten heißt in der Auswahl immer so; die Stufe steht darunter.
                val season = theme.stage.isNotEmpty()
                Column(
                    Modifier.weight(1f).semantics { selected = on }.pressable(Role.RadioButton) { onChoose(theme.id) }
                        .border(if (on) 3.dp else 1.5.dp, if (on) colors.text else colors.text.copy(alpha = 0.25f), shape).padding(7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Column {
                            listOf(theme.top, theme.middle, theme.bottom).forEach { Box(Modifier.fillMaxWidth().height(14.dp).background(Color(it))) }
                        }
                        if (on) {
                            Box(Modifier.size(28.dp).clip(CircleShape).background(Lumen.Ink), contentAlignment = Alignment.Center) {
                                Symbol(Icons.Rounded.Check, Lumen.Cream)
                            }
                        }
                    }
                    val small = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(if (season) "Weihnachten" else theme.name, colors.text, small, Modifier.padding(top = 6.dp))
                    if (season) Text(theme.name, colors.text.copy(alpha = 0.7f), TextStyle(fontSize = 11.sp))
                }
            }
            repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Segments(options: List<String>, chosen: Int, colors: Palette, onChoose: (Int) -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Row(Modifier.fillMaxWidth().border(1.6.dp, colors.text, shape).padding(4.dp)) {
        options.forEachIndexed { i, option ->
            val on = i == chosen
            Box(
                Modifier.weight(1f).semantics { selected = on }.pressable(Role.RadioButton) { onChoose(i) }
                    .clip(shape).background(if (on) colors.text else Color.Transparent).heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) { Text(option, if (on) colors.background else colors.text, boldStyle) }
        }
    }
}

@Composable
private fun Outline(text: String, colors: Palette, icon: ImageVector? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).border(1.6.dp, colors.text, shape).heightIn(min = 52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Symbol(icon, colors.text)
            Spacer(Modifier.width(10.dp))
        }
        Text(text, colors.text, boldStyle)
    }
}

/** Zum Ausprobieren. Der Inhalt bleibt nur im Arbeitsspeicher. */
@Composable
private fun TestField(label: String, options: KeyboardOptions, single: Boolean, secret: Boolean = false) {
    var value by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value, { value = it },
        Modifier.fillMaxWidth().semantics { contentDescription = label }.clip(shape).background(Lumen.Cream)
            .border(1.5.dp, Lumen.Ink, shape).padding(14.dp),
        singleLine = single,
        keyboardOptions = options,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        textStyle = TextStyle(color = Lumen.Ink, fontSize = 18.sp),
        cursorBrush = SolidColor(Lumen.Ink),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(label, Lumen.Ink.copy(alpha = 0.55f), TextStyle(fontSize = 18.sp))
                inner()
            }
        },
    )
}

@Composable
private fun Licenses(colors: Palette, modifier: Modifier, onBack: () -> Unit) {
    val context = LocalContext.current
    val paragraphs = remember { context.assets.open("licenses.txt").bufferedReader().use { it.readText() }.split(Regex("\\r?\\n\\r?\\n")) }
    Column(modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Outline(stringResource(R.string.back), colors, Icons.AutoMirrored.Rounded.ArrowBack, onBack)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(paragraphs) { Text(it, colors.text, bodyStyle.copy(fontSize = 13.sp, lineHeight = 18.sp)) }
        }
    }
}
