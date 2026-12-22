// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.data.browse.ViewMode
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** There is room between two items to click and clear the selection (BT-060). */
@OptIn(ExperimentalCoroutinesApi::class)
class ItemGapTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun startApp(mode: ViewMode): BrowserViewModel {
        listOf("a.txt", "b.txt", "c.txt").forEach { tmp.newFile(it) }
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        vm.setViewMode(mode)
        compose.setContent { WayfinderTheme(false) { AppRoot(vm) } }
        compose.waitUntil(60_000) { vm.state.value.active.entries.size == 3 && !vm.state.value.active.loading }
        compose.waitForIdle()
        return vm
    }

    /** The bounds of the whole item, not of its name: the node that opens it. */
    private fun item(name: String): Rect = compose.onNode(
        SemanticsMatcher("opens $name") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open $name" },
    ).fetchSemanticsNode().boundsInRoot

    private fun clickClearsSelection(vm: BrowserViewModel, point: Offset) {
        vm.selectAll()
        compose.waitForIdle()
        compose.onRoot().performMouseInput { click(point) }
        compose.waitForIdle()
        assertEquals(emptySet<String>(), vm.state.value.active.selection)
    }

    @Test fun gridTilesHaveAGapThatClearsTheSelection() {
        val vm = startApp(ViewMode.Grid)
        val a = item("a.txt")
        val b = item("b.txt")
        assertTrue("gap ${b.left - a.right}", b.left - a.right >= 11f)
        clickClearsSelection(vm, Offset((a.right + b.left) / 2, a.center.y))
    }

    @Test fun detailsRowsHaveAGapThatClearsTheSelection() {
        val vm = startApp(ViewMode.Details)
        val a = item("a.txt")
        val b = item("b.txt")
        assertTrue("gap ${b.top - a.bottom}", b.top - a.bottom >= 3f)
        clickClearsSelection(vm, Offset(a.center.x, (a.bottom + b.top) / 2))
    }
}
