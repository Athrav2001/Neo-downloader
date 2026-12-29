package com.neo.downloader.android.pages.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.neo.downloader.resources.Res
import com.neo.downloader.shared.ui.widget.Text
import com.neo.downloader.shared.util.FileIconProvider
import com.neo.downloader.shared.util.ui.WithContentAlpha
import com.neo.downloader.shared.util.ui.myColors
import com.neo.downloader.monitor.IDownloadItemState
import com.neo.downloader.monitor.ProcessingDownloadItemState
import ir.neo.util.compose.resources.myStringResource


@Composable
fun DownloadList(
    downloadList: List<IDownloadItemState>,
    selectionList: List<Long>,
    onItemSelectionChange: (Long, Boolean) -> Unit,
    onItemClicked: (IDownloadItemState) -> Unit,
    fileIconProvider: FileIconProvider,
    onNewSelection: (List<Long>) -> Unit,
    lazyListState: LazyListState,
    modifier: Modifier,
    contentPadding: PaddingValues,
    onAddLinkClick: () -> Unit = {},
    onOpenBrowserClick: () -> Unit = {},
) {

    fun newSelection(ids: List<Long>, isSelected: Boolean) {
        onNewSelection(ids.filter { isSelected })
    }

    fun changeAllSelection(isSelected: Boolean) {
        newSelection(downloadList.map { it.id }, isSelected)
    }

    val isInSelectMode = selectionList.isNotEmpty()
    val activeItems = downloadList.filterIsInstance<ProcessingDownloadItemState>()
    val completedCount = downloadList.size - activeItems.size
    BackHandler(
        isInSelectMode
    ) {
        changeAllSelection(false)
    }
    Box {
        LazyColumn(
            state = lazyListState,
            modifier = modifier,
            contentPadding = contentPadding
        ) {
            if (downloadList.isNotEmpty()) {
                item(key = "story_studio_active_now_carousel") {
                    ActiveNowCarousel(
                        activeItems = activeItems,
                        totalCount = downloadList.size,
                        completedCount = completedCount,
                        onItemClicked = { item ->
                            if (isInSelectMode) {
                                val wasInSelections = item.id in selectionList
                                onItemSelectionChange(item.id, !wasInSelections)
                            } else {
                                onItemClicked(item)
                            }
                        },
                    )
                }
            }
            itemsIndexed(
                items = downloadList,
                key = { _, item -> item.id }
            ) { _, item ->
                Column(
                    modifier = Modifier
                        .animateItem()
                        .padding(
                            horizontal = 12.dp,
                            vertical = 6.dp,
                        )
                ) {
                    RenderDownloadItem(
                        downloadItem = item,
                        checked = if (isInSelectMode) {
                            item.id in selectionList
                        } else {
                            null
                        },
                        onClick = {
                            if (isInSelectMode) {
                                val wasInSelections = item.id in selectionList
                                onItemSelectionChange(item.id, !wasInSelections)
                            } else {
                                onItemClicked(item)
                            }
                        },
                        onLongClick = {
                            val wasInSelections = item.id in selectionList
                            onItemSelectionChange(item.id, !wasInSelections)
                        },
                        fileIconProvider = fileIconProvider,
                        modifier = Modifier,
                    )
                }
            }
        }
        if (downloadList.isEmpty()) {
            Box(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                val cardShape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp)
                val pillShape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp)
                val borderColor = if (myColors.isLight) {
                    myColors.onSurface.copy(alpha = 0.10f)
                } else {
                    myColors.primary.copy(alpha = 0.24f)
                }
                Column(
                    modifier = Modifier
                        .clip(cardShape)
                        .border(1.dp, borderColor, cardShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                colors = listOf(
                                    myColors.primary.copy(alpha = if (myColors.isLight) 0.08f else 0.14f),
                                    myColors.surface,
                                )
                            )
                        )
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                            .background(myColors.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.neo.downloader.shared.util.ui.widget.MyIcon(
                            icon = com.neo.downloader.shared.util.ui.icon.MyIcons.download,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = myColors.primary,
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
                    Text(
                        text = "No downloads yet",
                        fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp),
                        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                        color = myColors.onSurface,
                        maxLines = 1,
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
                    WithContentAlpha(0.68f) {
                        Text(
                            text = "Paste a link or open Browser to grab media.",
                            fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.height(20.dp))
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(pillShape)
                                .background(myColors.primary)
                                .clickable(onClick = onAddLinkClick),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "+ Add Link",
                                fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp),
                                fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                                color = myColors.onPrimary,
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(pillShape)
                                .border(1.dp, myColors.onSurface.copy(alpha = 0.16f), pillShape)
                                .background(myColors.surface)
                                .clickable(onClick = onOpenBrowserClick),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Browser",
                                fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp),
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                color = myColors.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

}
