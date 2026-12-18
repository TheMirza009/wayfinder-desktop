// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.recent

import java.io.InputStream
import java.net.URI
import java.time.Instant
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/** Reads the desktop's shared recent-files list (`~/.local/share/recently-used.xbel`). */
object RecentlyUsedXbel {
    data class Bookmark(val path: String, val modified: Long)

    fun parse(input: InputStream): List<Bookmark> = runCatching {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val nodes = factory.newDocumentBuilder().parse(input).getElementsByTagName("bookmark")
        (0 until nodes.length).mapNotNull { i ->
            val element = nodes.item(i) as Element
            runCatching {
                Bookmark(
                    path = java.io.File(URI(element.getAttribute("href"))).path,
                    modified = Instant.parse(element.getAttribute("modified")).toEpochMilli(),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())
}
