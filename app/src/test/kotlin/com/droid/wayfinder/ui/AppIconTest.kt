// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.graphics.toPixelMap
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.droid.wayfinder.ui.dialogs.loadAppIcon
import com.droid.wayfinder.ui.list.icon

class AppIconTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `a small fixed-size svg fills the icon`() {
        val svg = File(tmp.root, "a.svg").apply {
            writeText("""<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16"><rect width="16" height="16" fill="#ff0000"/></svg>""")
        }
        val bitmap = loadAppIcon(svg)!!
        assertEquals(96, bitmap.width)
        assertEquals(1f, bitmap.toPixelMap()[90, 90].red, 0.01f)
    }
}
