// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.chrome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.droid.wayfinder.R
import com.droid.wayfinder.data.browse.AnimationKind
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.browse.GhostTracker
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.droid.wayfinder.data.browse.TabStripDragMath
import com.droid.wayfinder.platform.stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.droid.wayfinder.ui.ActionTooltip
import com.droid.wayfinder.ui.LocalUiPrefs
import com.droid.wayfinder.ui.browser.AppState
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LocalFocusCoordinator
import com.droid.wayfinder.ui.browser.TabState
import com.droid.wayfinder.ui.browser.label
import com.droid.wayfinder.ui.list.DropboxIcon
import com.droid.wayfinder.ui.list.LocalDrag
import com.droid.wayfinder.ui.list.LocalMenu
import com.droid.wayfinder.ui.list.MenuEntry
import com.droid.wayfinder.ui.list.OneDriveIcon
import com.droid.wayfinder.ui.list.awaitAnyDown
import com.droid.wayfinder.ui.list.icon
import com.droid.wayfinder.ui.list.pinIcon
import com.droid.wayfinder.ui.list.tabMenu
import com.droid.wayfinder.ui.list.tint
import com.droid.wayfinder.ui.browser.keyboardFocusableItem
import com.droid.wayfinder.ui.hoverHighlight
import com.droid.wayfinder.ui.list.dropTarget
import com.droid.wayfinder.ui.list.isPrecise
import com.droid.wayfinder.ui.list.mouseGestures
import com.droid.wayfinder.ui.revealFraction
import com.droid.wayfinder.ui.BoxWithSizeClass

/** The strip left visible above a tab. */
private val TabTopGap = 6.dp

/** How far the active tab's bottom corners flare out into the toolbar, as in Chrome. */
private val TabFlare = 8.dp

/** Radius of the active tab's top corners. */
private val TabCorner = 12.dp

/** Width of the divider before the new-tab button, with its padding. */
private val TabDividerSlot = 9.dp

/**
 * Resting container of a tab that isn't active: a faint on-surface tint (an M3 state-layer level), so tabs with the
 * same title still read as separate tabs. Hover adds its own tint on top.
 */
private const val TAB_REST_ALPHA = 0.04f

/** Ghost tabs are dropped after this even if their animation never completes. */
private const val TAB_GHOST_SAFETY_MS = 600L
private const val TAB_GHOST_DONE = 0.01f

@Composable
fun TitleBar(
    vm: BrowserViewModel,
    s: AppState,
    onShowMenu: (Offset, List<MenuEntry>) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var activeDragTabId by remember { mutableStateOf<Long?>(null) }
    var activeClampedLeftPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(s.tabs) {
        if (activeDragTabId != null && s.tabs.none { it.id == activeDragTabId }) {
            activeDragTabId = null
        }
    }

    var stripViewportOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var stripViewportWidthPx by remember { mutableFloatStateOf(0f) }
    var stripContentOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    val controls = LocalWindowControls.current
    Box(Modifier.fillMaxWidth().height(40.dp).background(cs.surfaceContainerHighest)) {
        // Behind the tabs: it gets the clicks that no tab or button takes.
        if (controls != null) WindowDragArea(controls, Modifier.matchParentSize())
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
            val addBtn = 48.dp
            BoxWithSizeClass(
                // The width each tab gets: with few tabs it stays at the maximum while the window resizes.
                { ((it.maxWidth.toDp() - addBtn - TabDividerSlot - TabFlare * 2 - 4.dp) / s.tabs.size.coerceAtLeast(1)).coerceIn(76.dp, 220.dp) },
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onGloballyPositioned { coords ->
                        stripViewportOriginInRoot = coords.positionInRoot()
                        stripViewportWidthPx = coords.size.width.toFloat()
                    },
            ) { tabWTarget ->
                val animateTabs = LocalUiPrefs.current.animates(AnimationKind.Tabs)
                // Read only in layout and in handlers, so the strip doesn't recompose on every frame of the width animation.
                val tabW = animateDpAsState(tabWTarget, if (animateTabs) MaterialTheme.motionScheme.defaultSpatialSpec() else snap(), label = "tabW")
                // Closed tabs stay as ghosts while they shrink away.
                val ghosts = remember { GhostTracker<TabState> { it.id.toString() } }
                val ghostVersion = remember { mutableIntStateOf(0) }
                // Whether each live tab was selected last composition: a closing tab keeps its look while it collapses.
                val lookedSelected = remember { HashMap<Long, Boolean>() }
                ghostVersion.intValue
                val woven = ghosts.sync(s.tabs, keepGone = animateTabs)
                // Tabs restored at startup appear at once; tabs opened later widen into place.
                val initialTabIds = remember { s.tabs.mapTo(HashSet()) { it.id } }

                val focusCoord = LocalFocusCoordinator.current
                val addTabRequester = remember { FocusRequester() }
                DisposableEffect(addTabRequester) {
                    focusCoord.activeTitleBarLastRequester = addTabRequester
                    onDispose {
                        if (focusCoord.activeTitleBarLastRequester === addTabRequester) {
                            focusCoord.activeTitleBarLastRequester = null
                        }
                    }
                }
                val scrollState = rememberScrollState()
                Row(
                    Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Row(
                        Modifier
                            .weight(1f, fill = false)
                            .fillMaxHeight()
                            .horizontalScroll(scrollState)
                            // Room for the active tab's flares at both ends; scrolls with the tabs.
                            .padding(horizontal = TabFlare)
                            .onGloballyPositioned { coords ->
                                stripContentOriginInRoot = coords.positionInRoot()
                            },
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        var realIndex = 0
                        var ghostsBefore = 0
                        woven.forEach { entry ->
                            val tab = entry.item
                            if (entry.ghost) {
                                ghostsBefore++
                                androidx.compose.runtime.key(tab.id) {
                                    // Width is frozen at the moment of closing: the other tabs widen at the same time.
                                    val closedWidth = remember { Snapshot.withoutReadObservation { tabW.value.coerceAtLeast(0.dp) } }
                                    val looked = remember { lookedSelected[tab.id] == true }
                                    val shrink = remember { Animatable(1f) }
                                    val fade = remember { Animatable(1f) }
                                    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
                                    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                                    LaunchedEffect(Unit) {
                                        launch { fade.animateTo(0f, effects) }
                                        // Spatial springs may overshoot: end when the slot is gone, not when the spring rests.
                                        withTimeoutOrNull(TAB_GHOST_SAFETY_MS) {
                                            launch { shrink.animateTo(0f, spatial) }
                                            snapshotFlow { shrink.value }.first { it <= TAB_GHOST_DONE }
                                        }
                                        ghosts.remove(tab.id.toString())
                                        ghostVersion.intValue++
                                    }
                                    Row(
                                        Modifier
                                            .testTag("wayfinder_tab_ghost_${tab.id}")
                                            .revealFraction({ shrink.value }, vertical = false, fade = { fade.value })
                                            .width(closedWidth)
                                            .fillMaxHeight()
                                            .padding(top = TabTopGap)
                                            .background(
                                                if (looked) cs.surfaceContainerLow else cs.onSurface.copy(alpha = TAB_REST_ALPHA),
                                                RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                                            )
                                            .padding(start = if (closedWidth >= 96.dp) 12.dp else 8.dp, end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (closedWidth > 72.dp) TabPathIcon(path = tab.path, selected = looked)
                                        Text(
                                            s.titleOf(tab.path), Modifier.weight(1f).padding(start = if (closedWidth > 72.dp) 8.dp else 0.dp),
                                            style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                                            overflow = TextOverflow.Clip, color = if (looked) cs.onSurface else cs.onSurfaceVariant,
                                        )
                                    }
                                }
                                return@forEach
                            }
                            val index = realIndex++
                            lookedSelected[tab.id] = tab.id == s.activeId
                            androidx.compose.runtime.key(tab.id) {
                                TabItem(
                                    vm = vm,
                                    s = s,
                                    tab = tab,
                                    width = { tabW.value.coerceAtLeast(0.dp) },
                                    visualIndex = index,
                                    logicalIndex = index,
                                    ghostsBefore = ghostsBefore,
                                    visibleTabCount = s.tabs.size,
                                    isFirstTab = index == 0,
                                    isBeingDraggedInStrip = activeDragTabId == tab.id,
                                    animateIn = tab.id !in initialTabIds,
                                    activeClampedLeftPx = activeClampedLeftPx,
                                    scrollState = scrollState,
                                    stripViewportOriginInRoot = { stripViewportOriginInRoot },
                                    stripViewportWidthPx = { stripViewportWidthPx },
                                    stripContentOriginInRoot = { stripContentOriginInRoot },
                                    onInStripDragUpdate = { draggedId, clampedLeft ->
                                        activeDragTabId = draggedId
                                        if (draggedId != null) activeClampedLeftPx = clampedLeft
                                    },
                                    onShowMenu = onShowMenu,
                                )
                            }
                        }
                    }
                    // DIVIDER BEFORE THE NEW-TAB BUTTON
                    Box(
                        Modifier
                            .align(Alignment.CenterVertically)
                            .offset(y = TabTopGap / 2)
                            .padding(horizontal = 4.dp)
                            .width(1.dp)
                            .height(20.dp)
                            .background(cs.outlineVariant),
                    )
                    val addHover = remember { MutableInteractionSource() }
                    val newTabDesc = stringResource(R.string.palette_new_tab)
                    val newTabTooltip = stringResource(R.string.tooltip_new_tab)
                    ActionTooltip(newTabTooltip) {
                        Box(
                            Modifier.size(48.dp)
                                .keyboardFocusableItem(
                                    shape = CircleShape,
                                    focusRequester = addTabRequester,
                                    onActivate = { _, _ -> vm.newTab() },
                                )
                                .clip(CircleShape)
                                .hoverable(addHover)
                                .mouseGestures(
                                    "add",
                                    role = Role.Button,
                                    contentDescription = newTabDesc,
                                    onClickLabel = newTabDesc,
                                    onClick = { _, _, _ -> vm.newTab() },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.offset(y = TabTopGap / 2).size(32.dp).clip(CircleShape)
                                    .hoverHighlight(cs.onSurface.copy(alpha = 0.12f), CircleShape, source = addHover),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Add, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (controls != null) WindowButtons(controls)
        }
    }
}

@Composable
private fun TabPathIcon(path: String, selected: Boolean) {
    val cs = MaterialTheme.colorScheme
    if (FsPath.isOneDrive(path)) {
        OneDriveIcon(Modifier.size(18.dp))
    } else if (FsPath.isDropbox(path)) {
        DropboxIcon(Modifier.size(18.dp))
    } else {
        val icon = when {
            path == FsPath.SMB_ROOT || FsPath.isRemote(path) -> Icons.Outlined.Dns
            path == FsPath.TRASH_ROOT -> Icons.Outlined.Delete
            path == FsPath.RECENTS_ROOT -> Icons.Outlined.History
            path == FsPath.STARRED_ROOT -> Icons.Outlined.StarOutline
            FsPath.tagOf(path) != null -> Icons.AutoMirrored.Outlined.Label
            FsPath.isZip(path) -> Icons.Outlined.FolderZip
            else -> pinIcon(path)
        }
        Icon(icon, null, Modifier.size(18.dp), tint = if (selected) cs.primary else cs.onSurfaceVariant)
    }
}

@Composable
private fun TabItem(
    vm: BrowserViewModel,
    s: AppState,
    tab: TabState,
    width: () -> Dp,
    visualIndex: Int,
    logicalIndex: Int,
    ghostsBefore: Int = 0,
    visibleTabCount: Int,
    isFirstTab: Boolean = false,
    isBeingDraggedInStrip: Boolean = false,
    animateIn: Boolean = false,
    activeClampedLeftPx: Float = 0f,
    scrollState: androidx.compose.foundation.ScrollState,
    stripViewportOriginInRoot: () -> Offset,
    stripViewportWidthPx: () -> Float,
    stripContentOriginInRoot: () -> Offset,
    onInStripDragUpdate: (Long?, Float) -> Unit,
    onShowMenu: (Offset, List<MenuEntry>) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val vc = LocalViewConfiguration.current
    val menu = LocalMenu.current
    val scope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focusCoord = LocalFocusCoordinator.current
    val tabRequester = remember { FocusRequester() }
    DisposableEffect(isFirstTab, tabRequester) {
        if (isFirstTab) focusCoord.activeTitleBarRequester = tabRequester
        onDispose {
            if (focusCoord.activeTitleBarRequester === tabRequester) {
                focusCoord.activeTitleBarRequester = null
            }
        }
    }

    val selected = tab.id == s.activeId
    val hover = remember { MutableInteractionSource() }
    val drag = LocalDrag.current
    val dropHover = drag.hover == tab.path && drag.active
    // The active tab is drawn with Chrome's outline (chromeTabPath); other tabs show a pill on hover or drop.
    val activeLook = (selected || isBeingDraggedInStrip) && !dropHover
    val activeColor = cs.surfaceContainerLow
    val pillColor = if (dropHover) cs.primaryContainer else cs.onSurface.copy(alpha = TAB_REST_ALPHA)
    val shape = RoundedCornerShape(
        topStart = 12.dp,
        topEnd = 12.dp,
        bottomStart = if (selected || isBeingDraggedInStrip) 0.dp else 8.dp,
        bottomEnd = if (selected || isBeingDraggedInStrip) 0.dp else 8.dp,
    )
    // OPEN ANIMATION: a new tab widens from nothing, as in Chrome, pushing the tabs after it along.
    val animateTabs = LocalUiPrefs.current.animates(AnimationKind.Tabs)
    val tabSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val appear = remember(tab.id) { Animatable(if (animateIn && animateTabs) 0f else 1f) }
    LaunchedEffect(tab.id) { appear.animateTo(1f, tabSpec) }
    val tabWidthPx = { with(density) { width().toPx() } }

    // Sub-frame-locked sibling slide animation: when another tab swaps across us, immediately compensate
    // in the same composition pass so there is zero 1-frame snap, then spring smoothly to 0f.
    val slideTracker = remember(tab.id) {
        object {
            var lastIdx: Int = visualIndex
            var lastGhosts: Int = ghostsBefore
            var pendingDeltaPx: Float = 0f
        }
    }
    val slideAnim = remember(tab.id) { Animatable(0f) }
    if (slideTracker.lastIdx != visualIndex) {
        // A close changes the index of later tabs while the ghost already moves them: not a swap, so no compensation.
        val ghostCaused = slideTracker.lastGhosts != ghostsBefore
        val swapWidthPx = Snapshot.withoutReadObservation { tabWidthPx() }
        if (!ghostCaused && !isBeingDraggedInStrip && swapWidthPx > 0f) {
            slideTracker.pendingDeltaPx += (slideTracker.lastIdx - visualIndex) * (if (isRtl) -swapWidthPx else swapWidthPx)
        } else {
            slideTracker.pendingDeltaPx = 0f
        }
        slideTracker.lastIdx = visualIndex
    }
    slideTracker.lastGhosts = ghostsBefore
    LaunchedEffect(visualIndex, isBeingDraggedInStrip) {
        val delta = slideTracker.pendingDeltaPx
        if (isBeingDraggedInStrip) {
            slideTracker.pendingDeltaPx = 0f
            slideAnim.snapTo(0f)
        } else if (delta != 0f) {
            val start = (slideAnim.value + delta).coerceIn(-tabWidthPx() * 4f, tabWidthPx() * 4f)
            slideTracker.pendingDeltaPx = 0f
            slideAnim.snapTo(start)
            slideAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    val currentVm by rememberUpdatedState(vm)
    val currentAppState by rememberUpdatedState(s)
    val currentLogicalIndex by rememberUpdatedState(logicalIndex)
    val currentVisibleTabCount by rememberUpdatedState(visibleTabCount)
    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentDragCallback by rememberUpdatedState(onInStripDragUpdate)

    var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var itemOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var closeBoundsInRoot by remember { mutableStateOf<Rect?>(null) }

    // Width thresholds: recompose only when one is crossed, not on every frame of the width animation.
    val roomForClose by remember { derivedStateOf { width() >= 116.dp } }
    val roomForIconWithClose by remember { derivedStateOf { width() > 104.dp } }
    val roomForIconAlone by remember { derivedStateOf { width() > 72.dp } }
    val roomForPadding by remember { derivedStateOf { width() >= 96.dp } }
    val showClose = selected || roomForClose
    val showIcon = if (showClose) roomForIconWithClose else roomForIconAlone
    val tabTitle = s.titleOf(tab.path)
    val selectTabLabel = stringResource(R.string.action_select_tab_named, tabTitle)
    val closeTabTooltip = stringResource(R.string.tooltip_close_tab)
    val closeTabDesc = stringResource(R.string.action_close_tab)
    val closeTabNamedLabel = stringResource(R.string.action_close_tab_named, tabTitle)

    val buildMenu: () -> List<MenuEntry> = {
        tabMenu(vm = currentVm, tabId = tab.id, isRtl = currentIsRtl)
    }

    val interactiveTail = Modifier
        .keyboardFocusableItem(
            shape = shape,
            focusRequester = if (isFirstTab) tabRequester else null,
            onKeyDown = { e ->
                val ctrl = e.isCtrlPressed || e.isMetaPressed
                if (ctrl && e.isShiftPressed && !e.isAltPressed) {
                    val dirDelta = when (e.key) {
                        Key.DirectionLeft -> if (currentIsRtl) 1 else -1
                        Key.DirectionRight -> if (currentIsRtl) -1 else 1
                        else -> 0
                    }
                    if (dirDelta != 0) {
                        currentVm.moveTabBy(tab.id, dirDelta)
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            },
            onActivate = { _, _ -> vm.selectTab(tab.id) },
            onContextMenu = { off -> onShowMenu(off, buildMenu()) },
        )
        .hoverable(hover)
        .dropTarget(tab.path)
        .mouseGestures(
            tab.id,
            role = Role.Tab,
            selected = selected,
            onClickLabel = selectTabLabel,
            onClick = { _, _, _ -> vm.selectTab(tab.id) },
            onMiddle = { vm.closeTab(tab.id) },
            onSecondary = { onShowMenu(it, buildMenu()) },
            onLongPress = { onShowMenu(it, buildMenu()) },
        )

    Box(
        Modifier
            .revealFraction({ appear.value }, vertical = false)
            .layout { measurable, constraints ->
                val w = width().roundToPx()
                val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                layout(w, placeable.height) { placeable.place(0, 0) }
            }
            .heightIn(min = 48.dp)
            .fillMaxHeight()
            .zIndex(if (isBeingDraggedInStrip) 10f else if (slideAnim.isRunning) 2f else if (selected) 1f else 0f)
            // Keep layout-coordinate recording & pointerInput BEFORE graphicsLayer so pointer tracking is
            // 100% invariant to live translationX adjustments (zero feedback oscillation).
            .onGloballyPositioned { coords ->
                itemCoords = coords
                itemOriginInRoot = coords.positionInRoot()
            }
            .pointerInput(tab.id) {
                val edgeZonePx = 36.dp.toPx()
                val maxScrollSpeedPx = 640.dp.toPx()

                fun toRoot(localPos: Offset): Offset {
                    val c = itemCoords
                    return if (c != null && c.isAttached) c.localToRoot(localPos) else itemOriginInRoot + localPos
                }

                awaitEachGesture {
                    val down = awaitAnyDown(requireUnconsumed = false)
                    val downRoot = toRoot(down.position)
                    if (closeBoundsInRoot?.contains(downRoot) == true) return@awaitEachGesture

                    val mouse = down.isPrecise()
                    val firstDragChange: PointerInputChange
                    if (mouse) {
                        val btns = currentEvent.buttons
                        if (btns.isSecondaryPressed || btns.isTertiaryPressed || btns.isBackPressed || btns.isForwardPressed) {
                            return@awaitEachGesture
                        }
                        if (!btns.isPrimaryPressed && btns.areAnyPressed) return@awaitEachGesture
                        val slopPx = minOf(vc.touchSlop, 6.dp.toPx())
                        val crossed: PointerInputChange
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            if (ev.buttons.isSecondaryPressed || ev.buttons.isTertiaryPressed) return@awaitEachGesture
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                            if (ch.isConsumed || !ch.pressed) return@awaitEachGesture
                            if ((ch.position - down.position).getDistance() > slopPx) {
                                ch.consume()
                                crossed = ch
                                break
                            }
                        }
                        firstDragChange = crossed
                    } else {
                        // Touch / stylus: start tab drag well before longPressTimeoutMillis (~400ms) so pressing and
                        // sliding a tab never pops up the long-press context menu first. When the strip does not
                        // overflow (or on a vertical pull), drag starts immediately past touchDragSlopPx;
                        // when the strip overflows, fast horizontal flicks (< 130ms) still scroll the tab strip cleanly.
                        val holdMs = if (scrollState.maxValue > 0) {
                            minOf(130L, (vc.longPressTimeoutMillis * 0.32f).toLong())
                        } else {
                            0L
                        }
                        val holdDeadline = down.uptimeMillis + holdMs
                        val touchDragSlopPx = (vc.touchSlop * 0.65f).coerceAtLeast(4.dp.toPx())
                        val crossed: PointerInputChange
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                            if (!ch.pressed) return@awaitEachGesture
                            val delta = ch.position - down.position
                            val dist = delta.getDistance()
                            val verticalPull = kotlin.math.abs(delta.y) > kotlin.math.abs(delta.x) * 1.15f
                            if (ch.uptimeMillis < holdDeadline && !verticalPull) {
                                if (dist > vc.touchSlop) return@awaitEachGesture
                            } else if (dist > touchDragSlopPx) {
                                ch.consume()
                                crossed = ch
                                break
                            }
                        }
                        firstDragChange = crossed
                    }

                    menu.dismiss()
                    if (currentAppState.activeId != tab.id) {
                        currentVm.selectTab(tab.id)
                    }
                    val grabOffsetInTabPx = down.position.x.coerceIn(0f, tabWidthPx().coerceAtLeast(1f))
                    var lastPointerRoot = toRoot(firstDragChange.position)
                    var autoScrollJob: Job? = null

                    fun applyInStripPosition(pointerRoot: Offset) {
                        val contentX = pointerRoot.x - stripContentOriginInRoot().x
                        val count = currentAppState.tabs.size
                        val clampedLeft = TabStripDragMath.clampedDraggedLeftPx(
                            pointerContentX = contentX,
                            grabOffsetPx = grabOffsetInTabPx,
                            tabWidthPx = tabWidthPx(),
                            tabCount = count,
                        )
                        currentDragCallback(tab.id, clampedLeft)
                        val curIdx = currentAppState.tabs.indexOfFirst { it.id == tab.id }
                        if (curIdx >= 0 && count > 1) {
                            val targetIdx = TabStripDragMath.targetReorderIndex(
                                clampedLeftPx = clampedLeft,
                                tabWidthPx = tabWidthPx(),
                                tabCount = count,
                                currentIndex = curIdx,
                                isRtl = currentIsRtl,
                            )
                            if (targetIdx != curIdx) {
                                currentVm.moveTab(curIdx, targetIdx)
                            }
                        }
                    }

                    fun ensureStripAutoScroll() {
                        if (scrollState.maxValue <= 0) return
                        if (autoScrollJob?.isActive == true) return
                        val vpLocalX = lastPointerRoot.x - stripViewportOriginInRoot().x
                        val speed = TabStripDragMath.autoScrollSpeedPxPerSec(vpLocalX, stripViewportWidthPx(), edgeZonePx, maxScrollSpeedPx)
                        if (speed == 0f) return
                        autoScrollJob = scope.launch {
                            var lastNanos = withFrameNanos { it }
                            while (isActive) {
                                val nowNanos = withFrameNanos { it }
                                val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                                lastNanos = nowNanos
                                val curVpX = lastPointerRoot.x - stripViewportOriginInRoot().x
                                val curSpeed = TabStripDragMath.autoScrollSpeedPxPerSec(curVpX, stripViewportWidthPx(), edgeZonePx, maxScrollSpeedPx)
                                if (curSpeed == 0f) break
                                val signedScroll = if (currentIsRtl) -curSpeed * dt else curSpeed * dt
                                val consumed = scrollState.scrollBy(signedScroll)
                                if (consumed == 0f) break
                                applyInStripPosition(lastPointerRoot)
                            }
                        }
                    }

                    try {
                        applyInStripPosition(lastPointerRoot)
                        while (true) {
                            applyInStripPosition(lastPointerRoot)
                            ensureStripAutoScroll()

                            val nextEv = awaitPointerEvent(PointerEventPass.Main)
                            val ch = nextEv.changes.firstOrNull { it.id == down.id } ?: break
                            ch.consume()
                            lastPointerRoot = toRoot(ch.position)
                            if (!ch.pressed) break
                        }
                    } finally {
                        autoScrollJob?.cancel()
                        currentDragCallback(null, 0f)
                    }
                }
            }
            .graphicsLayer {
                translationX = if (isBeingDraggedInStrip) {
                    TabStripDragMath.draggedTabTranslationPx(
                        clampedLeftPx = activeClampedLeftPx,
                        slotIndex = currentLogicalIndex,
                        tabWidthPx = tabWidthPx(),
                        tabCount = currentVisibleTabCount,
                        isRtl = currentIsRtl,
                    )
                } else {
                    slideAnim.value + slideTracker.pendingDeltaPx
                }
            }
            .then(interactiveTail),
        contentAlignment = Alignment.BottomStart,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    top = if (selected || isBeingDraggedInStrip) TabTopGap else TabTopGap + 2.dp,
                    end = if (selected || isBeingDraggedInStrip) 0.dp else 2.dp,
                    bottom = if (selected || isBeingDraggedInStrip) 0.dp else 2.dp,
                )
                .then(
                    if (activeLook) {
                        Modifier.drawBehind { drawPath(chromeTabPath(size, TabFlare.toPx(), TabCorner.toPx()), activeColor) }
                    } else {
                        Modifier.clip(shape).background(pillColor)
                            .hoverHighlight(cs.onSurface.copy(alpha = 0.08f), shape, enabled = !dropHover && !selected && !isBeingDraggedInStrip, source = hover)
                    },
                ),
        )
        Row(
            // Same top gap as the tab shape, so the contents are centred in the tab and not in the strip.
            Modifier.fillMaxSize()
                .padding(top = TabTopGap, start = if (roomForPadding) 12.dp else 8.dp, end = if (showClose) 0.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showIcon) {
                TabPathIcon(path = tab.path, selected = selected || isBeingDraggedInStrip)
            }
            Text(
                tabTitle, Modifier.weight(1f).padding(start = if (showIcon) 8.dp else 0.dp, end = if (showClose) 0.dp else 4.dp),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (selected || isBeingDraggedInStrip) cs.onSurface else cs.onSurfaceVariant,
            )
            if (showClose) {
                val closeHover = remember { MutableInteractionSource() }
                DisposableEffect(Unit) {
                    onDispose { closeBoundsInRoot = null }
                }
                ActionTooltip(closeTabTooltip) {
                    Box(
                        Modifier.size(48.dp)
                            .onGloballyPositioned { closeBoundsInRoot = it.boundsInRoot() }
                            .keyboardFocusableItem(
                                shape = CircleShape,
                                onActivate = { _, _ -> vm.closeTab(tab.id) },
                            )
                            .clip(CircleShape)
                            .hoverable(closeHover)
                            .mouseGestures(
                                "close${tab.id}",
                                role = Role.Button,
                                contentDescription = closeTabDesc,
                                onClickLabel = closeTabNamedLabel,
                                onClick = { _, _, _ -> vm.closeTab(tab.id) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(28.dp).clip(CircleShape)
                                .hoverHighlight(cs.onSurface.copy(alpha = 0.14f), CircleShape, source = closeHover),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Close, null, Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The active tab's outline, as in Chrome: rounded top corners, and bottom corners that flare out into the toolbar
 * below. The tab body spans 0..width; the flares reach [flare] beyond each side, so the neighbours keep their width.
 * Needs size.height ≥ top + flare (34 dp ≥ 20 dp).
 */
private fun chromeTabPath(size: Size, flare: Float, top: Float): Path = Path().apply {
    val w = size.width
    val h = size.height
    moveTo(-flare, h)
    // Left flare: quarter circle centred at (-flare, h - flare), from its bottom to its right.
    arcTo(Rect(-2 * flare, h - 2 * flare, 0f, h), 90f, -90f, false)
    lineTo(0f, top)
    arcTo(Rect(0f, 0f, 2 * top, 2 * top), 180f, 90f, false)
    lineTo(w - top, 0f)
    arcTo(Rect(w - 2 * top, 0f, w, 2 * top), 270f, 90f, false)
    lineTo(w, h - flare)
    // Right flare: quarter circle centred at (w + flare, h - flare), from its left to its bottom.
    arcTo(Rect(w, h - 2 * flare, w + 2 * flare, h), 180f, -90f, false)
    close()
}
