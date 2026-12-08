package com.echotype.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.echotype.app.Prefs
import com.echotype.app.R

/** The floating mic bubble that sits over other apps. */
class OverlayService : Service() {

    companion object {
        private const val CHANNEL = "bubble"
        private const val NOTIF_ID = 42

        @Volatile
        private var bubble: FrameLayout? = null

        fun start(ctx: Context) {
            val i = Intent(ctx, OverlayService::class.java)
            try {
                ContextCompat.startForegroundService(ctx, i)
            } catch (t: Throwable) { }
        }

        fun setBubbleRecording(recording: Boolean) {
            bubble?.post {
                bubble?.background = ContextCompat.getDrawable(
                    bubble!!.context,
                    if (recording) R.drawable.bg_mic_rec else R.drawable.bg_bubble
                )
            }
        }
    }

    private lateinit var wm: WindowManager
    private var view: FrameLayout? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()
        showBubble()
    }

    private fun startAsForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, "Floating mic", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, com.echotype.app.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Floating mic is on")
            .setContentText("Tap the bubble to dictate into any app")
            .setOngoing(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, n, type)
        } catch (t: Throwable) { }
    }

    private fun showBubble() {
        if (view != null) return
        val size = (62 * resources.displayMetrics.density).toInt()
        val root = FrameLayout(this)
        val icon = ImageView(this)
        icon.setImageResource(R.drawable.ic_mic)
        icon.setPadding(size / 3, size / 3, size / 3, size / 3)
        root.addView(icon, FrameLayout.LayoutParams(size, size))
        root.background = ContextCompat.getDrawable(this, R.drawable.bg_bubble)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE

        val lp = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = 24
        lp.y = 380

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false

        root.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = lp.x; startY = lp.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (Math.abs(dx) > 12 || Math.abs(dy) > 12) dragged = true
                    if (dragged) {
                        lp.x = (startX + dx).toInt()
                        lp.y = (startY + dy).toInt()
                        try { wm.updateViewLayout(root, lp) } catch (t: Throwable) { }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) DictationService.start(this, DictationService.ACTION_TOGGLE)
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(root, lp)
            view = root
            bubble = root
        } catch (t: Throwable) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopSelf()
            return START_NOT_STICKY
        }
        showBubble()
        return START_STICKY
    }

    override fun onDestroy() {
        view?.let { try { wm.removeView(it) } catch (t: Throwable) { } }
        view = null
        bubble = null
        Prefs(this).overlayOn = false
        super.onDestroy()
    }
}
