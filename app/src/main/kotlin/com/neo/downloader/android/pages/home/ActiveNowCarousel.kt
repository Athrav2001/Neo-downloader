package com.neo.downloader.android.pages.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neo.downloader.downloaditem.DownloadJobStatus
import com.neo.downloader.monitor.IDownloadItemState
import com.neo.downloader.monitor.ProcessingDownloadItemState
import com.neo.downloader.shared.ui.widget.Text
import com.neo.downloader.shared.util.LocalSpeedUnit
import com.neo.downloader.shared.util.convertPositiveSpeedToHumanReadable
import com.neo.downloader.shared.util.div
import com.neo.downloader.shared.util.ui.myColors
import com.neo.downloader.shared.util.ui.theme.myTextSizes

/**
 * Story Studio horizontal "Active Now" carousel with circular progress rings.
 * Displays active/processing downloads cleanly without modifying downloader logic.
 */
@Composable
fun ActiveNowCarousel(
    activeItems: List<ProcessingDownloadItemState>,
    totalCount: Int = activeItems.size,
    completedCount: Int = 0,
    onItemClicked: (IDownloadItemState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val speedUnit = LocalSpeedUnit.current
    val totalSpeed = activeItems.sumOf { item ->
        if (item.status is DownloadJobStatus.Downloading || item.status is DownloadJobStatus.Resuming) {
            item.speed.coerceAtLeast(0L)
        } else {
            0L
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 8.dp),
    ) {
        if (activeItems.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "ACTIVE NOW · ${activeItems.size}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = myColors.onBackground / 0.62f,
                    maxLines = 1,
                )
                if (totalSpeed > 0L) {
                    Text(
                        text = convertPositiveSpeedToHumanReadable(totalSpeed, speedUnit),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = myColors.primary,
                        maxLines = 1,
                    )
                }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(
                    items = activeItems,
                    key = { "active_card_${it.id}" },
                ) { item ->
                    ActiveNowCard(
                        item = item,
                        onClick = { onItemClicked(item) },
                    )
                }
            }
        } else {
            // Story Studio idle hero card so the home screen looks unmistakably redesigned even with 0 active items.
            val heroShape = RoundedCornerShape(28.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(heroShape)
                    .border(
                        1.dp,
                        if (myColors.isLight) myColors.primary.copy(alpha = 0.22f) else myColors.primary.copy(alpha = 0.34f),
                        heroShape,
                    )
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                myColors.primary.copy(alpha = if (myColors.isLight) 0.10f else 0.16f),
                                myColors.surface,
                            )
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val trackColor = myColors.onSurface / 0.12f
                    val ringColor = if (completedCount > 0) myColors.success else myColors.primary
                    Canvas(modifier = Modifier.size(48.dp)) {
                        val strokeWidth = 4.5.dp.toPx()
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = if (totalCount > 0) (completedCount.toFloat() / totalCount) * 360f else 90f,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                        )
                    }
                    Text(
                        text = "$completedCount",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ringColor,
                        maxLines = 1,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (totalCount == 0) "Studio Ready" else "All Caught Up",
                        fontSize = myTextSizes.base,
                        fontWeight = FontWeight.Bold,
                        color = myColors.onSurface,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (totalCount == 0) {
                            "Tap + or Browser to grab media"
                        } else {
                            "$completedCount saved · Ready for new links"
                        },
                        fontSize = 11.sp,
                        color = myColors.onSurface / 0.65f,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(myColors.primary.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "IDLE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = myColors.primary,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "MEDIA LIBRARY",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = myColors.onBackground / 0.58f,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ActiveNowCard(
    item: ProcessingDownloadItemState,
    onClick: () -> Unit,
) {
    val speedUnit = LocalSpeedUnit.current
    val status = item.status
    val cardShape = RoundedCornerShape(28.dp)

    val stageLabel = (status as? DownloadJobStatus.PreparingFile)?.label
    val isAudioPrep = stageLabel?.contains("audio", ignoreCase = true) == true
    val isMerging = status is DownloadJobStatus.PreparingFile && !isAudioPrep
    val isPausedOrIdle = status is DownloadJobStatus.Canceled || status is DownloadJobStatus.IDLE

    val accentColor: Color = when {
        isAudioPrep -> myColors.warning
        isMerging -> myColors.secondary
        isPausedOrIdle -> myColors.onSurface / 0.45f
        status is DownloadJobStatus.Retrying -> myColors.warning
        else -> myColors.primary
    }

    val badgeText: String = when {
        isAudioPrep -> "AUD"
        isMerging -> "MUX"
        isPausedOrIdle -> "PAU"
        status is DownloadJobStatus.Retrying -> "TRY"
        else -> "DL"
    }

    val displayPercent: Int = when (status) {
        is DownloadJobStatus.PreparingFile -> (status.percent ?: item.percent ?: 0).coerceIn(0, 100)
        else -> (item.percent ?: 0).coerceIn(0, 100)
    }

    val subtitleText: String = when {
        isAudioPrep -> stageLabel ?: "Preparing audio"
        isMerging -> stageLabel ?: "Merging…"
        status is DownloadJobStatus.Retrying -> "Retrying…"
        isPausedOrIdle -> "Paused"
        item.speed > 0L -> convertPositiveSpeedToHumanReadable(item.speed, speedUnit)
        else -> "Starting…"
    }

    val cardBrush = Brush.linearGradient(
        colors = listOf(
            accentColor.copy(alpha = if (myColors.isLight) 0.12f else 0.18f),
            myColors.surface,
        )
    )

    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(cardShape)
            .border(1.dp, accentColor.copy(alpha = if (myColors.isLight) 0.30f else 0.42f), cardShape)
            .background(cardBrush)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                val trackColor = myColors.onSurface / 0.12f
                Canvas(modifier = Modifier.size(48.dp)) {
                    val strokeWidth = 4.5.dp.toPx()
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = accentColor,
                        startAngle = -90f,
                        sweepAngle = (displayPercent / 100f) * 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                }
                Text(
                    text = "$displayPercent%",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = myColors.onSurface,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = badgeText,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.name,
            fontSize = myTextSizes.sm,
            fontWeight = FontWeight.SemiBold,
            color = myColors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitleText,
            fontSize = 11.sp,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
