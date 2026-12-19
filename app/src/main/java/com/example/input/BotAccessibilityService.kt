package com.example.input

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import com.example.ClanPilotApp
import com.example.model.BotState
import com.example.model.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs

class BotAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var statusTextView: TextView? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        ClanPilotApp.instance.logger.log(
            BotState.IDLE,
            "تم اتصال خدمة إمكانية الوصول (AccessibilityService)",
            LogLevel.SUCCESS,
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            // Ignore our own overlay / system transient popups
            if (pkg == packageName || pkg == "com.android.systemui") return
            _foregroundPackage.value = pkg
            ClanPilotApp.instance.botEngine.onForegroundPackageChanged(pkg)
        }
    }

    override fun onInterrupt() {
        ClanPilotApp.instance.botEngine.stop("تم مقاطعة خدمة إمكانية الوصول")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        hideStopOverlay()
        _isConnected.value = false
        instance = null
        ClanPilotApp.instance.botEngine.stop("تم فصل خدمة إمكانية الوصول")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        hideStopOverlay()
        _isConnected.value = false
        instance = null
        super.onDestroy()
    }

    suspend fun performTap(x: Float, y: Float, durationMs: Long = 55L): Boolean =
        suspendCancellableCoroutine { cont ->
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(25L, 200L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val dispatched = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                mainHandler,
            )
            if (!dispatched && cont.isActive) cont.resume(false)
        }

    suspend fun performSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 320L,
    ): Boolean = suspendCancellableCoroutine { cont ->
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(80L, 1200L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            },
            mainHandler,
        )
        if (!dispatched && cont.isActive) cont.resume(false)
    }

    /**
     * Uses TYPE_ACCESSIBILITY_OVERLAY so the floating kill-switch works
     * without requesting the extra SYSTEM_ALERT_WINDOW permission.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun showStopOverlay(stateLabel: String) {
        mainHandler.post {
            if (overlayView != null) {
                statusTextView?.text = stateLabel
                return@post
            }
            val wm = windowManager ?: return@post
            val density = resources.displayMetrics.density
            fun dp(v: Int): Int = (v * density).toInt()

            val container = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(8), dp(8))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(24).toFloat()
                    setColor(Color.argb(235, 17, 24, 39))
                    setStroke(dp(1), Color.rgb(245, 183, 49))
                }
            }

            val label = TextView(this).apply {
                text = stateLabel
                setTextColor(Color.rgb(245, 183, 49))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(4), 0, dp(10), 0)
            }
            statusTextView = label

            val stopBtn = TextView(this).apply {
                text = "إيقاف"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                minWidth = dp(56)
                minHeight = dp(36)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18).toFloat()
                    setColor(Color.rgb(231, 76, 60))
                }
                setOnClickListener {
                    ClanPilotApp.instance.botEngine.stop("تم الضغط على زر الإيقاف العائم")
                }
            }

            container.addView(label)
            container.addView(stopBtn)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = dp(18)
                y = dp(90)
            }

            var initX = 0
            var initY = 0
            var touchX = 0f
            var touchY = 0f
            var moved = false

            container.setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        touchX = ev.rawX
                        touchY = ev.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (touchX - ev.rawX).toInt()
                        val dy = (ev.rawY - touchY).toInt()
                        if (abs(dx) > 6 || abs(dy) > 6) moved = true
                        params.x = (initX + dx).coerceAtLeast(0)
                        params.y = (initY + dy).coerceAtLeast(0)
                        runCatching { wm.updateViewLayout(container, params) }
                        true
                    }
                    else -> moved
                }
            }

            runCatching {
                wm.addView(container, params)
                overlayView = container
                overlayParams = params
            }.onFailure { err ->
                ClanPilotApp.instance.logger.log(
                    BotState.IDLE,
                    "تعذر عرض الزر العائم: ${err.message}",
                    LogLevel.WARN,
                )
            }
        }
    }

    fun updateOverlayState(stateLabel: String) {
        mainHandler.post {
            statusTextView?.text = stateLabel
        }
    }

    fun hideStopOverlay() {
        mainHandler.post {
            val v = overlayView ?: return@post
            runCatching { windowManager?.removeView(v) }
            overlayView = null
            overlayParams = null
            statusTextView = null
        }
    }

    companion object {
        @Volatile
        var instance: BotAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _foregroundPackage = MutableStateFlow("")
        val foregroundPackage: StateFlow<String> = _foregroundPackage.asStateFlow()
    }
}
