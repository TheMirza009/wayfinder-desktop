// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.browser

import com.droid.wayfinder.LocalDragBinder
import com.droid.wayfinder.LocalFileDragOut
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.droid.wayfinder.LocalWindowCloser
import com.droid.wayfinder.LocalWindowOpener
import com.droid.wayfinder.R
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.platform.BackHandler
import com.droid.wayfinder.platform.DesktopOpen
import com.droid.wayfinder.platform.FileClipboard
import com.droid.wayfinder.platform.getString
import com.droid.wayfinder.platform.stringResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.droid.wayfinder.ui.ActionTooltip
import com.droid.wayfinder.ui.LocalWindowDragId
import com.droid.wayfinder.ui.benchmark.BenchmarkRunning
import com.droid.wayfinder.ui.benchmark.BenchmarkTargets
import com.droid.wayfinder.ui.chrome.CommandPalette
import com.droid.wayfinder.ui.chrome.Sidebar
import com.droid.wayfinder.ui.chrome.SidebarHandle
import com.droid.wayfinder.ui.chrome.TitleBar
import com.droid.wayfinder.ui.chrome.Toolbar
import com.droid.wayfinder.ui.dialogs.Dialogs
import com.droid.wayfinder.ui.list.ContentCard
import com.droid.wayfinder.ui.list.DragController
import com.droid.wayfinder.ui.list.LocalDrag
import com.droid.wayfinder.ui.list.LocalMenu
import com.droid.wayfinder.ui.list.LocalTouchLongPressSelectsOnly
import com.droid.wayfinder.ui.list.MenuController
import com.droid.wayfinder.ui.list.MenuHost
import com.droid.wayfinder.ui.list.awaitAnyDown
import com.droid.wayfinder.ui.list.backgroundMenu
import com.droid.wayfinder.ui.list.fileMenu
import com.droid.wayfinder.ui.preview.PreviewPane
import com.droid.wayfinder.ui.preview.QuickLook
import com.droid.wayfinder.ui.sameWindowDragBridge
import androidx.compose.ui.layout.layout
import com.droid.wayfinder.ui.BoxWithSizeClass

internal class LiveSnackbarVisuals(
    initialMessage: String,
    override val actionLabel: String? = null,
    override val withDismissAction: Boolean = false,
    override val duration: SnackbarDuration = SnackbarDuration.Short,
    val key: String? = null,
) : SnackbarVisuals {
    var liveMessage by mutableStateOf(initialMessage)
    override val message: String get() = liveMessage
}

/**
 * Coordinates snackbar presentation without blocking the `UiEvent` collector.
 *
 * When a new toast shares a non-null [key] and [actionLabel] with the currently active snackbar,
 * its message is updated in place and its auto-dismiss timer is reset—preventing queueing and
 * crossfade flicker during rapid updates such as repeated zoom changes.
 */
internal class TransientSnackbarController(
    private val hostState: SnackbarHostState,
    private val scope: CoroutineScope,
    private val resolveTimeoutMs: (durationMs: Long, hasAction: Boolean) -> Long = { ms, _ -> ms },
) {
    private var snackbarJob: Job? = null
    private var dismissJob: Job? = null
    private var activeVisuals: LiveSnackbarVisuals? = null

    fun show(
        message: String,
        actionLabel: String? = null,
        key: String? = null,
        durationMs: Long? = null,
        onAction: (() -> Unit)? = null,
    ) {
        val current = activeVisuals
        if (key != null &&
            current != null &&
            current.key == key &&
            current.actionLabel == actionLabel &&
            snackbarJob?.isActive == true
        ) {
            current.liveMessage = message
            scheduleDismiss(current, durationMs)
            return
        }

        // Preserve active actionable snackbars (e.g. "Moved to Trash [Undo]") when a low-priority
        // ephemeral status toast (zoom / theme) fires, so the user never loses Undo affordance.
        if (current != null &&
            current.actionLabel != null &&
            snackbarJob?.isActive == true &&
            actionLabel == null &&
            durationMs != null
        ) {
            return
        }

        dismissJob?.cancel()
        snackbarJob?.cancel()
        hostState.currentSnackbarData?.dismiss()

        val visuals = LiveSnackbarVisuals(
            initialMessage = message,
            actionLabel = actionLabel,
            duration = if (durationMs != null) SnackbarDuration.Indefinite else SnackbarDuration.Short,
            key = key,
        )
        activeVisuals = visuals
        snackbarJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val result = hostState.showSnackbar(visuals)
                if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
            } finally {
                if (activeVisuals === visuals) {
                    activeVisuals = null
                    dismissJob?.cancel()
                    dismissJob = null
                }
            }
        }
        scheduleDismiss(visuals, durationMs)
    }

    private fun scheduleDismiss(visuals: LiveSnackbarVisuals, durationMs: Long?) {
        dismissJob?.cancel()
        dismissJob = if (durationMs != null) {
            scope.launch {
                if (hostState.currentSnackbarData?.visuals !== visuals) {
                    snapshotFlow { hostState.currentSnackbarData?.visuals }.first { it === visuals }
                }
                delay(resolveTimeoutMs(durationMs, visuals.actionLabel != null))
                if (hostState.currentSnackbarData?.visuals === visuals) {
                    hostState.currentSnackbarData?.dismiss()
                }
            }
        } else {
            null
        }
    }
}

private fun Modifier.reclaimFocus(vm: BrowserViewModel, fm: FocusManager, focusCoord: FocusCoordinator, root: FocusRequester): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            awaitAnyDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (vm.state.value.textFocus) {
                fm.clearFocus()
                if (!focusCoord.focusFileList()) runCatching { root.requestFocus() }
            }
        }
    }

private fun moveFocusWithWrap(
    fm: FocusManager,
    focusCoord: FocusCoordinator,
    shift: Boolean,
    showSidebar: Boolean,
    fromFileList: Boolean,
): Boolean {
    if (!shift && fromFileList) {
        if (showSidebar && focusCoord.requestSidebarFirst()) return true
        if (focusCoord.requestTitleBarFirst()) return true
    }
    if (fm.moveFocus(if (shift) FocusDirection.Previous else FocusDirection.Next)) return true
    return if (shift) focusCoord.focusFileList() else focusCoord.requestTitleBarFirst()
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun AppRoot(vm: BrowserViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    val openWindow = LocalWindowOpener.current
    val closeWindow = LocalWindowCloser.current
    val dragOut = LocalFileDragOut.current
    val bindDrag = LocalDragBinder.current
    val menu = remember { MenuController() }
    DisposableEffect(menu) {
        BenchmarkTargets.menu = menu
        onDispose { if (BenchmarkTargets.menu === menu) BenchmarkTargets.menu = null }
    }
    val drag = remember { DragController() }
    val windowDragId = remember(drag) { System.identityHashCode(drag) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    CompositionLocalProvider(LocalWindowDragId provides windowDragId) {
    Box(
        Modifier
            .fillMaxSize()
            .sameWindowDragBridge(drag, windowDragId),
    ) {
    val snackbar = remember { SnackbarHostState() }
    val accessibilityManager = LocalAccessibilityManager.current
    val rootFocus = remember { FocusRequester() }
    val fm = LocalFocusManager.current
    var lastPointer by remember { mutableStateOf(Offset(400f, 300f)) }
    var typeBuffer by remember { mutableStateOf("") }
    var isCompactViewport by remember { mutableStateOf(false) }
    var isPreviewViewport by remember { mutableStateOf(false) }
    var typeTime by remember { mutableStateOf(0L) }
    val providedFocusCoord = LocalFocusCoordinator.current
    val focusCoord = remember(providedFocusCoord) {
        if (providedFocusCoord !== DefaultFocusCoordinator) providedFocusCoord else FocusCoordinator()
    }
    val inputModeManager = LocalInputModeManager.current
    var titleZoneFocused by remember { mutableStateOf(false) }
    var toolbarZoneFocused by remember { mutableStateOf(false) }
    var sidebarZoneFocused by remember { mutableStateOf(false) }
    var previewZoneFocused by remember { mutableStateOf(false) }
    var drawerZoneFocused by remember { mutableStateOf(false) }
    var quickLookZoneFocused by remember { mutableStateOf(false) }
    var contentZoneFocused by remember { mutableStateOf(false) }

    val nonListFocused = titleZoneFocused ||
        toolbarZoneFocused ||
        sidebarZoneFocused ||
        previewZoneFocused ||
        drawerZoneFocused ||
        quickLookZoneFocused ||
        focusCoord.contentAuxControlsFocused
    val anyChildFocused = nonListFocused || contentZoneFocused
    SideEffect { focusCoord.nonListZoneFocused = nonListFocused }
    var wasQuickLookOpen by remember { mutableStateOf(s.quickLook != null) }
    LaunchedEffect(s.quickLook != null) {
        val open = s.quickLook != null
        if (wasQuickLookOpen && !open) {
            quickLookZoneFocused = false
            focusCoord.focusFileList()
        }
        wasQuickLookOpen = open
    }
    // After a dialog (Open with, Rename...) closes, keyboard focus returns to the list so Space and the arrows work.
    var wasDialogOpen by remember { mutableStateOf(s.dialog != null) }
    LaunchedEffect(s.dialog != null) {
        val open = s.dialog != null
        if (wasDialogOpen && !open && !s.addressEditing && !s.paletteOpen) focusCoord.focusFileList()
        wasDialogOpen = open
    }
    var tabExitedAddressBar by remember { mutableStateOf(false) }
    var wasAddressEditing by remember { mutableStateOf(s.addressEditing) }
    LaunchedEffect(s.addressEditing) {
        val editing = s.addressEditing
        if (wasAddressEditing && !editing) {
            if (!tabExitedAddressBar && s.dialog == null && !s.paletteOpen) {
                toolbarZoneFocused = false
                if (!focusCoord.focusFileList()) runCatching { rootFocus.requestFocus() }
            }
            tabExitedAddressBar = false
        }
        wasAddressEditing = editing
    }

    SideEffect {
        bindDrag(drag)
        drag.onDrop = { t, p, copy -> vm.dropOn(t, p, copy) }
        drag.onLeaveWindow = { paths ->
            // Archive entries and network files have no local file another app could read.
            val local = paths.all { FsPath.isLocalFile(it) }
            if (local) dragOut(paths)
            local
        }
    }
    LaunchedEffect(anyChildFocused, s.dialog == null, s.addressEditing, s.paletteOpen, s.active.path, s.active.loading) {
        if (!anyChildFocused && s.dialog == null && !s.addressEditing && !s.paletteOpen && !s.active.loading) {
            if (!focusCoord.focusFileList()) runCatching { rootFocus.requestFocus() }
        }
    }

    val currentAccessibilityManager by rememberUpdatedState(accessibilityManager)

    LaunchedEffect(Unit) {
        val toasts = TransientSnackbarController(snackbar, this) { durationMs, hasAction ->
            currentAccessibilityManager?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = durationMs,
                containsIcons = false,
                containsText = true,
                containsControls = hasAction,
            ) ?: durationMs
        }

        vm.events.collect { e ->
            when (e) {
                is UiEvent.OpenFile -> if (e.chooser) vm.showOpenWith(e.path) else DesktopOpen.open(e.path) { msg -> vm.onOpenFailed(e.path, msg) }
                is UiEvent.CopyText -> {
                    FileClipboard.writeText(e.text)
                    toasts.show("${e.what} copied")
                }
                is UiEvent.NewWindow -> openWindow(e.path)
                is UiEvent.Finish -> closeWindow()
                is UiEvent.OpenExternalUrl -> {
                    val scheme = e.url.substringBefore("://", "").lowercase()
                    if (scheme == "https" || scheme == "http") {
                        DesktopOpen.open(e.url) { toasts.show("No browser available to open ${e.url}") }
                    }
                }
                is UiEvent.Toast -> {
                    toasts.show(
                        message = e.message,
                        actionLabel = if (e.undo) getString(R.string.action_undo) else null,
                        key = e.key,
                        durationMs = e.durationMs,
                        onAction = if (e.undo) vm::undo else null,
                    )
                }
            }
        }
    }

    fun onKey(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        focusCoord.keyboardFocusVisible = true
        if (inputModeManager.inputMode != InputMode.Keyboard) {
            runCatching { inputModeManager.requestInputMode(InputMode.Keyboard) }
        }
        val st = vm.state.value
        val ctrl = e.isCtrlPressed || e.isMetaPressed
        val shift = e.isShiftPressed
        val alt = e.isAltPressed
        val k = e.key
        val tab = st.active

        // The command palette handles its own keys (Ctrl+K toggles it closed).
        if (st.paletteOpen) {
            if (ctrl && !shift && k == Key.K) { vm.closePalette(); return true }
            return false
        }
        if (st.dialog != null) return false

        // Quick Look overlay owns the keyboard while open.
        if (st.quickLook != null) {
            if (!ctrl && !alt && k == Key.Tab) {
                if (!shift) {
                    if (!quickLookZoneFocused) {
                        focusCoord.requestQuickLookFirst()
                    } else {
                        val moved = fm.moveFocus(FocusDirection.Next)
                        if (!moved || !quickLookZoneFocused) {
                            focusCoord.requestQuickLookFirst()
                        }
                    }
                } else {
                    if (!quickLookZoneFocused) {
                        focusCoord.requestQuickLookLast()
                    } else {
                        val moved = fm.moveFocus(FocusDirection.Previous)
                        if (!moved || !quickLookZoneFocused) {
                            focusCoord.requestQuickLookLast()
                        }
                    }
                }
                return true
            }
            val mediaActions = focusCoord.activeQuickLookMediaActions
            if (quickLookZoneFocused && !ctrl && !alt && (k == Key.Enter || k == Key.NumPadEnter || k == Key.Spacebar)) {
                if (mediaActions?.isSliderFocused?.invoke() == true) {
                    mediaActions.togglePlayPause()
                    return true
                }
                return false
            }
            if (!ctrl && !alt && mediaActions != null) {
                when {
                    k == Key.K || k == Key.P || k == Key.MediaPlayPause -> {
                        mediaActions.togglePlayPause()
                        return true
                    }
                    (k == Key.J || k == Key.MediaRewind) && mediaActions.seekBy != null -> {
                        mediaActions.seekBy.invoke(-com.droid.wayfinder.data.media.MediaPreviewSupport.SEEK_STEP_MS)
                        return true
                    }
                    (k == Key.L || k == Key.MediaFastForward) && mediaActions.seekBy != null -> {
                        mediaActions.seekBy.invoke(com.droid.wayfinder.data.media.MediaPreviewSupport.SEEK_STEP_MS)
                        return true
                    }
                    k == Key.M && mediaActions.toggleMute != null -> {
                        mediaActions.toggleMute.invoke()
                        return true
                    }
                    k == Key.DirectionLeft && (shift || mediaActions.isSliderFocused()) && mediaActions.seekBy != null -> {
                        val step = if (shift) {
                            com.droid.wayfinder.data.media.MediaPreviewSupport.SEEK_STEP_MS
                        } else {
                            com.droid.wayfinder.data.media.MediaPreviewSupport.SLIDER_KEY_STEP_MS
                        }
                        mediaActions.seekBy.invoke(-step)
                        return true
                    }
                    k == Key.DirectionRight && (shift || mediaActions.isSliderFocused()) && mediaActions.seekBy != null -> {
                        val step = if (shift) {
                            com.droid.wayfinder.data.media.MediaPreviewSupport.SEEK_STEP_MS
                        } else {
                            com.droid.wayfinder.data.media.MediaPreviewSupport.SLIDER_KEY_STEP_MS
                        }
                        mediaActions.seekBy.invoke(step)
                        return true
                    }
                }
            }
            val cols = if (tab.viewMode == ViewMode.Grid) vm.gridColumns else 1
            when (k) {
                Key.Spacebar, Key.Escape, Key.Back -> vm.closeQuickLook()
                Key.Enter, Key.NumPadEnter -> { vm.closeQuickLook(); vm.openSelection() }
                Key.DirectionLeft -> vm.quickLookMove(-1)
                Key.DirectionRight -> vm.quickLookMove(1)
                Key.DirectionUp -> vm.quickLookMove(-cols)
                Key.DirectionDown -> vm.quickLookMove(cols)
                else -> if (ctrl && k == Key.W) vm.closeQuickLook()
            }
            return true
        }

        // Shortcuts that work everywhere, even while typing.
        if (ctrl && !alt) {
            when {
                k == Key.T && !shift -> { vm.newTab(); return true }
                k == Key.T && shift -> { vm.reopenClosedTab(); return true }
                k == Key.W -> { vm.closeTab(st.active.id); return true }
                k == Key.Tab -> { vm.cycleTab(if (shift) -1 else 1); return true }
                k == Key.PageDown && shift -> { vm.moveTabBy(st.activeId, if (isRtl) -1 else 1); return true }
                k == Key.PageUp && shift -> { vm.moveTabBy(st.activeId, if (isRtl) 1 else -1); return true }
                k == Key.PageDown -> { vm.cycleTab(1); return true }
                k == Key.PageUp -> { vm.cycleTab(-1); return true }
                k == Key.L -> { vm.setAddressEditing(true); return true }
                k == Key.F || k == Key.E -> { vm.requestSearchFocus(); return true }
                k == Key.K && shift -> { vm.showConnectDialog(); return true }
                k == Key.K -> { vm.openPalette(); return true }
                k == Key.Comma && !shift -> { vm.showSettings(); return true }
                k == Key.N && !shift -> { vm.newWindow(); return true }
                k == Key.Equals || k == Key.Plus || k == Key.NumPadAdd -> { vm.zoomBy(1); return true }
                k == Key.Minus || k == Key.NumPadSubtract -> { vm.zoomBy(-1); return true }
                k == Key.Zero || k == Key.NumPad0 -> { vm.zoomBy(0); return true }
            }
        }
        if (alt && !ctrl && !shift && digitIndex(k) >= 0) { vm.selectTabIndex(digitIndex(k)); return true }
        if (alt && !ctrl && k == Key.D) { vm.setAddressEditing(true); return true }
        if (k == Key.F1) { vm.showDialog(Dialog.Shortcuts); return true }

        val showSidebarNow = st.sidebarVisible && !isCompactViewport
        val showPreviewNow = st.previewVisible && isPreviewViewport
        val showDrawerNow = st.compactSidebarOpen && isCompactViewport

        // Handle Tab / Shift+Tab before textFocus early-return so single-line SearchField / AddressBar never trap Tab.
        if (!ctrl && !alt && k == Key.Tab) {
            if (!shift && st.addressEditing && st.addressTabCompletable) return false
            if (showDrawerNow) {
                if (!shift) {
                    val moved = fm.moveFocus(FocusDirection.Next)
                    if (!moved || !drawerZoneFocused) {
                        if (!focusCoord.requestDrawerFirst()) focusCoord.requestSidebarFirst()
                    }
                } else {
                    val moved = fm.moveFocus(FocusDirection.Previous)
                    if (!moved || !drawerZoneFocused) {
                        if (!focusCoord.requestSidebarLast()) focusCoord.requestDrawerFirst()
                    }
                }
                return true
            }
            if (st.dualPane && !shift && !focusCoord.nonListZoneFocused && !st.textFocus) {
                vm.switchPane()
                return true
            }
            if (st.textFocus) {
                if (st.addressEditing) {
                    tabExitedAddressBar = true
                    vm.setAddressEditing(false)
                }
                vm.setTextFocus(false)
            }
            val wasSidebar = sidebarZoneFocused
            val wasTitle = titleZoneFocused
            val wasToolbar = toolbarZoneFocused
            val wasPreview = previewZoneFocused
            val wasContentAux = focusCoord.contentAuxControlsFocused
            val wasFileList = !focusCoord.nonListZoneFocused

            fun advanceAfterContentCard() {
                if (showPreviewNow && focusCoord.requestPreviewFirst()) return
                if (showSidebarNow && focusCoord.requestSidebarFirst()) return
                focusCoord.requestTitleBarFirst()
            }

            if (!shift) {
                when {
                    wasFileList -> {
                        val moved = fm.moveFocus(FocusDirection.Next)
                        if (moved && focusCoord.contentAuxControlsFocused) return true
                        if (moved && showPreviewNow && previewZoneFocused) return true
                        advanceAfterContentCard()
                    }
                    wasContentAux -> {
                        val moved = fm.moveFocus(FocusDirection.Next)
                        if (!moved || (!focusCoord.contentAuxControlsFocused && !contentZoneFocused)) {
                            if (!(moved && showPreviewNow && previewZoneFocused)) {
                                advanceAfterContentCard()
                            }
                        }
                    }
                    wasPreview -> {
                        val moved = fm.moveFocus(FocusDirection.Next)
                        if (!moved || !previewZoneFocused) {
                            if (!showSidebarNow || !focusCoord.requestSidebarFirst()) {
                                focusCoord.requestTitleBarFirst()
                            }
                        }
                    }
                    wasSidebar -> {
                        val moved = fm.moveFocus(FocusDirection.Next)
                        if (!moved || !sidebarZoneFocused) {
                            focusCoord.requestTitleBarFirst()
                        }
                    }
                    wasToolbar -> {
                        val moved = fm.moveFocus(FocusDirection.Next)
                        if (!moved || !toolbarZoneFocused) {
                            if (!focusCoord.focusFileList()) {
                                focusCoord.requestTitleBarFirst()
                            }
                        }
                    }
                    else -> {
                        if (!fm.moveFocus(FocusDirection.Next)) {
                            focusCoord.focusFileList()
                        }
                    }
                }
            } else {
                when {
                    wasFileList -> {
                        val moved = fm.moveFocus(FocusDirection.Previous)
                        if (!moved || !focusCoord.contentAuxControlsFocused) {
                            if (!focusCoord.requestToolbarLast()) {
                                focusCoord.requestTitleBarLast()
                            }
                        }
                    }
                    wasContentAux -> {
                        val moved = fm.moveFocus(FocusDirection.Previous)
                        if (!moved || (!focusCoord.contentAuxControlsFocused && !contentZoneFocused)) {
                            if (!focusCoord.requestToolbarLast()) {
                                focusCoord.requestTitleBarLast()
                            }
                        }
                    }
                    wasToolbar -> {
                        val moved = fm.moveFocus(FocusDirection.Previous)
                        if (!moved || !toolbarZoneFocused) {
                            if (!focusCoord.requestTitleBarLast()) {
                                focusCoord.focusFileList()
                            }
                        }
                    }
                    wasTitle -> {
                        val moved = fm.moveFocus(FocusDirection.Previous)
                        if (!moved || !titleZoneFocused) {
                            when {
                                showSidebarNow && focusCoord.requestSidebarLast() -> Unit
                                showPreviewNow && focusCoord.requestPreviewFirst() -> Unit
                                else -> focusCoord.focusFileList()
                            }
                        }
                    }
                    wasSidebar -> {
                        val moved = fm.moveFocus(FocusDirection.Previous)
                        if (!moved || !sidebarZoneFocused) {
                            if (!showPreviewNow || !focusCoord.requestPreviewFirst()) {
                                focusCoord.focusFileList()
                            }
                        }
                    }
                    wasPreview -> {
                        val moved = fm.moveFocus(FocusDirection.Previous)
                        if (!moved || !previewZoneFocused) {
                            focusCoord.focusFileList()
                        }
                    }
                    else -> {
                        if (!fm.moveFocus(FocusDirection.Previous)) {
                            focusCoord.requestTitleBarLast()
                        }
                    }
                }
            }
            return true
        }

        if (st.textFocus) return false

        val columns = tab.viewMode == ViewMode.Columns
        if (ctrl && !alt) {
            val di = digitIndex(k)
            when {
                !shift && di == 0 -> { vm.setViewMode(ViewMode.Details); return true }
                !shift && di == 1 -> { vm.setViewMode(ViewMode.Grid); return true }
                !shift && di == 2 -> { vm.setViewMode(ViewMode.Columns); return true }
                !shift && di == 3 -> { vm.toggleDualPane(); return true }
                k == Key.A && !shift -> { vm.selectAll(); return true }
                k == Key.A -> { vm.clearSelection(); return true }
                k == Key.C && shift -> { vm.copyPathToClipboard(); return true }
                k == Key.C -> { vm.copy(); return true }
                k == Key.X -> { vm.cut(); return true }
                k == Key.V -> { vm.paste(); return true }
                k == Key.Z && shift -> { vm.redo(); return true }
                k == Key.Z -> { vm.undo(); return true }
                k == Key.Y -> { vm.redo(); return true }
                k == Key.I && shift -> { vm.invertSelection(); return true }
                k == Key.I -> { vm.showProperties(); return true }
                k == Key.H -> { vm.toggleHidden(); return true }
                k == Key.R && shift -> { vm.requestBatchRename(); return true }
                k == Key.R -> { vm.refresh(); return true }
                k == Key.Backslash -> { if (isCompactViewport) vm.toggleCompactSidebar() else vm.toggleSidebar(); return true }
                k == Key.B -> {
                    val targets = tab.selectedEntries(st.showHidden).filter { !it.isServer && !it.isShare && !FsPath.isZip(it.path) }.map { it.path }
                    if (targets.isNotEmpty()) vm.togglePins(targets) else vm.togglePin(tab.path)
                    return true
                }
                k == Key.D && !shift -> { vm.duplicate(); return true }
                k == Key.N && shift -> { vm.requestNewItem(true); return true }
                k == Key.M && shift -> { vm.requestNewItem(false); return true }
                k == Key.Enter || k == Key.NumPadEnter -> { vm.openSelection(newTab = true); return true }
                k == Key.Spacebar -> { vm.toggleFocusedSelection(); return true }
                k == Key.DirectionDown || k == Key.DirectionUp || k == Key.DirectionLeft || k == Key.DirectionRight -> {
                    if (focusCoord.nonListZoneFocused) return false
                    val cols = if (tab.viewMode == ViewMode.Grid) vm.gridColumns else 1
                    val d = when (k) { Key.DirectionDown -> cols; Key.DirectionUp -> -cols; Key.DirectionRight -> 1; else -> -1 }
                    if (cols == 1 && (k == Key.DirectionLeft || k == Key.DirectionRight)) return false
                    vm.moveFocus(d, extend = shift, keepSelection = true); return true
                }
            }
            return false
        }
        if (alt && ctrl) {
            if (k == Key.N) { vm.requestNewItem(false); return true }
            return false
        }
        if (alt) {
            when (k) {
                Key.DirectionLeft -> vm.back()
                Key.DirectionRight -> vm.forward()
                Key.DirectionUp -> vm.up()
                Key.P -> vm.togglePreview()
                Key.L -> if (shift) vm.locateInTree() else return false
                Key.F4 -> if (shift && vm.terminalHereAllowed()) vm.openTerminalHere() else return false
                Key.Enter, Key.NumPadEnter -> vm.showProperties()
                else -> return false
            }
            return true
        }

        // When keyboard focus is inside TitleBar, Toolbar, Sidebar, PreviewPane, or CompactSidebarDrawer,
        // let focused controls receive Enter, Spacebar, Arrow keys, and Menu natively.
        if (focusCoord.nonListZoneFocused) {
            when (k) {
                Key.F2 -> { vm.requestRename(); return true }
                Key.F3 -> { vm.toggleDualPane(); return true }
                Key.F5 -> { if (st.dualPane) vm.transferToOtherPane(move = false) else vm.refresh(); return true }
                Key.F6 -> {
                    when {
                        sidebarZoneFocused -> focusCoord.requestTitleBarFirst()
                        titleZoneFocused -> fm.moveFocus(FocusDirection.Down)
                        else -> focusCoord.focusFileList()
                    }
                    return true
                }
                Key.Escape -> {
                    if (st.compactSidebarOpen) vm.setCompactSidebarOpen(false) else focusCoord.focusFileList()
                    return true
                }
                else -> return false
            }
        }

        val cols = if (tab.viewMode == ViewMode.Grid) vm.gridColumns else 1
        when (k) {
            Key.F2 -> vm.requestRename()
            Key.F3 -> vm.toggleDualPane()
            Key.F5 -> if (st.dualPane) vm.transferToOtherPane(move = false) else vm.refresh()
            Key.F6 -> if (st.dualPane) {
                if (tab.selectedEntries(st.showHidden).isNotEmpty()) vm.transferToOtherPane(move = true) else vm.switchPane()
            } else {
                return moveFocusWithWrap(fm, focusCoord, shift, showSidebarNow, fromFileList = true)
            }
            Key.Delete -> vm.requestDelete(permanent = shift)
            Key.Enter, Key.NumPadEnter -> vm.openSelection()
            Key.Spacebar -> vm.toggleQuickLook()
            Key.Backspace, Key.Back -> vm.back()
            Key.Forward -> vm.forward()
            Key.Escape -> if (st.compactSidebarOpen) vm.setCompactSidebarOpen(false) else if (tab.selectedEntries(st.showHidden).isNotEmpty()) vm.clearSelection() else if (tab.query.isNotEmpty()) vm.setQuery("") else return false
            Key.DirectionDown -> vm.moveFocus(cols, shift)
            Key.DirectionUp -> vm.moveFocus(-cols, shift)
            Key.DirectionRight -> if (columns) vm.columnEnter() else if (cols > 1) vm.moveFocus(1, shift) else return false
            Key.DirectionLeft -> if (columns) vm.up() else if (cols > 1) vm.moveFocus(-1, shift) else return false
            Key.PageDown -> vm.moveFocus(vm.pageSize.coerceAtLeast(1) * cols, shift)
            Key.PageUp -> vm.moveFocus(-vm.pageSize.coerceAtLeast(1) * cols, shift)
            Key.MoveHome -> vm.focusEdge(false, shift)
            Key.MoveEnd -> vm.focusEdge(true, shift)
            Key.Menu -> {
                menu.show(lastPointer, tab.selectedEntries(st.showHidden).firstOrNull()?.let { fileMenu(vm, st, it) } ?: backgroundMenu(vm, st))
            }
            else -> {
                val cp = e.utf16CodePoint
                if (cp > 32 && cp != java.awt.event.KeyEvent.CHAR_UNDEFINED.code && !Character.isISOControl(cp)) {
                    val now = System.currentTimeMillis()
                    typeBuffer = if (now - typeTime > 900) cp.toChar().toString() else typeBuffer + cp.toChar()
                    typeTime = now
                    vm.typeAhead(typeBuffer)
                } else return false
            }
        }
        return true
    }

    // Interface zoom (Ctrl+= / Ctrl+- / Ctrl+0) scales everything by overriding the density.
    val baseDensity = LocalDensity.current
    val zoomed = remember(baseDensity, s.zoom) { Density(baseDensity.density * s.zoom, baseDensity.fontScale) }
    // Files dragged in from other apps land on the same targets as in-app drags. AWT reports the
    // position in unscaled window units.
    val externalDrop = remember(drag, baseDensity) {
        object : DragAndDropTarget {
            private fun position(event: DragAndDropEvent): Offset? {
                val at = when (val native = event.nativeEvent) {
                    is DropTargetDragEvent -> native.location
                    is DropTargetDropEvent -> native.location
                    else -> return null
                }
                return Offset(at.x * baseDensity.density, at.y * baseDensity.density)
            }

            override fun onMoved(event: DragAndDropEvent) = drag.hoverExternal(position(event))
            override fun onExited(event: DragAndDropEvent) = drag.hoverExternal(null)
            override fun onEnded(event: DragAndDropEvent) = drag.hoverExternal(null)

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val at = position(event) ?: return false
                val files = runCatching {
                    (event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).map { (it as File).path }
                }.getOrDefault(emptyList())
                drag.dropExternal(at, files)
                return files.isNotEmpty()
            }
        }
    }
    CompositionLocalProvider(LocalMenu provides menu, LocalDrag provides drag, LocalFocusCoordinator provides focusCoord, LocalDensity provides zoomed) {
        Box(
            Modifier.fillMaxSize().background(cs.surfaceContainerLow)
                .onPreviewKeyEvent(::onKey)
                .dragAndDropTarget(
                    shouldStartDragAndDrop = { it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
                    target = externalDrop,
                )
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            ev.changes.firstOrNull()?.let { ch ->
                                lastPointer = ch.position
                                if (ch.pressed) {
                                    if (focusCoord.keyboardFocusVisible) {
                                        focusCoord.keyboardFocusVisible = false
                                    }
                                }
                            }
                            // Mouse side buttons walk folder history (Escape never does).
                            if (ev.type == PointerEventType.Press) {
                                if (ev.buttons.isBackPressed) vm.back()
                                if (ev.buttons.isForwardPressed) vm.forward()
                            }
                        }
                    }
                },
        ) {
            // Leaf fallback focus target active only before a child zone mounts, never visited during Tab traversal.
            Box(
                Modifier.size(0.dp)
                    .focusRequester(rootFocus)
                    .focusProperties { canFocus = !anyChildFocused }
                    .focusable(),
            )
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(
                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ),
            ) {
                Box(Modifier.onFocusChanged { titleZoneFocused = it.hasFocus }.reclaimFocus(vm, fm, focusCoord, rootFocus)) {
                    TitleBar(vm, s) { off, items -> menu.show(off, items) }
                }
                Box(Modifier.onFocusChanged { toolbarZoneFocused = it.hasFocus }) {
                    Toolbar(vm, s)
                }
                BoxWithSizeClass(
                    { it.maxWidth.toDp().let { width -> (width < 600.dp) to (width >= 900.dp) } },
                    Modifier.weight(1f).fillMaxWidth().reclaimFocus(vm, fm, focusCoord, rootFocus),
                ) { (compact, previewFits) ->
                    SideEffect {
                        isCompactViewport = compact
                        isPreviewViewport = previewFits
                    }
                    LaunchedEffect(compact) {
                        if (!compact && s.compactSidebarOpen) vm.setCompactSidebarOpen(false)
                    }
                    val showSidebar = s.sidebarVisible && !compact
                    val showPreview = s.previewVisible && previewFits
                    val hasDesktopCaption = WindowInsets.captionBar.getTop(LocalDensity.current) > 0
                    val touchLongPressSelectsOnly = compact && !hasDesktopCaption
                    LaunchedEffect(showSidebar) { if (!showSidebar) sidebarZoneFocused = false }
                    LaunchedEffect(showPreview) { if (!showPreview) previewZoneFocused = false }
                    CompositionLocalProvider(LocalTouchLongPressSelectsOnly provides touchLongPressSelectsOnly) {
                    Row(Modifier.fillMaxSize().padding(end = 8.dp, bottom = 8.dp)) {
                        if (showSidebar) {
                            Box(Modifier.onFocusChanged { sidebarZoneFocused = it.hasFocus }) {
                                // The width is read while measuring: a drag relayouts without recomposing.
                                val width = Modifier.layout { measurable, constraints ->
                                    val w = vm.sidebarWidth.dp.roundToPx().coerceIn(constraints.minWidth, constraints.maxWidth)
                                    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                                }
                                Sidebar(vm, s, width.fillMaxSize())
                            }
                            SidebarHandle({ vm.sidebarWidth }) { vm.setSidebarWidth(it) }
                        } else Box(Modifier.width(8.dp))
                        ContentCard(vm, s, Modifier.weight(1f).fillMaxSize().onFocusChanged { contentZoneFocused = it.hasFocus })
                        if (showPreview) {
                            Box(Modifier.width(8.dp))
                            Box(Modifier.onFocusChanged { previewZoneFocused = it.hasFocus }) {
                                PreviewPane(vm, s, Modifier.width(300.dp).fillMaxSize())
                            }
                        }
                    }
                    }
                }
            }
            if (isCompactViewport && s.compactSidebarOpen) {
                Box(Modifier.onFocusChanged { drawerZoneFocused = it.hasFocus }) {
                    CompactSidebarDrawer(vm, s)
                }
            } else if (drawerZoneFocused) {
                SideEffect { drawerZoneFocused = false }
            }
            Box(Modifier.onFocusChanged { quickLookZoneFocused = it.hasFocus }) {
                QuickLook(vm, s)
            }
            if (s.paletteOpen) {
                CommandPalette(vm = vm, s = s)
            }
            MenuHost(menu)
            Dialogs(vm, s)
            BenchmarkRunning(vm, s, Modifier.align(Alignment.BottomCenter))
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .union(WindowInsets.ime)
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    )
                    .padding(start = 16.dp, end = 16.dp, bottom = 44.dp),
            ) { data ->
                val hasAction = data.visuals.actionLabel != null
                Surface(
                    shape = SnackbarDefaults.shape,
                    color = SnackbarDefaults.color,
                    contentColor = SnackbarDefaults.contentColor,
                    shadowElevation = 6.dp,
                    modifier = Modifier.widthIn(max = 420.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(
                            start = 16.dp,
                            end = if (hasAction) 8.dp else 16.dp,
                            top = if (hasAction) 4.dp else 12.dp,
                            bottom = if (hasAction) 4.dp else 12.dp,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = data.visuals.message,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(vertical = if (hasAction) 8.dp else 0.dp),
                        )
                        data.visuals.actionLabel?.let { label ->
                            TextButton(
                                onClick = { data.performAction() },
                                colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
            }
            if (drag.active) DragGhost(drag)
        }
    }
    }
    }
}

@Composable
private fun CompactSidebarDrawer(vm: BrowserViewModel, s: AppState) {
    val cs = MaterialTheme.colorScheme
    val focusCoord = LocalFocusCoordinator.current
    val drawerHeaderFirstRequester = remember { FocusRequester() }
    val dismissInteraction = remember { MutableInteractionSource() }
    val drawerA11yLabel = stringResource(R.string.nav_drawer_label)
    val closeDrawerDesc = stringResource(R.string.nav_close_sidebar)
    DisposableEffect(drawerHeaderFirstRequester) {
        focusCoord.activeDrawerFirstRequester = drawerHeaderFirstRequester
        onDispose {
            if (focusCoord.activeDrawerFirstRequester === drawerHeaderFirstRequester) {
                focusCoord.activeDrawerFirstRequester = null
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!focusCoord.requestDrawerFirst()) focusCoord.requestSidebarFirst()
    }
    BackHandler(enabled = true) { vm.setCompactSidebarOpen(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val drawerWidth = minOf(304.dp, maxWidth * 0.86f)
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.38f))
                .focusProperties { canFocus = false }
                .clickable(interactionSource = dismissInteraction, indication = null) {
                    vm.setCompactSidebarOpen(false)
                },
        )
        Surface(
            modifier = Modifier.width(drawerWidth).fillMaxHeight().semantics { contentDescription = drawerA11yLabel },
            shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
            color = cs.surfaceContainerLow,
            tonalElevation = 2.dp,
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.drawer_app_title),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                    )
                    val settingsDesc = stringResource(R.string.settings_title)
                    ActionTooltip(settingsDesc) {
                        IconButton(
                            {
                                vm.setCompactSidebarOpen(false)
                                vm.showSettings()
                            },
                            Modifier.size(48.dp).focusRequester(drawerHeaderFirstRequester).focusRing(CircleShape),
                        ) {
                            Icon(Icons.Outlined.Settings, settingsDesc)
                        }
                    }
                    ActionTooltip(closeDrawerDesc) {
                        IconButton(
                            { vm.setCompactSidebarOpen(false) },
                            Modifier.size(48.dp).focusRing(CircleShape),
                        ) {
                            Icon(Icons.Outlined.Close, closeDrawerDesc)
                        }
                    }
                }
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                Sidebar(vm, s, Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp))
            }
        }
    }
}

private fun digitIndex(k: Key): Int = when (k) {
    Key.One -> 0; Key.Two -> 1; Key.Three -> 2; Key.Four -> 3; Key.Five -> 4
    Key.Six -> 5; Key.Seven -> 6; Key.Eight -> 7; Key.Nine -> 8
    else -> -1
}

@Composable
private fun DragGhost(drag: DragController) {
    val cs = MaterialTheme.colorScheme
    val target = drag.hover
    Surface(
        Modifier.offset { IntOffset(drag.pointer.x.toInt() + 16, drag.pointer.y.toInt() + 16) },
        shape = RoundedCornerShape(20.dp), color = cs.inverseSurface, contentColor = cs.inverseOnSurface, shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (drag.copyMode) Icons.Outlined.ContentCopy else Icons.AutoMirrored.Outlined.DriveFileMove, null, Modifier.size(18.dp))
            val n = drag.paths.size
            val what = if (n == 1) FsPath.name(drag.paths[0]) else "$n items"
            val verb = if (target == FsPath.TRASH_ROOT) "Move to Trash" else if (drag.copyMode) "Copy" else "Move"
            Text(if (target != null) "$verb $what to ${FsPath.name(target)}" else what, style = MaterialTheme.typography.labelLarge)
        }
    }
}
