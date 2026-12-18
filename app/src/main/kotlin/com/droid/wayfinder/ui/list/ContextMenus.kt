// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.list

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Eject
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CopyAll
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AppRegistration
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Web
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Preview
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.droid.wayfinder.data.browse.AnimationKind
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.mutableIntStateOf
import com.droid.wayfinder.R
import com.droid.wayfinder.platform.AppChoice
import com.droid.wayfinder.data.browse.NewItemKind
import com.droid.wayfinder.data.browse.ColorTag
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.remote.RemoteUri
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.ui.LocalUiPrefs
import com.droid.wayfinder.ui.SharedUi
import com.droid.wayfinder.ui.browser.AppState
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LocalFocusCoordinator
import com.droid.wayfinder.ui.browser.Mount
import com.droid.wayfinder.ui.browser.label
import com.droid.wayfinder.ui.dialogs.AppIcon
import com.droid.wayfinder.ui.hoverHighlight

sealed interface MenuEntry {
    data class Item(
        val label: String,
        val icon: ImageVector? = null,
        val shortcut: String? = null,
        val enabled: Boolean = true,
        val tint: Color? = null,
        /** When set, clicking swaps the menu's items for this submenu instead of running [action]. */
        val submenu: (() -> List<MenuEntry>)? = null,
        /** Drawn instead of [icon] (an application's own icon). */
        val leading: (@Composable () -> Unit)? = null,
        /** Trailing check mark (toggle items). */
        val checked: Boolean = false,
        val action: () -> Unit,
    ) : MenuEntry

    data object Divider : MenuEntry
}

// ── Control Panel (submenu presence) ──────────────────────────────────────
private const val SUB_FROM_SCALE = 0.92f

/** One cascading card: which parent row it hangs from, what it lists, and how visible it is. */
internal class SubmenuSnapshot(val parentIndex: Int, var items: List<MenuEntry>, startVisible: Boolean) {
    val alpha = Animatable(if (startVisible) 1f else 0f)
    /** Pivot of its grow/shrink: the edge next to the parent card. Set by the layout. */
    var originX = 0f
}

/**
 * Keeps the cascading card around while it fades out (closing, or replaced by another submenu) so it never cuts.
 * Plain fields, updated during composition; the host bumps a version state when [leaving] is dropped.
 */
internal class SubmenuPresence {
    var current: SubmenuSnapshot? = null
    var leaving: SubmenuSnapshot? = null

    fun sync(index: Int?, items: List<MenuEntry>, animate: Boolean) {
        val cur = current
        if (index != null && items.isNotEmpty()) {
            if (cur == null || cur.parentIndex != index) {
                if (cur != null && animate) leaving = cur
                current = SubmenuSnapshot(index, items, startVisible = !animate)
            } else {
                cur.items = items
            }
        } else if (cur != null) {
            leaving = if (animate) cur else null
            current = null
        }
    }
}

class MenuController {
    var offset by mutableStateOf<Offset?>(null)
    var items by mutableStateOf<List<MenuEntry>>(emptyList())
    /** True while the touch long-press gesture that opened this menu is still held down so finger release does not dismiss it. */
    var openingGestureActive by mutableStateOf(false)
    /** Where the menu is while it plays its exit animation: still drawn, no longer open ([offset] is already null). */
    var exiting by mutableStateOf<Offset?>(null)
    /** Set by MenuHost each composition: true when a host is mounted and menu animations are on. */
    var animateExit = false
    private var pendingAction: (() -> Unit)? = null

    fun show(at: Offset, entries: List<MenuEntry>) {
        finishExit()
        items = entries.trimDividers(); offset = at
    }

    /** Closes the menu. [then] runs once it is gone: after its exit animation, so it can't fight the popup for focus. */
    fun dismiss(then: (() -> Unit)? = null) {
        val at = offset
        offset = null; openingGestureActive = false
        if (at != null && animateExit) {
            pendingAction = then
            exiting = at
        } else {
            then?.invoke()
        }
    }

    /** MenuHost calls this when the exit animation ends. */
    fun finishExit() {
        exiting = null
        pendingAction?.also { pendingAction = null }?.invoke()
    }
}

// ── Control Panel ──────────────────────────────────────────────────────────
private const val MENU_OPEN_FROM_SCALE = 0.7f
private const val MENU_EXIT_TO_SCALE = 0.9f

private fun List<MenuEntry>.trimDividers(): List<MenuEntry> {
    val out = ArrayList<MenuEntry>()
    for (e in this) if (e !is MenuEntry.Divider || (out.isNotEmpty() && out.last() !is MenuEntry.Divider)) out += e
    while (out.lastOrNull() is MenuEntry.Divider) out.removeAt(out.lastIndex)
    return out
}

val LocalMenu = staticCompositionLocalOf { MenuController() }

internal const val CONTEXT_SUBMENU_CARD_TAG = "wayfinder_context_submenu_card"

private val FullWindowPopupPositionProvider = object : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset.Zero
}

private fun enabledMenuIndices(entries: List<MenuEntry>): List<Int> =
    entries.mapIndexedNotNull { idx, e -> if (e is MenuEntry.Item && e.enabled) idx else null }

@Composable
private fun ContextMenuItemRow(
    entry: MenuEntry.Item,
    isSubmenuExpanded: Boolean,
    isKeyboardFocused: Boolean,
    focusRequester: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val keyboardRing = isKeyboardFocused && LocalFocusCoordinator.current.keyboardFocusVisible
    // Pointer hover fades in by itself; an open submenu or keyboard focus shows at once.
    val rowBg = if (entry.enabled && (isSubmenuExpanded || isKeyboardFocused)) cs.onSurface.copy(alpha = 0.08f) else Color.Transparent
    val hoverColor = cs.onSurface.copy(alpha = 0.08f)
    val labelColor = if (entry.enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.38f)
    val subColor = if (entry.enabled) cs.onSurfaceVariant else cs.onSurfaceVariant.copy(alpha = 0.38f)
    val iconTint = when {
        !entry.enabled -> (entry.tint ?: cs.onSurfaceVariant).copy(alpha = 0.38f)
        entry.tint != null -> entry.tint
        else -> cs.onSurfaceVariant
    }

    val focusMod = if (entry.enabled && focusRequester != null) {
        Modifier
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusable()
    } else {
        Modifier
    }

    val clickMod = if (entry.enabled) {
        Modifier
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
    } else {
        Modifier.semantics {
            role = Role.Button
            disabled()
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .background(rowBg)
            .hoverHighlight(hoverColor, RectangleShape, enabled = entry.enabled && rowBg == Color.Transparent)
            .then(if (keyboardRing) Modifier.border(1.5.dp, cs.primary, RoundedCornerShape(6.dp)) else Modifier)
            .then(focusMod)
            .then(clickMod)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (entry.leading != null) {
            entry.leading.invoke()
        } else if (entry.icon != null) {
            Icon(entry.icon, null, Modifier.size(20.dp), tint = iconTint)
        }
        Text(
            text = entry.label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = labelColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        when {
            entry.checked -> Icon(Icons.Filled.Check, "On", Modifier.size(18.dp), tint = labelColor)
            entry.submenu != null -> Text("›", style = MaterialTheme.typography.titleMedium, color = subColor, maxLines = 1, softWrap = false)
            entry.shortcut != null -> {
                Spacer(Modifier.width(8.dp))
                Text(entry.shortcut, style = MaterialTheme.typography.bodyMedium, color = subColor, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun MenuHost(menu: MenuController) {
    val at = menu.offset ?: menu.exiting ?: return
    val isLive = menu.offset != null
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cs = MaterialTheme.colorScheme
    val focusCoord = LocalFocusCoordinator.current
    val scope = rememberCoroutineScope()
    // OPEN ANIMATION: the card grows from the click point and fades in (M3 menu motion).
    val animateMenus = LocalUiPrefs.current.animates(AnimationKind.Menus)
    menu.animateExit = animateMenus
    val motion = MaterialTheme.motionScheme
    val menuScale = remember(at) { Animatable(if (animateMenus) MENU_OPEN_FROM_SCALE else 1f) }
    val menuAlpha = remember(at) { Animatable(if (animateMenus) 0f else 1f) }
    // Pivot of the grow, as fractions of the card. The Layout below sets it where it places the card.
    val menuOrigin = remember(at) { floatArrayOf(0f, 0f) }
    LaunchedEffect(at, isLive) {
        if (isLive) {
            launch { menuScale.animateTo(1f, motion.defaultSpatialSpec()) }
            menuAlpha.animateTo(1f, motion.defaultEffectsSpec())
        } else {
            launch { menuScale.animateTo(MENU_EXIT_TO_SCALE, motion.fastEffectsSpec()) }
            menuAlpha.animateTo(0f, motion.fastEffectsSpec())
            menu.finishExit()
        }
    }

    var activeSubmenuIndex by remember(at, menu.items) { mutableStateOf<Int?>(null) }
    var pointerInsideSubmenu by remember(at, menu.items) { mutableStateOf(false) }
    var closeSubmenuJob by remember(at, menu.items) { mutableStateOf<Job?>(null) }
    val itemTopInColumn = remember(at, menu.items) { mutableStateMapOf<Int, Int>() }
    val parentScroll = rememberScrollState()

    val popupFallbackFocus = remember { FocusRequester() }
    val parentRequesters = remember(at, menu.items) { HashMap<Int, FocusRequester>() }
    var focusedParentIndex by remember(at, menu.items) { mutableStateOf<Int?>(null) }
    var focusedSubIndex by remember(at, menu.items) { mutableStateOf<Int?>(null) }
    var pendingFocusSubmenuFirst by remember(at, menu.items) { mutableStateOf(false) }

    // Always clear stuck hover state whenever the active submenu switches or closes.
    DisposableEffect(activeSubmenuIndex) {
        pointerInsideSubmenu = false
        onDispose { pointerInsideSubmenu = false }
    }

    val activeParentItem = activeSubmenuIndex?.let { idx ->
        (menu.items.getOrNull(idx) as? MenuEntry.Item)?.takeIf { it.enabled && it.submenu != null }
    }
    // derivedStateOf: a submenu that reads state (apps found in the background) refreshes when that state changes.
    val activeSubmenuItems by remember(activeParentItem) {
        derivedStateOf {
            activeParentItem?.submenu?.invoke()
                ?.filterNot { it is MenuEntry.Item && it.submenu != null && it.icon == Icons.AutoMirrored.Outlined.ArrowBack }
                ?.trimDividers()
                .orEmpty()
        }
    }
    val presence = remember(at, menu.items) { SubmenuPresence() }
    val submenuVersion = remember(presence) { mutableIntStateOf(0) }
    presence.sync(activeSubmenuIndex, activeSubmenuItems, animateMenus)
    val subRequesters = remember(activeSubmenuIndex, activeSubmenuItems) { HashMap<Int, FocusRequester>() }

    Popup(
        popupPositionProvider = FullWindowPopupPositionProvider,
        onDismissRequest = { if (!menu.openingGestureActive && isLive) menu.dismiss() },
        properties = PopupProperties(focusable = true),
    ) {
        val marginPx = with(density) { 8.dp.roundToPx() }
        val gapPx = with(density) { 2.dp.roundToPx() }
        val menuShape = MaterialTheme.shapes.medium

        LaunchedEffect(at, menu.items) {
            val firstIdx = enabledMenuIndices(menu.items).firstOrNull()
            if (firstIdx != null) {
                focusedParentIndex = firstIdx
            }
            withFrameNanos { }
            if (firstIdx != null) {
                runCatching { parentRequesters[firstIdx]?.requestFocus() }
            } else {
                runCatching { popupFallbackFocus.requestFocus() }
            }
        }

        LaunchedEffect(activeSubmenuIndex, pendingFocusSubmenuFirst, activeSubmenuItems) {
            if (pendingFocusSubmenuFirst && activeSubmenuItems.isNotEmpty()) {
                val firstSub = enabledMenuIndices(activeSubmenuItems).firstOrNull()
                pendingFocusSubmenuFirst = false
                if (firstSub != null) {
                    focusedSubIndex = firstSub
                    withFrameNanos { }
                    runCatching { subRequesters[firstSub]?.requestFocus() }
                }
            }
        }

        val expandKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight
        val collapseKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft

        Layout(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(popupFallbackFocus)
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (ev.key != Key.Escape) {
                        focusCoord.keyboardFocusVisible = true
                    }
                    when (ev.key) {
                        Key.Escape -> {
                            val restoreIdx = activeSubmenuIndex
                            if (restoreIdx != null) {
                                closeSubmenuJob?.cancel()
                                activeSubmenuIndex = null
                                focusedSubIndex = null
                                pendingFocusSubmenuFirst = false
                                focusedParentIndex = restoreIdx
                                runCatching { parentRequesters[restoreIdx]?.requestFocus() }
                            } else {
                                menu.dismiss()
                            }
                            true
                        }
                        Key.DirectionDown, Key.DirectionUp, Key.MoveHome, Key.MoveEnd -> {
                            val inSub = activeSubmenuIndex != null && focusedSubIndex != null && activeSubmenuItems.isNotEmpty()
                            val enabled = enabledMenuIndices(if (inSub) activeSubmenuItems else menu.items)
                            if (enabled.isEmpty()) return@onPreviewKeyEvent true
                            val cur = if (inSub) focusedSubIndex else focusedParentIndex
                            val pos = enabled.indexOf(cur)
                            val targetIdx = when (ev.key) {
                                Key.MoveHome -> enabled.first()
                                Key.MoveEnd -> enabled.last()
                                Key.DirectionDown -> if (pos < 0) enabled.first() else enabled[(pos + 1) % enabled.size]
                                else -> if (pos <= 0) enabled.last() else enabled[pos - 1]
                            }
                            if (inSub) {
                                focusedSubIndex = targetIdx
                                runCatching { subRequesters[targetIdx]?.requestFocus() }
                            } else {
                                focusedParentIndex = targetIdx
                                runCatching { parentRequesters[targetIdx]?.requestFocus() }
                            }
                            true
                        }
                        expandKey -> {
                            if (focusedSubIndex == null) {
                                val pIdx = focusedParentIndex
                                val pItem = pIdx?.let { menu.items.getOrNull(it) as? MenuEntry.Item }
                                if (pIdx != null && pItem != null && pItem.enabled && pItem.submenu != null) {
                                    closeSubmenuJob?.cancel()
                                    activeSubmenuIndex = pIdx
                                    pendingFocusSubmenuFirst = true
                                    return@onPreviewKeyEvent true
                                }
                            }
                            false
                        }
                        collapseKey -> {
                            val restoreIdx = activeSubmenuIndex
                            if (restoreIdx != null) {
                                closeSubmenuJob?.cancel()
                                activeSubmenuIndex = null
                                focusedSubIndex = null
                                pendingFocusSubmenuFirst = false
                                focusedParentIndex = restoreIdx
                                runCatching { parentRequesters[restoreIdx]?.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                        Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                            val sIdx = focusedSubIndex
                            if (activeSubmenuIndex != null && sIdx != null) {
                                val subItem = (activeSubmenuItems.getOrNull(sIdx) as? MenuEntry.Item)?.takeIf { it.enabled }
                                if (subItem != null) {
                                    val nested = subItem.submenu
                                    if (nested != null) {
                                        menu.items = nested().trimDividers()
                                        activeSubmenuIndex = null
                                        focusedSubIndex = null
                                    } else {
                                        menu.dismiss { subItem.action() }
                                    }
                                }
                                true
                            } else {
                                val pIdx = focusedParentIndex
                                val pItem = pIdx?.let { menu.items.getOrNull(it) as? MenuEntry.Item }?.takeIf { it.enabled }
                                if (pIdx != null && pItem != null) {
                                    if (pItem.submenu != null) {
                                        closeSubmenuJob?.cancel()
                                        activeSubmenuIndex = pIdx
                                        pendingFocusSubmenuFirst = true
                                    } else {
                                        menu.dismiss { pItem.action() }
                                    }
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                        else -> false
                    }
                },
            content = {
                // 0: Transparent outside-tap / outside-click dismiss backdrop (no semantics role).
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(menu) {
                            awaitEachGesture {
                                val down = awaitAnyDown()
                                down.consume()
                                waitForUpOrCancellation()?.consume()
                                if (!menu.openingGestureActive && isLive) menu.dismiss()
                            }
                        },
                )

                // 1: Primary context menu card (dynamically bounded to available window height by Layout).
                Surface(
                    modifier = Modifier.graphicsLayer {
                        scaleX = menuScale.value
                        scaleY = menuScale.value
                        alpha = menuAlpha.value
                        transformOrigin = TransformOrigin(menuOrigin[0], menuOrigin[1])
                    },
                    shape = menuShape,
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                ) {
                    Column(
                        Modifier
                            .width(IntrinsicSize.Max)
                            .widthIn(min = 264.dp, max = 360.dp)
                            .verticalScroll(parentScroll)
                            .padding(vertical = 4.dp),
                    ) {
                        menu.items.forEachIndexed { idx, e ->
                            when (e) {
                                MenuEntry.Divider -> HorizontalDivider(Modifier.padding(vertical = 4.dp), color = cs.outlineVariant)
                                is MenuEntry.Item -> {
                                    val isSubOpen = activeSubmenuIndex == idx
                                    val req = if (e.enabled) parentRequesters.getOrPut(idx) { FocusRequester() } else null
                                    ContextMenuItemRow(
                                        entry = e,
                                        isSubmenuExpanded = isSubOpen,
                                        isKeyboardFocused = focusedSubIndex == null && focusedParentIndex == idx,
                                        focusRequester = req,
                                        onFocused = {
                                            focusedParentIndex = idx
                                            focusedSubIndex = null
                                        },
                                        onClick = {
                                            if (e.submenu != null) {
                                                closeSubmenuJob?.cancel()
                                                activeSubmenuIndex = idx
                                            } else {
                                                menu.dismiss { e.action() }
                                            }
                                        },
                                        modifier = Modifier
                                            .onGloballyPositioned { coords ->
                                                itemTopInColumn[idx] = coords.positionInParent().y.roundToInt()
                                            }
                                            .pointerInput(idx, e.submenu != null, e.enabled) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        val pev = awaitPointerEvent(PointerEventPass.Initial)
                                                        if (pev.type == PointerEventType.Enter || pev.type == PointerEventType.Move) {
                                                            pointerInsideSubmenu = false
                                                            focusedSubIndex = null
                                                            if (e.enabled) focusedParentIndex = idx
                                                            if (e.submenu != null && e.enabled) {
                                                                closeSubmenuJob?.cancel()
                                                                activeSubmenuIndex = idx
                                                            } else if (activeSubmenuIndex != null && activeSubmenuIndex != idx) {
                                                                if (closeSubmenuJob?.isActive != true) {
                                                                    closeSubmenuJob = scope.launch {
                                                                        delay(180L)
                                                                        if (!pointerInsideSubmenu) {
                                                                            activeSubmenuIndex = null
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                    )
                                }
                            }
                        }
                    }
                }

                // 2: Chrome-style side-by-side cascading submenu card aligned directly next to the hovered parent row.
                // The leaving card (fading out) is drawn before the current one; it is inert.
                submenuVersion.intValue
                listOfNotNull(presence.leaving, presence.current).forEach { snap ->
                  androidx.compose.runtime.key(snap) {
                    val live = snap === presence.current
                    val subEntries = snap.items
                    LaunchedEffect(live) {
                        snap.alpha.animateTo(if (live) 1f else 0f, motion.fastEffectsSpec())
                        if (!live && presence.leaving === snap) {
                            presence.leaving = null
                            submenuVersion.intValue++
                        }
                    }
                    val subScroll = rememberScrollState()
                    Surface(
                        modifier = Modifier
                            .layoutId(snap)
                            .graphicsLayer {
                                val p = snap.alpha.value
                                alpha = p * menuAlpha.value
                                val s = (SUB_FROM_SCALE + (1f - SUB_FROM_SCALE) * p) * menuScale.value.coerceAtMost(1f)
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(snap.originX, 0f)
                            }
                            .then(if (live) Modifier.testTag(CONTEXT_SUBMENU_CARD_TAG) else Modifier.clearAndSetSemantics {})
                            .pointerInput(live, activeSubmenuIndex) {
                                if (!live) return@pointerInput
                                awaitPointerEventScope {
                                    while (true) {
                                        val pev = awaitPointerEvent(PointerEventPass.Initial)
                                        when (pev.type) {
                                            PointerEventType.Enter, PointerEventType.Move -> {
                                                pointerInsideSubmenu = true
                                                closeSubmenuJob?.cancel()
                                            }
                                            PointerEventType.Exit -> {
                                                pointerInsideSubmenu = false
                                            }
                                        }
                                    }
                                }
                            },
                        shape = menuShape,
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        tonalElevation = 4.dp,
                        shadowElevation = 8.dp,
                    ) {
                        Column(
                            Modifier
                                .width(IntrinsicSize.Max)
                                .widthIn(min = 224.dp, max = 340.dp)
                                .verticalScroll(subScroll)
                                .padding(vertical = 4.dp),
                        ) {
                            subEntries.forEachIndexed { subIdx, subEntry ->
                                when (subEntry) {
                                    MenuEntry.Divider -> HorizontalDivider(Modifier.padding(vertical = 4.dp), color = cs.outlineVariant)
                                    is MenuEntry.Item -> {
                                        val subReq = if (live && subEntry.enabled) subRequesters.getOrPut(subIdx) { FocusRequester() } else null
                                        ContextMenuItemRow(
                                            entry = subEntry,
                                            isSubmenuExpanded = false,
                                            isKeyboardFocused = live && focusedSubIndex == subIdx,
                                            focusRequester = subReq,
                                            onFocused = { focusedSubIndex = subIdx },
                                            onClick = {
                                                if (!live) return@ContextMenuItemRow
                                                val nested = subEntry.submenu
                                                if (nested != null) {
                                                    menu.items = nested().trimDividers()
                                                    activeSubmenuIndex = null
                                                    focusedSubIndex = null
                                                } else {
                                                    menu.dismiss { subEntry.action() }
                                                }
                                            },
                                            modifier = Modifier.pointerInput(subIdx, subEntry.enabled) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        val pev = awaitPointerEvent(PointerEventPass.Initial)
                                                        if ((pev.type == PointerEventType.Enter || pev.type == PointerEventType.Move) && subEntry.enabled) {
                                                            focusedSubIndex = subIdx
                                                        }
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                  }
            },
        ) { measurables, constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val loose = Constraints(
                minWidth = 0,
                maxWidth = (w - marginPx * 2).coerceAtLeast(1),
                minHeight = 0,
                maxHeight = (h - marginPx * 2).coerceAtLeast(1),
            )
            val backdrop = measurables[0].measure(Constraints.fixed(w, h))
            val parent = measurables[1].measure(loose)
            val subs = measurables.drop(2).map { m -> (m.layoutId as SubmenuSnapshot) to m.measure(loose) }

            val maxParentX = (w - parent.width - marginPx).coerceAtLeast(marginPx)
            val maxParentY = (h - parent.height - marginPx).coerceAtLeast(marginPx)
            val parentX = at.x.roundToInt().coerceIn(marginPx, maxParentX)
            val parentY = at.y.roundToInt().coerceIn(marginPx, maxParentY)
            // Grow from the click point, wherever the card had to move to fit in the window.
            menuOrigin[0] = ((at.x - parentX) / parent.width.coerceAtLeast(1)).coerceIn(0f, 1f)
            menuOrigin[1] = ((at.y - parentY) / parent.height.coerceAtLeast(1)).coerceIn(0f, 1f)

            val subPlaced = subs.map { (snap, sub) ->
                val maxSubX = (w - sub.width - marginPx).coerceAtLeast(marginPx)
                val maxSubY = (h - sub.height - marginPx).coerceAtLeast(marginPx)
                val rightCandidate = parentX + parent.width + gapPx
                val leftCandidate = parentX - sub.width - gapPx
                val onRight = if (layoutDirection == LayoutDirection.Rtl) leftCandidate < marginPx else rightCandidate + sub.width <= w - marginPx
                val subX = if (onRight) rightCandidate.coerceAtMost(maxSubX.coerceAtLeast(rightCandidate)) else leftCandidate.coerceIn(marginPx, maxSubX)
                snap.originX = if (onRight) 0f else 1f
                val itemTop = (itemTopInColumn[snap.parentIndex] ?: 0) - parentScroll.value
                Triple(sub, subX, (parentY + itemTop).coerceIn(marginPx, maxSubY))
            }

            layout(w, h) {
                backdrop.placeRelative(0, 0)
                parent.place(parentX, parentY)
                subPlaced.forEach { (sub, x, y) -> sub.place(x, y) }
            }
        }
    }
}

private fun item(label: String, icon: ImageVector?, shortcut: String? = null, enabled: Boolean = true, action: () -> Unit) =
    MenuEntry.Item(label, icon, shortcut, enabled, action = action)

/** Star toggle for [paths] ("Add to Starred" / "Remove from Starred"). */
fun starItem(vm: BrowserViewModel, s: AppState, paths: List<String>): MenuEntry {
    val all = paths.isNotEmpty() && paths.all { s.marks.isStarred(it) }
    return MenuEntry.Item(
        if (all) vm.str(R.string.action_remove_from_starred) else vm.str(R.string.action_add_to_starred), if (all) Icons.Filled.Star else Icons.Outlined.StarOutline,
        enabled = paths.isNotEmpty(), tint = if (all) StarColor else null,
    ) { vm.toggleStar(paths) }
}

/** "Color tags ›" submenu that toggles tags on [paths]; a check marks tags every item already has. */
fun tagsItem(vm: BrowserViewModel, s: AppState, paths: List<String>, back: (() -> List<MenuEntry>)?): MenuEntry =
    MenuEntry.Item(vm.str(R.string.color_tags_section), Icons.AutoMirrored.Outlined.Label, enabled = paths.isNotEmpty(), submenu = {
        buildList {
            if (back != null) add(MenuEntry.Item(vm.str(R.string.action_back), Icons.AutoMirrored.Outlined.ArrowBack, submenu = back) {})
            ColorTag.entries.forEach { t ->
                add(MenuEntry.Item(t.label, Icons.Filled.Circle, tint = Color(t.argb), checked = paths.all { t in s.marks.tagsOf(it) }) { vm.toggleTag(t, paths) })
            }
        }
    }) {}

val StarColor = Color(0xFFF4B400)

/** Context menu for a file/folder row (the selection has already been updated to include [entry]). */
fun fileMenu(vm: BrowserViewModel, s: AppState, entry: FileEntry): List<MenuEntry> {
    val tab = s.active
    val sel = tab.selectedEntries(s.showHidden)
    val inTrash = vm.isInTrash(tab.path) || sel.any { vm.isInTrash(it.path) } || vm.isInTrash(entry.path)
    val single = sel.size == 1
    if (inTrash) return buildList {
        if (single && entry.isDir) {
            add(item(vm.str(R.string.action_open), Icons.AutoMirrored.Outlined.OpenInNew, "Enter") { vm.openSelection() })
            add(MenuEntry.Divider)
        }
        add(
            item(
                vm.str(R.string.action_restore),
                Icons.Outlined.Restore,
                enabled = sel.isNotEmpty() && sel.all { vm.canRestoreFromTrash(it.path) },
            ) { vm.restoreFromTrash() },
        )
        add(
            item(
                vm.str(R.string.action_delete_permanently),
                Icons.Outlined.DeleteForever,
                "Del",
                enabled = sel.isNotEmpty(),
            ) { vm.requestDelete(true) },
        )
        add(MenuEntry.Divider)
        add(item(vm.str(R.string.action_copy), Icons.Outlined.ContentCopy, "Ctrl+C", enabled = sel.isNotEmpty()) { vm.copy() })
        add(item(vm.str(R.string.action_copy_path), Icons.Outlined.Link, "Ctrl+Shift+C") { vm.copyPathToClipboard() })
        add(MenuEntry.Divider)
        add(item(vm.str(R.string.action_properties), Icons.Outlined.Info, "Ctrl+I") { vm.showProperties() })
    }
    val dirs = sel.filter { it.isDir }
    val isArchive = single && vm.isBrowsableArchive(entry)
    val canExtract = sel.any { vm.isBrowsableArchive(it) }
    val inZip = FsPath.isZip(entry.path)
    val readOnlyHere = FsPath.isReadOnly(tab.path)
    val markable = sel.filter { !it.isServer && !it.isShare }.map { it.path }
    lateinit var self: () -> List<MenuEntry>
    val list = buildList {
        add(item(vm.str(R.string.action_open), Icons.AutoMirrored.Outlined.OpenInNew, "Enter") { vm.openSelection() })
        if (single && !entry.isServer && !entry.isShare) add(item(vm.str(R.string.action_quick_look), Icons.Outlined.Preview, "Space") { vm.toggleQuickLook() })
        if (isArchive) add(item(vm.str(R.string.action_browse_archive), Icons.Outlined.FolderZip) { vm.browseArchive(entry.path) })
        if (dirs.isNotEmpty()) add(item(vm.str(R.string.action_open_in_new_tab), Icons.Outlined.Tab, "Ctrl+Enter") { vm.openSelection(newTab = true) })
        if (single && entry.isDir && !entry.isServer) add(item(vm.str(R.string.action_open_in_new_window), Icons.Outlined.Web) { vm.newWindow(entry.path) })
        if (single && vm.canOpenWith(entry)) {
            vm.prefetchOpenWith(entry.path)
            // Right arrow lists the applications; Enter opens the full chooser.
            add(MenuEntry.Item(
                label = vm.str(R.string.action_open_with), icon = Icons.Outlined.AppRegistration,
                submenu = { openWithSubmenu(vm, entry.path) },
                action = { vm.openWith() },
            ))
        }
        if (single && entry.isDir && FsPath.isLocalFile(entry.path) && SharedUi.uiPrefs.value.openTerminalHere) {
            add(item(vm.str(R.string.action_open_terminal_here), Icons.Outlined.Terminal) { vm.openTerminalHere(entry.path) })
        }
        if (single && FsPath.isOneDrive(entry.path)) {
            add(item(vm.str(R.string.onedrive_action_open_web), Icons.AutoMirrored.Outlined.OpenInNew) { vm.openInOneDriveWeb(entry.path) })
        }
        if (single && FsPath.isDropbox(entry.path)) {
            add(item(vm.str(R.string.dropbox_action_open_web), Icons.AutoMirrored.Outlined.OpenInNew) { vm.openInDropboxWeb(entry.path) })
        }
        if (single && (tab.searchResults != null || FsPath.isCollection(tab.path))) {
            add(item(vm.str(R.string.action_show_in_enclosing_folder), Icons.Outlined.FindInPage) { vm.showInEnclosingFolder(entry.path) })
        }
        add(MenuEntry.Divider)
        add(item(vm.str(R.string.action_cut), Icons.Outlined.ContentCut, "Ctrl+X", enabled = !entry.isServer && !entry.isShare && !inZip) { vm.cut() })
        add(item(vm.str(R.string.action_copy), Icons.Outlined.ContentCopy, "Ctrl+C", enabled = !entry.isServer && !entry.isShare) { vm.copy() })
        if (entry.isDir && s.clipboard != null && !entry.isServer && !inZip) {
            add(item(vm.str(R.string.action_paste_into_folder), Icons.Outlined.ContentPaste) {
                vm.navigate(entry.path); vm.paste()
            })
        }
        add(item(vm.str(R.string.action_copy_path), Icons.Outlined.Link, "Ctrl+Shift+C") { vm.copyPathToClipboard() })
        val local = !entry.isServer && !entry.isShare
        if (local && !inZip) add(item(vm.str(R.string.action_duplicate), Icons.Outlined.CopyAll, "Ctrl+D") { vm.duplicate() })
        s.otherPane?.takeIf { local && !FsPath.isVirtual(it.path) && it.path != tab.path }?.let {
            add(item(vm.str(R.string.action_copy_to_other_pane), Icons.Outlined.ContentCopy, "F5") { vm.transferToOtherPane(false) })
            add(item(vm.str(R.string.action_move_to_other_pane), Icons.AutoMirrored.Outlined.DriveFileMove, "F6") { vm.transferToOtherPane(true) })
        }
        add(MenuEntry.Divider)
        add(item(vm.str(R.string.action_rename), Icons.Outlined.Edit, "F2", enabled = single && local && !inZip) { vm.requestRename() })
        if (sel.size > 1 && local && !readOnlyHere) add(item(vm.icuStr(R.string.menu_batch_rename_plural, sel.size), Icons.Outlined.DriveFileRenameOutline, "Ctrl+Shift+R") { vm.requestBatchRename() })
        add(item(vm.str(R.string.action_compress_to_zip), Icons.Outlined.Archive, enabled = !entry.isServer && !entry.isShare && !readOnlyHere) { vm.requestCompress() })
        if (canExtract && !readOnlyHere) add(item(vm.str(R.string.action_extract_archive_here), Icons.Outlined.Unarchive) { vm.extractSelection() })
        add(MenuEntry.Divider)
        add(starItem(vm, s, markable))
        add(tagsItem(vm, s, markable) { self() })
        val pinnable = markable.filter { !FsPath.isVirtual(it) && !FsPath.isZip(it) }
        if (pinnable.isNotEmpty()) {
            val pinned = pinnable.all { it in s.pins }
            add(item(if (pinned) vm.str(R.string.action_unpin_from_sidebar) else vm.str(R.string.action_pin_to_sidebar), Icons.Outlined.PushPin, "Ctrl+B") { vm.togglePins(pinnable) })
        }
        add(MenuEntry.Divider)
        add(item(vm.str(R.string.action_delete), Icons.Outlined.Delete, "Del", enabled = !entry.isServer && !entry.isShare && !inZip) { vm.requestDelete() })
        add(item(vm.str(R.string.action_properties), Icons.Outlined.Info, "Ctrl+I") { vm.showProperties() })
    }
    self = { list.trimDividersPublic() }
    return list
}

// ── Control Panel (Open with submenu) ──────────────────────────────────────
private const val SUBMENU_APPS_MAX = 8

/** The "Open with ▸" submenu: the default application, recent ones, the others for the type, then "Choose another…". */
internal fun openWithSubmenu(vm: BrowserViewModel, path: String): List<MenuEntry> {
    val found = vm.openWithApps[path]
        ?: return listOf(MenuEntry.Item(vm.str(R.string.open_with_loading), enabled = false, action = {}))
    val byId = (found.all + found.apps).associateBy { it.id }
    val recent = vm.recentApps(found.type).mapNotNull { byId[it] }
    val ordered = (found.apps.filter { it.isDefault } + recent + found.apps).distinctBy { it.id }.take(SUBMENU_APPS_MAX)
    return buildList {
        ordered.forEach { app ->
            val label = if (app.isDefault) app.name + " (" + vm.str(R.string.open_with_default_suffix) + ")" else app.name
            add(MenuEntry.Item(label, leading = { AppIcon(app, 20.dp) }, action = {
                vm.openWithApp(app, path, type = found.type, description = found.description)
            }))
        }
        if (isNotEmpty()) add(MenuEntry.Divider)
        add(MenuEntry.Item(vm.str(R.string.open_with_other), icon = Icons.Outlined.AppRegistration) { vm.openWith() })
    }
}

internal fun List<MenuEntry>.trimDividersPublic(): List<MenuEntry> = trimDividers()

/** Context menu for the empty area of a folder. */
fun backgroundMenu(vm: BrowserViewModel, s: AppState): List<MenuEntry> {
    val tab = s.active
    val virtual = FsPath.isReadOnly(tab.path)
    if (FsPath.isCollection(tab.path)) return listOf(
        item(vm.str(R.string.action_select_all), Icons.Outlined.SelectAll, "Ctrl+A") { vm.selectAll() },
        item(vm.str(R.string.action_refresh), Icons.Outlined.Refresh, "F5") { vm.refresh() },
        item(vm.str(R.string.action_open_in_new_window), Icons.Outlined.Web, "Ctrl+N") { vm.newWindow() },
    )
    if (tab.path == FsPath.TRASH_ROOT) return listOf(
        item(vm.str(R.string.action_empty_trash), Icons.Outlined.DeleteForever) { vm.emptyTrash() },
        item(vm.str(R.string.action_refresh), Icons.Outlined.Refresh, "F5") { vm.refresh() },
    )
    if (vm.isInTrash(tab.path)) return listOf(
        item(vm.str(R.string.action_select_all), Icons.Outlined.SelectAll, "Ctrl+A") { vm.selectAll() },
        item(vm.str(R.string.action_refresh), Icons.Outlined.Refresh, if (s.dualPane) "Ctrl+R" else "F5") { vm.refresh() },
        MenuEntry.Divider,
        item(vm.str(R.string.action_properties), Icons.Outlined.Info, "Ctrl+I") { vm.showProperties() },
    )
    if (tab.path == FsPath.SMB_ROOT) return listOf(
        item(vm.str(R.string.action_connect_to_server_ellipsis), Icons.Outlined.Link, "Ctrl+Shift+K") { vm.showConnectDialog() },
        item(vm.str(R.string.action_rescan_network), Icons.Outlined.Refresh, "F5") { vm.refresh() },
    )
    return listOf(
        *createNewRows(vm, tab.path, virtual).toTypedArray(),
        MenuEntry.Divider,
        item(vm.str(R.string.action_paste), Icons.Outlined.ContentPaste, "Ctrl+V", enabled = !virtual) { vm.paste() },
        item(vm.str(R.string.action_undo), Icons.AutoMirrored.Outlined.Undo, "Ctrl+Z", enabled = s.canUndo) { vm.undo() },
        item(vm.str(R.string.action_redo), Icons.AutoMirrored.Outlined.Redo, "Ctrl+Y", enabled = s.canRedo) { vm.redo() },
        item(vm.str(R.string.action_select_all), Icons.Outlined.SelectAll, "Ctrl+A") { vm.selectAll() },
        MenuEntry.Divider,
        item(vm.str(R.string.action_details_view), Icons.AutoMirrored.Outlined.ViewList, "Ctrl+1", enabled = tab.viewMode != ViewMode.Details) { vm.setViewMode(ViewMode.Details) },
        item(vm.str(R.string.action_list_view), Icons.AutoMirrored.Outlined.ViewList, enabled = tab.viewMode != ViewMode.List) { vm.setViewMode(ViewMode.List) },
        item(vm.str(R.string.action_grid_view), Icons.Outlined.GridView, "Ctrl+2", enabled = tab.viewMode != ViewMode.Grid) { vm.setViewMode(ViewMode.Grid) },
        item(vm.str(R.string.action_columns_view), Icons.Outlined.ViewColumn, "Ctrl+3", enabled = tab.viewMode != ViewMode.Columns) { vm.setViewMode(ViewMode.Columns) },
        item(if (s.dualPane) vm.str(R.string.action_close_dual_pane) else vm.str(R.string.action_dual_pane), Icons.Outlined.VerticalSplit, "Ctrl+4") { vm.toggleDualPane() },
        MenuEntry.Divider,
        item(vm.str(R.string.action_refresh), Icons.Outlined.Refresh, if (s.dualPane) "Ctrl+R" else "F5") { vm.refresh() },
        item(vm.str(R.string.action_open_in_new_window), Icons.Outlined.Web, "Ctrl+N") { vm.newWindow() },
    ) + (if (SharedUi.uiPrefs.value.openTerminalHere && FsPath.isLocalFile(tab.path) && !virtual && !FsPath.isZip(tab.path)) {
        listOf(item(vm.str(R.string.action_open_terminal_here), Icons.Outlined.Terminal, "Alt+Shift+F4") { vm.openTerminalHere(tab.path) })
    } else {
        emptyList()
    }) + (if (FsPath.isOneDrive(tab.path)) {
        listOf(item(vm.str(R.string.onedrive_action_open_web), Icons.AutoMirrored.Outlined.OpenInNew) { vm.openInOneDriveWeb(tab.path) })
    } else if (FsPath.isDropbox(tab.path)) {
        listOf(item(vm.str(R.string.dropbox_action_open_web), Icons.AutoMirrored.Outlined.OpenInNew) { vm.openInDropboxWeb(tab.path) })
    } else {
        emptyList()
    }) + listOf(
        item(vm.str(R.string.action_properties), Icons.Outlined.Info, "Ctrl+I") { vm.showProperties() },
    )
}

/** The "new item" rows of the folder menu: one "Create New" submenu when the setting is on, else the two plain rows. */
internal fun createNewRows(vm: BrowserViewModel, dir: String, virtual: Boolean): List<MenuEntry> {
    if (!SharedUi.uiPrefs.value.createNewAsSubmenu) return listOf(
        item(vm.str(R.string.action_new_folder), Icons.Outlined.CreateNewFolder, "Ctrl+Shift+N", enabled = !virtual) { vm.requestNewItem(true) },
        item(vm.str(R.string.action_new_text_file), Icons.AutoMirrored.Outlined.NoteAdd, "Ctrl+Shift+M", enabled = !virtual) { vm.requestNewItem(false) },
    )
    vm.prefetchTemplates()
    return listOf(MenuEntry.Item(vm.str(R.string.action_create_new), Icons.Outlined.Add, enabled = !virtual, submenu = { createNewSubmenu(vm, dir) }) {})
}

/** Dolphin's list: folder, files, then templates and links (those only in folders on this computer). */
internal fun createNewSubmenu(vm: BrowserViewModel, dir: String): List<MenuEntry> = buildList {
    add(item(vm.str(R.string.action_new_folder_ellipsis), Icons.Outlined.CreateNewFolder, "Ctrl+Shift+N") { vm.requestNewItem(NewItemKind.Folder) })
    add(item(vm.str(R.string.action_new_text_file_ellipsis), Icons.AutoMirrored.Outlined.NoteAdd, "Ctrl+Shift+M") { vm.requestNewItem(NewItemKind.TextFile) })
    add(item(vm.str(R.string.action_new_empty_file_ellipsis), Icons.Outlined.InsertDriveFile) { vm.requestNewItem(NewItemKind.EmptyFile) })
    add(item(vm.str(R.string.action_new_html_file_ellipsis), Icons.Outlined.Code) { vm.requestNewItem(NewItemKind.Html) })
    if (!FsPath.isLocalFile(dir)) return@buildList
    val templates = vm.newTemplates
    if (templates.isNotEmpty()) add(MenuEntry.Divider)
    templates.forEach { (t, icon) ->
        val kind = NewItemKind.Template(t.source, t.ext, t.name)
        val label = t.name + "…"
        add(
            if (icon != null) MenuEntry.Item(label, leading = { AppIcon(AppChoice(t.name, t.name, "", icon), 20.dp) }, action = { vm.requestNewItem(kind) })
            else item(label, Icons.Outlined.Description) { vm.requestNewItem(kind) },
        )
    }
    add(MenuEntry.Divider)
    add(item(vm.str(R.string.action_new_link_url_ellipsis), Icons.Outlined.Link) { vm.requestNewItem(NewItemKind.LinkUrl) })
    add(item(vm.str(R.string.action_new_link_path_ellipsis), Icons.Outlined.FileOpen) { vm.requestNewItem(NewItemKind.LinkPath) })
}

fun sidebarMenu(vm: BrowserViewModel, s: AppState, path: String, pinned: Boolean): List<MenuEntry> = buildList {
    val isLocalFile = FsPath.isLocalFile(path) && java.io.File(path).isFile
    add(item("Open", if (isLocalFile) Icons.AutoMirrored.Outlined.OpenInNew else Icons.Outlined.FolderOpen) { if (pinned) vm.openPinned(path) else vm.navigate(path) })
    if (isLocalFile) {
        add(item("Show in enclosing folder", Icons.Outlined.FindInPage) { vm.showInEnclosingFolder(path) })
    } else {
        add(item("Open in new tab", Icons.Outlined.Tab) { if (pinned) vm.openPinned(path, newTab = true) else vm.newTab(path, activate = true) })
        add(item("Open in new window", Icons.Outlined.Web) { vm.newWindow(path) })
    }
    if (!FsPath.isVirtual(path) && !FsPath.isZip(path)) {
        if (pinned) {
            add(MenuEntry.Divider)
            add(item(vm.str(R.string.action_move_up), Icons.AutoMirrored.Outlined.DriveFileMove) { vm.movePin(path, -1) })
            add(item(vm.str(R.string.action_move_down), Icons.AutoMirrored.Outlined.DriveFileMove) { vm.movePin(path, 1) })
            add(item(vm.str(R.string.action_unpin_from_sidebar), Icons.Outlined.PushPin) { vm.unpin(path) })
        } else add(item(vm.str(R.string.action_pin_to_sidebar), Icons.Outlined.PushPin) { vm.pin(path) })
    }
    if (FsPath.isSmb(path) && FsPath.parseSmb(path).share == null) {
        add(MenuEntry.Divider)
        add(item(vm.str(R.string.action_remove_server), Icons.Outlined.Close) { vm.forgetServer(RemoteUri.credKeyOf(path) ?: FsPath.parseSmb(path).host) })
    }
}

/** Extra sidebar menu entries for a saved server or cloud mount. */
fun mountMenu(vm: BrowserViewModel, m: Mount): List<MenuEntry> = buildList {
    add(MenuEntry.Divider)
    val saved = vm.state.value.savedServers.firstOrNull { it.key == m.key }
    if (saved != null) add(item(vm.str(R.string.action_edit_connection), Icons.Outlined.Link) { vm.showConnectDialog(vm.connectConfigFor(saved)) })
    add(item(vm.str(R.string.action_disconnect), Icons.Outlined.Eject) { vm.eject(m) })
    add(item(vm.str(R.string.action_forget), Icons.Outlined.Close) { vm.forgetMount(m) })
}

/** Extra rows for a drive's own mount: mount it again read-write once Windows has been shut down fully. */
fun driveMenu(vm: BrowserViewModel, path: String): List<MenuEntry> = listOf(
    MenuEntry.Divider,
    item(vm.str(R.string.action_reopen_read_write), Icons.Outlined.Refresh) { vm.reopenReadWrite(path) },
)

fun tabMenu(
    vm: BrowserViewModel,
    tabId: Long,
    isRtl: Boolean = false,
): List<MenuEntry> {
    val s = vm.state.value
    val idx = s.tabs.indexOfFirst { it.id == tabId }
    val targetTab = s.tabs.getOrNull(idx)
    val leftDelta = if (isRtl) 1 else -1
    val rightDelta = if (isRtl) -1 else 1
    val canMoveVisuallyLeft = idx >= 0 && (idx + leftDelta) in s.tabs.indices
    val canMoveVisuallyRight = idx >= 0 && (idx + rightDelta) in s.tabs.indices
    val canMoveStart = idx > 0
    val canMoveEnd = idx in 0 until s.tabs.lastIndex

    val entries = buildList {
        add(item(vm.str(R.string.action_new_tab_right), Icons.Outlined.Add) { vm.newTabAfter(tabId) })
        add(item(vm.str(R.string.action_duplicate_tab), Icons.Outlined.CopyAll) { vm.duplicateTab(tabId) })
        add(MenuEntry.Divider)
        add(item(vm.str(R.string.action_move_tab_left), Icons.AutoMirrored.Outlined.ArrowBack, "Ctrl+Shift+PgUp", enabled = canMoveVisuallyLeft) { vm.moveTabBy(tabId, leftDelta) })
        add(item(vm.str(R.string.action_move_tab_right), Icons.AutoMirrored.Outlined.ArrowForward, "Ctrl+Shift+PgDn", enabled = canMoveVisuallyRight) { vm.moveTabBy(tabId, rightDelta) })
        if (s.tabs.size > 2) {
            add(item(vm.str(R.string.action_move_tab_start), Icons.AutoMirrored.Outlined.ArrowBack, enabled = canMoveStart) { vm.moveTabToEdge(tabId, toEnd = false) })
            add(item(vm.str(R.string.action_move_tab_end), Icons.AutoMirrored.Outlined.ArrowForward, enabled = canMoveEnd) { vm.moveTabToEdge(tabId, toEnd = true) })
        }
        add(MenuEntry.Divider)
        add(
            item(
                vm.str(R.string.action_open_in_new_window),
                Icons.Outlined.Web,
                enabled = targetTab != null,
            ) { targetTab?.let { vm.newWindow(it.path) } },
        )
        add(MenuEntry.Divider)
        add(item(vm.str(R.string.action_close_tab), Icons.Outlined.Close, "Ctrl+W") { vm.closeTab(tabId) })
        add(item(vm.str(R.string.action_close_other_tabs), Icons.Outlined.Close, enabled = s.tabs.size > 1) { vm.closeOtherTabs(tabId) })
        add(item(vm.str(R.string.action_close_tabs_right), Icons.Outlined.Close, enabled = canMoveEnd) { vm.closeTabsToRight(tabId) })
    }
    return entries.trimDividersPublic()
}

fun oneDriveAccountMenu(vm: BrowserViewModel, acc: com.droid.wayfinder.data.cloud.OneDriveAccount): List<MenuEntry> = buildList {
    add(item(vm.str(R.string.action_open), Icons.Outlined.FolderOpen) { vm.navigate(acc.rootPath) })
    add(item(vm.str(R.string.action_open_in_new_tab), Icons.Outlined.Tab) { vm.newTab(acc.rootPath, activate = true) })
    add(item(vm.str(R.string.action_open_in_new_window), Icons.Outlined.Web) { vm.newWindow(acc.rootPath) })
    add(item(vm.str(R.string.onedrive_action_open_web), Icons.AutoMirrored.Outlined.OpenInNew) { vm.openInOneDriveWeb(acc.rootPath) })
    add(MenuEntry.Divider)
    add(item(vm.str(R.string.onedrive_action_refresh_quota), Icons.Outlined.Refresh) { vm.refreshOneDriveQuota(acc.accountId) })
    add(item(vm.str(R.string.onedrive_add_account), Icons.Outlined.Add) { vm.showConnectOneDriveDialog() })
    add(MenuEntry.Divider)
    add(item(vm.str(R.string.onedrive_action_sign_out), Icons.Outlined.Eject) { vm.signOutOneDrive(acc.accountId) })
    add(MenuEntry.Divider)
    addAll(sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.OneDrive))
}

fun dropboxAccountMenu(vm: BrowserViewModel, acc: com.droid.wayfinder.data.cloud.DropboxAccount): List<MenuEntry> = buildList {
    add(item(vm.str(R.string.action_open), Icons.Outlined.FolderOpen) { vm.navigate(acc.rootPath) })
    add(item(vm.str(R.string.action_open_in_new_tab), Icons.Outlined.Tab) { vm.newTab(acc.rootPath, activate = true) })
    add(item(vm.str(R.string.action_open_in_new_window), Icons.Outlined.Web) { vm.newWindow(acc.rootPath) })
    add(item(vm.str(R.string.dropbox_action_open_web), Icons.AutoMirrored.Outlined.OpenInNew) { vm.openInDropboxWeb(acc.rootPath) })
    add(MenuEntry.Divider)
    add(item(vm.str(R.string.dropbox_action_refresh_quota), Icons.Outlined.Refresh) { vm.refreshDropboxQuota(acc.accountId) })
    add(item(vm.str(R.string.dropbox_add_account), Icons.Outlined.Add) { vm.showConnectDropboxDialog() })
    add(MenuEntry.Divider)
    add(item(vm.str(R.string.dropbox_action_sign_out), Icons.Outlined.Eject) { vm.signOutDropbox(acc.accountId) })
    add(MenuEntry.Divider)
    addAll(sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.Dropbox))
}

fun sidebarSectionMenu(vm: BrowserViewModel, module: com.droid.wayfinder.data.browse.SidebarModule): List<MenuEntry> = listOf(
    item(vm.str(R.string.action_hide_in_sidebar, vm.sidebarModuleTitle(module)), Icons.Outlined.VisibilityOff) {
        vm.hideSidebarModuleWithUndo(module)
    },
    item(vm.str(R.string.action_customize_sidebar), Icons.Outlined.Settings) {
        vm.showSettings(com.droid.wayfinder.data.browse.SettingsSection.Integrations)
    },
)

