# Plan: smooth 60 fps motion

Status: measured and reviewed in three rounds on 2026-12-17 (log in §12). Nothing is implemented yet. This plan replaces P5 ("Less recomposition, cheaper frames") of [performance-plan.md](performance-plan.md), whose startup work (P0–P4) is done.

**Goal:** no dropped frames at 60 Hz in any interaction: wheel and fast wheel scrolling, arrow keys, clicks, marquee selection, hover, context menus, folder changes, expanding the sidebar tree, opening and closing tabs, and resizing the window.

**The floor this plan aims for.** A frame misses its vblank for one of two reasons: Wayfinder's own work took too long, or the platform (XWayland, Hyprland, Mesa) presented it late. The target is zero misses of the first kind: every frame's UI-thread work fits the measured budget, at p99. The second kind is measured on its own, by a control run in which Wayfinder animates almost nothing (S0). Going below that floor needs a different presentation path (S16) or native Wayland (S21, blocked).

Line numbers refer to commit `7a9896d`. If a line has moved, search for the function named next to it.

---

## 0. For the implementer

Read first: `AGENTS.md`, `CONTRIBUTING.md` and `docs/workflows/` (`claude.md`, `clean_monolith.md`, `class_refactor.md`, `hardcut.md`).

**Rules**
- **Order:** work through §7 in order, one step at a time.
- **Each step:** run the bench (S0) unless the last "after" run is still valid; make the change; run `./gradlew :app:build`; run the bench again; fill in the tracker (§10); keep the step or revert it.
- **Git:** never run git commands that write. The user commits; suggested messages are in §10.
- **Code:** no new dependencies. New Kotlin files get the Apache header. Pure logic goes in `data/`, with unit tests.
- **Look and behaviour** stay exactly the same, unless a decision in §9 allows a change.
- **Hard cut:** when a step replaces something (for example `animatedHoverColor`), delete the old code in the same step. No fallback paths or flags, except the bench switches named in this plan.
- **Idle CPU stays at 0:** nothing may animate, loop on frames or poll while nothing changes.
- **Safety:** the bench never touches `~/.config/wayfinder`, Dolphin's settings or MIME defaults. It never runs `xdg-mime default …` and never makes Wayfinder the default file manager. Scripted clicks, drags and Enter keys happen only in the bench's own folders.

**Stop and ask the user, instead of improvising, when:**
- a step's Pass check fails twice, after one fix attempt;
- a change would alter look or behaviour and no decision covers it;
- an API this plan names doesn't exist with the stated signature;
- a re-enabled UI test fails for a reason unrelated to the step;
- S0 puts the frame budget below 8 ms, or the platform floor above 1 missed frame per second (the targets then need re-planning).

Each step lists: **Fixes**, **Risk**, **Needs**, **Files**, **Do**, **Don't**, **Verify**, **Pass** and **If it fails**.

---

## 1. How it was measured

A scratch harness started the installed jars on JBR 25.0.5.1 with a hook on the UI thread's event queue, and replayed the same input with `java.awt.Robot` on every run. Appendix A has the exact coordinates and timings.

| Phase | Input |
|---|---|
| wheel | 40 notches down, then up, one every 40 ms, pointer over the file pane |
| wheel-fast | 60 × 3 notches down, then up, one every 16 ms |
| hover | the pointer sweeps 4 lines across the file pane |
| menu | right-click, wait, Escape; 3 times |
| nav | Alt+Up, wait, Backspace; 3 times |
| sidebar | the pointer sweeps down the sidebar |
| keys | click a row, then 30 × Down and 30 × Up, one every 33 ms |
| click | 16 single clicks on rows, 600 ms apart (scratch folder only) |
| marquee | a rubber-band drag from the empty right edge (scratch folder only) |
| tabs | Ctrl+T, wait, Ctrl+W; 3 times |
| resize | `hyprctl` resize steps; it produced no frames, so resize isn't measured |

**What each run recorded**
- every frame interval, from Skiko's FPS logger;
- every UI-thread event over 1 ms;
- a 1 ms UI-thread stack sampler for events past 12 ms;
- JFR, and process CPU time per phase.

**Setup**
- **Folders:** `~/Downloads` in Grid (184 items, 86 images, size 200, hidden files shown), and a generated folder of 3,000 empty files in Details.
- **Machine:** Intel UHD 620, two 60 Hz monitors, Hyprland, Wayfinder running through XWayland.
- **Compositor side:** one run also recorded the window region with `wf-recorder`, to count missed vblanks as the compositor saw them.

**What review found wrong with the first version's measurements.** All numbers in this version are corrected.
1. **The miss formula.** The script counted `floor(interval / 16.7)` for every interval over 17.5 ms. A two-vblank interval counted as 2, and a jittery 18–25 ms interval (followed by a short one) counted as 1. The first version's text described the right rule, but the script didn't apply it. The corrected rule is `max(0, round(interval / 16.667) − 1)`. With it, app-side counts agree with the compositor for continuous motion: 6.4 vs 5.0 per second for wheel, 7.4 vs 6.9 for fast wheel. Some first-version numbers were 2–9 times too high.
2. **The window size wasn't pinned.** Early runs used a half-width window (949 × 1148), later runs full width (1908 × 1188). At full width, scrolling the grid misses about 4 times as many frames. Some first-version comparisons mixed the two sizes.
3. **A long event isn't always work.** With vsync on, `swapBuffers` blocks until the next vblank, which is the normal way to wait for it. An event with 4 ms of work and 12 ms of waiting looks long. Time in `swapBuffers` is waiting, not cost.
4. **The sampler printed only its top 12 methods per phase.** Native drawing is a handful of methods, while composition is spread over hundreds, so drawing's share in §2 is an upper bound.
5. **JFR timestamps were 0.5–3.8 s off the harness log**, so JFR-based attribution per phase is unreliable. Only the in-process sampler is used below.
6. **CPU percentages include profiler overhead** (JFR with deep stacks every 2 ms). Compare them only within one setup.
7. **No AOT cache.** An external harness can't use the installed AOT cache: JBR's own `java` sees a different `lib/modules` size, and `-javaagent` changes the module graph. These runs therefore had a cold JIT, which is why S0 builds the bench into the app.

---

## 2. Baseline (corrected, vsync on)

### Continuous motion: missed vblanks per second

| Scenario | Half width | Full width | Frame interval p95 (full) | Longest UI event |
|---|---|---|---|---|
| Grid, Downloads, wheel | 1.3 | 4.5–6.4 (compositor: 5.0) | 33–37 ms | 31–33 ms |
| Grid, Downloads, fast wheel | 0.9 | 5.6–7.4 (compositor: 6.9) | 24–32 ms | 82–165 ms |
| Details, 3,000 files, wheel | 0.8 | 0.0 | 20 ms | 17–73 ms |
| Details, 3,000 files, fast wheel | **21.4** | **26.1** | 117 ms | **120–138 ms** |
| Arrow keys, grid / Details | – | **16.0 / 15.9** | 40 / 33 ms | 51 / 25 ms; UI thread 70–73 % busy |
| Marquee drag, Details | – | 4.0 | 28 ms | 28 ms; UI thread 50 % busy |

### Discrete actions

Frames are sparse here, so the longest UI event is the measure.

| Action | Longest UI event | Notes |
|---|---|---|
| First context menu | **110–165 ms**, every run | classes loaded from the jar, then the first GPU use |
| Later context menus | ≤ 17 ms | |
| Folder change | **40–109 ms** | the first frame of the new folder |
| New tab, close tab | 64–74 ms | |
| Click on a row (Details) | 77 ms (median 3 ms) | |
| Sidebar hover sweep | 16–23 ms | UI thread 39–43 % busy, for hover alone |
| Grid hover sweep | 17–20 ms | UI thread 10–18 % busy |
| Resize | not measured | the harness phase didn't work |

**Other baseline facts**
- **Vsync off** (half width, same input): 0.0 missed frames per second for wheel and fast wheel. Frame work is 3.7 ms median and 8.6 ms p95 for wheel, 6.6 and 13.7 ms for fast wheel. CPU is 1.1–1.8 times higher, because it renders up to 250 fps.
- **Thumbnails made while scrolling** (cold cache): CPU went from 119 % to 212 %, and misses rose. That run wasn't recomputed with the corrected formula; the old formula gave 9.0 → 11.0.
- **GC** isn't a cause: young pauses are 1–6 ms and rare.

### Where the long frames go

From the 1 ms sampler, for events over 12 ms, top 12 methods per phase (see §1, points 3 and 4). "Composition and other" includes layer recording.

| Phase | Text layout | Skia drawing and GPU flush | Composition and other | Waiting in swap | Class loading |
|---|---|---|---|---|---|
| Details fast wheel | **63 %** | 0 % | 25 % | 10 % | – |
| Grid fast wheel | 18 % | 1 % | 15 % | 65 % | – |
| Arrow keys, Details / grid | 0 / 10 % | **48 / 53 %** | 24 / 19 % | 26 / 16 % | – |
| Folder change, Details / grid | 22 / 14 % | 20 / 17 % | 44 / 18 % | 14 / 48 % | – |
| Tabs, Details / grid | 21 / 4 % | 12 / 7 % | 26 / 7 % | 38 / 80 % | – |
| First context menu | 3–7 % | 7–8 % | 14–18 % | 42–60 % | **9–28 %** |
| Sidebar hover, marquee, click, Details wheel | ≤ 1 % | ≤ 12 % | ≤ 6 % | 81–95 % | – |

**What this shows**
- **Fast wheel in Details:** the rows that enter the view are composed and their text laid out inside the scroll frame, in the glide's `scrollBy` ([Gestures.kt:886](../app/src/main/kotlin/com/droid/wayfinder/ui/list/Gestures.kt#L886)). S5, S6 and S9 fix it.
- **Arrow keys:** each key recomposes the whole window (M3, M4), and the redraw that follows is expensive (M11). S4, S7 and S8 fix it.
- **First menu:** classes load from the jar, and the GPU draws its shapes for the first time. S14 fixes it.
- **Everything else:** the long events are mostly normal vsync waits, not work.

---

## 3. Findings

**M1. The frame budget under XWayland is unknown. The first version's "8 ms budget" is withdrawn.**
- **Why it's withdrawn:** the first version's evidence was that frames over 8 ms happen 5–9 times per second with vsync off, which matched 9 misses per second with vsync on. The 9 came from the faulty formula.
- **What the corrected numbers show** (half width, same input):

  | | Wheel | Fast wheel |
  |---|---|---|
  | Frames over 8 ms, vsync off | 9.7 per second | 33.3 per second |
  | Frames over 16.7 ms, vsync off | 1.1 per second | 1.8 per second |
  | Missed frames, vsync on | 1.3 per second | 0.9 per second |

  The miss rate matches frames over 16.7 ms, not frames over 8 ms. So at half width the budget is close to the full frame.
- **What is known:** vsync off removes the remaining misses (0.0 per second) at 1.1–1.8 times the CPU, so presentation pacing plays some part. Frames with more than 16 ms of work always miss. At full width, misses rise about fourfold for similar CPU work (M16), so the budget may be smaller there.
- **What happens next:** S0 measures the budget directly, by adding synthetic work to each frame, and measures the platform floor.

**M2. Native Wayland isn't possible yet.**
- **The runtime has it.** The bundled runtime is JetBrains Runtime 25.0.5.1 (provisioned by Gradle through foojay), and it includes `sun.awt.wl.WLToolkit`.
- **Two blockers.**
  - The jpackage launcher passes `-Dawt.toolkit.name=XToolkit` itself, so `JAVA_TOOL_OPTIONS` can't change the toolkit; the option has to go in the Gradle `jvmArgs`.
  - Decisively, Skiko 0.156.1 fails under WLToolkit with `IllegalStateException: Can't lock DrawingSurface`, with both OpenGL and software rendering.
- **When to recheck:** S21.

**M3. The whole app state reaches every region and every row.**
- **The fan-out:**
  - `AppRoot` collects `vm.state` ([AppRoot.kt:261](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/AppRoot.kt#L261)) and passes the whole `AppState` to `TitleBar`, `Toolbar`, `Sidebar`, `ContentCard`, `PreviewPane`, `QuickLook`, `CommandPalette` and `Dialogs`.
  - `EntryRow` and `GridCell` take both `s` and `tab` ([FileList.kt:986](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L986), [FileList.kt:1074](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L1074)), as do `MillerRow`, `TreeItem` and `MarkBadges(s, …)`.
- **Why it all recomposes:** the Compose compiler report (strong skipping on) marks `AppState` and `TabState` as runtime-stable, so composables compare them with `equals`. Any change (selection, focus, a toast, progress) makes them unequal, so every region and every visible row recomposes.
- **Correction to the first version:** the comparison is usually cheap, because `equals` stops at the first field that differs. It walks every entry only when an equal listing arrives as a new list, for example on a refresh; then each visible row compares the whole list.
- **Evidence:** arrow keys keep the UI thread 70 % busy, and long frames contain `Toolbar` lambdas and `FileEntry.equals < TabState.equals < EntryRow`.

**M4. Every selection change sorts the folder again.**
- `TabState.visible()` ([TabState.kt:41](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/TabState.kt#L41)) filters and sorts on every call, and has 44 callers outside `TabState`.
- `moveFocus`, `clicked`, `selectAll`, `invertSelection` and `selectedEntries` each call it, then `.map { it.path }` and `indexOf`.
- The toolbar runs it again on each selection change (`remember(…, tab.selection, …)`, [Toolbar.kt:209](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/Toolbar.kt#L209)), and so do the status bar and the drag checks in `entryInteractions`.
- So one arrow key in a 3,000-file folder costs at least four filters and sorts, plus several 3,000-element lists.
- `naturalCompare` ([Sorting.kt:12](../app/src/main/kotlin/com/droid/wayfinder/data/browse/Sorting.kt#L12)) allocates two substrings for every run of digits, on every comparison. Sorting by Type builds two `typeLabel` strings per comparison ([Models.kt:218](../app/src/main/kotlin/com/droid/wayfinder/data/browse/Models.kt#L218)).
- A new listing is sorted on the UI thread ([FileList.kt:212](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L212)).

**M5. A row costs too much to compose, and it's composed too often.**
- **The cost, each time a row composes:**
  - `formatDate` ([FileIcons.kt:134](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileIcons.kt#L134)) creates two `Calendar`s and an ICU date format; `DateFormatSymbols` and `GregorianCalendar` appear in the samples.
  - `formatSize` creates `NumberFormat`s.
  - `typeLabel`, `kind` and `extension` are recomputed on every access.
  - `visibleColumnsForWidth` runs once per row.
  - A Details row lays out up to six `Text`s.
  - The row's modifiers come from `@Composable` or `composed {}` factories: `entryInteractions` ([FileList.kt:866](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L866)), `mouseGestures` ([Gestures.kt:131](../app/src/main/kotlin/com/droid/wayfinder/ui/list/Gestures.kt#L131)), `keyboardFocusableItem` ([FocusCoordinator.kt:168](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/FocusCoordinator.kt#L168)) and `focusRing` ([FocusCoordinator.kt:146](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/FocusCoordinator.kt#L146)).
- **The frequency:** because of M3 and M8, this happens on every state change and every hover frame, not only when a row appears.

**M6. Lazy-list prefetch never runs on desktop.**
- **Why:** Compose Desktop 1.13 provides `NoOpPlatformPrefetchScheduler` through `LocalPlatformPrefetchScheduler`. Foundation's `rememberDefaultPrefetchScheduler` uses whatever that local holds, so neither the classic prefetch nor the default cache window does anything.
- **Effect:** every row that enters the view is composed, measured and laid out inside the scroll frame. In fast wheel in Details, 63 % of long-frame samples are text layout inside the glide's `scrollBy` ([Gestures.kt:886](../app/src/main/kotlin/com/droid/wayfinder/ui/list/Gestures.kt#L886)).

**M7. The wheel glide has no speed limit, and it amplifies hiccups.**
- `wheelScroll` ([Gestures.kt:854](../app/src/main/kotlin/com/droid/wayfinder/ui/list/Gestures.kt#L854)) moves `pending × (1 − e^(−dt / 40 ms))` each frame, which is 34 % of the remaining distance at 16.7 ms.
- After a late 33 ms frame it moves 56 %, which brings even more new rows into the next frame: a feedback loop.
- Fast wheel input can pull a viewport or more of new rows into a single frame.

**M8. Animated values are read during composition.**
- **Hover:** `animatedHoverColor` ([Motion.kt:42](../app/src/main/kotlin/com/droid/wayfinder/ui/Motion.kt#L42)) is used in 10 places:
  - `EntryRow`, `GridCell`, `MillerRow`;
  - `HeaderAction`, and `SidebarItem` (which the tree also uses);
  - the menu rows ([ContextMenus.kt:327](../app/src/main/kotlin/com/droid/wayfinder/ui/list/ContextMenus.kt#L327));
  - the tab, add and close buttons ([TitleBar.kt:319](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/TitleBar.kt#L319), [:398](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/TitleBar.kt#L398), [:748](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/TitleBar.kt#L748)).

  Every frame of a 60–110 ms fade recomposes the element; a sidebar sweep keeps the UI thread about 40 % busy.
- **Tab width:** `animateDpAsState(...).value` ([TitleBar.kt:167](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/TitleBar.kt#L167)) recomposes the whole tab strip on every frame.
- **Also:**
  - the sidebar chevron (`animateFloatAsState`, [Sidebar.kt:848](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/Sidebar.kt#L848));
  - the scrollbar alpha ([AdaptiveHelpers.kt:439](../app/src/main/kotlin/com/droid/wayfinder/ui/AdaptiveHelpers.kt#L439), [:528](../app/src/main/kotlin/com/droid/wayfinder/ui/AdaptiveHelpers.kt#L528)).

**M9. Position callbacks run on every scroll frame.** `entryInteractions` records each row's bounds with `onGloballyPositioned` ([FileList.kt:903](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L903)), and Details rows add three more ([FileList.kt:1016-1040](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L1016-L1040)). At full width that is about 160 callbacks per frame. Each one computes `boundsInRoot` and writes to a `HashMap`, and `HashMap.putVal` appears in the fast-wheel samples.

**M10. The scrollbar recomposes on every scroll frame.**
- `VerticalScrollbarTrack` keys a `LaunchedEffect` on `offsetFraction` ([AdaptiveHelpers.kt:518](../app/src/main/kotlin/com/droid/wayfinder/ui/AdaptiveHelpers.kt#L518)), so it relaunches every frame.
- It computes the thumb offset in composition (:536).
- The horizontal scrollbar does the same (:428).

**M11. An arrow key recomposes everything, and the redraw that follows is expensive.**
- **The numbers:** 16 misses per second, with the UI thread 70–73 % busy. Long frames split between Skia drawing and GPU flush (48–53 %) and composition.
- **Why the redraw is expensive:** Skiko redraws the whole window on every frame, with no partial updates. Each row that recomposes also records its layer again; every row has its own layer, from `clip(shape)`.
- **What fixes it:** fixing M3 and M4 shrinks both the recomposition and the re-recording. What remains is the cost of drawing the scene (M16).

**M12. First use stalls.**
- **The stall:** the first context menu blocks for 110–165 ms. The samples show `Inflater` and `defineClass` inside `MenuHost`'s measure ([ContextMenus.kt:761-771](../app/src/main/kotlin/com/droid/wayfinder/ui/list/ContextMenus.kt#L761-L771)), then the first GPU use.
- **Why the AOT cache doesn't help:** the training run ([Training.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/benchmark/Training.kt)) never opens a menu, scrolls, hovers, changes folder, expands the tree, switches tabs or drags a marquee.

**M13. Correction: animations don't lose time on the heavy frame.**
- **What the first version claimed:** its M10 said the folder fade loses its first third on the heavy frame.
- **Why that's wrong:** `Animatable.animateTo` takes its start time from the first frame after it launches, so a slow frame before it costs no animation time. The real cost is the slow frame itself (40–109 ms), which S4 to S8 shrink.
- **What follows:** the first version's S7, "start animations one frame later", is dropped.

**M14. Thumbnail decoding competes with the UI thread, and finished thumbnails arrive in bursts.**
- **Decoding:** thumbnails are decoded on `max(2, cores / 2)` = 4 threads of `Dispatchers.IO` ([ThumbnailLoader.kt:50-56](../app/src/main/kotlin/com/droid/wayfinder/ui/list/ThumbnailLoader.kt#L50-L56)), at normal priority. `Thread.setPriority` does nothing on Linux without root.
- **Arrival:** each finished thumbnail sets `loaded` ([Thumbnails.kt:61](../app/src/main/kotlin/com/droid/wayfinder/ui/list/Thumbnails.kt#L61), [:71](../app/src/main/kotlin/com/droid/wayfinder/ui/list/Thumbnails.kt#L71)). That recomposes its cell, and the first draw uploads a texture. Several can land in one frame.

**M15. A resize recomposes everything on every frame.** Not measured yet; the harness phase didn't work.
- `BoxWithConstraints`, which works through subcomposition, wraps `FolderView` ([FileList.kt:241](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L241)), `EntryList`, `StatusBar` and the tab strip.
- `FolderView` writes the pane width into `AppState` on every pixel of a resize (`vm.setActiveDetailsViewport`, [FileList.kt:249-253](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L249-L253)), so M3 then recomposes everything.

**M16. Every frame draws the whole scene again.**
- **Every frame redraws the full window.**
- **Layers and clips:** each row has its own layer and rounded clip (`clip(shape)`), and grid cells have two nested rounded clips.
- **Offscreen drawing:** a layer with alpha below 1 is drawn offscreen.
  - The folder fade does this for the whole pane on every frame of the fade ([FileList.kt:243](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L243), default compositing).
  - Cut rows do it through `alpha(0.5f)`.
- **Evidence:** full width misses about 4 times as many frames as half width when scrolling the grid, for similar CPU work per frame. That points at GPU or presentation cost.
- **Not measured directly yet:** S0 adds an optional GPU timing probe.

---

## 4. Lazy loading, repaint boundaries, repaints and rebuilds

Where Wayfinder stands on each standard practice, and which step acts on it.

| Practice | Today | Step |
|---|---|---|
| Lazy lists with stable keys | Yes: `items(entries, key = { it.path })` | – |
| `contentType` for list items | Not needed. Every row has the same structure, so the default single type already lets Compose reuse item compositions. Adding it would change nothing. | – |
| Prefetch and cache window (composing rows before they're needed) | Broken on desktop (M6) | S6 |
| Lazy loading of data | **Lazy:** thumbnails (Coil plus the freedesktop cache) and tree children (on expand). Dialogs, palette, preview and Quick Look are composed only while open. **Whole folders:** listings load in one go, which is fine at 3,000 entries; incremental listing for 50,000+ is out of scope. | S12 (thumbnails) |
| Repaint boundaries (layers) | Rows already have one each, through `clip(shape)`; regions don't. In Compose a layer only saves re-recording. Skiko still draws every layer on every frame, and each extra layer costs a little on every frame. So layers go only where S0 shows re-recording costs time. | S13 |
| Unnecessary repaints | Hover, tab width, chevron and scrollbar repaint through recomposition. Every frame repaints the whole window (a Skiko limit). | S1–S3, S13 |
| Unnecessary rebuilds (recompositions) | Every state change rebuilds every region and every visible row (M3). Every hover frame rebuilds the hovered element (M8). Every selection change sorts again (M4). | S1–S8 |
| Stable, narrow parameters | No | S7, S8 |
| `Modifier.Node` rather than `composed {}` | No: four hot modifiers | S11 |
| No allocation or formatter creation during composition | No (M5) | S4, S5 |
| Precompiled hot paths (the AOT cache plays the part of an Android baseline profile) | Startup paths only | S14 |
| Warming up the GPU before first use | No | S14 |
| Background work can't starve the UI thread | No (M14) | S12 |
| A repeatable bench with budgets and recomposition counts | Scratch harness only | S0 |

---

## 5. Beyond standard practice

These go further than Compose apps normally do.
1. **A between-frames prefetch scheduler for Compose Desktop (S6).**
   - Desktop ships a scheduler that does nothing. Ours runs prefetch work between frames, in slices of at most 3 ms, and only while the UI thread has nothing else queued.
   - Rows are composed and their text laid out before they scroll into view.
   - The compiler report shows pausable composition is on, so a slice can stop partway through a row where the runtime supports it.
2. **Frame-budget calibration and a platform-floor control run (S0).** The bench adds N ms of synthetic work to each frame to find the real budget. It also animates an almost empty frame to measure the misses that XWayland and Hyprland cause on their own. Targets then come from measurement.
3. **Recomposition counts per composable, without changing any composable (S0).**
   - The compiled composables already emit trace markers.
   - In bench mode, a `CompositionTracer` installed with `Composer.setTracer` counts how often each one recomposes, phase by phase.
4. **Hover, focus and selection that only redraw (S1, then S17).**
   - Highlights are drawn by `Modifier.Node`s that read their animation only while drawing.
   - In S17, row text colour goes through `BasicText`'s `ColorProducer`, so moving the selection redraws two rows and recomposes none.
5. **Background threads that can't take CPU from the UI thread (S12, D4).**
   - Thumbnail decode threads move themselves to Linux `SCHED_IDLE` through the JDK's own FFM API (`java.lang.foreign`, no dependency), so they only get CPU time that no other thread wants.
   - The JVM has no other way to do this.
6. **Glide-aware prefetch (S18, research).** The wheel glide knows exactly how far it will travel. A custom prefetch strategy composes exactly the rows the glide will reveal, instead of guessing from speed.
7. **Recomposition budgets as tests (S1, S7).** UI tests assert, for example, that a hover fade recomposes 0 rows, and that an arrow key recomposes at most 2 rows.

---

## 6. Not doing, and why

- **Starting animations one frame after the heavy frame** (first version's S7): it doesn't help (see M13).
- **`softWrap = false` on row text** (first version's S4): its effect was never measured, and it can change where the ellipsis falls.
- **`@Immutable` on `FileEntry`** (first version's S3): the compiler already infers `FileEntry` as stable.
- **`contentType`:** see §4.
- **`vblank_mode=0`:** Skiko still limits frames, and the result was no better at the same window size. It was first judged worse only because it was compared with a half-width run.
- **`skiko.vsync.framelimit.fallback.enabled=false` and `mesa_glthread=true`:** no effect.
- **An external harness (`-javaagent` or a reflection launcher):** it can't use the installed AOT cache.
- **`Thread.setPriority`:** ignored on Linux without root.

---

## 7. Steps

Order: S0 → S1 → S2 → S3 → S4 → S5 → S6 → S7 → S8 → S9 → S10 → S11 → S12 → S13 → S14 → S15 → S16. The research steps S17–S20 happen only if the user says so. S21 stays blocked.

### Phase A: measure

#### S0. Motion bench inside the app

**Fixes:** the measurement problems listed in §1. **Risk:** L. **Needs:** nothing.

**Files**
- New `app/src/main/kotlin/com/droid/wayfinder/ui/MotionBench.kt`.
- `Main.kt`: start the bench the same way the AOT training hook starts `runAotTraining`.
- `platform/Trace.kt`: the event log.
- New `packaging/bench-motion.sh`, `packaging/motion/report.py` and `packaging/compose-reports.gradle`.

**Do**
1. **Trigger.**
   - Pass `-Dwayfinder.bench=motion` through `JAVA_TOOL_OPTIONS` to the installed launcher (`~/.local/opt/wayfinder/bin/wayfinder`), so the runtime and AOT cache are exactly what the user runs. `-D` options don't disturb the AOT cache; `packaging/bench.sh` does the same.
   - The script also passes `-Dskiko.fps.enabled=true -Dskiko.fps.longFrames.show=true -Dskiko.fps.longFrames.millis=1`, which makes Skiko print `<ms> Long frame <interval> ms` for every frame.
   - It also passes throwaway `-Dwayfinder.configDir`, `-Dwayfinder.cacheDir` and `-Dwayfinder.dataDir` under `$BENCH_DIR`, as `packaging/bench.sh` does. `$BENCH_DIR` defaults to `${XDG_RUNTIME_DIR:-/tmp}/wayfinder-bench`.
2. **Folders.** On first use the bench generates its own folders under `$BENCH_DIR/folders`:
   - `big`: 3,000 empty files, `file0001.txt` to `file3000.txt`, plus two subfolders.
   - `images`: 120 JPEGs of 2000 × 1500, drawn with `BufferedImage` and written with `ImageIO` on a background thread.

   The thumbnail cache lives under the throwaway `cacheDir`; `COLD=1` empties it first. The bench never clicks, drags or presses Enter in any other folder.
3. **Driver.**
   - A `java.awt.Robot` on its own thread, never the UI thread. It replays the phases of §1 with the coordinates and timings in Appendix A.
   - It switches folders and view modes with the same view-model calls the UI uses.
   - It adds a **tree** phase: expand and collapse a sidebar folder (`big` has subfolders) 3 times, 700 ms apart, through the view-model call that the chevron's toggle uses.
4. **Window.**
   - Before the phases, the bench pins its window. Under Hyprland it runs `hyprctl` through `ProcessBuilder`, always addressing its own window by `address:`, found from `hyprctl clients -j` and its own process id:
     - `dispatch setfloating address:<addr>`
     - `dispatch resizewindowpixel exact <W> <H>,address:<addr>`
     - `dispatch movewindowpixel exact <X> <Y>,address:<addr>`
   - Sizes: **FULL** 1908 × 1188 and **HALF** 949 × 1148.
   - Check the result with `hyprctl clients -j`. If the size didn't change, print an error and stop; a run with an unknown size is useless.
   - The resize phase steps the width between FULL and HALF, 12 px every 16 ms.
   - The scratch harness's attempt used the `pid:` selector and produced no frames, so try the commands by hand first.
   - Never use `hyprctl keyword` (that's D3).
5. **Event log** (bench mode only).
   - Log every UI event over 1 ms as `edt: <µs since start> <µs duration> <event class>`.
   - Log once: `clock <nanoTime ms> <uptime ms>`.
   - Per phase: `drive: <phase> start|end <uptime ms>`, and `cpu: <phase> start|end <process CPU ms>` (from `OperatingSystemMXBean.getProcessCpuTime`).
   - Also run a 1 ms UI-thread stack sampler. It records every sample taken while the current event has run past 12 ms, with the leaf method and the first app frames. Keep every sample; don't cut to a top 12.
6. **Recomposition counts** (bench mode only).
   - Install a `CompositionTracer` with `Composer.setTracer(...)`, opting in to `InternalComposeTracingApi`.
   - `isTraceInProgress()` returns true. `traceEventStart(key, dirty1, dirty2, info)` counts by `info.substringBefore(" (")`, for example `com.droid.wayfinder.ui.EntryRow`.
   - Print the counts per phase.
   - Checked in review: the app's compiled composables already call `traceEventStart`; `FileListKt` has 33 such calls.
7. **State-change log** (bench mode only).
   - On each `vm.state` emission, print the names of the `AppState` fields that changed. Compare the old and new instances field by field, with Java reflection on `AppState::class.java.declaredFields`; don't add kotlin-reflect.
   - This finds unexpected updates. In the scratch runs, file rows recomposed during the sidebar hover phase (`formatDate < EntryRow` in the samples), and the cause isn't known.
8. **Floor and calibration phases.**
   - **floor:** a 4 × 4 px box, added by the bench at the window centre, moves 1 px per frame for 10 s. Its misses are the platform floor.
   - **burn-N:** the same box, but its draw spins for N ms each frame, for N = 2, 4 and so on up to 16. The budget is the largest N with at most floor + 0.5 misses per second.
9. **Report** (`packaging/motion/report.py`). For each phase it prints:
   - frames, and frame interval p50, p95 and p99;
   - misses per second, using `max(0, round(interval / 16.667) − 1)`;
   - UI busy % (this includes waiting in swap);
   - events over 8 ms and over 16 ms, and the longest event;
   - CPU %;
   - a breakdown of the sampled long frames into these categories:
     - waiting in swap;
     - Skia drawing and flush (`_nDrawPicture`, `DirectContext_nFlushDefault`);
     - text layout (`Paragraph*`);
     - recording (`RenderNode_n*`, `PictureRecorder*`);
     - class loading;
     - other;
   - recomposition counts.

   Appendix A has the line formats and definitions.
10. **Optional switches.**
    - **`CAPTURE=1`:** records a 320 × 320 region at the window centre with `wf-recorder` (x264 ultrafast, crf 40), reads the presentation timestamps with `ffprobe`, deletes the video, and prints compositor-side misses per phase. `wf-recorder` only emits a frame when the region changes, so this is valid only for continuous phases: wheel, fast wheel, keys, floor and burn.
    - **`GPU=1`:** sets `INTEL_MEASURE=frame,file=$BENCH_DIR/gpu.csv`, Mesa's Intel GPU timing, which needs no root. If the file stays empty, the driver doesn't support it; note that in the tracker.
    - **`PERF=1`:** only with D7.
11. **Compiler stability report.** Add `packaging/compose-reports.gradle`, run on demand. The approach was checked in review: setting `composeCompiler { reportsDestination }` from an init script was silently ignored, so it passes the plugin options directly.
    ```groovy
    // Compose compiler stability reports. Run: ./gradlew :app:compileKotlin --init-script packaging/compose-reports.gradle
    allprojects {
        def out = layout.buildDirectory.dir('compose-reports').get().asFile.path
        tasks.matching { it.name == 'compileKotlin' }.configureEach { t ->
            t.compilerOptions.freeCompilerArgs.addAll([
                '-P', "plugin:androidx.compose.compiler.plugins.kotlin:reportsDestination=$out",
                '-P', "plugin:androidx.compose.compiler.plugins.kotlin:metricsDestination=$out",
            ])
        }
    }
    ```

**Don't**
- run the bench against the user's own configuration;
- click or drag outside `$BENCH_DIR/folders`;
- float or resize any window but the bench's own;
- leave the bench running;
- compare runs with different window sizes.

**Verify**
- Two runs of each scenario in a row agree within ±1 missed frame per second and ±10 % in p95.
- Every phase produces frames, including resize, floor and burn.
- The AOT cache was used: the launcher prints no AOT mismatch warning.

**Pass:** the tracker has baseline v2 rows for FULL and HALF, the floor, the budget and, with `CAPTURE=1`, compositor-side numbers.

**If it fails:** if `resizewindowpixel` doesn't work, try `focuswindow address:<addr>` followed by `resizeactive exact <W> <H>`. If that fails too, drop the resize phase and ask.

### Phase B: no recomposition on animation frames

#### S1. Hover highlight drawn, not recomposed

**Fixes:** M8 (hover). **Risk:** L. **Needs:** S0.

**Files:** `ui/Motion.kt`; the 10 call sites listed in M8; `test/.../ui/MotionHoverTest.kt`.

**Do**
1. **Add `Modifier.hoverHighlight` to Motion.kt and delete `animatedHoverColor`.** Delete `hoverStart` and `hoverGoal` too, with their tests, if nothing else uses them.
   ```kotlin
   /**
    * Hover highlight behind the content: [color] fades in while the pointer is over the element and [enabled] is
    * true, and fades out otherwise. The fade is read only while drawing, so it never recomposes. Immediate when hover
    * animations are off.
    */
   fun Modifier.hoverHighlight(color: Color, shape: Shape, enabled: Boolean = true): Modifier =
       this then HoverHighlightElement(color, shape, enabled)

   private data class HoverHighlightElement(val color: Color, val shape: Shape, val enabled: Boolean) :
       ModifierNodeElement<HoverHighlightNode>() {
       override fun create() = HoverHighlightNode(color, shape, enabled)
       override fun update(node: HoverHighlightNode) = node.update(color, shape, enabled)
   }

   private class HoverHighlightNode(private var color: Color, private var shape: Shape, private var enabled: Boolean) :
       Modifier.Node(), PointerInputModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {
       private val alpha = mutableFloatStateOf(0f)
       private var hovered = false
       private var fade: Job? = null
       private var outline: Outline? = null
       private var outlineSize = Size.Unspecified
       private var outlineDirection = LayoutDirection.Ltr

       fun update(color: Color, shape: Shape, enabled: Boolean) {
           if (shape != this.shape) outline = null
           if (color != this.color || shape != this.shape) invalidateDraw()
           this.color = color
           this.shape = shape
           if (enabled != this.enabled) {
               this.enabled = enabled
               retarget()
           }
       }

       override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
           if (pass != PointerEventPass.Main) return
           when (pointerEvent.type) {
               PointerEventType.Enter -> { hovered = true; retarget() }
               PointerEventType.Exit -> { hovered = false; retarget() }
           }
       }

       override fun onCancelPointerInput() {
           hovered = false
           retarget()
       }

       // A lazy list reuses this node for another item: start that item without a highlight.
       override fun onReset() {
           hovered = false
           fade?.cancel()
           alpha.floatValue = 0f
       }

       private fun retarget() {
           val target = if (hovered && enabled) 1f else 0f
           fade?.cancel()
           if (!isAttached || !currentValueOf(LocalUiPrefs).animates(AnimationKind.Hover)) {
               alpha.floatValue = target
               return
           }
           val ms = if (target == 0f) HOVER_OUT_MS else HOVER_IN_MS
           fade = coroutineScope.launch {
               animate(alpha.floatValue, target, animationSpec = tween(ms, easing = LinearOutSlowInEasing)) { value, _ ->
                   alpha.floatValue = value
               }
           }
       }

       override fun ContentDrawScope.draw() {
           val a = alpha.floatValue
           if (a > 0f) {
               if (outline == null || outlineSize != size || outlineDirection != layoutDirection) {
                   outline = shape.createOutline(size, layoutDirection, this)
                   outlineSize = size
                   outlineDirection = layoutDirection
               }
               drawOutline(outline!!, color, alpha = a)
           }
           drawContent()
       }
   }
   ```
   Imports:
   - `androidx.compose.animation.core.animate`;
   - from `androidx.compose.ui.node`: `ModifierNodeElement`, `PointerInputModifierNode`, `DrawModifierNode`, `CompositionLocalConsumerModifierNode`, `currentValueOf`, `invalidateDraw`;
   - `androidx.compose.ui.graphics.drawOutline`;
   - `kotlinx.coroutines.Job` and `kotlinx.coroutines.launch`.
2. **Call sites.** At each site, put `.hoverHighlight(hoverColor, shape, enabled = …)` exactly where `.background(hoverBg)` (or its equivalent) was, so the drawing order stays the same.
   - For rows and cells, `enabled = bg == Color.Transparent` (not selected and not a drop target), and the colour is `cs.onSurface.copy(alpha = 0.06f)`.
   - Remove `hoverable(hover)`, the `MutableInteractionSource` and `collectIsHoveredAsState()` only where nothing else reads them. For example, keep them where hover shows a close button.
3. **Test.** Replace the `hoverStart`/`hoverGoal` tests with a Compose UI test:
   - render a box with `hoverHighlight` and a `SideEffect` counter;
   - move the mouse in with `performMouseInput { enter() }`;
   - advance `mainClock` by 30 ms, then by 200 ms;
   - assert the counter didn't change.

**Don't:** change colours, shapes or timings (60 ms in, 110 ms out, `LinearOutSlowInEasing`); add a `@Composable` modifier factory.

**Verify:** the bench's hover and sidebar phases, and their recomposition counts.

**Pass**
- A hover fade recomposes 0 rows, cells or sidebar items.
- A sidebar sweep keeps the UI thread at most 15 % busy (from about 40 %).
- Hover looks the same, with animations on and off (manual check).

**If it fails:** if Enter and Exit don't arrive because a child consumes them:
- give the node a `MutableInteractionSource` parameter;
- pass that source to `hoverable(...)` at the call site;
- collect `HoverInteraction`s in the node's `coroutineScope`.

This is still draw-only.

#### S2. Other animated values out of composition

**Fixes:** the rest of M8. **Risk:** L. **Needs:** S0.

**Files:** `TitleBar.kt` (:167, :215, :262 and the tab item that takes `width`), `Sidebar.kt` (:848), `AdaptiveHelpers.kt` (:439, :528).

**Do**
- **Tab width:** keep the `State` (`val tabW = animateDpAsState(...)`) and pass `width: () -> Dp` to the tab items. Apply the width in a `layout {}`:
  ```kotlin
  Modifier.layout { measurable, constraints ->
      val w = width().roundToPx()
      val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
      layout(w, placeable.height) { placeable.place(0, 0) }
  }
  ```
  - Where pixel arithmetic needs the width (drag handling, `tabWidthPx`), call `width()` inside the handler or lambda, not during composition.
  - `remember { tabW }` at :215 becomes `remember { tabW.value }`, read once when the closing tab is created.
- **Chevron:** keep `val turn = animateFloatAsState(...)` and use `Modifier.graphicsLayer { rotationZ = turn.value }` in place of `rotate(...)`.
- **Scrollbar alpha:** keep the `State`, and read it in `graphicsLayer { alpha = a.value }` or in the thumb's draw.
- **The rest:** search `ui/` for `by animate.*AsState`, and for `Animatable` values read during composition. Convert those that animate while on screen, and list them in the tracker.

**Pass**
- During tab open and close, the tab strip recomposes at most twice per animation (start and end), not on every frame.
- The same holds for a tree item while its chevron turns.
- After first use, no event in the tabs or tree phases takes more than 16 ms.

#### S3. Scrollbar without recomposition

**Fixes:** M10. **Risk:** L. **Needs:** S0.

**Files:** `AdaptiveHelpers.kt`:
- `VerticalScrollbar` (~245) and the other callers (~300–350);
- `VerticalScrollbarTrack` (501);
- the horizontal scrollbar (~420).

**Do**
1. `VerticalScrollbarTrack` takes `metrics: () -> ScrollbarMetrics` and `isScrollInProgress: () -> Boolean`. Callers pass `{ metrics.value }` from their existing `derivedStateOf`. Keep the `State` itself (`val metrics = remember(state) { derivedStateOf { … } }`), not a `by` delegate.
2. During composition, read only values that rarely change, through `derivedStateOf`: `val visible by remember { derivedStateOf { metrics().visible } }` and `val scrolling by remember { derivedStateOf { isScrollInProgress() } }`. Key the activity effect on `scrolling` only:
   ```kotlin
   LaunchedEffect(scrolling) {
       if (scrolling) recentlyScrolled = true
       else if (recentlyScrolled) { delay(1_200L); recentlyScrolled = false }
   }
   ```
3. Compute the thumb's height and offset inside the thumb's `layout {}`, or `offset {}` plus `layout {}`. Use `metrics()`, the track height and `dragFraction`. Gesture handlers call `metrics()` when they run.
4. Do the same for the horizontal scrollbar: key its effect on `isScrollInProgress` only, and read `state.value` during layout.

**Rule:** nothing derived from `offsetFraction` may be read during composition.

**Pass:** in the wheel phases, the scrollbar composables recompose at most twice per gesture (start and end).

### Phase C: cheap state changes

#### S4. Sorted entries computed once per listing

**Fixes:** M4. **Risk:** L–M. **Needs:** S0.

**Files**
- `data/browse/Sorting.kt` and `data/browse/Models.kt`.
- New `data/browse/VisibleEntries.kt`, with `test/.../data/VisibleEntriesTest.kt`.
- `ui/browser/TabState.kt`.
- `ui/browser/BrowserViewModel.kt` (priming).
- `ui/list/FileList.kt` (status bar).

**Do**
1. **`naturalCompare` without allocation, and with the same ordering.** Keep the old code in the test as `naturalCompareReference`. Assert that both give the same sign on 10,000 random names, mixing letters, ASCII and non-ASCII digits, leading zeros and empty strings.
   ```kotlin
   fun naturalCompare(a: String, b: String): Int {
       var i = 0
       var j = 0
       while (i < a.length && j < b.length) {
           val ca = a[i]
           val cb = b[j]
           if (ca.isDigit() && cb.isDigit()) {
               // Skip leading zeros: the longer run of digits is then the bigger number, and equal lengths compare digit by digit.
               var si = i
               while (si < a.length && a[si] == '0') si++
               var sj = j
               while (sj < b.length && b[sj] == '0') sj++
               var ei = si
               while (ei < a.length && a[ei].isDigit()) ei++
               var ej = sj
               while (ej < b.length && b[ej].isDigit()) ej++
               if (ei - si != ej - sj) return (ei - si).compareTo(ej - sj)
               for (k in 0 until ei - si) {
                   val c = a[si + k].compareTo(b[sj + k])
                   if (c != 0) return c
               }
               i = ei
               j = ej
           } else {
               val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
               if (c != 0) return c
               i++
               j++
           }
       }
       return (a.length - i).compareTo(b.length - j)
   }
   ```
2. **Derived `FileEntry` values computed once.**
   - In `Models.kt`, turn `extension`, `kind` and `typeLabel` from getters into properties in the class body, initialised at construction.
   - Declare them in that order, with the same expressions.
   - Body properties aren't part of `equals`, `hashCode` or `copy`, so behaviour doesn't change.
   - Check that `FileKind.fromName` is pure.
3. **The memo (`data/browse/VisibleEntries.kt`):**
   ```kotlin
   /** A filtered, sorted listing and each path's position in it. Immutable. */
   class VisibleEntries(val entries: List<FileEntry>) {
       val paths: List<String> = entries.map { it.path }
       private val positions = HashMap<String, Int>(entries.size * 2).apply { entries.forEachIndexed { i, e -> put(e.path, i) } }
       fun indexOf(path: String?): Int = if (path == null) -1 else positions[path] ?: -1
   }

   /** What a [VisibleEntries] was computed from. Lists and marks are compared by identity: they are never mutated. */
   class VisibleKey(
       val base: List<FileEntry>, val sortKey: SortKey, val ascending: Boolean, val showHidden: Boolean,
       val recentsFilter: RecentsFilter?, val recentsNow: Long, val marks: Marks?,
   ) {
       fun sameAs(o: VisibleKey) = base === o.base && sortKey == o.sortKey && ascending == o.ascending &&
           showHidden == o.showHidden && recentsFilter == o.recentsFilter && recentsNow == o.recentsNow && marks === o.marks
   }

   /** The last few results, so selection and focus changes don't sort again. Thread-safe. */
   object VisibleEntriesMemo {
       private const val SLOTS = 8
       private val slots = ArrayDeque<Pair<VisibleKey, VisibleEntries>>(SLOTS)

       @Synchronized fun get(key: VisibleKey): VisibleEntries? = slots.firstOrNull { it.first.sameAs(key) }?.second

       @Synchronized fun put(key: VisibleKey, value: VisibleEntries) {
           slots.removeAll { it.first.sameAs(key) }
           slots.addFirst(key to value)
           while (slots.size > SLOTS) slots.removeLast()
       }
   }
   ```
4. **In `TabState`:**
   ```kotlin
   fun visibleEntries(showHidden: Boolean, now: Long = recentsNowMs): VisibleEntries {
       val recents = searchResults == null && path == FsPath.RECENTS_ROOT
       val base = searchResults ?: entries
       val effectiveNow = when {
           !recents -> 0L
           now != 0L -> now
           else -> entries.maxOfOrNull { it.modified } ?: 0L
       }
       val key = VisibleKey(
           base, sortKey, sortAsc, showHidden, recentsFilter.takeIf { recents }, effectiveNow,
           TagIndex.marks.takeIf { sortKey == SortKey.Tags },
       )
       VisibleEntriesMemo.get(key)?.let { return it }
       val filtered = if (recents) base.filter { recentsFilter.matches(it, effectiveNow) } else base
       return VisibleEntries(sortEntries(filtered.filter { showHidden || !it.isHidden }, sortKey, sortAsc))
           .also { VisibleEntriesMemo.put(key, it) }
   }

   fun visible(showHidden: Boolean, now: Long = recentsNowMs): List<FileEntry> = visibleEntries(showHidden, now).entries
   ```
   `TagIndex.marks` is a `@Volatile var` holding an immutable `Marks` that's replaced on every change ([Marks.kt:81](../app/src/main/kotlin/com/droid/wayfinder/data/browse/Marks.kt#L81)), so comparing it by identity is safe.
5. **Rewrite the selection functions on top of `visibleEntries()`.**
   - `clicked`, `moveFocus`, `selectAll`, `invertSelection` and `selectedEntries` use `.paths`, and `.indexOf(path)` in place of `.map { it.path }` and `indexOf`.
   - With a small selection (`selection.size * 8 < entries.size`), `selectedEntries` maps the selected paths to their positions, sorts the positions and returns those entries. Otherwise it filters as it does now.
6. **Prime off the UI thread.** `BrowserViewModel` builds a `TabState` with a new listing, a new sort or a change of hidden files on a background dispatcher. At each of those places, call `newTab.visibleEntries(showHidden)` before publishing the state, so the UI's first call is a cache hit.
7. **Status bar:** take the count from `visibleEntries`, and the selection from `selectedEntries`, with no separate filter.

**Don't:** cache inside `TabState` instances (`copy()` would drop the cache on every selection change); mutate any list that's used as a key.

**Verify**
- New unit tests:
  - every sort key, with hidden files on and off;
  - recents and search;
  - a hit on an identical key returns the same instance;
  - a sort change misses;
  - the Tags sort is keyed on the marks instance;
  - parallel calls.
- `TabAndOperationsTest` and `PathAndSortTest` pass unchanged.
- The bench's keys phase.

**Pass**
- `sortEntries`, `TimSort` and `naturalCompare` no longer appear in the keys samples.
- UI busy in the keys phase goes down; record by how much.
- All tests pass.

#### S5. Cheaper row text

**Fixes:** M5 (formatting). **Risk:** L. **Needs:** S4.

**Files:** `ui/list/FileIcons.kt` (`formatDate`), `data/browse/Sorting.kt` (`formatSize`), `ui/list/FileList.kt` (the rows and `EntryList`).

**Do**
1. **`formatDate`:** keep one set of formatters per thread and locale, in a `ThreadLocal`, and decide "same year" without creating `Calendar`s:
   ```kotlin
   private class DateFormats(val locale: Locale) {
       val sameYear: com.ibm.icu.text.DateFormat? =
           runCatching { com.ibm.icu.text.DateFormat.getInstanceForSkeleton("MMMdjm", locale) }.getOrNull()
       val sameYearFallback: DateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
       val otherYear: DateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
       val calendar: Calendar = Calendar.getInstance(locale)
   }
   private val dateFormats = ThreadLocal<DateFormats>()

   fun formatDate(ms: Long, locale: Locale = Locale.getDefault()): String {
       if (ms <= 0) return ""
       val f = dateFormats.get()?.takeIf { it.locale == locale } ?: DateFormats(locale).also(dateFormats::set)
       val c = f.calendar
       c.timeInMillis = System.currentTimeMillis()
       val thisYear = c.get(Calendar.YEAR)
       c.timeInMillis = ms
       val d = Date(ms)
       return if (c.get(Calendar.YEAR) == thisYear) {
           runCatching { f.sameYear?.format(d) }.getOrNull() ?: f.sameYearFallback.format(d)
       } else {
           f.otherYear.format(d)
       }
   }
   ```
2. **`formatSize`:** the same idea, a per-thread cache of the integer and one-decimal `NumberFormat`s for the locale.
3. **Rows:** `val dateText = remember(e.modified) { formatDate(e.modified) }`, and the same for the size (keyed on `e.size` and `e.isDir`) and the permissions (keyed on `e.mode`). After S4, `typeLabel` is a field.
4. **Columns once per list:** compute `visibleColumnsForWidth(...)` once in `EntryList` and pass the result down, instead of once per row.

**Verify:** the existing formatting tests (the localization tests in `qa/` that aren't excluded) and the bench samples.

**Pass**
- The scroll, keys and marquee samples contain no `Calendar`, `DateFormatSymbols`, `SimpleDateFormat.<init>` or `NumberFormat` frames.
- Dates and sizes are character for character the same; test this in 3 locales.

### Phase D: work moved off the frame that shows it

#### S6. Between-frames prefetch scheduler and cache window

**Fixes:** M6. **Risk:** M (internal API, D5). **Needs:** S0; better after S5.

**Files:** new `app/src/main/kotlin/com/droid/wayfinder/ui/FramePrefetch.kt`, `Main.kt`, `ui/list/FileList.kt` (`ScrollStates`).

**Checked in review for Compose 1.13**
- `androidx.compose.ui.platform.PlatformPrefetchScheduler`, with `scheduleHighPriorityPrefetch(PlatformPrefetchRequest)` and `scheduleLowPriorityPrefetch(PlatformPrefetchRequest)`.
- `PlatformPrefetchRequest.execute(PlatformPrefetchRequestScope): Boolean`, which returns true when work remains.
- `PlatformPrefetchRequestScope.availableTimeNanos(): Long`.
- `LocalPlatformPrefetchScheduler` (`@InternalComposeUiApi`); foundation's `rememberDefaultPrefetchScheduler` reads it and wraps it in `PlatformPrefetchSchedulerAdapter`.
- `LazyLayoutCacheWindow(aheadFraction: Float, behindFraction: Float, isNonScrollCachingEnabled: Boolean)`.
- `LazyListState(cacheWindow, firstVisibleItemIndex, firstVisibleItemScrollOffset)`, and the same for `LazyGridState`.

**Do**
1. **The scheduler:**
   ```kotlin
   /**
    * Runs lazy-list prefetch work (composing and measuring rows before they scroll into view) on the UI thread,
    * between frames. Compose Desktop's own scheduler does nothing, so without this every new row is composed inside
    * the frame that first shows it.
    */
   @OptIn(InternalComposeUiApi::class)
   internal object FramePrefetchScheduler : PlatformPrefetchScheduler {
       // ── Control Panel ──────────────────────────────────────────────────────
       /** Longest stretch of prefetch work in one go: a frame that becomes due waits at most this long. */
       private const val SLICE_NANOS = 3_000_000L
       /** How many times in a row a slice gives way to other queued events before it runs anyway. */
       private const val MAX_DEFERRALS = 4

       private val urgent = ArrayDeque<PlatformPrefetchRequest>()
       private val later = ArrayDeque<PlatformPrefetchRequest>()
       private var posted = false
       private var deferrals = 0
       private val events = Toolkit.getDefaultToolkit().systemEventQueue

       override fun scheduleHighPriorityPrefetch(request: PlatformPrefetchRequest) = enqueue(urgent, request)
       override fun scheduleLowPriorityPrefetch(request: PlatformPrefetchRequest) = enqueue(later, request)

       private fun enqueue(queue: ArrayDeque<PlatformPrefetchRequest>, request: PlatformPrefetchRequest) {
           if (!EventQueue.isDispatchThread()) {
               EventQueue.invokeLater { enqueue(queue, request) }
               return
           }
           queue.addLast(request)
           post()
       }

       private fun post() {
           if (posted) return
           posted = true
           EventQueue.invokeLater(::runSlice)
       }

       private fun runSlice() {
           posted = false
           // Input or a frame is waiting: let it go first.
           if (events.peekEvent() != null && deferrals < MAX_DEFERRALS) {
               deferrals++
               post()
               return
           }
           deferrals = 0
           val deadline = System.nanoTime() + SLICE_NANOS
           val scope = object : PlatformPrefetchRequestScope {
               override fun availableTimeNanos() = (deadline - System.nanoTime()).coerceAtLeast(0L)
           }
           while (scope.availableTimeNanos() > 0L) {
               val queue = if (urgent.isNotEmpty()) urgent else if (later.isNotEmpty()) later else break
               if (queue.first().execute(scope)) break // out of time: the rest goes in the next slice
               queue.removeFirst()
           }
           if (urgent.isNotEmpty() || later.isNotEmpty()) post()
       }
   }
   ```
   When both queues are empty nothing is posted, so idle CPU stays at 0.
2. **Provide it in `Main.kt`, inside each window's content, next to `LocalUiPrefs provides uiPrefs`:** `LocalPlatformPrefetchScheduler provides FramePrefetchScheduler`, with `@OptIn(InternalComposeUiApi::class)`.
   - It must sit below the platform's own provider so that ours wins.
   - Popups inherit it.
3. **Cache window, in `ScrollStates`** ([FileList.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt), where `LazyListState()` and `LazyGridState()` are created). Add `@OptIn(ExperimentalFoundationApi::class)` if the compiler asks for it.
   ```kotlin
   private val RowCacheWindow = LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f, isNonScrollCachingEnabled = true)
   // LazyListState(cacheWindow = RowCacheWindow), and LazyGridState(cacheWindow = RowCacheWindow)
   ```
   - This keeps one viewport ahead and half a viewport behind already composed.
   - `isNonScrollCachingEnabled` is expected to fill the window after a listing appears, before any scroll; confirm that with the counts.
4. **Bench mode:** count `execute` calls per phase (`Trace.count("prefetch")`).

**Don't**
- run a slice longer than `SLICE_NANOS`, or loop when both queues are empty;
- call `execute` from inside a frame;
- wrap `LazyListCacheWindowStrategy`: `LazyListState` checks `is CacheWindowLogic` in 4 places (`LazyGridState` in 2), so a wrapper silently turns the window off.

**Verify:** the wheel and fast-wheel phases in both views; the prefetch count; idle CPU after scrolling stops.

**Pass**
- In fast wheel in Details, text layout inside `scrollBy` falls to at most 10 % of long-frame samples (from 63 %).
- Fast wheel in Details misses at most 5 frames per second before S9 (from 21–26).
- Frame p95 in normal wheel scrolling doesn't rise.
- Idle CPU is 0 within 1 s after the last scroll.

**If it fails**
- **If the prefetch count stays at 0** (the local isn't read): use a `LazyListPrefetchStrategy` that delegates to `LazyListPrefetchStrategy()` (the default strategy) and returns an adapter over `FramePrefetchScheduler` as its `prefetchScheduler`. Pass it with `LazyListState(prefetchStrategy = …)`, and do the same for grids.
- **If normal wheel p95 rises:** lower `SLICE_NANOS` to 2 ms.

#### S7. Rows receive only what they draw

**Fixes:** M3 (rows) and the frequency in M5. **Risk:** M. **Needs:** S1, S4, S5.

**Files**
- `ui/list/FileList.kt`: `EntryList`, `EntryRow`, `GridCell`, `MillerRow`, `MarkBadges`, `entryInteractions`, `StatusBar`.
- `ui/chrome/Sidebar.kt`: `TreeItem`.
- `app/build.gradle.kts`: `testsNotYetPorted`.
- The five tests below.

**Do**
1. **Tests first.** Remove these five from `testsNotYetPorted` in `app/build.gradle.kts`, and make them pass on the current code without changing how the app behaves:
   - `qa/KeyboardFocusNavigationTest.kt`
   - `qa/MarqueeSelectionUiTest.kt`
   - `qa/SelectionToolbarUiTest.kt`
   - `qa/KeyboardShortcutsUiTest.kt`
   - `qa/DetailsColumnsCustomizationTest.kt`

   Record each in the master plan's test-debt table. If one can't be ported, stop and ask.
2. **Row inputs:**
   ```kotlin
   /** Everything a file row or grid cell shows about its own state. Equal unless that row's look changes. */
   @Immutable
   internal data class RowLook(
       val selected: Boolean,
       val focused: Boolean,
       val cut: Boolean,
       val subtitle: String?,
       val starred: Boolean,
       val tags: Set<ColorTag>,
   )

   @Composable
   private fun EntryRow(vm: BrowserViewModel, tabId: Long, e: FileEntry, look: RowLook, columns: DetailsColumns?, rb: RubberBandState, isRovingTarget: Boolean)
   ```
   - **`DetailsColumns`:** a new `@Immutable` class holding the visible columns and their widths. It's computed once per list, and null in List view.
   - **`GridCell`:** gets `cellPx: Int` in place of `s.gridSize`.
   - **`MarkBadges`:** `MarkBadges(starred, tags, …)` replaces `MarkBadges(s, path, …)`.
   - **Building `RowLook`:** in the `items { e -> … }` lambda of `EntryList`, from:
     - `tab.selection` and `tab.focused`;
     - a `cutPaths` set, remembered on `s.clipboard`;
     - the subtitle rule now inside `EntryRow`;
     - `s.marks` for that path (its own `Set`, not a copy).
   - **`dropHover`:** stays inside the row (it reads `LocalDrag`).
3. **`entryInteractions`:** takes `tabId` and `selected` in place of `tab`. Its callbacks already read `vm.state.value`.
4. **`MillerRow` and `TreeItem`:** the same treatment, with plain values (or, for the tree, a slice from S8).
5. **Compiler report:** after the change, every row parameter is `stable` or an `@Immutable` type. `vm` and `rb` are compared by instance and never change.

**Don't:** read `vm.state` during composition; copy collections into `RowLook`.

**Verify:** the five tests and the full suite; the bench's keys, click, marquee and tabs phases; recomposition counts.

**Pass**
- An arrow key recomposes at most 2 rows (the old focus and the new focus).
- A toast or a progress update recomposes 0 rows.
- Arrow keys miss at most 4 frames per second (from 16).
- All tests pass.

#### S8. Regions receive slices, not the whole state

**Fixes:** M3 (window chrome). **Risk:** M. **Needs:** S7.

**Files:**
- `ui/browser/AppRoot.kt` (~870–924);
- `ui/chrome/Toolbar.kt`, `ui/chrome/Sidebar.kt` and `ui/chrome/TitleBar.kt`;
- `ui/list/FileList.kt` (`StatusBar`, `ContentCard`);
- the preview pane.

**Do** one region at a time, with a build and a bench run after each:
1. **Slice:** add `@Immutable internal data class <Region>Slice(…)` in the region's file, with exactly the fields the region reads during composition, and `internal fun AppState.to<Region>Slice(): <Region>Slice`.
2. **Signature:** change it from `(vm, s: AppState, …)` to `(vm, slice: <Region>Slice, …)` and compile. For every error, either add the field to the slice or, if the field is read only inside a callback, read `vm.state.value` there.
3. **`AppRoot`:** call `Toolbar(vm, s.toToolbarSlice())`. `AppRoot` itself still recomposes on every change, which is cheap; the region skips whenever its slice is equal.
4. **Large collections** (`directoryIndex`, `tabs`, `roots`, `mounts`, accounts) go into a slice by reference. Never copy them (no `toList()`), or equality becomes O(n).

**Order**
1. Toolbar (it shows in the keys samples).
2. Sidebar (`TreeItem`, `SidebarItem`).
3. TitleBar.
4. StatusBar (it gets `visibleCount`, `selectedCount` and `selectedBytes` from S4).
5. The preview pane.

Leave `Dialogs`, `CommandPalette`, `QuickLook` and `MenuHost` on `s`: they're composed only while open.

**Pass**
- An arrow key recomposes the sidebar, title bar and preview pane 0 times, and the toolbar at most once (only if its slice changed).
- Arrow keys miss at most floor + 1 frames per second (T3).

#### S9. Glide speed limit and hiccup clamp (D1)

**Fixes:** M7. **Risk:** L. **Needs:** S6, so it's measured with prefetch on.

**Files:** `ui/list/Gestures.kt` (`wheelScroll`, ~846–898).

**Do**
```kotlin
// ── Control Panel ── (with WHEEL_GLIDE_MS in Gestures.kt)
/** Longest frame the glide accounts for: after a late frame, the next step isn't bigger. */
private const val WHEEL_GLIDE_MAX_FRAME_MS = 17f
/** Most the glide moves in one frame, as a share of the list's height (D1): new rows arrive a few at a time. */
private const val WHEEL_GLIDE_MAX_VIEWPORT_PER_FRAME = 0.35f
```
In the glide loop, with `viewportPx` taken from `size.height` of the pointer-input scope (the list's height) when the glide starts:
```kotlin
val dtMs = ((now - last) / 1_000_000f).coerceAtMost(WHEEL_GLIDE_MAX_FRAME_MS)
val maxStep = viewportPx * WHEEL_GLIDE_MAX_VIEWPORT_PER_FRAME
val step = (pending[0] * (1f - exp(-dtMs / WHEEL_GLIDE_MS))).coerceIn(-maxStep, maxStep)
```
- **Trade-off for D1:** the hardest flicks take longer to reach their end. Measure the time from the last notch to the end of the glide, before and after, and put both in the tracker.
- **Single notches** stay far below the cap, so normal scrolling doesn't change.
- **Without D1**, only the clamp goes in. It changes nothing while frames are on time, and stops a late frame from making the next step bigger.

**Pass**
- Fast wheel in Details misses at most floor + 1 frames per second (T2).
- The glide-time measurements are recorded.
- Normal scrolling feels the same (manual check).

#### S10. Bounds only when needed

**Fixes:** M9. **Risk:** M. **Needs:** S7.

**Files:**
- `ui/list/FileList.kt`: `entryInteractions` (:903), `EntryRow` (:1016–1040), `RowHandleTracker`;
- the rubber-band code: `RubberBandState` and the marquee modifier in `Gestures.kt` (~572).

**Do**
1. **Remove the per-row `onGloballyPositioned` calls.**
2. **Record fixed geometry once.** The icon-and-name drag handle doesn't move inside its row while the list scrolls, so record it relative to the row:
   - the icon's inset is a layout constant;
   - the name's width comes from `Text(onTextLayout = { … })`, which runs only when the text is laid out.
3. **Compute rectangles on demand.**
   - When a marquee or drag starts, build item rectangles from `listState.layoutInfo.visibleItemsInfo` or `gridState.layoutInfo.visibleItemsInfo` (key = path, plus offset and size), together with the list's position in the window.
   - Capture that position once, with `onGloballyPositioned` on the list container. It changes on layout, not on scroll.
   - Refresh the rectangles every frame only while a marquee is active, since it scrolls the list on its own.
4. **Compute `isOnDragHandle(path, pos)` when the button goes down,** from the row's rectangle plus the handle geometry recorded in the row.

**Pass**
- `MarqueeSelectionUiTest` and the drag tests pass.
- The scroll samples show no `onGloballyPositioned`, `boundsInRoot` or `HashMap.putVal` from rows.
- The marquee drag misses at most floor + 1 frames per second (T4).

#### S11. Interaction modifiers as `Modifier.Node`, only if still needed

**Fixes:** M5 (modifiers). **Risk:** M–H. **Needs:** S6, S7.

**When:** only if, after S6 and S7, the bench still shows `entryInteractions`, `ComposedModifier`, `materialize` or `mouseGestures` at 5 % or more of UI time in fast wheel or keys.

**Do**, one modifier at a time:
1. **Make `entryInteractions` non-`@Composable`.**
   - Read `LocalMenu`, `LocalFocusCoordinator`, `LocalTouchLongPressSelectsOnly` and `LocalHapticFeedback` once in `EntryList`.
   - Pass one remembered `RowActions` object holding the view model, menu, focus coordinator, haptics, rubber band and tab id.
   - The two roving-focus effects move into a small node, or stay in the row.
2. **Rewrite `mouseGestures`, `keyboardFocusableItem` and `focusRing`** from `composed {}` to a `ModifierNodeElement` plus a node:
   - `SuspendingPointerInputModifierNode` for the pointer;
   - `FocusRequesterModifierNode` or `FocusTargetModifierNode` for focus;
   - `DrawModifierNode` for the ring.

   Behaviour stays identical.

**Pass**
- Those frames fall below 1 % of UI time.
- `KeyboardFocusNavigationTest`, `KeyboardShortcutsUiTest` and `MarqueeSelectionUiTest` pass.

**If it fails:** revert only that modifier.

#### S12. Thumbnails can't starve the UI thread

**Fixes:** M14. **Risk:** L for the pool, M for `SCHED_IDLE` (D4). **Needs:** S0.

**Files:** `ui/list/ThumbnailLoader.kt` (`installImageLoader`) and `ui/list/Thumbnails.kt`. With D4, also a new `platform/ThreadPriority.kt` and `app/build.gradle.kts` (`jvmArgs`).

**Do**
1. **Give decoding its own pool:** `Executors.newFixedThreadPool(DECODE_THREADS /* 2 */, factory).asCoroutineDispatcher()`.
   - Use it for Coil's `fetcherCoroutineContext` and `decoderCoroutineContext`.
   - Daemon threads, named `thumb-decode-N`.
   - Decoding no longer uses `Dispatchers.IO`.
2. **With D4:** the thread factory makes each new thread call `ThreadPriority.makeCurrentThreadIdle()` before anything else.
   ```kotlin
   /** Linux scheduling for background threads, through the JDK's FFM API (no dependency). */
   object ThreadPriority {
       private const val SCHED_IDLE = 5
       private val setScheduler: MethodHandle? = runCatching {
           val linker = Linker.nativeLinker()
           linker.downcallHandle(
               linker.defaultLookup().find("sched_setscheduler").orElseThrow(),
               FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
           )
       }.getOrNull()

       /** Moves the calling thread to SCHED_IDLE, so it runs only when no other thread wants the CPU. */
       fun makeCurrentThreadIdle(): Boolean {
           val handle = setScheduler ?: return false
           return Arena.ofConfined().use { arena ->
               val param = arena.allocate(ValueLayout.JAVA_INT) // struct sched_param { int sched_priority = 0; }
               handle.invokeWithArguments(0, SCHED_IDLE, param) as Int == 0
           }
       }
   }
   ```
   - pid 0 means the calling thread, and an unprivileged process may move its own threads to `SCHED_IDLE`.
   - Add `--enable-native-access=ALL-UNNAMED` to the Gradle `jvmArgs`; otherwise JDK 25 warns about restricted methods.
   - Then run `packaging/install.sh` and check that the AOT cache is still used. If it isn't, record that and ask.
3. **Reveal budget, only if needed.**
   - First, count thumbnail first-draws per frame in the bench (`Trace.thumbnailLoaded()` with frame times).
   - Only if a frame with three or more of them takes over 16 ms, apply `loaded = true` through a budget of at most 4 per frame. Use a `withFrameNanos` loop that runs only while requests are waiting.

**Pass**
- A cold-cache wheel run misses no more than 1 frame per second more than a warm run (T13).
- Thumbnails still appear as before (manual check).
- Idle CPU stays at 0.

### Phase E: drawing cost, first use and resize

#### S13. A lighter scene (measured; the look doesn't change, except under D6)

**Fixes:** M16 and the rest of M11. **Risk:** M. **Needs:** S0–S8.

**Do** each item on its own. Keep an item only if the bench improves and screenshots of the same state are identical (except under D6):
1. **Folder fade (D6):** `graphicsLayer { alpha = …; compositingStrategy = CompositingStrategy.ModulateAlpha }` ([FileList.kt:243](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L243)). This avoids an offscreen buffer the size of the pane on each fade frame. Overlapping translucent content blends slightly differently mid-fade.
2. **Cut rows (D6):** `alpha(0.5f)` becomes `graphicsLayer { alpha = 0.5f; compositingStrategy = CompositingStrategy.ModulateAlpha }`.
3. **Rows:** `.clip(shape).background(bg)` becomes `.background(bg, shape)`, and the hover node draws its own shape (S1). This removes one layer and one clip per row. Do it only where nothing inside the row needs clipping: no ripple, and nothing drawn past the shape.
4. **Grid cells:** the same for the outer `clip(RoundedCornerShape(16.dp))`. Keep the thumbnail box's own clip.
5. **Region layers:** add `Modifier.graphicsLayer()` at the root of the sidebar, toolbar, title bar and status bar, but only if the bench shows recording (`RenderNode_n*`, `PictureRecorder*`) at 3 % or more in the hover or keys phases.
6. **Inventory:** list the shadows, elevations and blurs that are always on screen. Changing any of them changes the look, so ask first.

**Verify:** with `GPU=1` if the driver supports it; the share of Skia drawing and flush in the keys phase; full-width grid wheel.

**Pass**
- Full-width grid wheel misses at most floor + 0.5 frames per second (T1).
- The share of Skia drawing and flush in the keys phase halves.

#### S14. First use without stalls

**Fixes:** M12. **Risk:** L for training, M for the warm-up.

**Do**
1. **AOT training.** Add to `runAotTraining` ([Training.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/benchmark/Training.kt)):
   - open the file menu, the background menu and a submenu;
   - hover over rows;
   - scroll List, Details and Grid by a few pages;
   - change folder and come back;
   - expand and collapse a tree folder;
   - open and close a tab;
   - drag a marquee;
   - show a tooltip.

   Use the bench's generated folders. Rebuild with `packaging/install.sh`.
2. **Measure first:** run the bench on the installed build. Do the GPU warm-up below only if the first menu still takes over 30 ms.
3. **GPU warm-up.**
   - In the same 1 s slot as `vm.startBackgroundWork()` (`Main.kt`), compose the menu card, two real menu rows (the composables `MenuHost` uses) and a tooltip surface.
   - Show them for exactly one frame, at `alpha = 1f / 255f`, in a corner, then remove them.
   - Why 1/255: Skia skips fully transparent drawing, so the first version's fully transparent warm-up would have compiled nothing, while 1/255 can't be seen.
   - Nothing may keep animating afterwards.

**Pass**
- The first context menu and the first folder change each take at most 30 ms on the installed build (T7).
- The startup bench (`packaging/bench.sh`) shows "first content" unchanged, within ±5 ms.

#### S15. Resize without recomposing everything

**Fixes:** M15. **Risk:** M. **Needs:** S0 (with a working resize phase) and S8.

**Do**
1. **Take the pane width out of `AppState`.** Move `activeDetailsWidthDp` and `activeFontScale` into a plain field of the view model (`@Volatile var`). `setActiveDetailsViewport` sets it, and only the column-move actions read it. Find every reader with `grep -n "activeDetailsWidthDp\|activeFontScale"`.
2. **Replace `BoxWithConstraints` on hot paths** where the size is used only for layout arithmetic or reported to the view model: `FolderView` ([FileList.kt:241](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt#L241)), `EntryList`, `StatusBar` and the tab strip in `TitleBar.kt` (~150).
   - Use `onSizeChanged` or `layout {}` instead.
   - Where the composition itself depends on the size (compact versus wide), derive a coarse class such as `derivedStateOf { width < 600.dp }`, so it recomposes only when the class changes.
3. **Try one Skiko property:** in the resize phase, try `-Dskiko.rendering.linux.waitForFrameVsyncOnRedrawImmediately=true` (default false). Keep it only if it helps.

**Pass**
- The state-change log shows no `AppState` change per resize frame.
- Resize's longest event and miss rate are at most half the S0 baseline (T10).

### Phase F: presentation experiments (decisions)

#### S16. Pacing experiments (D2, D3)

**Fixes:** the platform part of M1. **Risk:** L. **Needs:** the S0 calibration, and S1–S13 done.

**Do** one experiment at a time, each with the full bench at FULL width and `CAPTURE=1`:
1. **Buffering:** `-Dskiko.buffering=TRIPLE`, then `DOUBLE`. What this Skiko property does on Linux with OpenGL is unknown, so measure it.
2. **Vsync off:** `-Dskiko.vsync.enabled=false`, with compositor-side numbers and idle CPU. If compositor-side misses fall to the floor, D2 decides whether to offer a "Smoothest" setting.
   - The setting has to be applied before the first window is created.
   - Check that Skiko still draws only when something changes (idle CPU 0).
3. **With D3:** turn Hyprland's `misc:vfr` off and try the XWayland-related render options, through `hyprctl keyword`. Revert right after with `hyprctl reload`. Never edit `hyprland.conf`.

**Pass:** the numbers are in the tracker, and the user decides.

### Research (only if T1–T4 still fail after S16, and only if the user says so)

- **S17. Selection that only redraws.**
  - The list keeps a `State<Boolean>` per row for selected, focused and cut. It writes only the flags whose value changed, found by diffing the old and new selection.
  - Rows read the flags in a `DrawModifierNode` for the background, and in `BasicText(color = ColorProducer)` for the text colour.
  - An arrow key then redraws two rows and recomposes none.
  - Risk H.
- **S18. Glide-aware prefetch.**
  - A custom `LazyListPrefetchStrategy` and `LazyGridPrefetchStrategy` (experimental API). During a glide, it schedules the items that the remaining glide distance will reveal.
  - `wheelScroll` shares that distance through a `GlideState`.
  - Risk H.
- **S19. Raster cache for the sidebar.**
  - Record the region into a `GraphicsLayer`, rasterize it with `toImageBitmap()` when it changes, and draw the bitmap while nothing changes.
  - The problem to solve first: a child layer's invalidation doesn't reach the parent's draw, so the cache can go stale. It needs an explicit invalidation from every state the region reads.
  - Risk H.
- **S20. Text measured off the UI thread.**
  - Pre-measure row labels on a background thread, so the UI thread's text layout hits Skia's paragraph cache.
  - Whether that cache can be shared across threads is unknown.
  - Risk H.
- **S21. Native Wayland (blocked; recheck only).**
  - On each Compose or Skiko upgrade, launch once with `-Dawt.toolkit.name=WLToolkit` in the Gradle `jvmArgs` (not `JAVA_TOOL_OPTIONS`).
  - If the window draws instead of failing with `Can't lock DrawingSurface`, write a separate plan. Input, IME, drag and drop, the clipboard, the window class and decorations all change.

---

## 8. Targets

Measured with the S0 bench on the installed build, vsync on, FULL width unless noted. "floor" is the floor phase's compositor-side miss rate.

| # | Measure | Now (corrected) | Target |
|---|---|---|---|
| T1 | Missed frames/s, grid wheel / fast wheel (`images` folder) | 5.0 / 6.9 (Downloads, compositor) | ≤ floor + 0.5 |
| T2 | Missed frames/s, Details 3,000 files, wheel / fast wheel | 0.0 / 26.1 | ≤ floor + 0.5 / ≤ floor + 1 |
| T3 | Missed frames/s, arrow keys, grid / Details | 16.0 / 15.9 | ≤ floor + 1 |
| T4 | Missed frames/s, marquee drag | 4.0 | ≤ floor + 1 |
| T5 | Frame work, p99, measured as the frame interval with vsync off | p95 8.6–13.7 ms (half width) | ≤ calibrated budget − 2 ms |
| T6 | Longest UI event after first use: hover, menus, folder change, tree, tabs, click | 16–109 ms | ≤ 16 ms; hover and menus ≤ 8 ms |
| T7 | First context menu / first folder change (installed build, AOT) | 110–165 / 40–109 ms (cold JIT) | ≤ 30 ms |
| T8 | Recompositions | every region and row, on every change | hover fade: 0 rows. Arrow key: ≤ 2 rows; sidebar, title bar and preview 0. Toast: 0 rows |
| T9 | UI thread busy during a sidebar hover sweep | 39–43 % | ≤ 10 % |
| T10 | Resize: longest event and misses | not measured | ≤ half the S0 baseline |
| T11 | CPU while idle | 0 | 0 |
| T12 | T1–T4 at HALF width | – | met |
| T13 | Cold-cache grid wheel compared with warm | CPU 119 → 212 % | within 1 missed frame/s |

---

## 9. Decisions for the user

| # | Question | Default if not decided |
|---|---|---|
| D1 | Cap how far the wheel glide may move in one frame (S9)? Hard flicks finish later, but a whole viewport of rows never lands in one frame. | Only the hiccup clamp, which changes nothing while frames are on time |
| D2 | Offer a "Smoothest" setting with vsync off (S16), if it reaches the floor? It uses 1.1–1.8 times the CPU while anything animates. | Not offered |
| D3 | May the implementer change Hyprland settings temporarily with `hyprctl keyword` (S16)? Nothing is written to `hyprland.conf`. | No |
| D4 | Move thumbnail decode threads to `SCHED_IDLE` through the JDK's FFM API (S12)? This adds `--enable-native-access=ALL-UNNAMED` to the launcher options. | No (the separate decode pool still goes in) |
| D5 | Use Compose's internal `LocalPlatformPrefetchScheduler` (S6)? It's the core of the biggest fix for fast scrolling. A Compose upgrade may change it, and the bench's prefetch count would show that at once. | Yes |
| D6 | Accept the slightly different blending mid-fade that `ModulateAlpha` gives the folder fade and cut rows (S13)? | No |
| D7 | Install `perf` (`sudo pacman -S perf`), so the bench can profile inside Skia and Mesa? You'd run the command. | No |

---

## 10. Tracker

From `packaging/bench-motion.sh` (S0), vsync on, warm thumbnails unless noted. T1–T4 in missed frames per second; "fl" is the floor.

| Run | Window | T1 grid wheel / fast | T2 Details wheel / fast | T3 keys grid / Details | T4 marquee | T6 longest event | T7 first menu / nav | T9 sidebar busy | T11 idle CPU | Kept? |
|---|---|---|---|---|---|---|---|---|---|---|
| Baseline v1, corrected (scratch harness, cold JIT) | FULL | 4.5–6.4 / 5.6–7.4 | 0.0 / 26.1 | 16.0 / 15.9 | 4.0 | 109 ms | 110–138 / 53–109 ms | 39–42 % | 0 | – |
| Baseline v1, corrected | HALF | 1.3 / 0.9 | 0.8 / 21.4 | – | – | 61 ms | 112–165 / 40–61 ms | 39–43 % | 0 | – |
| Baseline v2 (S0), floor = …, budget = … ms | FULL | | | | | | | | | – |
| Baseline v2 (S0) | HALF | | | | | | | | | – |
| After S1 | | | | | | | | | | |
| After S2 | | | | | | | | | | |
| After S3 | | | | | | | | | | |
| After S4 | | | | | | | | | | |
| After S5 | | | | | | | | | | |
| After S6 | | | | | | | | | | |
| After S7 | | | | | | | | | | |
| After S8 | | | | | | | | | | |
| After S9 (D1: …) | | | | | | | | | | |
| After S10 | | | | | | | | | | |
| After S11 (if needed) | | | | | | | | | | |
| After S12 (D4: …) | | | | | | | | | | |
| After S13 (D6: …) | | | | | | | | | | |
| After S14 | | | | | | | | | | |
| After S15 | | | | | | | | | | |
| S16 experiments | | | | | | | | | | |

**Checklist:** [ ] S0 (moved to last) · [x] S1 · [x] S2 · [x] S3 · [x] S4 · [x] S5 · [x] S6 (D5) · [x] S7 (no pre-ported tests) · [~] S8 (status bar only) · [x] S9 (D1: clamp only) · [ ] S10 · [ ] S11 (if needed) · [x] S12 (D4: no) · [ ] S13 (D6) · [~] S14 (training only) · [ ] S15 · [ ] S16 (D2, D3) · [-] S17–S20 (research) · [-] S21 (blocked)

**Phase B notes (S1–S3, implemented without the bench; the bench was moved to the end).** Unmeasured: the Pass checks that need S0 (recomposition counts, UI busy %) are still open.
- S1: `hoverHighlight` also takes an optional `source: InteractionSource` (the plan's "If it fails" route), used for the tab pill and the tab add and close buttons, whose hover area is larger than the highlight. Selected and drop-target colours now change at once instead of fading over 60 ms. `MotionHoverTest` checks that a hover fade doesn't recompose.
- S2: tab width is read only in `layout {}` and in handlers; the width thresholds go through `derivedStateOf`. The chevrons (sidebar and Settings) read their turn in `graphicsLayer`. The scrollbar alpha is read in `graphicsLayer`. No other `animate*AsState` is read during composition.
- S3: both scrollbars take their metrics as lambdas and read them in `layout {}`, `offset {}` and handlers.

**Phase C notes (S4–S5, unmeasured).** `naturalCompare`, the memo and `FileEntry`'s derived fields are covered by `VisibleEntriesTest` (the new `naturalCompare` is checked against the old one on 10,000 random names). `CachedFormattingTest` checks dates and sizes in 3 locales. A new listing is sorted off the UI thread; a sort change or "show hidden" toggle still sorts on the UI thread, once (not primed). The status bar and toolbar use `visibleEntries` and `selectedEntries`.

**Phases D–E notes (unmeasured, decisions at their defaults: D1 clamp only, D4 no, D5 yes, D6 no).**
- S6: **scheduler removed.** `FramePrefetchScheduler` crashed on a fast flick in the in-app benchmark (`IllegalArgumentException: Key … was used multiple times` from `SaveableStateHolder`, raised in a paused precomposition applied from the scheduler). Desktop's default scheduler is a no-op again, so the one-viewport-ahead cache window in `FileList.kt` currently does nothing. Reopen with a scheduler that applies requests only at the start of a frame, and a bench to reproduce the crash.
- S7: rows and cells take `RowLook` and `DetailsColumns`; `entryInteractions` takes `tabId` and `selected`. The five Android-based UI tests can't be ported (about 1,000 compile errors; they need the excluded `QaHarness` and Robolectric), so they stay excluded. The plan says to stop and ask here; this is open. The sidebar `TreeItem` is not changed.
- S8: only the status bar takes a slice (`StatusSlice`). The toolbar, sidebar, title bar and preview pane still take `AppState`; the title bar's tabs need a separate design (a slice holding whole `TabState`s would change on every selection).
- S9: the hiccup clamp only (D1 default). S12: own 2-thread decode pool; no `SCHED_IDLE` (D4 default) and no reveal budget (needs measurement).
- Not done: S10 (marquee and drag geometry, no tests to protect it), S11 (only if measured), S13 (measured; D6 is "no"), S14's GPU warm-up (only if measured), S15 (needs S8), S16 (needs the user's decisions D2 and D3).

**In-app benchmark (separate from S0).** Settings → System & About → Benchmark. `data/benchmark/BenchmarkReport.kt` (pure: frame stats, score, JSON), `ui/benchmark/AppBenchmark.kt` (the runner), `ui/benchmark/BenchmarkUi.kt` (running card, result dialog with image and JSON export). `AppBenchmarkTest` runs it end to end. The scripted-input motion bench of S0 (Robot, hyprctl, `packaging/bench-motion.sh`) is still not written.

**Manual check after each step** (the user, on the installed app after `./packaging/install.sh`):
- scroll Downloads in Grid, and a large folder in Details, both gently and fast;
- hold the arrow keys in both views;
- drag a marquee;
- hover across the grid and the sidebar;
- open several context menus;
- change folders, and expand a tree folder;
- open and close a tab;
- resize the window.

Then leave the app idle for 10 s and check that CPU is at 0.

**Suggested commit messages** (the user commits):

| Step | Message |
|---|---|
| S0 | `Motion bench: scripted input, frame pacing, budget and floor` |
| S1–S3 | `Hover, tab, chevron and scrollbar animations without recomposition` |
| S4–S5 | `Sort once per listing; cheaper row text` |
| S6 | `Prefetch rows between frames` |
| S7–S8 | `Rows and regions receive only what they draw` |
| S9–S10 | `Glide clamp; row bounds only when needed` |
| S11 | `Interaction modifiers as Modifier.Node` |
| S12 | `Thumbnail decoding can't starve the UI thread` |
| S13 | `Lighter scene per frame` |
| S14 | `Warm up menus and first navigation` |
| S15 | `Resize without recomposing everything` |

---

## 11. Appendix A: bench input, output and definitions

Written down here so the bench can be rebuilt even if the scratch harness (`/tmp/claude-1000/s/045499337044/scratchpad/drv/`, which a reboot deletes) is gone.

### Input

Window origin `(x, y)`, size `W × H`. Content centre: `cx = x + 360 + (W − 360) / 2`, `cy = y + H / 2`.

| Phase | Script |
|---|---|
| idle | pointer at `(x + 20, y + H − 40)`, wait 3 s |
| wheel | pointer at `(cx, cy)`, wait 500 ms; 40 × wheel +1 every 40 ms; wait 600 ms; 40 × wheel −1 every 40 ms; wait 800 ms |
| wheel-fast | 60 × wheel +3 every 16 ms; wait 600 ms; 60 × wheel −3 every 16 ms; wait 800 ms |
| hover | 4 lines at `y + 180 + (H − 260) × n / 4`, from `x + 380` to `x + W − 40`, 6 px every 8 ms; wait 500 ms |
| menu | 3 times: pointer at `(cx, cy)`, wait 150 ms, right-click, wait 900 ms, Escape, wait 700 ms |
| nav | 3 times: Alt+Up, wait 1.2 s, Backspace, wait 1.2 s |
| sidebar | pointer at `x + 120`, from `y + 150` to `y + H − 60`, 4 px every 8 ms; wait 500 ms |
| tree | 3 times: expand a folder of `big`, wait 700 ms, collapse it, wait 700 ms |
| keys | click at `(cx, cy)`, wait 400 ms; 30 × Down every 33 ms; 30 × Up every 33 ms; wait 400 ms |
| click | 16 clicks at `(x + 420 + (i mod 4) × max(60, (W − 500) / 4), y + 260 + (i div 4) × 90)`, 60 ms after moving, 600 ms apart (bench folders only) |
| marquee | Escape; press at `(x + W − 30, y + 200)`; 90 moves of `(−max(2, (W − 520) / 90), +6)` every 16 ms; release; wait 500 ms; Escape (bench folders only) |
| tabs | 3 times: Ctrl+T, wait 700 ms, Ctrl+W, wait 700 ms |
| resize | width steps between FULL and HALF, 12 px every 16 ms |
| floor | the bench box moves 1 px per frame for 10 s |
| burn-N | as floor, with N ms of spinning in the box's draw each frame |

### Output lines

| Line | Meaning |
|---|---|
| `<ms> Long frame <interval> ms` | Skiko, one per frame; `<ms>` is `System.nanoTime() / 1e6` |
| `clock <nanoTime ms> <uptime ms>` | aligns Skiko's clock with the bench's |
| `drive: <phase> start\|end <uptime ms>` | phase boundaries |
| `cpu: <phase> start\|end <process CPU ms>` | process CPU time |
| `edt: <µs since start> <µs duration> <event class>` | UI events over 1 ms |
| `long: <phase> <samples> [<leaf method>] <app frames>` | the sampler, for events past 12 ms (all of them, not a top 12) |
| `recompose: <phase> <composable> <count>` | from the `CompositionTracer` |
| `state: <field>,<field>,…` | `AppState` fields that changed in one emission |

### Definitions

- **Frames of a phase:** intervals whose end, converted with the clock line, lies between phase start + 300 ms and phase end, and that are under 200 ms. Longer intervals mean nothing was drawn.
- **Missed frames per second:** Σ max(0, round(interval / 16.667) − 1), divided by the phase length.
- **UI busy:** the total duration of UI events over 1 ms in the phase, divided by the phase length. It includes time waiting in swap.
- **Compositor-side misses:** the same formula, applied to the gaps between presentation timestamps from `CAPTURE=1`, counting only gaps under 200 ms.

---

## 12. Review log

### Round 1: are the claims true?

1. **The miss metric didn't do what the text said.** It counted floor(interval / 16.7) for every interval over 17.5 ms. Every number was recomputed with `max(0, round(interval / 16.667) − 1)`, which agrees with the compositor's own count. Several first-version figures were 2–9 times too high; for example, grid wheel went from 9.0 to 1.3 at the same window size.
2. **Window sizes were mixed.** Runs at 949 × 1148 and at 1908 × 1188 had been compared with each other. Sizes are now pinned, and both are measured.
3. **"Usable budget is 8 ms"** rested on the inflated metric. With vsync off, about 10 frames per second take over 8 ms, yet only 0.9–1.3 per second miss with vsync on, which matches the 1.1–1.8 per second over 16.7 ms. The claim is withdrawn, and S0 now calibrates the budget.
4. **"Every row compares all 3,000 entries"** was overstated. That happens only when an equal listing arrives as a new list; M3 now says so.
5. **"Animations lose their first frames to the heavy frame"** contradicts how `Animatable` works. M13 corrects it, and the first version's S7 is dropped.
6. **"Warm up GPU shaders by drawing fully transparent"** can't work, because Skia skips fully transparent drawing. S14 now draws at alpha 1/255.
7. **The `vblank_mode=0` rejection** compared runs of different sizes. The reason is restated (no better, rather than worse); it stays rejected.
8. **Attribution was biased three ways:** JFR's clock was offset, the sampler printed only a top 12, and swap waits were counted as work. §1 and §2 now say so, and S0 removes all three.
9. **"Port the gated UI tests"** checked: the five tests are excluded through `testsNotYetPorted` in `app/build.gradle.kts`, and S7 says exactly what to remove.
10. **The compiler report was run** (scratch init script, no repo change). `AppState` and `TabState` are runtime-stable and compared with `equals`, and `FileEntry` is already stable. So the first version's "mark `FileEntry` `@Immutable`" is unnecessary and dropped.
11. **`softWrap = false` for row text** was unmeasured and could move the ellipsis, so it's dropped.
12. **The CPU and core count wording was fixed.** The machine has 8 threads, so `cores / 2` = 4 decode threads. CPU figures include profiler overhead.

### Round 2: what was missing?

1. **Untested interactions.** Arrow keys, clicks, marquee, tabs, resize and tree weren't in the first version's bench. Arrow keys turned out to be the second-worst stutter, at 16 missed frames per second.
2. **`visible()` sorting again on every interaction** (M4) was missing. It's now S4.
3. **The whole state reaching every chrome region** (M3) was missing. It's now S8.
4. **Prefetch doing nothing on desktop** (M6) was missing. It's the main cause of the worst stutter (Details fast wheel, 21–26 missed frames per second), and it's now S6.
5. **The glide's feedback loop after a late frame** is now part of S9.
6. **Per-row formatter creation and the Type sort building labels** are now S4 and S5.
7. **`composed {}` and `@Composable` modifier factories** are now S11, conditional on measurement.
8. **Resize** wasn't covered. It's now S15, and its bench phase is fixed in S0.
9. **Drawing cost and offscreen layers** are now S13.
10. **Thumbnail bursts and thread priority** are now S12.
11. **Lazy loading, repaint boundaries, `contentType`, repaints and rebuilds** were each evaluated in §4. `contentType` is rejected with a reason, and layers are added only where measured.
12. **A stray recomposition:** file rows recomposed during the sidebar hover phase. S0's state-change log will find the cause.

### Round 3: hand-off readiness and going further

1. **Every step has the same structure:** files, code sketches, verification, a pass check and a rollback. §0 says when to stop and ask.
2. **The bench moved into the app**, so it runs with the installed AOT cache. It has exact flags, input scripts, output formats and metric definitions (Appendix A), a pinned window, and the floor and burn phases.
3. **What a cheaper model mustn't decide alone is now a decision:** D4 to D7 were added.
4. **The hard-cut rule** is applied to every replacement.
5. **Items beyond standard practice** are collected in §5.
6. **The APIs were checked against the jars actually used:**
   - Compose 1.13's `PlatformPrefetchScheduler` family;
   - `rememberDefaultPrefetchScheduler` reading `LocalPlatformPrefetchScheduler`;
   - `LazyLayoutCacheWindow(aheadFraction, behindFraction, isNonScrollCachingEnabled)`;
   - the `LazyListState(cacheWindow, …)` constructors;
   - `Composer.setTracer` and `CompositionTracer`;
   - trace markers in the app's composables;
   - Skiko's `skiko.buffering`, `skiko.gpu.resourceCacheLimit` (default: Skia's) and `skiko.rendering.linux.waitForFrameVsyncOnRedrawImmediately`;
   - `TagIndex.marks` is replaced, never mutated.

### First version's steps → this version

| First version | Now |
|---|---|
| S0 motion bench (external) | S0 (inside the app, with calibration, floor, counts and state log) |
| S1 hover and tab width | S1 (hover) and S2 (tab width, chevron, scrollbar alpha) |
| S2 scrollbar | S3 |
| S3 rows receive plain values | S7, plus S8 for the window chrome |
| S4 cheaper rows | S4 (sorting), S5 (text), S6 (prefetch), S11 (modifiers) |
| S5 bounds when needed | S10 |
| S6 glide cap | S9 (cap is D1; clamp by default) |
| S7 start animations later | dropped (M13) |
| S8 warm-up | S14 (training first, 1/255 warm-up only if needed) |
| S9 thumbnail yield | S12 (own pool, `SCHED_IDLE` under D4, reveal budget if measured) |
| S10 Hyprland and vsync off | S16 |
| S11 Wayland recheck | S21 |

## Findings from the first real run (2026-12-18, `:app:run`, i5-8265U, 1080p)

Nothing here is fixed yet. These are notes for the next sessions.

### Bench result
Score 100. Details steady 60 fps (0.0 missed/s), Details fast flick 61 fps (0.0), arrow key held 60 fps (0.0), Grid steady 61 fps (0.3). Engine: list 10.96 ms, sort 4.98 ms, format 9.16 ms. The scheduler crash below was already fixed, so these ran without prefetch.

### F1. Coroutine crash when using the result modal
- **Symptom:** "Fatal exception in coroutines machinery for DispatchedContinuation[FlushCoroutineDispatcher…] … AbstractClickableNode$handlePressInteractionRelease … Clickable.kt:2099" in an AWT dialog, with the result modal behind it.
- **What it tells us:** an exception escaped from an `onClick` handler (or from a coroutine that Compose's flush dispatcher ran inside the click's release step). The stack trace was not captured, so the exact button is not known yet.
- **Suspects (unverified):**
  1. `saveJson` / `saveImage` launch on the composition scope, which uses `FlushCoroutineDispatcher`. That can run the new coroutine inside the click's release step. `saveBytes` then opens a modal `FileDialog` (`isVisible = true`), which runs a nested AWT event loop inside that step. Re-entering Compose from that loop can throw.
  2. `layer.toImageBitmap()` is called from `Dispatchers.Default` in `saveImage`. The graphics layer should be read on the UI thread.
  3. `Close`, `Cancel` or the Settings tile calling a view-model function that throws.
- **Next:** reproduce, copy the full stack trace from the terminal, then fix. Likely fix: open the dialog on a dedicated thread or after the click returns (`withContext(Dispatchers.IO)`), and capture the image on the UI thread and encode it on `Default`.

### F2. The save dialog is Dolphin's (the desktop portal's), not ours
- `saveBytes` uses `java.awt.FileDialog`. On this JBR it goes through xdg-desktop-portal, and the portal backend here opens Dolphin's save dialog. It looks out of place in a file manager and depends on the user's portal setup.
- **Options:** (a) keep the portal (simple, native, depends on the system); (b) write a small in-app "Save to…" dialog (folder tree plus name field) that Wayfinder owns; (c) save without a dialog into a fixed folder (`~/Downloads`) and show the path in the toast, with "Show in folder". Needs a decision.

### F3. The result modal needs a proper Material 3 design
- **Now:** a plain text table inside a card.
- **Wanted:** table-like rows in Material 3 style, with bars and circular indicators where they fit.
- **Proposal:**
  - Score: a large `CircularProgressIndicator` ring (progress = score / 100) with the number in the middle and the verdict as a chip.
  - Scenarios in two groups, "Engine" and "Scrolling and input", as rows (`ListItem` or a column-aligned grid with a header row).
  - Engine rows: the time in ms and a thin `LinearProgressIndicator` against a budget.
  - Motion rows: fps with a bar (fps / 60), p95 and worst as small labelled values, and missed frames per second as a coloured chip (green 0, amber under 2, red above).
  - Machine info collapsed under a "Device" row, and the footer note in `bodySmall`.
  - Use theme colours only (no fixed colours); keep the PNG capture working with the new layout.

### F4. The remaining stutter: the sidebar Home dropdown
- **Report:** the only place where frames still drop is when the Home entry in the sidebar expands and shows its files. It is worst in the first few attempts and much better than before overall.
- **Why the bench missed it:** no scenario expands a tree folder.
- **Suspects, in order:**
  1. Cold start: first use of the folder listing, icon painters and the chevron/reveal animation, so JIT and one-off allocations land in the first expansion. "First few attempts" fits this best. Check whether it also happens in the release build (the AOT cache and training run from S14 help here).
  2. The sidebar's `TreeItem` still takes the whole `AppState`, so every child row recomposes during the reveal (S7/S8 did not touch it).
  3. The tree is rebuilt or flattened on each state change while the reveal animates.
  4. The folder listing (`listAny`) or its sorting runs on the UI thread for a tree expansion. S4's off-thread priming covers only tab folder loads.
- **Next:** add a bench scenario "Expand Home twice, collapse, expand", run it cold and warm, then fix in the order above.

### What is still open
1. F1 coroutine crash.
2. F2 file dialog decision.
3. F3 result modal redesign.
4. F4 sidebar expansion stutter (needs S8 for the sidebar, a bench scenario, and the listing off the UI thread).
5. S6 prefetch (scheduler removed; needs a safe frame-start scheduler and a reproduction of the crash).
6. S7 pre-port tests (five Android UI tests unported).
7. S8 for the toolbar, title bar (own per-tab model) and preview pane.
8. S10 bounds-only-when-needed (needs tests first).
9. S11, S13, S14 warm-up: only if measured.
10. S15 resize (needs S8).
11. S16 needs your answers on D2 and D3.
12. S0 scripted-input motion bench, last.
13. S17–S20 research only on request; S21 blocked.
