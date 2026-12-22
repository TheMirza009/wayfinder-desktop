// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform.kdt

import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import java.awt.event.InputEvent
import java.awt.event.KeyEvent as AwtKeyEvent
import org.jetbrains.desktop.linux.KeyCode
import org.jetbrains.desktop.linux.KeyModifiers

/** Turns KDT key events into the AWT key codes and modifiers that Compose desktop's KeyEvent is built from. */
internal object KdtKeys {
    data class AwtKey(val code: Int, val location: Int)

    private const val STANDARD = AwtKeyEvent.KEY_LOCATION_STANDARD
    private const val NUMPAD = AwtKeyEvent.KEY_LOCATION_NUMPAD
    private const val LEFT = AwtKeyEvent.KEY_LOCATION_LEFT
    private const val RIGHT = AwtKeyEvent.KEY_LOCATION_RIGHT
    private val UNKNOWN = AwtKey(AwtKeyEvent.VK_UNDEFINED, AwtKeyEvent.KEY_LOCATION_UNKNOWN)

    /**
     * Letters and digits follow the keyboard layout, as AWT does on X11 (Ctrl+A selects all on AZERTY too).
     * Everything else follows the physical key, so Shift+1 is still VK_1 and shortcuts work on non-Latin layouts.
     * [keyCode] is KDT's xkb key code (KeyCode), [keySym] the symbol the layout produced (KeySym).
     */
    fun awtKey(keyCode: UInt, keySym: UInt): AwtKey {
        val sym = keySym.toInt()
        return when (sym) {
            in 'a'.code..'z'.code -> AwtKey(AwtKeyEvent.VK_A + sym - 'a'.code, STANDARD)
            in 'A'.code..'Z'.code -> AwtKey(AwtKeyEvent.VK_A + sym - 'A'.code, STANDARD)
            in '0'.code..'9'.code -> AwtKey(AwtKeyEvent.VK_0 + sym - '0'.code, STANDARD)
            else -> PHYSICAL[keyCode] ?: UNKNOWN
        }
    }

    /** Whether a key press also types [characters] (AWT's KEY_TYPED): printable, and no Ctrl or Alt shortcut. */
    fun typesText(held: Set<KeyModifiers>, characters: String?): Boolean =
        !characters.isNullOrEmpty() && KeyModifiers.Control !in held && KeyModifiers.Alt !in held && characters.none { it.isISOControl() }

    fun awtModifiers(held: Set<KeyModifiers>): Int {
        var mask = 0
        if (KeyModifiers.Shift in held) mask = mask or InputEvent.SHIFT_DOWN_MASK
        if (KeyModifiers.Control in held) mask = mask or InputEvent.CTRL_DOWN_MASK
        if (KeyModifiers.Alt in held) mask = mask or InputEvent.ALT_DOWN_MASK
        if (KeyModifiers.Logo in held) mask = mask or InputEvent.META_DOWN_MASK
        return mask
    }

    fun pointerModifiers(held: Set<KeyModifiers>) = PointerKeyboardModifiers(
        isCtrlPressed = KeyModifiers.Control in held,
        isAltPressed = KeyModifiers.Alt in held,
        isShiftPressed = KeyModifiers.Shift in held,
        isMetaPressed = KeyModifiers.Logo in held,
    )

    private val PHYSICAL: Map<UInt, AwtKey> = buildMap {
        fun key(code: UInt, vk: Int, location: Int = STANDARD) = put(code, AwtKey(vk, location))
        key(KeyCode.Escape, AwtKeyEvent.VK_ESCAPE)
        listOf(KeyCode.`1`, KeyCode.`2`, KeyCode.`3`, KeyCode.`4`, KeyCode.`5`, KeyCode.`6`, KeyCode.`7`, KeyCode.`8`, KeyCode.`9`)
            .forEachIndexed { i, code -> key(code, AwtKeyEvent.VK_1 + i) }
        key(KeyCode.`0`, AwtKeyEvent.VK_0)
        val letters = mapOf(
            KeyCode.Q to 'Q', KeyCode.W to 'W', KeyCode.E to 'E', KeyCode.R to 'R', KeyCode.T to 'T', KeyCode.Y to 'Y',
            KeyCode.U to 'U', KeyCode.I to 'I', KeyCode.O to 'O', KeyCode.P to 'P', KeyCode.A to 'A', KeyCode.S to 'S',
            KeyCode.D to 'D', KeyCode.F to 'F', KeyCode.G to 'G', KeyCode.H to 'H', KeyCode.J to 'J', KeyCode.K to 'K',
            KeyCode.L to 'L', KeyCode.Z to 'Z', KeyCode.X to 'X', KeyCode.C to 'C', KeyCode.V to 'V', KeyCode.B to 'B',
            KeyCode.N to 'N', KeyCode.M to 'M',
        )
        for ((code, letter) in letters) key(code, AwtKeyEvent.VK_A + (letter - 'A'))
        key(KeyCode.minus, AwtKeyEvent.VK_MINUS)
        key(KeyCode.equal, AwtKeyEvent.VK_EQUALS)
        key(KeyCode.BackSpace, AwtKeyEvent.VK_BACK_SPACE)
        key(KeyCode.Tab, AwtKeyEvent.VK_TAB)
        key(KeyCode.bracketleft, AwtKeyEvent.VK_OPEN_BRACKET)
        key(KeyCode.bracketright, AwtKeyEvent.VK_CLOSE_BRACKET)
        key(KeyCode.Return, AwtKeyEvent.VK_ENTER)
        key(KeyCode.semicolon, AwtKeyEvent.VK_SEMICOLON)
        key(KeyCode.apostrophe, AwtKeyEvent.VK_QUOTE)
        key(KeyCode.grave, AwtKeyEvent.VK_BACK_QUOTE)
        key(KeyCode.backslash, AwtKeyEvent.VK_BACK_SLASH)
        key(KeyCode.comma, AwtKeyEvent.VK_COMMA)
        key(KeyCode.period, AwtKeyEvent.VK_PERIOD)
        key(KeyCode.slash, AwtKeyEvent.VK_SLASH)
        key(KeyCode.space, AwtKeyEvent.VK_SPACE)
        key(KeyCode.Control_L, AwtKeyEvent.VK_CONTROL, LEFT)
        key(KeyCode.Control_R, AwtKeyEvent.VK_CONTROL, RIGHT)
        key(KeyCode.Shift_L, AwtKeyEvent.VK_SHIFT, LEFT)
        key(KeyCode.Shift_R, AwtKeyEvent.VK_SHIFT, RIGHT)
        key(KeyCode.Alt_L, AwtKeyEvent.VK_ALT, LEFT)
        key(KeyCode.Alt_R, AwtKeyEvent.VK_ALT, RIGHT)
        key(KeyCode.Super_L, AwtKeyEvent.VK_META, LEFT)
        key(KeyCode.Super_R, AwtKeyEvent.VK_META, RIGHT)
        key(KeyCode.Caps_Lock, AwtKeyEvent.VK_CAPS_LOCK)
        key(KeyCode.Num_Lock, AwtKeyEvent.VK_NUM_LOCK, NUMPAD)
        key(KeyCode.Scroll_Lock, AwtKeyEvent.VK_SCROLL_LOCK)
        listOf(KeyCode.F1, KeyCode.F2, KeyCode.F3, KeyCode.F4, KeyCode.F5, KeyCode.F6, KeyCode.F7, KeyCode.F8, KeyCode.F9, KeyCode.F10)
            .forEachIndexed { i, code -> key(code, AwtKeyEvent.VK_F1 + i) }
        key(KeyCode.F11, AwtKeyEvent.VK_F11)
        key(KeyCode.F12, AwtKeyEvent.VK_F12)
        listOf(KeyCode.KP_0, KeyCode.KP_1, KeyCode.KP_2, KeyCode.KP_3, KeyCode.KP_4, KeyCode.KP_5, KeyCode.KP_6, KeyCode.KP_7, KeyCode.KP_8, KeyCode.KP_9)
            .forEachIndexed { i, code -> key(code, AwtKeyEvent.VK_NUMPAD0 + i, NUMPAD) }
        key(KeyCode.KP_Multiply, AwtKeyEvent.VK_MULTIPLY, NUMPAD)
        key(KeyCode.KP_Subtract, AwtKeyEvent.VK_SUBTRACT, NUMPAD)
        key(KeyCode.KP_Add, AwtKeyEvent.VK_ADD, NUMPAD)
        key(KeyCode.KP_DOT, AwtKeyEvent.VK_DECIMAL, NUMPAD)
        key(KeyCode.KP_Divide, AwtKeyEvent.VK_DIVIDE, NUMPAD)
        key(KeyCode.KP_Enter, AwtKeyEvent.VK_ENTER, NUMPAD)
        key(KeyCode.Home, AwtKeyEvent.VK_HOME)
        key(KeyCode.End, AwtKeyEvent.VK_END)
        key(KeyCode.Page_Up, AwtKeyEvent.VK_PAGE_UP)
        key(KeyCode.Page_Down, AwtKeyEvent.VK_PAGE_DOWN)
        key(KeyCode.Up, AwtKeyEvent.VK_UP)
        key(KeyCode.Down, AwtKeyEvent.VK_DOWN)
        key(KeyCode.Left, AwtKeyEvent.VK_LEFT)
        key(KeyCode.Right, AwtKeyEvent.VK_RIGHT)
        key(KeyCode.Insert, AwtKeyEvent.VK_INSERT)
        key(KeyCode.Delete, AwtKeyEvent.VK_DELETE)
        key(KeyCode.Pause, AwtKeyEvent.VK_PAUSE)
        key(KeyCode.Print, AwtKeyEvent.VK_PRINTSCREEN)
        key(KeyCode.Menu, AwtKeyEvent.VK_CONTEXT_MENU)
    }
}
