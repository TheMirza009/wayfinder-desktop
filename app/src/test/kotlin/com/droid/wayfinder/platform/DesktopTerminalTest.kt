// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopTerminalTest {
    private fun installed(vararg names: String): (String) -> Boolean = { it in names }

    @Test fun terminalVariableWins() =
        assertEquals(listOf("foot"), DesktopTerminal.command(mapOf("TERMINAL" to "foot"), installed("foot", "kitty", "xdg-terminal-exec")))

    @Test fun terminalVariableKeepsArguments() =
        assertEquals(listOf("kitty", "--single-instance"), DesktopTerminal.command(mapOf("TERMINAL" to "kitty --single-instance"), installed("kitty")))

    @Test fun missingTerminalVariableFallsThrough() =
        assertEquals(listOf("xterm"), DesktopTerminal.command(mapOf("TERMINAL" to "nope"), installed("xterm")))

    @Test fun xdgTerminalExecBeforeCandidates() =
        assertEquals(listOf("xdg-terminal-exec"), DesktopTerminal.command(emptyMap(), installed("kitty", "xdg-terminal-exec")))

    @Test fun firstCandidateWins() =
        assertEquals(listOf("kitty"), DesktopTerminal.command(emptyMap(), installed("xterm", "kitty", "foot")))

    @Test fun nothingInstalled() = assertNull(DesktopTerminal.command(emptyMap(), installed()))
}
