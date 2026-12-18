# Plan: startup fade, fast file opening, Properties and default apps

Status: implemented 2026-12-08 except the measurements (B0, E2) and the manual checks (C4, A2); see section 6. The user answered Q1–Q4 on 2026-12-08 (section 7). The plan was hardened in 3 review rounds, then grilled in 4 more so that a smaller model can carry it out (section 8). It continues `MASTER PLAN.md` and `docs/performance-plan.md`.

**The issues:**
1. At launch, the plain window colour switches to the full UI in one frame. It should fade in quickly, with Material 3 motion.
2. Opening an image (double-click or Enter) takes 1–2 s for the viewer to appear. It must be at least as quick as Dolphin.
3. The Properties dialog is too tall, scrolls oddly, and its Checksums section looks empty. In addition, Open With needs a way to set the default app for a file type.

**Rules for the implementer.**
- Follow `AGENTS.md` and `docs/workflows/`. Run `./gradlew :app:build` after every step. Never run git commands that write. Add no new dependencies.
- Do one step at a time. Measure before and after, write the numbers in the tracker (section 6), and revert any step that doesn't help.
- Never make Wayfinder the default file manager.
- Never set a default app in the user's real configuration (`~/.config/mimeapps.list` or any other `*mimeapps.list`). Tests use throwaway folders (step D6). Only the user sets defaults, by using the finished feature.
- **Stop and ask the user** when a step says so, or when the code doesn't match what this plan says (file, line, function or behaviour). Line numbers are from 2026-12-08 and may have moved; find the code by the names given.

---

## 1. What was found

### 1.1 Startup reveal (issue 1)

- `WayfinderWindow` in [Main.kt](../app/src/main/kotlin/com/droid/wayfinder/Main.kt) keeps the window hidden until the first folder is listed, then sets `visible = true`. There is also a 1.5 s safety timeout.
- Before Compose draws, the native window shows `wayfinderColorScheme(dark).surfaceContainerLowest`, set by `setNativeBackground`.
- Compose then draws the full UI in one frame. There is no fade.
- The window appears (M1, 742 ms) about 360 ms before the first frame with content (M2, 1101 ms). **A fade that starts when the window is shown would therefore be over before anything is drawn**, so the fade must start at the first drawn frame (step A2).
- In the bundled Material 3 (1.13.0), `MaterialTheme.motionScheme.fastEffectsSpec()` is a spring with damping ratio 1.0 and stiffness 3800, the M3 "fast effects" token. An alpha animated with it settles in about 110 ms. The theme doesn't set a motion scheme, so it uses the standard one, whose effects springs are the same as the expressive scheme's.
- `gsettings list-recursively org.gnome.desktop.interface` returns `color-scheme` and `enable-animations` in one process call (currently `'prefer-dark'` and `true`).

### 1.2 Opening an image (issue 2)

**Path in Wayfinder:**
1. `BrowserViewModel.openSelection` → `open` → `openFile` emits `UiEvent.OpenFile(path)`.
2. `AppRoot` collects it ([AppRoot.kt:359](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/AppRoot.kt#L359)) and calls `DesktopOpen.open`.
3. `DesktopOpen.open` runs `xdg-open <file>` on `Dispatchers.IO`.

**Facts on this machine:**
- The session is Hyprland, so `xdg-open` (xdg-utils 1.2.1) runs in generic mode: a shell script that queries the file type and the default app, parses the app's desktop file, and runs its `Exec` line.
- `~/.config/mimeapps.list` sets the default for `image/png` and `image/jpeg` to GNOME Loupe (`org.gnome.Loupe.desktop`, `DBusActivatable=true`), and Dolphin reads the same file. Loupe is also a D-Bus service: `/usr/share/dbus-1/services/org.gnome.Loupe.service` runs `loupe --gapplication-service`.
- Measured: `xdg-mime query default` takes 28 ms, `gio mime` 10 ms and `gio info` 8 ms. Lookups don't explain 1–2 s.
- `gio open` on a file with no registered app exits with code 2 and opens no window. A 4 KB file of random bytes has type `application/octet-stream`, which has no default and no registered apps here, so it is a safe failure test.
- `wtype`, `ydotool`, `socat`, `jq` and `ffmpeg` are installed.

**Hypotheses** (step B0 decides between them; nothing is fixed before it is measured):

| # | Hypothesis | What B0 shows if it is true |
|---|---|---|
| H1 | Loupe's own cold start is most of the time, for Dolphin too | All launch paths are about equally slow; Dolphin end to end is too |
| H2 | Generic `xdg-open` adds overhead | (a) `xdg-open` is clearly slower than (b) `gio open` |
| H3 | Dolphin starts Loupe through D-Bus activation and benefits from it | After opening from Dolphin, Loupe's command line contains `--gapplication-service`; (b) or (d) beat (c) |
| H4 | Wayfinder passes its own stale `XDG_ACTIVATION_TOKEN` or `DESKTOP_STARTUP_ID` to the viewer | The viewer maps late or without focus when Wayfinder was started with these variables set |
| H5 | The first open in a session pays class loading inside Wayfinder | The trace's `open requested` → `open process started` gap is > 50 ms on the first open only |

### 1.3 Properties dialog (issue 3, from the user's screenshot)

| Symptom | Cause |
|---|---|
| The dialog is almost as tall as the window, with an empty band above Close | `VerticalScrollbarTrack` uses `fillMaxHeight()` ([AdaptiveHelpers.kt:503](../app/src/main/kotlin/com/droid/wayfinder/ui/AdaptiveHelpers.kt#L503)). Inside the dialog's `BoxWithConstraints` ([Dialogs.kt:624](../app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/Dialogs.kt#L624)), which has no height of its own, this stretches the box, and the dialog with it, to the maximum height. |
| Checksums shows a heading with nothing below it | The content column is capped at a fixed 520 dp ([Dialogs.kt:630](../app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/Dialogs.kt#L630)), so the SHA-256 and CRC32 rows sit just below the fold |
| A scrollbar appears although the content nearly fits | The same 520 dp cap |
| The Path box and the dividers run under the scrollbar | No space is reserved for the 12 dp track |
| Uneven gaps between sections | "Image & EXIF" has a 48 dp header row with a copy button; "POSIX" and "Checksums" have a text line with 12 dp top padding |
| The dialog grows while it is open | It opens first and fills in later, with no rows reserved, and `patch()` only updates a dialog that is already showing |

**Other dialogs** (checked 2026-12-08):
- Same fault: Compress ([Dialogs.kt:501](../app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/Dialogs.kt#L501), also capped at 520 dp), ZIP password ([Dialogs.kt:597](../app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/Dialogs.kt#L597)) and Dropbox ([DropboxDialog.kt:389](../app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/DropboxDialog.kt#L389)).
- Not affected: Settings. Its box is `weight(1f)` and deliberately fills its pane. **Don't change Settings.**

### 1.4 Open With (issue 3, second part)

- The dialog ([Dialogs.kt:148](../app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/Dialogs.kt#L148)) lists apps and labels the default with a hardcoded `"Default"`. It offers no way to change the default.
- `DesktopOpen.appsFor` looks only in `~/.local/share/applications` and `/usr/share/applications`. It misses `XDG_DATA_DIRS` folders (Flatpak exports on this machine) and desktop ids in subfolders (`kde/foo.desktop` has the id `kde-foo.desktop`).
- `AppChoice` has no desktop **id**, only a file path, so it can't be passed to `gio mime`.
- `gio info -a standard::description` is **empty** for local files. A type's readable name ("PNG image") comes from shared-mime-info: the first `<comment>` in `/usr/share/mime/<type>.xml`, with `xml:lang` variants for other languages.
- `gio mime TYPE HANDLER` sets the default. `gio mime TYPE` prints either `Default application for “TYPE”: ID` or `No default applications for “TYPE”` as its first line, with `LC_ALL=C.UTF-8`, which `DesktopOpen.output` already sets.
- Wayfinder's desktop entry is `wayfinder.desktop` with `MimeType=inode/directory`.
- The view model already has undo for settings-like actions: `Undo.SidebarModuleToggle`, handled without an operation dialog in `replay()` ([BrowserViewModel.kt:2849](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/BrowserViewModel.kt#L2849)). A toast with `undo = true` shows an Undo action that calls `vm.undo()`.

---

## 2. Targets

| # | Target | How measured |
|---|---|---|
| T1 | The window colour fades into the UI using `fastEffectsSpec()` (about 110 ms; must settle in ≤ 130 ms). The first frame with content is no more than 16 ms later than today. No frame shows a different colour. Nothing redraws after the fade (M6 unchanged). | Trace marks (A1), 60 fps recording, `packaging/bench.sh` |
| T2 | Pressing Enter on an image until the viewer's window is mapped: Wayfinder's median of 5 ≤ Dolphin's, both with the viewer cold and warm. The viewer has focus when it appears. | `packaging/bench-open.sh` (B0) |
| T3 | Properties is as tall as its content, up to what the window allows. A scrollbar appears only on overflow and never covers content. All sections are visible without scrolling when they fit. Rows don't move when values arrive. | UI tests (C0), screenshots |
| T4 | Open With can make the chosen app the default for that type. `gio`, `xdg-mime` and Dolphin then agree. Undo restores the previous default. Never for folders, never for Wayfinder. | Unit tests and an integration test with throwaway folders (D6); one manual check by the user |
| T5 | When no app can open a local file that Quick Look can preview, Quick Look opens it instead of showing an error toast (Q2). | View-model test (B3) |

---

## 3. Design rules (Material 3 Expressive)

The performance plan's M3 rules still apply. For this plan:
- **Motion.** The startup fade uses `MaterialTheme.motionScheme.fastEffectsSpec<Float>()`, the M3 token for fast opacity changes. Don't hardcode a duration or a tween. It only fades (no scale, no slide), runs once per window, and stops when it settles.
- **Placeholders keep the layout.** Values still being computed appear in their final row and are replaced in place.
- **Standard components.** Use an M3 `Checkbox` in a row that is fully clickable with `Modifier.toggleable(role = Role.Checkbox)`, at least 48 dp tall. Keep the existing scrollbar and toasts. No changes to colours, shapes or type.

---

## 4. Order

Phases in this order: **C → A → B → D → E**. C is a self-contained bug fix with tests. A is small. B needs measuring first. D builds on B's changes to `DesktopOpen`.

---

## 5. Steps

Risk: low (L), medium (M) or high (H).

### Phase C. Properties dialog

**C0. Extract the body, then write failing tests.**
1. Move the content of `PropertiesDialog`'s `text = { … }` lambda into `@Composable internal fun PropertiesBody(d: Dialog.Properties, onCopy: (String, String) -> Unit)` in `Dialogs.kt`, with no change in behaviour. `PropertiesDialog` calls it.
2. In `app/src/test/kotlin/com/droid/wayfinder/ui/PropertiesLayoutTest.kt`, add Compose UI tests using `createComposeRule()`, as `ThumbnailFirstFrameTest` does.
   - **Setup.** Build a `Dialog.Properties` for one image entry with `posix`, `space`, `imageInfo` (dimensions only) and `checksums` set. Host the body the way `AlertDialog` hosts its text slot: `Column(Modifier.width(512.dp).heightIn(max = H)) { Box(Modifier.weight(1f, fill = false)) { PropertiesBody(d) { _, _ -> } } }`. Give the CRC32 row and the scrollbar test tags; the scrollbar already has `tag = "propertiesDialog"`, so check what that tag maps to in `VerticalScrollbarTrack` and use it.
   - `fitsWithoutScrollbarWhenThereIsRoom`: H = 1000 dp. The body's height is less than 1000 dp, the CRC32 row is displayed, and no scrollbar node exists or it has zero alpha. Use whichever signal `VerticalScrollbarTrack` gives when `metrics.visible` is false; read it first.
   - `scrollbarDoesNotCoverContent`: H = 300 dp. A scrollbar is shown, and every row's right edge is ≤ the scrollbar's left edge. After `performScrollToNode` on CRC32, CRC32 is displayed.
   - `rowsDoNotMoveWhenChecksumsArrive`: start with `checksums = null, hashProgress = "Computing SHA-256 & CRC32… 10%"`, record the bounds of the SHA-256 row, set the checksums, and assert the bounds are unchanged.

   The first test fails before C1 and C2; the third fails before C3. If dialogs or `weight` can't be composed in the headless test, **stop and ask**.

Risk L.

**C1. One helper that sizes the scrollbar by its content.** Add to [AdaptiveHelpers.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/AdaptiveHelpers.kt):

```kotlin
private val DialogScrollbarGutter = 12.dp

/** A dialog's scrolling body: the scrollbar is as tall as the body and never makes the dialog taller. */
@Composable
internal fun ScrollableDialogBody(
    scroll: ScrollState,
    tag: String,
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    Layout(
        content = {
            // The gutter is always reserved: reserving it only on overflow rewraps text and can loop.
            Column(Modifier.fillMaxWidth().padding(end = DialogScrollbarGutter).verticalScroll(scroll),
                verticalArrangement = verticalArrangement, content = content)
            VerticalScrollbar(scroll, tag = tag)
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val body = measurables[0].measure(constraints)
        val bar = measurables[1].measure(Constraints.fixed(DialogScrollbarGutter.roundToPx(), body.height))
        layout(body.width, body.height) {
            body.place(0, 0)
            bar.place(body.width - bar.width, 0)
        }
    }
}
```

Replace the `Box { Column(…verticalScroll…); VerticalScrollbar(…) }` pattern with it in Properties, Compress, ZIP password and Dropbox. Keep each dialog's spacing (`spacedBy(6.dp)`, `12.dp`, `10.dp` and so on) through `verticalArrangement`. Don't change `VerticalScrollbarTrack` (the file lists rely on its `fillMaxHeight()`), and don't touch Settings. Risk L.

**C2. No fixed height cap.** Remove `heightIn(max = 520.dp)` from Properties and Compress. The `AlertDialog` text slot is weighted, so the window bounds the body; C0's first test confirms it. If the real dialog still overflows the window in the manual check, cap the body at `LocalWindowInfo.current.containerSize.height` (converted to dp) minus 200 dp for the title, buttons and margins. Note the change in the tracker. Risk L.

**C3. Rows that don't jump, headers that match, and opening at the final size.**
- **Placeholder rows** in `PropertiesBody`. For a single regular file, always show the `SHA-256` and `CRC32` rows. While `checksums == null`, both show `hashProgress` as their value (or `properties_calculating` if that is null too), and the separate progress line goes. While image or media info loads, its section shows one row with the existing "Inspecting…" string as the value instead of the bare text line. Use `maxLines = 1` on placeholder values so they take one line, like a hash.
- **Headers.** `PropertiesSectionHeader` gets `Modifier.heightIn(min = 48.dp)`, the text centred vertically and the same padding whether or not there is a copy button. Copy buttons end at the gutter edge, where the Path row's button already sits.
- **Opening at the final size.** Rewrite the start of `BrowserViewModel.showProperties`:

  ```kotlin
  val quick = async(Dispatchers.IO) { /* lstat + space, as today */ }
  val info = if (isInspectableImage) async(Dispatchers.IO) { inspectImageEntry(single) }
             else if (isMedia) async(Dispatchers.IO) { inspectMediaEntry(single) } else null
  withTimeoutOrNull(150) { quick.await(); info?.await() }
  showDialog(Dialog.Properties(entries, posix = …completed value or null, space = …,
      imageInfo = …if completed, imageLoading = info != null && !info.isCompleted, …))
  // Then, for anything not completed: launch { val v = it.await(); patch { … } }
  ```

  Use `isCompleted` together with `getCompleted()` (inside `runCatching`, because an `async` may have failed). Results that arrive before `showDialog` must go into the initial `Dialog.Properties`: `patch()` only updates a dialog that is already showing, so a patch sent earlier would be lost. Assign the info `async` to `imageJob` or `mediaJob` so that `showDialog` still cancels it when another dialog replaces this one. The checksum job doesn't change.

Risk L.

**C4. Check.** All C0 tests pass. The user's manual check: Properties for a folder, an image, a video and several items, in a full-size and a half-size tiled window, light and dark. Risk L.

### Phase A. Fade from the window colour into the UI

**A1. Trace marks.** In `WayfinderWindow`:
- `Trace.mark("window shown")` in a `LaunchedEffect(visible) { if (visible) … }`;
- `Trace.mark("first content frame")` where A2 detects the first draw.

`Trace.mark` only prints the first time a name is used, so the second window logs nothing; that's fine. Record the gap in the tracker. Risk L.

**A2. A drawn overlay that fades out.**
1. **One colour.** In [Theme.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/theme/Theme.kt), add `fun windowBackground(dark: Boolean): Color = wayfinderColorScheme(dark).surfaceContainerLowest`. Make `setNativeBackground` in `Main.kt` use it. The overlay uses it too, so it exactly matches what the native window shows. A different shade would flash.
2. **Desktop settings in one call.** Replace `readSystemDarkMode()` with `readDesktopPrefs(): DesktopPrefs` (`data class DesktopPrefs(val dark: Boolean, val animations: Boolean)`, default `DesktopPrefs(false, true)`). It runs `gsettings list-recursively org.gnome.desktop.interface` once, and a pure function `parseDesktopPrefs(text)` reads the `color-scheme` (contains `dark`) and `enable-animations` (`false` disables) lines. It runs on the same background `FutureTask` as today. Unit-test the parser with lines copied from section 1.1. Master plan Part E rule 1 already allows this one start-up read; update its text from `readSystemDarkMode()` to `readDesktopPrefs()`.
3. **Overlay.** Inside `WayfinderTheme(dark) { … }` in `WayfinderWindow`:

   ```kotlin
   val reveal = remember { Animatable(if (prefs.animations) 1f else 0f) }
   val firstDraw = remember { CompletableDeferred<Unit>() }
   val spec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
   LaunchedEffect(Unit) {
       firstDraw.await()
       Trace.mark("first content frame")
       reveal.animateTo(0f, spec)
   }
   val overlay = windowBackground(dark)
   Box(Modifier.fillMaxSize().drawWithContent {
       drawContent()
       if (!firstDraw.isCompleted && window.isShowing) firstDraw.complete(Unit)
       val a = reveal.value            // read in the draw phase only: animating redraws, never recomposes
       if (a > 0f) drawRect(overlay, alpha = a)
   }) { AppRoot(vm) }
   ```

   - **Frame 1** draws the overlay at alpha 1, which looks exactly like the pre-frame colour. The fade runs from frame 2, so content is never more than one frame later than today.
   - **`window.isShowing`** guards against a draw while the window is hidden.
   - **Don't use `graphicsLayer(alpha)` on the content.** It renders the whole window offscreen during startup, and the colour behind the canvas is undefined.
   - **Input.** `drawWithContent` handles no input, so clicks and keys work during the fade.
   - **Opt-in.** If the compiler asks for an opt-in on `motionScheme`, add `@OptIn(ExperimentalMaterial3ExpressiveApi::class)` to the function.
4. **Behaviour.**
   - Runs once per window, including Ctrl+N windows.
   - A theme change doesn't run it again: the `Animatable` is remembered for the window's lifetime and is already at 0.
   - If the window is shown by the 1.5 s safety timeout, the fade runs then, and the listing appears later as it does today.
   - With animations off, the overlay starts at 0 and nothing animates.
   - The AOT training run fades as well, which is harmless.

Pass: T1. The bench's M2 and M6 are unchanged within noise. The trace shows `first content frame` ≤ 16 ms after the old `first frame after listing`. The user's 60 fps recording in light and dark shows a fade that settles in ≤ 8 frames, with no frame of another colour. Risk L.

**A3. The plain-colour phase itself.** Out of scope. If A1 shows that the roughly 360 ms gap is mostly one identifiable cost, write it in the tracker for a later plan. Don't fix it here.

### Phase B. Open files at least as fast as Dolphin

**B0. Measure** (agent). This opens viewer, Wayfinder and Dolphin windows on the user's screen and moves focus, so **tell the user and wait for their go-ahead before running it.** Add `packaging/bench-open.sh` (bash, same style as `bench.sh`; reuse its `median`).
- **Checks before running.** Hyprland is running (`HYPRLAND_INSTANCE_SIGNATURE` set); `socat`, `jq`, `ffmpeg`, `wtype`, `gio` and `dolphin` exist. **Abort with a message if `pgrep -x loupe` finds Loupe running**: cold runs kill the viewer, and the script must never close the user's own windows.
- **Test folder.** In a `mktemp -d` folder, `ffmpeg -f lavfi -i testsrc2=size=6000x4000 -frames:v 1 test.jpg` creates a 24-megapixel image. The folder holds only that file, so Enter with nothing selected opens it in both apps.
- **Timing helper** `wait_viewer`. Before acting, start `socat -u UNIX-CONNECT:$XDG_RUNTIME_DIR/hypr/$HYPRLAND_INSTANCE_SIGNATURE/.socket2.sock -` in the background, writing to a file. Take `t0=$(date +%s%N)`, act, then poll the file for the first line matching `^openwindow>>([0-9a-f]+),[^,]*,${VIEWER_CLASS},` (default `org.gnome.Loupe`) for up to 10 s. Then:
  - `t1` is the time that line appeared;
  - "focused" means `hyprctl activewindow -j | jq -r .address` equals `0x<address>`;
  - close the viewer with `hyprctl dispatch closewindow address:0x<address>`.
- **Cold and warm.** Cold: after closing, `pkill -x loupe` and wait until it has exited; Loupe was not running when the script started, so this is the script's own viewer. Warm: open again within 5 s of closing, without killing it. Before each series, do one throwaway open for the page cache. 5 runs each; record the median.
- **End-to-end runs.** Send Enter with `hyprctl dispatch focuswindow address:<app window>` then `wtype -k Return`.
  - Wayfinder: start it as `bench.sh` does (throwaway `wayfinder.*Dir` properties, `-Dwayfinder.trace=true`) on the test folder, and keep it open for all runs.
  - Dolphin: `dolphin --new-window <folder>`; at the end close only that window, by its address.
  - In a dry run first, check that Enter opens the image in each app. If it doesn't, send `wtype -k Down` before Return, in both apps.
  - Run the Wayfinder series twice: once normally and once started with `XDG_ACTIVATION_TOKEN=stale DESKTOP_STARTUP_ID=stale` (H4).
- **Dolphin's mechanism (H3).** After one Dolphin open, record `pgrep -a loupe`: `--gapplication-service` means D-Bus activation.
- **Launch paths** (diagnosis only, same timing): (a) `xdg-open`; (b) `gio open`; (c) the desktop file's `Exec` line run directly (`loupe <file>`); (d) `gdbus call --session --dest org.gnome.Loupe --object-path /org/gnome/Loupe --method org.freedesktop.Application.Open "['file://<path>']" "{}"`.
- **Inside Wayfinder (H5).** Add trace marks `open requested` (at the start of `openFile`) and `open process started` (after `ProcessBuilder.start()` returns in `DesktopOpen.run`). `Trace.mark` prints once per name, so these two marks use a counter suffix: `open requested #1`, `#2` and so on.
- **The script never** writes MIME associations, touches `~/.config/wayfinder` or Dolphin's settings, or leaves windows open.

Write all results in section 6. Risk L (the measuring itself).

**B1. Launch with `gio open`** (unless B0 shows (b) slower than (a), in which case keep `xdg-open` and note why).
- **Check that the switch changes no app.** For these types, compare `gio mime <type>` (first line) with `xdg-mime query default <type>`: `image/png`, `image/jpeg`, `video/mp4`, `application/pdf`, `text/plain`, `application/zip`, `audio/mpeg`, `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`, `text/html`, `application/json`. This is read-only and launches nothing. **If any type differs, stop and ask the user.**
- **`DesktopOpen.open`** runs `gio open <path>`. Fall back to `xdg-open` only when `gio` can't be started (`IOException` from `start()`). A non-zero exit from `gio` is the "no app" case (B3), not a reason to retry with `xdg-open`, which in generic mode may open a browser instead.

Risk M.

**B2. Clean environment for child processes.** In `DesktopOpen.run` (used by both `open` and `openWith`): `ProcessBuilder(command).apply { environment().remove("XDG_ACTIVATION_TOKEN"); environment().remove("DESKTOP_STARTUP_ID") }`. Do this even if B0 shows no delay: a stale token can stop the viewer getting focus. Risk L.

**B3. Quick Look as the fallback (Q2).**
- **Routing.** `AppRoot` currently passes open errors to `toasts.show`. Change it to `DesktopOpen.open(e.path) { msg -> vm.onOpenFailed(e.path, msg) }`.
- **`BrowserViewModel.onOpenFailed(path, msg)`.** Let `entry` be the active tab's visible entry with this path. If it exists and its kind is `Image`, `Video`, `Audio`, `Pdf`, `Text` or `Code`, or its extension is in `TEXT_EXTS` (the kinds `QuickLook.kt` previews in full; not `BinaryPreview`):
  - select and focus it, as `toggleQuickLook` does;
  - set `quickLook = path`;
  - toast `open_failed_previewing` ("No app can open this file. Showing a preview.").

  Otherwise, toast `msg` as today. Staged remote files have cache paths that aren't in the tab, so they keep the toast.
- **Tests** in `BrowserViewModelDesktopTest`: an image entry in the tab opens Quick Look; an unknown binary only toasts; a path not in the tab only toasts.

Risk L.

**B4. First-open cost (H5 only).** If the first `open requested` → `open process started` gap is > 50 ms and later ones aren't, call `DesktopOpen`'s pure helpers (not `open`) once in `runAotTraining`. Otherwise skip, and note why. Risk L.

**B5. If H1 holds**, meaning Wayfinder now matches Dolphin but both are slow because of Loupe's own start: report the numbers. T2 is met. Quick Look stays a fallback only (Q2).

Pass: T2 and T5; the 10-type check unchanged; the B0 numbers re-run after B1–B3. Risk M overall.

### Phase D. Set the default app from Open With

**D1. Ids, folders and descriptions** in [DesktopOpen.kt](../app/src/main/kotlin/com/droid/wayfinder/platform/DesktopOpen.kt). Each part below is pure, or takes its folders as parameters so it can be tested.
- `AppChoice` gets `val id: String` (for example `org.gnome.Loupe.desktop`).
- `internal fun applicationDirs(env: Map<String, String>): List<File>`: `$XDG_DATA_HOME` (default `~/.local/share`), then each entry of `$XDG_DATA_DIRS` (default `/usr/local/share:/usr/share`), each with `/applications` added, without duplicates, in that order.
- `internal fun desktopIndex(dirs: List<File>): Map<String, File>`: walk each folder up to 3 levels deep, collecting `*.desktop` files. The id is the path relative to the folder with `/` replaced by `-`. The first folder that has an id wins.
- **`appsFor`** uses the index. It skips entries with `Hidden=true`, skips `NoDisplay=true` unless the entry is the default, skips `wayfinder.desktop`, and reads `Name=` only from the `[Desktop Entry]` group (other groups, such as actions, also have `Name=` lines).
- `internal fun typeDescription(type: String, dataDirs: List<File>, lang: String): String`: the first `<comment>` in `<dir>/mime/<type>.xml` whose `xml:lang` equals the language part of `LANG` (`ur` from `ur_PK.UTF-8`); otherwise the `<comment>` without `xml:lang`; otherwise `type`. A regex is enough; decode `&amp;`, `&lt;` and `&gt;`.
- `internal fun parseDefault(gioMimeOutput: String): String?`: the id after `": "` on the first line if that line starts with `Default application`, otherwise null. The existing default detection uses `substringAfterLast(": ")` on any first line; replace it with this.
- `Dialog.OpenWith` gets `type: String` and `typeDescription: String`. `appsFor` returns them through a small result class.

Risk L.

**D2. The checkbox.** In the `Dialog.OpenWith` branch of `Dialogs.kt`, below the app list:
- a full-width row with `Modifier.toggleable(value = always, role = Role.Checkbox, onValueChange = { always = it })`, `heightIn(min = 48.dp)`, a `Checkbox(always, onCheckedChange = null)` and the text `stringResource(R.string.open_with_always, d.typeDescription)` ("Always use for %1$s files");
- `always` is `remember(d) { mutableStateOf(false) }`, so it is unchecked each time (Q3);
- clicking an app calls `vm.openWithApp(app, d.path, setDefault = always, type = d.type, description = d.typeDescription)`;
- move the hardcoded `"Default"` label into `strings.xml` as `open_with_default_label`.

New strings go in `app/src/main/res/values/strings.xml` with `description` and `[CHAR_LIMIT=…]` like their neighbours: `open_with_always`, `open_with_default_label`, `open_with_default_set` ("%1$s is now the default for %2$s"), `open_with_default_overridden` ("Saved, but %1$s overrides it"), `open_with_default_failed`, `open_failed_previewing`. Risk L.

**D3. Writing the default** (view model and `DesktopOpen`). `vm.openWithApp(app, path, setDefault, type, description)`:
1. `dismissDialog()`.
2. If `setDefault` is false: launch the app as today and stop.
3. **Refuse** (no write; launch anyway) if `type` is blank or `inode/directory`, or `app.id == "wayfinder.desktop"`. The UI makes these impossible, so they are only guards.
4. On `Dispatchers.IO`:
   - `previous = parseDefault(output("gio", "mime", type))`;
   - run `gio mime <type> <app.id>`;
   - verify: `parseDefault(gio mime <type>) == app.id` and `output("xdg-mime", "query", "default", type).trim() == app.id`.
5. **Results:**
   - Verified: if `previous != null && previous != app.id`, `record(Undo.DefaultApp(type, restoreId = previous, otherId = app.id))` and toast `open_with_default_set` with `undo = true`. If there was no previous default, toast without undo (Q4).
   - Not verified: find which file wins by checking, in order, `$XDG_CONFIG_HOME/<desktop>-mimeapps.list` (desktop = lowercase `XDG_CURRENT_DESKTOP`, for example `hyprland-mimeapps.list`) and `kde-mimeapps.list` for a line `type=`. Toast `open_with_default_overridden` with that file name, or `open_with_default_failed` if none is found. Leave those files alone.
6. Launch the app with `DesktopOpen.openWith` **after** step 4, so the file opens in the chosen app.

All `gio` and `xdg-mime` calls go through one `internal` function that takes an environment map, so tests can point `XDG_CONFIG_HOME` and `XDG_DATA_HOME` at temporary folders. Risk M.

**D4. Undo** in `BrowserViewModel`:
- Add `data class DefaultApp(val type: String, val restoreId: String, val otherId: String) : Undo` to `sealed interface Undo`.
- In `replay()`, handle it next to `SidebarModuleToggle`, with no operation dialog: `viewModelScope.launch { withContext(Dispatchers.IO) { DesktopOpen.setDefault(u.type, u.restoreId) }; to.addLast(Undo.DefaultApp(u.type, u.otherId, u.restoreId)); syncUndo() }`.
- Add the same branch to `reverse()` so its `when` stays exhaustive.

Ctrl+Z after setting a default therefore undoes it, which matches how sidebar changes already behave. Risk L.

**D5. Nothing to invalidate.** `gio open` resolves the default itself on every open, so there is no cache to clear. (The earlier draft's cache step is gone; see section 8, round 2.)

**D6. Tests** in `app/src/test/kotlin/com/droid/wayfinder/platform/DesktopOpenTest.kt`:
- **Unit:** `applicationDirs` order and defaults; `desktopIndex` with a temporary tree (`a/x.desktop` gives `a-x.desktop`, and the first folder wins); `typeDescription` with an English and a localized comment and a missing file; `parseDefault` for both first-line forms; `appsFor` skipping `Hidden`, `NoDisplay` and `wayfinder.desktop`; `parseDesktopPrefs` (A2); `Name=` read from `[Desktop Entry]` only.
- **Integration** (skipped with `Assume.assumeTrue` if `gio` is missing):
  - **Setup:** a temporary `XDG_DATA_HOME` with `applications/test-viewer.desktop` (`Type=Application`, `Name=Test`, `Exec=true %f`, `MimeType=image/png;`) and a temporary `XDG_CONFIG_HOME` whose `mimeapps.list` is a **fixture in the test** with `[Added Associations]`, `[Default Applications]` (`text/plain=foo.desktop`) and a comment line. Use a fixture, never a copy of the user's file.
  - **Check:** after setting `image/png` to `test-viewer.desktop`, `parseDefault(gio mime image/png)` returns `test-viewer.desktop`, and `text/plain=foo.desktop` and the `[Added Associations]` group are still in the file. Record whether the comment survives; if GLib drops it, note that in the tracker.
- **View model:** `openWithApp(setDefault = true)` with a fake `DesktopOpen` runner records `Undo.DefaultApp` only when there was a previous default.

Risk L.

### Phase E. Training run and final check

**E1.** In `runAotTraining` ([Training.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/benchmark/Training.kt)), add steps that open and close Properties on the training image (`vm.showProperties()` and `vm.dismissDialog()`), and open and close Open With (`vm.showOpenWith(<training image>)` and `vm.dismissDialog()`). These only read (`gio info`, `gio mime`); never launch an app or write a default from training. The user re-runs `./packaging/install.sh` to rebuild the AOT cache. Risk L.

**E2.** Re-run `bench.sh` (M1, M2, M6, M7) and `bench-open.sh`, fill in the final rows of section 6, and log each phase in the master plan's H.5 table. Report target by target what was met and what wasn't. Risk L.

---

## 6. Tracker

| Run | Fade (frames to settle) | Gap: window shown → first content frame | Enter → viewer, cold: Wayfinder / Dolphin | Warm: Wayfinder / Dolphin | Viewer focused (W / D) | C0 tests | M2 / M6 / M7 |
|---|---|---|---|---|---|---|---|
| Baseline | none (hard cut) | ≈ 360 ms (estimated from M1/M2) | 652 / 646 ms | 701 / 691 ms | 5/5 / 5/5 | not run before the change | 1101 ms / 10 ms / 270 MB |
| After C | | | | | | all 3 pass | |
| After A | | | | | | | |
| After B | | | 667 / 659 ms | 747 / 691 ms | 5/5 / 5/5 | | |
| After D, E | | | | | | | |

Launch paths (B0, median ms, cold / warm, 2026-12-08, old installed build): (a) xdg-open: 877 / 887 · (b) gio open: 822 / 824 · (c) direct exec: 831 / 774 · (d) D-Bus Open: 829 / 843 · Wayfinder with stale token: 723 / 700 · Dolphin's Loupe command line: `/usr/bin/loupe <file>` (no D-Bus activation).

B0 findings: the old build already matched Dolphin within 10 ms, so the reported 1–2 s was not reproduced. H1 holds (Loupe's start dominates), H2 is small (about 60 ms, so B1 stays), H3 and H4 are not supported. Compare the standalone commands only with each other, not with the in-app times.

After B1–B3 (new build): launch paths cold / warm (a) 918 / 905 · (b) 859 / 867 · (c) 820 / 798 · (d) 858 / 862; stale token 690 / 733. Wayfinder's own part is 7–9 ms on the first open and 1–2 ms after, so H5 is false and B4 is skipped. T2: level with Dolphin cold (+8 ms), 56 ms behind warm; the in-app times did not improve, and differences of this size are within the run-to-run variation seen between the two sessions.

**Checklist**
- [x] C0 · [x] C1 · [x] C2 · [x] C3 · [ ] C4 (user)
- [x] A1 · [x] A2 (recording and bench still to do) · [-] A3 (out of scope)
- [x] B0 · [x] B1 · [x] B2 · [x] B3 · [-] B4 (H5 false) · [x] B5
- [x] D1 · [x] D2 · [x] D3 · [x] D4 · [-] D5 · [x] D6
- [x] E1 · [ ] E2

**Notes from implementation (2026-12-08)**
- B1's check: all 10 types resolve to the same app with `gio` and `xdg-mime`. B1 was done before B0; the installed build still uses `xdg-open`, so running `bench-open.sh` **before** `install.sh` still gives the baseline. Revert B1 if (b) turns out slower than (a).
- C1: the scrollbar emits nothing while the content fits, so `ScrollableDialogBody` measures it only when present.
- B0: this Hyprland uses a Lua config, so the script dispatches `hl.dsp.focus` and `hl.dsp.window.close`. It also requires Dolphin to be closed. It has only been syntax-checked. Keys are sent with `hl.dsp.send_shortcut`, not `wtype`, which did not reach Wayfinder (XWayland).
- D3: `MimeDefaults` takes the environment, so tests use real `gio` on throwaway folders instead of a fake runner.
- D6: `gio` drops comment lines when it rewrites `mimeapps.list`; associations are kept. `xdg-mime` ignores an app whose `Exec` is not a real program.

**Manual checks after each phase** (user, after re-running `./packaging/install.sh`):
- launch from the app launcher and from a terminal, light and dark: a quick fade, no flash;
- Ctrl+N: the new window fades the same way;
- double-click and Enter on an image, a video and a PDF;
- Properties for a folder, an image, a video and several items, in a full-size and a half-size window;
- Open With on a PNG with "Always use" checked, then double-click a PNG in Dolphin: it opens in the chosen app; Ctrl+Z in Wayfinder restores the previous app.

**Suggested commit messages** (the user commits):

| Phase | Message |
|---|---|
| C | `Properties: fits its content, scrollbar only when needed` |
| A | `Fade from window colour into the UI at launch` |
| B | `Open files through gio, clean child environment, Quick Look fallback` |
| D | `Open With: set the default app for a file type, with undo` |
| E | `Training run covers Properties and Open With` |

---

## 7. Decisions (user, 2026-12-08)

| # | Question | Decision |
|---|---|---|
| Q1 | Fade speed | The fast spec (≈ 110 ms), following the M3 motion tokens: `fastEffectsSpec()` |
| Q2 | An in-app image viewer for double-click | No, but Quick Look is used as a fallback when no app can open a previewable file (B3) |
| Q3 | "Always use" checkbox when the dialog opens | Unchecked every time |
| Q4 | Undo when there was no previous default | No Undo offered |

**Relation to the performance plan's MIME rule.** `docs/performance-plan.md` says to never run `xdg-mime default`, and that the installer and bench scripts must not touch MIME associations. That still holds for the agent, the installer and every script, including `bench-open.sh`. D3 writes an association only when the user ticks "Always use" in the running app, never for folders and never for Wayfinder, so the user alone still decides the default file manager.

---

## 8. Review log

### First draft: three rounds (summary)
1. **Does each step work?** One colour source for the overlay. The animated value is read in the draw phase only. Content alpha was rejected. The scrollbar is measured at the body's height. The gutter is always reserved. Desktop ids are resolved per the XDG spec. Defaults are read back after writing.
2. **Is the comparison fair, and is stability kept?** Both apps open Loupe, so B compares launch paths. Cold and warm are measured separately. The stale token was added. Tests never touch the real `mimeapps.list`.
3. **M3 and the original app.** Motion-scheme spring, placeholders, a standard checkbox, and no in-app viewer without the user's decision.

### Grilling, round 1: gaps against the code
- **The fade would never be seen.** The first content frame comes about 360 ms after the window is shown, and a 110 ms fade started at `visible = true` would end on a plain colour, a hard cut again. The fade now starts at the first draw while the window is showing (A2).
- `patch()` only updates a dialog that is already open, so results gathered before `showDialog` would be lost. Early results now go into the initial `Dialog.Properties` (C3).
- `standard::description` is empty for local files; checked on this machine. The description comes from shared-mime-info (D1).
- `AppChoice` had no desktop id. Added (D1).
- Settings isn't affected (its box is `weight(1f)`) and is excluded. ZIP password and Dropbox are affected even without a height cap. Added.
- The toast's Undo is wired to the view model's undo stack, not to a callback. Undo uses a new `Undo.DefaultApp` record, following `SidebarModuleToggle` (D4).
- `Trace.mark` prints once per name, so repeated opens need numbered names (B0).
- The existing default detection takes the text after `": "` on any first line, including "No default applications…". Replaced by `parseDefault` (D1).

### Grilling, round 2: contradictions and inconsistencies within the plan
- T1 said "≤ 200 ms" while Q1 chose the fast spec. Now ≈ 110 ms, ≤ 130 ms, ≤ 8 frames at 60 fps, all in agreement.
- The draft's B1 allowed several launchers while D4 assumed a per-type cache. B1 now offers only `gio open` (or keeping `xdg-open`), which resolves defaults on each open, so the cache step (D5) is gone.
- The draft used `kioclient exec` as Dolphin's stand-in. It is a separate Qt process start that the running Dolphin never pays, which would make Wayfinder look better than it is. Replaced by real end-to-end runs of both apps with the same key sender and timing, plus Loupe's command line to see Dolphin's launch mechanism.
- The xdg-open fallback was unclear: falling back on any failure would let generic `xdg-open` open a browser for unknown types. It now falls back only when `gio` can't be started; a non-zero exit means "no app" (B3).
- The "10 types open the same app" check needed real launches. It is now a read-only comparison of `gio mime` and `xdg-mime query default`.
- The C0 tests were said to fail "before C1 and pass after C3" as a group. Each test now says which step makes it pass.

### Grilling, round 3: oversights in rules, safety and the user's environment
- The MIME rule in the performance plan reads as forbidding D3. Its scope is now spelled out (section 7) and the performance plan points here.
- Cold runs kill Loupe. The script now refuses to run if Loupe is already open, so the user's viewer windows are never closed. Dolphin runs use their own new window, closed by address.
- B0 moves focus and opens windows, so the user's go-ahead is needed first.
- The second `gsettings` read would have been another process at start-up, beyond Part E's exception. Both keys now come from one `list-recursively` call, and the exception's text is updated.
- The integration test would have copied the user's `mimeapps.list`. It now uses a fixture, since tests must not depend on the user's data.
- `Name=` in action groups would have shown the wrong app name. It is read from `[Desktop Entry]` only.
- `xdg-mime` may disagree with `gio` because of desktop-specific lists. When they disagree, D3 names the overriding file instead of writing to it.

### Grilling, round 4: can a smaller model do it without guessing?
- Every step names its file, function and new symbol. Code sketches were added for the three non-obvious parts: the scrollbar layout, the overlay, and the Properties start.
- Every string the plan adds is listed with its resource name.
- Test names, hosting and assertions are spelled out, including what to do if headless dialogs don't work (stop and ask).
- Exact commands are given for every external tool (`gio`, `xdg-mime`, `gsettings`, `socat`, `wtype`, `ffmpeg`, `gdbus`), with output formats checked on this machine on 2026-12-08.
- Stop-and-ask points: the C0 test hosting, the 10-type mismatch, the B0 go-ahead, and any line or behaviour that doesn't match this plan.
- Removed optional branches a smaller model could misjudge: the thumb clamp (C4 in the draft) and the plain-colour optimisation (A3) are out of scope, and B4 has a numeric trigger (> 50 ms).
