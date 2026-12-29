package com.neo.downloader.android.pages.browser

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import ir.neo.util.HttpUrlUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    @Volatile
    private var initialized = false

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private suspend fun ensureInitialized() {
        YtDlpRuntime.ensureInitialized(context)
        initialized = true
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
            onStatus("Preparing yt-dlp engine...")
            ensureInitialized()
        }

        val isYt = isYouTubeUrl(pageUrl)
        val cookieFile = YtDlpCookieHelper.writeTempCookieFile(context, pageUrl, cookieHeader)
        val startedAtMs = System.currentTimeMillis()
        val deadlineMs = startedAtMs + TOTAL_EXTRACT_DEADLINE_MS
        val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
        val phaseLabel = java.util.concurrent.atomic.AtomicReference(
            if (isYt) "Extracting (public)" else "Extracting (with cookies)"
        )

        try {
            coroutineScope {
                val watchdog = launch(Dispatchers.IO) {
                    while (true) {
                        delay(1_000L)
                        val now = System.currentTimeMillis()
                        if (now >= deadlineMs) {
                            timedOut.set(true)
                            cancel(processId)
                            break
                        }
                        val elapsedSec = ((now - startedAtMs) / 1000L).coerceAtLeast(1L)
                        onStatus("${phaseLabel.get()}... ${elapsedSec}s")
                    }
                }
                try {
                    suspend fun executeExtract(useCookies: Boolean): com.yausername.youtubedl_android.YoutubeDLResponse {
                        if (timedOut.get() || System.currentTimeMillis() >= deadlineMs) {
                            timedOut.set(true)
                            cancel(processId)
                            throw IllegalStateException("yt-dlp extraction timed out after ${TOTAL_EXTRACT_DEADLINE_MS / 1000}s")
                        }
                        val request = YoutubeDLRequest(pageUrl).apply {
                            addOption("--no-playlist")
                            addOption("--no-download")
                            addOption("--dump-single-json")
                            addOption("--no-check-formats")
                            addOption("--no-write-subs")
                            addOption("--no-write-auto-subs")
                            addOption("--no-write-thumbnail")
                            addOption("--no-write-comments")
                            addOption("--socket-timeout", "12")
                            if (isYt) {
                                addOption("--extractor-args", "youtube:skip=translated_subs")
                            } else {
                                userAgent?.takeIf { it.isNotBlank() }?.let {
                                    addOption("--user-agent", it)
                                }
                            }
                            if (useCookies && cookieFile != null) {
                                addOption("--cookies", cookieFile.absolutePath)
                            }
                        }
                        return try {
                            YtDlpRuntime.withExecutionGuard {
                                YoutubeDL.getInstance().execute(request, processId, null)
                            }
                        } catch (ce: CancellationException) {
                            cancel(processId)
                            throw ce
                        }
                    }

                    suspend fun runWithAutoRepair(useCookies: Boolean): com.yausername.youtubedl_android.YoutubeDLResponse {
                        return try {
                            executeExtract(useCookies)
                        } catch (e: Exception) {
                            if (timedOut.get()) {
                                throw IllegalStateException("yt-dlp extraction timed out after ${TOTAL_EXTRACT_DEADLINE_MS / 1000}s", e)
                            }
                            val msg = e.message.orEmpty()
                            if ("ZipImportError" in msg || "bad local file header" in msg) {
                                onStatus("Repairing yt-dlp engine...")
                                YtDlpRuntime.repairCorruptedBinary(context)
                                initialized = true
                                executeExtract(useCookies)
                            } else {
                                throw e
                            }
                        }
                    }

                    fun parseResult(
                        rawJson: String,
                        usedCookies: Boolean,
                        infoJsonPath: String? = null,
                    ): Pair<YtDlpVideoInfo, YtDlpExtractionResult> {
                        val rawInfo = json.decodeFromString<YtDlpVideoInfo>(rawJson)
                        val info = if (!rawInfo.formats.isNullOrEmpty() || !rawInfo.url.isNullOrBlank()) {
                            rawInfo
                        } else {
                            rawInfo.entries?.firstOrNull { !it.formats.isNullOrEmpty() || !it.url.isNullOrBlank() }
                                ?: rawInfo
                        }
                        val mapped = mapInfoToCandidates(
                            info = info,
                            pageUrl = pageUrl,
                            fallbackUserAgent = userAgent,
                            fallbackCookie = cookieHeader,
                            usedCookies = usedCookies,
                            infoJsonPath = infoJsonPath,
                        )
                        return info to mapped
                    }

                    fun pickUsefulStderr(stderr: String): String {
                        val lines = stderr.lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() && "ffmpeg-location" !in it }
                            .toList()
                        return (lines.lastOrNull { it.contains("ERROR:", ignoreCase = true) }
                            ?: lines.lastOrNull())
                            ?.take(160)
                            .orEmpty()
                    }

                    fun savePrivateInfoJson(rawJson: String): String? {
                        return runCatching {
                            val dir = File(context.cacheDir, "ytdlp_info")
                            if (!dir.exists()) dir.mkdirs()
                            val file = File.createTempFile("ytdlp_info_", ".json", dir)
                            file.setReadable(false, false)
                            file.setWritable(false, false)
                            file.setReadable(true, true)
                            file.setWritable(true, true)
                            file.writeText(rawJson)
                            file.absolutePath
                        }.getOrNull()
                    }

                    // Try public extraction first on YouTube (much faster, avoids slow cookie-bound JS clients).
                    val publicStartMs = System.currentTimeMillis()
                    var usedCookiesForResult = !isYt && cookieFile != null
                    phaseLabel.set(if (isYt) "Extracting (public)" else "Extracting (with cookies)")
                    onStatus("${phaseLabel.get()}...")
                    var response = runWithAutoRepair(useCookies = usedCookiesForResult)
                    val publicElapsedMs = System.currentTimeMillis() - publicStartMs
                    android.util.Log.d(
                        "YtDlpExtractor",
                        "phase=${if (usedCookiesForResult) "cookies-initial" else "public"} elapsed=${publicElapsedMs}ms exit=${response.exitCode} outBytes=${response.out.length} url=$pageUrl",
                    )
                    if (timedOut.get()) {
                        throw IllegalStateException("yt-dlp extraction timed out after ${TOTAL_EXTRACT_DEADLINE_MS / 1000}s")
                    }
                    var rawJson = response.out.trim()
                    if (rawJson.isEmpty() && ("ZipImportError" in response.err || "bad local file header" in response.err)) {
                        onStatus("Repairing yt-dlp engine...")
                        YtDlpRuntime.repairCorruptedBinary(context)
                        initialized = true
                        response = executeExtract(useCookies = usedCookiesForResult)
                        rawJson = response.out.trim()
                    }

                    var parsed = rawJson.takeIf { it.isNotEmpty() }?.let {
                        runCatching { parseResult(it, usedCookiesForResult) }.getOrNull()
                    }
                    val publicElapsedSec = (publicElapsedMs / 1000L).coerceAtLeast(1L)
                    var cookieElapsedMs = 0L
                    if ((rawJson.isEmpty() || parsed == null || parsed.second.candidates.isEmpty()) &&
                        isYt &&
                        cookieFile != null &&
                        !timedOut.get() &&
                        System.currentTimeMillis() < deadlineMs
                    ) {
                        usedCookiesForResult = true
                        phaseLabel.set("Public failed (${publicElapsedSec}s) — retrying with cookies")
                        onStatus("${phaseLabel.get()}...")
                        val cookieStartMs = System.currentTimeMillis()
                        response = runWithAutoRepair(useCookies = true)
                        cookieElapsedMs = System.currentTimeMillis() - cookieStartMs
                        android.util.Log.d(
                            "YtDlpExtractor",
                            "phase=cookie-retry elapsed=${cookieElapsedMs}ms exit=${response.exitCode} outBytes=${response.out.length} url=$pageUrl",
                        )
                        if (timedOut.get()) {
                            throw IllegalStateException("yt-dlp extraction timed out after ${TOTAL_EXTRACT_DEADLINE_MS / 1000}s")
                        }
                        rawJson = response.out.trim()
                        parsed = rawJson.takeIf { it.isNotEmpty() }?.let {
                            runCatching { parseResult(it, usedCookiesForResult) }.getOrNull()
                        }
                    }

                    val totalElapsedMs = System.currentTimeMillis() - startedAtMs
                    android.util.Log.d(
                        "YtDlpExtractor",
                        "phase=total elapsed=${totalElapsedMs}ms public=${publicElapsedMs}ms cookieRetry=${cookieElapsedMs}ms usedCookies=$usedCookiesForResult",
                    )

                    if (rawJson.isEmpty()) {
                        val err = pickUsefulStderr(response.err)
                        throw IllegalStateException(
                            err.ifBlank { "No downloadable links found by yt-dlp." }
                        )
                    }
                    val savedInfoPath = savePrivateInfoJson(rawJson)
                    val (info, mapped) = if (savedInfoPath != null) {
                        parseResult(rawJson, usedCookiesForResult, infoJsonPath = savedInfoPath)
                    } else {
                        parsed ?: parseResult(rawJson, usedCookiesForResult)
                    }
                    if (mapped.candidates.isEmpty()) {
                        savedInfoPath?.let { runCatching { File(it).delete() } }
                        val formatsCount = info.formats?.size ?: 0
                        val stderrHint = pickUsefulStderr(response.err)
                        val detail = buildString {
                            append("formats=$formatsCount")
                            if (stderrHint.isNotBlank()) append(" | $stderrHint")
                        }
                        throw IllegalStateException("No usable MP4/media links ($detail)")
                    }
                    mapped
                } finally {
                    watchdog.cancel()
                }
            }
        } finally {
            runCatching { cookieFile?.delete() }
        }
    }

    private fun mapInfoToCandidates(
        info: YtDlpVideoInfo,
        pageUrl: String,
        fallbackUserAgent: String?,
        fallbackCookie: String?,
        usedCookies: Boolean = false,
        infoJsonPath: String? = null,
    ): YtDlpExtractionResult {
        val rawTitle = (info.title ?: info.fullTitle)?.trim().orEmpty()
        val title = sanitizeDisplayTitle(rawTitle).ifBlank { "video" }
        val duration = info.duration?.takeIf { it > 0.0 }
        val seenUrls = LinkedHashSet<String>()
        val candidates = mutableListOf<ExtractedGrabberCandidate>()

        val formats = info.formats.orEmpty()
        val audioPool = formats.mapNotNull { format ->
            val directUrl = format.url?.takeIf { HttpUrlUtils.isValidUrl(it) } ?: return@mapNotNull null
            val ext = format.ext?.lowercase(Locale.US).orEmpty()
            if (ext == "mhtml" || ext == "json3" || ext == "vtt" || ext == "srt") return@mapNotNull null
            val protocol = format.protocol?.lowercase(Locale.US).orEmpty()
            if ("m3u8" in protocol || directUrl.lowercase(Locale.US).contains(".m3u8")) return@mapNotNull null
            val hasVideo = format.vcodec != null && !format.vcodec.equals("none", ignoreCase = true)
            val hasAudio = format.acodec != null && !format.acodec.equals("none", ignoreCase = true)
            if (hasVideo || !hasAudio) return@mapNotNull null
            val bitrateScore = (format.abr ?: format.tbr ?: 0.0)
            val sizeBytes = (format.fileSize ?: format.fileSizeApproximate)?.takeIf { it > 0L }
                ?: estimateBytes(format.abr ?: format.tbr, duration)
            AudioCandidate(
                url = directUrl,
                ext = ext.ifBlank { "m4a" },
                acodec = format.acodec?.lowercase(Locale.US).orEmpty(),
                bitrateScore = bitrateScore,
                sizeBytes = sizeBytes,
                headers = buildMergedHeaders(
                    formatHeaders = format.httpHeaders ?: info.httpHeaders,
                    pageUrl = pageUrl,
                    targetUrl = directUrl,
                    fallbackUserAgent = fallbackUserAgent,
                    fallbackCookie = fallbackCookie,
                ),
                formatId = format.formatId?.takeIf { it.isNotBlank() },
            )
        }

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

            val pairedAudio = if (effectiveHasVideo && !effectiveHasAudio && !isStream) {
                pickBestAudioForVideo(
                    videoExt = ext,
                    videoCodec = format.vcodec?.lowercase(Locale.US).orEmpty(),
                    audioPool = audioPool,
                )
            } else {
                null
            }

            val qualityLabel = buildQualityLabel(format, effectiveHasVideo, effectiveHasAudio)
            val videoSizeBytes = (format.fileSize ?: format.fileSizeApproximate)?.takeIf { it > 0L }
                ?: estimateBytes(format.tbr, duration)
            val sizeBytes = when {
                videoSizeBytes != null && pairedAudio?.sizeBytes != null -> videoSizeBytes + pairedAudio.sizeBytes
                else -> videoSizeBytes
            }
            val sizeLabel = sizeBytes?.let(::formatGrabberBytes) ?: "—"

            val needsMkv = pairedAudio != null && !isContainerCompatible(ext, pairedAudio.ext, pairedAudio.acodec)
            val outExt = when {
                isStream -> "mp4"
                needsMkv -> "mkv"
                ext.isNotBlank() -> ext
                !effectiveHasVideo && effectiveHasAudio -> "m4a"
                else -> "mp4"
            }
            val displayExt = when {
                isStream -> "HLS"
                needsMkv -> "MKV"
                ext.isNotBlank() -> ext.uppercase(Locale.US)
                else -> outExt.uppercase(Locale.US)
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
                    pairedAudioUrl = pairedAudio?.url,
                    pairedAudioHeaders = pairedAudio?.headers,
                    pairedAudioExt = pairedAudio?.ext,
                    ytDlpFormatId = format.formatId?.takeIf { it.isNotBlank() },
                    ytDlpAudioFormatId = pairedAudio?.formatId,
                    ytDlpUsedCookies = usedCookies,
                    ytDlpInfoJsonPath = infoJsonPath,
                    vcodec = format.vcodec?.takeIf { !it.equals("none", ignoreCase = true) },
                    acodec = (if (effectiveHasAudio) format.acodec else pairedAudio?.acodec)
                        ?.takeIf { !it.equals("none", ignoreCase = true) },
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
                        ytDlpUsedCookies = usedCookies,
                        ytDlpInfoJsonPath = infoJsonPath,
                        vcodec = info.vcodec?.takeIf { !it.equals("none", ignoreCase = true) },
                        acodec = info.acodec?.takeIf { !it.equals("none", ignoreCase = true) },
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

        val preferredCandidates = candidates.filter { candidate ->
            val item = candidate.item
            val fmt = item.formatLabel?.lowercase(Locale.US).orEmpty()
            when {
                item.isStream -> true
                item.hasVideo -> fmt == "mp4"
                item.hasAudio -> fmt == "m4a" || fmt == "mp4"
                else -> false
            }
        }
        val baseCandidates = if (preferredCandidates.any { it.item.hasVideo }) {
            preferredCandidates
        } else {
            candidates
        }

        // Prefer H.264 (avc1/h264) + AAC (mp4a/aac) MP4 for MX Player HW+ compatibility at equal quality.
        // Note: -c copy remuxing cannot transcode unsupported codecs (e.g. AV1/VP9) into H.264.
        val finalCandidates = baseCandidates.sortedWith(
            compareByDescending<ExtractedGrabberCandidate> { it.item.hasVideo }
                .thenByDescending { it.item.qualityScore }
                .thenByDescending { mxHwPlusCodecRank(it.item) }
                .thenByDescending { it.item.sizeBytes ?: 0L }
        )

        return YtDlpExtractionResult(
            title = title.takeIf { it != "video" || rawTitle.isNotBlank() },
            candidates = finalCandidates,
        )
    }

    private fun mxHwPlusCodecRank(item: GrabberDetectedItem): Int {
        val v = item.vcodec?.lowercase(Locale.US).orEmpty()
        val a = item.acodec?.lowercase(Locale.US).orEmpty()
        val fmt = item.formatLabel?.lowercase(Locale.US).orEmpty()
        val isH264 = v.startsWith("avc") || v.startsWith("h264")
        val isAac = a.startsWith("mp4a") || a.startsWith("aac")
        return when {
            fmt == "mp4" && isH264 && isAac -> 4
            fmt == "mp4" && isH264 -> 3
            fmt == "mp4" && isAac -> 2
            fmt == "mp4" -> 1
            else -> 0
        }
    }

    private fun pickBestAudioForVideo(
        videoExt: String,
        videoCodec: String,
        audioPool: List<AudioCandidate>,
    ): AudioCandidate? {
        if (audioPool.isEmpty()) return null
        val isMp4Family = videoExt == "mp4" || videoExt == "m4v" ||
            videoCodec.startsWith("avc") || videoCodec.startsWith("hvc") ||
            videoCodec.startsWith("hev") || videoCodec.startsWith("mp4v") ||
            videoCodec.startsWith("av01")
        val isWebmFamily = videoExt == "webm" || videoCodec.startsWith("vp8") || videoCodec.startsWith("vp9")

        val preferred = when {
            isMp4Family -> {
                val aacOnly = audioPool.filter {
                    it.acodec.startsWith("mp4a") || it.acodec.startsWith("aac")
                }
                if (aacOnly.isNotEmpty()) {
                    aacOnly
                } else {
                    audioPool.filter { it.ext == "m4a" || it.ext == "aac" }
                }
            }
            isWebmFamily -> audioPool.filter {
                it.ext == "webm" || it.ext == "opus" || it.acodec.startsWith("opus") || it.acodec.startsWith("vorbis")
            }
            else -> emptyList()
        }
        return (if (preferred.isNotEmpty()) preferred else audioPool)
            .maxByOrNull { it.bitrateScore }
    }

    private fun isContainerCompatible(videoExt: String, audioExt: String, audioCodec: String): Boolean {
        return when (videoExt) {
            "mp4", "m4v" -> audioExt == "m4a" || audioExt == "aac" || audioCodec.startsWith("mp4a")
            "webm" -> audioExt == "webm" || audioExt == "opus" || audioCodec.startsWith("opus") || audioCodec.startsWith("vorbis")
            else -> false
        }
    }

    private data class AudioCandidate(
        val url: String,
        val ext: String,
        val acodec: String,
        val bitrateScore: Double,
        val sizeBytes: Long?,
        val headers: Map<String, String>,
        val formatId: String? = null,
    )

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
            if (k.isNotBlank() && v.isNotBlank() && !k.equals("Range", ignoreCase = true)) {
                headers[k] = v
            }
        }
        if (headers.keys.none { it.equals("Referer", ignoreCase = true) }) {
            headers["Referer"] = pageUrl
        }
        if (!isYouTubeUrl(pageUrl) && !fallbackUserAgent.isNullOrBlank() && headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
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

    private fun isYouTubeUrl(url: String): Boolean {
        val host = runCatching { URL(url).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")
        return host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtu.be" ||
            host.endsWith(".youtu.be")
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

    companion object {
        private const val TOTAL_EXTRACT_DEADLINE_MS = 75_000L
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
    val vcodec: String? = null,
    val acodec: String? = null,
    @SerialName("filesize") val fileSize: Long? = null,
    @SerialName("filesize_approx") val fileSizeApproximate: Long? = null,
    @SerialName("http_headers") val httpHeaders: Map<String, String>? = null,
    val formats: List<YtDlpFormat>? = null,
    val entries: List<YtDlpVideoInfo>? = null,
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
