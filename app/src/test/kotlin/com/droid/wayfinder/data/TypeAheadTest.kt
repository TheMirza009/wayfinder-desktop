// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data

import com.droid.wayfinder.data.browse.typeAheadMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypeAheadTest {
    private val files = listOf("alpha", "Fig", "fern", "sand", "Fox", "zed").map { "/d/$it" to it }

    private fun match(focused: String?, prefix: String, cycle: Boolean = true) = typeAheadMatch(files, focused, prefix, cycle)

    @Test fun oneLetterFindsTheFirstFromNothing() = assertEquals("/d/Fig", match(null, "f"))

    @Test fun theSameLetterStepsThroughMatchesAndWraps() {
        assertEquals("/d/fern", match("/d/Fig", "f"))
        assertEquals("/d/Fox", match("/d/fern", "ff"))
        assertEquals("/d/Fig", match("/d/Fox", "fff"))
    }

    @Test fun differentLettersAreAPrefixSearch() {
        assertEquals("/d/fern", match("/d/sand", "fe"))
        assertEquals("/d/fern", match("/d/fern", "fe"))
        assertEquals("/d/Fox", match("/d/alpha", "fo"))
    }

    @Test fun cyclingOffAlwaysGoesToTheFirstMatch() {
        assertEquals("/d/Fig", match("/d/Fig", "f", cycle = false))
        assertEquals("/d/Fig", match("/d/fern", "ff", cycle = false))
    }

    @Test fun noMatchOrEmptyPrefixDoesNothing() {
        assertNull(match("/d/Fig", "q"))
        assertNull(match("/d/Fig", ""))
    }
}
