// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.ui.benchmark.BenchmarkTargets
import com.droid.wayfinder.ui.browser.AppRoot
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LaunchOptions
import com.droid.wayfinder.ui.theme.WayfinderTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Expanding or collapsing a sidebar folder spreads its work over the animation and rebuilds only the sidebar (BT-033). */
@OptIn(ExperimentalCoroutinesApi::class, InternalComposeTracingApi::class)
class TreeRevealTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    /** Wayfinder composables whose body ran while the tracer was on: skipped ones aren't traced. */
    private val composed = ArrayList<String>()
    private var tracing = false

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = tracing
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                if (info.startsWith("com.droid.wayfinder.")) composed += info.substringBefore(" (")
            }
            override fun traceEventEnd() = Unit
        })
    }

    @After fun tearDown() {
        tracing = false
        store.clear()
        Dispatchers.resetMain()
    }

    /** The app with a folder of 40 subfolders in the tree, listed once and collapsed again, and the clock stopped. */
    private fun startApp(): Pair<BrowserViewModel, String> {
        val parent = tmp.newFolder("parent")
        repeat(40) { File(parent, "child%02d".format(it)).mkdir() }
        val vm = BrowserViewModel(LaunchOptions(startPath = parent.path, secondaryWindow = true))
        store.put("vm", vm)
        compose.setContent { WayfinderTheme(false) { Box(Modifier.width(1024.dp).fillMaxHeight()) { AppRoot(vm) } } }
        compose.waitUntil(60_000) {
            val s = vm.state.value
            s.active.entries.isNotEmpty() && !s.active.loading && !vm.directoryIndexing.value && parent.path in shownFolders(vm)
        }
        vm.locateInTree()
        compose.waitForIdle()
        val toggle = checkNotNull(BenchmarkTargets.treeToggle)
        toggle(parent.path)
        compose.waitUntil(20_000) { parent.path in vm.tree.value.children }
        compose.waitForIdle()
        if (parent.path in vm.tree.value.expanded) toggle(parent.path)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        return vm to parent.path
    }

    private fun shownFolders(vm: BrowserViewModel) = vm.tree.value.children.values.flatten().map { it.path }

    /** Toggles [path] and returns what each of the next [FRAMES] frames composed. */
    private fun toggleAndTrace(path: String): List<List<String>> {
        tracing = true
        composed.clear()
        checkNotNull(BenchmarkTargets.treeToggle)(path)
        val frames = List(FRAMES) {
            compose.mainClock.advanceTimeByFrame()
            composed.toList().also { composed.clear() }
        }
        tracing = false
        return frames
    }

    /** The height of the opened folder's rows that is on screen now. */
    private fun rowsHeightPx(): Float = compose.onAllNodesWithText("child", substring = true, useUnmergedTree = true)
        .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.left < SIDEBAR_RIGHT_PX }.sumOf { it.height.toDouble() }.toFloat()

    @Test fun togglingAFolderRebuildsOnlyTheSidebar() {
        val (_, path) = startApp()
        repeat(2) {
            val all = toggleAndTrace(path).flatten()
            assertTrue("the sidebar reacted", all.any { it.endsWith(".chrome.Sidebar") })
            val others = listOf(".TitleBar", ".Toolbar", ".ContentCard", ".Dialogs", ".QuickLook", ".AppRoot")
            assertEquals(emptyList<String>(), all.filter { name -> others.any { name.endsWith(it) } })
        }
    }

    @Test fun anOpeningFolderBuildsAFewRowsPerFrame() {
        val (_, path) = startApp()
        val perFrame = toggleAndTrace(path).map { frame -> frame.count { it.endsWith(".chrome.SidebarItem") } }
        assertTrue("rows per frame: $perFrame", perFrame.max() <= MAX_ROWS_PER_FRAME)
        assertTrue("rows were added: $perFrame", perFrame.sum() >= 4)
        assertTrue("the rows are on screen at the end", rowsHeightPx() > 0f)
    }

    @Test fun aClosingFolderMovesAtOnce() {
        val (_, path) = startApp()
        toggleAndTrace(path)
        val before = rowsHeightPx()
        checkNotNull(BenchmarkTargets.treeToggle)(path)
        val heights = List(FRAMES) { compose.mainClock.advanceTimeByFrame(); rowsHeightPx() }
        val firstMove = heights.indexOfFirst { it < before }
        assertTrue("first moved in frame $firstMove, from $before: $heights", firstMove in 0..COLLAPSE_START_FRAMES)
        assertEquals(0f, heights.last())
    }

    private companion object {
        const val FRAMES = 45
        const val MAX_ROWS_PER_FRAME = 5
        const val COLLAPSE_START_FRAMES = 3
        const val SIDEBAR_RIGHT_PX = 200f
    }
}
