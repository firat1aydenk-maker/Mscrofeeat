package com.example.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.MainActivity
import com.example.engine.VisionEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Draggable system-wide floating control pill hovering over Metin2.
 * Includes Play/Pause/Stop, quick OCR scan, Crosshair Coordinate/Color Picker, and Action Recorder.
 */
class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var expandedPanel: LinearLayout? = null
    private var crosshairView: View? = null
    private var statusTitle: TextView? = null
    private var statusSub: TextView? = null
    private var playPauseBtn: TextView? = null
    private var recBtn: TextView? = null
    private var isExpanded = false

    private lateinit var overlayParams: WindowManager.LayoutParams

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        if (!canDraw(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        overlayParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(160)
        }

        rootView = buildOverlayView()
        windowManager?.addView(rootView, overlayParams)
        RuntimeBus.update { it.copy(overlayActive = true, lastEventMessage = "Kayan kontrol paneli açıldı") }

        scope.launch {
            RuntimeBus.state.collectLatest { snap ->
                val dot = when {
                    snap.isRecording -> "● REC"
                    snap.isPaused -> "❚❚ DURAK"
                    snap.isRunning -> "● ${snap.currentCps} CPS"
                    else -> "◆ MH"
                }
                statusTitle?.text = dot
                statusTitle?.setTextColor(
                    when {
                        snap.isRecording -> Color.parseColor("#F43F5E")
                        snap.isPaused -> Color.parseColor("#F59E0B")
                        snap.isRunning -> Color.parseColor("#34D399")
                        else -> Color.parseColor("#ECFDF5")
                    }
                )
                statusSub?.text = when {
                    snap.isRecording -> "Kayıt: ${snap.recordedStepCount} adım"
                    snap.isRunning -> snap.activeMacroName ?: "Çalışıyor"
                    else -> snap.lastPickedCoord
                }
                playPauseBtn?.text = when {
                    !snap.isRunning -> "▶ Başlat"
                    snap.isPaused -> "▶ Devam"
                    else -> "❚❚ Duraklat"
                }
                recBtn?.text = if (snap.isRecording) "■ Kayıt Bitir" else "● Kaydet"
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayView(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = pillDrawable(Color.parseColor("#E6111917"), Color.parseColor("#10B981"), 16f)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            elevation = dp(8).toFloat()
        }

        // Draggable compact header pill
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        statusTitle = TextView(this).apply {
            text = "◆ MH"
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            paint.isFakeBoldText = true
        }
        header.addView(statusTitle)

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = overlayParams.x
                    startY = overlayParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) moved = true
                    overlayParams.x = startX + dx
                    overlayParams.y = startY + dy
                    runCatching { windowManager?.updateViewLayout(rootView, overlayParams) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleExpanded()
                    true
                }
                else -> false
            }
        }
        container.addView(header)

        // Expanded mini drawer
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(2), dp(6), dp(2), dp(2))
        }
        statusSub = TextView(this).apply {
            text = "—"
            setTextColor(Color.parseColor("#94A39F"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            maxLines = 1
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        panel.addView(statusSub)

        playPauseBtn = actionButton("▶ Başlat", "#10B981") {
            val snap = RuntimeBus.state.value
            when {
                !snap.isRunning -> onOverlayRunClicked?.invoke()
                snap.isPaused -> onOverlayPauseToggle?.invoke(false)
                else -> onOverlayPauseToggle?.invoke(true)
            }
        }
        panel.addView(playPauseBtn)

        panel.addView(actionButton("■ Durdur", "#F43F5E") {
            onOverlayStopClicked?.invoke()
        })

        panel.addView(actionButton("⊕ Koordinat Seç", "#14B8A6") {
            toggleExpanded()
            showCrosshairInspector(recordMode = false)
        })

        recBtn = actionButton("● Kaydet", "#F59E0B") {
            val currentlyRec = RuntimeBus.state.value.isRecording
            if (currentlyRec) {
                hideCrosshairInspector()
                onOverlayStopRecording?.invoke()
            } else {
                toggleExpanded()
                onOverlayStartRecording?.invoke()
                showCrosshairInspector(recordMode = true)
            }
        }
        panel.addView(recBtn)

        panel.addView(actionButton("⌘ OCR Tara", "#2DD4BF") {
            onOverlayQuickOcr?.invoke()
        })

        panel.addView(actionButton("↗ Uygulamaya Dön", "#94A39F") {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            )
            toggleExpanded()
        })

        panel.addView(actionButton("✕ Kapat", "#64748B") {
            stopSelf()
        })

        expandedPanel = panel
        container.addView(panel)
        return container
    }

    private fun actionButton(label: String, hexColor: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(hexColor))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            paint.isFakeBoldText = true
            background = pillDrawable(Color.parseColor("#1A22332E"), Color.parseColor(hexColor), 10f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(5)
            }
            layoutParams = lp
            setOnClickListener { onClick() }
        }
    }

    private fun toggleExpanded() {
        isExpanded = !isExpanded
        expandedPanel?.visibility = if (isExpanded) View.VISIBLE else View.GONE
        runCatching { windowManager?.updateViewLayout(rootView, overlayParams) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showCrosshairInspector(recordMode: Boolean) {
        hideCrosshairInspector()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        val layer = View(this).apply {
            setBackgroundColor(
                if (recordMode) Color.parseColor("#1AF59E0B") else Color.parseColor("#1A10B981")
            )
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_DOWN) {
                    val x = event.rawX.toInt()
                    val y = event.rawY.toInt()
                    val frame = ScreenCaptureManager.getCurrentFrame()
                    val hex = frame?.let {
                        val metrics = resources.displayMetrics
                        val sx = (x.toFloat() / metrics.widthPixels.coerceAtLeast(1) * it.width).toInt()
                        val sy = (y.toFloat() / metrics.heightPixels.coerceAtLeast(1) * it.height).toInt()
                        VisionEngine.samplePixel(it, sx, sy).hex
                    } ?: "#000000"

                    vibrateShort()
                    RuntimeBus.update {
                        it.copy(
                            lastPickedCoord = "($x, $y) $hex",
                            lastPixelHex = hex,
                            lastEventMessage = if (recordMode) "Adım kaydedildi: ($x,$y)" else "Kopyalandı: ($x,$y) $hex"
                        )
                    }

                    if (recordMode) {
                        onOverlayRecordTap?.invoke(x, y)
                        Toast.makeText(this@FloatingOverlayService, "Kaydedildi: ($x, $y)", Toast.LENGTH_SHORT).show()
                    } else {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("coord", "Touch.tap($x, $y) -- $hex"))
                        Toast.makeText(this@FloatingOverlayService, "Kopyalandı: ($x, $y) $hex", Toast.LENGTH_SHORT).show()
                        hideCrosshairInspector()
                    }
                    true
                } else {
                    false
                }
            }
        }
        crosshairView = layer
        windowManager?.addView(layer, params)
    }

    private fun hideCrosshairInspector() {
        crosshairView?.let { runCatching { windowManager?.removeView(it) } }
        crosshairView = null
    }

    private fun vibrateShort() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(35L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(35L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(35L)
                }
            }
        }
    }

    private fun pillDrawable(fill: Int, stroke: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            setColor(fill)
            setStroke(dp(1), stroke)
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        hideCrosshairInspector()
        rootView?.let { runCatching { windowManager?.removeView(it) } }
        rootView = null
        scope.cancel()
        RuntimeBus.update { it.copy(overlayActive = false) }
        super.onDestroy()
    }

    companion object {
        @Volatile var onOverlayRunClicked: (() -> Unit)? = null
        @Volatile var onOverlayPauseToggle: ((Boolean) -> Unit)? = null
        @Volatile var onOverlayStopClicked: (() -> Unit)? = null
        @Volatile var onOverlayQuickOcr: (() -> Unit)? = null
        @Volatile var onOverlayStartRecording: (() -> Unit)? = null
        @Volatile var onOverlayRecordTap: ((x: Int, y: Int) -> Unit)? = null
        @Volatile var onOverlayStopRecording: (() -> Unit)? = null

        fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

        fun start(context: Context): Boolean {
            if (!canDraw(context)) return false
            context.startService(Intent(context, FloatingOverlayService::class.java))
            return true
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }
}
