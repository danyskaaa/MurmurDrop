package com.example.voiceflow.ui.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
 * tall enough for the sphere to fall *inside* it when it is thrown away.
 */
enum class OverlayWindowSize(val widthDp: Int, val heightDp: Int) {
    COMPACT(76, 76), // dot (18dp) or mic button (56dp); 38dp each side = exactly the dock inset
    RECORDING(200, 400), // the sphere (116dp), its timer, and the way down when it is thrown away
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
 * While recording the window goes wherever the finger takes it and stays there, undocked ([away]).
 * Afterwards the sphere leaves where it is, and the mic swells up again at its docked home: the
 * window changes place only while it is empty, so nothing is ever seen flying across the screen.
 *
 * - FLAG_NOT_FOCUSABLE: tapping it never steals input focus (or the keyboard) from the text field.
 * - [setPassThrough] makes the window ignore touches entirely while hidden.
 */
class OverlayWindow<T>(
    private val context: Context,
    private val owner: T,
    private val onPositionSaved: (OverlayPosition) -> Unit,
    private val recording: RecordingGestures,
    private val content: @Composable (dockedRight: Boolean, away: Boolean, touch: SphereTouch) -> Unit,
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

    /** Wider than usual while the sphere is dragged, for its droplets; only ever changed while it rests. */
    private var wide = false
    private val narrow = object : Runnable {
        override fun run() {
            // Not before the last droplet is home.
            if (sphereTouch.split) handler.postDelayed(this, 250) else setWide(false)
        }
    }

    /** Read by the Compose content to align itself to the docked edge. */
    private val dockedRightState = mutableStateOf(true)

    /** The finger on the sphere (also while holding to record). */
    val sphereTouch = SphereTouch()

    /** The sphere was carried off its dock; the idle bubble must not appear until it is back. */
    private val awayState = mutableStateOf(false)
    private var away: Boolean
        get() = awayState.value
        set(value) {
            awayState.value = value
        }

    /** Where the bubble lives while the sphere is [away]. */
    private var homeRight = true
    private var homeX = 0
    private var homeY = 0

    private val cancelPull = DownwardCancel(
        distance = dp(96).toFloat(),
        sideways = dp(32).toFloat(),
        retreat = dp(28).toFloat(),
        restSlop = dp(6).toFloat(),
    )
    private val cancelTick = object : Runnable {
        override fun run() {
            if (!dragListener.followsSphere) return
            if (recording.isRecording && cancelPull.tick(SystemClock.uptimeMillis())) {
                dragListener.throwAway(0f)
                return
            }
            dragListener.showArmed()
            handler.postDelayed(this, 40)
        }
    }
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
                    content(dockedRightState.value, awayState.value, sphereTouch)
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
        endDrag()
        physics.stop()
        physics.mode = Mode.IDLE
        sphereTouch.reset()
        sphereTouch.roomy = false
        wide = false
        handler.removeCallbacks(narrow)
        away = false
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
            if (target == OverlayWindowSize.RECORDING && root != null) {
                if (dragListener.followsSphere) setWide(true)
                makeRoom()
            }
        } else {
            val shrink = Runnable {
                pendingShrink = null
                applySize(target)
                if (away) goHome()
                updateLayout()
            }
            pendingShrink = shrink
            handler.postDelayed(shrink, if (away) HOME_DELAY_MS else SHRINK_DELAY_MS)
        }
    }

    /** Remembers the dock before the sphere leaves it. */
    private fun leaveHome() {
        if (away) return
        val screen = screenBounds()
        // A settle that was still under way counts as finished.
        val settling = physics.mode == Mode.SNAP
        homeRight = dockedRight
        homeX = dockedX(screen)
        homeY = if (settling) Math.round(physics.targetY) else centerY
        if (settling) onPositionSaved(OverlayPosition(if (homeRight) screen.width() else 0, homeY))
        away = true
    }

    /** The sphere is wider than the mic's place at the edge: it grows while gliding clear of it. */
    private fun makeRoom() {
        if (dragListener.followsSphere) return // already gliding, or under the finger
        leaveHome()
        physics.syncFromParams()
        physics.targetX = sphereX(physics.x)
        physics.targetY = sphereY(physics.y)
        physics.mode = Mode.PLACE
        physics.start()
    }

    /** Where the sphere may rest: whole, with its timer, on the screen. */
    private fun sphereX(x: Float): Float = x.coerceIn(dp(SPHERE_SIDE_DP).toFloat(), (screenBounds().width() - dp(SPHERE_SIDE_DP)).toFloat())

    private fun sphereY(y: Float): Float {
        val max = (screenBounds().height() - dp(SPHERE_BOTTOM_DP)).toFloat()
        return y.coerceIn(minOf(dp(SPHERE_TOP_DP).toFloat(), max), max)
    }

    /** Where the overlay is drawn on the screen now. */
    fun area(): Rect? {
        if (root == null) return null
        val half = dp(if (wide) 170 else OverlayWindowSize.RECORDING.widthDp / 2)
        return Rect(centerX - half, centerY - half, centerX + half, centerY + maxOf(half, dp(SPHERE_BOTTOM_DP)))
    }

    /** Back to the dock; by now nothing is drawn, and the mic swells up there in place. */
    private fun goHome() {
        endDrag()
        physics.stop()
        physics.mode = Mode.IDLE
        dockedRight = homeRight
        centerX = homeX
        centerY = homeY
        placeWindow()
        away = false
    }

    private fun setWide(on: Boolean) {
        handler.removeCallbacks(narrow)
        if (on == wide) return
        wide = on
        sphereTouch.roomy = on
        applySize(size)
        updateLayout()
    }

    /** Forgets the finger: whatever it still does belongs to a recording that is gone. */
    private fun endDrag() {
        dragListener.drop()
        handler.removeCallbacks(cancelTick)
        sphereTouch.held = false
        sphereTouch.armed = false
        sphereTouch.vx = 0f
        sphereTouch.vy = 0f
        sphereTouch.pullX = 0f
        sphereTouch.pullY = 0f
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
        if (away) goHome()
        applySize(size)
        applyAnchors(update = true)
        if (size == OverlayWindowSize.RECORDING && pendingShrink == null) makeRoom()
    }

    private val dragListener: SphereDragListener by lazy { SphereDragListener() }

    private inner class SphereDragListener : DraggableFrameLayout.DragListener {
        /** Where the finger has carried the circle (unconstrained). */
        private var fingerX = 0f
        private var fingerY = 0f
        private var gesture = Gesture.NONE

        /** Holding starts under a resting finger: small tremors must not carry the sphere along. */
        private var slack = 0f
        private var slackX = 0f
        private var slackY = 0f

        val followsSphere get() = gesture == Gesture.SPHERE || gesture == Gesture.HOLD

        fun drop() {
            gesture = Gesture.NONE
        }

        private fun grabSphere(kind: Gesture) {
            gesture = kind
            slack = if (kind == Gesture.HOLD) dp(10).toFloat() else 0f
            sphereTouch.reset()
            sphereTouch.held = true
            leaveHome()
            if (size == OverlayWindowSize.RECORDING) setWide(true)
            physics.syncFromParams()
            physics.mode = Mode.CARRY
            slackX = 0f
            slackY = 0f
            // Held from the mic, the sphere first makes room at the edge; then the finger leads.
            fingerX = if (kind == Gesture.HOLD) sphereX(physics.x) else physics.x
            fingerY = if (kind == Gesture.HOLD) sphereY(physics.y) else physics.y
            physics.targetX = fingerX
            physics.targetY = fingerY
            physics.start()
            cancelPull.begin(SystemClock.uptimeMillis(), screenBounds().height() - fingerY)
            handler.removeCallbacks(cancelTick)
            handler.post(cancelTick)
        }

        fun showArmed() {
            val armed = recording.isRecording && cancelPull.armed
            if (armed == sphereTouch.armed) return
            sphereTouch.armed = armed
            performHaptic()
        }

        fun throwAway(speed: Float) {
            endDrag()
            // It falls from where it is.
            physics.stop()
            physics.mode = Mode.IDLE
            sphereTouch.throwSpeed = speed.coerceAtLeast(0f)
            sphereTouch.dropped = true
            performHaptic()
            recording.onThrownAway()
        }

        private fun settleSphere() {
            physics.targetX = sphereX(physics.targetX)
            physics.targetY = sphereY(physics.targetY)
            dockedRight = physics.targetX > screenBounds().width() / 2f // which way a message unfolds
            physics.mode = Mode.PLACE
            physics.start()
        }

        override val canHold get() = recording.canHold && physics.mode == Mode.IDLE

        override fun onHoldStart() {
            gesture = Gesture.NONE
            if (!recording.onHoldStart()) return
            grabSphere(Gesture.HOLD)
        }

        override fun onDragStart() {
            if (away || size == OverlayWindowSize.RECORDING && sphereShown()) {
                grabSphere(Gesture.SPHERE)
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
                cancelPull.move(dx, dy, SystemClock.uptimeMillis())
                showArmed()
                fingerX += dx
                fingerY += dy
                if (slack > 0f) {
                    slackX += dx
                    slackY += dy
                    if (kotlin.math.hypot(slackX, slackY) < slack) return
                    // Set off from here instead of jumping the slack.
                    slack = 0f
                    fingerX += dx - slackX
                    fingerY += dy - slackY
                }
                val screen = screenBounds()
                physics.targetX = rubberBand(fingerX, 0f, screen.width().toFloat())
                physics.targetY = rubberBand(fingerY, 0f, screen.height().toFloat())
                physics.start()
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
                val thrown = cancelPull.pulled > dp(FLING_MIN_DP) && vy > dp(FLING_DP_S) && vy > 1.5f * kotlin.math.abs(vx)
                if (!aborted && recording.isRecording && (cancelPull.armed || thrown)) {
                    throwAway(vy)
                    return
                }
                endDrag()
                settleSphere()
                if (ended == Gesture.HOLD) recording.onHoldEnd(aborted)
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

    /** CARRY: the sphere under the finger; PLACE: it stays where it was let go. */
    private enum class Mode { IDLE, FOLLOW, SNAP, CARRY, PLACE }

    /** The tall window also outlives the sphere a little, until it shrinks. */
    private fun sphereShown() = pendingShrink == null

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
            // The sphere is drawn after the finger with a soft lag and comes to rest without a bounce.
            val sphere = mode == Mode.CARRY || mode == Mode.PLACE
            val k = if (mode == Mode.CARRY) CARRY_STIFFNESS else SPRING_STIFFNESS
            val c = 2f * (if (sphere) 1f else SPRING_DAMPING) * kotlin.math.sqrt(k)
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
            if (sphere) {
                sphereTouch.vx = if (atRest) 0f else vx
                sphereTouch.vy = if (atRest) 0f else vy
                // Only a finger draws it; let go, it just glides to rest.
                sphereTouch.pullX = if (mode == Mode.CARRY) targetX - x else 0f
                sphereTouch.pullY = if (mode == Mode.CARRY) targetY - y else 0f
            }
            if (atRest && mode != Mode.FOLLOW) {
                x = targetX
                y = targetY
                apply()
                running = false
                vx = 0f
                vy = 0f
                if (mode == Mode.PLACE) {
                    mode = Mode.IDLE
                    // By then the droplets are home and nothing moves.
                    handler.removeCallbacks(narrow)
                    if (wide) handler.postDelayed(narrow, NARROW_DELAY_MS)
                }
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
        if (target != OverlayWindowSize.RECORDING) {
            wide = false
            sphereTouch.roomy = false
            handler.removeCallbacks(narrow)
        }
        params.width = (dp(if (wide) DROPLETS_DP else target.widthDp) + 1) and 1.inv()
        params.height = (dp(if (wide) DROPLETS_DP else target.heightDp) + 1) and 1.inv()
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
        /** Let go while moving down this fast, the sphere is thrown away (see also [DownwardCancel]). */
        const val FLING_DP_S = 900

        /** A jerky tap is not a throw. */
        const val FLING_MIN_DP = 24

        /** How close the resting sphere's center may come to the screen edges (below it: the timer). */
        const val SPHERE_SIDE_DP = 66
        const val SPHERE_TOP_DP = 72
        const val SPHERE_BOTTOM_DP = 116

        /** The sphere, the message and a fall are gone by then; the mic reappears at home. */
        const val HOME_DELAY_MS = 600L
        /** Both ways; the droplets reach 130dp from the center, plus their own size and the stretch. */
        const val DROPLETS_DP = 480
        const val NARROW_DELAY_MS = 600L
        const val CARRY_STIFFNESS = 620f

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
