// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths

/** lstat(2) result, read through the JDK "unix" attribute view (one system call per path). */
data class PosixStat(val mode: Int, val inode: Long, val links: Long, val uid: Int, val gid: Int, val size: Long)

/** lstat(2) of [path] without following symbolic links; null when it does not exist or cannot be read. */
fun lstat(path: String): PosixStat? = runCatching {
    val a = Files.readAttributes(Paths.get(path), "unix:mode,ino,nlink,uid,gid,size", LinkOption.NOFOLLOW_LINKS)
    PosixStat(
        mode = a["mode"] as Int,
        inode = a["ino"] as Long,
        links = (a["nlink"] as Number).toLong(),
        uid = a["uid"] as Int,
        gid = a["gid"] as Int,
        size = a["size"] as Long,
    )
}.getOrNull()
