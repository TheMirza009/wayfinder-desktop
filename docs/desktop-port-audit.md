# Wayfinder desktop port: portability audit

Audit date: 2026-12-07, branch `desktop-port` at `c374bcd`. Analysis only.

## Summary

The port is practical. The file logic is mostly plain JVM code behind a few Android types. The work is concentrated in `BrowserViewModel.kt`, `AppRoot.kt` and the window/tab/drag code.

**How this was checked.** The main sources were copied to a scratch project and compiled against Compose Multiplatform 1.13.0 desktop libraries, dropping failing files until the rest built.

- Untouched: only 4 of 82 files compile (`FocusCoordinator`, `WebDavXml`, `Picker`, `MarqueeSelection`). Almost everything else depends, directly or indirectly, on `FileInfo`, `Sorting`, `FsPath` or `ServerStore`.
- With small throwaway stand-ins for `Context`, `SharedPreferences`, `android.system.Os`, ICU `MessageFormat`, Base64, Keystore and `SystemDocumentsBridge`: 30 files compile, including local file operations, zip/tar, SMB, WebDAV, FTP and OneDrive. Not all 30 are in the "Portable as is" table: `FileInfo`, `Sorting`, `FsPath`, `ServerStore`, `DirectoryIndex`, `TrashManager`, `OneDriveAccountStore` and `OneDriveRestFileSystem` compiled only because of the stand-ins (so they need changes), and `AppShortcuts` and `Picker` compile but are deleted.

### Effort estimate

These are judgement calls, in focused working days.

| Stage | Days |
|---|---|
| Milestone 1: window, local browsing, tabs, four view modes | 6–10 |
| Daily driver: open with, trash, file watching, volumes, clipboard, thumbnails | 5–8 |
| Quick Look (images, text, PDF; media via external player) | 3–5 |
| Network shares | 2–4 |
| OneDrive and Dropbox | 2–4 |

### Biggest risks

1. **Android security guards would block normal desktop browsing.** `BrowserViewModel.load` throws "Access denied" for `/etc`, `/proc`, `/sys`, `/dev` and for paths that pass through a symlink (`isUnsafeLocalLoadTarget`, line 5840, which calls `isUnsafeLocalAddressTarget`, line 5854; `DirectoryIndex.FORBIDDEN_LOCAL_PREFIXES`). These compile fine and fail only at run time. `TrashManager` has a similar list.
2. **`BrowserViewModel.kt` (5,901 lines) must change before any UI compiles.** `AppRoot`, `Toolbar`, `FileList`, `Sidebar` and the dialogs all take it as a parameter, so there is a long stretch with no running window unless features are stubbed aggressively.
3. **Wayland.** Compose Desktop renders through AWT and therefore XWayland ([third-party report](https://github.com/Vyxs/compose-desktop-starter), [SKIKO-28](https://youtrack.jetbrains.com/projects/SKIKO/issues/SKIKO-28/Support-Wayland-display-servers-natively); no official 2026 statement found). Your monitors are at scale 1, so blur is unlikely. Drag and drop to native Wayland apps and clipboard of files are untested.
4. **No file watching.** Nothing in the app watches directories, so changes made by other programs will not appear until refresh. Add `java.nio.file.WatchService`.
5. **Test coverage drops sharply.** Most UI and ViewModel tests need Robolectric. See [Tests](#tests).
6. **Upstream merges get harder** once files are deleted and `BrowserViewModel` is cut up.
7. **Windows later:** `FsPath` treats "starts with `/`" as "local" and splits on `/` everywhere. A Windows port needs real work there. Do not solve it now.

## Kotlin files

Paths are relative to `app/src/main/kotlin/com/droid/wayfinder/`. "Direct" Android use was confirmed by compiling, not only by imports.

### 1. Portable as is (no edit to the file)

"Waits on" is what must be fixed elsewhere before it compiles.

| File | Waits on |
|---|---|
| `ui/browser/FocusCoordinator.kt` | nothing |
| `data/browse/MarqueeSelection.kt` | nothing |
| `data/remote/WebDavXml.kt` | nothing (add `net.sf.kxml:kxml2` at runtime) |
| `data/browse/Models.kt` | `FsPath` |
| `data/browse/Marks.kt` | `Models` |
| `data/browse/SearchFilter.kt` | `Models` |
| `data/browse/SelectionActions.kt` | `FsPath` |
| `data/browse/BatchRename.kt` | `FsPath` |
| `data/remote/RemoteUri.kt` | `ServerStore` (`SmbCred`) |
| `data/fs/FileSystem.kt` | `FileInfo` |
| `data/fs/FileOperations.kt` | `FileInfo`, `Sorting` |
| `data/archive/ZipFileSystem.kt` | `FileInfo` |
| `data/archive/ZipWriter.kt` | `ZipCrypto` |
| `data/archive/ZipCrypto.kt` | `FileInfo` |
| `data/settings/CacheJanitor.kt` | `FileInfo` |
| `data/remote/SmbFileSystem.kt` | `ServerStore` |
| `data/remote/WebDavFileSystem.kt` | `ServerStore`, `FileInfo` |
| `data/remote/FtpFileSystem.kt` | `ServerStore` |
| `data/cloud/OneDriveAuthManager.kt` | `OneDriveAccountStore` |
| `ui/browser/TabState.kt` | `Sorting` |

### 2. Needs changes

#### Data layer

| File | Android dependency | Replacement | When |
|---|---|---|---|
| `data/fs/FileInfo.kt` | `android.system.Os` `lstat`/`statvfs` (fully qualified, no import) | `Files.getAttribute(p, "unix:mode", NOFOLLOW_LINKS)` and `unix:*`; `FileStore` for space | M1 |
| `data/browse/Sorting.kt` | `android.icu.text.MessageFormat` | `com.ibm.icu:icu4j` (same API) | M1 |
| `data/fs/FsPath.kt` | calls `SystemDocumentsBridge` | remove the `doc://` branches | M1 |
| `data/settings/Settings.kt` | `Context`, `SharedPreferences`; `SafMount` type | small file-backed class with the same get/put methods, in `~/.config/wayfinder`; drop `safMounts` | M1 |
| `data/fs/DirectoryIndex.kt` | compiles, but holds Android path rules and uses `PickerMode` from the deleted `Picker.kt` | remove forbidden prefixes, `Android/data` rules and the picker parameter; use XDG folder names | M1 |
| `data/fs/TrashManager.kt` | compiles, but private `.Wayfinder-Trash` and forbidden roots | `gio trash`, with `--list` and `--restore` for the Trash view and undo. Keeping it as is is enough for M1 if rooted in `~`, but `allowedRoots` then defaults to `~`, so items trashed from `/run/media` or other volumes cannot be restored | daily driver |
| `data/KeyboardShortcuts.kt` | `KeyEvent` codes, `KeyboardShortcutGroup`, `Context` strings | Compose `Key`; delete the system shortcut-group export | M1 |
| `data/recent/RecentFiles.kt` | `MediaStore`, `DocumentsContract` | keep the filter logic; read `~/.local/share/recently-used.xbel`. Stub for M1 | later |
| `data/remote/ServerStore.kt` | `SharedPreferences`, Android Keystore, `android.util.Base64` | `secret-tool` (libsecret and gnome-keyring are installed), `java.util.Base64` | network |
| `data/remote/NetworkDiscovery.kt` | `NsdManager`, `ConnectivityManager` | `avahi-browse` (installed) or GVfs `network://`. Stub for M1 | network |
| `data/cloud/OneDriveAccountStore.kt` | `Context`, `SharedPreferences` | same prefs class, same secret storage | cloud |
| `data/cloud/OneDriveRestFileSystem.kt` | `Context.cacheDir` only | pass a `File` | cloud |
| `data/cloud/DropboxAccountStore.kt` | `Context`, `SharedPreferences` | as OneDrive | cloud |
| `data/cloud/DropboxRestFileSystem.kt` | `Context.cacheDir` only | pass a `File` | cloud |
| `data/cloud/DropboxAuthManager.kt` | `android.net.Uri` | `java.net.URI`; redirect via loopback or the existing code-paste flow, not the custom scheme | cloud |
| `data/browse/TabTransfer.kt` | `Display`, `ActivityManager`, `Intent`, `Rect` | keep `TabStripDragMath` and `TransferredTab`; delete window/display transfer | M1 |
| `data/MediaPreview.kt` | `ImageDecoder`, `MediaMetadataRetriever`, `Drawable` | Coil for images, `ffprobe` for media | Quick Look |
| `data/media/MediaInfo.kt` | media3 (heavily) | rewrite the extractor over `ffprobe` JSON; keep `MediaFormatters` | later |
| `data/media/ImageInfo.kt` | `ExifInterface`, `BitmapFactory` | `com.drewnoakes:metadata-extractor` | later |

#### UI layer

| File | Android dependency | Replacement | When |
|---|---|---|---|
| `ui/browser/BrowserViewModel.kt` | see [below](#browserviewmodelkt) | | M1 |
| `ui/browser/AppState.kt` | `android.net.Uri` in `UiEvent` | `java.io.File`/path; delete picker and share events | M1 |
| `ui/browser/AppRoot.kt` | `Intent`, `Activity` result launchers, `FileProvider`, `Toast`, clipboard, `BackHandler`, `LocalContext`/`LocalView`, `nativeKeyEvent.repeatCount` (line 640) | most of lines 1294–1886 is intent code: delete, and use `xdg-open`; AWT clipboard; snackbar for toasts. Key handling already uses Compose `Key` | M1 |
| `ui/chrome/Toolbar.kt` | `BackHandler`, `LocalConfiguration`, phone path helpers | Esc key handling, `LocalWindowInfo` | M1 |
| `ui/chrome/TitleBar.kt` | window insets, `View`, gesture exclusion | keep the tab strip as a plain row under the system title bar; delete caption metrics | M1 |
| `ui/list/FileList.kt` | Android drag and drop, `PointerIcon`, `Canvas` drag shadow, `LocalContext` | Compose `PointerIcon`; disable external drag for M1 | M1 |
| `ui/list/Gestures.kt` | `MotionEvent` source detection, `View.startDragAndDrop` | treat the pointer as a mouse; keep selection and rubber band | M1 |
| `ui/AdaptiveHelpers.kt` | `ClipData`, `FileProvider`, drag shadow | keep tooltips and scrollbars; delete or stub the cross-app drag half | M1 |
| `ui/chrome/Sidebar.kt` | `PointerIcon`, `LocalContext` | Compose equivalents; remove phone, SAF, Drive sections | M1 |
| `ui/dialogs/Dialogs.kt` | `Window` secure flag, settings intents, `LocalConfiguration` | drop secure flag and Android settings links | M1 |
| `ui/dialogs/SettingsDialog.kt` | `LocalContext` | remove Android integrations | M1 |
| `ui/list/ContextMenus.kt`, `ui/chrome/CommandPalette.kt` | `android.view.Display.DEFAULT_DISPLAY` | delete the parameter and display actions | M1 |
| `ui/dialogs/ConnectDialog.kt` | `LocalConfiguration` | `LocalWindowInfo` | M1 |
| `ui/list/FileIcons.kt` | `android.icu.text.DateFormat` | icu4j | M1 |
| `ui/dialogs/DropboxDialog.kt`, `ui/dialogs/OneDriveDialog.kt` | none found directly, but never compiled (blocked by the view model), so unconfirmed | probably none; check when the cloud stage compiles | cloud |
| `ui/I18n.kt` | ICU, `Context`, `LocalConfiguration` | icu4j and the string loader | M1 |
| `ui/SharedUi.kt` | `Context` | pass the prefs class | M1 |
| `ui/theme/Theme.kt` | dynamic color, `Build` | the existing static light/dark schemes | M1 |
| `ui/list/Thumbnails.kt` | `LocalContext` for Coil | `LocalPlatformContext` | M1 |
| `ui/preview/PreviewPane.kt` | `Uri`, `LocalContext` | `File`, `LocalPlatformContext`. Stub for M1 | Quick Look |
| `ui/preview/QuickLook.kt` | `PdfRenderer`, `Uri`, `BackHandler` | Apache PDFBox. Stub for M1 | Quick Look |
| `ui/preview/QuickLookMedia.kt` | media3 player, `AndroidView`, animated drawables | open media in an external player. Embedding VLC (vlcj) is GPL, so decide the licence question first. Stub for M1 | Quick Look |

### 3. Delete

`MainActivity` is referenced by `BrowserViewModel` (`isApkName`, `isSingleApkName`, `isSupportedArchiveName`), `AppRoot` (`APK_MIME`) and `TabTransfer` (the window-launch part being deleted). Move the archive check out and drop the APK ones first.

| File | Why |
|---|---|
| `MainActivity.kt` | replaced by a `main()` with `application { Window { } }` |
| `WayfinderFileProvider.kt` | Android content URIs; desktop passes paths |
| `IntentGuard.kt` | intent validation |
| `PrivilegedDocumentsAlias.kt` | manifest alias toggling |
| `DropboxOAuthCallbackActivity.kt` | custom-scheme callback activity |
| `AppShortcutSync.kt` | launcher shortcuts |
| `data/AppShortcuts.kt` | pure code, but only serves launcher shortcuts |
| `data/ApkInfo.kt` | APK inspection |
| `data/LocalUriResolver.kt` | `content://` resolution |
| `data/LocalMediaStoreUri.kt` | MediaStore |
| `data/SafFileSystem.kt` | Storage Access Framework |
| `data/SystemDocumentsBridge.kt` | DocumentsProvider |
| `data/PhoneDetector.kt` | Bluetooth/USB detection; GVfs MTP mounts replace it |
| `data/PhoneFileSystem.kt` | same |
| `data/GoogleDriveManager.kt` | Android accounts and SAF |
| `data/DriveRestFileSystem.kt` | tokens come from `AccountManager`; use GVfs or rclone later |
| `data/GooglebookEcosystem.kt` | work profiles and the Android Linux VM |
| `data/Picker.kt` | Android file-picker mode. `AppState`, `DirectoryIndex` and the view model use its types, so remove together |
| `ui/TabDragUi.kt` | multi-window tab tearing; `TitleBar` and `AppRoot` reference it |

## BrowserViewModel.kt

Line ranges are approximate. Counting whole rows by their main verdict gives about 4,050 lines kept, 850 replaced and 870 deleted. Several "Keep" rows also contain deletions (phone, launcher shortcuts, APK, URI grants), so expect roughly 3,700 kept and 1,200 deleted.

| Lines | Responsibility | Verdict |
|---|---|---|
| 127–525 | construction, launch extras, `SavedStateHandle`, broadcast receivers, volume and content observers | **Replace.** Plain `ViewModel` with injected paths and prefs. Delete the receivers and observers |
| 528–785 | cache cleanup, staged encrypted files, phone detection | Keep cleanup; delete URI grants and phone |
| 786–982 | storage roots, default pins, SAF mounts | **Replace** `StorageManager` with `/`, `~`, `/run/media/$USER`, `/run/user/$UID/gvfs`; XDG folders for pins. Delete SAF |
| 983–1042 | state helpers, strings, persistence | Keep; `str()` uses the new loader |
| 1043–1443 | loading, recents, phone listing | Keep loading. **Remove the access guard.** Stub recents; delete phone and Quick Share |
| 1444–1700 | tabs | Keep |
| 1701–1924 | tab transfer between windows and displays | Delete |
| 1925–2165 | dual pane, navigation, history | Keep |
| 2167–2355 | open file, staging, URI resolution | **Replace** with `xdg-open` (`gio open`), staging only remote and archive entries. Choosing "Open with" needs `gio mime` |
| 2356–2429 | remote thumbnails | Keep |
| 2430–2519 | selection, Quick Look state | Keep |
| 2520–3046 | view options, columns, zoom, theme, stars, tags, palette | Keep |
| 3047–3260 | Miller columns, search, folder tree | Keep |
| 3261–3436 | pins, launcher shortcut sync | Keep pins; delete sync |
| 3437–3863 | copy, move, delete, rename, create, compress, extract | Keep; trash calls move to `gio` later |
| 3864–3944 | share, share with Linux, work profile | Delete; keep copy path |
| 3945–4128 | properties, media/image/APK inspection | Keep properties; stub inspectors; delete APK |
| 4129–4195 | import dropped `Uri`s | **Replace** with dropped files |
| 4196–4372 | undo/redo, server connections, address opening | Keep |
| 4373–4860 | directory index, address autocomplete | Keep; relax the guards |
| 4861–4911 | auth, forget, eject | Keep |
| 4912–5336 | OneDrive and Dropbox sign-in | Keep (stub until cloud stage) |
| 5337–5587 | Google account, phone, Linux files, SAF | Delete |
| 5588–5776 | picker mode | Delete |
| 5777–5901 | "unsafe to expose" guards, name sanitiser | **Delete guards**; keep the sanitiser |

For milestone 1, remove unused features instead of faking them, and don't refactor the class at the same time. Split it afterwards.

## Resources and strings

- `values/strings.xml`: 708 strings, English only. `R.string` appears about 977 times, with 440 `stringResource` calls and 64 `str()` calls in the view model.
- **Recommended:** keep `strings.xml`. Add a Gradle task that generates an `R.string` object of `Int` ids, and a small loader offering `stringResource(id, args)` and `getString(id, args)`. Call sites stay unchanged (apart from imports if the package differs). The scratch compile used stand-ins of this shape.
- The loader must unescape Android XML (`\'`, `\"`, `\n`) and format with `String.format` only when arguments are given. ICU plural strings go through icu4j.
- Compose Multiplatform resources (`Res.string.*`) is the alternative. It means renaming every call site, and `getString` is suspending, which does not fit the synchronous `str()`. Not worth it now.
- `drawable/`: the `ic_shortcut_*` files go with `AppShortcutSync` (the only `R.drawable` user). Export the launcher icon to PNG/SVG for the window and `.desktop` file.
- Delete `values*/themes.xml`, `mipmap-anydpi-v26/`, `xml/*` and `AndroidManifest.xml`. Move `assets/THIRD_PARTY_NOTICES.md` to classpath resources and update it.

## Libraries

| Library | Desktop | Action |
|---|---|---|
| Compose UI, foundation, animation, runtime | yes | `org.jetbrains.compose` 1.13.0 (latest on Maven Central; how it maps to Android BOM 2026.03.01 was not checked) |
| Material 3 | yes | `org.jetbrains.compose.material3:material3:1.13.0` |
| Material 3 **Expressive** | not an issue | the app uses no Expressive APIs or opt-ins; only standard components. The only Android-only calls are `dynamicLight/DarkColorScheme` |
| material-icons-extended | yes | `org.jetbrains.compose.material:material-icons-extended:1.7.3` (frozen at that version) |
| lifecycle (viewmodel, runtime-compose) | yes | `org.jetbrains.androidx.lifecycle` 2.11.0; add `kotlinx-coroutines-swing` for `Dispatchers.Main` |
| activity-compose, core-ktx, annotation | no | remove |
| coil-compose 3.3.0 | yes | keep |
| coil-video | no | `ffmpegthumbnailer` (not installed) or `ffmpeg` |
| media3 | no | external player, `ffprobe` |
| exifinterface | no | metadata-extractor |
| smbj, dcerpc, bcprov, okhttp, commons-net, commons-compress | yes | keep; compiled and (SMB port, FTP) tested |
| guava `-android` | use `-jre` | keep the dcerpc override |
| slf4j-nop | yes | keep |
| `org.json`, XmlPull (built into Android) | add | `org.json:json`, `net.sf.kxml:kxml2` |
| ICU (built into Android) | add | `com.ibm.icu:icu4j` |

## Tests

`app/src/test` holds 705 `@Test` methods.

| Group | Files | Notes |
|---|---|---|
| Move now | `BatchRename`, `SelectionActions`, `MarqueeSelection`, `TabAndOperations`, `ZipAdvancedAndCrypto`, `ZipFuzz`, `FuzzKitFuzz`, `FileSystemSecurity`, `FtpIntegration`, `CacheJanitor`, `SmbPort`, `DirectoryIndex`, and the `TestSmbFile` helper (not a test) | compiled and passed on desktop libraries (with the stand-ins). `DirectoryIndex` tests need updating when the Android path rules go |
| Move after small edits (blocked by one excluded type) | `PathAndSort`, `ZoomToastController`, `PropertiesLayout`, `FileOperationsIntegration`, `PackageB`, `PackageC`, `ParserFuzz`, `TabTransfer`, `TabTransferFuzz` | move with their subject; cut the parts testing deleted code |
| Rewrite with their subject | `MediaPreview`, `ImageInfo` | their subjects move to Coil/ffprobe and metadata-extractor, so only the formatter parts carry over |
| Delete with their subject | `ApkInfo`, `LocalMediaStoreUri`, `AppShortcuts`, `TarAndPhone` (keep the tar half), `ReleaseConfigSecurity` (uses `DriveRestFileSystem`), `AppBundleAndPlayDocs`, `CiWorkflowConfig`, `MediaInfo` (rewrite for ffprobe) | Android, Play or CI configuration |
| Need Robolectric/Android | the rest: nearly all of `qa/`, most of `security/` and `data/` cloud tests | UI tests would need rewriting on `compose.desktop.uiTestJUnit4`. Worth porting first: `BrowserViewModelQa`, `WebDavIntegration`, the OneDrive/Dropbox auth and security tests (1–9 Android imports each) |

## Gradle and toolchain

### What was verified

| Check (scratch copy, JDK 27.0.1.1) | Result |
|---|---|
| Gradle 9.1.0 starts and runs | **yes**, contrary to expectation |
| `assembleDebug` on Gradle 9.1.0 | **passes** |
| `testDebugUnitTest` | **fails**: 300+ `ClassReader` errors (Robolectric cannot read Java 27 classes) before the run was cut off at 10 minutes |
| `testDebugUnitTest` on Android Studio's JDK 21 | 704 of 705 pass. One failure, `AppShortcutsIntegrationTest.pinningCustomFolder…`, is a `NullPointerException` inside Robolectric's `ShadowShortcutManager`. Not rerun to check for flakiness; it covers a feature being deleted |
| Compose 1.13.0, Kotlin 2.4.21, `jvmTarget` 21, Gradle 9.4.1 | compiles |
| Same on Gradle 9.9.3 | compiles (`compose.desktop.currentOs` now warns as deprecated) |

Gradle's [compatibility matrix](https://docs.gradle.org/current/userguide/compatibility.html) lists Java 27 support from 9.8.0, so 9.1.0 on 27 works here but is unsupported.

Your only system JDK is 27, but Android Studio bundles a JDK 21 at `/opt/android-studio/jbr`.

### Recommendation

- **Gradle 9.9.3** (current), **Kotlin 2.4.21**, **Compose Multiplatform 1.13.0**.
- **JDK 25 LTS** for the toolchain, tests and packaging: `sudo pacman -S jdk25-openjdk`, then `kotlin { jvmToolchain(25) }`. Until then, Android Studio's JDK 21 is the tested fallback. This avoids tools that cannot read Java 27 class files, which Robolectric already shows. JDK 25 itself was not tested here.

### Gradle files

| File | Change |
|---|---|
| `gradle/libs.versions.toml` | remove AGP and androidx; add `org.jetbrains.kotlin.jvm`, `org.jetbrains.compose` |
| `build.gradle.kts` (root) | swap plugin aliases |
| `app/build.gradle.kts` | replace the `android {}` block with `compose.desktop.application { }`; keep `src/main/kotlin` so upstream diffs still apply |
| `settings.gradle.kts` | keep; the `google()` repository is still needed for some androidx artifacts |
| `gradle.properties` | remove `android.*` |
| `app/proguard-rules.pro` | drop; no minification at first |
| `build.sh`, `.github/workflows/*` | Android-specific; remove or rewrite |
| `AGENTS.md`, `CONTRIBUTING.md` | `assembleDebug`/`testDebugUnitTest` stop existing; change to `./gradlew build` |

## Checklist to milestone 1

1. Install JDK 25. Update the wrapper to 9.9.3.
2. Convert the build to Kotlin/JVM plus Compose Desktop. Delete the files under Delete, and move the Quick Look UI (`QuickLook`, `QuickLookMedia`, `PreviewPane`) and the Android-bound data files (`MediaInfo`, `MediaPreview`, `ImageInfo`, `RecentFiles`, `NetworkDiscovery`) out of the source set. Keep SMB, WebDAV, FTP, OneDrive and Dropbox code in: it compiles, and moving it out means more stubbing in the view model.
3. Add the string generator and loader.
4. Add the prefs class and an app-directories object (XDG config and cache).
5. Fix the roots: `FileInfo`, `Sorting`, `FsPath`, `Settings`, `SharedUi`. For `ServerStore`, keep the types and stub the encryption.
6. Get the "portable" data files compiling and their tests passing.
7. Cut `BrowserViewModel` to local browsing: delete the sections marked Delete, replace roots and construction, stub recents, network and cloud.
8. **Remove the access guards** and Android path lists. Add a test that `/etc` and a symlinked folder both open.
9. Fix `AppState`, `Theme`, `I18n`, `FileIcons`, `Thumbnails`, and the one-line UI fixes (`ContextMenus`, `CommandPalette`, `ConnectDialog`).
10. Port `Gestures`, `AdaptiveHelpers`, `FileList`, `Sidebar`, `Toolbar`; reduce `TitleBar` to a tab strip.
11. Port `AppRoot` and add `main()`. Open files with `xdg-open`.
12. Run on Hyprland. Check Details, List, Grid and Columns, tabs, keyboard shortcuts, right-click menus, selection and scaling. If the window is blank, try `_JAVA_AWT_WM_NONREPARENTING=1`.

Soon after: file watching, `gio trash`, system clipboard for files.

## Not verified

- No desktop window was launched. Everything about runtime behaviour, XWayland, input, drag and drop, fonts and performance is untested.
- The UI files were never compiled successfully. Their dependency lists come from compile errors, which can hide further errors behind the first ones. Expect surprises in `AppRoot`, `FileList` and `TitleBar`.
- The stand-ins were stubs, so tests passing with them say nothing about the real `lstat`, ICU or preferences replacements.
- OneDrive, Dropbox, SMB and WebDAV were not exercised against real servers.
- `gio trash`, `secret-tool` and `avahi-browse` replacements are proposals; the tools are present but the integrations were not tried.
- Upstream (`parijat-star/wayfinder`) was not checked for new commits.
