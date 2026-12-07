package app.lumen.keyboard.ui

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.KeyboardTab
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardCapslock
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lumen.keyboard.BottomGap
import app.lumen.keyboard.KeyHeight
import app.lumen.keyboard.core.EnterKind
import app.lumen.keyboard.core.Field
import app.lumen.keyboard.core.Key
import app.lumen.keyboard.core.KeyAction
import app.lumen.keyboard.core.KeyRect
import app.lumen.keyboard.core.KeyTimer
import app.lumen.keyboard.core.KeyboardState
import app.lumen.keyboard.core.OneHanded
import app.lumen.keyboard.core.Page
import app.lumen.keyboard.core.Panel
import app.lumen.keyboard.core.ReleaseSignal
import app.lumen.keyboard.core.ShiftState
import app.lumen.keyboard.core.TouchSession
import app.lumen.keyboard.core.TouchTracker
import app.lumen.keyboard.core.Hit
import app.lumen.keyboard.core.TOUCH_OFFSET
import app.lumen.keyboard.core.pickKey
import app.lumen.keyboard.core.slideTarget
import androidx.compose.ui.geometry.Offset
import app.lumen.keyboard.core.keyboardRows
import app.lumen.keyboard.core.placeKeys
import app.lumen.keyboard.core.popupIndex
import app.lumen.keyboard.core.popupLeft
import app.lumen.keyboard.theme.LumenColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private val OptionWidth = 40.dp

/** Was die Vorschau bzw. Auswahlblase gerade zeigt. */
private data class Bubble(val rect: KeyRect, val key: Key, val choice: Int?)

/**
 * Die ganze Tastatur: Werkzeugleiste, Tasten oder ein Bereich (Menü, Zwischenablage, Cursor), Einhandmodus
 * und der Abstand nach unten. Entschieden wird alles in core/ (siehe docs/API.md, docs/FUNKTIONEN.md).
 *
 * Ein Tastendruck setzt nicht die ganze Tastatur neu zusammen: Der Druckzustand wird je Taste geführt,
 * die Blase hat ihren eigenen Zustand, und die Tasten ändern sich erst mit Seite oder Umschalten.
 */
@Composable
fun KeyboardScreen(
    state: StateFlow<KeyboardState>,
    onAction: (KeyAction) -> Unit,
    onTouchDown: () -> Unit,
    theme: LumenColors,
    keyHeight: KeyHeight = KeyHeight.NORMAL,
    bottomGap: BottomGap = BottomGap.NORMAL,
    release: ReleaseSignal = remember { ReleaseSignal() },
    nextLetters: () -> Map<Char, Float>? = { null },
    longPressMs: Long = 400L,
) {
    val keyboard by state.collectAsStateWithLifecycle()
    val dark = isSystemInDarkTheme()
    val colors = remember(theme, dark) { palette(theme, dark) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Quer ist wenig Höhe da: flachere Tasten, damit die App darüber sichtbar bleibt.
    val rowHeight = if (landscape) maxOf(38, keyHeight.dp - 18).dp else keyHeight.dp.dp
    // Werkzeugleiste; zugleich der Platz für Vorschau und Auswahlblase der obersten Zeile.
    val headHeight = if (landscape) 46.dp else 58.dp

    val shifted = keyboard.shift != ShiftState.OFF
    // keyboard.rows baut bei jedem Zugriff neue Listen; nur neu, wenn sich die Belegung wirklich ändert.
    val rows = remember(keyboard.page, keyboard.field, shifted, keyboard.offerSwitch) {
        keyboardRows(keyboard.page, keyboard.field, shifted, keyboard.offerSwitch)
    }
    val density = LocalDensity.current
    val sides = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    val navigation = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    // Manche Hersteller melden unten weniger, als ihre Symbole brauchen: hochkant nie unter den Mindestabstand.
    val below = if (landscape) navigation else maxOf(navigation, bottomGap.dp.dp)

    Box(
        Modifier.fillMaxWidth().background(colors.background)
            // Kante zur App darüber: Hintergrund und App können dieselbe Farbe haben.
            .drawBehind { drawRect(colors.text, size = Size(size.width, 1.6.dp.toPx())) }
            .windowInsetsPadding(sides)
    ) {
        val oneHanded = keyboard.oneHanded
        // Ränder und der Abstand unten gehören zum Berührbereich der Tasten, gezeichnet bleiben sie frei.
        val edge = 3.dp
        val foot = below + 4.dp
        if (oneHanded != OneHanded.OFF) {
            OneHandedSide(
                oneHanded, colors, onAction,
                Modifier.align(if (oneHanded == OneHanded.LEFT) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = edge).padding(bottom = foot),
            )
        }
        BoxWithConstraints(
            Modifier
                .align(if (oneHanded == OneHanded.LEFT) Alignment.BottomStart else Alignment.BottomEnd)
                .fillMaxWidth(if (oneHanded == OneHanded.OFF) 1f else 0.84f)
                .height(headHeight + rowHeight * maxOf(4, rows.size) + foot)
        ) {
            val width = constraints.maxWidth.toFloat()
            val rowPx = with(density) { rowHeight.toPx() }
            val headPx = with(density) { headHeight.toPx() }
            val optionPx = with(density) { OptionWidth.toPx() }
            val edgePx = with(density) { edge.toPx() }
            fun place(keys: List<List<Key>>) = placeKeys(keys, width - 2 * edgePx, rowPx)
                .map { it.copy(left = it.left + edgePx, right = it.right + edgePx) }
            val rects = remember(rows, width, rowPx) { place(rows) }
            val slackPx = with(density) { 8.dp.toPx() }
            val reachPx = with(density) { 20.dp.toPx() }
            val next by rememberUpdatedState(nextLetters)
            val longPressNow by rememberUpdatedState(longPressMs)
            // Aufsetzpunkt und -zeit je Finger.
            val starts = remember { HashMap<Long, Pair<Offset, Long>>() }
            val act by rememberUpdatedState(onAction)
            val touched by rememberUpdatedState(onTouchDown)
            val tracker = remember { with(density) { TouchTracker(9.dp.toPx(), 28.dp.toPx()) } }
            val scope = rememberCoroutineScope()
            // Wo jeder Finger aufgesetzt hat; bleibt gültig, auch wenn sich dabei die Beschriftung ändert.
            val origins = remember { LinkedHashMap<Long, KeyRect>() }
            val presses = remember { HashMap<Pair<Float, Float>, MutableState<Boolean>>() }
            fun pressState(rect: KeyRect) = presses.getOrPut(rect.left to rect.top) { mutableStateOf(false) }
            val bubble = remember { mutableStateOf<Bubble?>(null) }

            fun sync() {
                origins.keys.retainAll(tracker.active.keys)
                starts.keys.retainAll(tracker.active.keys)
                val down = origins.values.mapTo(HashSet()) { it.left to it.top }
                presses.forEach { (at, pressed) -> pressed.value = at in down }
                val last = tracker.active.entries.lastOrNull()
                bubble.value = last?.let { (id, touch) -> origins[id]?.let { Bubble(it, touch.key, touch.choice) } }
            }

            val session = remember {
                val timer = KeyTimer { delayMs, task ->
                    val job = scope.launch {
                        delay(delayMs)
                        task()
                    }
                    val cancel: () -> Unit = { job.cancel() }
                    cancel
                }
                TouchSession(tracker, timer, { act(it) }, ::sync, { longPressNow })
            }
            DisposableEffect(release, session) {
                val stop = release.listen(session::releaseAll)
                onDispose {
                    stop()
                    session.releaseAll()
                }
            }

            if (keyboard.panel == Panel.NONE) {
                Box(
                    Modifier.fillMaxSize().pointerInput(width, headPx, rowPx) {
                        try {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { change ->
                                        val id = change.id.value
                                        val x = change.position.x
                                        when {
                                            change.changedToDown() -> {
                                                // Lücken in der Werkzeugleiste tippen keine Taste.
                                                // Knapp über der obersten Zeile zählt noch zu ihr; Knöpfe der Leiste liegen darüber.
                                                if (change.position.y < headPx - slackPx) return@forEach
                                                var found: Hit? = null
                                                // Aus dem aktuellen Zustand treffen, nicht aus dem zuletzt gezeichneten.
                                                val rect = session.down(id, x, tap = { found?.tap }, hit = {
                                                    val adapt = state.value.typing.adaptTouch
                                                    val offset = adapt && state.value.field.offsetsTouch
                                                    found = pickKey(
                                                        place(state.value.rows), x, change.position.y - headPx,
                                                        if (offset) TOUCH_OFFSET else 0f, if (adapt) next() else null, reachPx,
                                                    )
                                                    found?.rect
                                                })
                                                starts[id] = change.position to change.uptimeMillis
                                                if (rect != null) {
                                                    touched()
                                                    origins[id] = rect
                                                    pressState(rect)
                                                }
                                                sync()
                                            }
                                            change.changedToUp() -> {
                                                session.up(id)
                                                sync()
                                            }
                                            // Weg ohne Loslassen: Android hat abgebrochen (Compose meldet das als verbrauchtes "up").
                                            !change.pressed -> {
                                                session.cancel(id)
                                                sync()
                                            }
                                            else -> {
                                                val touch = tracker.active[id] ?: return@forEach
                                                val rect = origins[id]
                                                if (touch.choice != null && rect != null) {
                                                    val count = touch.key.alternatives.size
                                                    val left = popupLeft(rect, optionPx, count, width)
                                                    tracker.choose(id, popupIndex(x, touch.downX, left, optionPx, count))
                                                } else {
                                                    val start = starts[id]
                                                    if (start != null && rect != null) {
                                                        val target = slideTarget(
                                                            place(state.value.rows), rect, start.first.x, start.first.y - headPx,
                                                            x, change.position.y - headPx,
                                                        )
                                                        if (target != null && session.slide(id, target.key)) {
                                                            origins[id] = target
                                                            pressState(target)
                                                        }
                                                    }
                                                    session.move(id, x, change.uptimeMillis - (start?.second ?: 0L))
                                                }
                                                sync()
                                            }
                                        }
                                        change.consume()
                                    }
                                }
                            }
                        } finally {
                            // Neustart (z. B. Drehen mit Finger darauf) oder Ende: nichts darf weiterlaufen.
                            session.releaseAll()
                        }
                    }
                ) {
                    rects.forEach { rect ->
                        val action = rect.key.action
                        KeyCap(
                            rect, colors,
                            shift = if (action == KeyAction.Shift) keyboard.shift else ShiftState.OFF,
                            field = if (action == KeyAction.Enter) keyboard.field else null,
                            space = if (action == KeyAction.Space) {
                                if (keyboard.incognitoActive) "inkognito" else colors.wordmark
                            } else {
                                ""
                            },
                            pressed = pressState(rect), top = headHeight,
                            onAction = onAction,
                        )
                    }
                }
            } else {
                PanelArea(keyboard, colors, onAction, Modifier.padding(top = headHeight, start = edge, end = edge, bottom = foot).fillMaxWidth().fillMaxHeight())
            }
            Toolbar(
                keyboard.panel, keyboard.incognitoActive, keyboard.oneHanded, keyboard.voiceAvailable,
                colors, onAction, Modifier.padding(horizontal = edge).fillMaxWidth().height(headHeight),
                keyboard.suggestions,
            )
            if (keyboard.panel == Panel.NONE) BubbleLayer(bubble, keyboard.showPreview, colors, optionPx, width, headPx)
        }
    }
}

/** Vorschau (nie im Passwortfeld) bzw. Auswahlblase (immer, sonst kann man nicht wählen). */
@Composable
private fun BubbleLayer(bubble: State<Bubble?>, preview: Boolean, colors: Palette, optionPx: Float, width: Float, headPx: Float) {
    val current = bubble.value ?: return
    val typed = current.key.action as? KeyAction.Type ?: return
    val choice = current.choice
    if (choice == null && !preview) return
    val options = if (choice != null) current.key.alternatives else listOf(typed.text)
    val left = popupLeft(current.rect, optionPx, options.size, width)
    val height = with(LocalDensity.current) { headPx.toDp() }
    val ink = inkOn(colors.accent)
    Row(
        Modifier
            .offset { IntOffset(left.toInt(), current.rect.top.toInt()) }
            .background(colors.accent, RoundedCornerShape(18.dp))
            .border(1.6.dp, Lumen.Ink, RoundedCornerShape(18.dp))
    ) {
        options.forEachIndexed { i, option ->
            val selected = choice == i
            Box(
                Modifier.size(OptionWidth, height).padding(3.dp)
                    .background(if (selected) Lumen.Ink else Color.Transparent, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    option,
                    style = TextStyle(color = if (selected) Lumen.Cream else ink, fontSize = if (option.length > 2) 13.sp else 22.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun KeyCap(
    rect: KeyRect,
    colors: Palette,
    shift: ShiftState,
    field: Field?,
    space: String,
    pressed: State<Boolean>,
    top: Dp,
    onAction: (KeyAction) -> Unit,
) {
    val density = LocalDensity.current
    val key = rect.key
    val action = key.action
    val letter = action is KeyAction.Type || action == KeyAction.Space
    val active = action == KeyAction.Shift && shift != ShiftState.OFF
    val fill = when {
        action == KeyAction.Enter -> colors.enter
        active -> colors.active
        action == KeyAction.Shift -> colors.shift
        letter -> colors.letter
        else -> colors.function
    }
    val ink = when {
        active -> colors.activeInk
        letter -> colors.letterInk
        else -> inkOn(fill)
    }
    val line = if (letter) colors.letterLine else if (colors.dark) Color.Transparent else Lumen.Ink
    // Umschalten, Löschen und Eingabe sind breite, ganz runde Pillen.
    val pill = action == KeyAction.Shift || action == KeyAction.Delete || action == KeyAction.Enter
    val shape = RoundedCornerShape(if (pill) 50 else 34)
    val description = description(key, shift, field)
    with(density) {
        Box(
            Modifier
                .offset { IntOffset(rect.left.toInt(), (top.toPx() + rect.top).toInt()) }
                .width((rect.right - rect.left).toDp())
                .height((rect.bottom - rect.top).toDp())
                .padding(horizontal = 2.5.dp, vertical = 3.5.dp)
                // Druck ohne Ripple: Skalierung und Abdunklung lesen den Zustand erst beim Zeichnen.
                .graphicsLayer { val s = if (pressed.value) 0.93f else 1f; scaleX = s; scaleY = s }
                .background(fill, shape)
                .border(1.5.dp, line, shape)
                .drawWithContent {
                    drawContent()
                    if (pressed.value) drawRoundRect(ink.copy(alpha = 0.22f), cornerRadius = CornerRadius(size.minDimension * if (pill) 0.5f else 0.34f))
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = description
                    role = Role.Button
                    // TalkBack tippt nicht über den Zeiger-Empfänger, sondern über diese Aktionen.
                    onClick { onAction(action); true }
                    if (action == KeyAction.NextKeyboard) onLongClick { onAction(KeyAction.KeyboardPicker); true }
                    if (key.alternatives.isNotEmpty()) {
                        customActions = key.alternatives.map { alternative ->
                            CustomAccessibilityAction(alternative) { onAction(KeyAction.Type(alternative)); true }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (key.hint.isNotEmpty()) {
                BasicText(
                    key.hint,
                    Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 5.dp),
                    TextStyle(color = ink.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
            val icon = icon(key, shift, field)
            when {
                icon != null -> Image(icon, contentDescription = null, modifier = Modifier.size(24.dp), colorFilter = ColorFilter.tint(ink))
                action == KeyAction.Space -> BasicText(
                    space, style = TextStyle(fontFamily = Lumen.Heavy, color = ink.copy(alpha = 0.7f), fontSize = 13.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                else -> {
                    val label = if (action == KeyAction.Enter) field?.enterLabel.orEmpty() else key.label
                    val small = label.length > 1 && action !is KeyAction.Type
                    BasicText(
                        label,
                        Modifier.padding(top = if (key.hint.isNotEmpty()) 6.dp else 0.dp),
                        TextStyle(
                            color = ink, textAlign = TextAlign.Center,
                            fontFamily = if (small) Lumen.Heavy else null,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (small) 13.sp else 22.sp,
                        ),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun icon(key: Key, shift: ShiftState, field: Field?): ImageVector? = when (val action = key.action) {
    KeyAction.Delete -> Icons.Rounded.Close
    KeyAction.Shift -> when (shift) {
        ShiftState.OFF -> Icons.Rounded.KeyboardArrowUp
        ShiftState.ONCE -> Icons.Rounded.KeyboardDoubleArrowUp
        ShiftState.LOCKED -> Icons.Rounded.KeyboardCapslock
    }
    KeyAction.NextKeyboard, KeyAction.KeyboardPicker -> Icons.Rounded.Language
    // Einfarbiges Symbol statt des bunten Zeichens aus der Belegung.
    is KeyAction.Show -> if (action.page == Page.EMOJI) Icons.Rounded.Mood else null
    KeyAction.Enter -> when (field?.enter) {
        EnterKind.SEARCH -> Icons.Rounded.Search
        EnterKind.SEND -> Icons.AutoMirrored.Rounded.Send
        EnterKind.DONE -> Icons.Rounded.Check
        EnterKind.GO -> Icons.AutoMirrored.Rounded.ArrowForward
        EnterKind.NEXT -> Icons.AutoMirrored.Rounded.KeyboardTab
        EnterKind.PREVIOUS -> Icons.AutoMirrored.Rounded.ArrowBack
        EnterKind.CUSTOM -> null
        EnterKind.NEWLINE, null -> Icons.AutoMirrored.Rounded.KeyboardReturn
    }
    else -> null
}

private fun description(key: Key, shift: ShiftState, field: Field?): String = when (val action = key.action) {
    KeyAction.Delete -> "Löschen"
    KeyAction.Shift -> when (shift) {
        ShiftState.OFF -> "Umschalten"
        ShiftState.ONCE -> "Umschalten an"
        ShiftState.LOCKED -> "Feststelltaste an"
    }
    KeyAction.Enter -> when (field?.enter) {
        EnterKind.SEARCH -> "Suchen"
        EnterKind.SEND -> "Senden"
        EnterKind.DONE -> "Fertig"
        EnterKind.GO -> "Los"
        EnterKind.NEXT -> "Weiter"
        EnterKind.PREVIOUS -> "Zurück"
        EnterKind.CUSTOM -> field.enterLabel ?: "Eingabe"
        EnterKind.NEWLINE, null -> "Neue Zeile"
    }
    KeyAction.Space -> "Leertaste"
    KeyAction.NextKeyboard -> "Nächste Tastatur"
    KeyAction.KeyboardPicker -> "Tastatur wählen"
    is KeyAction.Show -> when (action.page) {
        Page.EMOJI -> "Emoji"
        Page.LETTERS -> "Buchstaben"
        Page.SYMBOLS -> "Zahlen und Zeichen"
        Page.SYMBOLS_MORE -> "Weitere Zeichen"
        Page.NUMBER, Page.PHONE -> "Zahlen"
    }
    else -> key.label
}
