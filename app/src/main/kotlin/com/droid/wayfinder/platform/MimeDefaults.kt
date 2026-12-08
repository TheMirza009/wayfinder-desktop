// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.io.File

/**
 * The user's default application per file type. Only an explicit choice in Open With writes it.
 * Tests pass an [env] whose XDG folders are throwaway ones. All calls block.
 */
class MimeDefaults(private val env: Map<String, String> = System.getenv()) {
    fun current(type: String): String? = DesktopOpen.parseDefault(DesktopOpen.output(env, "gio", "mime", type))

    /** Sets [id] as the default for [type]; true when GLib reports it and xdg-utils doesn't name another app. */
    fun set(type: String, id: String): Boolean {
        if (type.isBlank() || type == "inode/directory" || id == WAYFINDER_ID) return false
        DesktopOpen.output(env, "gio", "mime", type, id)
        if (current(type) != id) return false
        // xdg-utils may be missing, or answer nothing (as on LXQt): that doesn't contradict the saved default.
        val other = DesktopOpen.output(env, "xdg-mime", "query", "default", type).trim()
        return other.isEmpty() || other == id
    }

    /** The desktop-specific list that wins over the user's choice for [type], if there is one. */
    fun overridingFile(type: String): String? {
        val config = env["XDG_CONFIG_HOME"]?.ifEmpty { null } ?: File(AppDirs.home, ".config").path
        val desktops = env["XDG_CURRENT_DESKTOP"].orEmpty().split(':').filter { it.isNotEmpty() }.map { it.lowercase() }
        return desktops.map { File(config, "$it-mimeapps.list") }.firstOrNull { file ->
            file.isFile && file.readLines().any { it.startsWith("$type=") }
        }?.name
    }
}
