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
    // Theme 1: Cyan Pulse — pure AMOLED black with cyan + violet accents
    object DarkPalette {
        val background = Color(0xFF000000)
        val surface = Color(0xFF0B0D12)
        val surfaceElevated = Color(0xFF12161F)
        val border = Color(0xFF1F2736)
        val borderActive = Color(0xFF00D8F5)
        val onBackground = Color(0xFFF5F7FC)
        val onSurface = Color(0xFFE8EDF7)
        val textSecondary = Color(0xFF94A1B8)
        val accentCyan = Color(0xFF00D8F5)
        val accentViolet = Color(0xFF8B5CF6)
    }

    // Theme 2: Violet Glass — pure AMOLED black with soft translucent purple + pink accents
    object VioletGlassPalette {
        val background = Color(0xFF000000)
        val surface = Color(0xEB120E1C)
        val surfaceElevated = Color(0xFF1B152A)
        val border = Color(0xFF2E2347)
        val borderActive = Color(0xFFA78BFA)
        val onBackground = Color(0xFFF7F4FF)
        val onSurface = Color(0xFFF7F4FF)
        val textSecondary = Color(0xFFA79BC2)
        val accentPrimary = Color(0xFFA78BFA)
        val accentSecondary = Color(0xFFF472B6)
    }

    // Theme 3: Minimal Mono — pure AMOLED black Swiss high-contrast monochrome (zero glow)
    object MinimalMonoPalette {
        val background = Color(0xFF000000)
        val surface = Color(0xFF0A0A0C)
        val surfaceElevated = Color(0xFF141417)
        val border = Color(0xFF26262B)
        val borderActive = Color(0xFF3F3F46)
        val onBackground = Color(0xFFFFFFFF)
        val onSurface = Color(0xFFFFFFFF)
        val textSecondary = Color(0xFF8E8E98)
        val accentPrimary = Color(0xFFFFFFFF)
        val accentSecondary = Color(0xFFA1A1AA)
    }

    // Theme 4: Daylight Light — crisp white cards with sky blue + violet accents
    object LightPalette {
        val background = Color(0xFFF5F7FB)
        val surface = Color(0xFFFFFFFF)
        val surfaceElevated = Color(0xFFEEF2F8)
        val border = Color(0xFFE2E8F0)
        val borderActive = Color(0xFF0284C7)
        val onBackground = Color(0xFF0F172A)
        val onSurface = Color(0xFF0F172A)
        val textSecondary = Color(0xFF64748B)
        val accentCyan = Color(0xFF0284C7)
        val accentViolet = Color(0xFF7C3AED)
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

    // Shared corner radius tokens (Story Studio geometry)
    object Radii {
        val chip: Dp = 999.dp
        val badge: Dp = 10.dp
        val control: Dp = 14.dp
        val card: Dp = 26.dp
        val carouselCard: Dp = 28.dp
        val navBar: Dp = 999.dp
        val sheet: Dp = 32.dp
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
