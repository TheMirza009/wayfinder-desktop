// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import com.droid.wayfinder.platform.Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.path.createTempDirectory
import com.droid.wayfinder.data.browse.AnimationKind
import com.droid.wayfinder.data.browse.MotionStyle
import com.droid.wayfinder.data.browse.UiPrefs
import com.droid.wayfinder.data.settings.Settings

class UiPrefsTest {
    @Test
    fun masterSwitchOverridesEachKind() {
        val prefs = UiPrefs().withAnimation(AnimationKind.Tabs, on = false)
        assertFalse(prefs.animates(AnimationKind.Tabs))
        assertTrue(prefs.animates(AnimationKind.Hover))
        assertFalse(prefs.copy(animations = false).animates(AnimationKind.Hover))
    }

    @Test
    fun parsesOffListAndIgnoresUnknownNames() {
        assertEquals(setOf(AnimationKind.Hover, AnimationKind.Menus), UiPrefs.parseAnimationsOff("Hover, Menus,Bogus"))
        assertTrue(UiPrefs.parseAnimationsOff(null).isEmpty())
    }

    @Test
    fun settingsRoundTrip() {
        val settings = Settings(Prefs.open("uiprefs", createTempDirectory().toFile()))
        assertEquals(UiPrefs(), settings.uiPrefs)
        assertTrue(UiPrefs().openTerminalHere)
        assertFalse(UiPrefs().createNewAsSubmenu)
        assertFalse(UiPrefs().lowMemory)
        assertTrue(UiPrefs().nativeWayland)
        assertTrue(UiPrefs().typeAheadCycle)
        val changed = UiPrefs(
            matugenColors = true, motionStyle = MotionStyle.Standard, animations = false,
            animationsOff = setOf(AnimationKind.Ripple), wheelRows = 5, openTerminalHere = false, createNewAsSubmenu = true,
            lowMemory = true, nativeWayland = false, typeAheadCycle = false,
        )
        settings.uiPrefs = changed
        assertEquals(changed, settings.uiPrefs)
    }

    @Test
    fun recentOpenWithRoundTrip() {
        val settings = Settings(Prefs.open("recent", createTempDirectory().toFile()))
        assertTrue(settings.recentOpenWith.isEmpty())
        settings.recentOpenWith = mapOf("image/png" to listOf("a.desktop"))
        assertEquals(listOf("a.desktop"), settings.recentOpenWith["image/png"])
    }
}
