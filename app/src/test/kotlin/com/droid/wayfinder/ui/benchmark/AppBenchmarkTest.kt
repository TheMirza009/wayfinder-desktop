// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.benchmark

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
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
import com.droid.wayfinder.ui.list.ContentCard

/** The Settings benchmark runs to the end, shows its result, and leaves the tabs, view mode and disk as they were. */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class AppBenchmarkTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test fun runsToTheResultAndCleansUp() {
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        compose.setContent {
            val s by vm.state.collectAsState()
            WayfinderTheme(false) {
                Box(Modifier.fillMaxSize()) {
                    ContentCard(vm, s, Modifier.fillMaxSize())
                    BenchmarkRunning(vm, s, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        compose.waitForIdle()
        val tabsBefore = vm.state.value.tabs.map { it.id }
        val modeBefore = vm.state.value.active.viewMode

        vm.startBenchmark()
        assertNotNull(vm.state.value.benchmark)
        compose.waitUntil(timeoutMillis = 120_000) { vm.state.value.dialog is Dialog.BenchmarkResult }

        val report = (vm.state.value.dialog as Dialog.BenchmarkResult).report
        assertNull(vm.state.value.benchmark)
        assertEquals(8, report.scenarios.size)
        assertTrue(report.scenarios.take(3).all { it.workMs != null })
        val motionIds = setOf("scroll_details", "flick_details", "keys", "scroll_grid")
        val motion = report.scenarios.filter { it.id in motionIds }
        assertEquals(4, motion.size)
        assertTrue("motion scenarios measured frames: $motion", motion.all { (it.frames?.frames ?: 0) > 10 })
        val tree = report.scenarios.single { it.id == "tree" }
        assertTrue("no sidebar in this test: $tree", tree.frames == null && tree.note.isNotEmpty())
        assertEquals(tabsBefore, vm.state.value.tabs.map { it.id })
        assertEquals(modeBefore, vm.state.value.active.viewMode)
        assertFalse(File(AppDirs.cache, "benchmark/files").exists())
        assertTrue(report.toJson().contains("\"scenarios\""))
    }
}
