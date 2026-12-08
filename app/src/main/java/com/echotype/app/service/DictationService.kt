package com.echotype.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.echotype.app.MainActivity
import com.echotype.app.Prefs
import com.echotype.app.R
import com.echotype.app.audio.Recorder
import com.echotype.app.net.LlmCleanup
import com.echotype.app.whisper.WhisperHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DictationService : Service() {

    companion object {
        const val ACTION_START = "com.echotype.action.START"
        const val ACTION_STOP = "com.echotype.action.STOP"
        const val ACTION_TOGGLE = "com.echotype.action.TOGGLE"
        const val EVT_STATE = "com.echotype.evt.STATE"
        const val EVT_TEXT = "com.echotype.evt.TEXT"
        const val EXTRA_RECORDING = "recording"
        const val EXTRA_STATUS = "status"
        const val EXTRA_TEXT = "text"
        private const val CHANNEL = "dictation"
        private const val NOTIF_ID = 41

        @Volatile
        var isRecording: Boolean = false
            private set

        fun start(ctx: Context, action: String): Boolean {
            val i = Intent(ctx, DictationService::class.java).setAction(action)
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
                else ctx.startService(i)
                true
            } catch (t: Throwable) {
                // Android 12+ refuses a foreground start from the background.
                false
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val recorder = Recorder()
    private lateinit var prefs: Prefs

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> if (isRecording) stopRecording() else beginRecording()
            ACTION_START -> if (!isRecording) beginRecording()
            ACTION_STOP -> if (isRecording) stopRecording()
            else -> if (!isRecording) beginRecording()
        }
        return START_NOT_STICKY
    }

    private fun beginRecording() {
        ServiceCompat.startForeground(
            this, NOTIF_ID, notification("Listening…", "Tap to stop and type"),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        )
        val ok = recorder.start()
        isRecording = ok
        if (!ok) {
            broadcastState(false, "Microphone could not start")
            stopSelf()
            return
        }
        broadcastState(true, "Listening")
        OverlayService.setBubbleRecording(true)
    }

    private fun stopRecording() {
        isRecording = false
        OverlayService.setBubbleRecording(false)
        broadcastState(false, "Transcribing…")
        updateNotification("Transcribing…", "Working on-device")

        scope.launch {
            try {
                val samples = recorder.stop()
                if (samples.size < 8000) {
                    broadcastState(false, "Too short — hold and speak again")
                    stopSelf()
                    return@launch
                }
                if (!prefs.modelReady()) {
                    broadcastState(false, "Download the model in Settings first")
                    stopSelf()
                    return@launch
                }
                val engine = WhisperHolder.get(this@DictationService, prefs.threads)
                val (_, words) = engine.transcribe(samples, prefs.language, prefs.translate)
                var text = words.joinToString(" ") { it.text }.trim()
                if (text.isEmpty()) {
                    broadcastState(false, "Nothing recognised")
                    stopSelf()
                    return@launch
                }
                if (prefs.autoPunct && (prefs.groqKey.isNotEmpty() || prefs.openRouterKey.isNotEmpty())) {
                    val cleaned = LlmCleanup.cleanupText(prefs, text)
                    if (!cleaned.isNullOrBlank()) text = cleaned
                }
                val inserted = TypeAccessibilityService.instance?.insertText(text) ?: false
                broadcastText(text, inserted)
                broadcastState(false, if (inserted) "Inserted" else "Copied to app only — grant Accessibility")
            } catch (t: Throwable) {
                broadcastState(false, "Failed: ${t.message ?: "unknown error"}")
            } finally {
                stopSelf()
            }
        }
    }

    private fun broadcastState(recording: Boolean, status: String) {
        isRecording = recording
        sendBroadcast(
            Intent(EVT_STATE).setPackage(packageName)
                .putExtra(EXTRA_RECORDING, recording)
                .putExtra(EXTRA_STATUS, status)
        )
        if (recording) updateNotification("Listening…", "Tap the mic again to stop")
    }

    private fun broadcastText(text: String, inserted: Boolean) {
        sendBroadcast(
            Intent(EVT_TEXT).setPackage(packageName)
                .putExtra(EXTRA_TEXT, text)
                .putExtra("inserted", inserted)
        )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, "Dictation", NotificationManager.IMPORTANCE_LOW)
            ch.description = "Shown while EchoType is listening"
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun notification(title: String, body: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification(title: String, body: String) {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, notification(title, body))
        } catch (t: Throwable) { }
    }

    override fun onDestroy() {
        isRecording = false
        OverlayService.setBubbleRecording(false)
        scope.cancel()
        super.onDestroy()
    }
}
