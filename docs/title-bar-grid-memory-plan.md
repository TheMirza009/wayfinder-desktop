# Title bar, Grid resize and memory plan (2026-12-22)

Goal: Wayfinder's tab bar is the title bar on KDE, resizing in Grid view is as smooth as in Details, and Wayfinder holds much less memory while it isn't used. Nothing here may cost smoothness.

**Rules for whoever implements this.** Follow `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/clean_monolith.md` (widgets) and `docs/workflows/class_refactor.md` (logic). No git writes. Don't launch or install the app and don't run anything in `packaging/`. The working tree holds other uncommitted work: never revert or reformat it. Keep each change as small as shown. If the code doesn't match what a step describes, stop that step and report it.

## 1. What was measured

Everything ran in a private, invisible KWin session (`kwin_wayland --virtual`) with throwaway settings, at 60 Hz.

**Grid resize**, 240 pictures with two-line names, dragging the sidebar edge. UI work per frame in ms, two alternating runs each:

| Tiles | Drag speed | Mean | 95 % | Missed/s |
|---|---|---|---|---|
| Stretching (today) | 200 dp/s | 6.7–8.0 | 7.6–9.7 | 0–1.0 |
| Stretching (today) | 800 dp/s | 9.4–9.9 | 11.8–15.7 | 0.3–1.7 |
| Fixed size | 200 dp/s | 4.4–5.3 | 5.0–6.2 | 0 |
| Fixed size | 800 dp/s | 4.5–5.3 | 5.5–8.8 | 0–0.3, and once 4.0 |

The 4.0 came from a single 162 ms gap in which no UI work ran. The same kind of gap (101 ms) also showed up once with stretching tiles.

**Memory.** GNOME System Monitor shows private RAM (`RssAnon`) and leaves out what was swapped. In MB:

| State | Wayfinder | With 3.1 and 3.2 | Dolphin |
|---|---|---|---|
| Just started, in the background | 161 | 134 (3.1 only) | 31 |
| After browsing 240 pictures, in the background | 425 | 200 | – |

- The Java startup cache is relocated at every start, which makes a private copy of about 27 MB. `ArchiveRelocationMode=0` avoids it.
- Decoded thumbnails stay in memory (up to 160 MB) even when Wayfinder is in the background.
- Tried without a measurable gain, so left out: a smaller maximum heap, fewer malloc arenas, closing Skia images early. The serial collector was worse.

## 2. Phases

### Phase 1: the title bar (BT-057, BT-069). Done

Done and checked in KWin with simulated input: drag, double-click, right-click menu, all edges and corners, the three buttons, tabs and "+". Files: `ui/chrome/WindowControls.kt`, `ui/chrome/TitleBar.kt`, `platform/kdt/WindowEdge.kt`, `platform/kdt/KdtWindow.kt`, `platform/kdt/KdtHost.kt`, `Main.kt`. Hyprland always answers "server decorations", so nothing changes there.

**1.1 Tests**
- `platform/kdt/WindowEdgeTest.kt`: `resizeEdge` for a 100 × 80 window with corner 16: null inside (also at 0,0 and 99.9,79.9); each of the four sides; each corner, from both of its sides; (−1, 40) is Left, (50, −1) is Top, (5, −1) is TopLeft, (−1, 5) is TopLeft.
- `ui/WindowControlsTest.kt`: `AppRoot` with `LocalWindowControls` provided by a fake `WindowActions` that records its calls (set up the app as `ItemGapTest` does).
  - Dragging the empty part of the title bar by 30 px calls `startMove` once; moving 2 px and releasing calls nothing.
  - A double-click there calls `toggleMaximized` once. With `canMaximize = false` it calls nothing and there is no Maximise button.
  - A right-click there calls `showMenu`.
  - The Minimise, Maximise and Close buttons call their action. With `maximized = true` the button is called Restore.
  - Dragging a tab never calls `startMove`.
  - Without controls (null) there is no Minimise, Maximise or window Close button. Tabs have their own close button, so match "Close" exactly.

| Step | Status |
|---|---|
| Code | Done |
| 1.1 Tests | Done |

### Phase 2: Grid (BT-066, BT-070)

**2.1 Tiles of a fixed size**, as in Dolphin: a resize then only moves tiles. `ui/list/FileList.kt`, in `EntryList`:

```kotlin
LazyVerticalGrid(
    // Tiles keep their size and the space between them grows: a resize then only moves tiles (BT-066).
    GridCells.FixedSize(cell), Modifier…unchanged…, gridState,
    contentPadding = PaddingValues(start = GRID_PADDING_START, top = 12.dp, end = GRID_PADDING_END, bottom = 96.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
) {
```

**2.2 The same column count for the keys as on screen.** Next to `TILE_CELL_EXTRA`:

```kotlin
/** Space beside the grid; the end leaves room for the scrollbar. */
private val GRID_PADDING_START = 12.dp
private val GRID_PADDING_END = 16.dp
```

In the `BoxWithSizeClass` measure block, count in pixels exactly as `GridCells.FixedSize` does:

```kotlin
val room = constraints.maxWidth - GRID_PADDING_START.roundToPx() - GRID_PADDING_END.roundToPx()
val cols = (room / (s.gridSize.dp + TILE_CELL_EXTRA).roundToPx()).coerceAtLeast(1)
```

**2.3 A benchmark scenario for it.** `ui/benchmark/AppBenchmark.kt`:
- `STEPS = 12`, `internal`, and used by `BrowserViewModel.startBenchmark` instead of its hard-coded 11.
- Split the body of `resizeScenario` so both scenarios share it. `sweepWidth` gets a speed parameter, `dpPerSecond: Float = SWEEP_DP_PER_S`.
- After "Scrolling the Grid": progress "Resizing the Grid", id `resize_grid`, title "Resize the Grid". It opens its own tab on `File(AppDirs.cache, "benchmark-pictures")`, 120 PNG pictures of 400 × 300 with different colours, named `Holiday picture from the beach 001.png` and so on. It waits for the listing, then up to 2 s for thumbnails, sweeps at `GRID_SWEEP_DP_PER_S = 800f`, and afterwards closes the tab, selects the benchmark tab and deletes the folder. All of that in `finally` with `NonCancellable`, and the tab is in `openedTabs` while it is open. The sidebar-hidden note applies as in `resize_panel`: check it before making any picture.
- The pictures must not fill the shared thumbnail cache. In `ThumbnailLoader.isShareable`, also require `!path.startsWith(AppDirs.cache.path + "/")`, with a comment that says why.

**2.4 Tests**
- In `ResizeRecompositionTest`: in Grid view with enough files for several columns, sweep the sidebar by 1 dp steps over at least one column change. A tile's width never changes, no composable under `.ui.list.GridCell` recomposes while the column count stays the same, and `vm.gridColumns` equals the number of tiles in the first row at every step (this last check must fail with the old formula: confirm that once and report it).
- `AppBenchmarkTest`: the new scenario is present and its folder is gone.

| Step | Status |
|---|---|
| 2.1 Fixed tiles | Done |
| 2.2 Column count | Done |
| 2.3 Benchmark scenario | Done |
| 2.4 Tests | Done |

### Phase 3: memory (BT-067, BT-068)

**3.1** `app/build.gradle.kts`, after `-XX:+UseCompactObjectHeaders`:

```kotlin
    // Map the startup cache (packaging/install.sh) where it was made for, instead of at a random address: moving it
    // makes a private copy of about 27 MB. Java falls back to moving it when that address is taken.
    "-XX:+UnlockDiagnosticVMOptions",
    "-XX:ArchiveRelocationMode=0",
```

**3.2** `platform/MemoryReturn.kt`: remember how much was returned rather than whether something was, and drop thumbnails after a minute away. Pictures on screen stay: the tiles hold them.

```kotlin
/** How long away before thumbnails that aren't on screen are dropped too. They come back from the disk cache. */
private const val LONG_AWAY_MS = 60_000L

/** Skia frees dropped pictures on its own thread after a collection: wait for it before the trim. */
private const val FREE_MS = 300L

/** How much was given back since the user last did something, least first. */
private enum class Returned { Nothing, Trimmed, Collected, Thumbnails }
@Volatile private var returned = Returned.Nothing   // replaces usedSinceReturn; onInput sets it to Nothing
private var dropThumbnails: () -> Unit = {}         // from install(collectWhenIdle, dropThumbnails)

private fun isAway() = hostFocused?.not() ?: (KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow == null)

private fun checkAway() {
    if (!isAway()) return
    returnMemory(Returned.Collected)
    worker.schedule(Runnable { checkLongAway() }, LONG_AWAY_MS, TimeUnit.MILLISECONDS)
}

private fun checkLongAway() {
    if (isAway() && nowMs() - lastInputMs >= LONG_AWAY_MS) returnMemory(Returned.Thumbnails)
}

private fun returnMemory(amount: Returned) {
    if (returned >= amount) return
    returned = amount
    if (amount == Returned.Thumbnails) dropThumbnails()
    if (amount >= Returned.Collected) System.gc()
    if (amount == Returned.Thumbnails) Thread.sleep(FREE_MS)
    mallocTrim?.invokeWithArguments(0L)
    Trace.count("memory returned")
}
```

`checkQuiet` ends with `returnMemory(if (collectWhenIdle || isAway()) Returned.Collected else Returned.Trimmed)`. Update the class comment. In `ThumbnailLoader.kt`:

```kotlin
/** Forgets thumbnails that nothing on screen uses. Shown ones stay: the tiles hold them. */
fun dropCachedThumbnails() {
    SingletonImageLoader.get(PlatformContext.INSTANCE).memoryCache?.trimToSize(0)
}
```

`Main.kt`: `MemoryReturn.install(collectWhenIdle = SharedUi.lowMemoryAtStart, dropThumbnails = ::dropCachedThumbnails)`.

| Step | Status |
|---|---|
| 3.1 JVM option | Done, measured on the final build: see section 0.1 of [handoff-plan.md](handoff-plan.md) |
| 3.2 Thumbnails, stages | Done, measured on the final build (same place) |

### Phase 4: open tracker items

**4.1 BT-053, reload while files keep changing.** Today a change every 150 ms cancels a listing that takes longer than that, so a huge folder may never refresh. `data/fs/FolderWatcher.kt`: `onChange` becomes `suspend`. One coroutine per folder runs `onChange` and rests before the next run, so reloading takes at most about a tenth of the time. The first change is still reported after `debounceMs`.

```kotlin
/** After a reload that took t ms, the folder rests for t × this before the next one. */
private const val REST_FACTOR = 10

/** Folders with a change not reported yet, and folders whose [report] loop runs. Both guarded by [lock]. */
private val changed = HashSet<String>()
private val reporting = HashSet<String>()
private val lock = Any()

private fun onEvent(folder: String) {
    val start = synchronized(lock) { changed.add(folder); reporting.add(folder) }
    if (start) scope.launch { report(folder) }
}

/** Calls [onChange] for [folder] until no change is left, then ends. */
private suspend fun report(folder: String) {
    var restMs = debounceMs
    while (true) {
        delay(restMs)
        val more = synchronized(lock) { changed.remove(folder).also { if (!it) reporting.remove(folder) } }
        if (!more) return
        val started = System.nanoTime()
        onChange(folder)
        restMs = maxOf(debounceMs, (System.nanoTime() - started) / 1_000_000 * REST_FACTOR)
    }
}
```

`BrowserViewModel.onFolderChanged` becomes `suspend` and waits for the reloads it started: `.map { load(it.id, keepSelection = true); loadJobs[it.id] }.forEach { it?.join() }`. A tab that navigates away cancels its job, so the wait ends.

Test, `data/fs/FolderWatcherTest.kt`, with a real temporary folder: (a) one new file gives one report; (b) with an `onChange` that takes 100 ms and a file every 20 ms for 2.5 s, reports never overlap and there are between 2 and 5; (c) a file made during `onChange` is still reported.

**4.2 BT-064, drives off the UI thread.** `BrowserViewModel`:
- `blockDevices` becomes `@Volatile`.
- `refreshMounts()` keeps its non-drive part as it is (synchronous) and moves `loadRoots()`, the `roots` update and `refreshFreeSpace` into a coroutine whose `Job` it returns:

```kotlin
/** Reads the drives one at a time: a network mount that hangs holds up later reads, never the window. */
private val rootsDispatcher = Dispatchers.IO.limitedParallelism(1)

return viewModelScope.launch {
    val updated = withContext(rootsDispatcher) { loadRoots() }
    _state.update { … roots = … as today … }
    refreshFreeSpace(updated)
}
```

- `applyDrives` becomes `suspend` and ends with `refreshMounts().join()`, so a newly mounted drive is a root before its tab opens. `mountDrive` relies on that.
- The first `loadRoots()` in `init` stays as it is: the tabs and the tree need the roots at once. Say so in a comment.
- Check every caller of `refreshMounts()` for code after it that reads `roots`. Report what you find.

**4.3 BT-029, a tooltip stays away after a click** until the pointer leaves the button. `ui/AdaptiveHelpers.kt`, `ActionTooltip`:

```kotlin
// A click has shown what the button does: no tooltip again until the pointer comes back.
val clicked = remember { booleanArrayOf(false) }
…
PointerEventType.Enter, PointerEventType.Move -> { … if (isMouseOrStylus && !clicked[0] && event.changes.none { it.pressed }) pointerInside = true }
PointerEventType.Press -> { clicked[0] = true; pointerInside = false }
PointerEventType.Release -> pointerInside = false
PointerEventType.Exit -> { clicked[0] = false; pointerInside = false }
```

Test: hover shows it; after a click, moving by 1 px and waiting 1 s shows nothing; leaving and coming back shows it.

**4.4 BT-038, webp.** `FileClipboard.PICTURE_TYPES` gets `"webp" to "image/webp"`. The native Wayland window then offers the file's bytes. For X11, `imageFlavor` falls back to Skia when `ImageIO.read` returns null: `Image.makeFromEncoded(bytes).toComposeImageBitmap().toAwtImage()`. Several pictures at once stay files only, as in Dolphin: the clipboard holds one picture. Test: `pictureMime` for webp, and a small webp made with Skia's encoder reads back with its size.

| Step | Status |
|---|---|
| 4.1 Folder reload | Done |
| 4.2 Drives | Done |
| 4.3 Tooltip | Done |
| 4.4 webp | Done |

Left open on purpose:
- **BT-028** (a mounted drive jumps above unmounted ones): cosmetic, and one mixed list would touch the sidebar animation fixed today.
- **BT-039** (custom icon for a new folder): needs a decision from the user on where the icon is stored.

### Phase 5: finish

1. `./gradlew :app:build` passes. Report tests, failures and skips from the XML files.
2. `BUG TRACKER.md`: BT-029, BT-038, BT-053, BT-057, BT-064 and BT-066 to BT-070 to "Fixed (hand check pending)", with where and the test, only for what is really done.
3. `docs/release-notes/3.4.0.md`, in users' words. New: on KDE Plasma and other desktops that let apps draw their own frame, the tab bar is the title bar. Improved: smoother Grid resizing; much less memory held in the background after browsing pictures; huge folders refresh while files are added; tooltips go away after a click; copied WebP pictures paste as pictures in apps that accept them. "Lower memory use, …" already has a line: extend it instead of adding a second one.
4. Fill in the status tables.

## 3. Review log

**Round 1, does it hold together?**
- Putting resize edges inside the window would have covered the scrollbar. They are now outside, on a transparent margin that also holds the shadow.
- Dropping thumbnails 3 s after switching away would show type icons again after a short trip to another app. It waits a minute.
- The benchmark's pictures would have been left in the thumbnail cache shared with Dolphin. Wayfinder's own cache folder is now left out of it.
- Making every picture a PNG for the clipboard would block the UI thread while encoding a large photo. The file's own bytes are offered.

**Round 2, what could break for the user?**
- `FixedSize` and the key handling must round the same way, so 2.2 counts in pixels.
- A change that arrives as a reload ends could be lost. The two sets in 4.1 are read and changed under one lock.
- Reading drives late must not make a drive that was just mounted open before it is a root. `applyDrives` waits.
- A relocation mode of 0 gives up a random address for the startup cache only. The Java code and heap are placed as before.
