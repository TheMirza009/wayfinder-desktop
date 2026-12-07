// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.io.File

/**
 * XDG base directories for Wayfinder (https://specifications.freedesktop.org/basedir-spec/).
 * The `wayfinder.*Dir` system properties exist only so `./gradlew test` never touches the user's real folders.
 */
object AppDirs {
    private const val APP = "wayfinder"
    val home: File = File(System.getProperty("user.home"))
    val config: File = resolve("wayfinder.configDir", "XDG_CONFIG_HOME", ".config")
    val cache: File = resolve("wayfinder.cacheDir", "XDG_CACHE_HOME", ".cache")
    val data: File = resolve("wayfinder.dataDir", "XDG_DATA_HOME", ".local/share")

    private fun resolve(property: String, variable: String, fallback: String): File {
        System.getProperty(property)?.let { return File(it).apply { mkdirs() } }
        val base = System.getenv(variable)?.takeIf { it.startsWith("/") }?.let(::File) ?: File(home, fallback)
        return File(base, APP).apply { mkdirs() }
    }
}
