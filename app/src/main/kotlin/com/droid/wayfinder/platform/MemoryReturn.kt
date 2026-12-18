// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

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
 * - after [QUIET_MS] without input in a focused window: a native trim only, as a collection pauses the UI thread;
 *   with [install]'s `collectWhenIdle` (Lower memory mode) a collection as well.
 * Each runs at most once per spell of use: nothing repeats while the user is away, and nothing runs on a timer.
 */
object MemoryReturn {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** How long every window must stay unfocused first. Short trips to another window cost nothing. */
    private const val AWAY_MS = 3_000L

    /** How long without key or mouse input, with a window focused, before the native trim. */
    private const val QUIET_MS = 30_000L

    private const val INPUT_EVENTS = AWTEvent.KEY_EVENT_MASK or AWTEvent.MOUSE_EVENT_MASK or
        AWTEvent.MOUSE_MOTION_EVENT_MASK or AWTEvent.MOUSE_WHEEL_EVENT_MASK
    private const val WINDOW_EVENTS = AWTEvent.WINDOW_EVENT_MASK or AWTEvent.WINDOW_FOCUS_EVENT_MASK

    // ── State ──────────────────────────────────────────────────────────────
    @Volatile private var lastInputMs = 0L

    /** True once the user did something since memory was last returned. Start-up counts as use. */
    @Volatile private var usedSinceReturn = true

    @Volatile private var collectWhenIdle = false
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
    fun install(collectWhenIdle: Boolean) {
        this.collectWhenIdle = collectWhenIdle
        lastInputMs = nowMs()
        val toolkit = Toolkit.getDefaultToolkit()
        toolkit.addAWTEventListener({ onInput() }, INPUT_EVENTS)
        toolkit.addAWTEventListener({ onWindow(it) }, WINDOW_EVENTS)
        // A fresh window that is never touched still returns what start-up left behind.
        quietCheckPending.set(true)
        worker.schedule(Runnable { checkQuiet() }, QUIET_MS, TimeUnit.MILLISECONDS)
    }

    // ── Events (UI thread: keep them this cheap) ───────────────────────────

    private fun onInput() {
        lastInputMs = nowMs()
        usedSinceReturn = true
        if (!quietCheckPending.get() && quietCheckPending.compareAndSet(false, true)) {
            worker.schedule(Runnable { checkQuiet() }, QUIET_MS, TimeUnit.MILLISECONDS)
        }
    }

    private fun onWindow(event: AWTEvent) {
        if (event.id == WindowEvent.WINDOW_DEACTIVATED) worker.schedule(Runnable { checkAway() }, AWAY_MS, TimeUnit.MILLISECONDS)
    }

    // ── Checks (worker thread) ─────────────────────────────────────────────

    /** Moving between Wayfinder's own windows and dialogs leaves one of them active, so nothing happens then. */
    private fun checkAway() {
        if (usedSinceReturn && KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow == null) returnMemory(collect = true)
    }

    private fun checkQuiet() {
        val quietFor = nowMs() - lastInputMs
        if (quietFor < QUIET_MS) {
            worker.schedule(Runnable { checkQuiet() }, QUIET_MS - quietFor, TimeUnit.MILLISECONDS)
            return
        }
        quietCheckPending.set(false)
        if (usedSinceReturn) returnMemory(collect = collectWhenIdle)
    }

    private fun returnMemory(collect: Boolean) {
        usedSinceReturn = false
        if (collect) System.gc()
        mallocTrim?.invokeWithArguments(0L)
        Trace.count("memory returned")
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000
}
