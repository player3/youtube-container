package com.youtubecontainer.tv.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.youtubecontainer.tv.R
import com.youtubecontainer.tv.adblock.AdBlockEngine
import com.youtubecontainer.tv.adblock.AdBlockStats
import com.youtubecontainer.tv.adblock.FilterListRepository
import com.youtubecontainer.tv.data.AppConfig
import com.youtubecontainer.tv.data.AppPreferences
import com.youtubecontainer.tv.data.SponsorCategories
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

interface SettingsCallbacks {
    fun onConfigChanged(newConfig: AppConfig, requiresReload: Boolean)
    fun onReloadPageRequested()
    fun onClearCacheRequested(clearCookies: Boolean)
    fun onShowBanner(message: String)
    fun onOverlayClosed()
}

class SettingsOverlayController(
    private val context: Context,
    private val rootView: View,
    private val scope: CoroutineScope,
    private val preferences: AppPreferences,
    private val adBlockEngine: AdBlockEngine,
    private val adBlockStats: AdBlockStats,
    private val filterListRepository: FilterListRepository,
    private val callbacks: SettingsCallbacks
) {
    private val tvStatsHeadline: TextView = rootView.findViewById(R.id.tvStatsHeadline)
    private val tvStatsDetail: TextView = rootView.findViewById(R.id.tvStatsDetail)
    private val itemsContainer: LinearLayout = rootView.findViewById(R.id.settingsItemsContainer)
    private val btnClose: TextView = rootView.findViewById(R.id.btnCloseSettings)

    private var isUpdatingSubscriptions = false

    init {
        btnClose.setOnClickListener { hide() }
        rootView.setOnClickListener { hide() }
        rootView.findViewById<View>(R.id.settingsDrawerPanel).setOnClickListener {
            // Consume clicks inside drawer
        }
    }

    val isVisible: Boolean
        get() = rootView.visibility == View.VISIBLE

    fun show() {
        rebuildUi()
        rootView.visibility = View.VISIBLE
        itemsContainer.getChildAt(1)?.requestFocus() ?: btnClose.requestFocus()
    }

    fun hide() {
        if (!isVisible) return
        rootView.visibility = View.GONE
        callbacks.onOverlayClosed()
    }

    fun refreshStatsHeader() {
        val snap = adBlockStats.snapshot()
        val rulesCount = adBlockEngine.getTotalRuleCount()
        tvStatsHeadline.text = "本次已拦截 ${snap.totalAdsBlocked} 次广告 · 生效规则 $rulesCount 条"
        tvStatsDetail.text =
            "网络 ${snap.networkBlocked} · API净化 ${snap.innertubeStripped} · 兜底 ${snap.domAdsSkipped} · SponsorBlock ${snap.sponsorSegmentsSkipped} (省 ${snap.sponsorSecondsSaved}s)"
    }

    private fun rebuildUi(preserveFocusTag: String? = null) {
        refreshStatsHeader()
        itemsContainer.removeAllViews()
        val config = preferences.getConfig()

        // ===== Section 1: AdBlock =====
        addSectionHeader("三层广告过滤 (AdBlock)")
        addToggleRow(
            tag = "adblock_master",
            title = "启用广告过滤总开关",
            subtitle = "关闭后将放行全部 YouTube 广告",
            checked = config.adBlockEnabled
        ) {
            updateAndRefresh("adblock_master", requiresReload = false) { it.copy(adBlockEnabled = !it.adBlockEnabled) }
        }
        addToggleRow(
            tag = "adblock_network",
            title = "Layer 1：网络层域名与请求拦截",
            subtitle = "拦截 doubleclick / pagead / 广告追踪请求",
            checked = config.networkBlockEnabled
        ) {
            updateAndRefresh("adblock_network", requiresReload = false) { it.copy(networkBlockEnabled = !it.networkBlockEnabled) }
        }
        addToggleRow(
            tag = "adblock_innertube",
            title = "Layer 2：InnerTube 视频流与推荐净化",
            subtitle = "移除片头/片中 adPlacements 与推广卡片",
            checked = config.innertubePruneEnabled
        ) {
            updateAndRefresh("adblock_innertube", requiresReload = false) { it.copy(innertubePruneEnabled = !it.innertubePruneEnabled) }
        }
        addToggleRow(
            tag = "adblock_dom",
            title = "Layer 3：播放器 DOM 兜底跳过",
            subtitle = "自动隐藏残余推广并静音快进漏网广告",
            checked = config.domAdSkipEnabled
        ) {
            updateAndRefresh("adblock_dom", requiresReload = false) { it.copy(domAdSkipEnabled = !it.domAdSkipEnabled) }
        }

        // ===== Section 2: Filter Rules & Logs =====
        addSectionHeader("过滤规则与订阅源")
        val updatedLabel = if (config.lastRulesUpdatedAt > 0L) {
            val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(config.lastRulesUpdatedAt))
            "上次更新：$fmt（订阅 ${config.subscriptionUrls.size} 个）"
        } else {
            "当前使用内置规则库（订阅 ${config.subscriptionUrls.size} 个）"
        }
        addActionRow(
            tag = "rules_update",
            title = if (isUpdatingSubscriptions) "正在更新订阅规则…" else "立即更新订阅规则",
            subtitle = updatedLabel,
            badgeText = if (isUpdatingSubscriptions) "更新中" else "更新"
        ) {
            if (!isUpdatingSubscriptions) triggerSubscriptionUpdate()
        }
        addActionRow(
            tag = "rules_custom",
            title = "编辑自定义过滤规则",
            subtitle = "支持 ||domain^、@@白名单、关键词与 ##CSS",
            badgeText = "${config.customRules.lines().count { it.trim().isNotEmpty() }} 行"
        ) {
            showMultilineEditDialog(
                title = "编辑自定义过滤规则（每行一条）",
                initialText = config.customRules,
                hint = "例如：\n||example-ads.com^\n@@||youtube.com/api/stats/watchtime^"
            ) { newText ->
                val updated = preferences.updateConfig { it.copy(customRules = newText) }
                val total = filterListRepository.loadAllRulesIntoEngine()
                callbacks.onConfigChanged(updated, false)
                callbacks.onShowBanner("自定义规则已生效，当前共加载 $total 条规则")
                rebuildUi("rules_custom")
            }
        }
        addActionRow(
            tag = "rules_subs",
            title = "管理远程规则订阅 URL",
            subtitle = "每行一个 EasyList / AdGuard 规则链接",
            badgeText = "${config.subscriptionUrls.size} 个"
        ) {
            showMultilineEditDialog(
                title = "远程规则订阅 URL（每行一个）",
                initialText = config.subscriptionUrls.joinToString("\n"),
                hint = "https://easylist.to/easylist/easylist.txt"
            ) { newText ->
                val urls = newText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val updated = preferences.updateConfig { it.copy(subscriptionUrls = urls) }
                callbacks.onConfigChanged(updated, false)
                callbacks.onShowBanner("已保存 ${urls.size} 个订阅源，请点击“立即更新订阅规则”拉取")
                rebuildUi("rules_subs")
            }
        }
        addActionRow(
            tag = "rules_logs",
            title = "查看最近拦截日志",
            subtitle = "排查网络拦截、API 净化与 SponsorBlock 记录",
            badgeText = "${adBlockStats.snapshot().recentLogs.size} 条"
        ) {
            showBlockLogsDialog()
        }

        // ===== Section 3: SponsorBlock =====
        addSectionHeader("SponsorBlock 视频片段跳过")
        addToggleRow(
            tag = "sb_master",
            title = "启用 SponsorBlock 自动跳过",
            subtitle = "使用 SHA-256 隐私前缀查询跳过内嵌赞助",
            checked = config.sponsorBlockEnabled
        ) {
            updateAndRefresh("sb_master", requiresReload = false) { it.copy(sponsorBlockEnabled = !it.sponsorBlockEnabled) }
        }
        val sbCats = listOf(
            SponsorCategories.SPONSOR to "赞助商口播 / 恰饭片段",
            SponsorCategories.SELF_PROMO to "频道周边 / 自我推广",
            SponsorCategories.INTERACTION to "求点赞 / 订阅 / 小铃铛提醒",
            SponsorCategories.INTRO to "片头动画 / 过场",
            SponsorCategories.OUTRO to "片尾鸣谢 / 结束画面",
            SponsorCategories.MUSIC_OFFTOPIC to "MV 中的非音乐剧情片段"
        )
        for ((catKey, catDesc) in sbCats) {
            val enabled = config.sponsorCategories.contains(catKey)
            val tag = "sb_cat_$catKey"
            addToggleRow(
                tag = tag,
                title = "跳过：${SponsorCategories.displayName(catKey)}",
                subtitle = catDesc,
                checked = enabled
            ) {
                updateAndRefresh(tag, requiresReload = false) { curr ->
                    val next = curr.sponsorCategories.toMutableSet()
                    if (next.contains(catKey)) next.remove(catKey) else next.add(catKey)
                    curr.copy(sponsorCategories = next)
                }
            }
        }

        // ===== Section 4: Playback & Quality =====
        addSectionHeader("后台播放与画质偏好")
        addToggleRow(
            tag = "bg_playback",
            title = "后台播放（按 Home 键保持音频）",
            subtitle = "切回电视桌面时通过媒体前台服务持续播放",
            checked = config.backgroundPlaybackEnabled
        ) {
            updateAndRefresh("bg_playback", requiresReload = false) {
                it.copy(backgroundPlaybackEnabled = !it.backgroundPlaybackEnabled)
            }
        }
        addActionRow(
            tag = "quality_pref",
            title = "首选视频画质锁定",
            subtitle = "自动匹配不超过目标档位的最高可用画质",
            badgeText = config.preferredQuality.label
        ) {
            updateAndRefresh("quality_pref", requiresReload = false) {
                it.copy(preferredQuality = it.preferredQuality.next())
            }
        }

        // ===== Section 5: Advanced =====
        addSectionHeader("高级与调试")
        addActionRow(
            tag = "ua_preset",
            title = "TV User-Agent 伪装预设",
            subtitle = "切换后自动刷新页面生效",
            badgeText = config.userAgentPreset.label
        ) {
            updateAndRefresh("ua_preset", requiresReload = true) {
                it.copy(userAgentPreset = it.userAgentPreset.next())
            }
        }
        addActionRow(
            tag = "reload_page",
            title = "刷新 YouTube TV 页面",
            subtitle = "重新加载 https://www.youtube.com/tv",
            badgeText = "刷新"
        ) {
            hide()
            callbacks.onReloadPageRequested()
        }
        addActionRow(
            tag = "clear_cache",
            title = "清除缓存（保留登录状态）",
            subtitle = "清理 WebView 缓存文件与统计计数",
            badgeText = "清理"
        ) {
            adBlockStats.resetSession()
            callbacks.onClearCacheRequested(false)
            callbacks.onShowBanner("已清除页面缓存并重置本次统计")
            rebuildUi("clear_cache")
        }
        addActionRow(
            tag = "clear_all",
            title = "退出登录并清除全部数据",
            subtitle = "清除 Cookie 与缓存并重新加载",
            badgeText = "重置"
        ) {
            adBlockStats.resetSession()
            callbacks.onClearCacheRequested(true)
            hide()
        }

        if (preserveFocusTag != null) {
            itemsContainer.findViewWithTag<View>(preserveFocusTag)?.requestFocus()
        }
    }

    private fun updateAndRefresh(
        focusTag: String,
        requiresReload: Boolean,
        transform: (AppConfig) -> AppConfig
    ) {
        val updated = preferences.updateConfig(transform)
        callbacks.onConfigChanged(updated, requiresReload)
        rebuildUi(focusTag)
    }

    private fun triggerSubscriptionUpdate() {
        isUpdatingSubscriptions = true
        rebuildUi("rules_update")
        scope.launch {
            val result = filterListRepository.refreshSubscriptions()
            isUpdatingSubscriptions = false
            val msg = if (result.failedUrls == 0) {
                "订阅规则更新完成：成功 ${result.succeededUrls} 个，共生效 ${result.totalRulesLoaded} 条规则"
            } else {
                "规则更新部分失败（成功 ${result.succeededUrls} / 失败 ${result.failedUrls}），共生效 ${result.totalRulesLoaded} 条"
            }
            callbacks.onShowBanner(msg)
            callbacks.onConfigChanged(preferences.getConfig(), false)
            if (isVisible) {
                rebuildUi("rules_update")
            }
        }
    }

    private fun addSectionHeader(title: String) {
        val tv = TextView(context).apply {
            text = title
            textSize = 13f
            setTextColor(ContextCompat.getColor(context, R.color.tv_accent_red))
            val topPad = (14 * resources.displayMetrics.density).toInt()
            val botPad = (6 * resources.displayMetrics.density).toInt()
            setPadding(4, topPad, 4, botPad)
        }
        itemsContainer.addView(tv)
    }

    private fun addToggleRow(
        tag: String,
        title: String,
        subtitle: String,
        checked: Boolean,
        onClick: () -> Unit
    ) {
        val row = LayoutInflater.from(context).inflate(R.layout.item_tv_setting_row, itemsContainer, false)
        row.tag = tag
        row.findViewById<TextView>(R.id.rowTitle).text = title
        row.findViewById<TextView>(R.id.rowSubtitle).apply {
            text = subtitle
            visibility = View.VISIBLE
        }
        val badge = row.findViewById<TextView>(R.id.rowBadge)
        badge.text = if (checked) "已开启" else "已关闭"
        val bg = (badge.background.mutate() as? GradientDrawable)
        bg?.setColor(
            ContextCompat.getColor(
                context,
                if (checked) R.color.tv_accent_green else R.color.tv_badge_off
            )
        )
        badge.setTextColor(if (checked) Color.parseColor("#052E16") else Color.WHITE)
        row.setOnClickListener { onClick() }
        itemsContainer.addView(row)
    }

    private fun addActionRow(
        tag: String,
        title: String,
        subtitle: String,
        badgeText: String,
        onClick: () -> Unit
    ) {
        val row = LayoutInflater.from(context).inflate(R.layout.item_tv_setting_row, itemsContainer, false)
        row.tag = tag
        row.findViewById<TextView>(R.id.rowTitle).text = title
        row.findViewById<TextView>(R.id.rowSubtitle).apply {
            text = subtitle
            visibility = View.VISIBLE
        }
        val badge = row.findViewById<TextView>(R.id.rowBadge)
        badge.text = badgeText
        val bg = (badge.background.mutate() as? GradientDrawable)
        bg?.setColor(Color.parseColor("#2B3548"))
        badge.setTextColor(Color.WHITE)
        row.setOnClickListener { onClick() }
        itemsContainer.addView(row)
    }

    private fun showMultilineEditDialog(
        title: String,
        initialText: String,
        hint: String,
        onSave: (String) -> Unit
    ) {
        val editText = EditText(context).apply {
            setText(initialText)
            setHint(hint)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            minLines = 5
            maxLines = 10
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setView(editText)
            .setPositiveButton("保存") { _, _ ->
                onSave(editText.text?.toString().orEmpty())
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showBlockLogsDialog() {
        val logs = adBlockStats.snapshot().recentLogs.reversed()
        val text = if (logs.isEmpty()) {
            "暂无拦截记录，播放视频后可在此查看实时拦截日志。"
        } else {
            logs.joinToString("\n") { it.formattedLine() }
        }
        val tv = TextView(context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 12f
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val scroll = ScrollView(context).apply { addView(tv) }
        AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("最近拦截日志（最新 30 条）")
            .setView(scroll)
            .setPositiveButton("关闭", null)
            .show()
    }
}
