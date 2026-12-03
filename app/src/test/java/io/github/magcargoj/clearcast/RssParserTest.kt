package io.github.magcargoj.clearcast

import io.github.magcargoj.clearcast.data.network.RssParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RssParserTest {

    @Test
    fun parsesChannelAndIndividualEpisodeArtworkPriority() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0"
                 xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"
                 xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Test Podcast</title>
                <itunes:author>Host Name</itunes:author>
                <description><![CDATA[<p>A <b>great</b> show.</p>]]></description>
                <itunes:image href="https://example.com/show.jpg" />
                <item>
                  <guid>ep-1</guid>
                  <title>Episode With Own Art</title>
                  <pubDate>Thu, 03 Dec 2026 12:00:00 +0000</pubDate>
                  <itunes:duration>1:45:30</itunes:duration>
                  <itunes:image href="https://example.com/ep1.jpg" />
                  <enclosure url="https://example.com/ep1.mp3" length="52000000" type="audio/mpeg" />
                </item>
                <item>
                  <guid>ep-2</guid>
                  <title>Episode With Media Thumbnail</title>
                  <pubDate>Wed, 02 Dec 2026 12:00:00 +0000</pubDate>
                  <itunes:duration>59:10</itunes:duration>
                  <media:thumbnail url="https://example.com/ep2-thumb.png" />
                  <enclosure url="https://example.com/ep2.mp3" length="30000000" type="audio/mpeg" />
                </item>
                <item>
                  <guid>ep-3</guid>
                  <title>Episode Inheriting Show Art</title>
                  <pubDate>Tue, 01 Dec 2026 12:00:00 +0000</pubDate>
                  <itunes:duration>3600</itunes:duration>
                  <itunes:image href="https://example.com/show.jpg" />
                  <enclosure url="https://example.com/ep3.mp3" type="audio/mpeg" />
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = RssParser.parse(xml)
        assertEquals("Test Podcast", parsed.title)
        assertEquals("Host Name", parsed.author)
        assertEquals("A great show.", parsed.description)
        assertEquals("https://example.com/show.jpg", parsed.imageUrl)
        assertEquals(3, parsed.episodes.size)

        val ep1 = parsed.episodes[0]
        assertEquals("ep-1", ep1.guid)
        assertEquals("https://example.com/ep1.jpg", ep1.imageUrl)
        assertEquals((1 * 3600 + 45 * 60 + 30) * 1000L, ep1.durationMs)
        assertTrue(ep1.pubDateMs > 0L)

        val ep2 = parsed.episodes[1]
        assertEquals("https://example.com/ep2-thumb.png", ep2.imageUrl)
        assertEquals((59 * 60 + 10) * 1000L, ep2.durationMs)

        val ep3 = parsed.episodes[2]
        assertNull(ep3.imageUrl) // Identical to channel art -> null so it cleanly falls back
        assertEquals(3_600_000L, ep3.durationMs)
    }

    @Test
    fun parsesDurationsAndDatesGracefully() {
        assertEquals(5_400_000L, RssParser.parseDurationMillis("01:30:00"))
        assertEquals(2_730_000L, RssParser.parseDurationMillis("45:30"))
        assertEquals(90_000L, RssParser.parseDurationMillis("90"))
        assertEquals(0L, RssParser.parseDurationMillis("invalid"))

        assertTrue(RssParser.parseDateMillis("Thu, 03 Dec 2026 12:00:00 GMT") > 0L)
        assertTrue(RssParser.parseDateMillis("2026-12-03T12:00:00Z") > 0L)
        assertEquals(0L, RssParser.parseDateMillis(""))
    }
}
