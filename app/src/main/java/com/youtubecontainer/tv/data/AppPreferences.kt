package com.youtubecontainer.tv.data

import android.content.Context
import android.content.SharedPreferences

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedConfig: AppConfig = readConfig()

    fun getConfig(): AppConfig = cachedConfig

    @Synchronized
    fun updateConfig(transform: (AppConfig) -> AppConfig): AppConfig {
        val updated = transform(cachedConfig)
        writeConfig(updated)
        cachedConfig = updated
        return updated
    }

    private fun readConfig(): AppConfig {
        val categories = prefs.getStringSet(KEY_SPONSOR_CATEGORIES, null)
            ?.toSet()
            ?: SponsorCategories.DEFAULT_ENABLED

        val rawSubs = prefs.getString(KEY_SUBSCRIPTION_URLS, null)
        val subscriptionUrls = if (rawSubs == null) {
            AppConfig.DEFAULT_SUBSCRIPTION_URLS
        } else {
            rawSubs.lines().map { it.trim() }.filter { it.isNotEmpty() }
        }

        return AppConfig(
            adBlockEnabled = prefs.getBoolean(KEY_ADBLOCK_ENABLED, true),
            networkBlockEnabled = prefs.getBoolean(KEY_NETWORK_BLOCK_ENABLED, true),
            innertubePruneEnabled = prefs.getBoolean(KEY_INNERTUBE_PRUNE_ENABLED, true),
            domAdSkipEnabled = prefs.getBoolean(KEY_DOM_AD_SKIP_ENABLED, true),
            sponsorBlockEnabled = prefs.getBoolean(KEY_SPONSORBLOCK_ENABLED, true),
            sponsorCategories = categories,
            backgroundPlaybackEnabled = prefs.getBoolean(KEY_BACKGROUND_PLAYBACK, false),
            preferredQuality = QualityPreference.fromName(prefs.getString(KEY_PREFERRED_QUALITY, null)),
            userAgentPreset = UserAgentPreset.fromName(prefs.getString(KEY_USER_AGENT_PRESET, null)),
            customRules = prefs.getString(KEY_CUSTOM_RULES, "") ?: "",
            subscriptionUrls = subscriptionUrls,
            lastRulesUpdatedAt = prefs.getLong(KEY_LAST_RULES_UPDATED_AT, 0L)
        )
    }

    private fun writeConfig(config: AppConfig) {
        prefs.edit()
            .putBoolean(KEY_ADBLOCK_ENABLED, config.adBlockEnabled)
            .putBoolean(KEY_NETWORK_BLOCK_ENABLED, config.networkBlockEnabled)
            .putBoolean(KEY_INNERTUBE_PRUNE_ENABLED, config.innertubePruneEnabled)
            .putBoolean(KEY_DOM_AD_SKIP_ENABLED, config.domAdSkipEnabled)
            .putBoolean(KEY_SPONSORBLOCK_ENABLED, config.sponsorBlockEnabled)
            .putStringSet(KEY_SPONSOR_CATEGORIES, config.sponsorCategories)
            .putBoolean(KEY_BACKGROUND_PLAYBACK, config.backgroundPlaybackEnabled)
            .putString(KEY_PREFERRED_QUALITY, config.preferredQuality.name)
            .putString(KEY_USER_AGENT_PRESET, config.userAgentPreset.name)
            .putString(KEY_CUSTOM_RULES, config.customRules)
            .putString(KEY_SUBSCRIPTION_URLS, config.subscriptionUrls.joinToString("\n"))
            .putLong(KEY_LAST_RULES_UPDATED_AT, config.lastRulesUpdatedAt)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "youtube_tv_adfree_prefs"
        private const val KEY_ADBLOCK_ENABLED = "adblock_enabled"
        private const val KEY_NETWORK_BLOCK_ENABLED = "network_block_enabled"
        private const val KEY_INNERTUBE_PRUNE_ENABLED = "innertube_prune_enabled"
        private const val KEY_DOM_AD_SKIP_ENABLED = "dom_ad_skip_enabled"
        private const val KEY_SPONSORBLOCK_ENABLED = "sponsorblock_enabled"
        private const val KEY_SPONSOR_CATEGORIES = "sponsor_categories"
        private const val KEY_BACKGROUND_PLAYBACK = "background_playback"
        private const val KEY_PREFERRED_QUALITY = "preferred_quality"
        private const val KEY_USER_AGENT_PRESET = "user_agent_preset"
        private const val KEY_CUSTOM_RULES = "custom_rules"
        private const val KEY_SUBSCRIPTION_URLS = "subscription_urls"
        private const val KEY_LAST_RULES_UPDATED_AT = "last_rules_updated_at"
    }
}
