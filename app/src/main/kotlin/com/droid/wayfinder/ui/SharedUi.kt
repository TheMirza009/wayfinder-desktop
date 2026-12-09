// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import com.droid.wayfinder.data.FolderWatcher
import com.droid.wayfinder.data.Marks
import com.droid.wayfinder.data.MatugenPalette
import com.droid.wayfinder.data.NetworkDiscovery
import com.droid.wayfinder.data.Settings
import com.droid.wayfinder.data.SidebarModule
import com.droid.wayfinder.data.SidebarVisibility
import com.droid.wayfinder.data.TagIndex
import com.droid.wayfinder.data.ThemeMode
import com.droid.wayfinder.data.UiPrefs
import com.droid.wayfinder.platform.AppDirs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

/** One network scan and host list for all windows; scanning stops when the last window closes. */
internal object SharedDiscovery {
    private val instance = NetworkDiscovery(CoroutineScope(SupervisorJob() + Dispatchers.IO))
    private var windows = 0

    @Synchronized
    fun acquire(): NetworkDiscovery { windows++; return instance }

    @Synchronized
    fun release() { if (--windows == 0) instance.stop() }
}

/**
 * Process-wide preferences shared by every window: stars/color tags, theme, and sidebar module visibility.
 * Keeping a single source avoids two windows overwriting each other's saved state.
 */
object SharedUi {
    private var settings: Settings? = null
    private val _marks = MutableStateFlow(Marks())
    private val _theme = MutableStateFlow(ThemeMode.System)
    private val _sidebarVisibility = MutableStateFlow(SidebarVisibility())
    private val _uiPrefs = MutableStateFlow(UiPrefs())
    private val _matugen = MutableStateFlow<MatugenPalette?>(null)
    // Follows Matugen's output while Matugen colors are on.
    private val watchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var matugenWatcher: FolderWatcher? = null
    private const val MATUGEN_DEBOUNCE_MS = 300L
    val marks: StateFlow<Marks> = _marks.asStateFlow()
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()
    val sidebarVisibility: StateFlow<SidebarVisibility> = _sidebarVisibility.asStateFlow()
    /** Colors, motion, animations and wheel speed (Settings → Appearance and Files & view). */
    val uiPrefs: StateFlow<UiPrefs> = _uiPrefs.asStateFlow()
    /** Matugen's palette while "Use system colors" is on and Matugen has written it; else null (default colors). */
    val matugen: StateFlow<MatugenPalette?> = _matugen.asStateFlow()

    @Synchronized
    fun init() {
        if (settings != null) {
            _sidebarVisibility.value = settings!!.sidebarVisibility
            return
        }
        val s = Settings()
        settings = s
        _marks.value = Marks.parse(s.marks)
        TagIndex.marks = _marks.value
        _theme.value = s.themeMode
        _sidebarVisibility.value = s.sidebarVisibility
        _uiPrefs.value = s.uiPrefs
        syncMatugen()
    }

    fun updateMarks(f: (Marks) -> Marks) {
        val m = _marks.updateAndGet(f)
        TagIndex.marks = m
        settings?.marks = m.serialize()
    }

    fun setTheme(t: ThemeMode) {
        _theme.value = t
        settings?.themeMode = t
    }

    fun updateUiPrefs(f: (UiPrefs) -> UiPrefs) {
        val before = _uiPrefs.value
        val next = _uiPrefs.updateAndGet(f)
        settings?.uiPrefs = next
        if (next.matugenColors != before.matugenColors) syncMatugen()
    }

    /** Loads Matugen's palette and follows it (wallpaper changes) while Matugen colors are on; stops otherwise. */
    @Synchronized
    private fun syncMatugen() {
        if (!_uiPrefs.value.matugenColors) {
            matugenWatcher?.close()
            matugenWatcher = null
            _matugen.value = null
            return
        }
        MatugenPalette.ensureTemplate()
        _matugen.value = MatugenPalette.read()
        if (matugenWatcher == null) {
            // A half-written file reads as null, and the last good palette stays.
            matugenWatcher = FolderWatcher(watchScope, MATUGEN_DEBOUNCE_MS) { MatugenPalette.read()?.let { _matugen.value = it } }
                .apply { watch(setOf(AppDirs.config.path)) }
        }
    }

    fun setSidebarVisibility(visibility: SidebarVisibility) {
        _sidebarVisibility.value = visibility
        settings?.sidebarVisibility = visibility
    }

    fun setSidebarModuleVisible(module: SidebarModule, visible: Boolean): SidebarVisibility {
        val next = _sidebarVisibility.updateAndGet { it.withVisible(module, visible) }
        settings?.sidebarVisibility = next
        return next
    }
}
