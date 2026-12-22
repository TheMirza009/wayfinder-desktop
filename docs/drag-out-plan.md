# Plan 3: dragging files out of Wayfinder into other apps

Status: **closed 2026-12-21. Phase A done, no app change needed** (see Results). This plan replaces step 11.2 of [smooth-motion-plan-2.md](smooth-motion-plan-2.md).
For Wayland, see [kdt-wayland-plan.md](kdt-wayland-plan.md): a native Wayland window (on by default there) that drags both ways.

**The problem:** dragging files out of Wayfinder into another app (Dolphin, a browser's upload field, a chat app, the desktop) does nothing. Drags *into* Wayfinder work, and so do drags inside the window (onto folders, sidebar items and tabs).

**Machine:** Hyprland 0.57.2 (Lua dispatch), Xwayland 24.1.15, JetBrains Runtime 25, Compose Multiplatform 1.13.0. Wayfinder runs as an X11 client under XWayland, because Skiko can't use Wayland yet. Most target apps are native Wayland clients.

---

## Results (2026-12-21)

**Cause: H1.** Hyprland 0.57.2 with XWayland does not pass X11 drags to native Wayland windows. Wayfinder's code is correct.

| Test | Result |
|---|---|
| Wayfinder, real drag onto a Wayland target | `drag out started`, then `finished, action 0` about 0.7 s later; no drop |
| Swing test (`early`, `late`, `late-async`) onto Dolphin (Wayland) | all `action=0`, no drop |
| Swing test, same three modes, onto Wayfinder (XWayland) | all `action=1`, accepted |
| Dolphin run as X11 (`QT_QPA_PLATFORM=xcb`) onto kitty (Wayland) | icons follow the cursor, nothing dropped |
| Nautilus run as X11 (`GDK_BACKEND=x11`) onto kitty | same: nothing dropped |
| Dolphin and Loaf as native Wayland onto kitty | drop works |
| **Wayfinder on KDE Plasma onto a terminal** | **works: cursor changes, the path arrives** |

- H2 and H3 are ruled out: even starting at the first drag event fails, and three different toolkits fail the same way.
- H4 is ruled out by the KDE result: the flavours are accepted.
- **No drag image:** on X11, `DragSource.isDragImageSupported()` is `false` on this JBR 25, so Java can't show a drag image. Only the cursor changes. Wayfinder's ghost can't be drawn outside its window either.
- A.3: no confirmed upstream Hyprland issue was found for 0.57. GNOME is untested.
- **Decision:** B3 option 1 (wait for upstream) plus option 3 (copy and paste works). B1, B2 and B4 are not needed. `FileDragOut`, its failure toast and its trace marks stay as they are.

---

## 0. For the implementer

**Read first:** `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/claude.md`, `clean_monolith.md` (every composable you touch), `class_refactor.md` (every class you touch), `hardcut.md` (when a path is replaced, delete the old one in the same step).

**Rules**
- Do the phases in order. Phase A only diagnoses and changes no app code. **Phase B is chosen from Phase A's results** (decision table in A.4), so don't start B before A.4 is filled in.
- Each code step: make the change, run `./gradlew :app:build` (all tests must pass), do the Verify, fill in the status table.
- Never run git commands that write. No new dependencies. New Kotlin files start with the Apache header. New UI text may be hard-coded English.
- Test instances use throwaway folders (`-Dwayfinder.configDir/cacheDir/dataDir` through `JAVA_TOOL_OPTIONS`). Nothing may touch `~/.config/wayfinder`.
- **Drags need the user's hands.** Java ignores synthetic X11 input, and pointer automation on this Hyprland has already gone wrong once (plan 2, 11.2). Prepare everything, give the user exact steps, and read the logs yourself afterwards. Do not script pointer movement.
- **Smoothness first:** the in-window drag (ghost, hover highlight, Ctrl for copy) must feel exactly as it does today. If a step makes it worse, that step fails.

**Stop and ask the user when:**
- A.4's results fit no row of the decision table;
- the fix needs the in-window drag to run through AWT drag and drop (B2), before you start it;
- a step would let another app *move* (delete) Wayfinder's files. Today only copying is offered, and that stays.

---

## 1. How drag-out works today (read from the code)

1. `Modifier.dragSource` (`ui/list/Gestures.kt`) runs Wayfinder's own in-window drag: `DragController` holds the paths, pointer, hover target and copy mode, and `DragGhost` (`ui/browser/AppRoot.kt`) draws the ghost.
2. In the `drag { }` loop, when a **mouse** pointer goes **outside the window bounds**, it calls `drag.onLeaveWindow(paths)`. `AppRoot` sets that to: if every path is a local file, call `LocalFileDragOut` and return true; otherwise return false (archive entries and network files stay in the window).
3. `LocalFileDragOut` (`Main.kt`) calls `FileDragOut.start(window.rootPane, paths, onFailure = vm::showToast)`.
4. `FileDragOut.start` (`platform/FileDragOut.kt`), **one event later through `SwingUtilities.invokeLater`**: sets a `TransferHandler` on `rootPane` (COPY only, transferable from `FileClipboard.transferable(paths)`), builds a **synthetic** `MOUSE_DRAGGED` event at the **centre of the root pane**, and calls `exportAsDrag`. `exportDone` logs `drag out finished, action N` and sets `rootPane.transferHandler = null`.
5. The transferable offers `x-special/gnome-copied-files` and `javaFileListFlavor`, which Java sends as `text/uri-list` (`platform/FileClipboard.kt`).

**What Compose itself does (checked with `javap` on `ui-desktop-1.13.0.jar`):** `Modifier.dragAndDropSource` → `AwtDragAndDropManager` → `ComposeTransferHandler.startOutgoingTransfer`, which also builds a synthetic `MouseEvent` and calls `exportAsDrag`. Unlike Wayfinder, it does this **synchronously** inside the pointer event, **while the pointer is still in the window**, at the **real pointer position** (`MouseInfo.getPointerInfo()` relative to the root container), on its own root container. It also keeps its `ComposeTransferHandler` in a field, which is a reason not to overwrite and then null the handler of a component Compose may use.

**Earlier diagnostics (plan 2, 11.2):** a refused drag shows a toast "Couldn't drag out of the window: …", and with `-Dwayfinder.trace=true` the log has `drag out started` / `drag out finished, action N`. The user saw no toast. Nobody has read the trace log during a failed drag yet.

## 2. Hypotheses

| # | Hypothesis | What would show it |
|---|---|---|
| H1 | **The compositor doesn't pass X11 drags to Wayland apps.** XWayland apps would receive the drop, Wayland apps wouldn't, whatever Wayfinder does | A.2: every mode of the test program reaches an XWayland target but no Wayland target |
| H2 | **Starting the drag after the pointer has left the window is too late** for X11/XWayland | A.2: mode `early` works, `late` doesn't |
| H3 | **Wayfinder's handoff is broken**: the `invokeLater` delay (the button may already be up, so the drag ends at once), the synthetic event at the window centre, or the handler swapped on `rootPane` | A.1: `drag out finished, action 0` right after `started`; A.2: `late` works but `late-async` doesn't |
| H4 | **The receiver gets nothing it accepts** (flavours) | A.1/A.2: the drag starts and the target highlights, but the drop is refused or pastes nothing |

---

## Phase A: diagnose (no app code changes)

### A.1 Read the trace during a real drag

**Goal:** learn whether the native drag starts at all, and how it ends.

**Do:**
1. Build and start a throwaway test instance with tracing (the scratch install from plan 2, or `./gradlew :app:createDistributable` and its launcher):
   ```sh
   W=$(mktemp -d /tmp/wf-drag.XXXXXX)
   _JAVA_AWT_WM_NONREPARENTING=1 JAVA_TOOL_OPTIONS="-Dwayfinder.trace=true -Dwayfinder.configDir=$W/config -Dwayfinder.cacheDir=$W/cache -Dwayfinder.dataDir=$W/data" \
     <launcher> ~/Pictures > $W/log 2>&1 &
   ```
2. Ask the user to drag one picture out of that window **slowly** onto: (a) a Dolphin window, (b) a browser page with an upload field, (c) a second, ordinary Wayfinder window (an X11 target). Then drag it again with a **fast flick** out of the window onto Dolphin.
3. Read `$W/log`: for each attempt, is there `drag out started`, then `drag out finished, action N`, and how many milliseconds apart? Any exception or toast?

**Record:** a table with target / started? / finished action / gap in ms / what the user saw (cursor change, target highlight).

### A.2 A standalone Swing test of the timing and the compositor

**Goal:** separate H1, H2 and H3 without Compose involved.

**Files:** the scratchpad only (not the repo): `DragOutTest.java`.

**Do:** write this program and run it with the JBR 25 that Gradle downloaded (`~/.gradle/jdks/jetbrains_s_r_o_-25-amd64-linux.2/bin/java DragOutTest.java <mode> <file>`, with `_JAVA_AWT_WM_NONREPARENTING=1`):

```java
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.*;
import java.io.File;
import java.util.List;
import javax.swing.*;

/** Drag-out timing test: early = start at the first drag event; late = start when the pointer leaves the
 *  window, from the real event; late-async = as Wayfinder does it (invokeLater, synthetic event at the centre). */
public class DragOutTest {
    public static void main(String[] args) {
        String mode = args[0];
        File file = new File(args[1]);
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("drag-out test: " + mode);
            JLabel label = new JLabel("Drag " + file.getName() + " out (" + mode + ")", SwingConstants.CENTER);
            label.setPreferredSize(new Dimension(420, 260));
            TransferHandler handler = new TransferHandler() {
                @Override public int getSourceActions(JComponent c) { return COPY; }
                @Override protected Transferable createTransferable(JComponent c) {
                    return new Transferable() {
                        public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[] { DataFlavor.javaFileListFlavor }; }
                        public boolean isDataFlavorSupported(DataFlavor f) { return DataFlavor.javaFileListFlavor.equals(f); }
                        public Object getTransferData(DataFlavor f) { return List.of(file); }
                    };
                }
                @Override protected void exportDone(JComponent c, Transferable t, int action) {
                    System.out.println(System.currentTimeMillis() + " exportDone action=" + action);
                }
            };
            label.setTransferHandler(handler);
            MouseAdapter mouse = new MouseAdapter() {
                boolean started;
                @Override public void mousePressed(MouseEvent e) { started = false; }
                @Override public void mouseDragged(MouseEvent e) {
                    if (started) return;
                    boolean outside = !new Rectangle(label.getSize()).contains(e.getPoint());
                    if (mode.equals("early") || (mode.equals("late") && outside)) {
                        started = true;
                        System.out.println(System.currentTimeMillis() + " start " + mode);
                        handler.exportAsDrag(label, e, TransferHandler.COPY);
                    } else if (mode.equals("late-async") && outside) {
                        started = true;
                        SwingUtilities.invokeLater(() -> {
                            MouseEvent synthetic = new MouseEvent(label, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis(),
                                InputEvent.BUTTON1_DOWN_MASK, label.getWidth() / 2, label.getHeight() / 2, 1, false, MouseEvent.BUTTON1);
                            System.out.println(System.currentTimeMillis() + " start late-async");
                            handler.exportAsDrag(label, synthetic, TransferHandler.COPY);
                        });
                    }
                }
            };
            label.addMouseListener(mouse);
            label.addMouseMotionListener(mouse);
            frame.add(label);
            frame.pack();
            frame.setVisible(true);
        });
    }
}
```

Ask the user to drag from each mode (`early`, `late`, `late-async`) onto Dolphin (Wayland), kitty (Wayland; it pastes the path as text, which is enough to show a drop arrived) and a Wayfinder window (XWayland). Keep the printed output.

**Record:** a 3 × 3 table, mode × target, of "dropped" / "no drop", plus the gap between `start` and `exportDone`.

### A.3 Only if every drop onto a Wayland target failed in A.2

Check whether this Hyprland passes XWayland drags to Wayland apps at all, independently of Java: drag a file from any other XWayland app the user has (for example an Electron app started with `--ozone-platform=x11`) onto Dolphin. Look for an open or fixed Hyprland issue about "XWayland drag to Wayland" for 0.57, and note what it says. Don't change Hyprland's config without asking.

### A.4 Decide

Fill in A.1–A.3, then pick the row:

| Result | Cause | Next |
|---|---|---|
| `late-async` fails, `late` and `early` work on Wayland targets | H3 | **B1** |
| `early` works, `late` and `late-async` fail | H2 | **B2** (ask first) |
| No mode reaches a Wayland target; XWayland targets work | H1 | **B3** (ask first) |
| The drag starts and targets highlight, but drops are refused or empty | H4 | **B4** |
| Nothing works, not even onto XWayland targets | – | Stop and report A.1–A.2 |

| Step | What | Status |
|---|---|---|
| A.1 | Trace during a real drag | |
| A.2 | Swing test, 3 modes × 3 targets | |
| A.3 | Compositor check (only if needed) | |
| A.4 | Decision | |

---

## Phase B: fix (only the row chosen in A.4)

### B1 Fix the handoff (H3)

**Goal:** start the native drag the way the working `late` mode did: synchronously, from the real pointer event, without changing the in-window drag.

**Files:** `platform/FileDragOut.kt`, `Main.kt` (the `LocalFileDragOut` provider), `ui/list/Gestures.kt` (only if the AWT event must be passed through).

**Do:**
- Drop the `invokeLater`: `FileDragOut.start` is already called on the AWT event thread from the pointer handler, so call `exportAsDrag` directly.
- Use the real pointer position: `MouseInfo.getPointerInfo().location` converted with `SwingUtilities.convertPointFromScreen` to the source component, instead of the centre. If Compose's `currentEvent.nativeEvent` (an AWT `MouseEvent`) is available in the `drag { }` loop, pass that event instead of building one, and say which you used.
- Don't clobber handlers: keep the component's previous `transferHandler` and put it back in `exportDone`, instead of setting `null`. Use the same component as Compose's drag source if `rootPane` turns out not to be it (check `window.contentPane` and its first child; Compose's `AwtDragAndDropManager` is built on the window's root container).
- If `late` worked only when started at the edge rather than after the pointer was well outside, start the handoff a few pixels **before** the edge: `DRAG_OUT_EDGE_DP` as a `private val` at the top of `Gestures.kt`, applied in the bounds check. Only if A.2 shows it matters.

**Don't:** touch `DragController`'s in-window logic, the ghost, or the archive/network refusal.

**Verify:** the A.1 matrix again on the test instance: Dolphin, browser upload, second Wayfinder window, slow and fast. The in-window drag onto a sidebar folder, a tab and a folder row, with and without Ctrl, still works and feels the same.

### B2 Start the native drag when the drag begins (H2), ask first

**Why ask:** once a native drag is running, AWT owns the pointer, and Compose's `pointerInput` gets no more events. The in-window drag would then have to be fed by AWT's drop target events instead of the pointer, and that changes code the user has tuned for smoothness.

**Shape of the change (for the question to the user):**
- For drags of local files only, `dragSource` starts the native drag at touch slop (the moment `drag.start` runs today), through `FileDragOut.start` with the real event. Archive entries and network files keep today's in-window-only drag.
- Inside the window, the drop target `externalDrop` in `AppRoot.kt` already turns AWT positions into `DragController` hover and drops. Extend it to recognise **our own** drag (`DragController` knows its current outgoing paths), so that hover, ghost position and copy mode come from `onMoved` (`DropTargetDragEvent.location` and `dropAction`) and the drop calls `vm.dropOn(target, paths, copy)` with **move** as the default and Ctrl for copy, as today.
- AWT still offers **COPY only** to other apps, so another app can never move (delete) Wayfinder's files; the in-window move is done by Wayfinder itself on its own drop, regardless of the AWT action.
- The ghost: either keep `DragGhost` fed by `onMoved` (risk: AWT sends positions less often than frames, so it may lag), or use the native drag image (`exportAsDrag` with a drag image from `TransferHandler.setDragImage`), and hide `DragGhost` for native drags. **Measure the lag before choosing:** log `onMoved` intervals during a slow and a fast drag; if the median interval is above 16 ms, use the native image.
- Delete the leave-window handoff (`onLeaveWindow`) in the same step (hard cut).

**Verify:** the A.1 matrix, plus everything in-window: folder rows in List, Details, Grid and Columns, sidebar items, tabs, Starred and colour-tag targets (they mark instead of moving), Ctrl toggling copy during the drag, Esc cancelling, dropping back on the starting folder doing nothing, drags from other apps into Wayfinder unchanged.

### B3 The compositor doesn't bridge (H1), ask first

Nothing inside Wayfinder can make an X11 drag reach a Wayland app if XWayland and Hyprland don't pass it on. Options for the user to choose from:
1. **Wait for upstream:** record the Hyprland issue found in A.3 and leave the toast/trace diagnostics as they are.
2. **"Drag with…" through a helper app**, only if one is installed: a context-menu item that runs `ripdrag` or `dragon-drop` with the selected paths. Both are native Wayland drag sources. This is a runtime option, not a build dependency, but it is a new feature and needs the user's yes.
3. **Make copy-paste the documented route:** Ctrl+C in Wayfinder, paste in the other app, which already works.

Implement nothing in B3 without the user's choice.

### B4 Flavours (H4)

**Files:** `platform/FileClipboard.kt` (`transferable(paths)`), `FileClipboardTest`.

**Do:** have the drag transferable also offer an explicit `text/uri-list` flavour (`DataFlavor("text/uri-list;class=java.lang.String")` with `FileUris`' CRLF-separated `file://` URIs), mapped to that one native with `SystemFlavorMap.setNativesForFlavor`, as the GNOME flavour already is, so it doesn't leak into the plain-text formats (plan 2, 11.3). Add a test that the drag transferable lists it and returns the URIs. Re-run the A.1 matrix.

| Step | What | Status |
|---|---|---|
| B1 | Synchronous handoff from the real event | |
| B2 | Native drag from the start (asked first) | |
| B3 | Compositor: user's choice | |
| B4 | Explicit `text/uri-list` | |

---

## Phase C: finish

1. Remove what Phase A showed to be unnecessary: keep the failure toast, and keep the two trace marks only if they still help.
2. `./gradlew :app:build`.
3. Hand check by the user on an installed build (`packaging/install.sh --release`), see §3.
4. In plan 2, mark step 11.2 done with a pointer here.

| Step | What | Status |
|---|---|---|
| C.1 | Clean-up | |
| C.2 | Build | |
| C.3 | Hand check | |
| C.4 | Plan 2 updated | |

## 3. Hand check (the user)

| Drag | Onto | Expected |
|---|---|---|
| One picture | Dolphin folder | copied there; the original stays |
| One picture | browser upload field | uploads |
| Three files and a folder | Dolphin | all copied |
| One file | a second Wayfinder window | copied (another process counts as another app) |
| One file, fast flick out of the window | Dolphin | same as slow |
| An entry inside a zip, a file on an SMB share | out of the window | stays in the window, nothing is dropped elsewhere (as today) |
| Files | a sidebar folder, a tab, a folder row (with and without Ctrl) | moved / copied, as today, and the drag feels the same |
| A file from Dolphin | Wayfinder | copied in, as today |
| Esc during a drag out | – | nothing happens |

## 4. Suggested commit message (the user commits)

`FIX: Drag files out of Wayfinder into other apps` (adjust to the step that was taken: B1, B2, B3 or B4).
