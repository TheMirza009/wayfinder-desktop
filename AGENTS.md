# Agent instructions

## Rules of execution
- Never run git commands yourself unless they're read-only.
- For rules of execution follow [Claude.md](docs/workflows/claude.md).
- When writing widgets follow [Clean Monolith.md](docs/workflows/clean_monolith.md).
- When writing business logic follow [Class Refactor.md](docs/workflows/class_refactor.md).

Read and follow the [Contributing guidelines](CONTRIBUTING.md) in full before making any changes.

## Bug tracker
Whenever a bug or missing feature is mentioned by the user or discovered while working, add it to [BUG TRACKER.md](BUG%20TRACKER.md) right away, before or alongside any fix, following the rules at the top of that file. When its status changes (fixed, workaround, not a bug), update that row instead of adding a new one, and name the test that covers it. The tracker is the checklist for retesting the app if it ever moves to another language or toolkit.

## Release notes
Every version needs `docs/release-notes/<version>.md`, named after `packageVersion` in [app/build.gradle.kts](app/build.gradle.kts). The release workflow publishes it and fails without it. The agent working on the version writes it:
- Create the file when `packageVersion` changes, and update it alongside each change users will notice.
- Cover everything since the last release published on this fork, not just the last commit. Check the changes themselves, the git log and the bug tracker.
- Write for people who use Wayfinder, not developers: what changed for them, in plain words, with no file names, class names or bug IDs. Put data-loss and security fixes first, and list known issues honestly.
- Leave out the title and install steps: the workflow adds them.

## About this fork
This fork is porting Wayfinder from Android to a desktop-only Compose Desktop (JVM) app for Linux (Windows later). It is not Kotlin Multiplatform, so don't use the `kmp-migration` skill or keep code just for Android compatibility.

Before finishing any change, run this and make sure it passes:
- `./gradlew :app:build`
