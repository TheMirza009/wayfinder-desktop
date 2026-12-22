// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(InternalCoroutinesApi::class)

package com.droid.wayfinder.platform.kdt

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.internal.MainDispatcherFactory

/** Dispatchers.Main in KDT mode: the KDT event-loop thread, which is also Compose's UI thread. */
internal object KdtMain : MainCoroutineDispatcher() {
    override val immediate: MainCoroutineDispatcher get() = KdtImmediate
    override fun dispatch(context: CoroutineContext, block: Runnable) = KdtHost.post(block)
}

/** Dispatchers.Main.immediate: runs at once when already on the loop thread. */
internal object KdtImmediate : MainCoroutineDispatcher() {
    override val immediate: MainCoroutineDispatcher get() = this
    override fun isDispatchNeeded(context: CoroutineContext) = !KdtHost.onLoopThread()
    override fun dispatch(context: CoroutineContext, block: Runnable) = KdtHost.post(block)
}

/**
 * Chooses Dispatchers.Main (listed in META-INF/services/kotlinx.coroutines.internal.MainDispatcherFactory).
 * It outranks Swing's factory, so it is asked first, and hands over to the best factory below it when KDT mode is off.
 * One below the maximum: kotlinx-coroutines-test's factory (the maximum) must still win in tests, and it delegates
 * to the next one down, so this one must only ever delegate further down.
 */
class KdtMainFactory : MainDispatcherFactory {
    override val loadPriority: Int = Int.MAX_VALUE - 1

    override fun createDispatcher(allFactories: List<MainDispatcherFactory>): MainCoroutineDispatcher =
        if (KdtMode.active) KdtMain
        else allFactories.filter { it.loadPriority < loadPriority }.maxBy { it.loadPriority }.createDispatcher(allFactories)
}
