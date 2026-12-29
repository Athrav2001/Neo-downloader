package com.neo.downloader.android.pages.browser

import android.webkit.CookieManager
import com.neo.downloader.android.ui.widget.WebViewState
import com.neo.downloader.shared.pages.adddownload.AddDownloadCredentialsInUiProps
import com.neo.downloader.downloaditem.IDownloadCredentials
import com.neo.downloader.downloaditem.hls.HLSDownloadCredentials
import com.neo.downloader.downloaditem.http.HttpDownloadCredentials
import ir.neo.util.HttpUrlUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

typealias NDMWebRequestId = String

data class GrabberDetectedItem(
    val url: String,
    val name: String,
    val size: String,
    val quality: String,
    val isStream: Boolean,
    val partsCount: Int? = null,
    val durationSeconds: Double? = null,
    val mediaKind: GrabberMediaKind = GrabberMediaKind.FILE,
    val source: GrabberItemSource = GrabberItemSource.SNIFFED,
    val sizeBytes: Long? = null,
    val qualityScore: Int = 0,
    val formatLabel: String? = null,
    val hasVideo: Boolean = true,
    val hasAudio: Boolean = true,
    val groupTitle: String? = null,
    val pairedAudioUrl: String? = null,
    val pairedAudioHeaders: Map<String, String>? = null,
    val pairedAudioExt: String? = null,
    val ytDlpFormatId: String? = null,
    val ytDlpAudioFormatId: String? = null,
    val ytDlpUsedCookies: Boolean = false,
    val ytDlpInfoJsonPath: String? = null,
    val vcodec: String? = null,
    val acodec: String? = null,
) {
    val isVideoOnly: Boolean
        get() = hasVideo && !hasAudio

    val autoMergedWithAudio: Boolean
        get() = isVideoOnly && !pairedAudioUrl.isNullOrBlank()

    val hasEffectiveAudio: Boolean
        get() = hasAudio || !pairedAudioUrl.isNullOrBlank()

    val resolvedQualityScore: Int
        get() = if (qualityScore > 0) qualityScore else parseGrabberQualityScore(quality)

    val resolvedSizeBytes: Long
        get() = sizeBytes ?: parseGrabberSizeBytes(size) ?: 0L
}

data class NDMWebRequest(
    val url: String,
    val headers: Map<String, String>,
    val page: String?,
) {
    val id: NDMWebRequestId = url
}

interface RequestInterceptor {
    fun interceptRequest(request: NDMWebRequest)
}

class DownloadInterceptor(
    private val scope: CoroutineScope,
    private val onNewDownload: (newDownloads: List<AddDownloadCredentialsInUiProps>) -> Unit,
    private val onDetectedListUpdated: (tabId: NDMBrowserTabId, items: List<GrabberDetectedItem>) -> Unit = { _, _ -> },
) : RequestInterceptor {
    private val requests = ConcurrentHashMap<String, NDMWebRequest>()
    private val recentlyHandledUrls = ConcurrentHashMap<String, Long>()
    private val detectedByTab = ConcurrentHashMap<NDMBrowserTabId, ConcurrentHashMap<String, GrabberDetectedItem>>()
    private val detectedRequestsByTab = ConcurrentHashMap<NDMBrowserTabId, ConcurrentHashMap<String, NDMWebRequest>>()
    private val runningM3u8Expansion = ConcurrentHashMap.newKeySet<String>()

    fun onDownloadStart(
        url: String?,
        userAgent: String?,
        page: String?,
        tab: NDMBrowserTab,
        contentDisposition: String? = null,
        mimeType: String? = null,
    ) {
        if (url == null) {
            return
        }
        if (!HttpUrlUtils.isValidUrl(url)) {
            return
        }
        val webRequest = getWebRequestOrDefault(
            url = url,
            userAgent = userAgent,
            page = page,
            webViewState = tab.tabState,
        )
        if (!markHandled(webRequest.url)) {
            return
        }
        val guessedName = runCatching {
            android.webkit.URLUtil.guessFileName(url, contentDisposition, mimeType)
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "downloadfile.bin" }
        val baseProps = createAddDownloadProps(
            webRequest = webRequest,
            pageTitle = tab.tabState.pageTitle,
            detectedItem = detectedByTab[tab.tabId]?.get(webRequest.url),
        )
        val finalProps = if (guessedName != null) {
            baseProps.copy(
                extraConfig = baseProps.extraConfig.copy(suggestedName = guessedName)
            )
        } else {
            baseProps
        }
        onNewDownload(listOf(finalProps))
    }

    fun onDetectedLinks(
        urls: List<String>,
        userAgent: String?,
        page: String?,
        tab: NDMBrowserTab,
    ) {
        val requests = urls
            .filter(::isUsefulDownloadUrl)
            .map { url ->
                getWebRequestOrDefault(
                    url = url,
                    userAgent = userAgent,
                    page = page,
                    webViewState = tab.tabState,
                )
            }
        val items = requests.map { webRequest ->
            val quality = extractQuality(webRequest.url)
            val isStream = isStreamUrl(webRequest.url)
            val ext = extractUrlExtension(webRequest.url)
            val sizeLabel = extractPossibleSizeFromUrl(webRequest.url)
            val mediaKind = classifyGrabberMediaKind(
                url = webRequest.url,
                ext = ext,
                isStream = isStream,
            )
            GrabberDetectedItem(
                url = webRequest.url,
                name = extractName(webRequest.url),
                size = sizeLabel,
                quality = quality,
                isStream = isStream,
                partsCount = null,
                durationSeconds = null,
                mediaKind = mediaKind,
                source = GrabberItemSource.SNIFFED,
                sizeBytes = parseGrabberSizeBytes(sizeLabel),
                qualityScore = parseGrabberQualityScore(quality),
                formatLabel = when {
                    isStream -> "HLS"
                    ext.isNotBlank() -> ext.uppercase(Locale.US)
                    else -> null
                },
                hasVideo = mediaKind != GrabberMediaKind.AUDIO && mediaKind != GrabberMediaKind.FILE,
                hasAudio = mediaKind != GrabberMediaKind.FILE,
            )
        }

        if (items.isEmpty()) return
        mergeDetectedItems(tab.tabId, items)
        mergeDetectedRequests(tab.tabId, requests)
        enrichDirectItems(tab.tabId, requests)

        val streamRequests = requests.filter { isStreamUrl(it.url) }
        streamRequests.forEach { request ->
            requestExpandM3u8Variants(tab.tabId, request)
        }
    }

    fun registerExtractedItems(
        tabId: NDMBrowserTabId,
        extracted: List<ExtractedGrabberCandidate>,
    ) {
        if (extracted.isEmpty()) return
        val extractedRequests = extracted.map { candidate ->
            NDMWebRequest(
                url = candidate.item.url,
                headers = candidate.headers,
                page = candidate.pageUrl,
            )
        }
        mergeDetectedRequests(tabId, extractedRequests)
        mergeDetectedItems(tabId, extracted.map { it.item })
    }

    fun getDetectedItems(tabId: NDMBrowserTabId): List<GrabberDetectedItem> {
        return detectedByTab[tabId]
            ?.values
            ?.toList()
            ?.sortedWith(grabberItemComparator(GrabberSort.BEST_QUALITY))
            .orEmpty()
    }

    fun clearDetectedItems(tabId: NDMBrowserTabId) {
        if (detectedByTab.remove(tabId) != null) {
            onDetectedListUpdated(tabId, emptyList())
        }
        detectedRequestsByTab.remove(tabId)
    }

    fun triggerDownloadsByUrls(
        urls: List<String>,
        userAgent: String?,
        page: String?,
        tab: NDMBrowserTab,
    ) {
        val downloads = urls
            .distinct()
            .filter { url ->
                HttpUrlUtils.isValidUrl(url) &&
                    (getDetectedRequest(tab.tabId, url) != null || isUsefulDownloadUrl(url))
            }
            .map { url ->
                getDetectedRequest(tab.tabId, url) ?: getWebRequestOrDefault(
                    url = url,
                    userAgent = userAgent,
                    page = page,
                    webViewState = tab.tabState,
                )
            }
            .map { webRequest ->
                createAddDownloadProps(
                    webRequest = webRequest,
                    pageTitle = tab.tabState.pageTitle,
                    detectedItem = detectedByTab[tab.tabId]?.get(webRequest.url),
                )
            }

        if (downloads.isNotEmpty()) {
            onNewDownload(downloads)
        }
    }

    override fun interceptRequest(
        request: NDMWebRequest,
    ) {
        addToHeaders(request)
    }

    private fun addToHeaders(request: NDMWebRequest) {
        requests[request.id] = request
        scope.launch {
            delay(REMOVE_REQUESTS_DELAY)
            requests.remove(request.id, request)
        }
    }

    private fun getWebRequestOrDefault(
        url: String,
        userAgent: String?,
        page: String?,
        webViewState: WebViewState,
    ): NDMWebRequest {
        var request = requests[url]
        if (request == null) {
            request = NDMWebRequest(
                url = url,
                headers = emptyMap(),
                page = getPageUrl(webViewState) ?: page,
            )
        }
        return request
            .withUserAgent(userAgent)
            .withCookieManagerCookies()
    }

    private fun NDMWebRequest.withUserAgent(userAgent: String?): NDMWebRequest {
        val request = this
        if (userAgent == null) {
            return request
        }
        val userAgentKey = "User-Agent"
        if (request.headers.containsKey(userAgentKey)) {
            return request
        }
        return request.copy(
            headers = request.headers.plus(
                userAgentKey to userAgent
            )
        )
    }

    private fun NDMWebRequest.withCookieManagerCookies(): NDMWebRequest {
        val request = this
        val cookieFromCookieManager =
            CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() } ?: return request
        val cookieKey = "Cookie"
        val currentCookie = request.headers[cookieKey]?.takeIf { it.isNotBlank() }
        return request.copy(
            headers = request.headers.plus(
                cookieKey to if (currentCookie != null) {
                    "$currentCookie; $cookieFromCookieManager"
                } else {
                    cookieFromCookieManager
                }
            )
        )
    }

    private fun getPageUrl(state: WebViewState): String? {
        return state.lastLoadedUrl
    }

    private fun markHandled(url: String): Boolean {
        val now = System.currentTimeMillis()
        val previous = recentlyHandledUrls[url]
        if (previous != null && now - previous < HANDLED_COOLDOWN_MILLIS) {
            return false
        }
        recentlyHandledUrls[url] = now
        scope.launch {
            delay(HANDLED_COOLDOWN_MILLIS)
            recentlyHandledUrls.remove(url, now)
        }
        return true
    }

    private fun isUsefulDownloadUrl(url: String): Boolean {
        if (!HttpUrlUtils.isValidUrl(url)) {
            return false
        }
        val path = url
            .substringBefore('#')
            .substringBefore('?')
            .lowercase(Locale.US)
        val fileName = path.substringAfterLast('/', "")
        if (fileName in IGNORED_UI_AUDIO_FILES) {
            return false
        }
        val ext = fileName.substringAfterLast('.', "")

        // keep HLS playlists even if URL is non-standard.
        if (path.contains(".m3u8")) {
            return true
        }
        if (ext.isBlank()) {
            return false
        }
        if (ext in BLOCKED_EXTENSIONS) {
            return false
        }
        return ext in USEFUL_EXTENSIONS
    }

    private fun isStreamUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains(".m3u8")
    }

    private fun requestExpandM3u8Variants(tabId: NDMBrowserTabId, request: NDMWebRequest) {
        if (!request.url.lowercase(Locale.US).contains(".m3u8")) return
        val key = "$tabId|${request.url}"
        if (!runningM3u8Expansion.add(key)) return
        scope.launch(Dispatchers.IO) {
            try {
                val variants = fetchM3u8Variants(request)
                if (variants.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        val variantRequests = mutableListOf<NDMWebRequest>()
                        variants.forEach { variant ->
                            val variantRequest = NDMWebRequest(
                                url = variant.url,
                                headers = buildVariantHeaders(request, variant.url),
                                page = request.page,
                            )
                            variantRequests += variantRequest
                            addToHeaders(variantRequest)
                        }
                        mergeDetectedRequests(tabId, variantRequests)
                        mergeDetectedItems(tabId, variants)
                    }
                }
            } catch (_: Exception) {
                // ignored on purpose; invalid/blocked playlists are common on websites.
            } finally {
                withContext(Dispatchers.Main) {
                    runningM3u8Expansion.remove(key)
                }
            }
        }
    }

    private fun fetchM3u8Variants(request: NDMWebRequest): List<GrabberDetectedItem> {
        if (!isPublicHttpUrl(request.url)) return emptyList()
        val connection = URL(request.url).openConnection() as? java.net.HttpURLConnection ?: return emptyList()
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.instanceFollowRedirects = true
            request.headers.forEach { (k, v) ->
                connection.setRequestProperty(k, v)
            }
            if (connection.responseCode !in 200..299) {
                return emptyList()
            }
            val finalUrl = connection.url?.toString() ?: request.url
            if (!isPublicHttpUrl(finalUrl)) {
                return emptyList()
            }
            val body = readUtf8Bounded(connection.inputStream, MAX_MANIFEST_BYTES) ?: return emptyList()
            parseMasterAndResolveVariantStats(
                manifest = body,
                baseUrl = finalUrl,
                headers = request.headers,
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun buildVariantHeaders(request: NDMWebRequest, targetUrl: String? = null): Map<String, String> {
        val headers = request.headers.toMutableMap()
        if (targetUrl != null && !isSameOrigin(request.url, targetUrl)) {
            headers.keys.removeAll { it.equals("Cookie", ignoreCase = true) || it.equals("Authorization", ignoreCase = true) }
        }
        val referer = request.page ?: request.url
        if (headers.keys.none { it.equals("Referer", ignoreCase = true) }) {
            headers["Referer"] = referer
        }
        val origin = runCatching {
            val u = URL(referer)
            "${u.protocol}://${u.host}" + if (u.port > 0 && u.port != u.defaultPort) ":${u.port}" else ""
        }.getOrNull()
        if (origin != null && headers.keys.none { it.equals("Origin", ignoreCase = true) }) {
            headers["Origin"] = origin
        }
        return headers.toMap()
    }

    private fun parseMasterAndResolveVariantStats(
        manifest: String,
        baseUrl: String,
        headers: Map<String, String>,
    ): List<GrabberDetectedItem> {
        val lines = manifest
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
        if (lines.none { it.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) }) {
            return emptyList()
        }
        val variants = mutableListOf<VariantCandidate>()
        var pendingQuality: String? = null
        var pendingBandwidth: Int? = null
        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) {
                pendingQuality = extractQualityFromStreamInf(line)
                pendingBandwidth = extractBandwidthFromStreamInf(line)
                continue
            }
            if (line.startsWith("#")) continue
            if (pendingQuality != null) {
                val resolvedUrl = runCatching { URL(URL(baseUrl), line).toString() }.getOrNull() ?: continue
                if (!HttpUrlUtils.isValidUrl(resolvedUrl)) continue
                variants += VariantCandidate(
                    url = resolvedUrl,
                    quality = pendingQuality,
                    bandwidth = pendingBandwidth,
                )
                pendingQuality = null
                pendingBandwidth = null
            }
        }
        if (variants.isEmpty()) return emptyList()

        val bestByQuality = linkedMapOf<String, Pair<Int, GrabberDetectedItem>>()
        for (variant in variants) {
            val variantHeaders = if (isSameOrigin(baseUrl, variant.url)) {
                headers
            } else {
                headers.filterKeys { !it.equals("Cookie", ignoreCase = true) && !it.equals("Authorization", ignoreCase = true) }
            }
            val stats = fetchVariantStats(
                variantUrl = variant.url,
                headers = variantHeaders,
            )
            val sizeBytes = stats.byteRangeSize ?: estimateBytesFromBandwidthAndDuration(
                bandwidthBitsPerSecond = variant.bandwidth,
                durationSeconds = stats.durationSeconds,
            )
            val sizeLabel = sizeBytes?.let(::formatBytes) ?: variant.bandwidth?.let(::formatBandwidth) ?: "—"
            val item = GrabberDetectedItem(
                url = variant.url,
                name = extractName(baseUrl),
                size = sizeLabel,
                quality = variant.quality,
                isStream = true,
                partsCount = stats.partsCount,
                durationSeconds = stats.durationSeconds,
                mediaKind = GrabberMediaKind.STREAM,
                source = GrabberItemSource.SNIFFED,
                sizeBytes = sizeBytes,
                qualityScore = parseGrabberQualityScore(variant.quality),
                formatLabel = "HLS",
                hasVideo = true,
                hasAudio = true,
            )
            if (!variant.quality.equals("Unknown", ignoreCase = true)) {
                val current = bestByQuality[variant.quality]
                val score = variant.bandwidth ?: 0
                if (current == null || score > current.first) {
                    bestByQuality[variant.quality] = score to item
                }
            }
        }
        return bestByQuality.values.map { it.second }
    }

    private fun enrichDirectItems(
        tabId: NDMBrowserTabId,
        requests: List<NDMWebRequest>,
    ) {
        requests
            .asSequence()
            .filterNot { isStreamUrl(it.url) }
            .filter { isPublicHttpUrl(it.url) }
            .take(8)
            .forEach { request ->
                scope.launch {
                    val sizeBytes = withContext(Dispatchers.IO) {
                        runCatching {
                            val connection = URL(request.url).openConnection() as? java.net.HttpURLConnection
                                ?: return@runCatching null
                            try {
                                connection.requestMethod = "HEAD"
                                connection.connectTimeout = 4_000
                                connection.readTimeout = 6_000
                                request.headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                                if (connection.responseCode in 200..299) {
                                    connection.getHeaderFieldLong("Content-Length", -1L).takeIf { it > 0L }
                                } else {
                                    null
                                }
                            } finally {
                                connection.disconnect()
                            }
                        }.getOrNull()
                    }
                    if (sizeBytes != null) {
                        val current = detectedByTab[tabId]?.get(request.url) ?: return@launch
                        val updated = current.copy(
                            size = formatBytes(sizeBytes),
                            sizeBytes = sizeBytes,
                        )
                        if (updated != current) {
                            mergeDetectedItems(tabId, listOf(updated))
                        }
                    }
                }
            }
    }

    private fun fetchVariantStats(
        variantUrl: String,
        headers: Map<String, String>,
    ): VariantStats {
        if (!isPublicHttpUrl(variantUrl)) {
            return VariantStats(partsCount = null, durationSeconds = null, byteRangeSize = null)
        }
        return runCatching {
            val connection = URL(variantUrl).openConnection() as? java.net.HttpURLConnection
                ?: return@runCatching VariantStats(partsCount = null, durationSeconds = null, byteRangeSize = null)
            try {
                connection.connectTimeout = 8_000
                connection.readTimeout = 12_000
                headers.forEach { (k, v) ->
                    connection.setRequestProperty(k, v)
                }
                if (connection.responseCode !in 200..299) {
                    return@runCatching VariantStats(partsCount = null, durationSeconds = null, byteRangeSize = null)
                }
                val body = readUtf8Bounded(connection.inputStream, MAX_MANIFEST_BYTES)
                    ?: return@runCatching VariantStats(partsCount = null, durationSeconds = null, byteRangeSize = null)
                parseVariantPlaylistStats(body)
            } finally {
                connection.disconnect()
            }
        }.getOrElse {
            VariantStats(partsCount = null, durationSeconds = null, byteRangeSize = null)
        }
    }

    private fun readUtf8Bounded(input: java.io.InputStream, maxBytes: Int): String? {
        input.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) return null
                out.write(buffer, 0, read)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    private fun isSameOrigin(urlA: String, urlB: String): Boolean {
        return runCatching {
            val a = URL(urlA)
            val b = URL(urlB)
            val portA = if (a.port > 0) a.port else a.defaultPort
            val portB = if (b.port > 0) b.port else b.defaultPort
            a.protocol.equals(b.protocol, ignoreCase = true) &&
                a.host.equals(b.host, ignoreCase = true) &&
                portA == portB
        }.getOrDefault(false)
    }

    private fun isPublicHttpUrl(url: String): Boolean {
        if (!HttpUrlUtils.isValidUrl(url)) return false
        return runCatching {
            val parsed = URL(url)
            val scheme = parsed.protocol.lowercase(Locale.US)
            if (scheme != "http" && scheme != "https") return@runCatching false
            val host = parsed.host.orEmpty().lowercase(Locale.US)
            if (host.isBlank() || host == "localhost" || host.endsWith(".localhost")) {
                return@runCatching false
            }
            val addresses = java.net.InetAddress.getAllByName(host)
            addresses.all { addr ->
                !addr.isAnyLocalAddress &&
                    !addr.isLoopbackAddress &&
                    !addr.isLinkLocalAddress &&
                    !addr.isSiteLocalAddress &&
                    !addr.isMulticastAddress
            }
        }.getOrDefault(false)
    }

    private fun parseVariantPlaylistStats(manifest: String): VariantStats {
        val lines = manifest
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
        var partCount = 0
        var durationSeconds = 0.0
        var byteRangeBytes = 0L
        lines.forEach { line ->
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val value = line.substringAfter(":", "").substringBefore(",").trim()
                durationSeconds += value.toDoubleOrNull() ?: 0.0
                return@forEach
            }
            if (line.startsWith("#EXT-X-BYTERANGE:", ignoreCase = true)) {
                val value = line.substringAfter(":", "").substringBefore("@").trim()
                byteRangeBytes += value.toLongOrNull() ?: 0L
                return@forEach
            }
            if (!line.startsWith("#")) {
                partCount += 1
            }
        }
        return VariantStats(
            partsCount = partCount.takeIf { it > 0 },
            durationSeconds = durationSeconds.takeIf { it > 0.0 },
            byteRangeSize = byteRangeBytes.takeIf { it > 0L },
        )
    }

    private fun estimateBytesFromBandwidthAndDuration(
        bandwidthBitsPerSecond: Int?,
        durationSeconds: Double?,
    ): Long? {
        if (bandwidthBitsPerSecond == null || durationSeconds == null || durationSeconds <= 0.0) return null
        val bits = bandwidthBitsPerSecond.toDouble() * durationSeconds
        return (bits / 8.0).toLong().takeIf { it > 0L }
    }

    private fun extractQualityFromStreamInf(streamInfLine: String): String {
        val resolutionMatch = Regex("""RESOLUTION=(\d+)x(\d+)""", RegexOption.IGNORE_CASE)
            .find(streamInfLine)
        if (resolutionMatch != null) {
            val y = resolutionMatch.groupValues[2]
            return "${y}p"
        }
        val bandwidthMatch = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
            .find(streamInfLine)
        if (bandwidthMatch != null) {
            val bps = bandwidthMatch.groupValues[1].toLongOrNull() ?: return "Unknown"
            val kbps = (bps / 1000).coerceAtLeast(1)
            return "${kbps}kbps"
        }
        return "Unknown"
    }

    private fun extractBandwidthFromStreamInf(streamInfLine: String): Int? {
        return Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
            .find(streamInfLine)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
    }

    private fun formatBandwidth(bitsPerSecond: Int): String {
        val kbps = (bitsPerSecond / 1000).coerceAtLeast(1)
        return "${kbps} kbps"
    }

    private fun formatBytes(bytes: Long): String {
        val value = bytes.toDouble()
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            value >= gb -> String.format(Locale.US, "%.2f GB", value / gb)
            value >= mb -> String.format(Locale.US, "%.1f MB", value / mb)
            value >= kb -> String.format(Locale.US, "%.0f KB", value / kb)
            else -> "$bytes B"
        }
    }

    private fun extractName(url: String): String {
        val noQuery = url.substringBefore('#').substringBefore('?')
        val fileName = noQuery.substringAfterLast('/', "")
        return if (fileName.isBlank()) "Unknown" else fileName
    }

    private fun extractQuality(url: String): String {
        return QUALITY_REGEX.find(url)?.value ?: "Unknown"
    }

    private fun extractPossibleSizeFromUrl(url: String): String {
        val match = SIZE_REGEX.find(url.lowercase(Locale.US)) ?: return "Unknown"
        val number = match.groupValues[1].toDoubleOrNull() ?: return "Unknown"
        val unit = match.groupValues[2].uppercase(Locale.US)
        return if (number % 1.0 == 0.0) {
            "${number.toInt()} $unit"
        } else {
            "${(number * 10).roundToInt() / 10.0} $unit"
        }
    }

    private fun mergeDetectedItems(tabId: NDMBrowserTabId, items: List<GrabberDetectedItem>) {
        val tabMap = detectedByTab.getOrPut(tabId) { ConcurrentHashMap() }
        var changed = false
        items.forEach { item ->
            val existing = tabMap[item.url]
            // Never let a later sniffed item downgrade richer yt-dlp metadata for the same URL
            if (existing?.source == GrabberItemSource.YTDLP && item.source == GrabberItemSource.SNIFFED) {
                return@forEach
            }
            if (existing != item) {
                tabMap[item.url] = item
                changed = true
            }
        }
        if (changed) {
            onDetectedListUpdated(
                tabId,
                tabMap.values.toList().sortedWith(grabberItemComparator(GrabberSort.BEST_QUALITY)),
            )
        }
    }

    private fun mergeDetectedRequests(tabId: NDMBrowserTabId, requests: List<NDMWebRequest>) {
        val tabMap = detectedRequestsByTab.getOrPut(tabId) { ConcurrentHashMap() }
        requests.forEach { request ->
            tabMap[request.url] = request
        }
    }

    private fun getDetectedRequest(tabId: NDMBrowserTabId, url: String): NDMWebRequest? {
        return detectedRequestsByTab[tabId]?.get(url)
    }

    private fun createCredentialsFor(
        webRequest: NDMWebRequest,
        detectedItem: GrabberDetectedItem? = null,
    ): IDownloadCredentials {
        val isYtDlp = detectedItem?.source == GrabberItemSource.YTDLP
        val effectiveHeaders = buildDownloadHeaders(webRequest, isYtDlp = isYtDlp)
        return if (webRequest.url.lowercase(Locale.US).contains(".m3u8")) {
            HLSDownloadCredentials(
                link = webRequest.url,
                headers = effectiveHeaders,
                downloadPage = webRequest.page,
            )
        } else {
            val includePairedAudio = detectedItem?.autoMergedWithAudio == true
            HttpDownloadCredentials(
                link = webRequest.url,
                headers = effectiveHeaders,
                downloadPage = webRequest.page,
                pairedAudioLink = if (includePairedAudio) detectedItem?.pairedAudioUrl else null,
                pairedAudioHeaders = if (includePairedAudio) detectedItem?.pairedAudioHeaders else null,
                pairedAudioExt = if (includePairedAudio) detectedItem?.pairedAudioExt else null,
                ytDlpFormatId = if (isYtDlp) detectedItem?.ytDlpFormatId else null,
                ytDlpAudioFormatId = if (isYtDlp && includePairedAudio) detectedItem?.ytDlpAudioFormatId else null,
                ytDlpUsedCookies = if (isYtDlp) (detectedItem?.ytDlpUsedCookies == true) else false,
                ytDlpInfoJsonPath = if (isYtDlp) detectedItem?.ytDlpInfoJsonPath else null,
            )
        }
    }

    private fun isSingleConnectionRecommended(url: String, detectedItem: GrabberDetectedItem?): Boolean {
        if (detectedItem?.source == GrabberItemSource.YTDLP) return true
        val host = runCatching { URL(url).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")
        return host == "googlevideo.com" || host.endsWith(".googlevideo.com")
    }

    private fun createAddDownloadProps(
        webRequest: NDMWebRequest,
        pageTitle: String?,
        detectedItem: GrabberDetectedItem? = null,
    ): AddDownloadCredentialsInUiProps {
        val defaultConnections = if (isSingleConnectionRecommended(webRequest.url, detectedItem)) 1 else null
        return AddDownloadCredentialsInUiProps(
            credentials = createCredentialsFor(webRequest, detectedItem),
            extraConfig = AddDownloadCredentialsInUiProps.Configs(
                suggestedName = buildSuggestedName(
                    url = webRequest.url,
                    pageTitle = pageTitle,
                    detectedItem = detectedItem,
                ),
                prefetchedSizeLabel = detectedItem?.size,
                prefetchedPartsCount = detectedItem?.partsCount,
                prefetchedDurationSeconds = detectedItem?.durationSeconds,
                preferredConnectionCount = defaultConnections,
            )
        )
    }

    private fun buildSuggestedName(
        url: String,
        pageTitle: String?,
        detectedItem: GrabberDetectedItem? = null,
    ): String? {
        if (detectedItem?.source == GrabberItemSource.YTDLP && detectedItem.name.isNotBlank()) {
            return detectedItem.name
        }
        val title = pageTitle?.trim().orEmpty().takeIf { it.isNotBlank() } ?: return null
        val quality = extractQuality(url).takeIf { it != "Unknown" }
        val base = if (quality != null && !title.contains(quality, ignoreCase = true)) {
            "$title $quality"
        } else {
            title
        }

        val extFromUrl = url
            .substringBefore('#')
            .substringBefore('?')
            .substringAfterLast('/', "")
            .substringAfterLast('.', "")
            .lowercase(Locale.US)
            .takeIf { it.isNotBlank() }
        val outputExt = when {
            url.lowercase(Locale.US).contains(".m3u8") -> "mp4"
            extFromUrl == "m3u8" -> "mp4"
            extFromUrl != null && extFromUrl in USEFUL_EXTENSIONS -> extFromUrl
            else -> null
        }

        return if (outputExt == null) {
            base
        } else if (base.lowercase(Locale.US).endsWith(".$outputExt")) {
            base
        } else {
            "$base.$outputExt"
        }
    }

    private fun buildDownloadHeaders(
        request: NDMWebRequest,
        isYtDlp: Boolean = false,
    ): Map<String, String> {
        val headers = request.headers.toMutableMap()
        if (!isYtDlp) {
            val referer = request.page ?: request.url
            if (headers.keys.none { it.equals("Referer", ignoreCase = true) }) {
                headers["Referer"] = referer
            }
            val origin = runCatching {
                val u = URL(referer)
                "${u.protocol}://${u.host}" + if (u.port > 0 && u.port != u.defaultPort) ":${u.port}" else ""
            }.getOrNull()
            if (origin != null && headers.keys.none { it.equals("Origin", ignoreCase = true) }) {
                headers["Origin"] = origin
            }
        }
        return headers.toMap()
    }

    companion object {
        private const val MAX_MANIFEST_BYTES = 2 * 1024 * 1024
        private const val REMOVE_REQUESTS_DELAY = 20_000L
        private const val HANDLED_COOLDOWN_MILLIS = 12_000L
        private val QUALITY_REGEX = Regex("""(?i)(144p|240p|360p|480p|720p|1080p|1440p|2160p|4k)""")
        private val SIZE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*(kb|mb|gb|tb)""")
        private val USEFUL_EXTENSIONS = setOf(
            "mp4", "mkv", "avi", "mov", "wmv", "webm",
            "mp3", "m4a", "wav", "flac", "aac", "ogg",
            "pdf", "epub", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "zip", "rar", "7z", "tar", "gz", "bz2",
            "apk", "xapk", "apkm",
            "m3u8"
        )
        private val BLOCKED_EXTENSIONS = setOf(
            "tmp", "temp", "bin", "log",
            "jpg", "jpeg", "png", "gif", "webp", "svg", "ico",
            "css", "js", "map", "txt", "json", "xml",
            "html", "htm", "php", "asp", "aspx"
        )
        private val IGNORED_UI_AUDIO_FILES = setOf(
            "failure.mp3",
            "no_input.mp3",
            "open.mp3",
            "success.mp3",
        )
    }
}

private data class VariantCandidate(
    val url: String,
    val quality: String,
    val bandwidth: Int?,
)

private data class VariantStats(
    val partsCount: Int?,
    val durationSeconds: Double?,
    val byteRangeSize: Long?,
)
