package com.youtubecontainer.tv

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.youtubecontainer.tv.data.AppConfig
import com.youtubecontainer.tv.service.BackgroundPlaybackService
import com.youtubecontainer.tv.ui.SettingsCallbacks
import com.youtubecontainer.tv.ui.SettingsOverlayController
import com.youtubecontainer.tv.ui.ToastBannerView
import com.youtubecontainer.tv.webview.AdBlockWebViewClient
import com.youtubecontainer.tv.webview.JsBridge
import com.youtubecontainer.tv.webview.JsBridgeCallbacks
import com.youtubecontainer.tv.webview.ScriptInjector
import com.youtubecontainer.tv.webview.TvWebChromeClient
import com.youtubecontainer.tv.webview.TvWebView

class MainActivity : AppCompatActivity() {

    private lateinit var app: YouTubeTvApp
    private lateinit var webView: TvWebView
    private lateinit var loadingOverlay: LinearLayout
    private lateinit var loadingSpinner: ProgressBar
    private lateinit var loadingMessage: TextView
    private lateinit var errorActionsContainer: LinearLayout
    private lateinit var toastBanner: ToastBannerView
    private lateinit var scriptInjector: ScriptInjector
    private lateinit var settingsController: SettingsOverlayController

    private val mainHandler = Handler(Looper.getMainLooper())
    private var documentStartInstalled = false
    private var hasInitialLoadFinished = false

    // Remote control long-press Back detection
    private var backLongPressTriggered = false
    private var lastShortBackPressMs = 0L

    // Active playback metadata for BackgroundPlaybackService
    @Volatile
    private var activeVideoTitle: String = "YouTube TV"

    @Volatile
    private var activeVideoAuthor: String = "YouTube TV AdFree"

    @Volatile
    private var isMediaPlaying: Boolean = false

    private val backLongPressRunnable = Runnable {
        backLongPressTriggered = true
        toggleSettingsOverlay()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        enableImmersiveTvMode()

        app = application as YouTubeTvApp
        scriptInjector = ScriptInjector(this)

        bindViews()
        setupSettingsOverlay()
        setupWebView()
        setupBackgroundMediaListener()
        requestNotificationPermissionIfNeeded()

        loadYouTubeTv()
        toastBanner.showMessage(getString(R.string.hint_open_settings), 5000L)
    }

    private fun bindViews() {
        webView = findViewById(R.id.tvWebView)
        loadingOverlay = findViewById(R.id.loadingOverlay)
        loadingSpinner = findViewById(R.id.loadingSpinner)
        loadingMessage = findViewById(R.id.loadingMessage)
        errorActionsContainer = findViewById(R.id.errorActionsContainer)
        toastBanner = findViewById(R.id.toastBanner)

        findViewById<View>(R.id.btnRetry).setOnClickListener {
            loadYouTubeTv()
        }
        findViewById<View>(R.id.btnErrorSettings).setOnClickListener {
            settingsController.show()
        }
    }

    private fun setupSettingsOverlay() {
        val overlayRoot = findViewById<View>(R.id.settingsOverlayRoot)
        settingsController = SettingsOverlayController(
            context = this,
            rootView = overlayRoot,
            scope = lifecycleScope,
            preferences = app.preferences,
            adBlockEngine = app.adBlockEngine,
            adBlockStats = app.adBlockStats,
            filterListRepository = app.filterListRepository,
            callbacks = object : SettingsCallbacks {
                override fun onConfigChanged(newConfig: AppConfig, requiresReload: Boolean) {
                    applyConfigToRuntime(newConfig, requiresReload)
                }

                override fun onReloadPageRequested() {
                    loadYouTubeTv()
                }

                override fun onClearCacheRequested(clearCookies: Boolean) {
                    webView.clearCache(true)
                    if (clearCookies) {
                        CookieManager.getInstance().removeAllCookies(null)
                        CookieManager.getInstance().flush()
                        loadYouTubeTv()
                    }
                }

                override fun onShowBanner(message: String) {
                    runOnUiThread { toastBanner.showMessage(message) }
                }

                override fun onOverlayClosed() {
                    webView.requestFocus()
                }
            }
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val config = app.preferences.getConfig()
        webView.setBackgroundColor(Color.BLACK)
        webView.keepAliveInBackground = config.backgroundPlaybackEnabled

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        // YouTube TV sizes and centers its canvas against the WebView viewport.
        // Desktop overview scaling makes that canvas taller than the root element,
        // clipping the top of the UI and leaving a black strip at the bottom.
        settings.useWideViewPort = false
        settings.loadWithOverviewMode = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.userAgentString = config.userAgentPreset.userAgent
        settings.setSupportMultipleWindows(false)
        settings.javaScriptCanOpenWindowsAutomatically = false

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        val jsBridge = JsBridge(
            scope = lifecycleScope,
            preferences = app.preferences,
            adBlockStats = app.adBlockStats,
            sponsorBlockClient = app.sponsorBlockClient,
            callbacks = object : JsBridgeCallbacks {
                override fun onDeliverSponsorSegments(videoId: String, segmentsJson: String) {
                    runOnUiThread {
                        scriptInjector.deliverSponsorSegments(webView, videoId, segmentsJson)
                    }
                }

                override fun onShowToastBanner(message: String) {
                    runOnUiThread {
                        toastBanner.showMessage(message, 3200L)
                    }
                }

                override fun onVideoMetadataUpdated(videoId: String, title: String, author: String) {
                    if (title.isNotBlank()) activeVideoTitle = title
                    if (author.isNotBlank()) activeVideoAuthor = author
                }

                override fun onPlaybackStateUpdated(isPlaying: Boolean) {
                    isMediaPlaying = isPlaying
                }
            }
        )
        webView.addJavascriptInterface(jsBridge, JsBridge.BRIDGE_NAME)

        installOrRefreshDocumentStartScript(config)

        webView.webChromeClient = TvWebChromeClient()
        webView.webViewClient = AdBlockWebViewClient(
            preferences = app.preferences,
            adBlockEngine = app.adBlockEngine,
            adBlockStats = app.adBlockStats,
            scriptInjector = scriptInjector,
            documentStartSupported = { documentStartInstalled },
            onPageStateChanged = { isLoading, errorMessage ->
                runOnUiThread { handlePageState(isLoading, errorMessage) }
            }
        )
    }

    private fun installOrRefreshDocumentStartScript(config: AppConfig) {
        val configJson = config.toJsConfigJson(app.adBlockEngine.getCosmeticSelectors())
        documentStartInstalled = scriptInjector.installDocumentStartScript(webView, configJson)
    }

    private fun applyConfigToRuntime(config: AppConfig, requiresReload: Boolean) {
        webView.keepAliveInBackground = config.backgroundPlaybackEnabled
        webView.settings.userAgentString = config.userAgentPreset.userAgent
        installOrRefreshDocumentStartScript(config)

        val configJson = config.toJsConfigJson(app.adBlockEngine.getCosmeticSelectors())
        scriptInjector.pushLiveConfig(webView, configJson)

        if (!config.backgroundPlaybackEnabled) {
            BackgroundPlaybackService.stop(this)
        }
        if (requiresReload) {
            loadYouTubeTv()
        }
    }

    private fun loadYouTubeTv() {
        hasInitialLoadFinished = false
        loadingOverlay.visibility = View.VISIBLE
        loadingSpinner.visibility = View.VISIBLE
        errorActionsContainer.visibility = View.GONE
        loadingMessage.text = getString(R.string.loading_youtube_tv)
        webView.loadUrl(YOUTUBE_TV_URL)
        webView.requestFocus()
    }

    private fun handlePageState(isLoading: Boolean, errorMessage: String?) {
        if (errorMessage != null) {
            loadingOverlay.visibility = View.VISIBLE
            loadingSpinner.visibility = View.GONE
            loadingMessage.text = errorMessage
            errorActionsContainer.visibility = View.VISIBLE
            findViewById<View>(R.id.btnRetry).requestFocus()
            return
        }

        if (!isLoading) {
            hasInitialLoadFinished = true
            loadingOverlay.visibility = View.GONE
            if (!settingsController.isVisible) {
                webView.requestFocus()
            }
        } else if (!hasInitialLoadFinished) {
            loadingOverlay.visibility = View.VISIBLE
            loadingSpinner.visibility = View.VISIBLE
            errorActionsContainer.visibility = View.GONE
        }
    }

    private fun setupBackgroundMediaListener() {
        BackgroundPlaybackService.onMediaActionListener = { action ->
            runOnUiThread {
                when (action) {
                    BackgroundPlaybackService.ACTION_TOGGLE_PLAY_PAUSE -> {
                        webView.evaluateJavascript("if (window.__ytContainerTogglePlayPause) window.__ytContainerTogglePlayPause();", null)
                    }

                    BackgroundPlaybackService.ACTION_PAUSE -> {
                        webView.evaluateJavascript("if (window.__ytContainerPauseMedia) window.__ytContainerPauseMedia();", null)
                    }

                    BackgroundPlaybackService.ACTION_STOP -> {
                        webView.evaluateJavascript("if (window.__ytContainerPauseMedia) window.__ytContainerPauseMedia();", null)
                    }
                }
            }
        }
    }

    private fun toggleSettingsOverlay() {
        if (settingsController.isVisible) {
            settingsController.hide()
        } else {
            settingsController.show()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode

        // Open/Close Settings via Menu, Settings, Info, or Bookmark keys on TV remotes
        if (keyCode == KeyEvent.KEYCODE_MENU ||
            keyCode == KeyEvent.KEYCODE_SETTINGS ||
            keyCode == KeyEvent.KEYCODE_INFO ||
            keyCode == KeyEvent.KEYCODE_BOOKMARK
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                toggleSettingsOverlay()
            }
            return true
        }

        // Back key: long press (>650ms) toggles settings overlay; short press navigates back
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) {
                        backLongPressTriggered = false
                        mainHandler.postDelayed(backLongPressRunnable, BACK_LONG_PRESS_MS)
                    }
                    return true
                }

                KeyEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(backLongPressRunnable)
                    if (!backLongPressTriggered) {
                        handleShortBackPress()
                    }
                    return true
                }
            }
        }

        // Let settings drawer handle all D-Pad events while visible
        if (settingsController.isVisible) {
            return super.dispatchKeyEvent(event)
        }

        // Forward hardware media keys cleanly to YouTube TV WebView
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    webView.evaluateJavascript("if (window.__ytContainerTogglePlayPause) window.__ytContainerTogglePlayPause();", null)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    webView.evaluateJavascript("if (window.__ytContainerPauseMedia) window.__ytContainerPauseMedia();", null)
                    return true
                }
            }
        }

        return super.dispatchKeyEvent(event)
    }

    private fun handleShortBackPress() {
        if (settingsController.isVisible) {
            settingsController.hide()
            return
        }

        // Send Escape to YouTube TV SPA so internal back navigation works smoothly
        val escapeDown = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE)
        val escapeUp = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE)
        webView.dispatchKeyEvent(escapeDown)
        webView.dispatchKeyEvent(escapeUp)

        val now = System.currentTimeMillis()
        if (now - lastShortBackPressMs < DOUBLE_BACK_EXIT_MS && !isMediaPlaying) {
            if (app.preferences.getConfig().backgroundPlaybackEnabled) {
                moveTaskToBack(true)
            } else {
                finish()
            }
        } else {
            lastShortBackPressMs = now
        }
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveTvMode()
        webView.onResume()
        webView.resumeTimers()
        BackgroundPlaybackService.stop(this)
    }

    override fun onPause() {
        val bgEnabled = app.preferences.getConfig().backgroundPlaybackEnabled
        if (bgEnabled && isMediaPlaying) {
            webView.keepAliveInBackground = true
            BackgroundPlaybackService.start(
                context = this,
                title = activeVideoTitle,
                author = activeVideoAuthor,
                isPlaying = true
            )
        } else if (!bgEnabled) {
            webView.evaluateJavascript("if (window.__ytContainerPauseMedia) window.__ytContainerPauseMedia();", null)
            webView.onPause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        BackgroundPlaybackService.onMediaActionListener = null
        BackgroundPlaybackService.stop(this)
        webView.stopLoading()
        webView.removeJavascriptInterface(JsBridge.BRIDGE_NAME)
        webView.destroy()
        super.onDestroy()
    }

    private fun enableImmersiveTvMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQ_POST_NOTIFICATIONS
                )
            }
        }
    }

    companion object {
        private const val YOUTUBE_TV_URL = "https://www.youtube.com/tv"
        private const val BACK_LONG_PRESS_MS = 650L
        private const val DOUBLE_BACK_EXIT_MS = 1800L
        private const val REQ_POST_NOTIFICATIONS = 2001
    }
}
