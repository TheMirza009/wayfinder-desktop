// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

/** Human labels for GVfs mount folders under `$XDG_RUNTIME_DIR/gvfs`. */
object GvfsNames {
    /** `smb-share:server=nas,share=media` → `media on nas`; `mtp:host=Google_Pixel_8a_X` → `Google Pixel 8a X`. */
    fun label(folderName: String): String {
        val type = folderName.substringBefore(':')
        val keys = folderName.substringAfter(':', "").split(',')
            .mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
            .toMap()
        return when {
            type == "smb-share" && keys["share"] != null && keys["server"] != null -> "${keys["share"]} on ${keys["server"]}"
            type == "mtp" || type == "gphoto2" -> keys["host"]?.replace('_', ' ') ?: folderName
            keys["host"] != null -> keys["host"]!!
            keys["server"] != null -> keys["server"]!!
            else -> folderName
        }
    }
}
