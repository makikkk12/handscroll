package com.maki.handscroll

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

/**
 * Performs the actual swipes and taps on screen.
 * Android only lets an Accessibility service touch other apps, which is why
 * the user has to switch this on in Settings > Accessibility.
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
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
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
}
