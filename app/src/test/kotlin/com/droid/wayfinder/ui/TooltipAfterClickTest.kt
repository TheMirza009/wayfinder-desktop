// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.droid.wayfinder.ui.theme.WayfinderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** A tooltip stays away after a click until the pointer leaves the button (BT-029). */
class TooltipAfterClickTest {
    @get:Rule val compose = createComposeRule()

    private fun mouse(block: androidx.compose.ui.test.MouseInjectionScope.() -> Unit) {
        compose.onNodeWithTag("area").performMouseInput(block)
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun tooltips() = compose.onAllNodesWithTag(TOOLTIP_TEST_TAG).fetchSemanticsNodes().size

    @Test fun aClickKeepsTheTooltipAwayUntilThePointerComesBack() {
        compose.setContent {
            WayfinderTheme(false) {
                Box(Modifier.size(200.dp).testTag("area")) {
                    ActionTooltip("Label") { Box(Modifier.size(40.dp).clickable {}) }
                }
            }
        }
        val button = Offset(20f, 20f)
        mouse { moveTo(button) }
        assertEquals(1, tooltips())
        mouse { click(button) }
        assertEquals(0, tooltips())
        mouse { moveBy(Offset(1f, 0f)) }
        assertEquals(0, tooltips())
        mouse { moveTo(Offset(150f, 150f)) }
        mouse { moveTo(button) }
        assertEquals(1, tooltips())
    }
}
