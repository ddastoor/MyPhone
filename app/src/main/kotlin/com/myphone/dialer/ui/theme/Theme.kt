package com.myphone.dialer.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import com.myphone.dialer.data.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = GoogleBluePrimaryLight,
    onPrimary = GoogleBlueOnPrimaryLight,
    primaryContainer = GoogleBluePrimaryContainerLight,
    onPrimaryContainer = GoogleBlueOnPrimaryContainerLight,
    secondary = GoogleBlueSecondaryLight,
    secondaryContainer = GoogleBlueSecondaryContainerLight,
    onSecondaryContainer = GoogleBlueOnSecondaryContainerLight,
    background = GoogleBackgroundCanvasLight,
    onBackground = GoogleOnSurfaceLight,
    surface = GoogleBackgroundCanvasLight,
    onSurface = GoogleOnSurfaceLight,
    surfaceVariant = GoogleSurfaceVariantLight,
    onSurfaceVariant = GoogleOnSurfaceVariantLight,
    surfaceContainerLowest = GoogleSurfaceContainerLowestLight,
    surfaceContainerLow = GoogleSurfaceContainerLowLight,
    surfaceContainer = GoogleSurfaceVariantLight,
    surfaceContainerHigh = GoogleSurfaceContainerHighLight,
    surfaceContainerHighest = GoogleSurfaceContainerHighestLight,
    outline = GoogleOutlineLight,
    outlineVariant = GoogleOutlineVariantLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = GoogleBluePrimaryDark,
    onPrimary = GoogleBlueOnPrimaryDark,
    primaryContainer = GoogleBluePrimaryContainerDark,
    onPrimaryContainer = GoogleBlueOnPrimaryContainerDark,
    secondary = GoogleBlueSecondaryDark,
    secondaryContainer = GoogleBlueSecondaryContainerDark,
    onSecondaryContainer = GoogleBlueOnSecondaryContainerDark,
    background = GoogleSurfaceDark,
    onBackground = GoogleOnSurfaceDark,
    surface = GoogleSurfaceDark,
    onSurface = GoogleOnSurfaceDark,
    surfaceVariant = GoogleSurfaceVariantDark,
    onSurfaceVariant = GoogleOnSurfaceVariantDark,
    surfaceContainerLowest = GoogleSurfaceContainerLowestDark,
    surfaceContainerLow = GoogleSurfaceContainerLowDark,
    surfaceContainer = GoogleSurfaceVariantDark,
    surfaceContainerHigh = GoogleSurfaceContainerHighDark,
    surfaceContainerHighest = GoogleSurfaceContainerHighestDark,
    outline = GoogleOutlineDark,
    outlineVariant = GoogleOutlineVariantDark,
)

@Composable
fun MyPhoneTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    CompositionLocalProvider(LocalSpacing provides MyPhoneSpacing()) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = MyPhoneShapes,
            typography = MyPhoneTypography,
            content = content,
        )
    }
}
