package io.github.magcargoj.clearcast

import io.github.magcargoj.clearcast.data.network.OpmlEntry
import io.github.magcargoj.clearcast.data.network.OpmlParser
import org.junit.Assert.assertEquals
import org.junit.Test

class OpmlParserTest {

    @Test
    fun parsesPocketCastsNestedOpmlAndDeduplicates() {
        val opml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <opml version="1.0">
              <head><title>Pocket Casts Feeds</title></head>
              <body>
                <outline text="feeds">
                  <outline type="rss" text="Blank Check with Griffin &amp; David" xmlUrl="https://feeds.megaphone.fm/blank-check" />
                  <outline type="rss" text="We Hate Movies" xmlUrl="https://feeds.megaphone.fm/WHM" />
                  <outline type="rss" text="Duplicate" xmlUrl="https://feeds.megaphone.fm/WHM" />
                </outline>
              </body>
            </opml>
        """.trimIndent()

        val entries = OpmlParser.parse(opml)
        assertEquals(2, entries.size)
        assertEquals("Blank Check with Griffin & David", entries[0].title)
        assertEquals("https://feeds.megaphone.fm/blank-check", entries[0].feedUrl)
        assertEquals("We Hate Movies", entries[1].title)
    }

    @Test
    fun exportAndReimportRoundTripsCleanly() {
        val original = listOf(
            OpmlEntry("Show A & B", "https://example.com/a.xml?token=1&b=2"),
            OpmlEntry("Show \"Quotes\"", "https://example.com/b.xml")
        )
        val xml = OpmlParser.export(original)
        val parsed = OpmlParser.parse(xml)
        assertEquals(original, parsed)
    }
}
