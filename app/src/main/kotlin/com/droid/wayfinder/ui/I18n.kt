// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import com.droid.wayfinder.platform.getString
import com.droid.wayfinder.platform.stringResource
import com.ibm.icu.text.MessageFormat
import com.ibm.icu.text.NumberFormat
import java.util.Locale

/**
 * Formats an ICU [MessageFormat] [pattern] (such as `{0, plural, =1 {# item} other {# items}}`)
 * using [locale]-appropriate plural rules and number grouping.
 */
fun formatIcu(pattern: String, vararg args: Any, locale: Locale = Locale.getDefault()): String =
    MessageFormat(pattern, locale).format(args)

/** Formats an integer [value] with [locale]-aware grouping separators (for example `1,024` in `en-US`). */
fun formatLocalizedNumber(value: Long, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getIntegerInstance(locale).format(value)

/** Resolves string resource [id] and evaluates its ICU [MessageFormat] pattern. */
fun icuString(id: Int, vararg args: Any): String = formatIcu(getString(id), *args)

/** Compose counterpart of [icuString]. */
@Composable
@ReadOnlyComposable
fun icuStringResource(id: Int, vararg args: Any): String = formatIcu(stringResource(id), *args)
