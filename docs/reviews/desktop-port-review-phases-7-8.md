# Code review brief: desktop port, Phases 7–8

## Context

Compose Desktop (JVM) port of Wayfinder for Linux, branch `desktop-port`. Review `git diff db74e2c bf7227c`. Spec: `MASTER PLAN.md`, Phases 7 and 8. Rules: `AGENTS.md`, `CONTRIBUTING.md`, `docs/workflows/`. Use read-only git. Earlier phases: `docs/reviews/desktop-port-review-phases-1-6.md` (its risk R8 is now resolved).

## State

`./gradlew :app:build` passes: 286 tests, 0 failures. No main files are gated; 49 test files still are. A 45 s launch logged no exceptions. **None of the new features has been exercised by hand.**

## Change matrix

Paths are relative to `app/src/main/kotlin/com/droid/wayfinder/`.

| Plan | Feature | Files | Review focus |
|---|---|---|---|
| 7.1 | Live folder updates | `data/FolderWatcher` (new), `ui/BrowserViewModel` | Reload frequency while a file is being written; `stale` handling for hidden tabs; GVfs folders send no events |
| 7.2 | Open with | `platform/DesktopOpen`, `ui/{AppState,Dialogs,AppRoot,BrowserViewModel}` | Only `~/.local/share/applications` and `/usr/share/applications` are searched (no Flatpak); terminal apps |
| 7.3 | File clipboard | `data/FileUris`, `platform/FileClipboard` (new), `ui/{BrowserViewModel,ContextMenus}` | Which clipboard wins; cut then paste; AWT calls on the UI thread; Paste is now always enabled in real folders |
| 7.4 | Drop from other apps | `ui/{AppRoot,Gestures}` | AWT position scaling on HiDPI and zoom |
| 7.5 | Desktop recents | `data/RecentlyUsedXbel` (new), `ui/BrowserViewModel` | Merged in both Recents load paths; duplicates between it and the scan |
| 7.6 | Drive hot-plug, eject | `ui/{BrowserViewModel,Sidebar}` | `refreshMounts` does I/O on the UI thread and now runs on mount events |
| 7.7, 8.2 | Video frames, audio covers | `data/MediaThumbnails` (new) | Process limits, timeouts, `-protocol_whitelist file` |
| 8.3 | Quick Look | `ui/QuickLook` | PDF locking and close; very large pages; encrypted PDFs |
| 8.4 | Audio and video preview | `ui/QuickLookMedia` (rewritten) | No embedded player |
| 8.5 | Details pane | `ui/PreviewPane` | Share button removed |
| Build | | `app/build.gradle.kts` | pdfbox 3.0.8; headless tests |

`data/MediaPreview.kt` is deleted.

## Gaps and deviations

- Playback seek/mute hooks in `QuickLookMediaActions` have no caller (play/pause is used by animations).
- Files copied in another app take priority over the in-app clipboard (the plan said the opposite order).
- The eject-failure and "no application registered" messages are hardcoded English.
- No tests for the clipboard bridge, drop handling, Quick Look or PDF rendering.

## Follow-up after `bf7227c` (uncommitted)

| Feature | Files | Review focus |
|---|---|---|
| Drag files out (copy only) | `platform/FileDragOut` (new), `platform/FileClipboard`, `ui/{Gestures,AppRoot}`, `Main.kt` | Hand-off when the pointer leaves the window; pointer state after the native drag; untested by hand |
| Animated GIF/WebP | `ui/{QuickLookMedia,QuickLook}`, `ui/AnimatedImageTest` | Per-frame allocation; decode cost for long animations; `Codec` is left to the garbage collector |

Dragging out and back in, or between two windows, copies rather than moves.
