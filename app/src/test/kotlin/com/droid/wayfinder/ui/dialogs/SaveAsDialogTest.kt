// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.dialogs

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.droid.wayfinder.ui.theme.WayfinderTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveAsDialogTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private var saved: File? = null

    private fun show(start: File) = compose.setContent {
        WayfinderTheme(false) {
            SaveAsDialog("Save test", "report.json", "new".toByteArray(), start, listOf(start), onSaved = { saved = it }, onDismiss = {})
        }
    }

    @Test fun savesIntoAChosenSubfolder() {
        File(tmp.root, "inner").mkdir()
        show(tmp.root)
        // The listing runs on Dispatchers.IO, which the test rule doesn't wait for.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("inner").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("inner").performClick()
        compose.onNodeWithTag(SAVE_PATH_TAG).assertTextContains("inner", substring = true)
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { saved != null }
        assertEquals(File(tmp.root, "inner/report.json"), saved)
        assertEquals("new", saved!!.readText())
    }

    @Test fun asksBeforeReplacing() {
        val existing = File(tmp.root, "report.json").apply { writeText("old") }
        show(tmp.root)
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Replace").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("old", existing.readText())
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { saved != null }
        assertEquals("new", existing.readText())
    }

    @Test fun makesAFolderAndOpensIt() {
        show(tmp.root)
        compose.onNodeWithContentDescription("New folder").performClick()
        compose.onNodeWithText("Create").performClick()
        val made = File(tmp.root, "New folder")
        compose.waitUntil(5_000) { compose.onAllNodesWithText(made.path).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(true, made.isDirectory)
    }

    @Test fun acceptsATypedPathAndRefusesAnEmptyName() {
        val other = tmp.newFolder("elsewhere")
        show(tmp.newFolder("start"))
        compose.onNodeWithTag(SAVE_NAME_TAG).performTextReplacement("")
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(SAVE_NAME_TAG).performTextReplacement("${other.path}/typed.json")
        compose.onNodeWithTag(SAVE_CONFIRM_TAG).performClick()
        compose.waitUntil(5_000) { saved != null }
        assertEquals(File(other, "typed.json"), saved)
    }
}
