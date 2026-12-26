package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.WebPanel
import com.rembrowser.rembrowse.model.WebPanels

/** What the web panels' icons at the foot of the rail do. */
@Immutable
class RailPanelActions(
    /** The icon was clicked: its panel comes, or goes again. */
    val onToggle: (panelId: String) -> Unit,
    val onAdd: () -> Unit,
    /** The tab was let go on the icons: its page becomes a panel, too. */
    val onDropTab: (tabId: String) -> Unit,
    /** What an icon's menu does. */
    val options: WebPanelOptions,
    /** The page of a panel, read when its menu opens: the rail itself isn't told of every page. */
    val pageOf: (panelId: String) -> BrowserTab?
)

/** How many buttons the web panels and the extensions have at the foot of the rail. */
internal data class RailFoot(val panels: Int, val extensions: Int)

/**
 * The web panels at the foot of the rail: an icon for each, then the button to add one. When there
 * are more than [slots], the last of these lists the rest.
 */
@Composable
internal fun RailPanels(
    panels: WebPanels,
    sounds: Map<String, TabSound>,
    slots: Int,
    showTitles: Boolean,
    actions: RailPanelActions,
    dragState: TabDragState?,
    /** Whether the page of a tab dragged over them can become a panel. */
    takesTab: (tabId: String) -> Boolean,
    /** Given to the last button where that is the rail's last place (see TabRail). */
    lastFocus: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val fits = panels.buttons <= slots
    val shown = if (fits) panels.all else panels.all.take(slots - 1)
    val last = if (lastFocus != null) Modifier.focusRequester(lastFocus) else Modifier
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    if (dragState != null) PanelDropTarget(dragState, { place }, takesTab)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { place = it }
            .litWhile(MaterialTheme.colorScheme.primary) { dragState?.becomesPanel == true }
            .testTag("rail_panels"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        RailSeparator()
        shown.forEachIndexed { index, panel ->
            key(panel.id) {
                RailPanelItem(
                    panel = panel,
                    isShown = panel.id == panels.shownId,
                    isLoading = panels.pages[panel.id]?.isLoading == true,
                    news = panels.newsOf(panel.id),
                    sound = sounds[panel.id],
                    showTitle = showTitles,
                    actions = actions,
                    modifier = if (fits && !panels.hasRoom && index == shown.lastIndex) last else Modifier
                )
            }
        }
        if (!fits) {
            RailPanelsMenu(panels, panels.all.drop(shown.size), sounds, showTitles, actions, last)
        } else if (panels.hasRoom) {
            RailTile(
                label = "Add a panel",
                selected = false,
                highlighted = false,
                role = Role.Button,
                onClick = actions.onAdd,
                onOpenMenu = null,
                title = "Add a panel",
                showTitle = showTitles,
                titleTag = "rail_panel_add_title",
                modifier = last.testTag("rail_panel_add")
            ) {
                RailIcon(Icons.Outlined.LibraryAdd)
            }
        }
    }
}

@Composable
private fun RailPanelItem(
    panel: WebPanel,
    isShown: Boolean,
    isLoading: Boolean,
    news: Int?,
    sound: TabSound?,
    showTitle: Boolean,
    actions: RailPanelActions,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    var showMenu by remember { mutableStateOf(false) }
    Box {
        RailTile(
            label = panel.name,
            selected = isShown,
            highlighted = false,
            role = Role.Button,
            selectable = true,
            onClick = { actions.onToggle(panel.id) },
            onOpenMenu = { showMenu = true },
            stateDescription = stateOf(isShown, news, sound),
            title = panel.name,
            showTitle = showTitle,
            titleTag = "rail_panel_title_${panel.id}",
            modifier = modifier.testTag("rail_panel_${panel.id}")
        ) {
            if (isLoading) {
                RemLoadingIndicator(modifier = Modifier.size(24.dp))
            } else {
                SiteIcon(url = panel.address, title = panel.name, tint = if (isShown) colors.onSurface else colors.onSurfaceVariant)
            }
            if (sound != null) {
                // Where a tab has it
                TabSoundBadge(sound, Modifier.align(Alignment.TopEnd).padding(end = 2.dp, top = 2.dp).testTag("rail_panel_sound_${panel.id}"))
            }
            if (news != null) NewsBadge(news, Modifier.align(Alignment.BottomEnd).padding(end = 1.dp, bottom = 2.dp))
        }
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            WebPanelOptionItems(panel, actions.pageOf(panel.id), sound, actions.options, offersTab = true, onDismiss = { showMenu = false })
        }
    }
}

/** The last place of the panels when they have too few: a menu of the [rest]. */
@Composable
private fun RailPanelsMenu(
    panels: WebPanels,
    rest: List<WebPanel>,
    sounds: Map<String, TabSound>,
    showTitle: Boolean,
    actions: RailPanelActions,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val label = if (rest.size == panels.all.size) "Web panels" else "More web panels"
    val isShown = rest.any { it.id == panels.shownId }
    val news = rest.sumOf { panels.newsOf(it.id) ?: 0 }.takeIf { it > 0 }
    val sound = rest.firstNotNullOfOrNull { sounds[it.id] }
    Box {
        RailTile(
            label = label,
            selected = isShown,
            highlighted = showMenu,
            role = Role.Button,
            selectable = true,
            onClick = { showMenu = true },
            onOpenMenu = { showMenu = true },
            stateDescription = stateOf(isShown, news, sound),
            title = label,
            showTitle = showTitle,
            titleTag = "rail_panels_more_title",
            modifier = modifier.testTag("rail_panels_more")
        ) {
            RailIcon(WebPanelsIcon)
            if (sound != null) TabSoundBadge(sound, Modifier.align(Alignment.TopEnd).padding(end = 2.dp, top = 2.dp))
            if (news != null) NewsBadge(news, Modifier.align(Alignment.BottomEnd).padding(end = 1.dp, bottom = 2.dp))
        }
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            WebPanelMenuItems(
                panels = panels,
                listed = rest,
                sounds = sounds,
                onToggle = { id ->
                    showMenu = false
                    actions.onToggle(id)
                },
                onAdd = {
                    showMenu = false
                    actions.onAdd()
                }
            )
        }
    }
}

/** The sign for the web panels as a whole. */
internal val WebPanelsIcon = Icons.Outlined.SpaceDashboard

/** An icon for each, and the button to add one while there is room. */
internal val WebPanels.buttons: Int
    get() = if (all.isEmpty()) 0 else all.size + if (hasRoom) 1 else 0

/** How many new messages the page of panel [id] says it has. */
internal fun WebPanels.newsOf(id: String): Int? = pages[id]?.let { WebPanels.newIn(it.title) }

internal fun newsLabel(news: Int): String = "$news new"

/**
 * What a screen reader says of an icon after its name, or null for what it says by itself. That is
 * whether the panel is shown, which it leaves out of a button with a state of its own.
 */
private fun stateOf(isShown: Boolean, news: Int?, sound: TabSound?): String? {
    val signs = listOfNotNull(news?.let(::newsLabel), sound?.label)
    if (signs.isEmpty()) return null
    return (if (isShown) listOf("Selected") + signs else signs).joinToString()
}

@Composable
internal fun NewsBadge(news: Int, modifier: Modifier = Modifier) =
    ExtensionBadge(text = if (news > 99) "99+" else "$news", backgroundColor = null, textColor = null, modifier = modifier)

/** Tells [dragState] whether a tab is over the icons, whose [place] is this. */
@Composable
private fun PanelDropTarget(dragState: TabDragState, place: () -> LayoutCoordinates?, takesTab: (tabId: String) -> Boolean) {
    val takes by rememberUpdatedState(takesTab)
    DisposableEffect(dragState) {
        val zone = PanelDropZone(
            contains = { position ->
                val icons = place()?.takeIf { it.isAttached }
                icons != null && position.y - icons.positionInRoot().y in 0f..icons.size.height.toFloat()
            },
            takes = { takes(it) }
        )
        dragState.panelZone = zone
        onDispose { if (dragState.panelZone === zone) dragState.panelZone = null }
    }
}

/** As a pane is lit while a tab over it would land there. */
private fun Modifier.litWhile(color: Color, lit: () -> Boolean): Modifier = drawWithContent {
    drawContent()
    if (!lit()) return@drawWithContent
    val inset = 4.dp.toPx()
    val stroke = 2.dp.toPx()
    val corner = CornerRadius(12.dp.toPx())
    val area = Size(size.width - inset * 2, size.height)
    drawRoundRect(color.copy(alpha = 0.28f), Offset(inset, 0f), area, corner)
    drawRoundRect(color, Offset(inset, 0f), area, corner, style = Stroke(stroke))
}
