package com.neo.downloader.updateapplier

import com.neo.downloader.updatechecker.UpdateSource
import java.io.File

interface UpdatePreparer {
    interface PreparedUpdate {
        fun isValid(): Boolean
    }

    suspend fun prepareUpdate(source: UpdateSource): PreparedUpdate
    suspend fun disposeUpdate(updateSource: UpdateSource)
    suspend fun disposeAllUpdates()
    fun accept(updateSource: UpdateSource): Boolean
}

abstract class UpdateDownloader : UpdatePreparer {
    data class PreparedUpdateFile(
        val file: File,
        val expectedSha256: String? = null,
    ) : UpdatePreparer.PreparedUpdate {
        override fun isValid(): Boolean {
            if (!file.exists() || !file.isFile || file.length() <= 0L) {
                return false
            }
            val expected = expectedSha256?.trim()?.takeIf { it.isNotEmpty() } ?: return true
            val actual = computeSha256(file) ?: return false
            return actual.equals(expected, ignoreCase = true)
        }

        private fun computeSha256(target: File): String? {
            return runCatching {
                val md = java.security.MessageDigest.getInstance("SHA-256")
                target.inputStream().use { stream ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read == -1) break
                        md.update(buffer, 0, read)
                    }
                }
                md.digest().joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }
    }

    override fun accept(updateSource: UpdateSource): Boolean {
        return updateSource is UpdateSource.DirectDownloadLink
    }

    override suspend fun prepareUpdate(source: UpdateSource): UpdatePreparer.PreparedUpdate {
        val directSource = source as UpdateSource.DirectDownloadLink
        return PreparedUpdateFile(
            file = downloadUpdateFile(directSource),
            expectedSha256 = directSource.hash,
        )
    }

    override suspend fun disposeUpdate(updateSource: UpdateSource) {
        removeUpdateFiles(updateSource as UpdateSource.DirectDownloadLink)
    }

    override suspend fun disposeAllUpdates() {
        return removeAllUpdateFiles()
    }


    abstract suspend fun downloadUpdateFile(updateDirectDownloadLink: UpdateSource.DirectDownloadLink): File
    abstract suspend fun removeUpdateFiles(updateDirectDownloadLink: UpdateSource.DirectDownloadLink)
    abstract suspend fun removeAllUpdateFiles()
}
