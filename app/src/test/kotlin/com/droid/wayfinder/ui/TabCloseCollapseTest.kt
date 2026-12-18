// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelStore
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
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LaunchOptions
import com.droid.wayfinder.ui.chrome.TitleBar

/** A closed tab's slot must shrink in layout, frame by frame (it used to keep its width, then vanish). */
@OptIn(ExperimentalCoroutinesApi::class)
class TabCloseCollapseTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun closedTabShrinksThroughIntermediateWidthsThenIsGone() {
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        vm.newTab(tmp.root.path)
        vm.newTab(tmp.root.path)
        compose.setContent {
            val s by vm.state.collectAsState()
            WayfinderTheme(false) { TitleBar(vm = vm, s = s, onShowMenu = { _, _ -> }) }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val closing = vm.state.value.tabs[1].id
        val tag = "wayfinder_tab_ghost_$closing"

        vm.closeTab(closing)
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        val start = compose.onNodeWithTag(tag).fetchSemanticsNode().size.width
        assertTrue("ghost starts with the tab's width", start > 0)
        compose.mainClock.advanceTimeBy(80)
        val middle = compose.onNodeWithTag(tag).fetchSemanticsNode().size.width
        assertTrue("ghost is narrower while collapsing ($middle < $start)", middle < start)
        assertTrue("ghost still has width mid-collapse", middle > 0)
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(0, compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size)
    }
}
