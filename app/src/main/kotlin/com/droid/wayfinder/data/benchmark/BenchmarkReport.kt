// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.benchmark

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Frame pacing maths shared by the in-app benchmark and the motion bench. */
object FrameStats {
    /**
     * [summary] with its worst frame raised to [hangMs] when the UI thread hung longer than that: the time from an
     * action to the next frame. A hang of [IDLE_GAP_MS] or more is dropped from the frame intervals as idle time, so
     * it would not show there. The missed-frame count is left as it is.
     */
    fun withHang(summary: FrameSummary, hangMs: Double): FrameSummary =
        if (hangMs > summary.longestMs) summary.copy(longestMs = hangMs) else summary

    // ── Control Panel ──────────────────────────────────────────────────────
    /** One 60 Hz frame. */
    const val FRAME_MS = 16.667

    /** Intervals at least this long mean nothing was drawn (the window was idle), not that a frame was late. */
    const val IDLE_GAP_MS = 200.0

    /** Frames missed during an interval: a two-vblank interval is one miss. */
    fun missedFrames(intervalMs: Double): Int = max(0, Math.round(intervalMs / FRAME_MS).toInt() - 1)

    /** The [p]th percentile (0–100) of an ascending [sorted] list, by nearest rank. */
    fun percentile(sorted: List<Double>, p: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val rank = Math.ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    /** Summarises the frame [intervalsMs] seen during [durationMs]. */
    fun summarize(intervalsMs: List<Double>, durationMs: Double): FrameSummary {
        val frames = intervalsMs.filter { it < IDLE_GAP_MS }
        val sorted = frames.sorted()
        val seconds = max(durationMs / 1000.0, 0.001)
        return FrameSummary(
            frames = frames.size,
            fps = frames.size / seconds,
            p50Ms = percentile(sorted, 50.0),
            p95Ms = percentile(sorted, 95.0),
            p99Ms = percentile(sorted, 99.0),
            longestMs = sorted.lastOrNull() ?: 0.0,
            missesPerSecond = frames.sumOf { missedFrames(it) } / seconds,
        )
    }
}

data class FrameSummary(
    val frames: Int,
    val fps: Double,
    val p50Ms: Double,
    val p95Ms: Double,
    val p99Ms: Double,
    val longestMs: Double,
    val missesPerSecond: Double,
)

/** How a result reads at a glance: the colour of its chip, bar or ring. */
enum class Grade { Good, Fair, Poor }

/** Thresholds for [Grade]. */
object Grading {
    // ── Control Panel ──────────────────────────────────────────────────────
    /** Missed frames per second below this read as smooth, below [FAIR_MISSES] as a little uneven. */
    const val GOOD_MISSES = 0.5
    const val FAIR_MISSES = 2.0

    /** Timed work within one 60 Hz frame is good; up to [FAIR_WORK_MS] still shows a 3,000-file folder quickly. */
    const val GOOD_WORK_MS = FrameStats.FRAME_MS
    const val FAIR_WORK_MS = 50.0

    fun misses(perSecond: Double): Grade = when {
        perSecond < GOOD_MISSES -> Grade.Good
        perSecond < FAIR_MISSES -> Grade.Fair
        else -> Grade.Poor
    }

    fun work(ms: Double, limits: WorkLimits = WorkLimits()): Grade = when {
        ms <= limits.goodMs -> Grade.Good
        ms <= limits.fairMs -> Grade.Fair
        else -> Grade.Poor
    }
}

/** The longest times that still grade a piece of timed work as good, and as fair. */
data class WorkLimits(val goodMs: Double = Grading.GOOD_WORK_MS, val fairMs: Double = Grading.FAIR_WORK_MS)

/** One line of the report: a motion scenario ([frames] set) or a timed piece of work ([workMs] set). */
data class BenchmarkScenario(
    val id: String,
    val title: String,
    val frames: FrameSummary? = null,
    val workMs: Double? = null,
    val note: String = "",
    val limits: WorkLimits = WorkLimits(),
)

/** The result of one benchmark run: the machine, the scenarios and a smoothness score. */
data class BenchmarkReport(
    val appVersion: String,
    val system: String,
    val java: String,
    val cpuThreads: Int,
    val maxHeapMb: Long,
    val startedAtMs: Long,
    val durationMs: Long,
    val scenarios: List<BenchmarkScenario>,
) {
    /** 0–100: 100 when no motion scenario misses a frame, 0 at [ZERO_SCORE_MISSES] or more missed frames per second. */
    val score: Int
        get() {
            val misses = scenarios.mapNotNull { it.frames?.missesPerSecond }
            if (misses.isEmpty()) return 0
            return (100 * (1 - min(1.0, misses.average() / ZERO_SCORE_MISSES))).roundToInt()
        }

    val verdict: String
        get() = when {
            score >= SMOOTH_SCORE -> "Smooth"
            score >= MOSTLY_SMOOTH_SCORE -> "Mostly smooth"
            score >= SOME_STUTTER_SCORE -> "Some stutter"
            else -> "Stuttering"
        }

    /** The score's [Grade]: the same lines as [verdict], with its two lowest bands together. */
    val grade: Grade
        get() = when {
            score >= SMOOTH_SCORE -> Grade.Good
            score >= MOSTLY_SMOOTH_SCORE -> Grade.Fair
            else -> Grade.Poor
        }

    fun toJson(): String = JSONObject().apply {
        put("app", "Wayfinder")
        put("version", appVersion)
        put("system", system)
        put("java", java)
        put("cpuThreads", cpuThreads)
        put("maxHeapMb", maxHeapMb)
        put("startedAtEpochMs", startedAtMs)
        put("durationMs", durationMs)
        put("score", score)
        put("verdict", verdict)
        put("scenarios", JSONArray().also { array ->
            scenarios.forEach { scenario ->
                array.put(JSONObject().apply {
                    put("id", scenario.id)
                    put("title", scenario.title)
                    if (scenario.note.isNotEmpty()) put("note", scenario.note)
                    scenario.workMs?.let { put("workMs", round2(it)) }
                    scenario.frames?.let { f ->
                        put("frames", f.frames)
                        put("fps", round2(f.fps))
                        put("frameP50Ms", round2(f.p50Ms))
                        put("frameP95Ms", round2(f.p95Ms))
                        put("frameP99Ms", round2(f.p99Ms))
                        put("longestFrameMs", round2(f.longestMs))
                        put("missedFramesPerSecond", round2(f.missesPerSecond))
                    }
                })
            }
        })
    }.toString(2)

    private fun round2(v: Double) = Math.round(v * 100) / 100.0

    companion object {
        // ── Control Panel ──────────────────────────────────────────────────
        /** Missed frames per second (averaged over the motion scenarios) that score 0. */
        const val ZERO_SCORE_MISSES = 20.0

        /** Lowest scores of the verdict bands. */
        const val SMOOTH_SCORE = 90
        const val MOSTLY_SMOOTH_SCORE = 70
        const val SOME_STUTTER_SCORE = 40
    }
}
