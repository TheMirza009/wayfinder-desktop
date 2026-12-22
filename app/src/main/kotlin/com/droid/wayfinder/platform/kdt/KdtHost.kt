// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(InternalComposeUiApi::class)

package com.droid.wayfinder.platform.kdt

import androidx.compose.runtime.Composable
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventType
import com.droid.wayfinder.platform.MemoryReturn
import com.droid.wayfinder.platform.Trace
import org.jetbrains.desktop.linux.*

/** The kotlin-desktop-toolkit application in KDT mode: its event loop (Wayfinder's UI thread) and its windows. */
object KdtHost {
    // ── Fields ─────────────────────────────────────────────────────────────
    lateinit var app: Application
        private set
    private var loopThread: Thread? = null
    private val windows = LinkedHashMap<WindowId, KdtWindow>()
    private var nextWindowId: WindowId = 1

    /** The window with the keyboard: key events carry no window. */
    private var keyboardWindow: KdtWindow? = null

    /** Modifier keys held now (they apply to whichever window gets the next key or click). */
    private var held: Set<KeyModifiers> = emptySet()

    /** The text/uri-list of the current drag out. */
    internal var dragOutData = ""

    fun onLoopThread() = Thread.currentThread() === loopThread

    fun post(block: Runnable) = app.runOnEventLoopAsync { block.run() }

    /** KdtMode.start, on the main thread, right after the native library loaded. */
    internal fun create() {
        app = Application()
    }

    // ── Windows ────────────────────────────────────────────────────────────

    /** Opens a window whose UI is [content]. Loop thread, outside any window's event handling: from [run]'s onStarted, or through [post]. */
    fun openWindow(width: Int, height: Int, content: @Composable (KdtWindow) -> Unit): KdtWindow {
        val window = KdtWindow(app, nextWindowId++, width, height, onClosed = ::closed)
        windows[window.id] = window
        window.setContent(content)
        return window
    }

    private fun closed(window: KdtWindow) {
        windows.remove(window.id)
        if (keyboardWindow === window) keyboardWindow = null
        if (windows.isEmpty()) app.stopEventLoop()
    }

    // ── Event loop ─────────────────────────────────────────────────────────

    /** Runs the event loop on the calling (main) thread until the last window closed. [onStarted] opens the first window. */
    fun run(onStarted: () -> Unit) {
        loopThread = Thread.currentThread()
        // Compose's own windows register Skia as Compose's graphics; a custom host must do it before its first scene.
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        app.runEventLoop(
            ApplicationConfig(
                eventHandler = { event ->
                    val start = System.nanoTime()
                    val used = handle(event, onStarted)
                    Trace.uiEventDone(start)
                    if (used) EventHandlerResult.Stop else EventHandlerResult.Continue
                },
                queryDragAndDropTarget = { query -> windows[query.windowId]?.queryDrop(query) ?: DragAndDropQueryResponse(emptyList()) },
                getDataTransferData = { source, mime ->
                    when (source) {
                        DataSource.DragAndDrop -> if (mime == KdtClipboard.URI_LIST) dragOutData.toByteArray() else null
                        DataSource.Clipboard -> KdtClipboard.dataFor(mime)
                        else -> null
                    }
                },
            ),
        )
    }

    /** Returns true when the event was used (for WindowDraw: when the window drew). */
    private fun handle(event: Event, onStarted: () -> Unit): Boolean {
        when (event) {
            Event.ApplicationStarted -> onStarted()

            // Keyboard: no window in the event, so it goes to the window with the keyboard.
            is Event.ModifiersChanged -> {
                held = event.modifiers
                val modifiers = KdtKeys.pointerModifiers(held)
                windows.values.forEach { it.onModifiers(modifiers) }
            }
            is Event.KeyDown -> {
                MemoryReturn.onHostInput()
                return keyboardWindow?.onKey(event.keyCode.value, event.key.value, event.characters, down = true, held = held) ?: false
            }
            is Event.KeyUp -> {
                MemoryReturn.onHostInput()
                return keyboardWindow?.onKey(event.keyCode.value, event.key.value, null, down = false, held = held) ?: false
            }
            is Event.WindowKeyboardEnter -> {
                keyboardWindow = windows[event.windowId]
                keyboardWindow?.onKeyboardFocus(true)
                MemoryReturn.onHostFocus(true)
            }
            is Event.WindowKeyboardLeave -> {
                windows[event.windowId]?.onKeyboardFocus(false)
                if (keyboardWindow?.id == event.windowId) keyboardWindow = null
                MemoryReturn.onHostFocus(false)
            }

            // Window
            is Event.WindowConfigure -> windows[event.windowId]?.onConfigure(event)
            is Event.WindowScaleChanged -> windows[event.windowId]?.onScale(event.newScale.rawScale)
            is Event.WindowDraw -> return windows[event.windowId]?.draw(event) ?: false
            is Event.WindowCloseRequest -> windows[event.windowId]?.close()

            // Pointer
            is Event.MouseEntered -> windows[event.windowId]?.onPointer(PointerEventType.Enter, event.locationInWindow)
            is Event.MouseExited -> windows[event.windowId]?.onPointer(PointerEventType.Exit, event.locationInWindow)
            is Event.MouseMoved -> {
                MemoryReturn.onHostInput()
                windows[event.windowId]?.onPointer(PointerEventType.Move, event.locationInWindow)
            }
            is Event.MouseDown -> {
                MemoryReturn.onHostInput()
                windows[event.windowId]?.onPress(event)
            }
            is Event.MouseUp -> {
                MemoryReturn.onHostInput()
                windows[event.windowId]?.onButton(event.button, down = false, at = event.locationInWindow)
            }
            is Event.ScrollWheel -> {
                MemoryReturn.onHostInput()
                windows[event.windowId]?.onScroll(event)
            }

            // Drag and drop
            is Event.DropPerformed -> windows[event.windowId]?.onDrop(event)
            is Event.DragAndDropLeave -> windows[event.windowId]?.onDropLeave()
            is Event.DragAndDropFinished -> Trace.count("kdt drag out finished, ${event.action}")

            // Clipboard
            is Event.DataTransferAvailable -> KdtClipboard.onAvailable(event)
            is Event.DataTransfer -> KdtClipboard.onData(event)
            is Event.DataTransferCancelled ->
                if (event.dataSource == DataSource.Clipboard) KdtClipboard.onCancelled() else Trace.count("kdt drag out cancelled")

            else -> return false
        }
        return true
    }
}
