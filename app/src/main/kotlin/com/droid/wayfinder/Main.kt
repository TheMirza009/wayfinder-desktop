// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material.ripple.RippleAlpha
import com.droid.wayfinder.data.browse.AnimationKind
import com.droid.wayfinder.platform.FileDragOut
import com.droid.wayfinder.platform.MemoryReturn
import androidx.compose.runtime.Composable
import com.droid.wayfinder.ui.LocalUiPrefs
import com.droid.wayfinder.ui.theme.wayfinderColorScheme
import com.droid.wayfinder.ui.theme.wayfinderMotionScheme
import kotlin.concurrent.thread
import java.util.concurrent.FutureTask
import kotlinx.coroutines.withTimeoutOrNull
import com.droid.wayfinder.ui.icuString
import com.droid.wayfinder.ui.benchmark.TRAINING_STEP_MS
import com.droid.wayfinder.ui.list.installImageLoader
import com.droid.wayfinder.ui.benchmark.runAotTraining
import com.droid.wayfinder.platform.AppDirs
import com.droid.wayfinder.data.fs.StartupListing
import com.droid.wayfinder.data.settings.Settings
import com.droid.wayfinder.data.fs.FsPath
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
import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.data.browse.ThemeMode
import com.droid.wayfinder.platform.BackDispatcher
import com.droid.wayfinder.platform.LocalBackDispatcher
import com.droid.wayfinder.platform.Prefs
import com.droid.wayfinder.platform.Trace
import com.droid.wayfinder.ui.browser.AppRoot
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.LaunchOptions
import com.droid.wayfinder.ui.SharedUi
import com.droid.wayfinder.ui.theme.WayfinderTheme
import com.droid.wayfinder.ui.theme.windowBackground
import com.droid.wayfinder.platform.DesktopPrefs
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import kotlinx.coroutines.CompletableDeferred
import javax.swing.UIManager
import java.awt.Toolkit
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image as SkiaImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Opens a new window ([path] = start folder, or null for Home). Provided to AppRoot by [main]. */
val LocalWindowOpener = staticCompositionLocalOf<(String?) -> Unit> { {} }

/** Closes the current window (the last tab was closed). */
val LocalWindowCloser = staticCompositionLocalOf<() -> Unit> { {} }

/** Starts a native drag of local files out of the current window. */
val LocalFileDragOut = staticCompositionLocalOf<(List<String>) -> Unit> { {} }

/** Ripples off: no press wave and no focus or drag layer, but M3 buttons and menu items still show their hover highlight. */
private val NoRipple = RippleConfiguration(rippleAlpha = RippleAlpha(draggedAlpha = 0f, focusedAlpha = 0f, hoveredAlpha = 0.08f, pressedAlpha = 0f))

private val WINDOW_SIZE = DpSize(1360.dp, 1000.dp)

private data class WindowSpec(val id: Int, val options: LaunchOptions)

fun main(args: Array<String>) {
    Trace.mark("main")
    Runtime.getRuntime().addShutdownHook(Thread { Prefs.flush() })
    val startPath = args.firstOrNull()?.let(FileUris::startPath)
    // Slow first-time work runs beside window creation.
    val prefsTask = FutureTask(DesktopPrefs::read)
    thread(isDaemon = true) { prefsTask.run() }
    StartupListing.prefetch {
        val settings = Settings()
        FsPath.normalize(startPath ?: settings.tabs.getOrNull(settings.activeTab) ?: AppDirs.home.path)
    }
    // ICU's data takes long to load: do it off the UI thread, before the status bar needs it.
    thread(isDaemon = true) { icuString(R.string.item_count_plural, 2) }
    Trace.timeUiThread()
    val prefs = prefsTask.get()
    SharedUi.init()
    // Lower memory mode (Settings → Performance). Skiko reads the drawing method when the first window is made,
    // so it's set here, before any window. CPU drawing never loads the OpenGL driver (Mesa, LLVM).
    if (SharedUi.lowMemoryAtStart) System.setProperty("skiko.renderApi", "SOFTWARE_FAST")
    installImageLoader(SharedUi.lowMemoryAtStart)
    // SharedUi.init() above already read the Matugen palette, so the first native colour is the final one.
    setNativeBackground(wayfinderColorScheme(isDark(SharedUi.theme.value, prefs.dark), SharedUi.matugen.value))
    nameWindowClass()
    MemoryReturn.install(collectWhenIdle = SharedUi.lowMemoryAtStart)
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
                WayfinderWindow(spec.options, prefs, openWindow, onClose = {
                    windows.remove(spec)
                    if (windows.isEmpty()) exitApplication()
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
/**
 * Names X11 windows "wayfinder" rather than after the main class, so docks and task switchers match them to
 * wayfinder.desktop. AWT has no public setting for this. Must run after the toolkit starts and before a window opens.
 */
private fun nameWindowClass() {
    runCatching {
        val toolkit = Toolkit.getDefaultToolkit()
        toolkit.javaClass.getDeclaredField("awtAppClassName").apply { isAccessible = true }.set(toolkit, "wayfinder")
    }
}

private fun windowIcon(): BitmapPainter? = object {}.javaClass.getResourceAsStream("/wayfinder.png")
    ?.use { BitmapPainter(SkiaImage.makeFromEncoded(it.readBytes()).toComposeImageBitmap()) }

@Composable
private fun WayfinderWindow(options: LaunchOptions, prefs: DesktopPrefs, openWindow: (String?) -> Unit, onClose: () -> Unit) {
    val back = remember { BackDispatcher() }
    // The window stays hidden until the first folder is composed, so no empty frame is shown.
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1_500)
        visible = true
    }
    LaunchedEffect(visible) { if (visible) Trace.mark("window shown") }
    // Hyprland sizes the window itself. Whatever size is asked for first shows black until Compose draws,
    // so ask for almost nothing there: the rest of the window already has the theme colour.
    val tiling = System.getenv("HYPRLAND_INSTANCE_SIGNATURE") != null
    val windowState = rememberWindowState(size = if (tiling) DpSize(1.dp, 1.dp) else WINDOW_SIZE)
    Window(
        onCloseRequest = onClose,
        visible = visible,
        state = windowState,
        title = "Wayfinder",
        icon = remember { windowIcon() },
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
            runAotTraining(vm, java.lang.Long.getLong("wayfinder.trainingStepMs", TRAINING_STEP_MS))
            onClose()
        }
        val mode by SharedUi.theme.collectAsState()
        val uiPrefs by SharedUi.uiPrefs.collectAsState()
        val matugen by SharedUi.matugen.collectAsState()
        val dark = isDark(mode, prefs.dark)
        val scheme = remember(dark, matugen) { wayfinderColorScheme(dark, matugen) }
        CompositionLocalProvider(
            LocalBackDispatcher provides back,
            LocalWindowOpener provides openWindow,
            LocalWindowCloser provides onClose,
            LocalFileDragOut provides { paths -> FileDragOut.start(window.rootPane, paths, onFailure = vm::showToast) },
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
                Box(
                    Modifier.fillMaxSize().drawWithContent {
                        drawContent()
                        if (!firstDraw.isCompleted && window.isShowing) firstDraw.complete(Unit)
                        // Read in the draw phase only: animating redraws and never recomposes.
                        val alpha = reveal.value
                        if (alpha > 0f) drawRect(overlay, alpha = alpha)
                    },
                ) {
                    // "Click ripples" (or Animations) off: no M3 button draws a ripple either. Inside the theme, so
                    // MaterialTheme can't override it.
                    CompositionLocalProvider(
                        LocalRippleConfiguration provides if (uiPrefs.animates(AnimationKind.Ripple)) RippleConfiguration() else NoRipple,
                    ) { AppRoot(vm) }
                }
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
private fun setNativeBackground(scheme: ColorScheme) {
    UIManager.put("control", java.awt.Color(windowBackground(scheme).toArgb()))
}

/** One ViewModelStore per window, cleared (so the view model's onCleared runs) when the window closes. */
@Composable
private inline fun <reified T : ViewModel> rememberWindowViewModel(crossinline create: () -> T): T {
    val store = remember { ViewModelStore() }
    DisposableEffect(store) { onDispose { store.clear() } }
    return remember(store) { ViewModelProvider.create(store, viewModelFactory { initializer { create() } })[T::class] }
}
