// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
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
import com.droid.wayfinder.data.FsPath
import com.droid.wayfinder.data.TabStripDragMath
import com.droid.wayfinder.platform.stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The strip left visible above a tab. */
private val TabTopGap = 6.dp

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

    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(cs.surfaceContainerHighest)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .onGloballyPositioned { coords ->
                    stripViewportOriginInRoot = coords.positionInRoot()
                    stripViewportWidthPx = coords.size.width.toFloat()
                },
        ) {
            val addBtn = 48.dp
            val tabW = ((maxWidth - addBtn - 4.dp) / s.tabs.size.coerceAtLeast(1)).coerceIn(76.dp, 220.dp)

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
                Modifier
                    .widthIn(max = this@BoxWithConstraints.maxWidth)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.Bottom,
            ) {
                Row(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxHeight()
                        .horizontalScroll(scrollState)
                        .onGloballyPositioned { coords ->
                            stripContentOriginInRoot = coords.positionInRoot()
                        },
                    verticalAlignment = Alignment.Bottom,
                ) {
                    s.tabs.forEachIndexed { index, tab ->
                        androidx.compose.runtime.key(tab.id) {
                            TabItem(
                                vm = vm,
                                s = s,
                                tab = tab,
                                width = tabW,
                                visualIndex = index,
                                logicalIndex = index,
                                visibleTabCount = s.tabs.size,
                                isFirstTab = index == 0,
                                isBeingDraggedInStrip = activeDragTabId == tab.id,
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
                val addHover = remember { MutableInteractionSource() }
                val addHovered by addHover.collectIsHoveredAsState()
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
                                .background(if (addHovered) cs.onSurface.copy(alpha = 0.12f) else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Add, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
                        }
                    }
                }
            }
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
    width: Dp,
    visualIndex: Int,
    logicalIndex: Int,
    visibleTabCount: Int,
    isFirstTab: Boolean = false,
    isBeingDraggedInStrip: Boolean = false,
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
    val hovered by hover.collectIsHoveredAsState()
    val drag = LocalDrag.current
    val dropHover = drag.hover == tab.path && drag.active
    val bg = when {
        dropHover -> cs.primaryContainer
        selected || isBeingDraggedInStrip -> cs.surfaceContainerLow
        hovered -> cs.onSurface.copy(alpha = 0.08f)
        else -> Color.Transparent
    }
    val shape = RoundedCornerShape(
        topStart = 12.dp,
        topEnd = 12.dp,
        bottomStart = if (selected || isBeingDraggedInStrip) 0.dp else 8.dp,
        bottomEnd = if (selected || isBeingDraggedInStrip) 0.dp else 8.dp,
    )
    val tabWidthPx = with(density) { width.toPx() }
    val signedTabWidthPx = if (isRtl) -tabWidthPx else tabWidthPx

    // Sub-frame-locked sibling slide animation: when another tab swaps across us, immediately compensate
    // in the same composition pass so there is zero 1-frame snap, then spring smoothly to 0f.
    val slideTracker = remember(tab.id) {
        object {
            var lastIdx: Int = visualIndex
            var pendingDeltaPx: Float = 0f
        }
    }
    val slideAnim = remember(tab.id) { Animatable(0f) }
    if (slideTracker.lastIdx != visualIndex) {
        if (!isBeingDraggedInStrip && tabWidthPx > 0f) {
            slideTracker.pendingDeltaPx += (slideTracker.lastIdx - visualIndex) * signedTabWidthPx
        } else {
            slideTracker.pendingDeltaPx = 0f
        }
        slideTracker.lastIdx = visualIndex
    }
    LaunchedEffect(visualIndex, isBeingDraggedInStrip) {
        val delta = slideTracker.pendingDeltaPx
        if (isBeingDraggedInStrip) {
            slideTracker.pendingDeltaPx = 0f
            slideAnim.snapTo(0f)
        } else if (delta != 0f) {
            val start = (slideAnim.value + delta).coerceIn(-tabWidthPx * 4f, tabWidthPx * 4f)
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
    val currentTabWidthPx by rememberUpdatedState(tabWidthPx)
    val currentLogicalIndex by rememberUpdatedState(logicalIndex)
    val currentVisibleTabCount by rememberUpdatedState(visibleTabCount)
    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentDragCallback by rememberUpdatedState(onInStripDragUpdate)

    var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var itemOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var closeBoundsInRoot by remember { mutableStateOf<Rect?>(null) }

    val showClose = selected || width >= 116.dp
    val showIcon = width > if (showClose) 104.dp else 72.dp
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
            .width(width)
            .heightIn(min = 48.dp)
            .fillMaxHeight()
            .zIndex(if (isBeingDraggedInStrip) 10f else if (slideAnim.isRunning) 2f else 0f)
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
                    val grabOffsetInTabPx = down.position.x.coerceIn(0f, currentTabWidthPx.coerceAtLeast(1f))
                    var lastPointerRoot = toRoot(firstDragChange.position)
                    var autoScrollJob: Job? = null

                    fun applyInStripPosition(pointerRoot: Offset) {
                        val contentX = pointerRoot.x - stripContentOriginInRoot().x
                        val count = currentAppState.tabs.size
                        val clampedLeft = TabStripDragMath.clampedDraggedLeftPx(
                            pointerContentX = contentX,
                            grabOffsetPx = grabOffsetInTabPx,
                            tabWidthPx = currentTabWidthPx,
                            tabCount = count,
                        )
                        currentDragCallback(tab.id, clampedLeft)
                        val curIdx = currentAppState.tabs.indexOfFirst { it.id == tab.id }
                        if (curIdx >= 0 && count > 1) {
                            val targetIdx = TabStripDragMath.targetReorderIndex(
                                clampedLeftPx = clampedLeft,
                                tabWidthPx = currentTabWidthPx,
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
                        tabWidthPx = currentTabWidthPx,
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
                .clip(shape)
                .background(bg),
        )
        Row(
            // Same top gap as the tab shape, so the contents are centred in the tab and not in the strip.
            Modifier.fillMaxSize()
                .padding(top = TabTopGap, start = if (width >= 96.dp) 12.dp else 8.dp, end = if (showClose) 0.dp else 8.dp),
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
                val closeHovered by closeHover.collectIsHoveredAsState()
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
                                .background(if (closeHovered) cs.onSurface.copy(alpha = 0.14f) else Color.Transparent),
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
