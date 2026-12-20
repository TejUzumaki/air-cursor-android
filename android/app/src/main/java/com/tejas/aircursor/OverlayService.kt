package com.tejas.aircursor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout

class OverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var cursorView: ImageView? = null
    private var container: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var webView: WebView? = null

    companion object {
        var instance: OverlayService? = null
        private const val ACTION_STOP = "com.tejas.aircursor.STOP"
        private const val TAG = "OverlayService"
        // Auto-filled from your hub remote by Step 4. If unreachable, falls back to the bundled copy.
        private const val REMOTE_URL = "https://TejUzumaki.github.io/air-cursor-android/index.html"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val channelId = "air_cursor_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Air Cursor", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val stopIntent = Intent(this, OverlayService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Air Cursor is Running")
            .setContentText("Hand tracking is active in the background.")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                "Stop", stopPending).build())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        } else {
            startForeground(1, notification)
        }

        // 1. Cursor overlay (no NO_LIMITS flag, so it stays on screen)
        cursorView = ImageView(this).apply { setImageResource(R.drawable.cursor) }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        layoutParams?.x = 0
        layoutParams?.y = 0
        try { windowManager?.addView(cursorView, layoutParams) }
        catch (e: Exception) { Log.e(TAG, "Cursor overlay failed: ${e.message}") }

        // 2. Transparent, click-through WebView container
        container = LinearLayout(this)
        val containerParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        )
        try { windowManager?.addView(container, containerParams) }
        catch (e: Exception) { Log.e(TAG, "WebView container failed: ${e.message}") }

        // 3. WebView with service context; remote debug only in debug builds
        webView = WebView(this)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        webView!!.settings.javaScriptEnabled = true
        webView!!.settings.domStorageEnabled = true
        webView!!.settings.cacheMode = WebSettings.LOAD_DEFAULT

        webView!!.webViewClient = object : WebViewClient() {
            private var fellBack = false
            override fun onReceivedError(view: WebView?, request: android.webkit.WebResourceRequest?, error: android.webkit.WebResourceError?) {
                super.onReceivedError(view, request, error)
                Log.e(TAG, "WebView error: ${error?.description}")
                if (!fellBack && request?.isForMainFrame == true && view != null) {
                    fellBack = true
                    view.loadUrl("file:///android_asset/index.html")
                }
            }
        }
        webView!!.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                Handler(Looper.getMainLooper()).post {
                    val granted = request.resources.filter { it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }
                    if (granted.isNotEmpty()) request.grant(granted.toTypedArray()) else request.deny()
                }
            }
        }
        webView!!.addJavascriptInterface(AirCursorBridge(), "AndroidCursor")
        webView!!.loadUrl(REMOTE_URL)
        container?.addView(webView)
    }

    fun updateCursor(x: Float, y: Float) {
        cursorView?.post {
            val metrics = resources.displayMetrics
            layoutParams?.x = x.toInt().coerceIn(0, metrics.widthPixels)
            layoutParams?.y = y.toInt().coerceIn(0, metrics.heightPixels)
            try { windowManager?.updateViewLayout(cursorView, layoutParams) }
            catch (e: Exception) { Log.e(TAG, "Cursor move failed: ${e.message}") }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        try { windowManager?.removeView(cursorView) }
        catch (e: Exception) { Log.e(TAG, "Cursor remove failed: ${e.message}") }
        try { windowManager?.removeView(container) }
        catch (e: Exception) { Log.e(TAG, "Container remove failed: ${e.message}") }
        webView?.apply {
            loadUrl("about:blank")
            destroy()
        }
        webView = null
    }
}
