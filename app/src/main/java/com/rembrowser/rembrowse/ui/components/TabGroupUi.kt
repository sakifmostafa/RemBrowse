package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.rembrowser.rembrowse.model.AccentColor
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroupColors
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabSlot
import com.rembrowser.rembrowse.model.WorkspaceRow
import com.rembrowser.rembrowse.ui.theme.tones

/** Stands for groups where one has no letter of its own, and for making one. */
internal val TabGroupIcon: ImageVector = Icons.Outlined.Layers

/**
 * What the headings, the menus and a drag on the rail do with groups. RemBrowseScreen's do it;
 * by default nothing happens, as in the pictures of the rail alone.
 */
@Stable
interface TabGroupActions {
    fun setCollapsed(groupId: String, collapsed: Boolean) {}

    /** Opens a start page as the last tab of the group. */
    fun openNewTab(groupId: String) {}

    /** Shows the dialog that makes, renames or recolours a group. */
    fun edit(edit: TabGroupEdit) {}
    fun add(tabId: String, groupId: String) {}
    fun remove(tabId: String) {}
    fun ungroup(groupId: String) {}
    fun closeTabs(groupId: String) {}
    fun moveTab(tabId: String, slot: TabSlot) {}
    fun moveGroup(groupId: String, beforeTabId: String?) {}

    /** One place down ([delta] 1) or up (-1), as a drag would, without one. */
    fun stepTab(tabId: String, delta: Int) {}
    fun stepGroup(groupId: String, delta: Int) {}

    companion object None : TabGroupActions
}

/** What the dialog about groups ([TabGroupEditor]) is open for. */
sealed interface TabGroupEdit {
    /** A new group, with the tab [tabId] in it. */
    data class New(val tabId: String) : TabGroupEdit
    data class Rename(val groupId: String) : TabGroupEdit
    data class Recolour(val groupId: String) : TabGroupEdit
}

// --- what a group is called ---

/** What a group's heading is called where its name is written out: private comes first, as in [tabTitle]. */
internal fun groupTitle(group: TabGroup, isPrivate: Boolean): String =
    if (isPrivate) "Private · ${group.displayName}" else group.displayName

/** What a group's heading is called to a screen reader: its name, that it is a group, and how many tabs it holds. */
internal fun groupLabel(group: TabGroup, tabCount: Int, isPrivate: Boolean): String {
    val kind = when {
        // "Blue group, 3 tabs": the word is in the name already
        group.name.isBlank() -> if (isPrivate) ", private" else ""
        isPrivate -> ", private group"
        else -> ", group"
    }
    return "${group.displayName}$kind, ${tabCountLabel(tabCount)}"
}

internal fun tabCountLabel(count: Int): String = if (count == 1) "1 tab" else "$count tabs"

/** What a tab in [group] is called to a screen reader: the line beside it, in words. */
internal fun groupedTabLabel(tab: BrowserTab, group: TabGroup?): String =
    if (group == null) tabLabel(tab) else "${tabLabel(tab)}, in ${group.displayName}"

// --- colours ---

/**
 * A group's colours: the accents' own tones (see Theme.kt), whichever accent the theme has, or
 * greys from the theme's roles. A group is never told by them alone: its heading has its letter and
 * its name, its tabs stand under the heading beside a line, and screen readers say the group.
 */
internal data class TabGroupTones(
    /** The line beside its tabs, the edge of its chip, and the chip of a group a tab is dragged to. */
    val line: Color,
    val onLine: Color,
    /** The chip's fill. Too close to the rail's own to be seen without the edge. */
    val container: Color,
    val onContainer: Color
)

internal fun tabGroupTones(colorKey: String?, scheme: ColorScheme): TabGroupTones {
    val accent = when (TabGroupColors.resolve(colorKey)) {
        "blue" -> AccentColor.BLUE
        "rose" -> AccentColor.ROSE
        "green" -> AccentColor.GREEN
        "purple" -> AccentColor.PURPLE
        "teal" -> AccentColor.TEAL
        else -> return TabGroupTones(
            line = scheme.onSurfaceVariant,
            onLine = scheme.surface,
            container = scheme.surfaceContainerHighest,
            onContainer = scheme.onSurface
        )
    }
    val tones = accent.tones()
    return if (scheme.isDark()) {
        TabGroupTones(tones.darkPrimary, Color(0xFF14161B), tones.darkContainer, tones.darkOnContainer)
    } else {
        TabGroupTones(tones.lightPrimary, Color.White, tones.lightContainer, tones.lightOnContainer)
    }
}

/**
 * A group's sign: the first letter of its name on its colour, or [TabGroupIcon] for one without a
 * name. Only a picture; what it stands on says the name.
 */
@Composable
internal fun TabGroupChip(group: TabGroup, modifier: Modifier = Modifier, size: Dp = 24.dp, lit: Boolean = false) {
    val tones = tabGroupTones(group.colorKey, MaterialTheme.colorScheme)
    val shape = MaterialTheme.shapes.small
    Box(
        modifier = modifier
            .size(size)
            .background(if (lit) tones.line else tones.container, shape)
            .border(1.dp, tones.line, shape),
        contentAlignment = Alignment.Center
    ) {
        TabGroupGlyph(group, if (lit) tones.onLine else tones.onContainer, MaterialTheme.typography.labelLarge)
    }
}

/** The letter or the icon on a group's chip. */
@Composable
internal fun TabGroupGlyph(group: TabGroup, color: Color, style: TextStyle) {
    val initial = group.initial
    if (initial == null) {
        Icon(TabGroupIcon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
    } else {
        Text(text = initial, style = glyphStyle(style.copy(fontWeight = FontWeight.SemiBold)), color = color, maxLines = 1)
    }
}

// --- menus ---

/**
 * Whether a menu shows what there is to choose from (groups, workspaces) in place of its own rows,
 * and whether it has just come back from that. Remember it inside the menu, so that it opens at its
 * start again.
 */
@Stable
internal class MenuChoiceState {
    var choosing by mutableStateOf(false)
        private set

    /** The keyboard goes back to the row it came from, once. */
    var cameBack = false
        private set

    fun choose() {
        choosing = true
    }

    fun back() {
        cameBack = true
        choosing = false
    }

    fun arrived() {
        cameBack = false
    }
}

/** The row of a menu that shows, in its place, what there is to choose from ([BackToMenuItem] leads back). */
@Composable
internal fun ChoicesMenuItem(label: String, menu: MenuChoiceState, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    if (menu.cameBack) {
        LaunchedEffect(Unit) {
            focus.requestFocus()
            menu.arrived()
        }
    }
    RemMenuItem(
        text = { Text(label) },
        trailingIcon = { MenuRowIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight) },
        onClick = menu::choose,
        modifier = modifier.focusRequester(focus)
    )
}

/** The first row of what there is to choose from: its name, and the way back to the menu. */
@Composable
internal fun BackToMenuItem(label: String, menu: MenuChoiceState, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    // The row that was selected is gone, and the keyboard with it
    LaunchedEffect(Unit) { focus.requestFocus() }
    RemMenuItem(
        text = { Text(label) },
        leadingIcon = { MenuRowIcon(Icons.AutoMirrored.Outlined.ArrowBack) },
        onClick = menu::back,
        modifier = modifier
            .focusRequester(focus)
            .semantics { contentDescription = "$label, back to the menu" }
    )
}

/** What moves to a place in a group: said of a loose tab as adding it, of one in a group as moving it. */
private fun toGroupLabel(inGroup: Boolean): String = if (inGroup) "Move to group" else "Add to group"

/**
 * The rows of a tab's menu about groups: into one ([choices], shown by [TabGroupChoices], or a new
 * one straight away when there is no other) and out of the one it is in.
 */
@Composable
internal fun TabGroupMenuItems(
    tab: BrowserTab,
    choices: List<TabGroup>,
    menu: MenuChoiceState,
    actions: TabGroupActions,
    onDismiss: () -> Unit
) {
    val inGroup = tab.groupId != null
    if (choices.isEmpty()) {
        NewGroupMenuItem(tab, text = if (inGroup) "Move to new group…" else "Add to new group…", actions = actions, onDismiss = onDismiss)
    } else {
        ChoicesMenuItem(toGroupLabel(inGroup), menu, Modifier.testTag("tab_menu_to_group"))
    }
    if (inGroup) {
        RemMenuItem(
            text = { Text("Remove from group") },
            onClick = {
                onDismiss()
                actions.remove(tab.id)
            },
            modifier = Modifier.testTag("tab_menu_remove_from_group")
        )
    }
}

/** In place of a tab's menu: a way back to it, a new group, and the groups there are ([choices]). */
@Composable
internal fun TabGroupChoices(
    tab: BrowserTab,
    choices: List<TabGroup>,
    /** How many tabs a group holds. */
    tabCount: (groupId: String) -> Int,
    menu: MenuChoiceState,
    actions: TabGroupActions,
    onDismiss: () -> Unit
) {
    BackToMenuItem(toGroupLabel(tab.groupId != null), menu, Modifier.testTag("tab_menu_groups_back"))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    NewGroupMenuItem(tab, text = "New group…", icon = TabGroupIcon, actions = actions, onDismiss = onDismiss)
    choices.forEach { group ->
        val count = tabCount(group.id)
        RemMenuItem(
            text = { CountedMenuText(group.displayName, count, label = "${group.displayName}, ${tabCountLabel(count)}") },
            leadingIcon = { TabGroupChip(group, Modifier.clearAndSetSemantics {}) },
            onClick = {
                onDismiss()
                actions.add(tab.id, group.id)
            },
            modifier = Modifier.testTag("tab_menu_group_${group.id}")
        )
    }
}

/** A name in a menu with how many tabs there are, at the row's end, and any [signs] before that; read as [label]. */
@Composable
internal fun CountedMenuText(name: String, count: Int, label: String, signs: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        signs()
        ShortcutHint("$count")
    }
}

@Composable
private fun NewGroupMenuItem(
    tab: BrowserTab,
    text: String,
    actions: TabGroupActions,
    onDismiss: () -> Unit,
    icon: ImageVector? = null
) {
    RemMenuItem(
        text = { Text(text) },
        leadingIcon = icon?.let { { MenuRowIcon(it) } },
        onClick = {
            onDismiss()
            actions.edit(TabGroupEdit.New(tab.id))
        },
        modifier = Modifier.testTag("tab_menu_new_group")
    )
}

/** A menu row's icon: as wide as a group's chip, so the names beside both start at the same place. */
@Composable
internal fun MenuRowIcon(icon: ImageVector) {
    Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

/** The menu of a group's heading, the same on the rail and in the tab switcher. */
@Composable
internal fun TabGroupMenu(
    group: TabGroup,
    isPrivate: Boolean,
    expanded: Boolean,
    onDismiss: () -> Unit,
    actions: TabGroupActions,
    workspaces: () -> List<WorkspaceRow>,
    workspaceActions: WorkspaceActions
) {
    fun run(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    RemDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        val moving = WorkspaceMove.Group(group.id)
        val otherWorkspaces = workspaces().filterNot { it.isCurrent }
        val workspaceMenu = remember { MenuChoiceState() }
        if (workspaceMenu.choosing) {
            WorkspaceChoices(moving, otherWorkspaces, workspaceMenu, workspaceActions, onDismiss)
            return@RemDropdownMenu
        }
        RemMenuItem(
            text = { Text(if (isPrivate) "New private tab in group" else "New tab in group") },
            onClick = run { actions.openNewTab(group.id) },
            modifier = Modifier.testTag("group_menu_new_tab")
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        RemMenuItem(
            text = { Text("Rename") },
            onClick = run { actions.edit(TabGroupEdit.Rename(group.id)) },
            modifier = Modifier.testTag("group_menu_rename")
        )
        RemMenuItem(
            text = { Text("Change colour") },
            onClick = run { actions.edit(TabGroupEdit.Recolour(group.id)) },
            modifier = Modifier.testTag("group_menu_colour")
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        // Whoever has no second workspace is offered one in a tab's menu
        if (otherWorkspaces.isNotEmpty()) MoveToWorkspaceItem(moving, otherWorkspaces, workspaceMenu, workspaceActions, onDismiss)
        // The tabs stay open
        RemMenuItem(
            text = { Text("Ungroup") },
            onClick = run { actions.ungroup(group.id) },
            modifier = Modifier.testTag("group_menu_ungroup")
        )
        // They come back one by one with Reopen closed tab
        RemMenuItem(
            text = { Text("Close tabs in group") },
            onClick = run { actions.closeTabs(group.id) },
            modifier = Modifier.testTag("group_menu_close")
        )
    }
}

/** "Move up" and "Move down" for a screen reader, on a tab's or a heading's own element: a drag without one. */
internal fun moveActions(step: (delta: Int) -> Unit): List<CustomAccessibilityAction> =
    listOf("Move up" to -1, "Move down" to 1).map { (label, delta) ->
        CustomAccessibilityAction(label) {
            step(delta)
            true
        }
    }

// --- the dialog ---

/**
 * The dialog that makes a group (a name, which may stay empty, and a colour), renames one, or
 * changes its colour, by [edit]. It goes away by itself when the tab or the group it is about has:
 * a page can close its own tab.
 *
 * @param onEnterTaken Enter was taken here: its release must not reach the page once the dialog is gone.
 */
@Composable
internal fun TabGroupEditor(
    edit: TabGroupEdit,
    content: GroupedTabs,
    onCreate: (tabId: String, name: String, colorKey: String) -> Unit,
    onRename: (groupId: String, name: String) -> Unit,
    onRecolour: (groupId: String, colorKey: String) -> Unit,
    onDismiss: () -> Unit,
    onEnterTaken: () -> Unit = {}
) {
    val tab = content.tab((edit as? TabGroupEdit.New)?.tabId)
    val group = content.group(
        when (edit) {
            is TabGroupEdit.New -> null
            is TabGroupEdit.Rename -> edit.groupId
            is TabGroupEdit.Recolour -> edit.groupId
        }
    )
    if (tab == null && group == null) {
        LaunchedEffect(edit) { onDismiss() }
        return
    }
    // The old name all selected: typing replaces it, an arrow key keeps it. Not kept for a window
    // that is made anew: the name of a private group is in it
    var name by remember(edit) {
        val old = group?.name.orEmpty()
        mutableStateOf(TextFieldValue(old, TextRange(0, old.length)))
    }
    var colorKey by remember(edit) {
        mutableStateOf(group?.let { TabGroupColors.resolve(it.colorKey) } ?: TabGroupColors.next(content.groups))
    }
    val isPrivate = tab?.isPrivate ?: (group != null && content.isPrivate(group.id))
    val showsName = edit !is TabGroupEdit.Recolour
    val showsColours = edit !is TabGroupEdit.Rename
    val confirm = {
        when (edit) {
            is TabGroupEdit.New -> onCreate(edit.tabId, name.text, colorKey)
            is TabGroupEdit.Rename -> onRename(edit.groupId, name.text)
            is TabGroupEdit.Recolour -> onRecolour(edit.groupId, colorKey)
        }
        onDismiss()
    }
    val nameFocus = remember { FocusRequester() }
    if (showsName) LaunchedEffect(edit) { runCatching { nameFocus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        // Not the platform's width: on a phone that is all of the window's, edge to edge, found by
        // measuring twice, and in tests a dialog with a text field then never comes to rest
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = {
            Text(
                text = when (edit) {
                    is TabGroupEdit.New -> if (isPrivate) "New private group" else "New group"
                    is TabGroupEdit.Rename -> "Rename group"
                    is TabGroupEdit.Recolour -> "Change colour"
                },
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            TouchpadAsMouseInDialog()
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (showsName) {
                    PrivateTyping(isPrivate) {
                        DialogNameField(
                            value = name,
                            onValueChange = { name = it.copy(text = it.text.take(TabGroups.MAX_NAME)) },
                            // What the group is called without a name of its own
                            placeholder = TabGroup(id = "", colorKey = colorKey).displayName,
                            onConfirm = confirm,
                            onEnterTaken = onEnterTaken,
                            focusRequester = nameFocus,
                            modifier = Modifier.testTag("group_name_field")
                        )
                    }
                }
                if (showsColours) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            // In words too, for eyes that see two of them alike
                            text = "Colour: ${TabGroupColors.label(colorKey).lowercase()}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TabGroupColorPicker(selected = colorKey, onSelect = { colorKey = it })
                    }
                }
            }
        },
        confirmButton = {
            PrimaryDialogButton(
                label = when (edit) {
                    is TabGroupEdit.New -> "Create"
                    is TabGroupEdit.Rename -> "Rename"
                    is TabGroupEdit.Recolour -> "Save"
                },
                onClick = confirm,
                modifier = Modifier.testTag("group_editor_confirm")
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        modifier = Modifier
            .ignoresKeyPressedBefore()
            .padding(horizontal = 24.dp)
            .testTag("group_editor")
    )
}

/** The name of a group or a workspace in its dialog; Enter confirms. */
@Composable
internal fun DialogNameField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onConfirm: () -> Unit,
    /** Enter was taken here: its release must not reach the page once the dialog is gone. */
    onEnterTaken: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    placeholder: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("Name") },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onConfirm() }),
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                if (enter && event.type == KeyEventType.KeyDown) {
                    onEnterTaken()
                    onConfirm()
                }
                enter
            }
    )
}

/**
 * The colours a group can have, side by side in 48dp cells, on a phone 360dp wide in 44dp ones, and
 * in two rows where they would be smaller still. One is chosen, as a radio button is, and ticked as
 * well as outlined; screen readers hear each by name.
 */
@Composable
private fun TabGroupColorPicker(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val keys = TabGroupColors.keys
        val inRow = if (maxWidth < 44.dp * keys.size) (keys.size + 1) / 2 else keys.size
        Column(modifier = Modifier.selectableGroup().testTag("group_colour_picker")) {
            keys.chunked(inRow).forEach { TabGroupColorRow(it, selected, onSelect) }
        }
    }
}

@Composable
private fun TabGroupColorRow(keys: List<String>, selected: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Row(modifier = Modifier.fillMaxWidth()) {
        keys.forEach { key ->
            val chosen = key == selected
            val tones = tabGroupTones(key, colors)
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .size(48.dp)
                    .clip(shape)
                    .background(if (chosen) colors.secondaryContainer else Color.Transparent)
                    .then(if (chosen) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                    .selectable(
                        selected = chosen,
                        interactionSource = null,
                        indication = ripple(focusRingShape = shape),
                        role = Role.RadioButton,
                        onClick = { onSelect(key) }
                    )
                    .semantics { contentDescription = TabGroupColors.label(key) }
                    .testTag("group_colour_$key"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(tones.line, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (chosen) {
                        Icon(Icons.Outlined.Check, contentDescription = null, tint = tones.onLine, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
