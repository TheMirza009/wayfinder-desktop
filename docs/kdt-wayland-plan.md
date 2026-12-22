# Plan 4: a native Wayland window through kotlin-desktop-toolkit (KDT)

Status: **Phases 0–3, 5 and 6.1 done (2026-12-21); Phase 4 (feature checks), the hand parts of Phase 6 and Phase 7 (acceptance numbers) are waiting for the user's hands.** Follows [drag-out-plan.md](drag-out-plan.md).

**Decision 2026-12-21 (the user): the native window is on by default** on a Wayland session, not off as the code below says. In the repo `UiPrefs.nativeWayland` defaults to `true` (`Settings.kt` reads it with default `true`), `KdtModeTest` and `UiPrefsTest` cover that, and the Settings card is called "Native Wayland window" (no "experimental"). It still falls back to the X11 window whenever the library is missing, the session isn't Wayland, Lower memory mode is on, `-Dwayfinder.backend=x11` is given, or the setting is turned off. Where this plan says "off by default", read "on by default".

**The problem:** on Hyprland, files can't be dragged between Wayfinder and other apps in either direction. Wayfinder runs as an X11 client under XWayland, and Hyprland 0.57.2 doesn't pass drags between XWayland and Wayland windows (proved in drag-out-plan.md: Java, Qt and GTK X11 clients all fail the same way). Copy and paste works and stays the fallback.

**The fix:** optionally run Wayfinder's existing Compose UI in a **native Wayland window**, hosted by JetBrains' [kotlin-desktop-toolkit](https://github.com/JetBrains/kotlin-desktop-toolkit) (KDT, Apache-2.0) instead of an AWT window. The AWT window stays the default and the fallback; nothing changes for it.

---

## Results so far (spike, 2026-12-21, Hyprland, scratchpad only)

A throwaway copy of the app ran its real UI on KDT 0.0.90:

| Check | Result |
|---|---|
| Real UI renders natively on Wayland, GPU (Skia on EGL), vsync | works; resizing works |
| Drag a file out to kitty | works (kitty got the path) |
| Drag a file out to Dolphin | works; Dolphin offers only Copy Here / Link Here (no Move) |
| Drag a file from Dolphin onto a Wayfinder folder row | works (file copied into that folder) |
| Typing to jump to a file, Backspace, arrows | work after a key fix (see "Spike bugs" below) |
| Benchmark, dev builds on AC power, 1908×1148, alternated | X11 93 / 85, KDT 94 / 92. KDT matches X11 (scroll 95th-percentile frame 17.0 ms vs 18.6–18.9 ms) |
| Installed 3.3.0 release (X11) under the same load | 88 |

**Spike bugs that this plan already fixes:**
1. Keys: wrapping an AWT `KeyEvent` in Compose's `KeyEvent` crashed every key press in Compose 1.13 (`ClassCastException … InternalKeyEvent`). Use Compose's own converter `KeyEvent_desktopKt.toComposeEvent` (internal, called through a method handle).
2. GL: `DirectContext.makeGL()` fails on KDT's EGL context. Use `DirectContext.makeGLWithInterface(GLAssembledInterface.createFromNativePointers(ctxPtr, fPtr))` with `app.getEglProcFunc()`.
3. Exit: the spike quit with `Runtime.halt(0)`, which skips the shutdown hook that saves settings (`Prefs.flush()`) and the view model's `onCleared`. Close each scene, then `exitProcess(0)`.
4. Keys were mapped from the keysym, so Shift+1 (`!`) and non-Latin layouts lost their key codes. Letters and digits now follow the layout, everything else the physical key.

**KDT bug:** KDT 0.0.90 (the newest release as of 2026-12-21) panics in `dnd_finished` when Hyprland ends a drag without an action (`data_transfer.rs`, `take().unwrap()`), which kills the app after a drag out. It's fixed upstream in commit `05dbfbdb01` ("fix(linux): crash when d&d is cancelled", 2026-10-15) but not released. Phase 1 builds a patched 0.0.90 native library.

**The code in this plan was checked (2026-12-21, scratch copy of the repo, not in the repo):** every code block in Phases 1–3 and 5 was applied to a copy of the repo exactly as written. That copy built with `./gradlew :app:build`, and all tests passed, the four new test classes included. It then ran in KDT mode with `-Dwayfinder.training=true` (Phase 3, Verify 4). The full training tour ran on the native window: views, scrolling, Quick Look, palette, Settings, search, dual pane, rename and new-folder dialogs, Properties, Open with. The window then closed itself, the process exited with code 0, and the settings file was written. So if something here doesn't compile for you, first check that you copied it exactly.

**Already done in the repo (2026-12-21, not part of this plan):** dropping files on **empty space** in the file list now copies them into the folder shown. `FileList.kt` `FolderView` registers its area as a drop target for `tab.path`; `DragController.hit` (`ui/list/Gestures.kt`) skips a folder that already holds every dragged item; tests in `app/src/test/kotlin/com/droid/wayfinder/ui/DragControllerTest.kt`.

---

## 0. For the implementer

**Read first:** `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/claude.md`, `clean_monolith.md` (every composable you touch), `class_refactor.md` (every class you touch), `hardcut.md`.

**Rules**
- Do the phases in order. Each phase: make the changes, run `./gradlew :app:build` (all tests must pass), do the phase's **Verify**, then fill in its status table.
- Never run git commands that write (no commit, add, checkout, stash, clone into the repo). The user commits.
- New Kotlin files start with the Apache header from CONTRIBUTING.md. New UI text may be hard-coded English.
- Test instances use throwaway folders, always:
  ```bash
  W=$(mktemp -d)
  JAVA_TOOL_OPTIONS="-Dwayfinder.trace=true -Dwayfinder.configDir=$W/config -Dwayfinder.cacheDir=$W/cache -Dwayfinder.dataDir=$W/data -Dwayfinder.backend=wayland" ./gradlew :app:run
  ```
  Nothing may touch `~/.config/wayfinder`. Leave out `-Dwayfinder.backend=wayland` to run the X11 window.
- Stop only processes you started, by PID (`pgrep -af "wayfinder.backend=wayland"`). Never `pkill` by name: the user's own Wayfinder is running.
- **Drags, clipboard checks and anything with the mouse need the user's hands.** Prepare the instance and the exact steps, ask the user to do them, and read the logs afterwards. Do not script the pointer.
- **Smoothness first:** the X11 window must behave exactly as before every phase. The native window must not be less smooth than the X11 one (Phase 7).
- Copy only: Wayfinder never offers *Move* to other apps, and never accepts *Move* from them.
- Code in this plan was written against the exact library versions below and the spike that ran. If something doesn't compile, fix only the call that fails, keep the behaviour, and note it in the phase's status table.

**Stop and ask the user when:**
- Phase 0 finds a KDT release newer than 0.0.90 (the plan then changes: see 0.2);
- the user hasn't approved the new dependency (0.1);
- the native library build fails for a reason other than a missing system package;
- the release build's shadow check fails (6.3);
- Phase 7's numbers miss the targets;
- a step would change how the X11 window behaves.

**Versions this plan was written against**

| Thing | Version |
|---|---|
| Compose Multiplatform (ui-desktop) | 1.13.0 |
| Skiko | 0.156.1 |
| Kotlin | 2.4.21 |
| kotlinx-coroutines | 1.11.0 (test: 1.10.2) |
| JDK (runtime and packaging) | JetBrains Runtime 25 |
| KDT | 0.0.90 (`org.jetbrains.kotlin-desktop-toolkit:kotlin-desktop-toolkit-common`), tag commit `f8126ba8d9d758a17ab7d1dcd440db929fad373b` |
| Rust | KDT pins 1.97.1; the stable 1.100 also builds it |
| Hyprland | 0.57.2 |

**Words used here**
- *AWT window*: today's window, `androidx.compose.ui.window.Window` inside `application {}`. Runs on X11 (through XWayland on Hyprland).
- *KDT window* / *native window*: a Wayland surface from KDT that Skia draws on with EGL, running a Compose scene that the code in `platform/kdt` drives.
- *KDT mode*: a run that uses KDT windows (`KdtMode.active`). Chosen once, first thing in `main()`. Never mixed with AWT windows.
- *Loop thread*: the thread running KDT's event loop (the main thread). In KDT mode it is Compose's UI thread and `Dispatchers.Main`.

---

## 1. How it works

```
main()
 ├─ KdtMode.start(Settings().uiPrefs)       decides X11 vs KDT, before anything touches AWT
 │    └─ KDT: unpack + load the patched native library, java.awt.headless=true, KdtHost.create()
 ├─ … unchanged startup (prefs, SharedUi, image loader, MemoryReturn) …
 ├─ X11:  application { WayfinderWindow(…) }          → Window(…) { WindowContent(…, host = AWT WindowHost) }
 └─ KDT:  runOnKdt(…) → KdtHost.run { openWindow }    → KdtWindow → scene.setContent { WindowContent(…, host = KDT WindowHost) }

KdtHost (object)         event loop, window registry, routes events, clipboard/drag data callbacks, exits after the last window
KdtWindow (one per window) native window, Compose scene (CanvasLayersComposeScene + FrameRecomposer), Skia GL surface,
                           pointer/scroll/keys → scene, drops → DragController, drag out → Wayland drag, cursor shape
KdtKeys                   KDT key → AWT key code/location/modifiers (Compose desktop's KeyEvent is built from AWT events)
KdtClipboard              Wayland clipboard: files cached on change (FileClipboard.read() stays synchronous), text on demand
KdtMain / KdtMainFactory  Dispatchers.Main = the loop thread in KDT mode; hands over to Swing's dispatcher otherwise
androidx/compose/ui/Actuals.desktop.kt   replaces one Compose class whose getter is hard-wired to Swing's dispatcher
```

**Why each odd piece exists**
- *Headless AWT:* in KDT mode no AWT window may exist (JBR's XToolkit would open an X11 connection). Headless AWT still gives `KeyEvent`, `Cursor`, `StringSelection` and `Transferable`, which Compose desktop's APIs are built on.
- *Main dispatcher factory:* Compose's coroutines (`LaunchedEffect`, animations) and the view models run on `Dispatchers.Main`. It must be the loop thread in KDT mode. The factory is loaded through `META-INF/services` and asked before Swing's. Its priority is `Int.MAX_VALUE - 1`: kotlinx-coroutines-test's factory (`Int.MAX_VALUE`) must still win in tests, and it delegates to the next one down, so ours must delegate only to factories **below** itself (otherwise the two call each other forever).
- *Shadow class:* `androidx.compose.ui.Actuals_desktopKt.getPostDelayedDispatcher()` returns Skiko's `MainUIDispatcher` (Swing's thread) for Compose's delayed layout callbacks (`Actuals_skikoKt.postDelayed`, used by `spatial/ExecuteDelayUsingPostAndRemove`). On the loop thread that would run Compose code on the wrong thread. Wayfinder ships its own class with the same name; with the AWT window it returns exactly what the original returns.
- *Patched native library:* see "KDT bug" above. The app jar carries it as the resource `/kdt/libdesktop_linux_x64.so`; at startup it is unpacked to `~/.cache/wayfinder/kdt/0.0.90-p1/` (KDT can only load from a folder). Without it, KDT mode is unavailable and Wayfinder uses X11.

**Files**

| File | Change | Phase |
|---|---|---|
| `settings.gradle.kts` | JetBrains Maven repository, KDT group only | 1 |
| `app/build.gradle.kts` | KDT dependency; `build/kdt-native` as a resource folder | 1 |
| `packaging/kdt-native.sh` | **new**: builds the patched native library | 1 |
| `app/proguard-rules.pro` | keep rules for KDT and the classes used by name | 1 |
| `THIRD_PARTY_NOTICES.md` | KDT entry | 1 |
| `app/src/main/kotlin/com/droid/wayfinder/platform/kdt/KdtMode.kt` | **new** | 2 |
| `…/platform/kdt/KdtDispatchers.kt` | **new** | 2 |
| `…/platform/kdt/KdtKeys.kt` | **new** | 2 |
| `…/platform/kdt/KdtClipboard.kt` | **new** | 2 |
| `…/platform/kdt/KdtWindow.kt` | **new** | 2 |
| `…/platform/kdt/KdtHost.kt` | **new** | 2 |
| `app/src/main/kotlin/androidx/compose/ui/Actuals.desktop.kt` | **new** (shadow class) | 2 |
| `app/src/main/resources/META-INF/services/kotlinx.coroutines.internal.MainDispatcherFactory` | **new** | 2 |
| `…/data/browse/Models.kt` (`UiPrefs`), `…/data/settings/Settings.kt` | `nativeWayland` setting | 2 |
| `…/platform/FileClipboard.kt` | KDT branches, `writeText`, `pictureMime` | 2 |
| `…/platform/MemoryReturn.kt` | input/focus hooks for the KDT host | 2 |
| `…/platform/Trace.kt` | `uiEventDone`, skip the AWT queue hook in KDT mode | 2 |
| `app/src/test/kotlin/com/droid/wayfinder/platform/kdt/*Test.kt` | **new** unit tests | 2 |
| `app/src/test/kotlin/com/droid/wayfinder/data/UiPrefsTest.kt` | covers `nativeWayland` | 2 |
| `…/Main.kt` | KDT start, `WindowHost`, `WindowContent`, `runOnKdt`, `LocalDragBinder` | 3 |
| `…/ui/browser/AppRoot.kt` | bind the drag controller; text copy through `FileClipboard.writeText` | 3 |
| `…/ui/benchmark/BenchmarkUi.kt` | text copy through `FileClipboard.writeText` | 3 |
| `…/ui/dialogs/SettingsDialog.kt` | "Native Wayland window" toggle | 5 |
| `.github/workflows/release.yml` | build the native library before Gradle | 6 |
| `docs/drag-out-plan.md` | point to this plan | 7 |

(`…` = `app/src/main/kotlin/com/droid/wayfinder`.)

---

## Phase 0: preconditions (no code)

**0.1 Dependency approval.** CONTRIBUTING.md: "no new dependencies without discussion". Ask the user, in one question, whether to add `org.jetbrains.kotlin-desktop-toolkit:kotlin-desktop-toolkit-common:0.0.90` from `https://packages.jetbrains.team/maven/p/ij/intellij-dependencies` (Apache-2.0), plus a patched build of its native library. Don't continue without a yes.

**0.2 Newer KDT release?**
```bash
curl -s https://packages.jetbrains.team/maven/p/ij/intellij-dependencies/org/jetbrains/kotlin-desktop-toolkit/kotlin-desktop-toolkit-common/maven-metadata.xml | grep -E "<latest>|<release>"
```
If it still says `0.0.90`, continue. If newer: **stop and ask**. A newer release that contains commit `05dbfbdb01252cd39b227343635baa419165fa7d` needs no patch, but its API may differ from the code below.

**0.3 Tools.** `cargo --version` (1.88 or newer) and `python3 --version` must work. If cargo is missing, ask the user to install Rust (`rustup`); don't install it yourself.

| Step | Status | Notes |
|---|---|---|
| 0.1 approval | Done | The user said "PROCEED WITH IMPLEMENTATION" (2026-12-21) |
| 0.2 KDT version | Done | Newest release is still 0.0.90 |
| 0.3 tools | Done | cargo 1.100.0, python 3.14; wayland and xkbcommon pkg-config files present |

---

## Phase 1: dependency, native library, packaging rules

**1.1 `settings.gradle.kts`**: inside `dependencyResolutionManagement { repositories { … } }`, after `mavenCentral()`:
```kotlin
    // kotlin-desktop-toolkit (native Wayland window, docs/kdt-wayland-plan.md). Only its group comes from here.
    maven("https://packages.jetbrains.team/maven/p/ij/intellij-dependencies") {
      content { includeGroup("org.jetbrains.kotlin-desktop-toolkit") }
    }
```

**1.2 `app/build.gradle.kts`**: in `dependencies { }`, after the `kxml2` line:
```kotlin
  // Native Wayland window (docs/kdt-wayland-plan.md). Its native library is Wayfinder's patched build
  // (packaging/kdt-native.sh), never KDT's own: 0.0.90's crashes when a drag out ends on Hyprland.
  implementation("org.jetbrains.kotlin-desktop-toolkit:kotlin-desktop-toolkit-common:0.0.90") {
    exclude(group = "org.jetbrains.kotlin-desktop-toolkit", module = "kotlin-desktop-toolkit-linux-x64")
  }
```
After the `dependencies { }` block:
```kotlin
// The patched KDT native library: packaging/kdt-native.sh writes build/kdt-native/kdt/libdesktop_linux_x64.so,
// which the jar then carries as /kdt/libdesktop_linux_x64.so. Missing (script not run): no native Wayland window.
sourceSets.main.configure { resources.srcDir(layout.buildDirectory.dir("kdt-native")) }
```

**1.3 `packaging/kdt-native.sh`** (new, `chmod +x`):
```bash
#!/usr/bin/env bash
# Builds kotlin-desktop-toolkit's Linux native library for Wayfinder's native Wayland window (docs/kdt-wayland-plan.md):
# KDT 0.0.90 plus upstream fix 05dbfbdb01 (a drag out that Hyprland ends without an action crashed the app).
# Output: app/build/kdt-native/kdt/libdesktop_linux_x64.so, packed into the app jar by app/build.gradle.kts.
# Needs curl, tar, python3 and cargo (Rust 1.88 or newer; set RUSTUP_TOOLCHAIN to pick one). Run again after a clean.
set -euo pipefail

KDT_COMMIT=f8126ba8d9d758a17ab7d1dcd440db929fad373b # tag 0.0.90
root="$(cd "$(dirname "$0")/.." && pwd)"
src="$root/app/build/kdt-src"
out="$root/app/build/kdt-native/kdt"

rm -rf "$src"
mkdir -p "$src" "$out"
curl -fsSL "https://codeload.github.com/JetBrains/kotlin-desktop-toolkit/tar.gz/$KDT_COMMIT" | tar -xz -C "$src" --strip-components=1

python3 -I - "$src/native/desktop-linux/src/linux/data_transfer.rs" <<'EOF'
import sys
path = sys.argv[1]
text = open(path).read()
old = '''        let window_id = self.current_drag_source_window_id.take().unwrap();
        let action = self.current_drag_source_action.take().unwrap();
        self.send_event(&Event::DragAndDropFinished {
            window_id,
            action: DragAndDropAction::from(action),
        });'''
new = '''        // Upstream fix 05dbfbdb01: the compositor may finish a drag without sending an action.
        let window_id = self.current_drag_source_window_id.take();
        let action = self.current_drag_source_action.take();
        if let Some(window_id) = window_id
            && let Some(action) = action
        {
            self.send_event(&Event::DragAndDropFinished {
                window_id,
                action: DragAndDropAction::from(action),
            });
        }'''
if text.count(old) != 1:
    sys.exit("kdt-native.sh: the code to patch was not found; is this KDT 0.0.90?")
open(path, "w").write(text.replace(old, new))
EOF

(cd "$src/native" && RUSTUP_TOOLCHAIN="${RUSTUP_TOOLCHAIN:-stable}" cargo build --release -p desktop-linux)
cp "$src/native/target/release/libdesktop_linux.so" "$out/libdesktop_linux_x64.so"
echo "kdt-native.sh: built $out/libdesktop_linux_x64.so"
```
The build takes about 2 minutes. The library links `libwayland-client`, `libwayland-egl` and `libxkbcommon`, which every Wayland desktop has.
The first run downloads Rust crates from crates.io. If cargo stops with a pkg-config error naming a library (`wayland-client`, `wayland-egl`, `xkbcommon`), ask the user to install its development files: on EndeavourOS/Arch the packages `wayland` and `libxkbcommon` (usually installed already), on Debian/Ubuntu `libwayland-dev` and `libxkbcommon-dev`. Don't install them yourself.

**1.4 `app/proguard-rules.pro`**: append:
```
# kotlin-desktop-toolkit (platform/kdt): its Kotlin side and its native library call each other by name.
-keep class org.jetbrains.desktop.** { *; }
-dontwarn org.jetbrains.desktop.**
# platform/kdt replaces this Compose class with app/src/main/kotlin/androidx/compose/ui/Actuals.desktop.kt;
# KdtMode checks its WAYFINDER_SHADOW field to know which one loaded.
-keep class androidx.compose.ui.Actuals_desktopKt { *; }
# Used by name from platform/kdt/KdtWindow.kt.
-keep class androidx.compose.ui.input.key.KeyEvent_desktopKt { *; }
-keep class androidx.compose.ui.input.pointer.AwtCursor { *; }
```

**1.5 `THIRD_PARTY_NOTICES.md`**: in the "Linux version" table, after the Skiko row:
```
| kotlin-desktop-toolkit, including its native library (built from source with one upstream fix) | `org.jetbrains.kotlin-desktop-toolkit:*` | Apache-2.0 |
```

**Verify**
1. `./gradlew :app:dependencies --configuration runtimeClasspath | grep desktop-toolkit` shows `kotlin-desktop-toolkit-common:0.0.90` and no `-linux-x64`.
2. `packaging/kdt-native.sh` ends with `built …/libdesktop_linux_x64.so`; the file is about 6 MB.
3. `./gradlew :app:build` passes, then `unzip -l app/build/libs/*.jar | grep kdt/libdesktop` lists the library. (If the jar name differs, `ls app/build/libs`.)

| Step | Status | Notes |
|---|---|---|
| 1.1–1.2 Gradle | Done | Dependency resolves to 0.0.90 with no `-linux-x64` |
| 1.3 native library | Done | Built in about 2 minutes; 6.2 MB; packed into `app.jar` as `/kdt/libdesktop_linux_x64.so` |
| 1.4 ProGuard | Done | |
| 1.5 notices | Done | |
| Build | Done | `./gradlew :app:build` passes |

---

## Phase 2: KDT code and small platform changes (the X11 window is unchanged)

Nothing calls the KDT host yet. Every change to existing files is behind `KdtMode.active`, which stays `false` until Phase 3.

### 2.1 The setting

`data/browse/Models.kt`, in `data class UiPrefs(`, after `val lowMemory: Boolean = false,`:
```kotlin
    /** Settings → Window: a native Wayland window (docs/kdt-wayland-plan.md). Applies on restart. */
    val nativeWayland: Boolean = false,
```
`data/settings/Settings.kt`, in `uiPrefs`: in the getter after the `lowMemory = …` line add
```kotlin
            nativeWayland = p.getBoolean("nativeWayland", false),
```
and in the setter after `.putBoolean("lowMemory", v.lowMemory)` add
```kotlin
            .putBoolean("nativeWayland", v.nativeWayland)
```
`app/src/test/kotlin/com/droid/wayfinder/data/UiPrefsTest.kt`, in `settingsRoundTrip()`:
- after `assertFalse(UiPrefs().lowMemory)` add `assertFalse(UiPrefs().nativeWayland)`;
- in the `val changed = UiPrefs(…)` call, change `lowMemory = true,` to `lowMemory = true, nativeWayland = true,`.

### 2.2 `platform/kdt/KdtMode.kt` (new)
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import com.droid.wayfinder.data.browse.UiPrefs
import com.droid.wayfinder.platform.AppDirs
import com.droid.wayfinder.platform.Trace
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.jetbrains.desktop.linux.KotlinDesktopToolkit
import org.jetbrains.desktop.linux.LogLevel

/**
 * Chooses, once and first thing in main(), between the AWT window (X11) and the kotlin-desktop-toolkit host
 * (a native Wayland window, docs/kdt-wayland-plan.md). Every failure falls back to the AWT window.
 */
object KdtMode {
    // ── Control Panel ──────────────────────────────────────────────────────
    private const val KDT_VERSION = "0.0.90"
    /** Bump when packaging/kdt-native.sh changes the library, so an older unpacked copy is not reused. */
    private const val PATCH_REVISION = "p1"
    private const val LIBRARY = "libdesktop_linux_x64.so"
    /** Where app/build.gradle.kts puts the patched library in the jar. */
    private const val LIBRARY_RESOURCE = "/kdt/$LIBRARY"
    /** `-Dwayfinder.backend=wayland` or `x11` overrides the setting (testing, bug reports). */
    private const val BACKEND_PROPERTY = "wayfinder.backend"
    private val X64 = setOf("amd64", "x86_64")

    // ── State ──────────────────────────────────────────────────────────────
    /** True when this run uses KDT windows. Never changes after [start]. */
    @Volatile var active = false
        private set

    // ── Decision ───────────────────────────────────────────────────────────

    /** Whether to try the native window. Lower memory mode keeps the AWT window, which can draw on the CPU. */
    fun decide(backend: String?, setting: Boolean, lowMemory: Boolean, waylandDisplay: String?, osArch: String?): Boolean = when {
        waylandDisplay.isNullOrEmpty() || osArch !in X64 -> false
        backend == "x11" -> false
        backend == "wayland" -> true
        else -> setting && !lowMemory
    }

    /** Call first in main(), before anything touches AWT. Leaves [active] false whenever something is missing. */
    fun start(prefs: UiPrefs) {
        val wanted = decide(
            System.getProperty(BACKEND_PROPERTY), prefs.nativeWayland, prefs.lowMemory,
            System.getenv("WAYLAND_DISPLAY"), System.getProperty("os.arch"),
        )
        if (!wanted) return
        if (!shadowLoaded()) return fallBack("Compose's Actuals_desktopKt was loaded instead of Wayfinder's")
        if (KdtMode::class.java.getResource(LIBRARY_RESOURCE) == null) return fallBack("this build has no KDT library (packaging/kdt-native.sh)")
        runCatching {
            loadLibrary()
            KdtHost.create()
        }.onFailure { return fallBack(it.message ?: it.javaClass.simpleName) }
        System.setProperty("java.awt.headless", "true")
        active = true
        Trace.mark("kdt host ready")
    }

    private fun fallBack(reason: String) = println("wayfinder: no native Wayland window ($reason); using X11")

    /** Wayfinder's own Actuals.desktop.kt (androidx/compose/ui) won over Compose's: only it has this field. */
    private fun shadowLoaded() = runCatching {
        Class.forName("androidx.compose.ui.Actuals_desktopKt").getField("WAYFINDER_SHADOW")
    }.isSuccess

    /** KDT loads its library from a folder: unpack it once per version into the cache. */
    private fun loadLibrary() {
        val folder = File(AppDirs.cache, "kdt/$KDT_VERSION-$PATCH_REVISION")
        val library = File(folder, LIBRARY)
        if (!library.isFile) {
            folder.mkdirs()
            val part = File(folder, "$LIBRARY.part")
            KdtMode::class.java.getResourceAsStream(LIBRARY_RESOURCE)!!.use { Files.copy(it, part.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            Files.move(part.toPath(), library.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
        // KDT's Info lines are many (D-Bus handshakes, EGL setup): with tracing on they go to native.log only.
        KotlinDesktopToolkit.init(
            libraryFolderPath = folder.toPath(),
            logFilePath = File(folder, "native.log").toPath(),
            consoleLogLevel = LogLevel.Warn,
            fileLogLevel = if (Trace.enabled) LogLevel.Info else LogLevel.Warn,
        )
    }
}
```

### 2.3 `platform/kdt/KdtDispatchers.kt` (new)
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(InternalCoroutinesApi::class)

package com.droid.wayfinder.platform.kdt

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.internal.MainDispatcherFactory

/** Dispatchers.Main in KDT mode: the KDT event-loop thread, which is also Compose's UI thread. */
internal object KdtMain : MainCoroutineDispatcher() {
    override val immediate: MainCoroutineDispatcher get() = KdtImmediate
    override fun dispatch(context: CoroutineContext, block: Runnable) = KdtHost.post(block)
}

/** Dispatchers.Main.immediate: runs at once when already on the loop thread. */
internal object KdtImmediate : MainCoroutineDispatcher() {
    override val immediate: MainCoroutineDispatcher get() = this
    override fun isDispatchNeeded(context: CoroutineContext) = !KdtHost.onLoopThread()
    override fun dispatch(context: CoroutineContext, block: Runnable) = KdtHost.post(block)
}

/**
 * Chooses Dispatchers.Main (listed in META-INF/services/kotlinx.coroutines.internal.MainDispatcherFactory).
 * It outranks Swing's factory, so it is asked first, and hands over to the best factory below it when KDT mode is off.
 * One below the maximum: kotlinx-coroutines-test's factory (the maximum) must still win in tests, and it delegates
 * to the next one down, so this one must only ever delegate further down.
 */
class KdtMainFactory : MainDispatcherFactory {
    override val loadPriority: Int = Int.MAX_VALUE - 1

    override fun createDispatcher(allFactories: List<MainDispatcherFactory>): MainCoroutineDispatcher =
        if (KdtMode.active) KdtMain
        else allFactories.filter { it.loadPriority < loadPriority }.maxBy { it.loadPriority }.createDispatcher(allFactories)
}
```
`app/src/main/resources/META-INF/services/kotlinx.coroutines.internal.MainDispatcherFactory` (new), one line:
```
com.droid.wayfinder.platform.kdt.KdtMainFactory
```

### 2.4 `app/src/main/kotlin/androidx/compose/ui/Actuals.desktop.kt` (new)
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

// Replaces Compose 1.13's androidx.compose.ui.Actuals_desktopKt (ui-desktop-1.13.0.jar). Its one getter sends Compose's
// delayed layout callbacks (Actuals_skikoKt.postDelayed) to Skiko's Swing dispatcher; on the KDT host
// (platform/kdt) all Compose work must stay on the KDT event-loop thread. With the AWT window it returns exactly
// what the original returns. Recheck on every Compose upgrade (docs/kdt-wayland-plan.md, "Compose upgrades").
@file:JvmName("Actuals_desktopKt")

package androidx.compose.ui

import com.droid.wayfinder.platform.kdt.KdtMode
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skiko.MainUIDispatcher

/** KdtMode reads this field to know that this file, not Compose's, was loaded. */
const val WAYFINDER_SHADOW = true

val postDelayedDispatcher: CoroutineContext get() = if (KdtMode.active) Dispatchers.Main else MainUIDispatcher
```

### 2.5 `platform/kdt/KdtKeys.kt` (new)
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import java.awt.event.InputEvent
import java.awt.event.KeyEvent as AwtKeyEvent
import org.jetbrains.desktop.linux.KeyCode
import org.jetbrains.desktop.linux.KeyModifiers

/** Turns KDT key events into the AWT key codes and modifiers that Compose desktop's KeyEvent is built from. */
internal object KdtKeys {
    data class AwtKey(val code: Int, val location: Int)

    private const val STANDARD = AwtKeyEvent.KEY_LOCATION_STANDARD
    private const val NUMPAD = AwtKeyEvent.KEY_LOCATION_NUMPAD
    private const val LEFT = AwtKeyEvent.KEY_LOCATION_LEFT
    private const val RIGHT = AwtKeyEvent.KEY_LOCATION_RIGHT
    private val UNKNOWN = AwtKey(AwtKeyEvent.VK_UNDEFINED, AwtKeyEvent.KEY_LOCATION_UNKNOWN)

    /**
     * Letters and digits follow the keyboard layout, as AWT does on X11 (Ctrl+A selects all on AZERTY too).
     * Everything else follows the physical key, so Shift+1 is still VK_1 and shortcuts work on non-Latin layouts.
     * [keyCode] is KDT's xkb key code (KeyCode), [keySym] the symbol the layout produced (KeySym).
     */
    fun awtKey(keyCode: UInt, keySym: UInt): AwtKey {
        val sym = keySym.toInt()
        return when (sym) {
            in 'a'.code..'z'.code -> AwtKey(AwtKeyEvent.VK_A + sym - 'a'.code, STANDARD)
            in 'A'.code..'Z'.code -> AwtKey(AwtKeyEvent.VK_A + sym - 'A'.code, STANDARD)
            in '0'.code..'9'.code -> AwtKey(AwtKeyEvent.VK_0 + sym - '0'.code, STANDARD)
            else -> PHYSICAL[keyCode] ?: UNKNOWN
        }
    }

    /** Whether a key press also types [characters] (AWT's KEY_TYPED): printable, and no Ctrl or Alt shortcut. */
    fun typesText(held: Set<KeyModifiers>, characters: String?): Boolean =
        !characters.isNullOrEmpty() && KeyModifiers.Control !in held && KeyModifiers.Alt !in held && characters.none { it.isISOControl() }

    fun awtModifiers(held: Set<KeyModifiers>): Int {
        var mask = 0
        if (KeyModifiers.Shift in held) mask = mask or InputEvent.SHIFT_DOWN_MASK
        if (KeyModifiers.Control in held) mask = mask or InputEvent.CTRL_DOWN_MASK
        if (KeyModifiers.Alt in held) mask = mask or InputEvent.ALT_DOWN_MASK
        if (KeyModifiers.Logo in held) mask = mask or InputEvent.META_DOWN_MASK
        return mask
    }

    fun pointerModifiers(held: Set<KeyModifiers>) = PointerKeyboardModifiers(
        isCtrlPressed = KeyModifiers.Control in held,
        isAltPressed = KeyModifiers.Alt in held,
        isShiftPressed = KeyModifiers.Shift in held,
        isMetaPressed = KeyModifiers.Logo in held,
    )

    private val PHYSICAL: Map<UInt, AwtKey> = buildMap {
        fun key(code: UInt, vk: Int, location: Int = STANDARD) = put(code, AwtKey(vk, location))
        key(KeyCode.Escape, AwtKeyEvent.VK_ESCAPE)
        listOf(KeyCode.`1`, KeyCode.`2`, KeyCode.`3`, KeyCode.`4`, KeyCode.`5`, KeyCode.`6`, KeyCode.`7`, KeyCode.`8`, KeyCode.`9`)
            .forEachIndexed { i, code -> key(code, AwtKeyEvent.VK_1 + i) }
        key(KeyCode.`0`, AwtKeyEvent.VK_0)
        val letters = mapOf(
            KeyCode.Q to 'Q', KeyCode.W to 'W', KeyCode.E to 'E', KeyCode.R to 'R', KeyCode.T to 'T', KeyCode.Y to 'Y',
            KeyCode.U to 'U', KeyCode.I to 'I', KeyCode.O to 'O', KeyCode.P to 'P', KeyCode.A to 'A', KeyCode.S to 'S',
            KeyCode.D to 'D', KeyCode.F to 'F', KeyCode.G to 'G', KeyCode.H to 'H', KeyCode.J to 'J', KeyCode.K to 'K',
            KeyCode.L to 'L', KeyCode.Z to 'Z', KeyCode.X to 'X', KeyCode.C to 'C', KeyCode.V to 'V', KeyCode.B to 'B',
            KeyCode.N to 'N', KeyCode.M to 'M',
        )
        for ((code, letter) in letters) key(code, AwtKeyEvent.VK_A + (letter - 'A'))
        key(KeyCode.minus, AwtKeyEvent.VK_MINUS)
        key(KeyCode.equal, AwtKeyEvent.VK_EQUALS)
        key(KeyCode.BackSpace, AwtKeyEvent.VK_BACK_SPACE)
        key(KeyCode.Tab, AwtKeyEvent.VK_TAB)
        key(KeyCode.bracketleft, AwtKeyEvent.VK_OPEN_BRACKET)
        key(KeyCode.bracketright, AwtKeyEvent.VK_CLOSE_BRACKET)
        key(KeyCode.Return, AwtKeyEvent.VK_ENTER)
        key(KeyCode.semicolon, AwtKeyEvent.VK_SEMICOLON)
        key(KeyCode.apostrophe, AwtKeyEvent.VK_QUOTE)
        key(KeyCode.grave, AwtKeyEvent.VK_BACK_QUOTE)
        key(KeyCode.backslash, AwtKeyEvent.VK_BACK_SLASH)
        key(KeyCode.comma, AwtKeyEvent.VK_COMMA)
        key(KeyCode.period, AwtKeyEvent.VK_PERIOD)
        key(KeyCode.slash, AwtKeyEvent.VK_SLASH)
        key(KeyCode.space, AwtKeyEvent.VK_SPACE)
        key(KeyCode.Control_L, AwtKeyEvent.VK_CONTROL, LEFT)
        key(KeyCode.Control_R, AwtKeyEvent.VK_CONTROL, RIGHT)
        key(KeyCode.Shift_L, AwtKeyEvent.VK_SHIFT, LEFT)
        key(KeyCode.Shift_R, AwtKeyEvent.VK_SHIFT, RIGHT)
        key(KeyCode.Alt_L, AwtKeyEvent.VK_ALT, LEFT)
        key(KeyCode.Alt_R, AwtKeyEvent.VK_ALT, RIGHT)
        key(KeyCode.Super_L, AwtKeyEvent.VK_META, LEFT)
        key(KeyCode.Super_R, AwtKeyEvent.VK_META, RIGHT)
        key(KeyCode.Caps_Lock, AwtKeyEvent.VK_CAPS_LOCK)
        key(KeyCode.Num_Lock, AwtKeyEvent.VK_NUM_LOCK, NUMPAD)
        key(KeyCode.Scroll_Lock, AwtKeyEvent.VK_SCROLL_LOCK)
        listOf(KeyCode.F1, KeyCode.F2, KeyCode.F3, KeyCode.F4, KeyCode.F5, KeyCode.F6, KeyCode.F7, KeyCode.F8, KeyCode.F9, KeyCode.F10)
            .forEachIndexed { i, code -> key(code, AwtKeyEvent.VK_F1 + i) }
        key(KeyCode.F11, AwtKeyEvent.VK_F11)
        key(KeyCode.F12, AwtKeyEvent.VK_F12)
        listOf(KeyCode.KP_0, KeyCode.KP_1, KeyCode.KP_2, KeyCode.KP_3, KeyCode.KP_4, KeyCode.KP_5, KeyCode.KP_6, KeyCode.KP_7, KeyCode.KP_8, KeyCode.KP_9)
            .forEachIndexed { i, code -> key(code, AwtKeyEvent.VK_NUMPAD0 + i, NUMPAD) }
        key(KeyCode.KP_Multiply, AwtKeyEvent.VK_MULTIPLY, NUMPAD)
        key(KeyCode.KP_Subtract, AwtKeyEvent.VK_SUBTRACT, NUMPAD)
        key(KeyCode.KP_Add, AwtKeyEvent.VK_ADD, NUMPAD)
        key(KeyCode.KP_DOT, AwtKeyEvent.VK_DECIMAL, NUMPAD)
        key(KeyCode.KP_Divide, AwtKeyEvent.VK_DIVIDE, NUMPAD)
        key(KeyCode.KP_Enter, AwtKeyEvent.VK_ENTER, NUMPAD)
        key(KeyCode.Home, AwtKeyEvent.VK_HOME)
        key(KeyCode.End, AwtKeyEvent.VK_END)
        key(KeyCode.Page_Up, AwtKeyEvent.VK_PAGE_UP)
        key(KeyCode.Page_Down, AwtKeyEvent.VK_PAGE_DOWN)
        key(KeyCode.Up, AwtKeyEvent.VK_UP)
        key(KeyCode.Down, AwtKeyEvent.VK_DOWN)
        key(KeyCode.Left, AwtKeyEvent.VK_LEFT)
        key(KeyCode.Right, AwtKeyEvent.VK_RIGHT)
        key(KeyCode.Insert, AwtKeyEvent.VK_INSERT)
        key(KeyCode.Delete, AwtKeyEvent.VK_DELETE)
        key(KeyCode.Pause, AwtKeyEvent.VK_PAUSE)
        key(KeyCode.Print, AwtKeyEvent.VK_PRINTSCREEN)
        key(KeyCode.Menu, AwtKeyEvent.VK_CONTEXT_MENU)
    }
}
```

### 2.6 `platform/FileClipboard.kt`: one picture rule, text, KDT branches

1. Replace
   ```kotlin
       private fun isPicture(paths: List<String>) =
           paths.size == 1 && paths[0].substringAfterLast('.', "").lowercase() in PICTURE_EXTENSIONS

       private val PICTURE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "bmp")
   ```
   with
   ```kotlin
       internal fun pictureMime(paths: List<String>): String? =
           if (paths.size == 1) PICTURE_TYPES[paths[0].substringAfterLast('.', "").lowercase()] else null

       private fun isPicture(paths: List<String>) = pictureMime(paths) != null

       /** Picture file extensions and the format each goes on the clipboard as. */
       private val PICTURE_TYPES = mapOf("png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "gif" to "image/gif", "bmp" to "image/bmp")
   ```
   (Keep the KDoc that sits above `isPicture` above `pictureMime`.)
2. In `write`, first line of the body:
   ```kotlin
           if (KdtMode.active) return KdtClipboard.putFiles(paths, cut)
   ```
3. In `read`, first line of the body (before `= runCatching {`, so turn the expression body into a block):
   ```kotlin
       fun read(): Files? {
           if (KdtMode.active) return KdtClipboard.files?.let { f -> f.copy(paths = f.paths.filter { File(it).exists() }) }?.takeIf { it.paths.isNotEmpty() }
           return runCatching {
               … the existing body, unchanged …
           }.getOrNull()
       }
   ```
4. Add after `write`:
   ```kotlin
       /** Puts [text] on the clipboard (a copied path, the benchmark report). */
       fun writeText(text: String) {
           if (KdtMode.active) return KdtClipboard.putText(text)
           runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
       }
   ```
5. Imports: `com.droid.wayfinder.platform.kdt.KdtClipboard`, `com.droid.wayfinder.platform.kdt.KdtMode`.

### 2.7 `platform/kdt/KdtClipboard.kt` (new)
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(ExperimentalComposeUiApi::class)

package com.droid.wayfinder.platform.kdt

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.platform.FileClipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.desktop.linux.DataSource
import org.jetbrains.desktop.linux.DataTransferContent
import org.jetbrains.desktop.linux.Event

/**
 * The Wayland clipboard in KDT mode. Files another app copies are fetched as soon as the clipboard changes, so
 * FileClipboard.read() stays synchronous (paste() reads it on the spot). Text is fetched when a text field pastes.
 * Loop thread only.
 */
internal object KdtClipboard {
    // ── Control Panel ──────────────────────────────────────────────────────
    const val GNOME = "x-special/gnome-copied-files"
    const val URI_LIST = "text/uri-list"
    /** Text formats, best first. Offered for copied text, and read in this order. */
    val TEXT = listOf("text/plain;charset=utf-8", "UTF8_STRING", "text/plain")
    /** An app that owns the clipboard but never answers must not hang a paste. */
    private const val REQUEST_TIMEOUT_MS = 2_000L

    // ── State ──────────────────────────────────────────────────────────────
    /** What Wayfinder offers while it owns the clipboard: format → its bytes, made when another app asks. */
    private var offered: Map<String, () -> ByteArray> = emptyMap()
    /** The files on the clipboard (Wayfinder's or another app's), or null. */
    @Volatile var files: FileClipboard.Files? = null
        private set
    private var nextSerial = 1
    /** Counts clipboard changes, so a slow fetch can't overwrite a newer one. */
    private var change = 0
    private val pending = HashMap<Int, CompletableDeferred<DataTransferContent?>>()

    // ── Writing ────────────────────────────────────────────────────────────

    /** Same formats as the X11 FileClipboard: GNOME's list, a URI list and, for one copied picture, the picture. */
    fun putFiles(paths: List<String>, cut: Boolean) {
        if (paths.isEmpty()) {
            putText("")
            return
        }
        val picture = if (cut) null else FileClipboard.pictureMime(paths)
        offer(buildMap {
            put(GNOME) { FileUris.gnomeCopied(paths, cut).toByteArray() }
            put(URI_LIST) { FileUris.uriList(paths).toByteArray() }
            if (picture != null) put(picture) { File(paths[0]).readBytes() }
        })
        files = FileClipboard.Files(paths, cut)
    }

    fun putText(text: String) {
        val bytes = text.toByteArray()
        offer(TEXT.associateWith { { bytes } })
        files = null
    }

    private fun offer(formats: Map<String, () -> ByteArray>) {
        offered = formats
        change++
        KdtHost.app.clipboardPut(formats.keys.toList())
    }

    /** ApplicationConfig.getDataTransferData for DataSource.Clipboard. */
    fun dataFor(mime: String): ByteArray? = offered[mime]?.invoke()

    /** Another app took the clipboard. */
    fun onCancelled() {
        offered = emptyMap()
    }

    // ── Reading ────────────────────────────────────────────────────────────

    /** The clipboard changed (or the window got the keyboard): fetch the files on it, if any. */
    fun onAvailable(event: Event.DataTransferAvailable) {
        if (event.dataSource != DataSource.Clipboard) return
        val ticket = ++change
        val mime = filesFormat(event.mimeTypes)
        if (mime == null) {
            files = null
            return
        }
        CoroutineScope(KdtMain).launch {
            val content = request(mime)
            if (ticket == change) files = content?.let { parseFiles(it.mimeType, it.data) }
        }
    }

    fun onData(event: Event.DataTransfer) {
        pending.remove(event.serial)?.complete(event.content)
    }

    suspend fun readText(): String? {
        val available = KdtHost.app.clipboardGetAvailableMimeTypes()
        val mime = TEXT.firstOrNull { it in available } ?: return null
        return request(mime)?.data?.decodeToString()
    }

    private suspend fun request(mime: String): DataTransferContent? {
        val serial = nextSerial++
        val answer = CompletableDeferred<DataTransferContent?>()
        pending[serial] = answer
        KdtHost.app.clipboardPaste(serial, listOf(mime))
        return withTimeoutOrNull(REQUEST_TIMEOUT_MS) { answer.await() }.also { pending.remove(serial) }
    }

    // ── Formats (pure) ─────────────────────────────────────────────────────

    fun filesFormat(mimes: List<String>): String? = when {
        GNOME in mimes -> GNOME
        URI_LIST in mimes -> URI_LIST
        else -> null
    }

    /** The same parsing as the X11 FileClipboard.read(). */
    fun parseFiles(mime: String, data: ByteArray): FileClipboard.Files? {
        val text = data.decodeToString()
        val found = when (mime) {
            GNOME -> FileClipboard.Files(FileUris.parse(text), text.startsWith("cut"))
            URI_LIST -> FileClipboard.Files(FileUris.parse(text), false)
            else -> return null
        }
        return found.takeIf { it.paths.isNotEmpty() }
    }

    // ── Compose ────────────────────────────────────────────────────────────

    /** The clipboard of Compose's text fields (search box, address bar, rename). Desktop clip entries wrap a Transferable. */
    val compose: Clipboard = object : Clipboard {
        override suspend fun getClipEntry(): ClipEntry? = readText()?.let { ClipEntry(StringSelection(it)) }

        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
            val transferable = clipEntry?.nativeClipEntry as? Transferable
            val text = transferable?.takeIf { it.isDataFlavorSupported(DataFlavor.stringFlavor) }
                ?.getTransferData(DataFlavor.stringFlavor) as? String
            putText(text ?: "")
        }
    }
}
```

### 2.8 `platform/kdt/KdtWindow.kt` (new)
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)

package com.droid.wayfinder.platform.kdt

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.platform.BackDispatcher
import com.droid.wayfinder.platform.Trace
import com.droid.wayfinder.ui.list.DragController
import java.awt.Cursor
import java.awt.event.KeyEvent as AwtKeyEvent
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import org.jetbrains.desktop.linux.*
import org.jetbrains.skia.BackendRenderTarget
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.FramebufferFormat
import org.jetbrains.skia.GLAssembledInterface
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceColorFormat
import org.jetbrains.skia.SurfaceOrigin
import org.jetbrains.skia.impl.use
import org.jetbrains.skia.makeGLWithInterface

/**
 * One Wayfinder window in KDT mode: a native Wayland surface that Skia draws on with EGL, running its own Compose
 * scene. KdtHost creates it and routes its events here. Loop thread only.
 */
class KdtWindow internal constructor(
    private val app: Application,
    val id: WindowId,
    width: Int,
    height: Int,
    private val onClosed: (KdtWindow) -> Unit,
) {
    // ── Fields ─────────────────────────────────────────────────────────────
    /** Escape that nothing in the window used goes back, as the AWT window's onKeyEvent does (Main.kt). */
    val back = BackDispatcher()

    /** This window's DragController, from AppRoot through LocalDragBinder: drops from other apps land on its targets. */
    var drag: DragController? = null

    /** Shown where Compose hasn't drawn yet (ARGB). Main.kt sets it from the theme. */
    var background: Int = DEFAULT_BACKGROUND

    private val native: Window = app.createWindow(
        WindowParams(
            windowId = id,
            appId = "wayfinder", // matches wayfinder.desktop (packaging/install.sh), like the X11 window class
            title = "Wayfinder",
            size = LogicalSize.makeWH(width, height),
            renderingMode = RenderingMode.EGL,
            clientSideDecorationFrame = WindowFrame(
                WindowFrame.Padding.withAll(LogicalPixelsInt(0)),
                WindowFrame.ResizerThickness.withAll(LogicalPixelsInt(0)),
            ),
        ),
    )
    private val info = Info()
    private var scale = 1.0
    @Volatile private var dirty = true
    private var closed = false
    private var shown = false

    private var gl: DirectContext? = null
    private var target: BackendRenderTarget? = null
    private var surface: Surface? = null
    private var surfaceSize = IntSize.Zero

    private var pointer = Offset.Zero
    private var buttons = PointerButtons()
    private val keySource = object : java.awt.Component() {}

    private val lifecycleOwner = object : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }
    private val platform = object : PlatformContext.Empty() {
        override val windowInfo: WindowInfo get() = info
        override val inputModeManager: InputModeManager = object : InputModeManager {
            override var inputMode by mutableStateOf(InputMode.Keyboard)
            override fun requestInputMode(inputMode: InputMode): Boolean {
                this.inputMode = inputMode
                return true
            }
        }
        override val clipboard: Clipboard get() = KdtClipboard.compose
        override fun setPointerIcon(pointerIcon: PointerIcon) = native.setPointerShape(pointerShape(pointerIcon))
    }
    private val recomposer = FrameRecomposer(KdtMain) { }
    private val scene: ComposeScene

    init {
        lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        scene = CanvasLayersComposeScene(
            recomposer, Density(scale.toFloat()), LayoutDirection.Ltr, IntSize(width, height), platform,
            { dirty = true }, { dirty = true },
        )
    }

    private class Info : WindowInfo {
        override var isWindowFocused by mutableStateOf(true)
        override var keyboardModifiers by mutableStateOf(PointerKeyboardModifiers())
        override var containerSize by mutableStateOf(IntSize.Zero)
    }

    internal fun setContent(content: @Composable (KdtWindow) -> Unit) {
        scene.setContent { CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { content(this) } }
    }

    // ── Drawing ────────────────────────────────────────────────────────────

    /** Runs one Compose frame per compositor frame callback; draws only when something changed. True = drew. */
    internal fun draw(event: Event.WindowDraw): Boolean {
        if (closed) return false
        val size = IntSize(event.size.width.rawPhysical, event.size.height.rawPhysical)
        if (scene.size != size) {
            scene.size = size
            info.containerSize = size
            dirty = true
        }
        recomposer.performFrame(System.nanoTime())
        if (!dirty && !scene.hasPendingDraw && !scene.hasPendingMeasureOrLayout) return false
        dirty = false
        // KDT's EGL context is current during this callback. Skia's own GL loader can't find it: use KDT's.
        val context = gl ?: app.getEglProcFunc()!!.let { proc ->
            GLAssembledInterface.createFromNativePointers(ctxPtr = proc.ctxPtr, fPtr = proc.fPtr).use { DirectContext.makeGLWithInterface(it) }
        }.also { gl = it }
        if (surface == null || surfaceSize != size) {
            surface?.close()
            target?.close()
            target = BackendRenderTarget.makeGL(size.width, size.height, 1, 8, 0, FramebufferFormat.GR_GL_RGBA8)
            surface = Surface.makeFromBackendRenderTarget(context, target!!, SurfaceOrigin.BOTTOM_LEFT, SurfaceColorFormat.RGBA_8888, ColorSpace.sRGB, null)
            surfaceSize = size
        }
        val canvas = surface!!.canvas
        canvas.clear(background)
        scene.measureAndLayout()
        scene.draw(canvas.asComposeCanvas())
        surface!!.flushAndSubmit()
        if (!shown) {
            shown = true
            Trace.mark("window shown")
        }
        return true
    }

    // ── Window state ───────────────────────────────────────────────────────

    internal fun onConfigure(event: Event.WindowConfigure) {
        info.isWindowFocused = event.active
    }

    internal fun onScale(newScale: Double) {
        scale = newScale
        scene.density = Density(scale.toFloat())
        dirty = true
    }

    internal fun onKeyboardFocus(focused: Boolean) {
        info.isWindowFocused = focused
    }

    internal fun onModifiers(modifiers: PointerKeyboardModifiers) {
        info.keyboardModifiers = modifiers
    }

    /** Closes after the current event: it may be called from inside this window's own composition. */
    fun close() {
        if (closed) return
        closed = true
        KdtHost.post {
            scene.close() // disposes the composition, so the view model's onCleared runs (Main.kt rememberWindowViewModel)
            gl?.abandon() // the EGL context isn't current here: Skia must not touch GL while freeing
            surface?.close()
            target?.close()
            gl?.close()
            native.close()
            onClosed(this)
        }
    }

    // ── Pointer ────────────────────────────────────────────────────────────

    internal fun onPointer(type: PointerEventType, at: LogicalPoint, button: PointerButton? = null) {
        pointer = px(at)
        scene.sendPointerEvent(type, pointer, type = PointerType.Mouse, buttons = buttons, keyboardModifiers = info.keyboardModifiers, button = button)
    }

    internal fun onButton(button: MouseButton, down: Boolean, at: LogicalPoint) {
        setButton(button, down)
        onPointer(if (down) PointerEventType.Press else PointerEventType.Release, at, composeButton(button))
    }

    internal fun onScroll(event: Event.ScrollWheel) {
        // A mouse wheel reports steps (120 per notch); a touchpad reports distance in logical pixels.
        fun steps(d: ScrollData) = if (d.wheelValue120 != 0) d.wheelValue120 / 120f else (d.delta.rawLogical / PIXELS_PER_WHEEL_STEP).toFloat()
        pointer = px(event.locationInWindow)
        scene.sendPointerEvent(
            PointerEventType.Scroll, pointer, scrollDelta = Offset(steps(event.horizontalScroll), steps(event.verticalScroll)),
            type = PointerType.Mouse, buttons = buttons, keyboardModifiers = info.keyboardModifiers,
        )
    }

    private fun px(p: LogicalPoint) = Offset((p.x.rawLogical * scale).toFloat(), (p.y.rawLogical * scale).toFloat())

    private fun composeButton(b: MouseButton) = when (b) {
        MouseButton.LEFT -> PointerButton.Primary
        MouseButton.RIGHT -> PointerButton.Secondary
        MouseButton.MIDDLE -> PointerButton.Tertiary
        MouseButton.SIDE -> PointerButton.Back
        MouseButton.EXTRA -> PointerButton.Forward
        else -> null
    }

    private fun setButton(b: MouseButton, down: Boolean) {
        val p = buttons
        buttons = PointerButtons(
            isPrimaryPressed = if (b == MouseButton.LEFT) down else p.isPrimaryPressed,
            isSecondaryPressed = if (b == MouseButton.RIGHT) down else p.isSecondaryPressed,
            isTertiaryPressed = if (b == MouseButton.MIDDLE) down else p.isTertiaryPressed,
            isBackPressed = if (b == MouseButton.SIDE) down else p.isBackPressed,
            isForwardPressed = if (b == MouseButton.EXTRA) down else p.isForwardPressed,
        )
    }

    // ── Keyboard ───────────────────────────────────────────────────────────

    /** Sends one key to the scene (plus KEY_TYPED for the text it types). Returns whether the window used it. */
    internal fun onKey(keyCode: UInt, keySym: UInt, characters: String?, down: Boolean, held: Set<KeyModifiers>): Boolean {
        val key = KdtKeys.awtKey(keyCode, keySym)
        val mask = KdtKeys.awtModifiers(held)
        val now = System.currentTimeMillis()
        var used = false
        // AWT has no release for a key it doesn't know.
        if (down || key.code != AwtKeyEvent.VK_UNDEFINED) {
            val char = if (down) characters?.singleOrNull() ?: AwtKeyEvent.CHAR_UNDEFINED else AwtKeyEvent.CHAR_UNDEFINED
            val id = if (down) AwtKeyEvent.KEY_PRESSED else AwtKeyEvent.KEY_RELEASED
            used = scene.sendKeyEvent(AwtKeyEvent(keySource, id, now, mask, key.code, char, key.location).toCompose())
        }
        if (down && KdtKeys.typesText(held, characters)) {
            for (c in characters!!) {
                val typed = AwtKeyEvent(keySource, AwtKeyEvent.KEY_TYPED, now, mask, AwtKeyEvent.VK_UNDEFINED, c, AwtKeyEvent.KEY_LOCATION_UNKNOWN)
                used = scene.sendKeyEvent(typed.toCompose()) || used
            }
        }
        if (down && !used && key.code == AwtKeyEvent.VK_ESCAPE) used = back.dispatch()
        return used
    }

    // invokeWithArguments, not invoke: ProGuard rejects the signature-polymorphic invoke ("can't find referenced method").
    private fun AwtKeyEvent.toCompose() = KeyEvent(TO_COMPOSE.invokeWithArguments(this))

    // ── Drag and drop ──────────────────────────────────────────────────────

    /** Another app's drag is over the window: offer to copy files (never move), and highlight the target. */
    internal fun queryDrop(query: DragAndDropQueryData): DragAndDropQueryResponse {
        val files = KdtClipboard.URI_LIST in query.mimeTypes
        drag?.hoverExternal(if (files) px(query.locationInWindow) else null)
        val copy = SupportedActionsForMime(KdtClipboard.URI_LIST, setOf(DragAndDropAction.Copy), DragAndDropAction.Copy)
        return DragAndDropQueryResponse(if (files) listOf(copy) else emptyList())
    }

    internal fun onDrop(event: Event.DropPerformed) {
        val files = event.content?.takeIf { it.mimeType == KdtClipboard.URI_LIST }
            ?.let { FileUris.parse(it.data.decodeToString()) }.orEmpty()
        Trace.count("kdt drop in")
        drag?.dropExternal(px(event.locationInWindow), files)
    }

    internal fun onDropLeave() {
        drag?.hoverExternal(null)
    }

    /** Called when an in-window drag leaves the window (LocalFileDragOut): hands it to a Wayland drag, copy only. */
    fun startDragOut(paths: List<String>, @Suppress("UNUSED_PARAMETER") onFailure: (String) -> Unit) {
        KdtHost.dragOutData = FileUris.uriList(paths)
        Trace.count("kdt drag out started")
        native.startDragAndDrop(StartDragAndDropParams(listOf(KdtClipboard.URI_LIST), setOf(DragAndDropAction.Copy), null))
        // The compositor owns the pointer now: end Compose's gesture, or it would wait for a release that never comes.
        setButton(MouseButton.LEFT, false)
        KdtHost.post {
            if (!closed) {
                scene.sendPointerEvent(
                    PointerEventType.Release, pointer, type = PointerType.Mouse, buttons = buttons,
                    keyboardModifiers = info.keyboardModifiers, button = PointerButton.Primary,
                )
            }
        }
    }

    private companion object {
        // ── Control Panel ──────────────────────────────────────────────────
        /** Touchpad scroll distance (logical px) that counts as one wheel step. Tune in Phase 4 against the X11 window. */
        const val PIXELS_PER_WHEEL_STEP = 40.0

        /** Until the theme sets [background]: the dark window colour. */
        const val DEFAULT_BACKGROUND = 0xFF101418.toInt()

        /** Compose's own AWT → Compose key conversion (KeyEvent_desktopKt.toComposeEvent) is internal: call it by handle. */
        val TO_COMPOSE: MethodHandle = MethodHandles.lookup().findStatic(
            Class.forName("androidx.compose.ui.input.key.KeyEvent_desktopKt"),
            "toComposeEvent",
            MethodType.methodType(Any::class.java, AwtKeyEvent::class.java),
        )
    }
}

/** The Wayland cursor for a Compose pointer icon. Compose desktop's icons wrap an AWT cursor (AwtCursor.getCursor). */
internal fun pointerShape(icon: PointerIcon): PointerShape {
    val type = runCatching { (icon.javaClass.getMethod("getCursor").invoke(icon) as Cursor).type }.getOrDefault(Cursor.DEFAULT_CURSOR)
    return when (type) {
        Cursor.HAND_CURSOR -> PointerShape.Pointer
        Cursor.TEXT_CURSOR -> PointerShape.Text
        Cursor.CROSSHAIR_CURSOR -> PointerShape.Crosshair
        Cursor.WAIT_CURSOR -> PointerShape.Wait
        Cursor.MOVE_CURSOR -> PointerShape.Move
        Cursor.E_RESIZE_CURSOR, Cursor.W_RESIZE_CURSOR -> PointerShape.EwResize
        Cursor.N_RESIZE_CURSOR, Cursor.S_RESIZE_CURSOR -> PointerShape.NsResize
        Cursor.NE_RESIZE_CURSOR, Cursor.SW_RESIZE_CURSOR -> PointerShape.NeswResize
        Cursor.NW_RESIZE_CURSOR, Cursor.SE_RESIZE_CURSOR -> PointerShape.NwseResize
        else -> PointerShape.Default
    }
}
```

### 2.9 `platform/kdt/KdtHost.kt` (new)
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(InternalComposeUiApi::class)

package com.droid.wayfinder.platform.kdt

import androidx.compose.runtime.Composable
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventType
import com.droid.wayfinder.platform.MemoryReturn
import com.droid.wayfinder.platform.Trace
import org.jetbrains.desktop.linux.*

/** The kotlin-desktop-toolkit application in KDT mode: its event loop (Wayfinder's UI thread) and its windows. */
object KdtHost {
    // ── Fields ─────────────────────────────────────────────────────────────
    lateinit var app: Application
        private set
    private var loopThread: Thread? = null
    private val windows = LinkedHashMap<WindowId, KdtWindow>()
    private var nextWindowId: WindowId = 1

    /** The window with the keyboard: key events carry no window. */
    private var keyboardWindow: KdtWindow? = null

    /** Modifier keys held now (they apply to whichever window gets the next key or click). */
    private var held: Set<KeyModifiers> = emptySet()

    /** The text/uri-list of the current drag out. */
    internal var dragOutData = ""

    fun onLoopThread() = Thread.currentThread() === loopThread

    fun post(block: Runnable) = app.runOnEventLoopAsync { block.run() }

    /** KdtMode.start, on the main thread, right after the native library loaded. */
    internal fun create() {
        app = Application()
    }

    // ── Windows ────────────────────────────────────────────────────────────

    /** Opens a window whose UI is [content]. Loop thread, outside any window's event handling: from [run]'s onStarted, or through [post]. */
    fun openWindow(width: Int, height: Int, content: @Composable (KdtWindow) -> Unit): KdtWindow {
        val window = KdtWindow(app, nextWindowId++, width, height, onClosed = ::closed)
        windows[window.id] = window
        window.setContent(content)
        return window
    }

    private fun closed(window: KdtWindow) {
        windows.remove(window.id)
        if (keyboardWindow === window) keyboardWindow = null
        if (windows.isEmpty()) app.stopEventLoop()
    }

    // ── Event loop ─────────────────────────────────────────────────────────

    /** Runs the event loop on the calling (main) thread until the last window closed. [onStarted] opens the first window. */
    fun run(onStarted: () -> Unit) {
        loopThread = Thread.currentThread()
        // Compose's own windows register Skia as Compose's graphics; a custom host must do it before its first scene.
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        app.runEventLoop(
            ApplicationConfig(
                eventHandler = { event ->
                    val start = System.nanoTime()
                    val used = handle(event, onStarted)
                    Trace.uiEventDone(start)
                    if (used) EventHandlerResult.Stop else EventHandlerResult.Continue
                },
                queryDragAndDropTarget = { query -> windows[query.windowId]?.queryDrop(query) ?: DragAndDropQueryResponse(emptyList()) },
                getDataTransferData = { source, mime ->
                    when (source) {
                        DataSource.DragAndDrop -> if (mime == KdtClipboard.URI_LIST) dragOutData.toByteArray() else null
                        DataSource.Clipboard -> KdtClipboard.dataFor(mime)
                        else -> null
                    }
                },
            ),
        )
    }

    /** Returns true when the event was used (for WindowDraw: when the window drew). */
    private fun handle(event: Event, onStarted: () -> Unit): Boolean {
        when (event) {
            Event.ApplicationStarted -> onStarted()

            // Keyboard: no window in the event, so it goes to the window with the keyboard.
            is Event.ModifiersChanged -> {
                held = event.modifiers
                val modifiers = KdtKeys.pointerModifiers(held)
                windows.values.forEach { it.onModifiers(modifiers) }
            }
            is Event.KeyDown -> {
                MemoryReturn.onHostInput()
                return keyboardWindow?.onKey(event.keyCode.value, event.key.value, event.characters, down = true, held = held) ?: false
            }
            is Event.KeyUp -> {
                MemoryReturn.onHostInput()
                return keyboardWindow?.onKey(event.keyCode.value, event.key.value, null, down = false, held = held) ?: false
            }
            is Event.WindowKeyboardEnter -> {
                keyboardWindow = windows[event.windowId]
                keyboardWindow?.onKeyboardFocus(true)
                MemoryReturn.onHostFocus(true)
            }
            is Event.WindowKeyboardLeave -> {
                windows[event.windowId]?.onKeyboardFocus(false)
                if (keyboardWindow?.id == event.windowId) keyboardWindow = null
                MemoryReturn.onHostFocus(false)
            }

            // Window
            is Event.WindowConfigure -> windows[event.windowId]?.onConfigure(event)
            is Event.WindowScaleChanged -> windows[event.windowId]?.onScale(event.newScale.rawScale)
            is Event.WindowDraw -> return windows[event.windowId]?.draw(event) ?: false
            is Event.WindowCloseRequest -> windows[event.windowId]?.close()

            // Pointer
            is Event.MouseEntered -> windows[event.windowId]?.onPointer(PointerEventType.Enter, event.locationInWindow)
            is Event.MouseExited -> windows[event.windowId]?.onPointer(PointerEventType.Exit, event.locationInWindow)
            is Event.MouseMoved -> {
                MemoryReturn.onHostInput()
                windows[event.windowId]?.onPointer(PointerEventType.Move, event.locationInWindow)
            }
            is Event.MouseDown -> {
                MemoryReturn.onHostInput()
                windows[event.windowId]?.onButton(event.button, down = true, at = event.locationInWindow)
            }
            is Event.MouseUp -> {
                MemoryReturn.onHostInput()
                windows[event.windowId]?.onButton(event.button, down = false, at = event.locationInWindow)
            }
            is Event.ScrollWheel -> {
                MemoryReturn.onHostInput()
                windows[event.windowId]?.onScroll(event)
            }

            // Drag and drop
            is Event.DropPerformed -> windows[event.windowId]?.onDrop(event)
            is Event.DragAndDropLeave -> windows[event.windowId]?.onDropLeave()
            is Event.DragAndDropFinished -> Trace.count("kdt drag out finished, ${event.action}")

            // Clipboard
            is Event.DataTransferAvailable -> KdtClipboard.onAvailable(event)
            is Event.DataTransfer -> KdtClipboard.onData(event)
            is Event.DataTransferCancelled ->
                if (event.dataSource == DataSource.Clipboard) KdtClipboard.onCancelled() else Trace.count("kdt drag out cancelled")

            else -> return false
        }
        return true
    }
}
```

### 2.10 `platform/Trace.kt`

1. First line of `timeUiThread()`'s body: change `if (!enabled) return` to
   ```kotlin
           if (!enabled || KdtMode.active) return
   ```
2. Add after `timeUiThread()`:
   ```kotlin
       /** The same check for the KDT event loop (platform/kdt), which has no AWT event queue. */
       fun uiEventDone(startNanos: Long) {
           if (!enabled) return
           val ms = (System.nanoTime() - startNanos) / 1_000_000
           if (ms > FRAME_BUDGET_MS) println("trace: slow ui event ${ms}ms at ${uptime()}")
       }
   ```
3. Import `com.droid.wayfinder.platform.kdt.KdtMode`.

### 2.11 `platform/MemoryReturn.kt`

1. In the `// ── State ──` section add:
   ```kotlin
       /** Set by the KDT host (platform/kdt), which has no AWT windows: whether any Wayfinder window has the keyboard. */
       @Volatile private var hostFocused: Boolean? = null
   ```
2. In `install`, replace
   ```kotlin
           val toolkit = Toolkit.getDefaultToolkit()
           toolkit.addAWTEventListener({ onInput() }, INPUT_EVENTS)
           toolkit.addAWTEventListener({ onWindow(it) }, WINDOW_EVENTS)
   ```
   with
   ```kotlin
           // In KDT mode there are no AWT events: KdtHost calls onHostInput and onHostFocus instead.
           if (!KdtMode.active) {
               val toolkit = Toolkit.getDefaultToolkit()
               toolkit.addAWTEventListener({ onInput() }, INPUT_EVENTS)
               toolkit.addAWTEventListener({ onWindow(it) }, WINDOW_EVENTS)
           }
   ```
3. Add after `onWindow`:
   ```kotlin
       /** Key or pointer input in a KDT window. */
       fun onHostInput() = onInput()

       /** A KDT window got or lost the keyboard. Moving between Wayfinder's own windows sends lost, then got. */
       fun onHostFocus(focused: Boolean) {
           hostFocused = focused
           if (!focused) worker.schedule(Runnable { checkAway() }, AWAY_MS, TimeUnit.MILLISECONDS)
       }
   ```
4. In `checkAway`, replace the condition `KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow == null` with
   ```kotlin
   (hostFocused?.not() ?: (KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow == null))
   ```
5. Import `com.droid.wayfinder.platform.kdt.KdtMode`.

### 2.12 Unit tests (new, package `com.droid.wayfinder.platform.kdt`, folder `app/src/test/kotlin/com/droid/wayfinder/platform/kdt/`)

`KdtModeTest.kt`:
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KdtModeTest {
    private fun decide(backend: String? = null, setting: Boolean = false, lowMemory: Boolean = false, wayland: String? = "wayland-1", arch: String? = "amd64") =
        KdtMode.decide(backend, setting, lowMemory, wayland, arch)

    @Test fun offByDefault() = assertFalse(decide())
    @Test fun settingTurnsItOn() = assertTrue(decide(setting = true))
    @Test fun lowerMemoryModeKeepsX11() = assertFalse(decide(setting = true, lowMemory = true))
    @Test fun propertyOverridesTheSetting() {
        assertTrue(decide(backend = "wayland"))
        assertFalse(decide(backend = "x11", setting = true))
    }
    @Test fun needsAWaylandSessionOnX64() {
        assertFalse(decide(backend = "wayland", wayland = null))
        assertFalse(decide(backend = "wayland", wayland = ""))
        assertFalse(decide(backend = "wayland", arch = "aarch64"))
    }
    @Test fun stayInactiveInTests() = assertFalse(KdtMode.active)
}
```
`KdtKeysTest.kt`:
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import org.jetbrains.desktop.linux.KeyCode
import org.jetbrains.desktop.linux.KeyModifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KdtKeysTest {
    @Test fun lettersFollowTheLayout() {
        // AZERTY: the key in QWERTY's Q position types "a" and must be VK_A, as with AWT on X11.
        assertEquals(KdtKeys.AwtKey(KeyEvent.VK_A, KeyEvent.KEY_LOCATION_STANDARD), KdtKeys.awtKey(KeyCode.Q, 'a'.code.toUInt()))
        assertEquals(KeyEvent.VK_N, KdtKeys.awtKey(KeyCode.N, 'N'.code.toUInt()).code)
    }

    @Test fun symbolsFollowThePhysicalKey() {
        assertEquals(KeyEvent.VK_1, KdtKeys.awtKey(KeyCode.`1`, '!'.code.toUInt()).code)
        assertEquals(KeyEvent.VK_EQUALS, KdtKeys.awtKey(KeyCode.equal, '+'.code.toUInt()).code)
        // Arabic-script layout: a letter that isn't Latin still gives the physical key, so Ctrl+C keeps working.
        assertEquals(KeyEvent.VK_C, KdtKeys.awtKey(KeyCode.C, 0x0632U).code)
    }

    @Test fun specialKeysAndLocations() {
        assertEquals(KeyEvent.VK_ESCAPE, KdtKeys.awtKey(KeyCode.Escape, 0xff1bU).code)
        assertEquals(KeyEvent.VK_BACK_SPACE, KdtKeys.awtKey(KeyCode.BackSpace, 0xff08U).code)
        assertEquals(KdtKeys.AwtKey(KeyEvent.VK_ENTER, KeyEvent.KEY_LOCATION_NUMPAD), KdtKeys.awtKey(KeyCode.KP_Enter, 0xff8dU))
        assertEquals(KdtKeys.AwtKey(KeyEvent.VK_SHIFT, KeyEvent.KEY_LOCATION_RIGHT), KdtKeys.awtKey(KeyCode.Shift_R, 0xffe2U))
        assertEquals(KeyEvent.VK_UNDEFINED, KdtKeys.awtKey(250U, 0U).code)
    }

    @Test fun typedTextSkipsShortcutsAndControlCharacters() {
        assertTrue(KdtKeys.typesText(emptySet(), "a"))
        assertTrue(KdtKeys.typesText(setOf(KeyModifiers.Shift), "A"))
        assertFalse(KdtKeys.typesText(setOf(KeyModifiers.Control), "c"))
        assertFalse(KdtKeys.typesText(emptySet(), "\b"))
        assertFalse(KdtKeys.typesText(emptySet(), null))
    }

    @Test fun modifierMask() {
        assertEquals(InputEvent.CTRL_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK, KdtKeys.awtModifiers(setOf(KeyModifiers.Control, KeyModifiers.Shift)))
    }
}
```
`KdtClipboardTest.kt`:
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.platform.FileClipboard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KdtClipboardTest {
    @Test fun prefersGnomeListThenUriList() {
        assertEquals(KdtClipboard.GNOME, KdtClipboard.filesFormat(listOf("text/plain", KdtClipboard.URI_LIST, KdtClipboard.GNOME)))
        assertEquals(KdtClipboard.URI_LIST, KdtClipboard.filesFormat(listOf("text/plain", KdtClipboard.URI_LIST)))
        assertNull(KdtClipboard.filesFormat(listOf("text/plain;charset=utf-8")))
    }

    @Test fun readsWhatItWrites() {
        val paths = listOf("/tmp/a b.txt", "/tmp/c.png")
        assertEquals(FileClipboard.Files(paths, true), KdtClipboard.parseFiles(KdtClipboard.GNOME, FileUris.gnomeCopied(paths, true).toByteArray()))
        assertEquals(FileClipboard.Files(paths, false), KdtClipboard.parseFiles(KdtClipboard.GNOME, FileUris.gnomeCopied(paths, false).toByteArray()))
        assertEquals(FileClipboard.Files(paths, false), KdtClipboard.parseFiles(KdtClipboard.URI_LIST, FileUris.uriList(paths).toByteArray()))
    }

    @Test fun ignoresOtherFormatsAndEmptyLists() {
        assertNull(KdtClipboard.parseFiles("text/plain", "/tmp/a".toByteArray()))
        assertNull(KdtClipboard.parseFiles(KdtClipboard.URI_LIST, ByteArray(0)))
    }

    @Test fun onePictureGoesAlongAsAPicture() {
        assertEquals("image/png", FileClipboard.pictureMime(listOf("/tmp/a.PNG")))
        assertEquals("image/jpeg", FileClipboard.pictureMime(listOf("/tmp/a.jpg")))
        assertNull(FileClipboard.pictureMime(listOf("/tmp/a.png", "/tmp/b.png")))
        assertNull(FileClipboard.pictureMime(listOf("/tmp/a.txt")))
    }
}
```
`KdtPlatformTest.kt` (cursor shapes and the dispatcher factory):
```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(InternalCoroutinesApi::class)

package com.droid.wayfinder.platform.kdt

import androidx.compose.ui.input.pointer.PointerIcon
import java.awt.Cursor
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.internal.MainDispatcherFactory
import org.jetbrains.desktop.linux.PointerShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class KdtPlatformTest {
    @Test fun cursorShapes() {
        assertEquals(PointerShape.Pointer, pointerShape(PointerIcon.Hand))
        assertEquals(PointerShape.Text, pointerShape(PointerIcon.Text))
        assertEquals(PointerShape.EwResize, pointerShape(PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR))))
        assertEquals(PointerShape.Default, pointerShape(PointerIcon.Default))
    }

    private class FakeDispatcher : MainCoroutineDispatcher() {
        override val immediate: MainCoroutineDispatcher get() = this
        override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
    }

    private class FakeFactory(override val loadPriority: Int, val dispatcher: MainCoroutineDispatcher) : MainDispatcherFactory {
        override fun createDispatcher(allFactories: List<MainDispatcherFactory>) = dispatcher
    }

    @Test fun outsideKdtModeTheFactoryHandsOverDownwards() {
        val swing = FakeFactory(0, FakeDispatcher())
        val test = FakeFactory(Int.MAX_VALUE, FakeDispatcher())
        val ours = KdtMainFactory()
        assertSame(swing.dispatcher, ours.createDispatcher(listOf(test, ours, swing)))
    }
}
```

**Verify**
1. `./gradlew :app:build` passes, including the four new test classes.
2. The X11 window is unchanged: `./gradlew :app:run` with throwaway folders (no `wayfinder.backend`), browse, copy and paste a file, close. With `-Dwayfinder.trace=true` the output has no `kdt` line.

| Step | Status | Notes |
|---|---|---|
| 2.1 setting | Done | Default `true` (user decision, see Status) |
| 2.2–2.4 mode, dispatcher, shadow | Done | Code copied from this plan unchanged |
| 2.5 keys | Done | |
| 2.6–2.7 clipboard | Done | `FileClipboard.read` re-indented for the new block body |
| 2.8–2.9 window, host | Done | |
| 2.10–2.11 Trace, MemoryReturn | Done | |
| 2.12 tests | Done | `KdtModeTest` changed for the new default (`onWhenTheSettingIsOn`, `offWhenTheSettingIsOff`); `UiPrefsTest` round-trips `nativeWayland = false` |
| Build + X11 check | Done | Build passes. The X11 window is checked by Phase 5's `nativeWayland=false` run: no `kdt` line, clean exit |

---

## Phase 3: wire the app to the KDT host

### 3.1 `Main.kt`

1. Below `val LocalFileDragOut = …` add:
   ```kotlin
   /** Gives the window host this window's DragController, so drops from other apps reach it (KDT windows only). */
   val LocalDragBinder = staticCompositionLocalOf<(DragController) -> Unit> { {} }
   ```
2. In `main`, directly after `Trace.mark("main")`:
   ```kotlin
       // First, before anything touches AWT: the native Wayland window needs a headless AWT (docs/kdt-wayland-plan.md).
       KdtMode.start(Settings().uiPrefs)
   ```
   (`Settings()` is cheap here: `Prefs.open` caches one instance per file, so it's the same one that `SharedUi` uses later.)
3. Replace
   ```kotlin
       setNativeBackground(wayfinderColorScheme(isDark(SharedUi.theme.value, prefs.dark), SharedUi.matugen.value))
       nameWindowClass()
   ```
   with (Swing's `UIManager` and the X11 window class mean nothing to a KDT window):
   ```kotlin
       if (!KdtMode.active) {
           setNativeBackground(windowBackground(wayfinderColorScheme(isDark(SharedUi.theme.value, prefs.dark), SharedUi.matugen.value)).toArgb())
           nameWindowClass()
       }
   ```
   and change `setNativeBackground` (further down the file, below `isDark`) to take the colour itself:
   ```kotlin
   private fun setNativeBackground(argb: Int) {
       UIManager.put("control", java.awt.Color(argb))
   }
   ```
   (Keep its KDoc. It used to compute `windowBackground(scheme).toArgb()` itself; the callers now pass that value, so X11 gets the same colour as before.)
4. Directly before `    application {` add:
   ```kotlin
       if (KdtMode.active) runOnKdt(startPath, prefs)
   ```
   (`runOnKdt` returns `Nothing`: the process ends inside it, so `application {}` never runs in KDT mode.)
5. Replace everything from `@Composable\nprivate fun WayfinderWindow(` up to, but not including, `private fun isDark(` with the code below. It is complete: copy it as it is. Compared with the old `Window { … }` body, `WindowContent` changes only these lines:
   - `visible = true` becomes `host.onShown()`;
   - the floating-window size check becomes `host.ensureUsableSize()`;
   - `LocalBackDispatcher provides back` becomes `LocalBackDispatcher provides host.back`;
   - `FileDragOut.start(window.rootPane, …)` becomes `host.startDragOut(paths, vm::showToast)`;
   - `SideEffect { setNativeBackground(scheme) }` becomes `SideEffect { host.setBackground(windowBackground(scheme).toArgb()) }`;
   - `window.isShowing` becomes `host.isShowing()`.
   ```kotlin
   /** What the window around [WindowContent] provides: the AWT window (X11) or a KDT window (native Wayland). */
   private class WindowHost(
       /** Takes Escape that nothing inside the window used. */
       val back: BackDispatcher,
       /** True once the window is on screen (the startup fade waits for it). */
       val isShowing: () -> Boolean,
       /** The first folder is composed: the AWT window, hidden until now, may show. */
       val onShown: () -> Unit,
       /** Gives a floating window that came up tiny its normal size. */
       val ensureUsableSize: () -> Unit,
       /** The colour shown where Compose hasn't drawn yet (ARGB). */
       val setBackground: (argb: Int) -> Unit,
       /** Hands an in-window drag that left the window to the desktop. */
       val startDragOut: (paths: List<String>, onFailure: (String) -> Unit) -> Unit,
   )

   @Composable
   private fun WayfinderWindow(options: LaunchOptions, prefs: DesktopPrefs, openWindow: (String?) -> Unit, onClose: () -> Unit) {
       val back = remember { BackDispatcher() }
       // The window stays hidden until the first folder is composed, so no empty frame is shown.
       var visible by remember { mutableStateOf(false) }
       LaunchedEffect(Unit) {
           delay(1_500)
           visible = true
       }
       LaunchedEffect(visible) { if (visible) Trace.mark("window shown") }
       // Hyprland sizes the window itself. Whatever size is asked for first shows black until Compose draws,
       // so ask for almost nothing there: the rest of the window already has the theme colour.
       val tiling = System.getenv("HYPRLAND_INSTANCE_SIGNATURE") != null
       val windowState = rememberWindowState(size = if (tiling) DpSize(1.dp, 1.dp) else WINDOW_SIZE)
       Window(
           onCloseRequest = onClose,
           visible = visible,
           state = windowState,
           title = "Wayfinder",
           icon = remember { windowIcon() },
           // onKeyEvent (not onPreviewKeyEvent): runs only when nothing inside the window used the key (D17).
           onKeyEvent = { e -> e.type == KeyEventType.KeyDown && e.key == Key.Escape && back.dispatch() },
       ) {
           val host = remember {
               WindowHost(
                   back = back,
                   isShowing = { window.isShowing },
                   onShown = { visible = true },
                   // A window rule that floats Wayfinder leaves it at the size first asked for.
                   ensureUsableSize = { if (window.width < 200 || window.height < 200) windowState.size = WINDOW_SIZE },
                   setBackground = ::setNativeBackground,
                   startDragOut = { paths, onFailure -> FileDragOut.start(window.rootPane, paths, onFailure = onFailure) },
               )
           }
           WindowContent(options, prefs, openWindow, onClose, host)
       }
   }

   /** KDT mode: every Wayfinder window is a native Wayland window. Returns only by ending the process. */
   private fun runOnKdt(startPath: String?, prefs: DesktopPrefs): Nothing {
       fun open(options: LaunchOptions) {
           KdtHost.openWindow(WINDOW_SIZE.width.value.toInt(), WINDOW_SIZE.height.value.toInt()) { window ->
               val host = remember(window) {
                   WindowHost(
                       back = window.back,
                       isShowing = { true }, // a KDT window draws only once it is on screen
                       onShown = {},
                       ensureUsableSize = {}, // opened at WINDOW_SIZE; a tiling compositor resizes it
                       setBackground = { argb -> window.background = argb },
                       startDragOut = window::startDragOut,
                   )
               }
               val openWindow: (String?) -> Unit = { path ->
                   // After the current event: this is called from inside this window's own input handling.
                   KdtHost.post { open(LaunchOptions(startPath = path, secondaryWindow = true, deferBackgroundWork = true)) }
               }
               CompositionLocalProvider(LocalDragBinder provides { drag -> window.drag = drag }) {
                   WindowContent(options, prefs, openWindow, window::close, host)
               }
           }
       }
       KdtHost.run { open(LaunchOptions(startPath = startPath, deferBackgroundWork = true)) }
       exitProcess(0) // runs the shutdown hook (Prefs.flush); every scene is already closed
   }

   /** One Wayfinder window's UI, whichever window hosts it. */
   @Composable
   private fun WindowContent(options: LaunchOptions, prefs: DesktopPrefs, openWindow: (String?) -> Unit, onClose: () -> Unit, host: WindowHost) {
       Trace.mark("window created")
       val vm = rememberWindowViewModel { BrowserViewModel(options) }
       Trace.mark("view model ready")
       LaunchedEffect(vm) {
           vm.state.first { it.tabs.isNotEmpty() && !it.active.loading }
           host.onShown()
       }
       LaunchedEffect(vm) {
           withTimeoutOrNull(3_000) { vm.state.first { it.tabs.isNotEmpty() && it.active.entries.isNotEmpty() } }
           withFrameNanos {}
           Trace.mark("first listing shown")
           withFrameNanos {}
           Trace.mark("first frame after listing")
           delay(1_000)
           vm.startBackgroundWork()
           host.ensureUsableSize()
           delay(2_000)
           Trace.thumbnailsSettled()
       }
       if (java.lang.Boolean.getBoolean("wayfinder.training")) LaunchedEffect(vm) {
           runAotTraining(vm, java.lang.Long.getLong("wayfinder.trainingStepMs", TRAINING_STEP_MS))
           onClose()
       }
       val mode by SharedUi.theme.collectAsState()
       val uiPrefs by SharedUi.uiPrefs.collectAsState()
       val matugen by SharedUi.matugen.collectAsState()
       val dark = isDark(mode, prefs.dark)
       val scheme = remember(dark, matugen) { wayfinderColorScheme(dark, matugen) }
       CompositionLocalProvider(
           LocalBackDispatcher provides host.back,
           LocalWindowOpener provides openWindow,
           LocalWindowCloser provides onClose,
           LocalFileDragOut provides { paths -> host.startDragOut(paths, vm::showToast) },
           LocalUiPrefs provides uiPrefs,
       ) {
           WayfinderTheme(dark, scheme, wayfinderMotionScheme(uiPrefs.motionStyle, uiPrefs.animations)) {
               SideEffect { host.setBackground(windowBackground(scheme).toArgb()) }
               // The UI fades in from the window colour, starting with the first frame that is on screen:
               // the window appears well before that, so a fade started with the window would be over.
               val reveal = remember { Animatable(if (prefs.animations && uiPrefs.animates(AnimationKind.StartupFade)) 1f else 0f) }
               val firstDraw = remember { CompletableDeferred<Unit>() }
               val spec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
               LaunchedEffect(Unit) {
                   firstDraw.await()
                   Trace.mark("first content frame")
                   reveal.animateTo(0f, spec)
               }
               val overlay = windowBackground(scheme)
               Box(
                   Modifier.fillMaxSize().drawWithContent {
                       drawContent()
                       if (!firstDraw.isCompleted && host.isShowing()) firstDraw.complete(Unit)
                       // Read in the draw phase only: animating redraws and never recomposes.
                       val alpha = reveal.value
                       if (alpha > 0f) drawRect(overlay, alpha = alpha)
                   },
               ) {
                   // "Click ripples" (or Animations) off: no M3 button draws a ripple either. Inside the theme, so
                   // MaterialTheme can't override it.
                   CompositionLocalProvider(
                       LocalRippleConfiguration provides if (uiPrefs.animates(AnimationKind.Ripple)) RippleConfiguration() else NoRipple,
                   ) { AppRoot(vm) }
               }
           }
           SideEffect { Trace.mark("first composition") }
       }
   }
   ```
6. Imports: add `com.droid.wayfinder.platform.kdt.KdtHost`, `com.droid.wayfinder.platform.kdt.KdtMode`, `com.droid.wayfinder.ui.list.DragController` and `kotlin.system.exitProcess`. Remove `androidx.compose.material3.ColorScheme`, which is no longer used. `BackDispatcher`, `toArgb`, `windowBackground`, `CompositionLocalProvider` and `remember` are already imported.

### 3.2 `ui/browser/AppRoot.kt`

1. Below `    val dragOut = LocalFileDragOut.current` add `    val bindDrag = LocalDragBinder.current`, and import `com.droid.wayfinder.LocalDragBinder` next to the existing `LocalFileDragOut` import.
2. In the `SideEffect` that sets `drag.onDrop = …`, add as its first line: `        bindDrag(drag)`.
3. Replace
   ```kotlin
                   is UiEvent.CopyText -> {
                       java.awt.Toolkit.getDefaultToolkit().systemClipboard
                           .setContents(java.awt.datatransfer.StringSelection(e.text), null)
                       toasts.show("${e.what} copied")
                   }
   ```
   with
   ```kotlin
                   is UiEvent.CopyText -> {
                       FileClipboard.writeText(e.text)
                       toasts.show("${e.what} copied")
                   }
   ```
   and import `com.droid.wayfinder.platform.FileClipboard` if it isn't imported yet.

### 3.3 `ui/benchmark/BenchmarkUi.kt`

In `copyReport()` replace `Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(report.toJson()), null)` with `FileClipboard.writeText(report.toJson())`. Remove the imports `java.awt.datatransfer.StringSelection` and `java.awt.Toolkit` if nothing else in the file uses them; import `com.droid.wayfinder.platform.FileClipboard`.

**Verify**
1. `./gradlew :app:build` passes.
2. X11 unchanged: the Phase 2 X11 check again, plus "Copy path" from a file's context menu, pasted into a terminal.
Before steps 3–5: the native library must exist (`ls app/build/kdt-native/kdt/libdesktop_linux_x64.so`). `./gradlew clean` deletes it, so run `packaging/kdt-native.sh` again after a clean. Without it, the app prints `no native Wayland window (this build has no KDT library …)` and opens the X11 window. A window will appear on screen, so ask the user which workspace to use first.

3. KDT starts: run with `-Dwayfinder.backend=wayland` (section 0). The trace shows `kdt host ready`, `window created`, `window shown` and `first frame after listing`. `hyprctl clients -j` lists a `wayfinder` window with `"xwayland": false`. Two `trace: slow ui event` lines of about 1 s each, right at startup, are normal: the first composition and the first draw. The X11 window has the same cost, but its trace times it differently.
4. Automatic check, no hands needed. Training mode tours the UI (views, scrolling, Quick Look, palette, Settings, search, dual pane, dialogs), then closes the window itself:
   ```bash
   W=$(mktemp -d)
   JAVA_TOOL_OPTIONS="-Dwayfinder.trace=true -Dwayfinder.configDir=$W/config -Dwayfinder.cacheDir=$W/cache -Dwayfinder.dataDir=$W/data -Dwayfinder.backend=wayland -Dwayfinder.training=true" \
     timeout 300 ./gradlew -q --console=plain :app:run > $W/log 2>&1; echo "rc=$?"
   grep -v "^WARNING\|^Picked up" $W/log | tail -5; grep -ci "exception\|panic" $W/log; ls $W/config
   ```
   Expected: `rc=0`; the last trace steps are `step open with` / `step open with close`; `0` exceptions; `$W/config/settings.json` exists, which proves the shutdown hook ran. One last KDT line, `WARN … Draw surface wl_surface@… is neither a window nor a drag icon`, is harmless: a frame callback that arrived after the window closed. If it hangs until `timeout` (rc=124), the window never closed: see "If startup hangs" below.
5. Ask the user to look and to close the window by hand: the window shows the real UI, the startup fade runs, the window follows the tiling layout, and closing it (the compositor's close key) ends the process. Then start again with the **same** `$W`: the tabs from the last run come back.

**If startup hangs** before `window created` (no window, no error): something waited on `Dispatchers.Main` before the event loop started. In KDT mode, Main is the loop thread, which is `main()` itself, and it isn't looping yet. Run `jstack <pid>` and look at the `main` thread. The cause is a `runBlocking(Dispatchers.Main)` call, or a `.get()`/`.join()` on Main work, somewhere in `main()` or in `SharedUi.init()`. Move that work into the window's composition, or off Main.

| Step | Status | Notes |
|---|---|---|
| 3.1 Main.kt | Done | Code copied from this plan unchanged |
| 3.2 AppRoot | Done | |
| 3.3 BenchmarkUi | Done | |
| Build | Done | |
| X11 check | Done (automatic) | Training run on X11 ends with code 0. "Copy path" into a terminal is a hand check |
| KDT starts / closes | Done (automatic) | Training run (Verify 4): rc=0, 0 exceptions, `settings.json` written, trace shows `kdt host ready`, `window created`, `window shown`, `first frame after listing`. The user still has to look at the window and close it by hand (Verify 5) |

---

## Phase 4: feature checks with the user (KDT mode)

Start a KDT instance with throwaway folders (section 0) in a folder that has a few files and a subfolder. Give the user this table, one block at a time, and fill in the results. Use a second, X11, instance side by side when a row says "as X11".

| # | Area | What the user does | Expected |
|---|---|---|---|
| 1 | Keys | Arrows, Enter into a folder, Backspace back, type "s" to jump, Ctrl+A, Ctrl+Shift+N, F2, Delete (cancel the dialog), Escape | as X11 |
| 2 | Keys | Ctrl+= / Ctrl+- / Ctrl+0 (zoom), Ctrl+K (palette), F1 | as X11 |
| 3 | Text | Type in the search box and the address bar; rename a file (F2), using Shift, Backspace, Home/End, Ctrl+A | as X11 |
| 4 | Mouse | Click, double-click, right-click menu, middle-click a folder (new tab), back/forward mouse buttons, marquee selection | as X11 |
| 5 | Scroll | Mouse wheel and touchpad in a long folder | same speed as X11 (else tune `PIXELS_PER_WHEEL_STEP`, see below) |
| 6 | Cursor | Hover a text field (I-beam), the sidebar edge and a Details column divider (↔), a button | correct shape each time |
| 7 | Drag out | Drag a file onto kitty | kitty gets the path |
| 8 | Drag out | Drag a file onto Dolphin, choose Copy Here | copied; Move isn't offered; the original stays |
| 9 | Drag inside | Drag a file onto another folder row without leaving the window; then drag one out of the window and back in onto a folder | first: moved; second: copied (as on X11: once a drag has left the window it is a desktop drag, and desktop drops copy) |
| 10 | Drop in | Drag a file from Dolphin onto a Wayfinder folder row, then onto empty space in the list | copied into that folder, then into the folder shown |
| 11 | Drop in | Drag from Dolphin onto a sidebar place and onto a tab | copied there |
| 12 | Clipboard | Copy a file in Dolphin (Ctrl+C), paste in Wayfinder (Ctrl+V) | pasted |
| 13 | Clipboard | Copy a file in Wayfinder, paste in Dolphin and in kitty | pasted / path appears |
| 14 | Clipboard | Cut a file in Dolphin, paste in Wayfinder | as X11: moved if Dolphin marks it as cut (GNOME format), else copied |
| 15 | Clipboard | Copy text in the search box, paste in kitty; copy text in kitty, paste in the address bar | works both ways |
| 16 | Clipboard | Copy one .png in Wayfinder, paste into an image-accepting app (e.g. a chat app) | the picture arrives |
| 17 | Windows | Ctrl+N; use both windows; close one, then the other | second window works; app exits after the last |
| 18 | Windows | Close the last tab with Ctrl+W | window closes, app exits |
| 19 | Focus | Switch to another app for 10 s, come back | nothing odd; with trace on, no error |
| 20 | Scale | If a monitor uses scaling ≠ 1, move the window there | sharp, right size, clicks hit the right spot |
| 21 | Overlays | Open a context menu, the palette (Ctrl+K), Settings, a rename dialog, Properties; click outside each and press Escape in each | drawn inside the window as on X11; Escape and an outside click close them |
| 22 | Paste in Wayfinder | Copy a file in Wayfinder (Ctrl+C), paste it into another Wayfinder folder (Ctrl+V); copy text in the search box and paste it into the address bar | works (Wayfinder reads its own clipboard) |

**Allowed fixes in this phase** (anything else: stop and ask):
- Row 5: change `PIXELS_PER_WHEEL_STEP` (KdtWindow) until touchpad speed matches X11; record the value.
- Row 1–3: a missing key in `KdtKeys.PHYSICAL` (add it, add a test line).
- Row 6: a missing cursor in `pointerShape` (add it, add a test line).
- A crash with a stack trace pointing into `platform/kdt`: fix it there, add a test if the fix is pure logic.

**Known limits (don't fix here, list them in the status table if seen):**
- No drag image follows the pointer outside the window (the X11 window has none either).
- Input methods (fcitx, IBus) for composing text aren't connected; keyboard layouts (xkb) work.
- On GNOME the window has no title bar (GNOME draws none for Wayland apps, and Wayfinder has no window buttons). KDE and Hyprland are fine.
- Files another app copied are fetched when Wayfinder gets the keyboard (a few milliseconds). A Ctrl+V pressed within that moment, right after switching to Wayfinder, may find nothing; pressing it again works.

| Row | Result | Fix / notes |
|---|---|---|
| 1–22 | Waiting for the user | Nothing here can be scripted: it needs real drags, clicks and a second app. Start an instance as in section 0 (the backend is KDT by default now), then go through the table |

---

## Phase 5: the setting

`ui/dialogs/SettingsDialog.kt`: directly after the `// MEMORY` `SettingsCard(title = "Memory") { … }` block, add (inline, per clean_monolith.md):
```kotlin
    // WINDOW
    if (!System.getenv("WAYLAND_DISPLAY").isNullOrEmpty()) {
        // What the next start will use, to say when a restart is needed.
        val nextStartUsesKdt = KdtMode.decide(
            System.getProperty("wayfinder.backend"), uiPrefs.nativeWayland, uiPrefs.lowMemory,
            System.getenv("WAYLAND_DISPLAY"), System.getProperty("os.arch"),
        )
        SettingsCard(title = "Window") {
            SettingsToggleRow(
                title = "Native Wayland window (experimental)",
                subtitle = "Lets you drag files between Wayfinder and other apps on Hyprland and other Wayland desktops. " +
                    "Not used in Lower memory mode." +
                    if (nextStartUsesKdt != KdtMode.active) " Restart Wayfinder to apply." else "",
                checked = uiPrefs.nativeWayland,
                onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(nativeWayland = on) } },
            )
        }
    }
```
Import `com.droid.wayfinder.platform.kdt.KdtMode`.

**Verify**
1. `./gradlew :app:build` passes.
2. Start an X11 instance with throwaway folders and **no** `wayfinder.backend` (section 0's command without that property), and keep the same `$W` for every restart in this check. Open Settings: it shows the "Window" card. Turn the setting on: the subtitle says "Restart Wayfinder to apply." Close the window, then start again with the same `$W`: the window is native (`"xwayland": false`), and the card no longer asks for a restart.
3. Turn the setting off and restart (same `$W`): X11 again. Turn the setting on and Lower memory mode on, then restart: X11 (Lower memory mode wins).

| Step | Status | Notes |
|---|---|---|
| Toggle | Done | "Window" card in Settings → Performance, after "Memory"; shown only when `WAYLAND_DISPLAY` is set |
| Build | Done | |
| On / off / low memory | Done (automatic) | Fresh config: native window. `{"nativeWayland":false}`: X11. `{"lowMemory":true}`: X11. Each run ended with code 0. Clicking the switch and the "Restart Wayfinder to apply." text is a hand check |

---

## Phase 6: release build

**6.1 `.github/workflows/release.yml`**: before the `- name: Test and build` step add:
```yaml
      # The native Wayland window's library (docs/kdt-wayland-plan.md). KDT pins Rust 1.97.1.
      - name: Build KDT native library
        run: |
          sudo apt-get update
          sudo apt-get install -y libwayland-dev libxkbcommon-dev pkg-config
          rustup toolchain install 1.97.1 --profile minimal
          RUSTUP_TOOLCHAIN=1.97.1 packaging/kdt-native.sh
```
If this step fails with a pkg-config error, add that library's `-dev` package to the `apt-get install` line. The previous step has already run `apt-get update`, so the extra update here is only for safety.
(`ci.yml` stays as it is: without the library, KDT mode just isn't available there; the unit tests don't need it.)

**6.2 Local release build:**
```bash
packaging/kdt-native.sh   # if app/build/kdt-native is gone
./gradlew :app:createReleaseDistributable
```
It takes about 8 minutes. What the checked run showed (so you know what's normal):
- ProGuard prints hundreds of `Note:` lines (duplicate `META-INF/MANIFEST.MF`, kept entry points). They were there before this plan.
- A `Warning: … can't find referenced method … in library class java.lang.invoke.MethodHandle` that names `org.jetbrains.desktop.…` is silenced by step 1.4's `-dontwarn`. If one names `com.droid.wayfinder.platform.kdt…`, some code calls `MethodHandle.invoke` or `invokeExact`: use `invokeWithArguments` there, as `KdtWindow.toCompose` does.
- Both `app.jar` and `ui-desktop-1.13.0-….jar` in `app/build/compose/binaries/main-release/app/wayfinder/lib/app/` contain an `androidx/compose/ui/Actuals_desktopKt.class` of the same size: Wayfinder's copy (Compose's own is 804 bytes). `app.jar` is also first in `wayfinder.cfg`'s `app.classpath` lines, so Wayfinder's copy loads either way. Step 6.3 proves it at run time.

**6.3 Run the release build in KDT mode:**
```bash
W=$(mktemp -d)
JAVA_TOOL_OPTIONS="-Dwayfinder.trace=true -Dwayfinder.configDir=$W/config -Dwayfinder.cacheDir=$W/cache -Dwayfinder.dataDir=$W/data -Dwayfinder.backend=wayland" \
  app/build/compose/binaries/main-release/app/wayfinder/bin/wayfinder
```
Expected: `kdt host ready`, a native window, and no `no native Wayland window` line. For an automatic first check, add `-Dwayfinder.training=true` to `JAVA_TOOL_OPTIONS`, prefix the command with `timeout 300`, and expect the same result as Phase 3, Verify 4: exit code 0, no exceptions, `settings.json` written. The checked run passed this. If the line says `Compose's Actuals_desktopKt was loaded instead of Wayfinder's`, **stop and ask**: ProGuard kept Compose's copy.
Then repeat Phase 4 rows 1, 7, 10, 12 and 17 with the release build (user's hands).

**6.4 The release build without the setting** starts the X11 window exactly as before (no `kdt` trace line).

| Step | Status | Notes |
|---|---|---|
| 6.1 workflow | Done | `.github/workflows/release.yml` builds the library before Gradle |
| 6.2 release build | Done | `createReleaseDistributable` passed in 6m 17s |
| 6.3 KDT release run | Done (automatic) | Training run: rc=0, `kdt host ready`, no fallback line, no shadow-class warning, 0 exceptions, `settings.json` written. Phase 4 rows 1, 7, 10, 12, 17 on the release build are the user's hands |
| 6.4 X11 release run | Done (automatic) | `nativeWayland=false`: no `kdt` line, rc=0 |

---

## Phase 7: acceptance and documentation

**7.1 Smoothness.** On **AC power**, nothing heavy running (check `top`), the same workspace and window size for both. Run the in-app benchmark (⋮ menu → Benchmark) in the X11 release build and the KDT release build, alternating, twice each. Record score and the per-scenario missed frames.
Target: the KDT average score is at least the X11 average minus 5. Otherwise **stop and ask**.

**7.2 Idle CPU.** KDT asks for a frame after every frame, so a visible idle window wakes up at the display rate. With each build idle and visible for 30 s:
```bash
top -b -d 10 -n 4 -p <pid> | grep -E "^ *<pid>"
```
Record both. Target: KDT idle CPU at most 2 % of one core above X11. Otherwise stop and ask (a hidden window, on another workspace, should be at 0).

**7.3 Memory.** Record RSS (`ps -o rss= -p <pid>`) of both after browsing the same folder. Report only; no target (performance comes first).

**7.4 Docs.**
- `docs/drag-out-plan.md`: under the Status line add `For Wayland, see [kdt-wayland-plan.md](kdt-wayland-plan.md): an optional native Wayland window that drags both ways.`
- This file: set the Status line to "done" with the date, and fill in every status table.

| Step | Result | Notes |
|---|---|---|
| 7.1 benchmark X11 / KDT | | |
| 7.2 idle CPU X11 / KDT | | |
| 7.3 RSS X11 / KDT | | |
| 7.4 docs | | |

---

## Compose upgrades (read before bumping Compose)

KDT mode uses Compose internals. After any Compose version change, check each with `javap` on the new `ui-desktop-<version>.jar` (from `~/.gradle/caches`) before building:

| Internal | Check |
|---|---|
| `androidx.compose.ui.Actuals_desktopKt` | `javap -c -p` it: still one method `getPostDelayedDispatcher()` returning Skiko's `MainUIDispatcher`? If it gained members, copy them into `Actuals.desktop.kt`. |
| `KeyEvent_desktopKt.toComposeEvent(java.awt.event.KeyEvent)` | still exists with that signature (KdtWindow's method handle) |
| `AwtCursor.getCursor()` | still exists (`pointerShape`) |
| `CanvasLayersComposeScene(...)`, `FrameRecomposer(...)`, `PlatformContext.Empty`, `registerSkikoComposeImplementation()` | still compile in `KdtWindow`/`KdtHost` |

Then run Phase 4 rows 1, 3, 6, 7, 10 and 12 again.

## KDT upgrades

When a KDT release newer than 0.0.90 exists: check that it contains commit `05dbfbdb01252cd39b227343635baa419165fa7d`. If it does, `packaging/kdt-native.sh` can drop the patch (keep building from source, or use KDT's own `kotlin-desktop-toolkit-linux-x64` jar and remove the `exclude`). Bump `KDT_VERSION` in `KdtMode`, the commit in the script, and the dependency, then rerun Phase 4.

---

## Pending phases from earlier plans (added 2026-12-21, not part of the KDT work)

**Moved on 2026-12-22:** what is still open here is now in [handoff-plan.md](handoff-plan.md) (Parts C to F and H). P2 is done (BT-033).

These are the steps still open in [smooth-motion-plan-2.md](smooth-motion-plan-2.md). [drag-out-plan.md](drag-out-plan.md) is closed: it has nothing left, and its remaining problem is what this plan fixes. Each item points to the section with the details: follow that plan's own instructions, not this summary. Bugs they relate to are in [BUG TRACKER.md](../BUG%20TRACKER.md). These phases are independent of Phases 0–7 above and can be done before, after or between them.

### P1: measurements and hand checks (the user's hands)

| # | What | Plan 2 section | Status |
|---|---|---|---|
| P1.1 | In-app benchmark 3 times, plus the refocus run; N2 (RSS after use) by hand | Phase 7, step 7.1 | |
| P1.2 | N6 sidebar tree: the baseline run, then measure after 3.2 and 11.1c | Phase 3 (3.1, 3.2), §11.1 | |
| P1.3 | N5 and N8 after `install.sh --release` | Phase 4, step 4.2 | |
| P1.4 | Lower memory mode: in-app benchmark, and look for tearing | Phase 5, step 5.4 | |
| P1.5 | Look: benchmark result dialog and saved PNG (2.2), copy icon (11.4), Settings → Performance (5.3), Details pane (Phase 9) | 2.2, 5.3, 9, 11.4 | |
| P1.6 | The clipboard manager shows a copied picture | §11.3 (BT-037) | |

### P2: sidebar stutter, only if N6 still fails after P1.2 (BT-033)

| # | What | Plan 2 section | Status |
|---|---|---|---|
| P2.1 | JFR profile of the tree reveal | §11.1b | |
| P2.2 | Fix what the profile shows; if it's the index update, move it off the UI thread | §11.1c, step 3.3 | |

### P3: New folder dialog with colour and icon (BT-039)

| # | What | Plan 2 section | Status |
|---|---|---|---|
| P3.1 | Measure dialog open and close against Polkit; **ask the user** whether to add M3 enter and exit motion | 8.1 | |
| P3.2 | **Ask the user** where a folder's colour and icon are stored | 8.2 | |
| P3.3 | Dialog: preview, "Customise" expander, the 8 tag colours plus "none", icon row | 8.3 | |
| P3.4 | Tests and hand check | 8.5 | |
| – | Custom colour picker and custom folder icon | 8.4 | Deferred by the user (2026-12-21) |

### P4: finish plan 2

| # | What | Plan 2 section | Status |
|---|---|---|---|
| P4.1 | Fill §7's "Final" row and report N1–N10 to the user, target by target | 7.1, 7.2 | |
| P4.2 | One-line pointer in `docs/smooth-motion-plan.md` | 7.3 | |
| P4.3 | Update plan 2's Status line (line 3 still says "Nothing is implemented yet") | – | |
| P4.4 | `./gradlew :app:build` | 7.4 | |
