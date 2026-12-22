// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.benchmark

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchmarkReportTest {
    @Test fun missedFramesFollowTheRoundingRule() {
        assertEquals(0, FrameStats.missedFrames(16.7))
        assertEquals(0, FrameStats.missedFrames(24.0))
        assertEquals(1, FrameStats.missedFrames(33.3))
        assertEquals(1, FrameStats.missedFrames(40.0))
        assertEquals(2, FrameStats.missedFrames(50.0))
    }

    @Test fun summaryIgnoresIdleGapsAndCountsMisses() {
        val s = FrameStats.summarize(listOf(16.7, 16.7, 33.4, 16.7, 500.0), durationMs = 1000.0)
        assertEquals(4, s.frames)
        assertEquals(1.0, s.missesPerSecond, 1e-9)
        assertEquals(33.4, s.longestMs, 1e-9)
        assertEquals(16.7, s.p50Ms, 1e-9)
    }

    private fun report(vararg misses: Double) = BenchmarkReport(
        "dev", "Linux", "25", 8, 1024, 0, 1000,
        misses.mapIndexed { i, m -> BenchmarkScenario("s$i", "S$i", FrameSummary(10, 60.0, 16.7, 16.7, 16.7, 16.7, m)) } +
            BenchmarkScenario("w", "Work", workMs = 3.14159),
    )

    @Test fun scoreAndVerdict() {
        assertEquals(100, report(0.0, 0.0).score)
        assertEquals("Smooth", report(0.0).verdict)
        assertEquals(0, report(25.0).score)
        assertEquals("Stuttering", report(25.0).verdict)
        assertEquals(50, report(10.0).score)
    }

    @Test fun gradesMissesWorkAndScore() {
        assertEquals(Grade.Good, Grading.misses(0.0))
        assertEquals(Grade.Fair, Grading.misses(0.5))
        assertEquals(Grade.Fair, Grading.misses(1.9))
        assertEquals(Grade.Poor, Grading.misses(2.0))
        assertEquals(Grade.Good, Grading.work(16.0))
        assertEquals(Grade.Fair, Grading.work(16.7))
        assertEquals(Grade.Fair, Grading.work(50.0))
        assertEquals(Grade.Poor, Grading.work(50.1))
        assertEquals(Grade.Good, report(1.0).grade)
        assertEquals(Grade.Fair, report(5.0).grade)
        assertEquals(Grade.Poor, report(14.0).grade)
    }

    @Test fun aScenarioCanCarryItsOwnWorkLimits() {
        assertEquals(WorkLimits(Grading.GOOD_WORK_MS, Grading.FAIR_WORK_MS), BenchmarkScenario("w", "Work", workMs = 1.0).limits)
        val open = WorkLimits(goodMs = 100.0, fairMs = 250.0)
        assertEquals(Grade.Good, Grading.work(100.0, open))
        assertEquals(Grade.Fair, Grading.work(100.1, open))
        assertEquals(Grade.Fair, Grading.work(250.0, open))
        assertEquals(Grade.Poor, Grading.work(250.1, open))
    }

    @Test fun jsonHoldsEveryScenario() {
        val json = JSONObject(report(1.234).toJson())
        assertEquals("Wayfinder", json.getString("app"))
        assertEquals(2, json.getJSONArray("scenarios").length())
        assertEquals(1.23, json.getJSONArray("scenarios").getJSONObject(0).getDouble("missedFramesPerSecond"), 1e-9)
        assertEquals(3.14, json.getJSONArray("scenarios").getJSONObject(1).getDouble("workMs"), 1e-9)
        assertTrue(json.getInt("score") in 0..100)
    }

    @Test fun aHangRaisesTheWorstFrameOnly() {
        val frames = FrameSummary(frames = 100, fps = 60.0, p50Ms = 16.0, p95Ms = 18.0, p99Ms = 20.0, longestMs = 22.0, missesPerSecond = 0.5)
        assertEquals(240.0, FrameStats.withHang(frames, 240.0).longestMs, 1e-9)
        assertEquals(0.5, FrameStats.withHang(frames, 240.0).missesPerSecond, 1e-9)
        assertEquals(frames, FrameStats.withHang(frames, 10.0))
    }
}
