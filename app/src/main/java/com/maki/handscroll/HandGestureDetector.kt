package com.maki.handscroll

import kotlin.math.hypot

enum class Gesture { NEXT, PREVIOUS, PAUSE }

/**
 * Turns a stream of hand landmarks into gestures.
 *
 *  - Hand moves UP quickly   -> NEXT video     (like flicking the screen up)
 *  - Hand moves DOWN quickly -> PREVIOUS video
 *  - Fist held briefly       -> PAUSE / PLAY
 *
 * Landmarks are MediaPipe's 21 hand points, normalized 0..1 in an upright image
 * (y grows downward).
 *
 * Forgiving on purpose:
 *  - a quick flick often carries the hand out of the camera view, so a movement
 *    that was heading clearly up/down when the hand vanished still counts;
 *  - a few dropped frames (motion blur, dim light) don't reset the movement.
 */
class HandGestureDetector {

    private data class Sample(val t: Long, val y: Float)

    private val history = ArrayDeque<Sample>()
    private var lastSwipeAt = 0L
    private var lastSwipeDir = 0          // -1 = up (next), +1 = down (previous)
    private var fistSince = 0L
    private var lastPauseAt = 0L
    private var missedFrames = 0

    fun reset() {
        history.clear()
        fistSince = 0L
        missedFrames = 0
    }

    /**
     * @param points 21 (x, y) landmarks, or null when no hand is visible
     * @param now monotonic time in ms
     * @param threshold how far (fraction of frame height) the palm must travel
     * @param fistEnabled whether a fist should pause/play
     */
    fun update(
        points: List<Pair<Float, Float>>?,
        now: Long,
        threshold: Float,
        fistEnabled: Boolean
    ): Gesture? {
        if (points == null || points.size < 21) return onHandMissing(now, threshold)
        missedFrames = 0

        // ---- Fist = pause / play ----
        if (fistEnabled && isFist(points)) {
            history.clear()
            if (fistSince == 0L) fistSince = now
            if (now - fistSince >= FIST_HOLD_MS && now - lastPauseAt >= PAUSE_COOLDOWN_MS) {
                lastPauseAt = now
                fistSince = Long.MAX_VALUE // open the hand before another pause can fire
                return Gesture.PAUSE
            }
            return null
        }
        fistSince = 0L

        // ---- Vertical swipe ----
        val y = PALM.map { points[it].second }.average().toFloat()
        history.addLast(Sample(now, y))
        prune(now)
        if (history.size < 2) return null

        val dy = y - history.first().y
        val dir = when {
            dy <= -threshold -> -1
            dy >= threshold -> 1
            else -> 0
        }
        return if (dir == 0) null else fire(dir, now)
    }

    /** Hand not found this frame. */
    private fun onHandMissing(now: Long, threshold: Float): Gesture? {
        fistSince = 0L
        missedFrames++

        // First missed frame: did the hand just fly out of view mid-swipe?
        if (missedFrames == 1 && history.size >= 2) {
            val last = history.last()
            val first = history.first()
            val dy = last.y - first.y
            val recent = now - last.t <= EXIT_RECENT_MS
            if (recent) {
                // Downward needs more: dropping your hand to rest also leaves the frame.
                val dir = when {
                    dy <= -threshold * EXIT_FRACTION_UP -> -1
                    dy >= threshold * EXIT_FRACTION_DOWN -> 1
                    else -> 0
                }
                if (dir != 0) return fire(dir, now)
            }
        }

        // Keep the movement through a few dropped frames, then forget it.
        if (missedFrames >= MAX_MISSED_FRAMES) history.clear() else prune(now)
        return null
    }

    private fun fire(dir: Int, now: Long): Gesture? {
        // Ignore the "return" motion right after a swipe (hand coming back down).
        val cooldown = if (dir == lastSwipeDir) SAME_DIR_COOLDOWN_MS else OPPOSITE_DIR_COOLDOWN_MS
        history.clear()
        if (now - lastSwipeAt < cooldown) return null
        lastSwipeAt = now
        lastSwipeDir = dir
        return if (dir < 0) Gesture.NEXT else Gesture.PREVIOUS
    }

    private fun prune(now: Long) {
        while (history.isNotEmpty() && now - history.first().t > WINDOW_MS) history.removeFirst()
    }

    /** All four fingertips closer to the wrist than their middle joints. */
    private fun isFist(p: List<Pair<Float, Float>>): Boolean {
        val wrist = p[0]
        fun dist(i: Int) = hypot(p[i].first - wrist.first, p[i].second - wrist.second)
        return FINGERS.all { (tip, pip) -> dist(tip) < dist(pip) }
    }

    companion object {
        private const val WINDOW_MS = 600L
        private const val SAME_DIR_COOLDOWN_MS = 650L
        private const val OPPOSITE_DIR_COOLDOWN_MS = 1200L
        private const val FIST_HOLD_MS = 450L
        private const val PAUSE_COOLDOWN_MS = 1500L

        /** Dropped frames tolerated before the movement is forgotten. */
        private const val MAX_MISSED_FRAMES = 4

        /** A hand that vanished mid-swipe counts if it had covered this share of the distance... */
        private const val EXIT_FRACTION_UP = 0.55f
        private const val EXIT_FRACTION_DOWN = 0.85f

        /** ...and was last seen this recently. */
        private const val EXIT_RECENT_MS = 250L

        /** Wrist + the four knuckles: a stable "palm center". */
        private val PALM = intArrayOf(0, 5, 9, 13, 17)

        /** (fingertip, middle joint) for index, middle, ring, pinky. */
        private val FINGERS = listOf(8 to 6, 12 to 10, 16 to 14, 20 to 18)
    }
}
