# Performance plan: Wayfinder desktop

Status: P0–P4 implemented 2026-12-07 (see the tracker and "Implementation notes" in section 5); P5 and the rest of P7 are open. Written from the user's screen recording (`~/Videos/recording_2026-12-07_18.14.52.mp4`) and profiling of the installed build, revised with the user's decisions (section 4) and three review rounds (section 6).

**Goal:** Wayfinder must beat Dolphin, the user's current file manager, on the measures in section 2. Only then will the user consider making it the default.

**Stability first:** every step is measured before and after, and reverted if it doesn't help. Look and behaviour stay as they are, except where Material 3 Expressive says otherwise (section 3, M3 rules).

**Never** make Wayfinder the default file manager, and never run `xdg-mime default …`. That is the user's decision alone. The installer and bench scripts must not touch MIME associations. The only exception is the user's own choice in the running app: "Always use" in Open With, for file types only (`docs/startup-open-properties-plan.md`, D3).

Rules for the implementer: follow `AGENTS.md` and `docs/workflows/`. Run `./gradlew :app:build` after every step. Never run git commands that write. Add no new dependencies: Coil, Skia, ffmpeg and the JDK are already here. One step at a time, with numbers recorded in the tracker (section 5).

---

## 1. What was found

### 1.1 Seen in the recording

| # | Symptom | When |
|---|---|---|
| S1 | The window first appears half black, half light grey, for about 0.4 s before the UI draws | Every launch |
| S2 | Light-grey areas for about 0.5 s when a second window opens or closes and the tiling manager resizes the windows | New window, resize |
| S3 | Type icons first, thumbnails later, even in folders opened seconds before (Videos, Downloads, Pictures) | Every folder visit, and when scrolling back |
| S4 | The first seconds after launch feel sluggish | After launch |

### 1.2 Measured on this machine

The installed distributable was run with a copy of the user's settings (start in Home, grid, hidden files shown). The machine has 8 cores, 15 GB of RAM and about 2 GB free.

**Startup timeline** (seconds after the JVM starts, from `-Xlog:class+load`):

| Time | Event |
|---|---|
| 0.16 | `main` starts |
| 0.56 | Skia native library loads |
| 1.02 | Window created |
| 1.15 | Skia drawing layer created |
| 1.61 | `BrowserViewModel` created, on the UI thread, inside the first composition |
| 2.08 | `AppRoot` composes |
| 2.78–2.94 | ICU loads: about 160 ms on the UI thread, for the "N items" plural in the status bar |
| 3.55–3.65 | File grid and thumbnail code first composes, roughly the first useful frame |

About 8,500–9,000 classes load at startup, 435 of them lambda classes generated at run time. **None comes from a class-data-sharing archive**: the bundled runtime has no `classes.jsa`, so even the JDK's own classes are parsed at every launch.

**Resources** (sampled from `/proc`):

| Window | CPU time used (all cores) | Memory (RSS) |
|---|---|---|
| 0–2 s | 4.5 s | 282 MB |
| 2–10 s | 1.9 s (network scan, repainting) | 321 MB |
| 10–20 s | 0 | 321 MB |
| 20–30 s | 0.3 s (cause unknown; P0 finds it) | 323 MB |

**Findings:**

- **F1, the whole window repaints on every frame during the network scan.** The indeterminate `CircularProgressIndicator` next to "Network" ([Sidebar.kt:375](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/Sidebar.kt#L375)) runs while `NetworkDiscovery` scans. The profiler shows the UI thread swapping buffers continuously.
- **F2, a network scan at every launch, in every window.** The scan probes TCP port 445 on all 254 addresses of the subnet, 8 at a time, with a 250 ms timeout and a 15 ms pause each: up to about 8.5 s.
- **F3, work on the UI thread at startup.** The `BrowserViewModel` constructor runs inside the first composition and calls `loadRoots()`, which reads free space for each root (`statvfs`; a hung mount freezes it, open risk R4). It also reads the settings and account stores and checks the saved tabs with `File.isDirectory`. `main` waits for a `gsettings` process before creating the window.
- **F4, background work competing at startup:** the directory index walk of Home (up to 1,500 folders), cache cleanup, and the drive and folder watchers all start together with the first folder load.
- **F5, thumbnails are never ready on the first frame.** Each cell first runs `produceState { vm.thumbnailSource(e) }`, a coroutine hop to the IO threads. So the first frame always shows the type icon, which stays until Coil's `onSuccess` flips a flag. Cells that scroll back into view start over.
- **F6, full-resolution decodes, every time.** On desktop, Coil decodes with Skia, which cannot decode at a reduced size (`org.jetbrains.skia.Codec` has no scaled decode). Nothing is saved to disk for images. Downloads has 86 images (65 MB, the largest 8.7 MB). A 24-megapixel photo needs about 96 MB of temporary memory to decode.
- **F7, the shared thumbnail cache is ignored.** `~/.cache/thumbnails`, the freedesktop standard that Dolphin (through KIO), Nautilus and Thunar use, already holds 2,331 normal (128 px), 196 large (256 px) and 94 x-large (512 px) thumbnails. Most were made by Dolphin.
- **F8, every visible cell recomposes on any state change.** `GridCell(vm, s, tab, e, …)` and `EntryRow(vm, s, tab, e, …)` receive the whole `AppState`. Any change, such as a toast, the scan flag, a found host or a progress tick, recomposes every visible row and its thumbnail logic.
- **F9, grey frames.** The AWT window is shown before Compose has drawn anything, and its default background is light grey. The black half is the GL surface before its first frame.

### 1.3 Animations

The original Android app had the same 5 animation calls as the port: the scrollbar fade ([AdaptiveHelpers.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/AdaptiveHelpers.kt)) and the tab-drag spring ([TitleBar.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/TitleBar.kt)). The port lost none. On Android, the motion came from the system (activity transitions, the overscroll stretch, ripples). Adding motion is a separate design task and not part of this plan. Any animation must stop when it has finished; nothing may animate while the app is idle.

### 1.4 Other observations

- Master plan phases 9–12 are still open. The risks in `docs/reviews/` remain, and two of them are confirmed by the findings above: R4 (free space read on the UI thread, now also at startup) and R5 (index walk at startup).
- The duplicate-looking jar names in `lib/app` (for example two `savedstate-compose-desktop` versions) are JetBrains redirect stubs with no overlapping classes. Not a problem.
- The runtime image is 165 MB (`includeAllModules = true`).

---

## 2. Targets: beat Dolphin

Dolphin is measured on the same machine with the same folders, using the bench script (P0.3), and Wayfinder must match or beat each row. Numbers are medians of 5 runs, with the page cache warm (one throwaway run first). The Dolphin column is filled in at P0.4.

| Metric | How measured | Wayfinder now | Dolphin | Target |
|---|---|---|---|---|
| M1 Launch to window shown | bench script: process start until Hyprland lists a window with the process's PID | – | – | ≤ Dolphin |
| M2 Launch to first full frame (folder listed) | Wayfinder: trace (P0.1); both: frame-stepped screen recording (P0.5) | ≈ 3.6 s to grid composition (with logging) | – | ≤ Dolphin + 0.2 s; absolute ≤ 1.0 s |
| M3 Grey or blank frames at launch, new window or resize | frame-stepped recording | 0.4–0.5 s | – | none |
| M4 Thumbnails of a folder visited this session | recording, revisit Downloads | icons, then pop-in | – | complete on the first frame |
| M5 Thumbnails of a folder Dolphin has already thumbnailed | recording, first visit | full decode of each image | – | visible cells complete in ≤ 150 ms |
| M6 CPU while idle (10 s, window open, nothing happening) | `/proc/<pid>/stat` | 0–0.3 s per 10 s | – | ≤ Dolphin; aim 0 |
| M7 Memory (RSS) after opening Home, Downloads, Pictures | `/proc/<pid>/status` | ≈ 320 MB (Home only) | – | ≤ 300 MB. Matching Dolphin is not realistic for a JVM app; see below |
| M8 New window (Ctrl+N) to full frame | trace and recording | ≈ 0.5 s, with grey | – | ≤ 300 ms, no grey |
| M9 Scrolling 10,000 files (grid, list, details) | trace frame times (P0.2) | not measured | – | no frame over 16 ms after warm-up |

Honest limits: JVM, AWT and Skia start-up costs about 0.3–0.4 s even with an AOT cache, so Dolphin may still win M1 on a cold start. Wayfinder can win M3–M6 and M8–M9 outright. A JVM app will use more memory than Dolphin; M7 aims to keep it bounded on this RAM-tight machine, not to beat Dolphin. The final comparison is reported to the user exactly as measured, wins and losses.

---

## 3. Steps

Do them in this order. Risk: low (L), medium (M) or high (H).

**M3 rules** (Material 3 Expressive). These apply whenever a step touches UI. Use the components that ship in the bundled `material3` (it includes `LoadingIndicator` and `MotionScheme`).

- **Determinate when progress is known.** A wait whose progress is known uses a determinate progress indicator, which only redraws when the value changes. Unknown waits of a few seconds use `LoadingIndicator`; long operations use the existing linear indicators.
- **No indicator for short waits.** Show a loading indicator only if the wait has lasted more than about 300 ms, so fast loads don't flash one.
- **Placeholders keep the layout.** The type icon on the `surfaceContainerLow` tile stays as the thumbnail placeholder, and the thumbnail replaces it in place, without a crossfade, as in the original app.
- **No change to colours, shapes, type or spacing** as a side effect of performance work. Window backgrounds use the theme's `surface` colour.
- **Motion that ends.** Existing motion (scrollbar fade, tab-drag spring) is kept unchanged.

### P0. Measurement (do first)

**P0.1 Startup trace.** This is master plan step 11.4, extended. With `-Dwayfinder.trace=true`, print one line per milestone in milliseconds since JVM start (`ManagementFactory.getRuntimeMXBean().uptime`, loaded only while tracing):
- `main`
- `window created`
- `view model ready`
- `first composition`
- `first listing shown` (active tab's entries non-empty and composed)
- `first frame after listing` (one `withFrameNanos` after it)
- `thumbnails settled` (the time of the last thumbnail load among cells visible in the first 3 s)

With tracing off, these calls do nothing and allocate nothing. Risk L.

**P0.2 Frame times.** In trace mode, log frames that take more than 16 ms, with their duration. Do it by timing the existing frame dispatch (a `withFrameNanos` loop would itself request frames, so it must not be used). Idle CPU (M6) is measured from outside the process instead. Risk L.

**P0.3 Bench script** `packaging/bench.sh` (the user runs it). For `wayfinder` or `dolphin`, it runs 5 launches after one warm-up launch. Each launch opens `~/Downloads`. Wayfinder uses throwaway `wayfinder.configDir` / `cacheDir` / `dataDir` with a copy of the user's settings; Dolphin uses its normal config and is only read. The script records M1 (PID match in `hyprctl clients -j`), M6 and M7 from `/proc`, and closes the process afterwards. `--jfr` adds a Flight Recorder profile for Wayfinder. It never touches `~/.config/wayfinder`, Dolphin's config, or MIME defaults. Risk L.

**P0.4** Record the baselines for both apps in the tracker.

**P0.5 Recording protocol** for M2–M5 and M8, which a script can't see: the user records with the same recorder as before (60 fps). The steps are: launch, open Downloads, Pictures, back to Downloads, Ctrl+N, close. Frame-stepping with `ffmpeg … -vf fps=60,…` gives the timings. Do this for Dolphin once and for Wayfinder after each phase.

**P0.6** Find the 0.3 s CPU blip between 20 and 30 s (JFR in P0.3). It may be a GC, the directory index or a watcher. Fix it only if it repeats.

### P1. No grey frames (S1, S2, F9)

**P1.1 Theme before the window.** Start the `gsettings` dark-mode read on a background thread at the top of `main`, and join it just before the first window is created. Risk L.

**P1.2 Theme background on AWT.** Set the background of the window, root pane and content pane to the theme's `surface` colour before the window is shown, and again whenever the theme changes. A resize then exposes the app's colour, not grey. Risk L.

**P1.3 Compose before showing.** Compose renders nothing while a window is hidden, but it does compose. So create each `Window` with `visible = false`, let the first composition (and the P2.6 listing) finish, then make it visible. Show it anyway after 1.5 s as a safety net. Applies to new windows too.

Check on Hyprland: does any black frame remain? If the GL surface still flashes black for a frame, try clearing to the `surface` colour through Skia's layer background. If that isn't possible, a dark-on-dark frame is accepted and recorded. Also check that the window is still placed and focused correctly, with `_JAVA_AWT_WM_NONREPARENTING` set. Risk M.

### P2. Do less at startup, and do the rest in parallel (S4, F2–F4)

**P2.1 Network discovery on demand (decision D1).** No scan when a window opens. Scan when the user expands the Network section, opens `network://`, or clicks Rescan. Risk L.

**P2.2 One discovery for the whole app.** Move `NetworkDiscovery` and its host list into a process-wide object (like `SharedUi`). It stops when the last window closes. Risk M.

**P2.3 Determinate scan progress (M3 rule).** The scan knows how many addresses it has probed. Expose that as a fraction and show a determinate circular indicator, which redraws only when the value changes, instead of the spinning indeterminate one. Check every other `CircularProgressIndicator` and `LinearProgressIndicator` that has no progress value: each must only be composed while its work runs, and the folder-loading ones use the 300 ms delay rule. Confirm with M6 that idle CPU is 0. Risk L.

**P2.4 Free space off the UI thread (fixes R4).** `loadRoots()` builds the root list without free space, then fills each `subtitle` from `Dispatchers.IO` with a timeout of about 1 s per mount. The same applies in `refreshMounts()`. Risk L.

**P2.5 Background work after the first frame.** Start the directory index, cache cleanup, drive watcher and account refresh 1 s after "first frame after listing". The index walk runs on `Dispatchers.IO.limitedParallelism(1)`. Nothing on the first frame may depend on them. Risk L.

**P2.6 List the first folder in `main`.** At the top of `main`, on a background thread, read the settings and list the active tab's folder (local folders only), using the same `FileRepository` code as `load`. `BrowserViewModel.load` takes that result only for the first load of the active tab, and only if the path matches and the folder's modification time hasn't changed. Otherwise it lists as now. Hidden-file filtering and sorting are applied exactly as for a normal load. Risk M.

**P2.7 Warm ICU and Coil in the background.** In `main`, on one background thread: format one ICU plural message and build the image loader (P4.1). This takes ICU's 160 ms off the UI thread. Risk L.

**P2.8 A pure-state constructor.** Keep `BrowserViewModel`'s constructor to pure state setup. I/O (the saved-tab checks, account stores, `ServerStore`) moves to P2.6's thread or to after the first frame. `BrowserViewModelDesktopTest` must keep passing. Risk M.

### P3. Faster JVM start

**P3.1 AOT cache (JDK 25+, JEPs 483, 514 and 515).** In `packaging/install.sh`, after copying the app (the cache checks the jars' size and modification time, so it must be made from the installed copy, which must not be touched afterwards):
1. **Training run.** Add `-XX:AOTCacheOutput=<app>/wayfinder.aot -Dwayfinder.training=true` to `lib/app/wayfinder.cfg` and launch the installed app itself, so the classpath is exactly the one used later. In training mode, the app opens a throwaway folder tree that `install.sh` creates (images, a video, subfolders). It switches through grid, list and details, scrolls, opens a context menu, the command palette and Quick Look, then exits by itself after about 6 s. It uses throwaway `wayfinder.*Dir` paths and writes no user settings. A window is visible during this run; `install.sh` says so beforehand.
2. **Use the cache.** Replace the training options in the `.cfg` with `-XX:AOTCache=<app>/wayfinder.aot`. Use the `.cfg`, not `JAVA_TOOL_OPTIONS`, which also prints a notice on every launch.
3. **Safety.** If the training run fails, the installer continues without a cache and says so. Check that the app starts if `wayfinder.aot` is deleted or corrupted (the JVM should warn and continue).

Keep this only if M2 improves by at least 25 %. Risk M.

**P3.2 Only if P3.1 fails:** plain AppCDS (`-XX:ArchiveClassesAtExit` on the training run, `-XX:SharedArchiveFile` afterwards). Risk L.

**P3.3 Trim the runtime (decision D3).** Replace `includeAllModules = true` with the output of `./gradlew :app:suggestRuntimeModules`, plus the modules loaded through reflection or services:
- `jdk.crypto.ec` and `jdk.crypto.cryptoki` (TLS for OneDrive, Dropbox, WebDAV and FTPS);
- `java.naming` and `jdk.naming.dns`;
- `jdk.security.auth` and `java.security.jgss` (SMB);
- `jdk.unsupported`, `jdk.zipfs`, `jdk.charsets`, `jdk.localedata`;
- `java.management` (the P0.1 trace);
- `jdk.jfr` (the bench script's `--jfr`).

Verify by running each protocol once (SMB, WebDAV, FTP/FTPS, OneDrive, Dropbox sign-in), plus ZIP, PDF and media previews, and by searching the run's output for `NoClassDefFoundError`. Do this after P3.1, then rebuild the AOT cache. Risk M.

**P3.4 Memory and GC flags (for M7, measure only).** Try `-Xms128m` (fewer young collections at startup). Try `-XX:G1PeriodicGCInterval=30000` with a lower `-XX:MaxHeapFreeRatio`, so memory goes back to the system while idle; this machine runs close to its RAM limit. Keep a flag only if the bench shows a gain in M2 or M7 with no loss elsewhere. Do not raise the maximum heap. Risk L.

Not planned: GraalVM native image (reflection configuration for Compose, AWT, smbj, BouncyCastle and PDFBox makes it high risk) and ProGuard optimisation (reflection in smbj, BouncyCastle, OkHttp and PDFBox).

### P4. Thumbnails (S3, F5–F7)

**P4.1 One configured image loader.** Call `setSingletonImageLoaderFactory` once per process (from `main`), with:
- a memory cache with a fixed cap of 160 MB (a 256 px thumbnail is about 256 KB, so roughly 600 thumbnails). Coil's memory cache holds Skia bitmaps, which sit outside the Java heap, so count it towards M7;
- decode parallelism of `max(2, cores / 2)`;
- no crossfade (M3 rule);
- Coil's own disk cache off, since P4.3 replaces it.

Risk L.

**P4.2 Thumbnails ready on the first frame.**
- **Model.** Remove the `produceState` hop. The cell builds a cheap model straight from the `FileEntry`, with no I/O: `Thumb(path, size, modified, kind, bucket)`. The bucket is the requested pixel size rounded up to 128, 256 or 512, the freedesktop size classes. Grid zoom then decodes again only when it crosses a class.
- **Keyer.** Register a Coil `Keyer` for `Thumb`. Without one, Coil does not memory-cache custom models, so this step would silently do nothing.
- **First frame.** Coil checks its memory cache synchronously during composition when the size is fixed, so a cached thumbnail draws on the first frame. Verify this with a UI test that loads a thumbnail, disposes the cell and composes it again, then checks there is no frame with the icon.
- **Placeholder.** Show the type icon only while the painter state (from `rememberAsyncImagePainter`) is `Loading` or `Error`, not based on an `onSuccess` flag.
- **Safety checks** done in `thumbnailSource` today (regular file, not a symlink, remote size limits) move unchanged into P4.3's fetcher.

Risk M.

**P4.3 A Coil fetcher and decoder backed by the shared freedesktop cache (decision D2: read and write).** This is shared with Dolphin, so each app benefits from the other's work. For a `Thumb`:
1. **Lookup.** Read `~/.cache/thumbnails/{normal|large|x-large}/<md5 of the file URI>.png`, choosing the smallest class at or above the bucket, then larger ones. Use it if its `Thumb::MTime` text chunk equals the file's modification time in whole seconds, and its `Thumb::Size` (when present) equals the file size.
2. **URI key.** It must be byte-identical to what GLib and KIO compute: `file://` followed by the absolute path. Every byte outside the unreserved characters and `!$&'()*+,;=:@/` is percent-encoded with uppercase hex. Write this as a pure, tested function. Check it, read-only, against at least 20 existing thumbnails in `~/.cache/thumbnails/normal`: read each one's `Thumb::URI`, compute the key, and compare with the file name. Include names with spaces and non-ASCII characters (there are Urdu folder names on this machine).
3. **Miss, images.** Decode with Skia as now, apply the EXIF orientation (thumbnails are stored upright), and scale to the size class keeping the aspect ratio: longest side 128, 256 or 512. Encode PNG with Skia, then insert `tEXt` chunks for `Thumb::URI`, `Thumb::MTime`, `Thumb::Size` and `Software` after `IHDR`, using a pure, tested chunk writer with CRC32 from `java.util.zip`. Write to a temporary file in the same folder and rename it into place. File mode `0600`, folder mode `0700`, as the spec requires.
4. **Miss, videos.** Use the existing `MediaThumbnails.videoFrame`, then the same PNG write. The old JPEG frame cache in `AppDirs.cache/thumbs` is used for remote files only.
5. **Failure.** Write the spec's failure marker under `fail/wayfinder-<version>/` (a 1×1 PNG with `Thumb::URI` and `Thumb::MTime`), so broken files aren't retried on every visit.
6. **Exclusions.** Never thumbnail files inside `~/.cache/thumbnails`. Remote files (SMB, WebDAV, FTP, cloud) and files inside archives keep the existing private cache in `AppDirs.cache/thumbs`.
7. **Check with Dolphin.** A thumbnail Wayfinder writes must be shown by Dolphin without regenerating it (the PNG's modification time stays unchanged after Dolphin views the folder), and the other way around.

Risk M.

**P4.4 Bound memory during decodes.** At most 2 decodes of images over 12 megapixels at a time (each needs up to about 100 MB of temporary memory). Smaller images use the normal parallelism. Risk L.

**P4.5 Visible first.** Coil already cancels requests for cells that scroll away. Check that the lazy grid's prefetch queues no more than the next row or two. Risk L.

### P5. Less recomposition, cheaper frames (F8, F1; decision D4)

**P5.0 Re-include the UI tests first.** Port the gated tests that cover what P5.2 changes: `qa/KeyboardFocusNavigationTest`, `qa/MarqueeSelectionUiTest`, `qa/SelectionToolbarUiTest`, `qa/KeyboardShortcutsUiTest`, `qa/DetailsColumnsCustomizationTest`. This is master plan Phase 12 work brought forward. Log each one in the master plan's test-debt table. Risk M (the work is the porting).

**P5.1 Measure.** Turn on Compose compiler reports (`composeCompiler { reportsDestination; metricsDestination }`) and list the unstable parameters of `GridCell`, `EntryRow`, `TreeItem` and the column-view rows. In trace mode, count recompositions per row with a `SideEffect` counter, then open Downloads and trigger a toast. Record the counts. Risk L.

**P5.2 Narrow what each row receives.** Instead of `s: AppState` and `tab: TabState`, each row gets only what it draws: `selected`, `focused`, `cut`, its marks, `dropHover`, `isRovingTarget`, and the few settings it reads. These are computed once in the list composable. Callbacks keep going through `vm`. Mark `FileEntry` and other truly immutable value types `@Immutable`. Pass if P5.1's counts drop to only the rows that actually changed, and all P5.0 tests pass. Risk M.

**P5.3 Fewer `AppState` updates.** Throttle operation progress to at most 10 updates per second. Update `network` and `scanning` only when the value changes. If P5.1 shows that toasts cause recomposition, move them out of `AppState` into their own holder. Risk L.

**P5.4 Motion that ends.** Confirm with M6 that nothing animates while idle, including the scrollbar fade. Risk L.

### P6. Folder loading

**P6.1 Measure** `listAny` for Home, Downloads and a 10,000-file folder (trace: click to entries shown). Fix only what the numbers show.

**P6.2 Remember recent listings.** Keep the last 32 local folder listings in memory: path, the folder's modification time, the entries.
- **Revisits.** Back, forward and sidebar folders already visited show the remembered listing immediately (thumbnails come from P4's memory cache), then refresh in the background.
- **Staleness.** A folder's modification time changes when entries are added, removed or renamed, but not when a file inside is edited. So sizes and dates can be briefly stale until the background refresh replaces them; this is accepted.
- **Behaviour.** Selection and scroll restore behave exactly as now, and hidden-file filtering and sorting are applied after the cache.

Risk M.

**P6.3 List on hover (only if P6.1 shows listing as a visible delay).** When the pointer rests on a sidebar folder for 150 ms, list it into the P6.2 cache. Local folders only. Risk L.

### P7. Several windows

**P7.1 Share across windows:** one image loader (P4.1), one discovery (P2.2), one drive watcher and roots list. A new window then only composes its own UI. Risk M.

**P7.2** New windows follow P1.3. Target M8.

### P8. Final comparison

Run P0.3 and P0.5 for both apps and fill in the final tracker row. Report to the user, measure by measure, where Wayfinder beats Dolphin and where it doesn't. Making it the default is then the user's decision; give no command and change no setting.

---

## 4. Decisions (user, 2026-12-07)

| # | Question | Decision |
|---|---|---|
| D1 | Scan the network only on demand, not at launch | Yes |
| D2 | Read and write the shared freedesktop thumbnail cache | Yes |
| D3 | Trim the bundled Java runtime (165 MB to about 60 MB) | Yes |
| D4 | Restructure how rows and grid cells receive state (P5.2) | Yes |
| – | Default file manager | Dolphin for now. Only the user changes it, and only if Wayfinder beats Dolphin |

---

## 5. Tracker

Fill in from the bench script and the recordings (medians of 5).

| Run | M1 window | M2 first frame | M3 grey | M4 revisit thumbs | M5 cached thumbs | M6 idle CPU / 10 s | M7 RSS | M8 new window | M9 slow frames | Kept? |
|---|---|---|---|---|---|---|---|---|---|---|
| Dolphin | | | | | | | | | | – |
| Wayfinder baseline | 2681 ms | 3108 ms | 0.4–0.5 s | pop-in | full decode | 10 ms | 445 MB | ≈0.5 s | | – |
| After P1 + P2 | 2407 ms | 2893 ms | to record | | | 10 ms | 438 MB | | | yes |
| After P3 (+ P2.8) | 726 ms | 1105 ms | to record | | | 10 ms | 304 MB | | | yes |
| After P4 | 742 ms | 1101 ms | to record | to record | to record | 10 ms | 270 MB | | | yes |
| After P5 | | | | | | | | | | |
| After P7 | | | | | | | | | | |
| Final (P8) | | | | | | | | | | |

M1, M6 and M7 are from `packaging/bench.sh` on `~/Downloads` (medians of 5, throwaway settings and thumbnail cache). M2 is the trace's "first frame after listing", counted from JVM start.

**Checklist**

- [x] P0.1 · [x] P0.2 · [x] P0.3 · [ ] P0.4 (Dolphin: user) · [ ] P0.5 (user) · [ ] P0.6
- [x] P1.1 · [x] P1.2 · [x] P1.3 (recording check: user)
- [x] P2.1 · [x] P2.2 · [x] P2.3 · [x] P2.4 · [x] P2.5 · [x] P2.6 · [x] P2.7 · [x] P2.8
- [x] P3.1 · [-] P3.2 (not needed) · [x] P3.3 (protocol checks: user) · [ ] P3.4
- [x] P4.1 · [x] P4.2 · [x] P4.3 (Dolphin cross-check: user) · [x] P4.4 · [ ] P4.5
- [ ] P5.0 · [ ] P5.1 · [ ] P5.2 · [ ] P5.3 · [ ] P5.4
- [x] P6.1 · [-] P6.2 (not worth it) · [-] P6.3
- [ ] P7.1 (image loader and discovery shared; drive watcher and roots not yet) · [ ] P7.2
- [ ] P8

**Implementation notes**
- P2.8: the slow part of the constructor was building the SMB client (BouncyCastle) and the HTTP clients (trusted certificates). They are now built on first use; view-model setup went from about 300 ms to 10 ms.
- P2.1: the Network section has no expand control, so a scan starts on opening a network location or pressing Rescan.
- P1.2: colouring the AWT components had no effect, and the light-grey strip remained. The native window takes Swing's `control` colour at creation, so that default is now set to the theme colour first. Verified by frame captures on Hyprland (dark theme). The black rectangle that remained was the size first asked for, so on Hyprland the window now asks for 1×1 and the tiling sets the real size. Captures in light and dark theme show one colour until the UI appears.
- P3.1: uses the two-step form (`AOTMode=record`, then `create`) through the installed launcher. A damaged or missing cache prints JVM warnings and the app still starts. The cache is about 90 MB.
- P3.3: the runtime is 114 MB, not the estimated 60 MB.
- P4.2: an explicit memory cache key does the job of the planned `Keyer`.
- P4.3: Dolphin stores `Thumb::URI` compressed (`zTXt`); the reader handles it. All 2,620 existing thumbnails on this machine match the computed key. Failure markers are written for images only.
- P6.1: listing takes 2–5 ms for Home and Downloads and about 40 ms for 10,000 files, so no listing cache.

**Manual checks after each phase** (user, on the installed app, re-run `./packaging/install.sh` first):
- launch from the app launcher and from a terminal;
- open Home, Downloads, Pictures and Videos, then go back to each;
- open a second window and close it;
- resize by tiling;
- scroll a large folder;
- leave the app idle for 10 s and watch its CPU in a system monitor.

**Suggested commit messages** (the user commits):

| Phase | Message |
|---|---|
| P0 | `Performance: startup trace and bench script` |
| P1 | `No grey window frames` |
| P2 | `Lighter startup: on-demand network scan, background roots` |
| P3 | `AOT cache and trimmed runtime in the installer` |
| P4 | `Thumbnails: shared freedesktop cache, ready on first frame` |
| P5 | `Rows receive only what they draw` |
| P6 | `Instant revisits` |
| P7 | `Shared services across windows` |

---

## 6. Review log (three rounds before presenting)

**Round 1: does each step work as written?**
- *P1.3 (was "show after the first frame"):* Compose Desktop draws nothing while a window is hidden, so waiting for a drawn frame would always hit the timeout. Changed to: compose while hidden, show, and colour every pre-frame surface.
- *P4.2:* Coil does not memory-cache a custom model without a `Keyer`, so the step would have had no effect. Added the `Keyer` and a test.
- *P4.3:* the cache key must match GLib and KIO byte for byte, or none of Dolphin's thumbnails are found. Added the exact encoding rule and a read-only check against existing thumbnails, including non-ASCII names. Skia's PNG encoder can't write text chunks, so a small tested chunk writer was added. Thumbnails must be stored upright, so EXIF orientation was added.
- *P3.1:* the AOT cache is invalid if the jars' modification times change, and a different classpath order also breaks it. The cache is now built by the installed launcher itself, after copying. `JAVA_TOOL_OPTIONS` was dropped because it prints a notice on every launch.
- *P0.2:* a `withFrameNanos` loop to count idle frames would itself cause frames. Idle is now measured from `/proc`.

**Round 2: is the comparison with Dolphin fair, and is stability kept?**
- Added the Dolphin column, the bench script (M1, M6, M7) and a recording protocol (M2–M5, M8), because no script can see "fully drawn" in Dolphin.
- Added memory (M7): the JVM app uses about 320 MB while the machine has about 2 GB free. Dolphin will likely win on memory, and the plan says so instead of promising otherwise.
- Added P5.0: the restructuring in P5.2 is only safe once the gated keyboard, marquee and selection UI tests run again.
- Extended P3.3's module list with `java.management` and `jdk.jfr` (needed by P0) and a per-protocol check, since trimming fails only at run time.
- Dropped `-XX:+UseStringDeduplication` (no evidence it helps). Added idle memory return, given the tight RAM.
- The installer's training run shows a window, so the user is told beforehand. Nothing ever changes MIME defaults.

**Round 3: does it follow Material 3 Expressive, and does it stay faithful to the original app?**
- The scan's progress is known (254 addresses), so it uses a determinate indicator. That is both the M3 rule and cheaper, since it only redraws on change.
- Loading indicators wait about 300 ms, so fast loads don't flash one. Unknown short waits use `LoadingIndicator`, which ships in the bundled `material3`.
- Thumbnails replace the icon placeholder in place, without a crossfade, as in the original app. No colour, shape or type changes.
- P1.2 uses the theme's `surface` colour, not a hardcoded dark colour, so light theme works too.
- Animations: no new motion is added under the banner of performance. Existing motion is kept and must end.
