// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.chrome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.mutableIntStateOf
import com.droid.wayfinder.data.browse.GhostTracker
import com.droid.wayfinder.data.browse.Ghosted
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.droid.wayfinder.data.browse.AnimationKind
import com.droid.wayfinder.data.browse.ColorTag
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Eject
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droid.wayfinder.R
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.platform.stringResource
import com.droid.wayfinder.ui.ActionTooltip
import com.droid.wayfinder.ui.DelayedLoadingIndicator
import com.droid.wayfinder.ui.LazyListScrollbar
import com.droid.wayfinder.ui.LocalUiPrefs
import com.droid.wayfinder.ui.benchmark.BenchmarkTargets
import com.droid.wayfinder.ui.browser.AppState
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LocalFocusCoordinator
import com.droid.wayfinder.ui.browser.Mount
import com.droid.wayfinder.ui.browser.TreeState
import com.droid.wayfinder.ui.browser.label
import com.droid.wayfinder.ui.list.DropboxIcon
import com.droid.wayfinder.ui.list.LocalDrag
import com.droid.wayfinder.ui.list.LocalMenu
import com.droid.wayfinder.ui.list.MenuController
import com.droid.wayfinder.ui.list.OneDriveIcon
import com.droid.wayfinder.ui.list.StarColor
import com.droid.wayfinder.ui.list.driveMenu
import com.droid.wayfinder.ui.list.dropboxAccountMenu
import com.droid.wayfinder.ui.list.icon
import com.droid.wayfinder.ui.list.mountMenu
import com.droid.wayfinder.ui.list.oneDriveAccountMenu
import com.droid.wayfinder.ui.list.pinIcon
import com.droid.wayfinder.ui.list.rootIcon
import com.droid.wayfinder.ui.list.sidebarMenu
import com.droid.wayfinder.ui.list.sidebarSectionMenu
import com.droid.wayfinder.ui.list.tint
import com.droid.wayfinder.ui.browser.keyboardFocusableItem
import com.droid.wayfinder.ui.hoverHighlight
import com.droid.wayfinder.ui.list.dropTarget
import com.droid.wayfinder.ui.list.mouseGestures
import com.droid.wayfinder.ui.list.wheelScroll
import com.droid.wayfinder.ui.revealFraction

@androidx.compose.runtime.Immutable
private data class TreeRowData(
    val path: String, val label: String, val icon: ImageVector, val tint: Color?, val depth: Int,
    val expanded: Boolean, val loading: Boolean, val expandable: Boolean,
    val subtitle: String? = null,
    val oneDriveAccount: com.droid.wayfinder.data.cloud.OneDriveAccount? = null,
    val dropboxAccount: com.droid.wayfinder.data.cloud.DropboxAccount? = null,
)

/** How long an expand or collapse click waits for the folder's rows to change (a network folder can take seconds to list). */
private const val TREE_EXPAND_WAIT_NANOS = 5_000_000_000L

/** Ghost rows are dropped after this even if their animation never completes. */
private const val TREE_GHOST_SAFETY_MS = 600L

/**
 * Rows of a reveal that animate: those that fit below the clicked folder, plus this many more as a margin. The rest
 * are below the fold: on expand they join the list when the animation ends, on collapse they leave at once.
 * Too few animated rows would make rows that are on screen jump.
 */
private const val TREE_ANIMATION_MARGIN_ROWS = 1

/** An opening block gets its rows as its edge reaches them, this many early, so one frame never builds them all. */
private const val TREE_REVEAL_LEAD_ROWS = 2

/** The least height of a tree row: a guess that is too low only animates a row or two too many. */
private val TREE_ROW_MIN_HEIGHT = 48.dp

/** The rows of one user-triggered expand or collapse. They move as ONE block, like the Settings tile, not row by row. */
private class RevealGroup(val keys: List<String>, val entering: Boolean) {
    private val index = keys.withIndex().associate { it.value to it.index }
    val progress = Animatable(if (entering) 0f else 1f)
    val fade = Animatable(if (entering) 0f else 1f)

    private val reached by derivedStateOf {
        if (entering) ceil(progress.value * keys.size).toInt() + TREE_REVEAL_LEAD_ROWS else keys.size
    }

    fun covers(key: String) = key in index

    /** False for a row of an opening block that its edge hasn't come near yet: the list doesn't have it so far. */
    fun isReached(key: String): Boolean = (index[key] ?: -1) < reached

    /** Share of this row's height shown. Rows fill top-down, so the block's edge sweeps like expandVertically. */
    fun heightOf(key: String): Float {
        val i = index[key] ?: return 1f
        return ((progress.value * keys.size) - i).coerceIn(0f, 1f)
    }

    suspend fun run(height: AnimationSpec<Float>, fadeSpec: AnimationSpec<Float>) = coroutineScope {
        val goal = if (entering) 1f else 0f
        launch { fade.animateTo(goal, fadeSpec) }
        progress.animateTo(goal, height)
    }
}

/**
 * Tree rows that appeared or left because the user expanded or collapsed a folder, so they can animate as a block.
 * Rows that Wayfinder adds by itself (opening the tree to the current folder at startup, on navigation, or with
 * Locate) don't animate.
 */
private class TreeReveal {
    private val trackers = List(5) { GhostTracker<TreeRowData> { it.revealKey() } }
    private var knownKeys: Set<String>? = null
    private var lastInput: List<List<TreeRowData>>? = null
    private var lastWoven: List<List<Ghosted<TreeRowData>>> = emptyList()
    private var expandedAtNanos: Long? = null
    private var collapsedAtNanos: Long? = null
    private var toggledPath: String? = null
    var group: RevealGroup? = null
        private set
    val version = mutableIntStateOf(0)

    fun expandClicked() { expandedAtNanos = System.nanoTime() }
    fun collapseClicked() { collapsedAtNanos = System.nanoTime() }

    /** Expands or collapses [path] the way a click does: marks the click, so the rows animate, then toggles. */
    fun toggle(vm: BrowserViewModel, path: String) {
        toggledPath = path
        if (path in vm.tree.value.expanded) collapseClicked() else expandClicked()
        vm.toggleTree(path)
    }

    private fun fresh(at: Long?) = at != null && System.nanoTime() - at < TREE_EXPAND_WAIT_NANOS

    /** The rows the list shows now: all of [rows], except those an opening block hasn't reached yet. */
    fun shown(rows: List<Ghosted<TreeRowData>>): List<Ghosted<TreeRowData>> {
        val g = group ?: return rows
        return rows.filter { g.isReached(it.item.revealKey()) }
    }

    /** [roomBelow] says how many rows fit on screen below a folder's row; it is read only when a reveal starts. */
    fun sync(lists: List<List<TreeRowData>>, animate: Boolean, roomBelow: (String?) -> Int): List<List<Ghosted<TreeRowData>>> {
        // A plain recomposition must not drop ghosts that are still animating.
        if (lists == lastInput) return lastWoven
        lastInput = lists
        val keys = lists.flatten().mapTo(HashSet()) { it.revealKey() }
        val previous = knownKeys
        knownKeys = keys
        val collapsing = animate && previous != null && fresh(collapsedAtNanos)
        var woven = lists.mapIndexed { i, rows -> trackers[i].sync(rows, keepGone = collapsing) }
        lastWoven = woven
        if (previous == null) return woven
        val ghostKeys = woven.flatten().filter { it.ghost }.map { it.item.revealKey() }
        if (collapsing && ghostKeys.isNotEmpty()) {
            collapsedAtNanos = null
            // Ghosts below the animated rows (and the fold) leave at once: nothing on screen moves for them.
            val animated = animatedRows(roomBelow)
            val below = ghostKeys.drop(animated).toHashSet()
            group = RevealGroup(ghostKeys.take(animated), entering = false)
            if (below.isNotEmpty()) {
                woven = woven.map { rows -> rows.filter { !(it.ghost && it.item.revealKey() in below) } }
                lastWoven = woven
            }
        } else if (animate) {
            val added = lists.flatten().map { it.revealKey() }.filter { it !in previous }
            if (added.isNotEmpty() && fresh(expandedAtNanos)) {
                expandedAtNanos = null
                val animated = animatedRows(roomBelow)
                val below = added.drop(animated).toHashSet()
                group = RevealGroup(added.take(animated), entering = true)
                if (below.isNotEmpty()) {
                    // Added back when the animation ends: finish() re-reads the lists.
                    woven = woven.map { rows -> rows.filter { it.item.revealKey() !in below } }
                    lastWoven = woven
                }
            }
        }
        return woven
    }

    private fun animatedRows(roomBelow: (String?) -> Int): Int =
        Snapshot.withoutReadObservation { roomBelow(toggledPath) } + TREE_ANIMATION_MARGIN_ROWS

    fun finish(g: RevealGroup) {
        if (group !== g) return
        group = null
        trackers.forEach { it.clear() }
        lastInput = null
        version.intValue++
    }
}

private fun TreeRowData.revealKey() = "$depth:$path"

/** Every tree row's key in the list starts with this, so [rowsBelow] can tell them from pins and tags. */
private const val TREE_KEY = "tree"

/** How many tree rows fit on screen below the row of the folder [path]; all that fit when its row isn't on screen. */
private fun LazyListState.rowsBelow(path: String?, rowHeightPx: Float): Int {
    val info = layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { (it.key as? String)?.run { startsWith(TREE_KEY) && endsWith(":$path") } == true }
    val top = row?.let { it.offset + it.size } ?: info.viewportStartOffset
    return ceil((info.viewportEndOffset - top) / rowHeightPx).toInt().coerceAtLeast(0)
}

private fun flatten(
    path: String, label: String, icon: ImageVector, tint: Color?, depth: Int, s: AppState, tree: TreeState, out: MutableList<TreeRowData>,
    subtitle: String? = null,
    oneDriveAccount: com.droid.wayfinder.data.cloud.OneDriveAccount? = null,
    dropboxAccount: com.droid.wayfinder.data.cloud.DropboxAccount? = null,
) {
    val expanded = path in tree.expanded
    val kids = tree.children[path]
    out += TreeRowData(path, label, icon, tint, depth, expanded, path in tree.loading, kids == null || kids.isNotEmpty(), subtitle, oneDriveAccount, dropboxAccount)
    if (expanded && kids != null) {
        kids.filter { s.showHidden || !it.isHidden }.forEach {
            flatten(it.path, it.name, if (it.isShare) Icons.Outlined.FolderShared else Icons.Outlined.Folder, null, depth + 1, s, tree, out)
        }
    }
}

@Composable
fun Sidebar(vm: BrowserViewModel, s: AppState, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val menu = LocalMenu.current
    val fm = LocalFocusManager.current
    val focusCoord = LocalFocusCoordinator.current
    val scope = rememberCoroutineScope()
    val tree by vm.tree.collectAsState()
    val activePath = s.active.path
    // Inside an archive the tree highlights the folder that holds the .zip.
    val treePath = FsPath.zipSplit(activePath)?.first?.let { FsPath.parent(it) } ?: activePath
    val vis = s.sidebarVisibility
    val locations = remember(s.roots, tree, s.showHidden) {
        buildList {
            s.roots.forEach {
                flatten(it.path, it.label, rootIcon(it.removable), null, 0, s, tree, this, it.subtitle)
            }
        }
    }
    val oneDriveRows = remember(s.oneDriveAccounts, tree, s.showHidden, vis.oneDrive) {
        if (!vis.oneDrive) emptyList() else buildList {
            s.oneDriveAccounts.forEach { acc ->
                flatten(
                    acc.rootPath,
                    acc.sidebarTitle,
                    Icons.Outlined.Cloud,
                    null,
                    0,
                    s,
                    tree,
                    this,
                    acc.sidebarSubtitle,
                    oneDriveAccount = acc,
                )
            }
        }
    }
    val dropboxRows = remember(s.dropboxAccounts, tree, s.showHidden, vis.dropbox) {
        if (!vis.dropbox) emptyList() else buildList {
            s.dropboxAccounts.forEach { acc ->
                flatten(
                    acc.rootPath,
                    acc.sidebarTitle,
                    Icons.Outlined.Cloud,
                    null,
                    0,
                    s,
                    tree,
                    this,
                    acc.sidebarSubtitle,
                    dropboxAccount = acc,
                )
            }
        }
    }
    // Saved servers first (with eject buttons)
    val mountRows = remember(s.mounts, tree, s.showHidden, vis.networkAndCloud) {
        if (!vis.networkAndCloud) emptyList() else buildList {
            s.mounts.forEach { m ->
                flatten(m.path, m.label, Icons.Outlined.Dns, null, 0, s, tree, this)
            }
        }
    }
    val network = remember(s.network, s.mounts, tree, s.showHidden, vis.networkAndCloud) {
        if (!vis.networkAndCloud) emptyList() else {
            val mounted = s.mounts.mapTo(HashSet()) { it.path }
            buildList { s.network.filter { it.path !in mounted }.forEach { flatten(it.path, it.name, it.icon(), null, 0, s, tree, this) } }
        }
    }
    val uiPrefs = LocalUiPrefs.current
    val treeReveal = remember { TreeReveal() }
    treeReveal.version.intValue // finish() bumps it so the ghosts are dropped
    val listState = rememberLazyListState()
    val rowHeightPx = with(LocalDensity.current) { TREE_ROW_MIN_HEIGHT.toPx() }
    val woven = treeReveal.sync(
        listOf(locations, oneDriveRows, dropboxRows, mountRows, network), uiPrefs.animates(AnimationKind.TreeExpand),
    ) { path -> listState.rowsBelow(path, rowHeightPx) }
    val revealGroup = treeReveal.group
    val growSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val shrinkSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val fadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(revealGroup) {
        val g = revealGroup ?: return@LaunchedEffect
        withTimeoutOrNull(TREE_GHOST_SAFETY_MS) { g.run(if (g.entering) growSpec else shrinkSpec, if (g.entering) fadeInSpec else fadeOutSpec) }
        treeReveal.finish(g)
    }
    val locStart = remember { IntArray(1) }
    // A removable drive's root row shows an eject button.
    fun isRemovableRoot(r: TreeRowData) = r.depth == 0 && s.roots.any { it.removable && it.path == r.path }
    // Lets the benchmark and the startup training expand rows the way a click does. Cleared on dispose, so a closed
    // window (or a finished test) is never kept alive or called.
    DisposableEffect(vm, treeReveal, listState) {
        val toggle: (String) -> Unit = { path -> treeReveal.toggle(vm, path) }
        val scrollToLocations: suspend () -> Unit = { listState.scrollToItem((locStart[0] - 1).coerceAtLeast(0)) }
        BenchmarkTargets.treeToggle = toggle
        BenchmarkTargets.treeScrollToLocations = scrollToLocations
        onDispose {
            if (BenchmarkTargets.treeToggle === toggle) BenchmarkTargets.treeToggle = null
            if (BenchmarkTargets.treeScrollToLocations === scrollToLocations) BenchmarkTargets.treeScrollToLocations = null
        }
    }
    val currentLocations by rememberUpdatedState(locations)
    val currentTarget by rememberUpdatedState(treePath)
    // Alt+Shift+L: wait for the ancestors to load, then scroll the located folder into view.
    LaunchedEffect(s.treeLocate) {
        if (s.treeLocate == 0) return@LaunchedEffect
        repeat(40) {
            val i = currentLocations.indexOfFirst { it.path == currentTarget }
            if (i >= 0) { listState.animateScrollToItem((locStart[0] + i - 3).coerceAtLeast(0)); return@LaunchedEffect }
            delay(100)
        }
    }
    Box(
        modifier.onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown || e.isCtrlPressed || e.isAltPressed || e.isMetaPressed) return@onPreviewKeyEvent false
            when (e.key) {
                Key.DirectionDown -> {
                    val moved = fm.moveFocus(FocusDirection.Down)
                    if (!moved && listState.canScrollForward) {
                        scope.launch {
                            listState.scrollBy(96f)
                            fm.moveFocus(FocusDirection.Down)
                        }
                    }
                    true
                }
                Key.DirectionUp -> {
                    if (focusCoord.firstSidebarItemFocused) {
                        true
                    } else {
                        val moved = fm.moveFocus(FocusDirection.Up)
                        if (!moved && listState.canScrollBackward) {
                            scope.launch {
                                listState.scrollBy(-96f)
                                fm.moveFocus(FocusDirection.Up)
                            }
                        }
                        true
                    }
                }
                else -> false
            }
        },
    ) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 8.dp)
                .wheelScroll(listState, uiPrefs.wheelRows, uiPrefs.animates(AnimationKind.SmoothScroll)),
            listState,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
        var n = 0
        item { SectionTitle(stringResource(R.string.quick_access_section)) }; n++
        item {
            val recentsFocus = remember { FocusRequester() }
            androidx.compose.runtime.DisposableEffect(recentsFocus) {
                focusCoord.activeSidebarRequester = recentsFocus
                onDispose {
                    if (focusCoord.activeSidebarRequester === recentsFocus) {
                        focusCoord.activeSidebarRequester = null
                    }
                }
            }
            SidebarItem(
                stringResource(R.string.nav_recents), Icons.Outlined.History, 0, activePath == FsPath.RECENTS_ROOT, null,
                focusRequester = recentsFocus,
                onFocusChanged = { focusCoord.firstSidebarItemFocused = it },
                onClick = { vm.navigate(FsPath.RECENTS_ROOT) }, onMiddle = { vm.newTab(FsPath.RECENTS_ROOT, activate = false) },
                onSecondary = { menu.show(it, sidebarMenu(vm, s, FsPath.RECENTS_ROOT, false)) },
            )
        }; n++
        item {
            SidebarItem(
                stringResource(R.string.nav_starred), Icons.Outlined.StarOutline, 0, activePath == FsPath.STARRED_ROOT, FsPath.STARRED_ROOT,
                tint = if (s.marks.starred.isNotEmpty()) StarColor else null,
                onClick = { vm.navigate(FsPath.STARRED_ROOT) }, onMiddle = { vm.newTab(FsPath.STARRED_ROOT, activate = false) },
                onSecondary = { menu.show(it, sidebarMenu(vm, s, FsPath.STARRED_ROOT, false)) },
            )
        }; n++
        item { Divider() }; n++
        item { SectionTitle(stringResource(R.string.pinned_section)) }; n++
        if (s.pins.isEmpty()) {
            item {
                Text("Right-click a file or folder and choose “Pin to sidebar”", Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            n++
        }
        items(s.pins, key = { "pin$it" }) { p ->
            val isLocalFile by androidx.compose.runtime.produceState(initialValue = false, key1 = p) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    FsPath.isLocalFile(p) && java.io.File(p).isFile
                }
            }
            SidebarItem(
                label = s.titleOf(p), icon = pinIcon(p, isKnownFile = isLocalFile), depth = 0,
                selected = p == activePath || (isLocalFile && p in s.active.selection),
                dropPath = p.takeIf { !isLocalFile },
                trailing = { HeaderAction(Icons.Filled.PushPin, stringResource(R.string.action_unpin_item, s.titleOf(p))) { vm.unpin(p) } },
                onClick = { vm.openPinned(p) }, onMiddle = { vm.openPinned(p, newTab = true) },
                onSecondary = { menu.show(it, sidebarMenu(vm, s, p, true)) },
            )
        }
        n += s.pins.size
        item { Divider() }; n++
        item {
            SectionTitle(stringResource(R.string.locations_section), trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    HeaderAction(
                        icon = Icons.Outlined.MyLocation,
                        tooltip = stringResource(R.string.tooltip_locate_active_folder),
                        contentDesc = stringResource(R.string.palette_locate_folder),
                    ) { vm.locateInTree() }
                    HeaderAction(Icons.Outlined.UnfoldLess, stringResource(R.string.palette_collapse_tree)) { vm.collapseTree() }
                }
            })
        }; n++
        locStart[0] = n
        // Roots nest (Home is also under "/"), so one folder can show twice, always at different depths.
        items(treeReveal.shown(woven[0]), key = { "${TREE_KEY}0:${it.item.revealKey()}" }) { g -> TreeItem(vm, g.item, treePath, menu, pinned = g.item.path in s.pins, removableRoot = isRemovableRoot(g.item), treeReveal = treeReveal, ghost = g.ghost) }
        // Drives that are not mounted: a click mounts one (the Polkit agent may ask for a password) and opens it.
        items(s.unmountedDrives, key = { "drive${it.device}" }) { drive ->
            SidebarItem(
                label = drive.displayName,
                icon = rootIcon(removable = true),
                depth = 0,
                selected = false,
                dropPath = null,
                subtitle = "Not mounted",
                loading = s.mountingDrive == drive.device,
                onClick = { vm.mountDrive(drive) },
            )
        }
        // Microsoft OneDrive (Personal + Microsoft 365) via Graph v1.0
        if (vis.oneDrive) {
            item { Divider() }
            item {
                val addOneDriveDesc = stringResource(R.string.onedrive_add_account)
                SectionTitle(
                    text = stringResource(R.string.onedrive_section),
                    onSecondary = { menu.show(it, sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.OneDrive)) },
                    trailing = {
                        HeaderAction(Icons.Outlined.Add, addOneDriveDesc) { vm.showConnectOneDriveDialog() }
                    },
                )
            }
            if (oneDriveRows.isEmpty()) {
                item(key = "onedrive_empty") {
                    SidebarItem(
                        label = stringResource(R.string.onedrive_sign_in_prompt),
                        icon = Icons.Outlined.Cloud,
                        depth = 0,
                        selected = false,
                        dropPath = null,
                        subtitle = stringResource(R.string.onedrive_sign_in_subtitle),
                        iconComposable = { OneDriveIcon(Modifier.size(20.dp)) },
                        onClick = { vm.showConnectOneDriveDialog() },
                        onSecondary = { menu.show(it, sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.OneDrive)) },
                    )
                }
            } else {
                items(treeReveal.shown(woven[1]), key = { "${TREE_KEY}1:${it.item.revealKey()}" }) { g ->
                    TreeItem(vm, g.item, activePath, menu, pinned = g.item.path in s.pins, removableRoot = isRemovableRoot(g.item), treeReveal = treeReveal, ghost = g.ghost)
                }
            }
        }

        // Dropbox (Personal + Business / Team Space) via HTTP API v2
        if (vis.dropbox) {
            item { Divider() }
            item {
                val addDropboxDesc = stringResource(R.string.dropbox_add_account)
                SectionTitle(
                    text = stringResource(R.string.dropbox_section),
                    badge = stringResource(R.string.badge_beta),
                    onSecondary = { menu.show(it, sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.Dropbox)) },
                    trailing = {
                        HeaderAction(Icons.Outlined.Add, addDropboxDesc) { vm.showConnectDropboxDialog() }
                    },
                )
            }
            if (dropboxRows.isEmpty()) {
                item(key = "dropbox_empty") {
                    SidebarItem(
                        label = stringResource(R.string.dropbox_sign_in_prompt),
                        icon = Icons.Outlined.Cloud,
                        depth = 0,
                        selected = false,
                        dropPath = null,
                        subtitle = stringResource(R.string.dropbox_sign_in_subtitle),
                        iconComposable = { DropboxIcon(Modifier.size(20.dp)) },
                        onClick = { vm.showConnectDropboxDialog() },
                        onSecondary = { menu.show(it, sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.Dropbox)) },
                    )
                }
            } else {
                items(treeReveal.shown(woven[2]), key = { "${TREE_KEY}2:${it.item.revealKey()}" }) { g ->
                    TreeItem(vm, g.item, activePath, menu, pinned = g.item.path in s.pins, removableRoot = isRemovableRoot(g.item), treeReveal = treeReveal, ghost = g.ghost)
                }
            }
        }

        if (vis.networkAndCloud) {
            item { Divider() }
            item {
                SectionTitle(
                    text = stringResource(R.string.network_and_cloud_section),
                    onSecondary = { menu.show(it, sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.NetworkAndCloud)) },
                    trailing = {
                        if (s.scanning) {
                            val progress by vm.scanProgress.collectAsState()
                            CircularProgressIndicator({ progress }, Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else HeaderAction(Icons.Outlined.Refresh, stringResource(R.string.action_rescan_network)) { vm.navigate(FsPath.SMB_ROOT); vm.refresh() }
                    },
                )
            }
            items(treeReveal.shown(woven[3]), key = { "${TREE_KEY}3:${it.item.revealKey()}" }) { g ->
                val r = g.item
                TreeItem(vm, r, activePath, menu, pinned = r.path in s.pins, removableRoot = isRemovableRoot(r), mount = if (r.depth == 0) s.mounts.firstOrNull { it.path == r.path } else null, treeReveal = treeReveal, ghost = g.ghost)
            }
            items(treeReveal.shown(woven[4]), key = { "${TREE_KEY}4:${it.item.revealKey()}" }) { g -> TreeItem(vm, g.item, activePath, menu, pinned = g.item.path in s.pins, removableRoot = isRemovableRoot(g.item), treeReveal = treeReveal, ghost = g.ghost) }
            item {
                SidebarItem("Connect to Server…", Icons.Outlined.Add, 0, false, null, null, onClick = { vm.showConnectDialog() })
            }
        }

        item { Divider() }
        item {
            SidebarItem(
                stringResource(R.string.nav_trash), Icons.Outlined.Delete, 0, activePath == FsPath.TRASH_ROOT, FsPath.TRASH_ROOT,
                onClick = { vm.navigate(FsPath.TRASH_ROOT) },
                onSecondary = { menu.show(it, sidebarMenu(vm, s, FsPath.TRASH_ROOT, false)) },
            )
        }
        if (vis.colorTags) {
            item { Divider() }
            item {
                SectionTitle(
                    text = stringResource(R.string.color_tags_section),
                    onSecondary = { menu.show(it, sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.ColorTags)) },
                )
            }
            items(ColorTag.entries, key = { "tag${it.name}" }) { t ->
                val path = FsPath.tagPath(t)
                val count = s.marks.tags.count { t in it.value }
                SidebarItem(
                    t.label, Icons.Filled.Circle, 0, activePath == path, path, tint = Color(t.argb),
                    trailing = if (count > 0) ({ Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant) }) else null,
                    onClick = { vm.navigate(path) }, onMiddle = { vm.newTab(path, activate = false) },
                    onSecondary = { menu.show(it, sidebarMenu(vm, s, path, false) + sidebarSectionMenu(vm, com.droid.wayfinder.data.browse.SidebarModule.ColorTags)) },
                )
            }
        }
        item { Divider() }
        item(key = "customize_sidebar") {
            SidebarItem(
                label = stringResource(R.string.action_customize_sidebar),
                icon = Icons.Outlined.Settings,
                depth = 0,
                selected = false,
                dropPath = null,
                onClick = { vm.showSettings(com.droid.wayfinder.data.browse.SettingsSection.Integrations) },
            )
        }
        item { Box(Modifier.height(12.dp)) }
        }
        // Nudged outwards so the thumb clears the tiles; the track keeps its size and the list its padding.
        LazyListScrollbar(listState, Modifier.align(Alignment.CenterEnd).offset(x = 2.dp))
    }
}

@Composable
private fun HeaderAction(
    icon: ImageVector,
    tooltip: String,
    contentDesc: String = tooltip,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    ActionTooltip(tooltip) {
        Box(
            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .keyboardFocusableItem(shape = CircleShape, onActivate = { _, _ -> onClick() })
                .clip(RoundedCornerShape(24.dp))
                .hoverHighlight(cs.onSurface.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                .mouseGestures(contentDesc, role = Role.Button, contentDescription = contentDesc, onClickLabel = contentDesc, onClick = { _, _, _ -> onClick() }),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant) }
    }
}

@Composable
private fun TreeItem(
    vm: BrowserViewModel,
    r: TreeRowData,
    activePath: String,
    menu: MenuController,
    pinned: Boolean,
    removableRoot: Boolean,
    mount: Mount? = null,
    treeReveal: TreeReveal? = null,
    ghost: Boolean = false,
) {
    val oneDriveAcc = r.oneDriveAccount
    val dropboxAcc = r.dropboxAccount
    val selected = when {
        oneDriveAcc != null && !r.expanded ->
            activePath == oneDriveAcc.rootPath || FsPath.isWithin(oneDriveAcc.rootPath, activePath)
        dropboxAcc != null && !r.expanded ->
            activePath == dropboxAcc.rootPath || FsPath.isWithin(dropboxAcc.rootPath, activePath)
        else -> r.path == activePath
    }
    // The rows of the folder just expanded or collapsed move as one block (RevealGroup).
    val group = treeReveal?.group?.takeIf { it.covers(r.revealKey()) }
    SidebarItem(
        label = r.label, icon = r.icon, depth = r.depth, selected = selected,
        dropPath = r.path.takeIf { !FsPath.isVirtual(it) && (!FsPath.isSmb(it) || FsPath.parseSmb(it).share != null) },
        subtitle = r.subtitle,
        iconComposable = when {
            oneDriveAcc != null -> ({ OneDriveIcon(Modifier.size(20.dp)) })
            dropboxAcc != null -> ({ DropboxIcon(Modifier.size(20.dp)) })
            else -> null
        },
        expandable = r.expandable, expanded = r.expanded, loading = r.loading, onToggle = {
            if (treeReveal != null) treeReveal.toggle(vm, r.path) else vm.toggleTree(r.path)
        },
        trailing = when {
            oneDriveAcc != null -> ({
                HeaderAction(Icons.Outlined.Eject, stringResource(R.string.action_sign_out_item, oneDriveAcc.email)) { vm.signOutOneDrive(oneDriveAcc.accountId) }
            })
            dropboxAcc != null -> ({
                HeaderAction(Icons.Outlined.Eject, stringResource(R.string.action_sign_out_item, dropboxAcc.email)) { vm.signOutDropbox(dropboxAcc.accountId) }
            })
            mount != null -> ({
                val ejectDesc = stringResource(R.string.action_disconnect_item, mount.label)
                HeaderAction(Icons.Outlined.Eject, ejectDesc) { vm.eject(mount) }
            })
            removableRoot -> ({
                HeaderAction(Icons.Outlined.Eject, stringResource(R.string.action_disconnect_item, r.label)) { vm.unmount(r.path, r.label) }
            })
            pinned -> ({ HeaderAction(Icons.Filled.PushPin, stringResource(R.string.action_unpin_item, r.label)) { vm.unpin(r.path) } })
            else -> null
        },
        onClick = {
            when {
                oneDriveAcc != null -> vm.navigate(oneDriveAcc.rootPath)
                dropboxAcc != null -> vm.navigate(dropboxAcc.rootPath)
                else -> vm.navigate(r.path)
            }
        },
        onMiddle = {
            when {
                oneDriveAcc != null -> vm.newTab(oneDriveAcc.rootPath, activate = false)
                dropboxAcc != null -> vm.newTab(dropboxAcc.rootPath, activate = false)
                else -> vm.newTab(r.path, activate = false)
            }
        },
        onSecondary = {
            when {
                oneDriveAcc != null -> menu.show(it, oneDriveAccountMenu(vm, oneDriveAcc))
                dropboxAcc != null -> menu.show(it, dropboxAccountMenu(vm, dropboxAcc))
                else -> {
                    val base = sidebarMenu(vm, vm.state.value, r.path, pinned)
                    menu.show(it, if (mount != null) base + mountMenu(vm, mount) else if (r.depth == 0 && vm.isDriveMount(r.path)) base + driveMenu(vm, r.path) else base)
                }
            }
        },
        ghost = ghost,
        modifier = Modifier.revealFraction(
            progress = { group?.heightOf(r.revealKey()) ?: 1f },
            vertical = true,
            // Opening: the block fades in as one. Closing: each row fades as it shrinks, so nothing is gone before its gap is.
            fade = { group?.let { g -> if (g.entering) g.fade.value else g.heightOf(r.revealKey()) } ?: 1f },
        ),
    )
}

@Composable
private fun SectionTitle(
    text: String,
    badge: String? = null,
    onSecondary: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    var rootOrigin by remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val ctxMod = if (onSecondary != null) {
        Modifier
            .onGloballyPositioned { rootOrigin = it.boundsInRoot().topLeft }
            .pointerInput(onSecondary) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        if (event.buttons.isSecondaryPressed && !change.previousPressed && change.pressed) {
                            change.consume()
                            onSecondary(rootOrigin + change.position)
                        }
                    }
                }
            }
            .pointerInput(onSecondary, "longPress") {
                detectTapGestures(onLongPress = { offset -> onSecondary(rootOrigin + offset) })
            }
    } else {
        Modifier
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(ctxMod)
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text,
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (badge != null) {
                BetaBadge(badge)
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(vertical = 6.dp, horizontal = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun SidebarItem(
    label: String,
    icon: ImageVector,
    depth: Int,
    selected: Boolean,
    dropPath: String?,
    tint: Color? = null,
    subtitle: String? = null,
    badge: String? = null,
    iconComposable: (@Composable () -> Unit)? = null,
    expandable: Boolean = false,
    expanded: Boolean = false,
    loading: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    onToggle: () -> Unit = {},
    onClick: () -> Unit,
    onMiddle: () -> Unit = {},
    onSecondary: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
    ghost: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val focusCoord = LocalFocusCoordinator.current
    val effectiveRequester = focusRequester ?: remember { FocusRequester() }
    androidx.compose.runtime.DisposableEffect(effectiveRequester) {
        onDispose { focusCoord.removeSidebarItem(effectiveRequester) }
    }
    // A ghost row is only drawn while it folds away: no focus, hover, ripple or clicks.
    val live = !ghost
    val drag = LocalDrag.current
    val dropHover = drag.active && dropPath != null && drag.hover == dropPath
    val bg = when {
        dropHover -> cs.primaryContainer
        selected -> cs.secondaryContainer
        else -> Color.Transparent
    }
    // RIPPLE: the M3 press ripple. mouseGestures handles the click itself; this only watches the primary button.
    val ripples = LocalUiPrefs.current.animates(AnimationKind.Ripple)
    val press = remember { MutableInteractionSource() }
    val itemHeight = 48.dp
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.fillMaxWidth().heightIn(min = itemHeight)
            .then(if (!live) Modifier else Modifier
            .onGloballyPositioned { coords ->
                focusCoord.updateSidebarItem(effectiveRequester, coords.boundsInRoot().top)
            }
            .keyboardFocusableItem(
                shape = shape,
                focusRequester = effectiveRequester,
                onFocusChanged = onFocusChanged,
                onKeyDown = { e ->
                    when {
                        expandable && e.key == Key.DirectionRight && !expanded -> { onToggle(); true }
                        expandable && e.key == Key.DirectionLeft && expanded -> { onToggle(); true }
                        else -> false
                    }
                },
                onActivate = { _, _ -> onClick() },
                onContextMenu = onSecondary,
            ))
            .clip(shape).background(bg)
            .hoverHighlight(cs.onSurface.copy(alpha = 0.07f), shape, enabled = live && bg == Color.Transparent)
            .then(
                if (ripples && live) {
                    Modifier
                        .indication(press, ripple())
                        .pointerInput(press) {
                            awaitEachGesture {
                                // Initial pass: see the press before mouseGestures consumes it. Never consumes anything.
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                // Left button only: right-click opens the menu and middle-click a tab, without a ripple.
                                if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                                val pressed = PressInteraction.Press(down.position)
                                press.tryEmit(pressed)
                                val up = waitForUpOrCancellation(PointerEventPass.Initial)
                                press.tryEmit(if (up != null) PressInteraction.Release(pressed) else PressInteraction.Cancel(pressed))
                            }
                        }
                } else {
                    Modifier
                },
            )
            .then(if (!live) Modifier else Modifier.dropTarget(dropPath).mouseGestures(
                label + depth + dropPath + subtitle.orEmpty(),
                role = Role.Button,
                selected = selected,
                onClickLabel = "Open $label",
                onClick = { _, _, _ -> onClick() }, onMiddle = onMiddle,
                onSecondary = onSecondary ?: {}, onLongPress = onSecondary ?: {},
            ))
            .padding(start = 4.dp + 14.dp * depth, end = 10.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (expandable) {
            val toggleDesc = stringResource(if (expanded) R.string.action_collapse_folder else R.string.action_expand_folder, label)
            val toggleIconDesc = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand)
            ActionTooltip(toggleDesc) {
                Box(
                    Modifier.size(48.dp)
                        .keyboardFocusableItem(shape = CircleShape, onActivate = { _, _ -> onToggle() })
                        .clip(RoundedCornerShape(24.dp))
                        .mouseGestures(
                            "toggle$label$depth",
                            role = Role.Button,
                            contentDescription = toggleIconDesc,
                            onClickLabel = toggleDesc,
                            onClick = { _, _, _ -> onToggle() },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (loading) {
                        DelayedLoadingIndicator(Modifier.size(18.dp))
                    } else {
                        // The chevron turns to point down as the folder expands.
                        val chevronTurn = animateFloatAsState(
                            if (expanded) 90f else 0f,
                            MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "chevron",
                        )
                        Icon(
                            Icons.Outlined.ChevronRight, null,
                            Modifier.size(18.dp).graphicsLayer { rotationZ = chevronTurn.value }, tint = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                if (loading) DelayedLoadingIndicator(Modifier.size(18.dp))
            }
        }
        if (iconComposable != null) {
            Box(Modifier.padding(horizontal = 6.dp).size(20.dp), contentAlignment = Alignment.Center) {
                iconComposable()
            }
        } else {
            Icon(icon, null, Modifier.padding(horizontal = 6.dp).size(20.dp), tint = tint ?: if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(start = 4.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    label,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) cs.onSecondaryContainer else cs.onSurface,
                )
                if (badge != null) {
                    BetaBadge(badge, selected = selected)
                }
            }
            if (subtitle != null) {
                Text(
                    subtitle, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun BetaBadge(text: String, selected: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val containerColor = if (selected) cs.tertiaryContainer else cs.tertiaryContainer.copy(alpha = 0.85f)
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            color = cs.onTertiaryContainer,
        )
    }
}

/** Draggable divider that resizes the sidebar. */
@Composable
fun SidebarHandle(width: () -> Float, onWidth: (Float) -> Unit) {
    val density = LocalDensity.current
    val cur = remember { PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)) }
    val current by androidx.compose.runtime.rememberUpdatedState(width)
    var w = 0f
    Box(
        Modifier.width(6.dp).fillMaxHeight().pointerHoverIcon(cur).pointerInput(Unit) {
            detectHorizontalDragGestures(onDragStart = { w = current() }) { change, dx ->
                change.consume()
                w = (w + dx / density.density).coerceIn(160f, 420f)
                onWidth(w)
            }
        },
    )
}
