// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.droid.wayfinder.data.ThemeMode
import com.droid.wayfinder.platform.BackDispatcher
import com.droid.wayfinder.platform.LocalBackDispatcher
import com.droid.wayfinder.platform.Prefs
import com.droid.wayfinder.ui.AppRoot
import com.droid.wayfinder.ui.BrowserViewModel
import com.droid.wayfinder.ui.LaunchOptions
import com.droid.wayfinder.ui.SharedUi
import com.droid.wayfinder.ui.theme.WayfinderTheme

/** Opens a new window ([path] = start folder, or null for Home). Provided to AppRoot by [main]. */
val LocalWindowOpener = staticCompositionLocalOf<(String?) -> Unit> { {} }

/** Closes the current window (the last tab was closed). */
val LocalWindowCloser = staticCompositionLocalOf<() -> Unit> { {} }

private data class WindowSpec(val id: Int, val options: LaunchOptions)

fun main(args: Array<String>) {
    Runtime.getRuntime().addShutdownHook(Thread { Prefs.flush() })
    val systemDark = readSystemDarkMode()
    application {
        val windows = remember { mutableStateListOf(WindowSpec(0, LaunchOptions(startPath = args.firstOrNull()))) }
        val openWindow: (String?) -> Unit = { path ->
            windows += WindowSpec((windows.maxOfOrNull { it.id } ?: 0) + 1, LaunchOptions(startPath = path, secondaryWindow = true))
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
    Window(
        onCloseRequest = onClose,
        state = rememberWindowState(width = 1360.dp, height = 1000.dp),
        title = "Wayfinder",
        // onKeyEvent (not onPreviewKeyEvent): runs only when nothing inside the window used the key (D17).
        onKeyEvent = { e -> e.type == KeyEventType.KeyDown && e.key == Key.Escape && back.dispatch() },
    ) {
        val vm = rememberWindowViewModel { BrowserViewModel(options) }
        val mode by SharedUi.theme.collectAsState()
        val dark = when (mode) { ThemeMode.System -> systemDark; ThemeMode.Light -> false; ThemeMode.Dark -> true }
        CompositionLocalProvider(
            LocalBackDispatcher provides back,
            LocalWindowOpener provides openWindow,
            LocalWindowCloser provides onClose,
        ) {
            WayfinderTheme(dark) { AppRoot(vm) }
        }
    }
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
