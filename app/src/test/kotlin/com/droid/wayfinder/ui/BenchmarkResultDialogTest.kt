// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.data.benchmark.BenchmarkReport
import com.droid.wayfinder.data.benchmark.BenchmarkScenario
import com.droid.wayfinder.data.benchmark.FrameSummary
import com.droid.wayfinder.ui.theme.WayfinderTheme
import java.io.File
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
import com.droid.wayfinder.ui.benchmark.BenchmarkResultDialog
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LaunchOptions
import com.droid.wayfinder.ui.dialogs.SAVE_CONFIRM_TAG
import com.droid.wayfinder.ui.dialogs.SAVE_NAME_TAG

@OptIn(ExperimentalCoroutinesApi::class)
class BenchmarkResultDialogTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private val report = BenchmarkReport(
        appVersion = "test", system = "Linux", java = "JBR 25", cpuThreads = 8, maxHeapMb = 4096,
        startedAtMs = 0, durationMs = 30_000,
        scenarios = listOf(
            BenchmarkScenario("list", "List 3,000 files", workMs = 11.0),
            BenchmarkScenario("keys", "Hold an arrow key", frames = FrameSummary(180, 60.0, 16.7, 17.0, 18.0, 20.0, 0.0)),
        ),
    )

    @Test fun bothSaveButtonsOpenWayfindersDialog() {
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        compose.setContent { WayfinderTheme(false) { BenchmarkResultDialog(vm, report, onDismiss = {}) } }

        // JSON: typed absolute path, so nothing is written outside the temporary folder.
        compose.onNodeWithText("Save as JSON").performClick()
        compose.onNodeWithTag(SAVE_NAME_TAG).performTextReplacement("${tmp.root.path}/result.json")
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { File(tmp.root, "result.json").isFile }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(SAVE_NAME_TAG).fetchSemanticsNodes().isEmpty() }
        assertTrue(File(tmp.root, "result.json").readText().contains("\"scenarios\""))

        // Image: the capture must not throw; the dialog opens with the PNG name.
        compose.onNodeWithText("Save as image").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(SAVE_NAME_TAG).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cancel").performClick()
    }

    @Test fun scoreAndDeviceStayInTheHeaderWhileTheReportScrolls() {
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        compose.setContent { WayfinderTheme(false) { BenchmarkResultDialog(vm, report, onDismiss = {}) } }

        fun scrolls(text: String) =
            compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().let { hasAnyAncestor(hasScrollAction()).matches(it) }
        assertFalse(scrolls("Smoothness score, out of 100"))
        assertFalse(scrolls("Device"))
        assertTrue(scrolls("Engine"))
    }
}
