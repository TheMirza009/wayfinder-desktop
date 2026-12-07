// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.data.ViewMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserViewModelDesktopTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scheduler = TestCoroutineScheduler()
    private val store = ViewModelStore()
    private lateinit var vm: BrowserViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        await { !vm.state.value.active.loading }
    }

    @After
    fun tearDown() {
        store.clear() // cancels the view model's coroutines and runs onCleared
        scheduler.runCurrent()
        Dispatchers.resetMain()
    }

    // Work hops between the test main dispatcher and real IO threads, so pump the scheduler until [done].
    private fun await(done: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (true) {
            scheduler.runCurrent()
            if (done()) return
            check(System.nanoTime() < deadline) { "Timed out waiting for the view model" }
            Thread.sleep(5)
        }
    }

    private fun open(path: String) {
        vm.navigate(path)
        await { !vm.state.value.active.loading }
    }

    private fun names() = vm.state.value.active.entries.map { it.name }

    @Test
    fun systemFoldersLoadWithoutAnError() {
        open("/etc")
        assertEquals("/etc", vm.state.value.active.path)
        assertNull(vm.state.value.active.error)
        assertTrue(vm.state.value.active.entries.isNotEmpty())
    }

    // Home and "/" are both sidebar roots; expanding "/" for Home listed Home twice and crashed the sidebar.
    @Test
    fun openingHomeDoesNotExpandTheFileSystemRoot() {
        vm.collapseTree() // the /tmp start folder expanded "/"
        open(System.getProperty("user.home"))
        assertTrue("/" !in vm.state.value.tree.expanded)
    }

    @Test
    fun folderReachedThroughASymlinkLoads() {
        val real = tmp.newFolder("real")
        File(real, "inside").mkdir()
        File(real, "inside/file.txt").writeText("x")
        val link = File(tmp.root, "link")
        Files.createSymbolicLink(link.toPath(), real.toPath())

        open(File(link, "inside").path)

        assertNull(vm.state.value.active.error)
        assertEquals(listOf("file.txt"), names())
    }

    @Test
    fun newCloseAndReopenKeepTabOrder() {
        val a = tmp.newFolder("a").path
        val b = tmp.newFolder("b").path
        vm.newTab(a)
        vm.newTab(b)
        fun paths() = vm.state.value.tabs.map { it.path }
        assertEquals(listOf(tmp.root.path, a, b), paths())

        vm.closeTab(vm.state.value.activeId)
        assertEquals(listOf(tmp.root.path, a), paths())

        vm.reopenClosedTab()
        assertEquals(listOf(tmp.root.path, a, b), paths())
        assertEquals(b, vm.state.value.active.path)
    }

    @Test
    fun setViewModeUpdatesTheActiveTab() {
        for (mode in listOf(ViewMode.Details, ViewMode.List, ViewMode.Grid, ViewMode.Columns)) {
            vm.setViewMode(mode)
            assertEquals(mode, vm.state.value.active.viewMode)
        }
    }

    @Test
    fun createRenameAndDeleteUpdateTheListing() {
        vm.createItem("made", folder = true)
        await { "made" in names() }

        vm.rename(File(tmp.root, "made").path, "renamed")
        await { "renamed" in names() && "made" !in names() }

        vm.confirmDelete(listOf(File(tmp.root, "renamed").path))
        await { "renamed" !in names() }
        assertTrue(!File(tmp.root, "renamed").exists())
    }
}
