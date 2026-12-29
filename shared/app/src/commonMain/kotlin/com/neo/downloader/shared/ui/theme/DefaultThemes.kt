package com.neo.downloader.shared.ui.theme

import androidx.compose.ui.graphics.Color
import com.neo.downloader.shared.util.ui.MyColors
import com.neo.downloader.shared.util.ui.theme.NeoDesignTokens

object DefaultThemes {
    val dark = MyColors(
        id = "dark",
        name = "Neo Midnight",
        primary = NeoDesignTokens.DarkPalette.accentCyan,
        primaryVariant = Color(0xFF00B4D8),
        onPrimary = Color(0xFF06131A),
        secondary = NeoDesignTokens.DarkPalette.accentViolet,
        secondaryVariant = Color(0xFFA78BFA),
        onSecondary = Color(0xFFFFFFFF),
        background = NeoDesignTokens.DarkPalette.background,
        onBackground = NeoDesignTokens.DarkPalette.onBackground,
        surface = NeoDesignTokens.DarkPalette.surface,
        onSurface = NeoDesignTokens.DarkPalette.onSurface,
        error = Color(0xFFF87171),
        onError = Color(0xFF1A0707),
        success = Color(0xFF34D399),
        onSuccess = Color(0xFF052016),
        warning = Color(0xFFFBBF24),
        onWarning = Color(0xFF1A1302),
        info = Color(0xFF38BDF8),
        onInfo = Color(0xFF061824),
        isLight = false,
    )

    val light = MyColors(
        id = "light",
        name = "Neo Daylight",
        primary = NeoDesignTokens.LightPalette.accentCyan,
        primaryVariant = Color(0xFF005F7F),
        onPrimary = Color(0xFFFFFFFF),
        secondary = NeoDesignTokens.LightPalette.accentViolet,
        secondaryVariant = Color(0xFF5B21B6),
        onSecondary = Color(0xFFFFFFFF),
        background = NeoDesignTokens.LightPalette.background,
        onBackground = NeoDesignTokens.LightPalette.onBackground,
        surface = NeoDesignTokens.LightPalette.surface,
        onSurface = NeoDesignTokens.LightPalette.onSurface,
        error = Color(0xFFDC2626),
        onError = Color(0xFFFFFFFF),
        success = Color(0xFF059669),
        onSuccess = Color(0xFFFFFFFF),
        warning = Color(0xFFD97706),
        onWarning = Color(0xFFFFFFFF),
        info = Color(0xFF0284C7),
        onInfo = Color(0xFFFFFFFF),
        isLight = true,
    )

    fun getAll(): List<MyColors> {
        return listOf(
            dark,
            light,
        )
    }

    fun getDefaultDark() = dark
    fun getDefaultLight() = light
}
