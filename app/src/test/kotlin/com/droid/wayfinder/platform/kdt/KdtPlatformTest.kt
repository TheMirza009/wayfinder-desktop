// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(InternalCoroutinesApi::class)

package com.droid.wayfinder.platform.kdt

import androidx.compose.ui.input.pointer.PointerIcon
import java.awt.Cursor
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.internal.MainDispatcherFactory
import org.jetbrains.desktop.linux.PointerShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class KdtPlatformTest {
    @Test fun cursorShapes() {
        assertEquals(PointerShape.Pointer, pointerShape(PointerIcon.Hand))
        assertEquals(PointerShape.Text, pointerShape(PointerIcon.Text))
        assertEquals(PointerShape.EwResize, pointerShape(PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR))))
        assertEquals(PointerShape.Default, pointerShape(PointerIcon.Default))
    }

    private class FakeDispatcher : MainCoroutineDispatcher() {
        override val immediate: MainCoroutineDispatcher get() = this
        override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
    }

    private class FakeFactory(override val loadPriority: Int, val dispatcher: MainCoroutineDispatcher) : MainDispatcherFactory {
        override fun createDispatcher(allFactories: List<MainDispatcherFactory>) = dispatcher
    }

    @Test fun outsideKdtModeTheFactoryHandsOverDownwards() {
        val swing = FakeFactory(0, FakeDispatcher())
        val test = FakeFactory(Int.MAX_VALUE, FakeDispatcher())
        val ours = KdtMainFactory()
        assertSame(swing.dispatcher, ours.createDispatcher(listOf(test, ours, swing)))
    }
}
