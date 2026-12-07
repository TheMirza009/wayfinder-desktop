# RULES.md

> [!NOTE]  
> 🏷️ **Version:** `1.0` &nbsp;|&nbsp; 📅 **Last Updated:** `2026-08-04` &nbsp;|&nbsp; ⚡ **Status:** `Active`

The comprehensive ruleset for code implementations for AI Agents and LLMs. This Markdown document combines `Claude.md`, `Clean_Monolith.md` & `Class_Refactor.md` to create a single pullable file. 

<br> 

# 1. CLAUDE.md



Behavioral guidelines to reduce common LLM coding mistakes. Merge with project-specific instructions as needed.



**Tradeoff:** These guidelines bias toward caution over speed. For trivial tasks, use judgment.



## 1. Think Before Coding



**Don't assume. Don't hide confusion. Surface tradeoffs.**



Before implementing:
- State your assumptions explicitly. If uncertain, ask.
- If multiple interpretations exist, present them - don't pick silently.
- If a simpler approach exists, say so. Push back when warranted.
- If something is unclear, stop. Name what's confusing. Ask.



## 2. Simplicity First



**Minimum code that solves the problem. Nothing speculative.**



- No features beyond what was asked.
- No abstractions for single-use code.
- No "flexibility" or "configurability" that wasn't requested.
- No error handling for impossible scenarios.
- If you write 200 lines and it could be 50, rewrite it.



Ask yourself: "Would a senior engineer say this is overcomplicated?" If yes, simplify.



## 3. Surgical Changes



**Touch only what you must. Clean up only your own mess.**



When editing existing code:
- Don't "improve" adjacent code, comments, or formatting.
- Don't refactor things that aren't broken.
- Match existing style, even if you'd do it differently.
- If you notice unrelated dead code, mention it - don't delete it.



When your changes create orphans:
- Remove imports/variables/functions that YOUR changes made unused.
- Don't remove pre-existing dead code unless asked.



The test: Every changed line should trace directly to the user's request.



## 4. Goal-Driven Execution



**Define success criteria. Loop until verified.**



Transform tasks into verifiable goals:
- "Add validation" → "Write tests for invalid inputs, then make them pass"
- "Fix the bug" → "Write a test that reproduces it, then make it pass"
- "Refactor X" → "Ensure tests pass before and after"



For multi-step tasks, state a brief plan:
```
1. [Step] → verify: [check]
2. [Step] → verify: [check]
3. [Step] → verify: [check]
```



Strong success criteria let you loop independently. Weak criteria ("make it work") require constant clarification.



---



**These guidelines are working if:** fewer unnecessary changes in diffs, fewer rewrites due to overcomplication, and clarifying questions come before implementation rather than after mistakes.

___
<br> 
<br> 

# 2. CLAUDE_FLUTTER_UI.md

Companion to `CLAUDE.md`. Applies specifically to Flutter UI refactoring tasks.
These rules **extend** the base guidelines — they do not replace them.
When a conflict arises, the more restrictive rule wins.

---

## Flutter UI Refactor: Monolith Structure Rules

The goal is a **clean, readable monolith** with extracted business logic
but fully inline UI components. Every rule below exists to prevent the
most common LLM mistake in Flutter refactors: over-extraction.

---

## Rule 1 — Widget Extraction Threshold

**Default: keep everything inline. Extract only when forced.**

A widget may only be extracted into a separate class or method if **both**
of the following are true:

- The **exact same widget subtree** — same structure, same props, same
  styling — appears **3 or more times** within the file, AND
- That extracted widget is (or will be) **used in at least one other
  file** in the codebase.

If only one condition is met, keep it inline.

### What "exact same" means

Identical means structurally identical. Two `Container` widgets with
different colors or different children are **not** the same widget.
Do not extract to "reduce nesting" or "improve readability" — those
are style opinions, not duplication.

### Failing examples (do NOT extract these)

```dart
// ❌ Appears twice — below threshold. Keep inline.
Padding(
  padding: const EdgeInsets.all(16),
  child: Text('Section Title', style: titleStyle),
)

// ❌ Appears 3 times but only in this one file — keep inline.
// Extraction adds a class that lives nowhere else.
_buildSectionDivider() // do not create this
```

### Passing example (extraction allowed)

```dart
// ✅ Appears 4 times across 3 files → extract to _CountBadge widget
Container(
  padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1),
  decoration: BoxDecoration(color: kGold, borderRadius: BorderRadius.circular(8)),
  child: Text('$count', style: badgeStyle),
)
```

---

## Rule 2 — What to Extract (Whitelist)

Only these two categories may leave the widget tree:

### 2a. Event handlers

Any `onTap`, `onPressed`, `onChanged`, `onSubmitted`, or gesture callback
that contains **more than one statement** must be extracted as a named
method on the `State` or widget class.

```dart
// ✅ Correct — handler extracted, widget stays inline
void _onSubmit() {
  if (!_formKey.currentState!.validate()) return;
  widget.onSetupComplete(_urlController.text.trim());
}

// In the tree:
ElevatedButton(
  onPressed: _onSubmit,
  child: const Text('Launch'),
)

// ❌ Wrong — single-statement handlers must stay inline
void _onClose() => Navigator.pop(context); // do not extract this
```

### 2b. Reused constants and styles

Any literal value (color, padding, `TextStyle`, `BoxDecoration`) that
appears **more than once** in the file must be extracted as a `const`
at the top of the file or inside the class.

```dart
// ✅ Correct — appears 4 times, extract as const
const _inputFill = Color(0xFF1E3F80);
const _labelStyle = TextStyle(color: Colors.white70, fontSize: 13);

// ❌ Wrong — appears once, leave it inline
const TextStyle(color: Colors.white70, fontSize: 13) // keep inline
```

---

## Rule 3 — Widget Tree Structure Requirements

### 3a. One uninterrupted tree

The `build` method must return a **single, uninterrupted widget tree**
from top to bottom. No helper methods (`_buildHeader()`, `_buildBody()`,
`_buildFooter()`). No splitting the tree across multiple methods and
reassembling with variables.

```dart
// ❌ Wrong — tree is split
Widget build(BuildContext context) {
  final header = _buildHeader();      // do not do this
  final body   = _buildBody();        // do not do this
  return Column(children: [header, body]);
}

// ✅ Correct — one continuous tree
Widget build(BuildContext context) {
  return Scaffold(
    body: Column(children: [
      // HEADER
      Text('Title', style: _titleStyle),
      // BODY
      ListView.builder(...),
    ]),
  );
}
```

### 3b. Comment section markers

Divide the tree into logical sections using `//` comments at the
indentation level of the widgets they introduce. Use ALL CAPS.
Standard markers (adapt as needed):

```dart
// HEADER
// NAVIGATION / TABS
// SEARCH
// LIST / ITEMS
// ORDER ITEMS
// TOTALS
// PAYMENTS
// FOOTER
// LOADER
// ERROR STATE
// EMPTY STATE
// ACTION BUTTONS
// STATUS BANNER
```

There is no minimum or maximum number of markers. Use one wherever a
new logical section begins. Do not use markers for single-widget sections
that need no explanation.

### 3c. Const correctness

Apply `const` to every widget, constructor, and value that qualifies.
This is the **only** form of "optimization" that should be added during
a refactor unless explicitly asked for something else.

```dart
// ✅
const SizedBox(height: 24),
const Text('Hello', style: TextStyle(color: Colors.white)),

// ❌ — missing const where it is valid
SizedBox(height: 24),
Text('Hello', style: TextStyle(color: Colors.white)),
```

---

## Rule 4 — Optimization Targets (In Priority Order)

When refactoring, optimize in this order. Stop when the goal is met.
Do not optimize further than asked.

1. **Remove redundant wrappers.** A `Container` with no decoration, no
   constraints, and no margin/padding is a `SizedBox` or nothing.
   A `Padding` wrapping a widget that already has its own padding
   parameter is redundant. Delete these.

2. **Remove unnecessary nesting.** A `Column` with one child is not a
   `Column`. A `Center` wrapping a widget that is already centered by
   its parent is noise. Remove it.

3. **Reduce line count.** After removing redundant wrappers and
   unnecessary nesting, the line count should naturally drop. Do not
   artificially compress code onto fewer lines for its own sake —
   readability is the constraint.

4. **Const correctness.** See Rule 3c above.

5. **No speculative optimization.** Do not add `RepaintBoundary`,
   `AutomaticKeepAlive`, `ValueListenableBuilder`, or any other
   performance widget unless the task explicitly asks for it.

---

## Rule 5 — Absolute Prohibitions

These are never acceptable in a monolith refactor, regardless of
perceived benefit:

| Prohibited pattern | Why |
|---|---|
| `_buildX()` methods for one-time widgets | Splits the tree for no gain |
| `Widget get _header => ...` computed properties | Same as above |
| Extracting a widget used only once | Creates a class with no reuse value |
| Adding new abstractions not in the original | Violates CLAUDE.md §2 (Simplicity First) |
| Changing business logic during a UI refactor | Violates CLAUDE.md §3 (Surgical Changes) |
| Renaming existing methods or variables | Violates CLAUDE.md §3 |
| Adding error handling that wasn't there | Violates CLAUDE.md §2 |
| Changing state management patterns | Out of scope for a UI refactor |
| Reordering widget tree sections | Changes visual output; not permitted |

---

## Relationship to CLAUDE.md Base Rules

| CLAUDE.md rule | How it applies here |
|---|---|
| §1 Think Before Coding | Before extracting anything, verify it meets the 3-occurrence + multi-file threshold. State the count explicitly if uncertain. |
| §2 Simplicity First | The monolith **is** the simplest structure. Resist the instinct to break it up. Inline is simpler than extracted. |
| §3 Surgical Changes | Only touch code that directly serves the refactor goal. Do not clean up adjacent logic, fix unrelated bugs, or reformat unrelated sections. |
| §4 Goal-Driven Execution | Success criteria for a monolith refactor: (a) `build()` contains one uninterrupted tree, (b) no `_buildX()` methods exist, (c) identical UI output, (d) line count is equal or lower. |

---

## Verification Checklist

Before returning refactored code, confirm each item:

- [ ] `build()` returns a single uninterrupted widget tree
- [ ] No `_buildX()` helper methods were created
- [ ] No widget was extracted unless it appears 3+ times AND in multiple files
- [ ] All extracted widgets are used at their extraction site (no dead code)
- [ ] All multi-occurrence literals are extracted as `const`
- [ ] All event handlers with 2+ statements are extracted as named methods
- [ ] Single-statement handlers remain inline as lambdas
- [ ] `const` is applied wherever valid
- [ ] Redundant wrappers and unnecessary nesting have been removed
- [ ] Section comment markers are present and in ALL CAPS
- [ ] UI output is visually identical to the original
- [ ] No business logic was changed
- [ ] No adjacent unrelated code was touched
- [ ] Line count is equal to or lower than the original

---
<br>
<br>

# 3. Class Refactor Workflow

A step-by-step prompt structure for refactoring a class cleanly.
Apply KISS, DRY, and SOLID. Readability is the top priority.
Plan before touching code. Ask before assuming.

---

## Step 1 — Read & Analyse

Read the full file. Do not touch anything yet.
Identify and list issues under these four categories:

**DRY violations**
- Duplicated logic across methods (same pattern copy-pasted)
- Repeated log lines or guard clauses

**KISS violations**
- Methods doing more than one thing
- Complex control flow that a simpler structure could replace
- Magic numbers with no explanation

**SOLID violations**
- Single Responsibility: one method handling multiple concerns
- Open/Closed: logic that would need to change in multiple places for one config tweak

**Navigability**
- No section headers — a new reader has to scan the whole file to orient
- Related methods scattered rather than grouped

---

## Step 2 — Clarify Before Planning

Ask only what you genuinely cannot determine from the code.
Cap at 3 questions. Format them as numbered, direct questions.

Useful questions to consider:
- Is this asymmetric behaviour intentional or an oversight? (e.g. method A re-scans on miss, method B doesn't)
- Is this connection left open deliberately or should it be closed after the test?
- Does this timeout value reflect an intentional decision or just what worked at the time?

Do NOT ask about things you can determine by reading the code or related files.
If a question is about flow (e.g. "does X run before Y?"), read the callers first.

---

## Step 3 — Plan

Present the plan as a table or numbered list before writing any code.

**For extracted helpers**, use a table:

| New method | Responsibility | Used by |
|---|---|---|
| `_resolveX(...)` | what it does | which methods call it |

**For a Control Panel**, list every tuneable value:

| Constant name | Value | Where it was |
|---|---|---|
| `_someTimeout` | `5s` | `_methodName` |

**State explicitly:**
- What does NOT change (public API, unrelated logic)
- Whether any external class is affected

Get confirmation before proceeding.

---

## Step 4 — Control Panel

Every class that has tuneable configuration must have a Control Panel section.
Place it at the top of the class body, before fields.

Rules:
- All magic numbers, durations, sizes, ports, and retry counts go here as `static const`
- Group related constants under a sub-comment (e.g. `// USB — chunked dispatch`)
- Add a one-line comment on any non-obvious value explaining WHY it exists
- No constant that is used in only one place and is self-explanatory needs to be here — use judgment

Example:
```dart
// ── Control Panel ───────────────────────────────────────────────────────────
// All tuneable values live here. No need to dig into method bodies to adjust.

// USB — permission handshake
static const _usbPermissionPolls        = 24;                       // max iterations
static const _usbPermissionPollInterval = Duration(milliseconds: 500);
static const _usbPostConnectDelay       = Duration(milliseconds: 300);

// USB — chunked dispatch (prevents 64 KB buffer overflow on cheap printers)
static const _usbChunkSize              = 8192;                     // bytes per packet
static const _usbChunkDelay             = Duration(milliseconds: 40);

// Network
static const _networkDefaultPort        = 9100;
static const _networkPrintTimeout       = Duration(seconds: 5);
```

---

## Step 5 — Section Headers

Divide the class into named sections using comment banners.
A new reader should be able to orient in under 10 seconds.

Standard sections (use what applies, skip what doesn't):
```
// ── Control Panel ─────────────────────────────────────────────────────────
// ── Fields ────────────────────────────────────────────────────────────────
// ── Discovery ─────────────────────────────────────────────────────────────
// ── Connection test ───────────────────────────────────────────────────────
// ── <Transport/Domain> helpers ────────────────────────────────────────────
// ── Dispatch ──────────────────────────────────────────────────────────────
// ── <Transport> implementations ───────────────────────────────────────────
// ── Cash drawer / Side operations ─────────────────────────────────────────
```

Rules:
- Section names reflect what the methods DO, not what they are (prefer "Discovery" over "Public methods")
- Private helpers that serve one section sit inside that section, not at the bottom
- Keep related methods together — don't split a public method from its private helpers

---

## Step 6 — Naming

Every identifier must be self-evident. A reader should never have to guess what a variable holds. No abbreviations — spell out the noun. But don't over-qualify either; the surrounding code provides context.

**Loop variables:**
```dart
for (final d in deviceList)  →  for (final device in deviceList)
for (final p in printers)    →  for (final printer in printers)
for (final k in _keywords)   →  for (final keyword in _keywords)
```

**Local variables:**
```dart
final mgr = FlutterThermalPrinter.instance;  →  final manager = FlutterThermalPrinter.instance;
final res = await scan(...);                 →  final result  = await scan(...);
final ok  = await connect(...);              →  ok is fine — its meaning is obvious from context
```

**The guiding question:** could a reader misread this name, even briefly?
If yes, rename. If the surrounding code makes the meaning obvious, a short name is fine.
Single-letter names are only acceptable for `i` (loop index) and `e` (caught error).

**Log statements — 1 line or expanded, never 2:**

If the message fits on one line, keep it on one line:
```dart
AppLog.info('Printer', 'USB print: SUCCESS for "${activePrinter!.name}"');
```

If it doesn't fit, use the expanded form: call opens on its own line, tag and message indented +2, closing `);` back at base indent. This makes the log visually distinct as a self-contained block:
```dart
AppLog.info(
  'Printer',
  'USB print: connected, sending ${bytes.length} bytes '
  '(${(bytes.length / 1024).toStringAsFixed(2)} KB)...',
);
```

The indentation is always relative to the call site — +2 for the arguments, base for the closing paren:
```dart
// Inside a method body (4-space base):
    AppLog.info(
      'Printer',
      'message...',
    );

// Inside a try/if block (6-space base):
      AppLog.info(
        'Printer',
        'message...',
      );
```

When the message itself is too long for one string, split at the natural boundary between static description and dynamic values:
```dart
AppLog.info(
  'Printer',
  'USB print: sending ${bytes.length} bytes '   // ← static label + dynamic count
  '(${(bytes.length / 1024).toStringAsFixed(2)} KB)...',  // ← unit/format detail
);
```

Never split mid-phrase just to hit a line limit.

**Private method comments — `//` for utility, `///` for important helpers:**

Not all private methods are equal. Use the comment style to signal importance:

- `///` doc comment — for private methods that have meaningful contracts, non-obvious behaviour, or are the kind of thing a maintainer would want IDE hover-docs on (e.g. a helper that encapsulates a non-trivial algorithm or protocol step).
- `//` single-line comment — for private methods that are clearly named and exist purely to reduce duplication or keep a wrapper readable. One line only; if you need more than one line the method name is probably wrong.

```dart
/// Returns the cached native printer object for [device].
/// On a cache miss, clears the cache and re-runs discovery before retrying.
Future<ftp.Printer?> _resolveUsbTarget(PrinterDevice device) async { ... }

// Resolves the USB target, connects, and dispatches bytes in chunks.
Future<bool> _printUsb(List<int> bytes) async { ... }
```

Public methods always use `///`.

---

## Step 7 — Extract Helpers

When a method does more than one thing, extract each concern into a focused private method.
The original method becomes a wrapper that reads like a sequence of steps.

Rules:
- Each extracted method does exactly one thing and has a name that says what
- The wrapper method should read top-to-bottom like plain English
- If two methods share a pattern (resolve → connect → send), extract the shared parts so both use the same helper
- Do not extract a single-use, 3-line block just because it could be a method — only extract when it reduces duplication or meaningfully improves readability

Target shape of a wrapper after extraction:
```dart
Future<bool> _printUsb(List<int> bytes) async {
  final target = await _resolveUsbTarget(activePrinter!);
  if (target == null) return false;
  await _connectUsb(target);
  await _dispatchChunked(target, bytes);
  return true;
}
```

---

## Step 7 — Simplicity Check

Before finalising, ask for each method or pattern:
- Could a guard clause replace a nested condition?
- Could a ternary replace a two-branch if/else?
- Is there a Completer, StreamController, or Completer-based pattern that a simpler await or conditional achieves?
- Are there log lines duplicated across methods that a single extracted log helper or consolidation would fix?

Do not introduce abstractions to answer "yes" to these — only simplify if the result is obviously clearer.

---

## Step 8 — Inline Section Comments

Not every long method needs to be split into smaller helpers. Before extracting, ask:
- Is this method already a wrapper — calling helpers and routing through phases?
- Would extraction just rename a block without simplifying the logic?

If yes, **add inline `// —` section comments** instead. One comment per phase, placed directly above its block. A reader should be able to scan the comment lines alone and understand the full execution path.

```dart
Future<bool> printReceipt(ReceiptData receipt) async {
  // — guard: reject or deduplicate concurrent print requests
  if (_isPrinting) { ... }
  _isPrinting = true;

  try {
    // — setup: capture receipt state and resolve renderer
    _lastReceipt = receipt;
    ...

    // — route: no printer → preview fallback
    if (_activePrinter == null) { ... }

    // — route: multi-page WebView path
    if (useWebView && ...) { ... }

    // — single page: build bytes and dispatch
    final bytes = await _buildBytes(receipt, useWebView);
    ...
  }
}
```

**When to extract instead:**
If a loop body exceeds ~15 lines, extract it into a named helper. The loop then reads as: iterate → call helper → inter-iteration logic (delays, counters). The helper itself can use inline `// —` comments for its own phases (e.g. `// — render`, `// — dispatch`).

```dart
// _printMultiPage loop after extraction:
for (int i = 0; i < chunks.length; i++) {
  final pageNumber = i + 1;
  final ok         = await _printOnePage(receipt, chunks[i], pageNumber, totalPages);
  if (!ok) allOk = false;

  if (i < chunks.length - 1) {
    await Future.delayed(...);
  }
}
```

---

## Step 9 — Verify No Breakage

Before submitting:
- Confirm the public API (method names, signatures, return types) is identical
- Grep for usages of any method you renamed or moved
- Check if any other class imports or calls internal methods (should be none, but verify)
- Confirm that extracted constants have the same effective values as the magic numbers they replaced

---

## Principles Summary

| Principle | Applied as |
|---|---|
| **KISS** | Simpler control flow, no over-engineering, guard clauses over nesting |
| **DRY** | Shared helpers for duplicated patterns, single source for config values |
| **SOLID / SRP** | Each method has one job; wrapper orchestrates, helpers execute |
| **Readability first** | Section headers, control panel, descriptive method names, wrapper methods that read like steps |
| **Surgical changes** | Don't touch what isn't broken; every changed line traces to the task |


## Implementation plan

The following principles reign supreme when writing implementation plans:
Write a detailed implementation plan for it, do not chnage any code yet and ensure that the plan you write is clean, robust, performance optimized and efficient and follows DRY, KISS and SOC principles where applicable whereby you have to also ensure that abstraction is kept to an absolute minimum, questions are asked and the complexity of code is absolutely avoided where a simpler solution suffices. Write the plan, ready for hand-off to be implemented by a cheaper, non-reasoning model and increase code blocks to ensure proper execution in phases, after each phase, give a summary and status of the phases in the form of a table.

After an implementation plan is written, analyze the plan to find gaps, discrepancies, inconsistencis, oversights and contradictions in the plan that will cause compilation errors or UI breakages. Then update the plan based on that analysis before presenting the plan. This shall be known as "Grilling the plan". Do 2 rounds of such grilling each time you write a plan to harden it before presenting the plan.

If you cannot find clear instructions or a pathway leading to solve a problem, stop execution instead of trying to find a solution outside of the provided material and ask me directly when there is a blocker. Only proceed with searching outside of the provided material when explicitly told to do so. Do not attempt to searching the computer and repositories outside of the current project and specified files unless allowed to do so. If the need arises to do so, ask first.