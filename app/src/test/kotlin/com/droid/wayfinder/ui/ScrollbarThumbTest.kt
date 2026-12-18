// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ScrollbarThumbTest {
    @get:Rule val rule = createComposeRule()

    @Test fun horizontalThumbShowsWhenContentOverflows() {
        rule.setContent {
            MaterialTheme {
                val scroll = rememberScrollState()
                Box(Modifier.size(200.dp, 80.dp)) {
                    Row(Modifier.size(200.dp, 60.dp).horizontalScroll(scroll)) { Box(Modifier.size(600.dp, 20.dp)) }
                    HorizontalScrollbar(scroll, Modifier.align(Alignment.BottomCenter), tag = "t")
                }
            }
        }
        rule.waitForIdle()
        val bounds = rule.onNodeWithTag(SCROLLBAR_THUMB_TAG_PREFIX + "t").getUnclippedBoundsInRoot()
        val size = bounds.right - bounds.left to bounds.bottom - bounds.top
        assertTrue("thumb width ${size.first}", size.first > 20.dp)
    }

    @Test fun verticalThumbShowsWhenContentOverflows() {
        rule.setContent {
            MaterialTheme {
                val scroll = rememberScrollState()
                Box(Modifier.size(80.dp, 200.dp)) {
                    Box(Modifier.size(60.dp, 200.dp).verticalScroll(scroll)) { Box(Modifier.size(20.dp, 600.dp).testTag("c")) }
                    VerticalScrollbar(scroll, Modifier.align(Alignment.CenterEnd), tag = "t")
                }
            }
        }
        rule.waitForIdle()
        val bounds = rule.onNodeWithTag(SCROLLBAR_THUMB_TAG_PREFIX + "t").getUnclippedBoundsInRoot()
        val size = bounds.right - bounds.left to bounds.bottom - bounds.top
        assertTrue("thumb height ${size.second}", size.second > 20.dp)
    }
}
