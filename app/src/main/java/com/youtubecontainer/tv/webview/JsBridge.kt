package com.youtubecontainer.tv.webview

import android.webkit.JavascriptInterface
import com.youtubecontainer.tv.adblock.AdBlockStats
import com.youtubecontainer.tv.data.AppPreferences
import com.youtubecontainer.tv.data.SponsorCategories
import com.youtubecontainer.tv.sponsorblock.SponsorBlockClient
import com.youtubecontainer.tv.sponsorblock.SponsorSegment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

interface JsBridgeCallbacks {
    fun onDeliverSponsorSegments(videoId: String, segmentsJson: String)
    fun onShowToastBanner(message: String)
    fun onVideoMetadataUpdated(videoId: String, title: String, author: String)
    fun onPlaybackStateUpdated(isPlaying: Boolean)
}

class JsBridge(
    private val scope: CoroutineScope,
    private val preferences: AppPreferences,
    private val adBlockStats: AdBlockStats,
    private val sponsorBlockClient: SponsorBlockClient,
    private val callbacks: JsBridgeCallbacks
) {

    private val videoCapabilityChecker = VideoCapabilityChecker()

    @JavascriptInterface
    fun checkVideoCapability(contentType: String?): Int =
        contentType?.let(videoCapabilityChecker::check) ?: -1

    @JavascriptInterface
    fun onInnertubeAdStripped(source: String?, count: Int) {
        adBlockStats.recordInnertubeStrip(source ?: "api", count)
    }

    @JavascriptInterface
    fun onDomAdSkipped() {
        adBlockStats.recordDomAdSkip()
    }

    @JavascriptInterface
    fun requestSponsorSegments(videoId: String?) {
        val cleanId = videoId?.trim().orEmpty()
        if (cleanId.isEmpty()) return
        val config = preferences.getConfig()
        if (!config.sponsorBlockEnabled) return

        scope.launch(Dispatchers.IO) {
            val segments = sponsorBlockClient.fetchSegments(cleanId, config.sponsorCategories)
            val json = SponsorSegment.listToJson(segments)
            callbacks.onDeliverSponsorSegments(cleanId, json)
        }
    }

    @JavascriptInterface
    fun onSponsorSegmentSkipped(category: String?, savedSeconds: Int) {
        val cat = category?.trim().orEmpty()
        val label = SponsorCategories.displayName(cat)
        adBlockStats.recordSponsorSkip(label, savedSeconds)
        val suffix = if (savedSeconds > 0) " (节省 ${savedSeconds}s)" else ""
        callbacks.onShowToastBanner("SponsorBlock：已跳过「$label」$suffix")
    }

    @JavascriptInterface
    fun onVideoMetadata(videoId: String?, title: String?, author: String?) {
        callbacks.onVideoMetadataUpdated(
            videoId = videoId.orEmpty(),
            title = title.orEmpty(),
            author = author.orEmpty()
        )
    }

    @JavascriptInterface
    fun onPlaybackStateChanged(isPlaying: Boolean) {
        callbacks.onPlaybackStateUpdated(isPlaying)
    }

    companion object {
        const val BRIDGE_NAME = "YTContainerBridge"
    }
}
