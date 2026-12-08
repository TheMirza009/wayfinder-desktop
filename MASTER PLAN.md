# MASTER PLAN: Wayfinder desktop port

Port Wayfinder (Android, Kotlin, Jetpack Compose) to a desktop-only Compose Desktop (JVM) app for Linux, then make it a daily driver.

- **Source of truth for what moves, changes or goes:** [docs/desktop-port-audit.md](docs/desktop-port-audit.md). This plan turns that audit into ordered, checkable work.
- **Written:** 2026-12-07, against branch `desktop-port` at commit `c374bcd`.
- **Who implements it:** an LLM coding agent, one phase at a time, with the user committing between phases.

---

## Table of contents

- [Part A: Read this first](#part-a-read-this-first)
- [Part B: Locked decisions](#part-b-locked-decisions)
- [Part C: Verified facts](#part-c-verified-facts)
- [Part D: Global rules and the error-to-fix table](#part-d-global-rules-and-the-error-to-fix-table)
- [Phase 0: Preflight](#phase-0-preflight)
- [Phase 1: Build cutover and placeholder window](#phase-1-build-cutover-and-placeholder-window)
- [Phase 2: Platform layer and data roots](#phase-2-platform-layer-and-data-roots)
- [Phase 3: Desktop data layer](#phase-3-desktop-data-layer)
- [Phase 4: BrowserViewModel surgery](#phase-4-browserviewmodel-surgery)
- [Phase 5: UI port](#phase-5-ui-port)
- [Phase 6: App shell (milestone 1)](#phase-6-app-shell-milestone-1)
- [Phase 7: Daily driver](#phase-7-daily-driver)
- [Phase 8: Quick Look and previews](#phase-8-quick-look-and-previews)
- [Phase 9: Network shares](#phase-9-network-shares)
- [Phase 10: Cloud accounts](#phase-10-cloud-accounts)
- [Phase 11: Packaging and performance](#phase-11-packaging-and-performance)
- [Phase 12: Cleanup and test debt](#phase-12-cleanup-and-test-debt)
- [Part E: Performance rules](#part-e-performance-rules)
- [Part F: Troubleshooting](#part-f-troubleshooting)
- [Part G: Grilling record](#part-g-grilling-record)
- [Part H: Implementation tracker](#part-h-implementation-tracker)

---

## Part A: Read this first

### A.1 How to work through this plan

1. Do the phases **in order**. Never start a phase until the previous phase's **gate** passes.
2. Inside a phase, do the steps **in order**. Each step says which files it touches.
3. After every step, run the step's **verify** command. If it fails, fix it before moving on.
4. At the end of each phase:
   1. Run the phase gate commands.
   2. Tick the boxes in [Part H](#part-h-implementation-tracker) for that phase, and fill in its notes.
   3. Print the **phase summary table** (template in [A.5](#a5-phase-summary-template)) in chat.
   4. Ask the user to commit, giving the suggested commit message. **Do not run git yourself.**
5. Paths in this plan are relative to the repository root, `/home/themirza009/Projects/wayfinder-desktop`, unless they start with `/` or `~`.
6. "Kotlin root" means `app/src/main/kotlin/com/droid/wayfinder/`. "Test root" means `app/src/test/kotlin/com/droid/wayfinder/`.

### A.2 Project rules you must follow

These come from `AGENTS.md`, `CONTRIBUTING.md` and `docs/workflows/`. Read those files once in Phase 0.

- **Git:** run only read-only git commands (`git status`, `git diff`, `git log`). Never `git add`, `commit`, `mv`, `rm`, `checkout`, `stash`, `push`. Delete and move files with plain `rm` and `mv`.
- **GitHub:** read-only `gh` commands only. Give any write command to the user.
- **New Kotlin files** start with this header:

  ```kotlin
  // Copyright 2026 The Wayfinder Authors
  // SPDX-License-Identifier: Apache-2.0
  ```

- **Surgical changes:** change only what the step asks. Do not reformat, rename or "improve" nearby code. Remove only the imports, variables and functions that your change made unused.
- **Hard cut:** no Android compatibility code, no migration of Android settings, no fallback paths that keep old behaviour alive. When a feature is deleted, delete its code, its UI entry points and its state fields in the same phase.
- **No new dependencies** beyond the ones this plan names. If you think you need one, stop and ask.
- **UI (Compose) rules** (the Compose version of `docs/workflows/clean_monolith.md`): while porting, keep composable trees as they are. Do not extract new composables, do not split trees into helper functions, do not reorder UI sections. Change only the Android API usage.
- **Business logic rules** (`docs/workflows/class_refactor.md`): when this plan asks for a new class, keep it small, put tuneable numbers in a `// ── Control Panel ──` block at the top, and use clear names. Do not restructure existing classes beyond what a step asks.
- **Pure logic** goes in `data/` with unit tests (CONTRIBUTING rule 2).

### A.3 Stop and ask the user when

- A step's instructions do not match what you find in the code (a function is missing, a file looks different).
- A gate fails and the fix is not covered by this plan or [Part F](#part-f-troubleshooting).
- You would need a new dependency, a new external tool, or a change to the user's system settings.
- You would need to search outside this repository.
- A step needs a user action (installing a package, committing, testing in the running app).

Write the question in one or two sentences, name the file and step, and wait.

### A.4 Commands

All commands run from the repository root.

| Purpose | Command |
|---|---|
| Compile main code | `./gradlew :app:compileKotlin` |
| Compile and run tests | `./gradlew :app:test` |
| Full check (gate) | `./gradlew :app:build` |
| Launch the app | `./gradlew :app:run` |
| Launch with a start folder | `./gradlew :app:run --args="/etc"` |
| List compile errors only | `./gradlew :app:compileKotlin 2>&1 \| grep '^e:'` |
| Count compile errors per file | `./gradlew :app:compileKotlin 2>&1 \| grep -oE '^e: file://[^:]+' \| sort \| uniq -c \| sort -rn` |

Until Phase 1 finishes, the old Android commands (`./gradlew assembleDebug`, `testDebugUnitTest`) still exist. After Phase 1 they do not.

`./gradlew :app:run` opens a window on the user's screen. Only run it when a step says so, and close it afterwards (it ends when the window closes).

### A.5 Phase summary template

Print this at the end of every phase:

```markdown
### Phase N summary

| Phase | Status | Gate | Notes |
|---|---|---|---|
| 0 Preflight | ✅ Done | passed | |
| 1 Build cutover | ✅ Done | passed | |
| 2 Platform layer | 🔄 In progress | – | |
| 3 … | ⬜ Not started | – | |

**This phase:** what changed (files added / edited / deleted, counts).
**Tests:** N passed, 0 failed (command used).
**Left in the port gate:** N main files, N test files.
**Open questions for the user:** none / list.
**Suggested commit message:** `…`
```

---

## Part B: Locked decisions

These are decided. Do not revisit them. If one blocks you, stop and ask.

| # | Decision | Detail |
|---|---|---|
| D1 | **Single Gradle module, Kotlin/JVM + Compose Desktop** | Keep the `app` module, package `com.droid.wayfinder` and the `app/src/main/kotlin` layout, so upstream diffs still apply to the same paths. Not Kotlin Multiplatform. |
| D2 | **Toolchain** | Gradle wrapper **9.9.3**, Gradle runs on the system JDK 27, code compiles with a **JDK 25** toolchain, Kotlin **2.4.21**, Compose Multiplatform **1.13.0**. |
| D3 | **Libraries** | material3 `1.13.0`, material-icons-extended `1.7.3`, lifecycle `2.11.0` (`org.jetbrains.androidx.lifecycle`), coroutines `1.11.0` (+ `kotlinx-coroutines-swing`), coil-compose `3.6.3`, icu4j `79.1`, org.json `20260814`, kxml2 `2.3.0` (moves from test to main: `WebDavXml` needs an XmlPullParser at run time), androidx.annotation `1.9.1`, guava `33.7.2-jre` (the JVM flavour of the same version). Kept as they are: smbj, dcerpc, bcprov, okhttp, commons-net, commons-compress, slf4j-nop. Added later: metadata-extractor `2.22.0` (Phase 3), pdfbox `3.0.8` (Phase 8). Removed: every `androidx.*` Android library, media3, exifinterface, coil-video, Robolectric, androidx.test. |
| D4 | **Strings** | `res/values/strings.xml` stays the source. A Gradle task generates `com.droid.wayfinder.R` (`R.string.x` as `Int`) and a string table. `getString` / `stringResource` live in `com.droid.wayfinder.platform`. Call sites keep `R.string.x`; only imports change. |
| D5 | **Settings storage** | `platform/Prefs`: JSON files in `$XDG_CONFIG_HOME/wayfinder/`, same method names as `SharedPreferences`, atomic writes on a background thread. |
| D6 | **Secrets** | `SecretBox` keeps its API. Its AES key is stored once in the desktop keyring through `secret-tool` (libsecret). If the keyring is unavailable, encryption fails and nothing is stored in plain text. |
| D7 | **Paths and folders** | XDG base dirs through `platform/AppDirs` (config, cache, data). Home replaces Android's "Internal storage". |
| D8 | **Opening files** | `xdg-open <path>`. "Open with" lists apps from `gio mime` and launches with `gio launch` (Phase 7). |
| D9 | **Trash** | The freedesktop.org trash. In-app code reads and restores `~/.local/share/Trash` directly; moving to trash uses `gio trash` (it handles other drives). `gio trash --list` is **not** used: it was seen to miss items. |
| D10 | **Windows** | Normal decorated system window. The tab strip is a plain row inside the window. `Ctrl+N` opens another window in the same process. Tab tearing and moving tabs between windows are deleted. |
| D11 | **Back / Escape** | `platform/BackHandler` (same signature as the Android one), dispatched by the window on Escape. Compose's own desktop `BackHandler` was tested and did **not** fire on Escape. |
| D12 | **View model hosting** | Plain `androidx.lifecycle.ViewModel` per window, created through a `ViewModelStore` that is cleared when the window closes. No `SavedStateHandle`. |
| D13 | **Port gate** | Files not yet ported are excluded from compilation by two lists in `app/build.gradle.kts`. The build is green at the end of every phase. Lists must be empty by the end of Phase 12. |
| D14 | **Deleted features** | Picker mode, phone/MTP/Bluetooth, Storage Access Framework, Google Drive, Android Linux VM, work profiles, APK install/inspection, launcher shortcuts, share sheet, tab tearing, Android status bar hiding, default-handler dialog, Quick Share. |
| D15 | **Tests** | JUnit 4 + `org.jetbrains.compose.ui:ui-test-junit4` (desktop). Robolectric is removed. |
| D16 | **Theme "System" mode** | Reads `gsettings get org.gnome.desktop.interface color-scheme` once at start (`'prefer-dark'` means dark). Dynamic colour is dropped; the static light and dark schemes in `Theme.kt` are used. |
| D17 | **Escape never navigates** | On Android, Back also went back in folder history. On desktop, Escape only cancels things (menus, address editing, selection, search, Quick Look). Folder history stays on `Alt+←`/`Alt+→` and the mouse back/forward buttons. The window forwards Escape to `BackDispatcher` only when nothing inside the window used the key. |
| D18 | **Media metadata** | Image metadata through `metadata-extractor`; audio/video metadata through the `ffprobe` command (already installed). Both are ported in Phase 3, because `AppState`, `BrowserViewModel` and `Dialogs` use their data classes. Only the Quick Look UI waits for Phase 8. |

---

## Part C: Verified facts

These were tested in a scratch copy on this machine on 2026-12-07. Rely on them.

| Fact | How verified |
|---|---|
| Gradle 9.9.3 runs on JDK 27 | scratch build |
| Kotlin 2.4.21 + Compose 1.13.0 + material3 1.13.0 + lifecycle 2.11.0 + coroutines-swing 1.11.0 + coil 3.6.3 compile together | scratch build |
| The string generator in Phase 1 parses all 708 strings; `%%`, `&amp;` and `%1$d` come out right | unit test |
| `Prefs` round-trips values and writes JSON atomically | unit test |
| `lstat` through `Files.readAttributes(path, "unix:mode,…", NOFOLLOW_LINKS)` reports `S_IFREG` and `S_IFLNK` correctly | unit test |
| `platform/BackHandler`: newest enabled handler wins, disabled handlers are skipped | unit test |
| Compose desktop UI tests (`createComposeRule`) run headless in `./gradlew test` | unit test |
| `ViewModelStore` + `ViewModelProvider.create` + `viewModelScope` + `collectAsStateWithLifecycle` compile on desktop | scratch build |
| `kotlin { sourceSets main/test kotlin.exclude(...) }` port gate keeps broken files out of the build | scratch build |
| `compose.desktop.application` + `createDistributable` produces a runnable app folder (180 MB with all JDK modules) | scratch build |
| `compose.desktop.currentOs`, `linux_x64` and `uiTestJUnit4` accessors are **deprecated**; use direct coordinates | scratch build warnings |
| `tasks.registering` delegate syntax is deprecated in Gradle 9.9; use `tasks.register<T>("name")` | scratch build warning |
| `gio trash` refuses files on `/tmp` ("system internal mounts") | manual test |
| `gio trash --list` missed a trashed dot-file on the second call | manual test |
| Freedesktop trash items: `~/.local/share/Trash/files/<name>` + `~/.local/share/Trash/info/<name>.trashinfo` | manual test |
| `gsettings` exists and returns `'prefer-dark'` here | manual check |
| Installed: `gio` 2.90.1, `xdg-open`, `secret-tool`, `avahi-browse`, `ffprobe`, `udisksctl`. Not installed: `rclone`, `ffmpegthumbnailer` | `command -v` |
| Gradle 9.9.3 bin zip SHA-256: `4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b` | sha256sum against services.gradle.org |

**Not verified:** JDK 25 itself (not installed yet; Phase 0 gates on it), the app window on Hyprland/XWayland, drag and drop with native Wayland apps, `secret-tool` round trip, `avahi-browse` output parsing.

---

## Part D: Global rules and the error-to-fix table

### D.1 The port gate

`app/build.gradle.kts` holds two lists:

```kotlin
val notYetPorted = listOf( /* main files, relative to app/src/main/kotlin */ )
val testsNotYetPorted = listOf( /* test files, relative to app/src/test/kotlin */ )
```

- A file in a list is not compiled.
- "Port a file" = remove it from the list, run `./gradlew :app:compileKotlin`, fix every error in that file using the table below, repeat until clean.
- Port files **in the order the phase gives**. A file usually fails because something it uses is still in the list. Port the dependency first.
- Never add a file back to the list to make an error go away, unless the step says so.

### D.2 Error-to-fix table

Use this for every file you port. If an error is not covered here or in the phase, stop and ask.

| Error mentions | Replace with |
|---|---|
| `import androidx.compose.ui.res.stringResource` | `import com.droid.wayfinder.platform.stringResource` |
| `context.getString(id, …)`, `app.getString(…)`, `ctx.getString(…)` | `getString(id, …)` (import `com.droid.wayfinder.platform.getString`) |
| `Context.icuString(id, …)`, `app.icuString(…)` | `icuString(id, …)` (top-level function in `ui/I18n.kt` after Phase 5) |
| `import androidx.activity.compose.BackHandler` | `import com.droid.wayfinder.platform.BackHandler` |
| `android.icu.text.X` | `com.ibm.icu.text.X` (same class name and API) |
| `app.cacheDir`, `context.cacheDir` | `AppDirs.cache` |
| `Environment.getExternalStorageDirectory()` | `AppDirs.home` |
| `Environment.DIRECTORY_DOWNLOADS` | `"Downloads"` |
| `android.os.SystemClock.elapsedRealtime()` | `System.nanoTime() / 1_000_000L` |
| `android.util.Base64.encodeToString(b, NO_WRAP)` / `decode(s, NO_WRAP)` | `java.util.Base64.getEncoder().encodeToString(b)` / `java.util.Base64.getDecoder().decode(s)` |
| `LocalContext.current` used only for Coil `ImageRequest.Builder(ctx)` | `coil3.compose.LocalPlatformContext.current` |
| `LocalContext.current` for anything else | delete the line; the code that used it is in a deleted feature or is replaced by a step |
| `LocalConfiguration.current.screenWidthDp` | `with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value.toInt() }` |
| `LocalConfiguration.current.screenHeightDp` | `with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp().value.toInt() }` |
| `val config = LocalConfiguration.current` followed by `config.screenWidthDp` / `config.screenHeightDp` | delete the `config` line and use the two rows above at each use |
| `securePolicy = SecureFlagPolicy.SecureOn` in `DialogProperties(…)` | delete that argument (desktop has no screenshot-blocking flag) |
| `DialogWindowProvider`, `WindowManager.LayoutParams.FLAG_SECURE` | delete the whole `LaunchedEffect`/`DisposableEffect` that uses them |
| `LocalConfiguration.current.locales…` | `java.util.Locale.getDefault()` |
| `LocalView.current` | delete; the code that used it (insets, drag shadows, display ids) is deleted |
| `android.view.Display.DEFAULT_DISPLAY` default parameters | delete the parameter, its uses and the menu items that move tabs to displays |
| `PointerIcon(AndroidPointerIcon.…)` | `PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR))` (horizontal resize) |
| `Toast.makeText(ctx, msg, …).show()` in UI code | send the message to the same snackbar that handles `UiEvent.Toast` in `AppRoot` (search `is UiEvent.Toast ->`) |
| `MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)` | `java.nio.file.Files.probeContentType(java.nio.file.Paths.get("x.$ext"))` |
| `android.net.Uri` in kept code | the code path is for content URIs. Delete it, or use a `String` path where the step says |
| `SafMount`, `SafLabels`, `SafFileSystem`, `DocFileSystem`, `SystemDocumentsBridge`, `DiscoveredRoot`, `DriveAccount`, `DriveRestFileSystem`, `GoogleDriveManager`, `PairedPhone`, `PhoneTransport`, `PhoneDetector`, `PhoneFileSystem`, `GooglebookEcosystem`, `WorkProfileTarget`, `PickerRequest`, `PickerMode`, `MimeFilter`, `ApkInfo`, `ApkInspector`, `AppShortcuts`, `AppShortcutSpec`, `AppShortcutSync`, `LocalUriResolver`, `IntentGuard`, `WayfinderFileProvider`, `MainActivity` | deleted in Phase 1. Delete the field, parameter, branch, statement or UI element that uses them; keep everything else in the function |
| `hasSelfReadUriGrant`, `hasSelfWriteUriGrant`, `isStagedCacheFile`, `resolveReturnUri` | content-URI helpers deleted with `AppRoot.kt`'s Android tail (6.1). Delete the code that calls them |
| `FsPath.isSaf`, `isDoc`, `isGdrive`, `isPhone`, `PHONE_ROOT`, `RemoteUri.SAF_SCHEME`, `DOC_SCHEME`, `GDRIVE_SCHEME`, `PHONE_SCHEME` | removed in Phase 2. Delete the `if`/`when` branch that tests for them (keep the other branches) |
| `MainActivity.isSupportedArchiveName(name)` | `FsPath.isSupportedArchiveName(name)` (moved in Phase 2) |
| `MainActivity.isApkName`, `isSingleApkName`, `APK_MIME` | delete the APK branch; treat the file as an ordinary file |
| `@StringRes`, `@VisibleForTesting`, `@DrawableRes` | keep: `androidx.annotation` is a dependency (D3) |
| `androidx.annotation.OptIn` with media3 `UnstableApi` | the code is media3; it is replaced in step 3.7 |

### D.3 Naming of things that change meaning

- **"Primary storage"** in code (`primary`, `primaryRootPath`, `primaryStorageRoot`) now means the user's home folder (`AppDirs.home`).
- **`hideStatusBar`** (Android system status bar) is deleted. **`statusBarVisible`** (Wayfinder's own bottom status bar) is kept. Do not confuse them.
- **`secondaryWindow`** is kept: windows opened with `Ctrl+N` are secondary and do not save their tabs.

---

## Phase 0: Preflight

**Goal:** the machine and the repository are ready, and the implementer knows the rules.

**Touches:** nothing in the repository.

### Steps

0.1 **User action.** Ask the user to install JDK 25 (do not change the system default Java):

```bash
sudo pacman -S --needed jdk25-openjdk
```

0.2 **User action.** Ask the user to commit `MASTER PLAN.md` (the audit and workflow docs are already committed), so every phase starts from a clean tree. Suggested message: `Add desktop port master plan`.

0.3 Verify JDK 25:

```bash
ls /usr/lib/jvm/
/usr/lib/jvm/java-25-openjdk/bin/java -version
```

Expected: a `java-25-openjdk` folder and a version line starting `openjdk version "25`. If missing, **stop and ask**.

0.4 Verify the tree is clean and record the baseline:

```bash
git status --short
find app/src/main/kotlin -name '*.kt' | wc -l      # expect 82
find app/src/test/kotlin -name '*.kt' | wc -l      # expect 100 (99 under com/droid/wayfinder + the helper com/hierynomus/smbj/share/TestSmbFile.kt)
```

If `git status` shows changes, ask the user whether to continue.

0.5 Read `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/claude.md`, `docs/workflows/class_refactor.md`, `docs/workflows/clean_monolith.md`, `docs/workflows/hardcut.md` and `docs/desktop-port-audit.md`.

### Gate

- [ ] JDK 25 present. Tree clean. Baseline counts recorded in the tracker.

---

## Phase 1: Build cutover and placeholder window

**Goal:** the Android build is replaced by Kotlin/JVM + Compose Desktop. Android-only files are deleted. A placeholder window opens. Everything not yet ported sits in the port gate.

**Touches:** `gradle/wrapper/gradle-wrapper.properties`, `gradle/libs.versions.toml`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle.properties`, `app/src/main/**` (deletes), new `platform/Strings.kt`, new `Main.kt`, `AGENTS.md`, `CONTRIBUTING.md`, tests (deletes).

### 1.1 Update the Gradle wrapper

```bash
./gradlew wrapper --gradle-version 9.9.3 --distribution-type bin \
  --gradle-distribution-sha256-sum 4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b
./gradlew --version
```

**Verify:** the second command prints `Gradle 9.9.3`. (The first command still runs the old Android build's configuration; that is fine and was verified to work on JDK 27.)

### 1.2 Replace `gradle/libs.versions.toml`

Replace the whole file with:

```toml
[versions]
kotlin = "2.4.21"
compose = "1.13.0"
material3 = "1.13.0"
materialIcons = "1.7.3"
lifecycle = "2.11.0"
coroutines = "1.11.0"
coil = "3.6.3"
icu4j = "79.1"
orgJson = "20260814"
androidxAnnotation = "1.9.1"
junit = "4.13.2"

[libraries]
compose-desktop-linux = { module = "org.jetbrains.compose.desktop:desktop-jvm-linux-x64", version.ref = "compose" }
compose-ui-test-junit4 = { module = "org.jetbrains.compose.ui:ui-test-junit4", version.ref = "compose" }
compose-material3 = { module = "org.jetbrains.compose.material3:material3", version.ref = "material3" }
compose-material-icons-extended = { module = "org.jetbrains.compose.material:material-icons-extended", version.ref = "materialIcons" }
lifecycle-viewmodel = { module = "org.jetbrains.androidx.lifecycle:lifecycle-viewmodel", version.ref = "lifecycle" }
lifecycle-runtime-compose = { module = "org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
kotlinx-coroutines-swing = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-swing", version.ref = "coroutines" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }
coil-compose = { module = "io.coil-kt.coil3:coil-compose", version.ref = "coil" }
icu4j = { module = "com.ibm.icu:icu4j", version.ref = "icu4j" }
org-json = { module = "org.json:json", version.ref = "orgJson" }
androidx-annotation = { module = "androidx.annotation:annotation", version.ref = "androidxAnnotation" }
junit = { module = "junit:junit", version.ref = "junit" }

[plugins]
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
compose-compiler = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
compose-multiplatform = { id = "org.jetbrains.compose", version.ref = "compose" }
```

### 1.3 Replace the root `build.gradle.kts`

```kotlin
// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.kotlin.jvm) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.compose.multiplatform) apply false
}
```

### 1.4 `settings.gradle.kts`

**No change.** Its repositories (Google with the `androidx`/`com.google` filter, the GCS Maven Central mirror, Maven Central, Gradle Plugin Portal) already serve every dependency in 1.2.

### 1.5 `gradle.properties`

Delete these lines and the comments directly above them. Leave everything else unchanged:

```properties
android.useAndroidX=true
android.nonTransitiveRClass=true
```

### 1.6 Replace `app/build.gradle.kts`

Replace the whole file with the following. The two port-gate lists are filled in step 1.9.

```kotlin
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(25) }

// Generates com.droid.wayfinder.R (string ids) and STRING_TABLE from res/values/strings.xml.
val generateStrings = tasks.register<GenerateStringsTask>("generateStrings") {
  source.set(layout.projectDirectory.file("src/main/res/values/strings.xml"))
  outputDir.set(layout.buildDirectory.dir("generated/strings/kotlin"))
}
kotlin.sourceSets["main"].kotlin.srcDir(generateStrings.map { it.outputDir })

dependencies {
  implementation(libs.compose.desktop.linux)
  implementation(libs.compose.material3)
  implementation(libs.compose.material.icons.extended)
  implementation(libs.lifecycle.viewmodel)
  implementation(libs.lifecycle.runtime.compose)
  implementation(libs.kotlinx.coroutines.swing)
  implementation(libs.coil.compose)
  implementation(libs.icu4j)
  implementation(libs.org.json)
  implementation(libs.androidx.annotation)

  implementation("com.hierynomus:smbj:0.14.0")
  implementation("com.rapid7.client:dcerpc:0.12.0")
  // dcerpc drags in guava 18 (CVE-2018-10237, CVE-2020-8908, CVE-2023-2976); it only uses stable io/base APIs.
  implementation("com.google.guava:guava:33.7.2-jre")
  // 1.80 is affected by CVE-2025-14813 (fixed in 1.80.2 / 1.81.1+).
  implementation("org.bouncycastle:bcprov-jdk18on:1.86")
  implementation("org.slf4j:slf4j-nop:1.7.36")
  // WebDAV (PROPFIND/GET/PUT/MKCOL/MOVE/DELETE) and FTP/FTPS network locations.
  implementation("com.squareup.okhttp3:okhttp:4.12.0")
  implementation("commons-net:commons-net:3.13.0")
  implementation("org.apache.commons:commons-compress:1.27.1")
  // XmlPullParser implementation for the WebDAV multistatus parser (Android had one built in).
  implementation("net.sf.kxml:kxml2:2.3.0")

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.compose.ui.test.junit4)
  testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
  testImplementation("org.apache.ftpserver:ftpserver-core:1.2.0")
}

configurations.all {
  // dcerpc drags in an old BouncyCastle that clashes with bcprov-jdk18on.
  exclude(group = "org.bouncycastle", module = "bcprov-jdk15on")
  // guava 18 (via dcerpc) already contains ListenableFuture.
  exclude(group = "com.google.guava", module = "listenablefuture")
}

tasks.test {
  maxHeapSize = "1536m"
  // Tests must never read or write the user's real ~/.config/wayfinder or ~/.cache/wayfinder (see AppDirs).
  val testDirs = layout.buildDirectory.dir("test-xdg").get().asFile
  systemProperty("wayfinder.configDir", testDirs.resolve("config").path)
  systemProperty("wayfinder.cacheDir", testDirs.resolve("cache").path)
  systemProperty("wayfinder.dataDir", testDirs.resolve("data").path)
}

compose.desktop.application {
  mainClass = "com.droid.wayfinder.MainKt"
  jvmArgs += listOf("-Dfile.encoding=UTF-8")
  nativeDistributions {
    targetFormats(TargetFormat.AppImage)
    packageName = "wayfinder"
    packageVersion = "3.1.0"
    includeAllModules = true
  }
}

// ── Port gate ─────────────────────────────────────────────────────────────
// Files not yet ported to desktop, relative to src/main/kotlin and src/test/kotlin.
// Remove a line when its file compiles. Both lists must be empty at the end of Phase 12.
val notYetPorted = listOf(
  // filled in step 1.9
)
val testsNotYetPorted = listOf(
  // filled in step 1.9
)
sourceSets {
  main { kotlin.exclude(notYetPorted) }
  test { kotlin.exclude(testsNotYetPorted) }
}

// ── String resources ──────────────────────────────────────────────────────
abstract class GenerateStringsTask : DefaultTask() {
  @get:InputFile @get:PathSensitive(PathSensitivity.RELATIVE) abstract val source: RegularFileProperty
  @get:OutputDirectory abstract val outputDir: DirectoryProperty

  @TaskAction fun generate() {
    val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(source.get().asFile)
    val nodes = doc.getElementsByTagName("string")
    val names = ArrayList<String>()
    val values = ArrayList<String>()
    for (i in 0 until nodes.length) {
      val element = nodes.item(i) as org.w3c.dom.Element
      names += element.getAttribute("name")
      values += unescape(element.textContent)
    }
    val dir = outputDir.get().asFile.resolve("com/droid/wayfinder").apply { deleteRecursively(); mkdirs() }
    dir.resolve("R.kt").writeText(buildString {
      append("// Generated from res/values/strings.xml. Do not edit.\npackage com.droid.wayfinder\n\nobject R {\n    object string {\n")
      names.forEachIndexed { i, name -> append("        const val $name = $i\n") }
      append("    }\n}\n")
    })
    dir.resolve("StringTable.kt").writeText(buildString {
      append("// Generated from res/values/strings.xml. Do not edit.\npackage com.droid.wayfinder\n\ninternal val STRING_TABLE: Array<String> = arrayOf(\n")
      values.forEach { append("    \"").append(kotlinLiteral(it)).append("\",\n") }
      append(")\n")
    })
  }

  // Android resource text rules: surrounding quotes keep whitespace verbatim, otherwise runs collapse to one space.
  private fun unescape(raw: String): String {
    val quoted = raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")
    val text = if (quoted) raw.substring(1, raw.length - 1) else raw.trim().replace(Regex("\\s+"), " ")
    val out = StringBuilder()
    var i = 0
    while (i < text.length) {
      val c = text[i]
      if (c != '\\' || i == text.lastIndex) { out.append(c); i++; continue }
      when (val next = text[i + 1]) {
        'n' -> out.append('\n')
        't' -> out.append('\t')
        'u' -> { out.append(text.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
        else -> out.append(next)
      }
      i += 2
    }
    return out.toString()
  }

  private fun kotlinLiteral(s: String) = buildString {
    for (c in s) when (c) {
      '\\' -> append("\\\\")
      '"' -> append("\\\"")
      '$' -> append("\\$")
      '\n' -> append("\\n")
      '\t' -> append("\\t")
      else -> append(c)
    }
  }
}
```

### 1.7 Delete Android-only files

Run from the repository root (`rm`, not `git rm`):

```bash
K=app/src/main/kotlin/com/droid/wayfinder
rm $K/MainActivity.kt $K/WayfinderFileProvider.kt $K/IntentGuard.kt $K/PrivilegedDocumentsAlias.kt \
   $K/DropboxOAuthCallbackActivity.kt $K/AppShortcutSync.kt
rm $K/data/AppShortcuts.kt $K/data/ApkInfo.kt $K/data/LocalUriResolver.kt $K/data/LocalMediaStoreUri.kt \
   $K/data/SafFileSystem.kt $K/data/SystemDocumentsBridge.kt $K/data/PhoneDetector.kt $K/data/PhoneFileSystem.kt \
   $K/data/GoogleDriveManager.kt $K/data/DriveRestFileSystem.kt $K/data/GooglebookEcosystem.kt \
   $K/data/Picker.kt $K/data/KeyboardShortcuts.kt
rm $K/ui/TabDragUi.kt
rm app/src/main/AndroidManifest.xml app/proguard-rules.pro
rm -r app/src/main/res/drawable app/src/main/res/mipmap-anydpi-v26 app/src/main/res/xml app/src/main/res/values-night
rm app/src/main/res/values/themes.xml
mkdir -p app/src/main/resources
mv app/src/main/assets/THIRD_PARTY_NOTICES.md app/src/main/resources/THIRD_PARTY_NOTICES.md
rmdir app/src/main/assets
```

Why `KeyboardShortcuts.kt` goes: its only user was `MainActivity` (Android's system shortcut helper). The in-app F1 sheet (`Dialog.Shortcuts`) is separate and stays.

**Verify:** `find app/src/main/kotlin -name '*.kt' | wc -l` prints **62**. `ls app/src/main/res/values` prints only `strings.xml`.

### 1.8 Delete tests whose subject was deleted

```bash
T=app/src/test/kotlin/com/droid/wayfinder
rm $T/data/ApkInfoTest.kt $T/data/LocalMediaStoreUriTest.kt $T/data/AppShortcutsTest.kt \
   $T/data/KeyboardShortcutsTest.kt $T/data/SafAndDocumentsProviderCoverageTest.kt \
   $T/GoogleDriveDiscoveryTest.kt \
   $T/qa/GooglebookEcosystemTest.kt $T/qa/AppShortcutsIntegrationTest.kt $T/qa/DocumentsContractPickerTest.kt \
   $T/qa/ApkInstallSupportTest.kt $T/qa/RunningWindowIntentTest.kt $T/qa/ManifestAndPrivacyPolicyTest.kt \
   $T/qa/AppBundleAndPlayDocsTest.kt $T/qa/CiWorkflowConfigTest.kt $T/qa/ReleaseBuildConfigTest.kt \
   $T/qa/TabTearingAndMovingUiTest.kt $T/qa/PhoneConnectionLifecycleTest.kt \
   $T/security/AppShortcutFuzzTest.kt $T/security/IntentTargetFuzzTest.kt $T/security/ReleaseConfigSecurityTest.kt
```

**Verify:** `find app/src/test/kotlin -name '*.kt' | wc -l` prints **80**.

### 1.9 Fill the port gate

Generate both lists, then paste them into `app/build.gradle.kts`:

```bash
cd app/src/main/kotlin && find . -name '*.kt' | sed 's|^\./||' | sort \
  | grep -vE '^com/droid/wayfinder/(ui/FocusCoordinator|data/MarqueeSelection|data/WebDavXml)\.kt$' \
  | sed 's/.*/  "&",/' ; cd - >/dev/null
cd app/src/test/kotlin && find . -name '*.kt' | sed 's|^\./||' | sort | sed 's/.*/  "&",/' ; cd - >/dev/null
```

Paste the first output inside `notYetPorted = listOf(…)` (expect **59** lines) and the second inside `testsNotYetPorted = listOf(…)` (expect **80** lines).

`FocusCoordinator.kt`, `MarqueeSelection.kt` and `WebDavXml.kt` stay out of the list: they compile on desktop untouched.

### 1.10 Add `platform/Strings.kt`

Create `app/src/main/kotlin/com/droid/wayfinder/platform/Strings.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import com.droid.wayfinder.STRING_TABLE

/** Text of string resource [id]; formats with [args] only when given, matching Android's getString. */
fun getString(id: Int, vararg args: Any): String =
    if (args.isEmpty()) STRING_TABLE[id] else String.format(STRING_TABLE[id], *args)

/** Compose counterpart of [getString]; drop-in for androidx.compose.ui.res.stringResource. */
@Composable
@ReadOnlyComposable
fun stringResource(id: Int, vararg args: Any): String = getString(id, *args)
```

### 1.11 Add a placeholder `Main.kt`

Create `app/src/main/kotlin/com/droid/wayfinder/Main.kt`. It is replaced in Phase 6.

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.droid.wayfinder.platform.stringResource

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        state = rememberWindowState(width = 1360.dp, height = 1000.dp),
        title = "Wayfinder",
    ) {
        MaterialTheme { Text(stringResource(R.string.app_name)) }
    }
}
```

### 1.12 Add the first platform test

Create `app/src/test/kotlin/com/droid/wayfinder/platform/StringsTest.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import com.droid.wayfinder.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringsTest {
    @Test fun plainStringIsReturnedUnformatted() =
        assertEquals("Wayfinder", getString(R.string.app_name))

    @Test fun formatArgumentsAndEscapedPercentSigns() =
        assertEquals("Interface zoom back to 100% (now 110%)", getString(R.string.palette_reset_zoom_desc, 110))

    @Test fun xmlEntitiesAreDecoded() =
        assertTrue(getString(R.string.batch_rename_mode_find_replace).contains("&"))
}
```

### 1.13 Update the verification commands in `AGENTS.md` and `CONTRIBUTING.md`

`./gradlew assembleDebug` and `./gradlew testDebugUnitTest` no longer exist. Replace only those commands with `./gradlew :app:build` (it compiles and runs all tests). Change nothing else.

- `CONTRIBUTING.md` line 19 becomes: "1. Build with `./gradlew :app:build`, which also runs the tests. It must pass before you open a PR."
- `AGENTS.md` lines 13–15 hold the user's own rules for agents. **Ask the user** to approve this exact edit before making it: "run both of these and make sure they pass:" → "run this and make sure it passes:", and the two command bullets → one bullet ``- `./gradlew :app:build` ``. Whatever the answer, verify with `./gradlew :app:build` from now on: the old commands no longer exist.
- `README.md` lines 200–201 (`build.sh assembleDebug` / `testDebugUnitTest`) are updated in Phase 12 with the rest of the README.

### Gate

```bash
./gradlew :app:build
./gradlew :app:run          # a window titled "Wayfinder" shows the text "Wayfinder"; close it
```

- [ ] `:app:build` passes (3 `StringsTest` tests).
- [ ] The placeholder window opens on Hyprland. If it is blank or grey, see [F.1](#f1-blank-or-grey-window).
- [ ] 62 main files, 59 in `notYetPorted`; 80 old test files, all in `testsNotYetPorted`.

**Suggested commit message:** `Switch build to Compose Desktop and remove Android-only code`

---

## Phase 2: Platform layer and data roots

**Goal:** the desktop replacements for Android services exist, and the data files that only needed those services compile with their tests.

**Touches:** new `platform/AppDirs.kt`, `platform/Prefs.kt`, `platform/PosixStat.kt`, `platform/BackHandler.kt`; edits to `data/FileInfo.kt`, `data/Sorting.kt`, `data/FsPath.kt`, `data/RemoteUri.kt`, `data/Models.kt`, `data/Settings.kt`, `data/ServerStore.kt`, `ui/SharedUi.kt`; tests.

### 2.1 Add `platform/AppDirs.kt`

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.io.File

/**
 * XDG base directories for Wayfinder (https://specifications.freedesktop.org/basedir-spec/).
 * The `wayfinder.*Dir` system properties exist only so `./gradlew test` never touches the user's real folders.
 */
object AppDirs {
    private const val APP = "wayfinder"
    val home: File = File(System.getProperty("user.home"))
    val config: File = resolve("wayfinder.configDir", "XDG_CONFIG_HOME", ".config")
    val cache: File = resolve("wayfinder.cacheDir", "XDG_CACHE_HOME", ".cache")
    val data: File = resolve("wayfinder.dataDir", "XDG_DATA_HOME", ".local/share")

    private fun resolve(property: String, variable: String, fallback: String): File {
        System.getProperty(property)?.let { return File(it).apply { mkdirs() } }
        val base = System.getenv(variable)?.takeIf { it.startsWith("/") }?.let(::File) ?: File(home, fallback)
        return File(base, APP).apply { mkdirs() }
    }
}
```

### 2.2 Add `platform/Prefs.kt`

Same API names as the `SharedPreferences` calls the code uses (`getString`, `getBoolean`, `getInt`, `getFloat`, `contains`, `all`, `edit().putX().remove().apply()`).

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors

/**
 * Small key-value store with the subset of the SharedPreferences API Wayfinder uses.
 * One instance per file per process; reads are in memory, writes are flushed atomically on a background thread.
 */
class Prefs private constructor(private val file: File) {
    private val values: MutableMap<String, Any> = load()

    val all: Map<String, Any> get() = synchronized(values) { HashMap(values) }
    fun contains(key: String) = synchronized(values) { key in values }
    fun getString(key: String, default: String?): String? = get(key) ?: default
    fun getBoolean(key: String, default: Boolean): Boolean = get(key) ?: default
    fun getInt(key: String, default: Int): Int = get<Number>(key)?.toInt() ?: default
    fun getFloat(key: String, default: Float): Float = get<Number>(key)?.toFloat() ?: default
    fun edit() = Editor()

    inner class Editor {
        private val changes = LinkedHashMap<String, Any?>()
        fun putString(key: String, value: String?) = apply { changes[key] = value }
        fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        fun putInt(key: String, value: Int) = apply { changes[key] = value }
        fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        fun remove(key: String) = apply { changes[key] = null }
        fun apply() {
            val snapshot = synchronized(values) {
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                JSONObject(values).toString()
            }
            writer.execute { write(snapshot) }
        }
    }

    private inline fun <reified T> get(key: String): T? = synchronized(values) { values[key] as? T }

    private fun load(): MutableMap<String, Any> {
        if (!file.isFile) return HashMap()
        val json = JSONObject(file.readText())
        return json.keySet().associateWithTo(HashMap()) { json.get(it) }
    }

    // Write to a temp file, then rename over the target, so a crash never leaves a half-written file.
    private fun write(text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        // Daemon thread: it must not keep the JVM alive after the last window closes.
        // Daemon threads keep running while shutdown hooks run, so the flush() in Main.kt's hook still completes.
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "prefs-writer").apply { isDaemon = true } }
        private val open = HashMap<String, Prefs>()

        /** The shared store `<dir>/<name>.json` (one instance per file). */
        fun open(name: String, dir: File = AppDirs.config): Prefs = synchronized(open) {
            val file = File(dir, "$name.json")
            open.getOrPut(file.absolutePath) { Prefs(file) }
        }

        /** Blocks until pending writes are on disk. Called from the shutdown hook in Main.kt and from tests. */
        fun flush() { writer.submit {}.get() }
    }
}
```

Notes:
- A corrupt JSON file makes `load()` throw at start. That is deliberate (hard cut: fail fast). [F.4](#f4-app-fails-at-start-with-a-jsonexception) tells the user how to recover.
- The writer thread is a daemon thread, so it never stops the app from exiting. `Main.kt` calls `Prefs.flush()` in a shutdown hook, so the last write still reaches the disk.
- `Prefs.open` hands out one shared instance per file, so the two `Settings()` objects (in `SharedUi` and in each view model) see the same values, like Android's `getSharedPreferences`.

### 2.3 Add `platform/PosixStat.kt`

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths

/** lstat(2) result, read through the JDK "unix" attribute view (one system call per path). */
data class PosixStat(val mode: Int, val inode: Long, val links: Long, val uid: Int, val gid: Int, val size: Long)

/** lstat(2) of [path] without following symbolic links; null when it does not exist or cannot be read. */
fun lstat(path: String): PosixStat? = runCatching {
    val a = Files.readAttributes(Paths.get(path), "unix:mode,ino,nlink,uid,gid,size", LinkOption.NOFOLLOW_LINKS)
    PosixStat(
        mode = a["mode"] as Int,
        inode = a["ino"] as Long,
        links = (a["nlink"] as Number).toLong(),
        uid = a["uid"] as Int,
        gid = a["gid"] as Int,
        size = a["size"] as Long,
    )
}.getOrNull()
```

### 2.4 Add `platform/BackHandler.kt`

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Desktop stand-in for Android's back dispatcher: Escape runs the most recently registered enabled
 * [BackHandler]. Each window installs one [BackDispatcher] and forwards Escape key-downs to [dispatch].
 */
class BackDispatcher {
    internal class Entry(var enabled: Boolean, var onBack: () -> Unit)
    private val entries = ArrayList<Entry>()

    internal fun add(entry: Entry) { entries += entry }
    internal fun remove(entry: Entry) { entries -= entry }

    /** Runs the newest enabled handler; false when none is enabled (let the key through). */
    fun dispatch(): Boolean {
        val entry = entries.lastOrNull { it.enabled } ?: return false
        entry.onBack()
        return true
    }
}

val LocalBackDispatcher = compositionLocalOf<BackDispatcher?> { null }

/** Same contract as androidx.activity.compose.BackHandler. */
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val dispatcher = LocalBackDispatcher.current ?: return
    val currentOnBack = rememberUpdatedState(onBack)
    val entry = remember { BackDispatcher.Entry(enabled) { currentOnBack.value() } }
    SideEffect { entry.enabled = enabled }
    DisposableEffect(dispatcher) {
        dispatcher.add(entry)
        onDispose { dispatcher.remove(entry) }
    }
}
```

### 2.5 Platform tests

Create `app/src/test/kotlin/com/droid/wayfinder/platform/PlatformTest.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class PlatformTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()

    @Test fun prefsRoundTripAndPersist() {
        val dir = tmp.newFolder()
        val prefs = Prefs.open("t", dir)
        prefs.edit().putString("a", "x").putBoolean("b", true).putFloat("c", 1.5f).putInt("d", 3).apply()
        Prefs.flush()
        assertEquals("x", prefs.getString("a", null))
        assertEquals(1.5f, prefs.getFloat("c", 0f))
        assertEquals(3, prefs.getInt("d", 0))
        assertTrue(File(dir, "t.json").readText().contains("\"a\":\"x\""))
        prefs.edit().remove("a").apply()
        assertNull(prefs.getString("a", null))
    }

    @Test fun lstatSeesRegularFilesAndLinksWithoutFollowing() {
        val file = tmp.newFile("f")
        val link = File(tmp.root, "l").toPath()
        Files.createSymbolicLink(link, file.toPath())
        assertEquals(0x8000, lstat(file.path)!!.mode and 0xF000)
        assertEquals(0xA000, lstat(link.toString())!!.mode and 0xF000)
        assertNull(lstat(File(tmp.root, "missing").path))
    }

    @Test fun newestEnabledBackHandlerWins() {
        val dispatcher = BackDispatcher()
        val calls = mutableListOf<String>()
        var innerEnabled by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalBackDispatcher provides dispatcher) {
                BackHandler { calls += "outer" }
                BackHandler(enabled = innerEnabled) { calls += "inner" }
            }
        }
        dispatcher.dispatch()
        innerEnabled = false
        compose.waitForIdle()
        dispatcher.dispatch()
        assertEquals(listOf("inner", "outer"), calls)
    }

    @Test fun noEnabledHandlerLetsEscapeThrough() = assertFalse(BackDispatcher().dispatch())
}
```

**Verify:** `./gradlew :app:test` passes 7 tests.

### 2.6 Port `data/FileInfo.kt`

Remove it from `notYetPorted`. Replace the Android `Os` calls:

Use fully qualified calls (`com.droid.wayfinder.platform.lstat(...)`) because `FileInfo` has its own function named `lstat`. Add no import.

1. Replace `lstat`, `mode` and `space`:

```kotlin
    /** lstat(2); null when missing or unreadable. */
    fun lstat(path: String): PosixInfo? =
        com.droid.wayfinder.platform.lstat(path)?.let { PosixInfo(it.mode, it.inode, it.links, it.uid, it.gid) }

    fun mode(path: String): Int = com.droid.wayfinder.platform.lstat(path)?.mode ?: 0

    fun space(path: String): FsSpace? = runCatching {
        val store = Files.getFileStore(java.nio.file.Paths.get(path))
        FsSpace(store.usableSpace, store.totalSpace)
    }.getOrNull()
```

2. In `isRegularFileNoFollow`, replace the three lines starting `val osStat = runCatching { android.system.Os.lstat(path) }` (through the closing `}` of the `if`) with:

```kotlin
        val st = com.droid.wayfinder.platform.lstat(path)
        if (st != null && st.mode != 0) {
            if ((st.mode and 0xF000) != 0x8000) return false   // not S_IFREG
        }
```

3. In `isDirectoryNoFollow`, the same replacement with `0x4000` (S_IFDIR):

```kotlin
        val st = com.droid.wayfinder.platform.lstat(path)
        if (st != null && st.mode != 0) {
            if ((st.mode and 0xF000) != 0x4000) return false   // not S_IFDIR
        }
```

4. In `regularFileSizeNoFollow`, replace the `val osStat = …` line and the `if (osStat != null && …) { return osStat.st_size }` block with:

```kotlin
        val st = com.droid.wayfinder.platform.lstat(path)
        if (st != null && (st.mode and 0xF000) == 0x8000) return st.size
```

5. Update the KDoc of `lstat` (it said "via android.system.Os; null off-device").

**Verify:** `grep -n 'android\.' app/src/main/kotlin/com/droid/wayfinder/data/FileInfo.kt` prints nothing.

### 2.7 Port `data/Sorting.kt`

Change `import android.icu.text.MessageFormat` to `import com.ibm.icu.text.MessageFormat`. Remove it from `notYetPorted`.

### 2.8 Trim `data/RemoteUri.kt` and `data/FsPath.kt`

In `RemoteUri.kt`: delete the constants `SAF_SCHEME`, `DOC_SCHEME`, `GDRIVE_SCHEME`, `PHONE_SCHEME` and every branch that uses them (for example in `schemeOf`). Keep SMB, WebDAV, FTP, OneDrive, Dropbox.

In `FsPath.kt`:
- Delete `PHONE_ROOT`, `isPhone`, `isSaf`, `isDoc`, `isGdrive`.
- In `isVirtual`, remove `|| p == PHONE_ROOT`.
- In `normalize`, `name`, `parent` and `breadcrumbs`, delete the branches for the removed predicates (the phone branches and the ones that call `SystemDocumentsBridge`).
- In `breadcrumbs`, delete the block that starts with the comment `// Hide internal `.Wayfinder-Trash/<slot>` segments` (it ends where the next `if`/`return` of the function starts). The toolbar already shows trash paths through `vm.trashBreadcrumbs(…)` (Toolbar.kt), which uses `TrashManager.breadcrumbsOf`, rewritten in 3.3.
- Add the archive-name check that used to live in `MainActivity` (body copied verbatim):

```kotlin
    /** True for archive file names Wayfinder can browse (`.zip`, `.tar.gz`, `.tgz`, `.tar`). */
    fun isSupportedArchiveName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".zip") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".tar")
    }
```

Remove `RemoteUri.kt`, `FsPath.kt` from `notYetPorted`.

**Verify:** `grep -nE 'isSaf|isDoc|isGdrive|isPhone|PHONE_ROOT|SystemDocumentsBridge|SAF_SCHEME|DOC_SCHEME|GDRIVE_SCHEME|PHONE_SCHEME' app/src/main/kotlin/com/droid/wayfinder/data/{FsPath,RemoteUri}.kt` prints nothing.

### 2.9 Trim `data/Models.kt`

- Delete `DriveAccount`, `PhoneTransport`, `PairedPhone`.
- In `enum class SidebarModule`, delete `GoogleDrive`, `Phone`, `LinuxFiles`.
- In `SidebarVisibility`, delete the `googleDrive`, `phone`, `linuxFiles` properties.

Remove `Models.kt` from `notYetPorted`.

### 2.10 Port `data/Settings.kt`

1. Replace the class header and first line:

```kotlin
import com.droid.wayfinder.platform.Prefs

/** Persistent UI preferences: pinned folders, open tabs, view options. */
class Settings(private val p: Prefs = Prefs.open("settings")) {
```

2. Delete the properties `hideStatusBar`, `safMounts`, `showSafMountTip`, `lastQuickAccessRootId`, `shownDefaultHandlerPrompt`.
3. Delete `import android.content.Context`.

### 2.11 Port `ui/SharedUi.kt`

- `init(context: Context)` becomes `init()`: remove `appContext`, create `Settings()` once (`if (settings != null) { _sidebarVisibility.value = settings!!.sidebarVisibility; return }`).
- Delete `_hideStatusBar`, `hideStatusBar`, `setHideStatusBar`.
- Delete `import android.content.Context`.

### 2.12 Port `data/ServerStore.kt`

1. Replace `SecretBox`:

```kotlin
/**
 * AES-GCM encryption with a 256-bit key kept in the desktop keyring (Secret Service, through `secret-tool`).
 * The key is created on first use. Without a keyring, encrypt and decrypt throw: nothing is stored in plain text.
 */
class SecretBox(private val alias: String = "wayfinder_smb") {
    private fun key(): SecretKey = keys.getOrPut(alias) { loadOrCreateKey(alias) }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(plain.toByteArray())
        return Base64.getEncoder().encodeToString(c.iv + ct)
    }

    fun decrypt(encoded: String): String? = try {
        val raw = Base64.getDecoder().decode(encoded)
        if (raw.size <= 12) null
        else {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            String(c.doFinal(raw, 12, raw.size - 12))
        }
    } catch (_: Exception) {
        null
    }

    private companion object {
        val keys = java.util.concurrent.ConcurrentHashMap<String, SecretKey>()

        fun loadOrCreateKey(alias: String): SecretKey {
            val stored = secretTool("lookup", "application", "wayfinder", "key", alias)
            val encoded = stored ?: Base64.getEncoder().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) }).also {
                secretTool("store", "--label=Wayfinder $alias", "application", "wayfinder", "key", alias, input = it)
                    ?: throw IOException("Desktop keyring unavailable (secret-tool store failed)")
            }
            return SecretKeySpec(Base64.getDecoder().decode(encoded.trim()), "AES")
        }

        // Runs secret-tool; returns stdout on exit code 0, null otherwise.
        fun secretTool(vararg args: String, input: String? = null): String? {
            val process = ProcessBuilder("secret-tool", *args).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            process.outputStream.use { out -> input?.let { out.write(it.toByteArray()) } }
            val output = process.inputStream.bufferedReader().readText()
            return if (process.waitFor() == 0) output else null
        }
    }
}
```

2. Imports: delete `android.content.Context`, `android.content.SharedPreferences`, `android.security.keystore.*`, `android.util.Base64`, `java.security.KeyStore`, `javax.crypto.KeyGenerator`. Add `com.droid.wayfinder.platform.Prefs`, `java.io.IOException`, `java.security.SecureRandom`, `java.util.Base64`, `javax.crypto.spec.SecretKeySpec`.
3. `class ServerStore(context: Context, private val box: SecretBox = SecretBox()) : CredentialProvider {` becomes `class ServerStore(private val box: SecretBox = SecretBox()) : CredentialProvider {` (keep the `CredentialProvider` interface), and `private val prefs: SharedPreferences = context.getSharedPreferences("smb_servers", Context.MODE_PRIVATE)` becomes `private val prefs: Prefs = Prefs.open("smb_servers")`.
4. The first `key()` call for an alias runs `secret-tool` (a few milliseconds) on the calling thread; later calls use the in-memory cache. Do not add threading here.

Do **not** add an automated test that calls `secret-tool`: it would write to the user's real keyring. Phase 9 checks it by hand.

### 2.13 Re-include the pure data files

Remove these from `notYetPorted` one at a time and compile after each. They should compile without edits now; if one does not, fix it with [D.2](#d2-error-to-fix-table):

`data/TrashManager.kt` (unchanged for now: `FileOperations` and `SelectionActions` need it; it is rewritten in 3.3), `data/Marks.kt`, `data/SearchFilter.kt`, `data/SelectionActions.kt`, `data/BatchRename.kt`, `data/FileSystem.kt`, `data/FileOperations.kt`, `data/ZipCrypto.kt`, `data/ZipWriter.kt`, `data/ZipFileSystem.kt`, `data/CacheJanitor.kt`, `data/SmbFileSystem.kt`, `data/WebDavFileSystem.kt`, `data/FtpFileSystem.kt`, `data/Settings.kt`, `data/ServerStore.kt`, `ui/SharedUi.kt`, `ui/TabState.kt`.

(A dependency scan on 2026-12-07 found no other gated file that these need. Mentions of `BrowserViewModel` in `SelectionActions.kt` and `CacheJanitor.kt` are in comments only.)

### 2.14 Re-include the tests that cover these files

Remove these from `testsNotYetPorted`, then run `./gradlew :app:test`. Fix test code only where it uses something deleted (delete those assertions or test methods). Never weaken an assertion about kept behaviour.

`BatchRenameTest.kt`, `SelectionActionsTest.kt`, `MarqueeSelectionTest.kt`, `TabAndOperationsTest.kt`, `ZipAdvancedAndCryptoTest.kt`, `TarAndPhoneTest.kt`, `security/ZipFuzzTest.kt`, `security/FuzzKitFuzzTest.kt`, `security/FileSystemSecurityTest.kt`, `qa/FtpIntegrationTest.kt`, `qa/CacheJanitorTest.kt`, `qa/FileOperationsIntegrationTest.kt`, `data/SmbPortTest.kt`, `PathAndSortTest.kt`, `PackageBTest.kt`, `PackageCTest.kt`, and the helper `com/hierynomus/smbj/share/TestSmbFile.kt` (its gate entry is `com/hierynomus/smbj/share/TestSmbFile.kt`, not under `com/droid`).

All of these were checked: none uses Robolectric or imports `android.*`.

Known edits:
- `TarAndPhoneTest` keeps its tar tests; delete the test methods about phones.
- `ZipFuzzTest`, `FuzzKitFuzzTest`, `ZipAdvancedAndCryptoTest` read files under `src/main` by relative path; if a path pointed at a deleted file, delete that assertion.
- `PackageBTest`, `FileOperationsIntegrationTest` use `RecentFiles` (ported in Phase 3): if they fail to compile, put them back in `testsNotYetPorted` with the comment `// needs RecentFiles (Phase 3)`.
- `PathAndSortTest` uses `formatDate`/`formatDateFull` from `ui/FileIcons.kt` (Phase 5): same treatment, comment `// needs FileIcons (Phase 5)`.
- `PackageCTest` uses `SafMount`/`SafLabels`: delete those test methods.

### Gate

```bash
./gradlew :app:build
grep -rn 'import android\.' app/src/main/kotlin --include=*.kt | grep -vf <(sed -n '/notYetPorted = listOf(/,/^)/p' app/build.gradle.kts | grep -oE '[A-Za-z/]+\.kt') | head
```

- [ ] Build passes. The second command prints nothing (no compiled file imports `android.*`).
- [ ] Tracker updated with the remaining gate counts.

**Suggested commit message:** `Add desktop platform layer and port core data files`

---

## Phase 3: Desktop data layer

**Goal:** the remaining data files work on desktop, with desktop rules: no Android path bans, freedesktop trash, fast directory listing, desktop network discovery, recents from home folders, cloud stores on `Prefs`.

### 3.1 Remove the Android path bans (`data/DirectoryIndex.kt`)

This is the audit's biggest risk: these rules block `/etc`, `/proc`, `/dev` and folders behind symlinks.

1. Delete `FORBIDDEN_LOCAL_PREFIXES` and `hasRestrictedAndroidAppSegment`, and the two lines in `isIndexablePath` that use them.
2. Remove `".Wayfinder-Trash"` from `SKIPPED_DIR_NAMES` and every `it == ".Wayfinder-Trash"` / `it != ".Wayfinder-Trash"` condition in `isIndexablePath`. Add `".local"` to `SKIPPED_DIR_NAMES` (app data and the trash live there; it matters when hidden folders are indexed).
3. In `isIndexablePath`, delete the whole `FsPath.isPhone(normPath) -> { … }` branch. Keep the `normPath == "/"` rejection.
4. In `shouldSkipDir`, delete the `parentIsAndroidAtRoot` parameter and its `if` block; fix the callers (they pass a value computed from an `Android` folder name: delete that computation).
5. Replace the contents of `STANDARD_FOLDER_NAMES` with the XDG folder names: `"Desktop", "Documents", "Downloads", "Music", "Pictures", "Public", "Templates", "Videos"`.
6. Delete `isAllowedForPicker`, the `pickerMode: PickerMode? = null` parameter (around line 262) and the `if (!isAllowedForPicker(…)) continue` line. Callers in `BrowserViewModel` are fixed in Phase 4.
7. Update the KDoc comments that mention `Android/data`, `.Wayfinder-Trash` or picker mode.

Remove `DirectoryIndex.kt` from `notYetPorted`. Re-include `data/DirectoryIndexTest.kt` and delete its test methods for the deleted rules (Android prefixes, `Android/data`, picker).

### 3.2 Fast local listing (`data/FileSystem.kt`)

`LocalFileSystem.toEntry` makes about six system calls per file (`isDirectory`, `length`, `lastModified`, `isHidden`, `lstat`, symlink check). Replace it with one `lstat`-style read, plus one follow-up only for symlinks:

```kotlin
class LocalFileSystem : FileSystem {
    private fun toEntry(f: File): FileEntry {
        val path = f.toPath()
        val attrs = runCatching {
            java.nio.file.Files.readAttributes(path, "unix:mode,size,lastModifiedTime", java.nio.file.LinkOption.NOFOLLOW_LINKS)
        }.getOrNull()
        val mode = (attrs?.get("mode") as? Int) ?: 0
        val isLink = (mode and 0xF000) == 0xA000
        // A link counts as a folder when its target is one (one extra stat, links only).
        val isDir = if (isLink) java.nio.file.Files.isDirectory(path) else (mode and 0xF000) == 0x4000
        val size = when {
            isDir -> 0L
            isLink -> runCatching { java.nio.file.Files.size(path) }.getOrDefault(0L)
            else -> (attrs?.get("size") as? Long) ?: 0L
        }
        val modified = (attrs?.get("lastModifiedTime") as? java.nio.file.attribute.FileTime)?.toMillis() ?: 0L
        return FileEntry(
            path = f.path, name = f.name, isDir = isDir, size = size, modified = modified,
            isHidden = f.name.startsWith("."), mode = mode, isLink = isLink,
        )
    }
```

Leave the rest of the class unchanged. On Linux `File.isHidden` is exactly "name starts with a dot", so behaviour is the same.

Add a test `app/src/test/kotlin/com/droid/wayfinder/data/LocalFileSystemListingTest.kt` that creates a folder with a file, a subfolder, a symlink to the file and a symlink to the subfolder, lists it, and asserts `isDir`, `isLink`, `size` and `modified` for each. Also add a timing guard:

```kotlin
    @Test fun listsTenThousandFilesQuickly() {
        val dir = tmp.newFolder()
        repeat(10_000) { File(dir, "f$it.txt").writeText("x") }
        val start = System.nanoTime()
        val entries = LocalFileSystem().list(dir.path)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(10_000, entries.size)
        assertTrue("listing took $ms ms", ms < 2_000)   // catches per-file process spawns or extra I/O, not a benchmark
    }
```

### 3.3 Freedesktop trash (`data/TrashManager.kt`)

Rewrite the class body. **Keep the class name, constructor shape and every public method signature** (the view model calls `isInTrash`, `isTopLevelItem`, `isNestedItem`, `breadcrumbsOf`, `moveToTrash`, `list`, `originalOf`, `restore`, `deletePermanently`, `empty`). Keep `data class Trashed(val original: String, val trashed: String)`.

Layout (freedesktop.org Trash spec 1.0): `root` = `~/.local/share/Trash`; items in `root/files/<name>`, records in `root/info/<name>.trashinfo`:

```
[Trash Info]
Path=/home/user/Documents/report%20final.pdf
DeletionDate=2026-12-07T15:50:44
```

`Path` is percent-encoded (encode everything except `/` and RFC 3986 unreserved characters). `DeletionDate` is local time `yyyy-MM-dd'T'HH:mm:ss`.

Behaviour:

| Method | Desktop behaviour |
|---|---|
| constructor | `class TrashManager(private val root: File = defaultRoot())` where `defaultRoot()` is `File(System.getenv("XDG_DATA_HOME")?.takeIf { it.startsWith("/") } ?: "${AppDirs.home.path}/.local/share", "Trash")`. Delete the `allowedRoots` and `forbiddenRoots` parameters |
| `isInTrash(path)` | `path == FsPath.TRASH_ROOT` or path is within `root/files` (archive paths: test the archive part) |
| `isTopLevelItem(p)` | parent of `p` is `root/files` |
| `isNestedItem(p)` | `p` is strictly below a top-level item |
| `breadcrumbsOf(p, label)` | `[label → TRASH_ROOT]`, then one crumb per segment below `root/files` |
| `moveToTrash(paths)` | **one** process for all paths: `gio trash -- <path…>` with `ProcessBuilder`, **never through a shell**; check each path exists first. Exit code ≠ 0 → throw `IOException` with gio's stderr (the view model then offers permanent delete; see 4.9). Afterwards, find each item's new name by scanning `root/info/*.trashinfo` for a matching `Path` (newest `DeletionDate` wins) and return `Trashed(original, root/files/<name>)`. Items that landed in another drive's trash are not returned (they are not restorable in-app; the toast says so) |
| `list()` | one `FileEntry` per `root/files/*` whose `.trashinfo` exists; `subtitle` = decoded original parent folder; `modified` = deletion date. Never follow symlinks |
| `originalOf(p)` | decoded `Path` from the item's `.trashinfo`, or null |
| `restore(p)` | target = `originalOf(p)`; create the parent folder; if the target exists, use `"<base> (restored N)<ext>"` as today; `Files.move` (fall back to copy + delete across drives, using the existing `FileInfo.copyTree`/`deleteTree`); then delete the `.trashinfo`. Return the restored path |
| `deletePermanently(p)` | top-level item: delete the file tree and its `.trashinfo`; nested item: delete just that path. Refuse anything outside `root/files` |
| `empty()` | delete everything in `root/files` and `root/info` (never follow symlinks: use `FileInfo.deleteTree`) |

Delete `validOrigin`, `FORBIDDEN_SYSTEM_ROOTS`, `allowedRoots`, `forbiddenRoots` and the `.Wayfinder-Trash` slot logic. Keep the rule "never follow symbolic links".

(The `.Wayfinder-Trash` block in `FsPath.breadcrumbs` was already deleted in 2.8. Inside the trash, the toolbar uses `breadcrumbsOf`; other views show the real `~/.local/share/Trash/files/…` path. That is accepted.)

Leave `qa/TrashSubfolderGuardsTest.kt` gated until Phase 12 (it is a Robolectric UI test). Write `data/TrashManagerTest.kt` against a temporary `root`:
- `list`, `originalOf`, `restore` (including the "(restored 1)" rename), `deletePermanently`, `empty`, percent-encoding round trip of a name with spaces and `%`.
- For `moveToTrash`, test only the `.trashinfo` lookup helper (make it `internal fun findTrashedName(original: String): String?`); do not call `gio` from tests.

### 3.4 Recents from home folders (`data/RecentFiles.kt`)

1. Delete everything MediaStore- and Android-specific: `isSafeMediaStorePath`, `buildMediaStoreSelection`, `queryMediaStore`, `privateAppDirs(context)`, and their imports (`ContentResolver`, `Context`, `Bundle`, `CancellationSignal`, `DocumentsContract`, `MediaStore`).
2. Keep `scan`, `merge`, `isValidRegularFileNoFollow`, the exclusion sets and helpers. Where `privateDirs` was passed, pass `emptyList()`.
3. Remove `RecentFiles.kt` from `notYetPorted`. Re-include `data/RecentFilesAndFilterTest.kt` only if it compiles without Robolectric (it uses Robolectric: leave it gated, note it for Phase 12), plus `PackageBTest.kt` and `qa/FileOperationsIntegrationTest.kt` if they were put back in Phase 2.

### 3.5 Desktop network discovery (`data/NetworkDiscovery.kt`)

Keep the public API: constructor parameters other than `context`, `hosts`, `scanning`, `isStarted`, `start()`, `stop()`, `scan(force)`.

1. Delete the `context` constructor parameter, `app`, `nsd`, the `NsdManager` listener, `pending`, `resolving`, `enqueue`, `resolveNext`.
2. Replace the `listener` field with `@Volatile private var started = false`; `isStarted` returns `started`. `start()` sets `started = true` and calls `scan()`. `stop()` sets it to false and cancels the running scan job. (`avahi-browse` is added in Phase 9.)
2b. `detectLocalIpv4()` is only used when `localIpv4Provider` is null; keep that logic.
3. Replace `detectLocalIpv4()`:

```kotlin
    // First site-local IPv4 address of an interface that is up and not loopback.
    private fun detectLocalIpv4(): String? = runCatching {
        java.net.NetworkInterface.networkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses().toList() }
            .firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()
```

Remove it from `notYetPorted`. Port `qa/SmbDiscoveryThrottleTest.kt`: it uses Robolectric only to get a `Context`; delete `@RunWith`/`@Config`, the Robolectric imports and the `context` argument. If anything else in it needs Android, leave it gated with a comment.

### 3.6 Cloud data files on `Prefs`

These compile once their Android calls go. Port each and remove it from `notYetPorted`:

| File | Change |
|---|---|
| `data/OneDriveAccountStore.kt` | Constructor `(context: Context, private val cipher: TokenCipher = KeystoreTokenCipher())` becomes `(private val cipher: TokenCipher = KeystoreTokenCipher(), private val prefs: Prefs = Prefs.open(PREFS_NAME))`. Delete the old `private val prefs: SharedPreferences = context.getSharedPreferences(…)` lines and the two `android.content` imports. `KeystoreTokenCipher` already uses `SecretBox`: keep it. Update the KDoc that mentions `backup_rules.xml` |
| `data/DropboxAccountStore.kt` | Same change: `(private val cipher: TokenCipher = KeystoreTokenCipher(alias = KEYSTORE_ALIAS), private val prefs: Prefs = Prefs.open(PREFS_NAME))` |
| `data/OneDriveAuthManager.kt` | No change expected |
| `data/DropboxAuthManager.kt` | The only Android use is `DropboxOAuthCallbackBus.deliver(uri: Uri?)`, whose only caller (the deleted callback activity) is gone. Change its parameter to `java.net.URI?`, compare `uri.scheme` / `uri.host` as before, and replace `uri.getQueryParameter(name)` with this private helper in the same object. The redirect flow is decided in Phase 10 |
| `data/OneDriveRestFileSystem.kt` | Constructor parameter `private val context: Context? = null` becomes `private val tempDir: File? = null`. The line `val cacheDir = runCatching { context?.cacheDir }.getOrNull()` becomes `val cacheDir = tempDir`. Delete `import android.content.Context` |
| `data/DropboxRestFileSystem.kt` | Same change |

```kotlin
    // First value of query parameter [name] in [uri], URL-decoded; null when absent.
    private fun queryParameter(uri: java.net.URI, name: String): String? =
        uri.rawQuery?.split('&')?.firstNotNullOfOrNull { part ->
            val key = part.substringBefore('=')
            if (java.net.URLDecoder.decode(key, Charsets.UTF_8) == name) {
                java.net.URLDecoder.decode(part.substringAfter('=', ""), Charsets.UTF_8)
            } else null
        }
```

Tests: `data/OneDriveAuthAndStoreTest.kt`, `data/OneDriveIntegrationTest.kt`, `data/DropboxAuthAndRestTest.kt`, `security/OneDriveSecurityTest.kt`, `security/DropboxSecurityTest.kt` use Robolectric only for a `Context`. For each: delete `@RunWith(RobolectricTestRunner::class)`, `@Config`, Robolectric and `ApplicationProvider` imports; build stores with `OneDriveAccountStore(cipher = …, prefs = Prefs.open("t-${UUID.randomUUID()}", tmp.newFolder()))` (a `TemporaryFolder` rule); pass `tempDir = tmp.newFolder()` to the REST file systems. Delete test methods that check Android-only behaviour (backup XML rules, the Android redirect activity). Tests that depend on `KeystoreTokenCipher` must use a fake `TokenCipher` (never the real keyring). If a test still needs Android, leave it gated with a comment `// needs Android: <reason>`.

### 3.7 Media and image metadata (`data/ImageInfo.kt`, `data/MediaInfo.kt`, `data/MediaPreview.kt`)

`AppState` and `BrowserViewModel` (Phase 4) and `Dialogs` (Phase 5) use `ImageInfo`, `MediaInfo`, `ImageFormatters`, `MediaFormatters`, `ImageInspector`, `MediaInspector` and `MediaPreviewSupport`, so these must compile now.

**3.7.1 Dependency.** In `app/build.gradle.kts`, after `implementation(libs.androidx.annotation)`, add:

```kotlin
  // EXIF / image header metadata for Properties (replaces androidx.exifinterface).
  implementation("com.drewnoakes:metadata-extractor:2.22.0")
```

**3.7.2 Constant tables.** `MediaFormatters` and `ImageFormatters` use constants from `androidx.media3.common.MimeTypes` and `androidx.exifinterface.media.ExifInterface`. The values below were extracted from media3 1.11.1 and exifinterface 1.4.2 with `javap -constants`. Create `data/AndroidMediaConstants.kt`. The objects keep the AndroidX names, so the formatter code only needs its imports changed:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

/** Values of the androidx.media3 MimeTypes constants Wayfinder's formatters use (media3 1.11.1). */
object MimeTypes {
    const val APPLICATION_CEA608 = "application/cea-608"
    const val APPLICATION_CEA708 = "application/cea-708"
    const val APPLICATION_DVBSUBS = "application/dvbsubs"
    const val APPLICATION_PGS = "application/pgs"
    const val APPLICATION_SUBRIP = "application/x-subrip"
    const val APPLICATION_TTML = "application/ttml+xml"
    const val APPLICATION_TX3G = "application/x-quicktime-tx3g"
    const val APPLICATION_VOBSUB = "application/vobsub"
    const val AUDIO_AAC = "audio/mp4a-latm"
    const val AUDIO_AC3 = "audio/ac3"
    const val AUDIO_AC4 = "audio/ac4"
    const val AUDIO_ALAC = "audio/alac"
    const val AUDIO_AMR = "audio/amr"
    const val AUDIO_AMR_NB = "audio/3gpp"
    const val AUDIO_AMR_WB = "audio/amr-wb"
    const val AUDIO_DTS = "audio/vnd.dts"
    const val AUDIO_DTS_EXPRESS = "audio/vnd.dts.hd;profile=lbr"
    const val AUDIO_DTS_HD = "audio/vnd.dts.hd"
    const val AUDIO_E_AC3 = "audio/eac3"
    const val AUDIO_E_AC3_JOC = "audio/eac3-joc"
    const val AUDIO_FLAC = "audio/flac"
    const val AUDIO_MATROSKA = "audio/x-matroska"
    const val AUDIO_MP4 = "audio/mp4"
    const val AUDIO_MPEG = "audio/mpeg"
    const val AUDIO_MPEG_L1 = "audio/mpeg-L1"
    const val AUDIO_MPEG_L2 = "audio/mpeg-L2"
    const val AUDIO_OGG = "audio/ogg"
    const val AUDIO_OPUS = "audio/opus"
    const val AUDIO_RAW = "audio/raw"
    const val AUDIO_TRUEHD = "audio/true-hd"
    const val AUDIO_VORBIS = "audio/vorbis"
    const val AUDIO_WAV = "audio/wav"
    const val AUDIO_WEBM = "audio/webm"
    const val TEXT_SSA = "text/x-ssa"
    const val TEXT_VTT = "text/vtt"
    const val VIDEO_APV = "video/apv"
    const val VIDEO_AV1 = "video/av01"
    const val VIDEO_AVI = "video/x-msvideo"
    const val VIDEO_DOLBY_VISION = "video/dolby-vision"
    const val VIDEO_FLV = "video/x-flv"
    const val VIDEO_H263 = "video/3gpp"
    const val VIDEO_H264 = "video/avc"
    const val VIDEO_H265 = "video/hevc"
    const val VIDEO_MATROSKA = "video/x-matroska"
    const val VIDEO_MJPEG = "video/mjpeg"
    const val VIDEO_MP2T = "video/mp2t"
    const val VIDEO_MP4 = "video/mp4"
    const val VIDEO_MP4V = "video/mp4v-es"
    const val VIDEO_MPEG = "video/mpeg"
    const val VIDEO_MPEG2 = "video/mpeg2"
    const val VIDEO_OGG = "video/ogg"
    const val VIDEO_PS = "video/mp2p"
    const val VIDEO_VP8 = "video/x-vnd.on2.vp8"
    const val VIDEO_VP9 = "video/x-vnd.on2.vp9"
    const val VIDEO_WEBM = "video/webm"
}

/** Values of the androidx.exifinterface ExifInterface constants Wayfinder uses (exifinterface 1.4.2). TAG_* values are EXIF tag names. */
object ExifInterface {
    const val COLOR_SPACE_S_RGB = 1
    const val COLOR_SPACE_UNCALIBRATED = 65535
    const val EXPOSURE_PROGRAM_NOT_DEFINED = 0
    const val EXPOSURE_PROGRAM_MANUAL = 1
    const val EXPOSURE_PROGRAM_NORMAL = 2
    const val EXPOSURE_PROGRAM_APERTURE_PRIORITY = 3
    const val EXPOSURE_PROGRAM_SHUTTER_PRIORITY = 4
    const val EXPOSURE_PROGRAM_CREATIVE = 5
    const val EXPOSURE_PROGRAM_ACTION = 6
    const val EXPOSURE_PROGRAM_PORTRAIT_MODE = 7
    const val EXPOSURE_PROGRAM_LANDSCAPE_MODE = 8
    const val METERING_MODE_UNKNOWN = 0
    const val METERING_MODE_AVERAGE = 1
    const val METERING_MODE_CENTER_WEIGHT_AVERAGE = 2
    const val METERING_MODE_SPOT = 3
    const val METERING_MODE_MULTI_SPOT = 4
    const val METERING_MODE_PATTERN = 5
    const val METERING_MODE_PARTIAL = 6
    const val ORIENTATION_UNDEFINED = 0
    const val ORIENTATION_NORMAL = 1
    const val ORIENTATION_FLIP_HORIZONTAL = 2
    const val ORIENTATION_ROTATE_180 = 3
    const val ORIENTATION_FLIP_VERTICAL = 4
    const val ORIENTATION_TRANSPOSE = 5
    const val ORIENTATION_ROTATE_90 = 6
    const val ORIENTATION_TRANSVERSE = 7
    const val ORIENTATION_ROTATE_270 = 8
    const val WHITE_BALANCE_AUTO = 0
    const val WHITE_BALANCE_MANUAL = 1
    const val TAG_APERTURE_VALUE = "ApertureValue"
    const val TAG_ARTIST = "Artist"
    const val TAG_COLOR_SPACE = "ColorSpace"
    const val TAG_COPYRIGHT = "Copyright"
    const val TAG_DATETIME = "DateTime"
    const val TAG_DATETIME_DIGITIZED = "DateTimeDigitized"
    const val TAG_DATETIME_ORIGINAL = "DateTimeOriginal"
    const val TAG_EXPOSURE_BIAS_VALUE = "ExposureBiasValue"
    const val TAG_EXPOSURE_PROGRAM = "ExposureProgram"
    const val TAG_EXPOSURE_TIME = "ExposureTime"
    const val TAG_FLASH = "Flash"
    const val TAG_F_NUMBER = "FNumber"
    const val TAG_FOCAL_LENGTH = "FocalLength"
    const val TAG_FOCAL_LENGTH_IN_35MM_FILM = "FocalLengthIn35mmFilm"
    const val TAG_GPS_ALTITUDE = "GPSAltitude"
    const val TAG_IMAGE_DESCRIPTION = "ImageDescription"
    const val TAG_IMAGE_LENGTH = "ImageLength"
    const val TAG_IMAGE_WIDTH = "ImageWidth"
    const val TAG_ISO_SPEED = "ISOSpeed"
    const val TAG_LENS_MAKE = "LensMake"
    const val TAG_LENS_MODEL = "LensModel"
    const val TAG_MAKE = "Make"
    const val TAG_METERING_MODE = "MeteringMode"
    const val TAG_MODEL = "Model"
    const val TAG_OFFSET_TIME = "OffsetTime"
    const val TAG_OFFSET_TIME_DIGITIZED = "OffsetTimeDigitized"
    const val TAG_OFFSET_TIME_ORIGINAL = "OffsetTimeOriginal"
    const val TAG_ORIENTATION = "Orientation"
    const val TAG_PHOTOGRAPHIC_SENSITIVITY = "PhotographicSensitivity"
    const val TAG_PIXEL_X_DIMENSION = "PixelXDimension"
    const val TAG_PIXEL_Y_DIMENSION = "PixelYDimension"
    const val TAG_SHUTTER_SPEED_VALUE = "ShutterSpeedValue"
    const val TAG_SOFTWARE = "Software"
    const val TAG_USER_COMMENT = "UserComment"
    const val TAG_WHITE_BALANCE = "WhiteBalance"
}
```

If the compiler reports a missing `MimeTypes.X` or `ExifInterface.X`, the name is not in this table: **stop and ask**. Do not guess a value.

**3.7.3 `data/ImageInfo.kt`.**

1. Delete the imports `android.content.Context`, `android.graphics.BitmapFactory`, `android.net.Uri`, `androidx.exifinterface.media.ExifInterface` (the same-package `ExifInterface` object replaces it).
2. In `ImageInspector`, delete `isLocalDocumentAuthority`, `inspectUri` and `extractFromExif` (it took an AndroidX `ExifInterface` instance). Keep `isInspectableImage`, `extractFromTagMap` and everything in `ImageFormatters`.
3. Rewrite `inspectFile(file)` and `inspectStream(openInput, …)` (keep their signatures, minus any `Context`). Both build a `Map<String, String>` keyed by the `ExifInterface.TAG_*` names and call the existing `extractFromTagMap`:

```kotlin
    // EXIF tag name (as ExifInterface.TAG_*) → (metadata-extractor directory class, tag id).
    private val TAG_SOURCES: List<Triple<String, Class<out com.drew.metadata.Directory>, Int>> = listOf(
        Triple(ExifInterface.TAG_MAKE, ExifIFD0Directory::class.java, ExifDirectoryBase.TAG_MAKE),
        Triple(ExifInterface.TAG_MODEL, ExifIFD0Directory::class.java, ExifDirectoryBase.TAG_MODEL),
        Triple(ExifInterface.TAG_DATETIME_ORIGINAL, ExifSubIFDDirectory::class.java, ExifDirectoryBase.TAG_DATETIME_ORIGINAL),
        // … one row for every ExifInterface.TAG_* used in this file (see the list in 3.7.2).
        // IFD0 tags: Make, Model, Software, DateTime, Artist, Copyright, ImageDescription, Orientation,
        //            ImageWidth, ImageLength. GPS tags: GpsDirectory. Everything else: ExifSubIFDDirectory.
    )

    private fun tagMap(metadata: com.drew.metadata.Metadata): Map<String, String> = buildMap {
        for ((name, type, tag) in TAG_SOURCES) {
            val value = metadata.getDirectoriesOfType(type).firstNotNullOfOrNull { it.getString(tag) }
            if (value != null) put(name, value)
        }
    }
```

   - Read metadata with `ImageMetadataReader.readMetadata(file)` (or `readMetadata(stream)` for `inspectStream`, wrapping the stream in the existing `BoundedInputStream` limit).
   - metadata-extractor returns rationals as `"28/10"`, the same text ExifInterface returned, so `ImageFormatters.parseExifDouble` keeps working.
   - When EXIF has no pixel size, read it without decoding pixels: `ImageIO.createImageInputStream(file)` → first reader from `ImageIO.getImageReaders(stream)` → `reader.input = stream` → `getWidth(0)` / `getHeight(0)`; dispose the reader. Put the values under `TAG_IMAGE_WIDTH` / `TAG_IMAGE_LENGTH` only when absent.
   - Keep the existing `withTimeout(INSPECT_TIMEOUT_MS)` and `Dispatchers.IO` usage.
4. Port `data/ImageInfoTest.kt`: change its `androidx.exifinterface.media.ExifInterface` import to nothing (same package object). Delete test methods that use the removed functions. Add one test that runs `inspectFile` on a small JPEG written by the test with `ImageIO` and asserts width and height.

**3.7.4 `data/MediaInfo.kt`: ffprobe instead of media3.**

1. Keep the data classes (`MediaInfo`, `VideoTrackInfo`, `AudioTrackInfo`, `SubtitleTrackInfo`, `MediaTags`) and `MediaFormatters` unchanged, except: delete the media3 and `android.*` imports (the same-package `MimeTypes` object replaces `androidx.media3.common.MimeTypes`).
2. Delete `SharedPrefixStreamBuffer`, `BoundedStreamDataSource`, the `ListenableFuture` await helper, `isLocalSeekableContentUri`, `buildStreamInspectorExtractorsFactory`, `inspectUri` and `extractFromTrackGroups`, plus the guava imports they used.
3. New `MediaInspector` API:

```kotlin
object MediaInspector {
    // ── Control Panel ──
    private const val INSPECT_TIMEOUT_MS = 10_000L                    // existing value
    internal const val REMOTE_INSPECT_MAX_BYTES = 8L * 1024L * 1024L  // existing value

    /** Runs ffprobe on a local [file]; null when ffprobe is missing, fails, or finds no streams. */
    suspend fun inspectFile(file: File): MediaInfo? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(INSPECT_TIMEOUT_MS) { runFfprobe(file.path, input = null) }
    }

    /** Pipes up to [maxBytes] of [openInput] into ffprobe (`-i pipe:0`), for remote and archive entries. */
    suspend fun inspectStream(
        fileName: String,
        fileSizeBytes: Long,
        openInput: () -> InputStream,
        maxBytes: Long = REMOTE_INSPECT_MAX_BYTES,
    ): MediaInfo? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(INSPECT_TIMEOUT_MS) { openInput().use { runFfprobe("pipe:0", BoundedInputStream(it, maxBytes)) } }
    }

    private fun runFfprobe(target: String, input: InputStream?): MediaInfo? {
        val process = ProcessBuilder(
            "ffprobe", "-v", "error", "-print_format", "json", "-show_format", "-show_streams", "-i", target,
        ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            // Feed stdin on a separate thread so a full stdout pipe can never deadlock us.
            val feeder = input?.let { src -> Thread { runCatching { process.outputStream.use { src.copyTo(it) } } }.apply { isDaemon = true; start() } }
            if (input == null) process.outputStream.close()
            val json = process.inputStream.bufferedReader().readText()
            feeder?.join()
            return if (process.waitFor() == 0) parseFfprobeJson(json) else null
        } finally {
            process.destroy()
        }
    }

    /** Pure: maps ffprobe's JSON (`-show_format -show_streams`) to [MediaInfo]; null when nothing useful. */
    internal fun parseFfprobeJson(json: String): MediaInfo? { /* see the mapping table below */ }
}
```

   `ffprobe` is missing → `ProcessBuilder.start()` throws `IOException`; catch it in `inspectFile`/`inspectStream` (`runCatching { … }.getOrNull()`) and return null. `BoundedInputStream(input, limit)` (in `FileInfo.kt`) throws an `IOException` once more than `limit` bytes are read. That is intended here: the feeder thread's `runCatching { process.outputStream.use { … } }` then closes ffprobe's stdin, ffprobe sees end-of-file and reports what it parsed from the first 8 MiB.

   Mapping (`org.json`). `streams[]` items by `codec_type`; numbers in ffprobe JSON are often strings, so parse with `toLongOrNull()`/`toIntOrNull()`:

| MediaInfo field | ffprobe source |
|---|---|
| `container` | `format.format_name` mapped: `mov,mp4,m4a,3gp,3g2,mj2` → `VIDEO_MP4` (or `AUDIO_MP4` when there is no video stream); `matroska,webm` → `VIDEO_WEBM` if the file extension is `webm`, else `VIDEO_MATROSKA` (audio-only: `AUDIO_WEBM` / `AUDIO_MATROSKA`); `avi` → `VIDEO_AVI`; `flv` → `VIDEO_FLV`; `mpegts` → `VIDEO_MP2T`; `mpeg` → `VIDEO_PS`; `ogg` → `VIDEO_OGG` / `AUDIO_OGG`; `wav` → `AUDIO_WAV`; `mp3` → `AUDIO_MPEG`; `flac` → `AUDIO_FLAC`; anything else → null |
| `durationUs` | `format.duration` (seconds, decimal string) × 1,000,000 |
| `overallBitrateBps` | `format.bit_rate` |
| video `codec` | `codec_name` mapped: `h264`→`VIDEO_H264`, `hevc`→`VIDEO_H265`, `av1`→`VIDEO_AV1`, `vp9`→`VIDEO_VP9`, `vp8`→`VIDEO_VP8`, `mpeg4`→`VIDEO_MP4V`, `mpeg2video`→`VIDEO_MPEG2`, `mpeg1video`→`VIDEO_MPEG`, `h263`→`VIDEO_H263`, `mjpeg`→`VIDEO_MJPEG`; unknown → `"video/" + codec_name` |
| video `codecProfile`, `width`, `height` | `profile`, `width`, `height` |
| video `rotationDegrees` | `side_data_list[].rotation` (absolute value mod 360), else `tags.rotate`, else 0 |
| video `pixelAspectRatio` | `sample_aspect_ratio` `"a:b"` → a/b (1f when absent or `0:1`) |
| video `frameRate` | `avg_frame_rate` `"n/d"` → n/d (null when d = 0) |
| video `bitDepth` | `bits_per_raw_sample` |
| video `colorSpace`, `colorTransfer`, `colorRange` | `color_space`, `color_transfer`, `color_range` (raw ffprobe names) |
| audio `codec` | `aac`→`AUDIO_AAC`, `mp3`→`AUDIO_MPEG`, `mp2`→`AUDIO_MPEG_L2`, `mp1`→`AUDIO_MPEG_L1`, `flac`→`AUDIO_FLAC`, `opus`→`AUDIO_OPUS`, `vorbis`→`AUDIO_VORBIS`, `ac3`→`AUDIO_AC3`, `eac3`→`AUDIO_E_AC3`, `truehd`→`AUDIO_TRUEHD`, `dts`→`AUDIO_DTS`, `alac`→`AUDIO_ALAC`, `amr_nb`→`AUDIO_AMR_NB`, `amr_wb`→`AUDIO_AMR_WB`, `ac4`→`AUDIO_AC4`, `pcm_*`→`AUDIO_RAW`; unknown → `"audio/" + codec_name` |
| audio `channelCount`, `sampleRateHz`, `bitDepth` | `channels`, `sample_rate`, `bits_per_raw_sample` (or `bits_per_sample` when that is 0/absent) |
| `bitrateBps` (both) | stream `bit_rate` |
| subtitle `codec` | `subrip`→`APPLICATION_SUBRIP`, `ass`/`ssa`→`TEXT_SSA`, `webvtt`→`TEXT_VTT`, `hdmv_pgs_subtitle`→`APPLICATION_PGS`, `dvd_subtitle`→`APPLICATION_VOBSUB`, `dvb_subtitle`→`APPLICATION_DVBSUBS`, `mov_text`→`APPLICATION_TX3G`, `ttml`→`APPLICATION_TTML`, `eia_608`→`APPLICATION_CEA608`; unknown → `"text/" + codec_name` |
| `language`, `label` (all tracks) | `tags.language` (skip `und`), `tags.title` |
| `tags` | `format.tags`: `title`, `artist`, `album`, `date` (first 4 chars as year), `genre`, `encoder`. Keys can be any case (`TITLE`): look them up case-insensitively. Null when all are empty |

   Return null when the result `isEmpty`.
4. `data/MediaInfoTest.kt`: delete `@RunWith`/Robolectric and every test of a deleted function (`extractFromTrackGroups…`, `sharedPrefixStreamBuffer…`, `boundedStreamDataSource…`, `listenableFutureAwait…`, `isLocalSeekableContentUri…`). Keep the `MediaFormatters` tests (`format…`, `friendlyCodecAndContainerNames`). Add `parseFfprobeJson` tests with two captured samples typed into the test as strings: an MP4 with one H.264 video stream (1920×1080, 30000/1001 fps, rotation -90 in `side_data_list`) and one AAC stereo stream with `tags.language = "eng"`; and an MP3 with `format.tags` `TITLE`, `ARTIST`, `album`, `date = "2019-05-01"`.

**3.7.5 `data/MediaPreview.kt`: split out the pure part.**

1. Create `data/MediaPreviewSupport.kt` (license header, `package com.droid.wayfinder.data`) and **move** into it, unchanged: `data class AudioTrackMetadata` and `object MediaPreviewSupport` (with the imports they need). Both are pure Kotlin; KDoc mentions of `ImageDecoder`/`BitmapFactory` stay as text.
2. `MediaPreview.kt` (now `AnimatedCanvasTooLargeException`, `AnimatedDrawableResult`, `MediaPreviewLoader`) stays gated until Phase 8.
3. Re-include `data/MediaPreviewTest.kt` (pure).

Remove `data/ImageInfo.kt` and `data/MediaInfo.kt` from `notYetPorted`.

### Gate

```bash
./gradlew :app:build
```

- [ ] Build passes; `LocalFileSystemListingTest`, `TrashManagerTest`, `ImageInfoTest`, `MediaInfoTest`, `MediaPreviewTest` pass.
- [ ] `grep -rn 'Wayfinder-Trash\|FORBIDDEN_LOCAL_PREFIXES\|hasRestrictedAndroidAppSegment' app/src/main/kotlin/com/droid/wayfinder/data` prints nothing.
- [ ] Remaining main files in the gate: only `ui/*` files, `data/TabTransfer.kt` and `data/MediaPreview.kt`.

**Suggested commit message:** `Port data layer to desktop: freedesktop trash, fast listing, no Android path bans`

---

## Phase 4: BrowserViewModel surgery

**Goal:** `ui/BrowserViewModel.kt` and the files it needs (`ui/AppState.kt`, `ui/I18n.kt`, `data/TabTransfer.kt`, the address resolver) compile on desktop, with every deleted feature removed.

**Rules for this phase:**
- Work in the order below. Compile after every step.
- **Delete** whole functions listed as deleted, then fix what breaks.
- Do not restructure or rename kept functions. Do not split the file (that is a later, separate task).
- The UI files stay in the gate during this phase; their references to deleted functions are fixed in Phase 5.

### 4.1 Move the address resolver out of `Toolbar.kt`

`BrowserViewModel` calls `resolveAddress`, which lives in `ui/Toolbar.kt` (still gated). Move the two functions verbatim into a new file in the **same package**, so call sites and tests stay the same:

1. Create `ui/AddressResolution.kt` (license header, `package com.droid.wayfinder.ui`).
2. Cut `private fun sanitizeLocalResolvedAddress(…)` (Toolbar.kt, starts around line 421) and `internal fun resolveAddress(…)` (starts around line 456, ends before `@Composable private fun PathBar`) from `Toolbar.kt` and paste them into the new file, with the imports they need.
3. In the moved code:
   - Delete the two `FORBIDDEN_LOCAL_PREFIXES` lines and the two `hasRestrictedAndroidAppSegment` lines.
   - Delete every `|| it == ".Wayfinder-Trash"` / `&& it != ".Wayfinder-Trash"` condition.
   - Delete the `FsPath.isPhone(t)` branch, the `FsPath.isDoc(t)` branch, the whole `if (t.equals("phone", …))` block, and the `FsPath.isDoc(rootPath)` branch in the root-label `when`.

### 4.1b Move the column-fit helper out of `FileList.kt`

`AppState` calls `visibleColumnsForWidthDp`, which lives in `ui/FileList.kt` (ported in Phase 5). Same treatment as 4.1:

1. Create `ui/DetailsColumns.kt` (license header, `package com.droid.wayfinder.ui`).
2. Cut from `FileList.kt` and paste into it, unchanged: `private const val ROW_FIXED_OVERHEAD_DP = 82f …` (change `private` to `internal`, because `FileList.kt` still uses it around line 1028) and `internal fun visibleColumnsForWidthDp(…)` with its KDoc. Imports: `com.droid.wayfinder.data.MIN_NAME_COLUMN_WIDTH_DP`, `com.droid.wayfinder.data.SortKey`.
3. Leave `visibleColumnsForWidth(s, width: Dp, …)` in `FileList.kt` (it only calls the moved function).

### 4.2 Port `ui/AppState.kt`

1. `UiEvent`:
   - `OpenFile(path, chooser, uri)` → `OpenFile(val path: String, val chooser: Boolean = false)`.
   - `NewWindow(path, targetDisplayId)` → `NewWindow(val path: String?)`.
   - Delete `Share`, `Finish`, `LaunchTransferredTabWindow`, `PickDocumentTree`, `PickGoogleAccount`, `ImportPhoneDocuments`, `OpenSystemPhoneFiles`, `RequestBluetoothPermission`, `PickResult`, `PickTreeResult`, `CreateDocumentResult`, `PickCancel`.
2. `Dialog`: delete `SafMountTip` and the default-handler dialog entry (search `DefaultHandler`).
3. `AppState` fields: delete `hideStatusBar`, `picker`, `createFileName`, `phoneConnected`, `bluetoothPermissionGranted`, `quickAccessAvailable`, `driveAccounts`, `pairedPhone`, `linuxRootPath`, `linuxProviderAuthority`, `workProfiles`, `showSafMountTip`, `detachedTabId`. Keep `secondaryWindow`.
4. `primaryRootPath` getter becomes:

```kotlin
    /** Normalized path of the user's home folder (the desktop "primary storage"). */
    val primaryRootPath: String?
        get() = com.droid.wayfinder.data.FsPath.normalize(com.droid.wayfinder.platform.AppDirs.home.path)
```

5. Fix the other errors with [D.2](#d2-error-to-fix-table). Remove `AppState.kt` from `notYetPorted`.

### 4.3 Port `ui/I18n.kt`

Replace the file body (keep header and package):

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import com.droid.wayfinder.platform.getString
import com.droid.wayfinder.platform.stringResource
import com.ibm.icu.text.MessageFormat
import com.ibm.icu.text.NumberFormat
import java.util.Locale

/**
 * Formats an ICU [MessageFormat] [pattern] (such as `{0, plural, =1 {# item} other {# items}}`)
 * using [locale]-appropriate plural rules and number grouping.
 */
fun formatIcu(pattern: String, vararg args: Any, locale: Locale = Locale.getDefault()): String =
    MessageFormat(pattern, locale).format(args)

/** Formats an integer [value] with [locale]-aware grouping separators (for example `1,024` in `en-US`). */
fun formatLocalizedNumber(value: Long, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getIntegerInstance(locale).format(value)

/** Resolves string resource [id] and evaluates its ICU [MessageFormat] pattern. */
fun icuString(id: Int, vararg args: Any): String = formatIcu(getString(id), *args)

/** Compose counterpart of [icuString]. */
@Composable
@ReadOnlyComposable
fun icuStringResource(id: Int, vararg args: Any): String = formatIcu(stringResource(id), *args)
```

Callers of `ctx.icuString(...)` / `context.icuString(...)` become `icuString(...)`. Remove `I18n.kt` from `notYetPorted`.

### 4.4 Port `data/TabTransfer.kt`

Keep only `TabStripDragMath` (pure math used by `TitleBar` to reorder tabs). Delete `DisplayTarget`, `LaunchGeometry`, `TransferredTab` (its only users are functions deleted in 4.7), `WindowSummary`, `TabDragSession`, `TabTransferRegistry`, `ConnectedDisplays`, `EXTRA_TEAR_SESSION_ID`, `EXTRA_TEAR_LAUNCH_SECRET`, and every Android import. Inside `TabStripDragMath`, keep `canTearTabOut` only if it has no Android dependency; `TitleBar` stops calling it in 5.2. Remove from `notYetPorted`. Re-include `data/TabTransferTest.kt` and `security/TabTransferFuzzTest.kt`, deleting test methods for deleted types.

### 4.5 Constructor and fields

Replace the class header and companion:

```kotlin
/** Launch options for one window. */
data class LaunchOptions(
    /** Folder or file to open; null = restore saved tabs (primary window) or Home. */
    val startPath: String? = null,
    /** True for windows opened with Ctrl+N: they do not save their tabs. */
    val secondaryWindow: Boolean = false,
)

class BrowserViewModel(private val launch: LaunchOptions = LaunchOptions()) : ViewModel() {
    companion object {
        private const val RECENT_DAYS = 30
        internal const val RECENTS_CACHE_TTL_MS = 60_000L
        internal const val THUMBS_DIR = "thumbs"
        internal const val REMOTE_THUMB_MAX_IMAGE_BYTES = 40L * 1024 * 1024
        internal const val REMOTE_THUMB_VIDEO_PREFIX_BYTES = 16L * 1024 * 1024
        internal const val EPHEMERAL_TOAST_DURATION_MS = 1_500L
        private val ADDRESS_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    }
```

Field changes (top of the class):

| Old | New |
|---|---|
| `private var secondaryWindow: Boolean = handle.get…` | `private val secondaryWindow: Boolean = launch.secondaryWindow` |
| `openStartInNewTab`, `initialTearSessionId`, `initialTearLaunchSecret`, `picker` | delete |
| `private val startPath = (handle.get…)` | `private val startPath: String? = launch.startPath?.takeIf { it.isNotBlank() && !it.contains('\u0000') }` |
| `private val servers = ServerStore(app)` | `ServerStore()` |
| `safMounts`, `saf`, `gdrive`, `docFs`, `phoneFs` | delete |
| `OneDriveAccountStore(app)`, `DropboxAccountStore(app)` | no argument |
| `OneDriveRestFileSystem(app, …)`, `DropboxRestFileSystem(app, …)` | first argument `AppDirs.cache` |
| `private val primary: String = Environment…` | `private val primary: String = AppDirs.home.path` |
| `private val trash = TrashManager(File(primary, ".Wayfinder-Trash"))` | `private val trash = TrashManager()` |
| `NetworkDiscovery(app, viewModelScope)` | `NetworkDiscovery(viewModelScope)` |
| `byScheme` map | delete the `SAF_SCHEME`, `GDRIVE_SCHEME`, `DOC_SCHEME`, `PHONE_SCHEME` entries |
| `File(app.cacheDir, "zip-stage/…")` | `File(AppDirs.cache, "zip-stage/…")` |
| `encryptedStagedUris`, `phoneReceiver`, `packageReceiver`, `rootsObserver`, `observedPhoneTreeUris`, `phoneRetryJob`, `shortcutSyncJob`, `lastPublishedShortcuts`, `storageVolumeCallback`, `pendingMountAccount`, `phoneConnectRetryDelaysMs`, `phoneDisconnectRetryDelaysMs`, `safPhoneMountReachabilityOverride`, `apkJob` | delete |
| `directoryScanClockMs = { android.os.SystemClock.elapsedRealtime() }` | `{ System.nanoTime() / 1_000_000L }` |
| `privateLocalDataDirs` (lazy list) | delete (see 4.10) |

### 4.6 Rewrite `init { … }`

Replace the whole `init` block (from `init {` to its closing brace, about lines 265–525) with:

```kotlin
    init {
        com.droid.wayfinder.data.CacheJanitor.registerSession(vmSessionId)
        SharedUi.init()
        // Downloaded network files / extracted archive entries may be sensitive: don't keep them around forever.
        viewModelScope.launch(Dispatchers.IO) { cleanCaches() }
        val roots = loadRoots()
        val pins = settings.pins ?: defaultPins()

        val validSavedPath: (String) -> Boolean = {
            FsPath.isVirtual(it) ||
                (FsPath.isRemote(it) &&
                    (!FsPath.isOneDrive(it) || oneDriveStore.getAccount(it.removePrefix("onedrive://").substringBefore('/')) != null) &&
                    (!FsPath.isDropbox(it) || dropboxStore.getAccount(it.removePrefix("dropbox://").substringBefore('/')) != null)) ||
                File(it).isDirectory || FsPath.zipSplit(it)?.let { z -> File(z.first).isFile } == true
        }
        val savedTabs = settings.tabs.filter(validSavedPath)

        // A requested file opens its enclosing folder with the file selected.
        val startNorm = startPath?.let { FsPath.normalize(it) }
        val startFile = startNorm?.let { fileTarget(it) }
        val start = startFile?.first ?: startNorm?.let { p -> archiveTarget(p) ?: p }
        val startShowsHidden = start != null && (hasHiddenSegment(start) || startFile?.second?.let { hasHiddenSegment(it) } == true)
        val startPaths = when {
            secondaryWindow -> listOf(start ?: primary)
            // A folder passed on the command line (e.g. by xdg-open) opens as a new tab after the restored ones.
            start != null -> savedTabs + start
            else -> savedTabs.ifEmpty { listOf(primary) }
        }
        if (!settings.isColumnVisible(settings.sortKey)) {
            settings.sortKey = SortKey.Name
            settings.sortAsc = true
        }
        val tabs = startPaths.map { newTabState(it) }
        val initialActiveIdx = when {
            secondaryWindow -> 0
            start != null -> tabs.lastIndex
            else -> settings.activeTab
        }.coerceIn(0, tabs.lastIndex)
        val initialVisibility = SharedUi.sidebarVisibility.value
        _state.value = AppState(
            tabs = tabs,
            activeId = tabs[initialActiveIdx].id,
            roots = roots, pins = pins, showHidden = settings.showHidden || startShowsHidden,
            sidebarVisible = settings.sidebarVisible, previewVisible = settings.previewVisible,
            sidebarWidth = settings.sidebarWidth, gridSize = settings.gridSize,
            marks = SharedUi.marks.value, zoom = settings.zoom.coerceIn(0.7f, 1.6f), theme = SharedUi.theme.value,
            modifiedColumn = settings.modifiedColumn,
            typeColumn = settings.typeColumn,
            sizeColumn = settings.sizeColumn,
            tagsColumn = settings.tagsColumn,
            permsColumn = settings.permsColumn,
            columnOrder = settings.columnOrder,
            columnWidths = settings.columnWidths,
            statusBarVisible = settings.statusBarVisible,
            secondaryWindow = secondaryWindow,
            oneDriveAccounts = oneDriveStore.accounts(),
            oneDriveDefaultClientId = oneDriveStore.defaultClientId,
            dropboxAccounts = dropboxStore.accounts(),
            dropboxDefaultAppKey = dropboxStore.defaultAppKey,
            sidebarVisibility = initialVisibility,
        )
        refreshMounts()
        refreshDirectoryIndex()
        if (!secondaryWindow && start != null) persist()
        tabs.forEachIndexed { i, t -> load(t.id, select = startFile?.second?.takeIf { i == initialActiveIdx }) }
        revealInTree(_state.value.active.path)
        roots.firstOrNull()?.let { ensureChildren(it.path) }
        if (initialVisibility.networkAndCloud) discovery.start()
        viewModelScope.launch {
            discovery.hosts.collect { _state.update { s -> s.copy(network = networkEntries()) } }
        }
        viewModelScope.launch {
            discovery.scanning.collect { sc -> _state.update { s -> s.copy(scanning = sc) } }
        }
        _state.update { it.copy(network = networkEntries()) }
        viewModelScope.launch {
            SharedUi.marks.collect { m ->
                val changed = m != _state.value.marks
                _state.update { it.copy(marks = m) }
                // Starred / tag views list marked items, so they follow changes (also from other windows).
                if (changed) listOfNotNull(_state.value.mainTab, _state.value.secondary)
                    .filter { it.path == FsPath.STARRED_ROOT || FsPath.tagOf(it.path) != null }
                    .forEach { load(it.id, keepSelection = true) }
            }
        }
        viewModelScope.launch { SharedUi.theme.collect { t -> _state.update { it.copy(theme = t) } } }
        viewModelScope.launch { SharedUi.sidebarVisibility.collect { vis -> onSidebarVisibilityUpdated(vis) } }
    }
```

Behaviour changes on purpose: the first start opens **Home**, not Recents (Recents comes back in Phase 7 and can be pinned). `SharedUi.init()` and `persist()` keep their current bodies apart from the `handle`/Android lines. Delete the `EXTRA_*` and `STATE_SECONDARY_TABS` constants; delete every remaining `handle.` line in the file (search `handle.`).

### 4.7 Delete Android-only functions

Delete each of these functions entirely (whole body). Use the names, not line numbers. Afterwards, compile and fix callers inside the file by deleting the calls (or the branch that makes them).

| Area | Functions to delete |
|---|---|
| Phone / Bluetooth | `registerPhoneTreeObservers`, `detectPhone`, `isPhoneSafMount`, `applyPhoneTransition`, `requestBluetoothPermission`, `onBluetoothPermissionResult`, `refreshPhoneStatus`, `phoneFiles`, `quickShareDir`, `openQuickShareFolder`, `openPhoneHubSettings`, `openPairedPhone`, `requestMountPhoneStorage`, `openCrossDevicePhoneInSystemFiles`, `requestImportFromPhone` |
| SAF / Google / Linux VM / work profile | `syncPersistedSafMounts`, `requestGoogleAccountSignIn`, `onGoogleAccountPicked`, `openDriveAccount`, `requestMountLinuxFiles`, `importExternalUrisToDownloads`, `requestMountSaf`, `confirmSafMountTip`, `mountSaf`, `unmountSaf`, `setShowSafMountTip`, `openWorkProfile` |
| Windows / tab transfer | `setDetachedTab`, `snapshotTabForTransfer`, `commitDetachedTab`, `adoptTransferredTab`, `moveTabToNewWindow`, `moveTabToDisplay`, `moveTabToWindow`, `launchDetachedSessionWindow`, `promoteToPrimaryWindow`, `demoteToSecondaryWindow`, `tabStateFromTransfer` |
| Share / picker / default handler | `share`, `stageAndShareFiles`, `shareWithLinux`, `mimeOf`, `acceptsForPick`, `pickableSelection`, `pickSelection`, `setCreateFileName`, `canPickFolder`, `targetTreeFolder`, `pickCurrentFolder`, `confirmCreateDocument`, `pick`, `cancelPick`, `maybeShowDefaultHandlerPrompt`, `showDefaultHandlerDialog` |
| Shortcuts / status bar | `syncAppShortcuts`, `toggleHideStatusBar` |
| URIs and Android guards | `trackEncryptedStagedFile`'s `FileProvider` block (keep the function, delete the `runCatching { … getUriForFile … }` part), `resolveDirectOpenDocumentUri`, `resolvePreviewUri`, `importUris`, `isImportable`, `isDirectlyServableByFileProvider`, `isLocalDocumentEntry`, `inspectApkEntry`, `localizeDocPath`, `queryMediaStoreCancellable` |

`resolveDirectOpenDocumentUri` is the only caller of `hasSelfReadUriGrant` (an `AppRoot.kt` helper); deleting it removes the view model's last link to `AppRoot.kt`.

In `onCleared()`, delete the lines that reference deleted fields (receivers, observers, `phoneRetryJob`, `shortcutSyncJob`, `apkJob`, `storageVolumeCallback`, `encryptedStagedUris`).

In `wipeEncryptedStagedFiles()`, delete the `uris` / `revokeUriPermission` loop.

### 4.8 Roots and default pins

Replace `loadRoots()` and `defaultPins(…)`:

```kotlin
    /** Sidebar roots: Home, the whole file system, removable drives, and GVfs mounts (SMB, MTP phones, …). */
    private fun loadRoots(): List<RootVolume> = buildList {
        add(RootVolume(primary, "Home", removable = false, subtitle = freeSpaceLabel(primary)))
        add(RootVolume("/", "File System", removable = false, subtitle = freeSpaceLabel("/")))
        val user = System.getProperty("user.name")
        File("/run/media/$user").listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }?.forEach {
            add(RootVolume(it.path, it.name, removable = true, subtitle = freeSpaceLabel(it.path)))
        }
        System.getenv("XDG_RUNTIME_DIR")?.let { File(it, "gvfs") }?.listFiles()?.filter { it.isDirectory }
            ?.sortedBy { it.name }?.forEach { add(RootVolume(it.path, GvfsNames.label(it.name), removable = true)) }
    }

    private fun freeSpaceLabel(path: String): String? =
        FileInfo.space(path)?.let { "${it.free / (1024L * 1024 * 1024)} GB free" }

    private fun defaultPins(): List<String> =
        listOf("Desktop", "Documents", "Downloads", "Music", "Pictures", "Videos")
            .map { File(primary, it) }.filter { it.isDirectory }.map { it.path }
```

Create `data/GvfsNames.kt` (pure, tested) for GVfs folder names such as `smb-share:server=nas,share=media` or `mtp:host=Google_Pixel_8a_1A2B`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

/** Human labels for GVfs mount folders under `$XDG_RUNTIME_DIR/gvfs`. */
object GvfsNames {
    /** `smb-share:server=nas,share=media` → `media on nas`; `mtp:host=Google_Pixel_8a_X` → `Google Pixel 8a X`. */
    fun label(folderName: String): String {
        val type = folderName.substringBefore(':')
        val keys = folderName.substringAfter(':', "").split(',')
            .mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
            .toMap()
        return when {
            type == "smb-share" && keys["share"] != null && keys["server"] != null -> "${keys["share"]} on ${keys["server"]}"
            type == "mtp" || type == "gphoto2" -> keys["host"]?.replace('_', ' ') ?: folderName
            keys["host"] != null -> keys["host"]!!
            keys["server"] != null -> keys["server"]!!
            else -> folderName
        }
    }
}
```

Add `data/GvfsNamesTest.kt` covering the SMB, MTP, plain-host and unknown cases.

In `refreshMounts()`: delete the lines for Drive accounts, phone, Bluetooth, Quick Access, Linux root, work profiles, and the `syncPersistedSafMounts()` / `registerPhoneTreeObservers()` / `applyPhoneTransition` / `syncAppShortcuts()` calls; delete the same keys from the `_state.update { it.copy(…) }`. Always set `roots = loadRoots()` there (mounts can appear at any time). In `computeMounts`, delete the `safMounts` half.

### 4.9 Opening files

Replace `openFile` and `stageAndOpenFile`:

- Local files (`FsPath.isLocalFile(path)`): `emit(UiEvent.OpenFile(path, chooser))`. No staging, no guards.
- Everything else (archive entries, SMB, WebDAV, FTP, OneDrive, Dropbox): keep the existing staging code that copies the entry into the cache, but make it emit `UiEvent.OpenFile(stagedFile.path, chooser)`. Delete its `FileProvider` / `Uri` branches. The staging folder is under `AppDirs.cache` (it already uses the cache through `ops.stagingRoot` or `cacheDir`; replace `app.cacheDir` with `AppDirs.cache`).

`openWith()` keeps emitting `OpenFile(path, chooser = true)`. Until Phase 7, the shell treats `chooser = true` like a normal open (tracker item 7.2).

When `trash.moveToTrash` throws (for example on `/tmp`), `moveToTrash(paths)` must show a toast with the error and then call `showDialog(Dialog.ConfirmDelete(paths, permanent = true))`, or the equivalent permanent-delete confirmation the code already uses in `requestDelete(permanent = true)`. Look at `requestDelete` and reuse it; do not add a new dialog.

### 4.10 Remove the access guards

Delete `isUnsafeToExpose`, `isStagedViewArchiveZip`, `isLexicalPrivateLocalPath`, `isPrivatePath`, `isUnsafeLocalLoadTarget`, `isUnsafeLocalAddressTarget`, `isSafeLocalRegularFile`, `isSafeLocalDirectory`, `privateLocalDataDirs`. Then fix callers:

- `load(...)`: delete the `if (FsPath.isLocal(path) && isUnsafeLocalLoadTarget(…)) throw …` lines, and the `!isLexicalPrivateLocalPath(path)` condition.
- `ensureChildren(...)`: same as `load`.
- `openFile`, `share` (deleted), properties (`showProperties`): delete `isUnsafeToExpose` checks.
- `refreshDirectoryIndex`: delete the `isUnsafeLocalAddressTarget` filters; walk roots = `listOf(primary) + removable roots` (never `/`).
- `canThumbnail` / `thumbnailSource`: replace `isSafeLocalRegularFile(e)` with `FileInfo.isRegularFileNoFollow(e.path)`.
- `isWithinKnownRoots` / `allKnownRootPaths`: keep.
- `trashBreadcrumbs`, `isInTrash`: keep.

Keep `sanitizeImportedFileName` at the bottom of the file.

### 4.11 Strings and context calls

- `str(id, …)` body → `getString(id, *args)` (import `com.droid.wayfinder.platform.getString`).
- `icuStr(id, …)` body → `icuString(id, *args)`.
- Every remaining `app.getString(…)` → `getString(…)`.
- Every remaining `app.cacheDir` → `AppDirs.cache`.
- `recents(fresh)` and `loadRecents(…)`: remove the MediaStore half; call `RecentFiles.scan(roots = defaultPins(), …)` with `privateDirs = emptyList()`, keep the merge and filter logic. Delete `trashDir` lines that build `.Wayfinder-Trash` paths; skip `trash.isInTrash(path)` instead.
- `noteRecent`, `hasHiddenSegment`, `revealHiddenFor`: keep.
- `showProperties`: delete the APK branch and the `Uri`-based branches. Rewrite the two inspect helpers to use the Phase 3 inspectors:

```kotlin
    private suspend fun inspectMediaEntry(entry: FileEntry): com.droid.wayfinder.data.MediaInfo? =
        if (FsPath.isLocalFile(entry.path)) {
            com.droid.wayfinder.data.MediaInspector.inspectFile(File(entry.path))
        } else {
            com.droid.wayfinder.data.MediaInspector.inspectStream(
                fileName = entry.name,
                fileSizeBytes = entry.size,
                openInput = { repo.fs(entry.path).openInput(entry.path) },
            )
        }

    private suspend fun inspectImageEntry(entry: FileEntry): com.droid.wayfinder.data.ImageInfo? =
        if (FsPath.isLocalFile(entry.path)) {
            com.droid.wayfinder.data.ImageInspector.inspectFile(File(entry.path))
        } else {
            com.droid.wayfinder.data.ImageInspector.inspectStream(openInput = { repo.fs(entry.path).openInput(entry.path) })
        }
```

### 4.12 Finish

1. Remove `ui/BrowserViewModel.kt` from `notYetPorted`. Compile. Fix the remaining errors with [D.2](#d2-error-to-fix-table) and the rules above. Expect 100+ errors at first: work top to bottom.
2. `grep -n 'android\.\|Uri\b\|Context\b' app/src/main/kotlin/com/droid/wayfinder/ui/BrowserViewModel.kt` must print nothing.
3. Write `app/src/test/kotlin/com/droid/wayfinder/ui/BrowserViewModelDesktopTest.kt`. Use a `TemporaryFolder` and `Dispatchers.setMain(StandardTestDispatcher())` from `kotlinx-coroutines-test` (reset it in `@After`). Settings go to the test folder set by `tasks.test` (1.6 and 2.1), never to the real `~/.config`. Create the view model with `BrowserViewModel(LaunchOptions(startPath = tmp.root.path, secondaryWindow = true))` so it does not save tabs.

   Test cases:
   - navigating to `/etc` loads entries without an error (the guard is gone);
   - navigating to a folder reached through a symlink loads;
   - `newTab`, `closeTab`, `reopenClosedTab` keep tab order;
   - `setViewMode` for each of `Details`, `List`, `Grid`, `Columns` updates the active tab;
   - creating a folder, renaming it and deleting it permanently in a temp folder updates the listing.

### Gate

```bash
./gradlew :app:build
```

- [ ] Build passes, including `BrowserViewModelDesktopTest`.
- [ ] `notYetPorted` contains only `ui/*` files and `data/MediaPreview.kt`.

**Suggested commit message:** `Port BrowserViewModel to desktop and remove Android-only features`

---

## Phase 5: UI port

**Goal:** every UI file needed for milestone 1 compiles. Quick Look files stay gated until Phase 8.

**Rules:**
- Change only Android API usage and calls to deleted view model functions. No visual changes beyond removing deleted features' buttons and menu items.
- When a UI element calls a deleted view model function (see 4.7), delete that UI element: the menu item, palette command, button, sidebar row or dialog branch. **Leave the strings in `strings.xml`** (unused strings are harmless and keep upstream merges easy).

### 5.1 Order

Port in this order (each depends on the previous ones). Remove the file from `notYetPorted`, compile, fix, repeat.

| # | File | What to change |
|---|---|---|
| 1 | `ui/theme/Theme.kt` | Delete `dynamicLightColorScheme`/`dynamicDarkColorScheme`, `Build`, `LocalContext`. `WayfinderTheme` uses `if (dark) DarkScheme else LightScheme` |
| 2 | `ui/FileIcons.kt` | `android.icu.text.DateFormat` → `com.ibm.icu.text.DateFormat`. Then re-include `PathAndSortTest.kt` if it was parked |
| 3 | `ui/Thumbnails.kt` | `LocalContext.current` → `LocalPlatformContext.current` (import `coil3.compose.LocalPlatformContext`) |
| 4 | `ui/Gestures.kt` | Delete `PointerSource` Android `MotionEvent` code: keep the object but make `precise` always `true` (desktop pointer is a mouse). Delete `View.startDragAndDrop` code paths and `LocalView`. Keep `mouseGestures`, `DragController`, `dropTarget`, `dragSource` (in-app drag), `RubberBandState`, `MarqueeOverlay`, `rubberBand` |
| 5 | `ui/AdaptiveHelpers.kt` | Keep tooltips and scrollbars. Delete `buildOutboundDragClipData`, `hasSnapshotReadUriGrant`, `WayfinderDragShadowBuilder`, `startSystemFileDrag`, `buildCrossAppClipData`, and the `toAndroidDragEvent` part of `sameWindowDragBridge` (keep the in-window part). External drag comes back in Phase 7 |
| 6 | `ui/ContextMenus.kt` | Delete the `currentDisplayId` parameter and display/window/share/phone/SAF/work-profile items (items calling functions from 4.7) |
| 7 | `ui/CommandPalette.kt` | Same as ContextMenus. Delete the status-bar-hide command (`palette_show_status_…` / `hideStatusBar`); keep the bottom status bar toggle |
| 8 | `ui/ConnectDialog.kt` | `LocalConfiguration.current.screenWidthDp` → D.2 row |
| 9 | `ui/Dialogs.kt` | Secure flag: delete `securePolicy = SecureFlagPolicy.SecureOn` (≈ line 491) and the effect that toggles `FLAG_SECURE` (≈ lines 590–612). Delete the Android settings intents (≈ lines 1385–1410: `ACTION_APPLICATION_DETAILS_SETTINGS`, `ACTION_MANAGE_DEFAULT_APPS_SETTINGS`, the Downloads intent) and the UI that calls them, plus the `SafMountTip` and `DefaultHandler` dialog branches. Notices (≈ line 1330): `ctx.assets.open("THIRD_PARTY_NOTICES.md")` → `requireNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("THIRD_PARTY_NOTICES.md"))`. `MediaFormatters`/`ImageFormatters` uses stay (ported in 3.7) |
| 10 | `ui/SettingsDialog.kt` | Delete Google account, SAF tip, default handler, hide-status-bar settings. Same notices change as Dialogs (≈ line 838) |
| 11 | `ui/Sidebar.kt` | Delete Drive, Phone, Linux files, work profile sections. Pointer icon per D.2 |
| 12 | `ui/Toolbar.kt` | `BackHandler` import (D.2); `LocalConfiguration` (≈ line 956, both `screenWidthDp` and `screenHeightDp`) per D.2; delete the share button and phone path helpers. `WindowInsets.ime` stays (it is 0 on desktop) |
| 13 | `ui/FileList.kt` | Pointer icon: replace the custom-bitmap `PointerIcon` function body with `PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR))`. Delete `requestDragAndDropPermissions`, `toAndroidDragEvent`, `mimeTypes()` external drop code (Phase 7 adds desktop drop), Bluetooth/phone/Quick Share empty-state buttons. Keep all four view modes untouched |
| 14 | `ui/TitleBar.kt` | See 5.2 |
| 15 | `ui/DropboxDialog.kt`, `ui/OneDriveDialog.kt` | Only D.2 fixes expected |
| 16 | `ui/AppRoot.kt` | See Phase 6 (it needs the shell decisions) |

Files that stay gated until Phase 8: `ui/PreviewPane.kt`, `ui/QuickLook.kt`, `ui/QuickLookMedia.kt`, `data/MediaPreview.kt`. There are exactly two call sites, both in `AppRoot.kt` (Phase 6): `PreviewPane(vm, s, Modifier.width(300.dp).fillMaxSize())` (≈ line 1007) and `QuickLook(vm, s)` (≈ line 1022). Delete each call and leave the comment `// Phase 8: restore <the deleted call>` in its place, so `grep -rn 'Phase 8' app/src` finds every one. Keep the `s.quickLook` / `s.previewVisible` state and the toggles; only the drawing is missing until Phase 8.

### 5.2 `ui/TitleBar.kt` → plain tab strip

The Android version drew tabs inside the system caption bar. On desktop the system draws the title bar; the tab strip is an ordinary row.

1. Delete `CaptionMetrics`, `computeCaptionMetrics`, `resolveDesktopCaptionHorizontalInsets`, `resolveCaptionHorizontalInsets`, `captionInsetsSnapshotHash`, `rememberCaptionMetrics`, and every use of `WindowInsets.captionBar`, `systemGestureExclusion`, `LocalView`, `ViewTreeObserver`, `android.graphics.Rect`.
2. In `TitleBar(...)`, replace the caption-metrics padding with a fixed `Modifier.height(40.dp)` row and no horizontal insets.
3. Delete everything about tearing tabs off or dropping them on other windows. In concrete terms:
   - imports of `TabDragSession`, `TabTransferRegistry`, `DisplayTarget`, and `LocalTabStripDropController` (it lived in the deleted `TabDragUi.kt`);
   - in `TitleBar(…)`: `stripController` and every line using it, `registryRev` and the mergeable-window count, `onMergeDropRootX`, `busTarget` and its effects, and the `MergePreviewTab` call; delete the `MergePreviewTab` composable;
   - in the tab's drag gesture (the `awaitEachGesture { … }` block, ≈ lines 863–1060): keep the reorder path (`TabStripDragMath.clampedDraggedLeftPx`, `targetReorderIndex`, the auto-scroll loop, and the final reorder call) and delete the tear-out path (`activeFallbackSession`, `canTearTabOut`, `snapshotTabForTransfer`, `setDetachedTab`, `commitDetachedTab`, `launchDetachedSessionWindow`). In the auto-scroll loop, `while (isActive && activeFallbackSession == null)` becomes `while (isActive)`.
   - Read the whole gesture block before editing. If the reorder path and the tear-out path cannot be separated as described, stop and ask.
4. Keep `TabItem`, `TabPathIcon`, the new-tab button, close buttons, middle-click close, and the context menu (minus deleted items).

### 5.3 Re-include UI-adjacent tests that compile

Try each Robolectric-free UI test (`ui/PropertiesLayoutTest.kt`, `ZoomToastControllerTest.kt`): remove from `testsNotYetPorted`; if it imports Android test classes, replace `androidx.compose.ui.test.junit4.createComposeRule` imports (same name on desktop) and delete `@RunWith(RobolectricTestRunner::class)` / `@Config`. If it still needs Android, put it back with a comment.

### Gate

```bash
./gradlew :app:compileKotlin
./gradlew :app:test
```

- [ ] Every file except `ui/AppRoot.kt` and the four Phase 8 files is out of `notYetPorted`.
- [ ] `grep -rln 'import android\.' app/src/main/kotlin` lists only gated files.

**Suggested commit message:** `Port Compose UI to desktop`

---

## Phase 6: App shell (milestone 1)

**Goal:** a real Wayfinder window that browses local files with tabs and the four view modes.

### 6.1 Port `ui/AppRoot.kt`

Signature stays `fun AppRoot(vm: BrowserViewModel)`.

1. Delete: `bluetoothPermissionLauncher` and every `rememberLauncherForActivityResult` (`treeLauncher`, `systemTreeLauncher`, `accountLauncher`, `phoneImportLauncher`); `LocalView`/`view`; `HostedViewFocusTracker`, `hostedViewFocusTrackers`, `focusTrackerForView`, `viewFocusTracker` and every `if` that reads it (Android multi-window focus; with one Compose window per OS window, the window always owns its focus: where code checks `ownsViewFocus`, treat it as `true`); `rememberConnectedDisplays` and `currentDisplayId`; `TabTransferRegistry` lines; `LocalTabStripDropController`; `.tabDragSessionHost(…)`; the `PickerBanner` composable and its call.
2. Delete **everything from `internal fun buildSystemDocumentOpenFilePickerIntent` (≈ line 1294) to the end of the file** (picker results, content-URI grants, Android "open with", share sheet). `DesktopOpen` (6.2) replaces `openWithSystem`.
3. `LocalWindowDragId`: keep, set from `remember(drag) { System.identityHashCode(drag) }` as today.
4. Key handling (`onKey`, attached with `.onPreviewKeyEvent(::onKey)`): keep. Delete the `isSystemPhoneKey` line and its `if`. Delete the shortcut branch containing `e.nativeKeyEvent.repeatCount` (≈ line 640, move tab to new window: deleted feature).
5. **Escape (D17):** delete `BackHandler(enabled = s.active.canGoBack) { vm.back() }` (≈ line 416). Escape already clears selection/search in `onKey` (≈ line 904); other `BackHandler`s (address bar, dropdowns, Quick Look, compact sidebar) keep working through the window's dispatcher (6.3).
6. Event handling: replace the body of `vm.events.collect { e -> when (e) { … } }` branches as follows. `toasts` is the existing `TransientSnackbarController` in that `LaunchedEffect`. Read `val openWindow = LocalWindowOpener.current` at the top of `AppRoot` (import `com.droid.wayfinder.LocalWindowOpener`).

```kotlin
                is UiEvent.OpenFile -> DesktopOpen.open(e.path, chooser = e.chooser) { msg -> toasts.show(msg) }
                is UiEvent.CopyText -> {
                    java.awt.Toolkit.getDefaultToolkit().systemClipboard
                        .setContents(java.awt.datatransfer.StringSelection(e.text), null)
                    toasts.show("${e.what} copied")
                }
                is UiEvent.NewWindow -> openWindow(e.path)
                is UiEvent.OpenExternalUrl -> {
                    val scheme = e.url.substringBefore("://", "").lowercase()
                    if (scheme == "https" || scheme == "http") {
                        DesktopOpen.open(e.url, chooser = false) { toasts.show("No browser available to open ${e.url}") }
                    }
                }
                is UiEvent.Toast -> {
                    toasts.show(
                        message = e.message,
                        actionLabel = if (e.undo) getString(R.string.action_undo) else null,
                        key = e.key,
                        durationMs = e.durationMs,
                        onAction = if (e.undo) vm::undo else null,
                    )
                }
```

   Delete the branches for events deleted in 4.2 (`Share`, `LaunchTransferredTabWindow`, `RequestBluetoothPermission`, `PickDocumentTree`, `PickGoogleAccount`, `ImportPhoneDocuments`, `OpenSystemPhoneFiles`, `PickResult`, `PickTreeResult`, `CreateDocumentResult`, `PickCancel`, `Finish`). Keep any other branch as it is.
7. Every remaining `ctx.getString` → `getString`; delete `val ctx = LocalContext.current` when nothing uses it.
8. Quick Look call sites: see the Phase 8 rule in 5.1.
9. Remove `AppRoot.kt` from `notYetPorted` and compile.

### 6.2 `platform/DesktopOpen.kt`

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens files and URLs with the desktop's default application (xdg-open). */
object DesktopOpen {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Opens [target] (a local path or URL) off the UI thread. [onError] runs on the main thread with a message.
     * [chooser] is accepted for "Open with"; until Phase 7 it opens with the default application.
     */
    fun open(target: String, chooser: Boolean, onError: (String) -> Unit) {
        scope.launch {
            val error = runCatching {
                val process = ProcessBuilder("xdg-open", target).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                if (process.waitFor() != 0) output.trim().ifEmpty { "No application can open this file" } else null
            }.getOrElse { it.message ?: "Couldn't open" }
            if (error != null) withContext(Dispatchers.Main) { onError(error) }
        }
    }
}
```

`xdg-open` takes one argument and never runs through a shell, so file names with spaces or quotes are safe.

### 6.3 Replace `Main.kt`

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.droid.wayfinder.data.ThemeMode
import com.droid.wayfinder.platform.BackDispatcher
import com.droid.wayfinder.platform.LocalBackDispatcher
import com.droid.wayfinder.platform.Prefs
import com.droid.wayfinder.ui.AppRoot
import com.droid.wayfinder.ui.BrowserViewModel
import com.droid.wayfinder.ui.LaunchOptions
import com.droid.wayfinder.ui.SharedUi
import com.droid.wayfinder.ui.theme.WayfinderTheme

/** Opens a new window ([path] = start folder, or null for Home). Provided to AppRoot by [main]. */
val LocalWindowOpener = staticCompositionLocalOf<(String?) -> Unit> { {} }

private data class WindowSpec(val id: Int, val options: LaunchOptions)

fun main(args: Array<String>) {
    Runtime.getRuntime().addShutdownHook(Thread { Prefs.flush() })
    val systemDark = readSystemDarkMode()
    application {
        val windows = remember { mutableStateListOf(WindowSpec(0, LaunchOptions(startPath = args.firstOrNull()))) }
        val openWindow: (String?) -> Unit = { path ->
            windows += WindowSpec((windows.maxOfOrNull { it.id } ?: 0) + 1, LaunchOptions(startPath = path, secondaryWindow = true))
        }
        for (spec in windows) {
            key(spec.id) {
                WayfinderWindow(spec.options, systemDark, openWindow, onClose = {
                    windows.remove(spec)
                    if (windows.isEmpty()) exitApplication()
                })
            }
        }
    }
}

@Composable
private fun WayfinderWindow(options: LaunchOptions, systemDark: Boolean, openWindow: (String?) -> Unit, onClose: () -> Unit) {
    val back = remember { BackDispatcher() }
    Window(
        onCloseRequest = onClose,
        state = rememberWindowState(width = 1360.dp, height = 1000.dp),
        title = "Wayfinder",
        // onKeyEvent (not onPreviewKeyEvent): runs only when nothing inside the window used the key (D17).
        onKeyEvent = { e -> e.type == KeyEventType.KeyDown && e.key == Key.Escape && back.dispatch() },
    ) {
        val vm = rememberWindowViewModel { BrowserViewModel(options) }
        val mode by SharedUi.theme.collectAsState()
        val dark = when (mode) { ThemeMode.System -> systemDark; ThemeMode.Light -> false; ThemeMode.Dark -> true }
        CompositionLocalProvider(LocalBackDispatcher provides back, LocalWindowOpener provides openWindow) {
            WayfinderTheme(dark) { AppRoot(vm) }
        }
    }
}

/** One ViewModelStore per window, cleared (so the view model's onCleared runs) when the window closes. */
@Composable
private inline fun <reified T : ViewModel> rememberWindowViewModel(crossinline create: () -> T): T {
    val store = remember { ViewModelStore() }
    DisposableEffect(store) { onDispose { store.clear() } }
    return remember(store) { ViewModelProvider.create(store, viewModelFactory { initializer { create() } })[T::class] }
}

// GNOME/GTK colour-scheme setting ('prefer-dark'); false when gsettings is missing.
private fun readSystemDarkMode(): Boolean = runCatching {
    val process = ProcessBuilder("gsettings", "get", "org.gnome.desktop.interface", "color-scheme").start()
    process.inputStream.bufferedReader().readText().contains("dark").also { process.waitFor() }
}.getOrDefault(false)
```

Notes:
- `isSystemInDarkTheme()` is not used: it does not follow the desktop setting here (D16).
- Secondary windows (Ctrl+N) do not save tabs; the first window does.
- Interface zoom: `AppRoot` already scales `LocalDensity` by `s.zoom` (line ≈ 931). Keep it.

### 6.4 Milestone 1 acceptance (manual, with the user)

Run `./gradlew :app:run` and check each item with the user. Record results in the tracker.

| # | Check | Pass when |
|---|---|---|
| M1.1 | Start | Window opens on Home within ~3 s; no exception in the terminal |
| M1.2 | Navigate | Double-click folders, Back/Forward (`Alt+←/→`), Up (`Alt+↑`), breadcrumbs, typing a path in the address bar (`Ctrl+L`), including `/etc` and `/proc` |
| M1.3 | Tabs | `Ctrl+T` new, `Ctrl+W` close, `Ctrl+Shift+T` reopen, `Ctrl+Tab` cycle, drag to reorder, middle-click close; tabs restored after restart |
| M1.4 | View modes | Details, List, Grid, Columns all render a 1,000+ file folder and scroll smoothly |
| M1.5 | Selection | Click, `Ctrl`/`Shift`-click, rubber band, `Ctrl+A`, keyboard focus moves with arrows |
| M1.6 | Menus | Right-click on a file, on empty space, on a tab; command palette `Ctrl+K`; F1 shortcuts sheet |
| M1.7 | File operations | New folder, rename (`F2`), copy/paste inside the app, move to Trash (`Delete`) and restore from Trash, permanent delete (`Shift+Delete`), undo (`Ctrl+Z`) |
| M1.8 | Open | Double-click a PDF, an image, a text file: the default app opens |
| M1.9 | Escape | Escape cancels address editing, closes menus/dialogs, clears selection and search; it never changes folder |
| M1.10 | Theme and zoom | Theme follows the desktop dark setting; `Ctrl+=`/`Ctrl+-` zoom |
| M1.11 | New window | `Ctrl+N` opens a second window; closing it leaves the first; closing the last exits |
| M1.12 | Symlinks | A symlinked folder opens; deleting a folder containing a symlink deletes the link, not the target |

Any failure: fix it if the cause is clear and inside this phase's files; otherwise record it in the tracker and ask the user.

### Gate

- [ ] `./gradlew :app:build` passes.
- [ ] `notYetPorted` holds only the four Phase 8 files.
- [ ] M1.1–M1.12 pass (or failures are recorded and accepted by the user).

**Suggested commit message:** `Desktop app shell: milestone 1 (local browsing, tabs, view modes)`

---

## Phase 7: Daily driver

**Goal:** the things that make it usable every day. Each step is independent; do them in order.

### 7.1 Live folder updates (`data/FolderWatcher.kt`)

The app never sees changes made by other programs. Add a `java.nio.file.WatchService` watcher:

- One `WatchService` per view model. Watch the folders shown by the main tab and the secondary pane (at most two registrations at a time; register/cancel when tabs or panes change paths). Local folders only.
- Events (`ENTRY_CREATE`, `ENTRY_DELETE`, `ENTRY_MODIFY`, `OVERFLOW`) are **debounced 150 ms** per folder, then call the view model's existing refresh for the tab(s) showing that folder with `keepSelection = true`.
- The watcher loop runs on `Dispatchers.IO` inside `viewModelScope`; `onCleared` closes the service.
- Control Panel constant: `private const val DEBOUNCE_MS = 150L`.
- Test: create a temp folder, start watching, create a file, assert the callback fires once within 2 s.

### 7.2 Open with (`platform/DesktopOpen.kt`)

- `chooser = true`: run `gio info -a standard::content-type <path>` to get the MIME type, then `gio mime <type>` to list registered applications (parse the "Registered applications:" and "Recommended applications:" sections: one `.desktop` id per line). Show them in the existing Open-with UI if there is one; otherwise in a simple `AlertDialog` list (allowed: no reusable equivalent exists). Launch the choice with `gio launch /usr/share/applications/<id> <path>` (search `~/.local/share/applications` first).
- Unit-test the `gio mime` output parser with a captured sample (put the sample text in the test).

### 7.3 File clipboard with other apps

- Copy/cut in Wayfinder also puts the files on the system clipboard as `text/uri-list` and `x-special/gnome-copied-files` (`copy\nfile:///…` or `cut\nfile:///…`), through a `java.awt.datatransfer.Transferable`.
- Paste in Wayfinder: if the in-app clipboard is empty, read `x-special/gnome-copied-files`, else `text/uri-list`, else `javaFileListFlavor` from the system clipboard, convert `file://` URIs to paths, and call the existing paste/drop path (`dropOn(targetDir, paths, copy)`).
- Manual check with the user: copy in Wayfinder, paste in Dolphin; copy in Dolphin, paste in Wayfinder.

### 7.4 Drag and drop with other apps

- Drop into Wayfinder: Compose desktop `Modifier.dragAndDropTarget` with `DragAndDropEvent.awtTransferable`; accept `DataFlavor.javaFileListFlavor`, then call `dropOn(targetDir, paths, copy = true)`.
- Drag out of Wayfinder: `Modifier.dragAndDropSource` with a `DragAndDropTransferData` wrapping a `Transferable` that offers `javaFileListFlavor` and `text/uri-list`.
- This is the riskiest step on XWayland. If dragging to native Wayland apps fails, keep drop-in working and record the limitation; do not add workarounds without asking.

### 7.5 Recents

- `recents()` already scans the default pins (4.11). Add `~/.local/share/recently-used.xbel` entries: parse `<bookmark href="file:///…" modified="…">` with `javax.xml.parsers` (pure function in `data/RecentlyUsedXbel.kt`, tested), keep local files that still exist, merge with `RecentFiles.merge`.

### 7.6 Drives appearing and disappearing

Watch `/run/media/$USER` and `$XDG_RUNTIME_DIR/gvfs` with the same `WatchService` approach (debounced 500 ms) and call `refreshMounts()`. Unmount (eject) for removable roots: `udisksctl unmount -b <device>` needs the device; use `gio mount -u <path>` instead (works for both GVfs and udisks mounts).

### 7.7 Video thumbnails

`coil-video` is gone. For video files, generate a cached JPEG with `ffmpeg -v error -ss 1 -i <in> -frames:v 1 -vf scale=320:-1 <out.jpg>` (`ffmpeg` ships with `ffprobe`; check with `command -v ffmpeg` first and stop and ask if missing). Cache key: SHA-1 of `path + size + mtime`, folder `AppDirs.cache/thumbs`. At most 2 concurrent ffmpeg processes (a `Semaphore(2)`). `thumbnailSource` returns the cached file.

### Gate

- [ ] `./gradlew :app:build` passes with the new tests.
- [ ] Manual: an external `touch` in the open folder shows up within a second; Open with lists apps; clipboard both ways; drag in; a USB stick appears and ejects.

**Suggested commit message:** `Daily-driver features: live updates, open with, clipboard, drag and drop, recents, drives`

---

## Phase 8: Quick Look and previews

**Goal:** Space opens Quick Look again; the preview pane and the Properties media/image sections work.

The metadata layer (`ImageInfo`, `MediaInfo`, `MediaPreviewSupport`) was ported in 3.7. This phase is the drawing.

1. Add `implementation("org.apache.pdfbox:pdfbox:3.0.8")` after the metadata-extractor line.
2. `data/MediaPreview.kt` (`MediaPreviewLoader`, `AnimatedDrawableResult`, `AnimatedCanvasTooLargeException`): delete `ImageDecoder`, `MediaMetadataRetriever`, `Drawable`, `ParcelFileDescriptor`, `Os` usage. Still images and animated GIF/WebP go through Coil (already used by `Thumbnails.kt`). Audio cover art: `ffmpeg -v error -i <in> -an -c:v copy -frames:v 1 -f image2 <out>` into `AppDirs.cache/thumbs` (same cache key and `Semaphore(2)` as 7.7); title/artist/album from `MediaInspector` tags. Delete whatever has no desktop use; keep public names that `QuickLookMedia`/`PreviewPane` still call. Port the remaining tests in `qa/QuickLookMediaPreviewTest.kt` only if they are not Robolectric UI tests (otherwise Phase 12).
3. `ui/QuickLook.kt`: images (Coil), text (first 512 KB, as today), PDF (PDFBox: `Loader.loadPDF(file)` → `PDFRenderer(doc).renderImageWithDPI(page, 110f)` → `toComposeImageBitmap()`; render on `Dispatchers.IO`, one page at a time, close the document in `DisposableEffect`), others: icon + Properties summary + "Open" button. `BackHandler` import per D.2.
4. `ui/QuickLookMedia.kt`: delete the ExoPlayer player and its controls. For audio/video show the thumbnail/cover, the ffprobe summary, and an "Open in default player" button (`DesktopOpen.open`). Embedding a player (vlcj) is GPL-licensed: **ask the user** before considering it.
5. `ui/PreviewPane.kt`: `Uri` → `File`; Coil context per D.2.
6. Restore every `// Phase 8` call site (`grep -rn 'Phase 8' app/src` must print nothing afterwards).

### Gate

- [ ] `notYetPorted` is empty. `./gradlew :app:build` passes.
- [ ] Manual: Space on an image, a PDF, a text file, a video and an audio file.

**Suggested commit message:** `Quick Look and previews on desktop (Coil, PDFBox, ffprobe)`

---

## Phase 9: Network shares

1. **Credentials:** with the user present, connect to an SMB share with "remember" ticked, restart the app, reconnect without a prompt. Check the keyring entry: `secret-tool search application wayfinder` shows `key = wayfinder_smb`. If `secret-tool` fails, the app must show an error and not save the password.
2. **Discovery:** in `NetworkDiscovery.start()`, also run `avahi-browse -rtpk _smb._tcp` (parseable output: lines starting `=` with fields separated by `;`: interface, protocol, name, type, domain, hostname, address, port). Parse into `DiscoveredHost(address, label)` in a pure, tested function `parseAvahiLine`. Run it once per `scan()`; kill the process after 5 s.
3. **GVfs:** shares mounted with `gio mount smb://…` (or from another file manager) appear as roots through 4.8. Nothing else to build.
4. Re-include `qa/WebDavIntegrationTest.kt` (MockWebServer) and `qa/SmbDiscoveryThrottleTest.kt` with Robolectric removed.

**Gate:** build passes; manual SMB browse/copy/rename/delete on a real share with the user; WebDAV and FTP integration tests pass.

**Suggested commit message:** `Network shares: keyring credentials and avahi discovery`

---

## Phase 10: Cloud accounts

1. **OneDrive:** the browser sign-in already uses a loopback redirect (`OneDriveAuthManager` binds `127.0.0.1`). Make `openExternalUrl` use `DesktopOpen.open(url)`. Test sign-in with the user.
2. **Dropbox:** the custom-scheme redirect (`com.droid.wayfinder.dropbox://oauth`) is gone with its activity. Use the existing code-paste flow (`startDropboxCodePasteSession` / `completeDropboxCodePasteSignIn`) as the only flow: delete `startDropboxBrowserSignIn` and its UI button (hard cut), or ask the user whether a loopback redirect is wanted (it needs a Dropbox app setting change by the app owner).
3. Google Drive stays out (no `AccountManager`). Later option: rclone mounts appear as roots automatically.

**Gate:** build passes; manual sign-in, list, upload, download for OneDrive and Dropbox with the user.

**Suggested commit message:** `Cloud accounts on desktop: OneDrive loopback sign-in, Dropbox code flow`

---

## Phase 11: Packaging and performance

1. `./gradlew :app:createDistributable` → `app/build/compose/binaries/main/app/wayfinder/`.
2. Add `packaging/install.sh` (user runs it): copies the distributable to `~/.local/opt/wayfinder`, writes `~/.local/bin/wayfinder` (a launcher script that sets `_JAVA_AWT_WM_NONREPARENTING=1` and execs the app with `"$@"`), writes `~/.local/share/applications/wayfinder.desktop` (`Exec=wayfinder %U`, `MimeType=inode/directory;`), and installs a 256 px PNG icon (export it once from the old `ic_launcher_foreground.xml`, recovered with `git show HEAD~N:app/src/main/res/drawable/ic_launcher_foreground.xml`, and commit the PNG under `packaging/`).
3. **Default file manager** is a user choice. Tell the user the command and let them run it: `xdg-mime default wayfinder.desktop inode/directory` (currently `kitty-open.desktop`).
4. Startup: measure time to first frame (add `-Dwayfinder.trace=true` to print `System.nanoTime()` deltas from `main` to the first composition of `AppRoot`, as one `println` guarded by the property). Only if it is above 1.5 s, try a JDK 25 AOT cache (`-XX:AOTCacheOutput` on a training run, then `-XX:AOTCache`) through `jvmArgs` and keep it only if it saves at least 25 %.
5. Scrolling: open a 10,000-file folder in each view mode. If scrolling stutters, the first suspect is that rows receive the whole `AppState` (`EntryRow(vm, s, …)`, `GridCell(vm, s, …)`), so every state change recomposes every visible row. Do **not** change this without measurements: enable Compose compiler reports, find the unstable parameters, and ask the user before restructuring.

**Gate:** the installed app starts from the launcher, opens folders passed by other apps (`xdg-open ~` after the user sets the default), and the startup and scrolling checks are recorded.

**Suggested commit message:** `Packaging: distributable, launcher, desktop entry`

---

## Phase 12: Cleanup and test debt

1. **Test debt:** `testsNotYetPorted` must become empty. For each remaining test, either port it to desktop (`createComposeRule`, temp folders, no Robolectric) or delete it, and write one line per test in the tracker saying which and why. Priority: `qa/BrowserViewModelQaTest.kt`, `security/AddressAutocompleteSecurityTest.kt`, `security/ParserFuzzTest.kt`, `qa/KeyboardFocusNavigationTest.kt`, `qa/KeyboardShortcutsUiTest.kt`, `qa/MarqueeSelectionUiTest.kt`, `qa/SelectionToolbarUiTest.kt`, `qa/DetailsColumnsCustomizationTest.kt`, `qa/TrashSubfolderGuardsTest.kt` (rewrite for the freedesktop trash).
2. Delete the port-gate block from `app/build.gradle.kts` once both lists are empty.
3. Docs: README (desktop build and run), CONTRIBUTING ("Reporting bugs": distro, desktop, Wayfinder version), `THIRD_PARTY_NOTICES.md` (drop media3, exifinterface, coil-video, Robolectric; add icu4j, org.json, kxml2, pdfbox, metadata-extractor), `PRIVACY.md` (Android permissions section). Update `docs/desktop-port-audit.md` with a "Done" note at the top.
4. CI: `.github/workflows/ci.yml` and `release.yml` are Android. Write the new `ci.yml` (Ubuntu runner, `actions/setup-java` with Temurin 25, `./gradlew :app:build`) and hand the push to the user. Delete `release.yml` or ask the user what releases should produce.
5. `build.sh` (project-cache redirect helper): unchanged; it still works with the new tasks.

**Gate:** `./gradlew :app:build` passes with no port gate; `grep -rn 'android\.' app/src --include=*.kt` prints nothing except comments.

**Suggested commit message:** `Finish desktop port: tests, docs, CI`

---

## Part E: Performance rules

Apply these everywhere; each was chosen because it removes measurable cost, not speculatively.

1. **No I/O on the main thread.** File system, process launches (`xdg-open`, `gio`, `gsettings`, `secret-tool`, `ffprobe`), and JSON writes run on `Dispatchers.IO` or the `Prefs` writer thread. Two accepted exceptions: `DesktopPrefs.read()` once at start, before the first window; and the first `secret-tool` lookup per key alias in `SecretBox` (cached afterwards).
2. **One stat per directory entry** (3.2). Never call `File.isDirectory`, `length`, `lastModified` separately in listing loops.
3. **Never walk `/`.** The directory index walks Home and removable drives only, with the existing limits (`DEFAULT_MAX_DEPTH = 5`, `DEFAULT_MAX_DIRS_VISITED = 1_500`) and `SKIPPED_DIR_NAMES` (now including `.local`).
4. **Debounce file-system events** (150 ms folders, 500 ms drives) and coalesce per folder.
5. **Bound background processes**: at most 2 `ffmpeg`/`ffprobe` at a time; `avahi-browse` killed after 5 s.
6. **Lazy lists keep stable keys** (`key = { it.path }` is already used in `FileList.kt`; do not remove it).
7. **Thumbnails** are requested at display size (`ImageRequest.Builder(…).size(sizePx)`, already done) and cached on disk keyed by path + size + mtime.
8. **Settings writes are batched** by `Prefs` (one background thread, atomic rename).

---

## Part F: Troubleshooting

### F.1 Blank or grey window

Hyprland is a non-reparenting window manager, which confuses Java's X11 toolkit under XWayland. Run:

```bash
_JAVA_AWT_WM_NONREPARENTING=1 ./gradlew :app:run
```

If that fixes it, the installed launcher (Phase 11) sets the same variable. Do not add the variable inside the app: it must be set before the JVM starts.

### F.2 `Could not resolve` for a dependency

Check the version in `gradle/libs.versions.toml` against Part B. Do not change versions on your own; stop and ask.

### F.3 `Unknown JVM target` or toolchain errors

The toolchain must be JDK 25 (`/usr/lib/jvm/java-25-openjdk`). Run `./gradlew -q javaToolchains`. If Gradle cannot find it, stop and ask (do not switch to `jvmToolchain(21)` without the user).

### F.4 App fails at start with a `JSONException`

A settings file is corrupt. Tell the user which file (`~/.config/wayfinder/<name>.json`) and that deleting it resets those settings. Do not add silent recovery.

### F.5 Compose test fails with `HeadlessException`

Desktop UI tests should run headless. If one does not, run it with `-Djava.awt.headless=true` in `tasks.test { systemProperty(...) }` and tell the user.

### F.6 `gio trash` fails

`gio` refuses some mounts (for example `/tmp`). The app then offers permanent delete (4.9). That is expected behaviour, not a bug.

### F.7 An instruction does not match the code

Stop and ask (A.3). Quote the step number and what you found.

---

## Part G: Grilling record

Rounds 1–3 were done while the plan was written. Round 4 was a separate review of the finished draft: every file, function, field, test and string named in the plan was checked against the code, and phase order was checked with a script that maps each file's dependencies (scratch output, not kept). What each round found and what changed:

| Round | Finding | Fix in this plan |
|---|---|---|
| 1 | `BrowserViewModel` calls `resolveAddress`, which lives in `Toolbar.kt` (a UI file ported later), so Phase 4 could not compile | Step 4.1 moves it, unchanged in signature and package, to `ui/AddressResolution.kt` |
| 1 | `resolveAddress` itself bans `/etc`, `/proc` and Android paths (`FORBIDDEN_LOCAL_PREFIXES`), a second copy of the access guard the audit missed | Step 4.1.3 removes those lines |
| 1 | `KeyboardShortcuts.kt` was "needs changes" in the audit, but its only user is `MainActivity` (Android's system helper); the F1 sheet is separate | Deleted in 1.7 |
| 1 | Cloud data files were planned for the cloud phase, but the view model keeps cloud code, so it could not compile in Phase 4 | Cloud data files ported in 3.6; only sign-in testing waits for Phase 10 |
| 1 | `AppState.primaryRootPath` matched the label "Internal storage" | Rewritten to Home in 4.2 |
| 2 | Default start tab was Recents, which depends on MediaStore | First start opens Home (4.6); Recents rebuilt in 4.11 and 7.5 |
| 2 | `isSystemInDarkTheme()` cannot be relied on to follow Hyprland's setting | D16 / 6.3 read `gsettings` once |
| 2 | Compose's desktop `BackHandler` did not fire on Escape in a test | Own `platform/BackHandler` (D11), tested |
| 2 | `gio trash --list` missed an item; `gio trash` refuses `/tmp` | Trash reads `~/.local/share/Trash` directly (D9); permanent-delete fallback (4.9) |
| 2 | `THIRD_PARTY_NOTICES.md` is read from Android `assets` in two dialogs | Moved to resources (1.7); readers changed (5.1 rows 9–10) |
| 2 | Deprecated Gradle/Compose accessors (`currentOs`, `uiTestJUnit4`, `tasks.registering`) | Direct coordinates and `tasks.register<T>` |
| 3 | Unit tests would write to the user's real `~/.config/wayfinder` through `Prefs` | System properties `wayfinder.configDir` / `wayfinder.cacheDir` set by `tasks.test` (4.12) |
| 3 | `SecretBox` tests would write to the real keyring | No automated keyring test; manual check in Phase 9 |
| 3 | The directory index would walk `/` once "File System" is a root | Index walks Home and removable roots only (4.10, Part E.3) |
| 3 | Removing `Picker.kt` breaks `DirectoryIndex` (uses `PickerMode`) | 3.1 step 4 |
| 3 | `MainActivity.isSupportedArchiveName` is used by the view model | Moved to `FsPath` in 2.8 |
| 3 | `nativeKeyEvent.repeatCount` (Android) in `AppRoot` sits in the move-tab-to-new-window shortcut, a deleted feature | Branch deleted in 6.1.3 |
| 3 | Shell commands with user file names could break on spaces or be injected | All processes use `ProcessBuilder` argument lists, never a shell (6.2, 3.3) |
| 4 (post-draft) | There are 100 test files, not 99 (the SMB helper lives under `com/hierynomus`) | Counts fixed in Phase 0, 1 and H.2 |
| 4 | `FileOperations` and `SelectionActions` (Phase 2) need `TrashManager`, which was gated until Phase 3 | `TrashManager.kt` re-included unchanged in 2.13, rewritten in 3.3 |
| 4 | `AppState` and `BrowserViewModel` (Phase 4) and `Dialogs` (Phase 5) use `MediaInfo`, `ImageInfo`, their inspectors and formatters, and `MediaPreviewSupport`, all planned for Phase 8, so Phase 4 could not compile | Metadata layer moved to new step 3.7 with exact constant tables extracted from the media3/exifinterface jars; Phase 8 keeps only the UI |
| 4 | `AppState` calls `visibleColumnsForWidthDp` in `FileList.kt` (Phase 5) | Moved to `ui/DetailsColumns.kt` in 4.1b |
| 4 | `ServerStore` implements `CredentialProvider`; the draft's new header dropped it | 2.12 keeps `: CredentialProvider` |
| 4 | Cloud REST file systems take `context: Context? = null` and declare a local `cacheDir`, so renaming the parameter to `cacheDir` would shadow it | Parameter is `tempDir` (3.6) |
| 4 | `DropboxAuthManager` uses `Uri` only in `DropboxOAuthCallbackBus.deliver`, not `Uri.parse` | 3.6 changes that one parameter and gives the query helper |
| 4 | The `.Wayfinder-Trash` display block is in `FsPath.breadcrumbs`, not `friendlyPath` | Deleted in 2.8; no new parameter needed |
| 4 | `Prefs` writer was a non-daemon thread, which would keep the JVM alive after the last window closed | Daemon thread; the shutdown hook still flushes |
| 4 | Window-level Escape on `onPreviewKeyEvent` would run before `AppRoot`'s own Escape handling, and the root `BackHandler` would turn Escape into "go back a folder" | `onKeyEvent` (bubbling) and D17: Escape never navigates |
| 4 | Launching with a folder argument would have replaced the saved tabs | 4.6 appends it as a new tab and keeps the rest |
| 4 | `isStarted` in `NetworkDiscovery` read the deleted NSD listener | 3.5 adds a `started` flag |
| 4 | Kotlin `a and b != c` is correct but easy to misread | Parentheses added in every mode check (2.6, 3.2) |

---

## Part H: Implementation tracker

Update this section at the end of every phase: tick boxes, fill dates and notes. Keep it in this file.

### H.1 Phase status

| Phase | Status | Gate passed | Date | Commit (by user) | Notes |
|---|---|---|---|---|---|
| 0 Preflight | ✅ | yes | 2026-12-07 | | JDK 25 arrived mid-run; Phase 1 first built on JDK 27, since reverted |
| 1 Build cutover | ✅ | yes | 2026-12-07 | | Placeholder window not checked separately |
| 2 Platform layer | ✅ | yes | 2026-12-07 | | Phases 2-6 built in parallel and compiled together |
| 3 Desktop data layer | ✅ | yes | 2026-12-07 | |  |
| 4 BrowserViewModel | ✅ | yes | 2026-12-07 | | UiEvent.Finish kept |
| 5 UI port | ✅ | yes | 2026-12-07 | |  |
| 6 App shell (M1) | ✅ | yes | 2026-12-07 | db74e2c | User: "seemed to be working fine" (items not reported one by one) |
| 7 Daily driver | 🔄 | build only | 2026-12-07 | | Drag-out added after bf7227c; manual checks pending |
| 8 Quick Look | 🔄 | build only | 2026-12-07 | | Manual checks pending |
| 9 Network shares | ⬜ | | | | |
| 10 Cloud accounts | ⬜ | | | | |
| 11 Packaging | 🔄 | | 2026-12-07 | | 11.1-11.2 done early at the user's request |
| 12 Cleanup | ⬜ | | | | |

Status: ⬜ not started · 🔄 in progress · ✅ done · ⛔ blocked (say why in Notes)

### H.2 Port gate counts

| After phase | Main files in `notYetPorted` | Test files in `testsNotYetPorted` | Tests passing |
|---|---|---|---|
| 0 (baseline) | – (82 main files) | – (100 test files) | Android: 704 / 705 on JDK 21 |
| 1 | 59 (expected) | 80 (expected) | 3 |
| 2 | | | |
| 3 | | | |
| 4 | | | |
| 5 | | | |
| 6 | 4 | 49 | 281 (phases 2-6 combined) |
| 7 | 4 | 49 | 285 |
| 8 | 0 | 49 | 286 |
| 12 | 0 | 0 | |

### H.3 Step checklist

**Phase 0**
- [x] 0.1 JDK 25 installed (user)
- [x] 0.2 Work committed (user)
- [x] 0.3 JDK 25 verified
- [x] 0.4 Clean tree, baseline recorded
- [x] 0.5 Rules and audit read

**Phase 1**
- [x] 1.1 Wrapper 9.9.3
- [x] 1.2 Version catalog
- [x] 1.3 Root build file
- [x] 1.4 settings.gradle.kts unchanged (checked)
- [x] 1.5 gradle.properties
- [x] 1.6 app build file
- [x] 1.7 Android-only files deleted (62 left)
- [x] 1.8 Tests for deleted subjects deleted (80 left)
- [x] 1.9 Port gate filled
- [x] 1.10 platform/Strings.kt
- [x] 1.11 Placeholder Main.kt
- [x] 1.12 StringsTest
- [x] 1.13 AGENTS.md / CONTRIBUTING.md commands
- [ ] Gate: build + placeholder window

**Phase 2**
- [x] 2.1 AppDirs
- [x] 2.2 Prefs
- [x] 2.3 PosixStat
- [x] 2.4 BackHandler
- [x] 2.5 PlatformTest
- [x] 2.6 FileInfo
- [x] 2.7 Sorting
- [x] 2.8 RemoteUri / FsPath trimmed, `isSupportedArchiveName` moved
- [x] 2.9 Models trimmed
- [x] 2.10 Settings
- [x] 2.11 SharedUi
- [x] 2.12 ServerStore / SecretBox
- [x] 2.13 Pure data files re-included
- [x] 2.14 Their tests re-included
- [x] Gate

**Phase 3**
- [x] 3.1 DirectoryIndex desktop rules
- [x] 3.2 Fast listing + tests
- [x] 3.3 Freedesktop TrashManager + tests, friendlyPath
- [x] 3.4 RecentFiles
- [x] 3.5 NetworkDiscovery
- [x] 3.6 Cloud data files (+ their tests without Robolectric)
- [x] 3.7 Media/image metadata: constants, ImageInfo (metadata-extractor), MediaInfo (ffprobe), MediaPreviewSupport split, tests
- [x] Gate

**Phase 4**
- [x] 4.1 AddressResolution.kt
- [x] 4.1b DetailsColumns.kt
- [x] 4.2 AppState
- [x] 4.3 I18n
- [x] 4.4 TabTransfer
- [x] 4.5 Constructor and fields
- [x] 4.6 init
- [x] 4.7 Android-only functions deleted
- [x] 4.8 Roots, pins, GvfsNames + test, refreshMounts
- [x] 4.9 Opening files, trash fallback
- [x] 4.10 Access guards removed
- [x] 4.11 Strings, recents, properties stubs
- [x] 4.12 Compiles; BrowserViewModelDesktopTest; test config dirs
- [x] Gate

**Phase 5**
- [x] 5.1 rows 1–15 ported
- [x] 5.2 Tab strip
- [x] 5.3 UI tests re-included where possible
- [x] Gate

**Phase 6**
- [x] 6.1 AppRoot
- [x] 6.2 DesktopOpen
- [x] 6.3 Main.kt
- [x] 6.4 M1.1–M1.12 checked with the user
- [x] Gate

**Phase 7**
- [x] 7.1 Folder watcher
- [x] 7.2 Open with
- [x] 7.3 File clipboard
- [x] 7.4 Drag and drop
- [x] 7.5 Recents (xbel)
- [x] 7.6 Drive hot-plug and eject
- [x] 7.7 Video thumbnails
- [ ] Gate

**Phase 8**
- [x] 8.1 pdfbox dependency
- [x] 8.2 MediaPreview (loader on Coil/ffmpeg)
- [x] 8.3 QuickLook (images, text, PDF)
- [x] 8.4 QuickLookMedia (no embedded player)
- [x] 8.5 PreviewPane
- [x] 8.6 All `// Phase 8` call sites restored
- [ ] Gate (port gate for main files empty)

**Phase 9**
- [ ] 9.1 Keyring credentials (manual)
- [ ] 9.2 avahi discovery + parser test
- [ ] 9.3 GVfs roots checked
- [ ] 9.4 Network tests re-included
- [ ] Gate

**Phase 10**
- [ ] 10.1 OneDrive
- [ ] 10.2 Dropbox (decision recorded)
- [ ] Gate

**Phase 11**
- [x] 11.1 Distributable
- [x] 11.2 install.sh, launcher, desktop entry, icon
- [ ] 11.3 Default handler command given to user
- [ ] 11.4 Startup measured
- [ ] 11.5 Scrolling measured
- [ ] Gate

**Phase 12**
- [ ] 12.1 Test debt resolved (log below)
- [ ] 12.2 Port gate block deleted
- [ ] 12.3 Docs
- [ ] 12.4 CI (user pushes)
- [ ] Gate

### H.4 Test debt log (Phase 12)

| Test file | Ported / Deleted | Reason |
|---|---|---|
| | | |

### H.5 Issues and decisions log

| Date | Phase.step | Issue or question | Decision (by whom) |
|---|---|---|---|
| 2026-12-07 | 4.2 | `closeTab` still needs `UiEvent.Finish` | Kept; closes the window (orchestrator) |
| 2026-12-07 | 6 | Sidebar crashed at start: Home also listed under `/` (duplicate key) | Fixed (orchestrator) |
| 2026-12-07 | E.3 | "Everywhere" search walked `/` | `/` excluded (orchestrator) |
| 2026-12-07 | 2.12 | A transient keyring lookup failure would store a new key over the old one | Open |
| 2026-12-07 | 3.3 | Restore no longer rejects symlinked parent folders | Open |
| 2026-12-07 | 6.4 | User saw few animations; may be how the original app is built | Noted only, no change for now (user) |
| 2026-12-07 | 7.3 | "System clipboard only when the in-app one is empty" would paste stale files after any in-app copy | Files copied elsewhere win (agent) |
| 2026-12-07 | 7.4 | Drag-out needs the custom in-app drag replaced or bridged to AWT | Not done; ask user |
| 2026-12-07 | 8.2 | Coil on desktop shows only the first frame of GIF/WebP | Static for now; ask user |
| 2026-12-07 | 8.4 | Playback keyboard hooks in FocusCoordinator/AppRoot now have no caller | Left in place until the player question is settled |
| 2026-12-07 | F.5 | Tests now run with java.awt.headless=true so they never touch the real clipboard | Done (agent) |
| 2026-12-07 | 7.4 | Drag-out | Bridged to Java native drag once the pointer leaves the window; copy only, so dragging out and back, or between windows, copies (user chose this route) |
| 2026-12-07 | 8.2 | Animated GIF/WebP | Decoded with Skia, which Compose already ships (user) |
| 2026-12-07 | 11.1 | The app image bundles the JDK 27 runtime that Gradle runs on (code still targets 25) | Left as is; revisit in 11 |
| 2026-12-07 | 5 | Right and middle click did nothing: desktop `awaitFirstDown` reports the left button only | Fixed with `awaitAnyDown` (agent), reported by user |
| 2026-12-07 | 6.4 | Few animations | Never there: the Android code had the same 5 animation calls; none lost in the port (agent) |
| 2026-12-07 | 11.4–11.5 | Slow start, grey frames, late thumbnails, idle repaints (user recording) | Plan in `docs/performance-plan.md`; user approved D1–D4 (network scan on demand, shared thumbnail cache, trimmed runtime, row restructuring). Goal: beat Dolphin; the user alone decides the default file manager |
| 2026-12-08 | 11.4–11.5, 7.2 | Abrupt reveal at launch, slow image opening, broken Properties dialog, no way to set a default app (user) | Plan in `docs/startup-open-properties-plan.md`. User decided Q1–Q4: the fast M3 fade spec; Quick Look only as a fallback; "Always use" unchecked by default; no Undo when there was no previous default. Implemented the same day; the opening-speed measurements and manual checks are still open |
