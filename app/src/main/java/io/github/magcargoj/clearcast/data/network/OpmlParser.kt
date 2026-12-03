package io.github.magcargoj.clearcast.data.network

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.io.StringReader
import java.util.Locale

data class OpmlEntry(
    val title: String,
    val feedUrl: String
)

object OpmlParser {
    fun parse(inputStream: InputStream): List<OpmlEntry> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(inputStream, null)
        return parseInternal(parser)
    }

    fun parse(xmlString: String): List<OpmlEntry> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xmlString))
        return parseInternal(parser)
    }

    private fun parseInternal(parser: XmlPullParser): List<OpmlEntry> {
        val seenUrls = linkedSetOf<String>()
        val results = mutableListOf<OpmlEntry>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG &&
                parser.name.equals("outline", ignoreCase = true)
            ) {
                var xmlUrl: String? = null
                var title: String? = null
                var text: String? = null

                for (i in 0 until parser.attributeCount) {
                    val attrName = parser.getAttributeName(i).lowercase(Locale.US)
                    val attrVal = parser.getAttributeValue(i)?.trim()
                    when (attrName) {
                        "xmlurl" -> xmlUrl = attrVal
                        "title" -> title = attrVal
                        "text" -> text = attrVal
                    }
                }

                if (!xmlUrl.isNullOrBlank() && seenUrls.add(xmlUrl)) {
                    results.add(
                        OpmlEntry(
                            title = title?.takeIf { it.isNotBlank() }
                                ?: text?.takeIf { it.isNotBlank() }
                                ?: xmlUrl,
                            feedUrl = xmlUrl
                        )
                    )
                }
            }
            eventType = parser.next()
        }
        return results
    }

    fun export(entries: List<OpmlEntry>): String {
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<opml version="2.0">""")
        sb.appendLine("""  <head>""")
        sb.appendLine("""    <title>ClearCast Subscriptions</title>""")
        sb.appendLine("""  </head>""")
        sb.appendLine("""  <body>""")
        for (entry in entries) {
            val safeTitle = escapeXml(entry.title)
            val safeUrl = escapeXml(entry.feedUrl)
            sb.appendLine("""    <outline type="rss" text="$safeTitle" title="$safeTitle" xmlUrl="$safeUrl" />""")
        }
        sb.appendLine("""  </body>""")
        sb.appendLine("""</opml>""")
        return sb.toString()
    }

    private fun escapeXml(input: String): String =
        input
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("'", "&apos;")
}
