// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.platform.AppDirs
import com.droid.wayfinder.platform.Prefs
import java.io.File
import org.json.JSONObject
import com.droid.wayfinder.ui.browser.AppRoot
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LaunchOptions
import com.droid.wayfinder.ui.theme.WayfinderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Resizing the sidebar or the window relayouts the whole app without recomposing it on every step (BT-052). */
@OptIn(ExperimentalCoroutinesApi::class, InternalComposeTracingApi::class)
class ResizeRecompositionTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    /** Wayfinder composables whose body ran while the tracer was on: skipped ones aren't traced. */
    private val composed = ArrayList<String>()
    private var tracing = false
    private var windowWidth by mutableStateOf(1024)

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = tracing
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                if (info.startsWith("com.droid.wayfinder.")) composed += info
            }
            override fun traceEventEnd() = Unit
        })
    }

    @After fun tearDown() {
        tracing = false
        store.clear()
        Dispatchers.resetMain()
    }

    private fun startApp(mode: ViewMode = ViewMode.Details, files: List<String> = listOf("file.txt")): BrowserViewModel {
        files.forEach { tmp.newFile(it) }
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        vm.setViewMode(mode)
        vm.setSidebarWidth(200f)
        compose.setContent {
            WayfinderTheme(false) { Box(Modifier.width(windowWidth.dp).fillMaxHeight()) { AppRoot(vm) } }
        }
        // The background directory index would otherwise change the state in the middle of a sweep.
        compose.waitUntil(60_000) {
            val s = vm.state.value
            s.active.entries.isNotEmpty() && !s.active.loading && !vm.directoryIndexing.value
        }
        compose.waitForIdle()
        return vm
    }

    private fun rowX() = compose.onNodeWithText("file.txt", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x

    @Test fun sweepingTheSidebarChangesNoStateAndRecomposesNothing() {
        val vm = startApp()
        val start = rowX()
        tracing = true
        // 16 steps keep the pane above 720 dp, where the status bar drops its hint, and keep every column.
        for (step in 1..16) {
            val before = vm.state.value
            vm.setSidebarWidth(200f + step * 5f)
            compose.waitForIdle()
            assertSame("step $step made a new AppState", before, vm.state.value)
        }
        tracing = false
        assertEquals("the list moved with the sidebar", start + 80f, rowX(), 1f)
        assertEquals(emptyList<String>(), composed)
        // The tracer does see this app's composables when something really changes.
        tracing = true
        vm.toggleHidden()
        compose.waitForIdle()
        assertNotEquals(emptyList<String>(), composed)
    }

    /** The bounds of the composed tiles. */
    private fun tiles(): List<Rect> = compose.onAllNodes(
        SemanticsMatcher("opens a text file") { node ->
            node.config.getOrNull(SemanticsActions.OnClick)?.label.orEmpty().let { it.startsWith("Open ") && it.endsWith(".txt") }
        },
    ).fetchSemanticsNodes().map { it.boundsInRoot }

    @Test fun resizingTheGridOnlyMovesItsTiles() {
        val vm = startApp(ViewMode.Grid, List(40) { "file%02d.txt".format(it) })
        val tileWidth = tiles().first().width
        var columns = vm.gridColumns
        var columnChanges = 0
        assertTrue("several columns, not $columns", columns > 2)
        tracing = true
        for (step in 1..200) {
            composed.clear()
            vm.setSidebarWidth(200f + step)
            compose.waitForIdle()
            val now = tiles()
            val firstRow = now.count { it.top == now.minOf { tile -> tile.top } }
            assertEquals("step $step: columns for the keys and on screen", firstRow, vm.gridColumns)
            now.forEach { assertEquals("step $step: tile width", tileWidth, it.width, 0f) }
            if (vm.gridColumns == columns) {
                assertEquals("step $step", emptyList<String>(), composed.filter { ".ui.list.GridCell" in it })
            } else {
                columns = vm.gridColumns
                columnChanges++
            }
        }
        tracing = false
        assertTrue("no column change in the sweep", columnChanges > 0)
    }

    @Test fun resizingTheWindowRecomposesNeitherTheListNorTheSidebar() {
        val vm = startApp()
        val start = vm.state.value
        tracing = true
        for (step in 1..16) {
            windowWidth = 1024 - step * 4
            compose.waitForIdle()
        }
        tracing = false
        assertSame(start, vm.state.value)
        val resized = composed.filter { ".ui.list." in it || ".ui.chrome.Sidebar" in it || ".ui.chrome.TitleBar" in it }
        assertEquals(emptyList<String>(), resized)
    }

    @Test fun resizingBetweenBreakpointsRecomposesNoToolbar() {
        windowWidth = 990
        val vm = startApp()
        tracing = true
        for (width in 989 downTo 970) {
            windowWidth = width
            compose.waitForIdle()
        }
        tracing = false
        assertEquals("what did run: ${composed.map { it.substringBefore(" (") }.distinct()}", emptyList<String>(), composed.filter { ".ui.chrome.Toolbar" in it })
    }

    @Test fun gridColumnsChangeNeitherTheStateNorTheScreen() {
        val vm = startApp()
        val before = vm.state.value
        tracing = true
        vm.setGridColumns(7, 9)
        compose.waitForIdle()
        tracing = false
        assertSame(before, vm.state.value)
        assertEquals(emptyList<String>(), composed)
    }

    @Test fun visibleColumnsStillFollowTheWidthAndTheWidthIsSaved() {
        val vm = startApp()
        fun header(label: String) = compose.onAllNodesWithText(label).fetchSemanticsNodes().size
        val all = vm.displayedMetadataColumns()
        assertEquals(vm.state.value.visibleMetadataColumns, all)
        assertEquals(1, header("Size"))

        vm.setSidebarWidth(420f)
        compose.waitForIdle()
        val fewer = vm.displayedMetadataColumns()
        assertTrue("$fewer of $all", fewer.size < all.size && all.take(fewer.size) == fewer)
        assertEquals(0, header("Size"))

        // A real drag of the divider, back to the left.
        compose.onRoot().performMouseInput {
            moveTo(Offset(423f, 400f))
            press()
            repeat(10) { moveBy(Offset(-16f, 0f)) }
            release()
        }
        compose.waitForIdle()
        assertTrue("dragged to ${vm.sidebarWidth}", vm.sidebarWidth in 250f..270f)
        assertEquals(all, vm.displayedMetadataColumns())
        assertEquals(1, header("Size"))
        Prefs.flush()
        val saved = JSONObject(File(AppDirs.config, "settings.json").readText()).getDouble("sidebarWidth")
        assertEquals(vm.sidebarWidth.toDouble(), saved, 0.01)
    }
}
