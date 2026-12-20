package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.OrbState
import com.example.core.UltronRuntimeBus
import com.example.voice.UltronVoiceSystem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

class FloatingOrbService : Service() {

    private var windowManager: WindowManager? = null
    private var orbView: FloatingOrbView? = null
    private var panelView: LinearLayout? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var voiceBadgeTextView: TextView? = null
    private var statusTextView: TextView? = null
    private var previewTextView: TextView? = null
    private var progressTextView: TextView? = null
    private var cancelTaskBtn: Button? = null
    private var panelVisible = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        setupOrbOverlay()
        observeRuntimeState()
        UltronRuntimeBus.overlayRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun observeRuntimeState() {
        val voiceSystem = UltronVoiceSystem.get(this)

        scope.launch {
            combine(
                UltronRuntimeBus.orbState,
                voiceSystem.recognition.isListening,
                voiceSystem.recognition.isRecovering,
                voiceSystem.globalVoice.isSpeaking,
            ) { busState, cmdListening, recovering, speaking ->
                when {
                    recovering -> OrbState.RECOVERING
                    speaking -> OrbState.SPEAKING
                    cmdListening -> OrbState.LISTENING
                    // Guard against stale LISTENING state when mic is actually idle
                    busState == OrbState.LISTENING && !UltronRuntimeBus.micListening.value -> OrbState.IDLE
                    else -> busState
                }
            }.collectLatest { realState ->
                orbView?.state = realState
            }
        }
        scope.launch {
            UltronRuntimeBus.audioLevel.collectLatest { level ->
                orbView?.audioLevel = level
            }
        }
        scope.launch {
            voiceSystem.globalVoice.activeVoiceLabel.collectLatest { label ->
                voiceBadgeTextView?.text = "හඬ: $label"
            }
        }
        scope.launch {
            UltronRuntimeBus.lastStatusText.collectLatest { msg ->
                statusTextView?.text = msg
            }
        }
        scope.launch {
            UltronRuntimeBus.lastPreviewText.collectLatest { preview ->
                previewTextView?.text = preview
                previewTextView?.visibility = if (preview.isBlank()) View.GONE else View.VISIBLE
            }
        }
        scope.launch {
            UltronRuntimeBus.taskProgressText.collectLatest { progress ->
                progressTextView?.text = progress
                progressTextView?.visibility = if (progress.isBlank()) View.GONE else View.VISIBLE
            }
        }
        scope.launch {
            UltronRuntimeBus.taskActive.collectLatest { active ->
                cancelTaskBtn?.visibility = if (active) View.VISIBLE else View.GONE
            }
        }
    }

    private fun setupOrbOverlay() {
        val density = resources.displayMetrics.density
        val orbSizePx = (64 * density).toInt()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            orbSizePx,
            orbSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (18 * density).toInt()
            y = (220 * density).toInt()
        }
        orbParams = params

        val view = FloatingOrbView(this)
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = (initX + dx).coerceAtLeast(0)
                    params.y = (initY + dy).coerceAtLeast((48 * density).toInt())
                    try {
                        windowManager?.updateViewLayout(view, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel()
                    true
                }
                else -> false
            }
        }
        orbView = view
        try {
            windowManager?.addView(view, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun togglePanel() {
        if (panelVisible) hidePanel() else showPanel()
    }

    private fun showPanel() {
        if (panelVisible) return
        val voiceSystem = UltronVoiceSystem.get(this)
        val density = resources.displayMetrics.density
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#EE0E0E14"))
            cornerRadius = 24f * density
            setStroke((1.5f * density).toInt(), Color.parseColor("#AAFF2A3A"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            val pad = (16 * density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "ULTRON"
            setTextColor(Color.parseColor("#FFFF2A3A"))
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.2f
        }

        val voiceBadge = TextView(this).apply {
            text = "හඬ: ${voiceSystem.globalVoice.activeVoiceLabel.value}"
            setTextColor(Color.parseColor("#FFFFB020"))
            textSize = 11f
            gravity = Gravity.END
        }
        voiceBadgeTextView = voiceBadge

        headerRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(voiceBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val status = TextView(this).apply {
            text = UltronRuntimeBus.lastStatusText.value
            setTextColor(Color.parseColor("#FFF0F0F5"))
            textSize = 13f
            setPadding(0, (6 * density).toInt(), 0, (4 * density).toInt())
        }
        statusTextView = status

        val preview = TextView(this).apply {
            text = UltronRuntimeBus.lastPreviewText.value
            setTextColor(Color.parseColor("#FFC4C4D0"))
            textSize = 12f
            maxLines = 2
            visibility = if (text.isBlank()) View.GONE else View.VISIBLE
            setPadding(0, (2 * density).toInt(), 0, (6 * density).toInt())
        }
        previewTextView = preview

        val progress = TextView(this).apply {
            text = UltronRuntimeBus.taskProgressText.value
            setTextColor(Color.parseColor("#FF00D4C8"))
            textSize = 12f
            maxLines = 2
            visibility = if (text.isBlank()) View.GONE else View.VISIBLE
            setPadding(0, (2 * density).toInt(), 0, (10 * density).toInt())
        }
        progressTextView = progress

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val listenBtn = Button(this).apply {
            text = "සවන් දෙන්න"
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFFF2A3A"))
                cornerRadius = 14f * density
            }
            setOnClickListener {
                hidePanel()
                voiceSystem.audioSession.playActivationChime()
                voiceSystem.globalVoice.speak("මම සූදානම්.")
                UltronRuntimeBus.overlayCommandTrigger.tryEmit("LISTEN")
                val open = Intent(this@FloatingOrbService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_START_LISTENING, true)
                }
                startActivity(open)
            }
        }

        val openBtn = Button(this).apply {
            text = "විවෘත"
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF222230"))
                cornerRadius = 14f * density
            }
            setOnClickListener {
                hidePanel()
                startActivity(
                    Intent(this@FloatingOrbService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }

        val closeBtn = Button(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FFFFB3B9"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF301418"))
                cornerRadius = 14f * density
            }
            setOnClickListener {
                stopSelf()
            }
        }

        val spacer = (8 * density).toInt()
        btnRow.addView(listenBtn, LinearLayout.LayoutParams(0, (48 * density).toInt(), 1.25f).apply { marginEnd = spacer })
        btnRow.addView(openBtn, LinearLayout.LayoutParams(0, (48 * density).toInt(), 1.0f).apply { marginEnd = spacer })
        btnRow.addView(closeBtn, LinearLayout.LayoutParams((48 * density).toInt(), (48 * density).toInt()))

        val secondaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (8 * density).toInt(), 0, 0)
        }

        val voiceBtn = Button(this).apply {
            text = "හඬ තෝරන්න"
            setTextColor(Color.parseColor("#FFE8E8F0"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF1B1B26"))
                cornerRadius = 12f * density
            }
            setOnClickListener {
                hidePanel()
                UltronRuntimeBus.openVoiceCenterTrigger.tryEmit(Unit)
                val open = Intent(this@FloatingOrbService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_OPEN_VOICE_CENTER, true)
                }
                startActivity(open)
            }
        }

        val diagBtn = Button(this).apply {
            text = "Diagnostics"
            setTextColor(Color.parseColor("#FF00D4C8"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF112428"))
                cornerRadius = 12f * density
            }
            setOnClickListener {
                hidePanel()
                val open = Intent(this@FloatingOrbService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_OPEN_DIAGNOSTICS, true)
                }
                startActivity(open)
            }
        }

        val cancelBtn = Button(this).apply {
            text = "නවත්වන්න"
            setTextColor(Color.parseColor("#FFFFB020"))
            visibility = if (UltronRuntimeBus.taskActive.value) View.VISIBLE else View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF2E210C"))
                cornerRadius = 12f * density
            }
            setOnClickListener {
                UltronRuntimeBus.cancelTaskTrigger.tryEmit(Unit)
            }
        }
        cancelTaskBtn = cancelBtn

        secondaryRow.addView(voiceBtn, LinearLayout.LayoutParams(0, (48 * density).toInt(), 1f).apply { marginEnd = spacer })
        secondaryRow.addView(diagBtn, LinearLayout.LayoutParams(0, (48 * density).toInt(), 1f))

        container.addView(headerRow)
        container.addView(status)
        container.addView(preview)
        container.addView(progress)
        container.addView(btnRow)
        container.addView(secondaryRow)
        container.addView(
            cancelBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (48 * density).toInt()).apply {
                topMargin = spacer
            }
        )

        val p = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }
        panelView = container
        panelParams = p
        try {
            windowManager?.addView(container, p)
            panelVisible = true
        } catch (_: Exception) {
        }
    }

    private fun hidePanel() {
        panelView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        panelView = null
        panelVisible = false
    }

    override fun onDestroy() {
        scope.cancel()
        hidePanel()
        orbView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        orbView = null
        UltronRuntimeBus.overlayRunning.value = false
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_orb),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_orb_desc)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openPending = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPending = PendingIntent.getService(
            this,
            11,
            Intent(this, FloatingOrbService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ULTRON Floating Orb සක්‍රීයයි")
            .setContentText("වෙනත් Apps මත කවය Tap කර විවෘත කරන්න")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openPending)
            .setOngoing(true)
            .addAction(0, getString(R.string.action_stop), stopPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "ultron_orb_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "com.example.ultron.ORB_STOP"
        const val EXTRA_START_LISTENING = "extra_start_listening"
        const val EXTRA_OPEN_VOICE_CENTER = "extra_open_voice_center"
        const val EXTRA_OPEN_DIAGNOSTICS = "extra_open_diagnostics"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            ContextCompat.startForegroundService(
                context,
                Intent(context, FloatingOrbService::class.java)
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, FloatingOrbService::class.java).apply { action = ACTION_STOP }
            )
        }
    }
}

private class FloatingOrbView(context: Context) : View(context) {
    var state: OrbState = OrbState.IDLE
    var audioLevel: Float = 0f

    private var phase = 0f
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val oval = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = minOf(cx, cy) - 6f
        phase += when (state) {
            OrbState.EXECUTING -> 0.18f
            OrbState.RECOVERING -> 0.16f
            OrbState.THINKING -> 0.14f
            OrbState.LISTENING -> 0.10f
            OrbState.SPEAKING -> 0.13f
            OrbState.ERROR -> 0.16f
            OrbState.IDLE -> 0.04f
        }

        val pulse = ((sin(phase.toDouble()) + 1.0) / 2.0).toFloat()
        val accentColor = when (state) {
            OrbState.IDLE -> Color.parseColor("#FFFFB020")       // Orange / Yellow
            OrbState.ERROR -> Color.parseColor("#FFFF7A18")      // Warning Orange
            OrbState.EXECUTING -> Color.parseColor("#FF00D4C8")  // Teal
            OrbState.RECOVERING -> Color.parseColor("#FFFFC145") // Amber recovery sweep
            OrbState.LISTENING -> Color.parseColor("#FFFF2A3A")  // Red animated waveform
            OrbState.THINKING -> Color.parseColor("#FFFF4555")   // Rotating crimson/white
            OrbState.SPEAKING -> Color.parseColor("#FFFF2A3A")   // Pulsing red
        }

        // Dark metallic backing
        corePaint.color = Color.parseColor("#E60B0B10")
        canvas.drawCircle(cx, cy, maxR, corePaint)

        // Outer glow ring
        ringPaint.color = accentColor
        ringPaint.strokeWidth = 4f
        ringPaint.alpha = (115 + (pulse * 125).toInt()).coerceIn(0, 255)
        val reactiveR = maxR * (0.86f + if (state == OrbState.LISTENING) audioLevel * 0.12f else pulse * 0.08f)
        canvas.drawCircle(cx, cy, reactiveR, ringPaint)

        // Rotating arcs
        val arcR = maxR * 0.68f
        oval.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        ringPaint.strokeWidth = 5f
        ringPaint.alpha = 235
        if (state == OrbState.RECOVERING) {
            ringPaint.color = Color.parseColor("#FF00D4C8")
        } else if (state == OrbState.THINKING) {
            ringPaint.color = Color.WHITE
        }
        val sweep = when (state) {
            OrbState.THINKING, OrbState.RECOVERING -> 115f
            else -> 75f
        }
        val startAngle = (phase * 57f) % 360f
        canvas.drawArc(oval, startAngle, sweep, false, ringPaint)
        canvas.drawArc(oval, startAngle + 180f, sweep, false, ringPaint)

        // Glowing core
        corePaint.color = accentColor
        corePaint.alpha = (175 + (pulse * 80).toInt()).coerceIn(0, 255)
        val coreR = maxR * (0.34f + pulse * 0.08f)
        canvas.drawCircle(cx, cy, coreR, corePaint)

        // Bright center dot
        corePaint.color = if (state == OrbState.IDLE) Color.parseColor("#FFFFE5A0") else Color.parseColor("#FFFFE5E7")
        corePaint.alpha = 235
        canvas.drawCircle(cx, cy, coreR * 0.38f, corePaint)

        postInvalidateOnAnimation()
    }
}
