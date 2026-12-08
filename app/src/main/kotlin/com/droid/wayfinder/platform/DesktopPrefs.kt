// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

/** The desktop's interface settings that matter before the first window. */
data class DesktopPrefs(val dark: Boolean = false, val animations: Boolean = true) {
    companion object {
        /** One `gsettings` call; the defaults when it is missing. Blocking. */
        fun read(): DesktopPrefs = runCatching {
            val process = ProcessBuilder("gsettings", "list-recursively", "org.gnome.desktop.interface")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
            parse(process.inputStream.bufferedReader().readText()).also { process.waitFor() }
        }.getOrDefault(DesktopPrefs())

        /** Lines read `org.gnome.desktop.interface color-scheme 'prefer-dark'`. */
        internal fun parse(output: String): DesktopPrefs {
            fun value(key: String) = output.lineSequence()
                .firstOrNull { it.substringAfter(' ').startsWith("$key ") }?.substringAfterLast(' ')
            return DesktopPrefs(
                dark = value("color-scheme")?.contains("dark") == true,
                animations = value("enable-animations") != "false",
            )
        }
    }
}
