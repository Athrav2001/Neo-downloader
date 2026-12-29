package com.neo.downloader

import com.neo.downloader.destination.IncompleteFileUtil
import com.neo.downloader.part.PartSplitSupport
import com.neo.downloader.part.RangedPart
import com.neo.downloader.utils.splitToRange
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CoreMathTest {
    @Test
    fun splitToRangeIsContiguousAndCoversExactSize() {
        val ranges = splitToRange(size = 100L, minPartSize = 10L, maxPartCount = 3L)
        assertEquals(3, ranges.size)
        assertEquals(0L, ranges.first().first)
        assertEquals(99L, ranges.last().last)
        for (i in 0 until ranges.lastIndex) {
            assertEquals(ranges[i].last + 1L, ranges[i + 1].first)
        }
        assertEquals(100L, ranges.sumOf { it.last - it.first + 1L })
    }

    @Test
    fun partSplitSupportSplitsWithoutGapsOrOverlap() {
        val originalEnd = PartSplitSupport.SAFE_ZONE_SIZE * 4L
        val part = RangedPart(from = 0L, to = originalEnd, current = 0L)
        val splitter = PartSplitSupport(part)
        val newPart = splitter.splitPart()
        assertNotNull(newPart)
        assertEquals(part.to!! + 1L, newPart.from)
        assertEquals(originalEnd, newPart.to)
    }

    @Test
    fun incompleteFileUtilRespectsUtf8ByteLimit() {
        val dir = File("/tmp/neo_test_dir")
        val longUtf8Name = "🎬".repeat(100) + ".mp4"
        val result = IncompleteFileUtil.addIncompleteIndicator(dir.resolve(longUtf8Name), id = 42L)
        assertTrue(result.name.endsWith(".dl-42.ndm.part"))
        assertTrue(result.name.toByteArray(Charsets.UTF_8).size <= 255)
    }
}
