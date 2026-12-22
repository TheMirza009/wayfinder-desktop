// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrefsTest {
    @get:Rule val tmp = TemporaryFolder()

    // Writes are batched (BT-062): whatever is merged into one write, the last state must reach the disk.
    @Test fun manyChangesInARowLeaveTheLastStateOnDisk() {
        val prefs = Prefs.open("batched", tmp.root)
        prefs.edit().putString("gone", "soon").apply()
        repeat(500) { prefs.edit().putInt("width", it).apply() }
        prefs.edit().remove("gone").apply()
        Prefs.flush()
        val saved = JSONObject(File(tmp.root, "batched.json").readText())
        assertEquals(499, saved.getInt("width"))
        assertFalse(saved.has("gone"))
    }
}
