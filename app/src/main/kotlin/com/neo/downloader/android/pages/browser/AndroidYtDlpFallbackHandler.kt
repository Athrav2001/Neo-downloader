package com.neo.downloader.android.pages.browser

import android.content.Context
import com.neo.downloader.downloaditem.http.YtDlpFallbackHandler
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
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
        onProgress: (percent: Float) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        YtDlpRuntime.ensureInitialized(context)
        // Best-effort update before downloading so outdated 2025 extractors don't 403 on YouTube.
        runCatching { YtDlpRuntime.ensureUpdatedIfDue(context) }

        outputFile.parentFile?.mkdirs()
        val request = YoutubeDLRequest(pageUrl).apply {
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--newline")
            addOption("--continue")
            addOption("--no-mtime")
            addOption("--retries", "3")
            addOption("--fragment-retries", "3")
            addOption("--socket-timeout", "15")
            addOption("--http-chunk-size", "10M")
            if (!formatId.isNullOrBlank()) {
                addOption("-f", formatId)
            }
            if (!isYouTubeUrl(pageUrl) && !userAgent.isNullOrBlank()) {
                addOption("--user-agent", userAgent)
            }
            addOption("-o", outputFile.absolutePath)
        }

        suspend fun executeOnce(): com.yausername.youtubedl_android.YoutubeDLResponse {
            return YtDlpRuntime.withExecutionGuard {
                YoutubeDL.getInstance().execute(request, processId) { progress, _, _ ->
                    if (progress >= 0f && progress <= 100f) {
                        onProgress(progress)
                    }
                }
            }
        }

        var response = try {
            executeOnce()
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if ("ZipImportError" in msg || "bad local file header" in msg) {
                YtDlpRuntime.repairCorruptedBinary(context)
                executeOnce()
            } else {
                throw e
            }
        }
        if (response.exitCode != 0 &&
            ("ZipImportError" in response.err || "bad local file header" in response.err)
        ) {
            YtDlpRuntime.repairCorruptedBinary(context)
            response = executeOnce()
        }
        if (response.exitCode != 0) {
            val errLine = response.err
                .lineSequence()
                .map { it.trim() }
                .lastOrNull { it.isNotEmpty() }
                .orEmpty()
                .ifBlank {
                    response.out
                        .lineSequence()
                        .map { it.trim() }
                        .lastOrNull { it.isNotEmpty() }
                        .orEmpty()
                }
            throw IllegalStateException(
                errLine.ifBlank { "yt-dlp download failed (exit code ${response.exitCode})" }
            )
        }
        if (!outputFile.exists() || outputFile.length() <= 0L) {
            throw IllegalStateException("yt-dlp finished but output file is missing or empty")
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
}
