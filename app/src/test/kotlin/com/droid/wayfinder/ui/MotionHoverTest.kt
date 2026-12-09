// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.graphics.Color
import org.junit.Test
import org.junit.Assert.assertEquals

class MotionHoverTest {
    private val x = Color(0.9f, 0.8f, 0.7f, 0.08f)
    private val a = Color(0.1f, 0.2f, 0.3f, 1f)

    @Test fun startsFromTargetColourAtZeroAlpha() = assertEquals(x.copy(alpha = 0f), hoverStart(Color.Transparent, x))
    @Test fun visibleStartIsKept() = assertEquals(a, hoverStart(a, x))
    @Test fun goalFadesCurrentColour() = assertEquals(a.copy(alpha = 0f), hoverGoal(a, Color.Transparent))
    @Test fun visibleGoalIsTarget() = assertEquals(x, hoverGoal(a, x))
}
