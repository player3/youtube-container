package com.youtubecontainer.tv.webview

import android.graphics.Bitmap
import android.graphics.Color
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient

class TvWebChromeClient : WebChromeClient() {

    // Prevent default gray play icon placeholder in WebView video elements on Android TV
    override fun getDefaultVideoPoster(): Bitmap {
        return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
        }
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        // Grant protected media ID for DRM/Widevine streams on Android TV if requested
        val resources = request?.resources ?: return
        val allowed = resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
        if (allowed.isNotEmpty()) {
            request.grant(allowed.toTypedArray())
        } else {
            request.deny()
        }
    }

    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
        return true
    }
}
