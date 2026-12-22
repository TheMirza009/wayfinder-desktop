# Grid tiles and pending work: handoff plan (2026-12-22)

One plan for everything still open, written to be carried out in a separate chat. It replaces the Grid-only plan and collects what earlier plans left unfinished.

| Part | What | Needs the user first? | Status |
|---|---|---|---|
| Gate | The round before this one is finished and reviewed | – | **Open** (2026-12-22) |
| A | Grid thumbnails: settle after a resize, with a setting (BT-071) | No | Not started |
| B | Mounted and unmounted drives keep one order (BT-028) | No | Not started |
| C | Dialogs open with motion | Yes, question 1 | Not started |
| D | Custom icon for a new folder (BT-039) | Yes, question 2; deferred until then | Not started |
| E | Measure against Dolphin, and the open targets of older plans | No | Not started |
| F | Close the older plans | No | Not started |
| G | Finish: build, tracker, release notes, smoke test | – | Not started |
| H | Hand checks, one list for all plans | The user does them | Waiting |

Not in this plan: the Windows version (BT-048), a project of its own, and the custom colour picker, which the user deferred on 2026-12-21.

## 0. Handoff

### 0.1 The gate: open since 2026-12-22

The round before this one ([title-bar-grid-memory-plan.md](title-bar-grid-memory-plan.md)) is finished. Its changes were read line by line, and `./gradlew :app:build` passed with 476 tests, 0 failures, 0 skipped. The final code was then run in the headless session:

| Check | Result |
|---|---|
| Title bar on KWin: resize by the right edge and two corners, maximise, restore, minimise, window menu, new tab, dragging a tab without moving the window | Works |
| Tooltips in a window that was never resized; no tooltip after clicking Home | Right place; none |
| Private RAM after browsing 240 pictures: in front, then 6 s and 66 s in the background | 362, 183, 175 MB |
| Private RAM after one benchmark run: in front, then 72 s in the background | 572, 234 MB |
| Coming back after 72 s | Pictures on screen still there; the others were there again after scrolling |
| Benchmark, 6 runs: Resize the Grid | 0 missed/s in five, 0.67 in one |
| Benchmark, 6 runs: Resize the sidebar (Details) | 0–0.67 missed/s in four, 2.7 and 4.0 in two (BT-073; it also varied before this round) |

Not tried in the running app, only covered by tests or by reading: folder reloads during downloads, drives, and WebP pictures on the clipboard. They are in Part H. The user's hand checks of that round are still open, so a fault they report there comes before Part A.

### 0.2 Questions for the user (ask all of them at the start, in one go)

1. **Dialogs:** should they open with a short Material motion, fading in while growing from 92 % to full size in about 150 ms, with its own switch under Animations? *Recommended: yes.*
2. **Custom icon for a new folder:** build it now, or leave it deferred? If now, store it where Dolphin does (the folder's `.directory` file), so both apps show it? *Recommended: leave it deferred; if built, store it as Dolphin does.*
3. **A size slider in the status bar in Grid view,** as in Dolphin? Quicker to reach than Settings, but it takes room from the shortcut hints. *Recommended: no, the Settings slider and Ctrl + wheel are enough.*

Without an answer, do Parts A, B, E, F and G, and leave the rest.

### 0.3 Rules

1. Read `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/claude.md`, `clean_monolith.md` and `class_refactor.md` first.
2. No git writes, and only read-only commands on GitHub. The working tree holds much uncommitted work of the user's: never revert or reformat it.
3. Don't launch, install or click in the app on the user's desktop. Never run Gradle, a helper or a measurement while the user benchmarks or installs: check `pgrep -f install.sh` first.
4. The user prefers that a cheaper model writes the code, one helper at a time, while the main model plans, reviews and measures. Give a helper Parts A and B with their exact steps; keep the measuring and the judging.
5. Never trade smoothness for memory. Memory may only be given back while Wayfinder isn't used.
6. If the code doesn't match a step, stop that step and report it.
7. **Version.** 3.4.0 was not released when this was written (the last release on this fork is 3.1.0). Check with `gh release list -R TheMirza009/wayfinder-desktop`:
   - 3.4.0 not released: keep `packageVersion = "3.4.0"` and extend `docs/release-notes/3.4.0.md`.
   - 3.4.0 released: set `packageVersion = "3.5.0"` in `app/build.gradle.kts` and create `docs/release-notes/3.5.0.md`.

### 0.4 The headless session

The app can run in a private, invisible KWin session: real drawing, simulated mouse, screenshots, benchmarks and memory, without touching the user's desktop. How it works is in the memory note `headless-kwin-testing.md`, with the scripts in `headless/` beside it. Set `S` in `run2.sh` to your own scratch folder, and build from a copy of the project in `$S/proj`, never from the project itself. Copy `app/build/kdt-native` into that copy too. It can't show how Hyprland behaves.

## Part A: Grid thumbnails settle after a resize (BT-071)

What the user asked for: in Grid view, tiles fill the row. While the window or a panel is being resized they keep their size, and once the size has settled they resize to fill the row again. This is a setting, **on by default**. When it is off, tiles keep the size the user chose, whatever the window's size. The user can change that size.

It builds on Phase 2 of [title-bar-grid-memory-plan.md](title-bar-grid-memory-plan.md): tiles of a fixed size (BT-066) and the column count (BT-070).

### What exists today

| What | Where |
|---|---|
| Tile size, 80–280 dp, default 128, saved as `gridSize` | `Settings.kt`, `BrowserViewModel.setGridSize`, `AppState.gridSize` |
| Size slider with a Reset button | Settings → Files & view → "Grid thumbnail size", `SettingsDialog.kt` |
| Ctrl + mouse wheel changes the size | `FileList.kt`, `EntryList` |
| Look-and-feel switches shared by all windows | `UiPrefs` (`Models.kt`), `Settings.uiPrefs`, `SharedUi.updateUiPrefs`, `LocalUiPrefs` |
| Tiles of a fixed size, spread with `SpaceBetween` | `FileList.kt`, `LazyVerticalGrid` |

So the size control is already in the right place. The new switch goes beside it.

**Measured** (240 pictures, sidebar edge dragged at 800 dp/s, headless KWin at 60 Hz): stretching every tile on every step takes 9.4–9.9 ms of UI work per frame, moving fixed tiles 4.5–5.3 ms. **Not measured yet:** the frame in which tiles settle, and the settle animation. Step A3 does that.

### How it behaves

Words used below: **base** is the user's tile size plus margins, in pixels. **Slot** is the row's width divided by its columns.

| Situation | Switch on | Switch off |
|---|---|---|
| First time a folder shows | Tiles are a slot wide at once, no animation | Base |
| While resizing | Tiles keep their width, only the gaps change | Base |
| Tiles no longer fit their slot while resizing | They drop to base once, and stay there until the size settles | – |
| Width unchanged for 150 ms | Tiles grow to a slot | Base |
| Tile size changed (slider or Ctrl + wheel) | A slot, at once | The new base, at once |
| Switch flipped | Takes effect at once | Takes effect at once |

**Rule that must never break:** the number of columns always comes from base. Settling therefore never moves a file to another row or column.

### A1: the setting

**A1.1** `data/browse/Models.kt`, in `UiPrefs`:

```kotlin
    /** Grid tiles grow to fill the row once a resize has settled. Off: they keep the size set in Settings. */
    val gridTilesFillRow: Boolean = true,
```

**A1.2** `data/settings/Settings.kt`, in `uiPrefs`: read `p.getBoolean("gridTilesFillRow", true)` and write it like the others.

**A1.3** `ui/dialogs/SettingsDialog.kt`, inside the existing "Grid thumbnail size" card, above the slider:

```kotlin
SettingsToggleRow(
    title = "Fit thumbnails to the window",
    subtitle = "Thumbnails grow to fill the row when you finish resizing. Off: they always keep the size below.",
    checked = uiPrefs.gridTilesFillRow,
    onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(gridTilesFillRow = on) } },
)
```

The card's subtitle becomes "The smallest thumbnail size in Grid view (80–280 dp). Ctrl + mouse wheel changes it too." when on, and "The thumbnail size in Grid view (80–280 dp). Ctrl + mouse wheel changes it too." when off.

**A1.4 Test:** extend `UiPrefsTest.settingsRoundTrip`: the default is true, and false survives a save.

| Step | Status |
|---|---|
| A1.1–A1.3 Setting | |
| A1.4 Test | |

### A2: settling, in one step and without animation

This step alone is complete and could ship.

**A2.1 The rule, without any UI:** new file `data/browse/TileWidth.kt` (license header).

```kotlin
/** How many tiles of at least [base] pixels fit beside each other in [room]. */
fun tileColumns(room: Int, base: Int): Int = (room / base).coerceAtLeast(1)

/**
 * The width of Grid tiles while a window is resized: tiles keep their width while it fits, drop to the base width once
 * it doesn't, and fill the row when the size has settled. Holds the last width, so use one per grid.
 */
class TileWidth {
    private var last = 0

    /** The tile width for a row of [room] pixels. [settled]: nothing is being resized. */
    fun next(room: Int, base: Int, settled: Boolean): Int {
        val slot = (room / tileColumns(room, base)).coerceAtLeast(0)
        last = when {
            settled || last == 0 -> slot // 0: shown for the first time
            last in base..slot -> last
            else -> base.coerceAtMost(slot)
        }
        return last
    }
}
```

**A2.2 Grid cells made from that answer:** `ui/list/FileList.kt`. Equality matters, because the grid keeps its layout while the cells are equal.

```kotlin
/** [columns] tiles of [tilePx] pixels. Both come from ListFit, so the keys and the screen agree on the columns. */
private data class TileCells(val columns: Int, val tilePx: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> = List(columns) { tilePx }
}
```

**A2.3 In `EntryList`:** `ListFit` gets `val tilePx: Int = 0`.

```kotlin
/** How long the width must stay the same before tiles fill the row again. */
private const val TILE_SETTLE_MS = 150L

val fillRow = uiPrefs.gridTilesFillRow
val tileWidth = remember { TileWidth() }
val width = remember { MutableStateFlow(0) }
// The width the tiles were last settled for; 0 while a resize is going on. Read in the measure block only.
val settledFor = remember { mutableIntStateOf(0) }
LaunchedEffect(Unit) {
    width.collectLatest { now ->
        if (now == 0) return@collectLatest
        settledFor.intValue = 0
        delay(TILE_SETTLE_MS)
        settledFor.intValue = now
    }
}
```

`onSizeChanged` also sets `width.value = it.width`. The Grid branch of the measure block becomes:

```kotlin
val room = constraints.maxWidth - GRID_PADDING_START.roundToPx() - GRID_PADDING_END.roundToPx()
val base = (s.gridSize.dp + TILE_CELL_EXTRA).roundToPx()
val columns = tileColumns(room, base)
val tile = if (fillRow) tileWidth.next(room, base, settled = constraints.maxWidth == settledFor.intValue)
    else base.coerceAtMost(room.coerceAtLeast(0))
ListFit(columns, …page size as today…, emptyList(), tile)
```

and the grid uses `TileCells(fit.columns, fit.tilePx)` in place of `GridCells.FixedSize(cell)`. `SpaceBetween` stays. `TileWidth` is changed from the measure pass on purpose: it is a plain field that only that pass reads.

**A2.4 Tests**
- `data/browse/TileWidthTest.kt`, base 146: the first call fills the row; widening within the same columns keeps the width; widening past a new column drops to base; narrowing drops to base once and then stays there, also when the row widens again; settling gives a slot; a room narrower than base gives one tile as wide as the room; for every room from 100 to 3000 the tiles never overflow the row and the columns never depend on `settled`.
- `ResizeRecompositionTest` (it has a fixed-tile Grid test from the previous plan; keep what still holds): with the switch on, sweep the sidebar in 1 dp steps without advancing the clock by 150 ms: tile widths change only where a tile no longer fits. Then advance the clock by 200 ms: tiles fill the row, and every file is in the same row and column as before. With the switch off, the width never changes.
- Confirm once that the row-and-column check fails if columns are computed from the grown width. Report it.

| Step | Status |
|---|---|
| A2.1 `TileWidth` | |
| A2.2–A2.3 Grid | |
| A2.4 Tests | |

### A3: the settle animation

The new layout is applied in one step. Tiles are then *drawn* from their old place and size to the new one, so no frame of the animation measures anything. Drawing only, not `graphicsLayer`: a layer would shift the bounds that the selection rectangle and drag and drop use.

**A3.1** `AnimationKind` in `Models.kt`: `GridSettle("Grid thumbnails", "Grow thumbnails smoothly when they fit themselves to the window")`. The settings list and saving follow from the enum. Check that nothing else lists the kinds by hand.

**A3.2** `FileList.kt`:

```kotlin
/** Width divided by height of a tile's picture. */
private const val TILE_ASPECT = 1.3f

/** The change that tiles are being drawn through. [progress] 1 = done; read in the draw phase only. */
private class TileSettle {
    val progress = Animatable(1f)
    var from = 0; var to = 0; var room = 0; var columns = 1; var firstRow = 0
}

/** Draws a tile on its way from its old place and size to the new one. Its layout is already final. */
private fun Modifier.settling(settle: TileSettle, index: Int): Modifier = drawWithContent {
    val left = 1f - settle.progress.value
    if (left == 0f || settle.to == 0) {
        drawContent()
        return@drawWithContent
    }
    val gaps = (settle.columns - 1).coerceAtLeast(1)
    val moveX = (index % settle.columns) * (settle.to - settle.from).toFloat() / gaps
    val moveY = (index / settle.columns - settle.firstRow) * (settle.from - settle.to) / TILE_ASPECT
    val scale = 1f + (settle.from.toFloat() / settle.to - 1f) * left
    withTransform({
        translate(moveX * left, moveY * left)
        scale(scale, scale, pivot = Offset.Zero)
    }) { this@drawWithContent.drawContent() }
}
```

Where `moveX` comes from: with `SpaceBetween`, column c starts at `c × (room − tile) / (columns − 1)`, so old minus new is `c × (to − from) / (columns − 1)`.

- The grid uses `itemsIndexed`, and `GridCell` puts `.settling(settle, index)` first in its modifier chain. `aspectRatio(1.3f)` uses `TILE_ASPECT`.
- The settle coroutine from A2.3 takes over: when a new width arrives, `progress.snapTo(1f)`. After the wait, work out the old and new tile width and the first visible row, `snapTo(0f)`, set `settledFor`, then `animateTo(1f, MaterialTheme.motionScheme.fastSpatialSpec())`. Skip the animation if the widths are equal, in the first settle after the grid appears, and when `!uiPrefs.animates(AnimationKind.GridSettle)`.
- `TileWidth` gets a read-only `current` for the old width. Drop the `room` field from `TileSettle` if nothing uses it.

**A3.3 Benchmark:** the "Resize the Grid" scenario pauses its sweep for 400 ms after every second, so settling is counted. Its result then can't be compared with runs from before this change: say so in the hand-over.

**A3.4 Measure**, in the invisible KWin session described in the memory note `headless-kwin-testing.md` (scripts in `headless/` beside it), in a scratch copy, never in the project. Two runs of each variant, alternating, with nothing else running: switch off, on without animation, on with animation. Record UI work per frame and the worst frame.

**Gate:** ship the animation only if its frames average at most 8 ms, and no frame around settling is over 25 ms in either run. If the settle frame itself is too slow without animation, try `RowCacheWindow` with less kept off screen while settling, and report before changing anything else. If only the animation fails, ship A2 without it and say so.

**A3.5 Look at it.** Take screenshots halfway through (set the clock in a test, or slow the animation down in the scratch copy) and check that tiles start exactly where they were, with nothing jumping in the first frame, also when scrolled halfway down a long folder.

| Step | Status |
|---|---|
| A3.1–A3.2 Animation | |
| A3.3 Benchmark | |
| A3.4 Measured, gate passed | |
| A3.5 Checked by eye | |

## Part B: one order for all drives (BT-028)

**Today:** the sidebar lists mounted drives first (sorted by name) and unmounted ones after them, so a drive jumps up when it is mounted. **After:** both kinds are mixed, always in the order `lsblk` gives, so mounting changes a row in place.

**B1** New file `data/fs/DriveOrder.kt` (license header), plain logic:

```kotlin
/** One order for mounted and unmounted drives in the sidebar: lsblk's, which mounting doesn't change. */
object DriveOrder {
    /** [mounted] in [drives]' order; ones lsblk doesn't know (network mounts) keep their order, at the end. */
    fun <T> sorted(mounted: List<T>, drives: List<BlockDevice>, path: (T) -> String): List<T> {
        val position = drives.withIndex().mapNotNull { (i, d) -> d.mountPoint?.let { it to i } }.toMap()
        return mounted.sortedBy { position[path(it)] ?: Int.MAX_VALUE } // sortedBy keeps equal ones in order
    }

    /** Unmounted drives by the root they are shown below: the mounted drive before them, or else [first]. */
    fun unmountedBelow(drives: List<BlockDevice>, roots: Set<String>, first: String): Map<String, List<BlockDevice>> {
        val below = LinkedHashMap<String, MutableList<BlockDevice>>()
        var root = first
        for (drive in drives) {
            val at = drive.mountPoint
            if (at == null) below.getOrPut(root) { ArrayList() } += drive else if (at in roots) root = at
        }
        return below
    }
}
```

`sorted` takes a function for the path because `RootVolume` belongs to `ui/`, which `data/` doesn't use.

**B2** `BrowserViewModel.loadRoots`: Home and File System stay first; everything after them goes through `DriveOrder.sorted(…, blockDevices) { it.path }`. `AppState.unmountedDrives` becomes `Map<String, List<BlockDevice>>`, set together with `roots` in one state update, from the same drive list, so a drive is never shown twice or missing for a frame.

**B3** `ui/chrome/Sidebar.kt`: split `treeReveal.shown(woven[0])` before every row with `depth == 0`. Emit each block with the same `items` call, keys and `TreeItem` as today, then the unmounted drives of that block's root. Move the row for an unmounted drive into its own small composable. Drives whose root isn't in the list go at the end, so none can disappear.
- "Locate folder" scrolls to `locStart[0] + i`. Add the number of unmounted rows above row `i`.
- Don't change `RevealGroup`, `TreeReveal` or any key: the expand animation was fixed in the round before and depends on them.

**B4 Tests**
- `data/fs/DriveOrderTest.kt`: mounting a drive keeps the order of all drives; an unmounted first drive is shown below File System; network mounts stay last; no drives at all.
- A Compose test with one unmounted drive between two mounted ones: the rows are in that order, also with the first drive expanded, and "Locate folder" shows a folder on the second drive.
- `TreeRevealTest` still passes unchanged.

| Step | Status |
|---|---|
| B1 Order | |
| B2 State | |
| B3 Sidebar | |
| B4 Tests | |

## Part C: dialogs open with motion (only after a yes to question 1)

From plan 2, step 8.1. Seen on a recording in December: Wayfinder's dialogs fade out in about four frames and never scale. How they open wasn't settled.

**C1** In the headless session, take screenshots of the New folder dialog opening, frame by frame if possible (a Compose test with the clock stopped is easier), and write down what the platform already does on opening.

**C2** `AnimationKind.Dialogs("Dialogs", "Grow dialogs into place when they open")`, and one modifier beside the other motion helpers in `ui/Motion.kt`:

```kotlin
/** Grows a dialog into place when it opens. Closing keeps the platform's short fade. */
@Composable
fun Modifier.dialogEnter(): Modifier {
    if (!LocalUiPrefs.current.animates(AnimationKind.Dialogs)) return this
    val shown = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(Unit) { shown.animateTo(1f, spec) }
    return graphicsLayer {
        val t = shown.value
        alpha = t.coerceIn(0f, 1f)
        scaleX = 0.92f + 0.08f * t
        scaleY = scaleX
    }
}
```

If C1 shows that the platform fades dialogs in already, drop the `alpha` line: two fades would look slow.

**C3** Put it on the `modifier` of every `AlertDialog` and `BasicAlertDialog`, and on the Settings dialog. Find them with `grep -rn "AlertDialog(" app/src/main/kotlin`. Typing in a dialog's name field must work from the first frame.

**C4 Tests:** a dialog ends at full size and opacity; with the switch off it is there on the first frame; text typed right after opening reaches the field.

| Step | Status |
|---|---|
| C1 What happens today | |
| C2–C3 Motion | |
| C4 Tests | |

## Part D: a custom icon for a new folder (only after a yes to question 2)

From plan 2, Phase 8. The colour part is done. It is deliberately not worked out here, because the user deferred it. After a yes, write its steps first and show them to the user. What they must cover: reading and writing `Icon=` in the folder's `.directory` file without losing other lines in it; showing the icon in every view, the sidebar and the tabs without reading that file on the UI thread; finding the named icon in the user's icon theme; an icon row and "Choose icon…" in the dialog; changing it later in Properties.

## Part E: measurements that don't need the user

All in the headless session, on the optimised build (`createReleaseDistributable` in the scratch copy, about 6 minutes, then `inner-aot.sh` for the startup cache). One app at a time, nothing else running, two runs each, alternating. Report every number, also the bad ones.

**E1 Against Dolphin.** `packaging/bench.sh` asks Hyprland about windows, so it doesn't work there: write a small script like `inner-title.sh`.

| Measure | How |
|---|---|
| Launch until the window is shown | KWin script: print the time when the window appears |
| Private RAM (`RssAnon`): just started; after scrolling through 240 pictures; 75 s after another app came to the front | `maps.py`, `/proc/<pid>/status` |
| Idle CPU over 30 s, window visible | `/proc/<pid>/stat` |
| CPU time for the same resize drag, in Details and in Grid | `fake.py`, stat before and after |
| CPU time for the same scroll through 3,000 files | `fake.py`, `s <steps>` turns the wheel (`SCR=-15` for up) |
| Opening folders of 3,000 and 20,000 files: CPU time until it goes quiet | stat every 50 ms |

Dolphin's frame times can't be measured this way: say so instead of guessing. Use throwaway settings for both. Swap must not be counted as saved memory.

**E2 Open targets of older plans**

| From | What | Target |
|---|---|---|
| Plan 2, N2 | RSS after the benchmark and two picture folders, 10 s in another window | ≤ 550 MB |
| Plan 2, N5 | Benchmark, 3 runs, median, and one run after switching away and back | Every motion row ≤ 0.3 missed/s |
| Plan 2, N6 | Home in the sidebar: expand and collapse | ≤ 0.3 missed/s, worst ≤ 25 ms |
| Plan 2, N8 | Launch time | No more than 5 % slower than the release build measured in plan 2 |
| Plan 2, step 5.4 | Benchmark in Lower memory mode | Report only |
| BT-073 | Benchmark, "Resize the sidebar" in Details, 5 runs. Uneven in the headless session: find out what the bad runs have in common before changing anything | ≤ 0.3 missed/s in every run |
| KDT plan, 7.2 | Idle CPU of the native Wayland window | ≤ 2 % of one core |

The user's own benchmark decides N5 and N6 in the end: after the last round it gave 1.42 and 0 missed/s for the sidebar. Ask for two more runs with the smoke test. Remove "Expanding Home in the sidebar can stutter" from the release notes' known issues only when both meet the target.

**E3** Put the results in a table here, tell the user in a few sentences where Wayfinder is ahead of Dolphin and where it isn't, and log every clear loss in `BUG TRACKER.md`.

| Step | Status |
|---|---|
| E1 Dolphin | |
| E2 Targets | |
| E3 Report | |

## Part F: close the older plans

Small edits to documents, after Part E:
1. `docs/smooth-motion-plan-2.md`: fill in the "Final" row of its section 7 from E2, and correct its Status line, which still says that nothing is implemented.
2. `docs/smooth-motion-plan.md`, under "What is still open", one line at the top: `Items 1–4 are handled in [smooth-motion-plan-2.md](smooth-motion-plan-2.md).`
3. `docs/kdt-wayland-plan.md`: results in Phase 7. Remove "On GNOME the window has no title bar" from its known limits only if the round before really covers it (it should: the title bar is drawn whenever the desktop doesn't).
4. Plans whose only open item is a hand check point to Part H.

| Step | Status |
|---|---|
| F1–F4 | |

## Part G: finish

1. `./gradlew :app:build` passes. Report tests, failures and skips from the XML files.
2. `BUG TRACKER.md`: BT-071 and BT-028 to "Fixed (hand check pending)", with where and the tests; others only if done. BT-072 is a small one to take along: in `WindowDragArea` (`WindowControls.kt`), count a second press as a double-click only close to the first.
3. Release notes, in users' words. New: "Choose whether Grid thumbnails grow to fill the window or always keep the size you set (Settings → Files & view)." Improved: "A drive keeps its place in the sidebar when you mount it." The line about smoother Grid resizing must still be true.
4. Fill in every status table and the overview at the top.
5. Update the memory notes: the benchmark baseline and the comparison with Dolphin.
6. Tell the user how to install, and give them blocks 1 and 2 of Part H.

## Part H: hand checks, one list for all plans

Only the user can do these. Give them in blocks, not all at once, and write down each result. An item that works turns its tracker row to "Fixed"; one that doesn't goes back to "Open" with what was seen.

**1. This plan**
1. Grid view, a folder with pictures. Drag the window edge and the sidebar edge: tiles slide without stretching. Let go: they grow to fill the row, and every file stays in its row and column.
2. The same while making the window narrower, and while pausing in the middle of a drag. If the pause feels twitchy, raise `TILE_SETTLE_MS`.
3. Scroll halfway down, resize, let go: the files you were looking at stay in view.
4. After settling: drag a selection rectangle, drag a file, use the arrow keys.
5. Settings → Files & view: turn "Fit thumbnails to the window" off. Tiles keep their size at every window width. Change the size with the slider and with Ctrl + wheel, with the switch on and off. Restart: both are remembered.
6. Mount an unmounted drive from the sidebar and eject it again: it keeps its place.
7. Run the benchmark twice with nothing else running, and send both results. The rows for resizing (sidebar and Grid), opening a folder and refreshing are all there (BT-054).

**2. The last rounds**
1. The clear-selection X is left of Cut, in a wide and in a tablet-width window (BT-059). Clicking between two items clears the selection (BT-060).
2. Benchmark result: score and device stay in place while scrolling; the saved image looks right (BT-032, 058).
3. Copy a large folder and scroll meanwhile: progress shows and Cancel works (BT-061).
4. Change the theme or sidebar width, quit at once, start again: the change is kept (BT-062).
5. Resize across the point where the toolbar changes: nothing jumps or overlaps (BT-052, 063).
6. Expand and collapse Home near the top and near the bottom of the sidebar (BT-033).
7. In split view with the right side active, open a new tab: it opens and has the focus (BT-055). After a benchmark, Ctrl+Shift+T reopens your own last tab (BT-056).
8. Only on KDE Plasma: the tab bar is the title bar (BT-057).
9. Hover a toolbar button: the tooltip is beside it. Click it: no tooltip until the pointer comes back (BT-029, 069).
10. Keep a folder open while a large download or copy goes into it: it keeps up, and scrolling stays smooth (BT-053).
11. Plug in, mount and eject a USB drive: the sidebar follows (BT-064).
12. Grid view at a few window widths: Up and Down stay in their column (BT-070).
13. Browse a picture folder, switch to another app for over a minute, come back: the pictures are still there, and memory went down (BT-067, 068).

**3. Copying** (use a test folder, not real files)
1. Copy a folder that contains a link to a folder, a link to a file and a broken link. All three are still links in the copy (BT-049, 051).
2. Move it to another Linux drive and back: the links are still there. Move it to a USB stick with FAT or exFAT: it stops with a message and the original is untouched (BT-049).
3. Copy a script and a private file: the date, "executable" and "private" are kept (BT-050).

**4. Drag, clipboard and keyboard on Hyprland**
1. Drag a file out to kitty, Dolphin and a browser; drag from Dolphin into a folder row, empty space, the sidebar and a tab (BT-041, 042).
2. Copy a file in each app and paste it in the other. Cut in Dolphin, paste here.
3. Copy one picture: the clipboard manager shows it, and a chat app pastes it (BT-037). The same with a WebP picture (BT-038).
4. Copy text from the search box to kitty, and from kitty to the address bar.
5. Type S twice: it steps to the next file starting with S (BT-047).
6. Touchpad and wheel scroll at a comfortable speed. The pointer changes shape over text, the sidebar edge and the column dividers.
7. The full list of 22 checks is in [kdt-wayland-plan.md](kdt-wayland-plan.md), Phase 4. The rows not named here only need a look if something feels wrong.

**5. How things look**
1. Double-click a picture: the viewer opens about as fast as from Dolphin (BT-007).
2. Properties of a picture, a video and a folder: a sensible height, tabs when needed (BT-008, 046).
3. The Details pane, Settings → Performance, and the full names in the Settings list (BT-040, 045).
4. Unmounted drives are listed, and a click mounts one (BT-010).
5. Lower memory mode, after a restart: look for tearing while scrolling, and run the benchmark once.

**6. Only with a Dropbox account:** expand it in the sidebar: it stays open, and its folders are suggested in the address bar (BT-065).

## Review log

**Round 1, does it hold together?**
- Tiles that keep a grown width could flip between two sizes while the window narrows past several columns. Once dropped to base they now stay there until the size settles.
- A first version settled when a folder opened, so tiles would have grown 150 ms after every start. The first layout now fills the row directly.
- Reading and writing the held width as Compose state in the measure pass would make it measure again. It is a plain field; only `settledFor` is state.
- Scaling with a layer would have moved the bounds used by selection and drag and drop. The animation only draws.
- Two chats editing the same files would overwrite each other. The gate says who opens it, what is allowed before, and what to do if the first chat is gone.
- Showing unmounted drives between mounted ones shifts row numbers, which "Locate folder" uses. B3 corrects for it and a test covers it.
- Mounted drives were sorted by name and unmounted ones by `lsblk`, so mixing them alone would still make a drive jump. Both now use `lsblk`'s order.
- An exit animation for dialogs would mean keeping closed dialogs alive in every place that shows one. Only opening is animated.

**Round 2, what could break for the user?**
- Counting columns from the grown width would make files jump when the mouse is released. Columns come from base only, and a test guards it.
- Passing exactly the last settled width during a drag would make tiles jump to a slot for one frame. `settledFor` is cleared when a resize starts.
- Someone who turned animations off must not get this one. It has its own switch and follows the main one.
- With one column a tile is as wide as the window, as in the released version. The switch off avoids that.
- A drive could vanish from the sidebar if its neighbour's root isn't listed. Those drives are shown at the end.
- Roots and unmounted drives set in two steps would show a drive twice for a frame. B2 sets them together.
- 26 hand checks at once would not get done. They are in blocks, newest first.
- Old plans ask for the user's hands for numbers that the headless session can now measure. Those moved to Part E.
