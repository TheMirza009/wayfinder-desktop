// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import com.droid.wayfinder.data.ViewMode
import kotlinx.coroutines.delay

/**
 * Visits the screens used most, so the JVM's AOT cache records their classes. Run once by
 * packaging/install.sh (`-Dwayfinder.training=true`) with throwaway settings and a throwaway folder.
 */
internal suspend fun runAotTraining(vm: BrowserViewModel) {
    suspend fun step(action: () -> Unit) {
        action()
        delay(350)
    }
    delay(1_000)
    for (mode in listOf(ViewMode.Details, ViewMode.List, ViewMode.Columns, ViewMode.Grid)) step { vm.setViewMode(mode) }
    repeat(3) { step { vm.moveFocus(1) } }
    step { vm.togglePreview() }
    step { vm.toggleQuickLook() }
    repeat(3) { step { vm.quickLookMove(1) } }
    step { vm.closeQuickLook() }
    step { vm.togglePreview() }
    step { vm.openPalette() }
    step { vm.closePalette() }
    step { vm.showSettings() }
    step { vm.closeSettings() }
    step { vm.setQuery("a") }
    step { vm.setQuery("") }
    step { vm.toggleDualPane() }
    step { vm.toggleDualPane() }
    step { vm.selectAll() }
    // Properties and Open With only read (`gio info`, `gio mime`): no app is launched, no default written.
    val file = vm.state.value.active.entries.firstOrNull { !it.isDir } ?: return
    step { vm.clearSelection() }
    step { vm.moveFocus(1) }
    step { vm.showProperties() }
    step { vm.dismissDialog() }
    step { vm.showOpenWith(file.path) }
    step { vm.dismissDialog() }
}
