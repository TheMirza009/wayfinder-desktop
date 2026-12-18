// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.droid.wayfinder.ui.theme.WayfinderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import com.droid.wayfinder.ui.list.CONTEXT_SUBMENU_CARD_TAG
import com.droid.wayfinder.ui.list.MenuController
import com.droid.wayfinder.ui.list.MenuEntry
import com.droid.wayfinder.ui.list.MenuHost

/** The cascading card leaves with its menu and fades on every close; it used to be cut in one frame. */
class SubmenuExitTest {
    @get:Rule val rule = createComposeRule()

    private fun openMenu(): MenuController {
        val menu = MenuController()
        menu.show(
            Offset(40f, 40f),
            listOf(
                MenuEntry.Item("Parent", submenu = { listOf(MenuEntry.Item("Child") {}) }) {},
                MenuEntry.Item("Other") {},
            ),
        )
        rule.setContent { WayfinderTheme(false) { MenuHost(menu) } }
        rule.waitForIdle()
        rule.onNodeWithText("Parent").performClick()
        rule.waitForIdle()
        return menu
    }

    private fun cards() = rule.onAllNodesWithTag(CONTEXT_SUBMENU_CARD_TAG).fetchSemanticsNodes().size

    @Test
    fun submenuStaysThroughTheMenuExitAndIsGoneAfterwards() {
        val menu = openMenu()
        assertEquals(1, cards())
        rule.mainClock.autoAdvance = false
        menu.dismiss()
        rule.mainClock.advanceTimeBy(30)
        // Still drawn (fading with the menu), not cut.
        assertEquals(1, cards())
        rule.mainClock.advanceTimeBy(1000)
        assertEquals(0, cards())
    }
}
