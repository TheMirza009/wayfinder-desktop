// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.browser

import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.data.browse.NewItemKind
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.data.fs.FsPath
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
import org.junit.Assume.assumeTrue
import com.droid.wayfinder.platform.AppChoice
import com.droid.wayfinder.platform.MimeDefaults
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import com.droid.wayfinder.ui.SharedUi
import com.droid.wayfinder.ui.list.MenuEntry
import com.droid.wayfinder.ui.list.createNewRows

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
    fun newAndReopenedTabsTakeTheFocusFromTheRightPane() {
        val folder = tmp.newFolder("a").path
        vm.toggleDualPane()
        vm.activatePane(true)
        assertTrue(vm.state.value.rightActive)
        vm.newTab(folder)
        assertEquals(folder, vm.state.value.active.path)

        vm.closeTab(vm.state.value.activeId)
        vm.activatePane(true)
        vm.reopenClosedTab()
        assertEquals(folder, vm.state.value.active.path)
    }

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
        assertTrue("/" !in vm.tree.value.expanded)
    }

    @Test
    fun folderIndexFollowsOpeningAndDeletingFolders() {
        val outer = tmp.newFolder("outer")
        val inner = File(outer, "inner").apply { mkdir() }
        fun indexed() = FsPath.normalize(inner.path) in vm.directoryIndex.value.entriesByPath
        open(outer.path)
        await { indexed() }
        vm.confirmDelete(listOf(inner.path))
        await { !indexed() }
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

    @Test
    fun createNewKindsMakeTheirItems() {
        vm.createItem("empty.dat", NewItemKind.EmptyFile)
        vm.createItem("page.html", NewItemKind.Html)
        await { "empty.dat" in names() && "page.html" in names() }
        assertTrue(File(tmp.root, "page.html").readText().startsWith("<!DOCTYPE html>"))

        // A read-only template: the copy is the user's (writable) and gets the extension.
        val source = tmp.newFile("source.odt").also { it.writeText("odt"); it.setWritable(false) }
        vm.createItem("Letter", NewItemKind.Template(source.path, "odt", "Writer"))
        await { "Letter.odt" in names() }
        val copy = File(tmp.root, "Letter.odt")
        assertEquals("odt", copy.readText())
        assertTrue(copy.canWrite())

        vm.createItem("Site", NewItemKind.LinkUrl, "https://example.org")
        await { "Site.desktop" in names() }
        assertTrue(File(tmp.root, "Site.desktop").readText().contains("URL=https://example.org"))
    }

    @Test
    fun symbolicLinkIsRemovedWithoutTouchingItsTarget() {
        val target = tmp.newFolder("target").also { File(it, "keep.txt").writeText("keep") }
        vm.createItem("link", NewItemKind.LinkPath, target.path)
        await { "link" in names() }
        val link = File(tmp.root, "link")
        assertTrue(Files.isSymbolicLink(link.toPath()))
        com.droid.wayfinder.data.fs.FileInfo.deleteTree(link)
        assertTrue(!Files.exists(link.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
        assertTrue(File(target, "keep.txt").exists())
    }

    @Test
    fun templatesAndLinksAreOfferedOnlyInLocalFolders() {
        vm.requestNewItem(NewItemKind.Html)
        assertEquals(Dialog.NewItem(NewItemKind.Html), vm.state.value.dialog)
        vm.dismissDialog()
    }

    @Test
    fun createNewRowsFollowTheSetting() {
        val before = SharedUi.uiPrefs.value
        try {
            SharedUi.updateUiPrefs { it.copy(createNewAsSubmenu = false) }
            val flat = createNewRows(vm, tmp.root.path, virtual = false).filterIsInstance<MenuEntry.Item>()
            assertEquals(listOf("New folder", "New text file"), flat.map { it.label })
            SharedUi.updateUiPrefs { it.copy(createNewAsSubmenu = true) }
            val grouped = createNewRows(vm, tmp.root.path, virtual = false).filterIsInstance<MenuEntry.Item>().single()
            assertEquals("Create New", grouped.label)
            val inner = grouped.submenu!!().filterIsInstance<MenuEntry.Item>().map { it.label }
            assertEquals(listOf("Folder…", "Text File…", "Empty File…", "HTML File…"), inner.take(4))
            assertEquals("Link to Location (URL)…", inner[inner.size - 2])
        } finally {
            SharedUi.updateUiPrefs { before }
        }
    }

    @Test
    fun failedOpenShowsQuickLookOnlyForPreviewableFiles() {
        val folder = tmp.newFolder("open")
        File(folder, "note.txt").writeText("x")
        File(folder, "blob.bin").writeText("x")
        open(folder.path)
        vm.onOpenFailed(File(folder, "blob.bin").path, "no app")
        assertNull(vm.state.value.quickLook)
        vm.onOpenFailed("/elsewhere/note.txt", "no app")
        assertNull(vm.state.value.quickLook)
        vm.onOpenFailed(File(folder, "note.txt").path, "no app")
        assertEquals(File(folder, "note.txt").path, vm.state.value.quickLook)
    }

    @Test
    fun alwaysUseSetsTheDefaultAndCanBeUndone() {
        assumeTrue(File("/usr/bin/gio").exists() && File("/usr/bin/xdg-mime").exists())
        val data = tmp.newFolder("data", "applications")
        val config = tmp.newFolder("config")
        for (name in listOf("old", "new")) {
            File(data, "$name.desktop").writeText("[Desktop Entry]\nType=Application\nName=$name\nExec=/usr/bin/true %f\nMimeType=image/png;\n")
        }
        val defaults = MimeDefaults(
            System.getenv() + mapOf("XDG_DATA_HOME" to data.parent, "XDG_CONFIG_HOME" to config.path),
        )
        vm.mimeDefaults = defaults
        assertTrue(defaults.set("image/png", "old.desktop"))
        val app = AppChoice("new.desktop", "new", File(data, "new.desktop").path)
        vm.openWithApp(app, File(tmp.root, "a.png").path, setDefault = true, type = "image/png")
        await { vm.state.value.canUndo }
        assertEquals("new.desktop", defaults.current("image/png"))
        vm.undo()
        await { vm.state.value.canRedo }
        assertEquals("old.desktop", defaults.current("image/png"))
    }
}
