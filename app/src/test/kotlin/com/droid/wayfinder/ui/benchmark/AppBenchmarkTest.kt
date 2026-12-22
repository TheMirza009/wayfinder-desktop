// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.benchmark

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.platform.AppDirs
import com.droid.wayfinder.ui.theme.WayfinderTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.Dialog
import com.droid.wayfinder.ui.browser.LaunchOptions
import com.droid.wayfinder.ui.chrome.Sidebar
import com.droid.wayfinder.ui.list.ContentCard

/**
 * The Settings benchmark runs to the end, shows its result, and leaves the tabs, view mode, sidebar width and disk as
 * they were.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class AppBenchmarkTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()
    private val main = UnconfinedTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun startWindow(withSidebar: Boolean): BrowserViewModel {
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        compose.setContent {
            val s by vm.state.collectAsState()
            WayfinderTheme(false) {
                Box(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxSize()) {
                        if (withSidebar) Sidebar(vm, s, Modifier.width(vm.sidebarWidth.dp).fillMaxSize())
                        ContentCard(vm, s, Modifier.weight(1f).fillMaxSize())
                    }
                    BenchmarkRunning(vm, s, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        compose.waitForIdle()
        return vm
    }

    @Test fun runsToTheResultAndCleansUp() {
        val vm = startWindow(withSidebar = false)
        vm.newTab(tmp.root.path)
        vm.closeTab(vm.state.value.activeId)
        val closedBefore = vm.state.value.closedTabs
        val tabsBefore = vm.state.value.tabs.map { it.id }
        val modeBefore = vm.state.value.active.viewMode

        vm.startBenchmark()
        assertNotNull(vm.state.value.benchmark)
        compose.waitUntil(timeoutMillis = 120_000) { vm.state.value.dialog is Dialog.BenchmarkResult }

        val report = (vm.state.value.dialog as Dialog.BenchmarkResult).report
        assertNull(vm.state.value.benchmark)
        assertEquals(12, report.scenarios.size)
        assertTrue(report.scenarios.take(3).all { it.workMs != null })
        val motionIds = setOf("scroll_details", "flick_details", "keys", "scroll_grid")
        val motion = report.scenarios.filter { it.id in motionIds }
        assertEquals(4, motion.size)
        assertTrue("motion scenarios measured frames: $motion", motion.all { (it.frames?.frames ?: 0) > 10 })
        val tree = report.scenarios.single { it.id == "tree" }
        assertTrue("no sidebar in this test: $tree", tree.frames == null && tree.note.isNotEmpty())
        val resize = report.scenarios.single { it.id == "resize_panel" }
        assertTrue("no sidebar in this test: $resize", resize.frames == null && resize.note.isNotEmpty())
        val gridResize = report.scenarios.single { it.id == "resize_grid" }
        assertTrue("no sidebar in this test: $gridResize", gridResize.frames == null && gridResize.note.isNotEmpty())
        assertFalse(File(AppDirs.cache, "benchmark-pictures").exists())
        assertTrue((report.scenarios.single { it.id == "open_folder" }.workMs ?: 0.0) > 0.0)
        assertTrue((report.scenarios.last().frames?.frames ?: 0) > 10)
        assertEquals("refresh", report.scenarios.last().id)
        assertEquals(tabsBefore, vm.state.value.tabs.map { it.id })
        assertEquals(modeBefore, vm.state.value.active.viewMode)
        assertEquals("the benchmark's tabs can't be reopened", closedBefore, vm.state.value.closedTabs)
        assertFalse(File(AppDirs.cache, "benchmark/files").exists())
        assertTrue(report.toJson().contains("\"scenarios\""))
    }

    @Test fun resizesTheSidebarReloadsNewFilesAndPutsTheWidthBack() {
        val vm = startWindow(withSidebar = true)
        vm.setSidebarWidth(ORIGINAL_WIDTH)
        val widths = HashSet<Float>()
        var mostEntries = 0
        var sweptPictures = false
        val tabsBefore = vm.state.value.tabs.map { it.id }

        vm.startBenchmark()
        compose.waitUntil(timeoutMillis = 120_000) {
            // The folder watcher's debounce runs on the test dispatcher, whose clock only moves when told to.
            main.scheduler.advanceTimeBy(FRAME_STEP_MS)
            val s = vm.state.value
            widths += vm.sidebarWidth
            mostEntries = maxOf(mostEntries, s.active.entries.size)
            if (s.benchmark?.title == "Resizing the Grid" && s.active.path.endsWith("/benchmark-pictures")) {
                sweptPictures = sweptPictures || (s.active.viewMode == ViewMode.Grid && s.active.entries.size == 120)
            }
            s.dialog is Dialog.BenchmarkResult
        }

        val report = (vm.state.value.dialog as Dialog.BenchmarkResult).report
        assertTrue((report.scenarios.single { it.id == "resize_panel" }.frames?.frames ?: 0) > 10)
        assertTrue("the sidebar was swept: $widths", widths.size > 10 && widths.all { it in 200f..400f || it == ORIGINAL_WIDTH })
        assertTrue("the list reloaded with the new files: $mostEntries", mostEntries > 3_000)
        assertEquals(ORIGINAL_WIDTH, vm.sidebarWidth)
        assertTrue((report.scenarios.single { it.id == "resize_grid" }.frames?.frames ?: 0) > 10)
        assertTrue("the Grid of pictures was open", sweptPictures)
        assertFalse(File(AppDirs.cache, "benchmark-pictures").exists())
        assertEquals(tabsBefore, vm.state.value.tabs.map { it.id })
    }

    @Test fun cancellingWhileResizingPutsTheWidthBack() {
        val vm = startWindow(withSidebar = true)
        vm.setSidebarWidth(ORIGINAL_WIDTH)
        val tabsBefore = vm.state.value.tabs.map { it.id }

        vm.startBenchmark()
        compose.waitUntil(timeoutMillis = 120_000) {
            val s = vm.state.value
            s.benchmark?.title == "Resizing the sidebar" && vm.sidebarWidth > 250f && vm.sidebarWidth != ORIGINAL_WIDTH
        }
        vm.cancelBenchmark()

        compose.waitUntil(timeoutMillis = 30_000) { !File(AppDirs.cache, "benchmark/files").exists() }
        assertEquals(ORIGINAL_WIDTH, vm.sidebarWidth)
        assertEquals(tabsBefore, vm.state.value.tabs.map { it.id })
    }

    @Test fun theSweepGoesUpAndBackDown() {
        assertEquals(200f, sweepWidth(0.0))
        assertEquals(300f, sweepWidth(500.0))
        assertEquals(400f, sweepWidth(1_000.0))
        assertEquals(300f, sweepWidth(1_500.0))
        assertEquals(200f, sweepWidth(2_000.0))
    }

    private companion object {
        /** Not a width the sweep starts or ends on, nor the default. */
        const val ORIGINAL_WIDTH = 263f
        const val FRAME_STEP_MS = 16L
    }
}
