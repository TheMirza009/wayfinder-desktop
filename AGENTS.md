# Agent instructions

## Rules of execution
- Never run git commands yourself unless they're read-only.
- For rules of execution follow [Claude.md](docs/workflows/claude.md).
- When writing widgets follow [Clean Monolith.md](docs/workflows/clean_monolith.md).
- When writing business logic follow [Class Refactor.md](docs/workflows/class_refactor.md).

Read and follow the [Contributing guidelines](CONTRIBUTING.md) in full before making any changes.

This fork is porting Wayfinder from Android to a desktop-only Compose Desktop (JVM) app for Linux (Windows later). It is not Kotlin Multiplatform, so don't use the `kmp-migration` skill or keep code just for Android compatibility.

Before finishing any change, run both of these and make sure they pass:
- `./gradlew assembleDebug`
- `./gradlew testDebugUnitTest`
