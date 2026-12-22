// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.benchmark

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.withFrameNanos
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.droid.wayfinder.data.benchmark.BenchmarkReport
import com.droid.wayfinder.data.benchmark.BenchmarkScenario
import com.droid.wayfinder.data.benchmark.WorkLimits
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.benchmark.FrameStats
import com.droid.wayfinder.data.browse.SortKey
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.data.browse.formatSize
import com.droid.wayfinder.data.browse.sortEntries
import com.droid.wayfinder.platform.AppDirs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import com.droid.wayfinder.ui.browser.AppRoot
import com.droid.wayfinder.ui.browser.AppState
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.chrome.Sidebar
import com.droid.wayfinder.ui.list.MenuController

/** Where the benchmark is: step [step] of [steps], showing [title]. */
@Immutable
data class BenchmarkProgress(val step: Int, val steps: Int, val title: String)

/** UI handles that the benchmark and the startup training use, set by the composables that own them. */
internal object BenchmarkTargets {
    @Volatile var list: LazyListState? = null
    @Volatile var grid: LazyGridState? = null

    /** Expands or collapses a sidebar tree row the way a click does (with its animation). Set by Sidebar. */
    @Volatile var treeToggle: ((String) -> Unit)? = null

    /** Scrolls the sidebar so the Locations section (Home first) is in view. Set by Sidebar. */
    @Volatile var treeScrollToLocations: (suspend () -> Unit)? = null

    /** The window's context menu, so the training can open the main menus. Set by AppRoot. */
    @Volatile var menu: MenuController? = null
}

// ── Control Panel ──────────────────────────────────────────────────────────
/** Files in the folder the benchmark generates (and deletes afterwards) under the cache directory. */
private const val BENCH_FILES = 3_000

/** How long each motion scenario runs. */
private const val MOTION_MS = 3_000L

/** Time for a new folder to appear and settle before frames are counted. */
private const val SETTLE_MS = 700L

/** Longest wait for the benchmark folder to list. */
private const val LISTING_TIMEOUT_MS = 15_000L

/** Scroll speeds in pixels per second: a steady wheel, and a hard flick. */
private const val SCROLL_PX_PER_S = 2_500f
private const val FAST_SCROLL_PX_PER_S = 7_000f

/** Gap between arrow-key presses in the key-repeat scenario (a typical key repeat rate). */
private const val KEY_REPEAT_MS = 33L

/** Repeats of each timed piece of work: the median is reported, after one warm-up. */
private const val WORK_REPEATS = 9

/** Time between tree expand and collapse clicks: longer than the reveal animation. */
private const val TREE_STEP_MS = 700L

/** Expand and collapse clicks in the tree scenario: three cycles. */
private const val TREE_CLICKS = 6

/** The sidebar widths (dp) the resize scenarios sweep between, inside the range a drag allows, and how fast. */
private const val SWEEP_MIN_DP = 200f
private const val SWEEP_MAX_DP = 400f
private const val SWEEP_DP_PER_S = 200f

/** A fast drag in Grid view, where the columns change as the pane narrows. */
private const val GRID_SWEEP_DP_PER_S = 800f

/** Pictures in the folder the Grid resize scenario generates, their size, and the longest wait for their thumbnails. */
private const val BENCH_PICTURES = 120
private const val PICTURE_WIDTH = 400
private const val PICTURE_HEIGHT = 300
private const val THUMBNAIL_TIMEOUT_MS = 2_000L

/** Gap between new files in the refresh scenario: shorter than the folder watcher's debounce, so reloads keep coming. */
private const val REFRESH_FILE_MS = 100L

/** Timed opens of the folder: the median is reported, after one warm-up. */
private const val OPEN_REPEATS = 5

/** Time for the user's tab to reload and settle between timed opens. */
private const val OPEN_SETTLE_MS = 300L

/** Opening a folder includes listing, sorting and drawing it, so it is allowed longer than one piece of work. */
private val OPEN_LIMITS = WorkLimits(goodMs = 100.0, fairMs = 250.0)

internal const val STEPS = 12

/**
 * Runs the benchmark in the current window and returns the report. Must run in a composition coroutine (it waits for
 * frames). Opens temporary tabs on a generated folder of [BENCH_FILES] files; the tabs, the folder, the view mode and
 * the sidebar width are put back however the run ends.
 */
internal suspend fun runAppBenchmark(vm: BrowserViewModel, onProgress: (BenchmarkProgress) -> Unit): BenchmarkReport {
    val startedAt = System.currentTimeMillis()
    val before = vm.state.value
    val originalTabId = before.activeId
    val originalMode = before.active.viewMode
    val folder = File(AppDirs.cache, "benchmark/files")
    val openedTabs = ArrayList<Long>()
    val scenarios = ArrayList<BenchmarkScenario>()
    var step = 0
    fun progress(title: String) = onProgress(BenchmarkProgress(++step, STEPS, title))
    try {
        // — setup: a folder of empty files, listed by the engine scenarios and opened in a temporary tab
        onProgress(BenchmarkProgress(0, STEPS, "Preparing"))
        withContext(Dispatchers.IO) { generateFolder(folder) }

        // — engine: work done off the UI thread
        progress("Listing 3,000 files")
        val entries = withContext(Dispatchers.IO) { folder.listFiles().orEmpty().map { FileEntry(it.path, it.name, false, it.length(), it.lastModified()) } }
        scenarios += BenchmarkScenario("list", "List 3,000 files", workMs = withContext(Dispatchers.IO) { medianMs { folder.listFiles()?.map { it.lastModified() } } })
        progress("Sorting 3,000 files")
        scenarios += BenchmarkScenario("sort", "Sort 3,000 files by name", workMs = withContext(Dispatchers.Default) { medianMs { sortEntries(entries, SortKey.Name, true) } })
        progress("Formatting dates and sizes")
        scenarios += BenchmarkScenario("format", "Format 3,000 dates and sizes", workMs = withContext(Dispatchers.Default) {
            medianMs { for (e in entries) { com.droid.wayfinder.ui.list.formatDate(e.modified); formatSize(e.size + 1_500_000) } }
        })

        // — open: a new tab until the folder is on screen; the last one stays open for the motion scenarios
        progress("Opening the folder")
        scenarios += openScenario(vm, folder.path, originalTabId, openedTabs)

        // — motion: frames counted while the real list scrolls, resizes and reloads and the keyboard moves the focus
        progress("Scrolling the Details list")
        scenarios += scrollScenario("scroll_details", "Scroll Details list (steady)", SCROLL_PX_PER_S) { BenchmarkTargets.list?.let { s -> { px: Float -> s.scrollBy(px) } } }
        progress("Flicking the Details list")
        scenarios += scrollScenario("flick_details", "Scroll Details list (fast flick)", FAST_SCROLL_PX_PER_S) { BenchmarkTargets.list?.let { s -> { px: Float -> s.scrollBy(px) } } }
        progress("Holding an arrow key")
        scenarios += keysScenario(vm)
        vm.setViewMode(ViewMode.Grid)
        progress("Scrolling the Grid")
        scenarios += scrollScenario("scroll_grid", "Scroll Grid (steady)", SCROLL_PX_PER_S) { BenchmarkTargets.grid?.let { s -> { px: Float -> s.scrollBy(px) } } }
        progress("Resizing the Grid")
        scenarios += gridResizeScenario(vm, openedTabs)
        progress("Expanding Home in the sidebar")
        scenarios += treeScenario(vm)
        vm.setViewMode(ViewMode.Details)
        progress("Resizing the sidebar")
        scenarios += resizeScenario(vm)
        // Last: it adds files to the folder, and the scenarios above expect exactly BENCH_FILES.
        progress("Refreshing while files are added")
        scenarios += refreshScenario(folder)
    } finally {
        // — cleanup: runs even when cancelled
        withContext(NonCancellable) {
            openedTabs.forEach { vm.closeTab(it, reopenable = false) }
            vm.selectTab(originalTabId)
            vm.setViewMode(originalMode)
            withContext(Dispatchers.IO) { folder.deleteRecursively() }
        }
    }
    return BenchmarkReport(
        appVersion = System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() } ?: "dev",
        system = "${System.getProperty("os.name")} ${System.getProperty("os.version")}, ${System.getProperty("os.arch")}",
        java = "${System.getProperty("java.vm.name")} ${System.getProperty("java.runtime.version")}",
        cpuThreads = Runtime.getRuntime().availableProcessors(),
        maxHeapMb = Runtime.getRuntime().maxMemory() / (1024 * 1024),
        startedAtMs = startedAt,
        durationMs = System.currentTimeMillis() - startedAt,
        scenarios = scenarios,
    )
}

// ── Scenarios ──────────────────────────────────────────────────────────────

/**
 * Times opening [path] in a new tab: from the click until the listing has been drawn. The median of [OPEN_REPEATS]
 * opens after a warm-up, each one from the tab [originalTabId]. Every tab opened is added to [openedTabs] at once, so
 * the caller can close it however this ends; the closed ones are removed again, and the last one stays open.
 */
private suspend fun openScenario(vm: BrowserViewModel, path: String, originalTabId: Long, openedTabs: MutableList<Long>): BenchmarkScenario {
    val times = DoubleArray(1 + OPEN_REPEATS)
    for (i in times.indices) {
        // — reset: closing the last open reloads the user's tab, which must not run into the next timing
        openedTabs.removeLastOrNull()?.let { vm.closeTab(it, reopenable = false); vm.selectTab(originalTabId) }
        withTimeoutOrNull(LISTING_TIMEOUT_MS) { vm.state.first { !it.active.loading } }
        delay(OPEN_SETTLE_MS)
        // — timed: every open is in Details view, whatever the user's view mode is
        val start = System.nanoTime()
        vm.newTab(path)
        openedTabs += vm.state.value.activeId
        vm.setViewMode(ViewMode.Details)
        withTimeoutOrNull(LISTING_TIMEOUT_MS) { vm.state.first { it.isListed(path) } }
            ?: throw IllegalStateException("The benchmark folder didn't open")
        // The first frame composes the list, the second starts once it has been drawn.
        withFrameNanos { }
        withFrameNanos { }
        times[i] = (System.nanoTime() - start) / 1_000_000.0
    }
    val median = median(times.copyOfRange(1, times.size))
    return BenchmarkScenario("open_folder", "Open a folder of 3,000 files", workMs = median, limits = OPEN_LIMITS)
}

/** Scrolls forward for half the run and back for the other half, one step per frame, and counts the frames. */
private suspend fun scrollScenario(id: String, title: String, pxPerSecond: Float, scroller: () -> (suspend (Float) -> Float)?): BenchmarkScenario {
    delay(SETTLE_MS)
    val scrollBy = scroller() ?: return BenchmarkScenario(id, title, note = "Not available in this view")
    val frames = measureFrames { dtMs, elapsedMs ->
        val direction = if (elapsedMs < MOTION_MS / 2) 1f else -1f
        scrollBy(direction * pxPerSecond * (dtMs / 1000f).toFloat())
    }
    return BenchmarkScenario(id, title, frames = frames)
}

/** Moves the focus one row every [KEY_REPEAT_MS], down and then up, which is what holding an arrow key does. */
private suspend fun keysScenario(vm: BrowserViewModel): BenchmarkScenario {
    delay(SETTLE_MS)
    var lastKeyMs = -KEY_REPEAT_MS.toDouble()
    val frames = measureFrames { _, elapsedMs ->
        if (elapsedMs - lastKeyMs >= KEY_REPEAT_MS) {
            lastKeyMs = elapsedMs
            vm.moveFocus(if (elapsedMs < MOTION_MS / 2) 1 else -1)
        }
    }
    return BenchmarkScenario("keys", "Hold an arrow key (Details)", frames = frames)
}

/** Drags the sidebar edge back and forth, which also resizes the file list, and counts the frames. */
private suspend fun resizeScenario(vm: BrowserViewModel): BenchmarkScenario {
    val title = "Resize the sidebar"
    if (!isSidebarShown(vm)) return BenchmarkScenario("resize_panel", title, note = "Sidebar hidden")
    return sweepSidebar(vm, "resize_panel", title, SWEEP_DP_PER_S)
}

/**
 * The same drag, fast, over a Grid of pictures, in a tab of its own that is closed again (its folder deleted) however
 * the run ends. The tab is in [openedTabs] while it is open.
 */
private suspend fun gridResizeScenario(vm: BrowserViewModel, openedTabs: MutableList<Long>): BenchmarkScenario {
    val title = "Resize the Grid"
    // Before any picture is made.
    if (!isSidebarShown(vm)) return BenchmarkScenario("resize_grid", title, note = "Sidebar hidden")
    val folder = File(AppDirs.cache, "benchmark-pictures")
    val returnTo = vm.state.value.activeId
    var tabId: Long? = null
    val result = try {
        withContext(Dispatchers.IO) { generatePictures(folder) }
        vm.newTab(folder.path)
        tabId = vm.state.value.activeId.also { openedTabs += it }
        vm.setViewMode(ViewMode.Grid)
        withTimeoutOrNull(LISTING_TIMEOUT_MS) { vm.state.first { it.isListed(folder.path) } }
            ?: throw IllegalStateException("The benchmark pictures didn't open")
        awaitThumbnails()
        sweepSidebar(vm, "resize_grid", title, GRID_SWEEP_DP_PER_S)
    } finally {
        withContext(NonCancellable) {
            tabId?.let {
                vm.closeTab(it, reopenable = false)
                openedTabs.remove(it)
                vm.selectTab(returnTo)
            }
            withContext(Dispatchers.IO) { folder.deleteRecursively() }
        }
    }
    // Back on the frame clock, with the user's tab drawn, before the next scenario touches the UI.
    withFrameNanos { }
    return result
}

// The sidebar sets treeToggle only while it is on screen: not when the user hid it, or the window is narrow.
private fun isSidebarShown(vm: BrowserViewModel) = vm.state.value.sidebarVisible && BenchmarkTargets.treeToggle != null

/** Sweeps the sidebar's width at [dpPerSecond], counts the frames, and puts the width back however it ends. */
private suspend fun sweepSidebar(vm: BrowserViewModel, id: String, title: String, dpPerSecond: Float): BenchmarkScenario {
    val originalWidth = vm.sidebarWidth
    try {
        vm.setSidebarWidth(SWEEP_MIN_DP)
        delay(SETTLE_MS)
        val frames = measureContinuousFrames { elapsedMs -> vm.setSidebarWidth(sweepWidth(elapsedMs, dpPerSecond)) }
        return BenchmarkScenario(id, title, frames = frames)
    } finally {
        withContext(NonCancellable) { vm.setSidebarWidth(originalWidth) }
    }
}

/** Waits until every tile on screen has its thumbnail, at most [THUMBNAIL_TIMEOUT_MS]: the sweep should move pictures. */
private suspend fun awaitThumbnails() {
    val cache = SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache ?: return
    withTimeoutOrNull(THUMBNAIL_TIMEOUT_MS) {
        do {
            delay(50)
            val tiles = BenchmarkTargets.grid?.layoutInfo?.visibleItemsInfo.orEmpty()
            val keys = cache.keys.map { it.key }
        } while (tiles.isEmpty() || !tiles.all { tile -> keys.any { it.startsWith("thumb|${tile.key}|") } })
    }
}

/** Counts frames while new files appear in [folder], so the folder watcher keeps reloading the list. */
private suspend fun refreshScenario(folder: File): BenchmarkScenario = coroutineScope {
    delay(SETTLE_MS)
    val writer = launch(Dispatchers.IO) {
        var added = 0
        while (isActive) {
            File(folder, "added%04d.txt".format(++added)).createNewFile()
            delay(REFRESH_FILE_MS)
        }
    }
    val frames = try {
        measureContinuousFrames { }
    } finally {
        withContext(NonCancellable) { writer.cancelAndJoin() }
    }
    BenchmarkScenario("refresh", "Refresh while files are added", frames = frames)
}

/**
 * [measureFrames] for [MOTION_MS] where every frame is wanted, so a long gap is a hang rather than idle time: the
 * longest one is kept as the worst frame (see [FrameStats.withHang]).
 */
private suspend fun measureContinuousFrames(perFrame: (elapsedMs: Double) -> Unit): com.droid.wayfinder.data.benchmark.FrameSummary {
    var longestMs = 0.0
    val frames = measureFrames { dtMs, elapsedMs ->
        longestMs = maxOf(longestMs, dtMs)
        perFrame(elapsedMs)
    }
    return FrameStats.withHang(frames, longestMs)
}

/** Runs [perFrame] on every frame for [durationMs] and returns the pacing of those frames. */
private suspend fun measureFrames(
    durationMs: Long = MOTION_MS,
    perFrame: suspend (dtMs: Double, elapsedMs: Double) -> Unit,
): com.droid.wayfinder.data.benchmark.FrameSummary {
    val intervals = ArrayList<Double>()
    var lastNanos = withFrameNanos { it }
    val startNanos = lastNanos
    while ((lastNanos - startNanos) / 1_000_000 < durationMs) {
        val now = withFrameNanos { it }
        val dtMs = (now - lastNanos) / 1_000_000.0
        lastNanos = now
        intervals += dtMs
        perFrame(dtMs, (now - startNanos) / 1_000_000.0)
    }
    return FrameStats.summarize(intervals, (lastNanos - startNanos) / 1_000_000.0)
}

/**
 * Expands and collapses Home in the sidebar three times, the way a click does. Starts collapsed (Home may have been
 * expanded at start to show the start folder), and puts Home's expanded state back however the run ends.
 */
private suspend fun treeScenario(vm: BrowserViewModel): BenchmarkScenario {
    val title = "Expand and collapse Home in the sidebar"
    val toggle = BenchmarkTargets.treeToggle
    val home = vm.state.value.roots.firstOrNull()?.path // loadRoots adds Home first
    if (toggle == null || home == null) return BenchmarkScenario("tree", title, note = "Sidebar hidden")
    val wasExpanded = home in vm.tree.value.expanded
    try {
        if (wasExpanded) toggle(home)
        BenchmarkTargets.treeScrollToLocations?.invoke()
        delay(SETTLE_MS)
        var clicks = 0
        // The time from each click to the next frame: a long hang there is invisible to the frame intervals.
        var clickAtNanos = 0L
        var worstHangMs = 0.0
        val frames = measureFrames(TREE_CLICKS * TREE_STEP_MS) { _, elapsedMs ->
            if (clickAtNanos != 0L) {
                worstHangMs = maxOf(worstHangMs, (System.nanoTime() - clickAtNanos) / 1_000_000.0)
                clickAtNanos = 0L
            }
            if (clicks < TREE_CLICKS && elapsedMs >= clicks * TREE_STEP_MS) {
                clickAtNanos = System.nanoTime()
                toggle(home)
                clicks++
            }
        }
        return BenchmarkScenario("tree", title, frames = FrameStats.withHang(frames, worstHangMs))
    } finally {
        withContext(NonCancellable) {
            if ((home in vm.tree.value.expanded) != wasExpanded) toggle(home)
        }
    }
}

// ── Helpers ────────────────────────────────────────────────────────────────

private fun AppState.isListed(path: String): Boolean = active.path == path && !active.loading && active.entries.isNotEmpty()

/** The sidebar width [elapsedMs] into the sweep: a triangle wave between [SWEEP_MIN_DP] and [SWEEP_MAX_DP]. */
internal fun sweepWidth(elapsedMs: Double, dpPerSecond: Float = SWEEP_DP_PER_S): Float {
    val span = SWEEP_MAX_DP - SWEEP_MIN_DP
    val travelled = (elapsedMs / 1000.0 * dpPerSecond % (2 * span)).toFloat()
    return SWEEP_MIN_DP + if (travelled <= span) travelled else 2 * span - travelled
}

private fun generateFolder(folder: File) {
    folder.deleteRecursively()
    folder.mkdirs()
    for (i in 1..BENCH_FILES) File(folder, "file%04d.txt".format(i)).createNewFile()
}

private fun generatePictures(folder: File) {
    folder.deleteRecursively()
    folder.mkdirs()
    val picture = BufferedImage(PICTURE_WIDTH, PICTURE_HEIGHT, BufferedImage.TYPE_INT_RGB)
    for (i in 1..BENCH_PICTURES) {
        picture.createGraphics().run {
            color = Color.getHSBColor(i.toFloat() / BENCH_PICTURES, 0.6f, 0.85f)
            fillRect(0, 0, PICTURE_WIDTH, PICTURE_HEIGHT)
            dispose()
        }
        ImageIO.write(picture, "png", File(folder, "Holiday picture from the beach %03d.png".format(i)))
    }
}

/** Runs [work] once to warm up, then [WORK_REPEATS] times, and returns the median in milliseconds. */
private inline fun medianMs(work: () -> Unit): Double {
    work()
    val times = DoubleArray(WORK_REPEATS) {
        val start = System.nanoTime()
        work()
        (System.nanoTime() - start) / 1_000_000.0
    }
    return median(times)
}

private fun median(times: DoubleArray): Double {
    times.sort()
    return times[times.size / 2]
}
