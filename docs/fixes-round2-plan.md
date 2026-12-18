# Fixes round 2: drives, motion, Space, Open With, Open Terminal

Follow-up to [drives-theme-motion-plan.md](drives-theme-motion-plan.md). Hand-off plan for an implementer who has
not seen the investigation. **No code has been changed yet.** Every code block is a reference sketch: re-read the
anchor in the real file first (line numbers drift) and keep the file's own style.

---

## 0. Rules (read first, they override convenience)

1. Follow `AGENTS.md`, `docs/workflows/claude.md`, `clean_monolith.md`, `class_refactor.md`, `CONTRIBUTING.md`.
2. **Never run a git command that writes.** Read-only git only.
3. Every new file starts with
   ```kotlin
   // Copyright 2026 The Wayfinder Authors
   // SPDX-License-Identifier: Apache-2.0
   ```
4. Widgets stay one inline composable tree (no `_buildX` helpers, no tiny wrapper composables for one-off sections).
   Business logic goes in classes/objects with a `// ── Control Panel ──` block of constants at the top.
5. Desktop JVM only. No Android compatibility code, no KMP, no new dependencies.
6. Pure logic in `data/` gets a unit test. Every user action needs a keyboard path (command palette counts).
7. Every animation must honour `LocalUiPrefs.current.animates(AnimationKind.X)`. When it is off: no ghost, no delay,
   no intermediate frame.
8. Never write snapshot state during composition. Plain holder fields may be updated in composition; to trigger a
   recomposition bump a `mutableIntStateOf` from a coroutine.
9. Before finishing: `./gradlew :app:build` must pass. Say so honestly if it does not.
10. **Testing hazards (learned the hard way):**
    - **Never mount or unmount a drive.** Never touch `/dev/nvme0n1p3` or `p4`. Never edit `~/.config/matugen/config.toml`.
    - Run the scratch app only with isolated config:
      `JAVA_TOOL_OPTIONS="-Dwayfinder.configDir=$S/cfg -Dwayfinder.cacheDir=$S/cache -Dwayfinder.dataDir=$S/data"`
      and open a scratch folder, never `~`.
    - Synthetic input (`ydotool`) goes to whatever is under the cursor. **Before sending any input, prove the scratch
      window is on the headless monitor** (`hyprctl clients -j`, check `.monitor` is the headless one). If it is on a
      real monitor, stop and do not send input. The user's own Wayfinder runs at the same time; never touch it.
    - Never script drags or click-and-move sequences on file rows (a scripted run once moved scratch files into `~`).
    - Prefer Compose UI tests (`runComposeUiTest`) over live-desktop input wherever possible.
11. Stop and ask the user if blocked, or if the Space bug (§6) cannot be reproduced by any test in the matrix.

---

## 1. What the user asked for, and what was found

| # | Request | Root cause (evidence) | Phase |
|---|---------|-----------------------|-------|
| 1 | Drives will not open even after the password | Polkit password works. The kernel log shows the NTFS volumes are flagged **dirty** (Windows Fast Startup / unclean shutdown). `ntfs3` refuses a read-write mount ("volume is dirty and force flag is not set"). A read-only mount works. The failure is only a toast. A USB stick (Transcend) mounted fine, so the pipeline works. | 5 |
| 2 | Sidebar hover too slow, invisible when fast | `animateColorAsState` interpolates in Oklab from `Color.Transparent` (= black, alpha 0), so the highlight dips dark and is invisible in dark theme. Recorded fast sweep showed **zero** highlight. Plus a ~100 ms spring. | 1 |
| 3 | Sidebar folder expand looks like each row expanding the next | Each `TreeItem` has its own `Animatable` grow with a bouncy `fastSpatialSpec`. Should be one block, like Settings → "Choose animations" (`AnimatedVisibility(expandVertically(defaultSpatialSpec) + fadeIn(fastEffectsSpec))`). | 2 |
| 4 | Reverse animations missing: tab close, tree collapse, context menu (the user wrote "opening"; read as **closing**, but the open is also only ~100 ms so both are improved) | No exit animations exist at all. Closed tabs vanish in one frame (verified from frames). Menu open is ~100 ms. | 2, 3, 4 |
| 6 | Space does not open Quick View although the menu says it does | **Not reproduced.** Space works in the clean flow (real key via `ydotool key 57:1 57:0`). Likely cause: keyboard focus is left in a non-list zone (sidebar, toolbar, tab, closed dialog) so `AppRoot.onKey` takes the `nonListZoneFocused` early return. | 6 |
| 7 | Open With dialog: bottom far too large; no Open With on folders; recent/existing apps should be a submenu like Windows/Dolphin | `AlertDialog` with an empty `confirmButton` slot reserves a button row; two extra `HorizontalDivider`s; default paddings. `openWith()` filters `!isDir`; the menu item has the same filter. No submenu. | 7 |
| 8 | "Open Terminal here" on empty-space right-click, switchable in Settings under a "Context Menu Options" section | Feature does not exist. | 8 |

Decisions already made (do not re-litigate):

- Exit animations use `fastEffectsSpec`/`defaultEffectsSpec` (quick, no bounce). Enter animations use `defaultSpatialSpec` (matches the Settings tile).
- Menu actions run **after** the menu's exit animation when animations are on (otherwise the focusable popup fights a dialog opened by the action for keyboard focus).
- Recent apps are remembered **per MIME type**.
- `openTerminalHere` lives in `UiPrefs`, default **on**.
- Space fix = pull focus into the file list on a pointer press in the file list, plus tests (§6).
- "Open Terminal here" is also offered on a right-clicked **folder**, governed by the same setting.

---

## 2. Control panel (all new constants, one place each)

| Constant | Value | File | Meaning |
|----------|-------|------|---------|
| `HOVER_IN_MS` | 60 | `ui/Motion.kt` | highlight fade-in |
| `HOVER_OUT_MS` | 110 | `ui/Motion.kt` | highlight fade-out (a short trail reads as feedback) |
| `MENU_OPEN_FROM_SCALE` | 0.7f | `ui/list/ContextMenus.kt` | card scale at open start (was 0.8) |
| `MENU_EXIT_TO_SCALE` | 0.9f | `ui/list/ContextMenus.kt` | card scale at exit end |
| `TREE_GHOST_SAFETY_MS` | 600 | `ui/chrome/Sidebar.kt` | ghost rows are dropped after this even if an animation never completes |
| `TAB_GHOST_SAFETY_MS` | 600 | `ui/chrome/TitleBar.kt` | same for tabs |
| `RECENT_APPS_MAX` | 5 | `data/recent/RecentApps.kt` | remembered apps per MIME type |
| `SUBMENU_APPS_MAX` | 8 | `ui/list/ContextMenus.kt` | apps listed in "Open with ▸" before "Choose another…" |
| `OPEN_WITH_DIALOG_WIDTH` | 400.dp | `ui/dialogs/Dialogs.kt` | |
| `OPEN_WITH_LIST_MAX_HEIGHT` | 280.dp | `ui/dialogs/Dialogs.kt` | list height cap |
| `MOUNT_TOAST_MS` | 9000 | `ui/browser/BrowserViewModel.kt` | mount failure/read-only toast stays long enough to read |

---

## 3. Phase 0: prepare

1. `./gradlew :app:build` on the untouched tree; note any pre-existing failures (the working tree already has the previous round's uncommitted changes).
2. `grep -rn "menu.offset\|\.offset == null\|menu.dismiss" app/src` and keep the list; Phase 4 changes `MenuController` semantics.
3. Read `ui/browser/FocusCoordinator.kt` fully (Phase 6) and `platform/DesktopOpen.kt` fully (Phase 7).

| Step | Status |
|------|--------|
| Baseline build result recorded | ☐ |
| Menu call-site list recorded | ☐ |

---

## 4. Phase 1: fast, visible hover (item 2)

**File:** `ui/Motion.kt`, function `animatedHoverColor`.

Fix: keep the colour's own RGB when fading from/to transparent, so only alpha moves; use a short tween.

```kotlin
// ── Control Panel ──
private const val HOVER_IN_MS = 60
private const val HOVER_OUT_MS = 110

/** Where a highlight fade starts: [target]'s own colour at zero alpha when coming from nothing, so it never passes through black. */
internal fun hoverStart(now: Color, target: Color): Color =
    if (now.alpha == 0f && target.alpha > 0f) target.copy(alpha = 0f) else now

/** Where it ends: the current colour at zero alpha when [target] is transparent. */
internal fun hoverGoal(now: Color, target: Color): Color =
    if (target.alpha == 0f) now.copy(alpha = 0f) else target

@Composable
fun animatedHoverColor(target: Color): Color {
    if (!LocalUiPrefs.current.animates(AnimationKind.Hover)) return target
    val color = remember { Animatable(target, Color.VectorConverter(target.colorSpace)) }
    LaunchedEffect(target) {
        val now = color.value
        color.snapTo(hoverStart(now, target))
        color.animateTo(hoverGoal(color.value, target), tween(if (target.alpha == 0f) HOVER_OUT_MS else HOVER_IN_MS, easing = LinearOutSlowInEasing))
    }
    return color.value
}
```

Notes:
- Imports: `androidx.compose.animation.core.Animatable`, `tween`, `LinearOutSlowInEasing`, and the `Color.VectorConverter(colorSpace)` extension (`androidx.compose.animation.Color`-companion extension; let the IDE resolve it).
- Remove the now-unused `animateColorAsState`/`snap` imports.
- All existing callers (Sidebar rows, tabs, toolbar, menu rows, add button) are fixed at once; do not touch them.
- **Test** `ui/MotionHoverTest.kt` (plain JUnit): `hoverStart(Transparent, X)` has X's RGB and alpha 0; `hoverStart(A, X) == A` when A visible; `hoverGoal(A, Transparent)` has A's RGB and alpha 0; `hoverGoal(A, X) == X`.
- Update `AnimationKind.Hover` description to "Fade highlights in and out under the pointer, quickly" (no behavioural need; optional).

| Step | Status |
|------|--------|
| `animatedHoverColor` rewritten, helpers `internal` | ☐ |
| `MotionHoverTest` added and passing | ☐ |
| Manual (§12): fast sweep over 6 sidebar rows shows a visible highlight on most rows | ☐ |

---

## 5. Phase 2: sidebar tree expands and collapses as one block (items 3, 4)

### 5.1 New generic helper `data/browse/GhostTracker.kt` (+ `GhostTrackerTest`)

Keeps rows that just disappeared in their old place so an exit animation can play. Pure, testable.

```kotlin
data class Ghosted<T>(val item: T, val ghost: Boolean)

/** Remembers the last list; items that vanish are kept as ghosts after the item that preceded them, until [remove]d. */
class GhostTracker<T>(private val key: (T) -> String) {
    private class Ghost<T>(val item: T, val anchorKey: String?)
    private var known: List<T> = emptyList()
    private val ghosts = ArrayList<Ghost<T>>()

    val hasGhosts: Boolean get() = ghosts.isNotEmpty()

    /** [current] woven with ghosts. [keepGone] false = vanished items are not kept (animations off or not user-triggered). */
    fun sync(current: List<T>, keepGone: Boolean): List<Ghosted<T>> {
        val now = current.mapTo(HashSet(), key)
        ghosts.removeAll { key(it.item) in now }                  // came back: not a ghost any more
        if (keepGone) {
            var anchor: String? = null
            for (p in known) {
                val k = key(p)
                if (k in now) anchor = k
                else if (ghosts.none { key(it.item) == k }) ghosts += Ghost(p, anchor)
            }
        }
        known = current
        if (ghosts.isEmpty()) return current.map { Ghosted(it, false) }
        val byAnchor = ghosts.groupBy { it.anchorKey }
        val out = ArrayList<Ghosted<T>>()
        byAnchor[null]?.forEach { out += Ghosted(it.item, true) }
        for (c in current) {
            out += Ghosted(c, false)
            byAnchor[key(c)]?.forEach { out += Ghosted(it.item, true) }
        }
        // A ghost whose anchor is itself gone goes last.
        ghosts.filter { g -> g.anchorKey != null && g.anchorKey !in now }.forEach { out += Ghosted(it.item, true) }
        return out
    }

    fun remove(itemKey: String) { ghosts.removeAll { key(it.item) == itemKey } }
    fun clear() = ghosts.clear()
}
```

Tests: middle removal, head removal, tail removal, nothing removed, everything removed, `keepGone=false`, ghost that comes back,
`remove`/`clear`, two adjacent removals keep order.

### 5.2 `ui/Motion.kt`: `revealFraction` gets a separate fade

```kotlin
fun Modifier.revealFraction(progress: () -> Float, vertical: Boolean, fade: () -> Float = progress): Modifier = this
    .graphicsLayer { alpha = fade().coerceIn(0f, 1f); clip = progress() < 1f }   // clip also when fading
    .layout { ... /* unchanged: size from progress() */ }
```
Existing tab call `revealFraction({ appear.value }, vertical = false)` keeps working.

### 5.3 `ui/chrome/Sidebar.kt`: replace `TreeReveal`

Anchor: the `TreeReveal` class (~l.124–150), `treeRevealState` (~l.237–242), `TreeItem` (~l.536). Re-read l.225–250 first: today `update(...)` is called inside a `remember`; it must become a plain call in composition.

New model:

```kotlin
/** The rows of one user-triggered expand or collapse. They move as ONE block (like the Settings tile), not row by row. */
private class RevealGroup(val keys: List<String>, val entering: Boolean) {
    private val index = keys.withIndex().associate { it.value to it.index }
    val progress = Animatable(if (entering) 0f else 1f)   // height of the whole block, 0..1
    val fade = Animatable(if (entering) 0f else 1f)
    fun covers(key: String) = key in index
    /** Share of THIS row's height shown. Rows fill top-down, so the block's edge sweeps like expandVertically. */
    fun heightOf(key: String): Float = ((progress.value * keys.size) - (index[key] ?: return 1f)).coerceIn(0f, 1f)
    suspend fun run(height: AnimationSpec<Float>, fadeSpec: AnimationSpec<Float>) = coroutineScope {
        val goal = if (entering) 1f else 0f
        launch { fade.animateTo(goal, fadeSpec) }
        progress.animateTo(goal, height)
    }
}
```

`TreeReveal` (plain class, one per `Sidebar`) holds:
- five `GhostTracker<TreeRowData>(key = { it.revealKey() })`, one per list (locations, oneDrive, dropbox, mounts, network);
- `var group: RevealGroup?` (set during composition, read by `LaunchedEffect`);
- `expandClicked()` / `collapseClicked()` store `System.nanoTime()` (reuse `TREE_EXPAND_WAIT_NANOS` for expand; collapse flag is valid for the same window);
- `val version = mutableIntStateOf(0)`;
- `fun sync(lists: List<List<TreeRowData>>, animate: Boolean): List<List<Ghosted<TreeRowData>>>`:
  1. `collapsing = collapseClickedAt within window && animate`; call each tracker `sync(rows, keepGone = collapsing)`.
  2. If this is the first call, return rows un-ghosted (no group; the tree shows as it is).
  3. If `collapsing` and any ghost exists and no group is running for it: `group = RevealGroup(ghostKeysInDisplayOrder, entering = false)`; consume the collapse flag.
  4. Else if an expand flag is pending and new keys appeared (compare to the previous key set exactly as the old `update` did) and `animate`: `group = RevealGroup(freshKeysInDisplayOrder, entering = true)`; consume the flag.
  5. If nothing changed, return the previous result unchanged (the lists are equal): **a plain recomposition must not drop ghosts early**. Cache the last returned value and compare the input lists by `==`.
- `fun finish(g: RevealGroup)`: `if (group === g) { group = null; trackers.forEach { it.clear() }; version.intValue++ }`.

`Sidebar` composable:

```kotlin
val treeReveal = remember { TreeReveal() }
treeReveal.version.intValue                       // read: finish() recomposes us
val woven = treeReveal.sync(listOf(locations, oneDriveRows, dropboxRows, mountRows, network), animate = uiPrefs.animates(AnimationKind.TreeExpand))
val group = treeReveal.group
val grow = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
val shrink = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
val fadeIn = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
val fadeOut = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
LaunchedEffect(group) {
    group ?: return@LaunchedEffect
    withTimeoutOrNull(TREE_GHOST_SAFETY_MS) { group.run(if (group.entering) grow else shrink, if (group.entering) fadeIn else fadeOut) }
    treeReveal.finish(group)
}
```
The five `items(...)` blocks iterate `woven[i]` instead of the raw lists; the item key stays the same string as now (`"loc${it.depth}:${it.path}"` etc.) so LazyColumn keeps a ghost's composition.
Remove `TREE_REVEAL_WINDOW_NANOS` and the per-row `Animatable`.

`TreeItem` gets `ghost: Boolean` and `group: RevealGroup?` parameters (pass `treeReveal.group?.takeIf { it.covers(r.revealKey()) }`), and the modifier becomes:

```kotlin
modifier = Modifier.revealFraction(
    progress = { group?.heightOf(r.revealKey()) ?: 1f },
    vertical = true,
    fade = { group?.fade?.value ?: 1f },
)
```
Collapse: use the toggle already wired: in `onToggle`, `if (r.expanded) treeReveal?.collapseClicked() else treeReveal?.expandClicked()`.

Ghost rows must be inert: add `ghost: Boolean = false` to `SidebarItem`; when true, skip `keyboardFocusableItem`, `hoverable`, `mouseGestures`, the ripple pointerInput and the `focusCoord.updateSidebarItem` registration (use `.then(if (ghost) Modifier else ...)` inline; no helper functions).

Why the formula works: with N rows and block progress p, row i shows `clamp(p·N − i)` of its height. The total height is `p·N·rowHeight` (one block), rows fill from the top, and the shared `fade` gives the same cross-fade as the Settings tile. On collapse p runs 1→0 so the bottom rows fold first.

Edge cases (accepted): a second expand/collapse while a group runs replaces the group (the old rows snap). Keyboard Left/Right collapse/expand uses the same `onToggle`, so it animates too.

| Step | Status |
|------|--------|
| `GhostTracker` + tests | ☐ |
| `revealFraction(fade=)` | ☐ |
| `RevealGroup` + `TreeReveal.sync/finish` | ☐ |
| `Sidebar` weaves ghosts, `LaunchedEffect(group)` | ☐ |
| `TreeItem` / `SidebarItem(ghost=)` | ☐ |
| Existing tree tests still pass | ☐ |
| Manual (§12): expand and collapse frame sheets look like one block | ☐ |

---

## 6. Phase 3: tab close animation (item 4)

**File:** `ui/chrome/TitleBar.kt`. Anchors: `TitleBar` (`tabW`, `initialTabIds`, the `s.tabs.forEachIndexed` loop), `TabItem` (`appear`, `slideTracker`).

1. Ghost source: `val ghosts = remember { GhostTracker<TabState> { it.id.toString() } }` and `val version = remember { mutableIntStateOf(0) }` (read `version.intValue` in composition).
   `val woven = ghosts.sync(s.tabs, keepGone = animateTabs)` where `animateTabs = LocalUiPrefs.current.animates(AnimationKind.Tabs)`.
2. Loop over `woven`. Keep a running `realIndex` (counts only non-ghosts) and `ghostsBefore` (ghosts seen so far).
   - Real tab: `TabItem(visualIndex = realIndex, logicalIndex = realIndex, ghostsBefore = ghostsBefore, ...)`. Everything else as today (`isFirstTab = realIndex == 0`, `visibleTabCount = s.tabs.size`).
   - Ghost tab: `TabGhost(...)` inline (below). `key(tab.id)` stays the key for both so a ghost keeps its composition.
3. **Avoid the double slide.** In `TabItem`, the `slideTracker` compensates index changes (made for drag reorder). A close changes `realIndex` of later tabs while the ghost already makes the layout move. Add `lastGhosts` to the tracker:

```kotlin
if (slideTracker.lastIdx != visualIndex) {
    val ghostCaused = slideTracker.lastGhosts != ghostsBefore       // a close, not a swap
    if (!ghostCaused && !isBeingDraggedInStrip && tabWidthPx > 0f) { /* existing compensation */ }
    else slideTracker.pendingDeltaPx = 0f
    slideTracker.lastIdx = visualIndex
}
slideTracker.lastGhosts = ghostsBefore
```
   (Closing tab k: later tabs get `realIndex−1` and `ghostsBefore+1` in the same composition → skipped. Ghost removal later: `ghostsBefore−1`, `realIndex` unchanged → `lastIdx == visualIndex`, nothing happens.)
4. `TabGhost` (inline in the loop, not a new widget file; copy the inner icon + title row from `TabItem`, using `TabPathIcon(path, false)` and `labelLarge`, inactive colours, no pointer/focus modifiers):

```kotlin
val shrink = remember { Animatable(1f) }
val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
LaunchedEffect(Unit) {
    withTimeoutOrNull(TAB_GHOST_SAFETY_MS) { shrink.animateTo(0f, spec) }
    ghosts.remove(tab.id.toString()); version.intValue++
}
Row(Modifier.width(tabW).fillMaxHeight().revealFraction({ shrink.value }, vertical = false) /* + same padding as TabItem */)
```
   Title text: `s.titleOf(tab.path)` (path still known from the ghost's `TabState`).
5. Smooth width change of the other tabs: replace `val tabW = (...)` by
```kotlin
val tabWTarget = ((maxWidth - addBtn - TabDividerSlot - TabFlare * 2 - 4.dp) / s.tabs.size.coerceAtLeast(1)).coerceIn(76.dp, 220.dp)
val tabW by animateDpAsState(tabWTarget, if (animateTabs) MaterialTheme.motionScheme.defaultEffectsSpec() else snap(), label = "tabW")
```
   (Also makes opening a tab shrink its neighbours smoothly.) Check the drag maths in `TabItem` still reads `width` per call (it does through `currentTabWidthPx`).
6. Open animation: lengthen the new tab's widen from `fastSpatialSpec` to `defaultSpatialSpec` (clamped by `revealFraction`).
7. Update `AnimationKind.Tabs` description: "Widen new tabs into place and shrink closed tabs away".
8. Update `TitleBarTabInteractionTest` expectations only if they assert instant removal (use `waitForIdle()`; the compose clock advances animations).

| Step | Status |
|------|--------|
| Tracker wired, loop weaves ghosts | ☐ |
| `TabItem` takes `ghostsBefore`, slide guard added | ☐ |
| `TabGhost` shrinks and removes itself | ☐ |
| `tabW` animated | ☐ |
| Tab tests green | ☐ |
| Manual (§12): closing a middle tab shrinks it while neighbours slide once, no jump | ☐ |

---

## 7. Phase 4: context menu open and close (item 4)

**File:** `ui/list/ContextMenus.kt`. Anchors: `MenuController` (~l.60), `MenuHost` (~l.282), the `menu.dismiss(); action()` sites (~l.451, 465, 533, 628), `activeSubmenuItems` (~l.320).

### 7.1 Controller

```kotlin
class MenuController {
    var offset by mutableStateOf<Offset?>(null)        // unchanged meaning: null = not open for the user/tests
    ...
    /** The menu that is playing its exit animation (still drawn, no longer open). */
    var exiting by mutableStateOf<ExitingMenu?>(null)
    /** Set by MenuHost each composition: true when exit animations are on and a host is mounted. */
    var animateExit = false
    private var pendingAction: (() -> Unit)? = null

    fun dismiss(then: (() -> Unit)? = null) {
        val at = offset
        val shown = items
        offset = null; openingGestureActive = false
        if (at != null && animateExit) { pendingAction = then; exiting = ExitingMenu(at, shown) }
        else then?.invoke()
    }
    /** MenuHost calls this when the exit animation ends. */
    fun finishExit() { exiting = null; pendingAction?.also { pendingAction = null }?.invoke() }
}
class ExitingMenu(val at: Offset, val items: List<MenuEntry>)
```
`offset == null` after `dismiss()` stays true immediately, so existing logic and tests that look at `offset` keep working. `show()` while `exiting != null`: set `exiting = null` and run any `pendingAction` first (never lose an action).

### 7.2 Host

`MenuHost` currently starts with `val at = menu.offset ?: return`. Change to render live (`offset`) **or** exiting:

- `menu.animateExit = animateMenus` (plain field, set in composition).
- `val at = menu.offset ?: menu.exiting?.at ?: return`; items = `if (live) menu.items else exiting.items`.
- Exit animation when `menu.exiting != null`: `LaunchedEffect(menu.exiting) { launch { scale.animateTo(MENU_EXIT_TO_SCALE, fastEffectsSpec) }; alpha.animateTo(0f, fastEffectsSpec); menu.finishExit() }`. Use a **separate** `Animatable` pair per host instance (do not key them on `at` only: after the exit the host returns early so state is discarded anyway).
- While exiting, ignore all input: set `onDismissRequest = { if (!menu.openingGestureActive && menu.exiting == null) menu.dismiss() }` and skip focus requests. The popup stays up ≤ ~100 ms; a click in that window is swallowed (accepted).
- **Stronger open:** scale from `MENU_OPEN_FROM_SCALE` (0.7) with `defaultSpatialSpec`, alpha with `defaultEffectsSpec` (was 0.8 / fastSpatial / fastEffects ≈ 100 ms, barely visible).
- Make the submenu list react when async data arrives (needed by Phase 7):
```kotlin
val activeSubmenuItems by remember(activeParentItem) {
    derivedStateOf { activeParentItem?.submenu?.invoke()?.filterNot { ... }?.trimDividers().orEmpty() }
}
```
  (Check every read of `activeSubmenuItems` still compiles with `by`.)

### 7.3 Call sites

Replace each `menu.dismiss(); action()` with `menu.dismiss { action() }` (about four places; also search the other files in Phase 0's list, e.g. `AppRoot.kt`, `FileList.kt`). Items that open a dialog or another menu must go through `then`.

### 7.4 Tests

- Existing menu tests: add `waitForIdle()` after clicking an item before asserting its action ran.
- New: with default prefs, `menu.dismiss { ran = true }` → `ran` false until the host's exit finishes, then true (`runComposeUiTest`, `mainClock.advanceTimeBy`). With `animations = false` → `ran` true at once.
- `AnimationKind.Menus` description: "Grow right-click menus from the pointer and fold them away".

| Step | Status |
|------|--------|
| `MenuController.dismiss(then)`, `exiting`, `finishExit` | ☐ |
| `MenuHost` renders exiting menu, stronger open | ☐ |
| `derivedStateOf` submenu | ☐ |
| All `dismiss(); action()` converted | ☐ |
| Menu tests adjusted + new test | ☐ |
| Manual (§12): open ≥ 5 distinct frames; close visible | ☐ |

---

## 8. Phase 5: drives (item 1)

**Do not mount anything to test.** Unit tests only; the user verifies on hardware.

### 8.1 `data/fs/BlockDevices.kt`

```kotlin
data class Mounted(val mountPoint: String, val readOnly: Boolean)

/** Mounts read-write; if the file system refuses (NTFS left dirty by Windows Fast Startup, for example) retries read-only. */
fun mountWithFallback(device: String): Result<Mounted> {
    val first = mount(device, readOnly = false)
    first.getOrNull()?.let { return Result.success(Mounted(it, false)) }
    val reason = first.exceptionOrNull()?.message.orEmpty()
    alreadyMountedAt(reason)?.let { return Result.success(Mounted(it, false)) }
    if (!shouldRetryReadOnly(reason)) return Result.failure(first.exceptionOrNull()!!)
    val second = mount(device, readOnly = true)
    return second.fold({ Result.success(Mounted(it, true)) }, { Result.failure(first.exceptionOrNull()!!) }) // report the FIRST (read-write) reason
}

fun mount(device: String, readOnly: Boolean = false): Result<String>   // existing, adds "-o","ro" when readOnly
```
- `runUdisks(verb, device, vararg extra)` builds `listOf("udisksctl", verb, "-b", device) + extra`; for read-only `extra = arrayOf("-o", "ro")`.
- `internal fun shouldRetryReadOnly(reason: String): Boolean` = `false` when the reason contains (case-insensitive) `not authorized`, `authentication`, `dismissed`, `cancel`, `already mounted`, `busy`, `not installed`; otherwise `true`.
- `internal fun alreadyMountedAt(output: String): String?` parses ``...is already mounted at `/run/media/me/X'.`` (backtick + apostrophe quoting).
- If `mountPointIn(output)` is null after a success, fall back to `list().firstOrNull { it.device == device }?.mountPoint` before failing.
- Tests (`BlockDevicesTest`, add): `shouldRetryReadOnly` for the six no-retry phrases and for "volume is dirty"/"wrong fs type"; `alreadyMountedAt` with the real quoting and with no match; `runUdisks` argument building if you extract it (`internal fun udisksCommand(verb, device, readOnly): List<String>`).

### 8.2 `ui/browser/BrowserViewModel.kt` `mountDrive` (~l.392)

```kotlin
val result = withContext(Dispatchers.IO) { BlockDevices.mountWithFallback(drive.device) }
_state.update { it.copy(mountingDrive = null) }
result.onFailure { e -> toast(mountFailure(drive, e.message.orEmpty()), durationMs = MOUNT_TOAST_MS) }
applyDrives(withContext(Dispatchers.IO) { BlockDevices.list() })
result.onSuccess { m ->
    if (m.readOnly) toast(str(R.string.drive_opened_read_only, drive.displayName), durationMs = MOUNT_TOAST_MS)
    navigate(m.mountPoint)
}
```
- New string `drive_opened_read_only`: "Opened %1$s read-only. It wasn't shut down cleanly (Windows Fast Startup?). Shut Windows down fully to write to it."
- `mountFailure`: keep the NTFS hint, drop the condition on "Not authorized" only for messages that are not authentication problems (use `shouldRetryReadOnly`).
- Check `toast(...)` signature (`durationMs`) before use.

| Step | Status |
|------|--------|
| `mountWithFallback`, helpers, tests | ☐ |
| `mountDrive` uses it, read-only toast | ☐ |
| String added | ☐ |
| (User) real-hardware check: dirty NTFS now opens read-only | ☐ |

Known limit: a second Polkit prompt may appear for the read-only retry; `auth_admin_keep` normally avoids it. Cannot be tested without mounting; tell the user.

---

## 9. Phase 6: Space → Quick Look (item 6)

Not reproduced; do this **test-first**.

1. In `qa/KeyboardShortcutsUiTest.kt` add a matrix. Each case: select a file (mouse click on the row, not keyboard), do the preceding action, send `Key.Spacebar` to the root, assert `state.quickLook != null`:
   - a) click a file, Space (control case);
   - b) click a file after clicking a sidebar item;
   - c) after clicking a toolbar button (back/forward/view mode);
   - d) after clicking a tab;
   - e) after a context menu opened and was dismissed with Escape;
   - f) after the Open With dialog opened and was cancelled (the user's screenshot flow);
   - g) after a context-menu action ran (e.g. Copy);
   - h) in the folder with a **folder** selected (Quick Look overlay supports folders).
2. Any failing case shows the cause. The expected failures are "focus stayed in a non-list zone" (`FocusCoordinator.nonListZoneFocused`, the early return in `AppRoot.onKey` ~l.728–746). Fix at the source, not in `onKey`:
   - In `ui/list/FileList.kt`, where a row/background receives a primary pointer press (the row `mouseGestures` `onClick` and the empty-area click path; ~l.895–935 and the call sites at ~344–384), call the coordinator's "focus the list" function (`focusFileList()`; read `FocusCoordinator.kt` for the exact name and make sure it does not scroll or change selection).
   - After a dialog closes (`dismissDialog`) and after `menu.finishExit()`: call `reclaimFocus()` that `AppRoot` already has (read it).
   - Do **not** make Space activate Quick Look while a text field or button genuinely has focus (Space must keep activating buttons there).
3. Keep `Ctrl+Space` (toggle selection) and `Key.Spacebar -> vm.toggleQuickLook()` as they are (`AppRoot.kt` ~l.698, ~l.761).
4. **Stop condition:** if the whole matrix passes before any fix, do not invent a fix. Ask the user for the exact steps (which view mode, which folder, what was focused, any dialog) and report that the code path was verified.

| Step | Status |
|------|--------|
| Matrix tests written | ☐ |
| Failures identified (list which) | ☐ |
| Focus fix applied, matrix green | ☐ |
| If nothing failed: user asked for exact repro | ☐ |

---

## 10. Phase 7: Open With (item 7)

### 10.1 Dialog layout (`ui/dialogs/Dialogs.kt` `OpenWithDialog`, ~l.163)

Replace `AlertDialog` with `BasicAlertDialog` + `Surface` so no empty confirm slot is reserved:

```kotlin
BasicAlertDialog(onDismissRequest = onDismiss) {
    Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp, modifier = Modifier.width(OPEN_WITH_DIALOG_WIDTH)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp)) {
            Text(stringResource(R.string.action_open_with), style = MaterialTheme.typography.headlineSmall)
            Text(FsPath.name(d.path), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (browsing) { /* search field, padding(top = 16.dp) */ }
            LazyColumn(Modifier.padding(top = 12.dp).weight(1f, fill = false).heightIn(max = OPEN_WITH_LIST_MAX_HEIGHT) ... ) { /* rows unchanged */ }
            if (showAlways) { /* the "always" checkbox row, padding(top = 4.dp) */ }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    }
}
```
- Remove both `HorizontalDivider`s. Bottom padding is 12 dp because the button row carries its own 8 dp; the visual weight top and bottom is then equal.
- Keep the fixed `320.dp`-style height only for the browsing list; otherwise `heightIn(max)` so a short list gives a short dialog (the screenshot had two apps and a huge gap).
- Keep the "always use this app for <type>" checkbox, but under the list and hidden for `inode/directory` (already so).
- Keep `OpenWithRow` and `loadAppIcon`. Extract the icon loading into an `AppIcon(app, size)` composable in `Dialogs.kt` with a small in-memory cache (`HashMap<File, ImageBitmap?>`, max 64 entries) because the submenu (10.4) reuses it.
- `DialogsUiTest` and `ViewportAndDialogLayoutGuardTest`: keep their assertions on texts and sizes; update only if a layout assertion breaks, and say which.

### 10.2 Folders

- `BrowserViewModel.openWith()` (~l.1358): allow directories: `selectedEntries(hidden).singleOrNull()?.takeIf { !it.isServer && !it.isShare && (!it.isDir || FsPath.isLocalFile(it.path)) }`.
- `fileMenu` (~l.767): condition becomes `single && !entry.isServer && !entry.isShare && (!entry.isDir || FsPath.isLocalFile(entry.path))`.
- `ui/chrome/CommandPalette.kt` (~l.296): drop `!one.isDir` the same way.
- `DesktopOpen.appsFor` already works for directories (`gio info` → `inode/directory`; `gio mime inode/directory` lists file managers and editors; `gio launch <app>.desktop <dir>` opens it). No change. Add a unit test for `typeDescription("inode/directory", …)` fallback if it is missing.

### 10.3 Recent apps (`data/recent/RecentApps.kt`, new, + `RecentAppsTest`)

```kotlin
object RecentApps {
    private const val RECENT_APPS_MAX = 5
    /** `type<TAB>id,id,id` per line. */
    fun parse(raw: String?): Map<String, List<String>>
    fun serialize(map: Map<String, List<String>>): String
    /** [id] moved to the front for [type], de-duplicated, capped. */
    fun push(map: Map<String, List<String>>, type: String, id: String): Map<String, List<String>>
}
```
- `Settings.kt`: `var recentOpenWith: Map<String, List<String>>` stored in one string key `recentOpenWith` (same pattern as `uiPrefs`; use `p.getString`/`p.edit().putString(...).apply()`).
- `BrowserViewModel.openWithApp`: after launching (also when `setDefault`), `settings.recentOpenWith = RecentApps.push(settings.recentOpenWith, type, app.id)` when `type.isNotEmpty()`. Read how `Settings` is reached from the view model (`mimeDefaults` pattern) and keep tests from writing the real file (inject like `mimeDefaults`).
- Tests: parse/serialize round trip, empty/garbage input, push moves to front, de-dups, caps at 5, types isolated.

### 10.4 Submenu "Open with ▸" in the context menu

1. `MenuEntry.Item` gets `val leading: (@Composable () -> Unit)? = null`; `ContextMenuItemRow` draws it (20.dp box) instead of `icon` when set.
2. VM: `val openWithApps = mutableStateMapOf<String, AppsForType>()` and `fun prefetchOpenWith(path: String)`: if absent, launch on `Dispatchers.IO` → `DesktopOpen.appsFor(path)` → put. Clear the map when it exceeds 50 entries. Call it from `fileMenu` (when building the entry for a single selection) and from the keyboard route that opens the menu.
3. `fileMenu` replaces the plain item with:
```kotlin
add(MenuEntry.Item(
    label = vm.str(R.string.action_open_with), icon = Icons.Outlined.AppRegistration,
    submenu = { openWithSubmenu(vm, entry.path) },
    action = { vm.openWith() },        // Enter on the parent / non-submenu activation opens the full dialog
))
```
4. `openWithSubmenu(vm, path): List<MenuEntry>` (top-level function in `ContextMenus.kt`):
   - `val found = vm.openWithApps[path]`. If null → one disabled item "Loading…" (the `derivedStateOf` in §7.2 refreshes it when the map fills).
   - Order: default app (label + " (Default)"), then recents for `found.type` that still exist in `found.all`, then the other `found.apps`; de-dup by id; cap `SUBMENU_APPS_MAX`.
   - Each item: `leading = { AppIcon(app, 20.dp) }`, action `vm.openWithApp(app, path, type = found.type, description = found.description)`.
   - Then `MenuEntry.Divider` and "Choose another application…" (`R.string.open_with_other` already exists) → `vm.openWith()`.
   - If `found.apps` and `found.all` are both empty: only the "Choose another application…" item is shown disabled-free; the dialog then shows "no application" (existing toast path).
5. Keyboard: Right arrow already expands a submenu (`expandKey` in `MenuHost`); Enter on the parent runs `action` (dialog).
6. Performance: `appsFor` spawns `gio` twice and scans every `.desktop` file. Measure once on this machine; if > 150 ms add a 10 s TTL memo of `desktopIndex(applicationDirs)` inside `DesktopOpen` (control-panel constant, with a test that the memo expires).

### 10.5 Strings

`app/src/main/res/values/strings.xml`: add `open_with_loading` ("Loading…"), `open_with_default_suffix` ("Default"), reuse `open_with_other`. Strings are generated; run the normal build.

| Step | Status |
|------|--------|
| Dialog rebuilt (no dividers/empty slot), screenshot compared | ☐ |
| `AppIcon` + cache | ☐ |
| Folders: VM, fileMenu, palette | ☐ |
| `RecentApps` + Settings + tests | ☐ |
| `MenuEntry.Item.leading` + row drawing | ☐ |
| `prefetchOpenWith`, `openWithSubmenu`, parent item | ☐ |
| Manual (§12): submenu shows icons, default first; folder shows file managers/editors | ☐ |

---

## 11. Phase 8: "Open Terminal here" (item 8)

### 11.1 Setting

- `data/browse/Models.kt` `UiPrefs`: `val openTerminalHere: Boolean = true,` (documented: "Offer Open Terminal here in right-click menus").
- `data/settings/Settings.kt` `uiPrefs`: read `p.getBoolean("openTerminalHere", true)`, write `.putBoolean("openTerminalHere", v.openTerminalHere)`.
- `data/UiPrefsTest.kt`: default is true; round trip through Settings.
- `ui/dialogs/SettingsDialog.kt`, `FilesAndViewSettingsContent` (~l.753): new card after "Browsing":
```kotlin
SettingsCard(title = "Context menu options") {
    SettingsToggleRow(
        title = "Show “Open Terminal here”",
        subtitle = "Adds it to the right-click menu of empty folder space and folders",
        checked = uiPrefs.openTerminalHere,
        onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(openTerminalHere = on) } },
    )
}
```
  (`uiPrefs` is defined a few lines below the Browsing card; move that `val` above the new card. Copy the exact `updateUiPrefs` call form used by the "Mouse wheel" card.) `SettingsAndIntegrationsTest`: add a toggle test.

### 11.2 `platform/DesktopTerminal.kt` (new) + `DesktopTerminalTest`

```kotlin
object DesktopTerminal {
    // ── Control Panel ──
    /** Tried in order after $TERMINAL and xdg-terminal-exec. Every one starts in the process's working directory. */
    private val CANDIDATES = listOf("kitty", "alacritty", "foot", "wezterm", "ghostty", "konsole", "gnome-terminal", "ptyxis", "xfce4-terminal", "tilix", "xterm")

    /** The command to run: $TERMINAL, then xdg-terminal-exec, then the first installed candidate; null if none. */
    internal fun command(env: Map<String, String>, onPath: (String) -> Boolean): List<String>? { ... }

    /** Opens a terminal whose working directory is [dir]. [onError] runs on the main thread. */
    fun open(dir: String, onError: (String) -> Unit)
}
```
- `command`: `env["TERMINAL"]` split on whitespace if non-blank and its first word is `onPath`; else `xdg-terminal-exec` if on PATH; else first `CANDIDATES` on PATH; else null.
- `open`: check `File(dir).isDirectory` (else error "Folder not found"); `ProcessBuilder(command).directory(File(dir))`, remove `XDG_ACTIVATION_TOKEN`/`DESKTOP_STARTUP_ID` (same as `DesktopOpen`), discard output, don't wait; on null command call `onError("No terminal found. Set the TERMINAL environment variable.")`. Run on `Dispatchers.IO`; deliver errors with `withContext(Dispatchers.Main)` like `DesktopOpen.run`.
- Tests: `$TERMINAL` wins; `$TERMINAL` with arguments; `$TERMINAL` set but not installed falls through; `xdg-terminal-exec` before candidates; first candidate wins; nothing installed → null.

### 11.2b View model

`fun openTerminalHere(dir: String = tab.path) = DesktopTerminal.open(dir) { toast(it) }`. Only for `FsPath.isLocalFile(dir)` and a real folder (not virtual, trash, archives).

### 11.3 Menus

- `backgroundMenu` (`ContextMenus.kt` ~l.816) final `return listOf(...)` block: add, after "Open in new window":
```kotlin
) + (if (SharedUi.uiPrefs.value.openTerminalHere && FsPath.isLocalFile(tab.path) && !virtual && !FsPath.isZip(tab.path))
    listOf(item(vm.str(R.string.action_open_terminal_here), Icons.Outlined.Terminal) { vm.openTerminalHere(tab.path) })
else emptyList()) + (...existing OneDrive/Dropbox block...)
```
  Verify the real name of the shared prefs flow in `SharedUi.kt` (summary: `_uiPrefs` backing, public `uiPrefs`) and that `Icons.Outlined.Terminal` resolves; else use `Icons.Outlined.Code`.
- `fileMenu`: for a single local folder (`single && entry.isDir && FsPath.isLocalFile(entry.path)`), same item, `vm.openTerminalHere(entry.path)`.
- `CommandPalette.kt`: add `c("Open terminal here", "Open a terminal in this folder", null, Icons.Outlined.Terminal) { vm.openTerminalHere() }`, shown under the same conditions. This is the keyboard path. (No global shortcut: every sensible chord collides with something; ask the user if they want one.)
- `strings.xml`: `action_open_terminal_here` = "Open Terminal here".
- Tests: extend `QuickLookAndMenusCoverageTest` (or add `ContextMenuTerminalTest`): item present by default for a normal folder; absent when the pref is off; absent in Trash, archive, SMB root, collection views.

| Step | Status |
|------|--------|
| `UiPrefs`/`Settings`/`UiPrefsTest` | ☐ |
| Settings card "Context menu options" + test | ☐ |
| `DesktopTerminal` + tests | ☐ |
| Background + folder menu items, palette entry, string | ☐ |
| Menu tests | ☐ |

---

## 12. Phase 9: manual verification (headless monitor, frames)

Only after `./gradlew :app:build` passes. Use the scratchpad; never the real screen.

1. Create a headless output: `hyprctl output create headless`; note its name.
2. Start the scratch app with the isolated config flags (§0 rule 10) on the scratch folder `$S/demo` (a few files, a few empty folders, one `.zip`, one subfolder tree three deep).
3. **Prove placement**: `hyprctl clients -j` must show the scratch window's monitor is the headless one (use Hyprland 0.57 Lua syntax: `hyprctl dispatch 'hl.dsp.window.move({ monitor = "HEADLESS-2", window = "address:0x…" })'`). If not, stop.
4. Wrap every input in the focus guard from `h.sh` (abort if the active window pid is not the scratch app).
5. Record: `wf-recorder -o <headless> -f rec.mp4`, then `ffmpeg` a frame sheet at 60 fps for the interval.
6. Checks, each judged from the frame sheet (state the settle time you measured):
   - sidebar hover: fast sweep over six rows → highlight visible on most;
   - tree expand: block grows as one, rows not individually; collapse folds bottom-first, ≤ ~200 ms;
   - tab close (middle tab): shrinks, neighbours slide once, no jump; tab open: widens;
   - context menu: open ≥ 5 distinct frames; close fades and shrinks;
   - Space: select a file by click, press a **real** key with `ydotool key 57:1 57:0` (not `wtype`, which misbehaves under XWayland) → Quick Look appears; repeat after cancelling Open With;
   - Open With: dialog balanced; folder has "Open with ▸" with icons; "Open Terminal here" appears on empty space and folders, and disappears when the setting is off;
   - settings off: with "Animations" master off, none of the above animate.
7. Cleanup: kill the scratch app, `hyprctl output remove <headless>`, leave the user's windows, focus and cursor as they were. Do **not** drag anything.

| Step | Status |
|------|--------|
| Window proven on headless monitor | ☐ |
| Each check in step 6 recorded with evidence | ☐ |
| Cleanup done | ☐ |
| `./gradlew :app:build` passes | ☐ |

---

## 13. Files touched (summary)

New: `data/browse/GhostTracker.kt`, `data/recent/RecentApps.kt`, `platform/DesktopTerminal.kt`, tests `GhostTrackerTest`, `RecentAppsTest`, `DesktopTerminalTest`, `MotionHoverTest`.
Modified: `ui/Motion.kt`, `ui/chrome/Sidebar.kt`, `ui/chrome/TitleBar.kt`, `ui/list/ContextMenus.kt`, `ui/dialogs/Dialogs.kt`, `ui/browser/BrowserViewModel.kt`, `ui/list/FileList.kt`, `ui/browser/AppRoot.kt` (only if Phase 6 needs it), `ui/chrome/CommandPalette.kt`, `ui/dialogs/SettingsDialog.kt`, `data/fs/BlockDevices.kt`, `data/browse/Models.kt`, `data/settings/Settings.kt`, `res/values/strings.xml`, existing tests named in the phases.

---

## 14. Grilling the plan

### Round 1 (applied above)

1. *Will `menu.dismiss()` break tests and callers that read `offset`?* Yes, if `offset` stayed set during the exit. Fixed: `offset` goes to null immediately; the exit is drawn from `ExitingMenu`.
2. *A dismissed menu's action fights the popup for keyboard focus.* Fixed with `dismiss { action }` running after the exit; immediate when no host or animations off.
3. *Closing a tab would animate twice (ghost shrink + slide compensation).* Fixed with `ghostsBefore` and the `ghostCaused` guard.
4. *Plain recomposition of `Sidebar` would call `sync` again and drop the ghosts early.* Fixed: `sync` returns the cached result when the input lists are equal.
5. *Ghost rows registering as focus targets or taking clicks.* Fixed with `SidebarItem(ghost = true)`.
6. *`appsFor` blocks (two `gio` spawns + scanning `.desktop` files).* Fixed: async prefetch into a state map; submenu shows "Loading…" and refreshes via `derivedStateOf`; TTL memo only if measured slow.
7. *Animations turned off must mean no ghost and no delay.* Stated as rule 7; `keepGone = animate`, `animateExit` flag.

### Round 2 (applied above)

1. *Read-only retry could hide a real authentication problem.* Fixed: `shouldRetryReadOnly` excludes auth/dismissed/busy/already-mounted; the first (read-write) reason is the one reported.
2. *A second Polkit prompt for the retry.* Noted as an unverifiable limit; `auth_admin_keep` normally avoids it; the user tests it.
3. *Terminal launch from the JVM.* Most terminals inherit the working directory, so `ProcessBuilder.directory` avoids per-terminal flags; `$TERMINAL`, `xdg-terminal-exec`, then candidates; the stale activation token variables are removed.
4. *"Open with" on a folder from a remote or archive path.* Limited to local folders; files keep the existing staging path.
5. *Space bug not reproduced.* Made test-first with a stop condition instead of guessing a fix.
6. *Spring settle times are guesses.* Each animation phase measures from frames; fall back to `tween(~160 ms)` if a spring is slower than stated.
7. *Hover helper depends on Oklab behaviour of `Color.VectorConverter`.* Covered by pure helper tests and the fast-sweep frame check.

---

## 15. Open questions for the user (do not block on them)

1. The Space bug: if the matrix passes, which view mode/folder/focus were you in?
2. Do you want a keyboard shortcut for "Open Terminal here" (none assigned, palette only)?
3. Item 4 said "right click context menu **opening**": this plan improves both opening and closing.
