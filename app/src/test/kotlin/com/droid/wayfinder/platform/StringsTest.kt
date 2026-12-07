// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import com.droid.wayfinder.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringsTest {
    @Test fun plainStringIsReturnedUnformatted() =
        assertEquals("Wayfinder", getString(R.string.app_name))

    @Test fun formatArgumentsAndEscapedPercentSigns() =
        assertEquals("Interface zoom back to 100% (now 110%)", getString(R.string.palette_reset_zoom_desc, 110))

    @Test fun xmlEntitiesAreDecoded() =
        assertTrue(getString(R.string.batch_rename_mode_find_replace).contains("&"))
}
