// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

/**
 * Which file a typed [prefix] jumps to, as in Windows Explorer and Dolphin. [entries] are (path, name) in list order.
 * - One letter, or the same letter again and again ("s", "ss", "sss"): the next name starting with it after the
 *   focused one, wrapping round, so pressing F repeatedly steps through every file starting with F.
 * - Several different letters ("sf"): the first name starting with all of them, staying on the focused file if it does.
 * With [cycle] off, any prefix goes to the first match.
 */
fun typeAheadMatch(entries: List<Pair<String, String>>, focused: String?, prefix: String, cycle: Boolean): String? {
    if (prefix.isEmpty()) return null
    val repeated = prefix.length > 1 && prefix.all { it.equals(prefix[0], ignoreCase = true) }
    val needle = if (repeated) prefix.take(1) else prefix
    val matches = entries.filter { it.second.startsWith(needle, ignoreCase = true) }
    if (matches.isEmpty()) return null
    if (!cycle) return matches.first().first
    val at = matches.indexOfFirst { it.first == focused }
    return when {
        needle.length == 1 -> matches[(at + 1) % matches.size].first
        at >= 0 -> matches[at].first
        else -> matches.first().first
    }
}
