// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droid.wayfinder.data.settings.MatugenPalette
import com.droid.wayfinder.data.browse.MotionStyle

/** Indicates whether the active [WayfinderTheme] is rendering in dark mode (including manual in-app overrides). */
val LocalIsDarkTheme = compositionLocalOf { false }

// Static fallback palette: soft blue/lavender tonal surfaces like Files by Google on large screens.
private val LightScheme = lightColorScheme(
    primary = Color(0xFF0B57D0), onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD), onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF445E91), onSecondary = Color.White,
    secondaryContainer = Color(0xFFC8D9FA), onSecondaryContainer = Color(0xFF001B3E),
    tertiary = Color(0xFF6B5778), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3DAFF), onTertiaryContainer = Color(0xFF251431),
    background = Color(0xFFF8FAFF), onBackground = Color(0xFF1B1B1F),
    surface = Color(0xFFF8FAFF), onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFE1E2EC), onSurfaceVariant = Color(0xFF44474F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF2FB),
    surfaceContainer = Color(0xFFE6EBF8), surfaceContainerHigh = Color(0xFFDDE4F5),
    surfaceContainerHighest = Color(0xFFD0DAF0),
    outline = Color(0xFF74777F), outlineVariant = Color(0xFFC4C6D0),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF2E3036), inverseOnSurface = Color(0xFFF0F0F7),
    inversePrimary = Color(0xFFA8C7FA),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA), onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0), onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFFB0C6FF), onSecondary = Color(0xFF152F60),
    secondaryContainer = Color(0xFF2D4777), onSecondaryContainer = Color(0xFFD9E2FF),
    tertiary = Color(0xFFD7BDE4), onTertiary = Color(0xFF3B2948),
    tertiaryContainer = Color(0xFF523F5F), onTertiaryContainer = Color(0xFFF3DAFF),
    background = Color(0xFF111318), onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318), onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF44474F), onSurfaceVariant = Color(0xFFC4C6D0),
    surfaceContainerLowest = Color(0xFF0C0E13), surfaceContainerLow = Color(0xFF191B20),
    surfaceContainer = Color(0xFF1D2024), surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
    outline = Color(0xFF8E9099), outlineVariant = Color(0xFF44474F),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    inverseSurface = Color(0xFFE2E2E9), inverseOnSurface = Color(0xFF2E3036),
    inversePrimary = Color(0xFF0B57D0),
)

/**
 * The Material 3 [ColorScheme] for light or dark mode: Wayfinder's own palette, or Matugen's colors (from the
 * wallpaper) when [matugen] is given. A role Matugen didn't write keeps the default.
 */
fun wayfinderColorScheme(dark: Boolean, matugen: MatugenPalette? = null): ColorScheme {
    val base = if (dark) DarkScheme else LightScheme
    val roles = (if (dark) matugen?.dark else matugen?.light) ?: return base
    fun role(name: String, fallback: Color): Color = roles[name]?.let { Color(it) } ?: fallback
    return base.copy(
        primary = role("primary", base.primary),
        onPrimary = role("on_primary", base.onPrimary),
        primaryContainer = role("primary_container", base.primaryContainer),
        onPrimaryContainer = role("on_primary_container", base.onPrimaryContainer),
        inversePrimary = role("inverse_primary", base.inversePrimary),
        secondary = role("secondary", base.secondary),
        onSecondary = role("on_secondary", base.onSecondary),
        secondaryContainer = role("secondary_container", base.secondaryContainer),
        onSecondaryContainer = role("on_secondary_container", base.onSecondaryContainer),
        tertiary = role("tertiary", base.tertiary),
        onTertiary = role("on_tertiary", base.onTertiary),
        tertiaryContainer = role("tertiary_container", base.tertiaryContainer),
        onTertiaryContainer = role("on_tertiary_container", base.onTertiaryContainer),
        background = role("background", base.background),
        onBackground = role("on_background", base.onBackground),
        surface = role("surface", base.surface),
        onSurface = role("on_surface", base.onSurface),
        surfaceVariant = role("surface_variant", base.surfaceVariant),
        onSurfaceVariant = role("on_surface_variant", base.onSurfaceVariant),
        surfaceTint = role("surface_tint", base.surfaceTint),
        inverseSurface = role("inverse_surface", base.inverseSurface),
        inverseOnSurface = role("inverse_on_surface", base.inverseOnSurface),
        error = role("error", base.error),
        onError = role("on_error", base.onError),
        errorContainer = role("error_container", base.errorContainer),
        onErrorContainer = role("on_error_container", base.onErrorContainer),
        outline = role("outline", base.outline),
        outlineVariant = role("outline_variant", base.outlineVariant),
        scrim = role("scrim", base.scrim),
        surfaceBright = role("surface_bright", base.surfaceBright),
        surfaceDim = role("surface_dim", base.surfaceDim),
        surfaceContainer = role("surface_container", base.surfaceContainer),
        surfaceContainerHigh = role("surface_container_high", base.surfaceContainerHigh),
        surfaceContainerHighest = role("surface_container_highest", base.surfaceContainerHighest),
        surfaceContainerLow = role("surface_container_low", base.surfaceContainerLow),
        surfaceContainerLowest = role("surface_container_lowest", base.surfaceContainerLowest),
        primaryFixed = role("primary_fixed", base.primaryFixed),
        primaryFixedDim = role("primary_fixed_dim", base.primaryFixedDim),
        onPrimaryFixed = role("on_primary_fixed", base.onPrimaryFixed),
        onPrimaryFixedVariant = role("on_primary_fixed_variant", base.onPrimaryFixedVariant),
        secondaryFixed = role("secondary_fixed", base.secondaryFixed),
        secondaryFixedDim = role("secondary_fixed_dim", base.secondaryFixedDim),
        onSecondaryFixed = role("on_secondary_fixed", base.onSecondaryFixed),
        onSecondaryFixedVariant = role("on_secondary_fixed_variant", base.onSecondaryFixedVariant),
        tertiaryFixed = role("tertiary_fixed", base.tertiaryFixed),
        tertiaryFixedDim = role("tertiary_fixed_dim", base.tertiaryFixedDim),
        onTertiaryFixed = role("on_tertiary_fixed", base.onTertiaryFixed),
        onTertiaryFixedVariant = role("on_tertiary_fixed_variant", base.onTertiaryFixedVariant),
    )
}

/** The colour a window shows before its content: the native background and the startup fade share it. */
fun windowBackground(scheme: ColorScheme): Color = scheme.surfaceContainerLowest

/**
 * Motion springs for every M3 component and for Wayfinder's own animations. Expressive is springier; Standard is the
 * Material You motion. With [animations] off, every spec snaps, so components don't animate either.
 */
fun wayfinderMotionScheme(style: MotionStyle, animations: Boolean): MotionScheme = when {
    !animations -> NoMotion
    style == MotionStyle.Expressive -> MotionScheme.expressive()
    else -> MotionScheme.standard()
}

// Every spec snaps: an animation ends in the frame it starts.
private object NoMotion : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.25.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.35.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
)

private val AppShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

@Composable
fun WayfinderTheme(
    dark: Boolean = isSystemInDarkTheme(),
    colorScheme: ColorScheme = wayfinderColorScheme(dark),
    motionScheme: MotionScheme = MotionScheme.standard(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = colorScheme, motionScheme = motionScheme, shapes = AppShapes, typography = AppTypography) {
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onSurface,
            LocalIsDarkTheme provides dark,
            content = content,
        )
    }
}
