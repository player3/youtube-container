package com.youtubecontainer.tv.webview

import android.graphics.Bitmap
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.youtubecontainer.tv.adblock.AdBlockEngine
import com.youtubecontainer.tv.adblock.AdBlockStats
import com.youtubecontainer.tv.data.AppPreferences
import java.io.ByteArrayInputStream

class AdBlockWebViewClient(
    private val preferences: AppPreferences,
    private val adBlockEngine: AdBlockEngine,
    private val adBlockStats: AdBlockStats,
    private val scriptInjector: ScriptInjector,
    private val documentStartSupported: () -> Boolean,
    private val onPageStateChanged: (isLoading: Boolean, errorMessage: String?) -> Unit
) : WebViewClient() {

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val url = request?.url?.toString() ?: return null
        val config = preferences.getConfig()

        // Never block main frame document navigation
        if (request.isForMainFrame) {
            return super.shouldInterceptRequest(view, request)
        }

        if (config.adBlockEnabled && config.networkBlockEnabled) {
            val match = adBlockEngine.evaluate(url)
            if (match.blocked) {
                adBlockStats.recordNetworkBlock(url, match.matchedRule)
                return emptyBlockedResponse()
            }
        }
        return super.shouldInterceptRequest(view, request)
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return false
        val host = request.url?.host?.lowercase().orEmpty()
        // Keep YouTube and Google sign-in flows inside the TV container
        val allowedInside = host.endsWith("youtube.com") ||
            host.endsWith("youtu.be") ||
            host.endsWith("google.com") ||
            host.endsWith("gstatic.com") ||
            host.endsWith("googleapis.com")
        if (allowedInside) {
            return false
        }
        // Block unknown external redirects from ad popups on TV
        return true
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        onPageStateChanged(true, null)
        if (view != null && !documentStartSupported()) {
            val configJson = preferences.getConfig().toJsConfigJson(adBlockEngine.getCosmeticSelectors())
            scriptInjector.injectFallbackScript(view, configJson)
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onPageStateChanged(false, null)
        if (view != null) {
            val configJson = preferences.getConfig().toJsConfigJson(adBlockEngine.getCosmeticSelectors())
            scriptInjector.pushLiveConfig(view, configJson)
        }
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true) {
            val desc = error?.description?.toString() ?: "网络连接异常"
            onPageStateChanged(false, "无法加载 YouTube TV：$desc")
        }
    }

    private fun emptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            204,
            "No Content",
            mapOf(
                "Cache-Control" to "no-store",
                "Access-Control-Allow-Origin" to "*"
            ),
            ByteArrayInputStream(ByteArray(0))
        )
    }
}
