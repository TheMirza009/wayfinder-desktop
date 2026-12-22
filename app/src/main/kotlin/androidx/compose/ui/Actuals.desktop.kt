// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

// Replaces Compose 1.13's androidx.compose.ui.Actuals_desktopKt (ui-desktop-1.13.0.jar). Its one getter sends Compose's
// delayed layout callbacks (Actuals_skikoKt.postDelayed) to Skiko's Swing dispatcher; on the KDT host
// (platform/kdt) all Compose work must stay on the KDT event-loop thread. With the AWT window it returns exactly
// what the original returns. Recheck on every Compose upgrade (docs/kdt-wayland-plan.md, "Compose upgrades").
@file:JvmName("Actuals_desktopKt")

package androidx.compose.ui

import com.droid.wayfinder.platform.kdt.KdtMode
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skiko.MainUIDispatcher

/** KdtMode reads this field to know that this file, not Compose's, was loaded. */
const val WAYFINDER_SHADOW = true

val postDelayedDispatcher: CoroutineContext get() = if (KdtMode.active) Dispatchers.Main else MainUIDispatcher
