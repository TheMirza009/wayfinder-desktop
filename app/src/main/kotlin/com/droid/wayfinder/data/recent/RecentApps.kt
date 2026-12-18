// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.recent

/** The applications recently used to open each MIME type, newest first (the "Open with" submenu lists them). */
object RecentApps {

    // ── Control Panel ─────────────────────────────────────────────────────────

    /** Applications remembered per MIME type. */
    const val RECENT_APPS_MAX = 5

    /** One line per type: the type, a tab, then the desktop-file ids separated by commas. */
    fun parse(raw: String?): Map<String, List<String>> = raw.orEmpty().lineSequence().mapNotNull { line ->
        val type = line.substringBefore('\t', "").trim()
        val ids = line.substringAfter('\t', "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (type.isEmpty() || ids.isEmpty()) null else type to ids.distinct().take(RECENT_APPS_MAX)
    }.toMap()

    fun serialize(map: Map<String, List<String>>): String =
        map.entries.filter { it.key.isNotEmpty() && it.value.isNotEmpty() }.joinToString("\n") { it.key + "\t" + it.value.joinToString(",") }

    /** [id] moved to the front of [type]'s list, without duplicates, capped at [RECENT_APPS_MAX]. */
    fun push(map: Map<String, List<String>>, type: String, id: String): Map<String, List<String>> =
        map + (type to (listOf(id) + map[type].orEmpty().filter { it != id }).take(RECENT_APPS_MAX))
}
