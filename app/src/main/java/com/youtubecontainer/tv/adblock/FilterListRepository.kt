package com.youtubecontainer.tv.adblock

import android.content.Context
import com.youtubecontainer.tv.data.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class FilterUpdateResult(
    val succeededUrls: Int,
    val failedUrls: Int,
    val totalRulesLoaded: Int,
    val errorSummary: String? = null
)

class FilterListRepository(
    private val context: Context,
    private val preferences: AppPreferences,
    private val adBlockEngine: AdBlockEngine
) {
    private val cacheDir: File = File(context.filesDir, "filter_lists").apply { mkdirs() }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun loadAllRulesIntoEngine(): Int {
        val sources = ArrayList<String>()

        // 1. Built-in curated YouTube TV rules
        runCatching {
            context.assets.open(DEFAULT_RULES_ASSET).bufferedReader().use { it.readText() }
        }.onSuccess { sources.add(it) }

        val config = preferences.getConfig()

        // 2. Cached remote subscription filter lists
        for (url in config.subscriptionUrls) {
            val file = cacheFileForUrl(url)
            if (file.exists() && file.length() > 0) {
                runCatching { file.readText() }.onSuccess { sources.add(it) }
            }
        }

        // 3. User custom rules
        if (config.customRules.isNotBlank()) {
            sources.add(config.customRules)
        }

        return adBlockEngine.loadRuleTexts(sources)
    }

    suspend fun refreshSubscriptions(): FilterUpdateResult = withContext(Dispatchers.IO) {
        val urls = preferences.getConfig().subscriptionUrls
            .map { it.trim() }
            .filter { it.startsWith("https://") || it.startsWith("http://") }

        var success = 0
        var failed = 0
        val errors = ArrayList<String>()

        for (url in urls) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "YouTubeTvAdFree/1.0")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        failed++
                        errors.add("$url (HTTP ${response.code})")
                    } else {
                        val body = response.body?.string().orEmpty()
                        if (body.length > MAX_FILTER_FILE_BYTES) {
                            // Keep first 3MB to keep TV memory footprint low
                            cacheFileForUrl(url).writeText(body.take(MAX_FILTER_FILE_BYTES))
                        } else {
                            cacheFileForUrl(url).writeText(body)
                        }
                        success++
                    }
                }
            } catch (e: Exception) {
                failed++
                errors.add("$url (${e.message ?: "network error"})")
            }
        }

        if (success > 0) {
            preferences.updateConfig { it.copy(lastRulesUpdatedAt = System.currentTimeMillis()) }
        }
        val totalLoaded = loadAllRulesIntoEngine()
        FilterUpdateResult(
            succeededUrls = success,
            failedUrls = failed,
            totalRulesLoaded = totalLoaded,
            errorSummary = errors.takeIf { it.isNotEmpty() }?.joinToString("; ")
        )
    }

    private fun cacheFileForUrl(url: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return File(cacheDir, "sub_$hex.txt")
    }

    companion object {
        private const val DEFAULT_RULES_ASSET = "rules/youtube_adblock_default.txt"
        private const val MAX_FILTER_FILE_BYTES = 3 * 1024 * 1024
    }
}
