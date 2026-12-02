package com.example.voiceflow.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.hypot

/**
 * Root of the overlay window. Taps go through to the Compose children; once a finger moves
 * past touch slop we intercept and report drag deltas in *raw screen* coordinates.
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
        fun onDragStart()
        fun onDrag(dx: Float, dy: Float)
        fun onDragEnd()
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return true
    }

    private fun track(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                lastX = ev.rawX
                lastY = ev.rawY
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(ev.rawX - downX, ev.rawY - downY) > touchSlop) {
                    dragging = true
                    listener.onDragStart()
                }
                if (dragging) {
                    listener.onDrag(ev.rawX - lastX, ev.rawY - lastY)
                }
                lastX = ev.rawX
                lastY = ev.rawY
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    listener.onDragEnd()
                }
            }
        }
    }
}
