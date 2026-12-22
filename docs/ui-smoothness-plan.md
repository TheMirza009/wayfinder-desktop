# Plan: selection and benchmark fixes, a smooth sidebar tree, and fewer full rebuilds

**For:** the agent that implements it. **Written:** 2026-12-22. **Tracker:** BT-033, BT-058 to BT-063.

The code in Phase 2 was built and measured in a copy of the project: all 446 tests passed there. The other phases have been read against the code but not compiled.

## 0. Rules

- Follow `AGENTS.md` and everything it links to. Run no git command that writes. Keep all uncommitted work that is already in the tree.
- Don't launch or install the app, don't run `packaging/*.sh`, and don't touch the user's windows.
- Before each Gradle run, check `pgrep -f install.sh`. If it prints anything, wait until it is gone. Run one Gradle command at a time.
- After each step run only that step's tests (`./gradlew :app:test --tests '*Name*' -q`). Run `./gradlew :app:build` once, at the end.
- New tests go in `app/src/test/kotlin/com/droid/wayfinder/`. Tests listed in `testsNotYetPorted` in `app/build.gradle.kts` aren't compiled. Keep their code in step with renames, but they prove nothing.
- Prove each new test: it must fail without the change and pass with it. Say in your report how you checked.
- **Stop and report** instead of improvising if a step needs a design this plan doesn't give, if an existing test fails for a reason you can't explain, or if a test can only pass by being weakened.

Source paths below are relative to `app/src/main/kotlin/com/droid/wayfinder/`.

## 1. What was measured

One frame at 60 Hz is 16.7 ms. These times come from a test that drives the real sidebar frame by frame with 70 folders in Home. An idle frame takes about 4 ms there.

| Sidebar tree | Today | With 2.1 and 2.2 |
|---|---|---|
| Expand, worst frame | 37–40 ms (every row built in the click frame) | 16 ms (Home low in the sidebar), 13 ms (Home at the top) |
| Collapse, worst frame | 19–20 ms, after a pause in which nothing moves | 11.6 ms, 14 ms |
| Rebuilt by one click | Title bar, toolbar, file list, dialogs, sidebar | Sidebar |

**Audit: what rebuilds the whole window?** Nearly every composable takes the whole `AppState`, so any change to it runs most of them again, about 5 ms a time. Rows skip when nothing about them changed.

| Change | How often | Decision |
|---|---|---|
| Sidebar tree | Every expand or collapse | Move out (2.1) |
| Address bar's folder index | First expand of each folder, startup, every refresh | Move out, off the UI thread (3.1) |
| Progress of a copy, move or delete | Up to 16 times a second | Move out (3.2) |
| Grid column count and page size | Several times during a resize | Move out (3.2) |
| Settings turned into JSON | Every step of a sidebar drag, on the UI thread | Off the UI thread, batched (3.3) |
| Window width in the toolbar | Every step of a window resize | Rebuild at breakpoints only (3.4) |
| Selection and arrow keys | Every click or key | **Leave.** The list, toolbar and status bar need it, and the frame takes about 12 ms, within budget |
| Text focus, dialogs, tabs, network scan | Rare | Leave |
| Drive list (`loadRoots`) | After each file operation | Not here: BT-064 |

## 2. Phases

### Phase 1: what the user sees

#### 1.1 The benchmark's score and device stay in the header (BT-058)

`ui/benchmark/BenchmarkUi.kt`, `BenchmarkResultDialog`. Move the `// SCORE` row, the `// DEVICE` row and the `if (deviceOpen)` text, unchanged, out of the scrolling column into the HEADER column, after the version line:

```kotlin
                    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                        // SCORE  (the existing Row)
                        // DEVICE (the existing Row)
                        // the existing if (deviceOpen) Text
                    }
```

- Put the first `HorizontalDivider(color = cs.outlineVariant)` between the header `Box` and the REPORT column, so it stays in place too. Give it `Modifier.padding(horizontal = 24.dp)`.
- Give the scrolling column's inner padding `top = 12.dp`.
- "Save as image" needs no change: it stitches the header and body layers. The divider won't be in the picture.

**Test** (`ui/BenchmarkResultDialogTest.kt`): "Smoothness score, out of 100" and "Device" have no ancestor with a scroll action; "Engine" has one (`hasAnyAncestor(hasScrollAction())`).

#### 1.2 Clear-selection X beside the action buttons (BT-059)

`ui/chrome/Toolbar.kt`. The X goes directly left of the first action (Cut, or Restore in the Trash) in a wide window and at tablet width. Below 600 dp nothing changes.

```kotlin
/** Below this width the toolbar uses its phone layout. */
private val COMPACT_TOOLBAR_WIDTH = 600.dp

@Composable
private fun ClearSelectionButton(vm: BrowserViewModel, colors: IconButtonColors) = SelectionActionButton(
    icon = Icons.Outlined.Close,
    tooltip = stringResource(R.string.tooltip_clear_selection),
    contentDesc = stringResource(R.string.palette_clear_selection),
    enabled = true,
    colors = colors,
) { vm.clearSelection() }
```

- `isCompact` becomes `wide < COMPACT_TOOLBAR_WIDTH`.
- `SelectionActions` (the pill): call `ClearSelectionButton(vm, colors)` before `SelectionActionButtons(...)`. Five 48 dp buttons plus 4 dp of padding are exactly `VIEW_TOGGLE_SLOT_WIDTH` (244 dp), so nothing beside it moves. Say so in a comment on that constant.
- `CompactSelectionBar`: `val clearFirst = wide < COMPACT_TOOLBAR_WIDTH`. Show the button before the text when `clearFirst`, otherwise between the text and `SelectionActionButtons`. When it isn't first, the text's start padding is 12 dp instead of 4 dp.

**Test** (new `ui/ClearSelectionButtonTest.kt`, whole `AppRoot` in a `Box` of a given width, as in `ResizeRecompositionTest`): select a file, then compare bounds.
- 1000 dp and 800 dp: the X's right edge equals Cut's left edge (±1 px), and clicking it empties the selection.
- 1000 dp: the "Address bar" node has the same left and right edge before and after selecting.
- 500 dp: the X is left of the "1 selected" text.

#### 1.3 A little more room between items (BT-060)

Use margins inside each item, not `Arrangement.spacedBy`: the scrollbar and wheel work from item heights. The margin sits outside `entryInteractions`, so a click there reaches `onEmptyClick`, which clears the selection.

`ui/list/FileList.kt`:

```kotlin
/** Empty space around each item. Clicking it clears the selection, so it must be wide enough to hit. */
private val TILE_MARGIN = 6.dp
private val ROW_MARGIN = 2.dp

/** What a grid cell adds to the tile size the user picked. */
private val TILE_CELL_EXTRA = TILE_MARGIN * 2 + 6.dp

/** Height of a list row with its margins. */
private const val ROW_HEIGHT_DP = 52f
```

- `GridCell`: `Modifier.padding(3.dp)` becomes `Modifier.padding(TILE_MARGIN)`. Both `s.gridSize.dp + 12.dp` become `s.gridSize.dp + TILE_CELL_EXTRA`. Tiles keep their size, and the gap goes from 6 to 12 dp.
- `EntryRow`: `.padding(horizontal = 8.dp)` becomes `.padding(horizontal = 8.dp, vertical = ROW_MARGIN)`. `MillerRow`: the same with its 6 dp. Rows stay 48 dp high with a 4 dp gap.
- `ListFit`: the row height `(if (details) 48f else 44f)` becomes `ROW_HEIGHT_DP`.
- `ui/list/Gestures.kt`: `WheelRowHeight` becomes `52.dp`, so a notch still scrolls whole rows.

**Test** (new `ui/ItemGapTest.kt`): with three files, in Grid and in Details, select one, click with the mouse at the midpoint between two neighbours, and expect an empty selection. Take the midpoint from the items' own bounds, not from the text's. Also expect a gap of at least 11 px in Grid and 3 px in Details.

#### Phase 1 status

| Step | Files | Status |
|---|---|---|
| 1.1 Benchmark header | `BenchmarkUi.kt` | Done |
| 1.2 Clear-selection X | `Toolbar.kt` | Done |
| 1.3 Item spacing | `FileList.kt`, `Gestures.kt` | Done |

---

### Phase 2: the sidebar tree (BT-033)

#### 2.1 The tree leaves `AppState`

`ui/browser/BrowserViewModel.kt`, below `_state`:

```kotlin
    // The sidebar tree lives outside [AppState]: expanding a folder must rebuild the sidebar, not the whole window.
    private val _tree = MutableStateFlow(TreeState())
    val tree: StateFlow<TreeState> = _tree.asStateFlow()
```

Remove `tree` from `AppState`. Every `_state.update { it.copy(tree = it.tree.copy(…)) }` becomes `_tree.update { it.copy(…) }`. The three places that drop a disconnected root (`leave`, OneDrive and Dropbox sign-out) call this first and keep the rest of their update (Dropbox has nothing left, so its update goes):

```kotlin
    /** Drops [root] and everything below it from the sidebar tree. */
    private fun pruneTree(root: String) = _tree.update { t ->
        t.copy(
            children = t.children.filterKeys { !FsPath.isWithin(root, it) },
            expanded = t.expanded.filterTo(HashSet()) { !FsPath.isWithin(root, it) },
        )
    }
```

`Sidebar` reads `val tree by vm.tree.collectAsState()` and passes it to `flatten` beside `s`. `AppBenchmark.kt` and the tests read `vm.tree.value`.

#### 2.2 Rows are built as the block reaches them

`ui/chrome/Sidebar.kt`. Two changes to the reveal: the animated block is as tall as the space **below the clicked folder**, not the whole sidebar; and an opening block's rows join the list only when its edge comes near them.

```kotlin
private const val TREE_ANIMATION_MARGIN_ROWS = 1

/** An opening block gets its rows as its edge reaches them, this many early, so one frame never builds them all. */
private const val TREE_REVEAL_LEAD_ROWS = 2

/** The least height of a tree row: a guess that is too low only animates a row or two too many. */
private val TREE_ROW_MIN_HEIGHT = 48.dp

// in RevealGroup
    private val reached by derivedStateOf {
        if (entering) ceil(progress.value * keys.size).toInt() + TREE_REVEAL_LEAD_ROWS else keys.size
    }

    /** False for a row of an opening block that its edge hasn't come near yet: the list doesn't have it so far. */
    fun isReached(key: String): Boolean = (index[key] ?: -1) < reached

// in TreeReveal
    /** The rows the list shows now: all of [rows], except those an opening block hasn't reached yet. */
    fun shown(rows: List<Ghosted<TreeRowData>>): List<Ghosted<TreeRowData>> {
        val g = group ?: return rows
        return rows.filter { g.isReached(it.item.revealKey()) }
    }

/** Every tree row's key in the list starts with this, so [rowsBelow] can tell them from pins and tags. */
private const val TREE_KEY = "tree"

/** How many tree rows fit on screen below the row of the folder [path]; all that fit when its row isn't on screen. */
private fun LazyListState.rowsBelow(path: String?, rowHeightPx: Float): Int {
    val info = layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { (it.key as? String)?.run { startsWith(TREE_KEY) && endsWith(":$path") } == true }
    val top = row?.let { it.offset + it.size } ?: info.viewportStartOffset
    return ceil((info.viewportEndOffset - top) / rowHeightPx).toInt().coerceAtLeast(0)
}
```

- `toggle` stores `toggledPath = path`; `sync` takes `roomBelow: (String?) -> Int` instead of `visibleRows` and calls it with `toggledPath`.
- The five tree sections use `items(treeReveal.shown(woven[N]), key = { "${TREE_KEY}N:${it.item.revealKey()}" })`. `shown` must be called inside the `LazyColumn` content, so its state read updates the list without recomposing `Sidebar`.
- Rewrite the comment on `TREE_ANIMATION_MARGIN_ROWS`: it describes the old behaviour.

**Test:** `ui/TreeRevealTest.kt` (written; three tests). A click rebuilds only the sidebar; no frame builds more than 5 rows; a collapse moves by the fourth frame. The last two failed on the old reveal.

#### Phase 2 status

| Step | Files | Status |
|---|---|---|
| 2.1 Tree outside the state | `BrowserViewModel.kt`, `AppState.kt`, `Sidebar.kt`, `AppBenchmark.kt` | Done |
| 2.2 Rows as they are reached | `Sidebar.kt` | Done |

---

### Phase 3: fewer full rebuilds, less on the UI thread

#### 3.1 The folder index, off the UI thread (BT-061)

`ui/browser/BrowserViewModel.kt`. Move `directoryIndex` and `directoryIndexing` out of `AppState`:

```kotlin
    // The address bar's folder index. Outside [AppState], like the tree, and changed off the UI thread.
    private val _directoryIndex = MutableStateFlow(DirectoryIndex.EMPTY)
    val directoryIndex: StateFlow<DirectoryIndex> = _directoryIndex.asStateFlow()
    private val _directoryIndexing = MutableStateFlow(false)
    val directoryIndexing: StateFlow<Boolean> = _directoryIndexing.asStateFlow()

    /**
     * Changes the folder index; [edit] gets the index and the sidebar roots of that moment. Edits run one at a time,
     * in order, so one queued before a server is removed can't bring its folders back afterwards.
     */
    private fun editIndex(edit: (DirectoryIndex, List<String>) -> DirectoryIndex): Job =
        viewModelScope.launch(indexEdits) { _directoryIndex.value = edit(_directoryIndex.value, allKnownRootPaths()) }
```

with `private val indexEdits = Dispatchers.Default.limitedParallelism(1)` as an instance field above it. Only `editIndex` may write `_directoryIndex`.

- Each `s.copy(directoryIndex = X)` becomes an `editIndex { index, roots -> X }`. Where the same update changes other fields, keep those in `_state.update`.
- `load` and `ensureChildren` keep their security check inside the edit, because roots can change meanwhile:

```kotlin
editIndex { index, roots -> if (isWithinKnownRoots(path, roots)) index.withChildDirectories(path, list, roots) else index }
```

- In `load`, call it after `updateTab(…applyLoadedEntries…)`, so the listing never waits for it. The old check that the tab still shows `path` goes: a folder that was listed is worth indexing.
- In `refreshDirectoryIndex`, the last merge is `editIndex { … }.join()` before `_directoryIndexing` turns false, so "not indexing" still means "the index is complete". `onShallowPass` checks the generation inside the edit.
- `leave` and the sign-outs queue their `removedWithin` **after** the state update that removes the root when there is one in the same function, and always in the same call, not from a later coroutine.
- `Toolbar.kt`, `PathBar`: `val directoryIndex by vm.directoryIndex.collectAsState()`, used where `s.directoryIndex` was.
- Tests: `ResizeRecompositionTest` waits on `vm.directoryIndexing.value`. In `ParserFuzzTest` use its `dirIndex` directly. In the tests that aren't compiled, only rename.

**Test** (`ui/browser/BrowserViewModelDesktopTest.kt`): after opening a folder with a subfolder, the index soon contains that subfolder; after deleting it for good through `confirmDelete`, the index soon doesn't.

#### 3.2 Progress and grid columns outside the state (BT-061)

- `_ops = MutableStateFlow<List<OpStatus>>(emptyList())` with a public `ops`, as in 2.1. `launchOp` updates it in its three places. `ContentCard` reads `val ops by vm.ops.collectAsState()` and uses it for the status bar's condition and `StatusSlice`; `FolderView` and `Pane` then skip, because their arguments are unchanged.
- `gridColumns` and `pageSize` become plain properties of `BrowserViewModel`. Nothing on screen shows them; only key handlers and one effect read them:

```kotlin
    /** Columns and rows on screen, for arrow keys and Page Up/Down. Plain fields: nothing drawn depends on them. */
    var gridColumns = 1; private set
    var pageSize = 10; private set
    fun setGridColumns(c: Int, page: Int) { gridColumns = c; pageSize = page }
```

**Test:** in `ResizeRecompositionTest`, add one that traces a call to `vm.setGridColumns(7, 9)` and expects the same `AppState` instance and nothing composed. For `ops`, removing the field from `AppState` is the proof.

#### 3.3 Settings are written off the UI thread, in batches (BT-062)

`platform/Prefs.kt`, `Editor.apply`:

```kotlin
        fun apply() {
            synchronized(values) {
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                if (writePending) return
                writePending = true
            }
            // Changes made before the writer gets here go out in the same write.
            writer.execute {
                write(synchronized(values) { writePending = false; JSONObject(values).toString() })
            }
        }
```

with `private var writePending = false // guarded by values` in `Prefs`. `flush()` still works: the pending write is ahead of it in the queue.

**Test** (new `platform/PrefsTest.kt`, in a temporary folder through `Prefs.open(name, dir)`): 500 changes to one key and one removal, then `Prefs.flush()`: the file holds the last value and not the removed key.

#### 3.4 The toolbar rebuilds at breakpoints only (BT-063)

`ui/chrome/Toolbar.kt`. Replace `BoxWithConstraints` with `BoxWithSizeClass`, handing the content a rounded width that compares the same way as the real one:

```kotlin
/** Every width at which the toolbar, the selection bar or the Recents filters look different. */
private val TOOLBAR_BREAKPOINTS = listOf(360, 440, 480, 600, 760, 960, 1000, 1120, 1160).map { it.dp }

/** [width] rounded so that it only changes at a breakpoint, yet is below, at or above each one just like [width]. */
internal fun toolbarWidthClass(width: Dp, fontScale: Float): Dp {
    val recents = (RECENTS_INLINE_CATEGORY_MIN_WIDTH_DP * fontScale.coerceIn(1f, 2f)).dp
    val passed = (TOOLBAR_BREAKPOINTS + recents).filter { it <= width }.maxOrNull() ?: return 0.dp
    return if (passed == width) passed else passed + 0.5.dp
}
```

`BoxWithSizeClass({ toolbarWidthClass(it.maxWidth.toDp(), fontScale) }, Modifier.fillMaxWidth().background(cs.surfaceContainerLow)) { wide -> … }`, and delete `val wide = maxWidth`. Everything inside stays.

**Tests:** (a) a plain test: for each breakpoint `b` and each width from 300 to 1300 dp in steps of 0.25, `<`, `==` and `>` against `b` give the same answer for the width and its class; skip widths within 0.5 dp above a breakpoint of another one (none today, so assert that). (b) In `ResizeRecompositionTest`, sweep the window from 990 to 970 dp and expect no composed name containing `.ui.chrome.Toolbar`. If `PathBar` or `SearchField` still appear, report which and why. Don't widen the change.

#### Phase 3 status

| Step | Files | Status |
|---|---|---|
| 3.1 Folder index | `BrowserViewModel.kt`, `AppState.kt`, `Toolbar.kt` | Done |
| 3.2 Progress, grid columns | `BrowserViewModel.kt`, `AppState.kt`, `FileList.kt`, `AppRoot.kt` | Done |
| 3.3 Settings writes | `Prefs.kt` | Done |
| 3.4 Toolbar width | `Toolbar.kt` | Done |

---

### Phase 4: finish

1. `./gradlew :app:build`. Report the test count, failures and skips from the XML results.
2. `BUG TRACKER.md`: set BT-033 and BT-058 to BT-063 to "Fixed (hand check pending)", with where and the test. Only for steps that are really done.
3. `docs/release-notes/3.4.0.md`, under Improved, in users' words: a clear-selection button beside the actions, a little more room between items, and a smoother window while files copy. Leave "Expanding Home in the sidebar can stutter" under Known issues until the user's benchmark confirms the fix.
4. Fill in the status tables here.

## 3. Hand check (the user)

1. Benchmark twice, with nothing else running. Target for "Expand and collapse Home": at most 0.3 missed/s and a worst frame of 25 ms. The panel resize and "Open a folder" rows should be no worse than before.
2. Expand and collapse Home, once near the top of the sidebar and once scrolled so it is near the bottom. Both should start at once, without a jump at the end.
3. Select a file in a wide, a tablet-width and a phone-width window. Check the X, and that nothing beside it moves.
4. Click between items in Grid, Details and Columns: the selection clears.
5. Scroll the benchmark result: score and device stay. Open the device details. "Save as image" still has everything.
6. Copy a large folder and scroll meanwhile. Progress still shows and Cancel works.
7. Type in the address bar right after opening a new folder: it is suggested.

## 4. Review log

**Round 1, does it compile and hold together?**
- The tests in `qa/` that cover the selection bar aren't compiled, so 1.2 needs its own test.
- Five 48 dp buttons plus padding are exactly the pill's slot. A sixth would push the toolbar.
- `spacedBy` would have made the scrollbar wrong, as it adds up item heights. Changed to margins.
- Removing the tree from the Dropbox update leaves an empty `copy()`. It is deleted.
- The Recents filter has its own breakpoint, which grows with the font size. Added to the toolbar's list.

**Round 2, what could break for the user?**
- An index edit could finish after a server was removed and bring its folders back into suggestions. All edits go through one queue and check the roots when they run.
- Indexing before showing a listing would slow folder opening. It now runs after.
- "Not indexing" could have become true before the last merge landed. The merge is awaited.
- A drop into the 4 dp gap between two folders goes to the open folder. That is how the grid behaves today, and dropping a file where it already is does nothing.
- Four more dp per row shows about 8 % fewer rows. If that is too much, change `ROW_MARGIN` and `ROW_HEIGHT_DP`.
