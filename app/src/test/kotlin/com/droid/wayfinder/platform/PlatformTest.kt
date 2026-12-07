// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class PlatformTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()

    @Test fun prefsRoundTripAndPersist() {
        val dir = tmp.newFolder()
        val prefs = Prefs.open("t", dir)
        prefs.edit().putString("a", "x").putBoolean("b", true).putFloat("c", 1.5f).putInt("d", 3).apply()
        Prefs.flush()
        assertEquals("x", prefs.getString("a", null))
        assertEquals(1.5f, prefs.getFloat("c", 0f))
        assertEquals(3, prefs.getInt("d", 0))
        assertTrue(File(dir, "t.json").readText().contains("\"a\":\"x\""))
        prefs.edit().remove("a").apply()
        assertNull(prefs.getString("a", null))
    }

    @Test fun lstatSeesRegularFilesAndLinksWithoutFollowing() {
        val file = tmp.newFile("f")
        val link = File(tmp.root, "l").toPath()
        Files.createSymbolicLink(link, file.toPath())
        assertEquals(0x8000, lstat(file.path)!!.mode and 0xF000)
        assertEquals(0xA000, lstat(link.toString())!!.mode and 0xF000)
        assertNull(lstat(File(tmp.root, "missing").path))
    }

    @Test fun newestEnabledBackHandlerWins() {
        val dispatcher = BackDispatcher()
        val calls = mutableListOf<String>()
        var innerEnabled by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalBackDispatcher provides dispatcher) {
                BackHandler { calls += "outer" }
                BackHandler(enabled = innerEnabled) { calls += "inner" }
            }
        }
        dispatcher.dispatch()
        innerEnabled = false
        compose.waitForIdle()
        dispatcher.dispatch()
        assertEquals(listOf("inner", "outer"), calls)
    }

    @Test fun noEnabledHandlerLetsEscapeThrough() = assertFalse(BackDispatcher().dispatch())
}
