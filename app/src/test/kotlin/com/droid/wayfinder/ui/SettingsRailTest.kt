// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.data.browse.SettingsSection
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LaunchOptions
import com.droid.wayfinder.ui.dialogs.SettingsDialog
import com.droid.wayfinder.ui.theme.WayfinderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** BT-045: the "Sidebar & Integrations" tab in Settings was cut off with "…". */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRailTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test fun everyTabNameIsShownInFull() {
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        vm.showSettings(SettingsSection.Appearance)
        compose.setContent {
            val s by vm.state.collectAsState()
            WayfinderTheme(false) { SettingsDialog(vm, s) }
        }
        val names = listOf("Sidebar & Integrations", "Appearance", "Files & View", "Performance", "System & About")
        for (name in names) {
            val labels = compose.onAllNodesWithText(name).fetchSemanticsNodes()
            assertTrue("no tab named $name", labels.isNotEmpty())
            for (node in labels) {
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
                assertFalse("$name is cut off", layouts.first().hasVisualOverflow)
            }
        }
    }
}
