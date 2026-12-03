package com.example.voiceflow.ui.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.voiceflow.domain.model.OverlayPosition

/**
 * Fixed window sizes, all symmetric about the circle: its center is always the window's exact
 * center, so switching sizes never moves it, and docking left or right needs no change of gravity
 * or re-expressed coordinates (the content mirrors itself instead). The outer half of a large
 * window simply hangs off the screen past the docked edge.
 *
 * Resized as rarely as possible: the dot <-> mic morph (which happens on every focus change) stays
 * inside the COMPACT window; RECORDING is entered once per dictation, before anything moves, and is
 * tall enough for the sphere to be pulled and dropped *inside* it, so the window itself stands still.
 */
enum class OverlayWindowSize(val widthDp: Int, val heightDp: Int) {
    COMPACT(76, 76), // dot (18dp) or mic button (56dp); 38dp each side = exactly the dock inset
    RECORDING(116, 320), // the sphere (68dp), its timer, and the way down when it is thrown away
    MESSAGE(432, 140), // messages (≤188dp inward)
}

/** What the window's gestures do to a recording. */
interface RecordingGestures {
    val isRecording: Boolean

    /** Whether holding the bubble may start a recording now. */
    val canHold: Boolean

    /** Returns whether recording started. */
    fun onHoldStart(): Boolean

    /** The holding finger let go (not [aborted]), or the system took the gesture away. */
    fun onHoldEnd(aborted: Boolean)

    /** The sphere was pulled or thrown down. */
    fun onThrownAway()
}

/** Distance from the docked screen edge to the circle's center (shared with [OverlayBubble]). */
const val ANCHOR_INSET_DP = 38

/**
 * Owns the floating TYPE_APPLICATION_OVERLAY window: add/remove, sizing, dragging, edge snapping.
 *
 * Anchoring: gravity is always `CENTER`, so `x`/`y` are the offset of the window's center — which
 * is the circle's center — from the screen's center. Resizing keeps that point fixed, and docking
 * on the other side is just a different target for the same coordinates: gravity never changes and
 * nothing is re-expressed mid-flight, so a release that crosses sides springs continuously.
 *
 * Sizing: the window has an explicit size per [OverlayWindowSize]. It grows immediately (before
 * the content starts expanding) and shrinks only after the collapse animation has finished.
 *
 * - FLAG_NOT_FOCUSABLE: tapping it never steals input focus (or the keyboard) from the text field.
 * - [setPassThrough] makes the window ignore touches entirely while hidden.
 */
class OverlayWindow<T>(
    private val context: Context,
    private val owner: T,
    private val onPositionSaved: (OverlayPosition) -> Unit,
    private val recording: RecordingGestures,
    private val content: @Composable (dockedRight: Boolean, touch: SphereTouch) -> Unit,
) where T : LifecycleOwner, T : SavedStateRegistryOwner {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private val anchorPx = dp(ANCHOR_INSET_DP)
    private val verticalMargin = dp(8)
    private val handler = Handler(Looper.getMainLooper())

    private val params = WindowManager.LayoutParams(
        dp(OverlayWindowSize.COMPACT.widthDp),
        dp(OverlayWindowSize.COMPACT.heightDp),
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            // Lets a drag carry the window up to and past the screen edges (no clamping mid-drag);
            // at rest the position is always computed and clamped by us.
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Position against the whole display, so CENTER_VERTICAL means the screen's center.
            fitInsetsTypes = 0
        }
        disableMoveAnimation()
    }

    /**
     * Android slides a window whenever its top-left corner moves. Ours moves on every resize (the
     * window grows and shrinks about the circle), so that slide made the content fly in sideways on
     * expand and jerk again at the delayed shrink, although the circle itself never moved.
     */
    private fun WindowManager.LayoutParams.disableMoveAnimation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            setCanPlayMoveAnimation(false)
            return
        }
        // Before Android 14 the same switch exists only as a private flag; without it we merely keep the slide.
        try {
            val field = WindowManager.LayoutParams::class.java.getField("privateFlags")
            field.setInt(this, field.getInt(this) or PRIVATE_FLAG_NO_MOVE_ANIMATION)
        } catch (e: ReflectiveOperationException) {
            android.util.Log.w("OverlayWindow", "Cannot disable the window move animation", e)
        }
    }

    /** Touch targets reported by the content; gestures elsewhere in the window are ignored. */
    private val hitRegions = HitRegions(slopPx = dp(6).toFloat(), minSizePx = dp(44).toFloat())

    private var root: DraggableFrameLayout? = null
    private var size = OverlayWindowSize.COMPACT
    private var pendingShrink: Runnable? = null

    /** Read by the Compose content to align itself to the docked edge. */
    private val dockedRightState = mutableStateOf(true)

    /** The finger on the sphere (also while holding to record). */
    val sphereTouch = SphereTouch()
    private var dockedRight: Boolean
        get() = dockedRightState.value
        set(value) {
            dockedRightState.value = value
        }

    /** Center of the circle in screen pixels: the anchor that survives every resize. */
    private var centerX = 0
    private var centerY = 0
    private var lastScreenW = 0
    private var lastScreenH = 0

    fun show(saved: OverlayPosition?, initialSize: OverlayWindowSize) {
        if (root != null) return
        val screen = screenBounds()
        lastScreenW = screen.width()
        lastScreenH = screen.height()
        applied = null
        dockedRight = saved?.let { it.x > screen.width() / 2 } ?: true
        centerY = saved?.y ?: (screen.height() * 0.4f).toInt()
        applySize(initialSize)
        applyAnchors(update = false)

        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                CompositionLocalProvider(LocalHitRegions provides hitRegions) {
                    content(dockedRightState.value, sphereTouch)
                }
            }
        }
        val layout = DraggableFrameLayout(context, dragListener, hitTest = hitRegions::contains).apply {
            // Nothing is clipped to a child's bounds (springs overshoot); the window edge is far away.
            clipChildren = false
            clipToPadding = false
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            addView(composeView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        root = layout
        windowManager.addView(layout, params)
        applied = snapshot()
    }

    fun hide() {
        physics.stop()
        physics.mode = Mode.IDLE
        sphereTouch.reset()
        pendingShrink?.let(handler::removeCallbacks)
        pendingShrink = null
        root?.let { view ->
            if (view.isAttachedToWindow) windowManager.removeViewImmediate(view)
        }
        root = null
    }

    /**
     * Grows right away so the content can expand inside an already-large window; goes idle after
     * [SHRINK_DELAY_MS] so the collapse animation finishes before the window gets smaller.
     */
    fun setSize(target: OverlayWindowSize) {
        pendingShrink?.let(handler::removeCallbacks)
        pendingShrink = null
        // Expand from where the overlay really is: pick up a screen change made while it sat idle.
        onScreenChanged()
        if (target == size) return
        // Only the way back to the idle bubble waits for an animation to finish.
        if (target != OverlayWindowSize.COMPACT || root == null) {
            applySize(target)
            updateLayout()
        } else {
            val shrink = Runnable {
                pendingShrink = null
                applySize(target)
                updateLayout()
            }
            pendingShrink = shrink
            handler.postDelayed(shrink, SHRINK_DELAY_MS)
        }
    }

    /** While hidden the window must not swallow touches meant for the app below. */
    fun setPassThrough(passThrough: Boolean) {
        val flags = if (passThrough) {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        // Android 12+ drops touches that pass through another app's opaque window even when it is
        // NOT_TOUCHABLE; a fully transparent window (its content is empty while hidden) is exempt.
        val alpha = if (passThrough) 0f else 1f
        if (flags != params.flags || alpha != params.alpha) {
            params.flags = flags
            params.alpha = alpha
            updateLayout()
        }
    }

    fun performHaptic() {
        root?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Call on rotation / screen size changes. Only user drags persist the position. */
    fun onScreenChanged() {
        // Configuration changes also fire for theme, locale, keyboard…: only re-anchor when the
        // screen itself changed, so they never nudge the window.
        val screen = screenBounds()
        if (screen.width() == lastScreenW && screen.height() == lastScreenH) return
        lastScreenW = screen.width()
        lastScreenH = screen.height()
        physics.stop()
        physics.mode = Mode.IDLE
        applySize(size)
        applyAnchors(update = true)
    }

    private val dragListener = object : DraggableFrameLayout.DragListener {
        /** Where the finger has carried the circle (unconstrained). */
        private var fingerX = 0f
        private var fingerY = 0f
        private var gesture = Gesture.NONE

        override val canHold get() = recording.canHold && physics.mode == Mode.IDLE

        override fun onHoldStart() {
            gesture = Gesture.NONE
            if (!recording.onHoldStart()) return
            gesture = Gesture.HOLD
            sphereTouch.held = true
        }

        override fun onDragStart() {
            if (recording.isRecording) {
                // The sphere moves inside the standing window.
                gesture = Gesture.SPHERE
                sphereTouch.reset()
                sphereTouch.held = true
                return
            }
            gesture = Gesture.MOVE
            // Grab the window where it is, keeping any velocity it still has from a settle.
            physics.syncFromParams()
            physics.mode = Mode.FOLLOW
            fingerX = physics.x
            fingerY = physics.y
            physics.targetX = physics.x
            physics.targetY = physics.y
            root?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }

        override fun onDrag(dx: Float, dy: Float) {
            if (gesture == Gesture.NONE) return
            if (gesture != Gesture.MOVE) {
                if (!recording.isRecording) return
                sphereTouch.dx += dx
                sphereTouch.dy += dy
                val armed = sphereTouch.dy > dp(CANCEL_PULL_DP) && sphereTouch.dy > kotlin.math.abs(sphereTouch.dx)
                if (armed != sphereTouch.armed) {
                    sphereTouch.armed = armed
                    performHaptic()
                }
                return
            }
            // The finger moves the target; the window chases it on a spring (elastic lag).
            // Free until the circle's center reaches a screen edge, then rubber-bands a little.
            val screen = screenBounds()
            fingerX += dx
            fingerY += dy
            physics.targetX = rubberBand(fingerX, 0f, screen.width().toFloat())
            physics.targetY = rubberBand(fingerY, 0f, screen.height().toFloat())
            physics.start()
        }

        override fun onDragEnd(vx: Float, vy: Float, aborted: Boolean) {
            val ended = gesture
            gesture = Gesture.NONE
            if (ended == Gesture.NONE) return
            if (ended != Gesture.MOVE) {
                val touch = sphereTouch
                val thrown = vy > dp(FLING_DP_S) && vy > kotlin.math.abs(vx) && touch.dy > dp(FLING_MIN_DP)
                val cancel = !aborted && recording.isRecording && (touch.armed || thrown)
                touch.held = false
                touch.armed = false
                if (cancel) {
                    touch.throwSpeed = vy.coerceAtLeast(0f)
                    touch.dropped = true
                    performHaptic()
                    recording.onThrownAway()
                } else if (ended == Gesture.HOLD) {
                    recording.onHoldEnd(aborted)
                }
                return
            }
            val screen = screenBounds()
            // Inertia: a flick carries the settle point a little further, which also picks the side.
            val flungX = physics.targetX + physics.vx * FLING_PROJECTION_S
            val flungY = physics.targetY + physics.vy * FLING_PROJECTION_S
            // Same coordinates, new target: no gravity change, no jump. The content mirrors
            // itself with its own animation (see OverlayBubble).
            dockedRight = flungX > screen.width() / 2f
            physics.targetX = dockedX(screen).toFloat()
            physics.targetY = clampCenter(flungY.toInt(), screen).toFloat()
            physics.mode = Mode.SNAP
            physics.start()
        }
    }

    /** What the current finger is doing. */
    private enum class Gesture { NONE, MOVE, SPHERE, HOLD }

    private enum class Mode { IDLE, FOLLOW, SNAP }

    /**
     * Damped mass-spring (unit mass) in window coordinates, stepped once per display frame:
     * `a = -k (pos - target) - c v` with `c = 2 ζ √k`, i.e. Compose's
     * `spring(DampingRatioMediumBouncy, StiffnessMediumLow)`. FOLLOW chases the finger with a soft
     * elastic lag; SNAP springs to the docked position with a bounce, reflecting off it (towards
     * the screen) instead of sliding past the edge. x/y are the circle's center in screen pixels.
     */
    private inner class SpringFollower : Choreographer.FrameCallback {
        var mode = Mode.IDLE
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var targetX = 0f
        var targetY = 0f
        private var running = false
        private var lastFrame = 0L

        fun syncFromParams() {
            if (!running) {
                x = centerX.toFloat()
                y = centerY.toFloat()
                vx = 0f
                vy = 0f
            }
        }

        fun start() {
            if (running) return
            running = true
            lastFrame = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }

        fun stop() {
            if (!running) return
            running = false
            Choreographer.getInstance().removeFrameCallback(this)
            vx = 0f
            vy = 0f
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val dt = if (lastFrame == 0L) 1f / 60f else ((frameTimeNanos - lastFrame) / 1e9f).coerceIn(0f, 0.05f)
            lastFrame = frameTimeNanos
            val k = SPRING_STIFFNESS
            val c = 2f * SPRING_DAMPING * kotlin.math.sqrt(k)
            // Fixed small sub-steps keep the integration stable on any refresh rate.
            var remaining = dt
            while (remaining > 0f) {
                val h = minOf(remaining, 0.004f)
                // Signed distance past the docked position, towards the docked edge.
                val out = if (dockedRight) 1f else -1f
                val wasInside = (x - targetX) * out <= 0f
                vx += (-k * (x - targetX) - c * vx) * h
                vy += (-k * (y - targetY) - c * vy) * h
                x += vx * h
                y += vy * h
                if (mode == Mode.SNAP && wasInside && (x - targetX) * out > 0f) {
                    // Bounce off the edge (loses some energy) instead of leaving the screen.
                    // (Released past the edge, it just springs back in from there.)
                    x = 2f * targetX - x
                    vx = -vx * 0.45f
                }
                remaining -= h
            }
            val atRest = kotlin.math.abs(x - targetX) < 0.5f && kotlin.math.abs(y - targetY) < 0.5f &&
                kotlin.math.abs(vx) < 8f && kotlin.math.abs(vy) < 8f
            if (atRest && mode != Mode.FOLLOW) {
                x = targetX
                y = targetY
                apply()
                running = false
                vx = 0f
                vy = 0f
                if (mode == Mode.SNAP) {
                    mode = Mode.IDLE
                    onPositionSaved(OverlayPosition(if (dockedRight) screenBounds().width() else 0, centerY))
                }
                return
            }
            apply()
            Choreographer.getInstance().postFrameCallback(this)
        }

        /** Pushes the simulated position to the window (no-op if it rounds to the same pixels). */
        fun apply() {
            centerX = Math.round(x)
            centerY = Math.round(y)
            placeWindow()
            updateLayout()
        }
    }

    private val physics = SpringFollower()

    private fun applySize(target: OverlayWindowSize) {
        if (target != size) android.util.Log.d("OverlayWindow", "Window size $size -> $target (center=$centerX,$centerY)")
        size = target
        // Even pixels: the content centers on width / 2 and height / 2 exactly, and the window server
        // centers every size with the same rounding, so the circle is the same pixel in every size.
        params.width = (dp(target.widthDp) + 1) and 1.inv()
        params.height = (dp(target.heightDp) + 1) and 1.inv()
    }

    /** Immediate placement at the docked position, center clamped to the screen. */
    private fun applyAnchors(update: Boolean) {
        val screen = screenBounds()
        centerX = dockedX(screen)
        centerY = clampCenter(centerY, screen)
        placeWindow()
        if (update) updateLayout()
    }

    /** Circle center x when docked: [ANCHOR_INSET_DP] from the docked edge. */
    private fun dockedX(screen: Rect): Int = if (dockedRight) screen.width() - anchorPx else anchorPx

    /** Gravity CENTER: the offsets are those of the circle (= window) center from the screen's. */
    private fun placeWindow() {
        val screen = screenBounds()
        params.gravity = Gravity.CENTER
        params.x = centerX - screen.width() / 2
        params.y = centerY - screen.height() / 2
    }

    /** Free between [min] and [max]; past them it follows the finger with growing resistance. */
    private fun rubberBand(value: Float, min: Float, max: Float): Float {
        val limit = dp(48).toFloat()
        fun resist(over: Float) = limit * (1f - 1f / (over / limit + 1f))
        return when {
            value < min -> min - resist(min - value)
            value > max -> max + resist(value - max)
            else -> value
        }
    }

    /** Keeps the sphere, its timer and messages on the screen, so expanding never moves the circle. */
    private fun clampCenter(center: Int, screen: Rect): Int {
        val half = dp(OverlayWindowSize.MESSAGE.heightDp) / 2
        val min = half + verticalMargin
        val max = screen.height() - half - verticalMargin
        return if (min >= max) screen.height() / 2 else center.coerceIn(min, max)
    }

    /** What the window server last received; [updateLayout] skips no-op updates. */
    private var applied: List<Int>? = null

    private fun snapshot() = listOf(params.x, params.y, params.width, params.height, params.gravity, params.flags, params.alpha.toBits())

    /**
     * The only place that calls `updateViewLayout`. It is reached only from discrete events (a size
     * change, the pass-through flag, rotation) or from a user drag / the snap after it — never from
     * a Compose animation frame — and it does nothing when the params have not changed.
     */
    private fun updateLayout() {
        // (Valid as soon as addView returned, even before the first attach; hide() clears root.)
        val view = root ?: return
        val snapshot = snapshot()
        if (snapshot == applied) return
        try {
            windowManager.updateViewLayout(view, params)
            applied = snapshot
        } catch (e: IllegalArgumentException) {
            android.util.Log.w("OverlayWindow", "Window is gone", e)
        }
    }

    private fun screenBounds(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds
        } else {
            val dm = context.resources.displayMetrics
            Rect(0, 0, dm.widthPixels, dm.heightPixels)
        }

    private fun dp(value: Int) = Math.round(value * density)

    private companion object {
        /** Pulled this far down, letting go cancels; a throw needs less way but speed. */
        const val CANCEL_PULL_DP = 64
        const val FLING_DP_S = 700
        const val FLING_MIN_DP = 14

        /** Longer than the collapse springs in OverlayBubble. */
        const val SHRINK_DELAY_MS = 850L

        /** WindowManager.LayoutParams.PRIVATE_FLAG_NO_MOVE_ANIMATION (hidden). */
        const val PRIVATE_FLAG_NO_MOVE_ANIMATION = 0x40

        /** spring(DampingRatioMediumBouncy, StiffnessMediumLow) for drag-follow and the settle. */
        const val SPRING_DAMPING = 0.5f
        const val SPRING_STIFFNESS = 400f

        /** How far (in seconds of current velocity) a vertical flick carries the settle point. */
        const val FLING_PROJECTION_S = 0.12f
    }
}
