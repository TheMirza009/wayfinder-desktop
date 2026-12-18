// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

/** Volumes that could only be mounted read-only (NTFS left dirty by Windows), so the next mount asks for one password. */
object ReadOnlyDrives {

    // ── Control Panel ─────────────────────────────────────────────────────────

    /** One key per line ([BlockDevice.key]). */
    fun parse(raw: String?): Set<String> = raw.orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun serialize(keys: Set<String>): String = keys.filter { it.isNotBlank() }.joinToString("\n")

    fun add(keys: Set<String>, key: String): Set<String> = if (key.isBlank()) keys else keys + key

    fun remove(keys: Set<String>, key: String): Set<String> = keys - key
}
