package io.github.magcargoj.clearcast.domain

import io.github.magcargoj.clearcast.data.db.DownloadStatus
import io.github.magcargoj.clearcast.data.db.EpisodeWithPodcast
import kotlin.math.roundToInt

enum class SortField(val label: String) {
    PUB_DATE("Date"),
    DURATION("Length"),
    PODCAST_NAME("Show"),
    TITLE("Title"),
    DOWNLOAD_DATE("Downloaded")
}

enum class SortDirection(val label: String) {
    DESC("Desc"),
    ASC("Asc")
}

enum class EpisodeFilter(val label: String) {
    QUEUE("Queue"),
    DOWNLOADED("Downloaded"),
    UNPLAYED("Unplayed"),
    ALL("All")
}

data class TimestampMatch(
    val start: Int,
    val end: Int,
    val text: String,
    val positionMs: Long
)

object PlaybackMath {
    const val MIN_SPEED = 0.50f
    const val MAX_SPEED = 3.00f
    const val SPEED_STEP = 0.05f
    const val SKIP_INCREMENT_MS = 60_000L

    /**
     * Quantizes playback speed to exact 0.05x increments within [0.50f, 3.00f].
     */
    fun normalizeSpeed(speed: Float): Float {
        if (speed.isNaN() || speed.isInfinite()) return 1.00f
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val steps = (clamped / SPEED_STEP).roundToInt()
        return (steps * 5) / 100f
    }

    fun stepSpeed(current: Float, deltaSteps: Int): Float =
        normalizeSpeed(normalizeSpeed(current) + deltaSteps * SPEED_STEP)

    fun formatSpeed(speed: Float): String {
        val norm = normalizeSpeed(speed)
        val hundredths = (norm * 100f).roundToInt()
        return if (hundredths % 10 == 0) {
            String.format(java.util.Locale.US, "%.1fx", norm)
        } else {
            String.format(java.util.Locale.US, "%.2fx", norm)
        }
    }

    fun formatTimestamp(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatDurationShort(ms: Long): String {
        if (ms <= 0L) return ""
        val totalMinutes = (ms / 60_000L).coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            else -> "${minutes}m"
        }
    }

    fun adjustForSpeed(ms: Long, speed: Float): Long {
        val norm = normalizeSpeed(speed)
        return (ms.coerceAtLeast(0L) / norm).toLong()
    }

    fun sortEpisodes(
        episodes: List<EpisodeWithPodcast>,
        field: SortField,
        direction: SortDirection
    ): List<EpisodeWithPodcast> {
        val comparator: Comparator<EpisodeWithPodcast> = when (field) {
            SortField.PUB_DATE -> compareBy<EpisodeWithPodcast> { it.episode.pubDateMs }
                .thenBy { it.episode.title.lowercase() }

            SortField.DURATION -> compareBy<EpisodeWithPodcast> {
                if (it.episode.durationMs > 0L) it.episode.durationMs else Long.MAX_VALUE
            }.thenBy { it.episode.pubDateMs }

            SortField.PODCAST_NAME -> compareBy<EpisodeWithPodcast> { it.podcastTitle.lowercase() }
                .thenByDescending { it.episode.pubDateMs }

            SortField.TITLE -> compareBy<EpisodeWithPodcast> { it.episode.title.lowercase() }
                .thenByDescending { it.episode.pubDateMs }

            SortField.DOWNLOAD_DATE -> compareBy<EpisodeWithPodcast> {
                it.episode.downloadedAtMs ?: 0L
            }.thenBy { it.episode.pubDateMs }
        }

        val directed = if (direction == SortDirection.DESC) {
            when (field) {
                SortField.DURATION -> compareByDescending<EpisodeWithPodcast> { it.episode.durationMs }
                    .thenByDescending { it.episode.pubDateMs }
                else -> comparator.reversed()
            }
        } else {
            comparator
        }

        return episodes.sortedWith(directed)
    }

    fun buildReplacedQueueIds(
        activeEpisodeId: Long?,
        sortedEpisodeIds: List<Long>
    ): List<Long> {
        val result = ArrayList<Long>(sortedEpisodeIds.size + 1)
        if (activeEpisodeId != null) {
            result.add(activeEpisodeId)
        }
        for (id in sortedEpisodeIds) {
            if (id != activeEpisodeId && id !in result) {
                result.add(id)
            }
        }
        return result
    }

    fun buildAppendedQueueIds(
        existingQueueIds: List<Long>,
        sortedEpisodeIds: List<Long>
    ): List<Long> {
        val seen = existingQueueIds.toMutableSet()
        val result = existingQueueIds.toMutableList()
        for (id in sortedEpisodeIds) {
            if (seen.add(id)) {
                result.add(id)
            }
        }
        return result
    }

    /**
     * Determines which episodes from a feed refresh should be auto-downloaded.
     * On initial subscription (previousLastPubDateMs == 0L), historical episodes are NOT auto-downloaded.
     */
    fun selectNewEpisodesForAutoDownload(
        previousLastPubDateMs: Long,
        existingGuids: Set<String>,
        fetchedEpisodes: List<Pair<String, Long>>, // (guid, pubDateMs)
        globalAutoDownload: Boolean,
        podcastAutoDownload: Boolean
    ): Set<String> {
        if (!globalAutoDownload || !podcastAutoDownload) return emptySet()
        if (previousLastPubDateMs <= 0L) return emptySet()
        return fetchedEpisodes
            .asSequence()
            .filter { (guid, pubDateMs) ->
                guid !in existingGuids && pubDateMs > previousLastPubDateMs
            }
            .map { it.first }
            .toSet()
    }

    private val timestampRegex = Regex("(?<![\\d:/-])(?:(\\d{1,2}):)?(\\d{1,3}):(\\d{2})(?![\\d:])")

    /**
     * Finds clickable podcast chapter timestamps (H:MM:SS, HH:MM:SS, M:SS, MM:SS) in show notes.
     */
    fun findTimestamps(text: String): List<TimestampMatch> {
        if (text.isBlank()) return emptyList()
        val matches = mutableListOf<TimestampMatch>()
        for (match in timestampRegex.findAll(text)) {
            val start = match.range.first
            // Skip ISO-8601 date-times like 2026-12-03T12:00:00
            if (start > 0 && text[start - 1].isLetter()) continue

            val hoursStr = match.groupValues[1]
            val mins = match.groupValues[2].toLongOrNull() ?: continue
            val secs = match.groupValues[3].toLongOrNull() ?: continue
            if (secs !in 0L..59L) continue

            val totalMs = if (hoursStr.isNotEmpty()) {
                val hours = hoursStr.toLongOrNull() ?: continue
                if (hours !in 0L..23L || mins !in 0L..59L) continue
                ((hours * 3600L) + (mins * 60L) + secs) * 1000L
            } else {
                if (mins !in 0L..240L) continue
                ((mins * 60L) + secs) * 1000L
            }

            matches.add(
                TimestampMatch(
                    start = start,
                    end = match.range.last + 1,
                    text = match.value,
                    positionMs = totalMs
                )
            )
        }
        return matches
    }

    fun filterEpisodes(
        episodes: List<EpisodeWithPodcast>,
        filter: EpisodeFilter,
        podcastIdFilter: Long? = null
    ): List<EpisodeWithPodcast> {
        return episodes.filter { item ->
            val matchesPodcast = podcastIdFilter == null || item.episode.podcastId == podcastIdFilter
            val matchesFilter = when (filter) {
                EpisodeFilter.QUEUE -> item.isQueued
                EpisodeFilter.DOWNLOADED -> item.episode.downloadStatus == DownloadStatus.DOWNLOADED
                EpisodeFilter.UNPLAYED -> !item.episode.isPlayed
                EpisodeFilter.ALL -> true
            }
            matchesPodcast && matchesFilter
        }
    }
}
