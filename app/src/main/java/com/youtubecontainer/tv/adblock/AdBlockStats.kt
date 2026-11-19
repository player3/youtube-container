package com.youtubecontainer.tv.adblock

import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class BlockLogEntry(
    val timestampMs: Long,
    val layer: String,
    val detail: String
) {
    fun formattedLine(): String {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(timestampMs))
        return "[$time][$layer] $detail"
    }
}

data class AdBlockStatsSnapshot(
    val networkBlocked: Int,
    val innertubeStripped: Int,
    val domAdsSkipped: Int,
    val sponsorSegmentsSkipped: Int,
    val sponsorSecondsSaved: Long,
    val recentLogs: List<BlockLogEntry>
) {
    val totalAdsBlocked: Int
        get() = networkBlocked + innertubeStripped + domAdsSkipped
}

class AdBlockStats {
    private val networkBlocked = AtomicInteger(0)
    private val innertubeStripped = AtomicInteger(0)
    private val domAdsSkipped = AtomicInteger(0)
    private val sponsorSegmentsSkipped = AtomicInteger(0)
    private val sponsorSecondsSaved = AtomicLong(0)

    private val logLock = Any()
    private val recentLogs = ArrayDeque<BlockLogEntry>(MAX_LOGS)

    fun recordNetworkBlock(url: String, rule: String?) {
        networkBlocked.incrementAndGet()
        val shortUrl = if (url.length > 72) url.take(69) + "..." else url
        addLog("NET", "${rule ?: "rule"} -> $shortUrl")
    }

    fun recordInnertubeStrip(source: String, count: Int) {
        if (count <= 0) return
        innertubeStripped.addAndGet(count)
        addLog("API", "$source 净化 $count 项广告载荷")
    }

    fun recordDomAdSkip() {
        domAdsSkipped.incrementAndGet()
        addLog("DOM", "播放器兜底跳过漏网广告")
    }

    fun recordSponsorSkip(category: String, savedSeconds: Int) {
        sponsorSegmentsSkipped.incrementAndGet()
        val safeSec = savedSeconds.coerceAtLeast(0).toLong()
        sponsorSecondsSaved.addAndGet(safeSec)
        addLog("SB", "跳过 $category (${safeSec}s)")
    }

    fun resetSession() {
        networkBlocked.set(0)
        innertubeStripped.set(0)
        domAdsSkipped.set(0)
        sponsorSegmentsSkipped.set(0)
        sponsorSecondsSaved.set(0)
        synchronized(logLock) {
            recentLogs.clear()
        }
    }

    fun snapshot(): AdBlockStatsSnapshot {
        val logsCopy = synchronized(logLock) { recentLogs.toList() }
        return AdBlockStatsSnapshot(
            networkBlocked = networkBlocked.get(),
            innertubeStripped = innertubeStripped.get(),
            domAdsSkipped = domAdsSkipped.get(),
            sponsorSegmentsSkipped = sponsorSegmentsSkipped.get(),
            sponsorSecondsSaved = sponsorSecondsSaved.get(),
            recentLogs = logsCopy
        )
    }

    private fun addLog(layer: String, detail: String) {
        synchronized(logLock) {
            if (recentLogs.size >= MAX_LOGS) {
                recentLogs.removeFirst()
            }
            recentLogs.addLast(BlockLogEntry(System.currentTimeMillis(), layer, detail))
        }
    }

    companion object {
        private const val MAX_LOGS = 30
    }
}
