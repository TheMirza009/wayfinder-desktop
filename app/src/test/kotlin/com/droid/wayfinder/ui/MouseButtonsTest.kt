// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import com.droid.wayfinder.ui.list.mouseGestures

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class MouseButtonsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun leftRightAndMiddleClicksReachTheirHandlers() {
        val seen = mutableListOf<String>()
        compose.setContent {
            Box(
                Modifier.size(100.dp).testTag("row").mouseGestures(
                    "row",
                    onClick = { _, _, _ -> seen += "left" },
                    onSecondary = { seen += "right" },
                    onMiddle = { seen += "middle" },
                ),
            )
        }
        val row = compose.onNodeWithTag("row")
        row.performMouseInput { click(center, MouseButton.Primary) }
        row.performMouseInput { advanceEventTime(1_000); click(center, MouseButton.Secondary) }
        row.performMouseInput { advanceEventTime(1_000); click(center, MouseButton.Tertiary) }
        compose.waitForIdle()
        assertEquals(listOf("left", "right", "middle"), seen)
    }
}
