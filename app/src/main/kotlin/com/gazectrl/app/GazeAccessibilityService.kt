package com.gazectrl.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import androidx.core.content.ContextCompat

class GazeAccessibilityService : AccessibilityService() {
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val gate = SwipeGate()
    private val confirmation = GazeConfirmation()
    private var profile: CalibrationProfile? = null
    private var cursor: CursorOverlay? = null
    private var controls: LinearLayout? = null
    private var armButton: Button? = null
    private var foregroundWindow: SwipeWindow? = null
    private var smoothed: GazePoint? = null
    private var registeringScreenOff = false
    private var gestureInFlight = false
    private val stale = Runnable { clearAim() }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) CrossAppTracking.stop(this@GazeAccessibilityService)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        CrossAppTracking.connect(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val destination = event.packageName?.toString()
        val next = if (destination != null && destination != packageName &&
            destination != "android" && destination != "com.android.systemui" &&
            destination != "com.android.settings" && !destination.endsWith(".permissioncontroller") &&
            !destination.endsWith(".packageinstaller") && event.windowId >= 0
        ) SwipeWindow(destination, event.windowId) else null

        if (foregroundWindow != next) {
            foregroundWindow = next
            clearAim()
            gate.setWindow(next, SystemClock.elapsedRealtime())
        }
    }

    override fun onInterrupt() {
        if (profile != null) CrossAppTracking.stop(this)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        hideOverlay()
        CrossAppTracking.disconnect(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        hideOverlay()
        CrossAppTracking.disconnect(this)
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    internal fun showOverlay(calibration: CalibrationProfile): Boolean {
        if (calibration.screen?.matches(DisplayGeometry.from(windows.defaultDisplay)) != true) return false
        profile = calibration
        try {
            val pointer = CursorOverlay(this)
            cursor = pointer
            windows.addView(pointer, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ))

            val panel = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundColor(Color.rgb(28, 25, 42))
                val inset = (resources.displayMetrics.density * 4).toInt()
                setPadding(inset, inset, inset, inset)
            }
            armButton = Button(this).apply {
                setText(R.string.cross_app_arm)
                isEnabled = false
                setOnClickListener {
                    if (!gestureInFlight && gate.arm(SystemClock.elapsedRealtime())) {
                        confirmation.reset()
                        refreshControls()
                    }
                }
                panel.addView(this)
            }
            panel.addView(Button(this).apply {
                setText(R.string.cross_app_pause)
                setOnClickListener { CrossAppTracking.stop(this@GazeAccessibilityService) }
            })
            controls = panel
            windows.addView(panel, WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.END })
            ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED)
            registeringScreenOff = true
            gate.setWindow(foregroundWindow, SystemClock.elapsedRealtime())
            return true
        } catch (_: RuntimeException) {
            hideOverlay()
            return false
        }
    }

    @Suppress("DEPRECATION")
    internal fun onCameraFrame(frame: EyeTrackingFrame) {
        val calibration = profile ?: return
        val screen = calibration.screen ?: return
        if (!screen.matches(DisplayGeometry.from(windows.defaultDisplay))) {
            CrossAppTracking.stop(this, failed = true)
            return
        }

        val face = frame.face
        if (face == null) {
            clearAim()
            return
        }
        val now = SystemClock.elapsedRealtime()
        gate.track(now)
        handler.removeCallbacks(stale)
        handler.postDelayed(stale, 250)
        val estimate = face.gazeFeatures()?.let { screen.project(calibration.predict(it)) }
        val armed = gate.isArmed(now)
        val decision = confirmation.update(
            frame.timestampMs, ConfirmationMode.Wink, if (armed && estimate != null) 1 else null,
            if (armed) setOf(1) else emptySet(),
            face.leftEye.blinkScore, face.rightEye.blinkScore,
        )
        if (!decision.freezeCursor) {
            smoothed = estimate?.let { current ->
                smoothed?.let { previous ->
                    GazePoint(previous.x + .35 * (current.x - previous.x), previous.y + .35 * (current.y - previous.y))
                } ?: current
            }
            cursor?.show(smoothed)
        }
        if (decision.selectedId != null && !gestureInFlight && gate.consume(now)) {
            val path = Path().apply {
                moveTo(screen.display.width * .49f, screen.display.height * .74f)
                lineTo(screen.display.width * .49f, screen.display.height * .38f)
            }
            gestureInFlight = true
            val stroke = GestureDescription.StrokeDescription(path, 0, 260)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            if (!dispatchGesture(gesture, object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription) = gestureFinished()
                    override fun onCancelled(gestureDescription: GestureDescription) = gestureFinished()
                }, null)
            ) gestureFinished()
        }
        refreshControls()
    }

    internal fun hideOverlay() {
        profile = null
        handler.removeCallbacks(stale)
        clearAim()
        gestureInFlight = false
        if (registeringScreenOff) {
            unregisterReceiver(screenOff)
            registeringScreenOff = false
        }
        controls?.let { runCatching { windows.removeViewImmediate(it) } }
        cursor?.let { runCatching { windows.removeViewImmediate(it) } }
        armButton = null
        controls = null
        cursor = null
    }

    private fun clearAim() {
        confirmation.reset()
        gate.clearTracking()
        smoothed = null
        cursor?.show(null)
        refreshControls()
    }

    private fun gestureFinished() {
        gestureInFlight = false
        refreshControls()
    }

    private fun refreshControls() {
        val now = SystemClock.elapsedRealtime()
        val armed = gate.isArmed(now)
        armButton?.apply {
            val label = if (armed) R.string.cross_app_armed else R.string.cross_app_arm
            val nextText = getString(label)
            if (text != nextText) text = nextText
            val enabled = !gestureInFlight && !armed && gate.canArm(now) && smoothed != null
            if (isEnabled != enabled) isEnabled = enabled
        }
    }
}

private class CursorOverlay(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val location = IntArray(2)
    private var point: GazePoint? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(value: GazePoint?) {
        point = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cursor = point ?: return
        getLocationOnScreen(location)
        val x = cursor.x.toFloat() - location[0]
        val y = cursor.y.toFloat() - location[1]
        val density = resources.displayMetrics.density
        paint.color = Color.WHITE
        canvas.drawCircle(x, y, 9 * density, paint)
        paint.color = Color.rgb(84, 47, 168)
        canvas.drawCircle(x, y, 7 * density, paint)
    }
}
