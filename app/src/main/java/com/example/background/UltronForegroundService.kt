package com.example.background

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.OrbState
import com.example.core.PreferredLanguage
import com.example.core.UltronRuntimeBus
import com.example.voice.UltronVoiceSystem
import com.example.wakeword.WakeWordEngine

class UltronForegroundService : Service() {

    private var wakeWordEngine: WakeWordEngine? = null
    private var wakePhrase: String = "Hey ULTRON"
    private var isPaused: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val voiceSystem = UltronVoiceSystem.get(this)

        wakeWordEngine = WakeWordEngine(
            context = this,
            audioSession = voiceSystem.audioSession,
            onWakeDetected = { trailing ->
                val prefs = voiceSystem.globalVoice.prefs.value
                if (prefs.wakeWordSoundEnabled) {
                    voiceSystem.audioSession.playActivationChime()
                }
                UltronRuntimeBus.orbState.value = OrbState.LISTENING
                UltronRuntimeBus.lastStatusText.value = if (trailing.isBlank()) {
                    "මම සූදානම්. විධානය කියන්න..."
                } else {
                    "විධානය ලැබුණා..."
                }

                // Speak confirmation in the globally selected male AI voice (e.g., JARVIS)
                // only when Stage A heard the wake phrase alone without a trailing command.
                if (trailing.isBlank()) {
                    val readyMsg = when (prefs.preferredLanguage) {
                        PreferredLanguage.ENGLISH -> "I'm ready."
                        else -> "මම සූදානම්."
                    }
                    voiceSystem.globalVoice.speak(readyMsg)
                }

                UltronRuntimeBus.wakeWordDetected.tryEmit(trailing)
                val openIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_WAKE_TRIGGERED, true)
                    putExtra(EXTRA_WAKE_COMMAND, trailing)
                }
                runCatching { startActivity(openIntent) }
            },
            onErrorSi = { msg ->
                UltronRuntimeBus.lastStatusText.value = msg
                updateNotification(msg)
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                wakeWordEngine?.stop()
                UltronRuntimeBus.serviceRunning.value = false
                UltronRuntimeBus.servicePaused.value = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                isPaused = true
                wakeWordEngine?.setPaused(true)
                UltronRuntimeBus.servicePaused.value = true
                updateNotification("ULTRON විරාමයක (Paused)")
                return START_STICKY
            }
            ACTION_RESUME -> {
                isPaused = false
                wakeWordEngine?.setPaused(false)
                UltronRuntimeBus.servicePaused.value = false
                updateNotification("'$wakePhrase' සඳහා සවන් දෙමින් පවතී (Local Mic Active)")
                return START_STICKY
            }
            else -> {
                wakePhrase = intent?.getStringExtra(EXTRA_WAKE_PHRASE).orEmpty().ifBlank { "Hey ULTRON" }
                val hasMic = ContextCompat.checkSelfPermission(
                    this, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                val notification = buildNotification(
                    if (hasMic) "'$wakePhrase' සඳහා සවන් දෙමින් පවතී (Local Mic)"
                    else "මයික්‍රොෆෝන අවසරය නොමැත — ULTRON විවෘත කරන්න"
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    if (hasMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }

                UltronRuntimeBus.serviceRunning.value = true
                UltronRuntimeBus.servicePaused.value = false
                if (hasMic) {
                    wakeWordEngine?.start(wakePhrase)
                } else {
                    UltronRuntimeBus.lastStatusText.value = "Wake-Word සඳහා මයික්‍රොෆෝන අවසරය අවශ්‍යයි."
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        wakeWordEngine?.stop()
        UltronRuntimeBus.serviceRunning.value = false
        UltronRuntimeBus.servicePaused.value = false
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_assistant),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_assistant_desc)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val openPending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val toggleActionIntent = Intent(this, UltronForegroundService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this,
            1,
            toggleActionIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopPending = PendingIntent.getService(
            this,
            2,
            Intent(this, UltronForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ULTRON • පුද්ගලික AI සහායක")
            .setContentText(contentText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                0,
                if (isPaused) getString(R.string.action_resume) else getString(R.string.action_pause),
                togglePending
            )
            .addAction(0, getString(R.string.action_stop), stopPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "ultron_assistant_channel"
        const val NOTIFICATION_ID = 4101
        const val ACTION_START = "com.example.ultron.START"
        const val ACTION_PAUSE = "com.example.ultron.PAUSE"
        const val ACTION_RESUME = "com.example.ultron.RESUME"
        const val ACTION_STOP = "com.example.ultron.STOP"
        const val EXTRA_WAKE_PHRASE = "extra_wake_phrase"
        const val EXTRA_WAKE_TRIGGERED = "extra_wake_triggered"
        const val EXTRA_WAKE_COMMAND = "extra_wake_command"

        fun start(context: Context, wakePhrase: String) {
            val intent = Intent(context, UltronForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_WAKE_PHRASE, wakePhrase)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pause(context: Context) {
            val intent = Intent(context, UltronForegroundService::class.java).apply { action = ACTION_PAUSE }
            context.startService(intent)
        }

        fun resume(context: Context) {
            val intent = Intent(context, UltronForegroundService::class.java).apply { action = ACTION_RESUME }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, UltronForegroundService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }
}
