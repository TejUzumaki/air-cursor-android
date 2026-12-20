package com.tejas.aircursor

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        statusText = TextView(this).apply {
            text = "Air Cursor v2.1 - initializing..."
            textSize = 20f
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(20, 200, 20, 20)
        }
        setContentView(statusText)
    }

    override fun onResume() {
        super.onResume()
        checkAndInit()
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        return enabled.any { it.resolveInfo.serviceInfo.packageName == packageName }
    }

    private fun checkAndInit() {
        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "Grant 'Display over other apps', then come back."
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            statusText.text = "Grant Camera permission, then come back."
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 101)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                statusText.text = "Grant Notification permission, then come back."
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
                return
            }
        }

        if (!isAccessibilityEnabled()) {
            statusText.text = "Now enable 'Air Cursor' in Accessibility settings, then come back."
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }

        statusText.text = "Permissions OK. Starting Air Cursor..."
        startService(Intent(this, OverlayService::class.java))
        finish()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        if (granted) {
            // Re-run OUTSIDE the callback stack so a synchronous system
            // callback can never recurse into a StackOverflowError.
            mainHandler.post { checkAndInit() }
        } else {
            // DENIED = STOP. Never re-request from inside the callback.
            statusText.text = "Permission denied. HyperOS may be blocking the dialog - open App info > Permissions and allow Camera manually, then reopen."
        }
    }
}
