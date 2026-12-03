package io.github.magcargoj.clearcast.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class PodcastSearchResult(
    val title: String,
    val author: String,
    val feedUrl: String,
    val artworkUrl: String?,
    val genre: String,
    val episodeCount: Int
)

class ItunesSearchClient(private val okHttpClient: OkHttpClient) {
    suspend fun search(query: String, limit: Int = 25): List<PodcastSearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()

        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("media", "podcast")
            .addQueryParameter("entity", "podcast")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("term", trimmed)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ClearCast/1.0")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext emptyList()
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return@withContext emptyList()
            parseSearchJson(body)
        }
    }

    fun parseSearchJson(jsonString: String): List<PodcastSearchResult> {
        val root = JSONObject(jsonString)
        val results = root.optJSONArray("results") ?: return emptyList()
        val seenFeeds = linkedSetOf<String>()
        val list = ArrayList<PodcastSearchResult>(results.length())
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val feedUrl = obj.optString("feedUrl").trim()
            if (feedUrl.isBlank() || !seenFeeds.add(feedUrl.lowercase())) continue
            list.add(
                PodcastSearchResult(
                    title = obj.optString("collectionName").ifBlank { obj.optString("trackName") },
                    author = obj.optString("artistName"),
                    feedUrl = feedUrl,
                    artworkUrl = obj.optString("artworkUrl600")
                        .ifBlank { obj.optString("artworkUrl100") }
                        .takeIf { it.isNotBlank() },
                    genre = obj.optString("primaryGenreName"),
                    episodeCount = obj.optInt("trackCount", 0)
                )
            )
        }
        return list
    }
}
