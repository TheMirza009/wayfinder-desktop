// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KdtModeTest {
    private fun decide(backend: String? = null, setting: Boolean = true, lowMemory: Boolean = false, wayland: String? = "wayland-1", arch: String? = "amd64") =
        KdtMode.decide(backend, setting, lowMemory, wayland, arch)

    @Test fun onWhenTheSettingIsOn() = assertTrue(decide())
    @Test fun offWhenTheSettingIsOff() = assertFalse(decide(setting = false))
    @Test fun lowerMemoryModeKeepsX11() = assertFalse(decide(lowMemory = true))
    @Test fun propertyOverridesTheSetting() {
        assertTrue(decide(backend = "wayland", setting = false))
        assertFalse(decide(backend = "x11", setting = true))
    }
    @Test fun needsAWaylandSessionOnX64() {
        assertFalse(decide(backend = "wayland", wayland = null))
        assertFalse(decide(backend = "wayland", wayland = ""))
        assertFalse(decide(backend = "wayland", arch = "aarch64"))
    }
    @Test fun stayInactiveInTests() = assertFalse(KdtMode.active)
}
