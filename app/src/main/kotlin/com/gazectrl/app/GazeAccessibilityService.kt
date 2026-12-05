package com.gazectrl.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.children

class GazeAccessibilityService : AccessibilityService() {
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val gate = GestureGate()
    private val confirmation = GazeConfirmation()
    private var profile: CalibrationProfile? = null
    private var cursor: CursorOverlay? = null
    private var controls: LinearLayout? = null
    private var swipeButton: Button? = null
    private var swipeDirections: LinearLayout? = null
    private var tapButton: Button? = null
    private var holdButton: Button? = null
    private var statusView: TextView? = null
    private var gestureResult: Int? = null
    private var wasArmed = false
    private var smoothed: GazePoint? = null
    private var registeringScreenOff = false
    private var pendingGesture: GestureDescription? = null
    private val panelLocation = IntArray(2)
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
            !destination.endsWith(".packageinstaller")
        ) GestureWindow(destination, event.windowId.takeIf { it >= 0 }) else null

        if (gate.setWindow(next, SystemClock.elapsedRealtime())) {
            swipeDirections?.visibility = View.GONE
            if (wasArmed) gestureResult = R.string.cross_app_window_changed
            clearAim()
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
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.rgb(28, 25, 42))
                val inset = (resources.displayMetrics.density * 4).toInt()
                setPadding(inset, inset, inset, inset)
            }
            val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            swipeButton = Button(this).apply {
                setText(R.string.cross_app_choose_swipe)
                setOnClickListener {
                    swipeDirections?.apply {
                        visibility = if (visibility == View.VISIBLE) View.GONE else View.VISIBLE
                        gestureResult = null
                        refreshControls()
                    }
                }
            }.also(buttons::addView)
            tapButton = armButton(R.string.cross_app_arm_tap, CrossAppAction.Tap).also(buttons::addView)
            panel.addView(buttons)
            val holdAndPause = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            holdButton = armButton(R.string.cross_app_arm_hold, CrossAppAction.LongPress).also(holdAndPause::addView)
            holdAndPause.addView(Button(this).apply {
                setText(R.string.cross_app_pause)
                setOnClickListener { CrossAppTracking.stop(this@GazeAccessibilityService) }
            })
            panel.addView(holdAndPause)
            swipeDirections = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                visibility = View.GONE
                addView(directionButton(R.string.cross_app_arrow_up, R.string.cross_app_swipe_up, CrossAppAction.SwipeUp))
                addView(directionButton(R.string.cross_app_arrow_down, R.string.cross_app_swipe_down, CrossAppAction.SwipeDown))
                addView(directionButton(R.string.cross_app_arrow_left, R.string.cross_app_swipe_left, CrossAppAction.SwipeLeft))
                addView(directionButton(R.string.cross_app_arrow_right, R.string.cross_app_swipe_right, CrossAppAction.SwipeRight))
                panel.addView(this)
            }
            statusView = TextView(this).apply {
                setTextColor(Color.WHITE)
                maxWidth = (resources.displayMetrics.density * 240).toInt()
                panel.addView(this)
            }
            refreshControls()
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
            return true
        } catch (_: RuntimeException) {
            hideOverlay()
            return false
        }
    }

    private fun directionButton(arrow: Int, label: Int, action: CrossAppAction) = armButton(arrow, action).apply {
        contentDescription = getString(label)
    }

    private fun armButton(label: Int, action: CrossAppAction) = Button(this).apply {
        setText(label)
        isEnabled = false
        setOnClickListener {
            if (pendingGesture == null && gate.arm(action, SystemClock.elapsedRealtime())) {
                swipeDirections?.visibility = View.GONE
                gestureResult = null
                confirmation.reset()
                refreshControls()
            }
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
        val armed = gate.actionAt(now) != null
        val pointBeforeWink = smoothed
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
        if (decision.selectedId != null && pendingGesture == null) {
            gate.consume(now)?.let { action -> dispatchAction(action, screen, pointBeforeWink) }
        }
        refreshControls()
    }

    private fun dispatchAction(action: CrossAppAction, screen: ScreenCalibration, cursorPoint: GazePoint?) {
        wasArmed = false
        val path = Path()
        val swipe = action.swipeDirection
        val duration = if (swipe != null) {
            val motion = swipe.path(screen.display.width, screen.display.height)
            path.moveTo(motion.start.x.toFloat(), motion.start.y.toFloat())
            path.lineTo(motion.end.x.toFloat(), motion.end.y.toFloat())
            260L
        } else {
            if (cursorPoint == null || overControls(cursorPoint)) {
                gestureResult = R.string.cross_app_aim_elsewhere
                return
            }
            path.moveTo(cursorPoint.x.toFloat(), cursorPoint.y.toFloat())
            if (action == CrossAppAction.Tap) 50L else ViewConfiguration.getLongPressTimeout() + 150L
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        pendingGesture = gesture
        val sentMessage = when (action) {
            CrossAppAction.Tap -> R.string.cross_app_tap_sent
            CrossAppAction.LongPress -> R.string.cross_app_hold_sent
            else -> R.string.cross_app_swipe_sent
        }
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) =
                gestureFinished(gesture, sentMessage)

            override fun onCancelled(gestureDescription: GestureDescription) =
                gestureFinished(gesture, R.string.cross_app_gesture_canceled)
        }, null)
        if (!accepted) gestureFinished(gesture, R.string.cross_app_gesture_rejected)
    }

    private fun overControls(point: GazePoint): Boolean {
        val panel = controls ?: return false
        panel.getLocationOnScreen(panelLocation)
        val left = panelLocation[0]
        val top = panelLocation[1]
        return point.x >= left && point.x < left + panel.width &&
            point.y >= top && point.y < top + panel.height
    }

    internal fun hideOverlay() {
        profile = null
        handler.removeCallbacks(stale)
        clearAim()
        pendingGesture = null
        if (registeringScreenOff) {
            unregisterReceiver(screenOff)
            registeringScreenOff = false
        }
        controls?.let { runCatching { windows.removeViewImmediate(it) } }
        cursor?.let { runCatching { windows.removeViewImmediate(it) } }
        swipeButton = null
        swipeDirections = null
        tapButton = null
        holdButton = null
        statusView = null
        gestureResult = null
        wasArmed = false
        controls = null
        cursor = null
    }

    private fun clearAim() {
        if (wasArmed && gestureResult == null) gestureResult = R.string.cross_app_tracking_lost
        wasArmed = false
        confirmation.reset()
        gate.clearTracking()
        smoothed = null
        cursor?.show(null)
        refreshControls()
    }

    private fun gestureFinished(gesture: GestureDescription, result: Int) {
        if (pendingGesture !== gesture) return
        pendingGesture = null
        gestureResult = result
        refreshControls()
    }

    private fun refreshControls() {
        val now = SystemClock.elapsedRealtime()
        val action = gate.actionAt(now)
        val armed = action != null
        if (wasArmed && !armed) gestureResult = R.string.cross_app_wink_timeout
        wasArmed = armed
        val enabled = pendingGesture == null && !armed && gate.canArm(now) && smoothed != null
        val choosingSwipe = swipeDirections?.visibility == View.VISIBLE
        swipeButton?.isEnabled = enabled || choosingSwipe
        swipeDirections?.children?.forEach { it.isEnabled = enabled }
        tapButton?.isEnabled = enabled
        holdButton?.isEnabled = enabled
        val status = when {
            pendingGesture != null -> R.string.cross_app_dispatching
            action == CrossAppAction.LongPress -> R.string.cross_app_waiting_for_hold_wink
            action == CrossAppAction.Tap -> R.string.cross_app_waiting_for_tap_wink
            action?.swipeDirection != null -> R.string.cross_app_waiting_for_wink
            gestureResult != null -> checkNotNull(gestureResult)
            !gate.hasWindow -> R.string.cross_app_open_another_app
            smoothed == null -> R.string.cross_app_waiting_for_gaze
            enabled && choosingSwipe -> R.string.cross_app_pick_swipe_direction
            enabled -> R.string.cross_app_ready_to_arm
            else -> R.string.cross_app_waiting_for_window
        }
        statusView?.apply {
            val message = getString(status)
            if (text != message) {
                text = message
                if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                    Log.d("GazeSwipe", resources.getResourceEntryName(status))
                }
            }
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
