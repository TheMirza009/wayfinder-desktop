// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.list

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.graphicsLayer
import com.droid.wayfinder.data.browse.AnimationKind
import kotlinx.coroutines.flow.first
import androidx.compose.ui.input.pointer.PointerEventPass
import com.droid.wayfinder.R
import com.droid.wayfinder.data.browse.sortEntries
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.FontFamily
import com.droid.wayfinder.data.fs.FileInfo
import com.droid.wayfinder.data.browse.RecentsFilter
import com.droid.wayfinder.data.browse.SearchScope
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.ViewHeadline
import androidx.compose.material.icons.outlined.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.droid.wayfinder.data.browse.ColorTag
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.browse.FileKind
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.browse.MAX_COLUMN_WIDTH_DP
import com.droid.wayfinder.data.browse.MIN_COLUMN_WIDTH_DP
import com.droid.wayfinder.data.browse.MIN_NAME_COLUMN_WIDTH_DP
import com.droid.wayfinder.data.browse.SortKey
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.data.browse.formatSize
import com.droid.wayfinder.data.browse.headerLabel
import com.droid.wayfinder.platform.stringResource
import java.io.File
import kotlin.math.abs
import com.droid.wayfinder.ui.ActionTooltip
import com.droid.wayfinder.ui.DelayedLoadingIndicator
import com.droid.wayfinder.ui.HorizontalScrollbar
import com.droid.wayfinder.ui.LazyGridScrollbar
import com.droid.wayfinder.ui.LazyListScrollbar
import com.droid.wayfinder.ui.LocalUiPrefs
import com.droid.wayfinder.ui.benchmark.BenchmarkTargets
import com.droid.wayfinder.ui.browser.AppState
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.Dialog
import com.droid.wayfinder.ui.browser.LocalFocusCoordinator
import com.droid.wayfinder.ui.browser.OpStatus
import com.droid.wayfinder.ui.browser.TabState
import com.droid.wayfinder.ui.browser.label
import com.droid.wayfinder.ui.icuStringResource
import com.droid.wayfinder.ui.browser.focusRing
import com.droid.wayfinder.ui.browser.keyboardFocusableItem
import com.droid.wayfinder.ui.browser.trackContentAuxFocus
import com.droid.wayfinder.ui.hoverHighlight
import com.droid.wayfinder.ui.BoxWithSizeClass
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.flow.filter
import androidx.compose.runtime.mutableIntStateOf

/** Empty space around each item. Clicking it clears the selection, so it must be wide enough to hit. */
private val TILE_MARGIN = 6.dp
private val ROW_MARGIN = 2.dp

/** What a grid cell adds to the tile size the user picked. */
private val TILE_CELL_EXTRA = TILE_MARGIN * 2 + 6.dp

/** Space beside the grid; the end leaves room for the scrollbar. */
private val GRID_PADDING_START = 12.dp
private val GRID_PADDING_END = 16.dp

/** Height of a list row with its margins. */
private const val ROW_HEIGHT_DP = 52f

/** Holds per-tab scroll state so switching tabs keeps your place. */
/** Keeps one viewport of rows ahead and half a viewport behind already composed. */
private val RowCacheWindow = LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f, isNonScrollCachingEnabled = true)

class ScrollStates {
    val lists = HashMap<Long, LazyListState>()
    val grids = HashMap<Long, LazyGridState>()
    val lastPath = HashMap<Long, String>()
}

@Composable
fun ContentCard(vm: BrowserViewModel, s: AppState, modifier: Modifier) {
    val ops by vm.ops.collectAsState()
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxSize()) {
            val sec = s.secondary
            if (s.dualPane && sec != null) {
                Row(Modifier.weight(1f).fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pane(vm, s, s.mainTab, right = false, Modifier.weight(1f).fillMaxSize())
                    Pane(vm, s, sec, right = true, Modifier.weight(1f).fillMaxSize())
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth()) { FolderView(vm, s, s.active, active = true) }
            }
            if (s.statusBarVisible || ops.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val statusTab = s.active
                val statusVisible = statusTab.visibleEntries(s.showHidden)
                val statusSlice = remember(statusVisible, statusTab.selection, statusTab.searching, ops) {
                    val selectedFiles = statusTab.selectedEntries(s.showHidden)
                    StatusSlice(
                        itemCount = statusVisible.entries.size,
                        selectedCount = selectedFiles.size,
                        selectedFileBytes = selectedFiles.filter { !it.isDir }.sumOf { it.size },
                        selectionHasFiles = selectedFiles.any { !it.isDir },
                        searching = statusTab.searching,
                        ops = ops,
                    )
                }
                Box(Modifier.trackContentAuxFocus("status_bar")) {
                    StatusBar(vm, statusSlice)
                }
            }
        }
    }
}

/** One side of the dual-pane commander: a path header plus an independent folder view. */
@Composable
private fun Pane(vm: BrowserViewModel, s: AppState, tab: TabState, right: Boolean, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val active = s.rightActive == right
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.clip(shape)
            .border(if (active) 2.dp else 1.dp, if (active) cs.primary else cs.outlineVariant, shape)
            // Any press inside a pane focuses it first, so the click acts on that pane.
            .pointerInput(right) {
                awaitEachGesture {
                    awaitAnyDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    vm.activatePane(right)
                }
            },
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 32.dp).background(if (active) cs.secondaryContainer else cs.surfaceContainerLow)
                .dropTarget(tab.path.takeIf { !FsPath.isVirtual(it) }).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(16.dp), tint = if (active) cs.onSecondaryContainer else cs.onSurfaceVariant)
            Text(
                s.displayPath(tab.path, " / "), Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.StartEllipsis,
                color = if (active) cs.onSecondaryContainer else cs.onSurfaceVariant,
            )
            if (tab.loading) DelayedLoadingIndicator(Modifier.size(18.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { FolderView(vm, s, tab, active) }
    }
}

@Composable
private fun FolderView(vm: BrowserViewModel, s: AppState, tab: TabState, active: Boolean) {
    val visible = remember(tab.entries, tab.searchResults, tab.recentsFilter, tab.recentsNowMs, tab.sortKey, tab.sortAsc, s.showHidden, s.marks) { tab.visible(s.showHidden) }
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    val focusCoord = LocalFocusCoordinator.current
    val emptyPaneFocusable = active && visible.isEmpty()
    val emptyPaneRequester = remember { FocusRequester() }

    DisposableEffect(emptyPaneFocusable, emptyPaneRequester) {
        if (emptyPaneFocusable) focusCoord.activeFileListRequester = emptyPaneRequester
        onDispose {
            if (focusCoord.activeFileListRequester === emptyPaneRequester) {
                focusCoord.activeFileListRequester = null
            }
        }
    }
    LaunchedEffect(active, tab.id, tab.path, emptyPaneFocusable) {
        if (emptyPaneFocusable && !focusCoord.nonListZoneFocused && s.dialog == null && !s.addressEditing && !s.paletteOpen && !s.textFocus) {
            withFrameNanos { }
            runCatching { emptyPaneRequester.requestFocus() }
        }
    }

    // FOLDER FADE: a newly opened folder's items fade in. Not the first folder (the window's startup fade shows it),
    // and not Columns view, where the parent columns stay where they are.
    val fadeFolders = LocalUiPrefs.current.animates(AnimationKind.FolderFade) && tab.viewMode != ViewMode.Columns
    val folderFadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val shownFolders = remember { intArrayOf(0) }
    val folderReveal = remember(tab.path) { Animatable(if (shownFolders[0]++ > 0 && fadeFolders) 0f else 1f) }
    val showsLoader = tab.loading && (tab.entries.isEmpty() || (tab.path == FsPath.RECENTS_ROOT && visible.isEmpty())) && tab.searchResults == null
    LaunchedEffect(folderReveal, showsLoader) { if (!showsLoader) folderReveal.animateTo(1f, folderFadeSpec) }
    // Reported outside composition, so resizing the pane doesn't recompose it.
    var paneWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current.density
    LaunchedEffect(active, tab.viewMode, fontScale, density) {
        if (active) snapshotFlow { paneWidthPx }.filter { it > 0 }.collect {
            vm.setActiveDetailsViewport(if (tab.viewMode == ViewMode.Details) it / density else null, fontScale)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(
            // The loader is never faded: only the listing that replaces it. Files dropped on empty space land in
            // this folder; rows, being smaller targets, still win (DragController.hit).
            Modifier.weight(1f).fillMaxWidth().dropTarget(tab.path.takeIf { !FsPath.isVirtual(it) })
                .onSizeChanged { paneWidthPx = it.width }
                .graphicsLayer { alpha = if (showsLoader) 1f else folderReveal.value }.then(
                if (emptyPaneFocusable) {
                    Modifier.focusRequester(emptyPaneRequester).focusProperties { canFocus = true }.focusRing(RoundedCornerShape(12.dp)).focusable()
                } else {
                    Modifier
                },
            ),
        ) {
            when {
                tab.viewMode == ViewMode.Columns && tab.searchResults == null && tab.error == null -> MillerColumns(vm, s, tab, visible, active)
                tab.error != null && visible.isEmpty() -> ErrorView(vm, tab)
                showsLoader -> Box(Modifier.fillMaxSize(), Alignment.Center) { DelayedLoadingIndicator() }
                visible.isEmpty() -> EmptyView(vm, s, tab)
                else -> EntryList(vm, s, tab, visible, active)
            }
        }
    }
}

/** Pin, star, and color-tag badges shown next to an item's name. */
/** Everything a file row or grid cell shows about its own state. Equal unless that row's look changes. */
@Immutable
internal data class RowLook(
    val selected: Boolean,
    val focused: Boolean,
    val cut: Boolean,
    val subtitle: String?,
    val starred: Boolean,
    val pinned: Boolean,
    val tags: Set<ColorTag>,
)

/** The visible Details columns and their widths in dp (already scaled by the font scale), worked out once per list. */
@Immutable
internal data class DetailsColumns(val columns: List<SortKey>, val widths: List<Dp>)

private fun rowLook(s: AppState, e: FileEntry, selected: Boolean, focused: Boolean, subtitle: String?, cutPaths: Set<String>) = RowLook(
    selected = selected,
    focused = focused,
    cut = e.path in cutPaths,
    subtitle = subtitle,
    starred = s.marks.isStarred(e.path),
    pinned = e.path in s.pins,
    tags = s.marks.tagsOf(e.path),
)

/** The paths on the clipboard to be moved: shown dimmed. */
@Composable
private fun rememberCutPaths(s: AppState): Set<String> =
    remember(s.clipboard) { if (s.clipboard?.cut == true) s.clipboard.paths.toHashSet() else emptySet() }

@Composable
internal fun MarkBadges(look: RowLook, modifier: Modifier = Modifier, dot: Dp = 8.dp, showStar: Boolean = true, showTags: Boolean = true) {
    val starred = showStar && look.starred
    val pinned = showStar && look.pinned
    val tags = if (showTags) look.tags.sortedBy { it.ordinal } else emptyList()
    if (!starred && !pinned && tags.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (pinned) Icon(androidx.compose.material.icons.Icons.Filled.PushPin, "Pinned", Modifier.size(dot + 6.dp), tint = MaterialTheme.colorScheme.primary)
        if (starred) Icon(Icons.Filled.Star, "Starred", Modifier.size(dot + 6.dp), tint = StarColor)
        tags.forEach { t ->
            Box(
                Modifier.size(dot)
                    .semantics { contentDescription = "Tagged ${t.label}" }
                    .clip(CircleShape)
                    .background(Color(t.argb)),
            )
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CenterMessage(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String?, actions: @Composable () -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(56.dp), tint = cs.onSurfaceVariant.copy(alpha = 0.6f))
        Text(title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) Text(body, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.padding(top = 16.dp).trackContentAuxFocus("center_msg_actions"),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { actions() }
    }
}

private fun emptyBtnMod(): Modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).focusRing(RoundedCornerShape(20.dp))

@Composable
private fun ErrorView(vm: BrowserViewModel, tab: TabState) {
    val e = tab.error!!
    val btnMod = emptyBtnMod()
    CenterMessage(Icons.Outlined.ErrorOutline, "Can't open this location", e.message) {
        if (e.authHost != null) {
            if (FsPath.isOneDrive(e.authHost)) {
                val accId = e.authHost.removePrefix("onedrive://").substringBefore('/').takeIf { it.isNotBlank() }
                Button({ vm.showConnectOneDriveDialog(accId) }, modifier = btnMod) { Text("Sign in") }
            } else if (FsPath.isDropbox(e.authHost)) {
                val accId = e.authHost.removePrefix("dropbox://").substringBefore('/').takeIf { it.isNotBlank() }
                Button({ vm.showConnectDropboxDialog(accId) }, modifier = btnMod) { Text("Sign in") }
            } else {
                Button({ vm.showDialog(Dialog.SmbAuth(e.authHost)) }, modifier = btnMod) { Text("Sign in") }
            }
        }
        OutlinedButton({ vm.refresh() }, modifier = btnMod) { Text("Retry") }
        if (tab.canGoBack) OutlinedButton({ vm.back() }, modifier = btnMod) { Text("Go back") }
    }
}

@Composable
private fun EmptyView(vm: BrowserViewModel, s: AppState, tab: TabState) {
    val menu = LocalMenu.current
    val vc = LocalViewConfiguration.current
    var origin by remember { androidx.compose.runtime.mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitAnyDown(requireUnconsumed = true)
                if (currentEvent.buttons.isSecondaryPressed) {
                    down.consume()
                    menu.show(origin + down.position, backgroundMenu(vm, vm.state.value))
                    waitForUpOrCancellation()?.consume()
                    return@awaitEachGesture
                }
                if (!down.isPrecise()) {
                    val deadline = down.uptimeMillis + vc.longPressTimeoutMillis
                    while (true) {
                        val now = currentEvent.changes.firstOrNull { it.id == down.id }?.uptimeMillis ?: down.uptimeMillis
                        val rem = deadline - now
                        if (rem <= 0L) {
                            try {
                                menu.openingGestureActive = true
                                menu.show(origin + down.position, backgroundMenu(vm, vm.state.value))
                                waitForUpOrCancellation()?.consume()
                            } finally {
                                menu.openingGestureActive = false
                            }
                            break
                        }
                        val ev = withTimeoutOrNull(rem) { awaitPointerEvent(PointerEventPass.Main) }
                        if (ev == null) {
                            try {
                                menu.openingGestureActive = true
                                menu.show(origin + down.position, backgroundMenu(vm, vm.state.value))
                                waitForUpOrCancellation()?.consume()
                            } finally {
                                menu.openingGestureActive = false
                            }
                            break
                        }
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (ch.isConsumed || (ch.position - down.position).getDistance() > vc.touchSlop) break
                        if (ch.uptimeMillis >= deadline) {
                            val stillDown = ch.pressed
                            if (!stillDown) {
                                ch.consume()
                                menu.show(origin + ch.position, backgroundMenu(vm, vm.state.value))
                            } else {
                                try {
                                    menu.openingGestureActive = true
                                    menu.show(origin + ch.position, backgroundMenu(vm, vm.state.value))
                                    waitForUpOrCancellation()?.consume()
                                } finally {
                                    menu.openingGestureActive = false
                                }
                            }
                            break
                        }
                        if (!ch.pressed) break
                    }
                }
            }
        },
    ) {
        when {
            tab.query.isNotBlank() -> if (tab.searching) Box(Modifier.fillMaxSize(), Alignment.Center) { DelayedLoadingIndicator() }
            else CenterMessage(
                Icons.Outlined.SearchOff, stringResource(R.string.empty_search_title),
                "Nothing matches “${tab.query}” " + (if (tab.searchFilter.scope == SearchScope.Everywhere) "on this device" else "in this folder or its subfolders") +
                    (if (tab.searchFilter.category.ordinal != 0 || tab.searchFilter.modified.ordinal != 0) " with the current filters." else "."),
            )
            tab.path == FsPath.RECENTS_ROOT && !tab.recentsFilter.isDefault -> CenterMessage(
                Icons.Outlined.SearchOff,
                stringResource(R.string.empty_recents_filtered_title),
                stringResource(R.string.empty_recents_filtered_body),
            ) {
                OutlinedButton({ vm.setRecentsFilter(RecentsFilter(), tab.id) }, modifier = emptyBtnMod()) {
                    Text(stringResource(R.string.action_clear_filters))
                }
            }
            tab.path == FsPath.RECENTS_ROOT -> CenterMessage(Icons.Outlined.History, stringResource(R.string.empty_recents_title), "Files changed in the last 30 days appear here.")
            tab.path == FsPath.STARRED_ROOT -> CenterMessage(Icons.Outlined.StarOutline, stringResource(R.string.empty_starred_title), "Right-click a file or folder and choose “Add to Starred”.")
            FsPath.tagOf(tab.path) != null -> CenterMessage(Icons.AutoMirrored.Outlined.Label, "Nothing tagged “${FsPath.name(tab.path)}”", "Right-click items and choose Color tags to label them.")
            FsPath.isZip(tab.path) -> CenterMessage(Icons.Outlined.FolderOpen, "This folder in the archive is empty", null)
            tab.path == FsPath.SMB_ROOT -> CenterMessage(
                Icons.Outlined.WifiFind, if (s.scanning) "Looking for servers…" else "No servers found",
                "Connect to a server by address, e.g. smb://nas/media, davs://cloud/dav or ftp://host",
            ) { Button({ vm.showConnectDialog() }, modifier = emptyBtnMod()) { Text("Connect to server") }; OutlinedButton({ vm.refresh() }, modifier = emptyBtnMod()) { Text("Rescan") } }
            tab.path == FsPath.TRASH_ROOT -> CenterMessage(Icons.Outlined.FolderOpen, stringResource(R.string.empty_trash_title), "Deleted files appear here until you empty the Trash.")
            !s.showHidden && tab.entries.any { it.isHidden } -> CenterMessage(
                Icons.Outlined.FolderOpen,
                stringResource(R.string.empty_only_hidden_title),
                icuStringResource(R.string.empty_only_hidden_body_plural, tab.entries.count { it.isHidden }),
            ) { Button({ vm.toggleHidden() }, modifier = emptyBtnMod()) { Text(stringResource(R.string.action_show_hidden_files)) } }
            else -> CenterMessage(Icons.Outlined.FolderOpen, stringResource(R.string.empty_folder_title), "Right-click or press Ctrl+Shift+N to create a new folder.")
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun EntryList(vm: BrowserViewModel, s: AppState, tab: TabState, entries: List<FileEntry>, active: Boolean) {
    val menu = LocalMenu.current
    val density = LocalDensity.current
    val focusCoord = LocalFocusCoordinator.current
    val rb = remember(tab.id, tab.viewMode) { RubberBandState() }
    val scrolls = remember { ScrollStates() }
    val listState = scrolls.lists.getOrPut(tab.id) { LazyListState(RowCacheWindow) }
    val gridState = scrolls.grids.getOrPut(tab.id) { LazyGridState(RowCacheWindow) }
    // The Settings benchmark scrolls the visible list.
    SideEffect { if (active) { BenchmarkTargets.list = listState; BenchmarkTargets.grid = gridState } }
    val visiblePaths = remember(entries) { entries.mapTo(HashSet(entries.size)) { it.path } }
    val cutPaths = rememberCutPaths(s)
    val gridCellPx = with(density) { s.gridSize.dp.roundToPx() }
    val showParentPath = tab.searchResults != null || (FsPath.isCollection(tab.path) && tab.path != FsPath.RECENTS_ROOT)
    val uiPrefs = LocalUiPrefs.current
    val smoothWheel = uiPrefs.animates(AnimationKind.SmoothScroll)

    val rovingPath = remember(entries, tab.focused) {
        tab.focused?.takeIf { f -> entries.any { it.path == f } } ?: entries.firstOrNull()?.path
    }
    LaunchedEffect(active, tab.id, tab.path, rovingPath) {
        if (active && rovingPath != null && !focusCoord.nonListZoneFocused && s.dialog == null && !s.addressEditing && !s.paletteOpen && !s.textFocus) {
            withFrameNanos { }
            focusCoord.focusFileList()
        }
    }

    // Reset scroll when navigating within a tab (but not when switching tabs).
    LaunchedEffect(tab.id, tab.path) {
        rb.clear()
        if (scrolls.lastPath[tab.id] != tab.path) {
            scrolls.lastPath[tab.id] = tab.path
            listState.scrollToItem(0); gridState.scrollToItem(0)
        }
    }
    // Keep the keyboard-focused item visible.
    LaunchedEffect(tab.focused, tab.viewMode) {
        val idx = entries.indexOfFirst { it.path == tab.focused }
        if (idx < 0) return@LaunchedEffect
        if (tab.viewMode == ViewMode.Grid) {
            val info = gridState.layoutInfo.visibleItemsInfo
            val first = info.firstOrNull()?.index ?: 0
            val last = info.lastOrNull()?.index ?: 0
            if (idx < first) gridState.animateScrollToItem(idx)
            else if (idx > last - 1) gridState.animateScrollToItem((idx - (last - first) + vm.gridColumns).coerceAtLeast(0))
        } else {
            val info = listState.layoutInfo.visibleItemsInfo
            val first = info.firstOrNull()?.index ?: 0
            val last = info.lastOrNull()?.index ?: 0
            if (idx <= first) listState.animateScrollToItem(idx)
            else if (idx >= last) listState.animateScrollToItem((idx - (last - first) + 2).coerceAtLeast(0))
        }
    }

    val details = tab.viewMode == ViewMode.Details
    val listFontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    // Read by the header's drag handlers only.
    val listWidthPx = remember { IntArray(1) }
    BoxWithSizeClass(
        { constraints ->
            val height = constraints.maxHeight / this.density
            if (tab.viewMode == ViewMode.Grid) {
                // Counted in pixels exactly as GridCells.FixedSize counts, so the keys move by the columns on screen.
                val room = constraints.maxWidth - GRID_PADDING_START.roundToPx() - GRID_PADDING_END.roundToPx()
                val cols = (room / (s.gridSize.dp + TILE_CELL_EXTRA).roundToPx()).coerceAtLeast(1)
                ListFit(cols, (height / 120f).toInt().coerceAtLeast(3), emptyList())
            } else {
                ListFit(
                    1, (height / ROW_HEIGHT_DP).toInt().coerceAtLeast(3),
                    if (details) visibleColumnsForWidth(s, constraints.maxWidth.toDp(), listFontScale) else emptyList(),
                )
            }
        },
        Modifier.fillMaxSize()
            .onSizeChanged { listWidthPx[0] = it.width }
            .pointerInput(Unit) {
                // Ctrl + scroll zooms the grid.
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.type == PointerEventType.Scroll && e.keyboardModifiers.isCtrlPressed && vm.state.value.active.viewMode == ViewMode.Grid) {
                            val dy = e.changes.first().scrollDelta.y
                            vm.setGridSize(vm.state.value.gridSize - dy * 12f)
                            e.changes.forEach { it.consume() }
                        }
                    }
                }
            },
    ) { fit ->
        when (tab.viewMode) {
            ViewMode.Grid -> {
                val cell = s.gridSize.dp + TILE_CELL_EXTRA
                LaunchedEffect(fit.columns, fit.pageSize, active) { if (active) vm.setGridColumns(fit.columns, fit.pageSize) }
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.fillMaxSize().rubberBand(
                            state = rb,
                            currentSelection = { vm.state.value.tabById(tab.id)?.selection.orEmpty() },
                            validPaths = { visiblePaths },
                            canDragPath = { p -> canDragEntry(vm.state.value.tabById(tab.id) ?: tab, p) },
                            scrollBy = { delta -> gridState.scrollBy(delta) },
                            canScrollUp = { gridState.canScrollBackward },
                            canScrollDown = { gridState.canScrollForward },
                            onSelect = { set -> vm.setSelection(set, tab.id) },
                            onEmptyClick = { vm.clearSelection(tab.id) },
                            onSecondary = { vm.clearSelection(tab.id); menu.show(it, backgroundMenu(vm, vm.state.value)) },
                            onDragEnd = { vm.syncFocusToSelection(tab.id, interiorVisibleGridPaths(gridState)) },
                        ),
                    ) {
                        LazyVerticalGrid(
                            // Tiles keep their size and the space between them grows: a resize then only moves tiles (BT-066).
                            GridCells.FixedSize(cell), Modifier.fillMaxSize().wheelScroll(gridState, uiPrefs.wheelRows, smoothWheel), gridState,
                            contentPadding = PaddingValues(start = GRID_PADDING_START, top = 12.dp, end = GRID_PADDING_END, bottom = 96.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            items(entries, key = { it.path }) { e ->
                                GridCell(vm, tab.id, e, rowLook(s, e, e.path in tab.selection, e.path == tab.focused, null, cutPaths), gridCellPx, rb, isRovingTarget = active && e.path == rovingPath)
                            }
                        }
                        MarqueeOverlay(rb)
                    }
                    LazyGridScrollbar(gridState, Modifier.align(Alignment.CenterEnd))
                }
            }
            else -> {
                LaunchedEffect(active, details) { if (active) vm.setGridColumns(1, fit.pageSize) }
                Column(Modifier.fillMaxSize()) {
                    if (details) DetailsHeader(vm, s, tab, fit.detailsColumns) { with(density) { listWidthPx[0].toDp() } }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Box(
                            Modifier.fillMaxSize().rubberBand(
                                state = rb,
                                currentSelection = { vm.state.value.tabById(tab.id)?.selection.orEmpty() },
                                validPaths = { visiblePaths },
                                canDragPath = { p -> canDragEntry(vm.state.value.tabById(tab.id) ?: tab, p) },
                                scrollBy = { delta -> listState.scrollBy(delta) },
                                canScrollUp = { listState.canScrollBackward },
                                canScrollDown = { listState.canScrollForward },
                                onSelect = { set -> vm.setSelection(set, tab.id) },
                                onEmptyClick = { vm.clearSelection(tab.id) },
                                onSecondary = { vm.clearSelection(tab.id); menu.show(it, backgroundMenu(vm, vm.state.value)) },
                                onDragEnd = { vm.syncFocusToSelection(tab.id, interiorVisibleListPaths(listState)) },
                            ),
                        ) {
                            // The visible columns are the same for every row: work them out once per list.
                            val listColumns = if (details) {
                                DetailsColumns(fit.detailsColumns, fit.detailsColumns.map { (s.columnWidth(it) * listFontScale).dp })
                            } else null
                            LazyColumn(Modifier.fillMaxSize().wheelScroll(listState, uiPrefs.wheelRows, smoothWheel), listState, contentPadding = PaddingValues(vertical = 4.dp)) {
                                items(entries, key = { it.path }) { e ->
                                    val subtitle = e.subtitle ?: if (showParentPath) FsPath.parent(e.path) else null
                                    EntryRow(vm, tab.id, e, rowLook(s, e, e.path in tab.selection, e.path == tab.focused, subtitle, cutPaths), listColumns, rb, isRovingTarget = active && e.path == rovingPath)
                                }
                                item("filler") { Box(Modifier.fillParentMaxHeightCompat().fillMaxWidth()) }
                            }
                            MarqueeOverlay(rb)
                        }
                        LazyListScrollbar(listState, Modifier.align(Alignment.CenterEnd))
                    }
                }
            }
        }
    }
}

/** What the list's size decides: grid columns, rows per page and the Details columns that fit. */
private data class ListFit(val columns: Int, val pageSize: Int, val detailsColumns: List<SortKey>)

// Spacer item that gives rubber-band/context-click room below the last row.
private fun Modifier.fillParentMaxHeightCompat(): Modifier = this.height(160.dp)

private fun interiorVisibleListPaths(state: LazyListState): List<String> {
    val info = state.layoutInfo.visibleItemsInfo
    val interior = if (info.size >= 3) info.subList(1, info.size - 1) else info
    val mapped = interior.mapNotNull { (it.key as? String)?.takeIf { k -> k != "filler" } }
    return mapped.ifEmpty { info.mapNotNull { (it.key as? String)?.takeIf { k -> k != "filler" } } }
}

private fun interiorVisibleGridPaths(state: LazyGridState): List<String> {
    val info = state.layoutInfo.visibleItemsInfo
    val interior = if (info.size >= 2) info.subList(0, info.size - 1) else info
    val mapped = interior.mapNotNull { it.key as? String }
    return mapped.ifEmpty { info.mapNotNull { it.key as? String } }
}

/** Returns the visible metadata columns in order that fit within [width] while keeping `Name >= 140.dp`. */
internal fun visibleColumnsForWidth(s: AppState, width: Dp, fontScale: Float = 1f): List<SortKey> =
    visibleColumnsForWidthDp(s, width.value, fontScale)

/** Right-click menu of the Details header: toggles all metadata columns and offers Reset columns. */
fun columnsMenu(vm: BrowserViewModel, s: AppState): List<MenuEntry> = listOf(
    MenuEntry.Item(vm.str(R.string.menu_modified_column), Icons.Outlined.History, checked = s.modifiedColumn) { vm.toggleModifiedColumn() },
    MenuEntry.Item(vm.str(R.string.menu_type_column), Icons.Outlined.ViewColumn, checked = s.typeColumn) { vm.toggleTypeColumn() },
    MenuEntry.Item(vm.str(R.string.menu_size_column), Icons.Outlined.ViewHeadline, checked = s.sizeColumn) { vm.toggleSizeColumn() },
    MenuEntry.Item(vm.str(R.string.menu_tags_column), Icons.AutoMirrored.Outlined.Label, checked = s.tagsColumn) { vm.toggleTagsColumn() },
    MenuEntry.Item(vm.str(R.string.menu_perms_column), Icons.Outlined.Lock, checked = s.permsColumn) { vm.togglePermsColumn() },
    MenuEntry.Divider,
    MenuEntry.Item(vm.str(R.string.action_reset_columns), Icons.Outlined.Refresh) { vm.resetColumns() },
)

private val COLUMN_DIVIDER_GUTTER = 10.dp
private val COLUMN_END_PAD = 4.dp

/** The system horizontal-resize cursor shown over column dividers. */
private fun createColumnResizePointerIcon(): PointerIcon = PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR))

@Composable
private fun DetailsHeader(vm: BrowserViewModel, s: AppState, tab: TabState, visibleCols: List<SortKey>, width: () -> Dp) {
    val cs = MaterialTheme.colorScheme
    val menu = LocalMenu.current
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceIn(1f, 1.35f)
    val resizeCursor = remember { createColumnResizePointerIcon() }
    var origin by remember { androidx.compose.runtime.mutableStateOf(Offset.Zero) }
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 36.dp)
                .onGloballyPositioned { origin = it.positionInRoot() }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitAnyDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (currentEvent.buttons.isSecondaryPressed) {
                            down.consume(); menu.show(origin + down.position, columnsMenu(vm, vm.state.value))
                        }
                    }
                }
                .padding(horizontal = 24.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun headerLabel(label: String, key: SortKey, mod: Modifier, reorderable: Boolean = false) {
                val coordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
                val dragMod = if (!reorderable) {
                    Modifier
                } else {
                    Modifier
                        .onGloballyPositioned { coordsHolder[0] = it }
                        .pointerInput(key, fontScale) {
                            val minTriggerPx = 40.dp.toPx()
                            awaitEachGesture {
                                val down = awaitAnyDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture
                                val touchSlopPx = viewConfiguration.touchSlop
                                val startRootX = (coordsHolder[0]?.positionInRoot()?.x ?: 0f) + down.position.x
                                var anchorRootX = startRootX
                                var dragged = false
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (dragged) change.consume()
                                        break
                                    }
                                    val curRootX = (coordsHolder[0]?.positionInRoot()?.x ?: 0f) + change.position.x
                                    if (!dragged && abs(curRootX - startRootX) > touchSlopPx) {
                                        dragged = true
                                    }
                                    if (dragged) {
                                        // Consume once horizontal movement passes touchSlop so aborted (< 40.dp)
                                        // or edge-bound drags cancel .clickable instead of triggering sort on release.
                                        change.consume()
                                        val dxPx = curRootX - anchorRootX
                                        val curState = vm.state.value
                                        val curVisible = visibleColumnsForWidth(curState, width(), fontScale)
                                        val idx = curVisible.indexOf(key)
                                        if (idx >= 0) {
                                            if (dxPx >= minTriggerPx && idx < curVisible.lastIndex) {
                                                val neighbor = curVisible[idx + 1]
                                                val neighborWidthPx = (curState.columnWidth(neighbor) * fontScale).dp.toPx()
                                                vm.moveColumn(key, 1, scope = curVisible)
                                                anchorRootX += neighborWidthPx.coerceAtLeast(minTriggerPx)
                                            } else if (dxPx <= -minTriggerPx && idx > 0) {
                                                val neighbor = curVisible[idx - 1]
                                                val neighborWidthPx = (curState.columnWidth(neighbor) * fontScale).dp.toPx()
                                                vm.moveColumn(key, -1, scope = curVisible)
                                                anchorRootX -= neighborWidthPx.coerceAtLeast(minTriggerPx)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                }
                Row(
                    mod.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .trackContentAuxFocus("details_header_${key.name}")
                        .focusRing(RoundedCornerShape(10.dp))
                        .then(dragMod)
                        .clickable(role = Role.Button, onClickLabel = "Sort by $label") { vm.setSort(key) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start,
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (tab.sortKey == key) Icon(
                        if (tab.sortAsc) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward,
                        if (tab.sortAsc) "Sorted ascending" else "Sorted descending", Modifier.padding(start = 4.dp).size(14.dp), tint = cs.onSurfaceVariant,
                    )
                }
            }
            Box(Modifier.width(34.dp))
            headerLabel("Name", SortKey.Name, Modifier.weight(1f).widthIn(min = MIN_NAME_COLUMN_WIDTH_DP.dp).padding(end = COLUMN_END_PAD))
            for (col in visibleCols) {
                key(col) {
                    val colW = (s.columnWidth(col) * fontScale).dp
                    val label = col.headerLabel
                    Row(
                        Modifier.width(colW).fillMaxHeightCompat(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ColumnDividerHandle(
                            vm = vm,
                            col = col,
                            label = label,
                            fontScale = fontScale,
                            containerWidth = width,
                            resizeCursor = resizeCursor,
                        )
                        headerLabel(label, col, Modifier.weight(1f).padding(end = COLUMN_END_PAD), reorderable = true)
                    }
                }
            }
        }
        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
    }
}

@Composable
private fun ColumnDividerHandle(
    vm: BrowserViewModel,
    col: SortKey,
    label: String,
    fontScale: Float,
    containerWidth: () -> Dp,
    resizeCursor: PointerIcon,
) {
    val cs = MaterialTheme.colorScheme
    val handleDesc = stringResource(R.string.column_resize_handle_desc, label)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val coordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        Modifier.width(COLUMN_DIVIDER_GUTTER).fillMaxHeightCompat()
            .hoverable(hover)
            .pointerHoverIcon(resizeCursor)
            .onGloballyPositioned { coordsHolder[0] = it }
            .semantics { contentDescription = handleDesc }
            .pointerInput(col, fontScale) {
                var lastTapUpUptimeMs = -10_000L
                awaitEachGesture {
                    val down = awaitAnyDown(requireUnconsumed = false)
                    if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture
                    val downTime = down.uptimeMillis
                    val startRootX = (coordsHolder[0]?.positionInRoot()?.x ?: 0f) + down.position.x
                    val initState = vm.state.value
                    val curVisible = visibleColumnsForWidth(initState, containerWidth(), fontScale)
                    val colIdx = curVisible.indexOf(col)
                    val leftCol = if (colIdx > 0) curVisible[colIdx - 1] else SortKey.Name
                    val startRightW = initState.columnWidth(col)
                    val startLeftW = if (leftCol != SortKey.Name) initState.columnWidth(leftCol) else 0f
                    val maxFirstColW = if (leftCol == SortKey.Name) {
                        val otherColsLogicalDp = curVisible.filter { it != col }
                            .sumOf { initState.columnWidth(it).toDouble() }.toFloat()
                        val availableLogicalDp = ((containerWidth().value - ROW_FIXED_OVERHEAD_DP - MIN_NAME_COLUMN_WIDTH_DP)
                            .coerceAtLeast(0f)) / fontScale
                        val maxFromAvailable = (availableLogicalDp - otherColsLogicalDp)
                            .coerceIn(MIN_COLUMN_WIDTH_DP, MAX_COLUMN_WIDTH_DP)
                        maxOf(startRightW, maxFromAvailable).coerceAtMost(MAX_COLUMN_WIDTH_DP)
                    } else {
                        MAX_COLUMN_WIDTH_DP
                    }
                    var dragged = false
                    var upTime = downTime
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        upTime = change.uptimeMillis
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        val curRootX = (coordsHolder[0]?.positionInRoot()?.x ?: 0f) + change.position.x
                        val dxPx = curRootX - startRootX
                        if (!dragged && abs(dxPx) > 2f) {
                            dragged = true
                        }
                        if (dragged) {
                            change.consume()
                            val deltaDp = (dxPx / density) / fontScale
                            if (leftCol == SortKey.Name) {
                                // Divider between Name (flex) and first metadata column: trades width with Name.
                                val nextRightW = (startRightW - deltaDp).coerceIn(MIN_COLUMN_WIDTH_DP, maxFirstColW)
                                vm.setColumnWidth(col, nextRightW)
                            } else {
                                // Interior divider between leftCol and col: trades width 1-for-1 between the two columns.
                                val minDelta = maxOf(MIN_COLUMN_WIDTH_DP - startLeftW, startRightW - MAX_COLUMN_WIDTH_DP)
                                val maxDelta = minOf(MAX_COLUMN_WIDTH_DP - startLeftW, startRightW - MIN_COLUMN_WIDTH_DP)
                                val effectiveDelta = if (minDelta <= maxDelta) deltaDp.coerceIn(minDelta, maxDelta) else 0f
                                vm.setColumnWidths(
                                    mapOf(
                                        leftCol to (startLeftW + effectiveDelta),
                                        col to (startRightW - effectiveDelta),
                                    ),
                                )
                            }
                        }
                    }
                    if (!dragged) {
                        if (downTime - lastTapUpUptimeMs <= viewConfiguration.doubleTapTimeoutMillis) {
                            if (leftCol == SortKey.Name) {
                                vm.resetColumnWidth(col)
                            } else {
                                vm.resetColumnWidths(leftCol, col)
                            }
                            lastTapUpUptimeMs = -10_000L
                        } else {
                            lastTapUpUptimeMs = upTime
                        }
                    } else {
                        lastTapUpUptimeMs = -10_000L
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.width(if (hovered) 2.dp else 1.dp).height(16.dp)
                .background(if (hovered) cs.primary else cs.outlineVariant.copy(alpha = 0.6f)),
        )
    }
}

private fun Modifier.fillMaxHeightCompat(): Modifier = this.heightIn(min = 48.dp)

private fun canDragEntry(tab: TabState, path: String): Boolean =
    !FsPath.isVirtual(path) && tab.path != FsPath.SMB_ROOT

/** Tracks icon + name (+ optional subtitle) bounds in root coordinates so row whitespace can start marquee selection. */
private class RowHandleTracker(private val rb: RubberBandState, private val path: String) {
    private var row: androidx.compose.ui.geometry.Rect? = null
    private var icon: androidx.compose.ui.geometry.Rect? = null
    private var name: androidx.compose.ui.geometry.Rect? = null
    private var sub: androidx.compose.ui.geometry.Rect? = null

    fun onRow(r: androidx.compose.ui.geometry.Rect?) {
        row = r
        if (r == null) rb.dragHandleBounds.remove(path) else sync()
    }
    fun onIcon(r: androidx.compose.ui.geometry.Rect) { icon = r; sync() }
    fun onName(r: androidx.compose.ui.geometry.Rect) { name = r; sync() }
    fun onSub(r: androidx.compose.ui.geometry.Rect?) { sub = r; sync() }

    private fun sync() {
        val r = row ?: return
        val parts = listOfNotNull(icon, name, sub)
        if (parts.isEmpty()) {
            rb.dragHandleBounds.remove(path)
            return
        }
        val left = parts.minOf { it.left }.coerceAtLeast(r.left)
        val right = parts.maxOf { it.right }.coerceAtMost(r.right)
        rb.dragHandleBounds[path] = androidx.compose.ui.geometry.Rect(left, r.top, right, r.bottom)
    }
}

/** Selection, drag-and-drop, click, keyboard focus, and context-menu behaviour shared by rows and grid cells. */
@Composable
private fun Modifier.entryInteractions(
    vm: BrowserViewModel,
    tabId: Long,
    selected: Boolean,
    e: FileEntry,
    rb: RubberBandState,
    focusShape: Shape,
    isRovingTarget: Boolean,
    handleTracker: RowHandleTracker? = null,
): Modifier {
    val menu = LocalMenu.current
    val focusCoord = LocalFocusCoordinator.current
    val touchLongPressSelectsOnly = LocalTouchLongPressSelectsOnly.current
    val haptics = LocalHapticFeedback.current
    val itemFocusRequester = remember { FocusRequester() }
    DisposableEffect(rb, e.path) {
        onDispose {
            rb.itemBounds.remove(e.path)
            rb.dragHandleBounds.remove(e.path)
        }
    }
    DisposableEffect(isRovingTarget, itemFocusRequester) {
        if (isRovingTarget) focusCoord.activeFileListRequester = itemFocusRequester
        onDispose {
            if (focusCoord.activeFileListRequester === itemFocusRequester) {
                focusCoord.activeFileListRequester = null
            }
        }
    }
    LaunchedEffect(isRovingTarget) {
        val st = vm.state.value
        if (isRovingTarget && !focusCoord.nonListZoneFocused && st.dialog == null && !st.addressEditing && !st.paletteOpen && !st.textFocus) {
            runCatching { itemFocusRequester.requestFocus() }
        }
    }
    val dropPath = if (e.isDir && !selected && !e.isServer) e.path else null
    return this
        .onGloballyPositioned {
            val bounds = rb.recordItemCoordinates(e.path, it)
            handleTracker?.onRow(bounds)
        }
        .keyboardFocusableItem(
            shape = focusShape,
            canFocus = isRovingTarget,
            allowSpacebar = false,
            focusRequester = if (isRovingTarget) itemFocusRequester else null,
            onActivate = { _, _ -> vm.open(e) },
            onContextMenu = { off ->
                vm.setSelectionIfNotSelected(e.path)
                menu.show(off, fileMenu(vm, vm.state.value, e))
            },
        )
        .dropTarget(dropPath)
        .dragSource(
            e.path,
            paths = {
                val st = vm.state.value
                val t = st.tabById(tabId) ?: st.active
                val visibleSel = t.selectedEntries(st.showHidden).map { it.path }
                (if (e.path in visibleSel) visibleSel else listOf(e.path)).filter { canDragEntry(t, it) }
            },
            onStart = { vm.setSelectionIfNotSelected(e.path) },
            canDrag = { rootPos ->
                val st = vm.state.value
                val t = st.tabById(tabId) ?: st.active
                val visibleSel = t.selectedEntries(st.showHidden).mapTo(HashSet()) { it.path }
                canDragEntry(t, e.path) && (e.path in visibleSel || rb.isOnDragHandle(e.path, rootPos))
            },
        )
        .mouseGestures(
            e.path,
            role = Role.Button,
            selected = selected,
            onClickLabel = "Open ${e.name}",
            onClick = { ctrl, shift, touch ->
                if (touch) {
                    val st = vm.state.value
                    val t = st.tabById(tabId) ?: st.active
                    if (t.selectedEntries(st.showHidden).isNotEmpty()) vm.click(e.path, ctrl = true, shift = false) else vm.open(e)
                } else {
                    // A mouse click in the list takes keyboard focus out of the sidebar, toolbar or tabs, so Space reaches Quick Look.
                    if (focusCoord.nonListZoneFocused) focusCoord.focusFileList()
                    vm.click(e.path, ctrl, shift)
                }
            },
            onDoubleClick = { vm.open(e) },
            onSecondary = { off ->
                vm.setSelectionIfNotSelected(e.path)
                menu.show(off, fileMenu(vm, vm.state.value, e))
            },
            onMiddle = { if (e.isDir) vm.open(e, newTab = true) },
            onLongPress = { off ->
                handleFileLongPress(vm, tabId, e, off, menu, touchLongPressSelectsOnly, haptics)
            },
        )
}

private fun handleFileLongPress(
    vm: BrowserViewModel,
    tabId: Long,
    entry: FileEntry,
    offset: Offset,
    menu: MenuController,
    selectOnly: Boolean,
    haptics: HapticFeedback,
) {
    val st = vm.state.value
    val tab = st.tabById(tabId) ?: st.active
    val actionable = !entry.isServer && !entry.isShare && !FsPath.isVirtual(entry.path)
    val toolbarInInputMode = st.addressEditing || tab.query.isNotEmpty()
    if (selectOnly && actionable && !toolbarInInputMode && entry.path !in tab.selection) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        vm.click(entry.path, ctrl = true, shift = false)
    } else {
        vm.setSelectionIfNotSelected(entry.path)
        menu.show(offset, fileMenu(vm, st, entry))
    }
}

@Composable
private fun EntryRow(vm: BrowserViewModel, tabId: Long, e: FileEntry, look: RowLook, columns: DetailsColumns?, rb: RubberBandState, isRovingTarget: Boolean) {
    val cs = MaterialTheme.colorScheme
    val details = columns != null
    val selected = look.selected
    val focused = look.focused
    val drag = LocalDrag.current
    val dropHover = drag.active && drag.hover == e.path
    val cut = look.cut
    val tracker = remember(rb, e.path) { RowHandleTracker(rb, e.path) }
    val sub = look.subtitle
    LaunchedEffect(tracker, sub == null) { if (sub == null) tracker.onSub(null) }
    val bg = when {
        dropHover -> cs.primaryContainer
        selected -> cs.secondaryContainer
        else -> Color.Transparent
    }
    val shape = RoundedCornerShape(if (details) 20.dp else 16.dp)
    val keyboardMode = LocalFocusCoordinator.current.keyboardFocusVisible
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = ROW_MARGIN).heightIn(min = 48.dp)
            .alpha(if (cut) 0.5f else 1f)
            .clip(shape).background(bg).hoverHighlight(cs.onSurface.copy(alpha = 0.06f), shape, enabled = bg == Color.Transparent)
            .then(if (focused && keyboardMode) Modifier.border(2.dp, cs.primary.copy(alpha = 0.7f), shape) else Modifier)
            .entryInteractions(vm, tabId, selected, e, rb, focusShape = shape, isRovingTarget = isRovingTarget, handleTracker = tracker)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(e.icon(), null, Modifier.size(22.dp).onGloballyPositioned { tracker.onIcon(it.boundsInRoot()) }, tint = e.tint())
        val tagsColVisible = columns != null && SortKey.Tags in columns.columns
        Column(Modifier.weight(1f).widthIn(min = MIN_NAME_COLUMN_WIDTH_DP.dp).padding(start = 12.dp, end = COLUMN_END_PAD)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    e.name,
                    Modifier.weight(1f, fill = false).onGloballyPositioned { tracker.onName(it.boundsInRoot()) },
                    style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (selected) cs.onSecondaryContainer else cs.onSurface,
                )
                if (e.isEncrypted) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = stringResource(R.string.archive_password_protected),
                        modifier = Modifier.padding(start = 6.dp).size(14.dp),
                        tint = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
                    )
                }
                MarkBadges(look, Modifier.padding(start = 8.dp), showTags = !tagsColVisible)
            }
            if (sub != null) Text(
                sub,
                Modifier.onGloballyPositioned { tracker.onSub(it.boundsInRoot()) },
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (columns != null) {
            columns.columns.forEachIndexed { columnIndex, col ->
                val colW = columns.widths[columnIndex]
                val cellMod = Modifier.width(colW).padding(start = COLUMN_DIVIDER_GUTTER, end = COLUMN_END_PAD)
                when (col) {
                    SortKey.Modified -> Text(
                        remember(e.modified) { formatDate(e.modified) }, cellMod,
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    SortKey.Type -> Text(
                        e.typeLabel, cellMod,
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    SortKey.Size -> Text(
                        remember(e.size, e.isDir) { if (e.isDir) "—" else formatSize(e.size) }, cellMod,
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    SortKey.Tags -> Box(cellMod) { MarkBadges(look, showStar = false) }
                    SortKey.Permissions -> Text(
                        remember(e.mode) { if (e.mode != 0) FileInfo.posixString(e.mode) else "—" }, cellMod,
                        style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    SortKey.Name -> Unit
                }
            }
        }
    }
}

@Composable
private fun GridCell(vm: BrowserViewModel, tabId: Long, e: FileEntry, look: RowLook, cellPx: Int, rb: RubberBandState, isRovingTarget: Boolean) {
    val cs = MaterialTheme.colorScheme
    val selected = look.selected
    val focused = look.focused
    val drag = LocalDrag.current
    val dropHover = drag.active && drag.hover == e.path
    val cut = look.cut
    val shape = RoundedCornerShape(16.dp)
    val keyboardMode = LocalFocusCoordinator.current.keyboardFocusVisible
    val bg = when {
        dropHover -> cs.primaryContainer
        selected -> cs.secondaryContainer
        else -> Color.Transparent
    }
    Column(
        Modifier.padding(TILE_MARGIN).alpha(if (cut) 0.5f else 1f).clip(shape).background(bg).hoverHighlight(cs.onSurface.copy(alpha = 0.06f), shape, enabled = bg == Color.Transparent)
            .then(if (focused && keyboardMode) Modifier.border(2.dp, cs.primary.copy(alpha = 0.7f), shape) else Modifier)
            .entryInteractions(vm, tabId, selected, e, rb, focusShape = shape, isRovingTarget = isRovingTarget).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.3f).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerLow),
            contentAlignment = Alignment.Center,
        ) {
            // Thumbnails for local and network/cloud (SMB, NAS, WebDAV, FTP, SAF) images and videos.
            // The cell's real width picks the thumbnail size class, so cached thumbnails can be used.
            EntryThumbnail(vm, e, sizePx = cellPx, iconSize = 44.dp, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            MarkBadges(look, Modifier.align(Alignment.TopEnd).padding(6.dp), dot = 10.dp)
        }
        Text(
            e.name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, color = if (selected) cs.onSecondaryContainer else cs.onSurface,
        )
    }
}

/** What the status bar shows: it skips recomposition while these are unchanged. [ops] is held by reference. */
@Immutable
internal data class StatusSlice(
    val itemCount: Int,
    val selectedCount: Int,
    val selectedFileBytes: Long,
    val selectionHasFiles: Boolean,
    val searching: Boolean,
    val ops: List<OpStatus>,
)

@Composable
private fun StatusBar(vm: BrowserViewModel, slice: StatusSlice) {
    val cs = MaterialTheme.colorScheme
    val itemCountLabel = icuStringResource(R.string.item_count_plural, slice.itemCount)
    val selectedCountLabel = if (slice.selectedCount > 0) icuStringResource(R.string.selected_count_plural, slice.selectedCount) else ""
    val searchingLabel = stringResource(R.string.status_searching)
    val text = buildString {
        append(itemCountLabel)
        if (slice.selectedCount > 0) {
            append("  •  $selectedCountLabel")
            if (slice.selectionHasFiles) append(" (${formatSize(slice.selectedFileBytes)})")
        }
        if (slice.searching) append("  •  $searchingLabel")
    }
    val cancelDesc = stringResource(R.string.tooltip_cancel_operation)
    BoxWithSizeClass({ it.maxWidth.toDp().let { width -> (width > 720.dp) to (width < 520.dp) } }, Modifier.fillMaxWidth()) { (wide, compactOp) ->
        val roomForHint = wide && LocalDensity.current.fontScale <= 1.3f
        val op = slice.ops.firstOrNull()
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (op == null && slice.selectedCount == 0 && roomForHint) {
                    Text(
                        "Space: Quick Look • F3: Split view • Ctrl+K: Commands • F1: Shortcuts",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (op != null && !compactOp) {
                    val f = op.progress.fraction
                    Text(
                        buildString {
                            append(op.progress.title)
                            if (op.progress.current.isNotEmpty()) append(" ${op.progress.current}")
                            if (slice.ops.size > 1) append("  (+${slice.ops.size - 1})")
                        },
                        Modifier.widthIn(max = 280.dp).padding(end = 10.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (f != null) LinearProgressIndicator({ f }, Modifier.width(120.dp)) else LinearProgressIndicator(Modifier.width(120.dp))
                    Text(if (f != null) "  ${(f * 100).toInt()}%" else "", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(44.dp))
                    ActionTooltip(cancelDesc) {
                        IconButton({ vm.cancelOp(op.id) }, Modifier.size(48.dp).focusRing(CircleShape)) { Icon(Icons.Outlined.Close, cancelDesc, Modifier.size(18.dp)) }
                    }
                }
            }
            if (op != null && compactOp) {
                val f = op.progress.fraction
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        buildString {
                            append(op.progress.title)
                            if (op.progress.current.isNotEmpty()) append(" ${op.progress.current}")
                            if (slice.ops.size > 1) append("  (+${slice.ops.size - 1})")
                        },
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (f != null) LinearProgressIndicator({ f }, Modifier.width(84.dp)) else LinearProgressIndicator(Modifier.width(84.dp))
                    if (f != null) Text("${(f * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    ActionTooltip(cancelDesc) {
                        IconButton({ vm.cancelOp(op.id) }, Modifier.size(48.dp).focusRing(CircleShape)) { Icon(Icons.Outlined.Close, cancelDesc, Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Miller columns (Finder-style)

private val MILLER_W = 240.dp

/**
 * Columns view: one list per ancestor folder (from the volume/share root down to the current folder),
 * scrolling horizontally. The last column is the current folder; a selected file gets a preview column.
 */
@Composable
private fun MillerColumns(vm: BrowserViewModel, s: AppState, tab: TabState, entries: List<FileEntry>, active: Boolean) {
    val cs = MaterialTheme.colorScheme
    val chain = remember(tab.path, s.roots) { FsPath.breadcrumbs(tab.path, s.rootLabels).map { it.second }.takeLast(8) }
    val cache = remember(tab.id) { HashMap<String, List<FileEntry>>() }
    val scroll = rememberScrollState()
    val rb = remember(tab.id) { RubberBandState() }
    val candidatePreview = tab.selectedEntries(s.showHidden).singleOrNull()?.takeIf { !it.isDir }
    var stablePreview by remember(tab.id, tab.path) { mutableStateOf(candidatePreview) }
    if (!rb.active) {
        stablePreview = candidatePreview
    }
    val preview = if (rb.active) stablePreview else candidatePreview
    LaunchedEffect(tab.path, preview?.path) {
        if (rb.active) {
            snapshotFlow { rb.active }.first { !it }
        }
        withFrameNanos { }
        scroll.animateScrollTo(scroll.maxValue)
    }
    LaunchedEffect(active) { if (active) vm.setGridColumns(1, 12) }
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().horizontalScroll(scroll)) {
            chain.dropLast(1).forEachIndexed { i, dir ->
                AncestorColumn(vm, s, tab, dir, chain[i + 1], cache)
                VerticalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
            }
            CurrentColumn(vm, s, tab, entries, rb)
            if (preview != null) {
                VerticalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                MillerPreview(vm, preview)
            }
        }
        HorizontalScrollbar(scroll, Modifier.align(Alignment.BottomCenter), tag = "miller_h")
    }
}

@Composable
private fun AncestorColumn(vm: BrowserViewModel, s: AppState, tab: TabState, dir: String, next: String, cache: HashMap<String, List<FileEntry>>) {
    val uiPrefs = LocalUiPrefs.current
    val menu = LocalMenu.current
    val cutPaths = rememberCutPaths(s)
    val list by produceState(cache[dir] ?: emptyList(), dir, tab.entries) { value = vm.listForColumn(dir).also { cache[dir] = it } }
    val visible = remember(list, tab.sortKey, tab.sortAsc, s.showHidden) { sortEntries(list.filter { s.showHidden || !it.isHidden }, tab.sortKey, tab.sortAsc) }
    val state = rememberLazyListState()
    LaunchedEffect(visible.size, next) {
        val i = visible.indexOfFirst { it.path == next }
        val info = state.layoutInfo.visibleItemsInfo
        if (i >= 0 && (info.isEmpty() || i < info.first().index || i > info.last().index)) state.scrollToItem((i - 3).coerceAtLeast(0))
    }
    Box(Modifier.width(MILLER_W).fillMaxHeight()) {
        LazyColumn(
            Modifier.fillMaxSize().wheelScroll(state, uiPrefs.wheelRows, uiPrefs.animates(AnimationKind.SmoothScroll)),
            state,
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            items(visible, key = { it.path }) { e ->
                MillerRow(
                    rowLook(s, e, selected = false, focused = false, subtitle = null, cutPaths = cutPaths), e, highlighted = e.path == next,
                    Modifier
                        .keyboardFocusableItem(
                            shape = RoundedCornerShape(10.dp),
                            canFocus = e.path == next,
                            allowSpacebar = false,
                            onActivate = { _, _ -> vm.columnClick(e) },
                            onContextMenu = { off -> if (e.isDir) menu.show(off, sidebarMenu(vm, vm.state.value, e.path, e.path in vm.state.value.pins)) },
                        )
                        .dropTarget(if (e.isDir && !e.isServer) e.path else null)
                        .mouseGestures(
                            e.path,
                            role = Role.Button,
                            onClickLabel = "Open ${e.name}",
                            onClick = { _, _, _ -> vm.columnClick(e) },
                            onDoubleClick = { if (!e.isDir) vm.open(e) },
                            onSecondary = { off -> if (e.isDir) menu.show(off, sidebarMenu(vm, vm.state.value, e.path, e.path in vm.state.value.pins)) },
                            onLongPress = { off -> if (e.isDir) menu.show(off, sidebarMenu(vm, vm.state.value, e.path, e.path in vm.state.value.pins)) },
                            onMiddle = { if (e.isDir) vm.open(e, newTab = true) },
                        ),
                )
            }
        }
        LazyListScrollbar(state, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun CurrentColumn(vm: BrowserViewModel, s: AppState, tab: TabState, entries: List<FileEntry>, rb: RubberBandState) {
    val uiPrefs = LocalUiPrefs.current
    val menu = LocalMenu.current
    val focusCoord = LocalFocusCoordinator.current
    val touchLongPressSelectsOnly = LocalTouchLongPressSelectsOnly.current
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val active = s.active.id == tab.id
    val cutPaths = rememberCutPaths(s)
    val state = rememberLazyListState()
    val visiblePaths = remember(entries) { entries.mapTo(HashSet(entries.size)) { it.path } }
    val rovingPath = remember(entries, tab.focused) {
        tab.focused?.takeIf { f -> entries.any { it.path == f } } ?: entries.firstOrNull()?.path
    }
    LaunchedEffect(tab.id, tab.path) {
        rb.clear()
        state.scrollToItem(0)
    }
    LaunchedEffect(active, tab.id, tab.path, rovingPath) {
        if (active && rovingPath != null && !focusCoord.nonListZoneFocused && s.dialog == null && !s.addressEditing && !s.paletteOpen && !s.textFocus) {
            withFrameNanos { }
            focusCoord.focusFileList()
        }
    }
    LaunchedEffect(tab.focused) {
        val idx = entries.indexOfFirst { it.path == tab.focused }
        val info = state.layoutInfo.visibleItemsInfo
        if (idx >= 0 && info.isNotEmpty() && (idx <= info.first().index || idx >= info.last().index)) state.animateScrollToItem((idx - 3).coerceAtLeast(0))
    }
    Box(Modifier.width(MILLER_W + 20.dp).fillMaxHeight()) {
        Box(
            Modifier.fillMaxSize().rubberBand(
                state = rb,
                currentSelection = { vm.state.value.tabById(tab.id)?.selection.orEmpty() },
                validPaths = { visiblePaths },
                canDragPath = { p -> canDragEntry(vm.state.value.tabById(tab.id) ?: tab, p) },
                scrollBy = { delta -> state.scrollBy(delta) },
                canScrollUp = { state.canScrollBackward },
                canScrollDown = { state.canScrollForward },
                onSelect = { set -> vm.setSelection(set, tab.id) },
                onEmptyClick = { vm.clearSelection(tab.id) },
                onSecondary = { vm.clearSelection(tab.id); menu.show(it, backgroundMenu(vm, vm.state.value)) },
                onDragEnd = { vm.syncFocusToSelection(tab.id, interiorVisibleListPaths(state)) },
            ),
        ) {
            when {
                tab.loading && tab.entries.isEmpty() -> DelayedLoadingIndicator(Modifier.align(Alignment.Center))
                entries.isEmpty() -> Text("Empty folder", Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                else -> {
                    LazyColumn(
                        Modifier.fillMaxSize().wheelScroll(state, uiPrefs.wheelRows, uiPrefs.animates(AnimationKind.SmoothScroll)),
                        state,
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(entries, key = { it.path }) { e ->
                            val selected = e.path in tab.selection
                            val isRoving = active && e.path == rovingPath
                            val millerFocusRequester = remember { FocusRequester() }
                            val tracker = remember(rb, e.path) { RowHandleTracker(rb, e.path) }
                            DisposableEffect(rb, e.path) {
                                onDispose {
                                    rb.itemBounds.remove(e.path)
                                    rb.dragHandleBounds.remove(e.path)
                                }
                            }
                            DisposableEffect(isRoving, millerFocusRequester) {
                                if (isRoving) focusCoord.activeFileListRequester = millerFocusRequester
                                onDispose {
                                    if (focusCoord.activeFileListRequester === millerFocusRequester) {
                                        focusCoord.activeFileListRequester = null
                                    }
                                }
                            }
                            LaunchedEffect(isRoving) {
                                val st = vm.state.value
                                if (isRoving && !focusCoord.nonListZoneFocused && st.dialog == null && !st.addressEditing && !st.paletteOpen && !st.textFocus) {
                                    runCatching { millerFocusRequester.requestFocus() }
                                }
                            }
                            MillerRow(
                                rowLook(s, e, selected = selected, focused = e.path == tab.focused, subtitle = null, cutPaths = cutPaths), e, highlighted = false,
                                Modifier.onGloballyPositioned {
                                    val bounds = rb.recordItemCoordinates(e.path, it)
                                    tracker.onRow(bounds)
                                }
                                    .keyboardFocusableItem(
                                        shape = RoundedCornerShape(10.dp),
                                        canFocus = isRoving,
                                        allowSpacebar = false,
                                        focusRequester = if (isRoving) millerFocusRequester else null,
                                        onActivate = { _, _ -> vm.open(e) },
                                        onContextMenu = { off -> vm.setSelectionIfNotSelected(e.path); menu.show(off, fileMenu(vm, vm.state.value, e)) },
                                    )
                                    .dropTarget(if (e.isDir && !selected && !e.isServer) e.path else null)
                                    .dragSource(
                                        e.path,
                                        paths = {
                                            val st = vm.state.value
                                            val t = st.tabById(tab.id) ?: st.active
                                            val visibleSel = t.selectedEntries(st.showHidden).map { it.path }
                                            (if (e.path in visibleSel) visibleSel else listOf(e.path)).filter { canDragEntry(t, it) }
                                        },
                                        onStart = { vm.setSelectionIfNotSelected(e.path) },
                                        canDrag = { rootPos ->
                                            val st = vm.state.value
                                            val t = st.tabById(tab.id) ?: st.active
                                            val visibleSel = t.selectedEntries(st.showHidden).mapTo(HashSet()) { it.path }
                                            canDragEntry(t, e.path) && (e.path in visibleSel || rb.isOnDragHandle(e.path, rootPos))
                                        },
                                    )
                                    .mouseGestures(
                                        e.path,
                                        role = Role.Button,
                                        selected = selected,
                                        onClickLabel = "Open ${e.name}",
                                        onClick = { ctrl, shift, touch ->
                                            val st = vm.state.value
                                            val t = st.tabById(tab.id) ?: st.active
                                            when {
                                                touch && t.selectedEntries(st.showHidden).isNotEmpty() -> vm.click(e.path, ctrl = true, shift = false)
                                                e.isDir && !ctrl && !shift -> vm.navigate(e.path)
                                                touch -> vm.open(e)
                                                else -> {
                                                    if (focusCoord.nonListZoneFocused) focusCoord.focusFileList()
                                                    vm.click(e.path, ctrl, shift)
                                                }
                                            }
                                        },
                                        onDoubleClick = { if (!e.isDir) vm.open(e) },
                                        onSecondary = { off -> vm.setSelectionIfNotSelected(e.path); menu.show(off, fileMenu(vm, vm.state.value, e)) },
                                        onMiddle = { if (e.isDir) vm.open(e, newTab = true) },
                                        onLongPress = { off -> handleFileLongPress(vm, tab.id, e, off, menu, touchLongPressSelectsOnly, haptics) },
                                    ),
                                handleTracker = tracker,
                            )
                        }
                        item("filler") { Box(Modifier.fillParentMaxHeightCompat().fillMaxWidth()) }
                    }
                    MarqueeOverlay(rb)
                }
            }
        }
        if (entries.isNotEmpty()) {
            LazyListScrollbar(state, Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
private fun MillerRow(
    look: RowLook,
    e: FileEntry,
    highlighted: Boolean,
    modifier: Modifier,
    handleTracker: RowHandleTracker? = null,
) {
    val cs = MaterialTheme.colorScheme
    val drag = LocalDrag.current
    val selected = look.selected
    val focused = look.focused
    val cut = look.cut
    val shape = RoundedCornerShape(10.dp)
    val keyboardMode = LocalFocusCoordinator.current.keyboardFocusVisible
    val bg = when {
        drag.active && drag.hover == e.path -> cs.primaryContainer
        selected -> cs.secondaryContainer
        highlighted -> cs.surfaceContainerHighest
        else -> Color.Transparent
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = ROW_MARGIN).heightIn(min = 48.dp).alpha(if (cut) 0.5f else 1f)
            .clip(shape).background(bg).hoverHighlight(cs.onSurface.copy(alpha = 0.06f), shape, enabled = bg == Color.Transparent)
            .then(if (focused && keyboardMode) Modifier.border(2.dp, cs.primary.copy(alpha = 0.7f), shape) else Modifier)
            .then(modifier).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            e.icon(),
            null,
            Modifier.size(18.dp).then(
                if (handleTracker != null) Modifier.onGloballyPositioned { handleTracker.onIcon(it.boundsInRoot()) } else Modifier,
            ),
            tint = e.tint(),
        )
        Box(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(
                e.name,
                if (handleTracker != null) Modifier.onGloballyPositioned { handleTracker.onName(it.boundsInRoot()) } else Modifier,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = if (selected) cs.onSecondaryContainer else cs.onSurface,
            )
        }
        MarkBadges(look, Modifier.padding(horizontal = 4.dp), dot = 7.dp)
        if (e.isDir) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
    }
}

/** Small preview/details column shown after the current column when a single file is selected. */
@Composable
private fun MillerPreview(vm: BrowserViewModel, e: FileEntry) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(280.dp).fillMaxHeight().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.2f).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerLow),
            contentAlignment = Alignment.Center,
        ) {
            EntryThumbnail(vm, e, sizePx = 560, iconSize = 64.dp, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        Text(e.name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text("${e.typeLabel} • ${formatSize(e.size)}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Text("Modified ${formatDate(e.modified)}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}
