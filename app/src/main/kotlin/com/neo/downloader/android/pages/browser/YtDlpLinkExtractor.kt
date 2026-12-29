package com.neo.downloader.android.pages.browser

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import ir.neo.util.HttpUrlUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URL
import java.util.Locale

data class YtDlpExtractionResult(
    val title: String?,
    val candidates: List<ExtractedGrabberCandidate>,
)

/**
 * Uses bundled yt-dlp (via youtubedl-android:library) STRICTLY for metadata and direct link extraction.
 * Actual downloads are always handed off to Neo-downloader's own HTTP/HLS engine.
 */
class YtDlpLinkExtractor(
    private val context: Context,
) {
    private val initMutex = Mutex()
    @Volatile
    private var initialized = false

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private suspend fun ensureInitialized() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            withContext(Dispatchers.IO) {
                YoutubeDL.getInstance().init(context.applicationContext)
            }
            initialized = true
        }
    }

    fun cancel(processId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }
    }

    suspend fun extractLinks(
        pageUrl: String,
        userAgent: String?,
        cookieHeader: String?,
        processId: String,
        onStatus: (String) -> Unit = {},
    ): YtDlpExtractionResult = withContext(Dispatchers.IO) {
        require(HttpUrlUtils.isValidUrl(pageUrl)) {
            "Open a valid http/https page first."
        }
        if (!initialized) {
            onStatus("Preparing yt-dlp engine (first run)...")
            ensureInitialized()
        }
        onStatus("Extracting direct links with yt-dlp...")

        val cookieFile = writeTempCookieFile(pageUrl, cookieHeader)
        try {
            val request = YoutubeDLRequest(pageUrl).apply {
                addOption("--no-playlist")
                addOption("--no-download")
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--socket-timeout", "15")
                userAgent?.takeIf { it.isNotBlank() }?.let {
                    addOption("--user-agent", it)
                }
                cookieFile?.let {
                    addOption("--cookies", it.absolutePath)
                }
            }
            val response = YoutubeDL.getInstance().execute(request, processId, null)
            val rawJson = response.out.trim()
            if (rawJson.isEmpty()) {
                val err = response.err.trim().lineSequence().lastOrNull().orEmpty()
                throw IllegalStateException(
                    err.ifBlank { "No downloadable links found by yt-dlp." }
                )
            }
            val info = json.decodeFromString<YtDlpVideoInfo>(rawJson)
            mapInfoToCandidates(
                info = info,
                pageUrl = pageUrl,
                fallbackUserAgent = userAgent,
                fallbackCookie = cookieHeader,
            )
        } finally {
            runCatching { cookieFile?.delete() }
        }
    }

    private fun mapInfoToCandidates(
        info: YtDlpVideoInfo,
        pageUrl: String,
        fallbackUserAgent: String?,
        fallbackCookie: String?,
    ): YtDlpExtractionResult {
        val rawTitle = (info.title ?: info.fullTitle)?.trim().orEmpty()
        val title = sanitizeDisplayTitle(rawTitle).ifBlank { "video" }
        val duration = info.duration?.takeIf { it > 0.0 }
        val seenUrls = LinkedHashSet<String>()
        val candidates = mutableListOf<ExtractedGrabberCandidate>()

        val formats = info.formats.orEmpty()
        formats.forEach { format ->
            val directUrl = format.url?.takeIf { HttpUrlUtils.isValidUrl(it) }
                ?: format.manifestUrl?.takeIf { HttpUrlUtils.isValidUrl(it) }
                ?: return@forEach
            val ext = format.ext?.lowercase(Locale.US).orEmpty()
            if (ext == "mhtml" || ext == "json3" || ext == "vtt" || ext == "srt") return@forEach
            if (!seenUrls.add(directUrl)) return@forEach

            val hasVideo = format.vcodec != null && !format.vcodec.equals("none", ignoreCase = true)
            val hasAudio = format.acodec != null && !format.acodec.equals("none", ignoreCase = true)
            val effectiveHasVideo = if (format.vcodec == null && format.acodec == null) {
                (format.height ?: 0) > 0
            } else {
                hasVideo
            }
            val effectiveHasAudio = if (format.vcodec == null && format.acodec == null) {
                true
            } else {
                hasAudio
            }
            if (!effectiveHasVideo && !effectiveHasAudio) return@forEach

            val protocol = format.protocol?.lowercase(Locale.US).orEmpty()
            val isStream = "m3u8" in protocol || directUrl.lowercase(Locale.US).contains(".m3u8")
            val kind = classifyGrabberMediaKind(
                url = directUrl,
                ext = ext,
                isStream = isStream,
                hasVideo = effectiveHasVideo,
                hasAudio = effectiveHasAudio,
            )

            val qualityLabel = buildQualityLabel(format, effectiveHasVideo, effectiveHasAudio)
            val sizeBytes = (format.fileSize ?: format.fileSizeApproximate)?.takeIf { it > 0L }
                ?: estimateBytes(format.tbr, duration)
            val sizeLabel = sizeBytes?.let(::formatGrabberBytes) ?: "—"
            val displayExt = when {
                isStream -> "HLS"
                ext.isNotBlank() -> ext.uppercase(Locale.US)
                else -> "MP4"
            }
            val outExt = when {
                isStream -> "mp4"
                ext.isNotBlank() -> ext
                !effectiveHasVideo && effectiveHasAudio -> "m4a"
                else -> "mp4"
            }
            val fileName = "$title [$qualityLabel].$outExt"
            val score = if (effectiveHasVideo) {
                (format.height ?: parseGrabberQualityScore(qualityLabel))
            } else {
                (format.abr?.toInt() ?: format.tbr?.toInt() ?: parseGrabberQualityScore(qualityLabel))
            }

            val headers = buildMergedHeaders(
                formatHeaders = format.httpHeaders ?: info.httpHeaders,
                pageUrl = pageUrl,
                targetUrl = directUrl,
                fallbackUserAgent = fallbackUserAgent,
                fallbackCookie = fallbackCookie,
            )

            candidates += ExtractedGrabberCandidate(
                item = GrabberDetectedItem(
                    url = directUrl,
                    name = fileName,
                    size = sizeLabel,
                    quality = qualityLabel,
                    isStream = isStream,
                    partsCount = null,
                    durationSeconds = duration,
                    mediaKind = kind,
                    source = GrabberItemSource.YTDLP,
                    sizeBytes = sizeBytes,
                    qualityScore = score,
                    formatLabel = displayExt,
                    hasVideo = effectiveHasVideo,
                    hasAudio = effectiveHasAudio,
                    groupTitle = title,
                ),
                headers = headers,
                pageUrl = pageUrl,
            )
        }

        // Fallback for extractors that return a single top-level direct URL
        if (candidates.isEmpty()) {
            val singleUrl = info.url?.takeIf { HttpUrlUtils.isValidUrl(it) }
            if (singleUrl != null) {
                val ext = info.ext?.lowercase(Locale.US).orEmpty().ifBlank { "mp4" }
                val isStream = singleUrl.lowercase(Locale.US).contains(".m3u8")
                val sizeBytes = (info.fileSize ?: info.fileSizeApproximate)?.takeIf { it > 0L }
                val quality = if ((info.height ?: 0) > 0) "${info.height}p" else "Best"
                val kind = classifyGrabberMediaKind(singleUrl, ext, isStream, true, true)
                candidates += ExtractedGrabberCandidate(
                    item = GrabberDetectedItem(
                        url = singleUrl,
                        name = "$title.$ext",
                        size = sizeBytes?.let(::formatGrabberBytes) ?: "—",
                        quality = quality,
                        isStream = isStream,
                        partsCount = null,
                        durationSeconds = duration,
                        mediaKind = kind,
                        source = GrabberItemSource.YTDLP,
                        sizeBytes = sizeBytes,
                        qualityScore = info.height ?: 720,
                        formatLabel = if (isStream) "HLS" else ext.uppercase(Locale.US),
                        hasVideo = true,
                        hasAudio = true,
                        groupTitle = title,
                    ),
                    headers = buildMergedHeaders(
                        formatHeaders = info.httpHeaders,
                        pageUrl = pageUrl,
                        targetUrl = singleUrl,
                        fallbackUserAgent = fallbackUserAgent,
                        fallbackCookie = fallbackCookie,
                    ),
                    pageUrl = pageUrl,
                )
            }
        }

        return YtDlpExtractionResult(
            title = title.takeIf { it != "video" || rawTitle.isNotBlank() },
            candidates = candidates,
        )
    }

    private fun buildQualityLabel(
        format: YtDlpFormat,
        hasVideo: Boolean,
        hasAudio: Boolean,
    ): String {
        val height = format.height ?: 0
        if (hasVideo && height > 0) {
            val fps = format.fps?.toInt() ?: 0
            return if (fps >= 50) "${height}p${fps}" else "${height}p"
        }
        if (!hasVideo && hasAudio) {
            val abr = format.abr?.toInt() ?: format.tbr?.toInt() ?: 0
            if (abr > 0) return "${abr}kbps"
            return format.formatNote?.takeIf { it.isNotBlank() } ?: "Audio"
        }
        return format.formatNote?.takeIf { it.isNotBlank() }
            ?: format.formatId?.takeIf { it.isNotBlank() }
            ?: "Unknown"
    }

    private fun estimateBytes(tbrKbps: Double?, durationSeconds: Double?): Long? {
        if (tbrKbps == null || tbrKbps <= 0.0 || durationSeconds == null || durationSeconds <= 0.0) {
            return null
        }
        return ((tbrKbps * 1000.0 / 8.0) * durationSeconds).toLong().takeIf { it > 0L }
    }

    private fun buildMergedHeaders(
        formatHeaders: Map<String, String>?,
        pageUrl: String,
        targetUrl: String,
        fallbackUserAgent: String?,
        fallbackCookie: String?,
    ): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        formatHeaders?.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                headers[k] = v
            }
        }
        if (headers.keys.none { it.equals("Referer", ignoreCase = true) }) {
            headers["Referer"] = pageUrl
        }
        if (!fallbackUserAgent.isNullOrBlank() && headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            headers["User-Agent"] = fallbackUserAgent
        }
        if (!fallbackCookie.isNullOrBlank() &&
            isSameOrigin(pageUrl, targetUrl) &&
            headers.keys.none { it.equals("Cookie", ignoreCase = true) }
        ) {
            headers["Cookie"] = fallbackCookie
        }
        return headers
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

    private fun sanitizeDisplayTitle(raw: String): String {
        return raw
            .replace(Regex("""[/\\:*?"<>|\u0000-\u001F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(80)
    }

    private fun writeTempCookieFile(pageUrl: String, cookieHeader: String?): File? {
        if (cookieHeader.isNullOrBlank()) return null
        return runCatching {
            val parsed = URL(pageUrl)
            val host = parsed.host?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val secure = parsed.protocol.equals("https", ignoreCase = true)
            val file = File.createTempFile("ytdlp_cookies_", ".txt", context.cacheDir)
            file.setReadable(false, false)
            file.setWritable(false, false)
            file.setReadable(true, true)
            file.setWritable(true, true)
            val domain = host.lowercase(Locale.US)
            val includeSubdomains = if (domain.startsWith(".")) "TRUE" else "FALSE"
            val lines = buildList {
                add("# Netscape HTTP Cookie File")
                cookieHeader.split(';').forEach { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) return@forEach
                    val name = pair.substring(0, idx).trim()
                    val value = pair.substring(idx + 1).trim()
                    if (name.isNotEmpty() &&
                        name.none { it == '\r' || it == '\n' || it == '\t' || it == ' ' } &&
                        value.none { it == '\r' || it == '\n' || it == '\t' }
                    ) {
                        add("$domain\t$includeSubdomains\t/\t${if (secure) "TRUE" else "FALSE"}\t0\t$name\t$value")
                    }
                }
            }
            if (lines.size <= 1) {
                file.delete()
                return@runCatching null
            }
            file.writeText(lines.joinToString("\n", postfix = "\n"))
            file
        }.getOrNull()
    }
}

@Serializable
private data class YtDlpVideoInfo(
    val title: String? = null,
    @SerialName("fulltitle") val fullTitle: String? = null,
    val duration: Double? = null,
    val url: String? = null,
    val ext: String? = null,
    val height: Int? = null,
    @SerialName("filesize") val fileSize: Long? = null,
    @SerialName("filesize_approx") val fileSizeApproximate: Long? = null,
    @SerialName("http_headers") val httpHeaders: Map<String, String>? = null,
    val formats: List<YtDlpFormat>? = null,
)

@Serializable
private data class YtDlpFormat(
    @SerialName("format_id") val formatId: String? = null,
    @SerialName("format_note") val formatNote: String? = null,
    val ext: String? = null,
    val protocol: String? = null,
    val vcodec: String? = null,
    val acodec: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fps: Double? = null,
    val tbr: Double? = null,
    val abr: Double? = null,
    @SerialName("filesize") val fileSize: Long? = null,
    @SerialName("filesize_approx") val fileSizeApproximate: Long? = null,
    val url: String? = null,
    @SerialName("manifest_url") val manifestUrl: String? = null,
    @SerialName("http_headers") val httpHeaders: Map<String, String>? = null,
)
