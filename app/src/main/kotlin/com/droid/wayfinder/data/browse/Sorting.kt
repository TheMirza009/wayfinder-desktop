// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import com.ibm.icu.text.MessageFormat
import java.text.Normalizer
import java.text.NumberFormat
import java.util.Locale

/** Case-insensitive comparison that orders embedded numbers numerically (file2 < file10). Allocates nothing. */
fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            // Skip leading zeros: the longer run of digits is then the bigger number, and equal lengths compare digit by digit.
            var si = i
            while (si < a.length && a[si] == '0') si++
            var sj = j
            while (sj < b.length && b[sj] == '0') sj++
            var ei = si
            while (ei < a.length && a[ei].isDigit()) ei++
            var ej = sj
            while (ej < b.length && b[ej].isDigit()) ej++
            if (ei - si != ej - sj) return (ei - si).compareTo(ej - sj)
            for (k in 0 until ei - si) {
                val c = a[si + k].compareTo(b[sj + k])
                if (c != 0) return c
            }
            i = ei
            j = ej
        } else {
            val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
            if (c != 0) return c
            i++
            j++
        }
    }
    return (a.length - i).compareTo(b.length - j)
}

fun sortEntries(
    entries: List<FileEntry>,
    key: SortKey,
    ascending: Boolean,
    foldersFirst: Boolean = true,
): List<FileEntry> {
    val base: Comparator<FileEntry> = when (key) {
        SortKey.Name -> Comparator { x, y -> naturalCompare(x.name, y.name) }
        SortKey.Modified -> Comparator { x, y -> x.modified.compareTo(y.modified) }
        SortKey.Size -> Comparator { x, y -> x.size.compareTo(y.size) }
        SortKey.Type -> Comparator { x, y ->
            val c = x.typeLabel.compareTo(y.typeLabel, ignoreCase = true)
            if (c != 0) c else naturalCompare(x.name, y.name)
        }
        SortKey.Tags -> {
            val marks = TagIndex.marks
            Comparator { x, y ->
                val c = marks.rank(x.path).compareTo(marks.rank(y.path))
                if (c != 0) c else naturalCompare(x.name, y.name)
            }
        }
        SortKey.Permissions -> Comparator { x, y ->
            val c = (x.mode and 0xFFF).compareTo(y.mode and 0xFFF)
            if (c != 0) c else naturalCompare(x.name, y.name)
        }
    }
    val directed = if (ascending) base else base.reversed()
    val cmp = if (foldersFirst) {
        Comparator<FileEntry> { x, y ->
            if (x.isDir != y.isDir) if (x.isDir) -1 else 1 else directed.compare(x, y)
        }
    } else directed
    return entries.sortedWith(cmp)
}

/**
 * Formats [bytes] into a human-readable size string using locale-aware decimal and grouping separators.
 */
fun formatSize(bytes: Long, locale: Locale = Locale.getDefault()): String {
    val formats = sizeFormats.get()?.takeIf { it.locale == locale } ?: SizeFormats(locale).also(sizeFormats::set)
    if (bytes < 1024) return "${formats.integer.format(bytes)} B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var u = -1
    while (v >= 1024 && u < units.lastIndex) { v /= 1024; u++ }
    return if (v >= 100 || v == v.toLong().toDouble()) {
        "${formats.integer.format(v.toLong())} ${units[u]}"
    } else {
        "${formats.oneDecimal.format(v)} ${units[u]}"
    }
}

/** One set of number formats per thread and locale: creating them is far slower than formatting a number. */
private class SizeFormats(val locale: Locale) {
    val integer: NumberFormat = NumberFormat.getIntegerInstance(locale)
    val oneDecimal: NumberFormat = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }
}

private val sizeFormats = ThreadLocal<SizeFormats>()

/** Formats an item count using ICU MessageFormat plural rules (`=1` and `other`). */
fun formatItemCount(count: Int, locale: Locale = Locale.getDefault()): String =
    runCatching {
        MessageFormat("{0, plural, =1 {# item} other {# items}}", locale).format(arrayOf(count))
    }.getOrElse {
        if (count == 1) "1 item" else "${NumberFormat.getIntegerInstance(locale).format(count)} items"
    }

/** Formats a selected-item count using ICU MessageFormat plural rules (`=1` and `other`). */
fun formatSelectedCount(count: Int, locale: Locale = Locale.getDefault()): String =
    runCatching {
        MessageFormat("{0, plural, =1 {# selected} other {# selected}}", locale).format(arrayOf(count))
    }.getOrElse {
        "${NumberFormat.getIntegerInstance(locale).format(count)} selected"
    }

/** Formats a search result count using ICU MessageFormat plural rules (`=1` and `other`). */
fun formatResultCount(count: Int, locale: Locale = Locale.getDefault()): String =
    runCatching {
        MessageFormat("{0, plural, =1 {# result} other {# results}}", locale).format(arrayOf(count))
    }.getOrElse {
        if (count == 1) "1 result" else "${NumberFormat.getIntegerInstance(locale).format(count)} results"
    }

/** Strips accents for forgiving search matching. */
fun foldForSearch(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
