# Plan: drives like Dolphin, Matugen colours, M3 motion and GUI fixes

Status: **phases 1–9 implemented 2026-12-08; phase 10 (manual checks) pending** (written 2026-12-08). Hardened in five "grilling" rounds (section 15); rounds 3–5 re-checked every quoted anchor against the source and the Material 3 jar. The user answered the open questions on 2026-12-08 (section 1).

**What this plan delivers:**

| # | Request | Phase |
|---|---|---|
| A | List drives that are not mounted (Mercury, Transcend, the Windows partition) in the sidebar the way Dolphin does. A click mounts the drive through UDisks; the desktop's Polkit agent asks for the password, then the drive opens. Also list drives mounted outside `/run/media`, such as `/etc/fstab` mounts under `/mnt`. | 1 |
| B1 | Right-click menu styled like the reference image | 6 |
| B2 | Chrome-style tabs: the active tab's bottom corners flare into the toolbar, a vertical divider before "+", and a new tab widens into place | 7 |
| B3 | Sort button uses the "three shrinking lines" sort icon | 5 |
| B4 | The view switcher stays visible in narrow windows, as one icon button | 5 |
| B5 | The right-click menu opens with an animation | 6 |
| B6 | Settings → Appearance: switch between the default palette and system colours from Matugen | 2, 3, 4 |
| B7a | Hover highlights fade instead of switching in one frame | 3, 6, 7, 8, 9 |
| B7b | Ripple when a sidebar item is clicked | 8 |
| B7c | A folder's items fade in when the folder changes | 9 |
| B7d | Mouse-wheel distance matches Dolphin (3 rows per notch), with a setting to change it | 3, 4, 8, 9 |
| B7e | Sidebar tree: an expanded folder's subfolders grow into place | 8 |
| B7f | Settings → Appearance: a master switch and per-animation switches; motion style Expressive or Standard (Material You) | 2, 3, 4 |
| B7g | The startup solid-colour fix stays (native background + fade from the window colour) | 3, 10 |

---

## 0. Rules for the implementer

- Follow `AGENTS.md`, `docs/workflows/claude.md`, `clean_monolith.md` and `class_refactor.md`. Never run git commands that write. Add no new dependencies.
- Do the phases in order. Run `./gradlew :app:build` at the end of **every** phase. It must pass before you start the next phase.
- New Kotlin files start with the licence header from `CONTRIBUTING.md`:
  ```kotlin
  // Copyright 2026 The Wayfinder Authors
  // SPDX-License-Identifier: Apache-2.0
  ```
- **Never edit `~/.config/matugen/config.toml`** or any other file of the user's outside `~/.config/wayfinder/`. The user pastes the Matugen snippet themselves (section 11).
- **Never mount or unmount the user's drives** to test. In particular, never mount the Windows partitions (`/dev/nvme0n1p3`, `/dev/nvme0n1p4`): Windows may be hibernated. The user does the drive checks in Phase 10.
- Line numbers below are from 2026-12-08 and may have moved. Find code by the quoted text. **Stop and ask the user** when the quoted text isn't there, appears more than once where the plan says it is unique, or the code behaves differently from what this plan says.
- Replace code exactly as shown. Don't rename existing identifiers and don't reformat code you don't change. Keep existing motion code (for example the tab-reorder spring in `TitleBar.kt`): the user asked that it stays.
- Imports: each step lists the imports to add. Add only those that the file doesn't already have. Remove an import only when this plan says your change made it unused.

---

## 1. Decisions (user answers, 2026-12-08)

| Question | Answer |
|---|---|
| Implement Dolphin-style drive listing and mounting | Yes ("like it happens in Dolphin … can't we get it inside Wayfinder as well?") |
| How Wayfinder gets Matugen colours | **Its own template.** Wayfinder writes a Matugen template into `~/.config/wayfinder/`; the user adds one `[templates.wayfinder]` entry to the Matugen config; Matugen then writes `~/.config/wayfinder/matugen.json`, and Wayfinder recolours live. |
| Wheel distance | **Default to Dolphin's values, plus a setting to change it.** |
| Motion scheme | **Keep the existing motion code. Make Expressive switchable**, with Standard (Material You) as the alternative. Default: Expressive. |
| Read access while planning | Allowed: Gradle cache jars, `~/.config/matugen`, `~/.config/kdeglobals`. |

Choices made by the planner (tell the user if they want them changed):
- The animation switches are an expanding "Choose animations" tile under a master switch, inside an "Animations" card in Appearance.
- The wheel setting is a "Mouse wheel" card in Settings → **Files & view** (next to "Browsing"), not a new settings section.
- Mounted and unmounted drives both use the drive icon (`rootIcon(removable = true)`, the SD-card icon), the icon the sidebar already uses for drives under `/run/media`.

---

## 2. What was found

### 2.1 Drives (request A)

- `loadRoots()` in [BrowserViewModel.kt:419](../app/src/main/kotlin/com/droid/wayfinder/ui/browser/BrowserViewModel.kt#L419) builds the sidebar roots from Home, `/`, folders under `/run/media/<user>` and GVfs mounts. It never asks which partitions exist, so an unmounted partition can't be seen, and a partition mounted elsewhere (such as `/mnt/data` from fstab) can't either.
- `loadRoots()` runs on the UI thread, also at startup (`refreshMounts()` in `init`). **A process call must not be added to it.** Drives are read with `lsblk` on `Dispatchers.IO`, cached in the view model, and `loadRoots()` reads only the cache.
- `driveWatcher` (a `FolderWatcher`) calls `refreshMounts()` when `/run/media`, `/run/media/<user>` or `$XDG_RUNTIME_DIR/gvfs` change. It starts in `startBackgroundWork()`, after the first listing, so it doesn't slow startup.
- `unmount()` uses `gio mount -u <path>`.
- This machine (`lsblk` from util-linux 2.42.4, `udisksctl` at `/usr/bin/udisksctl`):

  | Device | Label | FS | Mounted | Part type | Show? |
  |---|---|---|---|---|---|
  | `/dev/sda1` | Transcend | exfat | no | `0x7` | **yes** |
  | `/dev/sda2` | – | vfat | `/boot/efi` | `0xc` | no (system mount) |
  | `/dev/sda3` | endeavouros | ext4 | `/` | `0x83` | no (system mount) |
  | `/dev/sdb` | – | – | – | – | no (no file system, size 0) |
  | `/dev/zram0` | zram0 | swap | `[SWAP]` | – | no |
  | `/dev/nvme0n1p1` | – | vfat | no | EFI system GUID | no (hidden type) |
  | `/dev/nvme0n1p2` | – | – | no | Microsoft reserved GUID | no (no file system) |
  | `/dev/nvme0n1p3` | – | ntfs | no | basic data | **yes**, as "175.6 GB Volume" |
  | `/dev/nvme0n1p4` | Mercury | ntfs | no | basic data | **yes** |
  | `/dev/nvme0n1p5` | – | ntfs | no | Windows recovery GUID | no (hidden type) |

- `lsblk -J -l -b -o PATH,LABEL,FSTYPE,SIZE,MOUNTPOINTS,TYPE,PARTTYPE,RM` gives a flat JSON list. Unmounted devices have `"mountpoints": []` here; older lsblk prints `[null]`. Both must work.
- `udisksctl mount -b <dev>` asks UDisks2, which asks Polkit; Polkit asks the session's authentication agent, which shows the password dialog. Wayfinder never sees the password. On success `udisksctl` prints `Mounted /dev/x at /run/media/<user>/<label>` (older versions end with a full stop). When stdin isn't a terminal, which is the case from Wayfinder, `udisksctl` doesn't fall back to a text prompt.
- `pgrep -af polkit` shows only `polkitd`; no agent by that name is running. The user's Quickshell setup may provide the agent itself. **Phase 10 checks this.** Without an agent, mounting an internal drive fails with "Not authorized to perform operation", and Wayfinder shows that reason.
- `~/.config/kdeglobals` has no `WheelScrollLines`, so KDE/Dolphin use the default of **3 lines per wheel notch**.

### 2.2 Theme (request B6)

- [Theme.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/theme/Theme.kt) hard-codes `LightScheme` and `DarkScheme`; `WayfinderTheme(dark)` picks one. ~60 test call sites use `WayfinderTheme(false) { … }` or `WayfinderTheme(dark = true) { … }`: **the new parameters must have defaults** so those still compile.
- `windowBackground(dark)` gives the colour of the native window (set in `main()` before Compose draws) and of the startup fade overlay. With Matugen colours it must come from the Matugen scheme, or startup shows a flash of the default colour. This is what B7g protects.
- Matugen **4.2.0** is installed. A throwaway config in the scratchpad proved that `{{colors.<role>.light.hex}}`, `{{colors.<role>.dark.hex}}` and `{{mode}}` work in 4.2.0. The user's existing template uses `{{colors.<role>.default.hex}}`. Matugen emits all 48 roles that Compose's `ColorScheme` has, including the `*_fixed` ones.
- The user's matugen config already writes 8 templates. Wayfinder adds a 9th, `[templates.wayfinder]`.

### 2.3 Material 3 in this build (verified in the Gradle cache jars)

- `material3-desktop-1.13.0`: `MaterialTheme(colorScheme, motionScheme, shapes, typography, content)` exists. `MotionScheme` is an interface with 6 specs (`default/fast/slowSpatialSpec`, `default/fast/slowEffectsSpec`). `MotionScheme.standard()` and `MotionScheme.expressive()` exist, **without an opt-in annotation**.
- `androidx.compose.material3.ripple()` exists (material3 `RippleKt`).
- `ColorScheme.copy(...)` has a parameter for every role, including `primaryFixed … onTertiaryFixedVariant`.
- `Icons.AutoMirrored.Outlined.Sort` exists in material-icons-extended 1.7.3.
- foundation-desktop 1.13.0: `awaitFirstDown(requireUnconsumed, pass)`, `waitForUpOrCancellation(pass)`, `Modifier.indication(source, indication)` and `MutableInteractionSource.tryEmit` exist.

### 2.4 Wheel speed (request B7d)

- Compose's Linux wheel handling (`LinuxGnomeConfig.calculateMouseWheelScroll`) scrolls **`delta × √(viewport size in px)`** per notch, about 30 px in a 900 px list. That's why scrolling feels slow next to Dolphin.
- Compose's wheel handling (`NonTouchScrollingLogic.onPointerEvent`) skips events that are already consumed. A modifier that consumes wheel events in `PointerEventPass.Initial`, placed on the list's own `Modifier`, therefore replaces it cleanly.
- Dolphin scrolls `WheelScrollLines` (3) rows per notch. Wayfinder rows and sidebar items are 48 dp, so the default is 3 × 48 dp = 144 dp per notch.

### 2.5 GUI (requests B1–B5, B7)

- Context menu: `MenuHost` / `ContextMenuItemRow` in [ContextMenus.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/list/ContextMenus.kt). Its own `Popup` with a custom `Layout`, no animation. The reference image shows: about 14 dp corners, a 1 dp outline, **full-width** dividers, rows about 40 dp tall, 16 sp labels, shortcuts aligned right.
- Tabs: `TitleBar` / `TabItem` in [TitleBar.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/TitleBar.kt). The active tab has square bottom corners. The reference has Chrome's outward-flaring bottom corners, a 1 dp divider before "+", and no background on inactive tabs.
- Sort: `SortButton` in [Toolbar.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/Toolbar.kt) uses `Icons.Outlined.SwapVert`. The reference uses the sort icon (three shrinking lines).
- View switcher: in `Toolbar`, `ViewToggle` shows only when `wide > 960.dp`. Below that it moves into the ⋮ menu and disappears from the toolbar. The reference shows one filled, rounded-square icon button.
- Hover colours switch in one frame in `SidebarItem`, `HeaderAction`, `TabItem` (+ and ×), `ContextMenuItemRow`, `EntryRow`, `GridCell` and `MillerRow`.
- `mouseGestures` (Gestures.kt) handles clicks with `pointerInput` and has no indication, so there's no ripple.
- Folder change: `TabState.navigatedTo` clears `entries`; `load()` fills them later. `FolderView` shows a loader in between.
- Sidebar tree: rows are flattened into the sidebar's `LazyColumn`. Many sidebar items have **no keys**, so `Modifier.animateItem()` would treat shifted items as new. Instead, the new rows grow in height, which pushes everything below down smoothly.

---

## 3. Design overview

### 3.1 New files

| File | What it holds |
|---|---|
| `data/fs/BlockDevices.kt` | `BlockDevice` (one drive) and `BlockDevices` (`lsblk` parsing, `udisksctl` mount/unmount) |
| `data/settings/MatugenPalette.kt` | Reads Matugen's output, writes Wayfinder's Matugen template, builds the config snippet |
| `ui/Motion.kt` | `LocalUiPrefs`, `animatedHoverColor()`, `Modifier.revealFraction()` |
| `test/.../data/BlockDevicesTest.kt`, `data/settings/MatugenPaletteTest.kt`, `data/UiPrefsTest.kt`, `ui/MatugenSchemeTest.kt` | Unit tests |

### 3.2 Changed files

| File | Change |
|---|---|
| `data/browse/Models.kt` | `MotionStyle`, `AnimationKind`, `UiPrefs` |
| `data/settings/Settings.kt` | `uiPrefs` property |
| `ui/SharedUi.kt` | `uiPrefs` and `matugen` flows, Matugen file watcher |
| `ui/theme/Theme.kt` | Matugen colour scheme, motion scheme selection, `windowBackground(scheme)` |
| `Main.kt` | Provides `LocalUiPrefs`; passes scheme and motion to the theme; native background from the active scheme |
| `ui/browser/AppState.kt` | `unmountedDrives`, `mountingDrive` |
| `ui/browser/BrowserViewModel.kt` | Drive cache, `refreshDrives`, `mountDrive`, unmount through UDisks, fstab mounts as roots |
| `ui/chrome/Sidebar.kt` | Unmounted drives, hover fade, ripple, tree grow, chevron rotation, wheel |
| `ui/list/Gestures.kt` | `Modifier.wheelScroll()` |
| `ui/dialogs/SettingsDialog.kt` | Colors, Motion style and Animations cards (Appearance); Mouse wheel card (Files & view) |
| `ui/chrome/Toolbar.kt` | Sort icon, `ViewModeButton` for narrow windows |
| `ui/list/ContextMenus.kt` | New style, open animation, hover fade |
| `ui/chrome/TitleBar.kt` | Chrome tab shape, divider, new-tab animation, hover fades |
| `ui/list/FileList.kt` | Hover fades, folder fade, wheel |

### 3.3 Control panel (every tuneable value)

| Constant | Value | Where | Why |
|---|---|---|---|
| `UiPrefs.DEFAULT_WHEEL_ROWS` | `3` | Models.kt | KDE/Dolphin default lines per notch |
| `UiPrefs.WHEEL_ROWS` | `1..10` | Models.kt | Slider range |
| `WheelRowHeight` | `48.dp` | Gestures.kt | Height of a list row and a sidebar item |
| `WHEEL_GLIDE_MS` | `40f` | Gestures.kt | Smooth wheel time constant: ~95 % of the distance in 120 ms |
| `MATUGEN_DEBOUNCE_MS` | `300L` | SharedUi.kt | Matugen writes several files in a burst |
| `TREE_REVEAL_WINDOW_NANOS` | `400_000_000L` | Sidebar.kt | Rows added longer ago than this don't animate (they only scrolled into view) |
| `TREE_EXPAND_WAIT_NANOS` | `5_000_000_000L` | Sidebar.kt | How long an expand click waits for slow (network) subfolders before it stops counting |
| `TabFlare` | `8.dp` | TitleBar.kt | Chrome flare radius |
| `TabCorner` | `12.dp` | TitleBar.kt | Active tab top radius (the same as today's `shape`) |
| `TabDividerSlot` | `9.dp` | TitleBar.kt | 1 dp divider + 4 dp padding on each side |
| Menu scale start | `0.8f` | ContextMenus.kt | M3 menu enter scale |

Motion springs come from `MaterialTheme.motionScheme` (M3 tokens): `fastEffectsSpec` for fades and colours, `fastSpatialSpec` for sizes and scale. Expressive vs Standard is chosen in Settings, and "Animations off" swaps in a scheme whose specs all `snap()`.

### 3.4 What does NOT change

- Public API of existing classes, apart from the added parameters (all with defaults).
- Existing motion code: the tab-reorder spring in `TabItem`, the scrollbar fade `tween(160)`, `animateScrollToItem` calls, the startup fade logic itself.
- The startup sequence in `Main.kt`: hidden window until the first listing, the 1.5 s safety timeout, the Hyprland 1×1 first size, the native background colour, and the fade from `windowBackground`.
- `DropdownMenu`s (Sort, ⋮) keep M3's own animation.

---

## 4. Phase 1 — Drives like Dolphin (request A)

### Step 1.1 — `data/fs/BlockDevices.kt` (new file)

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import org.json.JSONObject

/** A partition (or a whole disk) holding a file system that a user may want to open. */
data class BlockDevice(
    /** Device node, such as `/dev/nvme0n1p4`. */
    val device: String,
    val label: String?,
    val fsType: String,
    val sizeBytes: Long,
    /** Where it is mounted, or null when it is not mounted. */
    val mountPoint: String?,
    /** Removable media (USB stick, SD card): lsblk's RM column. */
    val removable: Boolean,
) {
    /** The name the sidebar shows: the file system label, else the size, as Dolphin does. */
    val displayName: String get() = label?.takeIf { it.isNotBlank() } ?: "${formatSize(sizeBytes)} Volume"
}

/**
 * Lists drives with `lsblk` and mounts them with `udisksctl`, as Dolphin does through UDisks2. Mounting an
 * internal drive may make the desktop's Polkit agent ask for a password; Wayfinder never sees it.
 */
object BlockDevices {

    // ── Control Panel ─────────────────────────────────────────────────────────

    private val LSBLK = listOf("lsblk", "-J", "-l", "-b", "-o", "PATH,LABEL,FSTYPE,SIZE,MOUNTPOINTS,TYPE,PARTTYPE,RM")

    // Device types that hold a file system a user opens. Loop devices (snaps, images) are left out.
    private val DEVICE_TYPES = setOf("part", "disk", "rom")

    // Not browsable: swap, containers of other volumes, and encrypted volumes (not supported yet).
    private val NOT_BROWSABLE = setOf("swap", "LVM2_member", "crypto_LUKS", "BitLocker", "linux_raid_member", "zfs_member", "bcache")

    // Partition types UDisks hides as well: EFI system, Microsoft reserved, Windows recovery and BIOS boot (GPT);
    // EFI and hidden recovery (MBR).
    private val HIDDEN_PARTITION_TYPES = setOf(
        "c12a7328-f81f-11d2-ba4b-00a0c93ec93b",
        "e3c9e316-0b5c-4db8-817d-f92df00215ae",
        "de94bba4-06d1-4d40-a16a-bfd50179d6ac",
        "21686148-6449-6e6f-744e-656564454649",
        "0xef",
        "0x27",
    )

    // The system's own mounts. Home and File System are already in the sidebar.
    private val SYSTEM_MOUNTS = setOf("/", "[SWAP]", "/boot", "/efi", "/home", "/usr", "/var", "/opt", "/srv", "/tmp", "/root", "/nix", "/recovery")
    private val SYSTEM_MOUNT_PREFIXES = listOf("/boot/", "/usr/", "/var/", "/nix/", "/snap/")

    // ── Listing ───────────────────────────────────────────────────────────────

    /** Drives to show, in lsblk's order; empty when lsblk is missing or fails. Blocking: call it off the UI thread. */
    fun list(): List<BlockDevice> = runCatching {
        val process = ProcessBuilder(LSBLK).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        parse(output)
    }.getOrDefault(emptyList())

    /** Parses `lsblk -J -l` output and keeps the devices a file manager shows. */
    internal fun parse(json: String): List<BlockDevice> {
        val devices = JSONObject(json).optJSONArray("blockdevices") ?: return emptyList()
        return (0 until devices.length()).mapNotNull { i -> toDrive(devices.getJSONObject(i)) }
    }

    private fun toDrive(o: JSONObject): BlockDevice? {
        val path = o.text("path") ?: return null
        val type = o.text("type") ?: return null
        val fsType = o.text("fstype") ?: return null
        if (type !in DEVICE_TYPES || fsType in NOT_BROWSABLE) return null
        if (o.text("parttype")?.lowercase()?.let { it in HIDDEN_PARTITION_TYPES } == true) return null
        val size = o.optLong("size")
        if (size <= 0) return null
        // Older lsblk writes [null] for an unmounted device; optString turns null into "".
        val mounts = o.optJSONArray("mountpoints")
            ?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotEmpty) } }
            .orEmpty()
        // One system mount hides the device: a btrfs root also mounted at /home is still the system disk.
        if (mounts.any(::isSystemMount)) return null
        val rm = o.opt("rm")
        return BlockDevice(path, o.text("label"), fsType, size, mounts.firstOrNull(), removable = rm == true || rm == "1")
    }

    private fun isSystemMount(mountPoint: String) =
        mountPoint in SYSTEM_MOUNTS || SYSTEM_MOUNT_PREFIXES.any { mountPoint.startsWith(it) }

    // optString gives "" for a missing key and for JSON null.
    private fun JSONObject.text(key: String): String? = optString(key).takeIf { it.isNotEmpty() }

    // ── Mounting ──────────────────────────────────────────────────────────────

    /**
     * Mounts [device] with UDisks and returns where it went. Blocks until done, also while the Polkit agent waits
     * for the password, so call it off the UI thread. A failure's message is udisksctl's own reason.
     */
    fun mount(device: String): Result<String> = runUdisks("mount", device).mapCatching { output ->
        mountPointIn(output) ?: error("udisksctl did not say where it mounted $device")
    }

    /** Unmounts [device] with UDisks. Blocking. */
    fun unmount(device: String): Result<Unit> = runUdisks("unmount", device).map { }

    private fun runUdisks(verb: String, device: String): Result<String> = runCatching {
        val process = try {
            ProcessBuilder("udisksctl", verb, "-b", device).redirectErrorStream(true).start()
        } catch (e: java.io.IOException) {
            error("udisksctl is not installed (package udisks2)")
        }
        val output = process.inputStream.bufferedReader().readText().trim()
        if (process.waitFor() != 0) error(reasonIn(output))
        output
    }

    /** `Mounted /dev/sda1 at /run/media/me/Transcend` (older udisks end the line with a full stop). */
    internal fun mountPointIn(output: String): String? = output.lineSequence()
        .firstOrNull { it.startsWith("Mounted ") && " at " in it }
        ?.substringAfter(" at ")?.trim()?.removeSuffix(".")

    /** The end of udisksctl's error, such as `Not authorized to perform operation`. */
    internal fun reasonIn(output: String): String =
        output.lineSequence().lastOrNull { it.isNotBlank() }?.substringAfterLast(": ")?.trim()?.take(160)
            ?.takeIf { it.isNotEmpty() } ?: "unknown error"
}
```

`formatSize` is in `data/browse/Sorting.kt`, the same package, so no import is needed.

### Step 1.2 — `test/.../data/BlockDevicesTest.kt` (new file)

Use this machine's real output (section 2.1) as the main fixture.

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockDevicesTest {
    private val thisMachine = """
        {"blockdevices": [
          {"path":"/dev/sda","label":null,"fstype":null,"size":1024209543168,"mountpoints":[],"type":"disk","parttype":null,"rm":false},
          {"path":"/dev/sda1","label":"Transcend","fstype":"exfat","size":751618228224,"mountpoints":[],"type":"part","parttype":"0x7","rm":false},
          {"path":"/dev/sda2","label":null,"fstype":"vfat","size":2147483648,"mountpoints":["/boot/efi"],"type":"part","parttype":"0xc","rm":false},
          {"path":"/dev/sda3","label":"endeavouros","fstype":"ext4","size":270442782720,"mountpoints":["/"],"type":"part","parttype":"0x83","rm":false},
          {"path":"/dev/sdb","label":null,"fstype":null,"size":0,"mountpoints":[],"type":"disk","parttype":null,"rm":true},
          {"path":"/dev/zram0","label":"zram0","fstype":"swap","size":16560160768,"mountpoints":["[SWAP]"],"type":"disk","parttype":null,"rm":false},
          {"path":"/dev/nvme0n1","label":null,"fstype":null,"size":512110190592,"mountpoints":[],"type":"disk","parttype":null,"rm":false},
          {"path":"/dev/nvme0n1p1","label":null,"fstype":"vfat","size":104857600,"mountpoints":[],"type":"part","parttype":"c12a7328-f81f-11d2-ba4b-00a0c93ec93b","rm":false},
          {"path":"/dev/nvme0n1p2","label":null,"fstype":null,"size":16777216,"mountpoints":[],"type":"part","parttype":"e3c9e316-0b5c-4db8-817d-f92df00215ae","rm":false},
          {"path":"/dev/nvme0n1p3","label":null,"fstype":"ntfs","size":188576156160,"mountpoints":[],"type":"part","parttype":"ebd0a0a2-b9e5-4433-87c0-68b6b72699c7","rm":false},
          {"path":"/dev/nvme0n1p4","label":"Mercury","fstype":"ntfs","size":322436071424,"mountpoints":[],"type":"part","parttype":"ebd0a0a2-b9e5-4433-87c0-68b6b72699c7","rm":false},
          {"path":"/dev/nvme0n1p5","label":null,"fstype":"ntfs","size":970981376,"mountpoints":[],"type":"part","parttype":"de94bba4-06d1-4d40-a16a-bfd50179d6ac","rm":false}
        ]}
    """.trimIndent()

    @Test
    fun showsOnlyTheDataPartitionsOfThisMachine() {
        val drives = BlockDevices.parse(thisMachine)
        assertEquals(listOf("/dev/sda1", "/dev/nvme0n1p3", "/dev/nvme0n1p4"), drives.map { it.device })
        assertTrue(drives.all { it.mountPoint == null && !it.removable })
        assertEquals("Mercury", drives.last().displayName)
    }

    @Test
    fun unlabelledDriveIsNamedBySize() {
        val drive = BlockDevices.parse(thisMachine).first { it.device == "/dev/nvme0n1p3" }
        assertEquals("${formatSize(188576156160)} Volume", drive.displayName)
    }

    @Test
    fun keepsDrivesMountedOutsideTheSystem() {
        val json = """{"blockdevices":[{"path":"/dev/sdc1","label":"Data","fstype":"ext4","size":100,"mountpoints":["/mnt/data"],"type":"part","parttype":"0x83","rm":true}]}"""
        val drive = BlockDevices.parse(json).single()
        assertEquals("/mnt/data", drive.mountPoint)
        assertTrue(drive.removable)
    }

    @Test
    fun hidesBtrfsRootAlsoMountedAtHome() {
        val json = """{"blockdevices":[{"path":"/dev/sda2","label":null,"fstype":"btrfs","size":100,"mountpoints":["/home","/"],"type":"part","parttype":"0x83","rm":false}]}"""
        assertTrue(BlockDevices.parse(json).isEmpty())
    }

    @Test
    fun olderLsblkNullMountpointMeansNotMounted() {
        val json = """{"blockdevices":[{"path":"/dev/sdc1","label":"Stick","fstype":"vfat","size":100,"mountpoints":[null],"type":"part","parttype":"0xc","rm":"1"}]}"""
        val drive = BlockDevices.parse(json).single()
        assertNull(drive.mountPoint)
        assertTrue(drive.removable)
    }

    @Test
    fun readsMountPointFromUdisksctl() {
        assertEquals("/run/media/me/Mercury", BlockDevices.mountPointIn("Mounted /dev/nvme0n1p4 at /run/media/me/Mercury"))
        assertEquals("/run/media/me/Stick", BlockDevices.mountPointIn("Mounted /dev/sdc1 at /run/media/me/Stick."))
        assertNull(BlockDevices.mountPointIn("Error mounting"))
    }

    @Test
    fun reasonIsTheEndOfTheError() {
        val output = "Error mounting /dev/nvme0n1p4: GDBus.Error:org.freedesktop.UDisks2.Error.NotAuthorizedCanObtain: Not authorized to perform operation"
        assertEquals("Not authorized to perform operation", BlockDevices.reasonIn(output))
        assertEquals("unknown error", BlockDevices.reasonIn(""))
    }
}
```

### Step 1.3 — `ui/browser/AppState.kt`

Find `    val theme: ThemeMode = ThemeMode.System,` (inside `data class AppState`) and add two properties right after it:

```kotlin
    val theme: ThemeMode = ThemeMode.System,
    /** Drives with a file system that are not mounted; a click mounts one (see BrowserViewModel.mountDrive). */
    val unmountedDrives: List<com.droid.wayfinder.data.BlockDevice> = emptyList(),
    /** Device being mounted right now (its sidebar row shows a spinner), or null. */
    val mountingDrive: String? = null,
```

### Step 1.4 — `ui/browser/BrowserViewModel.kt`

**(a) Drive cache field.** Find:

```kotlin
    private val driveWatcher = FolderWatcher(viewModelScope, DRIVE_DEBOUNCE_MS) {
        watchDriveFolders()
        refreshMounts()
    }
```

Replace with the following. The new field **must** sit here, above the `init` block, because `init` calls `loadRoots()`, which reads it. Kotlin initialises properties in declaration order.

```kotlin
    private val driveWatcher = FolderWatcher(viewModelScope, DRIVE_DEBOUNCE_MS) {
        watchDriveFolders()
        refreshMounts()
        refreshDrives()
    }
    /** Drives lsblk reported last (see refreshDrives); loadRoots reads only this, never lsblk itself. */
    private var blockDevices: List<com.droid.wayfinder.data.BlockDevice> = emptyList()
```

**(b) Start reading drives with the other background work.** In `startBackgroundWork()`, find `        watchDriveFolders()` (inside that function) and add `refreshDrives()` after it:

```kotlin
        watchDriveFolders()
        refreshDrives()
```

**(c) Watch for drives plugged in without being mounted.** In `driveFolders()`, add one line after the gvfs line:

```kotlin
        System.getenv("XDG_RUNTIME_DIR")?.let { add("$it/gvfs") }
        // A plugged-in drive appears here even when nothing mounts it.
        add("/dev/disk/by-uuid")
```

**(d) fstab mounts as roots.** In `loadRoots()`, after the gvfs block (the last statement before the closing `}` of `buildList`), add:

```kotlin
        // Drives mounted somewhere else, such as /etc/fstab mounts under /mnt. Ours under /run/media/<user> are
        // listed above; other users' (/run/media/<someone>) can't be opened, so they are skipped.
        val listed = map { it.path }.toHashSet()
        blockDevices.forEach { drive ->
            val at = drive.mountPoint ?: return@forEach
            if (at !in listed && !at.startsWith("/run/media/")) add(RootVolume(at, drive.displayName, removable = false))
        }
```

`loadRoots()` is a `buildList { … }`, so `map` here reads the roots added so far.

**(e) Unmount through UDisks when the path is a known drive.** Replace the body of `unmount(path, label)`:

```kotlin
    /** Unmounts a removable drive or GVfs mount. */
    fun unmount(path: String, label: String) {
        // Drives lsblk knows are unmounted through UDisks, which mounted them; other mounts through GIO.
        val device = blockDevices.firstOrNull { it.mountPoint == path }?.device
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                if (device != null) {
                    com.droid.wayfinder.data.BlockDevices.unmount(device).isSuccess
                } else {
                    runCatching {
                        ProcessBuilder("gio", "mount", "-u", path).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .redirectError(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0
                    }.getOrDefault(false)
                }
            }
            if (ok) {
                leave(path)
                refreshMounts()
                refreshDrives()
                toast(str(com.droid.wayfinder.R.string.toast_disconnected_label, label))
            } else {
                toast("Couldn't eject $label. It may be in use.")
            }
        }
    }
```

**(f) New functions.** Add them right after `unmount(...)`:

```kotlin
    /** Re-reads the drives off the UI thread, then the sidebar roots. */
    private fun refreshDrives() {
        viewModelScope.launch { applyDrives(withContext(Dispatchers.IO) { com.droid.wayfinder.data.BlockDevices.list() }) }
    }

    private fun applyDrives(drives: List<com.droid.wayfinder.data.BlockDevice>) {
        blockDevices = drives
        _state.update { it.copy(unmountedDrives = drives.filter { drive -> drive.mountPoint == null }) }
        refreshMounts()
    }

    /** Mounts [drive] as Dolphin does: the desktop's Polkit agent may ask for a password. Then opens it in this tab. */
    fun mountDrive(drive: com.droid.wayfinder.data.BlockDevice) {
        if (_state.value.mountingDrive != null) return
        _state.update { it.copy(mountingDrive = drive.device) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { com.droid.wayfinder.data.BlockDevices.mount(drive.device) }
            _state.update { it.copy(mountingDrive = null) }
            result.onFailure { e -> toast(mountFailure(drive, e.message.orEmpty())) }
            // Re-read first, so the drive is a sidebar root before the tab opens it.
            applyDrives(withContext(Dispatchers.IO) { com.droid.wayfinder.data.BlockDevices.list() })
            result.onSuccess { mountPoint -> navigate(mountPoint) }
        }
    }

    // NTFS that Windows left hibernated (Fast Startup) refuses to mount: say how to fix it.
    private fun mountFailure(drive: com.droid.wayfinder.data.BlockDevice, reason: String): String {
        val hint = if (drive.fsType == "ntfs" && !reason.startsWith("Not authorized")) {
            " If Windows uses Fast Startup, shut Windows down fully first."
        } else {
            ""
        }
        return "Couldn't mount ${drive.displayName}: $reason.$hint"
    }
```

### Step 1.5 — `ui/chrome/Sidebar.kt`: unmounted drives under Locations

Find:

```kotlin
        items(locations, key = { "loc${it.depth}:${it.path}" }) { r -> TreeItem(vm, s, r, treePath, menu) }
```

Add right after it. Phase 8 changes the `TreeItem` call itself; leave it as is now.

```kotlin
        // Drives that are not mounted: a click mounts one (the Polkit agent may ask for a password) and opens it.
        items(s.unmountedDrives, key = { "drive${it.device}" }) { drive ->
            SidebarItem(
                label = drive.displayName,
                icon = rootIcon(removable = true),
                depth = 0,
                selected = false,
                dropPath = null,
                subtitle = "Not mounted",
                loading = s.mountingDrive == drive.device,
                onClick = { vm.mountDrive(drive) },
            )
        }
```

`rootIcon` is in `FileIcons.kt`, the same package. Keyboard: `SidebarItem` already activates `onClick` with Enter/Space (CONTRIBUTING rule 4).

Do **not** add `n++` or change `locStart` for these rows. The sidebar's item counter `n` only records where Locations starts (`locStart[0] = n`, used by "Locate folder" to scroll to a tree row), and the new rows come after Locations.

The drive rows appear about a second after the window, because `refreshDrives()` first runs in `startBackgroundWork()`. That is intended: `lsblk` must not delay the first frame.

**Verify Phase 1:** `./gradlew :app:build` passes (including `BlockDevicesTest`). Don't mount anything; the user tests mounting in Phase 10.

| Phase | Summary | Status |
|---|---|---|
| 1 Drives | lsblk parser + udisksctl mount/unmount, drive cache off the UI thread, unmounted drives in the sidebar, fstab mounts as roots | ☐ |
| 2 Preferences + Matugen data | – | ☐ |
| 3 Theme + motion foundation | – | ☐ |
| 4 Settings UI | – | ☐ |
| 5 Toolbar | – | ☐ |
| 6 Context menu | – | ☐ |
| 7 Tabs | – | ☐ |
| 8 Sidebar motion | – | ☐ |
| 9 File list motion | – | ☐ |
| 10 Manual checks | – | ☐ |

---

## 5. Phase 2 — Preferences and Matugen data (B6, B7d, B7f)

### Step 2.1 — `data/browse/Models.kt`

Add after `enum class ThemeMode(...)`:

```kotlin
/** How springy motion is (Settings → Appearance → Motion style). */
enum class MotionStyle(val label: String) { Expressive("Expressive"), Standard("Standard (Material You)") }

/** Animations that can be turned off one by one (Settings → Appearance → Animations). */
enum class AnimationKind(val label: String, val description: String) {
    StartupFade("Window fade-in", "Fade the window in when Wayfinder starts"),
    Hover("Hover highlights", "Fade highlights in and out under the pointer"),
    Ripple("Click ripples", "Show a ripple when you click buttons and sidebar items"),
    FolderFade("Folder transitions", "Fade in a folder's items when you open it"),
    TreeExpand("Folder tree", "Grow a folder's subfolders into the sidebar tree when you expand it"),
    Menus("Menus", "Grow right-click menus from the pointer as they open"),
    Tabs("Tabs", "Widen new tabs into place as they open"),
    SmoothScroll("Smooth scrolling", "Glide when you scroll with the mouse wheel"),
}

/** Look-and-feel preferences shared by every window (SharedUi.uiPrefs). */
data class UiPrefs(
    /** Colors from Matugen (the wallpaper) instead of Wayfinder's own palette. */
    val matugenColors: Boolean = false,
    val motionStyle: MotionStyle = MotionStyle.Expressive,
    /** The master switch: false turns every animation off. */
    val animations: Boolean = true,
    /** Animations turned off one by one; they count only while [animations] is on. */
    val animationsOff: Set<AnimationKind> = emptySet(),
    /** Rows one mouse-wheel notch scrolls. */
    val wheelRows: Int = DEFAULT_WHEEL_ROWS,
) {
    /** True when the master switch and [kind]'s own switch are both on. */
    fun animates(kind: AnimationKind): Boolean = animations && kind !in animationsOff

    fun withAnimation(kind: AnimationKind, on: Boolean): UiPrefs =
        copy(animationsOff = if (on) animationsOff - kind else animationsOff + kind)

    companion object {
        /** KDE's default wheel step (3 lines), which Dolphin uses. */
        const val DEFAULT_WHEEL_ROWS = 3
        val WHEEL_ROWS = 1..10

        fun parseAnimationsOff(raw: String?): Set<AnimationKind> =
            raw.orEmpty().split(',').mapNotNull { token -> AnimationKind.entries.firstOrNull { it.name == token.trim() } }.toSet()
    }
}
```

### Step 2.2 — `data/settings/Settings.kt`

Add before `/** Optional sidebar modules hidden by user preference …` (inside `class Settings`):

```kotlin
    /** Colors, motion, animations and wheel speed (see [UiPrefs]). */
    var uiPrefs: UiPrefs
        get() = UiPrefs(
            matugenColors = p.getBoolean("matugenColors", false),
            motionStyle = runCatching { MotionStyle.valueOf(p.getString("motionStyle", null) ?: "") }.getOrDefault(MotionStyle.Expressive),
            animations = p.getBoolean("animations", true),
            animationsOff = UiPrefs.parseAnimationsOff(p.getString("animationsOff", null)),
            wheelRows = p.getInt("wheelRows", UiPrefs.DEFAULT_WHEEL_ROWS).coerceIn(UiPrefs.WHEEL_ROWS),
        )
        set(v) = p.edit()
            .putBoolean("matugenColors", v.matugenColors)
            .putString("motionStyle", v.motionStyle.name)
            .putBoolean("animations", v.animations)
            .putString("animationsOff", v.animationsOff.joinToString(",") { it.name })
            .putInt("wheelRows", v.wheelRows)
            .apply()
```

### Step 2.3 — `data/settings/MatugenPalette.kt` (new file)

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import com.droid.wayfinder.platform.AppDirs
import org.json.JSONObject
import java.io.File

/**
 * Material colour roles that Matugen generated from the wallpaper, for light and dark mode, as 0xAARRGGBB by
 * Matugen's role name. Matugen writes them through Wayfinder's template ([templateFile]) to [paletteFile],
 * once the user adds [configSnippet] to Matugen's config.toml.
 */
data class MatugenPalette(val light: Map<String, Long>, val dark: Map<String, Long>) {
    companion object {
        /** Matugen's names for every role of Compose's ColorScheme (48). */
        val ROLES = listOf(
            "primary", "on_primary", "primary_container", "on_primary_container", "inverse_primary",
            "secondary", "on_secondary", "secondary_container", "on_secondary_container",
            "tertiary", "on_tertiary", "tertiary_container", "on_tertiary_container",
            "background", "on_background", "surface", "on_surface", "surface_variant", "on_surface_variant",
            "surface_tint", "inverse_surface", "inverse_on_surface",
            "error", "on_error", "error_container", "on_error_container",
            "outline", "outline_variant", "scrim",
            "surface_bright", "surface_dim", "surface_container", "surface_container_high",
            "surface_container_highest", "surface_container_low", "surface_container_lowest",
            "primary_fixed", "primary_fixed_dim", "on_primary_fixed", "on_primary_fixed_variant",
            "secondary_fixed", "secondary_fixed_dim", "on_secondary_fixed", "on_secondary_fixed_variant",
            "tertiary_fixed", "tertiary_fixed_dim", "on_tertiary_fixed", "on_tertiary_fixed_variant",
        )

        private const val TEMPLATE_NAME = "matugen-template.json"
        private const val PALETTE_NAME = "matugen.json"

        fun paletteFile(dir: File = AppDirs.config) = File(dir, PALETTE_NAME)
        fun templateFile(dir: File = AppDirs.config) = File(dir, TEMPLATE_NAME)

        /** Reads [paletteFile]: null when it is missing, half-written or not a palette. Blocking, but ~4 KB. */
        fun read(file: File = paletteFile()): MatugenPalette? = runCatching { parse(file.readText()) }.getOrNull()

        internal fun parse(json: String): MatugenPalette? {
            val root = JSONObject(json)
            val light = colors(root.optJSONObject("light"))
            val dark = colors(root.optJSONObject("dark"))
            return if (light.isEmpty() || dark.isEmpty()) null else MatugenPalette(light, dark)
        }

        // "#a3c9fe" → 0xFFA3C9FE. Anything else is skipped; the theme then keeps its default for that role.
        private fun colors(mode: JSONObject?): Map<String, Long> = buildMap {
            if (mode == null) return@buildMap
            for (role in ROLES) {
                val hex = mode.optString(role).removePrefix("#")
                if (hex.length == 6) hex.toLongOrNull(16)?.let { put(role, it or 0xFF000000L) }
            }
        }

        /** The Matugen template: every role in light and dark, in the syntax Matugen 4.2 uses (`{{colors.primary.dark.hex}}`). */
        fun template(): String =
            JSONObject(mapOf("light" to placeholders("light"), "dark" to placeholders("dark"))).toString(2)

        private fun placeholders(mode: String) = ROLES.associateWith { "{{colors.$it.$mode.hex}}" }

        /** Writes [template] to [templateFile] when it is missing or out of date. */
        fun ensureTemplate(dir: File = AppDirs.config) {
            val file = templateFile(dir)
            val text = template()
            if (runCatching { file.readText() }.getOrNull() != text) runCatching { file.writeText(text) }
        }

        /** What to add to ~/.config/matugen/config.toml so Matugen writes Wayfinder's palette. */
        fun configSnippet(dir: File = AppDirs.config): String =
            "[templates.wayfinder]\ninput_path = '${templateFile(dir).path}'\noutput_path = '${paletteFile(dir).path}'"
    }
}
```

### Step 2.4 — `ui/SharedUi.kt`

Imports to add:

```kotlin
import com.droid.wayfinder.data.FolderWatcher
import com.droid.wayfinder.data.MatugenPalette
import com.droid.wayfinder.data.UiPrefs
import com.droid.wayfinder.platform.AppDirs
```

In `object SharedUi`, after `private val _sidebarVisibility = MutableStateFlow(SidebarVisibility())`, add:

```kotlin
    private val _uiPrefs = MutableStateFlow(UiPrefs())
    private val _matugen = MutableStateFlow<MatugenPalette?>(null)
    // Follows Matugen's output while Matugen colors are on.
    private val watchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var matugenWatcher: FolderWatcher? = null
    private const val MATUGEN_DEBOUNCE_MS = 300L
```

After `val sidebarVisibility: StateFlow<SidebarVisibility> = _sidebarVisibility.asStateFlow()`, add:

```kotlin
    /** Colors, motion, animations and wheel speed (Settings → Appearance and Files & view). */
    val uiPrefs: StateFlow<UiPrefs> = _uiPrefs.asStateFlow()
    /** Matugen's palette while "Use system colors" is on and Matugen has written it; else null (default colors). */
    val matugen: StateFlow<MatugenPalette?> = _matugen.asStateFlow()
```

In `init()`, after `_sidebarVisibility.value = s.sidebarVisibility` (the last line of the first-time branch), add:

```kotlin
        _uiPrefs.value = s.uiPrefs
        syncMatugen()
```

Add these functions after `setTheme(...)`:

```kotlin
    fun updateUiPrefs(f: (UiPrefs) -> UiPrefs) {
        val before = _uiPrefs.value
        val next = _uiPrefs.updateAndGet(f)
        settings?.uiPrefs = next
        if (next.matugenColors != before.matugenColors) syncMatugen()
    }

    /** Loads Matugen's palette and follows it (wallpaper changes) while Matugen colors are on; stops otherwise. */
    @Synchronized
    private fun syncMatugen() {
        if (!_uiPrefs.value.matugenColors) {
            matugenWatcher?.close()
            matugenWatcher = null
            _matugen.value = null
            return
        }
        MatugenPalette.ensureTemplate()
        _matugen.value = MatugenPalette.read()
        if (matugenWatcher == null) {
            // A half-written file reads as null, and the last good palette stays.
            matugenWatcher = FolderWatcher(watchScope, MATUGEN_DEBOUNCE_MS) { MatugenPalette.read()?.let { _matugen.value = it } }
                .apply { watch(setOf(AppDirs.config.path)) }
        }
    }
```

`CoroutineScope`, `SupervisorJob`, `Dispatchers`, `MutableStateFlow`, `StateFlow`, `asStateFlow` and `updateAndGet` are already imported in `SharedUi.kt`.

### Step 2.5 — Tests (new files)

`test/.../data/UiPrefsTest.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import com.droid.wayfinder.platform.Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.path.createTempDirectory

class UiPrefsTest {
    @Test
    fun masterSwitchOverridesEachKind() {
        val prefs = UiPrefs().withAnimation(AnimationKind.Tabs, on = false)
        assertFalse(prefs.animates(AnimationKind.Tabs))
        assertTrue(prefs.animates(AnimationKind.Hover))
        assertFalse(prefs.copy(animations = false).animates(AnimationKind.Hover))
    }

    @Test
    fun parsesOffListAndIgnoresUnknownNames() {
        assertEquals(setOf(AnimationKind.Hover, AnimationKind.Menus), UiPrefs.parseAnimationsOff("Hover, Menus,Bogus"))
        assertTrue(UiPrefs.parseAnimationsOff(null).isEmpty())
    }

    @Test
    fun settingsRoundTrip() {
        val settings = Settings(Prefs.open("uiprefs", createTempDirectory().toFile()))
        assertEquals(UiPrefs(), settings.uiPrefs)
        val changed = UiPrefs(
            matugenColors = true, motionStyle = MotionStyle.Standard, animations = false,
            animationsOff = setOf(AnimationKind.Ripple), wheelRows = 5,
        )
        settings.uiPrefs = changed
        assertEquals(changed, settings.uiPrefs)
    }
}
```

`test/.../data/MatugenPaletteTest.kt`:

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.path.createTempDirectory

class MatugenPaletteTest {
    private fun output(hex: String) = JSONObject(
        mapOf("light" to MatugenPalette.ROLES.associateWith { hex }, "dark" to MatugenPalette.ROLES.associateWith { hex }),
    ).toString()

    @Test
    fun templateHasEveryRoleInBothModes() {
        val template = JSONObject(MatugenPalette.template())
        assertEquals(MatugenPalette.ROLES.size, template.getJSONObject("dark").length())
        assertEquals("{{colors.primary.dark.hex}}", template.getJSONObject("dark").getString("primary"))
        assertEquals("{{colors.surface_container_lowest.light.hex}}", template.getJSONObject("light").getString("surface_container_lowest"))
    }

    @Test
    fun parsesMatugenOutput() {
        val palette = MatugenPalette.parse(output("#102030"))!!
        assertEquals(0xFF102030L, palette.dark.getValue("primary"))
        assertEquals(MatugenPalette.ROLES.size, palette.light.size)
    }

    @Test
    fun halfWrittenOrForeignFilesReadAsNull() {
        val dir = createTempDirectory().toFile()
        val file = MatugenPalette.paletteFile(dir)
        assertNull(MatugenPalette.read(file)) // missing
        file.writeText("""{"light": {""")
        assertNull(MatugenPalette.read(file)) // half-written
        file.writeText(MatugenPalette.template())
        assertNull(MatugenPalette.read(file)) // the template itself has no colours
    }

    @Test
    fun ensureTemplateWritesOnceAndSnippetPointsAtBothFiles() {
        val dir = createTempDirectory().toFile()
        MatugenPalette.ensureTemplate(dir)
        assertEquals(MatugenPalette.template(), MatugenPalette.templateFile(dir).readText())
        val snippet = MatugenPalette.configSnippet(dir)
        assertTrue(snippet.startsWith("[templates.wayfinder]"))
        assertTrue(MatugenPalette.templateFile(dir).path in snippet && MatugenPalette.paletteFile(dir).path in snippet)
    }
}
```

**Verify Phase 2:** `./gradlew :app:build` passes, including the two new tests.

| Phase | Summary | Status |
|---|---|---|
| 1 Drives | lsblk/udisksctl, sidebar entries | ☐ |
| 2 Preferences + Matugen data | `UiPrefs` (+ Settings), `MatugenPalette` (read, template, snippet), `SharedUi.uiPrefs` / `matugen` with file watcher, tests | ☐ |
| 3–10 | – | ☐ |

---

## 6. Phase 3 — Theme and motion foundation (B6, B7a, B7d, B7f, B7g)

### Step 3.1 — `ui/theme/Theme.kt`

Imports to add:

```kotlin
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material3.MotionScheme
import com.droid.wayfinder.data.MatugenPalette
import com.droid.wayfinder.data.MotionStyle
```

Replace:

```kotlin
/** Returns the static Material 3 [ColorScheme] for light or dark mode. */
fun wayfinderColorScheme(dark: Boolean): ColorScheme = if (dark) DarkScheme else LightScheme

/** The colour a window shows before its content: the native background and the startup fade share it. */
fun windowBackground(dark: Boolean): Color = wayfinderColorScheme(dark).surfaceContainerLowest
```

with:

```kotlin
/**
 * The Material 3 [ColorScheme] for light or dark mode: Wayfinder's own palette, or Matugen's colors (from the
 * wallpaper) when [matugen] is given. A role Matugen didn't write keeps the default.
 */
fun wayfinderColorScheme(dark: Boolean, matugen: MatugenPalette? = null): ColorScheme {
    val base = if (dark) DarkScheme else LightScheme
    val roles = (if (dark) matugen?.dark else matugen?.light) ?: return base
    fun role(name: String, fallback: Color): Color = roles[name]?.let { Color(it) } ?: fallback
    return base.copy(
        primary = role("primary", base.primary),
        onPrimary = role("on_primary", base.onPrimary),
        primaryContainer = role("primary_container", base.primaryContainer),
        onPrimaryContainer = role("on_primary_container", base.onPrimaryContainer),
        inversePrimary = role("inverse_primary", base.inversePrimary),
        secondary = role("secondary", base.secondary),
        onSecondary = role("on_secondary", base.onSecondary),
        secondaryContainer = role("secondary_container", base.secondaryContainer),
        onSecondaryContainer = role("on_secondary_container", base.onSecondaryContainer),
        tertiary = role("tertiary", base.tertiary),
        onTertiary = role("on_tertiary", base.onTertiary),
        tertiaryContainer = role("tertiary_container", base.tertiaryContainer),
        onTertiaryContainer = role("on_tertiary_container", base.onTertiaryContainer),
        background = role("background", base.background),
        onBackground = role("on_background", base.onBackground),
        surface = role("surface", base.surface),
        onSurface = role("on_surface", base.onSurface),
        surfaceVariant = role("surface_variant", base.surfaceVariant),
        onSurfaceVariant = role("on_surface_variant", base.onSurfaceVariant),
        surfaceTint = role("surface_tint", base.surfaceTint),
        inverseSurface = role("inverse_surface", base.inverseSurface),
        inverseOnSurface = role("inverse_on_surface", base.inverseOnSurface),
        error = role("error", base.error),
        onError = role("on_error", base.onError),
        errorContainer = role("error_container", base.errorContainer),
        onErrorContainer = role("on_error_container", base.onErrorContainer),
        outline = role("outline", base.outline),
        outlineVariant = role("outline_variant", base.outlineVariant),
        scrim = role("scrim", base.scrim),
        surfaceBright = role("surface_bright", base.surfaceBright),
        surfaceDim = role("surface_dim", base.surfaceDim),
        surfaceContainer = role("surface_container", base.surfaceContainer),
        surfaceContainerHigh = role("surface_container_high", base.surfaceContainerHigh),
        surfaceContainerHighest = role("surface_container_highest", base.surfaceContainerHighest),
        surfaceContainerLow = role("surface_container_low", base.surfaceContainerLow),
        surfaceContainerLowest = role("surface_container_lowest", base.surfaceContainerLowest),
        primaryFixed = role("primary_fixed", base.primaryFixed),
        primaryFixedDim = role("primary_fixed_dim", base.primaryFixedDim),
        onPrimaryFixed = role("on_primary_fixed", base.onPrimaryFixed),
        onPrimaryFixedVariant = role("on_primary_fixed_variant", base.onPrimaryFixedVariant),
        secondaryFixed = role("secondary_fixed", base.secondaryFixed),
        secondaryFixedDim = role("secondary_fixed_dim", base.secondaryFixedDim),
        onSecondaryFixed = role("on_secondary_fixed", base.onSecondaryFixed),
        onSecondaryFixedVariant = role("on_secondary_fixed_variant", base.onSecondaryFixedVariant),
        tertiaryFixed = role("tertiary_fixed", base.tertiaryFixed),
        tertiaryFixedDim = role("tertiary_fixed_dim", base.tertiaryFixedDim),
        onTertiaryFixed = role("on_tertiary_fixed", base.onTertiaryFixed),
        onTertiaryFixedVariant = role("on_tertiary_fixed_variant", base.onTertiaryFixedVariant),
    )
}

/** The colour a window shows before its content: the native background and the startup fade share it. */
fun windowBackground(scheme: ColorScheme): Color = scheme.surfaceContainerLowest

/**
 * Motion springs for every M3 component and for Wayfinder's own animations. Expressive is springier; Standard is the
 * Material You motion. With [animations] off, every spec snaps, so components don't animate either.
 */
fun wayfinderMotionScheme(style: MotionStyle, animations: Boolean): MotionScheme = when {
    !animations -> NoMotion
    style == MotionStyle.Expressive -> MotionScheme.expressive()
    else -> MotionScheme.standard()
}

// Every spec snaps: an animation ends in the frame it starts.
private object NoMotion : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}
```

Replace the `WayfinderTheme` function:

```kotlin
@Composable
fun WayfinderTheme(
    dark: Boolean = isSystemInDarkTheme(),
    colorScheme: ColorScheme = wayfinderColorScheme(dark),
    motionScheme: MotionScheme = MotionScheme.standard(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = colorScheme, motionScheme = motionScheme, shapes = AppShapes, typography = AppTypography) {
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onSurface,
            LocalIsDarkTheme provides dark,
            content = content,
        )
    }
}
```

The default `MotionScheme.standard()` is what `MaterialTheme` used until now, so tests behave as before. If the compiler reports `MotionScheme` or `MaterialTheme(motionScheme = …)` as experimental, add `@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)` to `wayfinderMotionScheme` and `WayfinderTheme`. The jar check (2.3) found no such annotation, so this isn't expected.

### Step 3.2 — `ui/Motion.kt` (new file)

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import com.droid.wayfinder.data.AnimationKind
import com.droid.wayfinder.data.UiPrefs
import kotlin.math.roundToInt

/** Look-and-feel preferences of every window (SharedUi.uiPrefs), provided by Main.kt. Tests get the defaults. */
val LocalUiPrefs = compositionLocalOf { UiPrefs() }

/**
 * [target], reached with the M3 fast-effects spring, so hover and selection highlights fade instead of switching
 * in one frame. Immediate when hover animations are off.
 */
@Composable
fun animatedHoverColor(target: Color): Color {
    val on = LocalUiPrefs.current.animates(AnimationKind.Hover)
    return animateColorAsState(target, if (on) MaterialTheme.motionScheme.fastEffectsSpec() else snap(), label = "hover").value
}

/**
 * Shows [progress] (0–1) of this element's width ([vertical] = false) or height, clipped and faded in step, so a new
 * tab widens into place and an expanded folder's rows grow into the tree, pushing what follows along smoothly.
 * [progress] is read only in the layout and draw phases, so animating it never recomposes.
 */
fun Modifier.revealFraction(progress: () -> Float, vertical: Boolean): Modifier = this
    .graphicsLayer {
        val p = progress().coerceIn(0f, 1f)
        alpha = p
        clip = p < 1f
    }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val p = progress().coerceIn(0f, 1f)
        val width = if (vertical) placeable.width else (placeable.width * p).roundToInt()
        val height = if (vertical) (placeable.height * p).roundToInt() else placeable.height
        layout(width, height) { placeable.placeRelative(0, 0) }
    }
```

### Step 3.3 — `ui/list/Gestures.kt`: Dolphin-like wheel scrolling

Imports to add (skip any that are already there):

```kotlin
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import kotlin.math.abs
import kotlin.math.exp
```

Append at the end of the file:

```kotlin
// ── Mouse wheel ───────────────────────────────────────────────────────────

/** One wheel "row": the height of a list row and of a sidebar item. */
private val WheelRowHeight = 48.dp

/** Time constant of the smooth wheel glide: it covers ~95 % of the distance in 3× this. */
private const val WHEEL_GLIDE_MS = 40f

/**
 * Mouse-wheel scrolling like Dolphin: each notch moves [rows] rows. Compose's Linux default moves only
 * √(viewport height) px, about 30 px in a tall list. With [smooth], the list glides there, and further notches add
 * to what is left. Ctrl+wheel (grid zoom) and Shift+wheel are left to the default handling.
 * Put it on the scrolling list's own modifier: it consumes wheel events in the Initial pass, before the list sees them.
 */
fun Modifier.wheelScroll(state: ScrollableState, rows: Int, smooth: Boolean): Modifier = composed {
    val scope = rememberCoroutineScope()
    val pending = remember { floatArrayOf(0f) }
    val glide = remember { arrayOfNulls<Job>(1) }
    pointerInput(state, rows, smooth) {
        val stepPx = WheelRowHeight.toPx() * rows
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                if (event.keyboardModifiers.isCtrlPressed || event.keyboardModifiers.isShiftPressed) continue
                val change = event.changes.firstOrNull() ?: continue
                val notches = change.scrollDelta.y
                if (notches == 0f || change.isConsumed) continue
                // A mouse wheel reports whole notches. A fraction comes from a touchpad or a high-resolution wheel,
                // which sends many small steps: rows per step would race, so Compose's own handling keeps those.
                if (notches % 1f != 0f) continue
                event.changes.forEach { it.consume() }
                if (!smooth) {
                    scope.launch { state.scrollBy(notches * stepPx) }
                    continue
                }
                pending[0] += notches * stepPx
                if (glide[0]?.isActive == true) continue
                glide[0] = scope.launch {
                    try {
                        state.scroll {
                            var last = withFrameNanos { it }
                            while (abs(pending[0]) > 0.5f) {
                                val now = withFrameNanos { it }
                                val step = pending[0] * (1f - exp(-(now - last) / 1_000_000f / WHEEL_GLIDE_MS))
                                last = now
                                val moved = scrollBy(step)
                                // At the top or the bottom: drop what is left.
                                pending[0] = if (abs(moved) < abs(step) - 0.5f) 0f else pending[0] - step
                            }
                        }
                    } finally {
                        pending[0] = 0f
                    }
                }
            }
        }
    }
}
```

Notes:
- Inside `state.scroll { … }`, `scrollBy` is the `ScrollScope` member; outside it, `state.scrollBy` is the imported extension.
- Direction is verified in the source: the rubber-band code in `Gestures.kt` (`val stepPx = dy * 64.dp.toPx()` → `scrollByProvider(stepPx)` → `gridState.scrollBy`) already turns a positive `scrollDelta.y` into a positive `scrollBy`, which scrolls down. Don't negate it.
- Rubber-band selection consumes wheel events while it drags (Initial pass, on a parent), and `wheelScroll` skips consumed events, so auto-scroll during a drag still works as today.
- Gestures.kt already imports `composed`, `remember`, `rememberCoroutineScope`, `withFrameNanos`, `Job`, `launch`, `PointerEventPass`, `PointerEventType`, `isCtrlPressed`, `isShiftPressed`, `pointerInput` and `dp`; only the four imports above are new. `glide[0]?.isActive` is `Job.isActive`, not the imported `CoroutineScope.isActive`.

### Step 3.4 — `Main.kt`

Imports to add:

```kotlin
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import com.droid.wayfinder.data.AnimationKind
import com.droid.wayfinder.ui.LocalUiPrefs
import com.droid.wayfinder.ui.theme.wayfinderColorScheme
import com.droid.wayfinder.ui.theme.wayfinderMotionScheme
```

In `main()`, replace:

```kotlin
    setNativeBackground(isDark(SharedUi.theme.value, prefs.dark))
```

with:

```kotlin
    // SharedUi.init() above already read the Matugen palette, so the first native colour is the final one.
    setNativeBackground(wayfinderColorScheme(isDark(SharedUi.theme.value, prefs.dark), SharedUi.matugen.value))
```

In `WayfinderWindow`, replace from `        val mode by SharedUi.theme.collectAsState()` through `                val overlay = windowBackground(dark)` with:

```kotlin
        val mode by SharedUi.theme.collectAsState()
        val uiPrefs by SharedUi.uiPrefs.collectAsState()
        val matugen by SharedUi.matugen.collectAsState()
        val dark = isDark(mode, prefs.dark)
        val scheme = remember(dark, matugen) { wayfinderColorScheme(dark, matugen) }
        CompositionLocalProvider(
            LocalBackDispatcher provides back,
            LocalWindowOpener provides openWindow,
            LocalWindowCloser provides onClose,
            LocalFileDragOut provides { paths -> FileDragOut.start(window.rootPane, paths) },
            LocalUiPrefs provides uiPrefs,
        ) {
            WayfinderTheme(dark, scheme, wayfinderMotionScheme(uiPrefs.motionStyle, uiPrefs.animations)) {
                SideEffect { setNativeBackground(scheme) }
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
```

Everything after it (the `Box(... drawWithContent ...)` and the closing braces) stays as it is, except the `AppRoot` call. Replace:

```kotlin
                ) { AppRoot(vm) }
```

with:

```kotlin
                ) {
                    // "Click ripples" (or Animations) off: no M3 button draws a ripple either. Inside the theme, so
                    // MaterialTheme can't override it.
                    CompositionLocalProvider(
                        LocalRippleConfiguration provides if (uiPrefs.animates(AnimationKind.Ripple)) RippleConfiguration() else null,
                    ) { AppRoot(vm) }
                }
```

`RippleConfiguration()` is the default value of `LocalRippleConfiguration`, so ripples look the same as before when they're on. Neither name needs an opt-in in material3-desktop 1.13.0 (checked in the jar).

Replace `setNativeBackground`:

```kotlin
private fun setNativeBackground(scheme: ColorScheme) {
    UIManager.put("control", java.awt.Color(windowBackground(scheme).toArgb()))
}
```

Keep its KDoc. The variable is named `uiPrefs`, not `ui`, so it is never confused with the `com.droid.wayfinder.ui` package.

### Step 3.5 — `test/.../ui/MatugenSchemeTest.kt` (new file)

```kotlin
// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.graphics.Color
import com.droid.wayfinder.data.MatugenPalette
import com.droid.wayfinder.ui.theme.wayfinderColorScheme
import com.droid.wayfinder.ui.theme.windowBackground
import org.junit.Assert.assertEquals
import org.junit.Test

class MatugenSchemeTest {
    // A different colour for every role, so a role mapped to the wrong field is caught.
    private val roles = MatugenPalette.ROLES.mapIndexed { i, role -> role to (0xFF000000L or (i + 1).toLong()) }.toMap()

    @Test
    fun matugenRolesReplaceTheDefaults() {
        val scheme = wayfinderColorScheme(dark = true, matugen = MatugenPalette(light = roles, dark = roles))
        assertEquals(Color(roles.getValue("primary")), scheme.primary)
        assertEquals(Color(roles.getValue("on_surface_variant")), scheme.onSurfaceVariant)
        assertEquals(Color(roles.getValue("surface_container_lowest")), scheme.surfaceContainerLowest)
        assertEquals(Color(roles.getValue("on_tertiary_fixed_variant")), scheme.onTertiaryFixedVariant)
        assertEquals(scheme.surfaceContainerLowest, windowBackground(scheme))
    }

    @Test
    fun missingRoleKeepsTheDefault() {
        val partial = roles - "primary"
        val scheme = wayfinderColorScheme(dark = false, matugen = MatugenPalette(light = partial, dark = partial))
        assertEquals(wayfinderColorScheme(dark = false).primary, scheme.primary)
    }
}
```

**Verify Phase 3:** `./gradlew :app:build` passes. Run the app (`./gradlew :app:run`): it looks and starts exactly as before (Matugen is off and nothing uses the new helpers yet).

| Phase | Summary | Status |
|---|---|---|
| 1 Drives | – | ☐ |
| 2 Preferences + Matugen data | – | ☐ |
| 3 Theme + motion foundation | Matugen colour scheme, motion scheme switch with "no motion", native background from the active scheme, `LocalUiPrefs`, `animatedHoverColor`, `revealFraction`, `wheelScroll` | ☐ |
| 4–10 | – | ☐ |

---

## 7. Phase 4 — Settings UI (B6, B7d, B7f)

All in [SettingsDialog.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/SettingsDialog.kt). `LocalUiPrefs` and `SharedUi` are in the same package.

Imports to add:

```kotlin
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import com.droid.wayfinder.data.AnimationKind
import com.droid.wayfinder.data.MatugenPalette
import com.droid.wayfinder.data.MotionStyle
import com.droid.wayfinder.data.UiPrefs
```

(`clickable`, `clip`, `rememberSaveable`, `FilterChip`, `FlowRow`, `Slider`, `OutlinedButton`, `Surface` and `roundToInt` are already imported.)

### Step 4.1 — Colors card (Appearance)

In `AppearanceSettingsContent`, after `val btnMod = …`, add:

```kotlin
    val uiPrefs = LocalUiPrefs.current
    val matugen by SharedUi.matugen.collectAsState()
```

Right after the closing `}` of the "Theme" `SettingsCard` (the one with the `ThemeMode.entries.forEach` chips), add:

```kotlin
    // COLORS
    SettingsCard(
        title = "Colors",
        subtitle = "Default uses Wayfinder's own palette. System colors follow your wallpaper through Matugen.",
    ) {
        SettingsToggleRow(
            title = "Use system colors (Matugen)",
            subtitle = when {
                !uiPrefs.matugenColors -> "Off: Wayfinder's default colors."
                matugen != null -> "On: colors change when Matugen regenerates them."
                else -> "Matugen colors not found yet: follow the two steps below."
            },
            checked = uiPrefs.matugenColors,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(matugenColors = on) } },
        )
        if (uiPrefs.matugenColors && matugen == null) {
            val snippet = remember { MatugenPalette.configSnippet() }
            Text("1. Add this to ~/.config/matugen/config.toml:", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Surface(shape = RoundedCornerShape(8.dp), color = cs.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
                Text(
                    snippet,
                    Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = cs.onSurface,
                )
            }
            Text("2. Run Matugen again, or change your wallpaper.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            OutlinedButton(onClick = { vm.copyValue(snippet, "Matugen setup") }, modifier = btnMod) { Text("Copy setup") }
        }
    }
```

`vm.copyValue` already exists and shows the "… copied" toast.

### Step 4.2 — Motion style and Animations cards (Appearance)

At the end of `AppearanceSettingsContent` (after the "Status bars" card), add:

```kotlin
    // MOTION STYLE
    SettingsCard(
        title = "Motion style",
        subtitle = "Expressive is springier, with a little overshoot. Standard is the calmer Material You motion.",
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MotionStyle.entries.forEach { style ->
                FilterChip(
                    selected = uiPrefs.motionStyle == style,
                    onClick = { SharedUi.updateUiPrefs { it.copy(motionStyle = style) } },
                    modifier = btnMod,
                    enabled = uiPrefs.animations,
                    label = { Text(style.label) },
                )
            }
        }
    }

    // ANIMATIONS
    var showAnimationKinds by rememberSaveable { mutableStateOf(false) }
    SettingsCard(title = "Animations") {
        SettingsToggleRow(
            title = "Animations",
            subtitle = "Turn off for a faster interface without motion.",
            checked = uiPrefs.animations,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(animations = on) } },
        )
        if (uiPrefs.animations) {
            // EXPANDING TILE: CHOOSE ANIMATIONS
            val chevronTurn by animateFloatAsState(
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
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.graphicsLayer { rotationZ = chevronTurn })
            }
            AnimatedVisibility(
                visible = showAnimationKinds,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                Column {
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
```

If `Role`, `Row`, `Column`, `heightIn`, `Alignment`, `Icon`, `Icons` or `mutableStateOf` are not yet imported in this file, add them. (`Icons.Outlined.KeyboardArrowDown` is already imported.)

### Step 4.3 — Mouse wheel card (Files & view)

In `FilesAndViewSettingsContent`, after the closing `}` of the "Browsing" card, add:

```kotlin
    // MOUSE WHEEL
    val uiPrefs = LocalUiPrefs.current
    SettingsCard(
        title = "Mouse wheel (${uiPrefs.wheelRows} rows per notch)",
        subtitle = "How far one wheel notch scrolls lists and the sidebar. Dolphin and KDE use 3.",
    ) {
        Slider(
            value = uiPrefs.wheelRows.toFloat(),
            onValueChange = { v -> SharedUi.updateUiPrefs { it.copy(wheelRows = v.roundToInt()) } },
            valueRange = UiPrefs.WHEEL_ROWS.first.toFloat()..UiPrefs.WHEEL_ROWS.last.toFloat(),
            steps = UiPrefs.WHEEL_ROWS.last - UiPrefs.WHEEL_ROWS.first - 1,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "Mouse wheel rows per notch" },
        )
        OutlinedButton(
            onClick = { SharedUi.updateUiPrefs { it.copy(wheelRows = UiPrefs.DEFAULT_WHEEL_ROWS) } },
            modifier = btnMod,
            enabled = uiPrefs.wheelRows != UiPrefs.DEFAULT_WHEEL_ROWS,
        ) {
            Text("Reset (3, like Dolphin)")
        }
    }
```

**Verify Phase 4:** build passes. In the running app: Settings → Appearance shows Colors, Motion style and Animations; the tile expands and collapses with an animation, and the switches persist after a restart (`~/.config/wayfinder/settings.json` gets the keys `matugenColors`, `motionStyle`, `animations`, `animationsOff`, `wheelRows`). Settings → Files & view shows Mouse wheel. Turning on "Use system colors" with no Matugen output shows the two steps and the snippet, and writes `~/.config/wayfinder/matugen-template.json`.

| Phase | Summary | Status |
|---|---|---|
| 1–3 | – | ☐ |
| 4 Settings UI | Colors (Matugen toggle + setup), Motion style, Animations (master + expanding per-kind list), Mouse wheel | ☐ |
| 5–10 | – | ☐ |

---

## 8. Phase 5 — Toolbar: sort icon and view button (B3, B4)

All in [Toolbar.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/Toolbar.kt).

Imports: add

```kotlin
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material3.FilledIconButton
```

Remove `import androidx.compose.material.icons.outlined.SwapVert`; Step 5.1 removes its only use.

### Step 5.1 — Sort icon

In `SortButton`, replace:

```kotlin
                Icon(Icons.Outlined.SwapVert, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
```

with:

```kotlin
                Icon(Icons.AutoMirrored.Outlined.Sort, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
```

### Step 5.2 — Shared view-mode options

Add above `private fun ViewToggle(`:

```kotlin
// The four view modes, for the segmented toggle (wide windows) and the single view button (narrow windows).
@Composable
private fun viewModeOptions(): List<ViewToggleOption> = listOf(
    ViewToggleOption(ViewMode.Details, Icons.AutoMirrored.Outlined.ViewList, stringResource(R.string.tooltip_details_view), stringResource(R.string.action_details_view)),
    ViewToggleOption(ViewMode.List, Icons.Outlined.ViewHeadline, stringResource(R.string.action_list_view), stringResource(R.string.action_list_view)),
    ViewToggleOption(ViewMode.Grid, Icons.Outlined.GridView, stringResource(R.string.tooltip_grid_view), stringResource(R.string.action_grid_view)),
    ViewToggleOption(ViewMode.Columns, Icons.Outlined.ViewColumn, stringResource(R.string.tooltip_columns_view), stringResource(R.string.action_columns_view)),
)
```

In `ViewToggle`, replace the `listOf(` … `).forEach { opt ->` block (the four `ViewToggleOption(...)` lines) with `viewModeOptions().forEach { opt ->`.

### Step 5.3 — `ViewModeButton` (new, below `ViewToggle`)

```kotlin
// Narrow windows: one filled button showing the current view; it opens a menu with all four.
@Composable
private fun ViewModeButton(vm: BrowserViewModel, mode: ViewMode) {
    var open by remember { mutableStateOf(false) }
    val options = viewModeOptions()
    val current = options.first { it.mode == mode }
    Box {
        ActionTooltip(current.tooltip) {
            FilledIconButton(
                onClick = { open = true },
                modifier = Modifier.focusRing(RoundedCornerShape(12.dp)),
                shape = RoundedCornerShape(12.dp),
            ) { Icon(current.icon, current.contentDesc, Modifier.size(20.dp)) }
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { opt ->
                DropdownMenuItem(
                    { Text(opt.contentDesc) },
                    { open = false; vm.setViewMode(opt.mode) },
                    leadingIcon = { Icon(opt.icon, null, Modifier.size(20.dp)) },
                    trailingIcon = { if (opt.mode == mode) Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) },
                )
            }
        }
    }
}
```

`FilledIconButton` keeps a 48 dp touch target around its 40 dp container, like the existing buttons. Dual pane stays in the ⋮ menu (it is already there).

### Step 5.4 — Use it in the toolbar row

In `Toolbar`, replace:

```kotlin
                if (wide > 960.dp) {
                    if (selectionActions.showToolbarActions) SelectionActions(vm, selectionActions)
                    else ViewToggle(vm, tab.viewMode, s.dualPane)
                }
                if (wide > 760.dp) SortButton(vm, s)
                OverflowMenu(
                    vm = vm,
                    s = s,
                    showViewItems = wide <= 960.dp || selectionActions.showToolbarActions,
```

with:

```kotlin
                if (wide > 960.dp) {
                    if (selectionActions.showToolbarActions) SelectionActions(vm, selectionActions)
                    else ViewToggle(vm, tab.viewMode, s.dualPane)
                } else {
                    ViewModeButton(vm, tab.viewMode)
                }
                if (wide > 760.dp) SortButton(vm, s)
                OverflowMenu(
                    vm = vm,
                    s = s,
                    showViewItems = wide > 960.dp && selectionActions.showToolbarActions,
```

The two compact branches (address editing and expanded search) keep `showViewItems = true`, because the view button isn't shown there.

**Verify Phase 5:** build passes. At about 840 px window width (the second reference image) the toolbar shows … Search, [view button], Sort, ⋮; the view button opens the four modes. Above 960 dp the segmented toggle is back. The Sort button shows the three-line icon.

| Phase | Summary | Status |
|---|---|---|
| 1–4 | – | ☐ |
| 5 Toolbar | Sort icon; `ViewModeButton` below 960 dp; ⋮ shows view items only when selection actions take the toggle's place | ☐ |
| 6–10 | – | ☐ |

---

## 9. Phase 6 — Context menu: style and open animation (B1, B5, B7a)

All in [ContextMenus.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/list/ContextMenus.kt).

Imports to add:

```kotlin
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import com.droid.wayfinder.data.AnimationKind
```

### Step 6.1 — Rows (`ContextMenuItemRow`)

| Find | Replace with |
|---|---|
| `            .heightIn(min = 44.dp)` | `            .heightIn(min = 40.dp)` |
| `            .background(rowBg)` | `            .background(animatedHoverColor(rowBg))` |
| `            .padding(horizontal = 18.dp),` (the last modifier of the row) | `            .padding(horizontal = 16.dp),` |
| `            style = MaterialTheme.typography.bodyMedium,` (the label `Text`) | `            style = MaterialTheme.typography.bodyLarge,` |
| `Text(entry.shortcut, style = MaterialTheme.typography.bodySmall, color = subColor, maxLines = 1, softWrap = false)` | `Text(entry.shortcut, style = MaterialTheme.typography.bodyMedium, color = subColor, maxLines = 1, softWrap = false)` |

### Step 6.2 — Card, dividers and animation state (`MenuHost`)

**(a)** After `    val scope = rememberCoroutineScope()` in `MenuHost`, add:

```kotlin
    // OPEN ANIMATION: the card grows from the click point and fades in (M3 menu motion).
    val animateMenus = LocalUiPrefs.current.animates(AnimationKind.Menus)
    val motion = MaterialTheme.motionScheme
    val menuScale = remember(at) { Animatable(if (animateMenus) 0.8f else 1f) }
    val menuAlpha = remember(at) { Animatable(if (animateMenus) 0f else 1f) }
    // Pivot of the grow, as fractions of the card. The Layout below sets it where it places the card.
    val menuOrigin = remember(at) { floatArrayOf(0f, 0f) }
    LaunchedEffect(at) {
        launch { menuScale.animateTo(1f, motion.fastSpatialSpec()) }
        menuAlpha.animateTo(1f, motion.fastEffectsSpec())
    }
```

**(b)** Replace `        val menuShape = RoundedCornerShape(16.dp)` with `        val menuShape = MaterialTheme.shapes.medium` (14 dp, as in the reference).

**(c)** Dividers. The line `MenuEntry.Divider -> HorizontalDivider(Modifier.padding(horizontal = 18.dp, vertical = 8.dp))` appears **twice** (main card and submenu). Replace **both** with:

```kotlin
MenuEntry.Divider -> HorizontalDivider(Modifier.padding(vertical = 4.dp), color = cs.outlineVariant)
```

**(d)** The two `Column`s inside the cards end with `.padding(vertical = 8.dp),`. Change **both** to `.padding(vertical = 4.dp),`.

**(e)** The main card. Replace:

```kotlin
                // 1: Primary context menu card (dynamically bounded to available window height by Layout).
                Surface(
                    shape = menuShape,
                    color = cs.surfaceContainer,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                ) {
```

with:

```kotlin
                // 1: Primary context menu card (dynamically bounded to available window height by Layout).
                Surface(
                    modifier = Modifier.graphicsLayer {
                        scaleX = menuScale.value
                        scaleY = menuScale.value
                        alpha = menuAlpha.value
                        transformOrigin = TransformOrigin(menuOrigin[0], menuOrigin[1])
                    },
                    shape = menuShape,
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                ) {
```

**(f)** The submenu card. Right after `                if (activeSubmenuItems.isNotEmpty()) {` add:

```kotlin
                    val subAlpha = remember(activeSubmenuIndex) { Animatable(if (animateMenus) 0f else 1f) }
                    LaunchedEffect(activeSubmenuIndex) { subAlpha.animateTo(1f, motion.fastEffectsSpec()) }
```

and in that `Surface`, change `                        modifier = Modifier\n                            .testTag(CONTEXT_SUBMENU_CARD_TAG)` to begin with the fade, and add the border:

```kotlin
                        modifier = Modifier
                            .graphicsLayer { alpha = subAlpha.value }
                            .testTag(CONTEXT_SUBMENU_CARD_TAG)
```

```kotlin
                        shape = menuShape,
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        tonalElevation = 4.dp,
                        shadowElevation = 8.dp,
```

**(g)** Pivot. In the `Layout`'s measure block, right after `            val parentY = at.y.roundToInt().coerceIn(marginPx, maxParentY)`, add:

```kotlin
            // Grow from the click point, wherever the card had to move to fit in the window.
            menuOrigin[0] = ((at.x - parentX) / parent.width.coerceAtLeast(1)).coerceIn(0f, 1f)
            menuOrigin[1] = ((at.y - parentY) / parent.height.coerceAtLeast(1)).coerceIn(0f, 1f)
```

This sets a plain array during layout. The `graphicsLayer` block runs when the card is placed, later in the same frame, so the first frame already uses the right pivot, and no extra recomposition happens.

**Verify Phase 6:** build passes. Right-click a file: the menu grows from the pointer in about 150 ms, has a 1 dp outline, full-width dividers, 16 sp labels and 40 dp rows. Near the bottom-right corner it grows from its bottom-right. Hover highlights fade. Keyboard navigation (↑ ↓ → ← Enter Esc) still works. With Animations → Menus off, it appears at once.

| Phase | Summary | Status |
|---|---|---|
| 1–5 | – | ☐ |
| 6 Context menu | 14 dp card with outline, full-width dividers, 40 dp rows, bodyLarge labels; grow + fade from the click point; submenu fade; hover fade | ☐ |
| 7–10 | – | ☐ |

---

## 10. Phase 7 — Tabs: Chrome shape, divider, open animation (B2, B7a)

All in [TitleBar.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/TitleBar.kt).

Imports to add:

```kotlin
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import com.droid.wayfinder.data.AnimationKind
```

### Step 7.1 — Constants

After `private val TabTopGap = 6.dp`, add:

```kotlin
/** How far the active tab's bottom corners flare out into the toolbar, as in Chrome. */
private val TabFlare = 8.dp

/** Radius of the active tab's top corners. */
private val TabCorner = 12.dp

/** Width of the divider before the new-tab button, with its padding. */
private val TabDividerSlot = 9.dp
```

### Step 7.2 — `TitleBar`

**(a)** In the outer `Row`, delete the line `            .padding(start = 8.dp),` and put the comma on the line before it, so the chain ends `.background(cs.surfaceContainerHighest),`. The strip's new `TabFlare` padding (c) gives the same 8 dp inset, and the first tab's left flare isn't clipped.

**(b)** Replace:

```kotlin
            val tabW = ((maxWidth - addBtn - 4.dp) / s.tabs.size.coerceAtLeast(1)).coerceIn(76.dp, 220.dp)
```

with:

```kotlin
            val tabW = ((maxWidth - addBtn - TabDividerSlot - TabFlare * 2 - 4.dp) / s.tabs.size.coerceAtLeast(1)).coerceIn(76.dp, 220.dp)
            // Tabs restored at startup appear at once; tabs opened later widen into place.
            val initialTabIds = remember { s.tabs.mapTo(HashSet()) { it.id } }
```

**(c)** In the scrolling tab `Row`, replace:

```kotlin
                        .horizontalScroll(scrollState)
                        .onGloballyPositioned { coords ->
                            stripContentOriginInRoot = coords.positionInRoot()
                        },
```

with the following. The padding goes **before** `onGloballyPositioned`, so the drag maths still measures from the first tab.

```kotlin
                        .horizontalScroll(scrollState)
                        // Room for the active tab's flares at both ends; scrolls with the tabs.
                        .padding(horizontal = TabFlare)
                        .onGloballyPositioned { coords ->
                            stripContentOriginInRoot = coords.positionInRoot()
                        },
```

**(d)** In the `TabItem(` call, add `animateIn = tab.id !in initialTabIds,` after `isBeingDraggedInStrip = activeDragTabId == tab.id,`.

**(e)** Divider. Right before `                val addHover = remember { MutableInteractionSource() }`, add:

```kotlin
                // DIVIDER BEFORE THE NEW-TAB BUTTON
                Box(
                    Modifier
                        .align(Alignment.CenterVertically)
                        .offset(y = TabTopGap / 2)
                        .padding(horizontal = 4.dp)
                        .width(1.dp)
                        .height(20.dp)
                        .background(cs.outlineVariant),
                )
```

**(f)** In the + button, replace `.background(if (addHovered) cs.onSurface.copy(alpha = 0.12f) else Color.Transparent),` with:

```kotlin
                                .background(animatedHoverColor(if (addHovered) cs.onSurface.copy(alpha = 0.12f) else Color.Transparent)),
```

### Step 7.3 — `TabItem`

**(a)** Add the parameter `animateIn: Boolean = false,` after `isBeingDraggedInStrip: Boolean = false,`.

**(b)** Replace the `bg` block:

```kotlin
    val bg = when {
        dropHover -> cs.primaryContainer
        selected || isBeingDraggedInStrip -> cs.surfaceContainerLow
        hovered -> cs.onSurface.copy(alpha = 0.08f)
        else -> Color.Transparent
    }
```

with:

```kotlin
    // The active tab is drawn with Chrome's outline (chromeTabPath); other tabs show a pill on hover or drop.
    val activeLook = (selected || isBeingDraggedInStrip) && !dropHover
    val activeColor = cs.surfaceContainerLow
    val pillColor = animatedHoverColor(
        when {
            dropHover -> cs.primaryContainer
            hovered && !selected && !isBeingDraggedInStrip -> cs.onSurface.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
    )
```

**(c)** After the `val shape = RoundedCornerShape(…)` block, add:

```kotlin
    // OPEN ANIMATION: a new tab widens from nothing, as in Chrome, pushing the tabs after it along.
    val animateTabs = LocalUiPrefs.current.animates(AnimationKind.Tabs)
    val tabSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val appear = remember(tab.id) { Animatable(if (animateIn && animateTabs) 0f else 1f) }
    LaunchedEffect(tab.id) { appear.animateTo(1f, tabSpec) }
```

**(d)** The outer `Box` of the tab: replace

```kotlin
        Modifier
            .width(width)
            .heightIn(min = 48.dp)
```

with:

```kotlin
        Modifier
            .revealFraction({ appear.value }, vertical = false)
            .width(width)
            .heightIn(min = 48.dp)
```

(The drag's own `graphicsLayer { translationX = … }` further down stays. `revealFraction` clips only while `appear < 1`, so a dragged tab is never clipped.)

**(e)** The tab background `Box` (the first child, ending `.clip(shape)\n                .background(bg),`). Replace

```kotlin
                .clip(shape)
                .background(bg),
        )
```

with:

```kotlin
                .then(
                    if (activeLook) {
                        Modifier.drawBehind { drawPath(chromeTabPath(size, TabFlare.toPx(), TabCorner.toPx()), activeColor) }
                    } else {
                        Modifier.clip(shape).background(pillColor)
                    },
                ),
        )
```

**(f)** Close button: replace `.background(if (closeHovered) cs.onSurface.copy(alpha = 0.14f) else Color.Transparent),` with:

```kotlin
                                .background(animatedHoverColor(if (closeHovered) cs.onSurface.copy(alpha = 0.14f) else Color.Transparent)),
```

**(g)** Layering. The active tab's flares reach 8 dp into its neighbours, and the right-hand neighbour is drawn later, so its hover pill would cover the flare. Draw the active tab above its neighbours. Replace:

```kotlin
            .zIndex(if (isBeingDraggedInStrip) 10f else if (slideAnim.isRunning) 2f else 0f)
```

with:

```kotlin
            .zIndex(if (isBeingDraggedInStrip) 10f else if (slideAnim.isRunning) 2f else if (selected) 1f else 0f)
```

This changes only draw order. Pointer hit-testing uses each tab's own bounds, which the flares are outside, so clicks and drags behave as before.

**(h)** Known and accepted: while a new tab widens (~150 ms), `revealFraction` clips it, so its flares appear when the animation ends. Unclipped, the flares would be drawn outside a tab that is still narrower than its content.

### Step 7.4 — `chromeTabPath` (end of the file)

```kotlin
/**
 * The active tab's outline, as in Chrome: rounded top corners, and bottom corners that flare out into the toolbar
 * below. The tab body spans 0..width; the flares reach [flare] beyond each side, so the neighbours keep their width.
 * Needs size.height ≥ top + flare (34 dp ≥ 20 dp).
 */
private fun chromeTabPath(size: Size, flare: Float, top: Float): Path = Path().apply {
    val w = size.width
    val h = size.height
    moveTo(-flare, h)
    // Left flare: quarter circle centred at (-flare, h - flare), from its bottom to its right.
    arcTo(Rect(-2 * flare, h - 2 * flare, 0f, h), 90f, -90f, false)
    lineTo(0f, top)
    arcTo(Rect(0f, 0f, 2 * top, 2 * top), 180f, 90f, false)
    lineTo(w - top, 0f)
    arcTo(Rect(w - 2 * top, 0f, w, 2 * top), 270f, 90f, false)
    lineTo(w, h - flare)
    // Right flare: quarter circle centred at (w + flare, h - flare), from its left to its bottom.
    arcTo(Rect(w, h - 2 * flare, w + 2 * flare, h), 180f, -90f, false)
    close()
}
```

`Rect` is already imported (`androidx.compose.ui.geometry.Rect`).

**Verify Phase 7:** build passes. The active tab merges into the toolbar with curved flares at both bottom corners. Inactive tabs have no background, and a pill that fades in on hover. A 1 dp divider sits before "+". Ctrl+T: the new tab widens from 0 in about 200 ms while "+" slides right. Restored tabs at startup don't animate. Dragging tabs still reorders them (the existing spring stays). With Animations → Tabs off, new tabs appear at once.

| Phase | Summary | Status |
|---|---|---|
| 1–6 | – | ☐ |
| 7 Tabs | Chrome flare outline for the active tab, hover pill fade, divider before "+", new tab widens into place | ☐ |
| 8–10 | – | ☐ |

---

## 11. Phase 8 — Sidebar: hover fade, ripple, tree grow, wheel (B7a, B7b, B7d, B7e)

All in [Sidebar.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/chrome/Sidebar.kt).

Imports to add:

```kotlin
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import com.droid.wayfinder.data.AnimationKind
```

Remove `import androidx.compose.material.icons.outlined.ExpandMore`; Step 8.4 removes its only use.

### Step 8.1 — Which tree rows are new

After `private data class TreeRowData(…)`, add:

```kotlin
/** Rows added longer ago than this only scrolled into view: they appear without growing. */
private const val TREE_REVEAL_WINDOW_NANOS = 400_000_000L

/** How long an expand click waits for the folder's subfolders (a network folder can take seconds to list). */
private const val TREE_EXPAND_WAIT_NANOS = 5_000_000_000L

/**
 * Tree rows that appeared because the user expanded a folder, so they can grow into place. Rows that Wayfinder
 * adds by itself (opening the tree to the current folder at startup, on navigation, or with Locate) don't grow.
 */
private class TreeReveal {
    private var known: Set<String>? = null
    private var added: Set<String> = emptySet()
    private var addedAtNanos = 0L
    private var expandedAtNanos: Long? = null

    /** The user expanded a folder: the rows the next tree change adds are its subfolders. */
    fun expandClicked() {
        expandedAtNanos = System.nanoTime()
    }

    fun update(keys: Set<String>) {
        val previous = known
        known = keys
        if (previous == null) return // the first composition shows the tree as it is
        val fresh = keys - previous
        if (fresh.isEmpty()) return
        val clicked = expandedAtNanos
        expandedAtNanos = null
        if (clicked != null && System.nanoTime() - clicked < TREE_EXPAND_WAIT_NANOS) {
            added = fresh
            addedAtNanos = System.nanoTime()
        }
    }

    fun shouldReveal(key: String) = key in added && System.nanoTime() - addedAtNanos < TREE_REVEAL_WINDOW_NANOS
}

private fun TreeRowData.revealKey() = "$depth:$path"
```

### Step 8.2 — `Sidebar`

**(a)** After the `val network = remember(…) { … }` block, add:

```kotlin
    val uiPrefs = LocalUiPrefs.current
    val treeRevealState = remember { TreeReveal() }
    remember(locations, oneDriveRows, dropboxRows, mountRows, network) {
        treeRevealState.update(listOf(locations, oneDriveRows, dropboxRows, mountRows, network).flatten().mapTo(HashSet()) { it.revealKey() })
    }
    // Null when "Folder tree" is off: TreeItem then never grows rows.
    val treeReveal = treeRevealState.takeIf { uiPrefs.animates(AnimationKind.TreeExpand) }
```

`update` runs during composition, before the `LazyColumn` composes its items (that happens later, in the layout phase), so a new row sees the change that added it.

**(b)** The sidebar list. Replace

```kotlin
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), listState, verticalArrangement = Arrangement.spacedBy(1.dp)) {
```

with:

```kotlin
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 8.dp)
                .wheelScroll(listState, uiPrefs.wheelRows, uiPrefs.animates(AnimationKind.SmoothScroll)),
            listState,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
```

**(c)** Pass `treeReveal` to the five `TreeItem` calls:

| Find | Replace with |
|---|---|
| `items(locations, key = { "loc${it.depth}:${it.path}" }) { r -> TreeItem(vm, s, r, treePath, menu) }` | `items(locations, key = { "loc${it.depth}:${it.path}" }) { r -> TreeItem(vm, s, r, treePath, menu, treeReveal = treeReveal) }` |
| `                    TreeItem(vm, s, r, activePath, menu)` inside `items(oneDriveRows, …)` | `                    TreeItem(vm, s, r, activePath, menu, treeReveal = treeReveal)` |
| the same line inside `items(dropboxRows, …)` | the same replacement |
| `TreeItem(vm, s, r, activePath, menu, mount = if (r.depth == 0) s.mounts.firstOrNull { it.path == r.path } else null)` | `TreeItem(vm, s, r, activePath, menu, mount = if (r.depth == 0) s.mounts.firstOrNull { it.path == r.path } else null, treeReveal = treeReveal)` |
| `items(network, key = { "net${it.path}" }) { r -> TreeItem(vm, s, r, activePath, menu) }` | `items(network, key = { "net${it.path}" }) { r -> TreeItem(vm, s, r, activePath, menu, treeReveal = treeReveal) }` |

The OneDrive and Dropbox lines are identical text, so replace them one at a time by their surrounding `items(…)` call (lines ~328 and ~363).

### Step 8.3 — `TreeItem`

Change the signature to:

```kotlin
private fun TreeItem(vm: BrowserViewModel, s: AppState, r: TreeRowData, activePath: String, menu: MenuController, mount: Mount? = null, treeReveal: TreeReveal? = null) {
```

Right before `    SidebarItem(` in `TreeItem`, add:

```kotlin
    // TREE EXPAND: rows of a folder the user just expanded grow into place, pushing the rows below down smoothly.
    val growSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val grow = remember { Animatable(if (treeReveal?.shouldReveal(r.revealKey()) == true) 0f else 1f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, growSpec) }
```

In that `SidebarItem(` call, replace `onToggle = { vm.toggleTree(r.path) },` with:

```kotlin
onToggle = {
            if (!r.expanded) treeReveal?.expandClicked()
            vm.toggleTree(r.path)
        },
```

(The chevron click and the → key both call `onToggle`, so both animate. Collapsing doesn't arm it.)

Add this as the **last** argument of that `SidebarItem(` call (after the `onSecondary = { … },` block):

```kotlin
        modifier = Modifier.revealFraction({ grow.value }, vertical = true),
```

### Step 8.4 — `SidebarItem`

**(a)** Add the parameter `modifier: Modifier = Modifier,` as the **last** parameter (after `onSecondary: …`). It's last so the positional calls such as `SidebarItem("Connect to Server…", Icons.Outlined.Add, 0, false, null, null, onClick = …)` still compile.

**(b)** Replace the `bg` block:

```kotlin
    val bg = when {
        dropHover -> cs.primaryContainer
        selected -> cs.secondaryContainer
        hovered -> cs.onSurface.copy(alpha = 0.07f)
        else -> Color.Transparent
    }
```

with:

```kotlin
    val bg = animatedHoverColor(
        when {
            dropHover -> cs.primaryContainer
            selected -> cs.secondaryContainer
            hovered -> cs.onSurface.copy(alpha = 0.07f)
            else -> Color.Transparent
        },
    )
    // RIPPLE: the M3 press ripple. mouseGestures handles the click itself; this only watches the primary button.
    val ripples = LocalUiPrefs.current.animates(AnimationKind.Ripple)
    val press = remember { MutableInteractionSource() }
```

**(c)** Replace `        Modifier.fillMaxWidth().heightIn(min = itemHeight)` (the start of the `Row` modifier) with `        modifier.fillMaxWidth().heightIn(min = itemHeight)`.

**(d)** Replace:

```kotlin
            .clip(shape).background(bg)
            .hoverable(hover)
            .dropTarget(dropPath)
```

with:

```kotlin
            .clip(shape).background(bg)
            .then(
                if (ripples) {
                    Modifier
                        .indication(press, ripple())
                        .pointerInput(press) {
                            awaitEachGesture {
                                // Initial pass: see the press before mouseGestures consumes it. Never consumes anything.
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                // Left button only: right-click opens the menu and middle-click a tab, without a ripple.
                                if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                                val pressed = PressInteraction.Press(down.position)
                                press.tryEmit(pressed)
                                val up = waitForUpOrCancellation(PointerEventPass.Initial)
                                press.tryEmit(if (up != null) PressInteraction.Release(pressed) else PressInteraction.Cancel(pressed))
                            }
                        }
                } else {
                    Modifier
                },
            )
            .hoverable(hover)
            .dropTarget(dropPath)
```

**(e)** Chevron. Replace:

```kotlin
                        Icon(
                            if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, null,
                            Modifier.size(18.dp), tint = cs.onSurfaceVariant,
                        )
```

with:

```kotlin
                        // The chevron turns to point down as the folder expands.
                        val chevronTurn by animateFloatAsState(
                            if (expanded) 90f else 0f,
                            MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "chevron",
                        )
                        Icon(
                            Icons.Outlined.ChevronRight, null,
                            Modifier.size(18.dp).graphicsLayer { rotationZ = chevronTurn }, tint = cs.onSurfaceVariant,
                        )
```

With "Animations" off the motion scheme snaps, so the chevron turns at once. It doesn't check `TreeExpand` itself; turning off only "Folder tree" still turns the chevron with motion, which is harmless.

**(f)** Imports: `isPrimaryPressed` is used in (d). Add `import androidx.compose.ui.input.pointer.isPrimaryPressed` if Sidebar.kt doesn't have it.

### Step 8.5 — `HeaderAction`

Replace `.background(if (hovered) cs.onSurface.copy(alpha = 0.08f) else Color.Transparent)` with:

```kotlin
                .background(animatedHoverColor(if (hovered) cs.onSurface.copy(alpha = 0.08f) else Color.Transparent))
```

**Verify Phase 8:** build passes. In the sidebar, hover highlights fade, a left click shows an M3 ripple (a right click doesn't), and expanding a folder grows its subfolders while the rows below slide down. These don't animate: rows that scroll into view, the tree opening to the current folder at startup, the tree following a navigation, and "Locate folder". The chevron turns. Each wheel notch moves about 3 items.

| Phase | Summary | Status |
|---|---|---|
| 1–7 | – | ☐ |
| 8 Sidebar | Hover fade (items, header actions), press ripple, tree rows grow on expand, chevron turn, Dolphin wheel | ☐ |
| 9–10 | – | ☐ |

---

## 12. Phase 9 — File list: hover fade, folder fade, wheel (B7a, B7c, B7d)

All in [FileList.kt](../app/src/main/kotlin/com/droid/wayfinder/ui/list/FileList.kt).

Imports to add:

```kotlin
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import com.droid.wayfinder.data.AnimationKind
```

### Step 9.1 — Folder fade (`FolderView`)

**(a)** `Column(Modifier.fillMaxSize()) {` appears three times in FileList.kt. Use the one inside `FolderView`, indented 4 spaces, right after the `LaunchedEffect(active, tab.id, tab.path, emptyPaneFocusable) { … }` block (~line 230). Right before it, add:

```kotlin
    // FOLDER FADE: a newly opened folder's items fade in. Not the first folder (the window's startup fade shows it),
    // and not Columns view, where the parent columns stay where they are.
    val fadeFolders = LocalUiPrefs.current.animates(AnimationKind.FolderFade) && tab.viewMode != ViewMode.Columns
    val folderFadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val shownFolders = remember { intArrayOf(0) }
    val folderReveal = remember(tab.path) { Animatable(if (shownFolders[0]++ > 0 && fadeFolders) 0f else 1f) }
    val showsLoader = tab.loading && (tab.entries.isEmpty() || (tab.path == FsPath.RECENTS_ROOT && visible.isEmpty())) && tab.searchResults == null
    LaunchedEffect(folderReveal, showsLoader) { if (!showsLoader) folderReveal.animateTo(1f, folderFadeSpec) }
```

**(b)** The `BoxWithConstraints` modifier. Replace `            Modifier.weight(1f).fillMaxWidth().then(` with:

```kotlin
            // The loader is never faded: only the listing that replaces it.
            Modifier.weight(1f).fillMaxWidth().graphicsLayer { alpha = if (showsLoader) 1f else folderReveal.value }.then(
```

**(c)** In the `when`, replace

```kotlin
                tab.loading && (tab.entries.isEmpty() || (tab.path == FsPath.RECENTS_ROOT && visible.isEmpty())) && tab.searchResults == null ->
                    Box(Modifier.fillMaxSize(), Alignment.Center) { DelayedLoadingIndicator() }
```

with:

```kotlin
                showsLoader -> Box(Modifier.fillMaxSize(), Alignment.Center) { DelayedLoadingIndicator() }
```

Timing is verified: `navigate()` calls `updateTab { it.navigatedTo(p) }` and then `load()`, which sets `loading = true` synchronously, on the UI thread. The first frame for the new path therefore already has `showsLoader` true, and the fade starts when the listing replaces the loader. When the listing is ready within the same frame, the fade starts on the listing directly.

### Step 9.2 — Hover fades (hover only; selection stays instant)

In file lists only the **hover** highlight fades. Selection and drop highlights change at once, as in Dolphin: fading them would make rubber-band selection and held-down arrow keys trail behind. The hover highlight becomes its own layer, drawn on top of the instant background.

**EntryRow** (~line 981). Replace:

```kotlin
    val bg = when {
        dropHover -> cs.primaryContainer
        selected -> cs.secondaryContainer
        hovered -> cs.onSurface.copy(alpha = 0.06f)
        else -> Color.Transparent
    }
```

with:

```kotlin
    val bg = when {
        dropHover -> cs.primaryContainer
        selected -> cs.secondaryContainer
        else -> Color.Transparent
    }
    // Hover fades in and out on its own layer; selection above changes at once.
    val hoverBg = animatedHoverColor(if (hovered && bg == Color.Transparent) cs.onSurface.copy(alpha = 0.06f) else Color.Transparent)
```

and replace its `            .clip(shape).background(bg)` (~line 992) with `            .clip(shape).background(bg).background(hoverBg)`.

**GridCell** (~line 1067): the same `bg` replacement (its `when` is identical), and in `Modifier.padding(3.dp).alpha(if (cut) 0.5f else 1f).clip(shape).background(bg)` replace `.background(bg)` with `.background(bg).background(hoverBg)`.

**MillerRow** (~line 1415). Replace:

```kotlin
    val bg = when {
        drag.active && drag.hover == e.path -> cs.primaryContainer
        selected -> cs.secondaryContainer
        highlighted -> cs.surfaceContainerHighest
        hovered -> cs.onSurface.copy(alpha = 0.06f)
        else -> Color.Transparent
    }
```

with:

```kotlin
    val bg = when {
        drag.active && drag.hover == e.path -> cs.primaryContainer
        selected -> cs.secondaryContainer
        highlighted -> cs.surfaceContainerHighest
        else -> Color.Transparent
    }
    // Hover fades in and out on its own layer; selection above changes at once.
    val hoverBg = animatedHoverColor(if (hovered && bg == Color.Transparent) cs.onSurface.copy(alpha = 0.06f) else Color.Transparent)
```

and its `            .clip(shape).background(bg)` (~line 1424) becomes `            .clip(shape).background(bg).background(hoverBg)`.

`.clip(shape).background(bg)` appears exactly twice in FileList.kt (EntryRow, MillerRow). Replace each inside its own function.

The sidebar (Phase 8) and the context menu (Phase 6) fade their whole highlight. There a selection changes once per click, and M3 animates navigation indicators.

### Step 9.3 — Wheel

**(a)** In `EntryList`, after `val visiblePaths = …`, add:

```kotlin
    val uiPrefs = LocalUiPrefs.current
    val smoothWheel = uiPrefs.animates(AnimationKind.SmoothScroll)
```

**(b)** In `EntryList`:

| Find | Replace with |
|---|---|
| `                            GridCells.Adaptive(cell), Modifier.fillMaxSize(), gridState,` | `                            GridCells.Adaptive(cell), Modifier.fillMaxSize().wheelScroll(gridState, uiPrefs.wheelRows, smoothWheel), gridState,` |
| `                            LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(vertical = 4.dp)) {` | `                            LazyColumn(Modifier.fillMaxSize().wheelScroll(listState, uiPrefs.wheelRows, smoothWheel), listState, contentPadding = PaddingValues(vertical = 4.dp)) {` |

**(c)** In `AncestorColumn` and `CurrentColumn`, the line `LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(vertical = 4.dp)) {` appears once in each. In each function, add `val uiPrefs = LocalUiPrefs.current` near the top, and replace that line with:

```kotlin
LazyColumn(
    Modifier.fillMaxSize().wheelScroll(state, uiPrefs.wheelRows, uiPrefs.animates(AnimationKind.SmoothScroll)),
    state,
    contentPadding = PaddingValues(vertical = 4.dp),
) {
```

(Keep each line's original indentation.)

**Verify Phase 9:** build passes. Clicking a folder in the sidebar shows the loader (if slow) and then fades the items in quickly (~110 ms). Switching tabs fades too. Refresh (F5) does not. Columns view doesn't fade. Hover highlights fade in all four views; selection (click, Ctrl+A, rubber band, arrow keys) changes at once. One wheel notch moves about 3 rows in Details, List and Columns; in Grid it moves 144 dp. Ctrl+wheel still zooms the grid. Rubber-band selection still auto-scrolls with the wheel.

| Phase | Summary | Status |
|---|---|---|
| 1–8 | – | ☐ |
| 9 File list | Folder fade (not the loader, not Columns, not the first folder), hover fades, Dolphin wheel in all lists | ☐ |
| 10 Manual checks | – | ☐ |

---

## 13. Phase 10 — Manual checks (with the user)

Run `./gradlew :app:build`, then `./gradlew :app:run`. Ask the user to do every item marked **(user)**.

| # | Check | Expected |
|---|---|---|
| M1 | Startup, Default colours, dark mode | No flash of another colour: the native window colour, then a quick fade into the UI (as before) |
| M2 | Startup with Matugen colours on and `matugen.json` present | Same as M1, but the window colour is Matugen's `surface_container_lowest`, not the default one |
| M3 **(user)** | Is a Polkit agent running? Ask the user which one their Quickshell setup uses, or check that Dolphin's mount password dialog appears | An agent exists. If not, the user starts one (for example `hyprpolkitagent`); Wayfinder can't fix this |
| M4 **(user)** | Sidebar → Locations lists Transcend, "175.6 GB Volume" and Mercury as "Not mounted"; no EFI, MSR or recovery partitions | As listed |
| M5 **(user)** | Click Transcend (exFAT, data only) | Spinner on the row, Polkit asks for the password, the drive mounts and opens; the row becomes a normal drive root with an eject button |
| M6 **(user)** | Eject Transcend | Unmounted through `udisksctl`; it is back under "Not mounted" |
| M7 **(user)** | Cancel the Polkit dialog | Toast "Couldn't mount Transcend: Not authorized to perform operation." |
| M8 **(user, optional)** | Mercury (NTFS). Only if the user knows Windows is fully shut down (no Fast Startup) | Mounts. If Windows is hibernated: the toast with the Fast Startup hint |
| M9 | Wheel in the Details view and the sidebar next to Dolphin's Details view | Both move about 3 items per notch, and wheel down scrolls down. If the user wants it different, they use the Mouse wheel setting |
| M10 | Smooth scrolling off | Each notch jumps without a glide |
| M11 | Motion style Expressive ↔ Standard | Expressive menus and tabs overshoot slightly; Standard doesn't |
| M12 | Animations master off | None of Wayfinder's own animations run (menus, tabs, tree, fades, hover, smooth wheel); no ripples on any button; M3 components that use the motion scheme (switches, the "Choose animations" tile) snap; the window appears without the startup fade on the next start. An M3 `DropdownMenu` (Sort, ⋮) may keep its own short fade if material3 doesn't drive it from the motion scheme: report it, don't work around it |
| M13 | Each "Choose animations" switch off, one at a time | Only that animation stops |
| M14 **(user)** | Matugen end to end: the user pastes the snippet (Settings → Colors → Copy setup) into `~/.config/matugen/config.toml` and runs Matugen with their wallpaper | `~/.config/wayfinder/matugen.json` appears; Wayfinder recolours within about 0.5 s, without a restart. A new wallpaper recolours it again |
| M15 | Light and Dark modes with Matugen | Both use Matugen's light or dark roles |
| M16 | Window ~840 px wide, then ~420 px | At 840 px the view button is visible next to Sort (second reference image). At 420 px it is still visible, and the path bar keeps at least its last segment |
| M17 | Context menu vs the first reference image | Outline, full-width dividers, row height and type size match closely |
| M18 | Tabs vs the first reference image | Flares, no background on inactive tabs, divider before "+". Hovering the tab right of the active one doesn't cover the active tab's flare |
| M19 **(user, if they have one)** | Two-finger scroll on a touchpad | Scrolls at Compose's normal touchpad speed, not 3 rows per tiny step. If it races, the touchpad sends whole notches through XWayland: tell the user; the Mouse wheel setting (1 row) is the fallback |
| M20 | Restart with a deep folder open; navigate with the address bar; "Locate folder" | The sidebar tree opens to the folder without rows growing. Only a chevron click or → on a collapsed folder grows rows |
| M21 | Rubber-band select 50 rows, hold ↓ in a long list | Selection follows at once with no trailing fade; hover still fades |

| Phase | Summary | Status |
|---|---|---|
| 1 Drives | – | ☑ |
| 2 Preferences + Matugen data | – | ☑ |
| 3 Theme + motion foundation | – | ☑ |
| 4 Settings UI | – | ☑ |
| 5 Toolbar | – | ☑ |
| 6 Context menu | – | ☑ |
| 7 Tabs | – | ☑ |
| 8 Sidebar motion | – | ☑ |
| 9 File list motion | – | ☑ |
| 10 Manual checks | M1–M21 | ☐ |

---

## 14. Matugen setup (for the user)

1. Settings → Appearance → Colors → turn on **Use system colors (Matugen)**. Wayfinder writes its template to `~/.config/wayfinder/matugen-template.json`.
2. Click **Copy setup** and paste it at the end of `~/.config/matugen/config.toml`. On this machine it reads:
   ```toml
   [templates.wayfinder]
   input_path = '/home/themirza009/.config/wayfinder/matugen-template.json'
   output_path = '/home/themirza009/.config/wayfinder/matugen.json'
   ```
3. Run Matugen as usual (or change wallpaper). Wayfinder recolours by itself; no post-hook or restart is needed.

Light/Dark/System in the Theme card still decides between Matugen's light and dark roles.

---

## 15. Grilling the plan

### Round 1 (compile errors and broken UI)

| # | Gap found | Fixed by |
|---|---|---|
| 1 | `loadRoots()` runs in `init`, before a field declared below `init` is initialised, so `blockDevices` would be null there | Field declared next to `driveWatcher`, above `init` (Step 1.4a) |
| 2 | Calling `lsblk` from `loadRoots()` would block the UI thread at startup | `lsblk` runs only in `refreshDrives()` on IO, from `startBackgroundWork()`; `loadRoots()` reads the cache |
| 3 | `String?` used with `in Set<String>` doesn't compile | `type`/`fstype` are unwrapped with `?: return null`; `parttype` uses `?.let { it in … } == true` |
| 4 | Older lsblk writes `"mountpoints":[null]` and `"rm":"1"` | `optString` maps null to ""; `rm` accepts `true` or `"1"`; tested |
| 5 | ~60 test calls `WayfinderTheme(false) { }` | New theme parameters have defaults; `wayfinderColorScheme(dark)` keeps its one-argument form |
| 6 | Startup would show the default colour, then Matugen's (breaks B7g) | `main()` and `SideEffect` set the native background from the active scheme; `windowBackground(scheme)` |
| 7 | `LocalUiPrefs.current` inside `remember { }` doesn't compile (no composable calls in its calculation) | Every step reads it into a `val` before `remember` |
| 8 | A local named `ui` could be confused with the `…ui` package in `Main.kt` | Named `uiPrefs` everywhere |
| 9 | Adding `modifier` to `SidebarItem` in the middle would break positional calls | Added as the last parameter |
| 10 | The active tab's flares would be clipped by `horizontalScroll` at the strip's ends | `TabFlare` padding inside the scroll; the outer 8 dp start padding is removed so the inset stays the same |
| 11 | Padding placed after `onGloballyPositioned` would shift the drag maths by 8 dp | The padding goes before `onGloballyPositioned` (Step 7.2c) |
| 12 | A permanent clip on the tab would clip a dragged tab's `translationX` | `revealFraction` clips only while progress < 1 |
| 13 | `Modifier.animateItem()` in the sidebar would treat unkeyed items that shift as new | Rows grow in height instead; the items below are pushed by layout, without placement animation |
| 14 | Lazy rows that scroll into view would replay the grow | `TreeReveal` only marks rows added by the last list change, within 400 ms |
| 15 | Folder fade at alpha 0 would also hide the loader | Alpha is 1 while `showsLoader`; the `when` branch reuses the same `showsLoader` |
| 16 | Columns view: every navigation would fade all columns | Folder fade is off in Columns view |
| 17 | The startup fade and the folder fade would both run on the first folder | `shownFolders` counter: the first folder per pane doesn't fade |

### Round 2 (behaviour, performance and consistency)

| # | Gap found | Fixed by |
|---|---|---|
| 18 | Our wheel handler and Compose's would both scroll | Ours consumes in the Initial pass; Compose skips consumed events (verified in `NonTouchScrollingLogic`) |
| 19 | Ctrl+wheel grid zoom and Shift+wheel horizontal scroll must keep working | The handler ignores Ctrl and Shift; the zoom handler on the parent sees the event first anyway |
| 20 | Smooth glide left over after reaching the end, or after keyboard scrolling cancels it | Remainder dropped when `scrollBy` moves less; `finally` clears it on cancel |
| 21 | Re-reading the Matugen file on every settings write (the watcher watches the whole config folder) | Harmless (~4 KB, debounced 300 ms); the flow only emits when the palette changes (data class equality) |
| 22 | A half-written `matugen.json` would flash the default colours | `read()` returns null and the watcher keeps the last palette |
| 23 | Moving the wheel slider would rewrite Matugen state each time | `syncMatugen()` runs only when `matugenColors` changes |
| 24 | `staticCompositionLocalOf` would recompose the whole window on every slider tick | `compositionLocalOf`: only readers recompose |
| 25 | `MotionScheme.expressive()` might need an opt-in | Verified stable in 1.13.0; the fallback instruction is in Step 3.1 |
| 26 | "Animations off" must also stop M3 components | `NoMotion` scheme (every spec `snap()`) applied through `MaterialTheme` |
| 27 | The user asked to keep existing motion code | No existing animation is removed; only new ones are added and gated (section 3.4) |
| 28 | Mounting a hibernated NTFS partition could harm Windows data | The implementer never mounts; ntfs3 refuses hibernated volumes, and the toast explains Fast Startup |
| 29 | `udisksctl` with no Polkit agent | Fails at once with "Not authorized…", which is shown; M3 checks for the agent |
| 30 | A USB drive plugged in but not automounted wouldn't be noticed | `/dev/disk/by-uuid` added to the drive watcher |
| 31 | Unmounting a drive Wayfinder mounted through UDisks with `gio` may fail without gvfs | Known drives unmount with `udisksctl unmount -b` |
| 32 | View-model tests call `startBackgroundWork()` and would run `lsblk` | It is read-only and falls back to an empty list without `lsblk`; no active test asserts the roots |
| 33 | The view options list would be duplicated between the toggle and the new button | `viewModeOptions()` serves both |
| 34 | The ⋮ menu would show view items next to the new view button | `showViewItems = wide > 960.dp && selectionActions.showToolbarActions` |
| 35 | The keyboard path for new controls (CONTRIBUTING rule 4) | Settings rows are toggleable/clickable with focus rings; the view button is an M3 button; drive rows use `SidebarItem` keyboard activation |

### Round 3 (every anchor re-read in the source and the jars)

All "find" texts in Phases 1–9 were checked against the current files. These needed more than the quoted text to be unambiguous, or confirmed an assumption:

| # | Checked | Result |
|---|---|---|
| 36 | `Column(Modifier.fillMaxSize()) {` (FileList.kt) | Appears 3×; Step 9.1a now names the one in `FolderView`, after its `LaunchedEffect` |
| 37 | `watchDriveFolders()` | Appears 2× (driveWatcher lambda, `startBackgroundWork`); Step 1.4b already scopes it to the function |
| 38 | `.padding(vertical = 8.dp),`, `HorizontalDivider(…18.dp…)` (ContextMenus.kt) | Exactly 2× each (main card, submenu); Step 6.2 replaces both. `bodyMedium`, `bodySmall` and `horizontal = 18.dp),` are unique |
| 39 | `.clip(shape).background(bg)` (FileList.kt) | 2× plus GridCell's longer chain; Step 9.2 names each function |
| 40 | Wheel direction | Confirmed by the rubber-band wheel code: positive `scrollDelta.y` → positive `scrollBy` → down. The "negate if reversed" hedge is removed |
| 41 | `MotionScheme.expressive()`, `LocalRippleConfiguration` | No opt-in annotation in material3-desktop-1.13.0 (javap). `MaterialTheme.motionScheme` is already used in Main.kt without opt-in |
| 42 | `formatSize(bytes, locale = Locale.getDefault())` | The default exists, so `formatSize(sizeBytes)` compiles |
| 43 | `Prefs.open(name, dir)` | Cached per absolute file path, so each test's temp dir gets its own store |
| 44 | `wayfinderColorScheme(dark)` in `qa/DarkThemeContrastTest` | Still compiles (the new parameter has a default) |
| 45 | `FolderWatcher(scope, debounceMs, onChange: (String) -> Unit)`; `watch()` skips missing folders | `SharedUi`'s and the drive watcher's lambdas fit; a missing `/dev/disk/by-uuid` is skipped |
| 46 | Tabs at the first `TitleBar` composition | The view model's `init` creates them synchronously, so `initialTabIds` holds the restored tabs and they don't animate |
| 47 | `navigate()` → `navigatedTo` + `load()` (`loading = true`) | Both on the UI thread in one call, so the loader shows in the first frame for the new path (Step 9.1) |
| 48 | Sidebar counter `n` / `locStart` | Only marks where Locations starts; drive rows after it don't count (Step 1.5) |

### Round 4 (behaviour)

| # | Gap found | Fixed by |
|---|---|---|
| 49 | `revealInTree` expands the tree by itself at startup, on every navigation and with Locate; "grow every new row" would animate all of those | `TreeReveal.expandClicked()` arms it from `onToggle` (chevron or →) on a collapsed folder; only rows added by the next change, within 5 s, grow (Steps 8.1–8.3, M20) |
| 50 | Fading the whole row colour in file lists makes rubber-band selection and held arrow keys trail | File rows fade only a hover layer; selection and drop colours change at once (Step 9.2, M21) |
| 51 | The sidebar ripple fired on right and middle clicks | Left button only (Step 8.4d) |
| 52 | Touchpads (or high-resolution wheels) send many fractional steps; 3 rows per step would race | Fractional deltas are left to Compose's handling (Step 3.3, M19) |
| 53 | The fstab branch would list other users' `/run/media/<someone>` mounts | Skips everything under `/run/media/` (Step 1.4d) |
| 54 | The right-hand neighbour's hover pill is drawn over the active tab's flare | The active tab gets `zIndex(1f)`; hit-testing is unchanged (Step 7.3g, M18) |

### Round 5 (the user's requests and Material 3)

| # | Gap found | Fixed by |
|---|---|---|
| 55 | Request 7f "ALL animations": the master switch left M3 button ripples on | `LocalRippleConfiguration provides null` when "Click ripples" or the master switch is off (Step 3.4); the Ripple description now says "buttons and sidebar items" |
| 56 | M12 promised "no animation anywhere", which the plan can't guarantee for M3 `DropdownMenu` internals | M12 now lists what stops and asks the implementer to report a remaining menu fade, not hack around it |
| 57 | Request 4 "visible even as a single icon" at every width: below 600 dp the button competes with the path bar | Kept visible, as asked; M16 checks 420 px |
| 58 | Expressive spatial springs overshoot | Menu scale may overshoot slightly (that is the Expressive look). `revealFraction` clamps progress to 0..1, so tab widths and tree rows never overshoot and the layout doesn't wobble |
| 59 | Request 7g, the startup colour | Re-checked after rounds 3–5: the native background and overlay still come from the active scheme; the folder fade skips the first folder; ripple and tree changes don't touch startup |
| 60 | New-tab flares are clipped while the tab widens | Accepted (~150 ms), documented in Step 7.3h |

---

## 16. Out of scope / follow-ups

- Encrypted (LUKS, BitLocker) volumes: hidden for now; unlocking needs `udisksctl unlock` and a passphrase prompt.
- Close animations for tabs and menus, and a collapse animation for the tree: not requested.
- A context menu for unmounted drives (for example "Mount" or "Open in new tab"): only click and Enter for now.
- The drive icon is the same for internal and removable drives, as it is today for `/run/media`.
