// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.ui.browser.AppRoot
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LaunchOptions
import com.droid.wayfinder.ui.chrome.LocalWindowControls
import com.droid.wayfinder.ui.chrome.WindowActions
import com.droid.wayfinder.ui.chrome.WindowControls
import com.droid.wayfinder.ui.theme.WayfinderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The tab bar as the window's title bar: moving, maximising, the window menu and the window buttons (BT-057). */
@OptIn(ExperimentalCoroutinesApi::class)
class WindowControlsTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    private val calls = ArrayList<String>()
    private val actions = object : WindowActions {
        override fun startMove() { calls += "move" }
        override fun toggleMaximized() { calls += "maximize" }
        override fun minimize() { calls += "minimize" }
        override fun close() { calls += "close" }
        override fun showMenu() { calls += "menu" }
    }
    private var controls by mutableStateOf<WindowControls?>(WindowControls(maximized = false, canMinimize = true, canMaximize = true, actions))

    /** A point of the title bar with no tab and no button. */
    private val empty = Offset(600f, 20f)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun startApp() {
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        compose.setContent {
            CompositionLocalProvider(LocalWindowControls provides controls) { WayfinderTheme(false) { AppRoot(vm) } }
        }
        compose.waitUntil(60_000) { !vm.state.value.active.loading }
        compose.waitForIdle()
    }

    private fun drag(from: Offset, by: Float) {
        compose.onRoot().performMouseInput {
            // Long enough after an earlier click not to make a double-click with it.
            advanceEventTime(1_000)
            moveTo(from)
            press()
            moveBy(Offset(by, 0f))
            release()
        }
        compose.waitForIdle()
    }

    private fun doubleClick(at: Offset) {
        compose.onRoot().performMouseInput {
            click(at)
            advanceEventTime(50)
            click(at)
        }
        compose.waitForIdle()
    }

    private fun count(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().size

    @Test fun draggingTheEmptyPartMovesTheWindow() {
        startApp()
        drag(empty, 2f)
        assertEquals(emptyList<String>(), calls)
        drag(empty, 30f)
        assertEquals(listOf("move"), calls)
    }

    @Test fun aDoubleClickThereMaximises() {
        startApp()
        doubleClick(empty)
        assertEquals(listOf("maximize"), calls)
    }

    @Test fun aWindowThatCantMaximiseHasNoButtonAndIgnoresADoubleClick() {
        controls = WindowControls(maximized = false, canMinimize = true, canMaximize = false, actions)
        startApp()
        doubleClick(empty)
        assertEquals(emptyList<String>(), calls)
        assertEquals(0, count("Maximise"))
    }

    @Test fun aRightClickThereShowsTheWindowMenu() {
        startApp()
        compose.onRoot().performMouseInput { rightClick(empty) }
        compose.waitForIdle()
        assertEquals(listOf("menu"), calls)
    }

    @Test fun theButtonsCallTheirActions() {
        startApp()
        listOf("Minimise", "Maximise", "Close").forEach { compose.onNodeWithContentDescription(it).performClick() }
        assertEquals(listOf("minimize", "maximize", "close"), calls)
        controls = controls?.copy(maximized = true)
        compose.waitForIdle()
        assertEquals(0, count("Maximise"))
        calls.clear()
        compose.onNodeWithContentDescription("Restore").performClick()
        assertEquals(listOf("maximize"), calls)
    }

    @Test fun draggingATabDoesntMoveTheWindow() {
        startApp()
        val tab = compose.onAllNodesWithText(tmp.root.name, useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.boundsInRoot }.single { it.bottom <= 40f }
        drag(tab.center, 30f)
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun withoutControlsThereAreNoWindowButtons() {
        controls = null
        startApp()
        listOf("Minimise", "Maximise", "Close").forEach { assertEquals(it, 0, count(it)) }
    }
}
