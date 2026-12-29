package com.neo.downloader.destination

import ir.neo.util.platform.Platform
import ir.neo.util.platform.isWindows
import java.io.File

object IncompleteFileUtil {
    private const val SYSTEM_MAXIMUM_FILE_LENGTH = 255
    private const val SYSTEM_MAXIMUM_FULL_PATH_LENGTH = 259
    private fun createExtension(id: Long): String {
        return ".dl-$id.ndm.part"
    }

    fun addIncompleteIndicator(file: File, id: Long): File {
        val ext = createExtension(id)
        if (!file.name.endsWith(ext)) {
            // if the file name is too long, we need to trim it
            // so that the full path length does not exceed the system limit
            // this is a workaround for Windows systems which have a maximum path length of 260 characters
            // see https://learn.microsoft.com/en-us/windows/win32/fileio/naming-a-file#maximum-path-length-limitation
            val trimmedFileName = if (Platform.isWindows()) {
                val parent = requireNotNull(file.parentFile) {
                    "File has no parent directory: ${file.absolutePath}"
                }
                // this + 1 is to account for last slash in the path
                val parentPathLength = parent.path.length + 1
                file.name.take(
                    (SYSTEM_MAXIMUM_FULL_PATH_LENGTH - (parentPathLength + ext.length))
                        // maybe the remaining length is negative which means the file name is too long even after trim!
                        // we hope that filesystem will allow us to create such a file otherwise we will crash!
                        // in that case the user must reduce the path length and try again
                        .coerceAtLeast(0)
                )
            } else {
                // Linux/Android NAME_MAX limit is 255 UTF-8 bytes
                truncateToUtf8Bytes(file.name, (SYSTEM_MAXIMUM_FILE_LENGTH - ext.toByteArray(Charsets.UTF_8).size).coerceAtLeast(0))
            }
            val parent = requireNotNull(file.parentFile) {
                "File has no parent directory: ${file.absolutePath}"
            }
            return parent.resolve(trimmedFileName + ext)
        }
        return file
    }

    private fun truncateToUtf8Bytes(text: String, maxBytes: Int): String {
        if (maxBytes <= 0) return ""
        val sb = StringBuilder()
        var usedBytes = 0
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            val charCount = Character.charCount(codePoint)
            val cpBytes = when {
                codePoint <= 0x7F -> 1
                codePoint <= 0x7FF -> 2
                codePoint <= 0xFFFF -> 3
                else -> 4
            }
            if (usedBytes + cpBytes > maxBytes) break
            sb.appendCodePoint(codePoint)
            usedBytes += cpBytes
            index += charCount
        }
        return sb.toString()
    }
}
