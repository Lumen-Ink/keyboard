package app.lumen.keyboard.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FirstPage
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material.icons.rounded.LastPage
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.keyboard.core.EditAction
import app.lumen.keyboard.core.KeyAction
import app.lumen.keyboard.core.KeyboardState
import app.lumen.keyboard.core.OneHanded
import app.lumen.keyboard.core.Panel
import app.lumen.keyboard.core.Suggestion
import androidx.compose.foundation.layout.RowScope
import app.lumen.keyboard.core.ToolAction

/* Werkzeugleiste, Bereiche (Menü, Zwischenablage, Cursor) und der Rand im Einhandmodus. */

/** Menü rund links, Aktionen in einer Pille, Mikrofon rund rechts. */
@Composable
internal fun Toolbar(
    panel: Panel,
    incognito: Boolean,
    oneHanded: OneHanded,
    voiceAvailable: Boolean,
    colors: Palette,
    onAction: (KeyAction) -> Unit,
    modifier: Modifier,
    suggestions: List<Suggestion> = emptyList(),
) {
    fun use(tool: ToolAction) = onAction(KeyAction.Tool(tool))
    Row(modifier.padding(vertical = 6.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        val open = panel != Panel.NONE
        Round(
            if (open) Icons.AutoMirrored.Rounded.ArrowBack else Icons.Rounded.GridView,
            if (open) "Zurück zur Tastatur" else "Menü",
            colors.menu, colors,
        ) { if (open) onAction(KeyAction.ClosePanel) else use(ToolAction.MENU) }
        Spacer(Modifier.width(6.dp))
        Row(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50)).background(colors.well).padding(horizontal = 4.dp)) {
            // Während eines Worts stehen hier die Vorschläge; alle Werkzeuge bleiben über das Menü links erreichbar.
            if (!open && suggestions.isNotEmpty()) {
                Suggestions(suggestions, colors, onAction)
                return@Row
            }
            val tools = listOf(ToolAction.CLIPBOARD, ToolAction.EMOJI, ToolAction.CURSOR, ToolAction.ONE_HANDED, ToolAction.INCOGNITO, ToolAction.SETTINGS)
            tools.forEach { tool ->
                val on = when (tool) {
                    ToolAction.CLIPBOARD -> panel == Panel.CLIPBOARD
                    ToolAction.CURSOR -> panel == Panel.EDIT
                    ToolAction.ONE_HANDED -> oneHanded != OneHanded.OFF
                    ToolAction.INCOGNITO -> incognito
                    else -> false
                }
                Box(
                    Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp)
                        .semantics {
                            contentDescription = toolTitle(tool)
                            selected = on
                        }
                        .pressable { use(tool) }
                        .clip(RoundedCornerShape(50)).background(if (on) colors.active else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) { Symbol(toolIcon(tool), if (on) colors.activeInk else colors.text, 22) }
            }
        }
        Spacer(Modifier.width(6.dp))
        Round(
            Icons.Rounded.Mic, if (voiceAvailable) "Spracheingabe" else "Keine Spracheingabe vorhanden",
            colors.mic, colors, enabled = voiceAvailable,
        ) { use(ToolAction.VOICE) }
    }
}

@Composable
internal fun PanelArea(state: KeyboardState, colors: Palette, onAction: (KeyAction) -> Unit, modifier: Modifier) {
    Box(modifier.padding(horizontal = 2.dp, vertical = 4.dp)) {
        when (state.panel) {
            Panel.MENU -> Menu(state, colors, onAction)
            Panel.CLIPBOARD -> Clipboard(state, colors, onAction)
            Panel.EDIT -> Cursor(state.selecting, colors, onAction)
            Panel.NONE -> Unit
        }
    }
}

/** Kacheln in den Plattenfarben des Themes. */
@Composable
private fun Menu(state: KeyboardState, colors: Palette, onAction: (KeyAction) -> Unit) {
    val tools = ToolAction.entries.filter { it != ToolAction.MENU }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.chunked(3).forEachIndexed { line, row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { i, tool ->
                    val plate = colors.plates[(line * 3 + i) % colors.plates.size]
                    val enabled = tool != ToolAction.VOICE || state.voiceAvailable
                    val note = when (tool) {
                        ToolAction.ONE_HANDED -> when (state.oneHanded) {
                            OneHanded.OFF -> "aus"
                            OneHanded.RIGHT -> "rechts"
                            OneHanded.LEFT -> "links"
                        }
                        ToolAction.INCOGNITO -> if (state.incognitoActive) "an" else "aus"
                        ToolAction.VOICE -> if (state.voiceAvailable) "" else "nicht vorhanden"
                        else -> ""
                    }
                    Tile(toolIcon(tool), toolTitle(tool), note, plate, enabled, Modifier.weight(1f).fillMaxHeight()) { onAction(KeyAction.Tool(tool)) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Clipboard(state: KeyboardState, colors: Palette, onAction: (KeyAction) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Wide(if (state.clipboardEnabled) "Verlauf: an" else "Verlauf: aus", colors, Modifier.weight(1f), on = state.clipboardEnabled) {
                onAction(KeyAction.ClipboardEnabled(!state.clipboardEnabled))
            }
            Wide("Alles löschen", colors, Modifier.weight(1f)) { onAction(KeyAction.ClearClips) }
        }
        if (state.clips.isEmpty()) {
            val why = when {
                state.clipsLocked -> "Gerät gesperrt: Der Verlauf ist nicht verfügbar."
                !state.clipboardEnabled -> "Der Verlauf ist aus."
                state.incognitoActive -> "Im Inkognito wird nichts aufgenommen."
                else -> "Noch nichts kopiert."
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Label("$why\nEinträge bleiben höchstens eine Stunde und nur auf diesem Gerät.", colors.text.copy(alpha = 0.75f), center = true)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(state.clips, key = { it.id }) { clip ->
                    Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier.weight(1f).fillMaxHeight().pressable { onAction(KeyAction.PasteClip(clip.id)) }
                                .clip(RoundedCornerShape(18.dp)).background(colors.letter)
                                .border(1.5.dp, colors.letterLine, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) { Label(clip.text.take(200), colors.letterInk, lines = 2) }
                        Round(Icons.Rounded.Close, "Eintrag löschen", colors.function, colors) { onAction(KeyAction.RemoveClip(clip.id)) }
                    }
                }
            }
        }
    }
}

/** Cursor bewegen, markieren, kopieren und einfügen. */
@Composable
private fun Cursor(selecting: Boolean, colors: Palette, onAction: (KeyAction) -> Unit) {
    @Composable
    fun androidx.compose.foundation.layout.RowScope.Edit(action: EditAction, icon: ImageVector?, label: String, plate: Color, on: Boolean = false) {
        val fill = if (on) colors.active else plate
        val ink = if (on) colors.activeInk else if (plate == colors.letter) colors.letterInk else inkOn(plate)
        Column(
            Modifier.weight(1f).fillMaxHeight()
                .semantics {
                    contentDescription = label
                    selected = on
                }
                .pressable { onAction(KeyAction.Edit(action)) }
                .clip(RoundedCornerShape(18.dp)).background(fill)
                .border(1.5.dp, if (plate == colors.letter) colors.letterLine else Color.Transparent, RoundedCornerShape(18.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (icon != null) Symbol(icon, ink, 22)
            Label(label, ink, small = true)
        }
    }

    @Composable
    fun androidx.compose.foundation.layout.ColumnScope.Line(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Line {
            Edit(EditAction.WORD_LEFT, Icons.Rounded.KeyboardDoubleArrowLeft, "Wort", colors.letter)
            Edit(EditAction.UP, Icons.Rounded.KeyboardArrowUp, "Hoch", colors.letter)
            Edit(EditAction.WORD_RIGHT, Icons.Rounded.KeyboardDoubleArrowRight, "Wort", colors.letter)
            Edit(EditAction.SELECT_ALL, Icons.Rounded.SelectAll, "Alles", colors.function)
        }
        Line {
            Edit(EditAction.LEFT, Icons.Rounded.KeyboardArrowLeft, "Links", colors.letter)
            Edit(EditAction.SELECT, Icons.Rounded.TextFields, "Markieren", colors.shift, on = selecting)
            Edit(EditAction.RIGHT, Icons.Rounded.KeyboardArrowRight, "Rechts", colors.letter)
            Edit(EditAction.COPY, Icons.Rounded.ContentCopy, "Kopieren", colors.function)
        }
        Line {
            Edit(EditAction.START, Icons.Rounded.FirstPage, "Anfang", colors.letter)
            Edit(EditAction.DOWN, Icons.Rounded.KeyboardArrowDown, "Runter", colors.letter)
            Edit(EditAction.END, Icons.Rounded.LastPage, "Ende", colors.letter)
            Edit(EditAction.CUT, Icons.Rounded.ContentCut, "Schneiden", colors.function)
        }
        Line {
            Wide("Tastatur", colors, Modifier.weight(1f).fillMaxHeight()) { onAction(KeyAction.ClosePanel) }
            Wide("Löschen", colors, Modifier.weight(1f).fillMaxHeight()) { onAction(KeyAction.Delete) }
            Edit(EditAction.PASTE, Icons.Rounded.ContentPaste, "Einfügen", colors.enter)
        }
    }
}

/** Freier Rand im Einhandmodus: Seite wechseln bzw. wieder volle Breite. */
@Composable
internal fun OneHandedSide(side: OneHanded, colors: Palette, onAction: (KeyAction) -> Unit, modifier: Modifier) {
    // Feste Höhe: Ohne sie füllt der runde Knopf das ganze Fenster.
    Box(modifier.fillMaxWidth(0.16f).height(52.dp), contentAlignment = Alignment.Center) {
        val right = side == OneHanded.RIGHT
        Round(
            if (right) Icons.Rounded.SwapHoriz else Icons.Rounded.OpenInFull,
            if (right) "Tastatur nach links" else "Einhandmodus aus",
            colors.shift, colors,
        ) { onAction(KeyAction.Tool(ToolAction.ONE_HANDED)) }
    }
}

/** Links das Getippte, in der Mitte der beste Vorschlag, rechts der zweite. */
@Composable
private fun RowScope.Suggestions(list: List<Suggestion>, colors: Palette, onAction: (KeyAction) -> Unit) {
    for (index in 0 until 3) {
        val suggestion = list.getOrNull(index)
        if (suggestion == null) {
            Spacer(Modifier.weight(1f))
            continue
        }
        val shown = if (suggestion.literal) "„${suggestion.word}“" else suggestion.word
        val description = when {
            suggestion.literal -> "So lassen: ${suggestion.word}"
            suggestion.automatic -> "Korrektur beim Leerzeichen: ${suggestion.word}"
            else -> "Vorschlag: ${suggestion.word}"
        }
        Box(
            Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp, horizontal = 1.dp)
                .semantics { contentDescription = description }
                .pressable { onAction(KeyAction.Pick(index)) }
                .clip(RoundedCornerShape(50)).background(if (suggestion.automatic) colors.active else Color.Transparent)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                shown,
                style = TextStyle(
                    color = if (suggestion.automatic) colors.activeInk else colors.text, fontSize = 15.sp,
                    fontWeight = if (suggestion.literal) FontWeight.Medium else FontWeight.Bold, textAlign = TextAlign.Center,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------- Bausteine ----------

@Composable
private fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    return graphicsLayer { val s = if (pressed) 0.93f else 1f; scaleX = s; scaleY = s }
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

@Composable
private fun Symbol(icon: ImageVector, color: Color, size: Int) =
    Image(icon, contentDescription = null, modifier = Modifier.size(size.dp), colorFilter = ColorFilter.tint(color))

@Composable
private fun Label(text: String, color: Color, small: Boolean = false, center: Boolean = false, lines: Int = 3) = BasicText(
    text,
    style = TextStyle(
        color = color, fontSize = if (small) 11.sp else 14.sp, fontWeight = FontWeight.Bold,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
    ),
    maxLines = if (small) 1 else lines,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun Round(icon: ImageVector, description: String, fill: Color, colors: Palette, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)
            .semantics { contentDescription = description }
            .pressable(enabled, onClick)
            .clip(CircleShape).background(if (enabled) fill else colors.well)
            .border(1.5.dp, if (colors.dark) Color.Transparent else Lumen.Ink, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Symbol(icon, if (enabled) inkOn(fill) else colors.text.copy(alpha = 0.45f), 22) }
}

@Composable
private fun Tile(icon: ImageVector, title: String, note: String, plate: Color, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink = inkOn(plate)
    Column(
        modifier.graphicsLayer { alpha = if (enabled) 1f else 0.5f }.pressable(enabled, onClick)
            .clip(RoundedCornerShape(22.dp)).background(plate).border(1.5.dp, Lumen.Ink, RoundedCornerShape(22.dp)).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Symbol(icon, ink, 24)
        Label(title, ink, small = true)
        if (note.isNotEmpty()) Label(note, ink.copy(alpha = 0.75f), small = true)
    }
}

@Composable
private fun Wide(text: String, colors: Palette, modifier: Modifier, on: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).semantics { selected = on }.pressable(onClick = onClick)
            .clip(RoundedCornerShape(50)).background(if (on) colors.active else colors.well)
            .border(1.5.dp, colors.text.copy(alpha = 0.5f), RoundedCornerShape(50)),
        contentAlignment = Alignment.Center,
    ) { Label(text, if (on) colors.activeInk else colors.text, center = true, lines = 1) }
}

private fun toolTitle(tool: ToolAction) = when (tool) {
    ToolAction.MENU -> "Menü"
    ToolAction.CLIPBOARD -> "Zwischenablage"
    ToolAction.EMOJI -> "Emoji"
    ToolAction.CURSOR -> "Cursor"
    ToolAction.ONE_HANDED -> "Einhand"
    ToolAction.INCOGNITO -> "Inkognito"
    ToolAction.SETTINGS -> "Einstellungen"
    ToolAction.VOICE -> "Mikrofon"
}

private fun toolIcon(tool: ToolAction) = when (tool) {
    ToolAction.MENU -> Icons.Rounded.GridView
    ToolAction.CLIPBOARD -> Icons.Rounded.ContentPaste
    ToolAction.EMOJI -> Icons.Rounded.Mood
    ToolAction.CURSOR -> Icons.Rounded.SwapHoriz
    ToolAction.ONE_HANDED -> Icons.Rounded.PictureInPictureAlt
    ToolAction.INCOGNITO -> Icons.Rounded.VisibilityOff
    ToolAction.SETTINGS -> Icons.Rounded.Settings
    ToolAction.VOICE -> Icons.Rounded.Mic
}
