// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder

import com.droid.wayfinder.platform.FileDragOut
import androidx.compose.runtime.Composable
import kotlin.concurrent.thread
import java.util.concurrent.FutureTask
import kotlinx.coroutines.withTimeoutOrNull
import com.droid.wayfinder.ui.icuString
import com.droid.wayfinder.ui.installImageLoader
import com.droid.wayfinder.ui.runAotTraining
import com.droid.wayfinder.platform.AppDirs
import com.droid.wayfinder.data.StartupListing
import com.droid.wayfinder.data.Settings
import com.droid.wayfinder.data.FsPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.droid.wayfinder.data.FileUris
import com.droid.wayfinder.data.ThemeMode
import com.droid.wayfinder.platform.BackDispatcher
import com.droid.wayfinder.platform.LocalBackDispatcher
import com.droid.wayfinder.platform.Prefs
import com.droid.wayfinder.platform.Trace
import com.droid.wayfinder.ui.AppRoot
import com.droid.wayfinder.ui.BrowserViewModel
import com.droid.wayfinder.ui.LaunchOptions
import com.droid.wayfinder.ui.SharedUi
import com.droid.wayfinder.ui.theme.WayfinderTheme
import com.droid.wayfinder.ui.theme.wayfinderColorScheme
import javax.swing.UIManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Opens a new window ([path] = start folder, or null for Home). Provided to AppRoot by [main]. */
val LocalWindowOpener = staticCompositionLocalOf<(String?) -> Unit> { {} }

/** Closes the current window (the last tab was closed). */
val LocalWindowCloser = staticCompositionLocalOf<() -> Unit> { {} }

/** Starts a native drag of local files out of the current window. */
val LocalFileDragOut = staticCompositionLocalOf<(List<String>) -> Unit> { {} }

private val WINDOW_SIZE = DpSize(1360.dp, 1000.dp)

private data class WindowSpec(val id: Int, val options: LaunchOptions)

fun main(args: Array<String>) {
    Trace.mark("main")
    Runtime.getRuntime().addShutdownHook(Thread { Prefs.flush() })
    val startPath = args.firstOrNull()?.let(FileUris::startPath)
    // Slow first-time work runs beside window creation.
    val systemDarkTask = FutureTask(::readSystemDarkMode)
    thread(isDaemon = true) { systemDarkTask.run() }
    StartupListing.prefetch {
        val settings = Settings()
        FsPath.normalize(startPath ?: settings.tabs.getOrNull(settings.activeTab) ?: AppDirs.home.path)
    }
    // ICU's data takes long to load: do it off the UI thread, before the status bar needs it.
    thread(isDaemon = true) { icuString(R.string.item_count_plural, 2) }
    installImageLoader()
    Trace.timeUiThread()
    val systemDark = systemDarkTask.get()
    SharedUi.init()
    setNativeBackground(isDark(SharedUi.theme.value, systemDark))
    application {
        val windows = remember { mutableStateListOf(WindowSpec(0, LaunchOptions(startPath = startPath, deferBackgroundWork = true))) }
        val openWindow: (String?) -> Unit = { path ->
            windows += WindowSpec(
                (windows.maxOfOrNull { it.id } ?: 0) + 1,
                LaunchOptions(startPath = path, secondaryWindow = true, deferBackgroundWork = true),
            )
        }
        for (spec in windows) {
            key(spec.id) {
                WayfinderWindow(spec.options, systemDark, openWindow, onClose = {
                    windows.remove(spec)
                    if (windows.isEmpty()) exitApplication()
                })
            }
        }
    }
}

@Composable
private fun WayfinderWindow(options: LaunchOptions, systemDark: Boolean, openWindow: (String?) -> Unit, onClose: () -> Unit) {
    val back = remember { BackDispatcher() }
    // The window stays hidden until the first folder is composed, so no empty frame is shown.
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1_500)
        visible = true
    }
    // Hyprland sizes the window itself. Whatever size is asked for first shows black until Compose draws,
    // so ask for almost nothing there: the rest of the window already has the theme colour.
    val tiling = System.getenv("HYPRLAND_INSTANCE_SIGNATURE") != null
    val windowState = rememberWindowState(size = if (tiling) DpSize(1.dp, 1.dp) else WINDOW_SIZE)
    Window(
        onCloseRequest = onClose,
        visible = visible,
        state = windowState,
        title = "Wayfinder",
        // onKeyEvent (not onPreviewKeyEvent): runs only when nothing inside the window used the key (D17).
        onKeyEvent = { e -> e.type == KeyEventType.KeyDown && e.key == Key.Escape && back.dispatch() },
    ) {
        Trace.mark("window created")
        val vm = rememberWindowViewModel { BrowserViewModel(options) }
        Trace.mark("view model ready")
        LaunchedEffect(vm) {
            vm.state.first { it.tabs.isNotEmpty() && !it.active.loading }
            visible = true
        }
        LaunchedEffect(vm) {
            withTimeoutOrNull(3_000) { vm.state.first { it.tabs.isNotEmpty() && it.active.entries.isNotEmpty() } }
            withFrameNanos {}
            Trace.mark("first listing shown")
            withFrameNanos {}
            Trace.mark("first frame after listing")
            delay(1_000)
            vm.startBackgroundWork()
            // A window rule that floats Wayfinder leaves it at the size first asked for.
            if (window.width < 200 || window.height < 200) windowState.size = WINDOW_SIZE
            delay(2_000)
            Trace.thumbnailsSettled()
        }
        if (java.lang.Boolean.getBoolean("wayfinder.training")) LaunchedEffect(vm) {
            runAotTraining(vm)
            onClose()
        }
        val mode by SharedUi.theme.collectAsState()
        val dark = isDark(mode, systemDark)
        CompositionLocalProvider(
            LocalBackDispatcher provides back,
            LocalWindowOpener provides openWindow,
            LocalWindowCloser provides onClose,
            LocalFileDragOut provides { paths -> FileDragOut.start(window.rootPane, paths) },
        ) {
            WayfinderTheme(dark) {
                SideEffect { setNativeBackground(dark) }
                AppRoot(vm)
            }
            SideEffect { Trace.mark("first composition") }
        }
    }
}

private fun isDark(mode: ThemeMode, systemDark: Boolean) =
    when (mode) { ThemeMode.System -> systemDark; ThemeMode.Light -> false; ThemeMode.Dark -> true }

/**
 * The colour a window shows before Compose draws it, such as the area added when a tiling window manager
 * resizes it. The native window takes it from Swing's "control" colour (light grey) when it is created,
 * and later changes to the component's background don't reach it.
 */
private fun setNativeBackground(dark: Boolean) {
    UIManager.put("control", java.awt.Color(wayfinderColorScheme(dark).surfaceContainerLowest.toArgb()))
}

/** One ViewModelStore per window, cleared (so the view model's onCleared runs) when the window closes. */
@Composable
private inline fun <reified T : ViewModel> rememberWindowViewModel(crossinline create: () -> T): T {
    val store = remember { ViewModelStore() }
    DisposableEffect(store) { onDispose { store.clear() } }
    return remember(store) { ViewModelProvider.create(store, viewModelFactory { initializer { create() } })[T::class] }
}

// GNOME/GTK colour-scheme setting ('prefer-dark'); false when gsettings is missing.
private fun readSystemDarkMode(): Boolean = runCatching {
    val process = ProcessBuilder("gsettings", "get", "org.gnome.desktop.interface", "color-scheme").start()
    process.inputStream.bufferedReader().readText().contains("dark").also { process.waitFor() }
}.getOrDefault(false)
