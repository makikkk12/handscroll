package com.maki.handscroll

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("handscroll", Context.MODE_PRIVATE)

    /** 1 (needs a big hand movement) .. 10 (a small movement is enough). */
    var sensitivity: Int
        get() = sp.getInt("sensitivity", 5)
        set(v) = sp.edit().putInt("sensitivity", v.coerceIn(1, 10)).apply()

    /** Also work in Reels, Shorts, etc. — not just TikTok. */
    var allApps: Boolean
        get() = sp.getBoolean("all_apps", false)
        set(v) = sp.edit().putBoolean("all_apps", v).apply()

    /** Make a fist to pause / play. */
    var fistPause: Boolean
        get() = sp.getBoolean("fist_pause", true)
        set(v) = sp.edit().putBoolean("fist_pause", v).apply()

    /** Small dot on screen showing whether a hand is being tracked. */
    var showDot: Boolean
        get() = sp.getBoolean("show_dot", true)
        set(v) = sp.edit().putBoolean("show_dot", v).apply()

    /** How far the palm must travel, as a fraction of the camera frame height. */
    val swipeThreshold: Float
        get() = 0.30f - (sensitivity.coerceIn(1, 10) - 1) * 0.025f
}
