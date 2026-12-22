// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import com.droid.wayfinder.platform.kdt.KdtMode
import java.awt.AWTEvent
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.awt.event.WindowEvent
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gives memory back to the system while nobody uses Wayfinder, so it costs nothing while someone does:
 * - [AWAY_MS] after every Wayfinder window lost focus: a full collection (the heap then shrinks to what it holds,
 *   see MaxHeapFreeRatio in app/build.gradle.kts) and a native trim (glibc keeps freed memory otherwise);
 * - [LONG_AWAY_MS] later, still away: decoded thumbnails that nothing on screen uses are dropped as well;
 * - after [QUIET_MS] without input in a focused window: a native trim only, as a collection pauses the UI thread;
 *   with [install]'s `collectWhenIdle` (Lower memory mode) a collection as well.
 * Each stage runs at most once per spell of use: nothing repeats while the user is away, and nothing runs on a timer.
 */
object MemoryReturn {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** How long every window must stay unfocused first. Short trips to another window cost nothing. */
    private const val AWAY_MS = 3_000L

    /** How long without key or mouse input, with a window focused, before the native trim. */
    private const val QUIET_MS = 30_000L

    /** How long away before thumbnails that aren't on screen are dropped too. They come back from the disk cache. */
    private const val LONG_AWAY_MS = 60_000L

    /** Skia frees dropped pictures on its own thread after a collection: wait for it before the trim. */
    private const val FREE_MS = 300L

    private const val INPUT_EVENTS = AWTEvent.KEY_EVENT_MASK or AWTEvent.MOUSE_EVENT_MASK or
        AWTEvent.MOUSE_MOTION_EVENT_MASK or AWTEvent.MOUSE_WHEEL_EVENT_MASK
    private const val WINDOW_EVENTS = AWTEvent.WINDOW_EVENT_MASK or AWTEvent.WINDOW_FOCUS_EVENT_MASK

    // ── State ──────────────────────────────────────────────────────────────
    /** How much was given back since the user last did something, least first. */
    private enum class Returned { Nothing, Trimmed, Collected, Thumbnails }

    @Volatile private var lastInputMs = 0L

    /** Start-up counts as use. */
    @Volatile private var returned = Returned.Nothing

    @Volatile private var collectWhenIdle = false
    private var dropThumbnails: () -> Unit = {}

    /** Set by the KDT host (platform/kdt), which has no AWT windows: whether any Wayfinder window has the keyboard. */
    @Volatile private var hostFocused: Boolean? = null
    private val quietCheckPending = AtomicBoolean(false)
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "memory-return").apply { isDaemon = true }
    }

    /** glibc's `malloc_trim`, or null where there is none (another C library, Windows). Looked up on [worker]. */
    private val mallocTrim: MethodHandle? by lazy {
        val linker = Linker.nativeLinker()
        linker.defaultLookup().find("malloc_trim")
            .map { linker.downcallHandle(it, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG)) }
            .orElse(null)
    }

    // ── Start ──────────────────────────────────────────────────────────────

    /** Starts watching input and focus. Call once from main(), before the first window. */
    fun install(collectWhenIdle: Boolean, dropThumbnails: () -> Unit) {
        this.collectWhenIdle = collectWhenIdle
        this.dropThumbnails = dropThumbnails
        lastInputMs = nowMs()
        // In KDT mode there are no AWT events: KdtHost calls onHostInput and onHostFocus instead.
        if (!KdtMode.active) {
            val toolkit = Toolkit.getDefaultToolkit()
            toolkit.addAWTEventListener({ onInput() }, INPUT_EVENTS)
            toolkit.addAWTEventListener({ onWindow(it) }, WINDOW_EVENTS)
        }
        // A fresh window that is never touched still returns what start-up left behind.
        quietCheckPending.set(true)
        worker.schedule(Runnable { checkQuiet() }, QUIET_MS, TimeUnit.MILLISECONDS)
    }

    // ── Events (UI thread: keep them this cheap) ───────────────────────────

    private fun onInput() {
        lastInputMs = nowMs()
        returned = Returned.Nothing
        if (!quietCheckPending.get() && quietCheckPending.compareAndSet(false, true)) {
            worker.schedule(Runnable { checkQuiet() }, QUIET_MS, TimeUnit.MILLISECONDS)
        }
    }

    private fun onWindow(event: AWTEvent) {
        if (event.id == WindowEvent.WINDOW_DEACTIVATED) worker.schedule(Runnable { checkAway() }, AWAY_MS, TimeUnit.MILLISECONDS)
    }

    /** Key or pointer input in a KDT window. */
    fun onHostInput() = onInput()

    /** A KDT window got or lost the keyboard. Moving between Wayfinder's own windows sends lost, then got. */
    fun onHostFocus(focused: Boolean) {
        hostFocused = focused
        if (!focused) worker.schedule(Runnable { checkAway() }, AWAY_MS, TimeUnit.MILLISECONDS)
    }

    // ── Checks (worker thread) ─────────────────────────────────────────────

    /** Moving between Wayfinder's own windows and dialogs leaves one of them active, so nothing is away then. */
    private fun isAway() = hostFocused?.not() ?: (KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow == null)

    private fun checkAway() {
        if (!isAway()) return
        returnMemory(Returned.Collected)
        worker.schedule(Runnable { checkLongAway() }, LONG_AWAY_MS, TimeUnit.MILLISECONDS)
    }

    private fun checkLongAway() {
        if (isAway() && nowMs() - lastInputMs >= LONG_AWAY_MS) returnMemory(Returned.Thumbnails)
    }

    private fun checkQuiet() {
        val quietFor = nowMs() - lastInputMs
        if (quietFor < QUIET_MS) {
            worker.schedule(Runnable { checkQuiet() }, QUIET_MS - quietFor, TimeUnit.MILLISECONDS)
            return
        }
        quietCheckPending.set(false)
        returnMemory(if (collectWhenIdle || isAway()) Returned.Collected else Returned.Trimmed)
    }

    private fun returnMemory(amount: Returned) {
        if (returned >= amount) return
        returned = amount
        if (amount == Returned.Thumbnails) dropThumbnails()
        if (amount >= Returned.Collected) System.gc()
        if (amount == Returned.Thumbnails) Thread.sleep(FREE_MS)
        mallocTrim?.invokeWithArguments(0L)
        Trace.count("memory returned")
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000
}
