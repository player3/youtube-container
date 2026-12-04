package com.youtubecontainer.tv.webview

import android.content.Context
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class ScriptInjector(private val context: Context) {

    private var documentStartHandler: ScriptHandler? = null
    private var cachedModules: List<String>? = null

    private fun loadModules(): List<String> {
        cachedModules?.let { return it }
        val loaded = JS_MODULE_ASSETS.mapNotNull { assetPath ->
            runCatching {
                context.assets.open(assetPath).bufferedReader().use { it.readText() }
            }.getOrNull()
        }
        cachedModules = loaded
        return loaded
    }

    fun installDocumentStartScript(webView: WebView, configJson: String): Boolean {
        val fullScript = assembleBootstrapScript(configJson, loadModules())
        return if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            documentStartHandler?.remove()
            documentStartHandler = WebViewCompat.addDocumentStartJavaScript(
                webView,
                fullScript,
                ALLOWED_ORIGINS
            )
            true
        } else {
            false
        }
    }

    fun injectFallbackScript(webView: WebView, configJson: String) {
        val fullScript = assembleBootstrapScript(configJson, loadModules())
        webView.evaluateJavascript(fullScript, null)
    }

    fun pushLiveConfig(webView: WebView, configJson: String) {
        val escaped = escapeForJsSingleQuote(configJson)
        val js = "if (window.__ytContainerUpdateConfig) { window.__ytContainerUpdateConfig('$escaped'); }"
        webView.evaluateJavascript(js, null)
    }

    fun deliverSponsorSegments(webView: WebView, videoId: String, segmentsJson: String) {
        val escapedVid = escapeForJsSingleQuote(videoId)
        val escapedSegs = escapeForJsSingleQuote(segmentsJson)
        val js = "if (window.__ytContainerOnSponsorSegments) { window.__ytContainerOnSponsorSegments('$escapedVid', '$escapedSegs'); }"
        webView.evaluateJavascript(js, null)
    }

    companion object {
        private val ALLOWED_ORIGINS = setOf(
            "https://www.youtube.com",
            "https://m.youtube.com",
            "https://tv.youtube.com"
        )

        private val JS_MODULE_ASSETS = listOf(
            "js/00_media_capabilities.js",
            "js/01_innertube_pruner.js",
            "js/02_player_dom_guard.js",
            "js/03_sponsorblock.js",
            "js/04_playback_enhancer.js"
        )

        fun assembleBootstrapScript(configJson: String, modules: List<String>): String {
            return buildString {
                append("(function(){\n")
                append("  window.__YT_CONTAINER_CONFIG__ = ")
                append(configJson)
                append(";\n")
                append("  if (window.__YT_CONTAINER_INSTALLED__) {\n")
                append("    if (window.__ytContainerUpdateConfig) { window.__ytContainerUpdateConfig(window.__YT_CONTAINER_CONFIG__); }\n")
                append("    return;\n")
                append("  }\n")
                append("  window.__YT_CONTAINER_INSTALLED__ = true;\n")
                for (module in modules) {
                    append("\n// --- module ---\n")
                    append(module)
                    append("\n")
                }
                append("})();\n")
            }
        }

        fun escapeForJsSingleQuote(value: String): String {
            return value
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
        }
    }
}
