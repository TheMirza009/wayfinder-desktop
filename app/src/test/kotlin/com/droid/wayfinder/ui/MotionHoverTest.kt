// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class MotionHoverTest {
    @get:Rule val rule = createComposeRule()

    /** A hover fade is drawn, never recomposed: the composable around the highlight runs once. */
    @Test fun hoverFadeDoesNotRecompose() {
        var compositions = 0
        rule.setContent {
            SideEffect { compositions++ }
            Box(Modifier.testTag("box").size(60.dp).hoverHighlight(Color.Red, RectangleShape))
        }
        rule.waitForIdle()
        val before = compositions
        rule.onNodeWithTag("box").performMouseInput { enter() }
        rule.mainClock.advanceTimeBy(30)
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithTag("box").performMouseInput { exit() }
        rule.mainClock.advanceTimeBy(200)
        assertEquals(before, compositions)
    }
}
