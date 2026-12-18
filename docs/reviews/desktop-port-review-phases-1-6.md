# Code review brief: desktop port, Phases 1–6

## Context

Wayfinder (Android, Kotlin, Compose) ported to a desktop-only Compose Desktop (JVM) app for Linux, on branch `desktop-port`. The changes are uncommitted: compare the working tree with `HEAD` (`437ef1b`), including untracked files. The spec is `MASTER PLAN.md` (Part B = locked decisions, D.2 = replacement rules). Project rules: `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/`. Review with read-only git.

## State

- `./gradlew :app:build` passes: 281 tests, 0 failures, JDK 25.
- Gated (not compiled): 4 main files (`ui/PreviewPane`, `ui/QuickLook`, `ui/QuickLookMedia`, `data/MediaPreview`, Phase 8) and 49 test files.
- **The UI has not been verified by running it.** One launch crashed in the sidebar; the fix builds and has a view model test, but the app was not relaunched. Manual checks M1.1–M1.12 are pending.

## Change matrix

Paths are relative to `app/src/main/kotlin/com/droid/wayfinder/`.

| Area | Files | Change | Plan | Review focus |
|---|---|---|---|---|
| Build | `gradle/*`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle.properties` | Kotlin/JVM + Compose Desktop, string generator, port gate, metadata-extractor | 1, 3.7 | Dependencies match D3 |
| Removed | Android entry points, SAF, phone, Drive, APK, shortcuts, picker, tab tearing, Android resources, their tests | Deleted | 1.7, 1.8 | Nothing kept was lost |
| Platform (new) | `platform/{Strings,AppDirs,Prefs,PosixStat,BackHandler,DesktopOpen}` | Android service replacements, copied from the plan | 1, 2, 6.2 | Prefs write failures |
| Entry | `Main.kt` | Multi-window, Escape dispatch, `LocalWindowOpener`, `LocalWindowCloser` (added) | 6.3 | Window and view model lifecycle |
| Data core | `data/{FileInfo,FsPath,RemoteUri,Models,Settings,Sorting,FileSystem,DirectoryIndex,FileOperations}`, `ui/SharedUi` | Android calls and path bans removed, one stat per entry. `FileOperations` lost the in-place replace path | 2, 3.1, 3.2 | Replace-file safety |
| Secrets | `data/ServerStore` | Key kept in the keyring through `secret-tool` | 2.12 | Risk R1 |
| Trash | `data/TrashManager` | Rewritten for freedesktop trash, `gio trash` | 3.3 | R2, R3; data loss paths |
| Recents, discovery | `data/{RecentFiles,NetworkDiscovery}` | MediaStore and NSD removed; `start()` now scans port 445 on the subnet | 3.4, 3.5 | Scan behaviour |
| Cloud | `data/{OneDrive,Dropbox}*` | `Prefs` storage, `tempDir`, `java.net.URI` callback | 3.6 | Token handling |
| Media | `data/{ImageInfo,MediaInfo,MediaPreviewSupport,AndroidMediaConstants}` | metadata-extractor and `ffprobe` with a 10 s watchdog | 3.7 | R6; process handling |
| View model | `ui/{BrowserViewModel,AppState,I18n,AddressResolution,DetailsColumns}`, `data/{TabTransfer,GvfsNames}` | About 2,000 lines of Android features and access guards removed; new roots, pins, open and trash fallback | 4 | Largest diff; R4, R5 |
| UI | `ui/{AppRoot,TitleBar,Toolbar,FileList,Sidebar,Gestures,AdaptiveHelpers,Dialogs,SettingsDialog,ContextMenus,CommandPalette,ConnectDialog,FileIcons,Thumbnails,theme/Theme}` | Android APIs replaced, deleted features' controls removed, plain tab strip | 5, 6.1 | R7–R9; composable trees should be otherwise unchanged |
| Docs | `AGENTS.md` (user approved), `CONTRIBUTING.md`, `MASTER PLAN.md` Part H | New build command, tracker | 1.13 | |

## Deviations from the plan

- `UiEvent.Finish` kept, so closing the last tab closes the window.
- "Everywhere" search skips `/`.
- Sidebar tree key includes depth; revealing a root no longer expands the roots that contain it.
- Mouse back/forward handling added in `AppRoot` (D17 assumed it still existed).
- Type-ahead ignores AWT's undefined key character.
- Search matching moved from the deleted `GooglebookEcosystem` into a private function in `BrowserViewModel`; it has no direct test.
- Version line in About uses `jpackage.app-version`, hidden under `gradlew run`.
- Some Android wording in UI text changed to desktop wording.
- `inspectStream` for images truncates instead of using `BoundedInputStream`.
- `MediaPreviewTest` lost its `MediaPreviewLoader` assertions (including symlink/FIFO header reads); restore in Phase 8.
- Trash tests seed the trash folders directly; two slot-uniqueness tests were removed.
- One toast has a hardcoded English sentence about another drive's trash.

## Open risks

| # | Risk | Where |
|---|---|---|
| R1 | Any failed `secret-tool lookup` leads to storing a new key, which can make saved passwords unreadable (code is verbatim from the plan) | `data/remote/ServerStore.kt` |
| R2 | Restore no longer rejects symlinked parent folders; restoring a trashed symlink is still refused, so undo fails for symlinks | `data/fs/TrashManager.kt` |
| R3 | Real `gio trash` is untested; if it records a resolved path, the item is missing from undo. A partial failure returns no undo entries | `data/fs/TrashManager.kt` |
| R4 | `refreshMounts` reads free space on the main thread; a hung mount can freeze the UI | `ui/browser/BrowserViewModel.kt` |
| R5 | The directory index walks GVfs network and phone mounts | `ui/browser/BrowserViewModel.kt` |
| R6 | `ffprobe` and metadata-extractor tested with synthetic input only; HEIF/AVIF may lack dimensions; colour names are raw | `data/media/MediaInfo.kt`, `data/media/ImageInfo.kt` |
| R7 | The 40 dp tab strip may squeeze 48 dp tabs; drag-to-reorder was edited by hand | `ui/chrome/TitleBar.kt` |
| R8 | Until Phase 8, Space opens an invisible Quick Look that takes the keyboard | `ui/browser/AppRoot.kt` |
| R9 | Dragging between windows or to other apps does not work until Phase 7 | `ui/list/FileList.kt` |
