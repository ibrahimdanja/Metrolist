package com.cachemusic.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF3CE0C4),
        onPrimary = Color(0xFF00382F),
        primaryContainer = Color(0xFF005144),
        onPrimaryContainer = Color(0xFF7AF8DF),
        secondary = Color(0xFFA7D0C6),
        onSecondary = Color(0xFF10362F),
        secondaryContainer = Color(0xFF284D45),
        onSecondaryContainer = Color(0xFFC3ECE2),
        tertiary = Color(0xFFFFC978),
        onTertiary = Color(0xFF432C00),
        tertiaryContainer = Color(0xFF604100),
        onTertiaryContainer = Color(0xFFFFDEA8),
        background = Color(0xFF0E1312),
        onBackground = Color(0xFFE0E6E3),
        surface = Color(0xFF111716),
        onSurface = Color(0xFFE0E6E3),
        surfaceVariant = Color(0xFF1E2725),
        onSurfaceVariant = Color(0xFFB3C0BC),
        surfaceContainerLowest = Color(0xFF090D0C),
        surfaceContainerLow = Color(0xFF151C1B),
        surfaceContainer = Color(0xFF1A2221),
        surfaceContainerHigh = Color(0xFF232C2A),
        surfaceContainerHighest = Color(0xFF2C3735),
        outline = Color(0xFF6C7B77),
        outlineVariant = Color(0xFF323E3B),
    )

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF006B5A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF7AF8DF),
        onPrimaryContainer = Color(0xFF00201A),
        secondary = Color(0xFF47635C),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFC9E9DF),
        onSecondaryContainer = Color(0xFF03201A),
        tertiary = Color(0xFF7B5700),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDEA8),
        onTertiaryContainer = Color(0xFF271900),
        background = Color(0xFFF6FAF8),
        onBackground = Color(0xFF161D1B),
        surface = Color(0xFFF6FAF8),
        onSurface = Color(0xFF161D1B),
        surfaceVariant = Color(0xFFDAE5E1),
        onSurfaceVariant = Color(0xFF3E4946),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF0F5F2),
        surfaceContainer = Color(0xFFEAEFED),
        surfaceContainerHigh = Color(0xFFE2E9E6),
        surfaceContainerHighest = Color(0xFFD9E1DE),
        outline = Color(0xFF6E7A76),
        outlineVariant = Color(0xFFBEC9C5),
    )

private val CacheMusicTypography =
    Typography(
        headlineMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            letterSpacing = (-0.3).sp,
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp,
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        ),
    )

@Composable
fun CacheMusicTheme(
    themeMode: String = "SYSTEM",
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark =
        when (themeMode) {
            "DARK" -> true
            "LIGHT" -> false
            else -> systemDark
        }
    val context = LocalContext.current
    val colorScheme =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            if (useDark) DarkColors else LightColors
        }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = CacheMusicTypography,
        content = content,
    )
}
