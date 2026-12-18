// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import com.droid.wayfinder.data.browse.formatSize
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import com.droid.wayfinder.ui.list.formatDate

/** The cached formatters give the same text as creating them every time. */
class CachedFormattingTest {
    private val locales = listOf(Locale.US, Locale.GERMANY, Locale.forLanguageTag("ar-EG"))

    private fun dateReference(ms: Long, locale: Locale): String {
        val d = Date(ms)
        val sameYear = Calendar.getInstance(locale).get(Calendar.YEAR) == Calendar.getInstance(locale).apply { time = d }.get(Calendar.YEAR)
        return if (sameYear) {
            runCatching { com.ibm.icu.text.DateFormat.getInstanceForSkeleton("MMMdjm", locale).format(d) }
                .getOrElse { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale).format(d) }
        } else {
            DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(d)
        }
    }

    private fun sizeReference(bytes: Long, locale: Locale): String {
        if (bytes < 1024) return "${NumberFormat.getIntegerInstance(locale).format(bytes)} B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = bytes.toDouble()
        var u = -1
        while (v >= 1024 && u < units.lastIndex) { v /= 1024; u++ }
        return if (v >= 100 || v == v.toLong().toDouble()) "${NumberFormat.getIntegerInstance(locale).format(v.toLong())} ${units[u]}"
        else "${NumberFormat.getNumberInstance(locale).apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }.format(v)} ${units[u]}"
    }

    @Test fun datesMatch() {
        val now = System.currentTimeMillis()
        for (locale in locales) for (ms in listOf(now, now - 40L * 86_400_000, now - 900L * 86_400_000, 86_400_000L))
            assertEquals(dateReference(ms, locale), formatDate(ms, locale))
        assertEquals("", formatDate(0))
    }

    @Test fun sizesMatch() {
        for (locale in locales) for (b in listOf(0L, 1023, 1024, 1536, 10_240, 123_456, 5_000_000, 3L shl 30, 1L shl 41))
            assertEquals(sizeReference(b, locale), formatSize(b, locale))
    }
}
