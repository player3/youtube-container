package com.youtubecontainer.tv.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class AdBlockEngineTest {

    private lateinit var engine: AdBlockEngine

    @Before
    fun setUp() {
        engine = AdBlockEngine()
        val defaultRulesFile = File("src/main/assets/rules/youtube_adblock_default.txt")
        val rulesText = if (defaultRulesFile.exists()) {
            defaultRulesFile.readText()
        } else {
            File("app/src/main/assets/rules/youtube_adblock_default.txt").readText()
        }
        val count = engine.loadRuleTexts(listOf(rulesText))
        assertTrue("Expected default rules to be loaded", count > 20)
    }

    @Test
    fun blocksKnownAdDomainsAndSubdomains() {
        assertTrue(engine.shouldBlock("https://googleads.g.doubleclick.net/pagead/id"))
        assertTrue(engine.shouldBlock("https://sub.ad.doubleclick.net/pixel"))
        assertTrue(engine.shouldBlock("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))
        assertTrue(engine.shouldBlock("https://www.googleadservices.com/pagead/conversion/123"))
        assertTrue(engine.shouldBlock("https://imasdk.googleapis.com/js/sdkloader/ima3.js"))
    }

    @Test
    fun blocksYouTubeAdEndpoints() {
        assertTrue(engine.shouldBlock("https://www.youtube.com/pagead/interaction/?ai=123"))
        assertTrue(engine.shouldBlock("https://www.youtube.com/api/stats/ads?adformat=15_2_1"))
        assertTrue(engine.shouldBlock("https://www.youtube.com/ptracking?video_id=abc"))
        assertTrue(engine.shouldBlock("https://www.youtube.com/get_midroll_info?v=abc"))
        assertTrue(engine.shouldBlock("https://www.youtube.com/youtubei/v1/log_event?alt=json"))
    }

    @Test
    fun allowsCriticalVideoPlaybackAndLoginUrls() {
        assertFalse(engine.shouldBlock("https://www.youtube.com/tv#/watch?v=dQw4w9WgXcQ"))
        assertFalse(engine.shouldBlock("https://rr1---sn-example.googlevideo.com/videoplayback?expire=1700000000&oad=1"))
        assertFalse(engine.shouldBlock("https://www.youtube.com/youtubei/v1/player?key=AIzaSyExample"))
        assertFalse(engine.shouldBlock("https://www.youtube.com/api/stats/watchtime?ns=yt&docid=abc"))
        assertFalse(engine.shouldBlock("https://accounts.google.com/v3/signin/identifier"))
        assertFalse(engine.shouldBlock("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"))
    }

    @Test
    fun extractsCosmeticSelectorsFromRules() {
        val selectors = engine.getCosmeticSelectors()
        assertTrue(selectors.contains("ytlr-ad-overlay-renderer"))
        assertTrue(selectors.contains(".ytp-ad-overlay-container"))
    }

    @Test
    fun supportsCustomRegexAndExceptionOverride() {
        val custom = """
            ! Custom test rules
            /custom-ad-[0-9]+\.js/
            ||tracker.example.com^
            @@||safe.tracker.example.com^
        """.trimIndent()
        engine.loadRuleTexts(listOf(custom))

        assertTrue(engine.shouldBlock("https://cdn.site.com/custom-ad-42.js"))
        assertTrue(engine.shouldBlock("https://metrics.tracker.example.com/ping"))
        assertFalse(engine.shouldBlock("https://safe.tracker.example.com/ping"))
        assertEquals(3, engine.getTotalRuleCount())
    }
}
