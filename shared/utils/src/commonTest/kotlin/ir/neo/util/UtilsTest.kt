package ir.neo.util

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UtilsTest {
    @Test
    fun filenameDecoderPreservesPlusAndDecodesUtf8() {
        assertEquals("hello+world.mp4", FilenameDecoder.decode("hello+world.mp4"))
        assertEquals("hello world.mp4", FilenameDecoder.decode("hello%20world.mp4"))
        assertEquals("café.txt", FilenameDecoder.decode("caf%C3%A9.txt"))
    }

    @Test
    fun filenameDecoderRejectsSignedAndIncompleteHex() {
        assertFailsWith<IllegalArgumentException> { FilenameDecoder.decode("%-1") }
        assertFailsWith<IllegalArgumentException> { FilenameDecoder.decode("%+A") }
        assertFailsWith<IllegalArgumentException> { FilenameDecoder.decode("abc%2") }
    }

    @Test
    fun wildcardMatchWorksCaseInsensitivelyWithoutBacktracking() {
        assertTrue(wildcardMatch("*.mp4", "video.MP4"))
        assertTrue(wildcardMatch("ex*le.com", "sub.Example.COM"))
        assertFalse(wildcardMatch("foo*bar", "foobaz_missing_end"))
        assertTrue(wildcardMatch("a*b*c*d", "a---b---c---d"))
        assertFalse(wildcardMatch("a*a*a*a*a*a*b", "a".repeat(200)))
    }

    @Test
    fun tryAtomicMoveReplacesTargetAndDeletesSource() {
        val dir = Files.createTempDirectory("neo_move_test").toFile()
        try {
            val src = dir.resolve("src.tmp").apply { writeText("new-content") }
            val dst = dir.resolve("dst.bin").apply { writeText("old-content") }
            src.tryAtomicMove(dst)
            assertFalse(src.exists())
            assertEquals("new-content", dst.readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
