// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.graphics.Color
import com.droid.wayfinder.data.settings.MatugenPalette
import com.droid.wayfinder.ui.theme.wayfinderColorScheme
import com.droid.wayfinder.ui.theme.windowBackground
import org.junit.Assert.assertEquals
import org.junit.Test

class MatugenSchemeTest {
    // A different colour for every role, so a role mapped to the wrong field is caught.
    private val roles = MatugenPalette.ROLES.mapIndexed { i, role -> role to (0xFF000000L or (i + 1).toLong()) }.toMap()

    @Test
    fun matugenRolesReplaceTheDefaults() {
        val scheme = wayfinderColorScheme(dark = true, matugen = MatugenPalette(light = roles, dark = roles))
        assertEquals(Color(roles.getValue("primary")), scheme.primary)
        assertEquals(Color(roles.getValue("on_surface_variant")), scheme.onSurfaceVariant)
        assertEquals(Color(roles.getValue("surface_container_lowest")), scheme.surfaceContainerLowest)
        assertEquals(Color(roles.getValue("on_tertiary_fixed_variant")), scheme.onTertiaryFixedVariant)
        assertEquals(scheme.surfaceContainerLowest, windowBackground(scheme))
    }

    @Test
    fun missingRoleKeepsTheDefault() {
        val partial = roles - "primary"
        val scheme = wayfinderColorScheme(dark = false, matugen = MatugenPalette(light = partial, dark = partial))
        assertEquals(wayfinderColorScheme(dark = false).primary, scheme.primary)
    }
}
