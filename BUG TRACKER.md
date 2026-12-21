# Bug tracker

Every bug and missing feature found in the Wayfinder desktop port, in the order it was discovered, with whether it is fixed.

**Why this file exists:** if Wayfinder ever moves to another language or toolkit, each row here is something to check again. The **Test** column names the automated test that covers it, if there is one. "Manual" means only a person can check it: drags, the clipboard, how something looks, drives.

**Rules (see `AGENTS.md`)**
- A bug or missing feature that someone reports or that an agent finds gets a new row at the bottom, with the next ID, on the day it is found, even before it is fixed.
- When the status changes, update that row: don't add a second one. Keep rows that are fixed. Mark a report that turns out not to be a bug as "Not a bug", with the reason.
- **Status** is one of: Open, Fixed, Fixed (hand check pending), Workaround, Won't fix, Not a bug, Deferred.
- **Source** is the plan or doc with the details.

Entries before 2026-12-21 were rebuilt from the plans in `docs/` and the git history. Dates are the day the plan that found each bug was written.

---

| ID | Found | Area | Bug or missing feature | Status | Fix (where) | Test | Source |
|---|---|---|---|---|---|---|---|
| BT-001 | 2026-12-07 | Startup | The window first shows half black, half light grey for about 0.4 s before the UI draws | Fixed | Native background colour plus a fade from the window colour (`Main.kt` `setNativeBackground`) | Manual | performance-plan.md S1, P1 |
| BT-002 | 2026-12-07 | Windows | Light-grey areas for about 0.5 s when a second window opens or closes and the tiling manager resizes windows | Fixed | Swing "control" colour set to the theme colour | Manual | performance-plan.md S2, P1 |
| BT-003 | 2026-12-07 | Thumbnails | Type icons show first and thumbnails later, even in folders opened seconds before | Fixed | Shared freedesktop thumbnail cache, ready on the first frame | `FreedesktopThumbnailsTest`, `ThumbnailFirstFrameTest` | performance-plan.md S3, P4 |
| BT-004 | 2026-12-07 | Startup | The first seconds after launch feel sluggish | Fixed | Network scan on demand, roots loaded in the background, AOT cache | `packaging/bench.sh` (M1) | performance-plan.md S4, P2–P3 |
| BT-005 | 2026-12-07 | Performance | Free space is read on the UI thread, and the directory index walks the disk at startup | Fixed | Moved off the UI thread | – (none found) | performance-plan.md §1.4 (R4, R5) |
| BT-006 | 2026-12-08 | Startup | At launch the plain window colour switches to the full UI in one frame, with no fade | Fixed | M3 startup fade (`Main.kt`) | Manual | startup-open-properties-plan.md issue 1 |
| BT-007 | 2026-12-08 | Opening files | Opening an image (double-click or Enter) takes 1–2 s before the viewer appears; Dolphin is faster | Fixed (hand check pending) | Faster launch path | `DesktopOpenTest` | startup-open-properties-plan.md issue 2 |
| BT-008 | 2026-12-08 | Properties | The Properties dialog is too tall and scrolls oddly, and its Checksums section looks empty | Fixed (hand check pending) | Dialog layout | `PropertiesLayoutTest` | startup-open-properties-plan.md issue 3 |
| BT-009 | 2026-12-08 | Open with | Open With has no way to set the default app for a file type | Fixed | "Always use", with a checkmark on the default app | `BrowserViewModelDesktopTest` | startup-open-properties-plan.md issue 3 (D3) |
| BT-010 | 2026-12-08 | Drives | **Unmounted drives are not shown** (Mercury, Transcend, the Windows partition), nor drives mounted outside `/run/media` (`/etc/fstab` mounts under `/mnt`). Dolphin lists them, and a click mounts the drive | Fixed (hand check pending) | `data/fs/BlockDevices.kt`; UDisks mount behind a Polkit prompt | `BlockDevicesTest` | drives-theme-motion-plan.md A |
| BT-011 | 2026-12-08 | Context menu | The right-click menu doesn't match the reference style, and it opens without an animation | Fixed | Restyled, with M3 open motion | Manual | drives-theme-motion-plan.md B1, B5 |
| BT-012 | 2026-12-08 | Tabs | Tabs aren't Chrome-style: no flared corners, no divider before "+", a new tab doesn't widen into place | Fixed | `TitleBar.kt` | `TitleBarTabInteractionTest` | drives-theme-motion-plan.md B2 |
| BT-013 | 2026-12-08 | Toolbar | The sort button has the wrong icon, and the view switcher disappears in narrow windows | Fixed | Toolbar | Manual | drives-theme-motion-plan.md B3, B4 |
| BT-014 | 2026-12-08 | Theme | No way to use the system's Matugen colours | Fixed | Settings → Appearance | `MatugenPaletteTest`, `MatugenSchemeTest` | drives-theme-motion-plan.md B6 |
| BT-015 | 2026-12-08 | Motion | Hover highlights switch in one frame, sidebar clicks have no ripple, a folder's items don't fade in, the tree doesn't grow into place, and there are no animation settings | Fixed | Motion work across the UI; Settings → Animations | `MotionHoverTest` | drives-theme-motion-plan.md B7a–B7f |
| BT-016 | 2026-12-08 | Scrolling | The mouse wheel scrolls a different distance from Dolphin (3 rows per notch), and it can't be changed | Fixed | Setting "Mouse wheel (N rows per notch)" | `UiPrefsTest` | drives-theme-motion-plan.md B7d |
| BT-017 | 2026-12-09 | Drives | A drive won't open even after the password. The NTFS volumes are flagged dirty (Windows Fast Startup), so `ntfs3` refuses a read-write mount | Workaround | Falls back to a read-only mount and shows a toast | `ReadOnlyDrivesTest` | fixes-round2-plan.md item 1 |
| BT-018 | 2026-12-09 | Motion | The sidebar hover is too slow, and invisible when the pointer moves fast (fades from transparent black) | Fixed | Fast hover from a visible colour | `MotionHoverTest` | fixes-round2-plan.md item 2 |
| BT-019 | 2026-12-09 | Sidebar | Expanding a tree folder looks like each row expanding the next | Fixed | One block reveal (`GhostTracker`) | `GhostTrackerTest` | fixes-round2-plan.md item 3 |
| BT-020 | 2026-12-09 | Motion | No closing animations: tabs vanish in one frame; the tree collapse and the context menu have none | Fixed | Exit animations | `TabCloseCollapseTest` | fixes-round2-plan.md item 4 |
| BT-021 | 2026-12-09 | Keyboard | Space doesn't open Quick Look, though the menu says it does | Fixed | Focus left in a non-list zone took the key; focus is now handled | `KeyboardShortcutsUiTest` | fixes-round2-plan.md item 6 |
| BT-022 | 2026-12-09 | Open with | **Open with… is missing on folders.** Its dialog has a huge empty bottom, and recent apps aren't offered as an "Open with ▸" submenu like Dolphin | Fixed | Dialog layout, folders allowed, recent apps submenu | `RecentAppsTest`, `BrowserViewModelDesktopTest` | fixes-round2-plan.md item 7 |
| BT-023 | 2026-12-09 | Context menu | No "Open Terminal here" on right-clicking empty space | Fixed | Setting under "Context menu options" | `DesktopTerminalTest` | fixes-round2-plan.md item 8 |
| BT-024 | 2026-12-09 | Drives | Mounting Mercury asks for the password twice (a read-write try, then a separate read-only try) | Fixed | One prompt for a dirty volume (`BlockDevices.kt`) | `BlockDevicesTest`, `ReadOnlyDrivesTest` | fixes-round3-plan.md item 1 |
| BT-025 | 2026-12-09 | Tabs | Closing a tab looks wrong: it doesn't collapse horizontally | Fixed | `revealFraction` placed before `width` (`TitleBar.kt`) | `TabCloseCollapseTest` | fixes-round3-plan.md item 2a |
| BT-026 | 2026-12-09 | Context menu | Second-level submenus vanish in one frame instead of closing with the menu | Fixed | Submenu exit animation | `SubmenuExitTest` | fixes-round3-plan.md item 2b |
| BT-027 | 2026-12-09 | Context menu | Dolphin's "Create New ▸" submenu is missing (templates, empty file, links) | Fixed | `NewTemplates.kt`, configurable in Settings | `NewTemplatesTest` | fixes-round3-plan.md item 3 |
| BT-028 | 2026-12-09 | Sidebar | A mounted drive jumps above "Transcend" because mounted and unmounted drives are two separate lists | Open (cosmetic) | – | – | fixes-round3-plan.md §8 |
| BT-029 | 2026-12-09 | Sidebar | The Home row shows a two-tone highlight while collapsing, and the "Collapse Home" tooltip outlives the click | Open (unconfirmed) | – | – | fixes-round3-plan.md §8 |
| BT-030 | 2026-12-17 | Benchmark | Coroutine crash when using the benchmark result dialog (F1) | Fixed (hand-checked 2026-12-18) | No modal AWT dialog; the layer is read on the UI thread | `BenchmarkResultDialogTest` | smooth-motion-plan.md F1; smooth-motion-plan-2.md Phase 1 |
| BT-031 | 2026-12-17 | Benchmark | The save dialog is the desktop portal's (Dolphin's), not Wayfinder's own (F2) | Fixed | `SaveAsDialog` with New folder | `SaveAsDialogTest`, `SaveTargetTest` | smooth-motion-plan-2.md Phase 1 |
| BT-032 | 2026-12-17 | Benchmark | The result dialog needs a proper Material 3 design, a fixed header and a copy button (F3) | Fixed (hand check pending) | `BenchmarkUi.kt` | `BenchmarkReportTest` | smooth-motion-plan-2.md Phase 2, §11.4 |
| BT-033 | 2026-12-17 | Sidebar | Expanding or collapsing Home in the sidebar stutters, worst with hidden files shown and animations on (F4, N6) | Open | Rows no longer take `AppState`; only 12 rows animate; index update off the UI thread not started | `AppBenchmarkTest` (tree row) | smooth-motion-plan-2.md Phase 3, §11.1 |
| BT-034 | 2026-12-18 | Memory | Memory use is far above Dolphin's (709 MB after use) | Fixed (measurements pending) | Heap ratios, compact headers, memory returned when idle, Lower memory mode | `UiPrefsTest`; `packaging/bench.sh` | smooth-motion-plan-2.md Phases 4–5 |
| BT-035 | 2026-12-18 | First use | The first context menu, tree expand and folder change are slow (110–165 ms) | Fixed | Fuller AOT training run | `packaging/bench-firstuse.sh` (N7) | smooth-motion-plan-2.md Phase 6 |
| BT-036 | 2026-12-18 | Clipboard | Copying files and pasting into a text field pastes `file:///path` as text | Fixed | `FileClipboard` offers only the GNOME list and the file list | `FileClipboardTest` | smooth-motion-plan-2.md §11.3 |
| BT-037 | 2026-12-18 | Clipboard | One copied picture doesn't show in the clipboard manager (picture offered, not seen on the Wayland side) | Fixed (hand check pending) | `FileClipboard` also offers `image/png` | `FileClipboardTest` | smooth-motion-plan-2.md §11.3 |
| BT-038 | 2026-12-18 | Clipboard | webp and other formats `ImageIO` can't read, and several pictures at once, don't go on the clipboard as pictures | Open | – | – | smooth-motion-plan-2.md §11.3 |
| BT-039 | 2026-12-18 | New folder | The New folder dialog has no colour or icon (Dolphin has both) | Open (partly done; custom colour and icon deferred) | – | – | smooth-motion-plan-2.md Phase 8 |
| BT-040 | 2026-12-18 | Details pane | The Details pane needs a redesign (relative times, Tags only colours, real action buttons) | Fixed (hand check pending) | `PreviewPane.kt` | `ModifiedTimeTest` (relative time) | smooth-motion-plan-2.md Phase 9 |
| BT-041 | 2026-12-21 | Drag and drop | **Files can't be dragged out of Wayfinder** into other apps (Dolphin, kitty, a browser) on Hyprland | Open (workaround: copy and paste) | Cause: Hyprland 0.57.2 doesn't pass X11 drags to native Wayland windows; works on KDE Plasma. Fix planned: an optional native Wayland window | Manual | drag-out-plan.md; kdt-wayland-plan.md |
| BT-042 | 2026-12-21 | Drag and drop | **Files can't be dragged into Wayfinder** from Dolphin on Hyprland | Open (workaround: copy and paste) | Same cause and plan as BT-041 | Manual | kdt-wayland-plan.md |
| BT-043 | 2026-12-21 | Drag and drop | Dropping files from another app on empty space in the file list does nothing; only folder rows accept them | Fixed | `FileList.kt` registers the folder area as a drop target; `DragController.hit` skips a folder that already holds every dragged item | `DragControllerTest` | kdt-wayland-plan.md "Already done" |
| BT-044 | 2026-12-21 | Drag and drop | No drag image follows the pointer outside the window (JBR 25 on X11 can't show one) | Won't fix | Platform limit | – | drag-out-plan.md Results |
