package com.neo.downloader.downloaditem.http

import java.io.File

interface YtDlpFallbackHandler {
    suspend fun downloadToFile(
        pageUrl: String,
        formatId: String?,
        outputFile: File,
        userAgent: String?,
        processId: String,
        onProgress: (percent: Float) -> Unit,
    )

    fun cancel(processId: String)
}

object YtDlpFallbackBridge {
    @Volatile
    var handler: YtDlpFallbackHandler? = null
}
