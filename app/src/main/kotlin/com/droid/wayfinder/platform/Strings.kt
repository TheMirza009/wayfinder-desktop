// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import com.droid.wayfinder.STRING_TABLE

/** Text of string resource [id]; formats with [args] only when given, matching Android's getString. */
fun getString(id: Int, vararg args: Any): String =
    if (args.isEmpty()) STRING_TABLE[id] else String.format(STRING_TABLE[id], *args)

/** Compose counterpart of [getString]; drop-in for androidx.compose.ui.res.stringResource. */
@Composable
@ReadOnlyComposable
fun stringResource(id: Int, vararg args: Any): String = getString(id, *args)
