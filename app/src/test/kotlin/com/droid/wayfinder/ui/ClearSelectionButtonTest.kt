// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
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

/** The selection can be cleared from beside the action buttons (BT-059). */
@OptIn(ExperimentalCoroutinesApi::class)
class ClearSelectionButtonTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()
    private var windowWidth by mutableStateOf(1000)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun startApp(width: Int): BrowserViewModel {
        windowWidth = width
        tmp.newFile("file.txt")
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        vm.setViewMode(ViewMode.Details)
        compose.setContent {
            WayfinderTheme(false) { Box(Modifier.width(windowWidth.dp).fillMaxHeight()) { AppRoot(vm) } }
        }
        compose.waitUntil(60_000) { vm.state.value.active.entries.isNotEmpty() && !vm.state.value.active.loading }
        compose.waitForIdle()
        return vm
    }

    private fun select(vm: BrowserViewModel) {
        vm.selectAll()
        compose.waitForIdle()
    }

    private fun bounds(description: String) = compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot

    private fun checkBesideCutAndClears(vm: BrowserViewModel) {
        assertEquals("the X touches Cut", bounds("Cut").left, bounds("Clear selection").right, 1f)
        compose.onNodeWithContentDescription("Clear selection").performClick()
        compose.waitForIdle()
        assertEquals(emptySet<String>(), vm.state.value.active.selection)
    }

    @Test fun wideWindowHasTheXBesideCutAndMovesNothing() {
        val vm = startApp(1000)
        val addressBar = bounds("Address bar")
        select(vm)
        assertEquals(addressBar.left, bounds("Address bar").left, 0f)
        assertEquals(addressBar.right, bounds("Address bar").right, 0f)
        checkBesideCutAndClears(vm)
    }

    @Test fun tabletWidthHasTheXBesideCut() {
        val vm = startApp(800)
        select(vm)
        checkBesideCutAndClears(vm)
    }

    @Test fun phoneWidthKeepsTheXBeforeTheCount() {
        val vm = startApp(500)
        select(vm)
        val count = compose.onNodeWithText("1 selected").fetchSemanticsNode().boundsInRoot
        assertTrue(bounds("Clear selection").right <= count.left)
    }
}
