package buildlogic

import java.io.File
import java.security.MessageDigest

// I should move these classes/objects somewhere organized
object HashUtils {
    private fun ByteArray.toHexString(): String = joinToString("", transform = { "%02x".format(it) })

    private fun digest(file: File, algorithm: String): String {
        val md = MessageDigest.getInstance(algorithm)
        file.inputStream().use { stream ->
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().toHexString()
    }

    fun sha256(file: File): String = digest(file, "SHA-256")

    fun md5(file: File): String = digest(file, "MD5")
}