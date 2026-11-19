package com.youtubecontainer.tv.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import com.youtubecontainer.tv.R

class ToastBannerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr) {

    private val hideRunnable = Runnable {
        animate()
            .alpha(0f)
            .setDuration(250L)
            .withEndAction { visibility = View.GONE }
            .start()
    }

    init {
        background = ContextCompat.getDrawable(context, R.drawable.bg_toast_banner)
        setTextColor(ContextCompat.getColor(context, R.color.tv_text_primary))
        textSize = 15f
        gravity = Gravity.CENTER
        val padH = (22 * resources.displayMetrics.density).toInt()
        val padV = (11 * resources.displayMetrics.density).toInt()
        setPadding(padH, padV, padH, padV)
        elevation = 12f
    }

    fun showMessage(message: String, durationMs: Long = 3500L) {
        removeCallbacks(hideRunnable)
        animate().cancel()
        text = message
        alpha = 0f
        visibility = View.VISIBLE
        animate().alpha(1f).setDuration(200L).start()
        postDelayed(hideRunnable, durationMs)
    }

    fun dismissNow() {
        removeCallbacks(hideRunnable)
        animate().cancel()
        visibility = View.GONE
    }
}
