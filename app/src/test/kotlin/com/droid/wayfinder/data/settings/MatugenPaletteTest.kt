// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.settings

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.path.createTempDirectory

class MatugenPaletteTest {
    private fun output(hex: String) = JSONObject(
        mapOf("light" to MatugenPalette.ROLES.associateWith { hex }, "dark" to MatugenPalette.ROLES.associateWith { hex }),
    ).toString()

    @Test
    fun templateHasEveryRoleInBothModes() {
        val template = JSONObject(MatugenPalette.template())
        assertEquals(MatugenPalette.ROLES.size, template.getJSONObject("dark").length())
        assertEquals("{{colors.primary.dark.hex}}", template.getJSONObject("dark").getString("primary"))
        assertEquals("{{colors.surface_container_lowest.light.hex}}", template.getJSONObject("light").getString("surface_container_lowest"))
    }

    @Test
    fun parsesMatugenOutput() {
        val palette = MatugenPalette.parse(output("#102030"))!!
        assertEquals(0xFF102030L, palette.dark.getValue("primary"))
        assertEquals(MatugenPalette.ROLES.size, palette.light.size)
    }

    @Test
    fun halfWrittenOrForeignFilesReadAsNull() {
        val dir = createTempDirectory().toFile()
        val file = MatugenPalette.paletteFile(dir)
        assertNull(MatugenPalette.read(file)) // missing
        file.writeText("""{"light": {""")
        assertNull(MatugenPalette.read(file)) // half-written
        file.writeText(MatugenPalette.template())
        assertNull(MatugenPalette.read(file)) // the template itself has no colours
    }

    @Test
    fun ensureTemplateWritesOnceAndSnippetPointsAtBothFiles() {
        val dir = createTempDirectory().toFile()
        MatugenPalette.ensureTemplate(dir)
        assertEquals(MatugenPalette.template(), MatugenPalette.templateFile(dir).readText())
        val snippet = MatugenPalette.configSnippet(dir)
        assertTrue(snippet.startsWith("[templates.wayfinder]"))
        assertTrue(MatugenPalette.templateFile(dir).path in snippet && MatugenPalette.paletteFile(dir).path in snippet)
    }
}
