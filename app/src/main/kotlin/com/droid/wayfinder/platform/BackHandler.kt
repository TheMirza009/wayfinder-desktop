// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Desktop stand-in for Android's back dispatcher: Escape runs the most recently registered enabled
 * [BackHandler]. Each window installs one [BackDispatcher] and forwards Escape key-downs to [dispatch].
 */
class BackDispatcher {
    internal class Entry(var enabled: Boolean, var onBack: () -> Unit)
    private val entries = ArrayList<Entry>()

    internal fun add(entry: Entry) { entries += entry }
    internal fun remove(entry: Entry) { entries -= entry }

    /** Runs the newest enabled handler; false when none is enabled (let the key through). */
    fun dispatch(): Boolean {
        val entry = entries.lastOrNull { it.enabled } ?: return false
        entry.onBack()
        return true
    }
}

val LocalBackDispatcher = compositionLocalOf<BackDispatcher?> { null }

/** Same contract as androidx.activity.compose.BackHandler. */
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val dispatcher = LocalBackDispatcher.current ?: return
    val currentOnBack = rememberUpdatedState(onBack)
    val entry = remember { BackDispatcher.Entry(enabled) { currentOnBack.value() } }
    SideEffect { entry.enabled = enabled }
    DisposableEffect(dispatcher) {
        dispatcher.add(entry)
        onDispose { dispatcher.remove(entry) }
    }
}
