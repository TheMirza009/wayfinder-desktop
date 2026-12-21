// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.droid.wayfinder.ui.list.DragController
import com.droid.wayfinder.ui.list.DropTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DragControllerTest {
    // A folder view for /a filling the window, a folder row /a/sub inside it, and a second pane for /b.
    private fun controller(drops: MutableList<Triple<String, List<String>, Boolean>>) = DragController().apply {
        register("paneA", DropTarget("/a", Rect(0f, 0f, 500f, 500f)))
        register("rowSub", DropTarget("/a/sub", Rect(0f, 0f, 500f, 40f)))
        register("paneB", DropTarget("/b", Rect(500f, 0f, 1000f, 500f)))
        onDrop = { target, paths, copy -> drops += Triple(target, paths, copy) }
    }

    @Test fun externalDropOnEmptySpaceLandsInTheShownFolder() {
        val drops = mutableListOf<Triple<String, List<String>, Boolean>>()
        controller(drops).dropExternal(Offset(100f, 300f), listOf("/x/file.txt"))
        assertEquals(listOf(Triple("/a", listOf("/x/file.txt"), true)), drops)
    }

    @Test fun externalDropOnAFolderRowStillLandsInThatFolder() {
        val drops = mutableListOf<Triple<String, List<String>, Boolean>>()
        controller(drops).dropExternal(Offset(100f, 20f), listOf("/x/file.txt"))
        assertEquals("/a/sub", drops.single().first)
    }

    @Test fun inAppDragSkipsTheFolderItAlreadyLivesIn() {
        val drag = controller(mutableListOf())
        drag.start(listOf("/a/file.txt"), Offset(100f, 300f))
        assertNull(drag.hover)
        drag.move(Offset(100f, 20f), copy = false)
        assertEquals("/a/sub", drag.hover)
        drag.move(Offset(700f, 300f), copy = false)
        assertEquals("/b", drag.hover)
    }
}
