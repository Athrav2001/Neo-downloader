package com.neo.downloader.shared.util.ui.theme

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared 2026 Neo design tokens built on top of the existing Compose theme system.
 * Kept strictly visual and decoupled from downloader logic.
 */
@Stable
object NeoDesignTokens {
    // Dark-first pure AMOLED black surfaces
    object DarkPalette {
        val background = Color(0xFF000000)
        val surface = Color(0xFF0B0D12)
        val surfaceElevated = Color(0xFF12161F)
        val border = Color(0xFF1F2736)
        val borderActive = Color(0xFF00E5FF)
        val onBackground = Color(0xFFF5F7FC)
        val onSurface = Color(0xFFE8EDF7)
        val textSecondary = Color(0xFF94A1B8)
        val accentCyan = Color(0xFF00D8F5)
        val accentViolet = Color(0xFF8B5CF6)
    }

    // Matching high-contrast light palette
    object LightPalette {
        val background = Color(0xFFF5F7FB)
        val surface = Color(0xFFFFFFFF)
        val surfaceElevated = Color(0xFFEEF2F8)
        val border = Color(0xFFD5DCE8)
        val borderActive = Color(0xFF007EA7)
        val onBackground = Color(0xFF0F172A)
        val onSurface = Color(0xFF1E293B)
        val textSecondary = Color(0xFF526076)
        val accentCyan = Color(0xFF007EA7)
        val accentViolet = Color(0xFF6D28D9)
    }

    // Shared spacing scale
    object Spacing {
        val xxs: Dp = 2.dp
        val xs: Dp = 4.dp
        val sm: Dp = 8.dp
        val md: Dp = 12.dp
        val lg: Dp = 16.dp
        val xl: Dp = 20.dp
        val xxl: Dp = 24.dp
        val section: Dp = 28.dp
    }

    // Shared corner radius tokens
    object Radii {
        val chip: Dp = 999.dp
        val badge: Dp = 8.dp
        val control: Dp = 12.dp
        val card: Dp = 16.dp
        val navBar: Dp = 20.dp
        val sheet: Dp = 24.dp
    }

    // Shared border widths
    object Borders {
        val hairline: Dp = 1.dp
        val active: Dp = 1.5.dp
    }

    // Restrained elevation tokens (low-end device friendly)
    object Elevation {
        val none: Dp = 0.dp
        val card: Dp = 2.dp
        val floating: Dp = 8.dp
    }

    // Consistent outline icon sizes & touch targets
    object Icons {
        val badge: Dp = 14.dp
        val inline: Dp = 18.dp
        val action: Dp = 20.dp
        val nav: Dp = 22.dp
        val emptyState: Dp = 40.dp
    }

    object TouchTarget {
        val min: Dp = 48.dp
    }

    // Restrained glow alphas (active controls, selected items, progress indicators only)
    object Glow {
        const val ACTIVE_BORDER_ALPHA = 0.45f
        const val PROGRESS_AMBIENT_ALPHA = 0.28f
        const val SELECTED_CHIP_BG_ALPHA = 0.16f
    }
}
