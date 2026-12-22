// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import org.jetbrains.desktop.linux.KeyCode
import org.jetbrains.desktop.linux.KeyModifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KdtKeysTest {
    @Test fun lettersFollowTheLayout() {
        // AZERTY: the key in QWERTY's Q position types "a" and must be VK_A, as with AWT on X11.
        assertEquals(KdtKeys.AwtKey(KeyEvent.VK_A, KeyEvent.KEY_LOCATION_STANDARD), KdtKeys.awtKey(KeyCode.Q, 'a'.code.toUInt()))
        assertEquals(KeyEvent.VK_N, KdtKeys.awtKey(KeyCode.N, 'N'.code.toUInt()).code)
    }

    @Test fun symbolsFollowThePhysicalKey() {
        assertEquals(KeyEvent.VK_1, KdtKeys.awtKey(KeyCode.`1`, '!'.code.toUInt()).code)
        assertEquals(KeyEvent.VK_EQUALS, KdtKeys.awtKey(KeyCode.equal, '+'.code.toUInt()).code)
        // Arabic-script layout: a letter that isn't Latin still gives the physical key, so Ctrl+C keeps working.
        assertEquals(KeyEvent.VK_C, KdtKeys.awtKey(KeyCode.C, 0x0632U).code)
    }

    @Test fun specialKeysAndLocations() {
        assertEquals(KeyEvent.VK_ESCAPE, KdtKeys.awtKey(KeyCode.Escape, 0xff1bU).code)
        assertEquals(KeyEvent.VK_BACK_SPACE, KdtKeys.awtKey(KeyCode.BackSpace, 0xff08U).code)
        assertEquals(KdtKeys.AwtKey(KeyEvent.VK_ENTER, KeyEvent.KEY_LOCATION_NUMPAD), KdtKeys.awtKey(KeyCode.KP_Enter, 0xff8dU))
        assertEquals(KdtKeys.AwtKey(KeyEvent.VK_SHIFT, KeyEvent.KEY_LOCATION_RIGHT), KdtKeys.awtKey(KeyCode.Shift_R, 0xffe2U))
        assertEquals(KeyEvent.VK_UNDEFINED, KdtKeys.awtKey(250U, 0U).code)
    }

    @Test fun typedTextSkipsShortcutsAndControlCharacters() {
        assertTrue(KdtKeys.typesText(emptySet(), "a"))
        assertTrue(KdtKeys.typesText(setOf(KeyModifiers.Shift), "A"))
        assertFalse(KdtKeys.typesText(setOf(KeyModifiers.Control), "c"))
        assertFalse(KdtKeys.typesText(emptySet(), "\b"))
        assertFalse(KdtKeys.typesText(emptySet(), null))
    }

    @Test fun modifierMask() {
        assertEquals(InputEvent.CTRL_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK, KdtKeys.awtModifiers(setOf(KeyModifiers.Control, KeyModifiers.Shift)))
    }
}
