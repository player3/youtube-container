package com.youtubecontainer.tv.webview

import com.youtubecontainer.tv.data.AppConfig
import com.youtubecontainer.tv.data.QualityPreference
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptInjectorTest {

    @Test
    fun serializesAppConfigToValidJsJson() {
        val cfg = AppConfig(
            adBlockEnabled = true,
            networkBlockEnabled = true,
            innertubePruneEnabled = false,
            domAdSkipEnabled = true,
            sponsorBlockEnabled = true,
            backgroundPlaybackEnabled = true,
            preferredQuality = QualityPreference.Q_2160P
        )

        val json = cfg.toJsConfigJson(listOf("ytlr-ad-overlay-renderer"))
        val obj = JSONObject(json)
        assertEquals(true, obj.getBoolean("adBlockEnabled"))
        assertEquals(false, obj.getBoolean("innertubePruneEnabled"))
        assertEquals(true, obj.getBoolean("backgroundPlaybackEnabled"))
        assertEquals("hd2160", obj.getString("preferredQuality"))
        assertEquals("ytlr-ad-overlay-renderer", obj.getJSONArray("cosmeticSelectors").getString(0))
    }

    @Test
    fun assemblesIdempotentBootstrapScriptWithAllModules() {
        val script = ScriptInjector.assembleBootstrapScript(
            configJson = """{"adBlockEnabled":true}""",
            modules = listOf("console.log('mod1');", "console.log('mod2');")
        )
        assertTrue(script.contains("window.__YT_CONTAINER_CONFIG__ = {\"adBlockEnabled\":true};"))
        assertTrue(script.contains("window.__YT_CONTAINER_INSTALLED__"))
        assertTrue(script.contains("console.log('mod1');"))
        assertTrue(script.contains("console.log('mod2');"))
    }

    @Test
    fun escapesSingleQuotesAndNewlinesForEvaluateJavascript() {
        val escaped = ScriptInjector.escapeForJsSingleQuote("a'b\\c\nd")
        assertEquals("a\\'b\\\\c\\nd", escaped)
    }
}
