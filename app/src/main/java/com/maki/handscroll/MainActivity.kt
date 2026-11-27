package com.maki.handscroll

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs

    private lateinit var cameraStatus: TextView
    private lateinit var cameraButton: Button
    private lateinit var accessStatus: TextView
    private lateinit var accessButton: Button
    private lateinit var notifRow: View
    private lateinit var notifStatus: TextView
    private lateinit var notifButton: Button
    private lateinit var sensitivityLabel: TextView
    private lateinit var startButton: Button
    private lateinit var hint: TextView

    private val handler = Handler(Looper.getMainLooper())

    private val askCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        cameraStatus = findViewById(R.id.cameraStatus)
        cameraButton = findViewById(R.id.cameraButton)
        accessStatus = findViewById(R.id.accessStatus)
        accessButton = findViewById(R.id.accessButton)
        notifRow = findViewById(R.id.notifRow)
        notifStatus = findViewById(R.id.notifStatus)
        notifButton = findViewById(R.id.notifButton)
        sensitivityLabel = findViewById(R.id.sensitivityLabel)
        startButton = findViewById(R.id.startButton)
        hint = findViewById(R.id.hint)

        cameraButton.setOnClickListener { askCamera.launch(Manifest.permission.CAMERA) }

        accessButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.appInfoButton).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifButton.setOnClickListener {
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            notifRow.visibility = View.GONE
        }

        val seek = findViewById<SeekBar>(R.id.sensitivity)
        seek.progress = prefs.sensitivity - 1
        showSensitivity(prefs.sensitivity)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                prefs.sensitivity = value + 1
                showSensitivity(value + 1)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })

        findViewById<MaterialSwitch>(R.id.fistSwitch).apply {
            isChecked = prefs.fistPause
            setOnCheckedChangeListener { _, on -> prefs.fistPause = on }
        }
        findViewById<MaterialSwitch>(R.id.dotSwitch).apply {
            isChecked = prefs.showDot
            setOnCheckedChangeListener { _, on ->
                prefs.showDot = on
                val access = ScrollAccessibilityService.instance
                if (on && GestureService.isRunning) access?.showDot() else access?.hideDot()
            }
        }
        findViewById<MaterialSwitch>(R.id.allAppsSwitch).apply {
            isChecked = prefs.allApps
            setOnCheckedChangeListener { _, on -> prefs.allApps = on }
        }

        startButton.setOnClickListener { toggle() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun toggle() {
        if (GestureService.isRunning) {
            stopService(Intent(this, GestureService::class.java))
        } else {
            if (!hasCamera() || !isAccessibilityOn()) {
                refresh()
                return
            }
            ContextCompat.startForegroundService(this, Intent(this, GestureService::class.java))
        }
        handler.postDelayed({ refresh() }, 600)
    }

    private fun refresh() {
        val cam = hasCamera()
        cameraStatus.text = getString(if (cam) R.string.step_camera_ok else R.string.step_camera)
        cameraButton.visibility = if (cam) View.GONE else View.VISIBLE

        val access = isAccessibilityOn()
        accessStatus.text = getString(if (access) R.string.step_access_ok else R.string.step_access)
        accessButton.visibility = if (access) View.GONE else View.VISIBLE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notif = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            notifStatus.text = getString(if (notif) R.string.step_notif_ok else R.string.step_notif)
            notifButton.visibility = if (notif) View.GONE else View.VISIBLE
        }

        val ready = cam && access
        val running = GestureService.isRunning
        startButton.isEnabled = ready || running
        startButton.text = getString(if (running) R.string.stop else R.string.start)
        hint.text = getString(
            when {
                running -> R.string.hint_running
                ready -> R.string.hint_ready
                else -> R.string.hint_setup
            }
        )
    }

    private fun showSensitivity(value: Int) {
        sensitivityLabel.text = getString(R.string.sensitivity_label, value)
    }

    private fun hasCamera() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun isAccessibilityOn(): Boolean {
        if (ScrollAccessibilityService.instance != null) return true
        val mine = ComponentName(this, ScrollAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == mine }
    }
}
