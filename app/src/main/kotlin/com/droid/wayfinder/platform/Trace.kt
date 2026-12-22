// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import com.droid.wayfinder.platform.kdt.KdtMode
import java.awt.AWTEvent
import java.awt.EventQueue
import java.awt.Toolkit
import java.lang.management.ManagementFactory

/** Startup and slow-frame timings, printed only with `-Dwayfinder.trace=true` (see packaging/bench.sh). */
object Trace {
    val enabled: Boolean = java.lang.Boolean.getBoolean("wayfinder.trace")
    private const val FRAME_BUDGET_MS = 16
    private val seen = HashSet<String>()
    @Volatile private var lastThumbnailMs = 0L

    private fun uptime(): Long = ManagementFactory.getRuntimeMXBean().uptime

    /** Prints [name] with the milliseconds since the JVM started, the first time only. */
    fun mark(name: String, atMs: Long = -1L) {
        if (!enabled) return
        synchronized(seen) { if (!seen.add(name)) return }
        println("trace: $name ${if (atMs >= 0) atMs else uptime()}")
        System.out.flush()
    }

    private val counts = HashMap<String, Int>()

    /** Like [mark], but every call prints, numbered: `open requested #1`, `#2`. */
    fun count(name: String) {
        if (!enabled) return
        val n = synchronized(counts) { counts.merge(name, 1, Int::plus) }
        mark("$name #$n")
    }

    fun thumbnailLoaded() {
        if (enabled) lastThumbnailMs = uptime()
    }

    fun thumbnailsSettled() {
        if (enabled && lastThumbnailMs > 0) mark("thumbnails settled", lastThumbnailMs)
    }

    /** Logs every UI-thread event (frames are dispatched as events) that overruns one 60 Hz frame. */
    fun timeUiThread() {
        if (!enabled || KdtMode.active) return
        Toolkit.getDefaultToolkit().systemEventQueue.push(object : EventQueue() {
            override fun dispatchEvent(event: AWTEvent) {
                val start = System.nanoTime()
                super.dispatchEvent(event)
                val ms = (System.nanoTime() - start) / 1_000_000
                if (ms > FRAME_BUDGET_MS) println("trace: slow ui event ${ms}ms at ${uptime()}")
            }
        })
    }

    /** The same check for the KDT event loop (platform/kdt), which has no AWT event queue. */
    fun uiEventDone(startNanos: Long) {
        if (!enabled) return
        val ms = (System.nanoTime() - startNanos) / 1_000_000
        if (ms > FRAME_BUDGET_MS) println("trace: slow ui event ${ms}ms at ${uptime()}")
    }
}
