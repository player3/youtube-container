package com.youtubecontainer.tv.data

import org.json.JSONArray
import org.json.JSONObject

enum class QualityPreference(
    val jsValue: String,
    val label: String
) {
    AUTO("auto", "自动 (YouTube 默认)"),
    Q_2160P("hd2160", "最高 4K (2160p)"),
    Q_1440P("hd1440", "2K (1440p)"),
    Q_1080P("hd1080", "1080p HD"),
    Q_720P("hd720", "720p HD");

    fun next(): QualityPreference {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }

    companion object {
        fun fromName(name: String?): QualityPreference =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

enum class UserAgentPreset(
    val label: String,
    val userAgent: String
) {
    SMART_TV_COBALT(
        label = "Smart TV (推荐)",
        userAgent = "Mozilla/5.0 (SMART-TV; LINUX; Tizen 6.5) AppleWebKit/537.36 (KHTML, like Gecko) 85.0.4183.93/6.5 TV Safari/537.36"
    ),
    WEBOS_4K_TV(
        label = "LG WebOS 4K TV",
        userAgent = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/108.0.5359.211 Safari/537.36 WebAppManager"
    ),
    ANDROID_TV_CHROME(
        label = "Android TV Chrome",
        userAgent = "Mozilla/5.0 (Linux; Android 12; SHIELD Android TV Build/SR1A.211012.001) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.6099.230 Safari/537.36"
    );

    fun next(): UserAgentPreset {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }

    companion object {
        fun fromName(name: String?): UserAgentPreset =
            entries.firstOrNull { it.name == name } ?: SMART_TV_COBALT
    }
}

object SponsorCategories {
    const val SPONSOR = "sponsor"
    const val SELF_PROMO = "selfpromo"
    const val INTERACTION = "interaction"
    const val INTRO = "intro"
    const val OUTRO = "outro"
    const val MUSIC_OFFTOPIC = "music_offtopic"

    val DEFAULT_ENABLED: Set<String> = linkedSetOf(
        SPONSOR,
        SELF_PROMO,
        INTERACTION,
        INTRO,
        OUTRO
    )

    fun displayName(category: String): String = when (category) {
        SPONSOR -> "赞助广告"
        SELF_PROMO -> "自我推广"
        INTERACTION -> "求赞/订阅提醒"
        INTRO -> "片头过场"
        OUTRO -> "片尾字幕"
        MUSIC_OFFTOPIC -> "非音乐片段"
        else -> category
    }
}

data class AppConfig(
    val adBlockEnabled: Boolean = true,
    val networkBlockEnabled: Boolean = true,
    val innertubePruneEnabled: Boolean = true,
    val domAdSkipEnabled: Boolean = true,
    val sponsorBlockEnabled: Boolean = true,
    val sponsorCategories: Set<String> = SponsorCategories.DEFAULT_ENABLED,
    val backgroundPlaybackEnabled: Boolean = false,
    val preferredQuality: QualityPreference = QualityPreference.AUTO,
    val userAgentPreset: UserAgentPreset = UserAgentPreset.SMART_TV_COBALT,
    val customRules: String = "",
    val subscriptionUrls: List<String> = DEFAULT_SUBSCRIPTION_URLS,
    val lastRulesUpdatedAt: Long = 0L
) {
    fun toJsConfigJson(cosmeticSelectors: List<String> = emptyList()): String {
        val obj = JSONObject()
        obj.put("adBlockEnabled", adBlockEnabled)
        obj.put("networkBlockEnabled", networkBlockEnabled)
        obj.put("innertubePruneEnabled", innertubePruneEnabled)
        obj.put("domAdSkipEnabled", domAdSkipEnabled)
        obj.put("sponsorBlockEnabled", sponsorBlockEnabled)
        obj.put("sponsorCategories", JSONArray(sponsorCategories.toList()))
        obj.put("backgroundPlaybackEnabled", backgroundPlaybackEnabled)
        obj.put("preferredQuality", preferredQuality.jsValue)
        obj.put("cosmeticSelectors", JSONArray(cosmeticSelectors))
        return obj.toString()
    }

    companion object {
        val DEFAULT_SUBSCRIPTION_URLS: List<String> = listOf(
            "https://easylist.to/easylist/easylist.txt"
        )
    }
}
