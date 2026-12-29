package com.neo.downloader.android.pages.browser

import java.util.Locale
import kotlin.math.roundToLong

enum class GrabberMediaKind {
    VIDEO,
    AUDIO,
    STREAM,
    FILE,
}

enum class GrabberItemSource {
    SNIFFED,
    YTDLP,
}

enum class GrabberFilter(val label: String) {
    ALL("All"),
    VIDEO("Video"),
    AUDIO("Audio"),
    STREAM("Streams"),
    FILE("Files"),
}

enum class GrabberSort(val label: String) {
    BEST_QUALITY("Best Quality"),
    LARGEST_SIZE("Largest Size"),
    NAME("Name A–Z"),
    SOURCE("yt-dlp First"),
}

data class YtDlpExtractState(
    val isLoading: Boolean = false,
    val statusText: String? = null,
    val error: String? = null,
    val extractedTitle: String? = null,
    val lastUrl: String? = null,
    val extractedCount: Int = 0,
)

data class ExtractedGrabberCandidate(
    val item: GrabberDetectedItem,
    val headers: Map<String, String>,
    val pageUrl: String,
)

data class GrabberGroup(
    val key: String,
    val title: String,
    val primaryKind: GrabberMediaKind,
    val source: GrabberItemSource,
    val items: List<GrabberDetectedItem>,
    val topQualityScore: Int,
    val maxSizeBytes: Long,
)

private val QUALITY_RESOLUTION_REGEX = Regex("""(?i)\b(4k|2160p|1440p|1080p|720p|480p|360p|240p|144p)\b""")
private val QUALITY_HEIGHT_REGEX = Regex("""(?i)(\d{3,4})p""")
private val QUALITY_BITRATE_REGEX = Regex("""(?i)(\d+)\s*kbps""")
private val PARSE_SIZE_REGEX = Regex("""(?i)(\d+(?:\.\d+)?)\s*(b|kb|mb|gb|tb)""")

private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "wmv", "webm", "flv", "3gp", "ts")
private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "wav", "flac", "aac", "ogg", "opus")

fun extractUrlExtension(url: String): String {
    val noQuery = url.substringBefore('#').substringBefore('?')
    val fileName = noQuery.substringAfterLast('/', "")
    return fileName.substringAfterLast('.', "").lowercase(Locale.US)
}

fun classifyGrabberMediaKind(
    url: String,
    ext: String = extractUrlExtension(url),
    isStream: Boolean = false,
    hasVideo: Boolean = true,
    hasAudio: Boolean = true,
): GrabberMediaKind {
    if (isStream || ext == "m3u8" || url.lowercase(Locale.US).contains(".m3u8")) {
        return GrabberMediaKind.STREAM
    }
    if (!hasVideo && hasAudio) {
        return GrabberMediaKind.AUDIO
    }
    if (ext in AUDIO_EXTENSIONS) {
        return GrabberMediaKind.AUDIO
    }
    if (hasVideo && ext in VIDEO_EXTENSIONS) {
        return GrabberMediaKind.VIDEO
    }
    if (hasVideo && !hasAudio) {
        return GrabberMediaKind.VIDEO
    }
    return GrabberMediaKind.FILE
}

fun parseGrabberQualityScore(quality: String): Int {
    val trimmed = quality.trim().lowercase(Locale.US)
    if (trimmed.isBlank() || trimmed == "unknown" || trimmed == "—") return 0
    if ("4k" in trimmed || "2160p" in trimmed) return 2160
    QUALITY_HEIGHT_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
        return it
    }
    QUALITY_BITRATE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
        return it
    }
    return 0
}

fun parseGrabberSizeBytes(sizeLabel: String): Long? {
    val match = PARSE_SIZE_REGEX.find(sizeLabel.trim()) ?: return null
    val num = match.groupValues[1].toDoubleOrNull() ?: return null
    val multiplier = when (match.groupValues[2].lowercase(Locale.US)) {
        "tb" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
        "gb" -> 1024.0 * 1024.0 * 1024.0
        "mb" -> 1024.0 * 1024.0
        "kb" -> 1024.0
        else -> 1.0
    }
    return (num * multiplier).roundToLong().takeIf { it > 0L }
}

fun formatGrabberBytes(bytes: Long): String {
    val value = bytes.toDouble()
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        value >= gb -> String.format(Locale.US, "%.2f GB", value / gb)
        value >= mb -> String.format(Locale.US, "%.1f MB", value / mb)
        value >= kb -> String.format(Locale.US, "%.0f KB", value / kb)
        else -> "$bytes B"
    }
}

fun formatGrabberDuration(durationSeconds: Double?): String {
    if (durationSeconds == null || durationSeconds <= 0.0) return ""
    val total = durationSeconds.toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%dh%02dm%02ds", h, m, s)
    else String.format(Locale.US, "%dm%02ds", m, s)
}

fun countGrabberItemsByFilter(
    items: List<GrabberDetectedItem>,
    hideVideoOnly: Boolean,
): Map<GrabberFilter, Int> {
    val visible = if (hideVideoOnly) {
        items.filterNot { it.isVideoOnly && !it.autoMergedWithAudio }
    } else {
        items
    }
    return mapOf(
        GrabberFilter.ALL to visible.size,
        GrabberFilter.VIDEO to visible.count { it.mediaKind == GrabberMediaKind.VIDEO },
        GrabberFilter.AUDIO to visible.count { it.mediaKind == GrabberMediaKind.AUDIO },
        GrabberFilter.STREAM to visible.count { it.mediaKind == GrabberMediaKind.STREAM },
        GrabberFilter.FILE to visible.count { it.mediaKind == GrabberMediaKind.FILE },
    )
}

fun grabberItemComparator(sort: GrabberSort): Comparator<GrabberDetectedItem> {
    val qualityDesc = compareByDescending<GrabberDetectedItem> {
        // Ready-to-play Video+Audio (or auto-merged) always ranks ahead of silent video-only
        if (it.hasVideo && it.hasEffectiveAudio) 2 else if (!it.hasVideo && it.hasAudio) 1 else 0
    }.thenByDescending { it.resolvedQualityScore }
        .thenByDescending { it.resolvedSizeBytes }
        .thenBy { it.name.lowercase(Locale.US) }

    return when (sort) {
        GrabberSort.BEST_QUALITY -> qualityDesc
        GrabberSort.LARGEST_SIZE -> compareByDescending<GrabberDetectedItem> { it.resolvedSizeBytes }
            .thenByDescending { it.resolvedQualityScore }
            .thenBy { it.name.lowercase(Locale.US) }
        GrabberSort.NAME -> compareBy<GrabberDetectedItem> { it.name.lowercase(Locale.US) }
            .thenByDescending { it.resolvedQualityScore }
        GrabberSort.SOURCE -> compareByDescending<GrabberDetectedItem> { it.source == GrabberItemSource.YTDLP }
            .then(qualityDesc)
    }
}

fun filterAndGroupGrabberItems(
    items: List<GrabberDetectedItem>,
    filter: GrabberFilter,
    sort: GrabberSort,
    hideVideoOnly: Boolean,
): List<GrabberGroup> {
    val filtered = items.asSequence()
        .filter { !hideVideoOnly || !it.isVideoOnly || it.autoMergedWithAudio }
        .filter { item ->
            when (filter) {
                GrabberFilter.ALL -> true
                GrabberFilter.VIDEO -> item.mediaKind == GrabberMediaKind.VIDEO
                GrabberFilter.AUDIO -> item.mediaKind == GrabberMediaKind.AUDIO
                GrabberFilter.STREAM -> item.mediaKind == GrabberMediaKind.STREAM
                GrabberFilter.FILE -> item.mediaKind == GrabberMediaKind.FILE
            }
        }
        .toList()

    val itemComp = grabberItemComparator(sort)
    val groups = filtered
        .groupBy { item ->
            when {
                item.source == GrabberItemSource.YTDLP && !item.groupTitle.isNullOrBlank() ->
                    "ytdlp:${item.groupTitle.lowercase(Locale.US)}:${item.mediaKind.name}"
                item.isStream -> {
                    val base = cleanStreamTitle(item.name)
                    "stream:${base.lowercase(Locale.US)}"
                }
                else -> "file:${item.url}"
            }
        }
        .map { (key, groupItems) ->
            val sortedItems = groupItems.sortedWith(itemComp)
            val first = sortedItems.first()
            val title = when {
                !first.groupTitle.isNullOrBlank() -> first.groupTitle
                first.isStream -> cleanStreamTitle(first.name)
                else -> first.name
            }
            GrabberGroup(
                key = key,
                title = title,
                primaryKind = first.mediaKind,
                source = if (groupItems.any { it.source == GrabberItemSource.YTDLP }) {
                    GrabberItemSource.YTDLP
                } else {
                    GrabberItemSource.SNIFFED
                },
                items = sortedItems,
                topQualityScore = sortedItems.maxOfOrNull { it.resolvedQualityScore } ?: 0,
                maxSizeBytes = sortedItems.maxOfOrNull { it.resolvedSizeBytes } ?: 0L,
            )
        }

    return when (sort) {
        GrabberSort.BEST_QUALITY -> groups.sortedWith(
            compareByDescending<GrabberGroup> { kindPriority(it.primaryKind) }
                .thenByDescending { it.source == GrabberItemSource.YTDLP }
                .thenByDescending { it.topQualityScore }
                .thenByDescending { it.maxSizeBytes }
                .thenBy { it.title.lowercase(Locale.US) }
        )
        GrabberSort.LARGEST_SIZE -> groups.sortedWith(
            compareByDescending<GrabberGroup> { it.maxSizeBytes }
                .thenByDescending { it.topQualityScore }
                .thenBy { it.title.lowercase(Locale.US) }
        )
        GrabberSort.NAME -> groups.sortedBy { it.title.lowercase(Locale.US) }
        GrabberSort.SOURCE -> groups.sortedWith(
            compareByDescending<GrabberGroup> { it.source == GrabberItemSource.YTDLP }
                .thenByDescending { kindPriority(it.primaryKind) }
                .thenByDescending { it.topQualityScore }
        )
    }
}

private fun kindPriority(kind: GrabberMediaKind): Int = when (kind) {
    GrabberMediaKind.VIDEO -> 4
    GrabberMediaKind.STREAM -> 3
    GrabberMediaKind.AUDIO -> 2
    GrabberMediaKind.FILE -> 1
}

private fun cleanStreamTitle(name: String): String {
    return name
        .replace(QUALITY_RESOLUTION_REGEX, "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
        .ifBlank { name }
}
