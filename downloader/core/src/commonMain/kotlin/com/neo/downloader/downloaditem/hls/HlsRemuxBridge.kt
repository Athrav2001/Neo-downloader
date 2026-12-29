package com.neo.downloader.downloaditem.hls

internal expect object HlsRemuxBridge {
    fun remuxToMp4(inputPath: String, outputPath: String, timeoutMinutes: Long): Boolean
    fun mergeVideoAndAudio(
        videoPath: String,
        audioPath: String,
        outputPath: String,
        isMp4Output: Boolean,
        timeoutMinutes: Long,
    ): Boolean
}

