// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.benchmark

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import com.droid.wayfinder.data.browse.NewItemKind
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.platform.Trace
import kotlinx.coroutines.delay
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.Dialog
import com.droid.wayfinder.ui.list.backgroundMenu
import com.droid.wayfinder.ui.list.fileMenu
import com.droid.wayfinder.ui.list.sidebarMenu

// ── Control Panel ──────────────────────────────────────────────────────────
/**
 * Pause after each step: long enough for its first frames and the start of its animation, which is what the AOT
 * cache records; short, because users wait for the training at install. packaging/bench-firstuse.sh passes 350 ms
 * (`-Dwayfinder.trainingStepMs`) so that every slow event lands on its own step.
 */
internal const val TRAINING_STEP_MS = 150L

/** Where the training opens menus, in window pixels: inside the file list on any window size. */
private val MENU_AT = Offset(420f, 320f)

/** Frames scrolled per view, half down and half back up, and pixels per frame. */
private const val SCROLL_FRAMES = 40
private const val SCROLL_PX = 60f

/**
 * Visits what is used most, and first, so the JVM's AOT cache records it. Run by packaging/install.sh
 * (`-Dwayfinder.training=true`) with throwaway settings and a throwaway folder of 300 files, and by
 * packaging/bench-firstuse.sh, which times each named step. Only reads: no dialog here is ever confirmed.
 * Each kind of step runs once or a few times: the cache needs the code to run, not to run often.
 */
internal suspend fun runAotTraining(vm: BrowserViewModel, stepMs: Long) {
    suspend fun step(name: String, action: suspend () -> Unit) {
        Trace.count("step $name")
        action()
        delay(stepMs)
    }

    suspend fun scroll(by: suspend (Float) -> Float) {
        repeat(SCROLL_FRAMES) { i ->
            withFrameNanos { }
            by(if (i < SCROLL_FRAMES / 2) SCROLL_PX else -SCROLL_PX)
        }
    }

    delay(1_000)
    // VIEWS AND SCROLLING
    for (mode in listOf(ViewMode.Details, ViewMode.List, ViewMode.Columns, ViewMode.Grid)) step("view $mode") { vm.setViewMode(mode) }
    step("scroll grid") { BenchmarkTargets.grid?.let { grid -> scroll { grid.scrollBy(it) } } }
    step("view Details again") { vm.setViewMode(ViewMode.Details) }
    step("scroll details") { BenchmarkTargets.list?.let { list -> scroll { list.scrollBy(it) } } }
    step("move focus") { vm.moveFocus(1) }
    // PREVIEW, QUICK LOOK, PALETTE, SETTINGS, SEARCH, PANES
    step("preview on") { vm.togglePreview() }
    step("quick look") { vm.toggleQuickLook() }
    step("quick look next") { vm.quickLookMove(1) }
    step("quick look close") { vm.closeQuickLook() }
    step("preview off") { vm.togglePreview() }
    step("palette") { vm.openPalette() }
    step("palette close") { vm.closePalette() }
    step("settings") { vm.showSettings() }
    step("settings close") { vm.closeSettings() }
    step("search") { vm.setQuery("a") }
    step("search clear") { vm.setQuery("") }
    step("dual pane") { vm.toggleDualPane() }
    step("single pane") { vm.toggleDualPane() }
    step("select all") { vm.selectAll() }
    step("clear selection") { vm.clearSelection() }
    // MENUS (opened and closed; no item is ever chosen)
    val menu = BenchmarkTargets.menu
    val file = vm.state.value.active.entries.firstOrNull { !it.isDir }
    val home = vm.state.value.roots.firstOrNull()?.path // loadRoots adds Home first
    if (menu != null && file != null) {
        step("file menu") { menu.show(MENU_AT, fileMenu(vm, vm.state.value, file)) }
        step("file menu close") { menu.dismiss() }
        step("background menu") { menu.show(MENU_AT, backgroundMenu(vm, vm.state.value)) }
        step("background menu close") { menu.dismiss() }
    }
    if (menu != null && home != null) {
        step("sidebar menu") { menu.show(MENU_AT, sidebarMenu(vm, vm.state.value, home, home in vm.state.value.pins)) }
        step("sidebar menu close") { menu.dismiss() }
    }
    // TREE: Home expanded and collapsed twice, with the click's animation (an even count leaves it as it was)
    val toggleTree = BenchmarkTargets.treeToggle
    if (toggleTree != null && home != null) {
        repeat(2) {
            step("tree expand") { toggleTree(home) }
            step("tree collapse") { toggleTree(home) }
        }
    }
    // FOLDERS AND TABS
    vm.state.value.active.entries.firstOrNull { it.isDir }?.let { folder ->
        step("navigate folder") { vm.navigate(folder.path) }
        step("back") { vm.back() }
    }
    step("new tab") { vm.newTab() }
    step("close tab") { vm.closeTab(vm.state.value.activeId) }
    repeat(4) { step("move focus") { vm.moveFocus(1) } }
    // DIALOGS (shown and dismissed; never confirmed)
    if (file == null) return
    step("rename dialog") { vm.showDialog(Dialog.Rename(file.path, file.name)) }
    step("rename dialog close") { vm.dismissDialog() }
    step("new folder dialog") { vm.showDialog(Dialog.NewItem(NewItemKind.Folder)) }
    step("new folder dialog close") { vm.dismissDialog() }
    // Properties and Open With only read (`gio info`, `gio mime`): no app is launched, no default written.
    step("clear selection") { vm.clearSelection() }
    step("move focus") { vm.moveFocus(1) }
    step("properties") { vm.showProperties() }
    step("properties close") { vm.dismissDialog() }
    step("open with") { vm.showOpenWith(file.path) }
    step("open with close") { vm.dismissDialog() }
}
