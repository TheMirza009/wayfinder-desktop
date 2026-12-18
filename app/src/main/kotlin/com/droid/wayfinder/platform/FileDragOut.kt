// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import java.awt.datatransfer.Transferable
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.TransferHandler

/**
 * Hands an in-progress file drag to Java's native drag and drop, so other applications can receive it.
 * Only copying is offered: a receiving application can never remove the originals.
 */
object FileDragOut {
    fun start(source: JComponent, paths: List<String>, onFailure: (String) -> Unit = {}) {
        SwingUtilities.invokeLater {
            val handler = object : TransferHandler() {
                override fun getSourceActions(c: JComponent) = COPY
                override fun createTransferable(c: JComponent): Transferable = FileClipboard.transferable(paths)
                override fun exportDone(c: JComponent, data: Transferable?, action: Int) {
                    Trace.mark("drag out finished, action $action")
                    c.transferHandler = null
                }
            }
            source.transferHandler = handler
            val press = MouseEvent(
                source, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis(), InputEvent.BUTTON1_DOWN_MASK,
                source.width / 2, source.height / 2, 1, false, MouseEvent.BUTTON1,
            )
            try {
                Trace.mark("drag out started")
                handler.exportAsDrag(source, press, TransferHandler.COPY)
            } catch (e: Exception) {
                // Typically InvalidDnDOperationException: the window system refused to start a drag.
                source.transferHandler = null
                onFailure("Couldn't drag out of the window: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }
}
