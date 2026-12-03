package io.github.magcargoj.clearcast

import io.github.magcargoj.clearcast.data.db.DownloadStatus
import io.github.magcargoj.clearcast.data.db.EpisodeEntity
import io.github.magcargoj.clearcast.data.db.EpisodeWithPodcast
import io.github.magcargoj.clearcast.domain.EpisodeFilter
import io.github.magcargoj.clearcast.domain.PlaybackMath
import io.github.magcargoj.clearcast.domain.SortDirection
import io.github.magcargoj.clearcast.domain.SortField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMathTest {

    @Test
    fun speedQuantizationClampingAndStepping() {
        assertEquals(0.50f, PlaybackMath.normalizeSpeed(0.10f), 0.0001f)
        assertEquals(3.00f, PlaybackMath.normalizeSpeed(4.50f), 0.0001f)
        assertEquals(1.35f, PlaybackMath.normalizeSpeed(1.34f), 0.0001f)
        assertEquals(1.35f, PlaybackMath.normalizeSpeed(1.36f), 0.0001f)
        assertEquals(2.05f, PlaybackMath.stepSpeed(2.00f, +1), 0.0001f)
        assertEquals(1.95f, PlaybackMath.stepSpeed(2.00f, -1), 0.0001f)

        assertEquals("2.0x", PlaybackMath.formatSpeed(2.00f))
        assertEquals("1.35x", PlaybackMath.formatSpeed(1.35f))
        assertEquals(1_800_000L, PlaybackMath.adjustForSpeed(3_600_000L, 2.00f))
    }

    @Test
    fun sortsByDateLengthShowAndQueuesCorrectly() {
        val epShortOld = sampleEpisode(id = 1, title = "B Short", podcast = "Zeta", pubDate = 1000L, duration = 600_000L, downloaded = true)
        val epLongMid = sampleEpisode(id = 2, title = "A Long", podcast = "Alpha", pubDate = 2000L, duration = 7_200_000L, downloaded = true)
        val epMedNew = sampleEpisode(id = 3, title = "C Med", podcast = "Beta", pubDate = 3000L, duration = 3_600_000L, downloaded = false)
        val all = listOf(epShortOld, epLongMid, epMedNew)

        val byLengthAsc = PlaybackMath.sortEpisodes(all, SortField.DURATION, SortDirection.ASC)
        assertEquals(listOf(1L, 3L, 2L), byLengthAsc.map { it.episode.id })

        val byDateDesc = PlaybackMath.sortEpisodes(all, SortField.PUB_DATE, SortDirection.DESC)
        assertEquals(listOf(3L, 2L, 1L), byDateDesc.map { it.episode.id })

        val byShowAsc = PlaybackMath.sortEpisodes(all, SortField.PODCAST_NAME, SortDirection.ASC)
        assertEquals(listOf(2L, 3L, 1L), byShowAsc.map { it.episode.id })

        val downloadedOnly = PlaybackMath.filterEpisodes(all, EpisodeFilter.DOWNLOADED)
        assertEquals(listOf(1L, 2L), downloadedOnly.map { it.episode.id })

        // Replace queue preserves currently playing episode at index 0
        val replaced = PlaybackMath.buildReplacedQueueIds(activeEpisodeId = 99L, sortedEpisodeIds = listOf(1L, 3L, 2L))
        assertEquals(listOf(99L, 1L, 3L, 2L), replaced)

        // Append queue deduplicates existing items
        val appended = PlaybackMath.buildAppendedQueueIds(existingQueueIds = listOf(99L, 3L), sortedEpisodeIds = listOf(1L, 3L, 2L))
        assertEquals(listOf(99L, 3L, 1L, 2L), appended)
    }

    @Test
    fun autoDownloadSkipsBackCatalogOnInitialSyncAndDownloadsNewOnRefresh() {
        // Initial subscription (previousLastPubDateMs == 0): must NOT auto-download back catalog
        val onSubscribe = PlaybackMath.selectNewEpisodesForAutoDownload(
            previousLastPubDateMs = 0L,
            existingGuids = emptySet(),
            fetchedEpisodes = listOf("old-1" to 1000L, "old-2" to 2000L),
            globalAutoDownload = true,
            podcastAutoDownload = true
        )
        assertTrue(onSubscribe.isEmpty())

        // Subsequent sync: ONLY genuinely new episodes newer than last sync are selected
        val onRefresh = PlaybackMath.selectNewEpisodesForAutoDownload(
            previousLastPubDateMs = 2000L,
            existingGuids = setOf("old-1", "old-2"),
            fetchedEpisodes = listOf("old-1" to 1000L, "old-2" to 2000L, "new-3" to 3000L, "republished-old" to 1500L),
            globalAutoDownload = true,
            podcastAutoDownload = true
        )
        assertEquals(setOf("new-3"), onRefresh)

        // Respects per-podcast opt-out
        val optedOut = PlaybackMath.selectNewEpisodesForAutoDownload(
            previousLastPubDateMs = 2000L,
            existingGuids = setOf("old-1", "old-2"),
            fetchedEpisodes = listOf("new-3" to 3000L),
            globalAutoDownload = true,
            podcastAutoDownload = false
        )
        assertTrue(optedOut.isEmpty())
    }

    @Test
    fun findsClickableTimestampsInShowNotesAndIgnoresIsoDates() {
        val notes = """
            Topics:
            00:00 Intro
            (12:34) Switch 2 Rumors
            [1:05:10] Listener Mail
            Published 2026-12-03T14:30:00Z
            Invalid 99:99 ignored
        """.trimIndent()

        val matches = PlaybackMath.findTimestamps(notes)
        assertEquals(3, matches.size)
        assertEquals("00:00", matches[0].text)
        assertEquals(0L, matches[0].positionMs)
        assertEquals("12:34", matches[1].text)
        assertEquals((12 * 60 + 34) * 1000L, matches[1].positionMs)
        assertEquals("1:05:10", matches[2].text)
        assertEquals((3600 + 5 * 60 + 10) * 1000L, matches[2].positionMs)
    }

    private fun sampleEpisode(
        id: Long,
        title: String,
        podcast: String,
        pubDate: Long,
        duration: Long,
        downloaded: Boolean
    ): EpisodeWithPodcast = EpisodeWithPodcast(
        episode = EpisodeEntity(
            id = id,
            podcastId = id,
            guid = "guid-$id",
            title = title,
            audioUrl = "https://example.com/$id.mp3",
            pubDateMs = pubDate,
            durationMs = duration,
            downloadStatus = if (downloaded) DownloadStatus.DOWNLOADED else DownloadStatus.NOT_DOWNLOADED
        ),
        podcastTitle = podcast,
        podcastAuthor = "Author",
        podcastImageUrl = null,
        podcastSpeedOverride = null,
        isQueued = false
    )
}
