package io.github.magcargoj.clearcast.data.network

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.io.StringReader
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ParsedPodcast(
    val title: String,
    val author: String,
    val description: String,
    val imageUrl: String?,
    val episodes: List<ParsedEpisode>
)

data class ParsedEpisode(
    val guid: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val imageUrl: String?,
    val pubDateMs: Long,
    val durationMs: Long,
    val fileSizeBytes: Long
)

object RssParser {
    private val htmlTagRegex = Regex("<[^>]+>")
    private val blockBreakRegex = Regex("(?i)<\\s*(br\\s*/?|/p|/div|/li|/h[1-6])\\s*>")
    private val listBulletRegex = Regex("(?i)<\\s*li\\b[^>]*>")
    private val inlineSpaceRegex = Regex("[ \\t\\x0B\\f\\r]+")
    private val multiNewlineRegex = Regex("\\n{3,}")

    fun parse(inputStream: InputStream): ParsedPodcast {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val parser = factory.newPullParser()
        parser.setInput(inputStream, null)
        return parseInternal(parser)
    }

    fun parse(xmlString: String): ParsedPodcast {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xmlString))
        return parseInternal(parser)
    }

    private fun parseInternal(parser: XmlPullParser): ParsedPodcast {
        var channelTitle = ""
        var channelAuthor = ""
        var channelDescription = ""
        var channelImageUrl: String? = null
        val episodes = mutableListOf<ParsedEpisode>()

        var inItem = false
        var inChannelImage = false

        var itemGuid = ""
        var itemTitle = ""
        var itemDescription = ""
        var itemAudioUrl = ""
        var itemImageUrl: String? = null
        var itemPubDateMs = 0L
        var itemDurationMs = 0L
        var itemFileSize = 0L

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val localName = parser.name?.lowercase(Locale.US).orEmpty()
                    val prefix = parser.prefix?.lowercase(Locale.US).orEmpty()
                    val ns = parser.namespace?.lowercase(Locale.US).orEmpty()
                    val isItunes = prefix == "itunes" || ns.contains("itunes")
                    val isMedia = prefix == "media" || ns.contains("search.yahoo.com/mrss")
                    val isPodcastNs = prefix == "podcast" || ns.contains("podcastindex.org")

                    if (localName == "item" || localName == "entry") {
                        inItem = true
                        itemGuid = ""
                        itemTitle = ""
                        itemDescription = ""
                        itemAudioUrl = ""
                        itemImageUrl = null
                        itemPubDateMs = 0L
                        itemDurationMs = 0L
                        itemFileSize = 0L
                    } else if (!inItem) {
                        when {
                            localName == "image" && isItunes -> {
                                val href = parser.getAttributeValue(null, "href")?.trim()
                                if (!href.isNullOrBlank()) channelImageUrl = href
                            }
                            localName == "image" && !isItunes -> {
                                inChannelImage = true
                            }
                            localName == "url" && inChannelImage -> {
                                val text = safeNextText(parser)
                                if (channelImageUrl.isNullOrBlank() && text.isNotBlank()) {
                                    channelImageUrl = text
                                }
                            }
                            localName == "title" && !inChannelImage && channelTitle.isBlank() -> {
                                channelTitle = safeNextText(parser)
                            }
                            localName == "author" && (isItunes || channelAuthor.isBlank()) -> {
                                val author = safeNextText(parser)
                                if (author.isNotBlank()) channelAuthor = author
                            }
                            (localName == "description" || (localName == "summary" && isItunes)) && channelDescription.isBlank() -> {
                                channelDescription = cleanDescription(safeNextText(parser))
                            }
                        }
                    } else {
                        // Inside <item>
                        when {
                            localName == "title" && itemTitle.isBlank() -> {
                                itemTitle = safeNextText(parser)
                            }
                            localName == "guid" || localName == "id" -> {
                                val g = safeNextText(parser)
                                if (g.isNotBlank()) itemGuid = g
                            }
                            localName == "enclosure" -> {
                                val url = parser.getAttributeValue(null, "url")?.trim().orEmpty()
                                val type = parser.getAttributeValue(null, "type")?.lowercase(Locale.US).orEmpty()
                                val length = parser.getAttributeValue(null, "length")?.toLongOrNull() ?: 0L
                                if (url.isNotBlank() && (itemAudioUrl.isBlank() || type.startsWith("audio"))) {
                                    itemAudioUrl = url
                                    itemFileSize = length
                                }
                            }
                            localName == "link" -> {
                                val rel = parser.getAttributeValue(null, "rel")?.lowercase(Locale.US)
                                val type = parser.getAttributeValue(null, "type")?.lowercase(Locale.US).orEmpty()
                                val href = parser.getAttributeValue(null, "href")?.trim().orEmpty()
                                if (rel == "enclosure" && href.isNotBlank() && itemAudioUrl.isBlank()) {
                                    itemAudioUrl = href
                                } else if (type.startsWith("audio") && href.isNotBlank() && itemAudioUrl.isBlank()) {
                                    itemAudioUrl = href
                                }
                            }
                            // Individual episode artwork (priority: itunes:image > media:thumbnail > media:content > podcast:images)
                            localName == "image" && isItunes -> {
                                val href = parser.getAttributeValue(null, "href")?.trim()
                                if (!href.isNullOrBlank()) {
                                    itemImageUrl = href
                                }
                            }
                            localName == "thumbnail" && isMedia -> {
                                val url = parser.getAttributeValue(null, "url")?.trim()
                                if (itemImageUrl.isNullOrBlank() && !url.isNullOrBlank()) {
                                    itemImageUrl = url
                                }
                            }
                            localName == "content" && isMedia -> {
                                val url = parser.getAttributeValue(null, "url")?.trim().orEmpty()
                                val medium = parser.getAttributeValue(null, "medium")?.lowercase(Locale.US).orEmpty()
                                val type = parser.getAttributeValue(null, "type")?.lowercase(Locale.US).orEmpty()
                                if (url.isNotBlank()) {
                                    if ((medium == "image" || type.startsWith("image/")) && itemImageUrl.isNullOrBlank()) {
                                        itemImageUrl = url
                                    } else if ((medium == "audio" || type.startsWith("audio/")) && itemAudioUrl.isBlank()) {
                                        itemAudioUrl = url
                                    }
                                }
                            }
                            localName == "images" && isPodcastNs -> {
                                val srcset = parser.getAttributeValue(null, "srcset")?.trim()
                                if (itemImageUrl.isNullOrBlank() && !srcset.isNullOrBlank()) {
                                    itemImageUrl = extractBestSrcsetUrl(srcset)
                                }
                            }
                            localName == "pubdate" || localName == "published" || localName == "updated" -> {
                                val parsed = parseDateMillis(safeNextText(parser))
                                if (parsed > 0L && itemPubDateMs == 0L) {
                                    itemPubDateMs = parsed
                                }
                            }
                            localName == "duration" -> {
                                val parsed = parseDurationMillis(safeNextText(parser))
                                if (parsed > 0L) itemDurationMs = parsed
                            }
                            localName == "description" || localName == "summary" || localName == "encoded" -> {
                                val desc = cleanDescription(safeNextText(parser))
                                if (desc.length > itemDescription.length) {
                                    itemDescription = desc
                                }
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val localName = parser.name?.lowercase(Locale.US).orEmpty()
                    if (localName == "image" && inChannelImage) {
                        inChannelImage = false
                    } else if ((localName == "item" || localName == "entry") && inItem) {
                        inItem = false
                        if (itemAudioUrl.isNotBlank()) {
                            val effectiveGuid = itemGuid.ifBlank { itemAudioUrl }
                            val effectiveTitle = itemTitle.ifBlank { "Untitled Episode" }
                            // Avoid storing redundant episode imageUrl if identical to channel image
                            val distinctEpisodeArt = itemImageUrl?.takeIf {
                                it.isNotBlank() && it != channelImageUrl
                            }
                            episodes.add(
                                ParsedEpisode(
                                    guid = effectiveGuid,
                                    title = effectiveTitle,
                                    description = itemDescription,
                                    audioUrl = itemAudioUrl,
                                    imageUrl = distinctEpisodeArt,
                                    pubDateMs = itemPubDateMs,
                                    durationMs = itemDurationMs,
                                    fileSizeBytes = itemFileSize
                                )
                            )
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        return ParsedPodcast(
            title = channelTitle.ifBlank { "Untitled Podcast" },
            author = channelAuthor,
            description = channelDescription,
            imageUrl = channelImageUrl,
            episodes = episodes
        )
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText()?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractBestSrcsetUrl(srcset: String): String? {
        // Format: "https://.../small.jpg 400w, https://.../large.jpg 1500w"
        return srcset.split(",")
            .mapNotNull { entry ->
                val parts = entry.trim().split(Regex("\\s+"))
                val url = parts.firstOrNull()?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
                val width = parts.getOrNull(1)?.removeSuffix("w")?.toIntOrNull() ?: 0
                url to width
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun cleanDescription(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(listBulletRegex, "\n• ")
            .replace(blockBreakRegex, "\n")
            .replace(htmlTagRegex, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#8217;", "’")
            .replace("&#8211;", "–")
            .replace("&#8212;", "—")
            .replace("&nbsp;", " ")
            .replace(inlineSpaceRegex, " ")
            .lines()
            .joinToString("\n") { it.trim() }
            .replace(multiNewlineRegex, "\n\n")
            .trim()
            .take(8000)
    }

    fun parseDurationMillis(raw: String): Long {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return 0L
        if (!cleaned.contains(":")) {
            val seconds = cleaned.toDoubleOrNull() ?: return 0L
            return (seconds * 1000.0).toLong().coerceAtLeast(0L)
        }
        val parts = cleaned.split(":").map { it.trim() }
        return when (parts.size) {
            2 -> {
                val mins = parts[0].toLongOrNull() ?: return 0L
                val secs = parts[1].toDoubleOrNull() ?: return 0L
                ((mins * 60.0 + secs) * 1000.0).toLong().coerceAtLeast(0L)
            }
            3 -> {
                val hours = parts[0].toLongOrNull() ?: return 0L
                val mins = parts[1].toLongOrNull() ?: return 0L
                val secs = parts[2].toDoubleOrNull() ?: return 0L
                (((hours * 3600.0) + (mins * 60.0) + secs) * 1000.0).toLong().coerceAtLeast(0L)
            }
            else -> 0L
        }
    }

    fun parseDateMillis(raw: String): Long {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return 0L

        // Try RFC 1123 / ISO 8601 via java.time first (thread-safe & handles standard RSS dates)
        runCatching { return ZonedDateTime.parse(cleaned, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(cleaned).toEpochMilli() }
        runCatching { return ZonedDateTime.parse(cleaned, DateTimeFormatter.ISO_DATE_TIME).toInstant().toEpochMilli() }

        // Fallback patterns for quirky podcast RSS pubDates (e.g., "Thu, 03 Dec 2026 12:00:00 EST", missing seconds, etc.)
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, d MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm Z",
            "dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.isLenient = true
                val date = sdf.parse(cleaned)
                if (date != null) return date.time
            }
        }
        return 0L
    }
}
