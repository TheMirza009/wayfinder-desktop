# Fixes round 3: drive password twice, tab collapse, submenu exit, Create New submenu

Follow-up to [fixes-round2-plan.md](fixes-round2-plan.md). Hand-off plan for an implementer who has not seen the
investigation. **No code has been changed.** Code blocks are sketches: re-read the anchor in the real file first (line
numbers drift) and keep the file's own style. The plan was grilled for three rounds (Appendix A); every finding of
those rounds is already folded into the phases below.

Evidence: `/home/themirza009/Videos/recording_2026-12-09_15.09.50.mp4` (85 s, 1920x1200, 59.94 fps) and the Dolphin
screenshot from the request. Timestamps below are video seconds; re-extract with
`ffmpeg -ss T -t D -i VIDEO -vf "fps=F,crop=W:H:X:Y,tile=CxR" out.jpg` (do not mount anything to reproduce).

---

## 0. Rules (unchanged from round 2, they override convenience)

1. Follow `AGENTS.md`, `docs/workflows/claude.md`, `clean_monolith.md`, `class_refactor.md`, `CONTRIBUTING.md`.
2. **Never run a git command that writes.** Read-only git only.
3. Every new file starts with `// Copyright 2026 The Wayfinder Authors` + `// SPDX-License-Identifier: Apache-2.0`.
4. Widgets stay one inline composable tree. Logic goes in classes/objects with a `// ── Control Panel ──` block.
5. Desktop JVM only. No new dependencies (this rules out a D-Bus library; see Phase 3).
6. Pure logic in `data/` gets a unit test. Every user action needs a keyboard path (command palette counts).
7. Every animation honours `LocalUiPrefs.current.animates(AnimationKind.X)`. Off means: no ghost, no delay, no
   intermediate frame.
8. Never write snapshot state during composition. Plain holders may be updated in composition; bump a
   `mutableIntStateOf` from a coroutine to recompose.
9. `./gradlew :app:build` must pass before finishing. Report honestly if it does not.
10. **Testing hazards:** never mount or unmount a drive; never touch `/dev/nvme0n1p3` or `p4`; never edit
    `~/.config/matugen/config.toml`; scratch app only with isolated `-Dwayfinder.configDir/cacheDir/dataDir` and a
    scratch folder; no synthetic input unless the scratch window is proven (`hyprctl clients -j`) to be on the headless
    monitor; never script drags; never touch the user's own running Wayfinder. Prefer `runComposeUiTest`.
11. Stop and ask if blocked.

---

## 1. Findings

| # | Request | Root cause | Evidence | Phase |
|---|---------|-----------|----------|-------|
| 1 | Mercury asked for the password twice | **Our own read-only fallback.** `BlockDevices.mountWithFallback` runs `udisksctl mount` (read-write), it fails on the dirty NTFS volume, then runs `udisksctl mount -o ro` as a second process. Polkit authorises per caller, so the Polkit agent prompts again. | t=57..65: dialog "Authentication is required to mount Mercury (/dev/nvme0n1p4)", 3 dots, 6 dots, Enter, **empty dialog again**, 3 dots, 8 dots, Enter, then the "Opened Mercury read-only" toast. `pkaction` shows `filesystem-mount-system` is `auth_admin_keep` (kept, but only for the same caller). | 3 |
| 2a | Tab closing "weird"; should be a horizontal collapse | The ghost tab never shrinks in **layout**. `TitleBar.kt` ghost row is `Modifier.width(tabW).fillMaxHeight().revealFraction(...)`: `revealFraction` sits *after* `width`, so the outer fixed width wins and only a clip/alpha runs. The open animation works because `TabItem` puts `revealFraction` *before* `.width(width)` (`TitleBar.kt:495-498`). | Frames at 60 fps, close of "Home" at t=1.95: tab chrome disappears in 1 frame (selected highlight gone), the title slides right while fading, the slot keeps its full width (the `+` button stays at x=495) for ~0.2 s, then the `+` **snaps** left in one frame (0.278 to 0.295 s). No width ever animates. | 1 |
| 2b | Second-level submenus do not close cleanly | The submenu card is only an *enter* animation. It is composed under `if (activeSubmenuItems.isNotEmpty())`, so every close removes it **in one frame**, and its alpha (`subAlpha`) is not multiplied by the parent's exit `menuAlpha`/`menuScale`. | t=21.6..22.6 (click outside): parent fades 0.80..0.90 s, the submenu stays at **full opacity**, then vanishes at 0.95 s. t=6..9: hover-away close (180 ms delay) removes "Open with" and "Color tags" cards with no fade; switching from "Open with" to "Color tags" cuts the old card, the new one fades in from 0 (a gap). | 2 |
| 3 | Dolphin's "Create New ▸" is missing; configurable in Settings | Background menu has two flat entries (`ContextMenus.kt:915-916`). No templates, no empty file, no links. | Screenshot. Machine facts: `~/Templates` is empty, `/usr/share/templates` has 4 LibreOffice `.desktop` links, `XDG_TEMPLATES_DIR="$HOME/Templates"`. | 4 |
| 4 | "Find anything else in the video" | See section 8. | | 5, 6 |

Interpretation notes: "2nd submenus" = the cascading card beside the main menu (the app has exactly one cascading
level; deeper navigation replaces the main card's items with a Back row). "The default" in request 3 = the current
flat list.

---

## 2. Decisions (made here; do not re-litigate without new evidence)

- M3 split: **size/position = spatial spec, opacity/colour = effects spec.** This supersedes round 2's "exits use
  effects specs" for tab width only (user asked for Material 3 specs explicitly). Standard scheme has no overshoot;
  Expressive overshoots, so every reveal progress is clamped 0..1 and a ghost ends when its value reaches ~0, not when
  the spring comes to rest.
- Create New style lives in `UiPrefs.createNewAsSubmenu: Boolean`, **default false** (the user chose opt-in; the flat list stays the default).
  It only affects the background context menu. Toolbar "New" dropdown, shortcuts and palette are not changed except
  for the new palette entries.
- Open Terminal here gets the shortcut **Alt+Shift+F4** (shown in the user's Dolphin screenshot; also answers the
  open question from round 2).
- Drives: remember "needed read-only" per volume UUID; never retry on auth errors (already true).
- No new dependency, so no D-Bus client; no second privilege path (`pkexec`).

---

## 3. Phase 1: tab close collapses horizontally (`ui/chrome/TitleBar.kt`)

Goal: closing a tab shrinks its slot from its width to 0 while content is clipped from the trailing edge and fades;
following tabs and the `+` button slide continuously with it.

1. **Fix the modifier order** in the ghost row: `Modifier.revealFraction(...)` first, then `.width(closedWidth)`,
   `.fillMaxHeight()`, `.padding(...)`.
2. **Freeze the ghost width.** Capture `tabW` once in the ghost's first composition (`val closedWidth = remember { tabW }`)
   so the ghost does not follow the neighbours' width animation (the remaining tabs widen at the same moment).
3. **Two animatables, M3 split.** `shrink`: `fastSpatialSpec`, drives the layout width. `fade`: `fastEffectsSpec`,
   passed as `revealFraction(..., fade = { fade.value })`, runs from the same frame. Remove the ghost when
   `shrink.value <= 0.01f` (`snapshotFlow { shrink.value }.first { it <= 0.01f }`) or after `TAB_GHOST_SAFETY_MS`
   (keep 600 ms; Expressive fast spatial settles inside that).
4. **Keep the closing tab's look.** Today the ghost is drawn unselected, so the selected highlight vanishes in one
   frame (frame 0.087 s). Record `wasSelected` for every live tab each composition (plain `HashMap<Long, Boolean>`
   holder, not state) and have the ghost draw the same container colour/shape when it was selected. No flares on the
   ghost (they belong to the live tab); the fade hides that.
5. **Tab width animation** `tabW`: change `defaultEffectsSpec` to `defaultSpatialSpec` (it is a size). Coerce
   nothing: `animateDpAsState` result is only used through `.coerceAtLeast(0.dp)` where Expressive could undershoot.
6. Content is clipped, not squeezed: the ghost `Row` keeps `closedWidth`, so the title stays put while the clip edge
   advances (this removes the "title slides right" artefact). Verify RTL: clip must come from the trailing side.
7. `animateTabs == false`: `ghosts.sync(keepGone = false)` already yields no ghosts; confirm.
8. Multiple ghosts (Close others, Close all to the right) shrink in parallel; each owns its animatables via
   `key(tab.id)`.
9. Test hooks: `Modifier.testTag("wayfinder_tab_ghost_<id>")` on the ghost row. The slide guard
   (`ghostCaused`) is unchanged.

Not doing: Chrome's "keep the strip width until the pointer leaves" behaviour.

Tests (`ui/`, Compose UI, `mainClock.autoAdvance = false`): open 3 tabs, close the middle one, advance 60 ms, assert
the ghost width is strictly between 0 and closed width **and** the `+` button's x has decreased but not reached its
final x (this is exactly the bug in the video); advance 600 ms, assert ghost gone and `+` at final x; animations off
gives no ghost node; Close others produces N ghosts.

---

## 4. Phase 2: submenu exits with the menu and fades on every close (`ui/list/ContextMenus.kt`)

Goal: the cascading card is present/absent with a fade+scale, follows the parent's exit in lock step, and swapping
submenus cross-fades instead of cutting.

Design: a small holder class `SubmenuPresence` (Control Panel block: `SUB_FADE`, `SUB_FROM_SCALE = 0.92f`) kept per
`MenuHost` (`remember(at)`), plain fields plus a version `mutableIntStateOf`:

- `current`: snapshot `(parentIndex, items, itemTop)` of the active submenu, or null.
- `leaving`: list of snapshots still fading out (normally 0 or 1).
- Each snapshot owns `Animatable` alpha (`fastEffectsSpec`) and scale (`fastSpatialSpec`, clamped), pivot on the edge
  next to the parent row (flips in RTL; the layout already flips side).

Behaviour:

1. **Open**: new snapshot fades/scales in (as now, plus scale).
2. **Close by hover-away / Left / Esc in submenu**: `current` moves to `leaving`, fades out, then is dropped.
3. **Swap (Open with to Color tags)**: old to `leaving` while the new enters; both visible for ~100 ms.
4. **Menu dismiss**: every card's alpha/scale are multiplied by the parent's `menuAlpha`/`menuScale` (read in
   `graphicsLayer`, no recomposition), so card and submenu leave in the same frames and `finishExit` needs no extra
   wait. `menu.dismiss { action }` timing is unchanged.
5. **Leaving cards are inert**: no `pointerInput`, no `FocusRequester`, `enabled = false`, not in `subRequesters`,
   not in the semantics tree (`clearAndSetSemantics {}`) so UI tests and screen readers see one submenu.
6. **Layout**: `measurables.getOrNull(2)` is positional today. Replace with `layoutId`s (`backdrop`, `parent`, `sub`,
   `subGhost`) because a third child now exists.
7. `menu.items = nested()` (Back navigation) re-keys the host; drop leaving cards without animation there.
8. Animations off: no `leaving`, instant, as today.

Tests: (a) open Color tags, dismiss, advance 40 ms: submenu node alpha is `<= parent alpha` and both > 0; at 400 ms
both gone. (b) hover-away: card still in the tree at 40 ms (alpha falling), gone at 400 ms. (c) swap shows two
`CONTEXT_SUBMENU_CARD_TAG` nodes only transiently, with one semantics-visible. (d) animations off: gone immediately.
No existing test references `CONTEXT_SUBMENU_CARD_TAG`, so no test needs rewriting; still grep before starting.

---

## 5. Phase 3: one password prompt for a dirty volume (`data/fs/BlockDevices.kt`, `ui/browser/BrowserViewModel.kt`, `data/settings/Settings.kt`)

What cannot be fixed: the first mount of a dirty NTFS volume needs a read-write attempt that fails and a read-only
attempt, and those are two `udisksctl` processes (two Polkit callers). A single caller needs a D-Bus client, which is a
new dependency or a hand-written wire protocol, both rejected. So reduce, explain, and remember:

1. **Add `UUID` to the lsblk columns** and `BlockDevice.uuid: String?` (nullable; existing parse fixtures lack it).
   Key for remembering = uuid, falling back to the device path.
2. **`ReadOnlyDrives`** (new, `data/`, like `RecentApps`): `parse/serialize/add/remove/contains` over a string set,
   persisted in `Settings.readOnlyDrives`. Unit-tested.
3. **`mountDrive`**: if the volume is remembered, call `mount(device, readOnly = true)` directly (one prompt). Otherwise
   keep the fallback, but **between the two attempts show a toast** ("This volume wasn't shut down cleanly. Asking again
   to open it read-only.", key-replaced) so the second dialog is explained. On a read-only success, add the volume to
   the remembered set.
4. **Escape hatch** so a fixed volume does not stay read-only forever: the mounted drive's sidebar menu
   (`mountMenu`) gets "Reopen read-write" (unmount, then read-write mount, remove from the remembered set on success;
   if it fails read-write again, re-add and say so). The read-only toast text gains: "Right-click the drive, Reopen
   read-write, after Windows is shut down fully."
5. **Instrumentation**: log one line per `udisksctl` spawn (verb, device, ro flag, elapsed ms) at debug level, so a
   retest can prove "1 spawn when remembered, 2 when not".
6. Failure while remembered-read-only (device changed, busy): fall back to the normal path once and clear the entry.

Unverified assumption, stated plainly: "Polkit retention is per caller" is inferred from the video and the code
(exactly two spawns), not tested, because testing means mounting. If a drive that mounts read-write on the first try
ever prompts twice, there is a different cause and this plan does not cover it.

Tests: `ReadOnlyDrivesTest`; `BlockDevicesTest` parse with and without `uuid`; the decision function
(`remembered -> ro first`, `auth error -> no retry`, `dirty -> retry once`) as a pure function so no process runs.
**The user must test this on the real drives** (first mount still shows two prompts, with the explanation; second
mount shows one).

---

## 6. Phase 4: Create New submenu (`ui/list/ContextMenus.kt`, `data/browse/NewTemplates.kt`, `ui/browser/AppState.kt`, `ui/browser/BrowserViewModel.kt`, `ui/dialogs/SettingsDialog.kt`, `data/browse/Models.kt`, `data/settings/Settings.kt`, `ui/chrome/CommandPalette.kt`, `strings.xml`)

Target (from the screenshot), in the background menu, first row, replacing "New folder"/"New text file" when the
setting is on:

```
Create New ▸   Folder…            Ctrl+Shift+N
               Text File…         Ctrl+Shift+M
               Empty File…
               HTML File…
               ── templates ──   LibreOffice Calc… / Draw… / Impress… / Writer…  (+ anything in Templates dirs)
               ── links ──       Link to Location (URL)…   Link to File or Directory…
```

Not doing: "Link to Application…" (needs an application picker and a different `.desktop` shape; say so in the UI
notes, not silently).

### 6.1 Model
- `Dialog.NewItem(folder: Boolean)` becomes `Dialog.NewItem(kind: NewItemKind)`; `NewItemKind` = `Folder`, `TextFile`,
  `EmptyFile`, `Html`, `Template(source, ext, label)`, `LinkUrl`, `LinkPath`. Keep `requestNewItem(folder: Boolean)`
  as a thin wrapper so `AppRoot` (Ctrl+Shift+N/M, plain N), `Toolbar` and tests compile unchanged.
- `createItem(name, kind)`: same validation (`FsPath.nameError`, exists check, read-only/trash guard,
  `record(Undo.Created)`), then by kind: `mkdir` / `createFile` / write HTML skeleton / copy template / write a
  `.desktop` Link file / `Files.createSymbolicLink`.
- **Local only for everything except Folder, Text File, Empty File.** Remote file systems (SMB/FTP/WebDAV/Dropbox/
  OneDrive) only expose `mkdir`/`createFile` in `FileSystem`; hide the rest there. Check `FileSystem` for a write API
  before deciding whether HTML can be offered remotely; default is no.

### 6.2 Templates (`data/browse/NewTemplates.kt`, pure + tested)
- Sources, in order, later ones do not override earlier ones with the same name: `XDG_TEMPLATES_DIR` from
  `~/.config/user-dirs.dirs` (expand `$HOME`), `~/.local/share/templates`, `$XDG_DATA_DIRS/templates`
  (default `/usr/share/templates`, `/usr/local/share/templates`).
- `*.desktop` with `Type=Link`: `Name` (locale lookup `Name[ll_CC]`, `Name[ll]`, `Name`; trim trailing `…`/`...`
  and spaces, since the system file has `Name=LibreOffice Writer  ...`), `Comment` (prompt text), `URL` (relative to the
  `.desktop` file, absolute path, or `file:`), `Icon`. Ignore `Hidden`/`NoDisplay`, non-`Link`, unreadable or
  missing targets, and targets that are not regular files.
- Plain files in the Templates dir (not `.desktop`, not hidden) are templates named after the file.
- Extension = target file's extension. The name dialog prefills `Untitled.<ext>` (base name selected) and appends
  `.<ext>` unless the final name already ends with it (case-insensitive).
- Copy with `Files.copy` **without** `COPY_ATTRIBUTES`, then make the copy owner-writable (the system templates are
  read-only root files; a read-only copy would be an annoying surprise).
- Scan off the UI thread, cache per directory mtime, held in `AppState` like `openWithApps`; `vm.prefetchTemplates()` on
  menu open (never blocks the right-click). Until loaded the template section is simply absent.
- Icons: reuse the app-icon lookup used by Open With (`AppIcon`) through `MenuEntry.Item.leading`; unknown icon uses a
  generic file icon.

### 6.3 Links
- Link to Location (URL)…: asks a URL, writes `Name.desktop` (`[Desktop Entry]`, `Type=Link`, `URL=`, `Name=`), mode 0644
  (Dolphin style). Link to File or Directory…: path field in the same dialog family; creates a symlink.
- **Safety:** `Undo.Created` for a symlink must delete the link, never its target. Before wiring undo, verify
  `FileInfo.deleteTree` / the trash path does not follow symlinks into directories; add a regression test (create link to
  a scratch dir with a file, undo, assert the file still exists). If it follows links, fix that first.

### 6.4 Menu, settings, palette, keyboard
- `backgroundMenu` builds one `createNewEntries(vm, s)` list used by both styles: submenu mode wraps it in
  `MenuEntry.Item("Create New", leading plus icon, submenu = { entries })`; flat mode inserts the legacy two entries
  exactly as today. Disabled (not hidden) when `virtual`, as now.
- Settings: in the existing "Context menu options" card add a two-option control "New item menu: Submenu (like
  Dolphin) / Flat list" bound to `createNewAsSubmenu`. Persist in `Settings.uiPrefs` (default false).
- Palette: "New: Empty file…", "New: HTML file…", one entry per template ("New from template: LibreOffice Writer"),
  the two links. Existing shortcuts untouched.
- Keyboard: the submenu opens with Right/Enter on the row (already implemented), items are reachable by arrows.
- Strings in `strings.xml`; no hard-coded English except template names which come from the system.

Tests: `NewTemplatesTest` (parse the real `soffice.odt.desktop` text as a fixture, relative URL, locale fallback, name
trimming, dedupe, ignore Hidden/non-Link/missing target, user-dirs parsing); `UiPrefsTest` default + round trip;
menu test (submenu mode: one "Create New" row whose submenu has Folder/Text/Empty/HTML; flat mode: legacy rows; virtual:
disabled); `createItem` tests per kind on a temp dir including exists-error, extension append rule, copy is writable,
symlink undo safety; `SettingsAndIntegrationsTest` toggle.

---

## 7. Phase 5: Open Terminal here shortcut

`Alt+Shift+F4` runs `vm.openTerminalHere()` when the setting is on and the folder is a local real folder; shown in the
menu and the palette; listed in the shortcuts help dialog (`Dialogs.kt` shortcuts list) and
`KeyboardShortcutsUiTest`. Check `AppRoot.onKey` for a conflicting binding first. If the compositor swallows the key
(Hyprland binds), nothing to do.

## 7b. Phase 6: align the tree's collapse spec (`ui/chrome/Sidebar.kt`)

`TreeReveal.shrinkSpec` uses `defaultEffectsSpec` for a **height**, the Settings tile uses `fastSpatialSpec`. Make
the tree shrink `fastSpatialSpec` (fade stays `fastEffectsSpec`), clamped. One-line change; frames t=75.4..75.6 show the
collapse currently fades before the gap closes (about 130 ms), so check it again afterwards.

---

## 8. Other things seen in the recording (scope stated honestly)

Inspected: all 85 s at 1 fps, and at full frame rate the tab close (t=1.95), the submenu dismiss (t=21.6), the submenu
swap and hover-away (t=6..9), the sidebar Home collapse (t=75..78), the Authentication sequence (1 fps). **Not**
inspected frame by frame: t=27..53 (terminal opening, narrow-window layout), the sidebar sections at t=78..85, and the
rest of the folder navigation.

| Seen | Verdict |
|------|---------|
| "Open Terminal here" opened a terminal in the right folder (prompt shows `Linux Projects`) | Works. |
| Read-only toast stayed ~9 s and was readable | Works. |
| Pointer on "Pin to sidebar" closes the Color tags card after 180 ms, reopening when back on the row (t=1.84 in the sub clip) | By design (hover-intent delay). Not changed. |
| Mounted drive jumps from below "175 GB Volume" to above "Transcend" because mounted and unmounted drives are two lists | Cosmetic, not planned. Mention to the user. |
| Home row shows a two-tone highlight at t=75.33..75.47 while collapsing; the tooltip "Collapse Home" outlives the click | **Unconfirmed.** Investigate with the sidebar clip before touching anything; no fix planned. |
| Window narrowing when the terminal opened | Hyprland tiling, not the app. |

---

## 9. Order and dependencies

1 (tabs) and 3 (drives) are independent. 2 (submenu) must land before 4 because Create New is a submenu. 5 needs
4's menu entries only for the palette. 6 last. Run `./gradlew :app:build` after each phase.

## 10. Verification

- Automated: the tests named per phase.
- Manual (only on a proven headless monitor, no drags, no mounting): screen-record close tab, dismiss with a submenu
  open, swap submenus, and compare frame by frame with the figures in section 1.
- User-only: drive mount (Phase 3), Alt+Shift+F4 on the real compositor.

## 11. Definition of done

Each row of section 1 has a passing test or a stated reason it cannot; build green; the report lists what was not
verified (drive prompts, real-monitor visuals).

---

## Appendix A: grill log (three rounds)

### Round 1: gaps in the first draft
| Finding | Resolution |
|---------|-----------|
| Remembering "read-only" by device would keep a fixed volume read-only forever. | Escape hatch "Reopen read-write" + toast hint (3.4). |
| Settings key needs a stable id, but `lsblk` columns lack UUID and `BlockDevice` has no such field. | Add UUID column, nullable field, fallback to path (3.1). |
| Tab ghost width followed the live `tabW`, which animates at the same time (remaining tabs widen). | Freeze `closedWidth` (Phase 1, step 2). |
| Expressive spatial spring overshoots below 0 and the ghost would linger until rest. | Clamp + end at value <= 0.01 (Decisions, Phase 1.3). |
| Submenu "ghost" adds a third child; the layout reads children by position. | `layoutId`s (Phase 2.6). |
| Plan for templates assumed every file system can copy/write. | Local-only except Folder/Text/Empty (6.1). |
| Undoing "Created" on a symlink could delete the link's target directory. | Safety test and prerequisite fix (6.3). |

### Round 2: contradictions and inconsistencies
| Finding | Resolution |
|---------|-----------|
| Round 2 decision "exits use effects specs" contradicts using a spatial spec for the tab width. | Explicit superseding rule in Decisions; tree aligned too (Phase 6). |
| Phase order: Create New needs the submenu's new exit work. | Dependency stated in section 9. |
| Template `.desktop` names carry trailing "..." and a doubled space, so adding our own "…" duplicates it. | Trim rule (6.2). |
| "Default submenu" vs "toolbar New dropdown and shortcuts unchanged" looked inconsistent. | Decision: setting only affects the context menu; legacy entry points stay. |
| Round 1 said "pointer travel flicker is a bug"; the 180 ms delay is intentional. | Moved to "by design" in section 8. |
| Extension handling: "append ext if missing" fails for names containing dots. | Append unless the name already ends with `.ext` (6.2). |

### Round 3: oversights
| Finding | Resolution |
|---------|-----------|
| RTL: tab clip edge and submenu scale pivot. | Verify trailing-side clip; pivot flips with side (1.6, Phase 2). |
| Template copies from `/usr/share/templates/.source` are read-only. | Copy without attributes, then owner-writable (6.2). |
| A hostile user `.desktop` could point a template at any file. | Only `Type=Link`, regular readable files, user-initiated action; no privilege gain. Stated, accepted. |
| Leaving submenu cards would be double-counted by semantics/tests/screen readers. | `clearAndSetSemantics`, inert (Phase 2.5). |
| New shortcut must appear in the shortcuts help and its UI test. | Phase 5. |
| The video review has blind spots; claiming "nothing else wrong" would be false. | Section 8 lists exactly what was and was not inspected. |
| The Polkit-per-caller claim is inferred, not tested. | Stated as an unverified assumption with a fallback explanation (Phase 3). |
| Manual verification of drives is impossible under the no-mount rule. | Marked user-only (section 10). |

Residual risks after three rounds: the double-prompt on the *first* mount of a dirty volume remains (by design, now
explained); the two-tone highlight in section 8 is unconfirmed; Expressive-scheme motion looks bouncier than Standard
and was reasoned about, not seen.
