package com.example.voiceflow.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.os.bundleOf
import com.example.voiceflow.domain.text.TextMerge
import com.example.voiceflow.util.copyToClipboard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

enum class InjectionOutcome {
    /** Written directly into the field with ACTION_SET_TEXT. */
    INSERTED,

    /** Copied to the clipboard and pasted into the field with ACTION_PASTE. */
    PASTED,

    /** Only copied to the clipboard (no usable field, or paste was refused). */
    COPIED,
}

/** What the user can currently type into; drives the overlay's hidden / dot / full presentation. */
enum class InputContext {
    /** No editable field on screen. */
    NONE,

    /** A text field is focused or visible, but the soft keyboard is closed. */
    FIELD,

    /** The soft keyboard is open. */
    KEYBOARD,
}

/**
 * Tracks the focused editable node and inserts dictated text into it. Also publishes
 * [inputContext] so the overlay only gets in the way when there's something to type into.
 * Lives in the same process as [OverlayForegroundService], which calls [insertText] via [instance].
 */
class TextInjectionAccessibilityService : AccessibilityService() {

    private var lastEditable: AccessibilityNodeInfo? = null

    private val handler = Handler(Looper.getMainLooper())
    private var contextUpdatePending = false
    private val contextUpdate = Runnable {
        contextUpdatePending = false
        val context = computeInputContext()
        if (context != _inputContext.value) Log.d(TAG, "Input context -> $context")
        _inputContext.value = context
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        Log.i(TAG, "Accessibility service connected")
        scheduleContextUpdate(0)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            -> trackEditable(event)
        }
        when (event.eventType) {
            // Keyboard shown/hidden, app switched, field focused: react fast (debounced).
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            -> scheduleContextUpdate(FAST_UPDATE_MS)
            // Content changes can fire continuously (video, animations): throttle, don't debounce.
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ->
                if (!contextUpdatePending) scheduleContextUpdate(CONTENT_UPDATE_MS)
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        lastEditable?.recycleCompat()
        lastEditable = null
        super.onDestroy()
    }

    // --- Text injection ---

    /** Must be called on the main thread. Suspends briefly while the target app applies focus or text. */
    suspend fun insertText(text: String): InjectionOutcome {
        val target = resolveTarget()
        if (target == null) {
            Log.d(TAG, "No editable target; copying to clipboard")
            copyToClipboard(text)
            return InjectionOutcome.COPIED
        }
        try {
            ensureFocused(target)
            if (!target.refresh()) {
                Log.w(TAG, "Target vanished before insertion")
                copyToClipboard(text)
                return InjectionOutcome.COPIED
            }
            // Password fields report masked/empty text, so merging would corrupt them: paste instead.
            if (!target.isPassword && target.supports(AccessibilityNodeInfo.ACTION_SET_TEXT) && setTextAtCursor(target, text)) {
                return InjectionOutcome.INSERTED
            }
            // Reached only if the field is unchanged, so this can't insert the text a second time.
            // WebViews / custom editors often lack ACTION_SET_TEXT (or ignore it) but accept a paste.
            copyToClipboard(text)
            return if (target.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                InjectionOutcome.PASTED
            } else {
                InjectionOutcome.COPIED
            }
        } catch (e: RuntimeException) {
            // The node can go stale between lookup and action (window closed, app crashed).
            Log.w(TAG, "Injection failed", e)
            copyToClipboard(text)
            return InjectionOutcome.COPIED
        } finally {
            target.recycleCompat()
        }
    }

    /**
     * Looks up a fresh, live node at insertion time (never a node cached before the overlay tap):
     * 1. the input-focused editable field, if any;
     * 2. otherwise (keyboard closed, nothing focused) the best editable field in the app windows:
     *    the one matching the last field the user was in, else the bottom-most one (a chat's
     *    message box sits at the bottom). Our own package and non-editable views are skipped.
     */
    private fun resolveTarget(): AccessibilityNodeInfo? {
        focusedEditable()?.let { return it }

        val candidates = ArrayList<AccessibilityNodeInfo>()
        for (root in appRoots()) collectEditables(root, candidates)
        if (candidates.isEmpty()) return null

        val focused = candidates.firstOrNull { it.isFocused }
        val remembered = lastEditable?.takeIf { it.refresh() }?.let { last ->
            candidates.firstOrNull { it == last } // AccessibilityNodeInfo.equals compares the source view
        }
        val best = focused ?: remembered ?: candidates.maxByOrNull { node ->
            Rect().also(node::getBoundsInScreen).bottom
        }
        candidates.forEach { if (it !== best) it.recycleCompat() }
        Log.d(TAG, "Resolved target: ${best?.describe()} (from ${candidates.size} candidates)")
        return best
    }

    /** Roots of the active window first, then the other application windows; never our own. */
    private fun appRoots(): List<AccessibilityNodeInfo> {
        val roots = ArrayList<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { if (!it.isOwn()) roots += it else it.recycleCompat() }
        val others = try {
            windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isActive }
        } catch (_: RuntimeException) {
            emptyList()
        }
        for (window in others) {
            val root = window.root ?: continue
            if (root.isOwn() || roots.any { it == root }) root.recycleCompat() else roots += root
        }
        return roots
    }

    /** Bounded scan for visible, enabled, editable nodes; hint/label TextViews are not editable. */
    private fun collectEditables(root: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_SCAN_NODES) {
            val node = queue.removeFirst()
            visited++
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(queue::addLast)
            }
            if (node.isEditable && node.isVisibleToUser && node.isEnabled && !node.isOwn()) {
                out += node
            } else {
                node.recycleCompat()
            }
        }
        queue.forEach { it.recycleCompat() }
    }

    /**
     * With the keyboard closed (e.g. Telegram), the field isn't focused and may ignore SET_TEXT or
     * keep drawing its own placeholder. Focus it first; click if focusing alone doesn't take.
     */
    private suspend fun ensureFocused(node: AccessibilityNodeInfo) {
        if (node.isFocused) return
        val focusOk = node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        node.refresh()
        if (!node.isFocused) {
            val clickOk = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            node.refresh()
            Log.d(TAG, "Focus target: focus=$focusOk click=$clickOk focused=${node.isFocused}")
        } else {
            Log.d(TAG, "Focus target: focus=$focusOk")
        }
        delay(FOCUS_SETTLE_MS) // a newly focused field updates its text/hint/cursor asynchronously
    }

    private suspend fun setTextAtCursor(node: AccessibilityNodeInfo, insertion: String): Boolean {
        val reported = node.text?.toString()
        // A placeholder ("Сообщение") is not body text: an empty field gets exactly the dictation.
        val known = TextMerge.realText(
            node.text, node.hintText, node.isShowingHintText, node.contentDescription, node.textSelectionStart,
        )
        val existing = if (known.isNotEmpty() && isUnselectablePlaceholder(node, known)) "" else known
        val (start, end) = if (existing.isEmpty()) -1 to -1 else node.textSelectionStart to node.textSelectionEnd
        val merged = TextMerge.merge(existing, start, end, insertion)
        val ok = node.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            bundleOf(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE to merged.text),
        )
        // Some views report success but drop the text: verify, so the caller can fall back to paste.
        // Others (WebViews) apply it late, so wait before concluding that. Any change counts as applied,
        // and so does a view that vanished or hides its text: pasting on top would duplicate it.
        var applied = false
        if (ok) {
            for (attempt in 0 until VERIFY_ATTEMPTS) {
                val now = if (node.refresh()) node.text?.toString() else null
                applied = now == null || now != reported || now == merged.text
                if (applied) break
                delay(VERIFY_INTERVAL_MS)
            }
        }
        Log.d(TAG, "SET_TEXT ok=$ok applied=$applied existing=${existing.length} chars")
        if (applied) node.select(merged.cursor, merged.cursor)
        return applied
    }

    /**
     * Catches placeholders in any language: short text with the cursor reported at its start (or not
     * at all). The cursor can be moved to the end of real text, but an empty field refuses, because
     * its buffer has no such position. Only for native EditTexts, where that refusal is reliable.
     */
    private fun isUnselectablePlaceholder(node: AccessibilityNodeInfo, text: String): Boolean {
        val start = node.textSelectionStart
        val end = node.textSelectionEnd
        if (start > 0 || end > 0 || text.length > MAX_PLACEHOLDER_LENGTH || !node.isFocused) return false
        if (node.className?.toString() != "android.widget.EditText") return false
        if (!node.supports(AccessibilityNodeInfo.ACTION_SET_SELECTION)) return false
        if (!node.select(text.length, text.length)) {
            Log.d(TAG, "Text is an unselectable placeholder")
            return true
        }
        if (start == 0) node.select(0, 0) // real text: put the cursor back
        return false
    }

    private fun AccessibilityNodeInfo.select(start: Int, end: Int): Boolean = performAction(
        AccessibilityNodeInfo.ACTION_SET_SELECTION,
        bundleOf(
            AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT to start,
            AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT to end,
        ),
    )

    /** Our own screens are never dictation targets, except while the guide's practice field is shown. */
    private fun AccessibilityNodeInfo.isOwn(): Boolean =
        !practiceFieldVisible && packageName?.toString() == ownPackage

    private val ownPackage: String get() = applicationContext.packageName

    private fun trackEditable(event: AccessibilityEvent) {
        val source = event.source ?: return
        if (source.isOwn()) {
            source.recycleCompat()
            return
        }
        val relevant = source.isEditable &&
            // Content changes fire constantly across the screen; only follow the focused field.
            (event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || source.isFocused)
        if (relevant) remember(source) else source.recycleCompat()
    }

    private fun remember(node: AccessibilityNodeInfo) {
        val previous = lastEditable
        lastEditable = node
        if (previous != null && previous !== node) previous.recycleCompat()
    }

    // --- Input context (hidden / dot / full) ---

    private fun scheduleContextUpdate(delayMs: Long) {
        handler.removeCallbacks(contextUpdate)
        contextUpdatePending = true
        handler.postDelayed(contextUpdate, delayMs)
    }

    private fun computeInputContext(): InputContext = try {
        when {
            isKeyboardVisible() -> InputContext.KEYBOARD
            focusedEditable()?.also { it.recycleCompat() } != null -> InputContext.FIELD
            hasVisibleEditable() -> InputContext.FIELD
            else -> InputContext.NONE
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "Input context check failed", e)
        _inputContext.value ?: InputContext.KEYBOARD
    }

    /** The IME shows up as its own accessibility window (requires flagRetrieveInteractiveWindows). */
    private fun isKeyboardVisible(): Boolean =
        windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }

    private fun focusedEditable(): AccessibilityNodeInfo? {
        val focused = try {
            findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } catch (_: RuntimeException) {
            null
        } ?: return null
        if (focused.isEditable && !focused.isOwn()) return focused
        focused.recycleCompat()
        return null
    }

    /** Bounded breadth-first scan of the active window for any visible editable field. */
    private fun hasVisibleEditable(): Boolean {
        val root = rootInActiveWindow ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        var found = false
        while (queue.isNotEmpty() && visited < MAX_SCAN_NODES) {
            val node = queue.removeFirst()
            visited++
            if (node.isEditable && node.isVisibleToUser) {
                found = true
                node.recycleCompat()
                break
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(queue::addLast)
            }
            node.recycleCompat()
        }
        queue.forEach { it.recycleCompat() }
        return found
    }

    private fun shutdown() {
        handler.removeCallbacks(contextUpdate)
        if (instanceRef.get() === this) {
            instanceRef = WeakReference(null)
            _inputContext.value = null
        }
    }

    companion object {
        private const val TAG = "TextInjection"

        /** Set by the setup guide while its practice field is on screen. */
        @Volatile
        var practiceFieldVisible = false

        private const val FAST_UPDATE_MS = 80L
        private const val CONTENT_UPDATE_MS = 350L
        private const val FOCUS_SETTLE_MS = 120L
        private const val VERIFY_ATTEMPTS = 6
        private const val VERIFY_INTERVAL_MS = 70L
        private const val MAX_PLACEHOLDER_LENGTH = 60
        private const val MAX_SCAN_NODES = 500

        @Volatile
        private var instanceRef = WeakReference<TextInjectionAccessibilityService>(null)

        /** Non-null while the user has the service enabled and it's connected. */
        val instance: TextInjectionAccessibilityService? get() = instanceRef.get()

        private val _inputContext = MutableStateFlow<InputContext?>(null)

        /** null = unknown (service disabled): the overlay then always shows the full button. */
        val inputContext: StateFlow<InputContext?> = _inputContext.asStateFlow()
    }
}

private fun AccessibilityNodeInfo.supports(actionId: Int): Boolean = actionList.any { it.id == actionId }

/** Node recycling is a no-op from API 33; before that it returns nodes to the pool. */
@Suppress("DEPRECATION")
private fun AccessibilityNodeInfo.recycleCompat() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        try {
            recycle()
        } catch (_: IllegalStateException) {
            // already recycled
        }
    }
}

private fun AccessibilityNodeInfo.describe(): String =
    "${className?.toString()?.substringAfterLast('.')}(${viewIdResourceName ?: "no-id"}, focused=$isFocused, " +
        "setText=${supports(AccessibilityNodeInfo.ACTION_SET_TEXT)}, hintShown=$isShowingHintText)"
