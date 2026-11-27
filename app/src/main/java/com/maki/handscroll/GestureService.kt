package com.maki.handscroll

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.util.Size
import android.view.Surface
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Runs in the background (with a notification) while you watch TikTok.
 * Reads the front camera, finds your hand with MediaPipe, and asks the
 * accessibility service to swipe when it sees a gesture.
 */
class GestureService : LifecycleService() {

    companion object {
        @Volatile
        var isRunning = false
            private set

        const val ACTION_STOP = "com.maki.handscroll.STOP"
        private const val CHANNEL_ID = "handscroll"
        private const val NOTIF_ID = 1
        private const val TAG = "HandScroll"
        private const val MODEL = "hand_landmarker.task"
    }

    private lateinit var prefs: Prefs
    private lateinit var analysisExecutor: ExecutorService
    private val detector = HandGestureDetector()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var landmarker: HandLandmarker? = null
    private var lastTimestamp = 0L

    @Volatile
    private var lastHandSeen = false

    @Volatile
    private var closed = false

    private val powerManager by lazy { getSystemService(POWER_SERVICE) as PowerManager }

    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        analysisExecutor = Executors.newSingleThreadExecutor()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (isRunning) return START_NOT_STICKY

        try {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                buildNotification(getString(R.string.notif_watching)),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
            )
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
            fail(getString(R.string.err_start))
            return START_NOT_STICKY
        }

        isRunning = true
        if (prefs.showDot) ScrollAccessibilityService.instance?.showDot()
        if (setupLandmarker()) startCamera()
        return START_NOT_STICKY
    }

    // ---------------------------------------------------------------- MediaPipe

    private fun setupLandmarker(): Boolean {
        return try {
            val base = BaseOptions.builder()
                .setModelAssetPath(MODEL)
                .setDelegate(Delegate.CPU)
                .build()
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                // Lower than the defaults so hands are still found in dim light or with blur.
                .setMinHandDetectionConfidence(0.35f)
                .setMinHandPresenceConfidence(0.35f)
                .setMinTrackingConfidence(0.35f)
                .setResultListener { result, _ -> onResult(result) }
                .setErrorListener { e -> Log.e(TAG, "MediaPipe error", e) }
                .build()
            landmarker = HandLandmarker.createFromOptions(this, options)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Hand model failed to load", e)
            fail(getString(R.string.err_model))
            false
        }
    }

    // ---------------------------------------------------------------- Camera

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (closed) return@addListener
            try {
                val provider = future.get()
                val resolution = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolution)
                    .setTargetRotation(Surface.ROTATION_0) // phone held upright
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { image -> analyze(image) }

                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (e: Exception) {
                Log.e(TAG, "Camera failed", e)
                fail(getString(R.string.err_camera))
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyze(image: ImageProxy) {
        try {
            if (closed) return
            val lm = landmarker ?: return

            // Rotate the frame upright so "up" in the image is "up" for you.
            val raw = image.toBitmap()
            val matrix = Matrix().apply {
                postRotate(image.imageInfo.rotationDegrees.toFloat())
                postScale(-1f, 1f) // mirror, like a selfie
            }
            val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)

            var ts = SystemClock.uptimeMillis()
            if (ts <= lastTimestamp) ts = lastTimestamp + 1
            lastTimestamp = ts

            lm.detectAsync(BitmapImageBuilder(upright).build(), ts)
        } catch (e: Exception) {
            Log.w(TAG, "Frame skipped", e)
        } finally {
            image.close()
        }
    }

    private fun onResult(result: HandLandmarkerResult) {
        if (closed) return
        if (!powerManager.isInteractive) { // screen off: do nothing
            detector.reset()
            return
        }
        val hand = result.landmarks().firstOrNull()
        val seen = hand != null
        if (seen != lastHandSeen) {
            lastHandSeen = seen
            mainHandler.post { if (!closed) ScrollAccessibilityService.instance?.setHandSeen(seen) }
        }
        val points = hand?.map { it.x() to it.y() }
        val gesture = detector.update(
            points,
            SystemClock.uptimeMillis(),
            prefs.swipeThreshold,
            prefs.fistPause
        ) ?: return
        mainHandler.post { perform(gesture) }
    }

    // ---------------------------------------------------------------- Actions

    private fun perform(gesture: Gesture) {
        if (closed) return
        val access = ScrollAccessibilityService.instance
        if (access == null) {
            updateNotification(getString(R.string.notif_need_access))
            return
        }
        if (!prefs.allApps && !access.isShortVideoAppInFront()) return

        val label = when (gesture) {
            Gesture.NEXT -> { access.swipe(up = true); getString(R.string.g_next) }
            Gesture.PREVIOUS -> { access.swipe(up = false); getString(R.string.g_prev) }
            Gesture.PAUSE -> { access.tapCenter(); getString(R.string.g_pause) }
        }
        buzz()
        access.flashDot()
        updateNotification(getString(R.string.notif_last, label))
    }

    private fun buzz() {
        try {
            vibrator?.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
    }

    // ---------------------------------------------------------------- Notification

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val stopIntent = Intent(this, GestureService::class.java).setAction(ACTION_STOP)
        val stopPi = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_hand)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, getString(R.string.stop), stopPi)
            .build()
    }

    private fun updateNotification(text: String) {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIF_ID, buildNotification(text))
    }

    private fun fail(message: String) {
        mainHandler.post {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    // ---------------------------------------------------------------- Cleanup

    override fun onDestroy() {
        closed = true
        isRunning = false
        ScrollAccessibilityService.instance?.hideDot()
        super.onDestroy() // releases the camera
        val lm = landmarker
        landmarker = null
        analysisExecutor.execute {
            try { lm?.close() } catch (_: Exception) { }
        }
        analysisExecutor.shutdown()
    }
}
