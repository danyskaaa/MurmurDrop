package com.example.voiceflow.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.hypot

/**
 * Root of the overlay window. Taps go through to the Compose children; once a finger moves past
 * touch slop, or rests long enough to be a hold, we take the gesture over and report it in *raw
 * screen* coordinates.
 * (Compose drag gestures report positions relative to the view, which itself moves with the
 * window, so they jitter when used to move a WindowManager window.)
 */
@SuppressLint("ViewConstructor")
class DraggableFrameLayout(
    context: Context,
    private val listener: DragListener,
    /** Whether a gesture starting at this window point lands on a control (see [HitRegions]). */
    private val hitTest: (x: Float, y: Float) -> Boolean = { _, _ -> true },
) : FrameLayout(context) {

    /** The current gesture started on empty space: nothing taps or drags until it ends. */
    private var ignoring = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) ignoring = !hitTest(ev.x, ev.y)
        if (ignoring) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) ignoring = false
            return false
        }
        return super.dispatchTouchEvent(ev)
    }

    interface DragListener {
        val canHold: Boolean

        /** The finger has rested on a control; drags and the end of this gesture follow as usual. */
        fun onHoldStart()
        fun onDragStart()
        fun onDrag(dx: Float, dy: Float)

        /** Velocity in px/s; [aborted] when the system took the gesture away. */
        fun onDragEnd(vx: Float, vy: Float, aborted: Boolean)
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    /** A drag or a hold: the gesture is ours. */
    private var captured = false
    private var velocity: VelocityTracker? = null

    private val hold = Runnable {
        if (captured || !listener.canHold) return@Runnable
        captured = true
        listener.onHoldStart()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        velocity?.recycle()
        velocity = null
        captured = false
        super.onDetachedFromWindow()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return captured
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return true
    }

    private fun track(ev: MotionEvent) {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) velocity?.clear()
        val tracker = velocity ?: VelocityTracker.obtain().also { velocity = it }
        val raw = MotionEvent.obtain(ev).apply { offsetLocation(ev.rawX - ev.x, ev.rawY - ev.y) }
        tracker.addMovement(raw)
        raw.recycle()
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                lastX = ev.rawX
                lastY = ev.rawY
                captured = false
                removeCallbacks(hold)
                if (listener.canHold) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                if (!captured && hypot(ev.rawX - downX, ev.rawY - downY) > touchSlop) {
                    captured = true
                    removeCallbacks(hold)
                    listener.onDragStart()
                }
                if (captured) {
                    listener.onDrag(ev.rawX - lastX, ev.rawY - lastY)
                }
                lastX = ev.rawX
                lastY = ev.rawY
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                if (captured) {
                    captured = false
                    tracker.computeCurrentVelocity(1000)
                    listener.onDragEnd(tracker.xVelocity, tracker.yVelocity, ev.actionMasked == MotionEvent.ACTION_CANCEL)
                }
            }
        }
    }
}
