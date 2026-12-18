// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.settings

import com.droid.wayfinder.platform.AppDirs
import org.json.JSONObject
import java.io.File

/**
 * Material colour roles that Matugen generated from the wallpaper, for light and dark mode, as 0xAARRGGBB by
 * Matugen's role name. Matugen writes them through Wayfinder's template ([templateFile]) to [paletteFile],
 * once the user adds [configSnippet] to Matugen's config.toml.
 */
data class MatugenPalette(val light: Map<String, Long>, val dark: Map<String, Long>) {
    companion object {
        /** Matugen's names for every role of Compose's ColorScheme (48). */
        val ROLES = listOf(
            "primary", "on_primary", "primary_container", "on_primary_container", "inverse_primary",
            "secondary", "on_secondary", "secondary_container", "on_secondary_container",
            "tertiary", "on_tertiary", "tertiary_container", "on_tertiary_container",
            "background", "on_background", "surface", "on_surface", "surface_variant", "on_surface_variant",
            "surface_tint", "inverse_surface", "inverse_on_surface",
            "error", "on_error", "error_container", "on_error_container",
            "outline", "outline_variant", "scrim",
            "surface_bright", "surface_dim", "surface_container", "surface_container_high",
            "surface_container_highest", "surface_container_low", "surface_container_lowest",
            "primary_fixed", "primary_fixed_dim", "on_primary_fixed", "on_primary_fixed_variant",
            "secondary_fixed", "secondary_fixed_dim", "on_secondary_fixed", "on_secondary_fixed_variant",
            "tertiary_fixed", "tertiary_fixed_dim", "on_tertiary_fixed", "on_tertiary_fixed_variant",
        )

        private const val TEMPLATE_NAME = "matugen-template.json"
        private const val PALETTE_NAME = "matugen.json"

        fun paletteFile(dir: File = AppDirs.config) = File(dir, PALETTE_NAME)
        fun templateFile(dir: File = AppDirs.config) = File(dir, TEMPLATE_NAME)

        /** Reads [paletteFile]: null when it is missing, half-written or not a palette. Blocking, but ~4 KB. */
        fun read(file: File = paletteFile()): MatugenPalette? = runCatching { parse(file.readText()) }.getOrNull()

        internal fun parse(json: String): MatugenPalette? {
            val root = JSONObject(json)
            val light = colors(root.optJSONObject("light"))
            val dark = colors(root.optJSONObject("dark"))
            return if (light.isEmpty() || dark.isEmpty()) null else MatugenPalette(light, dark)
        }

        // "#a3c9fe" → 0xFFA3C9FE. Anything else is skipped; the theme then keeps its default for that role.
        private fun colors(mode: JSONObject?): Map<String, Long> = buildMap {
            if (mode == null) return@buildMap
            for (role in ROLES) {
                val hex = mode.optString(role).removePrefix("#")
                if (hex.length == 6) hex.toLongOrNull(16)?.let { put(role, it or 0xFF000000L) }
            }
        }

        /** The Matugen template: every role in light and dark, in the syntax Matugen 4.2 uses (`{{colors.primary.dark.hex}}`). */
        fun template(): String =
            JSONObject(mapOf("light" to placeholders("light"), "dark" to placeholders("dark"))).toString(2)

        private fun placeholders(mode: String) = ROLES.associateWith { "{{colors.$it.$mode.hex}}" }

        /** Writes [template] to [templateFile] when it is missing or out of date. */
        fun ensureTemplate(dir: File = AppDirs.config) {
            val file = templateFile(dir)
            val text = template()
            if (runCatching { file.readText() }.getOrNull() != text) runCatching { file.writeText(text) }
        }

        /** What to add to ~/.config/matugen/config.toml so Matugen writes Wayfinder's palette. */
        fun configSnippet(dir: File = AppDirs.config): String =
            "[templates.wayfinder]\ninput_path = '${templateFile(dir).path}'\noutput_path = '${paletteFile(dir).path}'"
    }
}
