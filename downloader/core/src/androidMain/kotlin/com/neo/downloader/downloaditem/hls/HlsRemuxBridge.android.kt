package com.neo.downloader.downloaditem.hls

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode

internal actual object HlsRemuxBridge {
    actual fun remuxToMp4(inputPath: String, outputPath: String, timeoutMinutes: Long): Boolean {
        val timeoutSeconds = (timeoutMinutes.coerceAtLeast(1L) * 60L).toString()
        val args = arrayOf(
            "-timelimit", timeoutSeconds,
            "-y",
            "-fflags", "+genpts",
            "-avoid_negative_ts", "make_zero",
            "-i", inputPath,
            "-map", "0:v:0?",
            "-map", "0:a:0?",
            "-map", "0:s:0?",
            "-dn",
            "-c", "copy",
            "-movflags", "+faststart",
            outputPath,
        )
        val session = FFmpegKit.executeWithArguments(args)
        return ReturnCode.isSuccess(session.returnCode)
    }

    actual fun mergeVideoAndAudio(
        videoPath: String,
        audioPath: String,
        outputPath: String,
        isMp4Output: Boolean,
        timeoutMinutes: Long,
    ): Boolean {
        val timeoutSeconds = (timeoutMinutes.coerceAtLeast(1L) * 60L).toString()
        val args = buildList {
            add("-timelimit")
            add(timeoutSeconds)
            add("-y")
            add("-i")
            add(videoPath)
            add("-i")
            add(audioPath)
            add("-map")
            add("0:v:0")
            add("-map")
            add("1:a:0")
            add("-c")
            add("copy")
            if (isMp4Output) {
                add("-movflags")
                add("+faststart")
            }
            add(outputPath)
        }.toTypedArray()
        val session = FFmpegKit.executeWithArguments(args)
        return ReturnCode.isSuccess(session.returnCode)
    }
}
