package com.neo.downloader.shared.ui.theme

import androidx.compose.ui.graphics.Color
import com.neo.downloader.shared.util.ui.MyColors
import com.neo.downloader.shared.util.ui.theme.NeoDesignTokens

object DefaultThemes {
    val dark = MyColors(
        id = "dark",
        name = "Cyan Pulse",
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

    val violetGlass = MyColors(
        id = "violet_glass",
        name = "Violet Glass",
        primary = NeoDesignTokens.VioletGlassPalette.accentPrimary,
        primaryVariant = Color(0xFF8B5CF6),
        onPrimary = Color(0xFF0F091D),
        secondary = NeoDesignTokens.VioletGlassPalette.accentSecondary,
        secondaryVariant = Color(0xFFEC4899),
        onSecondary = Color(0xFF1F0714),
        background = NeoDesignTokens.VioletGlassPalette.background,
        onBackground = NeoDesignTokens.VioletGlassPalette.onBackground,
        surface = NeoDesignTokens.VioletGlassPalette.surface,
        onSurface = NeoDesignTokens.VioletGlassPalette.onSurface,
        error = Color(0xFFFB7185),
        onError = Color(0xFF1F070D),
        success = Color(0xFF4ADE80),
        onSuccess = Color(0xFF05210F),
        warning = Color(0xFFFBBF24),
        onWarning = Color(0xFF1A1302),
        info = Color(0xFF818CF8),
        onInfo = Color(0xFF0C0E26),
        isLight = false,
    )

    val minimalMono = MyColors(
        id = "minimal_mono",
        name = "Minimal Mono",
        primary = NeoDesignTokens.MinimalMonoPalette.accentPrimary,
        primaryVariant = Color(0xFFE4E4E7),
        onPrimary = Color(0xFF000000),
        secondary = NeoDesignTokens.MinimalMonoPalette.accentSecondary,
        secondaryVariant = Color(0xFF71717A),
        onSecondary = Color(0xFF000000),
        background = NeoDesignTokens.MinimalMonoPalette.background,
        onBackground = NeoDesignTokens.MinimalMonoPalette.onBackground,
        surface = NeoDesignTokens.MinimalMonoPalette.surface,
        onSurface = NeoDesignTokens.MinimalMonoPalette.onSurface,
        error = Color(0xFFEF4444),
        onError = Color(0xFFFFFFFF),
        success = Color(0xFF22C55E),
        onSuccess = Color(0xFF05210F),
        warning = Color(0xFFF59E0B),
        onWarning = Color(0xFF1A1102),
        info = Color(0xFFD4D4D8),
        onInfo = Color(0xFF000000),
        isLight = false,
    )

    val light = MyColors(
        id = "light",
        name = "Daylight Light",
        primary = NeoDesignTokens.LightPalette.accentCyan,
        primaryVariant = Color(0xFF0369A1),
        onPrimary = Color(0xFFFFFFFF),
        secondary = NeoDesignTokens.LightPalette.accentViolet,
        secondaryVariant = Color(0xFF6D28D9),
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
            violetGlass,
            minimalMono,
            light,
        )
    }

    fun getDefaultDark() = dark
    fun getDefaultLight() = light
}
