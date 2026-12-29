package com.neo.downloader.android.pages.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neo.downloader.shared.ui.theme.DefaultThemes
import com.neo.downloader.shared.ui.theme.NeoDownloaderTheme
import com.neo.downloader.shared.util.ui.icon.MyIcons
import com.neo.downloader.shared.util.ui.myColors
import com.neo.downloader.shared.util.ui.theme.NeoDesignTokens
import com.neo.downloader.shared.util.ui.widget.MyIcon
import com.neo.downloader.shared.util.ui.widget.Text
import ir.neo.util.compose.IconSource

enum class PreviewDownloadTab(val label: String) {
    Active("Active"),
    Queued("Queued"),
    Finished("Finished"),
}

enum class PreviewDownloadStatus {
    Downloading,
    PreparingAudio,
    Merging,
    Queued,
    Completed,
    Error,
}

data class PreviewDownloadCardModel(
    val id: Long,
    val fileName: String,
    val status: PreviewDownloadStatus,
    val statusLabel: String,
    val progress: Float?,
    val speedLabel: String,
    val etaLabel: String,
    val sizeLabel: String,
)

private val samplePreviewDownloads = listOf(
    PreviewDownloadCardModel(
        id = 1L,
        fileName = "Cosmic_Documentary_1080p_H264.mp4",
        status = PreviewDownloadStatus.Downloading,
        statusLabel = "Downloading · 64%",
        progress = 0.64f,
        speedLabel = "6.4 MB/s",
        etaLabel = "00:38 left",
        sizeLabel = "248 / 388 MB",
    ),
    PreviewDownloadCardModel(
        id = 2L,
        fileName = "Indie_Concert_Live_2026.mp4",
        status = PreviewDownloadStatus.Merging,
        statusLabel = "Merging video & audio…",
        progress = null,
        speedLabel = "—",
        etaLabel = "Processing",
        sizeLabel = "412 MB",
    ),
    PreviewDownloadCardModel(
        id = 3L,
        fileName = "Android_Studio_Bundle.tar.gz",
        status = PreviewDownloadStatus.Queued,
        statusLabel = "Queued · Main",
        progress = 0f,
        speedLabel = "Waiting",
        etaLabel = "—",
        sizeLabel = "1.2 GB",
    ),
    PreviewDownloadCardModel(
        id = 4L,
        fileName = "Podcast_Episode_42_AAC.m4a",
        status = PreviewDownloadStatus.Completed,
        statusLabel = "Saved",
        progress = 1f,
        speedLabel = "Done",
        etaLabel = "2m ago",
        sizeLabel = "46.2 MB",
    ),
    PreviewDownloadCardModel(
        id = 5L,
        fileName = "Protected_Stream_Clip.mp4",
        status = PreviewDownloadStatus.Error,
        statusLabel = "HTTP 403 after retry",
        progress = 0.18f,
        speedLabel = "Stopped",
        etaLabel = "Tap retry",
        sizeLabel = "18.0 / 98.4 MB",
    ),
)

/**
 * Pure visual Compose preview for the redesigned Downloads Home.
 * Intentionally isolated from HomeComponent and downloader logic.
 */
@Composable
fun RedesignedDownloadsHomePreview(
    selectedTab: PreviewDownloadTab = PreviewDownloadTab.Active,
    items: List<PreviewDownloadCardModel> = samplePreviewDownloads,
    onSelectTab: (PreviewDownloadTab) -> Unit = {},
    onAddClick: () -> Unit = {},
) {
    val bg = myColors.background
    val surface = myColors.surface
    val borderColor = if (myColors.isLight) {
        NeoDesignTokens.LightPalette.border
    } else {
        NeoDesignTokens.DarkPalette.border
    }
    val secondaryText = if (myColors.isLight) {
        NeoDesignTokens.LightPalette.textSecondary
    } else {
        NeoDesignTokens.DarkPalette.textSecondary
    }

    val filteredItems = items.filter { item ->
        when (selectedTab) {
            PreviewDownloadTab.Active -> item.status == PreviewDownloadStatus.Downloading ||
                item.status == PreviewDownloadStatus.PreparingAudio ||
                item.status == PreviewDownloadStatus.Merging ||
                item.status == PreviewDownloadStatus.Error
            PreviewDownloadTab.Queued -> item.status == PreviewDownloadStatus.Queued
            PreviewDownloadTab.Finished -> item.status == PreviewDownloadStatus.Completed
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
    ) {
        // Header: clear title, search, overflow (48dp touch targets)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = NeoDesignTokens.Spacing.lg,
                    end = NeoDesignTokens.Spacing.sm,
                    top = NeoDesignTokens.Spacing.lg,
                    bottom = NeoDesignTokens.Spacing.sm,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Downloads",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = myColors.onBackground,
                )
                Text(
                    text = "${filteredItems.size} ${if (filteredItems.size == 1) "item" else "items"}",
                    fontSize = 12.sp,
                    color = secondaryText,
                )
            }
            PreviewIconAction(
                icon = MyIcons.search,
                label = "Search downloads",
                tint = myColors.onBackground,
                onClick = {},
            )
            PreviewIconAction(
                icon = MyIcons.menu,
                label = "More options",
                tint = myColors.onBackground,
                onClick = {},
            )
        }

        // Filter chips: Active, Queued, Finished
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(
                    horizontal = NeoDesignTokens.Spacing.lg,
                    vertical = NeoDesignTokens.Spacing.sm,
                ),
            horizontalArrangement = Arrangement.spacedBy(NeoDesignTokens.Spacing.sm),
        ) {
            PreviewDownloadTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val count = items.count { item ->
                    when (tab) {
                        PreviewDownloadTab.Active -> item.status == PreviewDownloadStatus.Downloading ||
                            item.status == PreviewDownloadStatus.PreparingAudio ||
                            item.status == PreviewDownloadStatus.Merging ||
                            item.status == PreviewDownloadStatus.Error
                        PreviewDownloadTab.Queued -> item.status == PreviewDownloadStatus.Queued
                        PreviewDownloadTab.Finished -> item.status == PreviewDownloadStatus.Completed
                    }
                }
                val chipShape = RoundedCornerShape(NeoDesignTokens.Radii.chip)
                Row(
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(chipShape)
                        .background(
                            if (isSelected) {
                                myColors.primary.copy(alpha = NeoDesignTokens.Glow.SELECTED_CHIP_BG_ALPHA)
                            } else {
                                surface
                            }
                        )
                        .border(
                            width = if (isSelected) NeoDesignTokens.Borders.active else NeoDesignTokens.Borders.hairline,
                            color = if (isSelected) myColors.primary else borderColor,
                            shape = chipShape,
                        )
                        .clickable(role = Role.Tab) { onSelectTab(tab) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tab.label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) myColors.primary else myColors.onSurface,
                    )
                    Text(
                        text = count.toString(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) myColors.primary else secondaryText,
                    )
                }
            }
        }

        // List or clean Empty State
        if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = NeoDesignTokens.Spacing.section),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(myColors.primary.copy(alpha = 0.12f))
                            .border(
                                NeoDesignTokens.Borders.hairline,
                                myColors.primary.copy(alpha = 0.35f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        MyIcon(
                            icon = MyIcons.download,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = myColors.primary,
                        )
                    }
                    Spacer(Modifier.height(NeoDesignTokens.Spacing.lg))
                    Text(
                        text = "No downloads here yet",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = myColors.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(NeoDesignTokens.Spacing.xs))
                    Text(
                        text = "Paste a direct link or open the browser to grab videos and files.",
                        fontSize = 13.sp,
                        color = secondaryText,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(NeoDesignTokens.Spacing.xl))
                    Row(
                        modifier = Modifier
                            .heightIn(min = NeoDesignTokens.TouchTarget.min)
                            .shadow(
                                elevation = if (myColors.isLight) 4.dp else 10.dp,
                                shape = RoundedCornerShape(NeoDesignTokens.Radii.control),
                                ambientColor = myColors.primary.copy(alpha = NeoDesignTokens.Glow.PROGRESS_AMBIENT_ALPHA),
                                spotColor = myColors.primary.copy(alpha = NeoDesignTokens.Glow.PROGRESS_AMBIENT_ALPHA),
                            )
                            .clip(RoundedCornerShape(NeoDesignTokens.Radii.control))
                            .background(myColors.primary)
                            .clickable(role = Role.Button, onClick = onAddClick)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MyIcon(
                            icon = MyIcons.add,
                            contentDescription = null,
                            modifier = Modifier.size(NeoDesignTokens.Icons.action),
                            tint = myColors.onPrimary,
                        )
                        Text(
                            text = "Add download",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = myColors.onPrimary,
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = NeoDesignTokens.Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(NeoDesignTokens.Spacing.md),
            ) {
                items(filteredItems, key = { it.id }) { item ->
                    PreviewDownloadCard(
                        item = item,
                        borderColor = borderColor,
                        secondaryText = secondaryText,
                    )
                }
                item { Spacer(Modifier.height(NeoDesignTokens.Spacing.sm)) }
            }
        }

        // 4 primary destinations: Downloads, Browser, Add, Settings
        PreviewBottomNav(
            borderColor = borderColor,
            secondaryText = secondaryText,
        )
    }
}

@Composable
private fun PreviewDownloadCard(
    item: PreviewDownloadCardModel,
    borderColor: Color,
    secondaryText: Color,
) {
    val accent = when (item.status) {
        PreviewDownloadStatus.Downloading -> myColors.primary
        PreviewDownloadStatus.PreparingAudio,
        PreviewDownloadStatus.Merging -> myColors.secondary
        PreviewDownloadStatus.Queued -> secondaryText
        PreviewDownloadStatus.Completed -> myColors.success
        PreviewDownloadStatus.Error -> myColors.error
    }
    val cardShape = RoundedCornerShape(NeoDesignTokens.Radii.card)
    val isActive = item.status == PreviewDownloadStatus.Downloading ||
        item.status == PreviewDownloadStatus.Merging ||
        item.status == PreviewDownloadStatus.PreparingAudio

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(myColors.surface)
            .border(
                width = if (isActive) NeoDesignTokens.Borders.active else NeoDesignTokens.Borders.hairline,
                color = if (isActive) accent.copy(alpha = NeoDesignTokens.Glow.ACTIVE_BORDER_ALPHA) else borderColor,
                shape = cardShape,
            )
            .padding(NeoDesignTokens.Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(NeoDesignTokens.Radii.control))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                MyIcon(
                    icon = when (item.status) {
                        PreviewDownloadStatus.Completed -> MyIcons.check
                        PreviewDownloadStatus.Error -> MyIcons.close
                        PreviewDownloadStatus.Queued -> MyIcons.clock
                        else -> MyIcons.videoFile
                    },
                    contentDescription = null,
                    modifier = Modifier.size(NeoDesignTokens.Icons.action),
                    tint = accent,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = myColors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.statusLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PreviewIconAction(
                icon = when (item.status) {
                    PreviewDownloadStatus.Downloading -> MyIcons.pause
                    PreviewDownloadStatus.Completed -> MyIcons.fileOpen
                    PreviewDownloadStatus.Error -> MyIcons.refresh
                    PreviewDownloadStatus.Merging,
                    PreviewDownloadStatus.PreparingAudio -> MyIcons.close
                    PreviewDownloadStatus.Queued -> MyIcons.resume
                },
                label = when (item.status) {
                    PreviewDownloadStatus.Downloading -> "Pause"
                    PreviewDownloadStatus.Completed -> "Open"
                    PreviewDownloadStatus.Error -> "Retry"
                    PreviewDownloadStatus.Merging,
                    PreviewDownloadStatus.PreparingAudio -> "Cancel"
                    PreviewDownloadStatus.Queued -> "Start"
                },
                tint = if (item.status == PreviewDownloadStatus.Error) myColors.error else myColors.onSurface,
                onClick = {},
            )
        }

        // Progress bar (restrained glow only for active progress)
        if (item.status != PreviewDownloadStatus.Completed) {
            val fraction = (item.progress ?: 0.35f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(NeoDesignTokens.Radii.chip))
                    .background(borderColor.copy(alpha = 0.6f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(6.dp)
                        .clip(RoundedCornerShape(NeoDesignTokens.Radii.chip))
                        .background(accent),
                )
            }
        }

        // Readable metadata row: speed, ETA, size
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.speedLabel,
                fontSize = 12.sp,
                color = secondaryText,
            )
            Text(
                text = item.etaLabel,
                fontSize = 12.sp,
                color = secondaryText,
            )
            Text(
                text = item.sizeLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = myColors.onSurface,
            )
        }
    }
}

@Composable
private fun PreviewBottomNav(
    borderColor: Color,
    secondaryText: Color,
) {
    val navItems = listOf(
        Triple("Downloads", MyIcons.download, true),
        Triple("Browser", MyIcons.earth, false),
        Triple("Add", MyIcons.add, false),
        Triple("Settings", MyIcons.settings, false),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = NeoDesignTokens.Spacing.md,
                vertical = NeoDesignTokens.Spacing.sm,
            )
            .clip(RoundedCornerShape(NeoDesignTokens.Radii.navBar))
            .background(myColors.surface)
            .border(
                NeoDesignTokens.Borders.hairline,
                borderColor,
                RoundedCornerShape(NeoDesignTokens.Radii.navBar),
            )
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navItems.forEach { (label, icon, selected) ->
            Column(
                modifier = Modifier
                    .heightIn(min = NeoDesignTokens.TouchTarget.min)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 44.dp, height = 28.dp)
                        .clip(RoundedCornerShape(NeoDesignTokens.Radii.chip))
                        .background(
                            if (selected) {
                                myColors.primary.copy(alpha = NeoDesignTokens.Glow.SELECTED_CHIP_BG_ALPHA)
                            } else {
                                Color.Transparent
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    MyIcon(
                        icon = icon,
                        contentDescription = label,
                        modifier = Modifier.size(NeoDesignTokens.Icons.nav),
                        tint = if (selected) myColors.primary else secondaryText,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) myColors.primary else secondaryText,
                )
            }
        }
    }
}

@Composable
private fun PreviewIconAction(
    icon: IconSource,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(NeoDesignTokens.TouchTarget.min)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        MyIcon(
            icon = icon,
            contentDescription = null,
            modifier = Modifier.size(NeoDesignTokens.Icons.action),
            tint = tint,
        )
    }
}

@Preview(name = "Downloads Home — Dark", widthDp = 390, heightDp = 820, showBackground = true)
@Composable
private fun PreviewDownloadsHomeDark() {
    NeoDownloaderTheme(myColors = DefaultThemes.dark) {
        RedesignedDownloadsHomePreview(selectedTab = PreviewDownloadTab.Active)
    }
}

@Preview(name = "Downloads Home — Light", widthDp = 390, heightDp = 820, showBackground = true)
@Composable
private fun PreviewDownloadsHomeLight() {
    NeoDownloaderTheme(myColors = DefaultThemes.light) {
        RedesignedDownloadsHomePreview(selectedTab = PreviewDownloadTab.Active)
    }
}

@Preview(name = "Downloads Home — Empty", widthDp = 390, heightDp = 820, showBackground = true)
@Composable
private fun PreviewDownloadsHomeEmpty() {
    NeoDownloaderTheme(myColors = DefaultThemes.dark) {
        RedesignedDownloadsHomePreview(
            selectedTab = PreviewDownloadTab.Active,
            items = emptyList(),
        )
    }
}
