package com.neo.downloader.android.pages.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.neo.downloader.android.pages.browser.bookmark.BookmarkList
import com.neo.downloader.android.pages.browser.bookmark.EditBookmarkSheet
import com.neo.downloader.android.pages.browser.bookmark.BookmarkFavicon
import com.neo.browser.logic.history.NeoBrowserHistoryEntry
import com.neo.downloader.android.R
import com.neo.downloader.android.storage.BrowserBookmark
import com.neo.downloader.android.ui.SheetHeader
import com.neo.downloader.android.ui.SheetTitle
import com.neo.downloader.android.ui.SheetUI
import com.neo.downloader.android.ui.menu.RenderMenuInSheet
import com.neo.downloader.android.ui.page.PageFooter
import com.neo.downloader.android.ui.page.PageHeader
import com.neo.downloader.android.ui.page.PageUi
import com.neo.downloader.android.ui.widget.LoadingState
import com.neo.downloader.android.ui.widget.WebContent
import com.neo.downloader.resources.Res
import com.neo.downloader.shared.ui.widget.ActionButton
import com.neo.downloader.shared.ui.widget.CheckBox
import com.neo.downloader.shared.ui.widget.LoadingIndicator
import com.neo.downloader.shared.ui.widget.MyTextField
import com.neo.downloader.shared.ui.widget.Text
import com.neo.downloader.shared.ui.widget.TransparentIconActionButton
import com.neo.downloader.shared.util.ClipboardUtil
import com.neo.downloader.shared.util.ResponsiveDialog
import com.neo.downloader.shared.util.div
import com.neo.downloader.shared.util.rememberResponsiveDialogState
import com.neo.downloader.shared.util.ui.LocalContentColor
import com.neo.downloader.shared.util.ui.WithContentAlpha
import com.neo.downloader.shared.util.ui.WithContentColor
import com.neo.downloader.shared.util.ui.icon.MyIcons
import com.neo.downloader.shared.util.ui.myColors
import com.neo.downloader.shared.util.ui.theme.myShapes
import com.neo.downloader.shared.util.ui.theme.mySpacings
import com.neo.downloader.shared.util.ui.theme.myTextSizes
import com.neo.downloader.shared.util.ui.widget.MyIcon
import ir.neo.util.compose.asStringSource
import ir.neo.util.compose.resources.myStringResource
import ir.neo.util.ifThen
import java.net.URI
import java.util.Locale

@Composable
fun BrowserPage(
    browserComponent: BrowserComponent,
) {
    val scope = rememberCoroutineScope()
    val viewRegistry = remember {
        WebViewRegistry(scope, browserComponent)
    }
    DisposableEffect(viewRegistry) {
        onDispose {
            viewRegistry.disposeAll()
        }
    }
    val tabs by browserComponent.tabs.collectAsState()
    val userAgent by browserComponent.userAgent.collectAsState()
    val pendingPopupWindow by browserComponent.pendingPopupWindow.collectAsState()
    var previousUserAgent by remember { mutableStateOf<String?>(null) }
    val tab = tabs.activeTab
    val bookmarks by browserComponent.bookmarks.collectAsState()
    val tabWebViewHolder = remember(tab?.tabId) {
        tab?.let {
            viewRegistry.getWebViewHolder(it)
        }
    }
    val canGoBack = tabWebViewHolder?.navigator?.canGoBack ?: false
    val currentUrl = tab?.tabState?.lastLoadedUrl ?: (tab?.tabState?.content as? WebContent.Url)?.url
    val isBrowserHomeLike = isHomeLikeUrl(currentUrl)
    BackHandler(canGoBack) {
        tabWebViewHolder?.webView?.goBack()
    }
    BackHandler(!canGoBack && tab != null && (tabs.tabsSize > 1 || !isBrowserHomeLike)) {
        tab?.let { activeTab ->
            if (tabs.tabsSize <= 1) {
                tabWebViewHolder?.navigator?.loadUrl(NDMBrowserTab.blankPage)
                    ?: browserComponent.newTab(NDMBrowserTab.blankPage)
            } else {
                browserComponent.closeTab(activeTab.tabId)
            }
        }
    }
    LaunchedEffect(tabs) {
        viewRegistry.onTabsUpdated(tabs)
    }
    LaunchedEffect(userAgent) {
        viewRegistry.applyUserAgentToAll(
            userAgent.takeIf { it.isNotBlank() }
        )
        if (previousUserAgent != null && previousUserAgent != userAgent) {
            tabWebViewHolder?.navigator?.reload()
        }
        previousUserAgent = userAgent
    }
    PageUi(
        header = {
            PageHeader(
                headerTitle = {},
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = mySpacings.largeSpace),
            )
        },
        footer = {
            PageFooter {
                Column(
                    Modifier
                        .background(myColors.surface)
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    tab?.tabState?.loadingState?.let {
                        if (it is LoadingState.Loading) {
                            Box(
                                Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Box(
                                    Modifier
                                        .height(1.dp)
                                        .fillMaxWidth(it.progress)
                                        .background(myColors.primary),
                                )
                            }
                        }
                    }
                    WithContentColor(myColors.onSurface) {
                        AddressBar(
                            browserComponent = browserComponent,
                            currentWebViewHolder = tabWebViewHolder,
                            tabs = tabs,
                            bookmarks = bookmarks,
                            onRequestOpenBookmark = { bookmark ->
                                val url = browserComponent.createNewUrlFor(bookmark.url)
                                tabWebViewHolder
                                    ?.navigator
                                    ?.loadUrl(url)
                                    ?: browserComponent.newTab(url)
                            },
                            onRequestAddBookmark = {
                                browserComponent.promptAddBookmark(BrowserBookmark("", ""))
                            },
                            modifier = Modifier,
                        )
                    }
                }
            }
        }
    ) {
        tabWebViewHolder?.let { holder ->
            NDMWebView(
                modifier = Modifier
                    .fillMaxSize()
                    .background(myColors.background)
                    .padding(it.paddingValues),
                webViewHolder = holder,
            )
        }
    }
    val showGrabberSheet by browserComponent.showGrabberSheet.collectAsState()
    val showGrabberDownloadAllSheet by browserComponent.showGrabberDownloadAllSheet.collectAsState()
    val detectedItemsByTab by browserComponent.grabberItemsByTab.collectAsState()
    val ytDlpStateByTab by browserComponent.ytDlpStateByTab.collectAsState()
    val activeTabId = tab?.tabId
    val detectedItems = activeTabId?.let { detectedItemsByTab[it] }.orEmpty()
    val ytDlpState = activeTabId?.let { ytDlpStateByTab[it] } ?: YtDlpExtractState()
    val canExtractYtDlp = activeTabId != null && !currentUrl.isNullOrBlank() && !isBrowserHomeLike
    var selectedUrls by remember(activeTabId) { mutableStateOf(setOf<String>()) }

    GrabberSheet(
        visible = showGrabberSheet,
        items = detectedItems,
        ytDlpState = ytDlpState,
        canExtractYtDlp = canExtractYtDlp,
        onExtractYtDlp = {
            activeTabId?.let { browserComponent.extractLinksWithYtDlp(it) }
        },
        onCancelYtDlp = {
            activeTabId?.let { browserComponent.cancelYtDlpExtraction(it) }
        },
        onDismissRequest = browserComponent::closeGrabber,
        onRefresh = {
            activeTabId?.let { browserComponent.clearGrabberItems(it) }
            tabWebViewHolder?.client?.requestGrabberScan(tabWebViewHolder.webView)
        },
        onDownloadOne = { url ->
            browserComponent.closeGrabber()
            browserComponent.downloadGrabberUrls(listOf(url))
        },
        onDownloadAll = {
            selectedUrls = detectedItems.map { it.url }.toSet()
            browserComponent.openGrabberDownloadAll()
        }
    )

    GrabberBulkDownloadSheet(
        visible = showGrabberDownloadAllSheet,
        items = detectedItems,
        selectedUrls = selectedUrls,
        onToggle = { url ->
            selectedUrls = if (url in selectedUrls) {
                selectedUrls - url
            } else {
                selectedUrls + url
            }
        },
        onSelectAll = {
            selectedUrls = detectedItems.map { it.url }.toSet()
        },
        onSelectNone = {
            selectedUrls = emptySet()
        },
        onDismissRequest = browserComponent::closeGrabberDownloadAll,
        onDownloadSelected = {
            browserComponent.downloadGrabberUrls(selectedUrls.toList())
            browserComponent.closeGrabberDownloadAll()
            browserComponent.closeGrabber()
        },
    )

    RenderMenuInSheet(
        browserComponent.contextMenu.collectAsState().value,
        browserComponent::closeContextMenu
    )
    BookmarkList(
        visible = browserComponent.showBookmarkList.collectAsState().value,
        onDismissRequest = {
            browserComponent.setShowBookmarkList(false)
        },
        onRemoveBookmarkRequest = {
            browserComponent.removeBookmark(it.url)
        },
        onBookmarkClick = {
            browserComponent.setShowBookmarkList(false)
            val newLink = browserComponent.createNewUrlFor(it.url)
            tabWebViewHolder
                ?.navigator
                ?.loadUrl(newLink)
                ?: browserComponent.newTab(newLink)
        },
        bookmarks = bookmarks,
        onRequestEditBookmark = browserComponent::promptEditBookmark,
        onRequestNewBookmark = {
            browserComponent.promptAddBookmark((BrowserBookmark("", "")))
        },
    )
    BrowserHistoryList(
        visible = browserComponent.showHistoryList.collectAsState().value,
        onDismissRequest = { browserComponent.setShowHistoryList(false) },
        entries = browserComponent.history.collectAsState().value,
        onHistoryClick = { entry ->
            browserComponent.setShowHistoryList(false)
            val newLink = browserComponent.createNewUrlFor(entry.url)
            tabWebViewHolder
                ?.navigator
                ?.loadUrl(newLink)
                ?: browserComponent.newTab(newLink)
        },
        onRemoveHistoryRequest = browserComponent::removeFromHistory,
        onRemoveManyRequest = browserComponent::removeHistoryEntries,
    )
    val editBookmarkState by browserComponent.editBookmarkState.collectAsState()
    editBookmarkState?.let { s ->
        EditBookmarkSheet(
            state = s,
            onSave = {
                browserComponent.addToBookmarks(
                    it,
                    if (s.editMode) {
                        s.initialValue
                    } else {
                        null
                    },
                )
                browserComponent.dismissEditBookmark()
            },
            onCancel = {
                browserComponent.dismissEditBookmark()
            }
        )
    }
    PopupWindowRequestSheet(
        request = pendingPopupWindow,
        onDismissRequest = browserComponent::dismissPopupWindow,
        onPreview = { openInBackgroundTab, closeCurrentTabAfterOpen ->
            browserComponent.respondPopupWindow(
                action = PopupWindowAction.Preview,
                openInBackgroundTab = openInBackgroundTab,
                closeCurrentTabAfterOpen = closeCurrentTabAfterOpen,
            )
        },
        onNo = {
            browserComponent.respondPopupWindow(
                action = PopupWindowAction.Deny,
                openInBackgroundTab = false,
                closeCurrentTabAfterOpen = false,
            )
        },
        onYes = { openInBackgroundTab, closeCurrentTabAfterOpen ->
            browserComponent.respondPopupWindow(
                action = PopupWindowAction.Open,
                openInBackgroundTab = openInBackgroundTab,
                closeCurrentTabAfterOpen = closeCurrentTabAfterOpen,
            )
        },
    )
    RenderMenuInSheet(
        browserComponent.mainMenu.collectAsState().value,
        browserComponent::closeMainMenu,
    )
}

@Composable
private fun PopupWindowRequestSheet(
    request: PendingPopupWindowRequest?,
    onDismissRequest: () -> Unit,
    onPreview: (openInBackgroundTab: Boolean, closeCurrentTabAfterOpen: Boolean) -> Unit,
    onNo: () -> Unit,
    onYes: (openInBackgroundTab: Boolean, closeCurrentTabAfterOpen: Boolean) -> Unit,
) {
    val visible = request != null
    val responsiveState = rememberResponsiveDialogState(visible)
    var openInBackgroundTab by remember(request) { mutableStateOf(false) }
    var closeCurrentTabAfterOpen by remember(request) { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            responsiveState.show()
        } else {
            responsiveState.hide()
        }
    }
    if (!visible) return

    ResponsiveDialog(
        state = responsiveState,
        onDismiss = onDismissRequest,
    ) {
        SheetUI(
            header = {
                SheetHeader(
                    headerTitle = {
                        SheetTitle("Popup Alert")
                    },
                    headerActions = {
                        TransparentIconActionButton(
                            MyIcons.close,
                            Res.string.close.asStringSource(),
                        ) {
                            onDismissRequest()
                        }
                    }
                )
            }
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    (request.targetUrlHint?.takeIf { it.isNotBlank() }?.let { target ->
                        "This page wants to open a new window:\n$target"
                    } ?: "This page wants to open a new window.")
                )
                request.sourceUrl?.takeIf { it.isNotBlank() }?.let { source ->
                    WithContentAlpha(0.7f) {
                        Text("From: $source", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { openInBackgroundTab = !openInBackgroundTab }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CheckBox(
                        value = openInBackgroundTab,
                        onValueChange = {
                            openInBackgroundTab = it
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Open in background tab")
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { closeCurrentTabAfterOpen = !closeCurrentTabAfterOpen }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CheckBox(
                        value = closeCurrentTabAfterOpen,
                        onValueChange = {
                            closeCurrentTabAfterOpen = it
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Close current tab after opening new tab")
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ActionButton(
                        text = "Preview",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onPreview(openInBackgroundTab, closeCurrentTabAfterOpen)
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    ActionButton(
                        text = "No",
                        modifier = Modifier.weight(1f),
                        onClick = onNo,
                    )
                    Spacer(Modifier.width(8.dp))
                    ActionButton(
                        text = "Yes",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onYes(openInBackgroundTab, closeCurrentTabAfterOpen)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GrabberSheet(
    visible: Boolean,
    items: List<GrabberDetectedItem>,
    ytDlpState: YtDlpExtractState,
    canExtractYtDlp: Boolean,
    onExtractYtDlp: () -> Unit,
    onCancelYtDlp: () -> Unit,
    onDismissRequest: () -> Unit,
    onRefresh: () -> Unit,
    onDownloadOne: (String) -> Unit,
    onDownloadAll: () -> Unit,
) {
    var selectedFilter by remember { mutableStateOf(GrabberFilter.ALL) }
    var selectedSort by remember { mutableStateOf(GrabberSort.BEST_QUALITY) }
    var hideVideoOnly by remember { mutableStateOf(false) }

    val hasVideoOnlyItems = remember(items) {
        items.any { it.isVideoOnly && !it.autoMergedWithAudio }
    }
    val filterCounts = remember(items, hideVideoOnly) {
        countGrabberItemsByFilter(items, hideVideoOnly)
    }
    val visibleFilters = remember(filterCounts, selectedFilter) {
        GrabberFilter.entries.filter { filter ->
            filter == GrabberFilter.ALL ||
                filter == selectedFilter ||
                (filterCounts[filter] ?: 0) > 0
        }
    }
    val groups = remember(items, selectedFilter, selectedSort, hideVideoOnly) {
        filterAndGroupGrabberItems(
            items = items,
            filter = selectedFilter,
            sort = selectedSort,
            hideVideoOnly = hideVideoOnly,
        )
    }
    val visibleCount = remember(groups) {
        groups.sumOf { it.items.size }
    }

    val responsiveState = rememberResponsiveDialogState(visible)
    LaunchedEffect(visible) {
        if (visible) responsiveState.show() else responsiveState.hide()
    }
    ResponsiveDialog(
        state = responsiveState,
        onDismiss = onDismissRequest,
    ) {
        SheetUI(
            header = {
                SheetHeader(
                    headerTitle = {
                        Column {
                            SheetTitle("Grabber")
                            val subtitle = when {
                                items.isEmpty() -> "No links yet"
                                visibleCount == items.size -> "${items.size} ${if (items.size == 1) "link" else "links"} found"
                                else -> "Showing $visibleCount of ${items.size} links"
                            }
                            Text(
                                text = subtitle,
                                fontSize = myTextSizes.xs,
                                color = myColors.onSurface / 0.65f,
                                modifier = Modifier.padding(start = mySpacings.mediumSpace),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    headerActions = {
                        TransparentIconActionButton(
                            MyIcons.refresh,
                            Res.string.refresh.asStringSource(),
                        ) { onRefresh() }
                        if (items.isNotEmpty()) {
                            TransparentIconActionButton(
                                MyIcons.download,
                                Res.string.download.asStringSource(),
                            ) { onDownloadAll() }
                        }
                        TransparentIconActionButton(
                            MyIcons.close,
                            Res.string.close.asStringSource(),
                        ) { onDismissRequest() }
                    }
                )
            }
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
            ) {
                YtDlpExtractBar(
                    state = ytDlpState,
                    enabled = canExtractYtDlp,
                    onExtract = onExtractYtDlp,
                    onCancel = onCancelYtDlp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = mySpacings.mediumSpace),
                )

                if (items.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    // Category filter tabs
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = mySpacings.mediumSpace),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(visibleFilters, key = { it.name }) { filter ->
                            val count = filterCounts[filter] ?: 0
                            GrabberChip(
                                label = "${filter.label} ($count)",
                                selected = selectedFilter == filter,
                                onClick = { selectedFilter = filter },
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    // Sort & cleanliness controls
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = mySpacings.mediumSpace),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(GrabberSort.entries, key = { it.name }) { sort ->
                            GrabberChip(
                                label = sort.label,
                                selected = selectedSort == sort,
                                compact = true,
                                onClick = { selectedSort = sort },
                            )
                        }
                        if (hasVideoOnlyItems || hideVideoOnly) {
                            item(key = "hide_video_only") {
                                GrabberChip(
                                    label = if (hideVideoOnly) "Showing with audio" else "Hide video-only",
                                    selected = hideVideoOnly,
                                    compact = true,
                                    accentColor = myColors.warning,
                                    onClick = { hideVideoOnly = !hideVideoOnly },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Spacer(Modifier.height(12.dp))
                }

                when {
                    items.isEmpty() -> {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = mySpacings.largeSpace, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            MyIcon(
                                MyIcons.videoFile,
                                contentDescription = null,
                                modifier = Modifier.size(36.dp),
                                tint = myColors.onSurface / 0.35f,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "No downloadable links yet",
                                fontSize = myTextSizes.base,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Play the video on the page, tap Refresh, or use yt-dlp above to extract direct links for Neo Downloader.",
                                fontSize = myTextSizes.sm,
                                color = myColors.onSurface / 0.65f,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    groups.isEmpty() -> {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = mySpacings.largeSpace, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "No links match this filter.",
                                fontSize = myTextSizes.base,
                                color = myColors.onSurface / 0.75f,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(10.dp))
                            ActionButton(
                                text = "Show all links",
                                onClick = {
                                    selectedFilter = GrabberFilter.ALL
                                    hideVideoOnly = false
                                },
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            contentPadding = PaddingValues(bottom = mySpacings.mediumSpace),
                        ) {
                            items(groups, key = { it.key }) { group ->
                                GrabberGroupCard(
                                    group = group,
                                    onDownloadOne = onDownloadOne,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YtDlpExtractBar(
    state: YtDlpExtractState,
    enabled: Boolean,
    onExtract: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = myShapes.defaultRounded
    when {
        state.isLoading -> {
            Row(
                modifier = modifier
                    .clip(shape)
                    .background(myColors.primary / 0.12f)
                    .border(1.dp, myColors.primary / 0.35f, shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    color = myColors.primary,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = state.statusText ?: "Extracting links with yt-dlp...",
                        fontSize = myTextSizes.sm,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Links only • Downloads use Neo engine",
                        fontSize = myTextSizes.xs,
                        color = myColors.onSurface / 0.65f,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
                GrabberPillAction(
                    text = "Cancel",
                    color = myColors.error,
                    onClick = onCancel,
                )
            }
        }

        state.error != null -> {
            Row(
                modifier = modifier
                    .clip(shape)
                    .background(myColors.error / 0.1f)
                    .border(1.dp, myColors.error / 0.35f, shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MyIcon(
                    MyIcons.info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = myColors.error,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "yt-dlp couldn't extract links",
                        fontSize = myTextSizes.sm,
                        fontWeight = FontWeight.Medium,
                        color = myColors.error,
                    )
                    Text(
                        text = state.error,
                        fontSize = myTextSizes.xs,
                        color = myColors.onSurface / 0.75f,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                GrabberPillAction(
                    text = "Retry",
                    color = myColors.primary,
                    onClick = onExtract,
                )
            }
        }

        state.extractedCount > 0 -> {
            Row(
                modifier = modifier
                    .clip(shape)
                    .background(myColors.success / 0.1f)
                    .border(1.dp, myColors.success / 0.35f, shape)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MyIcon(
                    MyIcons.check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = myColors.success,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "yt-dlp added ${state.extractedCount} ${if (state.extractedCount == 1) "link" else "links"}",
                        fontSize = myTextSizes.sm,
                        fontWeight = FontWeight.Medium,
                        color = myColors.success,
                    )
                    Text(
                        text = "Downloads run through Neo Downloader",
                        fontSize = myTextSizes.xs,
                        color = myColors.onSurface / 0.65f,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
                GrabberPillAction(
                    text = "Re-run",
                    color = myColors.primary,
                    onClick = onExtract,
                )
            }
        }

        else -> {
            Row(
                modifier = modifier
                    .clip(shape)
                    .background(
                        if (enabled) myColors.primary / 0.12f else myColors.onSurface / 0.05f
                    )
                    .border(
                        1.dp,
                        if (enabled) myColors.primary / 0.35f else myColors.onSurface / 0.12f,
                        shape,
                    )
                    .clickable(enabled = enabled, onClick = onExtract)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (enabled) myColors.primary / 0.18f else myColors.onSurface / 0.08f
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    MyIcon(
                        MyIcons.fast,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (enabled) myColors.primary else myColors.onSurface / 0.4f,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Extract links with yt-dlp",
                        fontSize = myTextSizes.sm,
                        fontWeight = FontWeight.SemiBold,
                        color = if (enabled) myColors.onSurface else myColors.onSurface / 0.45f,
                    )
                    Text(
                        text = if (enabled) {
                            "Finds HD video & audio links for Neo Downloader"
                        } else {
                            "Open a website page to extract links"
                        },
                        fontSize = myTextSizes.xs,
                        color = myColors.onSurface / 0.65f,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (enabled) {
                    Spacer(Modifier.width(8.dp))
                    MyIcon(
                        MyIcons.next,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = myColors.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun GrabberGroupCard(
    group: GrabberGroup,
    onDownloadOne: (String) -> Unit,
) {
    val cardShape = myShapes.defaultRounded
    val headerIcon = when (group.primaryKind) {
        GrabberMediaKind.VIDEO -> MyIcons.videoFile
        GrabberMediaKind.AUDIO -> MyIcons.musicFile
        GrabberMediaKind.STREAM -> MyIcons.link
        GrabberMediaKind.FILE -> MyIcons.file
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = mySpacings.mediumSpace, vertical = 5.dp)
            .clip(cardShape)
            .background(myColors.onSurface / 0.04f)
            .border(1.dp, myColors.onSurface / 0.1f, cardShape)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MyIcon(
                headerIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = myColors.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = group.title,
                fontSize = myTextSizes.sm,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (group.source == GrabberItemSource.YTDLP) {
                GrabberPillBadge("yt-dlp", myColors.primary)
            }
            if (group.primaryKind == GrabberMediaKind.STREAM) {
                GrabberPillBadge("HLS", myColors.warning)
            }
            if (group.items.size > 1) {
                Text(
                    text = "${group.items.size} options • best first",
                    fontSize = myTextSizes.xs,
                    color = myColors.onSurface / 0.6f,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        group.items.forEachIndexed { index, item ->
            if (index > 0) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(myColors.onSurface / 0.08f)
                )
            }
            GrabberItemRow(
                item = item,
                onDownload = { onDownloadOne(item.url) },
            )
        }
    }
}

@Composable
private fun GrabberItemRow(
    item: GrabberDetectedItem,
    onDownload: () -> Unit,
) {
    val qualityText = item.quality
        .takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
        ?: when (item.mediaKind) {
            GrabberMediaKind.AUDIO -> "Audio"
            GrabberMediaKind.VIDEO -> "Video"
            GrabberMediaKind.STREAM -> "Stream"
            GrabberMediaKind.FILE -> "File"
        }
    val (streamBadgeLabel, streamBadgeColor) = when {
        item.hasVideo && item.hasEffectiveAudio -> "Video+Audio" to myColors.success
        item.hasVideo && !item.hasEffectiveAudio -> "Video only" to myColors.warning
        !item.hasVideo && item.hasAudio -> "Audio only" to myColors.primary
        else -> "File" to (myColors.onSurface / 0.7f)
    }
    val metaLine = buildGrabberMetaLine(item)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onDownload)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(myColors.primary / 0.14f),
            contentAlignment = Alignment.Center,
        ) {
            MyIcon(
                MyIcons.download,
                contentDescription = "Download",
                modifier = Modifier.size(16.dp),
                tint = myColors.primary,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = qualityText,
                    fontSize = myTextSizes.sm,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                GrabberPillBadge(streamBadgeLabel, streamBadgeColor)
                if (item.autoMergedWithAudio) {
                    GrabberPillBadge("Auto-merge", myColors.primary)
                }
                item.formatLabel?.takeIf { it.isNotBlank() }?.let { fmt ->
                    GrabberPillBadge(fmt, myColors.onSurface / 0.75f)
                }
            }
            if (metaLine.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = metaLine,
                    fontSize = myTextSizes.xs,
                    color = myColors.onSurface / 0.65f,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun buildGrabberMetaLine(item: GrabberDetectedItem): String {
    val parts = mutableListOf<String>()
    val size = item.size.trim()
    if (size.isNotBlank() && !size.equals("Unknown", ignoreCase = true) && size != "—") {
        parts += size
    }
    val duration = formatGrabberDuration(item.durationSeconds)
    if (duration.isNotBlank()) {
        parts += duration
    }
    item.partsCount?.takeIf { it > 0 }?.let {
        parts += "$it parts"
    }
    return parts.joinToString(" • ")
}

@Composable
private fun GrabberChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    accentColor: Color = myColors.primary,
) {
    val shape = RoundedCornerShape(50)
    val bgColor = if (selected) accentColor / 0.18f else myColors.onSurface / 0.05f
    val borderColor = if (selected) accentColor / 0.65f else myColors.onSurface / 0.14f
    val textColor = if (selected) accentColor else myColors.onSurface / 0.8f
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (compact) 10.dp else 12.dp,
                vertical = if (compact) 5.dp else 6.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = if (compact) myTextSizes.xs else myTextSizes.sm,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun GrabberPillBadge(
    text: String,
    color: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color / 0.14f)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = myTextSizes.xs,
            fontWeight = FontWeight.Medium,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun GrabberPillAction(
    text: String,
    color: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color / 0.14f)
            .border(1.dp, color / 0.45f, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = myTextSizes.xs,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun GrabberBulkDownloadSheet(
    visible: Boolean,
    items: List<GrabberDetectedItem>,
    selectedUrls: Set<String>,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
    onDismissRequest: () -> Unit,
    onDownloadSelected: () -> Unit,
) {
    val sortedItems = remember(items) {
        items.sortedWith(grabberItemComparator(GrabberSort.BEST_QUALITY))
    }
    val responsiveState = rememberResponsiveDialogState(visible)
    LaunchedEffect(visible) {
        if (visible) responsiveState.show() else responsiveState.hide()
    }
    ResponsiveDialog(
        state = responsiveState,
        onDismiss = onDismissRequest,
    ) {
        SheetUI(
            header = {
                SheetHeader(
                    headerTitle = { SheetTitle("Download All") },
                    headerActions = {
                        TransparentIconActionButton(
                            MyIcons.selectAll,
                            Res.string.select_all.asStringSource(),
                        ) { onSelectAll() }
                        TransparentIconActionButton(
                            MyIcons.remove,
                            "Clear".asStringSource(),
                        ) { onSelectNone() }
                        TransparentIconActionButton(
                            MyIcons.close,
                            Res.string.close.asStringSource(),
                        ) { onDismissRequest() }
                    }
                )
            }
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
            ) {
                if (sortedItems.isEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(mySpacings.largeSpace),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "No links available to download.",
                            color = myColors.onSurface / 0.7f,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        items(sortedItems, key = { it.url }) { item ->
                            val metaLine = buildGrabberMetaLine(item)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggle(item.url) }
                                    .padding(horizontal = mySpacings.mediumSpace, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CheckBox(
                                    value = item.url in selectedUrls,
                                    onValueChange = { onToggle(item.url) },
                                )
                                Spacer(Modifier.width(mySpacings.mediumSpace))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.name,
                                        fontSize = myTextSizes.sm,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (item.source == GrabberItemSource.YTDLP) {
                                            GrabberPillBadge("yt-dlp", myColors.primary)
                                        }
                                        val qualityText = item.quality.takeIf {
                                            it.isNotBlank() && !it.equals("Unknown", ignoreCase = true)
                                        }
                                        if (qualityText != null) {
                                            GrabberPillBadge(qualityText, myColors.success)
                                        }
                                        item.formatLabel?.takeIf { it.isNotBlank() }?.let { fmt ->
                                            GrabberPillBadge(fmt, myColors.onSurface / 0.75f)
                                        }
                                        when {
                                            item.autoMergedWithAudio -> GrabberPillBadge("Auto-merge", myColors.primary)
                                            item.isVideoOnly -> GrabberPillBadge("Video only", myColors.warning)
                                        }
                                    }
                                    if (metaLine.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            metaLine,
                                            fontSize = myTextSizes.xs,
                                            color = myColors.onSurface / 0.65f,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(mySpacings.smallSpace))
                    ActionButton(
                        text = "Download Selected (${selectedUrls.size})",
                        onClick = onDownloadSelected,
                        enabled = selectedUrls.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = mySpacings.mediumSpace, vertical = mySpacings.smallSpace),
                        start = {
                            MyIcon(MyIcons.download, null, Modifier.size(mySpacings.iconSize))
                            Spacer(Modifier.width(mySpacings.smallSpace))
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyPage(
    modifier: Modifier,
    onRequestSearch: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    fun submitSearch() {
        val text = query.trim()
        if (text.isEmpty()) return
        onRequestSearch(text)
    }
    Box(modifier) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = mySpacings.largeSpace),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Google",
                fontSize = myTextSizes.x5l,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(mySpacings.largeSpace))
            MyTextField(
                text = query,
                onTextChange = { query = it },
                placeholder = "Search Google or type URL",
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(
                    onSearch = { submitSearch() },
                    onDone = { submitSearch() },
                ),
                start = {
                    MyIcon(
                        MyIcons.search,
                        null,
                        Modifier
                            .padding(start = mySpacings.mediumSpace)
                            .size(mySpacings.iconSize)
                    )
                },
                end = {
                    TransparentIconActionButton(
                        icon = MyIcons.search,
                        contentDescription = Res.string.search.asStringSource(),
                        onClick = ::submitSearch,
                    )
                }
            )
        }
    }
}

@Composable
private fun BookmarkSiteIcon(
    bookmark: BrowserBookmark,
    size: androidx.compose.ui.unit.Dp,
) {
    BookmarkFavicon(
        bookmark = bookmark,
        size = size,
    )
}

@Composable
private fun BookmarkQuickRow(
    bookmarks: List<BrowserBookmark>,
    onRequestOpenBookmark: (BrowserBookmark) -> Unit,
    onRequestAddBookmark: () -> Unit,
) {
    val itemShape = RoundedCornerShape(14.dp)
    val itemSize = 44.dp
    if (bookmarks.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemSize),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(itemSize)
                    .clip(itemShape)
                    .border(1.dp, myColors.onBackground / 0.25f, itemShape)
                    .clickable(onClick = onRequestAddBookmark),
                contentAlignment = Alignment.Center,
            ) {
                MyIcon(MyIcons.add, null, Modifier.size(mySpacings.iconSize))
            }
        }
        return
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(bookmarks) { bookmark ->
            Box(
                modifier = Modifier
                    .padding(horizontal = mySpacings.smallSpace)
                    .size(itemSize)
                    .clip(itemShape)
                    .border(1.dp, myColors.onBackground / 0.25f, itemShape)
                    .clickable { onRequestOpenBookmark(bookmark) },
                contentAlignment = Alignment.Center,
            ) {
                BookmarkSiteIcon(
                    bookmark = bookmark,
                    size = 22.dp,
                )
            }
        }
        item {
            Box(
                modifier = Modifier
                    .padding(horizontal = mySpacings.smallSpace)
                    .size(itemSize)
                    .clip(itemShape)
                    .border(1.dp, myColors.onBackground / 0.25f, itemShape)
                    .clickable(onClick = onRequestAddBookmark),
                contentAlignment = Alignment.Center,
            ) {
                MyIcon(MyIcons.add, null, Modifier.size(mySpacings.iconSize))
            }
        }
    }
}

@Composable
private fun BrowserHistoryList(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    entries: List<NeoBrowserHistoryEntry>,
    onHistoryClick: (NeoBrowserHistoryEntry) -> Unit,
    onRemoveHistoryRequest: (NeoBrowserHistoryEntry) -> Unit,
    onRemoveManyRequest: (Set<NeoBrowserHistoryEntry>) -> Unit,
) {
    val responsiveState = rememberResponsiveDialogState(visible)
    var selectionMode by remember(visible) { mutableStateOf(false) }
    var selectedEntries by remember(visible, entries) { mutableStateOf(setOf<NeoBrowserHistoryEntry>()) }
    LaunchedEffect(visible) {
        if (visible) responsiveState.show() else responsiveState.hide()
    }
    ResponsiveDialog(
        state = responsiveState,
        onDismiss = onDismissRequest,
    ) {
        SheetUI(
            header = {
                SheetHeader(
                    headerTitle = { SheetTitle("History") },
                    headerActions = {
                        TransparentIconActionButton(
                            MyIcons.remove,
                            "Delete".asStringSource(),
                        ) {
                            if (!selectionMode) {
                                selectionMode = true
                                selectedEntries = emptySet()
                            } else if (selectedEntries.isNotEmpty()) {
                                onRemoveManyRequest(selectedEntries)
                                selectedEntries = emptySet()
                                selectionMode = false
                            }
                        }
                        TransparentIconActionButton(
                            MyIcons.close,
                            Res.string.close.asStringSource(),
                        ) { onDismissRequest() }
                    }
                )
            }
        ) {
            if (entries.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(mySpacings.largeSpace),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("No history yet")
                }
            } else {
                LazyColumn {
                    if (selectionMode) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedEntries = if (selectedEntries.size == entries.size) {
                                            emptySet()
                                        } else {
                                            entries.toSet()
                                        }
                                    }
                                    .padding(vertical = 8.dp, horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CheckBox(
                                    value = selectedEntries.size == entries.size && entries.isNotEmpty(),
                                    onValueChange = {
                                        selectedEntries = if (it) entries.toSet() else emptySet()
                                    },
                                )
                                Spacer(Modifier.width(12.dp))
                                Text("Select All")
                            }
                        }
                    }
                    items(entries) { entry ->
                        Row(
                            modifier = Modifier
                                .heightIn(mySpacings.thumbSize)
                                .clickable {
                                    if (selectionMode) {
                                        selectedEntries = if (entry in selectedEntries) {
                                            selectedEntries - entry
                                        } else {
                                            selectedEntries + entry
                                        }
                                    } else {
                                        onHistoryClick(entry)
                                    }
                                }
                                .padding(vertical = 8.dp, horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectionMode) {
                                CheckBox(
                                    value = entry in selectedEntries,
                                    onValueChange = { checked ->
                                        selectedEntries = if (checked) {
                                            selectedEntries + entry
                                        } else {
                                            selectedEntries - entry
                                        }
                                    },
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            MyIcon(
                                MyIcons.clock,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = entry.title.ifBlank { entry.url },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = entry.url,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = myTextSizes.sm,
                                    color = LocalContentColor.current / 0.75f,
                                )
                            }
                            if (!selectionMode) {
                                WithContentAlpha(0.5f) {
                                    TransparentIconActionButton(
                                        MyIcons.remove,
                                        Res.string.remove.asStringSource(),
                                    ) {
                                        onRemoveHistoryRequest(entry)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddressBar(
    browserComponent: BrowserComponent,
    currentWebViewHolder: WebViewHolder?,
    tabs: NDMTabs,
    bookmarks: List<BrowserBookmark>,
    onRequestOpenBookmark: (BrowserBookmark) -> Unit,
    onRequestAddBookmark: () -> Unit,
    modifier: Modifier,
) {
    val webViewState = currentWebViewHolder?.tab?.tabState
    val navigator = currentWebViewHolder?.navigator
    val currentURL = webViewState?.lastLoadedUrl ?: (webViewState?.content as? WebContent.Url)?.url
    val currentTitle = webViewState?.pageTitle
    val isHomeLike = isHomeLikeUrl(currentURL)
    var isTabListVisible by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .padding(horizontal = mySpacings.mediumSpace)
            .padding(vertical = mySpacings.mediumSpace)
    ) {
        AddressField(
            currentPageURL = currentURL,
            currentPageTitle = currentTitle,
            currentPageIcon = remember(webViewState?.pageIcon) {
                webViewState?.pageIcon?.asImageBitmap()
            },
            onNewPageRequested = {
                it?.let { text ->
                    val newLink = browserComponent.createNewUrlFor(text)
                    navigator
                        ?.loadUrl(newLink)
                        ?: browserComponent.newTab(newLink)
                }
            }
        )
        if (isHomeLike) {
            Spacer(Modifier.height(mySpacings.mediumSpace))
            BookmarkQuickRow(
                bookmarks = bookmarks,
                onRequestOpenBookmark = onRequestOpenBookmark,
                onRequestAddBookmark = onRequestAddBookmark,
            )
        }
        Spacer(Modifier.height(10.dp))
        val navPillShape = RoundedCornerShape(999.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(navPillShape)
                .border(
                    1.dp,
                    if (myColors.isLight) myColors.onSurface / 0.12f else myColors.primary / 0.24f,
                    navPillShape,
                )
                .background(myColors.background.copy(alpha = 0.72f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrowserBottomBarSlot {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(navPillShape)
                        .clickable {
                            browserComponent.goHome()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_browser_home_nav),
                        contentDescription = "Home",
                        colorFilter = ColorFilter.tint(LocalContentColor.current),
                        modifier = Modifier.size(mySpacings.iconSize),
                    )
                }
            }
            BrowserBottomBarSlot {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(navPillShape)
                        .clickable { isTabListVisible = !isTabListVisible },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_browser_tabs_nav),
                        contentDescription = Res.string.browser_tabs.asStringSource().rememberString(),
                        colorFilter = ColorFilter.tint(LocalContentColor.current),
                        modifier = Modifier.size(mySpacings.iconSize),
                    )
                    Text(
                        text = "${tabs.tabsSize}",
                        maxLines = 1,
                        fontSize = myTextSizes.xs,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp),
                    )
                }
            }
            BrowserBottomBarSlot {
                TransparentIconActionButton(
                    icon = if (webViewState?.isLoading == true) {
                        MyIcons.close
                    } else {
                        MyIcons.refresh
                    },
                    contentDescription = Res.string.refresh.asStringSource()
                ) {
                    if (webViewState?.isLoading == true) {
                        navigator?.stopLoading()
                    } else {
                        navigator?.reload()
                    }
                }
            }
            BrowserBottomBarSlot {
                TransparentIconActionButton(
                    MyIcons.menu,
                    contentDescription = Res.string.menu.asStringSource()
                ) {
                    browserComponent.openMainMenu()
                }
            }
        }
    }
    TabList(
        visible = isTabListVisible,
        onDismissRequest = {
            isTabListVisible = false
        },
        onCloseTabRequest = {
            browserComponent.closeTab(it.tabId)
        },
        onTabClick = {
            isTabListVisible = false
            browserComponent.switchTab(it.tabId)
        },
        onRequestNewTab = { requestedUrl ->
            isTabListVisible = false
            val targetUrl = requestedUrl
                ?.takeIf { it.isNotBlank() }
                ?.let { browserComponent.createNewUrlFor(it) }
                ?: NDMBrowserTab.blankPage
            browserComponent.newTab(
                targetUrl
            )
        },
        tabs = tabs,
        currentTabId = currentWebViewHolder?.tab?.tabId,
    )
}

private fun isHomeLikeUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return true
    val normalized = url.trim()
    if (normalized.startsWith("about:blank", ignoreCase = true)) return true
    val host = runCatching { URI(normalized).host?.lowercase(Locale.US).orEmpty() }.getOrDefault("")
    return host == "google.com" || host == "www.google.com"
}

private fun isBrowserRootHomeUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return true
    val normalized = url.trim()
    if (normalized.startsWith("about:blank", ignoreCase = true)) return true
    val parsed = runCatching { URI(normalized) }.getOrNull() ?: return false
    val host = parsed.host?.lowercase(Locale.US).orEmpty()
    if (host != "google.com" && host != "www.google.com") return false
    val path = parsed.path.orEmpty()
    val query = parsed.rawQuery.orEmpty()
    // Keep Google search results navigable back to Browser Home.
    if (path.startsWith("/search", ignoreCase = true) || query.contains("q=")) return false
    return path.isEmpty() || path == "/"
}

@Composable
private fun RowScope.BrowserBottomBarSlot(
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = Modifier.weight(1f),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun TabList(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    tabs: NDMTabs,
    onRequestNewTab: (String?) -> Unit,
    onTabClick: (NDMBrowserTab) -> Unit,
    onCloseTabRequest: (NDMBrowserTab) -> Unit,
    currentTabId: String?,
) {
    val responsiveState = rememberResponsiveDialogState(visible)
    LaunchedEffect(visible) {
        if (visible) {
            responsiveState.show()
        } else {
            responsiveState.hide()
        }
    }
    ResponsiveDialog(
        state = responsiveState,
        onDismiss = onDismissRequest
    ) {
        SheetUI(
            header = {
                SheetHeader(
                    headerTitle = {
                        SheetTitle(
                            myStringResource(Res.string.browser_tabs),
                        )
                    },
                    headerActions = {
                        TransparentIconActionButton(
                            MyIcons.paste,
                            Res.string.paste.asStringSource(),
                        ) {
                            onRequestNewTab(
                                ClipboardUtil.read()
                            )
                        }
                        TransparentIconActionButton(
                            MyIcons.add,
                            Res.string.add.asStringSource(),
                        ) {
                            onRequestNewTab(null)
                        }
                        TransparentIconActionButton(
                            MyIcons.close,
                            Res.string.close.asStringSource(),
                        ) {
                            onDismissRequest()
                        }
                    }
                )
            }
        ) {
            LazyColumn {
                items(tabs.tabs) { tabItem ->
                    val isSelected = tabItem.tabId == currentTabId
                    Row(
                        modifier = Modifier
                            .heightIn(mySpacings.thumbSize)
                            .ifThen(isSelected) {
                                background(myColors.onBackground / 0.1f)
                            }
                            .clickable {
                                onTabClick(tabItem)
                            }
                            .padding(vertical = 8.dp, horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val websiteIconBitmap = remember(tabItem.tabState.pageIcon) {
                            tabItem.tabState.pageIcon?.asImageBitmap()
                        }
                        val modifier = Modifier.size(24.dp)
                        if (websiteIconBitmap != null) {
                            Image(
                                bitmap = websiteIconBitmap,
                                contentDescription = null,
                                modifier = modifier,
                            )
                        } else {
                            MyIcon(
                                MyIcons.earth,
                                contentDescription = null,
                                modifier = modifier,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = tabItem.tabState.let {
                                it.pageTitle ?: it.lastLoadedUrl
                            }.orEmpty(),
                            modifier = Modifier
                                .weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        WithContentAlpha(0.5f) {
                            TransparentIconActionButton(
                                MyIcons.close,
                                Res.string.close.asStringSource(),
                            ) {
                                onCloseTabRequest(tabItem)
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun AddressField(
    currentPageIcon: ImageBitmap?,
    currentPageURL: String?,
    currentPageTitle: String?,
    onNewPageRequested: (String?) -> Unit,
) {
    val title = currentPageTitle ?: currentPageURL ?: "Blank"
    val url = currentPageURL ?: ""
    val isSecure = remember(url) {
        url.startsWith("https://")
    }
    var isEditing by remember {
        mutableStateOf(false)
    }
    BackHandler(enabled = isEditing) {
        isEditing = false
    }
    val textFieldInteractionSource = remember { MutableInteractionSource() }
    val isFocused by textFieldInteractionSource.collectIsFocusedAsState()
    LaunchedEffect(isFocused) {
        isEditing = isFocused
    }
    if (isEditing) {
        val fr = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            fr.requestFocus()
        }
        var editingText by remember {
            mutableStateOf(url)
        }
        MyTextField(
            text = editingText,
            onTextChange = {
                editingText = it
            },
            interactionSource = textFieldInteractionSource,
            placeholder = "URL",
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fr),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(
                onGo = {
                    isEditing = false
                    onNewPageRequested(editingText)
                },
            ),
            end = {
                MyIcon(
                    MyIcons.paste,
                    contentDescription = myStringResource(Res.string.paste),
                    modifier = Modifier
                        .clickable {
                            ClipboardUtil.read()?.let {
                                editingText = it
                            }
                        }
                        .fillMaxHeight()
                        .padding(horizontal = 10.dp),
                )
                MyIcon(
                    MyIcons.clear,
                    contentDescription = null,
                    modifier = Modifier
                        .clickable {
                            if (editingText.isNotEmpty()) {
                                editingText = ""
                            } else {
                                isEditing = false
                            }
                        }
                        .fillMaxHeight()
                        .padding(horizontal = 10.dp),
                )
            },
        )
    } else {
        val pillShape = RoundedCornerShape(999.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(pillShape)
                .border(
                    1.dp,
                    if (myColors.isLight) myColors.onSurface / 0.12f else myColors.primary / 0.30f,
                    pillShape,
                )
                .background(myColors.background)
                .clickable {
                    isEditing = true
                }
                .padding(horizontal = 18.dp)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (currentPageIcon != null) {
                Image(
                    bitmap = currentPageIcon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(16.dp))
            }
            Text(
                title,
                modifier = Modifier
                    .weight(1f)
                    .wrapContentHeight(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isSecure) {
                Spacer(Modifier.width(8.dp))
                MyIcon(
                    MyIcons.lock,
                    "HTTPS",
                    modifier = Modifier.size(24.dp),
                    tint = myColors.success,
                )
            }
        }
    }
}
