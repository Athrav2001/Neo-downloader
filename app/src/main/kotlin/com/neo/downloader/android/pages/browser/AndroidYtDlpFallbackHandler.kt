package com.neo.downloader.android.pages.browser

import android.content.Context
import com.neo.downloader.downloaditem.http.YtDlpFallbackHandler
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Shared yt-dlp runtime initializer & 24h auto-updater (STABLE channel).
 * Guarantees init and update are serialized across both link extraction and fallback downloads.
 */
object YtDlpRuntime {
    private const val PREFS_NAME = "ndm_ytdlp_runtime"
    private const val KEY_LAST_UPDATE_MS = "last_update_ms"
    private const val UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private val mutex = Mutex()
    private val activeExecutions = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile
    private var initialized = false

    @Volatile
    private var updateCheckedThisSession = false

    suspend fun prewarm(context: Context): Unit = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        runCatching { ensureUpdatedIfDue(context) }
    }

    suspend fun ensureInitialized(context: Context): Unit = withContext(Dispatchers.IO) {
        if (initialized) return@withContext
        mutex.withLock {
            if (initialized) return@withLock
            YoutubeDL.getInstance().init(context.applicationContext)
            initialized = true
        }
    }

    suspend fun <T> withExecutionGuard(block: suspend () -> T): T {
        // Wait only if init/update/repair currently holds the mutex, never block parallel execute() calls.
        mutex.withLock {
            activeExecutions.incrementAndGet()
        }
        return try {
            block()
        } finally {
            activeExecutions.decrementAndGet()
        }
    }

    suspend fun ensureUpdatedIfDue(
        context: Context,
        force: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        val appContext = context.applicationContext
        mutex.withLock {
            if (activeExecutions.get() > 0) return@withLock false
            if (!force && updateCheckedThisSession) return@withLock false
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastUpdate = prefs.getLong(KEY_LAST_UPDATE_MS, 0L)
            if (!force && lastUpdate > 0L && (now - lastUpdate) < UPDATE_INTERVAL_MS) {
                updateCheckedThisSession = true
                return@withLock false
            }
            updateCheckedThisSession = true
            val status = runCatching {
                YoutubeDL.getInstance().updateYoutubeDL(appContext, YoutubeDL.UpdateChannel.STABLE)
            }.getOrNull()
            if (status != null) {
                prefs.edit().putLong(KEY_LAST_UPDATE_MS, now).apply()
                return@withLock status == YoutubeDL.UpdateStatus.DONE
            }
            return@withLock false
        }
    }

    suspend fun repairCorruptedBinary(context: Context): Unit = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        mutex.withLock {
            runCatching {
                val ytDlpDir = File(appContext.noBackupFilesDir, "youtubedl-android/yt-dlp")
                if (ytDlpDir.exists()) {
                    ytDlpDir.deleteRecursively()
                }
            }
            runCatching {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_LAST_UPDATE_MS)
                    .apply()
            }
            initialized = false
            updateCheckedThisSession = false
            YoutubeDL.getInstance().init(appContext)
            initialized = true
        }
    }
}

/**
 * Shared owner-only Netscape cookie file writer for both yt-dlp extraction and downloads.
 * Normalizes YouTube hosts to `.youtube.com` / `TRUE` so cookies work across subdomains.
 */
object YtDlpCookieHelper {
    fun writeTempCookieFile(
        context: Context,
        pageUrl: String,
        cookieHeader: String?,
    ): File? {
        if (cookieHeader.isNullOrBlank()) return null
        return runCatching {
            val parsed = java.net.URL(pageUrl)
            val rawHost = parsed.host?.takeIf { it.isNotBlank() }?.lowercase(Locale.US) ?: return@runCatching null
            val secure = parsed.protocol.equals("https", ignoreCase = true)
            val isYouTube = rawHost == "youtube.com" ||
                rawHost.endsWith(".youtube.com") ||
                rawHost == "youtu.be" ||
                rawHost.endsWith(".youtu.be")
            val domain = when {
                isYouTube -> ".youtube.com"
                else -> rawHost
            }
            val includeSubdomains = if (domain.startsWith(".")) "TRUE" else "FALSE"

            val file = File.createTempFile("ytdlp_cookies_", ".txt", context.cacheDir)
            file.setReadable(false, false)
            file.setWritable(false, false)
            file.setReadable(true, true)
            file.setWritable(true, true)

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

/**
 * Android fallback download handler used by HttpDownloadJob when Neo's direct HTTP engine
 * hits YouTube/CDN 403 cutoffs or persistent stalls. Never bundles :ffmpeg — Neo merges
 * video and audio locally via the already-bundled FFmpegKit.
 */
class AndroidYtDlpFallbackHandler(
    private val context: Context,
) : YtDlpFallbackHandler {

    override suspend fun downloadToFile(
        pageUrl: String,
        formatId: String?,
        outputFile: File,
        userAgent: String?,
        processId: String,
        headers: Map<String, String>?,
        preferCookies: Boolean,
        infoJsonPath: String?,
        onProgress: (percent: Float) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        YtDlpRuntime.ensureInitialized(context)
        outputFile.parentFile?.mkdirs()

        val isYt = isYouTubeUrl(pageUrl)
        val infoJsonFile = infoJsonPath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.exists() && it.isFile && it.length() > 0L }
        val cookieHeaderFromMap = headers
            ?.entries
            ?.firstOrNull { it.key.equals("Cookie", ignoreCase = true) }
            ?.value
        val webViewCookies = runCatching {
            android.webkit.CookieManager.getInstance().getCookie(pageUrl)
        }.getOrNull()
        val effectiveCookieHeader = webViewCookies?.takeIf { it.isNotBlank() }
            ?: cookieHeaderFromMap?.takeIf { it.isNotBlank() }
        val cookieFile = YtDlpCookieHelper.writeTempCookieFile(
            context = context,
            pageUrl = pageUrl,
            cookieHeader = effectiveCookieHeader,
        )

        fun buildRequest(
            useCookies: Boolean,
            useInfoJson: Boolean,
        ): YoutubeDLRequest {
            val request = if (useInfoJson && infoJsonFile != null) {
                YoutubeDLRequest(emptyList())
            } else {
                YoutubeDLRequest(pageUrl)
            }
            return request.apply {
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--newline")
                addOption("--continue")
                addOption("--no-mtime")
                addOption("--retries", "3")
                addOption("--fragment-retries", "3")
                addOption("--socket-timeout", "15")
                addOption("--http-chunk-size", "10M")
                if (useInfoJson && infoJsonFile != null) {
                    addOption("--load-info-json", infoJsonFile.absolutePath)
                }
                if (!formatId.isNullOrBlank()) {
                    addOption("-f", formatId)
                }
                if (isYt) {
                    addOption("--extractor-args", "youtube:skip=translated_subs")
                } else {
                    if (!userAgent.isNullOrBlank()) {
                        addOption("--user-agent", userAgent)
                    }
                    headers?.forEach { (key, value) ->
                        val lower = key.lowercase(Locale.US)
                        if (lower != "host" &&
                            lower != "range" &&
                            lower != "cookie" &&
                            lower != "content-length" &&
                            key.none { it == '\r' || it == '\n' } &&
                            value.none { it == '\r' || it == '\n' }
                        ) {
                            addOption("--add-header", "$key:$value")
                        }
                    }
                }
                if (useCookies && cookieFile != null) {
                    addOption("--cookies", cookieFile.absolutePath)
                }
                addOption("-o", outputFile.absolutePath)
            }
        }

        suspend fun executeOnce(
            useCookies: Boolean,
            useInfoJson: Boolean,
        ): com.yausername.youtubedl_android.YoutubeDLResponse {
            val request = buildRequest(useCookies = useCookies, useInfoJson = useInfoJson)
            val startedAt = System.currentTimeMillis()
            val lastActivityMs = java.util.concurrent.atomic.AtomicLong(startedAt)
            val timedOutReason = java.util.concurrent.atomic.AtomicReference<String?>(null)
            return coroutineScope {
                val watchdog = launch(Dispatchers.IO) {
                    while (true) {
                        delay(WATCHDOG_POLL_MS)
                        val now = System.currentTimeMillis()
                        val idleMs = now - lastActivityMs.get()
                        val totalMs = now - startedAt
                        if (idleMs >= STALL_TIMEOUT_MS) {
                            timedOutReason.set("yt-dlp stalled (no progress for ${STALL_TIMEOUT_MS / 1000}s)")
                            cancel(processId)
                            break
                        }
                        if (totalMs >= OVERALL_TIMEOUT_MS) {
                            timedOutReason.set("yt-dlp timed out after ${OVERALL_TIMEOUT_MS / 60_000} minutes")
                            cancel(processId)
                            break
                        }
                    }
                }
                try {
                    val result = YtDlpRuntime.withExecutionGuard {
                        YoutubeDL.getInstance().execute(request, processId) { progress, _, _ ->
                            lastActivityMs.set(System.currentTimeMillis())
                            if (progress >= 0f && progress <= 100f) {
                                onProgress(progress)
                            }
                        }
                    }
                    timedOutReason.get()?.let { throw IllegalStateException(it) }
                    result
                } catch (ce: CancellationException) {
                    cancel(processId)
                    throw ce
                } catch (e: Exception) {
                    timedOutReason.get()?.let { throw IllegalStateException(it, e) }
                    throw e
                } finally {
                    watchdog.cancel()
                }
            }
        }

        fun pickErrorLine(response: com.yausername.youtubedl_android.YoutubeDLResponse): String {
            return response.err
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && "ffmpeg-location" !in it }
                .lastOrNull()
                .orEmpty()
                .ifBlank {
                    response.out
                        .lineSequence()
                        .map { it.trim() }
                        .lastOrNull { it.isNotEmpty() }
                        .orEmpty()
                }
        }

        fun isHttp403Failure(text: String): Boolean {
            return "HTTP Error 403" in text ||
                "403: Forbidden" in text ||
                "403 Forbidden" in text
        }

        try {
            var usedInfoJson = infoJsonFile != null
            var usedCookies = preferCookies && cookieFile != null
            var retriedFresh = false
            val attemptStartMs = System.currentTimeMillis()
            var response: com.yausername.youtubedl_android.YoutubeDLResponse? = try {
                executeOnce(useCookies = usedCookies, useInfoJson = usedInfoJson)
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                when {
                    "ZipImportError" in msg || "bad local file header" in msg -> {
                        YtDlpRuntime.repairCorruptedBinary(context)
                        executeOnce(useCookies = usedCookies, useInfoJson = usedInfoJson)
                    }
                    isHttp403Failure(msg) && (usedInfoJson || (!usedCookies && cookieFile != null)) -> {
                        retriedFresh = true
                        val retryCookies = cookieFile != null
                        val retryStartMs = System.currentTimeMillis()
                        val retryPhase = if (usedInfoJson) "fresh-retry-403-thrown" else "cookie-retry-403-thrown"
                        usedInfoJson = false
                        usedCookies = retryCookies
                        try {
                            val retryRes = executeOnce(useCookies = retryCookies, useInfoJson = false)
                            android.util.Log.d(
                                "YtDlpDownload",
                                "phase=$retryPhase elapsed=${System.currentTimeMillis() - retryStartMs}ms usedCookies=$retryCookies exit=${retryRes.exitCode} format=${formatId.orEmpty()}",
                            )
                            retryRes
                        } catch (retryErr: Exception) {
                            val retryMsg = retryErr.message.orEmpty()
                            throw IllegalStateException(
                                if (isHttp403Failure(retryMsg)) {
                                    "HTTP 403 after retry: $retryMsg"
                                } else {
                                    retryMsg.ifBlank { "yt-dlp download failed after 403 retry" }
                                },
                                retryErr,
                            )
                        }
                    }
                    else -> throw e
                }
            }
            var finalResponse = checkNotNull(response)
            if (finalResponse.exitCode != 0 &&
                ("ZipImportError" in finalResponse.err || "bad local file header" in finalResponse.err)
            ) {
                YtDlpRuntime.repairCorruptedBinary(context)
                finalResponse = executeOnce(useCookies = usedCookies, useInfoJson = usedInfoJson)
            }
            android.util.Log.d(
                "YtDlpDownload",
                "phase=primary elapsed=${System.currentTimeMillis() - attemptStartMs}ms usedInfoJson=$usedInfoJson usedCookies=$usedCookies exit=${finalResponse.exitCode} format=${formatId.orEmpty()}",
            )

            // If cached info JSON expired or returned HTTP 403, do ONE fresh extraction retry with cookie context.
            if (!retriedFresh &&
                finalResponse.exitCode != 0 &&
                usedInfoJson &&
                isHttp403Failure("${finalResponse.err}\n${finalResponse.out}")
            ) {
                retriedFresh = true
                usedInfoJson = false
                usedCookies = preferCookies && cookieFile != null || cookieFile != null
                val retryStartMs = System.currentTimeMillis()
                finalResponse = executeOnce(useCookies = usedCookies, useInfoJson = false)
                android.util.Log.d(
                    "YtDlpDownload",
                    "phase=fresh-retry-403 elapsed=${System.currentTimeMillis() - retryStartMs}ms usedCookies=$usedCookies exit=${finalResponse.exitCode} format=${formatId.orEmpty()}",
                )
            } else if (!retriedFresh &&
                finalResponse.exitCode != 0 &&
                !usedCookies &&
                cookieFile != null &&
                isHttp403Failure("${finalResponse.err}\n${finalResponse.out}")
            ) {
                // Exactly ONE controlled cookie-backed retry on HTTP 403 if the first attempt was cookie-less.
                retriedFresh = true
                usedCookies = true
                val retryStartMs = System.currentTimeMillis()
                finalResponse = executeOnce(useCookies = true, useInfoJson = false)
                android.util.Log.d(
                    "YtDlpDownload",
                    "phase=cookie-retry-403 elapsed=${System.currentTimeMillis() - retryStartMs}ms exit=${finalResponse.exitCode} format=${formatId.orEmpty()}",
                )
            }

            if (finalResponse.exitCode != 0) {
                val errLine = pickErrorLine(finalResponse)
                val prefix = if (retriedFresh && isHttp403Failure("${finalResponse.err}\n${finalResponse.out}")) {
                    "HTTP 403 after retry: "
                } else {
                    ""
                }
                throw IllegalStateException(
                    (prefix + errLine).ifBlank {
                        "yt-dlp download failed (exit code ${finalResponse.exitCode})"
                    }
                )
            }
            if (!outputFile.exists() || outputFile.length() <= 0L) {
                throw IllegalStateException("yt-dlp finished but output file is missing or empty")
            }
        } finally {
            runCatching { cookieFile?.delete() }
        }
    }

    override fun cancel(processId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }
    }

    private fun isYouTubeUrl(url: String): Boolean {
        val host = runCatching { java.net.URL(url).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")
        return host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtu.be" ||
            host.endsWith(".youtu.be")
    }

    companion object {
        private const val WATCHDOG_POLL_MS = 5_000L
        private const val STALL_TIMEOUT_MS = 45_000L
        private const val OVERALL_TIMEOUT_MS = 20L * 60L * 1000L
    }
}
