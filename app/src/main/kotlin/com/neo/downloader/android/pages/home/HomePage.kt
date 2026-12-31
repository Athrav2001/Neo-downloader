package com.neo.downloader.android.pages.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.neo.downloader.android.pages.enterurl.EnterNewURLPage
import com.neo.downloader.android.pages.home.sections.sort.RenderSortMenu
import com.neo.downloader.android.ui.menu.RenderMenuInSinglePage
import com.neo.downloader.android.ui.page.PageFooter
import com.neo.downloader.android.ui.page.PageUi
import com.neo.downloader.android.ui.page.PageHeader
import com.neo.downloader.android.ui.page.rememberHeaderAlpha
import com.neo.downloader.android.util.AndroidIntentUtils
import com.neo.downloader.resources.Res
import com.neo.downloader.shared.pages.home.BaseHomeComponent
import com.neo.downloader.shared.pages.home.CategoryDeletePromptState
import com.neo.downloader.shared.pages.home.ConfirmPromptState
import com.neo.downloader.shared.pages.home.DeletePromptState
import com.neo.downloader.shared.ui.widget.rememberMyComponentCustomRectPositionProvider
import com.neo.downloader.shared.util.OnFullyDismissed
import com.neo.downloader.shared.util.ResponsiveDialog
import com.neo.downloader.shared.util.mvi.HandleEffects
import com.neo.downloader.shared.util.rememberChild
import com.neo.downloader.shared.util.rememberResponsiveDialogState
import com.neo.downloader.shared.util.ui.myColors
import com.neo.downloader.shared.util.ui.theme.mySpacings
import ir.neo.util.compose.asStringSource
import ir.neo.util.compose.modifiers.silentClickable
import kotlinx.coroutines.launch


@Composable
fun HomePage(component: HomeComponent) {
    val selectionList by component.selectionList.collectAsState()
    val density = LocalDensity.current
    var contentPaddingValues by remember {
        mutableStateOf(PaddingValues.Zero)
    }
    val topPaddingInDp = contentPaddingValues.calculateTopPadding()
    val bottomPaddingInDp = contentPaddingValues.calculateBottomPadding()
    var showDeletePromptState by remember {
        mutableStateOf(null as DeletePromptState?)
    }
    var showDeleteCategoryPromptState by remember {
        mutableStateOf(null as CategoryDeletePromptState?)
    }
    var showConfirmPrompt by remember {
        mutableStateOf(null as ConfirmPromptState?)
    }
    val lazyListState = rememberLazyListState()
    val downloadList by component.sortedDownloadList.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val direction = LocalLayoutDirection.current
    HandleEffects(component) { effect ->
        when (effect) {
            is BaseHomeComponent.Effects.Common -> {
                when (effect) {
                    is BaseHomeComponent.Effects.Common.DeleteItems -> {
                        if (effect.list.isNotEmpty()) {
                            showDeletePromptState = DeletePromptState(
                                downloadList = effect.list,
                                finishedCount = effect.finishedCount,
                                unfinishedCount = effect.unfinishedCount,
                            )
                        }
                    }

                    is BaseHomeComponent.Effects.Common.DeleteCategory -> {
                        showDeleteCategoryPromptState = CategoryDeletePromptState(effect.category)
                    }

                    is BaseHomeComponent.Effects.Common.AutoCategorize -> {
                        showConfirmPrompt = ConfirmPromptState(
                            title = Res.string.confirm_auto_categorize_downloads_title.asStringSource(),
                            description = Res.string.confirm_auto_categorize_downloads_description.asStringSource(),
                            onConfirm = component::onConfirmAutoCategorize
                        )
                    }

                    is BaseHomeComponent.Effects.Common.ResetCategoriesToDefault -> {
                        showConfirmPrompt = ConfirmPromptState(
                            title = Res.string.confirm_reset_to_default_categories_title.asStringSource(),
                            description = Res.string.confirm_reset_to_default_categories_description.asStringSource(),
                            onConfirm = component::onConfirmResetCategories
                        )
                    }

                    is BaseHomeComponent.Effects.Common.ScrollToDownloadItem -> {
                        val id = effect.downloadId
                        val rawPosition = downloadList
                            .indexOfFirst { it.id == id }
                            .takeIf { it != -1 }
                        val headerOffset = 1

                        rawPosition?.let { rawIndex ->
                            val index = rawIndex + headerOffset
                            if (effect.skipIfVisible) {
                                val isVisible = lazyListState.layoutInfo.visibleItemsInfo.any {
                                    it.index == index
                                }
                                if (isVisible) {
                                    return@let
                                }
                            }
                            coroutineScope.launch {
                                lazyListState.scrollToItem(index)
                            }
                        }
                    }
                }
            }

            is HomeComponent.Effects -> {
                when (effect) {
                    is HomeComponent.Effects.ShareFiles -> {
                        AndroidIntentUtils.shareFiles(context, effect.files)
                    }
                }
            }
            else -> {}
        }
    }
    val isOverlayVisible by component.isOverlayVisible.collectAsState()
    Box(
        Modifier.fillMaxSize()
    ) {
        PageUi(
            header = {
                val headerAlpha = rememberHeaderAlpha(
                    lazyListState,
                    density.run {
                        topPaddingInDp.toPx()
                    },
                ).value * 0.75f
                PageHeader(
                    modifier = Modifier
                        .background(
                            myColors.background.copy(
                                alpha = headerAlpha
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    headerTitle = {
                        val isSearching by component.isShowingSearch.collectAsState()
                        val activeCount = downloadList.count {
                            it is com.neo.downloader.monitor.ProcessingDownloadItemState &&
                                it.status is com.neo.downloader.downloaditem.DownloadJobStatus.IsActive
                        }
                        if (isSearching) {
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                            ) {
                                com.neo.downloader.shared.ui.widget.MyTextField(
                                    text = component.filterState.textToSearch,
                                    onTextChange = { component.filterState.textToSearch = it },
                                    placeholder = "Search downloads…",
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .border(1.dp, myColors.onSurface.copy(alpha = 0.14f), CircleShape)
                                        .background(color = myColors.surface, shape = CircleShape)
                                        .silentClickable {
                                            component.setIsShowingSearch(false)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    com.neo.downloader.shared.util.ui.widget.MyIcon(
                                        icon = com.neo.downloader.shared.util.ui.icon.MyIcons.close,
                                        contentDescription = "Close search",
                                        modifier = Modifier.size(20.dp),
                                        tint = myColors.onSurface,
                                    )
                                }
                            }
                        } else {
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    com.neo.downloader.shared.ui.widget.Text(
                                        text = "Neo",
                                        fontSize = androidx.compose.ui.unit.TextUnit(24f, androidx.compose.ui.unit.TextUnitType.Sp),
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                                        color = myColors.onBackground,
                                        maxLines = 1,
                                    )
                                    com.neo.downloader.shared.ui.widget.Text(
                                        text = if (activeCount > 0) {
                                            "$activeCount active · ${downloadList.size} total"
                                        } else {
                                            "${downloadList.size} in library"
                                        },
                                        fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp),
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        color = if (activeCount > 0) myColors.primary else myColors.onBackground.copy(alpha = 0.58f),
                                        maxLines = 1,
                                    )
                                }
                                androidx.compose.foundation.layout.Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                ) {
                                    val borderColor = myColors.onSurface.copy(alpha = 0.14f)
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .border(1.dp, borderColor, CircleShape)
                                            .background(color = myColors.surface, shape = CircleShape)
                                            .silentClickable {
                                                component.setIsShowingSearch(true)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        com.neo.downloader.shared.util.ui.widget.MyIcon(
                                            icon = com.neo.downloader.shared.util.ui.icon.MyIcons.search,
                                            contentDescription = "Search",
                                            modifier = Modifier.size(20.dp),
                                            tint = myColors.onSurface,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .border(1.dp, borderColor, CircleShape)
                                            .background(color = myColors.surface, shape = CircleShape)
                                            .silentClickable {
                                                component.setIsSortMenuShowing(!component.isSortMenuShowing.value)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        com.neo.downloader.shared.util.ui.widget.MyIcon(
                                            icon = com.neo.downloader.shared.util.ui.icon.MyIcons.sortDown,
                                            contentDescription = "Sort",
                                            modifier = Modifier.size(20.dp),
                                            tint = myColors.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                )
            },
            footer = {
                PageFooter {
                    Footer(
                        Modifier,
                        component,
                    )
                }
            },
        ) { params ->
            contentPaddingValues = params.paddingValues
            Box {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(myColors.background),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val filterMode by component.filterMode
                    DownloadList(
                        downloadList = downloadList,
                        selectionList = selectionList,
                        onItemSelectionChange = { id, checked ->
                            component.onItemSelectionChange(id, checked)
                        },
                        onItemClicked = {
                            component.onItemClicked(it)
                        },
                        fileIconProvider = component.fileIconProvider,
                        onNewSelection = {
                            component.newSelection(ids = it)
                        },
                        lazyListState = lazyListState,
                        modifier = Modifier
                            .weight(1f),
                        contentPadding = params.paddingValues,
                        onAddLinkClick = { component.openEnterNewURLWindow() },
                        onOpenBrowserClick = { component.openBrowser() },
                    )
                }
                AnimatedVisibility(
                    isOverlayVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .fillMaxSize()
                            .background(
                                Color.Black.copy(alpha = 0.5f),
                            )
                            .silentClickable {
                                component.onOverlayClicked()
                            }
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(bottomPaddingInDp)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    myColors.background,
                                )
                            )
                        )
                )
            }
        }
        RenderAboveBottonNavigation(
            component, Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = contentPaddingValues.calculateLeftPadding(direction),
                    end = contentPaddingValues.calculateRightPadding(direction),
                )
                .padding(horizontal = 16.dp)
                .statusBarsPadding()
                .padding(bottom = bottomPaddingInDp)
        )
    }

    val enterNewURLComponent = component.enterNewLinkSlot.rememberChild()
    val state = rememberResponsiveDialogState(false)
    LaunchedEffect(enterNewURLComponent) {
        if (enterNewURLComponent == null) {
            state.hide()
        } else {
            state.show()
        }
    }
    state.OnFullyDismissed {
        component.closeEnterNewURLWindow()
    }
    val onDismissEnterNewURLComponent = {
        state.hide()
    }
    ResponsiveDialog(
        state = state,
        onDismiss = onDismissEnterNewURLComponent
    ) {
        enterNewURLComponent?.let {
            EnterNewURLPage(it, onDismissEnterNewURLComponent)
        }
    }
    RenderPrompts(
        component = component,
        showDeletePromptState = showDeletePromptState,
        showDeleteCategoryPrompt = showDeleteCategoryPromptState,
        showConfirmPrompt = showConfirmPrompt,
        closeConfirmPrompt = {
            showConfirmPrompt = null
        },
        closeDeleteCategoryPrompt = {
            showDeleteCategoryPromptState = null
        },
        closeDeletePrompt = {
            showDeletePromptState = null
        },
    )
}

@Composable
fun Footer(
    modifier: Modifier,
    component: HomeComponent,
) {
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val selectionList by component.selectionList.collectAsState()
        AnimatedContent(
            selectionList.isNotEmpty(),
            transitionSpec = {
                val enter = slideInVertically(tween()) { it } + fadeIn(tween())
                val exit = slideOutVertically(tween()) { it } + fadeOut(tween())
                enter togetherWith exit
            },
            modifier = Modifier
        ) { hasSelection ->
            val commonModifier = Modifier
                .navigationBarsPadding()
                .padding(bottom = 8.dp)
            if (hasSelection) {
                RenderDownloadOptions(
                    modifier = commonModifier,
                    component = component,
                )
            } else {
                BottomNavigation(
                    commonModifier,
                    component,
                )
            }
        }
    }
}

@Composable
fun RenderAboveBottonNavigation(component: HomeComponent, modifier: Modifier) {
    val enter = fadeIn() + expandIn { IntSize(it.width, 0) }
    val exit = fadeOut() + shrinkOut { IntSize(it.width, 0) }
    RenderSortMenu(component, modifier, enter, exit)
    RenderStatusFilterMenu(component, modifier, enter, exit)
}

@Composable
private fun RenderDownloadOptions(
    modifier: Modifier,
    component: HomeComponent,
) {
    val selection by component.selectionList.collectAsState()
    val downloadList by component.sortedDownloadList.collectAsState()
    val filterMode by component.filterMode
    val selectedQueue = (filterMode as? HomeComponent.FilterMode.Queue)?.queue
    SelectionMenuBox(
        modifier = modifier,
        options = component.downloadActions.androidMenu,
        onRequestClose = component::clearSelection,
        renderSubMenu = { optionMenuProps, onRequestClose ->
            val state = rememberResponsiveDialogState(false)
            val onDismiss = {
                state.hide()
            }
            LaunchedEffect(optionMenuProps) {
                if (optionMenuProps == null) {
                    state.hide()
                } else {
                    state.show()
                }
            }
            state.OnFullyDismissed {
                onRequestClose()
            }
            optionMenuProps?.let {
                Popup(
                    popupPositionProvider = rememberMyComponentCustomRectPositionProvider(
                        providedAnchorBounds = it.layoutCoordinates.boundsInWindow().roundToIntRect(),
                        anchor = Alignment.TopEnd,
                        alignment = Alignment.TopStart,
                        offset = DpOffset(0.dp, (-4).dp)
                    ),
                    properties = PopupProperties(
                        focusable = true,
                        dismissOnClickOutside = true,
                    ),
                    onDismissRequest = onDismiss,
                ) {
                    RenderMenuInSinglePage(
                        optionMenuProps.subMenu,
                        onDismiss,
                        Modifier.width(IntrinsicSize.Max)
                    )
                }
            }
        },
        onRequestSelectAll = component::selectAll,
        onRequestSelectInside = component::onRequestSelectInside,
        onRequestInvertSelection = component::onRequestInvertSelection,
        selectionCount = selection.size,
        total = downloadList.size,
        queueItemsMenu = selectedQueue?.let {
            QueueSelectedItemsMenuProps(
                queueName = it.name,
                onRequestQueueItemsUp = component::reorderQueueItemsUp,
                onRequestQueueItemsDown = component::reorderQueueItemsDown,
                onRequestRemoveItemsFromQueue = component::removeQueueItems,
            )
        }
    )
}
