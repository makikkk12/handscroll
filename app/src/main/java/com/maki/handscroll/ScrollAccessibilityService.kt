package com.maki.handscroll

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Performs the actual swipes and taps on screen, and draws the small
 * hand-tracking dot. Android only lets an Accessibility service touch other
 * apps, which is why the user has to switch this on in Settings > Accessibility.
 */
class ScrollAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ScrollAccessibilityService? = null
            private set

        /** TikTok (global + Asia), TikTok Lite, Douyin. */
        private val SHORT_VIDEO_APPS = setOf(
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.zhiliaoapp.musically.go",
            "com.ss.android.ugc.aweme",
            "com.ss.android.ugc.aweme.lite"
        )

        private val COLOR_NO_HAND = Color.argb(140, 160, 160, 160)
        private val COLOR_HAND = Color.rgb(46, 204, 113)
        private val COLOR_GESTURE = Color.rgb(123, 107, 255)
    }

    private var dot: View? = null
    private var dotShape: GradientDrawable? = null
    private var handSeen = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        hideDot()
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        hideDot()
        instance = null
        super.onDestroy()
    }

    fun isShortVideoAppInFront(): Boolean {
        val pkg = try {
            rootInActiveWindow?.packageName?.toString()
        } catch (e: Exception) {
            null
        }
        return pkg != null && pkg in SHORT_VIDEO_APPS
    }

    /** up = true swipes the feed up (next video). */
    fun swipe(up: Boolean) {
        val m = resources.displayMetrics
        val x = m.widthPixels * 0.5f
        val low = m.heightPixels * 0.72f
        val high = m.heightPixels * 0.28f
        val path = Path().apply {
            if (up) { moveTo(x, low); lineTo(x, high) } else { moveTo(x, high); lineTo(x, low) }
        }
        dispatch(path, 220L)
    }

    /** Single tap in the middle of the video = pause / play in TikTok. */
    fun tapCenter() {
        val m = resources.displayMetrics
        val path = Path().apply { moveTo(m.widthPixels * 0.5f, m.heightPixels * 0.45f) }
        dispatch(path, 40L)
    }

    private fun dispatch(path: Path, durationMs: Long) {
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        dispatchGesture(gesture, null, null)
    }

    // ---------------------------------------------------------------- Tracking dot

    /** Small dot at the left edge: grey = no hand, green = hand seen, purple flash = gesture. */
    fun showDot() {
        if (dot != null) return
        val d = resources.displayMetrics.density
        val size = (16 * d).toInt()
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(COLOR_NO_HAND)
            setStroke((1.5f * d).toInt(), Color.argb(160, 0, 0, 0))
        }
        val view = View(this).apply { background = shape }
        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = (6 * d).toInt()
        }
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(view, params)
            dot = view
            dotShape = shape
            handSeen = false
        } catch (_: Exception) {
        }
    }

    fun hideDot() {
        val view = dot ?: return
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(view)
        } catch (_: Exception) {
        }
        dot = null
        dotShape = null
    }

    fun setHandSeen(seen: Boolean) {
        handSeen = seen
        dotShape?.setColor(if (seen) COLOR_HAND else COLOR_NO_HAND)
    }

    fun flashDot() {
        val view = dot ?: return
        dotShape?.setColor(COLOR_GESTURE)
        view.animate().cancel()
        view.scaleX = 1.8f
        view.scaleY = 1.8f
        view.animate().scaleX(1f).scaleY(1f).setDuration(350).withEndAction {
            dotShape?.setColor(if (handSeen) COLOR_HAND else COLOR_NO_HAND)
        }.start()
    }
}
