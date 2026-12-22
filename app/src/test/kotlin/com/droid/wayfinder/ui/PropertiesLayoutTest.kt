// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.droid.wayfinder.data.fs.Checksums
import com.droid.wayfinder.data.fs.PosixInfo
import com.droid.wayfinder.data.media.ImageInfo
import com.droid.wayfinder.data.fs.LocalFileSystem
import com.droid.wayfinder.ui.theme.WayfinderTheme
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import com.droid.wayfinder.ui.browser.Dialog
import com.droid.wayfinder.ui.dialogs.PROPERTIES_TABS_TAG
import com.droid.wayfinder.ui.dialogs.PropertiesBody
import com.droid.wayfinder.ui.dialogs.PropertiesDialog
import com.droid.wayfinder.ui.dialogs.propertiesValueTextStyle
import com.droid.wayfinder.ui.dialogs.shouldStackPropertiesRows

class PropertiesLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val scrollbar = SCROLLBAR_TRACK_TAG_PREFIX + "propertiesDialog"
    private val sums = Checksums(sha256 = "a".repeat(64), crc32 = "deadbeef")

    private fun dialog(): Dialog.Properties {
        val file = Files.createTempFile("wayfinder-props", ".png").toFile().apply { deleteOnExit() }
        return Dialog.Properties(
            listOf(LocalFileSystem().stat(file.path)!!), bytes = 10, items = 1,
            posix = PosixInfo(mode = 0b110_100_100, inode = 7, links = 1, uid = 1000, gid = 1000),
            imageInfo = ImageInfo(width = 640, height = 480), checksums = sums,
        )
    }

    // The body is weighted inside a height-bounded column, as in AlertDialog's text slot.
    private fun show(maxHeight: Dp, d: () -> Dialog.Properties) = compose.setContent {
        WayfinderTheme(false) {
            Column(Modifier.width(512.dp).heightIn(max = maxHeight).testTag("host")) {
                Box(Modifier.weight(1f, fill = false)) { PropertiesBody(d()) { _, _ -> } }
            }
        }
    }

    @Test
    fun fitsWithoutScrollbarWhenThereIsRoom() {
        val d = dialog()
        show(2000.dp) { d }
        assertTrue(compose.onNodeWithTag("host").getUnclippedBoundsInRoot().height < 700.dp)
        compose.onNodeWithText("CRC32").assertIsDisplayed()
        compose.onNodeWithTag(scrollbar).assertDoesNotExist()
    }

    @Test
    fun tooTallContentBecomesTabs() {
        val d = dialog()
        show(300.dp) { d }
        compose.onNodeWithTag(PROPERTIES_TABS_TAG).assertIsDisplayed()
        listOf("General", "POSIX", "Image & EXIF", "Checksums").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        // Only the first tab's rows are on screen.
        compose.onNodeWithText("Path").assertIsDisplayed()
        compose.onNodeWithText("CRC32").assertDoesNotExist()
    }

    @Test
    fun generalAndPosixShareATabWhenTheyFitTogether() {
        val d = dialog()
        show(500.dp) { d }
        compose.onNodeWithTag(PROPERTIES_TABS_TAG).assertIsDisplayed()
        // Only the section heading is left: there is no POSIX tab.
        compose.onAllNodesWithText("POSIX").assertCountEquals(1)
        compose.onNodeWithText("Path").assertIsDisplayed()
        compose.onNodeWithText("Permissions").assertIsDisplayed()
    }

    @Test
    fun tabsAreAsTallAsTheirTallestTabNotTheHeightOffered() {
        val d = dialog()
        var limit by mutableStateOf(2000.dp)
        compose.setContent {
            WayfinderTheme(false) {
                Column(Modifier.width(512.dp).heightIn(max = limit).testTag("host")) {
                    Box(Modifier.weight(1f, fill = false)) { PropertiesBody(d) { _, _ -> } }
                }
            }
        }
        val flat = compose.onNodeWithTag("host").getUnclippedBoundsInRoot().height
        // Offer a little less than everything needs: tabs appear, but they don't grow to fill what is offered.
        limit = flat - 10.dp
        compose.waitForIdle()
        compose.onNodeWithTag(PROPERTIES_TABS_TAG).assertIsDisplayed()
        assertTrue(compose.onNodeWithTag(PROPERTIES_TABS_TAG).getUnclippedBoundsInRoot().height < limit - 40.dp)
    }

    @Test
    fun clickingATabShowsItsSection() {
        val d = dialog()
        show(300.dp) { d }
        compose.onNodeWithText("Checksums").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(sums.sha256).assertIsDisplayed()
        compose.onNodeWithText("Path").assertDoesNotExist()
    }

    @Test
    fun swipingChangesTheTab() {
        val d = dialog()
        show(300.dp) { d }
        compose.onNodeWithTag(PROPERTIES_TABS_TAG).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithText("Permissions").assertIsDisplayed()
    }

    @Test
    fun scrollbarDoesNotCoverContent() {
        val d = dialog()
        show(200.dp) { d }
        compose.onNodeWithText("Checksums").performClick()
        compose.waitForIdle()
        val bar = compose.onNodeWithTag(scrollbar).getUnclippedBoundsInRoot()
        assertTrue(compose.onNodeWithText(sums.sha256).getUnclippedBoundsInRoot().right <= bar.left)
        compose.onNodeWithText(sums.crc32).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun noTabsWhenOnePageFitsEvenIfPartsAreMissing() {
        // Nothing but the General page (a folder has no hashes and no image data): never tabs, even in a short host.
        val folder = Files.createTempDirectory("wayfinder-props-dir").toFile().apply { deleteOnExit() }
        val d = Dialog.Properties(listOf(LocalFileSystem().stat(folder.path)!!), bytes = 10, items = 1)
        show(2000.dp) { d }
        compose.onNodeWithTag(PROPERTIES_TABS_TAG).assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun dialogKeepsAMarginInAShortWindowAndTurnsIntoTabs() = runDesktopComposeUiTest(1000, 400) {
        val d = dialog()
        setContent { WayfinderTheme(false) { PropertiesDialog(d, {}) { _, _ -> } } }
        onNodeWithTag(PROPERTIES_TABS_TAG).assertIsDisplayed()
        // Tabs fill the dialog's body, so the dialog (body, title, button) is at most the window less its margins.
        assertTrue(onNodeWithTag(PROPERTIES_TABS_TAG).getUnclippedBoundsInRoot().height <= 400.dp - 48.dp)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun anImageFitsInTheCapWithoutTabsInATallWindow() = runDesktopComposeUiTest(1000, 1400) {
        val d = dialog()
        setContent { WayfinderTheme(false) { PropertiesDialog(d, {}) { _, _ -> } } }
        onNodeWithTag(PROPERTIES_TABS_TAG).assertDoesNotExist()
        onNodeWithText(sums.crc32).assertIsDisplayed()
    }

    @Test
    fun rowsDoNotMoveWhenChecksumsArrive() {
        val done = dialog()
        var d by mutableStateOf(done.copy(checksums = null, hashProgress = "Computing SHA-256 & CRC32… 10%"))
        show(2000.dp) { d }
        val before = compose.onNodeWithText("CRC32").getUnclippedBoundsInRoot()
        d = done
        compose.waitForIdle()
        assertEquals(before, compose.onNodeWithText("CRC32").getUnclippedBoundsInRoot())
    }

    @Test
    fun shouldStackPropertiesRowsRespondsToNarrowWidthsAndLargeFontScales() {
        // Desktop / tablet / wide dialog content widths stay two-column up to 1.2x font scale.
        assertFalse(shouldStackPropertiesRows(availableWidthDp = 500f, fontScale = 1.0f))
        assertFalse(shouldStackPropertiesRows(availableWidthDp = 380f, fontScale = 1.0f))
        assertFalse(shouldStackPropertiesRows(availableWidthDp = 380f, fontScale = 1.2f))

        // Narrow viewports (< 380dp) switch to stacked label-above-value rows.
        assertTrue(shouldStackPropertiesRows(availableWidthDp = 379f, fontScale = 1.0f))
        assertTrue(shouldStackPropertiesRows(availableWidthDp = 340f, fontScale = 1.0f))
        assertTrue(shouldStackPropertiesRows(availableWidthDp = 280f, fontScale = 1.0f))

        // Font scales above 1.2x switch to stacked rows to prevent mid-word breaks in localized labels.
        assertTrue(shouldStackPropertiesRows(availableWidthDp = 480f, fontScale = 1.25f))
        assertTrue(shouldStackPropertiesRows(availableWidthDp = 520f, fontScale = 1.3f))
        assertTrue(shouldStackPropertiesRows(availableWidthDp = 520f, fontScale = 1.5f))
    }

    @Test
    fun propertiesValueTextStyleEnforcesLtrAndMonospaceOnlyWhenMonoEnabled() {
        val base = TextStyle.Default
        val regular = propertiesValueTextStyle(base, mono = false)
        assertNull(regular.fontFamily)
        assertEquals(TextDirection.Unspecified, regular.textDirection)

        val monoStyle = propertiesValueTextStyle(base, mono = true)
        assertEquals(FontFamily.Monospace, monoStyle.fontFamily)
        assertEquals(TextDirection.Ltr, monoStyle.textDirection)
    }
}
