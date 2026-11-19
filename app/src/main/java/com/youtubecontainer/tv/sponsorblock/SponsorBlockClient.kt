package com.youtubecontainer.tv.sponsorblock

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.TimeUnit

class SponsorBlockClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()
) {
    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, List<SponsorSegment>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SponsorSegment>>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    suspend fun fetchSegments(
        videoId: String,
        categories: Set<String>
    ): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || categories.isEmpty()) return@withContext emptyList()

        val sortedCats = categories.sorted()
        val cacheKey = "$videoId:${sortedCats.joinToString(",")}"
        synchronized(cacheLock) {
            cache[cacheKey]?.let { return@withContext it }
        }

        val prefix = computeHashPrefix(videoId)
        val categoriesJson = JSONArray(sortedCats).toString()

        val url = "$API_BASE/$prefix".toHttpUrl()
            .newBuilder()
            .addQueryParameter("categories", categoriesJson)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "YouTubeTvAdFree/1.0")
            .build()

        val segments = runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    emptyList()
                } else if (!response.isSuccessful) {
                    emptyList()
                } else {
                    val body = response.body?.string().orEmpty()
                    parsePrivacyResponse(body, videoId)
                }
            }
        }.getOrElse { emptyList() }

        synchronized(cacheLock) {
            cache[cacheKey] = segments
        }
        segments
    }

    fun clearCache() {
        synchronized(cacheLock) {
            cache.clear()
        }
    }

    companion object {
        private const val API_BASE = "https://sponsor.ajay.app/api/skipSegments"
        private const val MAX_CACHE_ENTRIES = 64

        fun computeHashPrefix(videoId: String, length: Int = 4): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(videoId.toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }
            return hex.take(length.coerceIn(4, 32))
        }

        fun parsePrivacyResponse(jsonBody: String, targetVideoId: String): List<SponsorSegment> {
            if (jsonBody.isBlank()) return emptyList()
            val results = ArrayList<SponsorSegment>()
            runCatching {
                val rootArray = JSONArray(jsonBody)
                for (i in 0 until rootArray.length()) {
                    val videoObj = rootArray.optJSONObject(i) ?: continue
                    if (videoObj.optString("videoID") != targetVideoId) continue

                    val segArray = videoObj.optJSONArray("segments") ?: continue
                    for (j in 0 until segArray.length()) {
                        val segObj = segArray.optJSONObject(j) ?: continue
                        val actionType = segObj.optString("actionType", "skip")
                        if (actionType != "skip") continue

                        val segmentBounds = segObj.optJSONArray("segment") ?: continue
                        if (segmentBounds.length() < 2) continue

                        val start = segmentBounds.optDouble(0, -1.0)
                        val end = segmentBounds.optDouble(1, -1.0)
                        val uuid = segObj.optString("UUID", "")
                        val category = segObj.optString("category", "")

                        if (start >= 0.0 && end > start && uuid.isNotEmpty() && category.isNotEmpty()) {
                            results.add(
                                SponsorSegment(
                                    uuid = uuid,
                                    category = category,
                                    startTime = start,
                                    endTime = end,
                                    actionType = actionType
                                )
                            )
                        }
                    }
                }
            }
            return Collections.unmodifiableList(results.sortedBy { it.startTime })
        }
    }
}
