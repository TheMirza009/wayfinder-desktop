# Plan 2: own save dialog, result modal, sidebar stutter, first use and memory

Status: written and reviewed in three rounds on 2026-12-18. Updated the same day with the user's answers (§3), with the update reviewed in round 4 and the second round of answers in round 5 (log in §9). No questions are open. Nothing is implemented yet.

This plan follows [smooth-motion-plan.md](smooth-motion-plan.md) ("plan 1"). It covers items 1–4 of plan 1's "What is still open" list (F1 crash, F2 save dialog, F3 result modal, F4 sidebar stutter), and adds two goals the user set on 2026-12-18:
- **First use:** reduce the cost of doing something for the first time after start (first menu, first tree expand, first folder change) as far as possible.
- **Memory:** find out whether Dolphin's memory floor can be matched, and cut what can be cut, **without making Wayfinder slower in use** (Q4). A Lower memory mode, opt-in, goes further (Q5).

Plan 1's items 5–13 (S6 prefetch, S7 tests, rest of S8, S10, S11, S13, S15, S16, S0, research) stay in plan 1 and are out of scope here.

Line numbers refer to the working tree of 2026-12-18 (commit `7a9896d` plus uncommitted changes). If a line has moved, search for the function named next to it.

---

## 0. For the implementer

**Read first:** `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/claude.md`, `docs/workflows/clean_monolith.md` (for every composable you touch), `docs/workflows/class_refactor.md` (for every class or object you touch) and `docs/workflows/hardcut.md` (no fallback or compatibility code; the measurement ladders in "If it fails" are choices between settings, not fallbacks kept in the code).

**Rules**
- **Order:** do the phases in order (1 → 7) and the steps inside a phase in order. A step marked **Gate** runs only when its condition holds.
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
- a measurement contradicts this plan's numbers by more than 25 % (for example a fresh RSS above 450 MB after Phase 4);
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
- **Heap sizing and native trimming are the big wins** (V0 → V6: about −100 to −145 MB). Without `-Xms16m` the heap starts at 248 MB and stays large until a collection shrinks it (F1). With longer trim and GC intervals (F2), more memory is still held at the moment of reading than with short ones (V6).
- **What Phase 4 does with this (Q4: no cost while in use):** no `-Xms16m` and no timers. Both cost work while the user is working. Instead, the same collection and trim run once when every Wayfinder window loses focus, and a trim runs after 30 s without input (4.3). The memory comes back without touching the user's interaction.
- **Not worth it:** `MALLOC_ARENA_MAX=2` (−7 MB, and it needs an environment variable in every launcher), SerialGC (−5 MB, and long full-collection pauses would hurt smoothness), C1-only (−18 MB, slower code everywhere). `-Xmx` changes nothing measurable.
- **CPU rendering removes Mesa entirely** (no `libLLVM`/`libgallium` mapped): −120 MB RSS. Whether it can keep 60 fps on this machine is measured in step 5.4. It becomes the opt-in Lower memory mode (Q5).

### 1.3 The floor, and whether Dolphin's can be matched

Where the ≈ 300 MB of the best GPU run (V2/V8) goes:

| Part | ≈ RSS | Can it go? |
|---|---|---|
| Mesa + LLVM, mapped by the OpenGL driver | 110–120 MB (file-backed, shared with other GL apps) | Only with CPU rendering |
| `libjvm`, Skiko, fonts, other libraries | 40–50 MB (file-backed) | No |
| Class metadata: metaspace, class space, symbols | ≈ 60 MB | No (the AOT cache maps part of it from a file instead) |
| JIT code cache | ≈ 15 MB | No (C1-only saves a few MB at a large speed cost) |
| Java heap (live data ≈ 18–30 MB) | 20–60 MB | Near the floor after a collection with Phase 4's ratios |
| G1 structures, thread stacks, Skia and AWT native memory | ≈ 30–60 MB | Partly (trimming) |

**Answer:** Dolphin's ≈ 130 MB is **not reachable** with a JVM and Skia. The JVM's class metadata, code and minimum heap alone are ≈ 100–130 MB before anything is drawn. Realistic floors:
- **GPU rendering (the default):**
  - ≈ 310–330 MB RSS once memory has been returned (window unfocused);
  - a few tens of MB more while focused and fresh, because no collection runs while the user might be working (Q4);
  - ≈ 550 MB after heavy use and a focus loss, instead of 709 MB.

  These are targets N1, N1b and N2. Up to 160 MB of the after-use figure is the thumbnail cache, which stays (Q4). Lower memory mode cuts it to 32 MB.
- **CPU rendering, the opt-in Lower memory mode: ≈ 185–220 MB RSS** (N10).
- **RSS overstates both apps.** RSS counts shared libraries in full. A fair comparison uses PSS (each shared page divided among the processes using it). Phase 4 adds PSS to `bench.sh` so both apps are compared the same way.

GraalVM native image would remove most class metadata and JIT memory, but `performance-plan.md` rejected it as high risk (reflection in Compose, AWT, smbj, BouncyCastle and PDFBox). It stays out of scope.

---

## 2. Causes found by reading the code

### 2.1 F1 coroutine crash
`BenchmarkResultDialog` ([BenchmarkUi.kt:126-137](../app/src/main/kotlin/com/droid/wayfinder/ui/benchmark/BenchmarkUi.kt#L126-L137)) launches on `rememberCoroutineScope()`, whose dispatcher is Compose's `FlushCoroutineDispatcher`. `saveBytes` ([BenchmarkUi.kt:212](../app/src/main/kotlin/com/droid/wayfinder/ui/benchmark/BenchmarkUi.kt#L212)) then shows a **modal** `java.awt.FileDialog` (`isVisible = true`). A modal dialog runs a nested AWT event loop inside Compose's flush, so Compose is re-entered while it is in the middle of dispatching the click. This matches the reported stack (`handlePressInteractionRelease`, `FlushCoroutineDispatcher`). A second fault: `layer.toImageBitmap()` runs on `Dispatchers.Default`, while the layer is recorded on the UI thread.

Phase 1 removes both: no modal AWT dialog (Wayfinder's own dialog instead), and the layer is read on the UI thread. No stack trace was captured, so the user confirms the fix by hand (step 1.4).

### 2.2 F4 sidebar Home stutter
- The listing for a tree expansion already runs on `Dispatchers.IO` ([BrowserViewModel.kt:2309-2346](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/BrowserViewModel.kt#L2309-L2346)), so that suspect from plan 1 is cleared.
- `TreeItem` takes the whole `AppState` ([Sidebar.kt:588](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/Sidebar.kt#L588)). Every state change (loading flag on, listing in, index updated) recomposes every visible tree row, not just the new ones.
- On the UI thread, the `_state.update` that stores the children also runs `directoryIndex.withChildDirectories`, which copies a `LinkedHashMap` of up to 8,000 entries ([DirectoryIndex.kt:140-196](../app/src/main/kotlin/com/droid/wayfinder/data/fs/DirectoryIndex.kt#L140-L196)).
- First attempts are worst: the rows' code runs for the first time (interpreted, classes loading), and the training run never expands a tree row that is visible. It toggles a folder from the file list, which is not shown in the tree ([Training.kt:307-310](../app/src/main/kotlin/com/droid/wayfinder/ui/benchmark/Training.kt#L307-L310)).
- The in-app benchmark has no tree scenario, so none of this is measured.
- At start, `revealInTree` ([BrowserViewModel.kt:284](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/BrowserViewModel.kt#L284)) expands the tree down to the start folder. When that folder is under Home, Home is already expanded and its children are listed. So a benchmark run (always after start) can't see the cold first expansion; the first-use bench (6.1), which starts in `/tmp`, does.

### 2.3 First-use costs
- **The user's runs had no AOT cache.** `:app:run` and the `build/compose/binaries` launchers never get one; only `packaging/install.sh` makes `wayfinder.aot`. Every first-use number must come from an installed build.
- The AOT cache (JDK 25: class loading and linking, JEP 483; method profiles, JEP 515) only helps code that the training run executed. Training today opens no context menu, scrolls nothing (its folder has 10 files), expands no visible tree row, and opens few dialogs.
- **There is no first-use measurement.** `Trace.timeUiThread` already logs every UI event over 16 ms when `-Dwayfinder.trace=true`, but nothing ties those events to actions.
- Menu icons (`ImageVector`s) are built the first time a menu lists them: 45 distinct icons across the file, background and sidebar menus.

---

## 3. Decisions and open questions

### 3.1 The user's answers (2026-12-18)

| # | Question | Decision | Where |
|---|---|---|---|
| Q1 | Which places should the save dialog offer as chips? | Default kept: Home, then the sidebar's pinned folders (`AppState.pins`) that are local folders | 1.3 |
| Q2 | "New folder" in the save dialog? | **Yes.** The dialog had no way to make a folder (a typed path into a missing folder is refused). A New folder icon button at the end of the path row, plus Ctrl+Shift+N, the shortcut the app already uses | 1.1, 1.2 |
| Q3 | Save dialog text in `strings.xml`? | **No localisation for now:** hard-coded English. The one exception is the new Settings section's name, because its neighbours' names come from `strings.xml` (5.3) | 1.2, 5.3 |
| Q4 | Smaller thumbnail memory cache (64 MB)? | **No. Performance must not be compromised.** This rule now applies to all of Phase 4: the cache stays at 160 MB, and `-Xms16m` and the periodic GC and trim are dropped. Memory is returned only when nobody is using Wayfinder | Phase 4 |
| Q5 | A setting for CPU drawing? | **Yes, as Lower memory mode.** It also turns down other memory users: the thumbnail cache (32 MB) and parallel large-photo decodes (1), and it collects when idle. It goes in a new Settings section, **Performance**, together with the Animations card (and Motion style, Q11) | Phase 5 |
| Q6 | Two JVM housekeeping timers? | **Superseded by Q4:** no timers. Memory is returned on focus loss and after a quiet spell (4.3) | 4.3 |
| Q7 | Proceed on the crash diagnosis without a stack trace? | Default kept: yes. If the crash comes back after Phase 1, the user sends the trace and the implementer stops | 1.4 |
| Q8 | Wider startup training? | **Yes, but users must not wait for testing.** The wider coverage stays in `install.sh`, at a faster pace (≈ 10 s instead of today's ≈ 18 s, N9). The slow, per-step timing runs only in the developer script `bench-firstuse.sh`. Confirmed in Q12 | 6.1, 6.2 |
| Q9 | Lambdas as classes? | **Yes**, as a measured experiment | 6.5 |

### 3.2 Second round of answers (2026-12-18)

No questions are open.

| # | Question | Decision | Where |
|---|---|---|---|
| Q10 | Move the **Benchmark** card to Performance? | Default kept: no, it stays in System & About | – |
| Q11 | Where does **Motion style** go? | **Into the Animations card's "Choose animations" tile** (the expanding part), at the top, above the per-animation switches. Its own card in Appearance goes away. It shows only while Animations is on, which replaces today's greyed-out chips | 5.3 |
| Q12 | How should Q8 be read? | **Keep the gains from the install-time training, without a long wait:** same coverage at install, faster pace. N9 requires the install to take no longer than today | 6.2 |
| Q13 | Should Lower memory mode turn animations off? | Default kept: no | – |

---

## 4. Targets

| # | Measure | How | Now | Target |
|---|---|---|---|---|
| N1 | RSS, fresh, window focused, 60 s after launch, `~/Downloads` | `SETTLE_S=60 packaging/bench.sh wayfinder` (median of 5), installed `--release` build | 376–456 MB (§1.2, release without AOT; the real baseline comes from 4.1) | ≥ 30 MB below the 4.1 baseline (the quiet trim; no collection while focused, Q4) |
| N1b | RSS, fresh, focus moved away 10 s after the window appears, read 60 s later | `BLUR=1 SETTLE_S=60 packaging/bench.sh wayfinder` | – (4.1) | ≤ 330 MB |
| N2 | RSS after use: in-app benchmark, two image folders browsed in Grid, then 10 s in another window | by hand (4.3 Verify 6): `grep VmRSS /proc/<pid>/status` | 709 MB (§1.1) | ≤ 550 MB (§1.1's collection and trim gave 549 MB with the 160 MB cache kept; Q4) |
| N3 | PSS, focused and after focus loss | `bench.sh` (M8) | – (4.1) | Recorded next to Dolphin's, for a fair comparison. No pass mark |
| N4 | Idle CPU (M6) | `bench.sh` | 10 ms per 10 s (performance-plan) | ≤ baseline + 2 ms (no timers are added) |
| N5 | Benchmark score and missed frames | in-app benchmark, 3 runs, median; plus one refocus run (4.3 Verify 5) | score 100, all motion rows ≤ 0.3 missed/s | Q4, no compromise: score ≥ baseline − 2, and no row's median missed/s above the baseline median plus that row's baseline spread (max − min of its 3 runs). The refocus run meets the same bound |
| N6 | Sidebar tree, warm: expand and collapse Home three times | new benchmark row "Expand and collapse Home in the sidebar" | not measured | ≤ 0.3 missed/s; worst frame ≤ 25 ms |
| N7 | First use: worst UI event for the first file menu, first tree expand, first folder change | `packaging/bench-firstuse.sh` (step 6.1), installed `--release` build, median of 3 | menu 110–165 ms, folder 40–109 ms (plan 1, without AOT) | each ≤ 30 ms |
| N8 | Startup unchanged | `packaging/bench.sh wayfinder`: M1 and the "first content frame" trace | measure in step 4.1 | M1 within +5 %; first content frame within +15 ms |
| N9 | Time the install spends on startup optimisation (training and cache) | `install.sh` prints "Startup optimisation took N s" (4.1) | – (4.1; today's training is ≈ 18 s of it) | ≤ the 4.1 baseline (Q8, Q12: keep the gains, don't make the user wait longer than today) |
| N10 | Lower memory mode: RSS after focus loss; OpenGL driver not loaded | `LOW_MEMORY=1 BLUR=1 SETTLE_S=60 packaging/bench.sh wayfinder`; `grep -c -E 'libLLVM\|libgallium' /proc/<pid>/maps` (5.4) | 185 MB (§1.2 V4, other flags) | ≤ 220 MB and 0 mappings. The benchmark score in this mode is recorded and reported, not gated (opt-in) |

---

## 5. Steps

### Phase 1: Wayfinder's own save dialog, and the crash fix

#### 1.1 Save rules in `data/`

**Goal:** the pure rules of a save: what a typed name means, which subfolders to list, making a folder (Q2), and the write.

**Files:** new `app/src/main/kotlin/com/droid/wayfinder/data/benchmark/SaveTarget.kt`; new `app/src/test/kotlin/com/droid/wayfinder/data/benchmark/SaveTargetTest.kt`.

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

    /** Makes the folder [target] (Q2). Returns why it couldn't, or null when it did. Reads the disk: off the UI thread. */
    fun createFolder(target: File): String? {
        val parent = target.parentFile
        val problem = when {
            parent == null || !parent.isDirectory -> "That folder doesn't exist"
            target.exists() -> "“${target.name}” already exists"
            !parent.canWrite() -> "You can't make a folder here"
            else -> null
        }
        if (problem != null) return problem
        return if (target.mkdir()) null else "Couldn't make “${target.name}”"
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
import org.junit.Assert.assertTrue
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

    @Test fun makesAFolderOnce() {
        val target = File(tmp.root, "New folder")
        assertNull(SaveTarget.createFolder(target))
        assertTrue(target.isDirectory)
        assertNotNull(SaveTarget.createFolder(target))
        assertNotNull(SaveTarget.createFolder(File(tmp.root, "missing/inner")))
    }

    @Test fun listsVisibleSubfoldersInNaturalOrder() {
        val folder = tmp.newFolder("base")
        listOf("a10", "a2", ".hidden", "B").forEach { File(folder, it).mkdir() }
        File(folder, "file.txt").createNewFile()
        assertEquals(listOf("a2", "a10", "B"), SaveTarget.subfolders(folder).map { it.name })
    }
}
```

**Don't:** add file lists, hidden-folder toggles or `~` expansion (not asked for).

**Verify:** `./gradlew :app:build`.

**Pass:** `SaveTargetTest` passes. If `listsVisibleSubfoldersInNaturalOrder` fails only on the order of "B" against "a2"/"a10", check `naturalCompare` in `data/browse/Sorting.kt` and change the expected list to whatever `naturalCompare` defines (case rules belong to it, not to this step).

**If it fails:** `naturalCompare` is the top-level function in `data/browse/Sorting.kt` (same package). If its name or signature differs, stop and ask.

#### 1.2 The dialog

**Goal:** a small Material 3 dialog with:
- place chips;
- a parent-folder button, the current path and a New folder button;
- the subfolders;
- a name field;
- Cancel and Save. Save becomes **Replace** after it found an existing file.

**Files:**
- new `app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/SaveAsDialog.kt`;
- new `app/src/test/kotlin/com/droid/wayfinder/ui/dialogs/SaveAsDialogTest.kt`;
- `ui/dialogs/Dialogs.kt`: `private fun NameDialog` becomes `internal fun NameDialog`. Nothing else changes; it's the name dialog Rename already uses.

**Behaviour**
- Opens in `startFolder`, with `suggestedName` in the name field, focused, and the part before the last `.` selected.
- Clicking a chip, a subfolder or the up arrow changes the folder. **Alt+Up** also goes to the parent folder.
- The name field accepts a plain name, a relative path (`sub/x.json`) or an absolute path (`/tmp/x.json`). That's also the keyboard route to any folder.
- **New folder** (Q2):
  - The icon button at the end of the path row, or **Ctrl+Shift+N** (the app's own shortcut for it), opens Wayfinder's usual name dialog: "New folder", prefilled "New folder", with a Create button.
  - Create makes the folder in the current folder and opens it.
  - A problem (the name is taken, no permission) shows under the name field like other problems.
  - Cancel or Esc closes only the name dialog.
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
import androidx.compose.material.icons.outlined.CreateNewFolder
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
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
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
 * Wayfinder's own "Save as" dialog. The user picks a local folder (place chips, parent, subfolders, New folder) and a
 * name, and [bytes] are written there. A path typed into the name field works too. Asks before replacing a file. The
 * dialog never closes itself: [onSaved] (with the written file) or [onDismiss] does.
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
    var naming by remember { mutableStateOf(false) }
    val subfolders by produceState<List<File>?>(null, folder) {
        value = null
        value = withContext(Dispatchers.IO) { SaveTarget.subfolders(folder) }
    }
    val shownPlaces by produceState(emptyList<File>(), places) { value = withContext(Dispatchers.IO) { places.filter { it.isDirectory } } }
    val nameProblem = SaveTarget.nameProblem(name.text)
    val hint = problem ?: replacing?.let { "“${it.name}” already exists. Replace it?" } ?: nameProblem
    val focus = remember { FocusRequester() }
    // At first and again after the New folder name dialog closes, so Enter saves without a click.
    LaunchedEffect(naming) { if (!naming) focus.requestFocus() }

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

    fun createFolder(typed: String) {
        naming = false
        SaveTarget.nameProblem(typed)?.let {
            problem = it
            return
        }
        val target = SaveTarget.resolve(folder, typed)
        scope.launch {
            val failure = withContext(Dispatchers.IO) { SaveTarget.createFolder(target) }
            if (failure == null) open(target) else problem = failure
        }
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        when {
            event.isAltPressed && event.key == Key.DirectionUp -> folder.parentFile?.let(::open)
            event.isCtrlPressed && event.isShiftPressed && event.key == Key.N -> naming = true
            else -> return false
        }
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
                    IconButton(onClick = { naming = true }) { Icon(Icons.Outlined.CreateNewFolder, "New folder") }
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
    // NEW FOLDER NAME
    if (naming) {
        NameDialog("New folder", "New folder", "Create", selectBase = false, onDismiss = { naming = false }, onConfirm = ::createFolder)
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
import androidx.compose.ui.test.onNodeWithContentDescription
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

    @Test fun makesAFolderAndOpensIt() {
        show(tmp.root)
        compose.onNodeWithContentDescription("New folder").performClick()
        compose.onNodeWithText("Create").performClick()
        val made = File(tmp.root, "New folder")
        compose.waitUntil(5_000) { compose.onAllNodesWithText(made.path).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(true, made.isDirectory)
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

**Don't:**
- reuse the AWT `FileDialog` or `JFileChooser` anywhere;
- add Settings for the dialog;
- write a second name dialog: New folder uses `NameDialog`.

**Verify:** `./gradlew :app:build`.

**Pass:** `SaveAsDialogTest` passes.

**If it fails**
- If a test can't find nodes inside the dialog, add `useUnmergedTree = true` to that finder. If it still can't, stop and ask (don't move the dialog's content into a separate composable just for the test).
- If `TextOverflow.MiddleEllipsis` doesn't exist, use `TextOverflow.Ellipsis` (it exists in `Dialogs.kt` today, so this is unlikely).
- **Esc in the name dialog closes the save dialog too:** stop and ask. Don't add key handling to work around it.
- **`makesAFolderAndOpensIt` can't find the button by its content description:** add `useUnmergedTree = true` to that finder. The name dialog isn't open yet at that point, so the icon is the only node with that description.

#### 1.3 Use it in the result dialog, and fix the crash

**Goal:** both save buttons open `SaveAsDialog`. The image is captured on the UI thread. `saveBytes` and every `FileDialog` import are deleted.

**Files:** `app/src/main/kotlin/com/droid/wayfinder/ui/benchmark/BenchmarkUi.kt`; new `app/src/test/kotlin/com/droid/wayfinder/ui/BenchmarkResultDialogTest.kt`.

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
- `FrameSummary`'s constructor order is `(frames, fps, p50Ms, p95Ms, p99Ms, longestMs, missesPerSecond)` ([BenchmarkReport.kt:48](../app/src/main/kotlin/com/droid/wayfinder/data/benchmark/BenchmarkReport.kt#L48)). If it differs, match it.

#### 1.4 Hand check by the user

The implementer asks the user to do this, from a terminal so a trace would be visible:
1. `./gradlew :app:run`, Settings → System & About → Benchmark, let it finish.
2. Save as JSON → the Wayfinder dialog opens in Downloads → Save → toast "Saved …".
3. Save as image → dialog → pick a subfolder with a click → Save → open the PNG and check it shows the report.
4. Save again with the same name → the button reads Replace → Replace.
5. Save as JSON → New folder → Create → the dialog shows the new empty folder → Save. Then Ctrl+Shift+N → Esc → only the name dialog closes.
6. Close.

**Pass:** no crash dialog and no stack trace in the terminal. If the crash comes back, stop (Q7).

#### Phase 1 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 1.1 | Save rules (with `createFolder`) + tests | `data/benchmark/SaveTarget.kt`, `SaveTargetTest.kt` | – | Done |
| 1.2 | `SaveAsDialog` with New folder + UI test | `ui/dialogs/SaveAsDialog.kt`, `ui/dialogs/Dialogs.kt`, `SaveAsDialogTest.kt` | – | Done |
| 1.3 | Result dialog uses it; capture on UI thread; `FileDialog` gone | `ui/benchmark/BenchmarkUi.kt`, `BenchmarkResultDialogTest.kt` | – | Done |
| 1.4 | User's hand check | – | – | Done 2026-12-18. Follow-up: save dialog's place chips now scroll with the mouse wheel and by dragging |

---

### Phase 2: the result modal in Material 3

#### 2.1 Grades in `data/`

**Goal:** one place that decides whether a number reads as good, fair or poor, so the colours of chips, bars and ring agree.

**Files:** `app/src/main/kotlin/com/droid/wayfinder/data/benchmark/BenchmarkReport.kt`; `app/src/test/kotlin/com/droid/wayfinder/data/benchmark/BenchmarkReportTest.kt`.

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

**Files:** `app/src/main/kotlin/com/droid/wayfinder/ui/benchmark/BenchmarkUi.kt`.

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
| 2.1 | `Grade`, `Grading`, `BenchmarkReport.grade` + tests | `data/benchmark/BenchmarkReport.kt`, `BenchmarkReportTest.kt` | – | Done |
| 2.2 | New result layout | `ui/benchmark/BenchmarkUi.kt` | – | Done; awaiting the user's look at the result and the saved PNG |

---

### Phase 3: the sidebar Home stutter

#### 3.1 Measure it: a tree scenario in the benchmark

**Goal:** one new row, "Expand and collapse Home in the sidebar": three expand/collapse cycles through the real click path, with its animation. It measures the warm case (see §2.2); the cold first expansion is measured by 6.1.

**Files:** `ui/benchmark/AppBenchmark.kt`, `ui/chrome/Sidebar.kt`, `app/src/test/kotlin/com/droid/wayfinder/ui/benchmark/AppBenchmarkTest.kt`.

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

**Files:** `ui/chrome/Sidebar.kt`.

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
- `./gradlew :app:build`; `grep -n "TreeItem(vm, s," app/src/main/kotlin/com/droid/wayfinder/ui/chrome/Sidebar.kt` prints nothing.
- By hand: expand and collapse Home and a subfolder (both animate as before), right-click a pinned folder (Unpin is offered), eject buttons still show on removable drives.
- Benchmark: the tree row, 3 runs.

**Pass:** behaviour unchanged; N6 met (tree row ≤ 0.3 missed/s, worst ≤ 25 ms).

**If it fails:** if a collapse no longer animates, check that step 4 was followed. If N6 still fails, go to 3.3.

#### 3.3 Gate: the index update off the UI thread

**Run only if** N6 still fails after 3.2 (the tree row misses > 0.3 frames per second, or its worst frame is > 25 ms).

**Files:** `ui/browser/BrowserViewModel.kt`, `ensureChildren` (~line 2304).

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

**Found during the Phase 3 hand check (2026-12-18):**
- Tree row, first measurements: 0.0 missed/s (worst 23 ms), 1.2 (57 ms) and 5.0 (115 ms). The bad runs are with hidden files shown **and** animations on; with animations off it is fine. N6 is **not met yet**; 3.3 stays gated until the next measurement.
- Change made for it: fading tree rows no longer get an offscreen layer each (`Motion.kt`, `revealFraction`). To be measured.
- Copy and drag out of Wayfinder pasted `file:///path` as text: Java offered the paths as UTF8_STRING/STRING too. `FileClipboard` now offers only the GNOME format and the file list (see `FileClipboardTest`). Drag-out under XWayland is still unverified.

#### Phase 3 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 3.1 | Tree scenario + hooks + test update | `ui/benchmark/AppBenchmark.kt`, `ui/chrome/Sidebar.kt`, `AppBenchmarkTest.kt` | – | Done; baseline run by the user pending |
| 3.2 | `TreeItem` without `AppState` | `ui/chrome/Sidebar.kt` | – | Done; N6 to be measured by the user |
| 3.3 | Index update off the UI thread | `ui/browser/BrowserViewModel.kt` | N6 fails after 3.2 | Gate met (N6 still fails with animations and hidden files); not started. See 11.1 |

---

### Phase 4: memory, at no cost while Wayfinder is in use

**Rule for this phase (Q4):** nothing here may make Wayfinder slower while someone uses it. Each change either runs only while nobody is using the window, or must show no regression on N5 and N8.

Phase 4 comes before the first-use work for two reasons. The JVM flags are part of the AOT cache, which must be made and used with the same flags. And Phase 6 measures on the final flags.

**Changed from the first version of this plan (§9 round 4):** these are dropped:
- `-Xms16m`: a small start heap means more collections during startup and the first scrolls.
- The periodic G1 collection and the periodic native trim: timers also collect and trim while the user is working.
- The 64 MB thumbnail cache: revisited folders would decode thumbnails again.

Instead, Wayfinder returns memory when the user leaves its windows or stops using them (4.3).

#### 4.1 PSS, `SETTLE_S`, focus loss and Lower memory mode in `bench.sh`; install time; the baseline

**Files:** `packaging/bench.sh`, `packaging/install.sh`.

**Do**
1. `bench.sh`: add next to `rss_mb()`:

```bash
pss_mb() { local t=0 p; for p in $(tree "$pid"); do t=$((t + $(awk '/^Pss:/ {print $2}' "/proc/$p/smaps_rollup" 2>/dev/null || echo 0))); done; echo $((t / 1024)); }
```

2. **Adjustable wait.** Replace `  sleep 15` (the line after the `window_shown` loop) with `  sleep "${SETTLE_S:-15}"`.
3. **Record PSS next to RSS:**
   - after `mem=$(rss_mb)`, add `pss=$(pss_mb)`;
   - next to the `m7` line, add `echo "$pss" >>"$work/m8"`;
   - add `: >"$work/m8"` to the line that empties `m1`/`m6`/`m7`;
   - print `echo "M8 PSS:          $(median <"$work/m8") MB"` after the M7 line.
4. **Focus loss (`BLUR=1`).**
   - Directly after `launch "$run"`, add:
     ```bash
     prev=""; [ -n "${BLUR:-}" ] && prev="$(hyprctl activewindow -j | jq -r '.address // empty')"
     ```
   - Directly before the `sleep "${SETTLE_S:-15}"` line, add:
     ```bash
     # Give focus back to the window that had it (the terminal), once start-up work is done.
     if [ -n "$prev" ]; then sleep 10; hyprctl dispatch focuswindow "address:$prev" >/dev/null; fi
     ```
5. **Lower memory mode (`LOW_MEMORY=1`).** Directly after the `cp …settings.json…` line, add:

```bash
if [ -n "${LOW_MEMORY:-}" ]; then
  f="$work/config/settings.json"; [ -s "$f" ] || echo '{}' >"$f"
  jq '.lowMemory = true' "$f" >"$f.new" && mv "$f.new" "$f"
fi
```

6. **How often memory was returned (4.3).** Set this after `mem=$(rss_mb)`:

   ```bash
   returns=$(grep -c '^trace: memory returned' "$work/log" || true)
   ```

   Then change the run line to:

   ```bash
   echo "run $run: window ${shown:-?} ms, idle CPU ${idle} ms/10 s, RSS ${mem} MB, PSS ${pss} MB, memory returned ${returns}×"
   ```

7. **Usage comment.** Add these lines to the usage comment at the top:

```bash
#   SETTLE_S=<seconds> waits longer before measuring idle CPU and memory (default 15).
#   BLUR=1 gives focus back to the window that had it 10 s after the window appears (adds 10 s).
#   LOW_MEMORY=1 turns on Lower memory mode in the throwaway settings (Wayfinder only).
```

8. **Install time.** In `install.sh` `build_aot_cache`:
   - add `local started=$SECONDS` directly before `echo "Optimising startup: …"`;
   - add `echo "Startup optimisation took $((SECONDS - started)) s."` directly before `rm -rf "$work"`.

**Then take the baseline** (before 4.2), on the installed release build:
- `packaging/install.sh --release`. The user runs it; it opens and closes a window by itself. Note the "took N s" line (N9).
- `packaging/bench.sh wayfinder`: M1, M6, M7, M8 and the startup trace at the default 15 s (N4 and N8 baseline).
- `SETTLE_S=60 packaging/bench.sh wayfinder` (N1 and N3 baseline).
- `BLUR=1 SETTLE_S=60 packaging/bench.sh wayfinder` (N1b baseline; today nothing is returned, so it shows what focus loss alone does).
- Dolphin for comparison: `SETTLE_S=60 packaging/bench.sh dolphin`.
  - **Note:** the script refuses while any `dolphin` process runs, and the Dolphin daemon (`dolphin --daemon`) counts.
  - The user quits it first with `pkill -x dolphin`. It starts again on demand.
- The in-app benchmark, 3 runs (N5 baseline). Note each row's median and its spread (max − min of the 3 runs).

Write all of it into §7.

**Verify:** `./gradlew :app:build` (the scripts aren't part of the build, so this only checks nothing else moved).

**Pass:** the numbers are in §7; the default run of `bench.sh` prints the same lines as before plus PSS and "memory returned 0×".

**If it fails:** if `hyprctl activewindow -j` prints nothing (no window had focus), `prev` stays empty and `BLUR` does nothing. Run the script from a terminal window, not from a detached shell.

#### 4.2 Heap ratios and compact object headers

**Files:** `app/build.gradle.kts`.

**Do:** in `compose.desktop.application { jvmArgs += listOf(…) }`, add after the `--add-opens` line:

```kotlin
    // Memory (docs/smooth-motion-plan-2.md, Phase 4): give heap back after a collection that leaves most of it
    // free, and use 8-byte object headers. Nothing here runs on a timer: platform/MemoryReturn.kt starts those
    // collections when nobody is using Wayfinder.
    "-XX:MinHeapFreeRatio=10",
    "-XX:MaxHeapFreeRatio=30",
    "-XX:+UseCompactObjectHeaders",
```

These flags go into the launcher's `wayfinder.cfg`, so `install.sh` makes and uses the AOT cache with them. They also apply to `:app:run`. Tests aren't affected (`tasks.test` has its own settings).

**Don't:** add any of these:
- `-Xms` (Q4: more collections during startup and first scrolls);
- `-Xmx` (no measurable gain; it risks running out of memory on huge folders or archives);
- `-XX:G1PeriodicGCInterval` or `-XX:TrimNativeHeapInterval` (Q4: timers run while the user works; 4.3 replaces them);
- `-XX:+UseSerialGC`, `-XX:TieredStopAtLevel=1` or `MALLOC_ARENA_MAX` (§1.2).

**Verify:**
- `./gradlew :app:build`.
- `packaging/install.sh --release` must print no "Startup optimisation FAILED".
- `packaging/bench.sh wayfinder` (N8).
- 3 in-app benchmark runs (N5).

**Pass:** N5 and N8 met. N1 isn't expected to move yet: the ratios act only at a collection that 4.3 starts.

**If it fails**
- AOT cache creation fails and mentions compact headers or object layout: delete `-XX:+UseCompactObjectHeaders`, reinstall and re-measure.
- N5 fails: delete both ratio flags and re-measure. If N5 still fails, delete `-XX:+UseCompactObjectHeaders` too and report.
- N8 fails: delete `-XX:+UseCompactObjectHeaders` and re-measure. If it still fails, report the numbers and ask.

#### 4.3 Return memory while Wayfinder isn't in use

**Goal:** return memory to the system at moments when the user can't notice the work:
- when every Wayfinder window has lost focus for 3 s: a full collection, which shrinks the heap to what it holds thanks to 4.2's ratios, plus a native trim;
- when a focused window has had no key or mouse input for 30 s: a native trim only, because a collection pauses the UI thread.

It runs once per spell of use, and there's no timer. While the user is away, nothing repeats.

**Why these two:**
- The live experiment in §1.1 showed that the collection plus the trim are worth 160 MB on a used instance (709 → 549 MB).
- The trim alone is worth about 50 MB on a fresh one (§1.2, V7 → V6).
- glibc's `malloc_trim(0)` is what `jcmd System.trim_native_heap` and `-XX:TrimNativeHeapInterval` call. Calling it directly through Java's foreign-function API (`java.lang.foreign`, final since JDK 22) needs:
  - no new runtime module;
  - none of the JMX classes that the diagnostic-command route would load;
  - only the `--enable-native-access=ALL-UNNAMED` that the launcher already passes.

**Files:**
- new `app/src/main/kotlin/com/droid/wayfinder/platform/MemoryReturn.kt`;
- `Main.kt`.

**Do**
1. Create `MemoryReturn.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.awt.AWTEvent
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.awt.event.WindowEvent
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gives memory back to the system while nobody uses Wayfinder, so it costs nothing while someone does:
 * - [AWAY_MS] after every Wayfinder window lost focus: a full collection (the heap then shrinks to what it holds,
 *   see MaxHeapFreeRatio in app/build.gradle.kts) and a native trim (glibc keeps freed memory otherwise);
 * - after [QUIET_MS] without input in a focused window: a native trim only, as a collection pauses the UI thread;
 *   with [install]'s `collectWhenIdle` (Lower memory mode) a collection as well.
 * Each runs at most once per spell of use: nothing repeats while the user is away, and nothing runs on a timer.
 */
object MemoryReturn {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** How long every window must stay unfocused first. Short trips to another window cost nothing. */
    private const val AWAY_MS = 3_000L

    /** How long without key or mouse input, with a window focused, before the native trim. */
    private const val QUIET_MS = 30_000L

    private const val INPUT_EVENTS = AWTEvent.KEY_EVENT_MASK or AWTEvent.MOUSE_EVENT_MASK or
        AWTEvent.MOUSE_MOTION_EVENT_MASK or AWTEvent.MOUSE_WHEEL_EVENT_MASK
    private const val WINDOW_EVENTS = AWTEvent.WINDOW_EVENT_MASK or AWTEvent.WINDOW_FOCUS_EVENT_MASK

    // ── State ──────────────────────────────────────────────────────────────
    @Volatile private var lastInputMs = 0L

    /** True once the user did something since memory was last returned. Start-up counts as use. */
    @Volatile private var usedSinceReturn = true

    @Volatile private var collectWhenIdle = false
    private val quietCheckPending = AtomicBoolean(false)
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "memory-return").apply { isDaemon = true }
    }

    /** glibc's `malloc_trim`, or null where there is none (another C library, Windows). Looked up on [worker]. */
    private val mallocTrim: MethodHandle? by lazy {
        val linker = Linker.nativeLinker()
        linker.defaultLookup().find("malloc_trim")
            .map { linker.downcallHandle(it, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG)) }
            .orElse(null)
    }

    // ── Start ──────────────────────────────────────────────────────────────

    /** Starts watching input and focus. Call once from main(), before the first window. */
    fun install(collectWhenIdle: Boolean) {
        this.collectWhenIdle = collectWhenIdle
        lastInputMs = nowMs()
        val toolkit = Toolkit.getDefaultToolkit()
        toolkit.addAWTEventListener({ onInput() }, INPUT_EVENTS)
        toolkit.addAWTEventListener({ onWindow(it) }, WINDOW_EVENTS)
        // A fresh window that is never touched still returns what start-up left behind.
        quietCheckPending.set(true)
        worker.schedule(Runnable { checkQuiet() }, QUIET_MS, TimeUnit.MILLISECONDS)
    }

    // ── Events (UI thread: keep them this cheap) ───────────────────────────

    private fun onInput() {
        lastInputMs = nowMs()
        usedSinceReturn = true
        if (!quietCheckPending.get() && quietCheckPending.compareAndSet(false, true)) {
            worker.schedule(Runnable { checkQuiet() }, QUIET_MS, TimeUnit.MILLISECONDS)
        }
    }

    private fun onWindow(event: AWTEvent) {
        if (event.id == WindowEvent.WINDOW_DEACTIVATED) worker.schedule(Runnable { checkAway() }, AWAY_MS, TimeUnit.MILLISECONDS)
    }

    // ── Checks (worker thread) ─────────────────────────────────────────────

    /** Moving between Wayfinder's own windows and dialogs leaves one of them active, so nothing happens then. */
    private fun checkAway() {
        if (usedSinceReturn && KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow == null) returnMemory(collect = true)
    }

    private fun checkQuiet() {
        val quietFor = nowMs() - lastInputMs
        if (quietFor < QUIET_MS) {
            worker.schedule(Runnable { checkQuiet() }, QUIET_MS - quietFor, TimeUnit.MILLISECONDS)
            return
        }
        quietCheckPending.set(false)
        if (usedSinceReturn) returnMemory(collect = collectWhenIdle)
    }

    private fun returnMemory(collect: Boolean) {
        usedSinceReturn = false
        if (collect) System.gc()
        mallocTrim?.invokeWithArguments(0L)
        Trace.count("memory returned")
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000
}
```

2. `Main.kt`, in `main()`, directly after `nameWindowClass()` (just before `application {`):

```kotlin
    MemoryReturn.install(collectWhenIdle = false)
```

   Add the import `com.droid.wayfinder.platform.MemoryReturn`. Phase 5 changes the argument.

   It goes there so that everything that already sets up AWT (`setNativeBackground`, `nameWindowClass`) keeps its order.

**Notes for the implementer**
- `Runnable { … }` is written out on purpose. `schedule` has a `Runnable` and a `Callable` overload, and a bare lambda can be ambiguous between them.
- `System.gc()` is a full, stop-the-world collection under G1: about 30–80 ms here. It runs only when no Wayfinder window is active. If the user comes back while it runs, at most one frame is late. N5's refocus run checks this.
- The listeners see every input event on the UI thread. Each event costs one `nanoTime` call and two field writes. Don't add work to `onInput`.
- There's no unit test: everything here depends on time and focus. Step 4.3's Verify checks it through the `memory returned` trace.
- **Accepted limitation:** if the user leaves the window during an in-app benchmark run, one collection lands inside the run. Leaving the window disturbs that run anyway, because focus changes and other windows redraw. No pause hook is added for it.
- **The quiet trim** (focused, 30 s without input) doesn't pause the UI thread. While glibc walks an arena, another thread allocating from it waits. With no input for 30 s, only a progress bar or spinner might be drawing. Wayfinder has no video playback.

**Don't:**
- clear Coil's memory cache when memory is returned (Q4: thumbnails would be decoded again on return);
- add a periodic timer;
- collect while a window is focused, except in Lower memory mode.

**Verify** (installed `--release` build)
1. `./gradlew :app:build`; `packaging/install.sh --release` (no "FAILED").
2. `SETTLE_S=60 packaging/bench.sh wayfinder`: N1, and every run shows "memory returned 1×" (the quiet return at about 30 s).
3. `BLUR=1 SETTLE_S=60 packaging/bench.sh wayfinder`: N1b, and every run shows "memory returned 1×" (the away return; the quiet one is then skipped because nothing was used since).
4. `packaging/bench.sh wayfinder`: N4 (M6) and N8.
5. N5:
   - 3 in-app benchmark runs;
   - then one **refocus run**: switch to another window for at least 5 s, come back, and start the benchmark within 2 s.
6. N2 by hand:
   - start the installed app from a terminal with `JAVA_TOOL_OPTIONS=-Dwayfinder.trace=true wayfinder`;
   - run the in-app benchmark;
   - browse two image folders in Grid, scrolling each to the end;
   - focus the terminal for 10 s;
   - check that the terminal shows `trace: memory returned`;
   - run `grep VmRSS /proc/$(pgrep -f 'wayfinder/lib/app' | head -1)/status`.

**Pass:** N1, N1b, N2, N4, N5 (including the refocus run) and N8 met.

**If it fails**
- **No "memory returned" after focus loss:** XWayland may report the change as focus lost instead of deactivated. Change the condition in `onWindow` to `event.id == WindowEvent.WINDOW_DEACTIVATED || event.id == WindowEvent.WINDOW_LOST_FOCUS` and re-run 3. If there's still none, stop and ask.
- **"memory returned" appears but RSS doesn't drop:**
  - Check whether `mallocTrim` is null. Temporarily add `println(mallocTrim)` in `returnMemory`, then remove it.
  - If it is null, look the function up in libc by name instead: `SymbolLookup.libraryLookup("libc.so.6", Arena.global()).find("malloc_trim")`, with imports `java.lang.foreign.SymbolLookup` and `java.lang.foreign.Arena`.
  - That's a different lookup, not a fallback: replace the `defaultLookup()` line.
- **ProGuard reports missing `java.lang.foreign` classes:** stop and ask.
- **N5 fails only in the refocus run:** after the full collection, the heap has to grow back through more young collections. Change `-XX:MaxHeapFreeRatio=30` to `50` and re-measure. If it still fails, delete both ratio flags (4.2). The away return still collects garbage and trims native memory. Report.
- **N1, N1b or N2 fails:** go to 4.4.
- **A bench run shows "memory returned 0×" or 2×:** check whether the mouse pointer was over the new window. Input there restarts the 30 s quiet period, and with Hyprland's focus-follows-mouse, moving the pointer can take focus back from the terminal. Re-run with the pointer resting on the terminal.
- **N4 rises:** something wakes up while idle. The design has no timer, so stop and ask with the numbers.

#### 4.4 Gate: memory still high

**Run only if** N1, N1b or N2 fails after 4.3. Take a breakdown, then stop and ask with it. Don't guess further flags.

```bash
p=$(pgrep -f 'wayfinder/lib/app' | head -1)
grep -E '^(Rss|Pss|Pss_Anon|Pss_File)' /proc/$p/smaps_rollup
jcmd $p GC.heap_info; jcmd $p VM.metaspace summary
grep -c -E 'libLLVM|libgallium' /proc/$p/maps
```

(`jcmd` comes from the system JDK in `/usr/bin`; it works against the bundled JBR 25.)

#### Phase 4 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 4.1 | PSS, `SETTLE_S`, `BLUR`, `LOW_MEMORY` in `bench.sh`; install time; baseline | `packaging/bench.sh`, `packaging/install.sh` | – | Scripts done. `BLUR` fixed for this Hyprland (Lua dispatch `hl.dsp.focus`). No pre-change baseline exists: N1 is judged against §1.2's 376–456 MB |
| 4.2 | Heap ratios, compact headers | `app/build.gradle.kts` | – | Done; N5/N8 to be measured by the user after `install.sh --release` |
| 4.3 | Return memory when unused | `platform/MemoryReturn.kt`, `Main.kt` | – | Done. Measured 2026-12-18 (installed `--release`, `RUNS=2 SETTLE_S=60`): RSS 274 MB / PSS 226 MB, memory returned 1×, idle CPU 10 ms, window 550 ms, first content frame 985 ms. With `BLUR=1`: RSS 270 MB, returned 1×. Dolphin: RSS 159 MB, PSS 75 MB. **Pending (manual):** N5 refocus run, N2 (`VmRSS` after use, ≤ 550 MB), 4.1 baseline not taken (flags were added first) |
| 4.4 | Breakdown, then ask | – | N1, N1b or N2 fails | |

---

### Phase 5: Settings → Performance, with Lower memory mode (Q5)

**What the user gets:** a new Settings section, **Performance**, between "Files & View" and "System & About". It holds two cards:
- **Animations:** moved from Appearance. Its "Choose animations" tile now also holds Motion style, whose own card leaves Appearance (Q11).
- **Memory:** one switch, **Lower memory mode**. When it's on, from the next start Wayfinder:
  - draws on the CPU instead of the graphics card (`skiko.renderApi=SOFTWARE_FAST`), so the OpenGL driver with Mesa and LLVM is never loaded (§1.2 V4: about −120 MB);
  - keeps 32 MB of decoded thumbnails in memory instead of 160 MB;
  - decodes one large photo at a time instead of two;
  - also collects (not only trims) after 30 s without input in a focused window (4.3).

**Why it takes effect on restart:** the drawing method is chosen when a window is created and can't change for an open window. Only the thumbnail cache could switch live, and one switch should do one thing. While the switch differs from how Wayfinder started, its subtitle says "Restart Wayfinder to apply."

**What it doesn't change:**
- **Animations stay as set.** That's the user's own choice, in the card above.
- **The directory index** is small (up to 8,000 short entries).
- **Previews, the file list and the tree** are features, not caches.

#### 5.1 The setting

**Files:** `data/browse/Models.kt`, `data/settings/Settings.kt`, `ui/SharedUi.kt`, `app/src/test/kotlin/com/droid/wayfinder/data/UiPrefsTest.kt`.

**Do**
1. `Models.kt`, `UiPrefs`: add after `createNewAsSubmenu`:

```kotlin
    /** Lower memory mode (Settings → Performance): CPU drawing, fewer thumbnails in memory. Applies from the next start. */
    val lowMemory: Boolean = false,
```

2. `Settings.kt`, `uiPrefs`:
   - in the getter, add `lowMemory = p.getBoolean("lowMemory", false),` after the `createNewAsSubmenu` line;
   - in the setter, add `.putBoolean("lowMemory", v.lowMemory)` before `.apply()`.
3. `SharedUi.kt`: add below `val matugen …`:

```kotlin
    /** Lower memory mode as Wayfinder started with it. The mode changes only on restart; Settings compares against this. */
    var lowMemoryAtStart = false
        private set
```

   In `init()`, in the first-time branch, after `_uiPrefs.value = s.uiPrefs`, add `lowMemoryAtStart = s.uiPrefs.lowMemory`.

4. `UiPrefsTest.settingsRoundTrip`:
   - add `assertFalse(UiPrefs().lowMemory)` after the `createNewAsSubmenu` assertion;
   - add `lowMemory = true` to the `changed` value.

**Verify:** `./gradlew :app:build`.

**Pass:** `UiPrefsTest` passes.

#### 5.2 What the mode does at start

**Files:** `Main.kt`, `ui/list/ThumbnailLoader.kt`, `app/src/test/kotlin/com/droid/wayfinder/ui/ThumbnailFirstFrameTest.kt`.

**Do**
1. `ThumbnailLoader.kt`, Control Panel: replace the three constants and `largeDecodes` with:

```kotlin
// ── Control Panel ──
/** Decoded thumbnails kept in memory (Skia bitmaps, outside the Java heap): about 600 at 256 px. */
private const val MEMORY_CACHE_BYTES = 160L * 1024 * 1024

/** The same in Lower memory mode: about 125 at 256 px, a screen or two of Grid. */
private const val LOW_MEMORY_CACHE_BYTES = 32L * 1024 * 1024
private const val LARGE_IMAGE_PIXELS = 12_000_000L
private const val LARGE_IMAGES_AT_ONCE = 2
private const val LOW_MEMORY_LARGE_IMAGES_AT_ONCE = 1
```

   and, below `DECODE_THREADS`:

```kotlin
/** Large photos need about 100 MB each while decoding. Set once by [installImageLoader], before any image. */
private var largeDecodes = Semaphore(LARGE_IMAGES_AT_ONCE)
```

2. `installImageLoader` becomes `fun installImageLoader(lowMemory: Boolean)`. Its first line becomes:

```kotlin
    largeDecodes = Semaphore(if (lowMemory) LOW_MEMORY_LARGE_IMAGES_AT_ONCE else LARGE_IMAGES_AT_ONCE)
```

   and the cache line becomes:

```kotlin
            .memoryCache { MemoryCache.Builder().maxSizeBytes(if (lowMemory) LOW_MEMORY_CACHE_BYTES else MEMORY_CACHE_BYTES).build() }
```

   Update the KDoc: `/** Sets up the image loader all windows share; [lowMemory] keeps fewer thumbnails. Call before the first image is shown. */`

3. `Main.kt`, `main()`:
   - delete the `installImageLoader()` line (above `Trace.timeUiThread()`);
   - directly after `SharedUi.init()`, add:

```kotlin
    // Lower memory mode (Settings → Performance). Skiko reads the drawing method when the first window is made,
    // so it's set here, before any window. CPU drawing never loads the OpenGL driver (Mesa, LLVM).
    if (SharedUi.lowMemoryAtStart) System.setProperty("skiko.renderApi", "SOFTWARE_FAST")
    installImageLoader(SharedUi.lowMemoryAtStart)
```

   - change 4.3's line to `MemoryReturn.install(collectWhenIdle = SharedUi.lowMemoryAtStart)`.

   Moving `installImageLoader` below `SharedUi.init()` costs nothing: it only registers a factory that Coil calls at the first image.

4. `ThumbnailFirstFrameTest.kt`: `installImageLoader()` becomes `installImageLoader(lowMemory = false)`.

**Don't:**
- read `lowMemory` anywhere except through `SharedUi.lowMemoryAtStart` (a live read would mix modes in one session);
- turn animations off;
- set `skiko.renderApi` when the mode is off (the user may pass their own with `JAVA_TOOL_OPTIONS`).

**Verify:** `./gradlew :app:build`.

**Pass:** the build passes, `ThumbnailFirstFrameTest` included.

#### 5.3 The Performance section

**Files:**
- `data/browse/Models.kt`;
- `app/src/main/res/values/strings.xml`;
- `ui/dialogs/SettingsDialog.kt`.

**Do**
1. `Models.kt`, `enum class SettingsSection`: add `Performance,` between `FilesAndView,` and `SystemAndAbout`.
2. `strings.xml`: add after `settings_section_files_view`:

```xml
    <string name="settings_section_performance" description="Navigation category label in Settings for animations and memory use. [CHAR_LIMIT=25]">Performance</string>
```

   This is the only new string. Everything else stays hard-coded English, like the other Settings cards (Q3).

3. `SettingsDialog.kt`:
   - In `label()`, add `SettingsSection.Performance -> stringResource(R.string.settings_section_performance)`.
   - In `icon()`, add `SettingsSection.Performance -> Icons.Outlined.Speed`, and import `androidx.compose.material.icons.outlined.Speed`.
   - In `SettingsSectionBody`, add `SettingsSection.Performance -> PerformanceSettingsContent()`.
4. `SettingsDialog.kt`, `AppearanceSettingsContent`: **delete** everything from the `// MOTION STYLE` comment to the end of the `SettingsCard(title = "Animations") { … }` call (about lines 686–750). That covers:
   - the Motion style card;
   - the `var showAnimationKinds` line;
   - the Animations card.

   Appearance then ends with the "Status bars" card. The next step writes both pieces again in their new place. Their texts, switches and animation specs stay the same.
5. Add after `FilesAndViewSettingsContent`:

```kotlin
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PerformanceSettingsContent() {
    val cs = MaterialTheme.colorScheme
    val btnMod = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    val uiPrefs = LocalUiPrefs.current
    var showAnimationKinds by rememberSaveable { mutableStateOf(false) }

    // ANIMATIONS
    SettingsCard(title = "Animations") {
        SettingsToggleRow(
            title = "Animations",
            subtitle = "Turn off for a faster interface without motion.",
            checked = uiPrefs.animations,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(animations = on) } },
        )
        if (uiPrefs.animations) {
            // EXPANDING TILE: CHOOSE ANIMATIONS
            val chevronTurn = animateFloatAsState(
                if (showAnimationKinds) 180f else 0f,
                MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "chooseAnimations",
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .focusRing(RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { showAnimationKinds = !showAnimationKinds }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Choose animations", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.graphicsLayer { rotationZ = chevronTurn.value })
            }
            AnimatedVisibility(
                visible = showAnimationKinds,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                Column {
                    // MOTION STYLE (was its own card in Appearance; shown only while animations are on, so always enabled)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Motion style", style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                        Text(
                            "Expressive is springier, with a little overshoot. Standard is the calmer Material You motion.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MotionStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = uiPrefs.motionStyle == style,
                                    onClick = { SharedUi.updateUiPrefs { it.copy(motionStyle = style) } },
                                    modifier = btnMod,
                                    label = { Text(style.label) },
                                )
                            }
                        }
                    }
                    // ONE SWITCH PER ANIMATION
                    AnimationKind.entries.forEach { kind ->
                        SettingsToggleRow(
                            title = kind.label,
                            subtitle = kind.description,
                            checked = kind !in uiPrefs.animationsOff,
                            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.withAnimation(kind, on) } },
                        )
                    }
                }
            }
        }
    }

    // MEMORY
    SettingsCard(title = "Memory") {
        SettingsToggleRow(
            title = "Lower memory mode",
            subtitle = "Draws on the CPU instead of the graphics card and keeps fewer thumbnails in memory. Uses about 120 MB less; " +
                "scrolling can be less smooth on slower computers." +
                if (uiPrefs.lowMemory != SharedUi.lowMemoryAtStart) " Restart Wayfinder to apply." else "",
            checked = uiPrefs.lowMemory,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(lowMemory = on) } },
        )
    }
}
```

   Compared with today's code, the Animations card differs only inside the expanding tile: the Motion style block comes first. The chips lose `enabled = uiPrefs.animations`, because the tile exists only while animations are on. The title and subtitle use the same styles and padding as `SettingsToggleRow`, so the block lines up with the switches below it.

   Every API used here is already imported in `SettingsDialog.kt`, because it's moved code. After step 4, `AppearanceSettingsContent` may no longer use `btnMod` or `cs`. If the compiler warns about an unused value, delete it there.

**Don't:**
- move the Benchmark card (Q10);
- change the texts, the order of the per-animation switches, or the animation specs;
- turn animations off in Lower memory mode (Q13).

**Verify:** `./gradlew :app:build`. `SettingsAndIntegrationsTest.settingsCompactPhoneSheetMeets48dpTouchTargetsAcrossAllSections` visits every section, so it covers the new one.

**Pass:** the build passes. By hand (`./gradlew :app:run`):
- Settings shows Performance with the speed icon between "Files & View" and "System & About";
- the Animations card works there as before;
- "Choose animations" opens with Motion style at the top, and choosing Standard or Expressive changes the motion at once;
- turning Animations off hides the tile, Motion style included;
- Appearance no longer has the Motion style or Animations cards;
- turning on Lower memory mode shows "Restart Wayfinder to apply.", and turning it off again removes it.

**If it fails**
- If `R.string.settings_section_performance` doesn't resolve, check how the other `settings_section_*` strings reach `R` (a resource generation task) and follow it. If it's unclear, stop and ask.
- If the 48 dp test fails on the new section, stop and ask. The Motion style chips keep `btnMod` (48 dp), and the tile is closed while the test runs, so they shouldn't be the cause.

#### 5.4 Measure Lower memory mode

No code change.

**Do:** on the installed `--release` build:
- `LOW_MEMORY=1 BLUR=1 SETTLE_S=60 packaging/bench.sh wayfinder` (N10 and M1 in this mode);
- `LOW_MEMORY=1 SETTLE_S=60 packaging/bench.sh wayfinder`.

During one run, check that the OpenGL driver isn't loaded:

```bash
grep -c -E 'libLLVM|libgallium' /proc/$(pgrep -f 'wayfinder/lib/app' | head -1)/maps
```

Then measure the in-app benchmark in this mode:
- turn the mode on in the user's own Settings and restart;
- run the in-app benchmark 3 times;
- turn the mode off again.

The user does this by hand: it's their settings.

Record everything in §7 and report it to the user, including the worst motion row against the GPU baseline. While the benchmark runs in this mode, also watch for tearing: CPU drawing may not wait for the display's refresh. Report what you see.

**Pass:** N10 met. The benchmark result is reported, not gated: the mode is opt-in, and its subtitle says what it costs.

**If it fails:** if `libLLVM` is mapped in this mode, the property was set too late. Check that nothing before the new lines in `main()` creates a Skia object, then stop and ask.

#### Phase 5 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 5.1 | `UiPrefs.lowMemory`, `SharedUi.lowMemoryAtStart` | `data/browse/Models.kt`, `data/settings/Settings.kt`, `ui/SharedUi.kt`, `UiPrefsTest.kt` | – | Done; build passes |
| 5.2 | CPU drawing, smaller cache, collect when idle | `Main.kt`, `ui/list/ThumbnailLoader.kt`, `ThumbnailFirstFrameTest.kt` | – | Done; build passes |
| 5.3 | Performance section; Animations card moved, Motion style inside its tile | `data/browse/Models.kt`, `strings.xml`, `ui/dialogs/SettingsDialog.kt` | – | Done; build passes (incl. the 48 dp test). Hand check pending |
| 5.4 | Lower memory mode measured | – | – | Measured 2026-12-21 (`--release`, AOT, `LOW_MEMORY=1 BLUR=1 SETTLE_S=60`, 2 runs): RSS 213 MB (runs 213 and 230), PSS 190 MB, idle CPU 10 ms/10 s, 0 `libLLVM`/`libgallium` mappings (checked on a separate instance after 40 s). N10 met. M1 window 1078 ms, first content frame 1763 ms (slower, as expected without GPU start-up sharing). The in-app benchmark in this mode and a tearing look are pending (the user) |

---

### Phase 6: first use

The approach: measure first use per action on the installed build, make the training run do what users do first, then add warm-ups only where measurements still show a cost.

#### 6.1 A first-use bench

**Goal:** for each action of the training script, the longest UI-thread event in a fresh process, on the installed build.

**Files:** `ui/benchmark/Training.kt` (named steps; full file in 6.2), new `packaging/bench-firstuse.sh`.

**Developer tool only:** `install.sh` never runs this script, so users never wait for it (Q8).

**How it works:** with `-Dwayfinder.trace=true`, `Trace.timeUiThread` already prints `trace: slow ui event <ms>ms at <uptime>` for every UI event over 16 ms. The training script (6.2) prints `trace: step <name> #1 <uptime>` before each step. The script runs the installed app in training mode (which closes itself at the end), assigns each slow event to the step before it, and prints the worst per step, as the median of `RUNS` fresh launches.

**Do:** create `packaging/bench-firstuse.sh` and `chmod +x` it:

```bash
#!/usr/bin/env bash
# First-use costs: runs the startup training script in fresh processes of the installed build, with tracing,
# and prints for each step the longest UI-thread event (median of RUNS launches). Steps under 16 ms show 0.
# Usage: packaging/bench-firstuse.sh       RUNS=<n> (default 3), WAYFINDER_BIN=<launcher> (default: installed)
# Uses throwaway settings and a throwaway folder; reads (never writes) your Home folder for the sidebar tree.
# Steps run at 350 ms (install.sh uses the faster default), so each slow event lands on the step that caused it.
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
  opts="-Dwayfinder.training=true -Dwayfinder.trainingStepMs=350 -Dwayfinder.trace=true -Dwayfinder.configDir=$work/config -Dwayfinder.cacheDir=$work/cache -Dwayfinder.dataDir=$work/data"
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

**Verify:** after 6.2, `packaging/install.sh --release` then `packaging/bench-firstuse.sh`. Record the baseline in §7, at least: `file menu`, `tree expand` (the first one), `navigate folder`.

**Pass:** the script prints one line per step and the window closes by itself each run.

**If it fails:** if no `trace: step` lines appear, check that `-Dwayfinder.trace=true` reaches the JVM (`JAVA_TOOL_OPTIONS` is printed as "Picked up …" at the top of the log).

**Known bias:** the bench measures exactly the trained paths. Untrained actions are covered only by the hand check (§6) and by 6.5, which runs without an AOT cache.

#### 6.2 Training does what users do first (Q8)

**Goal:** the AOT cache records classes, linked lambdas and method profiles for context menus, visible tree expansion, scrolling and common dialogs. **And the install waits less than today (Q8, N9):** today's training is 49 steps at 350 ms (≈ 18 s). The new one is 51 steps at 150 ms plus two short scrolls (≈ 10 s). Only `bench-firstuse.sh` runs it at 350 ms, for clean timing per step.

**Files:** `ui/benchmark/Training.kt` (replace the whole file), `Main.kt` (pass the pace), `ui/benchmark/AppBenchmark.kt` (one more hook), `ui/browser/AppRoot.kt` (set the hook), `packaging/install.sh` (300 files).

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

3. `Main.kt`, in the training `LaunchedEffect`: `runAotTraining(vm)` becomes

```kotlin
            runAotTraining(vm, java.lang.Long.getLong("wayfinder.trainingStepMs", TRAINING_STEP_MS))
```

   with the import `com.droid.wayfinder.ui.TRAINING_STEP_MS`.

4. `install.sh`, in `build_aot_cache`, after `echo "Wayfinder" > "$tree/Notes.txt"`, add:

```bash
  # Enough files to scroll, so the training records the list and grid scrolling code.
  for i in $(seq 1 300); do : > "$tree/File $i.txt"; done
```

5. Replace `Training.kt` with:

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
/**
 * Pause after each step: long enough for its first frames and the start of its animation, which is what the AOT
 * cache records; short, because users wait for the training at install. packaging/bench-firstuse.sh passes 350 ms
 * (`-Dwayfinder.trainingStepMs`) so that every slow event lands on its own step.
 */
internal const val TRAINING_STEP_MS = 150L

/** Where the training opens menus, in window pixels: inside the file list on any window size. */
private val MENU_AT = Offset(420f, 320f)

/** Frames scrolled per view, half down and half back up, and pixels per frame. */
private const val SCROLL_FRAMES = 40
private const val SCROLL_PX = 60f

/**
 * Visits what is used most, and first, so the JVM's AOT cache records it. Run by packaging/install.sh
 * (`-Dwayfinder.training=true`) with throwaway settings and a throwaway folder of 300 files, and by
 * packaging/bench-firstuse.sh, which times each named step. Only reads: no dialog here is ever confirmed.
 * Each kind of step runs once or a few times: the cache needs the code to run, not to run often.
 */
internal suspend fun runAotTraining(vm: BrowserViewModel, stepMs: Long) {
    suspend fun step(name: String, action: suspend () -> Unit) {
        Trace.count("step $name")
        action()
        delay(stepMs)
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
    step("move focus") { vm.moveFocus(1) }
    // PREVIEW, QUICK LOOK, PALETTE, SETTINGS, SEARCH, PANES
    step("preview on") { vm.togglePreview() }
    step("quick look") { vm.toggleQuickLook() }
    step("quick look next") { vm.quickLookMove(1) }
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
    repeat(4) { step("move focus") { vm.moveFocus(1) } }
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
- Fewer repeats than today (move focus 3 + 12 → 1 + 4, quick look next 3 → 1). The AOT cache records what ran; repeats added time, not coverage.
- `Trace.count` numbers repeated names (`move focus #1`, `#2`, …); the bench script strips the number and keeps the worst per name. That's intended.
- The old training toggled a folder from the file list in the tree; that row isn't visible, so it trained nothing. It's replaced by the Home toggle.
- `Dialog.Delete` is deliberately not in the training: a mistake there could delete a file.
- If `Dialog.NewItem`'s constructor differs from `NewItem(kind: NewItemKind)` ([AppState.kt:46](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/AppState.kt#L46)), match it.

**Don't:** move the pointer (`java.awt.Robot`) during training; confirm any dialog; add steps that write outside the training folder.

**Verify:** `./gradlew :app:build`; `packaging/install.sh --release` (no "FAILED"; note the "took N s" line, N9); `packaging/bench-firstuse.sh`; `packaging/bench.sh wayfinder` (N8).

**Pass:** N7 improves against 6.1's baseline, and N9 holds. If all three N7 actions are ≤ 30 ms, skip 6.3 and 6.4.

**If it fails**
- If the training window doesn't close within 120 s (install.sh's timeout), a step is waiting forever. Check `$app/aot-training.log`, then stop and ask.
- If N9 fails, the cache creation step (`AOTMode=create`) probably grew with the extra recorded classes. Report both times. The training's own share should still have dropped by about 8 s.
- If N7 is worse than with a 350 ms pace, the short pause may cut off work the cache should record. Check this once: set `TRAINING_STEP_MS = 350L`, reinstall and run `bench-firstuse.sh`. If 350 ms is clearly better (≥ 5 ms on `file menu` or `tree expand`), use the shortest of 250 or 350 ms that keeps that gain while N9 still holds. Report the choice.

#### 6.3 Gate: menu icons built off the UI thread

**Run only if** `file menu` or `background menu` is still > 30 ms after 6.2.

**Files:** `ui/list/ContextMenus.kt`, `Main.kt`.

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

   The list came from `sed -n 827,1153p ui/list/ContextMenus.kt | grep -oE "Icons\.(Outlined|Filled|AutoMirrored\.(Outlined|Filled))\.[A-Za-z0-9]+" | sort -u`. Re-run it; if the output differs, use the new output. Every icon is already imported in `ContextMenus.kt`; if one isn't, add its import.

2. `Main.kt`, in the `LaunchedEffect(vm)` that calls `vm.startBackgroundWork()`, directly after that call:

```kotlin
            launch(Dispatchers.Default) { warmMenuIcons() }
```

   Imports: `kotlinx.coroutines.Dispatchers`, `kotlinx.coroutines.launch`, `com.droid.wayfinder.ui.warmMenuIcons`.

**Verify / Pass:** install, `bench-firstuse.sh`. Keep the step only if `file menu` improves by ≥ 5 ms (median) and N8 holds; otherwise delete both changes.

#### 6.4 Gate: a one-frame warm-up of the menu card

**Run only if** the first menu is still > 30 ms after 6.3. This is plan 1's S14.3 (show a menu card and two rows for one frame at alpha 1/255). It needs a design decision about where the invisible card is composed, so **stop and ask** with the numbers instead of implementing it.

#### 6.5 Experiment: lambdas as classes (Q9)

**Goal:** check whether compiling Kotlin lambdas to classes cuts first use **outside** the trained paths (the AOT cache already covers trained lambdas).

**Files:** `app/build.gradle.kts`.

**Do:** change `kotlin { jvmToolchain(25) }` to:

```kotlin
kotlin {
    jvmToolchain(25)
    // Lambdas as compiled classes instead of classes spun at run time (invokedynamic): cheaper first use of code
    // the AOT training didn't visit. Measured in docs/smooth-motion-plan-2.md, step 6.5.
    compilerOptions { freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class") }
}
```

**Verify:** measure **without** an AOT cache, because that's what untrained paths look like:
- before the change: `./gradlew :app:createReleaseDistributable`, then `WAYFINDER_BIN=app/build/compose/binaries/main-release/app/wayfinder/bin/wayfinder packaging/bench-firstuse.sh` and the same `WAYFINDER_BIN` with `packaging/bench.sh wayfinder`;
- after the change: the same two commands.

**Pass (keep it) when** the median over all steps drops by ≥ 10 %, or `file menu` and `tree expand` each drop by ≥ 5 ms, **and** fresh RSS (M7) rises by ≤ 5 MB **and** the installed build (with AOT) is no worse on N7 and N8. Otherwise revert the change.

#### Phase 6 status

| Step | What | Files | Gate | Status |
|---|---|---|---|---|
| 6.1 | First-use bench | `packaging/bench-firstuse.sh` | – | Done. Run on 2026-12-21 on the `--release` build with AOT (scratch install): see 6.2 |
| 6.2 | Training covers menus, tree, scrolling, dialogs, at a faster pace | `ui/benchmark/Training.kt`, `Main.kt`, `ui/benchmark/AppBenchmark.kt`, `ui/browser/AppRoot.kt`, `packaging/install.sh` | Q8 | Done and measured (2026-12-21, `--release`, AOT): N7 met, first file menu 22 ms, tree expand 0 ms, navigate folder 0 ms (median of 3). N9: "Startup optimisation took 19 s" (the whole install took 6 m 27 s, almost all of it the ProGuard build). The larger first-use costs left are the first switches of the view: List 70, Columns 187, Grid 126 ms, Details again 80 ms; not covered by N7 |
| 6.3 | Menu icons off the UI thread | `ui/list/ContextMenus.kt`, `Main.kt` | menu > 30 ms | Skipped: the first file menu is 22 ms (N7 met) |
| 6.4 | Menu card warm-up: ask | – | menu > 30 ms after 6.3 | Skipped: same reason |
| 6.5 | Lambdas as classes | `app/build.gradle.kts` | Q9 | Measured and **reverted** (2026-12-21, no-AOT release builds, `bench-firstuse.sh` median of 3): median step 38 ms before and after, mean 46.0 → 46.9 ms, file menu 54 → 51 ms, tree expand 17 → 0 ms (noise). Fresh RSS 427 → 418 MB (3 runs, spread 321–442 MB). The pass mark (−10 % overall, or −5 ms on both file menu and tree expand) is not reached, so `-Xlambdas=class` is not in the build |

---

### Phase 7: finish

(Run after Phases 8, 9, 10 and 11.)

1. Re-run, on the installed `--release` build (note install's "took N s"):
   - `packaging/bench.sh wayfinder`, with the default settings and with `SETTLE_S=60`;
   - `BLUR=1 SETTLE_S=60 packaging/bench.sh wayfinder`;
   - `LOW_MEMORY=1 BLUR=1 SETTLE_S=60 packaging/bench.sh wayfinder`;
   - `packaging/bench-firstuse.sh`;
   - the in-app benchmark 3 times, plus the refocus run;
   - N2 by hand.

   Fill in the "Final" row of §7.
2. Report N1–N10 to the user target by target, met or not, with the numbers.
3. In `docs/smooth-motion-plan.md`, under "What is still open", add one line at the top: `Items 1–4 are handled in [smooth-motion-plan-2.md](smooth-motion-plan-2.md).` Change nothing else there.
4. `./gradlew :app:build` one last time.

| Step | What | Status |
|---|---|---|
| 7.1 | Final measurements | Partly (2026-12-21): the bench scripts are run (§7 rows above). Pending, needs the user's hands: in-app benchmark ×3 plus the refocus run, N2 |
| 7.2 | Report to the user | |
| 7.3 | Pointer in plan 1 | |
| 7.4 | Final build | |

---

### Phase 8: New folder dialog with colour and icon (added 2026-12-18 after the Phase 1 hand check)

**Order:** run after Phase 2, before Phase 7. Phase 7's final measurements come last.

**Why:** Dolphin's "Create new folder" dialog (screenshot from the user) offers more than a name:
- a folder icon preview beside the name field, a clear (×) button in the field;
- an expander "Choose custom icon or color";
- a row of 10 colour swatches (default, red, yellow, orange, green, cyan, blue, purple, brown, grey);
- a row of 9 emblem icons, plus a red "!";
- a "Choose Other Icon…" button;
- the note "You can change the icon later in folder properties".

The user wants **fewer colours** than Dolphin, reusing Wayfinder's existing colour tags, a **custom colour option** (may be deferred) and a **custom icon option**.

**Findings on motion (video `recording_2026-12-18_16.35.16.mp4`, checked frame by frame at 30 fps):**
- Wayfinder's New folder dialog closes with a fade of about 4 frames (≈ 130 ms) and a small downward drift. It has no scale.
- The Polkit "Authentication" dialog could not be isolated cleanly in the frames I extracted, so no verdict on it yet.
- Material 3 dialogs enter with a fade plus a small scale/slide and leave with a shorter fade. Compose's `BasicAlertDialog`/`AlertDialog` use the platform's default dialog transition, so on desktop Wayfinder only gets what its own wrapper adds.
- Step 8.1 therefore starts with a side-by-side measurement before any change.

| Step | What | Gate |
|---|---|---|
| 8.1 | Measure open and close of Wayfinder's dialogs against Polkit (frame count, scale, offset) from a new recording; decide with the user whether to add M3 enter (fade + scale from 0.9, ≈ 150 ms) and exit (fade ≈ 75 ms) to `NameFieldsDialog` and the other dialogs | Ask the user first |
| 8.2 | Data: where a folder's colour and icon are stored (reuse the colour-tag store if it can hold a folder icon; otherwise a small `FolderStyle` in `data/` with tests). **Ask the user before choosing** where it lives | Ask |
| 8.3 | Dialog: preview, expander "Customise", swatches = the 8 existing tag colours plus "none", icon row, "Choose icon…" | – |
| 8.4 | Custom colour picker (deferred unless the user asks) | Deferred |
| 8.5 | Tests and hand check | – |

Status: **partly done (2026-12-18).** Decisions made without the user, to be reviewed:
- 8.2: a folder's colour is stored as the existing colour tag (no new store); applied after creation (`createItem(…, folderColor)`).
- 8.3: the dialog has a folder preview that takes the chosen colour, a clear (×) button, and an expander "Choose a colour" with Default plus the 8 tag colours. **Not done:** the icon row and "Choose icon…" (needs a folder-icon store and drawing in every list view).
- 8.1 (dialog motion measurement) and 8.4 (custom colour picker) not started.
- 2026-12-21: the user deferred the custom colour picker (8.4) and the custom folder icon.

---

### Phase 9: Details pane redesign (added 2026-12-18)

**Order:** after Phase 8, before Phase 7.

**Findings from the user's screenshot of the Details pane:**
1. **"Tags" mixes three different things:** pin, star and the colour tags sit in one block. They are different concepts.
2. **The bottom buttons (Open, Pin, Rename) look like chips**, not buttons, and have no icons, unlike the rest of the app.
3. **Dolphin shows "Just now"** for a modification time under one minute; Wayfinder shows a full date.

| Step | What |
|---|---|
| 9.1 | Data: a relative-time formatter in `data/` ("Just now" under 60 s, then the existing format) with unit tests, used by the Details pane's Modified row only |
| 9.2 | Split the block: **Tags** holds only the colour swatches; Pin and Star become actions in the action row (toggle icon buttons with tooltips) |
| 9.3 | Action row: real M3 buttons with icons (Open, Pin/Unpin, Rename, and Star), replacing the chip-looking ones. Which are filled/tonal/outlined: ask the user |
| 9.4 | Tests and hand check |

Status: **done (2026-12-18); hand check pending.** The Details pane is `PreviewPane.kt` (the Properties dialog is separate and unchanged).
- 9.1: `data/browse/ModifiedTime.kt` ("Just now" under 60 s, tolerant of small clock skew) with `ModifiedTimeTest`; used by the Modified row only.
- 9.2: Tags now holds only the colour swatches.
- 9.3: action row of real M3 buttons with icons. Choice made without the user: Open filled, Rename and the OneDrive/Dropbox web buttons outlined, Pin and Star tonal icon toggle buttons with tooltips.

---

### Phase 10: tidy the source folders (added 2026-12-18)

**Order:** after Phase 9, before Phase 7. Last code change of this plan, so the other phases' file paths stay valid while they are built. Step 10.6 updates the paths named in this document.

**Goal:** `data/` (53 files) and `ui/` (34 files) are flat piles. Group the files by feature, put each group in its own folder with a matching package, and update every import, test and path. **No behaviour changes.** `platform/` (12 files) stays flat: it is small and its files are not one feature each.

**Rules**
- Move only. No renames, no rewrites, no deleting dead code (list it for the user instead, as `claude.md` says).
- One folder = one package: `data/remote/Foo.kt` has `package com.droid.wayfinder.data.remote`. (Hard cut: no re-export or alias files.)
- Tests move to the same folders as the code they test (`app/src/test/kotlin/...`).
- `Main.kt` stays where it is.
- Do not move a file whose place is unclear: ask.

**Proposed grouping.** The implementer reads each file's top comment and its callers to confirm; anything that doesn't fit goes to the user.

| Folder | Files |
|---|---|
| `data/fs/` (core file system) | `FileSystem`, `FileInfo`, `FileOperations`, `FsPath`, `FileUris`, `FolderWatcher`, `DirectoryIndex`, `StartupListing`, `TrashManager`, `BlockDevices`, `ReadOnlyDrives`, `GvfsNames` |
| `data/archive/` | `ZipFileSystem`, `ZipWriter`, `ZipCrypto` |
| `data/remote/` (network and cloud) | `FtpFileSystem`, `SmbFileSystem`, `WebDavFileSystem`, `WebDavXml`, `RemoteUri`, `ServerStore`, `NetworkDiscovery` |
| `data/cloud/` | `Dropbox*` (3 files), `OneDrive*` (3 files) |
| `data/media/` | `ImageInfo`, `MediaInfo`, `MediaPreviewSupport`, `MediaThumbnails`, `FreedesktopThumbnails`, `AndroidMediaConstants` (if nothing uses it on desktop: list it as dead, don't delete) |
| `data/browse/` (listing, selecting, editing) | `Sorting`, `SearchFilter`, `VisibleEntries`, `MarqueeSelection`, `SelectionActions`, `BatchRename`, `NewTemplates`, `TabTransfer`, `Marks`, `GhostTracker`, `Models` |
| `data/recent/` | `RecentFiles`, `RecentApps`, `RecentlyUsedXbel` |
| `data/settings/` | `Settings`, `MatugenPalette`, `CacheJanitor` |
| `data/benchmark/` | `BenchmarkReport`, `SaveTarget` (the save rules, used by the benchmark's save dialog; move to `data/fs/` if another caller appears) |
| `ui/browser/` (window state and logic) | `AppRoot`, `AppState`, `TabState`, `BrowserViewModel`, `AddressResolution`, `FocusCoordinator` |
| `ui/list/` (files on screen) | `FileList`, `DetailsColumns`, `FileIcons`, `Thumbnails`, `ThumbnailLoader`, `Gestures`, `ContextMenus` |
| `ui/chrome/` (window frame) | `TitleBar`, `Toolbar`, `Sidebar`, `CommandPalette` |
| `ui/dialogs/` | `Dialogs`, `ConnectDialog`, `DropboxDialog`, `OneDriveDialog`, `SaveAsDialog`, `SettingsDialog` |
| `ui/preview/` | `PreviewPane`, `QuickLook`, `QuickLookMedia` |
| `ui/benchmark/` | `AppBenchmark`, `BenchmarkUi`, `Training` |
| `ui/` (shared, stays) | `SharedUi`, `Motion`, `I18n`, `AdaptiveHelpers`, `theme/` |

| Step | What | Verify |
|---|---|---|
| 10.1 | Read the project's build config and ProGuard rules for hard-coded package or class names (`grep -rn "com.droid.wayfinder" app/build.gradle.kts app/*.pro packaging/`); list what must change. Known already: `app/build.gradle.kts` lines 127–129 name test files by path (`com/droid/wayfinder/data/CloudAndSmbCoverageTest.kt`, …), and `proguard-rules.pro` keeps `com.droid.wayfinder.**`, which still matches. Check that `private`/`internal` members aren't reached across what become different packages: `internal` is per module, so it still works; top-level `private` stays file-private. | Written list |
| 10.2 | **Ask the user to confirm the grouping table**, with any files that didn't fit | User says yes |
| 10.3 | Move `data/` files with `mv` (keeps history readable for the user's commit), change each `package` line, then fix imports. Kotlin has no automatic move: use a script that rewrites `import com.droid.wayfinder.data.X` for each moved top-level name, and add imports to files that used the old package implicitly (same-package callers) | `./gradlew :app:compileKotlin` |
| 10.4 | Same for `ui/` | `./gradlew :app:compileKotlin` |
| 10.5 | Move the tests to match; update their packages and imports | `./gradlew :app:build` passes, with the **same number of tests** as before the phase (record it in 10.1) |
| 10.6 | Update paths in this plan, `AGENTS.md`, `docs/`, `packaging/` scripts and ProGuard rules, if the grep in 10.1 found any | `grep -rn "ui/browser/BrowserViewModel.kt\|data/settings/Settings.kt"` style checks find nothing stale |
| 10.7 | List, for the user, dead code and oversized files noticed on the way (no deletion) | Reported |

**Hand check:** launch the app, open a folder, open Settings and a dialog. Nothing should look or behave differently. Any visible change is a bug in this phase.

Status: **done (2026-12-18).** The grouping table was applied as written. 107 files moved by script (backup in the session scratchpad), imports rewritten, 398 tests before and after.
- Tests with no matching source file stayed where they were, with imports added: `CloudAndSmbCoverageTest`, `DailyDriverTest`, `DropboxAuthAndRestTest`, `LocalFileSystemListingTest`, `OneDriveAuthAndStoreTest`, `OneDriveIntegrationTest`, `SmbPortTest`, `UiPrefsTest`, and in `ui/`: `AnimatedImageTest`, `AppIconTest`, `BenchmarkResultDialogTest`, `CachedFormattingTest`, `MatugenSchemeTest`, `MotionHoverTest`, `MouseButtonsTest`, `PropertiesLayoutTest`, `ScrollbarThumbTest`, `SubmenuExitTest`, `TabCloseCollapseTest`, `ThumbnailFirstFrameTest`.
- 10.7 dead code noticed: `data/media/AndroidMediaConstants.kt` has no users. Oversized: `BrowserViewModel.kt` (4,196 lines), `Toolbar.kt` (1,872), `FileList.kt` (1,580).
- Old paths in earlier plans and audits (for example `desktop-port-audit.md`) describe Android files and were left alone.

---

### Phase 11: deferred findings (added 2026-12-18, end of the session)

Everything here was found while hand-checking Phases 1–3 and is **not fixed yet**, unless it says "done". Run after Phase 10, before Phase 7, or sooner if the user asks.

**11.1 Sidebar tree hitches with animations on (Phase 3, N6 not met)**
- **Measured by the user** (tree row, hidden files shown, animations on): run 1 = 12.83 missed/s, worst 198 ms, p99 167 ms; run 2 = 8.09 missed/s, worst 125 ms, p99 107 ms. Median frame is normal (16 ms), so it is a few very long frames at the click moments, not a slow animation.
- **The animations-off run is not a valid "works perfect":** it recorded one frame (0.2 fps). With nothing animating there are no frames, and the interval before the first frame after a click (≥ 200 ms idle gap) is dropped by `FrameStats.IDLE_GAP_MS`. A long hang is invisible to this benchmark. 11.1a fixes the measurement first.
- **Tried, did not help:** fade rows without an offscreen layer (`compositingStrategy = ModulateAlpha` in `revealFraction`, `Motion.kt`). Kept; harmless. Numbers above are from after this change.
- **Hypotheses, none confirmed:**
  1. During the reveal every new row starts at zero height, so a lazy list composes **all** new rows (60+ with hidden folders), not only the visible ones. Animations off composes only the visible ones.
  2. `ensureChildren` copies the directory index (up to 8,000 entries) on the UI thread: step 3.3 of this plan.
  3. `TreeReveal.finish` clears the ghost trackers and recomposes every row at the end of the animation.
- **Steps**
  - 11.1a Make the benchmark see it: in the tree scenario, time the longest UI-thread event after each click (use the `Trace.timeUiThread` event timing), not only frame intervals. Report it as "worst frame" for this row.
  - 11.1b Profile with Java Flight Recorder instead of guessing: `jcmd <pid> JFR.start name=tree settings=profile`, run the benchmark with hidden files on and animations on, `jcmd <pid> JFR.dump name=tree filename=/tmp/wayfinder-tree.jfr`, then read the UI thread's hot methods. (`jcmd` is in `~/.gradle/jdks/jetbrains_s_r_o_-25-amd64-linux.2/bin/`; find the pid with `pgrep -af MainKt`.)
  - 11.1c Fix what the profile shows. If it is hypothesis 1: animate only the first rows that fit on screen (about 12) and show the rest at full height at once. If it is hypothesis 2: step 3.3.
  - **Pass:** N6 (≤ 0.3 missed/s, worst ≤ 25 ms) with hidden files shown and animations on.

**11.2 Dragging files out of Wayfinder into other apps does not work**
- **Resolved 2026-12-21, no app change needed:** the cause is Hyprland 0.57.2 / XWayland, which does not deliver X11 drags to native Wayland windows. It is not a Wayfinder, Java or Compose bug. Details and evidence: [drag-out-plan.md](drag-out-plan.md), "Results". Drag-out works on KDE Plasma. The older notes below are kept for history.
- **Done (diagnostics only):** `FileDragOut.start` reports a refusal as a toast ("Couldn't drag out of the window: …"), and `Trace` logs "drag out started" and "drag out finished, action N" with `-Dwayfinder.trace=true`. The user saw nothing after this, so either no exception is thrown or the toast was missed. **Not confirmed.**
- **Done (probable partial cause):** the transferable no longer offers text formats (see 11.3), which also affected drops.
- **Likely cause, unverified:** `DragController.onLeaveWindow` starts the native drag only after the pointer is already outside the window (`Gestures.kt`, in the `drag { }` loop), through a synthetic `MOUSE_DRAGGED` event and `TransferHandler.exportAsDrag`. Under XWayland the window system may refuse a drag begun at that moment.
- **Experiment prepared, not completed:** a standalone Swing program with two modes, `late` (start the native drag after leaving the window, as Wayfinder does) and `early` (start at the first drag event inside), dragged onto a Wayland-native terminal (kitty), to see which mode works. The automated run failed: **this Hyprland takes Lua-style dispatchers**, so `hyprctl dispatch exec "[workspace 9 silent] …"` and `movecursor` returned errors and nothing was launched or moved. The script's two `ydotool click` calls then ran at the user's real pointer position (one press and release, no movement). Do not retry pointer automation without first checking `hyprctl dispatch` syntax on a harmless command and getting the user's go-ahead. A manual test is also fine: build the Swing program, drag by hand in both modes.
- **If `early` works and `late` does not:** start the native drag when the in-app drag begins (for local files only), and let in-window drops (sidebar folders, tabs) be received through the same AWT drop target instead of `DragController`. That is a bigger change: ask the user first.

**11.3 Clipboard (mostly done)**
- **Done:** copy no longer pastes `file:///path` as text. Java was also offering the paths as `UTF8_STRING`/`STRING`/`TEXT`; `FileClipboard` now offers only `x-special/gnome-copied-files` and the file list (Java sends the latter as `text/uri-list`). Checked with `xclip`; test in `FileClipboardTest`. The user confirmed copy and paste work.
- **Done, unverified:** one copied png/jpg/gif/bmp also offers the picture (`image/png` appears in `xclip -t TARGETS`), so clipboard managers can preview it. Not confirmed on the Wayland side (`wl-paste` only sees an XWayland selection while a window has focus). The user to look at their clipboard manager.
- **Not done:** webp and other formats `ImageIO` can't read; several images at once; the picture for dragged files (left out on purpose).

**11.4 Benchmark result dialog (done)**
- Larger (720 px wide, up to 92 % of the window height), the header stays in place while the report scrolls, and "Save as image" stitches header and body into one PNG.
- A small, faint copy icon with a tooltip sits at the top right of the header, outside the captured area. It copies the full JSON and shows a toast. Please check: the icon is 32 dp with an 18 dp glyph at 60 % opacity; the saved image must not contain it.

| Step | What | Status |
|---|---|---|
| 11.1a | Benchmark sees long frames in the tree row | Done: click-to-next-frame hang raises the row's worst frame (`FrameStats.withHang`, tested) |
| 11.1b | JFR profile of the tree reveal | |
| 11.1c | Fix from the profile | Hypothesis 1 applied without a profile: only the first 12 rows of a reveal animate (`TREE_ANIMATED_ROWS`, `Sidebar.kt`). To be measured; 11.1b and step 3.3 stay open if N6 still fails |
| 11.2 | Drag-out experiment (manual or scripted), then decide | Moved to its own plan: [drag-out-plan.md](drag-out-plan.md) (2026-12-21) |
| 11.3 | Clipboard picture check on the user's manager | Awaiting the user |
| 11.4 | Copy icon in the header | Done; awaiting the user's look |

---

## 6. Hand check after each phase (the user)

On the installed app (`packaging/install.sh`, or `--release` from Phase 4 on):
- right-click a file, the background and a sidebar folder; open a submenu;
- expand and collapse Home and one subfolder in the sidebar, several times;
- scroll a large folder in Details and Grid, gently and fast; hold the arrow keys;
- open Settings → System & About → Benchmark, run it, and save the result as JSON and as an image. In the save dialog, make a folder once with the New folder button and once with Ctrl+Shift+N;
- leave the app idle for 60 s and check CPU is at 0 in a task manager;
- from Phase 4 on: switch to another window for 10 s and come back, then scroll at once. It must feel the same as before;
- from Phase 5 on: Settings → Performance. The Animations switches work as before, and Motion style sits at the top of "Choose animations". Turn on Lower memory mode, restart, scroll a large Grid folder, then turn the mode off and restart.

---

## 7. Tracker

Fill in from the commands named in §4. "–" = not measured in that run.

| Run | N1 RSS focused 60 s | N1b RSS after focus loss | N3 PSS focused / away | N4 idle CPU | N5 score / worst row missed/s (refocus run) | N6 tree: missed/s, worst | N7 file menu / tree expand / navigate | N8 M1 / first content | N9 install s | N2 after use | N10 low memory RSS / LLVM maps |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Dolphin | | | | | – | – | – | | – | – | – |
| Baseline (after Phase 3, before 4.2) | | | | | | | | | | | – |
| After 4.2 flags | – | – | – | | | – | – | | – | – | – |
| After 4.3 memory return | | | | | | | – | | – | | – |
| Lower memory mode (5.4) | – | 213 MB (213, 230) | – / 190 MB | 10 ms | – | – | – | M1 1078 ms / first content 1763 ms | – | – | 213 MB / 0 maps |
| After 6.2 training (scratch `--release` install, 2026-12-21; the machine was not idle: another Wayfinder window and a browser were open) | 334 MB (391, 334) | 380 MB (385, 380) | 265 MB / 312 MB | 10 ms (20 ms with focus loss) | pending (user) | pending (user) | 22 / 0 / 0 ms | M1 551 ms / first content 812 ms (focus loss run: 525 / 926) | 19 s | 459 MB (the user, after use; met) | – |
| After 6.3 icons (if run) | | | | | | | | | | | – |
| After 6.5 lambdas (no AOT; reverted) | 418 MB (before 427) | – | 350 MB (before 358) | 10 ms | – | – | 51 / 0 / 21 ms (before 54 / 17 / 21) | M1 2356 ms (before 2544) | – | – | – |
| Final | | | | | | | | | | | |

**Reading of the 2026-12-21 numbers:** N1 (334 MB) is below §1.2's 376–456 MB by at least 42 MB (met). N10 met. N7 met. **N1b not met: 380 MB against ≤ 330 MB**, and it does not match the 270 MB seen earlier. On the same day and the same Downloads folder (unchanged since 2026-12-19), the older installed build gave 340 MB / PSS 270 MB with focus loss (2 runs: 340, 350), so the machine's state (another Wayfinder window and a browser were open, 1.5–1.7 GB free) moves the figure by about 40 MB; the code is not shown to be the cause, and not shown to be innocent. Repeat on an idle machine (close the other Wayfinder window and the browser) before acting on 4.4.

**Checklist:** [x] 1.1 · [x] 1.2 · [x] 1.3 · [x] 1.4 · [x] 2.1 · [x] 2.2 · [x] 3.1 · [x] 3.2 · [ ] 3.3 (gate) · [x] 4.1 · [x] 4.2 · [x] 4.3 · [ ] 4.4 (gate) · [x] 5.1 · [x] 5.2 · [x] 5.3 · [x] 5.4 (in-app run pending) · [x] 6.1 · [x] 6.2 · [x] 6.3 (skipped, N7 met) · [x] 6.4 (skipped) · [x] 6.5 (measured, reverted) · [ ] 7

---

## 8. Suggested commit messages (the user commits)

| Phases | Message |
|---|---|
| 1 | `Own save dialog for benchmark results, with New folder; fix crash on save` |
| 2 | `Benchmark result modal in Material 3: score ring, grades, bars` |
| 3 | `Benchmark the sidebar tree; tree rows skip unchanged recomposition` |
| 4 | `Memory: return memory when unused (GC and malloc_trim on focus loss or quiet), heap free ratios, compact headers; PSS, BLUR, LOW_MEMORY in bench.sh` |
| 5 | `Settings → Performance: Lower memory mode (CPU drawing, smaller thumbnail cache); Animations and Motion style moved there` |
| 10 | `Move data/ and ui/ files into feature folders (no behaviour change)` |
| 6 | `First use: timed training steps, menus/tree/scroll in AOT training, faster training at install` (plus `…, lambdas as classes` if 6.5 is kept) |

---

## 9. Review log

The draft was checked three times before saving, and the update after the user's answers once more (round 4). Each round lists what it found and what changed. Step numbers in rounds 1–3 have been updated to the current numbering. Items that the update replaced are marked **(superseded)**, with a pointer to round 4.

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
6. **Side effects in menu builders.** `fileMenu` starts Open With lookups and `backgroundMenu` starts template scans. Fine in training (real usage does the same), but not in an off-thread warm-up at every start, so 6.3 lists the icons instead of calling the builders.
7. **(superseded, round 4 item 1)** **Smoothness against memory.** A 16 MB start heap means more young collections while scrolling. 4.2 gates on N5 with a fallback ladder (`-Xms48m`, then no `-Xms`).
8. **(superseded, round 4 item 1)** **Idle CPU.** The periodic G1 collection and native trim wake up while idle. They're limited by N4 with a fallback (longer intervals, then no periodic GC).
9. **AOT and flags.** `UseCompactObjectHeaders` must match between cache creation and use. Because the flags live in `wayfinder.cfg`, `install.sh` creates the cache with them; 4.2's "If it fails" covers a creation failure.
10. `bench.sh dolphin` refuses while the Dolphin daemon runs; 4.1 says how to quit it.
11. **Measurement on the wrong build.** The user's first-use numbers came from builds without an AOT cache. N7 is defined on the installed `--release` build, and 6.5 uses the no-AOT build on purpose.
12. `Dialog.Delete` was considered for training and left out: one wrong call would delete a file.
13. Duplicate places (Home pinned) are removed with `distinct()`.

### Round 3: is it ready for a cheaper model, and does it go far enough on first use and memory?
1. Every step names its files, gives complete code or an exact replacement, and has Verify, Pass and If-it-fails. Each phase ends with a status table.
2. Gated steps (3.3, 4.4, 6.3, 6.4) state their condition as a number from §4, so the implementer never decides alone whether to run them.
3. **Simpler where possible** (New folder was added later, Q2): the save dialog has no file list and no hidden toggle; it reuses `naturalCompare` and the app's pins. The JSON button stays a single-statement inline handler, as `clean_monolith.md` requires.
4. **Measured and dropped:** `MALLOC_ARENA_MAX` (−7 MB, needs launcher plumbing), SerialGC (−5 MB, pause risk), C1-only (slower everywhere), `-Xmx` (no gain).
5. **First use, as far as measurement supports it:** named, timed training steps; training that covers menus, the visible tree, scrolling and dialogs; icon warm-up and lambda classes as measured experiments; GPU warm-up only after asking. Rejected: lowering JIT thresholds (more compiled code and memory, gain unclear while AOT method profiles already start compilation earlier).
6. **Memory, honestly:** the plan says plainly that 130 MB isn't reachable on the JVM with Skia, gives the measured breakdown and the realistic floors, adds PSS so the comparison with Dolphin is fair, and leaves CPU rendering (the only route below ≈ 300 MB) to the user's decision. The user chose it as an opt-in mode (Phase 5).
7. Phase order was changed: memory flags (Phase 4) now come before first-use work (now Phase 6), because the AOT cache depends on the flags.
8. Plan 1 gets a one-line pointer, nothing more (surgical).
9. **Keyboard paths** (`CONTRIBUTING.md`): the save dialog works fully from the keyboard (Tab, Enter, Esc, Alt+Up, Ctrl+Shift+N, typed paths). These keys apply only inside the dialog, so the F1 sheet and the palette, which list global shortcuts, don't change.
10. **(superseded, round 4 item 1)** **Targets that can be met:** N1 (≤ 330 MB) sits between the measured 304–331 MB; 4.2 says what to do between 330 and 360 MB instead of leaving it to judgement.
11. `hardcut.md` added to the reading list; the plan keeps no old path (the AWT dialog and the old layout are deleted in the step that replaces them).

### Round 4: the update after the user's answers (Q2, Q3, Q4, Q5, Q8, Q9)

What changed:
1. **Q4 applied to all of Phase 4, not only to the cache.** Dropped:
   - `-Xms16m`, which means more collections during startup and the first scrolls;
   - the periodic G1 collection and the periodic native trim, which run while the user works;
   - the 64 MB thumbnail cache.

   Added 4.3, `MemoryReturn`: a collection and trim when every window has been unfocused for 3 s, and a trim alone after 30 s without input. N5 got stricter: within the baseline's own spread, plus a refocus run.

   The targets were re-derived from measurements instead of carried over:
   - N1 is now relative to the baseline;
   - N1b ≤ 330 MB, from §1.2's best runs;
   - N2 ≤ 550 MB, from §1.1's 549 MB after a collection and trim with the 160 MB cache kept.

   The first draft's 420 MB depended on the smaller cache.
2. **Q5 became Phase 5:**
   - a Performance section with the Animations card, moved unchanged, and a Lower memory mode;
   - the mode means CPU drawing, a 32 MB thumbnail cache, one large decode at a time, and a collection when idle;
   - it applies from the next start, because the drawing method can't change for an open window.

   Old step 4.5 (measure only) became 5.4.
3. **Q2:** New folder, through a button and Ctrl+Shift+N. It reuses `NameDialog` (made `internal`) instead of a second name dialog, and adds `SaveTarget.createFolder` with a test.
4. **Q8:** the wider training stays in `install.sh` at 150 ms per step with fewer repeats: ≈ 10 s instead of ≈ 18 s, which is N9. The 350 ms pace is only in `bench-firstuse.sh`. Q12 asks whether this reading is right.
5. **Renumbering:** the old Phase 5 is now Phase 6 and the old Phase 6 is now Phase 7. All references in §2, §4, §7, §8 and rounds 1–3 are updated.

What the grilling found, and the fix:
1. **The JMX route to the native trim** (`DiagnosticCommand` through the platform MBean server) would need the `jdk.management` module and load the JMX classes, which costs memory and a slow first call. Replaced by a direct `malloc_trim` call through `java.lang.foreign`. It needs no new module, only the native-access flag the launcher already passes. On Windows the lookup finds nothing and only the collection runs.
2. **A window that is never touched would never return anything.** The first sketch waited for input before arming the quiet check, so `bench.sh` (no input) would measure nothing. Start-up now counts as use, and `install()` arms the first check.
3. **`schedule` overloads:** a bare lambda can be ambiguous between `Runnable` and `Callable`, so every call writes `Runnable { … }`.
4. **Wayfinder's own windows and dialogs:** focus moving into a Compose dialog window, or between two Wayfinder windows, sends a deactivation. The away check runs 3 s later and only if no Wayfinder window is active, so these never collect.
5. **Order in `main()`:**
   - `install()` touches the AWT toolkit, so it goes after `setNativeBackground` and `nameWindowClass`, which already set AWT up;
   - the drawing-method property goes right after `SharedUi.init()`, before any window or Skia layer;
   - 5.4 verifies it by counting `libLLVM` mappings.
6. **bench.sh focus loss:** the first sketch gave focus back at once, so the away return would run before start-up work (listing, thumbnails) finished. Now focus goes back 10 s after the window appears. "memory returned N×" in each run line shows that the return happened exactly once. The If-it-fails covers a pointer resting on the new window.
7. **The focus came back to nothing after New folder.** Without a fix, Enter wouldn't save until a click. The focus request is now keyed on `naming`, so the name field gets focus at the start and again after the name dialog closes.
8. **A collection during the in-app benchmark** if the user leaves mid-run: accepted and written down, because leaving disturbs the run anyway. No hook was added.
9. **The quiet trim while focused** doesn't stop the UI thread. Wayfinder has no video playback that runs without input. Checked: no player in `src/main`.
10. **`SettingsAndIntegrationsTest`** visits every section for 48 dp touch targets, so the new section is tested without a new test. The moved card passed there before.
11. **N9 could fail through cache creation** rather than training, because more recorded classes make a bigger cache. The If-it-fails says to report both parts.
12. **Lower memory mode and tearing:** CPU drawing may not wait for the display's refresh. 5.4 asks for it to be watched and reported, not gated, because the mode is opt-in.
13. Superseded items in rounds 2 and 3 are marked, not deleted, so the reasoning stays readable.

### Round 5: the second round of answers (Q10–Q13)

What changed:
1. **Q11:** Motion style moved into the "Choose animations" tile of the Animations card. Its own card left Appearance. Step 5.3 now writes out the whole card instead of saying "move it unchanged", because its inside changed.
2. **Q12:** the faster training at install is confirmed. N9 now states the user's rule.
3. **Q10, Q13:** defaults kept. The Benchmark card stays in System & About, and Lower memory mode leaves animations alone.

What the grilling found, and the fix:
1. **Greyed-out chips have no place in the tile.** Today the Motion style chips are disabled when Animations is off. The tile is only composed while Animations is on, so `enabled = uiPrefs.animations` would always be true. It's removed, and the hand check confirms that the tile, Motion style included, hides when Animations is off.
2. **The opt-in annotation and `btnMod` go with the chips.** `FlowRow` needs `@OptIn(ExperimentalLayoutApi::class)`, and the chips use `btnMod` for 48 dp targets. Both are now declared on `PerformanceSettingsContent`. The leftover `btnMod` or `cs` in `AppearanceSettingsContent` gets deleted if it's unused.
3. **The deleted range grew:** it now starts at `// MOTION STYLE` (about line 686), not at `// ANIMATIONS`, so the cut leaves no orphan card.
4. **The 48 dp test is unaffected:** the tile is closed by default, and the chips keep their 48 dp minimum anyway.
