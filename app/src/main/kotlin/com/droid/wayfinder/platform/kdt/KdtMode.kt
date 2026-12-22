// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import com.droid.wayfinder.data.browse.UiPrefs
import com.droid.wayfinder.platform.AppDirs
import com.droid.wayfinder.platform.Trace
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.jetbrains.desktop.linux.KotlinDesktopToolkit
import org.jetbrains.desktop.linux.LogLevel

/**
 * Chooses, once and first thing in main(), between the AWT window (X11) and the kotlin-desktop-toolkit host
 * (a native Wayland window, docs/kdt-wayland-plan.md). Every failure falls back to the AWT window.
 */
object KdtMode {
    // ── Control Panel ──────────────────────────────────────────────────────
    private const val KDT_VERSION = "0.0.90"
    /** Bump when packaging/kdt-native.sh changes the library, so an older unpacked copy is not reused. */
    private const val PATCH_REVISION = "p1"
    private const val LIBRARY = "libdesktop_linux_x64.so"
    /** Where app/build.gradle.kts puts the patched library in the jar. */
    private const val LIBRARY_RESOURCE = "/kdt/$LIBRARY"
    /** `-Dwayfinder.backend=wayland` or `x11` overrides the setting (testing, bug reports). */
    private const val BACKEND_PROPERTY = "wayfinder.backend"
    private val X64 = setOf("amd64", "x86_64")

    // ── State ──────────────────────────────────────────────────────────────
    /** True when this run uses KDT windows. Never changes after [start]. */
    @Volatile var active = false
        private set

    // ── Decision ───────────────────────────────────────────────────────────

    /** Whether to try the native window. Lower memory mode keeps the AWT window, which can draw on the CPU. */
    fun decide(backend: String?, setting: Boolean, lowMemory: Boolean, waylandDisplay: String?, osArch: String?): Boolean = when {
        waylandDisplay.isNullOrEmpty() || osArch !in X64 -> false
        backend == "x11" -> false
        backend == "wayland" -> true
        else -> setting && !lowMemory
    }

    /** Call first in main(), before anything touches AWT. Leaves [active] false whenever something is missing. */
    fun start(prefs: UiPrefs) {
        val wanted = decide(
            System.getProperty(BACKEND_PROPERTY), prefs.nativeWayland, prefs.lowMemory,
            System.getenv("WAYLAND_DISPLAY"), System.getProperty("os.arch"),
        )
        if (!wanted) return
        if (!shadowLoaded()) return fallBack("Compose's Actuals_desktopKt was loaded instead of Wayfinder's")
        if (KdtMode::class.java.getResource(LIBRARY_RESOURCE) == null) return fallBack("this build has no KDT library (packaging/kdt-native.sh)")
        runCatching {
            loadLibrary()
            KdtHost.create()
        }.onFailure { return fallBack(it.message ?: it.javaClass.simpleName) }
        System.setProperty("java.awt.headless", "true")
        active = true
        Trace.mark("kdt host ready")
    }

    private fun fallBack(reason: String) = println("wayfinder: no native Wayland window ($reason); using X11")

    /** Wayfinder's own Actuals.desktop.kt (androidx/compose/ui) won over Compose's: only it has this field. */
    private fun shadowLoaded() = runCatching {
        Class.forName("androidx.compose.ui.Actuals_desktopKt").getField("WAYFINDER_SHADOW")
    }.isSuccess

    /** KDT loads its library from a folder: unpack it once per version into the cache. */
    private fun loadLibrary() {
        val folder = File(AppDirs.cache, "kdt/$KDT_VERSION-$PATCH_REVISION")
        val library = File(folder, LIBRARY)
        if (!library.isFile) {
            folder.mkdirs()
            val part = File(folder, "$LIBRARY.part")
            KdtMode::class.java.getResourceAsStream(LIBRARY_RESOURCE)!!.use { Files.copy(it, part.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            Files.move(part.toPath(), library.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
        // KDT's Info lines are many (D-Bus handshakes, EGL setup): with tracing on they go to native.log only.
        KotlinDesktopToolkit.init(
            libraryFolderPath = folder.toPath(),
            logFilePath = File(folder, "native.log").toPath(),
            consoleLogLevel = LogLevel.Warn,
            fileLogLevel = if (Trace.enabled) LogLevel.Info else LogLevel.Warn,
        )
    }
}
