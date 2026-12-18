// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.benchmark

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.withFrameNanos
import com.droid.wayfinder.data.benchmark.BenchmarkReport
import com.droid.wayfinder.data.benchmark.BenchmarkScenario
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.benchmark.FrameStats
import com.droid.wayfinder.data.browse.SortKey
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.data.browse.formatSize
import com.droid.wayfinder.data.browse.sortEntries
import com.droid.wayfinder.platform.AppDirs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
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

private const val STEPS = 9

/**
 * Runs the benchmark in the current window and returns the report. Must run in a composition coroutine (it waits for
 * frames). Opens a temporary tab on a generated folder of [BENCH_FILES] files; the tab, the folder and the view mode
 * are put back however the run ends.
 */
internal suspend fun runAppBenchmark(vm: BrowserViewModel, onProgress: (BenchmarkProgress) -> Unit): BenchmarkReport {
    val startedAt = System.currentTimeMillis()
    val before = vm.state.value
    val originalTabId = before.activeId
    val originalMode = before.active.viewMode
    val folder = File(AppDirs.cache, "benchmark/files")
    var benchTabId: Long? = null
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

        // — motion: frames counted while the real list scrolls and the keyboard moves the focus
        vm.newTab(folder.path)
        benchTabId = vm.state.value.activeId
        if (withTimeoutOrNull(LISTING_TIMEOUT_MS) { while (!vm.state.value.isListed(folder.path)) delay(50); true } == null) {
            throw IllegalStateException("The benchmark folder didn't open")
        }
        vm.setViewMode(ViewMode.Details)
        progress("Scrolling the Details list")
        scenarios += scrollScenario("scroll_details", "Scroll Details list (steady)", SCROLL_PX_PER_S) { BenchmarkTargets.list?.let { s -> { px: Float -> s.scrollBy(px) } } }
        progress("Flicking the Details list")
        scenarios += scrollScenario("flick_details", "Scroll Details list (fast flick)", FAST_SCROLL_PX_PER_S) { BenchmarkTargets.list?.let { s -> { px: Float -> s.scrollBy(px) } } }
        progress("Holding an arrow key")
        scenarios += keysScenario(vm)
        vm.setViewMode(ViewMode.Grid)
        progress("Scrolling the Grid")
        scenarios += scrollScenario("scroll_grid", "Scroll Grid (steady)", SCROLL_PX_PER_S) { BenchmarkTargets.grid?.let { s -> { px: Float -> s.scrollBy(px) } } }
        progress("Expanding Home in the sidebar")
        scenarios += treeScenario(vm)
    } finally {
        // — cleanup: runs even when cancelled
        withContext(NonCancellable) {
            benchTabId?.let { vm.closeTab(it) }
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
    val wasExpanded = home in vm.state.value.tree.expanded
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
            if ((home in vm.state.value.tree.expanded) != wasExpanded) toggle(home)
        }
    }
}

// ── Helpers ────────────────────────────────────────────────────────────────

private fun AppState.isListed(path: String): Boolean = active.path == path && !active.loading && active.entries.isNotEmpty()

private fun generateFolder(folder: File) {
    folder.deleteRecursively()
    folder.mkdirs()
    for (i in 1..BENCH_FILES) File(folder, "file%04d.txt".format(i)).createNewFile()
}

/** Runs [work] once to warm up, then [WORK_REPEATS] times, and returns the median in milliseconds. */
private inline fun medianMs(work: () -> Unit): Double {
    work()
    val times = DoubleArray(WORK_REPEATS) {
        val start = System.nanoTime()
        work()
        (System.nanoTime() - start) / 1_000_000.0
    }
    times.sort()
    return times[times.size / 2]
}
