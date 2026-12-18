# Plan 2: own save dialog, result modal, sidebar stutter, first use and memory

Status: written and reviewed in three rounds on 2026-12-18 (log in §9). Nothing is implemented yet.

This plan follows [smooth-motion-plan.md](smooth-motion-plan.md) ("plan 1"). It covers items 1–4 of plan 1's "What is still open" list (F1 crash, F2 save dialog, F3 result modal, F4 sidebar stutter), and adds two goals the user set on 2026-12-18:
- **First use:** reduce the cost of doing something for the first time after start (first menu, first tree expand, first folder change) as far as possible.
- **Memory:** find out whether Dolphin's memory floor can be matched, and cut what can be cut.

Plan 1's items 5–13 (S6 prefetch, S7 tests, rest of S8, S10, S11, S13, S15, S16, S0, research) stay in plan 1 and are out of scope here.

Line numbers refer to the working tree of 2026-12-18 (commit `7a9896d` plus uncommitted changes). If a line has moved, search for the function named next to it.

---

## 0. For the implementer

**Read first:** `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/claude.md`, `docs/workflows/clean_monolith.md` (for every composable you touch), `docs/workflows/class_refactor.md` (for every class or object you touch) and `docs/workflows/hardcut.md` (no fallback or compatibility code; the measurement ladders in "If it fails" are choices between settings, not fallbacks kept in the code).

**Rules**
- **Order:** do the phases in order (1 → 6) and the steps inside a phase in order. A step marked **Gate** runs only when its condition holds.
- **Each step:** make the change; run `./gradlew :app:build` (it runs all tests and must pass); do the step's **Verify**; tick the step in §7. Each phase ends with a status table: fill it in.
- **Git:** never run git commands that write. The user commits; messages are in §8.
- **Code:** no new dependencies. New Kotlin files start with the Apache header from `CONTRIBUTING.md`. Pure logic goes in `data/`, with unit tests.
- **Widgets** follow `clean_monolith.md`: one uninterrupted tree per composable, ALL-CAPS section comments, multi-statement handlers as named local functions, single-statement handlers inline, repeated literals as `private val`/`const` at the top of the file. No `_buildX()`-style helpers.
- **Classes and objects** follow `class_refactor.md`: a Control Panel for tuneable values, section banners, full-word names.
- **Hard cut:** when something is replaced (the AWT `FileDialog`, the old result layout), delete the old code in the same step.
- **Look and behaviour** change only where a step says so.
- **Safety:** nothing may touch `~/.config/wayfinder`, Dolphin's settings or MIME defaults. Measurement scripts use throwaway folders. Training and benchmark code never confirms a dialog that deletes, moves or writes outside its own folders.

**Stop and ask the user, instead of improvising, when:**
- a Pass check fails twice, after one fix attempt;
- an API named here doesn't exist with the stated signature (the plan gives a fallback only where it says so);
- a change would alter look or behaviour and no step or question covers it;
- a measurement contradicts this plan's numbers by more than 25 % (for example a fresh RSS above 450 MB with the Phase 4 flags);
- a test that is not part of the step starts failing.

**Each step lists:** Goal, Files, Do (with code), Don't, Verify, Pass, If it fails.

---

## 1. What was measured on 2026-12-18 (memory)

Machine: i5-8265U (8 threads), 15.8 GB RAM, Intel UHD 620 (Mesa 26.3.1, iris), Hyprland through XWayland. Runtime: the bundled JetBrains Runtime 25.0.5.1. Build: `app/build/compose/binaries/main-release` (ProGuard release, **no AOT cache**, because that is added only by `packaging/install.sh`).

### 1.1 The instance that was already running

The user's release build (pid 52976), 18 minutes old, after a benchmark run:

| What | Value |
|---|---|
| RSS | 709 MB (anonymous 538 MB, file-backed 172 MB) |
| Java heap | 110 MB committed, 58 MB used (G1, `MaxHeapSize` 4 GB = ¼ of RAM, `InitialHeapSize` 248 MB) |
| Metaspace / code cache | 64 MB / 31 MB (10,977 classes, 699 class loaders) |
| glibc malloc arenas | ≈ 250 MB (eight 64 MB-aligned arenas plus `[heap]`) |
| Mesa: `libLLVM` + `libgallium` | ≈ 110 MB of file-backed RSS |
| Dolphin daemon (no window), for scale | RSS 77 MB, PSS 26 MB |

Two live experiments on that process (`jcmd`):
- `System.trim_native_heap`: **709 → 627 MB** (82 MB of freed-but-kept malloc memory returned).
- `GC.run` after `VM.set_flag MinHeapFreeRatio 10` and `MaxHeapFreeRatio 30`: the heap shrank from 102 MB to **39 MB committed** (26 MB used). Total **549 MB**.

### 1.2 Fresh launches, one flag set at a time

Each row is a fresh launch of the release build, with throwaway settings, opening the project folder (no thumbnails), read 22 s after launch unless noted, NMT on (adds a few MB). One run per row, so expect ±10–40 MB of noise: G1's heap size at the moment of reading varies a lot.

| Run | Flags (in addition to the shipped ones) | RSS | Anon | Heap committed |
|---|---|---|---|---|
| V0 | none | 456 MB | 295 MB | 142 MB |
| D0 | none, `~/Downloads` | 376 MB | 215 MB | 44 MB |
| V7 | `-Xms16m -Xmx512m -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=30 -XX:G1PeriodicGCInterval=10000 -XX:+UseCompactObjectHeaders` | 358 MB | 197 MB | 29 MB |
| V6 | V7 + `-XX:TrimNativeHeapInterval=5000` | 311 MB | 150 MB | 29 MB |
| V8 | V6 without `-Xmx512m` | 311 MB | 150 MB | 28 MB |
| V2 | V6 + `MALLOC_ARENA_MAX=2` (environment) | 304 MB | 143 MB | 28 MB |
| V3 | V2 with `-XX:+UseSerialGC` instead of G1 | 299 MB | 139 MB | 22 MB |
| V5 | V2 + `-XX:TieredStopAtLevel=1` (C1 only) | 293 MB | 134 MB | 29 MB |
| V4 | V2 + `-Dskiko.renderApi=SOFTWARE_FAST` (CPU rendering) | **185 MB** | 133 MB | 27 MB |
| F1 | `-XX:TrimNativeHeapInterval=30000 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=30 -XX:G1PeriodicGCInterval=60000 -XX:+UseCompactObjectHeaders`, read at 75 s | 376 MB | 214 MB | 138 MB |
| F2 | F1 + `-Xms16m`, read at 75 s | 331 MB | 170 MB | 60 MB |

What the table says:
- **Heap sizing and native trimming are the big wins** (V0 → V6: about −100 to −145 MB). Without `-Xms16m` the heap starts at 248 MB and stays large (F1), so `-Xms16m` matters. Longer trim/GC intervals (F2) keep more memory at the moment of reading than short ones (V6), so the interval is a trade-off with idle CPU (Q6).
- **Not worth it:** `MALLOC_ARENA_MAX=2` (−7 MB, and it needs an environment variable in every launcher), SerialGC (−5 MB, and long full-collection pauses would hurt smoothness), C1-only (−18 MB, slower code everywhere). `-Xmx` changes nothing measurable.
- **CPU rendering removes Mesa entirely** (no `libLLVM`/`libgallium` mapped): −120 MB RSS. Whether it can keep 60 fps is unknown (Q5, step 4.5).

### 1.3 The floor, and whether Dolphin's can be matched

Where the ≈ 300 MB of the best GPU run (V2/V8) goes:

| Part | ≈ RSS | Can it go? |
|---|---|---|
| Mesa + LLVM, mapped by the OpenGL driver | 110–120 MB (file-backed, shared with other GL apps) | Only with CPU rendering |
| `libjvm`, Skiko, fonts, other libraries | 40–50 MB (file-backed) | No |
| Class metadata: metaspace, class space, symbols | ≈ 60 MB | No (the AOT cache maps part of it from a file instead) |
| JIT code cache | ≈ 15 MB | No (C1-only saves a few MB at a large speed cost) |
| Java heap (live data ≈ 18–30 MB) | 20–60 MB | Already near the floor with the Phase 4 flags |
| G1 structures, thread stacks, Skia and AWT native memory | ≈ 30–60 MB | Partly (trimming) |

**Answer:** Dolphin's ≈ 130 MB is **not reachable** with a JVM and Skia. The JVM's class metadata, code and minimum heap alone are ≈ 100–130 MB before anything is drawn. Realistic floors:
- **GPU rendering (today's path): ≈ 300–330 MB RSS fresh**, down from 376–456 MB, and ≤ 420 MB after heavy use instead of 709 MB (targets N1, N2).
- **CPU rendering: ≈ 185 MB RSS**, if it stays smooth (Q5).
- **RSS overstates both apps.** RSS counts shared libraries in full. A fair comparison uses PSS (each shared page divided among the processes using it). Phase 4 adds PSS to `bench.sh` so both apps are compared the same way.

GraalVM native image would remove most class metadata and JIT memory, but `performance-plan.md` rejected it as high risk (reflection in Compose, AWT, smbj, BouncyCastle and PDFBox). It stays out of scope.

---

## 2. Causes found by reading the code

### 2.1 F1 coroutine crash
`BenchmarkResultDialog` ([BenchmarkUi.kt:126-137](../app/src/main/kotlin/com/droid/wayfinder/ui/BenchmarkUi.kt#L126-L137)) launches on `rememberCoroutineScope()`, whose dispatcher is Compose's `FlushCoroutineDispatcher`. `saveBytes` ([BenchmarkUi.kt:212](../app/src/main/kotlin/com/droid/wayfinder/ui/BenchmarkUi.kt#L212)) then shows a **modal** `java.awt.FileDialog` (`isVisible = true`). A modal dialog runs a nested AWT event loop inside Compose's flush, so Compose is re-entered while it is in the middle of dispatching the click. This matches the reported stack (`handlePressInteractionRelease`, `FlushCoroutineDispatcher`). A second fault: `layer.toImageBitmap()` runs on `Dispatchers.Default`, while the layer is recorded on the UI thread.

Phase 1 removes both: no modal AWT dialog (Wayfinder's own dialog instead), and the layer is read on the UI thread. No stack trace was captured, so the user confirms the fix by hand (step 1.4).

### 2.2 F4 sidebar Home stutter
- The listing for a tree expansion already runs on `Dispatchers.IO` ([BrowserViewModel.kt:2309-2346](../app/src/main/kotlin/com/droid/wayfinder/ui/BrowserViewModel.kt#L2309-L2346)), so that suspect from plan 1 is cleared.
- `TreeItem` takes the whole `AppState` ([Sidebar.kt:588](../app/src/main/kotlin/com/droid/wayfinder/ui/Sidebar.kt#L588)). Every state change (loading flag on, listing in, index updated) recomposes every visible tree row, not just the new ones.
- On the UI thread, the `_state.update` that stores the children also runs `directoryIndex.withChildDirectories`, which copies a `LinkedHashMap` of up to 8,000 entries ([DirectoryIndex.kt:140-196](../app/src/main/kotlin/com/droid/wayfinder/data/DirectoryIndex.kt#L140-L196)).
- First attempts are worst: the rows' code runs for the first time (interpreted, classes loading), and the training run never expands a tree row that is visible. It toggles a folder from the file list, which is not shown in the tree ([Training.kt:307-310](../app/src/main/kotlin/com/droid/wayfinder/ui/Training.kt#L307-L310)).
- The in-app benchmark has no tree scenario, so none of this is measured.
- At start, `revealInTree` ([BrowserViewModel.kt:284](../app/src/main/kotlin/com/droid/wayfinder/ui/BrowserViewModel.kt#L284)) expands the tree down to the start folder. When that folder is under Home, Home is already expanded and its children are listed. So a benchmark run (always after start) can't see the cold first expansion; the first-use bench (5.1), which starts in `/tmp`, does.

### 2.3 First-use costs
- **The user's runs had no AOT cache.** `:app:run` and the `build/compose/binaries` launchers never get one; only `packaging/install.sh` makes `wayfinder.aot`. Every first-use number must come from an installed build.
- The AOT cache (JDK 25: class loading and linking, JEP 483; method profiles, JEP 515) only helps code that the training run executed. Training today opens no context menu, scrolls nothing (its folder has 10 files), expands no visible tree row, and opens few dialogs.
- **There is no first-use measurement.** `Trace.timeUiThread` already logs every UI event over 16 ms when `-Dwayfinder.trace=true`, but nothing ties those events to actions.
- Menu icons (`ImageVector`s) are built the first time a menu lists them: 45 distinct icons across the file, background and sidebar menus.

---

## 3. Questions for the user

Each has a default the implementer uses unless the user answers otherwise.

| # | Question | Default |
|---|---|---|
| Q1 | Which places should the save dialog offer as chips? | Home, then the sidebar's pinned folders (`AppState.pins`) that are local folders |
| Q2 | Should the save dialog have a "New folder" button? | No (keeps it small) |
| Q3 | The benchmark UI's text is hard-coded English, not in `strings.xml`. Should the save dialog follow it, or go into `strings.xml` for translation? | Hard-coded English, like `BenchmarkUi.kt` |
| Q4 | Lower the thumbnail memory cache from 160 MB to 64 MB? Revisited folders may re-read thumbnails from the disk cache (a few ms each, off the UI thread). | Yes, 64 MB |
| Q5 | If CPU rendering (`SOFTWARE_FAST`) scores ≥ 90 in the benchmark, offer a "Lower memory (CPU drawing)" setting? It saves ≈ 120 MB and costs CPU while anything moves. | No setting; measure and report only (step 4.5) |
| Q6 | Accept two JVM housekeeping timers (a G1 collection when idle for 30 s, a native-memory trim every 15 s)? They cost a few ms of CPU per minute while idle. | Yes, if idle CPU (M6) rises by at most 5 ms per 10 s (step 4.2) |
| Q7 | No stack trace was captured for F1. Proceed on the diagnosis in §2.1? | Yes. If the crash happens again after Phase 1, the user runs `./gradlew :app:run` in a terminal and sends the trace; the implementer stops |
| Q8 | Let the startup training (`install.sh`) open context menus, scroll 300 generated files and expand Home in the sidebar? The training window stays open about 15 s longer. It only reads your Home folder. | Yes |
| Q9 | Try compiling Kotlin lambdas as classes (`-Xlambdas=class`) to cut first-use cost outside the trained paths? It adds classes to the jar. | Yes, as a measured experiment (step 5.5) |

---

## 4. Targets

| # | Measure | How | Now | Target |
|---|---|---|---|---|
| N1 | RSS, fresh, 60 s after launch, `~/Downloads` | `SETTLE_S=60 packaging/bench.sh wayfinder` (median of 5), installed `--release` build | 376–456 MB (§1.2, release without AOT; the real baseline comes from 4.1) | ≤ 330 MB |
| N2 | RSS after the in-app benchmark plus 60 s idle | by hand: `grep VmRSS /proc/<pid>/status` | 709 MB (§1.1) | ≤ 420 MB |
| N3 | PSS, fresh, 60 s | `bench.sh` (new PSS line) | – (measure in step 4.1) | ≤ 210 MB |
| N4 | Idle CPU (M6) | `bench.sh` | 10 ms per 10 s (performance-plan) | ≤ baseline + 5 ms |
| N5 | Benchmark score and missed frames | in-app benchmark, 3 runs, median | score 100, all motion rows ≤ 0.3 missed/s | score ≥ 95; no row's missed/s rises by more than 0.3 |
| N6 | Sidebar tree, warm: expand and collapse Home three times | new benchmark row "Expand and collapse Home in the sidebar" | not measured | ≤ 0.3 missed/s; worst frame ≤ 25 ms |
| N7 | First use: worst UI event for the first file menu, first tree expand, first folder change | `packaging/bench-firstuse.sh` (step 5.1), installed `--release` build, median of 3 | menu 110–165 ms, folder 40–109 ms (plan 1, without AOT) | each ≤ 30 ms |
| N8 | Startup unchanged | `packaging/bench.sh wayfinder`: M1 and the "first content frame" trace | measure in step 4.1 | M1 within +5 %; first content frame within +15 ms |

---

## 5. Steps

### Phase 1: Wayfinder's own save dialog, and the crash fix

#### 1.1 Save rules in `data/`

**Goal:** the pure rules of a save: what a typed name means, which subfolders to list, and the write.

**Files:** new `app/src/main/kotlin/com/droid/wayfinder/data/SaveTarget.kt`; new `app/src/test/kotlin/com/droid/wayfinder/data/SaveTargetTest.kt`.

**Do:** create `SaveTarget.kt` exactly as below.

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import java.io.File
import java.io.FileFilter
import java.io.IOException

/** Rules for Wayfinder's "Save as" dialog: what a typed name means, which folders to list, and the write itself. */
object SaveTarget {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** The longest file name most Linux file systems accept, in bytes. */
    private const val MAX_NAME_BYTES = 255

    /** How a save ended. */
    sealed interface Result {
        data object Saved : Result

        /** A file is there already: ask before replacing it. */
        data object Exists : Result

        data class Failed(val message: String) : Result
    }

    // ── Names ──────────────────────────────────────────────────────────────

    /** Where [typed] points from [folder]: an absolute path, a path relative to [folder], or a plain name in it. */
    fun resolve(folder: File, typed: String): File {
        val text = typed.trim()
        val raw = if (text.startsWith("/")) File(text) else File(folder, text)
        return raw.toPath().normalize().toFile()
    }

    /** Why [typed] can't name a file, or null when it can. Reads nothing from disk, so it can run on every keystroke. */
    fun nameProblem(typed: String): String? {
        val text = typed.trim()
        val leaf = text.substringAfterLast('/')
        return when {
            text.isEmpty() -> "Enter a name"
            '\u0000' in text -> "The name can't contain that character"
            leaf.isEmpty() || leaf == "." || leaf == ".." -> "Enter a file name, not a folder"
            leaf.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES -> "The name is too long"
            else -> null
        }
    }

    // ── Disk ───────────────────────────────────────────────────────────────

    /** Why nothing can be written at [target], or null when it can. Reads the disk: call it off the UI thread. */
    fun targetProblem(target: File): String? {
        val parent = target.parentFile
        return when {
            parent == null || !parent.isDirectory -> "That folder doesn't exist"
            target.isDirectory -> "A folder has that name"
            !parent.canWrite() -> "You can't save in this folder"
            else -> null
        }
    }

    /** Writes [bytes] to [target], unless it can't be written, or it exists and [replace] is false. Off the UI thread. */
    fun save(target: File, bytes: ByteArray, replace: Boolean): Result {
        targetProblem(target)?.let { return Result.Failed(it) }
        if (target.exists() && !replace) return Result.Exists
        return try {
            target.writeBytes(bytes)
            Result.Saved
        } catch (e: IOException) {
            Result.Failed("Couldn't save: ${e.message}")
        }
    }

    /** The subfolders of [folder] that aren't hidden, in natural name order. Reads the disk: call it off the UI thread. */
    fun subfolders(folder: File): List<File> =
        folder.listFiles(FileFilter { it.isDirectory && !it.name.startsWith(".") }).orEmpty()
            .sortedWith { a, b -> naturalCompare(a.name, b.name) }
}
```

Create `SaveTargetTest.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveTargetTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun resolvesPlainRelativeAndAbsoluteNames() {
        val folder = tmp.newFolder("base")
        assertEquals(File(folder, "a.json"), SaveTarget.resolve(folder, " a.json "))
        assertEquals(File(folder, "sub/a.json"), SaveTarget.resolve(folder, "sub/a.json"))
        assertEquals(File(tmp.root, "a.json"), SaveTarget.resolve(folder, "../a.json"))
        assertEquals(File("/x/a.json"), SaveTarget.resolve(folder, "/x/a.json"))
    }

    @Test fun rejectsNamesThatCantBeFiles() {
        listOf("", "   ", "sub/", ".", "..", "sub/..", "a\u0000b", "x".repeat(256)).forEach {
            assertNotNull("should reject \"$it\"", SaveTarget.nameProblem(it))
        }
        listOf("a.json", "sub/a.png", "/tmp/a", "x".repeat(255)).forEach {
            assertNull("should accept \"$it\"", SaveTarget.nameProblem(it))
        }
    }

    @Test fun findsProblemsOnDisk() {
        val folder = tmp.newFolder("base")
        File(folder, "dir").mkdir()
        assertNotNull(SaveTarget.targetProblem(File(folder, "missing/a.json")))
        assertNotNull(SaveTarget.targetProblem(File(folder, "dir")))
        assertNull(SaveTarget.targetProblem(File(folder, "a.json")))
    }

    @Test fun refusesAReadOnlyFolder() {
        val folder = tmp.newFolder("locked").apply { setWritable(false) }
        assumeFalse("running as root", folder.canWrite())
        assertNotNull(SaveTarget.targetProblem(File(folder, "a.json")))
        folder.setWritable(true)
    }

    @Test fun savesAsksAndReplaces() {
        val target = File(tmp.root, "a.json")
        assertEquals(SaveTarget.Result.Saved, SaveTarget.save(target, "one".toByteArray(), replace = false))
        assertEquals("one", target.readText())
        assertEquals(SaveTarget.Result.Exists, SaveTarget.save(target, "two".toByteArray(), replace = false))
        assertEquals("one", target.readText())
        assertEquals(SaveTarget.Result.Saved, SaveTarget.save(target, "two".toByteArray(), replace = true))
        assertEquals("two", target.readText())
    }

    @Test fun listsVisibleSubfoldersInNaturalOrder() {
        val folder = tmp.newFolder("base")
        listOf("a10", "a2", ".hidden", "B").forEach { File(folder, it).mkdir() }
        File(folder, "file.txt").createNewFile()
        assertEquals(listOf("a2", "a10", "B"), SaveTarget.subfolders(folder).map { it.name })
    }
}
```

**Don't:** add "New folder", file lists, hidden-folder toggles or `~` expansion (Q2; not asked for).

**Verify:** `./gradlew :app:build`.

**Pass:** `SaveTargetTest` passes. If `listsVisibleSubfoldersInNaturalOrder` fails only on the order of "B" against "a2"/"a10", check `naturalCompare` in `data/Sorting.kt` and change the expected list to whatever `naturalCompare` defines (case rules belong to it, not to this step).

**If it fails:** `naturalCompare` is the top-level function in `data/Sorting.kt` (same package). If its name or signature differs, stop and ask.

#### 1.2 The dialog

**Goal:** a small Material 3 dialog: place chips, a parent-folder button with the current path, the subfolders, a name field, Cancel and Save. Save becomes **Replace** after it found an existing file.

**Files:** new `app/src/main/kotlin/com/droid/wayfinder/ui/SaveAsDialog.kt`; new `app/src/test/kotlin/com/droid/wayfinder/ui/SaveAsDialogTest.kt`.

**Behaviour**
- Opens in `startFolder`, with `suggestedName` in the name field, focused, and the part before the last `.` selected.
- Clicking a chip, a subfolder or the up arrow changes the folder. **Alt+Up** also goes to the parent folder.
- The name field accepts a plain name, a relative path (`sub/x.json`) or an absolute path (`/tmp/x.json`). That's also the keyboard route to any folder.
- **Enter** in the name field saves; **Esc** cancels (the dialog's `onDismissRequest`).
- Save is disabled while the name is invalid (`nameProblem`). Problems found on disk (`targetProblem`, a failed write) appear under the field in the error colour, and the dialog stays open.
- If the file exists, the text under the field asks "“name” already exists. Replace it?" and the button reads **Replace**. Changing the name or folder takes that back.
- All disk access (places, listing, checks, write) runs on `Dispatchers.IO`.

**Do:** create `SaveAsDialog.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droid.wayfinder.data.SaveTarget
import com.droid.wayfinder.platform.AppDirs
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ── Control Panel ──────────────────────────────────────────────────────────
private val SAVE_DIALOG_WIDTH = 480.dp
private val SAVE_FOLDER_LIST_HEIGHT = 240.dp
private val SAVE_ROW_SHAPE = RoundedCornerShape(12.dp)
internal const val SAVE_NAME_TAG = "save_as_name"
internal const val SAVE_CONFIRM_TAG = "save_as_confirm"
internal const val SAVE_PATH_TAG = "save_as_path"

/**
 * Wayfinder's own "Save as" dialog. The user picks a local folder (place chips, parent, subfolders) and a name, and
 * [bytes] are written there. A path typed into the name field works too. Asks before replacing a file. The dialog
 * never closes itself: [onSaved] (with the written file) or [onDismiss] does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SaveAsDialog(
    title: String,
    suggestedName: String,
    bytes: ByteArray,
    startFolder: File,
    places: List<File>,
    onSaved: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var folder by remember { mutableStateOf(startFolder) }
    var name by remember { mutableStateOf(TextFieldValue(suggestedName, TextRange(0, suggestedName.substringBeforeLast('.').length))) }
    var problem by remember { mutableStateOf<String?>(null) }
    var replacing by remember { mutableStateOf<File?>(null) }
    var saving by remember { mutableStateOf(false) }
    val subfolders by produceState<List<File>?>(null, folder) {
        value = null
        value = withContext(Dispatchers.IO) { SaveTarget.subfolders(folder) }
    }
    val shownPlaces by produceState(emptyList<File>(), places) { value = withContext(Dispatchers.IO) { places.filter { it.isDirectory } } }
    val nameProblem = SaveTarget.nameProblem(name.text)
    val hint = problem ?: replacing?.let { "“${it.name}” already exists. Replace it?" } ?: nameProblem
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun open(next: File) {
        folder = next
        problem = null
        replacing = null
    }

    fun changeName(value: TextFieldValue) {
        if (value.text != name.text) {
            problem = null
            replacing = null
        }
        name = value
    }

    fun save() {
        if (nameProblem != null || saving) return
        val target = SaveTarget.resolve(folder, name.text)
        saving = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { SaveTarget.save(target, bytes, replace = replacing == target) }
            saving = false
            when (result) {
                SaveTarget.Result.Saved -> onSaved(target)
                SaveTarget.Result.Exists -> replacing = target
                is SaveTarget.Result.Failed -> problem = result.message
            }
        }
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || !event.isAltPressed || event.key != Key.DirectionUp) return false
        folder.parentFile?.let(::open)
        return true
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp, modifier = Modifier.width(SAVE_DIALOG_WIDTH)) {
            Column(Modifier.onPreviewKeyEvent(::onKey).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp)) {
                // HEADER
                Text(title, style = MaterialTheme.typography.headlineSmall)
                // PLACES
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shownPlaces.forEach { place ->
                        FilterChip(
                            selected = place == folder,
                            onClick = { open(place) },
                            label = { Text(if (place == AppDirs.home) "Home" else place.name) },
                        )
                    }
                }
                // LOCATION
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { folder.parentFile?.let(::open) }, enabled = folder.parentFile != null) {
                        Icon(Icons.Outlined.ArrowUpward, "Parent folder")
                    }
                    Text(
                        folder.path, Modifier.weight(1f).testTag(SAVE_PATH_TAG),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                    )
                }
                // FOLDERS
                Surface(Modifier.fillMaxWidth().height(SAVE_FOLDER_LIST_HEIGHT), shape = SAVE_ROW_SHAPE, color = cs.surfaceContainerLow) {
                    val list = subfolders
                    if (list != null && list.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No folders here", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    } else if (list != null) {
                        LazyColumn(Modifier.fillMaxSize().padding(4.dp)) {
                            items(list, key = { it.path }) { sub ->
                                Row(
                                    Modifier.fillMaxWidth().clip(SAVE_ROW_SHAPE).clickable { open(sub) }
                                        .heightIn(min = 40.dp).padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(Icons.Outlined.Folder, null, tint = cs.primary)
                                    Text(sub.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                // NAME
                OutlinedTextField(
                    name, ::changeName, Modifier.fillMaxWidth().padding(top = 16.dp).focusRequester(focus).testTag(SAVE_NAME_TAG),
                    label = { Text("Name") },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = if (hint != null) ({ Text(hint) }) else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
                // ACTION BUTTONS
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = ::save, enabled = nameProblem == null && !saving, modifier = Modifier.testTag(SAVE_CONFIRM_TAG)) {
                        Text(if (replacing != null) "Replace" else "Save")
                    }
                }
            }
        }
    }
}
```

Create `SaveAsDialogTest.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.droid.wayfinder.ui.theme.WayfinderTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveAsDialogTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private var saved: File? = null

    private fun show(start: File) = compose.setContent {
        WayfinderTheme(false) {
            SaveAsDialog("Save test", "report.json", "new".toByteArray(), start, listOf(start), onSaved = { saved = it }, onDismiss = {})
        }
    }

    @Test fun savesIntoAChosenSubfolder() {
        File(tmp.root, "inner").mkdir()
        show(tmp.root)
        // The listing runs on Dispatchers.IO, which the test rule doesn't wait for.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("inner").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("inner").performClick()
        compose.onNodeWithTag(SAVE_PATH_TAG).assertTextContains("inner", substring = true)
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { saved != null }
        assertEquals(File(tmp.root, "inner/report.json"), saved)
        assertEquals("new", saved!!.readText())
    }

    @Test fun asksBeforeReplacing() {
        val existing = File(tmp.root, "report.json").apply { writeText("old") }
        show(tmp.root)
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Replace").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("old", existing.readText())
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { saved != null }
        assertEquals("new", existing.readText())
    }

    @Test fun acceptsATypedPathAndRefusesAnEmptyName() {
        val other = tmp.newFolder("elsewhere")
        show(tmp.newFolder("start"))
        compose.onNodeWithTag(SAVE_NAME_TAG).performTextReplacement("")
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(SAVE_NAME_TAG).performTextReplacement("${other.path}/typed.json")
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { saved != null }
        assertEquals(File(other, "typed.json"), saved)
    }
}
```

**Don't:** reuse the AWT `FileDialog` or `JFileChooser` anywhere; add Settings for the dialog.

**Verify:** `./gradlew :app:build`.

**Pass:** `SaveAsDialogTest` passes.

**If it fails**
- If a test can't find nodes inside the dialog, add `useUnmergedTree = true` to that finder. If it still can't, stop and ask (don't move the dialog's content into a separate composable just for the test).
- If `TextOverflow.MiddleEllipsis` doesn't exist, use `TextOverflow.Ellipsis` (it exists in `Dialogs.kt` today, so this is unlikely).

#### 1.3 Use it in the result dialog, and fix the crash

**Goal:** both save buttons open `SaveAsDialog`. The image is captured on the UI thread. `saveBytes` and every `FileDialog` import are deleted.

**Files:** `app/src/main/kotlin/com/droid/wayfinder/ui/BenchmarkUi.kt`; new `app/src/test/kotlin/com/droid/wayfinder/ui/BenchmarkResultDialogTest.kt`.

**Do**
1. Add below `private const val IMAGE_NAME_STAMP = ...`:

```kotlin
/** What a save button produced and the save dialog will write. */
private class PendingSave(val name: String, val bytes: ByteArray)
```

2. In `BenchmarkResultDialog`, replace `fun saveImage() { … }` and `fun saveJson() { … }` with:

```kotlin
    val home = AppDirs.home
    val places = remember { (listOf(home) + vm.state.value.pins.map(::File)).distinct() }
    var pending by remember { mutableStateOf<PendingSave?>(null) }

    fun saveImage() {
        scope.launch {
            try {
                // Read the layer on the UI thread, where it is recorded; only the PNG encoding moves off it.
                val bitmap = layer.toImageBitmap()
                val png = withContext(Dispatchers.Default) {
                    SkiaImage.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
                }
                if (png == null) vm.showToast("Couldn't make the image") else pending = PendingSave("wayfinder-benchmark-$stamp.png", png)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.showToast("Couldn't make the image: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun onSaved(file: File) {
        pending = null
        vm.showToast("Saved ${file.path}")
    }
```

3. Change the JSON button to the single-statement inline form:

```kotlin
                    OutlinedButton(onClick = { pending = PendingSave("wayfinder-benchmark-$stamp.json", report.toJson().toByteArray()) }) { Text("Save as JSON") }
```

4. After the closing brace of `BasicAlertDialog(...) { … }`, still inside `BenchmarkResultDialog`, add:

```kotlin
    // SAVE AS
    pending?.let { save ->
        SaveAsDialog(
            title = "Save benchmark",
            suggestedName = save.name,
            bytes = save.bytes,
            startFolder = File(home, "Downloads").takeIf { it.isDirectory } ?: home,
            places = places,
            onSaved = ::onSaved,
            onDismiss = { pending = null },
        )
    }
```

5. Delete `saveBytes` and the imports only it used: `java.awt.FileDialog`, `java.awt.Frame`. Add the imports now needed: `androidx.compose.runtime.getValue`, `androidx.compose.runtime.mutableStateOf`, `androidx.compose.runtime.remember`, `androidx.compose.runtime.setValue`. Keep `AppDirs`, `File`, `CancellationException`, `Dispatchers`, `launch`, `withContext`.

Create `BenchmarkResultDialogTest.kt`. It goes through both buttons; that path is the one that crashed.

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import com.droid.wayfinder.data.BenchmarkReport
import com.droid.wayfinder.data.BenchmarkScenario
import com.droid.wayfinder.data.FrameSummary
import com.droid.wayfinder.ui.theme.WayfinderTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class BenchmarkResultDialogTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val store = ViewModelStore()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private val report = BenchmarkReport(
        appVersion = "test", system = "Linux", java = "JBR 25", cpuThreads = 8, maxHeapMb = 4096,
        startedAtMs = 0, durationMs = 30_000,
        scenarios = listOf(
            BenchmarkScenario("list", "List 3,000 files", workMs = 11.0),
            BenchmarkScenario("keys", "Hold an arrow key", frames = FrameSummary(180, 60.0, 16.7, 17.0, 18.0, 20.0, 0.0)),
        ),
    )

    @Test fun bothSaveButtonsOpenWayfindersDialog() {
        val vm = BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))
        store.put("vm", vm)
        compose.setContent { WayfinderTheme(false) { BenchmarkResultDialog(vm, report, onDismiss = {}) } }

        // JSON: typed absolute path, so nothing is written outside the temporary folder.
        compose.onNodeWithText("Save as JSON").performClick()
        compose.onNodeWithTag(SAVE_NAME_TAG).performTextReplacement("${tmp.root.path}/result.json")
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { File(tmp.root, "result.json").isFile }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(SAVE_NAME_TAG).fetchSemanticsNodes().isEmpty() }
        assertTrue(File(tmp.root, "result.json").readText().contains("\"scenarios\""))

        // Image: the capture must not throw; the dialog opens with the PNG name.
        compose.onNodeWithText("Save as image").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(SAVE_NAME_TAG).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cancel").performClick()
    }
}
```

**Don't:** keep `saveBytes` "just in case"; call any AWT dialog.

**Verify:** `./gradlew :app:build`; `grep -rn "FileDialog\|JFileChooser" app/src/main` prints nothing.

**Pass:** `BenchmarkResultDialogTest` and `AppBenchmarkTest` pass; grep is empty.

**If it fails**
- If the image half fails only because `toImageBitmap()` can't render in the headless test (an exception from Skia or the layer), delete the image half of the test, keep the JSON half, and note it in the phase table. The user checks the image by hand in 1.4.
- `FrameSummary`'s constructor order is `(frames, fps, p50Ms, p95Ms, p99Ms, longestMs, missesPerSecond)` ([BenchmarkReport.kt:48](../app/src/main/kotlin/com/droid/wayfinder/data/BenchmarkReport.kt#L48)). If it differs, match it.

#### 1.4 Hand check by the user

The implementer asks the user to do this, from a terminal so a trace would be visible:
1. `./gradlew :app:run`, Settings → System & About → Benchmark, let it finish.
2. Save as JSON → the Wayfinder dialog opens in Downloads → Save → toast "Saved …".
3. Save as image → dialog → pick a subfolder with a click → Save → open the PNG and check it shows the report.
4. Save again with the same name → the button reads Replace → Replace.
5. Close.

**Pass:** no crash dialog and no stack trace in the terminal. If the crash comes back, stop (Q7).

#### Phase 1 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 1.1 | Save rules + tests | `data/SaveTarget.kt`, `SaveTargetTest.kt` | – | |
| 1.2 | `SaveAsDialog` + UI test | `ui/SaveAsDialog.kt`, `SaveAsDialogTest.kt` | – | |
| 1.3 | Result dialog uses it; capture on UI thread; `FileDialog` gone | `ui/BenchmarkUi.kt`, `BenchmarkResultDialogTest.kt` | – | |
| 1.4 | User's hand check | – | – | |

---

### Phase 2: the result modal in Material 3

#### 2.1 Grades in `data/`

**Goal:** one place that decides whether a number reads as good, fair or poor, so the colours of chips, bars and ring agree.

**Files:** `app/src/main/kotlin/com/droid/wayfinder/data/BenchmarkReport.kt`; `app/src/test/kotlin/com/droid/wayfinder/data/BenchmarkReportTest.kt`.

**Do**
1. Add after `data class FrameSummary(...)`:

```kotlin
/** How a result reads at a glance: the colour of its chip, bar or ring. */
enum class Grade { Good, Fair, Poor }

/** Thresholds for [Grade]. */
object Grading {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** Missed frames per second below this read as smooth, below [FAIR_MISSES] as a little uneven. */
    const val GOOD_MISSES = 0.5
    const val FAIR_MISSES = 2.0

    /** Timed work within one 60 Hz frame is good; up to [FAIR_WORK_MS] still shows a 3,000-file folder quickly. */
    const val GOOD_WORK_MS = FrameStats.FRAME_MS
    const val FAIR_WORK_MS = 50.0

    fun misses(perSecond: Double): Grade = when {
        perSecond < GOOD_MISSES -> Grade.Good
        perSecond < FAIR_MISSES -> Grade.Fair
        else -> Grade.Poor
    }

    fun work(ms: Double): Grade = when {
        ms <= GOOD_WORK_MS -> Grade.Good
        ms <= FAIR_WORK_MS -> Grade.Fair
        else -> Grade.Poor
    }
}
```

2. In `BenchmarkReport`, move the verdict thresholds into the companion's Control Panel and add `grade`:

```kotlin
    val verdict: String
        get() = when {
            score >= SMOOTH_SCORE -> "Smooth"
            score >= MOSTLY_SMOOTH_SCORE -> "Mostly smooth"
            score >= SOME_STUTTER_SCORE -> "Some stutter"
            else -> "Stuttering"
        }

    /** The score's [Grade]: the same lines as [verdict], with its two lowest bands together. */
    val grade: Grade
        get() = when {
            score >= SMOOTH_SCORE -> Grade.Good
            score >= MOSTLY_SMOOTH_SCORE -> Grade.Fair
            else -> Grade.Poor
        }
```

and in `companion object`:

```kotlin
        /** Lowest scores of the verdict bands. */
        const val SMOOTH_SCORE = 90
        const val MOSTLY_SMOOTH_SCORE = 70
        const val SOME_STUTTER_SCORE = 40
```

3. Add to `BenchmarkReportTest`:

```kotlin
    @Test fun gradesMissesWorkAndScore() {
        assertEquals(Grade.Good, Grading.misses(0.0))
        assertEquals(Grade.Fair, Grading.misses(0.5))
        assertEquals(Grade.Fair, Grading.misses(1.9))
        assertEquals(Grade.Poor, Grading.misses(2.0))
        assertEquals(Grade.Good, Grading.work(16.0))
        assertEquals(Grade.Fair, Grading.work(16.7))
        assertEquals(Grade.Fair, Grading.work(50.0))
        assertEquals(Grade.Poor, Grading.work(50.1))
    }
```

   Also add one assertion each for `grade` at scores 95, 75 and 30. Build the reports the way the existing tests in `BenchmarkReportTest` do (read the file first; match its helper if it has one).

**Don't:** change `score`, `toJson` or `ZERO_SCORE_MISSES`.

**Verify / Pass:** `./gradlew :app:build`; the new test passes and the old ones still do.

#### 2.2 The new layout

**Goal:** the design proposed in plan 1's F3, in one composable, with theme colours only.

```
┌──────────────────────────────────────────────────────────────┐
│ Wayfinder benchmark                                          │
│ Version 3.2.0 · 2026-12-18 14:30 · took 31 s                 │
│  ╭───╮   [ Smooth ]                                          │
│  │100│   Smoothness score, out of 100                        │
│  ╰───╯                                                       │
│ Device  Linux 6.18, amd64 · 8 CPU threads               ˅    │
│ ──────────────────────────────────────────────────────────── │
│ Engine                                              Time     │
│ List 3,000 files          ▓▓▓▓▓░░░░░            10.96 ms     │
│ ...                                                          │
│ ──────────────────────────────────────────────────────────── │
│ Scrolling and input       fps          p95 ms  worst  missed/s│
│ Scroll Details (steady)   ▓▓▓▓▓▓▓▓▓▓ 60   16.9    18   [0.0] │
│ Expand and collapse Home  ▓▓▓▓▓▓▓▓▓▓ 60   16.8    19   [0.0] │
│ Missed frames are counted at 60 Hz ...                       │
├──────────────────────────────────────────────────────────────┤
│                 [Save as image] [Save as JSON]  Close        │
└──────────────────────────────────────────────────────────────┘
```

**Files:** `app/src/main/kotlin/com/droid/wayfinder/ui/BenchmarkUi.kt`.

**Do**
1. Below `PendingSave`, add the Control Panel and the two colour mappings (plain functions: they're style constants, not widgets):

```kotlin
// ── Control Panel (results) ────────────────────────────────────────────────
private val RESULT_DIALOG_WIDTH = 680.dp
private val RESULT_MAX_HEIGHT = 560.dp
private val SCORE_RING_SIZE = 104.dp
private val SCORE_RING_STROKE = 10.dp
private val ROW_BAR_WIDTH = 120.dp
private val ROW_BAR_HEIGHT = 6.dp
private val VALUE_WIDTH = 56.dp
private val ENGINE_VALUE_WIDTH = 72.dp
private val COLUMN_GAP = 12.dp
/** The note of a scenario without frames spans the bar and the four value columns. */
private val MOTION_VALUES_WIDTH = ROW_BAR_WIDTH + VALUE_WIDTH * 4 + COLUMN_GAP * 4
private val CHIP_SHAPE = RoundedCornerShape(8.dp)
/** Engine bars are full at this many milliseconds. */
private const val ENGINE_BAR_FULL_MS = 50.0
private const val TARGET_FPS = 60.0

// Ring and bar colour for a grade.
private fun ColorScheme.accentFor(grade: Grade): Color = when (grade) {
    Grade.Good -> primary
    Grade.Fair -> tertiary
    Grade.Poor -> error
}

// Chip background and text colour for a grade.
private fun ColorScheme.chipFor(grade: Grade): Pair<Color, Color> = when (grade) {
    Grade.Good -> primaryContainer to onPrimaryContainer
    Grade.Fair -> tertiaryContainer to onTertiaryContainer
    Grade.Poor -> errorContainer to onErrorContainer
}
```

2. Replace the whole `BenchmarkResultDialog` function with the version below. It keeps everything from Phase 1 (pending save, UI-thread capture, `SaveAsDialog`).

```kotlin
/** The finished benchmark: score ring, engine and motion results, device, and buttons to save it as an image or JSON. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BenchmarkResultDialog(vm: BrowserViewModel, report: BenchmarkReport, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val stamp = SimpleDateFormat(IMAGE_NAME_STAMP, Locale.US).format(Date(report.startedAtMs))
    val home = AppDirs.home
    val places = remember { (listOf(home) + vm.state.value.pins.map(::File)).distinct() }
    var pending by remember { mutableStateOf<PendingSave?>(null) }
    var deviceOpen by remember { mutableStateOf(false) }
    val engine = report.scenarios.filter { it.workMs != null }
    val motion = report.scenarios.filter { it.workMs == null }
    val (verdictBackground, verdictText) = cs.chipFor(report.grade)

    fun saveImage() {
        scope.launch {
            try {
                // Read the layer on the UI thread, where it is recorded; only the PNG encoding moves off it.
                val bitmap = layer.toImageBitmap()
                val png = withContext(Dispatchers.Default) {
                    SkiaImage.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
                }
                if (png == null) vm.showToast("Couldn't make the image") else pending = PendingSave("wayfinder-benchmark-$stamp.png", png)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.showToast("Couldn't make the image: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun onSaved(file: File) {
        pending = null
        vm.showToast("Saved ${file.path}")
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp, modifier = Modifier.width(RESULT_DIALOG_WIDTH)) {
            Column {
                // REPORT: this part is what "Save as image" captures
                Column(Modifier.weight(1f, fill = false).heightIn(max = RESULT_MAX_HEIGHT).verticalScroll(rememberScrollState())) {
                    Column(
                        Modifier
                            .drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }
                            .background(cs.surfaceContainerHigh)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(COLUMN_GAP),
                    ) {
                        // HEADER
                        Text("Wayfinder benchmark", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Version ${report.appVersion}  ·  ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(report.startedAtMs))}  ·  took ${report.durationMs / 1000} s",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                        // SCORE
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Box(Modifier.size(SCORE_RING_SIZE), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    progress = { report.score / 100f },
                                    modifier = Modifier.fillMaxSize(),
                                    color = cs.accentFor(report.grade),
                                    strokeWidth = SCORE_RING_STROKE,
                                    trackColor = cs.surfaceVariant,
                                )
                                Text("${report.score}", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(shape = CHIP_SHAPE, color = verdictBackground) {
                                    Text(report.verdict, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = verdictText)
                                }
                                Text("Smoothness score, out of 100", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                        // DEVICE
                        Row(
                            Modifier.fillMaxWidth().clip(CHIP_SHAPE).clickable { deviceOpen = !deviceOpen }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Device", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${report.system}  ·  ${report.cpuThreads} CPU threads", Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                if (deviceOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                if (deviceOpen) "Hide device details" else "Show device details",
                                tint = cs.onSurfaceVariant,
                            )
                        }
                        if (deviceOpen) {
                            Text("${report.java}\n${report.maxHeapMb} MB heap limit", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        HorizontalDivider(color = cs.outlineVariant)
                        // ENGINE
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                            Text("Engine", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text("Time", Modifier.width(ENGINE_VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                        }
                        engine.forEach { scenario ->
                            val ms = scenario.workMs ?: 0.0
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                                Text(scenario.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(
                                    progress = { (ms / ENGINE_BAR_FULL_MS).toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.width(ROW_BAR_WIDTH).height(ROW_BAR_HEIGHT),
                                    color = cs.accentFor(Grading.work(ms)),
                                    trackColor = cs.surfaceVariant,
                                    gapSize = 0.dp,
                                    drawStopIndicator = {},
                                )
                                Text("%.2f ms".format(ms), Modifier.width(ENGINE_VALUE_WIDTH), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                            }
                        }
                        HorizontalDivider(color = cs.outlineVariant)
                        // SCROLLING AND INPUT
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                            Text("Scrolling and input", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text("fps", Modifier.width(ROW_BAR_WIDTH + COLUMN_GAP + VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                            Text("p95 ms", Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                            Text("worst", Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                            Text("missed/s", Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                        }
                        motion.forEach { scenario ->
                            val frames = scenario.frames
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                                Text(scenario.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                if (frames == null) {
                                    Text(scenario.note, Modifier.width(MOTION_VALUES_WIDTH), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                } else {
                                    val grade = Grading.misses(frames.missesPerSecond)
                                    val (missBackground, missText) = cs.chipFor(grade)
                                    LinearProgressIndicator(
                                        progress = { (frames.fps / TARGET_FPS).toFloat().coerceIn(0f, 1f) },
                                        modifier = Modifier.width(ROW_BAR_WIDTH).height(ROW_BAR_HEIGHT),
                                        color = cs.accentFor(grade),
                                        trackColor = cs.surfaceVariant,
                                        gapSize = 0.dp,
                                        drawStopIndicator = {},
                                    )
                                    Text("%.0f".format(frames.fps), Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                                    Text("%.1f".format(frames.p95Ms), Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                                    Text("%.0f".format(frames.longestMs), Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                                    Box(Modifier.width(VALUE_WIDTH), contentAlignment = Alignment.CenterEnd) {
                                        Surface(shape = CHIP_SHAPE, color = missBackground) {
                                            Text("%.1f".format(frames.missesPerSecond), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = missText)
                                        }
                                    }
                                }
                            }
                        }
                        // FOOTER
                        Text(
                            "Missed frames are counted at 60 Hz; p95 and worst are frame times in ms. Timed work is the median of 9 runs on a generated folder of 3,000 empty files.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
                // ACTION BUTTONS
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    OutlinedButton(onClick = ::saveImage) { Text("Save as image") }
                    OutlinedButton(onClick = { pending = PendingSave("wayfinder-benchmark-$stamp.json", report.toJson().toByteArray()) }) { Text("Save as JSON") }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
    // SAVE AS
    pending?.let { save ->
        SaveAsDialog(
            title = "Save benchmark",
            suggestedName = save.name,
            bytes = save.bytes,
            startFolder = File(home, "Downloads").takeIf { it.isDirectory } ?: home,
            places = places,
            onSaved = ::onSaved,
            onDismiss = { pending = null },
        )
    }
}
```

3. Imports to add (keep the existing ones that are still used; remove those that are no longer, such as `androidx.compose.ui.unit.sp` if `56.sp` was its only use):

```kotlin
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.droid.wayfinder.data.Grade
import com.droid.wayfinder.data.Grading
```

(`BasicAlertDialog` needs `@OptIn(ExperimentalMaterial3Api::class)`; if the file compiled before without it, the opt-in is set module-wide and the annotation is harmless.)

**Don't:** use fixed colours (green, amber); show anything the report doesn't contain; change the running card.

**Verify:** `./gradlew :app:build`; the user opens a result and saves an image (the ring and chips must be in the PNG).

**Pass:** build passes; `BenchmarkResultDialogTest` still passes; the user confirms the look and the PNG.

**If it fails:** if `gapSize` or `drawStopIndicator` don't exist on `LinearProgressIndicator` in Material 3 1.13, delete both arguments (they only remove the gap and the end dot). If `CircularProgressIndicator` has no `progress: () -> Float` overload, stop and ask.

#### Phase 2 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 2.1 | `Grade`, `Grading`, `BenchmarkReport.grade` + tests | `data/BenchmarkReport.kt`, `BenchmarkReportTest.kt` | – | |
| 2.2 | New result layout | `ui/BenchmarkUi.kt` | – | |

---

### Phase 3: the sidebar Home stutter

#### 3.1 Measure it: a tree scenario in the benchmark

**Goal:** one new row, "Expand and collapse Home in the sidebar": three expand/collapse cycles through the real click path, with its animation. It measures the warm case (see §2.2); the cold first expansion is measured by 5.1.

**Files:** `ui/AppBenchmark.kt`, `ui/Sidebar.kt`, `app/src/test/kotlin/com/droid/wayfinder/ui/AppBenchmarkTest.kt`.

**Do**
1. `AppBenchmark.kt`, `BenchmarkTargets`: change the doc comment and add two hooks.

```kotlin
/** UI handles that the benchmark and the startup training use, set by the composables that own them. */
internal object BenchmarkTargets {
    @Volatile var list: LazyListState? = null
    @Volatile var grid: LazyGridState? = null

    /** Expands or collapses a sidebar tree row the way a click does (with its animation). Set by Sidebar. */
    @Volatile var treeToggle: ((String) -> Unit)? = null

    /** Scrolls the sidebar so the Locations section (Home first) is in view. Set by Sidebar. */
    @Volatile var treeScrollToLocations: (suspend () -> Unit)? = null
}
```

2. `AppBenchmark.kt`, Control Panel: add

```kotlin
/** Time between tree expand and collapse clicks: longer than the reveal animation. */
private const val TREE_STEP_MS = 700L

/** Expand and collapse clicks in the tree scenario: three cycles. */
private const val TREE_CLICKS = 6
```

   and change `private const val STEPS = 8` to `9`.

3. `measureFrames`: give it a duration (default unchanged), so existing callers compile as they are.

```kotlin
private suspend fun measureFrames(
    durationMs: Long = MOTION_MS,
    perFrame: suspend (dtMs: Double, elapsedMs: Double) -> Unit,
): com.droid.wayfinder.data.FrameSummary {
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
```

4. In `runAppBenchmark`, after the grid scenario line (`scenarios += scrollScenario("scroll_grid", …)`), add:

```kotlin
        progress("Expanding Home in the sidebar")
        scenarios += treeScenario(vm)
```

5. Add to the Scenarios section:

```kotlin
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
        val frames = measureFrames(TREE_CLICKS * TREE_STEP_MS) { _, elapsedMs ->
            if (clicks < TREE_CLICKS && elapsedMs >= clicks * TREE_STEP_MS) {
                toggle(home)
                clicks++
            }
        }
        return BenchmarkScenario("tree", title, frames = frames)
    } finally {
        withContext(NonCancellable) {
            if ((home in vm.state.value.tree.expanded) != wasExpanded) toggle(home)
        }
    }
}
```

6. `Sidebar.kt`, class `TreeReveal`: add one method, so the click path and the hook share it.

```kotlin
    /** Expands or collapses [path] the way a click does: marks the click, so the rows animate, then toggles. */
    fun toggle(vm: BrowserViewModel, path: String) {
        if (path in vm.state.value.tree.expanded) collapseClicked() else expandClicked()
        vm.toggleTree(path)
    }
```

7. `Sidebar.kt`, in `Sidebar(...)`, directly after `val locStart = remember { IntArray(1) }`, add:

```kotlin
    // Lets the benchmark and the startup training expand rows the way a click does. Cleared on dispose, so a closed
    // window (or a finished test) is never kept alive or called.
    DisposableEffect(vm, treeReveal, listState) {
        val toggle: (String) -> Unit = { path -> treeReveal.toggle(vm, path) }
        val scrollToLocations: suspend () -> Unit = { listState.scrollToItem((locStart[0] - 1).coerceAtLeast(0)) }
        BenchmarkTargets.treeToggle = toggle
        BenchmarkTargets.treeScrollToLocations = scrollToLocations
        onDispose {
            if (BenchmarkTargets.treeToggle === toggle) BenchmarkTargets.treeToggle = null
            if (BenchmarkTargets.treeScrollToLocations === scrollToLocations) BenchmarkTargets.treeScrollToLocations = null
        }
    }
```

   Add `import androidx.compose.runtime.DisposableEffect` if it's missing.

8. `Sidebar.kt`, `TreeItem`'s `onToggle`: use the shared method.

```kotlin
        expandable = r.expandable, expanded = r.expanded, loading = r.loading, onToggle = {
            if (treeReveal != null) treeReveal.toggle(vm, r.path) else vm.toggleTree(r.path)
        },
```

9. `AppBenchmarkTest.runsToTheResultAndCleansUp`: the test composes no sidebar, so the tree row carries a note. Replace the two scenario assertions with:

```kotlin
        assertEquals(8, report.scenarios.size)
        assertTrue(report.scenarios.take(3).all { it.workMs != null })
        val motionIds = setOf("scroll_details", "flick_details", "keys", "scroll_grid")
        val motion = report.scenarios.filter { it.id in motionIds }
        assertEquals(4, motion.size)
        assertTrue("motion scenarios measured frames: $motion", motion.all { (it.frames?.frames ?: 0) > 10 })
        val tree = report.scenarios.single { it.id == "tree" }
        assertTrue("no sidebar in this test: $tree", tree.frames == null && tree.note.isNotEmpty())
```

**Don't:** call `vm.toggleTree` directly from the benchmark (no animation, so not what the user sees); leave Home in a different state than before.

**Verify**
- `./gradlew :app:build`.
- The user (or the implementer, if a display is available) runs the benchmark three times in `:app:run` and records the tree row in §7 as the baseline.

**Pass:** build passes; the tree row shows frames in the real app.

**If it fails:** if `toggle(home)` does nothing because the Locations section is collapsed or hidden by the sidebar settings, the row still gets frames (nothing animates). Record it in the phase table and continue; don't add settings changes to the benchmark.

#### 3.2 Tree rows that skip when nothing about them changed

**Goal:** `TreeItem` no longer takes `AppState`, so a state change recomposes only the rows whose own data changed.

**Files:** `ui/Sidebar.kt`.

**Do**
1. Mark `TreeRowData` immutable (all its fields are `val`s of immutable types), so Compose compares rows with `equals`:

```kotlin
@androidx.compose.runtime.Immutable
private data class TreeRowData(
```

2. Change `TreeItem`'s signature: drop `s: AppState`, add two flags.

```kotlin
@Composable
private fun TreeItem(
    vm: BrowserViewModel,
    r: TreeRowData,
    activePath: String,
    menu: MenuController,
    pinned: Boolean,
    removableRoot: Boolean,
    mount: Mount? = null,
    treeReveal: TreeReveal? = null,
    ghost: Boolean = false,
) {
```

3. In its body, change exactly three things:
   - `s.roots.any { it.removable && it.path == r.path } && r.depth == 0 -> ({` becomes `removableRoot -> ({`
   - `r.path in s.pins -> ({ HeaderAction(Icons.Filled.PushPin, …` becomes `pinned -> ({ HeaderAction(Icons.Filled.PushPin, …`
   - `val base = sidebarMenu(vm, s, r.path, r.path in s.pins)` becomes `val base = sidebarMenu(vm, vm.state.value, r.path, pinned)` (the menu is built when the user right-clicks, from the state at that moment)

4. **Keep** `val group = treeReveal?.group?.takeIf { it.covers(r.revealKey()) }` where it is, read during composition. Don't move it into the `revealFraction` lambdas. Compose remembers those lambdas by what they capture, so a lambda that captures only `treeReveal` and `r` would never be replaced, and a collapsing row would not start its animation.

5. In `Sidebar(...)`, add a local function before the `Box(` that holds the `LazyColumn`:

```kotlin
    // A removable drive's root row shows an eject button.
    fun isRemovableRoot(r: TreeRowData) = r.depth == 0 && s.roots.any { it.removable && it.path == r.path }
```

6. Update the five call sites (search `TreeItem(vm, s,`):

```kotlin
// Locations (~line 416)
items(woven[0], key = { "loc${it.item.depth}:${it.item.path}" }) { g ->
    TreeItem(vm, g.item, treePath, menu, pinned = g.item.path in s.pins, removableRoot = isRemovableRoot(g.item), treeReveal = treeReveal, ghost = g.ghost)
}
// OneDrive (~459) and Dropbox (~494)
TreeItem(vm, g.item, activePath, menu, pinned = g.item.path in s.pins, removableRoot = isRemovableRoot(g.item), treeReveal = treeReveal, ghost = g.ghost)
// Mounts (~515)
TreeItem(vm, r, activePath, menu, pinned = r.path in s.pins, removableRoot = isRemovableRoot(r), mount = if (r.depth == 0) s.mounts.firstOrNull { it.path == r.path } else null, treeReveal = treeReveal, ghost = g.ghost)
// Network (~517)
items(woven[4], key = { "net${it.item.path}" }) { g ->
    TreeItem(vm, g.item, activePath, menu, pinned = g.item.path in s.pins, removableRoot = isRemovableRoot(g.item), treeReveal = treeReveal, ghost = g.ghost)
}
```

**Don't:** change `SidebarItem`, the reveal animation or `TreeReveal.sync`; touch `SidebarItem` call sites outside `TreeItem`.

**Verify**
- `./gradlew :app:build`; `grep -n "TreeItem(vm, s," app/src/main/kotlin/com/droid/wayfinder/ui/Sidebar.kt` prints nothing.
- By hand: expand and collapse Home and a subfolder (both animate as before), right-click a pinned folder (Unpin is offered), eject buttons still show on removable drives.
- Benchmark: the tree row, 3 runs.

**Pass:** behaviour unchanged; N6 met (tree row ≤ 0.3 missed/s, worst ≤ 25 ms).

**If it fails:** if a collapse no longer animates, check that step 4 was followed. If N6 still fails, go to 3.3.

#### 3.3 Gate: the index update off the UI thread

**Run only if** N6 still fails after 3.2 (the tree row misses > 0.3 frames per second, or its worst frame is > 25 ms).

**Files:** `ui/BrowserViewModel.kt`, `ensureChildren` (~line 2304).

**Do:** compute the index on `Dispatchers.Default` from the index of the moment, and use it if nothing changed it meanwhile:

```kotlin
                val dirs = withContext(Dispatchers.IO) {
                    repo.list(path).filter { it.isDir && !it.isLink }.sortedWith { a, b -> naturalCompare(a.name, b.name) }
                }
                val indexBefore = _state.value.directoryIndex
                val rootsBefore = allKnownRootPaths(_state.value)
                val indexAfter = withContext(Dispatchers.Default) { indexBefore.withChildDirectories(path, dirs, rootsBefore) }
                _state.update {
                    val knownRoots = allKnownRootPaths(it)
                    if (!isWithinKnownRoots(path, knownRoots)) {
                        it.copy(tree = it.tree.copy(expanded = it.tree.expanded - path, loading = it.tree.loading - path))
                    } else {
                        it.copy(
                            tree = it.tree.copy(children = it.tree.children + (path to dirs), loading = it.tree.loading - path),
                            // Rare: the index or the roots changed during the listing, so redo it here.
                            directoryIndex = if (it.directoryIndex === indexBefore && knownRoots == rootsBefore) indexAfter
                                else it.directoryIndex.withChildDirectories(path, dirs, knownRoots),
                        )
                    }
                }
```

**Verify / Pass:** build passes; N6 met. **If it fails:** stop and ask with the three benchmark runs (the cause is then somewhere this plan didn't find).

#### Phase 3 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 3.1 | Tree scenario + hooks + test update | `ui/AppBenchmark.kt`, `ui/Sidebar.kt`, `AppBenchmarkTest.kt` | – | |
| 3.2 | `TreeItem` without `AppState` | `ui/Sidebar.kt` | – | |
| 3.3 | Index update off the UI thread | `ui/BrowserViewModel.kt` | N6 fails after 3.2 | |

---

### Phase 4: memory

Phase 4 comes before the first-use work because the JVM flags are part of the AOT cache (the cache must be made and used with the same flags), and because Phase 5 measures on the final flags.

#### 4.1 Measure PSS and later RSS in `bench.sh`, and take the baseline

**Files:** `packaging/bench.sh`.

**Do**
1. Add next to `rss_mb()`:

```bash
pss_mb() { local t=0 p; for p in $(tree "$pid"); do t=$((t + $(awk '/^Pss:/ {print $2}' "/proc/$p/smaps_rollup" 2>/dev/null || echo 0))); done; echo $((t / 1024)); }
```

2. Make the wait before the idle measurement adjustable: replace `  sleep 15` (the line after the `window_shown` loop) with `  sleep "${SETTLE_S:-15}"`. Add to the usage comment at the top: `#   SETTLE_S=<seconds> waits longer before measuring idle CPU and memory (default 15).`
3. Record PSS next to RSS: after `mem=$(rss_mb)` add `pss=$(pss_mb)`; change the run line to `echo "run $run: window ${shown:-?} ms, idle CPU ${idle} ms/10 s, RSS ${mem} MB, PSS ${pss} MB"`; add `echo "$pss" >>"$work/m8"` next to the `m7` line; add `: >"$work/m8"` to the line that empties `m1`/`m6`/`m7`; and print `echo "M8 PSS:          $(median <"$work/m8") MB"` after the M7 line.

**Then take the baseline** (before 4.2), on the installed release build:
- `packaging/install.sh --release` (the user runs it; it opens and closes a window by itself).
- `packaging/bench.sh wayfinder` (M1, M6, M7, M8 and the startup trace at the default 15 s; that's N8's baseline).
- `SETTLE_S=60 packaging/bench.sh wayfinder` (N1, N3 baseline).
- Dolphin for comparison: `SETTLE_S=60 packaging/bench.sh dolphin`. **Note:** the script refuses while any `dolphin` process runs, and the Dolphin daemon (`dolphin --daemon`) counts. The user quits it first with `pkill -x dolphin` (it starts again on demand).
- The in-app benchmark, 3 runs (N5 baseline).

Write all of it into §7.

**Pass:** the numbers are in §7; the default run of `bench.sh` behaves as before (same lines plus PSS).

#### 4.2 JVM memory flags

**Files:** `app/build.gradle.kts`.

**Do:** in `compose.desktop.application { jvmArgs += listOf(…) }`, add after the `--add-opens` line:

```kotlin
    // Memory (docs/smooth-motion-plan-2.md, Phase 4). G1's default start heap is 1/64 of RAM (248 MB here) and
    // never shrinks back while idle. Start small, give heap back after collections, collect when idle, return
    // freed native memory (Skia, decoding) to the system, and use 8-byte object headers.
    "-Xms16m",
    "-XX:MinHeapFreeRatio=10",
    "-XX:MaxHeapFreeRatio=30",
    "-XX:G1PeriodicGCInterval=30000",
    "-XX:TrimNativeHeapInterval=15000",
    "-XX:+UseCompactObjectHeaders",
```

These flags go into the launcher's `wayfinder.cfg`, so `install.sh` makes and uses the AOT cache with them. They also apply to `:app:run`. Tests aren't affected (`tasks.test` has its own settings).

**Don't:** add `-Xmx` (no measurable gain; risks out-of-memory on huge folders or archives), `-XX:+UseSerialGC`, `-XX:TieredStopAtLevel=1`, or `MALLOC_ARENA_MAX` (§1.2).

**Verify:** `./gradlew :app:build`; `packaging/install.sh --release` must print no "Startup optimisation FAILED"; then the three `bench.sh` runs and 3 in-app benchmark runs from 4.1.

**Pass:** N1, N3, N4, N5 and N8 met.

**If it fails**
- AOT cache creation fails mentioning compact headers or object layout: delete `-XX:+UseCompactObjectHeaders`, reinstall, re-measure.
- N5 fails (more missed frames): a small heap means more young collections while scrolling. Change `-Xms16m` to `-Xms48m` and re-measure; if N5 still fails, delete `-Xms` and `MinHeapFreeRatio` and report.
- N4 fails (idle CPU up by more than 5 ms per 10 s): double both intervals (`60000`, `30000`) and re-measure; if it still fails, delete `-XX:G1PeriodicGCInterval` (keep the trim).
- N8 fails (startup slower): try `-Xms32m`; if still failing, report the numbers and ask.
- N1 fails (330–360 MB) while N4 has headroom: halve both intervals (`15000`, `7500`) and re-measure N1 and N4. Above 360 MB, stop and ask with 4.4's breakdown.

#### 4.3 Smaller thumbnail memory cache (Q4)

**Files:** `ui/ThumbnailLoader.kt`, line 44.

**Do:**

```kotlin
/** Decoded thumbnails kept in memory (Skia bitmaps, outside the Java heap). 64 MB holds about 250 at 256 px; the rest come back from the disk cache. */
private const val MEMORY_CACHE_BYTES = 64L * 1024 * 1024
```

**Verify:** build; by hand: open `~/Downloads` (or any folder with 100+ images) in Grid, scroll to the end and back twice, go to another folder and come back. Then N2: run the in-app benchmark, browse two image folders, wait 60 s, `grep VmRSS /proc/$(pgrep -f 'wayfinder/lib/app' | head -1)/status`.

**Pass:** thumbnails reappear without visible delay on the way back; N2 met.

**If it fails:** if thumbnails visibly pop in on revisits, use 96 MB and re-check.

#### 4.4 Gate: after-use memory still high

**Run only if** N2 fails after 4.3. Take a breakdown and stop and ask with it; don't guess further flags.

```bash
p=$(pgrep -f 'wayfinder/lib/app' | head -1)
grep -E '^(Rss|Pss|Pss_Anon|Pss_File)' /proc/$p/smaps_rollup
jcmd $p GC.heap_info; jcmd $p VM.metaspace summary; jcmd $p System.trim_native_heap
```

(`jcmd` comes from the system JDK in `/usr/bin`; it works against the bundled JBR 25.)

#### 4.5 Measure CPU rendering (Q5)

No code change. The user runs, on the installed build:

```bash
_JAVA_AWT_WM_NONREPARENTING=1 JAVA_TOOL_OPTIONS=-Dskiko.renderApi=SOFTWARE_FAST ~/.local/opt/wayfinder/bin/wayfinder
```

then the in-app benchmark 3 times, and `grep VmRSS` after 60 s idle. Record score, the worst motion row and RSS in §7, and report to the user. Q5 decides whether anything follows (by default nothing).

#### Phase 4 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 4.1 | PSS and `SETTLE_S` in `bench.sh`; baseline | `packaging/bench.sh` | – | |
| 4.2 | JVM memory flags | `app/build.gradle.kts` | – | |
| 4.3 | Thumbnail cache 64 MB | `ui/ThumbnailLoader.kt` | Q4 | |
| 4.4 | After-use breakdown, then ask | – | N2 fails | |
| 4.5 | CPU rendering measured | – | – | |

---

### Phase 5: first use

The approach: measure first use per action on the installed build, make the training run do what users do first, then add warm-ups only where measurements still show a cost.

#### 5.1 A first-use bench

**Goal:** for each action of the training script, the longest UI-thread event in a fresh process, on the installed build.

**Files:** `ui/Training.kt` (named steps; full file in 5.2), new `packaging/bench-firstuse.sh`.

**How it works:** with `-Dwayfinder.trace=true`, `Trace.timeUiThread` already prints `trace: slow ui event <ms>ms at <uptime>` for every UI event over 16 ms. The training script (5.2) prints `trace: step <name> #1 <uptime>` before each step. The script runs the installed app in training mode (which closes itself at the end), assigns each slow event to the step before it, and prints the worst per step, as the median of `RUNS` fresh launches.

**Do:** create `packaging/bench-firstuse.sh` and `chmod +x` it:

```bash
#!/usr/bin/env bash
# First-use costs: runs the startup training script in fresh processes of the installed build, with tracing,
# and prints for each step the longest UI-thread event (median of RUNS launches). Steps under 16 ms show 0.
# Usage: packaging/bench-firstuse.sh       RUNS=<n> (default 3), WAYFINDER_BIN=<launcher> (default: installed)
# Uses throwaway settings and a throwaway folder; reads (never writes) your Home folder for the sidebar tree.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
bin="${WAYFINDER_BIN:-$HOME/.local/opt/wayfinder/bin/wayfinder}"
runs="${RUNS:-3}"
[ -x "$bin" ] || { echo "Not found: $bin (run packaging/install.sh)"; exit 1; }

work="$(mktemp -d /tmp/wayfinder-firstuse.XXXXXX)"
trap 'rm -rf "$work"' EXIT
tree="$work/files"
mkdir -p "$tree/Folder one" "$tree/Folder two"
for i in 1 2 3 4 5 6; do cp "$here/wayfinder.png" "$tree/Picture $i.png"; done
for i in $(seq 1 300); do : > "$tree/File $i.txt"; done

for run in $(seq 1 "$runs"); do
  rm -rf "$work/config" "$work/cache" "$work/data"
  opts="-Dwayfinder.training=true -Dwayfinder.trace=true -Dwayfinder.configDir=$work/config -Dwayfinder.cacheDir=$work/cache -Dwayfinder.dataDir=$work/data"
  _JAVA_AWT_WM_NONREPARENTING=1 JAVA_TOOL_OPTIONS="$opts" timeout 180 "$bin" "$tree" >"$work/log.$run" 2>&1 || true
  awk '
    /^trace: step / { s = $0; sub(/^trace: step /, "", s); sub(/ #[0-9]+ [0-9]+$/, "", s); step = s
                      if (!(step in worst)) { worst[step] = 0; order[++n] = step }; next }
    /^trace: slow ui event / && step != "" { ms = $5; sub(/ms$/, "", ms); if (ms + 0 > worst[step]) worst[step] = ms + 0 }
    END { for (i = 1; i <= n; i++) printf "%s\t%d\n", order[i], worst[order[i]] }' "$work/log.$run" >>"$work/all"
done

echo "== first use, worst UI event per step (ms), median of $runs, $bin"
awk -F'\t' '{ if (!($1 in seen)) { seen[$1] = 1; order[++n] = $1 }; v[$1] = v[$1] " " $2 }
  END { for (i = 1; i <= n; i++) { k = order[i]; m = split(v[k], a, " "); asort(a); printf "%-28s %5d\n", k, a[int((m + 1) / 2)] } }' "$work/all"
```

**Verify:** after 5.2, `packaging/install.sh --release` then `packaging/bench-firstuse.sh`. Record the baseline in §7, at least: `file menu`, `tree expand` (the first one), `navigate folder`.

**Pass:** the script prints one line per step and the window closes by itself each run.

**If it fails:** if no `trace: step` lines appear, check that `-Dwayfinder.trace=true` reaches the JVM (`JAVA_TOOL_OPTIONS` is printed as "Picked up …" at the top of the log).

**Known bias:** the bench measures exactly the trained paths. Untrained actions are covered only by the hand check (§7) and by 5.5, which runs without an AOT cache.

#### 5.2 Training does what users do first (Q8)

**Goal:** the AOT cache records classes, linked lambdas and method profiles for context menus, visible tree expansion, scrolling and common dialogs.

**Files:** `ui/Training.kt` (replace the whole file), `ui/AppBenchmark.kt` (one more hook), `ui/AppRoot.kt` (set the hook), `packaging/install.sh` (300 files).

**Do**
1. `AppBenchmark.kt`, `BenchmarkTargets`: add

```kotlin
    /** The window's context menu, so the training can open the main menus. Set by AppRoot. */
    @Volatile var menu: MenuController? = null
```

2. `AppRoot.kt`, after `val menu = remember { MenuController() }` (~line 266):

```kotlin
    DisposableEffect(menu) {
        BenchmarkTargets.menu = menu
        onDispose { if (BenchmarkTargets.menu === menu) BenchmarkTargets.menu = null }
    }
```

3. `install.sh`, in `build_aot_cache`, after `echo "Wayfinder" > "$tree/Notes.txt"`, add:

```bash
  # Enough files to scroll, so the training records the list and grid scrolling code.
  for i in $(seq 1 300); do : > "$tree/File $i.txt"; done
```

4. Replace `Training.kt` with:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import com.droid.wayfinder.data.NewItemKind
import com.droid.wayfinder.data.ViewMode
import com.droid.wayfinder.platform.Trace
import kotlinx.coroutines.delay

// ── Control Panel ──────────────────────────────────────────────────────────
/** Pause after each step, so its frames, animations and background work finish before the next. */
private const val STEP_MS = 350L

/** Where the training opens menus, in window pixels: inside the file list on any window size. */
private val MENU_AT = Offset(420f, 320f)

/** Frames scrolled per view, half down and half back up, and pixels per frame. */
private const val SCROLL_FRAMES = 40
private const val SCROLL_PX = 60f

/**
 * Visits what is used most, and first, so the JVM's AOT cache records it. Run by packaging/install.sh
 * (`-Dwayfinder.training=true`) with throwaway settings and a throwaway folder of 300 files, and by
 * packaging/bench-firstuse.sh, which times each named step. Only reads: no dialog here is ever confirmed.
 */
internal suspend fun runAotTraining(vm: BrowserViewModel) {
    suspend fun step(name: String, action: suspend () -> Unit) {
        Trace.count("step $name")
        action()
        delay(STEP_MS)
    }

    suspend fun scroll(by: suspend (Float) -> Float) {
        repeat(SCROLL_FRAMES) { i ->
            withFrameNanos { }
            by(if (i < SCROLL_FRAMES / 2) SCROLL_PX else -SCROLL_PX)
        }
    }

    delay(1_000)
    // VIEWS AND SCROLLING
    for (mode in listOf(ViewMode.Details, ViewMode.List, ViewMode.Columns, ViewMode.Grid)) step("view $mode") { vm.setViewMode(mode) }
    step("scroll grid") { BenchmarkTargets.grid?.let { grid -> scroll { grid.scrollBy(it) } } }
    step("view Details again") { vm.setViewMode(ViewMode.Details) }
    step("scroll details") { BenchmarkTargets.list?.let { list -> scroll { list.scrollBy(it) } } }
    repeat(3) { step("move focus") { vm.moveFocus(1) } }
    // PREVIEW, QUICK LOOK, PALETTE, SETTINGS, SEARCH, PANES
    step("preview on") { vm.togglePreview() }
    step("quick look") { vm.toggleQuickLook() }
    repeat(3) { step("quick look next") { vm.quickLookMove(1) } }
    step("quick look close") { vm.closeQuickLook() }
    step("preview off") { vm.togglePreview() }
    step("palette") { vm.openPalette() }
    step("palette close") { vm.closePalette() }
    step("settings") { vm.showSettings() }
    step("settings close") { vm.closeSettings() }
    step("search") { vm.setQuery("a") }
    step("search clear") { vm.setQuery("") }
    step("dual pane") { vm.toggleDualPane() }
    step("single pane") { vm.toggleDualPane() }
    step("select all") { vm.selectAll() }
    step("clear selection") { vm.clearSelection() }
    // MENUS (opened and closed; no item is ever chosen)
    val menu = BenchmarkTargets.menu
    val file = vm.state.value.active.entries.firstOrNull { !it.isDir }
    val home = vm.state.value.roots.firstOrNull()?.path // loadRoots adds Home first
    if (menu != null && file != null) {
        step("file menu") { menu.show(MENU_AT, fileMenu(vm, vm.state.value, file)) }
        step("file menu close") { menu.dismiss() }
        step("background menu") { menu.show(MENU_AT, backgroundMenu(vm, vm.state.value)) }
        step("background menu close") { menu.dismiss() }
    }
    if (menu != null && home != null) {
        step("sidebar menu") { menu.show(MENU_AT, sidebarMenu(vm, vm.state.value, home, home in vm.state.value.pins)) }
        step("sidebar menu close") { menu.dismiss() }
    }
    // TREE: Home expanded and collapsed twice, with the click's animation (an even count leaves it as it was)
    val toggleTree = BenchmarkTargets.treeToggle
    if (toggleTree != null && home != null) {
        repeat(2) {
            step("tree expand") { toggleTree(home) }
            step("tree collapse") { toggleTree(home) }
        }
    }
    // FOLDERS AND TABS
    vm.state.value.active.entries.firstOrNull { it.isDir }?.let { folder ->
        step("navigate folder") { vm.navigate(folder.path) }
        step("back") { vm.back() }
    }
    step("new tab") { vm.newTab() }
    step("close tab") { vm.closeTab(vm.state.value.activeId) }
    repeat(12) { step("move focus") { vm.moveFocus(1) } }
    // DIALOGS (shown and dismissed; never confirmed)
    if (file == null) return
    step("rename dialog") { vm.showDialog(Dialog.Rename(file.path, file.name)) }
    step("rename dialog close") { vm.dismissDialog() }
    step("new folder dialog") { vm.showDialog(Dialog.NewItem(NewItemKind.Folder)) }
    step("new folder dialog close") { vm.dismissDialog() }
    // Properties and Open With only read (`gio info`, `gio mime`): no app is launched, no default written.
    step("clear selection") { vm.clearSelection() }
    step("move focus") { vm.moveFocus(1) }
    step("properties") { vm.showProperties() }
    step("properties close") { vm.dismissDialog() }
    step("open with") { vm.showOpenWith(file.path) }
    step("open with close") { vm.dismissDialog() }
}
```

**Notes for the implementer**
- `Trace.count` numbers repeated names (`move focus #1`, `#2`, …); the bench script strips the number and keeps the worst per name. That's intended.
- The old training toggled a folder from the file list in the tree; that row isn't visible, so it trained nothing. It's replaced by the Home toggle.
- `Dialog.Delete` is deliberately not in the training: a mistake there could delete a file.
- If `Dialog.NewItem`'s constructor differs from `NewItem(kind: NewItemKind)` ([AppState.kt:46](../app/src/main/kotlin/com/droid/wayfinder/ui/AppState.kt#L46)), match it.

**Don't:** move the pointer (`java.awt.Robot`) during training; confirm any dialog; add steps that write outside the training folder.

**Verify:** `./gradlew :app:build`; `packaging/install.sh --release` (no "FAILED"); `packaging/bench-firstuse.sh`; `packaging/bench.sh wayfinder` (N8).

**Pass:** N7 improves against 5.1's baseline. If all three N7 actions are ≤ 30 ms, skip 5.3 and 5.4.

**If it fails:** if the training window doesn't close within 120 s (install.sh's timeout), a step is waiting forever; check `$app/aot-training.log` and stop and ask.

#### 5.3 Gate: menu icons built off the UI thread

**Run only if** `file menu` or `background menu` is still > 30 ms after 5.2.

**Files:** `ui/ContextMenus.kt`, `Main.kt`.

**Do**
1. `ContextMenus.kt`, after `val LocalMenu = …`:

```kotlin
/**
 * Builds the icons of the file, background and sidebar menus once, off the UI thread, so the first right-click
 * doesn't. Reading an icon builds and caches its ImageVector. The menu builders themselves aren't called: they
 * start background work (Open With and template lookups).
 */
internal fun warmMenuIcons() {
    listOf(
        Icons.AutoMirrored.Outlined.ArrowBack, Icons.AutoMirrored.Outlined.ArrowForward, Icons.AutoMirrored.Outlined.DriveFileMove,
        Icons.AutoMirrored.Outlined.NoteAdd, Icons.AutoMirrored.Outlined.OpenInNew, Icons.AutoMirrored.Outlined.Redo,
        Icons.AutoMirrored.Outlined.Undo, Icons.AutoMirrored.Outlined.ViewList, Icons.Outlined.Add, Icons.Outlined.AppRegistration,
        Icons.Outlined.Archive, Icons.Outlined.Close, Icons.Outlined.Code, Icons.Outlined.ContentCopy, Icons.Outlined.ContentCut,
        Icons.Outlined.ContentPaste, Icons.Outlined.CopyAll, Icons.Outlined.CreateNewFolder, Icons.Outlined.Delete,
        Icons.Outlined.DeleteForever, Icons.Outlined.Description, Icons.Outlined.DriveFileRenameOutline, Icons.Outlined.Edit,
        Icons.Outlined.Eject, Icons.Outlined.FileOpen, Icons.Outlined.FindInPage, Icons.Outlined.FolderOpen, Icons.Outlined.FolderZip,
        Icons.Outlined.GridView, Icons.Outlined.Info, Icons.Outlined.InsertDriveFile, Icons.Outlined.Link, Icons.Outlined.Preview,
        Icons.Outlined.PushPin, Icons.Outlined.Refresh, Icons.Outlined.Restore, Icons.Outlined.SelectAll, Icons.Outlined.Settings,
        Icons.Outlined.Tab, Icons.Outlined.Terminal, Icons.Outlined.Unarchive, Icons.Outlined.VerticalSplit, Icons.Outlined.ViewColumn,
        Icons.Outlined.VisibilityOff, Icons.Outlined.Web,
    )
}
```

   The list came from `sed -n 827,1153p ui/ContextMenus.kt | grep -oE "Icons\.(Outlined|Filled|AutoMirrored\.(Outlined|Filled))\.[A-Za-z0-9]+" | sort -u`. Re-run it; if the output differs, use the new output. Every icon is already imported in `ContextMenus.kt`; if one isn't, add its import.

2. `Main.kt`, in the `LaunchedEffect(vm)` that calls `vm.startBackgroundWork()`, directly after that call:

```kotlin
            launch(Dispatchers.Default) { warmMenuIcons() }
```

   Imports: `kotlinx.coroutines.Dispatchers`, `kotlinx.coroutines.launch`, `com.droid.wayfinder.ui.warmMenuIcons`.

**Verify / Pass:** install, `bench-firstuse.sh`. Keep the step only if `file menu` improves by ≥ 5 ms (median) and N8 holds; otherwise delete both changes.

#### 5.4 Gate: a one-frame warm-up of the menu card

**Run only if** the first menu is still > 30 ms after 5.3. This is plan 1's S14.3 (show a menu card and two rows for one frame at alpha 1/255). It needs a design decision about where the invisible card is composed, so **stop and ask** with the numbers instead of implementing it.

#### 5.5 Experiment: lambdas as classes (Q9)

**Goal:** check whether compiling Kotlin lambdas to classes cuts first use **outside** the trained paths (the AOT cache already covers trained lambdas).

**Files:** `app/build.gradle.kts`.

**Do:** change `kotlin { jvmToolchain(25) }` to:

```kotlin
kotlin {
    jvmToolchain(25)
    // Lambdas as compiled classes instead of classes spun at run time (invokedynamic): cheaper first use of code
    // the AOT training didn't visit. Measured in docs/smooth-motion-plan-2.md, step 5.5.
    compilerOptions { freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class") }
}
```

**Verify:** measure **without** an AOT cache, because that's what untrained paths look like:
- before the change: `./gradlew :app:createReleaseDistributable`, then `WAYFINDER_BIN=app/build/compose/binaries/main-release/app/wayfinder/bin/wayfinder packaging/bench-firstuse.sh` and the same `WAYFINDER_BIN` with `packaging/bench.sh wayfinder`;
- after the change: the same two commands.

**Pass (keep it) when** the median over all steps drops by ≥ 10 %, or `file menu` and `tree expand` each drop by ≥ 5 ms, **and** fresh RSS (M7) rises by ≤ 5 MB **and** the installed build (with AOT) is no worse on N7 and N8. Otherwise revert the change.

#### Phase 5 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 5.1 | First-use bench | `packaging/bench-firstuse.sh` | – | |
| 5.2 | Training covers menus, tree, scrolling, dialogs | `ui/Training.kt`, `ui/AppBenchmark.kt`, `ui/AppRoot.kt`, `packaging/install.sh` | Q8 | |
| 5.3 | Menu icons off the UI thread | `ui/ContextMenus.kt`, `Main.kt` | menu > 30 ms | |
| 5.4 | Menu card warm-up: ask | – | menu > 30 ms after 5.3 | |
| 5.5 | Lambdas as classes | `app/build.gradle.kts` | Q9 | |

---

### Phase 6: finish

1. Re-run, on the installed `--release` build: `packaging/bench.sh wayfinder` (default and `SETTLE_S=60`), `packaging/bench-firstuse.sh`, the in-app benchmark 3 times, N2 by hand. Fill in the "Final" row of §7.
2. Report N1–N8 to the user target by target, met or not, with the numbers.
3. In `docs/smooth-motion-plan.md`, under "What is still open", add one line at the top: `Items 1–4 are handled in [smooth-motion-plan-2.md](smooth-motion-plan-2.md).` Change nothing else there.
4. `./gradlew :app:build` one last time.

| Step | What | Status |
|---|---|---|
| 6.1 | Final measurements | |
| 6.2 | Report to the user | |
| 6.3 | Pointer in plan 1 | |
| 6.4 | Final build | |

---

## 6. Hand check after each phase (the user)

On the installed app (`packaging/install.sh`, or `--release` from Phase 4 on):
- right-click a file, the background and a sidebar folder; open a submenu;
- expand and collapse Home and one subfolder in the sidebar, several times;
- scroll a large folder in Details and Grid, gently and fast; hold the arrow keys;
- open Settings → Benchmark, run it, save the result as JSON and as an image;
- leave the app idle for 60 s and check CPU is at 0 in a task manager.

---

## 7. Tracker

Fill in from the commands named in §4. "–" = not measured in that run.

| Run | N1 RSS 60 s | N3 PSS 60 s | N4 idle CPU | N5 score / worst row missed/s | N6 tree: missed/s, worst | N7 file menu / tree expand / navigate | N8 M1 / first content | N2 after use |
|---|---|---|---|---|---|---|---|---|
| Dolphin | | | | – | – | – | | – |
| Baseline (after Phase 3, before 4.2) | | | | | | | | |
| After 4.2 flags | | | | | | – | | |
| After 4.3 cache | | | | | | – | | |
| After 5.2 training | | | | | | | | |
| After 5.3 icons (if run) | | | | | | | | |
| After 5.5 lambdas | | | | | | | | |
| Final | | | | | | | | |
| CPU rendering (4.5) | – | – | – | | | – | – | |

**Checklist:** [ ] 1.1 · [ ] 1.2 · [ ] 1.3 · [ ] 1.4 · [ ] 2.1 · [ ] 2.2 · [ ] 3.1 · [ ] 3.2 · [ ] 3.3 (gate) · [ ] 4.1 · [ ] 4.2 · [ ] 4.3 · [ ] 4.4 (gate) · [ ] 4.5 · [ ] 5.1 · [ ] 5.2 · [ ] 5.3 (gate) · [ ] 5.4 (gate: ask) · [ ] 5.5 · [ ] 6

---

## 8. Suggested commit messages (the user commits)

| Phases | Message |
|---|---|
| 1 | `Own save dialog for benchmark results; fix crash on save` |
| 2 | `Benchmark result modal in Material 3: score ring, grades, bars` |
| 3 | `Benchmark the sidebar tree; tree rows skip unchanged recomposition` |
| 4 | `Memory: smaller heap, idle trim, compact headers, 64 MB thumbnail cache; PSS in bench.sh` |
| 5 | `First use: timed training steps, menus/tree/scroll in AOT training` (plus `…, lambdas as classes` if 5.5 is kept) |

---

## 9. Review log

The draft was checked three times before saving. Each round lists what it found and what changed.

### Round 1: will it compile, and are the APIs right?
1. `supportingText = …?.let { { Text(it) } }` would make a plain lambda, not a composable one. Changed to the `if (hint != null) ({ Text(hint) }) else null` form that `Sidebar.kt` already uses.
2. `listFiles { … }` with a lambda is ambiguous between `FileFilter` and `FilenameFilter`. Made it an explicit `FileFilter`.
3. A NUL character in the name would make `toPath()` throw `InvalidPathException` (unchecked) inside `resolve`, a crash on Save. `nameProblem` now rejects it, and Save is disabled while `nameProblem` is non-null.
4. `Training.step` gets a name parameter, so every existing call had to change. The whole file is given instead of a diff.
5. `measureFrames` gets a `durationMs` parameter with the old value as default, placed first so trailing-lambda callers still compile.
6. `AppBenchmarkTest` asserted 7 scenarios and frames for all rows after the third. Updated for 8 rows, with the tree row carrying a note in a test without a sidebar.
7. `FrameSummary`'s constructor order is spelled out for the new dialog test.
8. **Correction found while checking `revealFraction`:** the first draft moved the reveal group lookup into the row's lambdas. With strong skipping, Compose remembers lambdas by what they capture, so a collapsing row's modifier would never be replaced and its animation would not start. Step 3.2 now keeps the lookup in composition and says why.
9. Material 3 parameter names (`gapSize`, `drawStopIndicator`, `progress: () -> Float`) were given fallbacks or a stop rule.

### Round 2: what would break at run time or for the user?
1. **Stale hooks.** `BenchmarkTargets` is a global. A hook set with `SideEffect` would keep a closed window's view model alive (memory) and could be called by the next benchmark or test. All new hooks use `DisposableEffect` and clear themselves only if they're still the current one.
2. **Hanging disk.** Pinned folders can be GVfs FUSE paths that hang on `stat`. Places, listing, checks and the write all run on `Dispatchers.IO`; nothing in the dialog stats on the UI thread.
3. **Home not visible.** If the sidebar is scrolled, expanding Home composes nothing and measures nothing. Added the scroll hook; the benchmark also restores Home's expanded state in `finally`.
4. **No cold tree row in the benchmark.** The first draft had "first time" and "again" rows. `revealInTree` expands Home at start whenever the start folder is under Home, so a "first time" row would usually measure a warm expansion under a cold label. Merged into one warm row (N6); the cold first expansion is the `tree expand` step of the first-use bench, which starts in `/tmp`.
5. **Tests that don't wait for IO.** The Compose test rule waits for frames, not for `Dispatchers.IO`. The dialog tests now `waitUntil` the listing or the file is there before acting.
6. **Side effects in menu builders.** `fileMenu` starts Open With lookups and `backgroundMenu` starts template scans. Fine in training (real usage does the same), but not in an off-thread warm-up at every start, so 5.3 lists the icons instead of calling the builders.
7. **Smoothness against memory.** A 16 MB start heap means more young collections while scrolling. 4.2 gates on N5 with a fallback ladder (`-Xms48m`, then no `-Xms`).
8. **Idle CPU.** The periodic G1 collection and native trim wake up while idle. They're limited by N4 with a fallback (longer intervals, then no periodic GC).
9. **AOT and flags.** `UseCompactObjectHeaders` must match between cache creation and use. Because the flags live in `wayfinder.cfg`, `install.sh` creates the cache with them; 4.2's "If it fails" covers a creation failure.
10. `bench.sh dolphin` refuses while the Dolphin daemon runs; 4.1 says how to quit it.
11. **Measurement on the wrong build.** The user's first-use numbers came from builds without an AOT cache. N7 is defined on the installed `--release` build, and 5.5 uses the no-AOT build on purpose.
12. `Dialog.Delete` was considered for training and left out: one wrong call would delete a file.
13. Duplicate places (Home pinned) are removed with `distinct()`.

### Round 3: is it ready for a cheaper model, and does it go far enough on first use and memory?
1. Every step names its files, gives complete code or an exact replacement, and has Verify, Pass and If-it-fails. Each phase ends with a status table.
2. Gated steps (3.3, 4.4, 5.3, 5.4) state their condition as a number from §4, so the implementer never decides alone whether to run them.
3. **Simpler where possible:** the save dialog has no file list, no "New folder" and no hidden toggle; it reuses `naturalCompare` and the app's pins. The JSON button stays a single-statement inline handler, as `clean_monolith.md` requires.
4. **Measured and dropped:** `MALLOC_ARENA_MAX` (−7 MB, needs launcher plumbing), SerialGC (−5 MB, pause risk), C1-only (slower everywhere), `-Xmx` (no gain).
5. **First use, as far as measurement supports it:** named, timed training steps; training that covers menus, the visible tree, scrolling and dialogs; icon warm-up and lambda classes as measured experiments; GPU warm-up only after asking. Rejected: lowering JIT thresholds (more compiled code and memory, gain unclear while AOT method profiles already start compilation earlier).
6. **Memory, honestly:** the plan says plainly that 130 MB isn't reachable on the JVM with Skia, gives the measured breakdown and the realistic floors, adds PSS so the comparison with Dolphin is fair, and leaves CPU rendering (the only route below ≈ 300 MB) to the user's decision.
7. Phase order was changed: memory flags (Phase 4) now come before first-use work (Phase 5), because the AOT cache depends on the flags.
8. Plan 1 gets a one-line pointer, nothing more (surgical).
9. **Keyboard paths** (`CONTRIBUTING.md`): the save dialog works fully from the keyboard (Tab, Enter, Esc, Alt+Up, typed paths). These keys apply only inside the dialog, so the F1 sheet and the palette, which list global shortcuts, don't change.
10. **Targets that can be met:** N1 (≤ 330 MB) sits between the measured 304–331 MB; 4.2 says what to do between 330 and 360 MB instead of leaving it to judgement.
11. `hardcut.md` added to the reading list; the plan keeps no old path (the AWT dialog and the old layout are deleted in the step that replaces them).
