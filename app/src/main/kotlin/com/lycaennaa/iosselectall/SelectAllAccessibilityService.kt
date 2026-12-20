package com.lycaennaa.iosselectall

import android.accessibilityservice.AccessibilityGestureEvent
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.TouchInteractionController
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Double-tap any text -> select all of it, like iOS.
 *
 * How it works (public API only):
 *  1. The XML config requests touch-exploration mode, so the framework
 *     delivers the raw touch stream to [TouchInteractionController] only
 *     while it is in TOUCH_INTERACTING state.
 *  2. On ACTION_DOWN we delegate immediately via `requestDelegating()`.
 *     This is essential: while delegated, the framework stops delivering
 *     motion events to the callback, so MOVE and UP never reach us --
 *     detection must happen on DOWN, the only event that is guaranteed
 *     to arrive. Delegating on DOWN also lets the app see every press
 *     exactly as before, so buttons, the drawer, scrolls and
 *     long-presses are unaffected.
 *  3. A second DOWN within the double-tap window on (about) the same spot
 *     as the previous DOWN is a double-tap: after delegating, we select
 *     all text in the deepest selectable node under the finger. The
 *     app's own double-tap word-selection may run first (on its UP), so
 *     the select-all is applied immediately and once more after 100 ms.
 *  4. The framework's own `GESTURE_DOUBLE_TAP` is also handled as a
 *     fallback, in case the framework consumes the gesture first.
 *
 * Single taps are never held, so ordinary interaction is unchanged.
 */
class SelectAllAccessibilityService : AccessibilityService() {

    private val doubleTapDetector by lazy {
        DoubleTapDetector(
            windowMs = doubleTapTimeoutMs,
            maxDistancePx = touchSlop * 2f,
        )
    }

    private val doubleTapTimeoutMs: Long
        get() = ViewConfiguration.getDoubleTapTimeout().toLong() + 100L

    private val touchSlop: Float
        get() = ViewConfiguration.get(this).scaledTouchSlop.toFloat()

    // Single acquisition owner for the touch controller: logs once on
    // failure instead of each call site swallowing it differently.
    // API 33+ only: the touch-interaction API does not exist below it,
    // so callers must check the SDK level before invoking this.
    private fun touchControllerOrNull(): TouchInteractionController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching { getTouchInteractionController(DISPLAY_ID) }
            .onFailure { Log.w(TAG, "getTouchInteractionController failed", it) }
            .getOrNull()
    }

    private val handler = Handler(Looper.getMainLooper())

    private val selectAllRetry = object : Runnable {
        private var node: AccessibilityNodeInfo? = null
        fun set(node: AccessibilityNodeInfo) {
            this.node = node
        }
        override fun run() {
            node?.let { applySelectAllTo(it) }
        }
    }

    // Lazy so the API 33 Callback class is only loaded on devices that
    // can use it; only registerTouchCallback() (API 33+ only) accesses it.
    private val touchCallback: TouchInteractionController.Callback by lazy {
        object : TouchInteractionController.Callback {
            override fun onMotionEvent(event: MotionEvent) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> onDown(event)
                    MotionEvent.ACTION_POINTER_DOWN -> doubleTapDetector.clear()
                    MotionEvent.ACTION_CANCEL -> doubleTapDetector.clear()
                }
            }

            override fun onStateChanged(state: Int) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
                Log.i(TAG, "Touch state: ${TouchInteractionController.stateToString(state)}")
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo.apply {
            // Defensive: the XML already sets these, but keep the service
            // functional if the config is ever edited.
            flags = flags or
                AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Register immediately, and again shortly after: registerCallback
            // silently no-ops (setServiceDetectsGestures) if the connection is
            // not yet initialised, which would leave the service deaf.
            registerTouchCallback()
            handler.postDelayed({ registerTouchCallback() }, 1000L)
        }
        Log.i(TAG, "SelectAll service connected")
    }

    private fun registerTouchCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val controller = touchControllerOrNull() ?: return
        // registerCallback is idempotent for the same callback instance
        // (keyed map), so re-asserting it is cheap and self-heals a
        // first registration that silently no-op'd while the connection
        // was not yet initialised.
        controller.registerCallback(null, touchCallback)
        Log.i(TAG, "Touch callback registered")
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onGesture(event: AccessibilityGestureEvent): Boolean {
        // AccessibilityGestureEvent.getGestureId()/getMotionEvents() are
        // API 30/31; below that the framework never delivers gestures.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return super.onGesture(event)
        if (event.gestureId == GESTURE_DOUBLE_TAP) {
            val up = event.motionEvents.lastOrNull { it.actionMasked == MotionEvent.ACTION_UP }
            if (up != null) {
                Log.i(TAG, "Framework GESTURE_DOUBLE_TAP at (${up.x}, ${up.y})")
                handleDoubleTapAt(up.x, up.y)
                return true
            }
        }
        return super.onGesture(event)
    }

    override fun onUnbind(intent: android.content.Intent?) =
        super.onUnbind(intent).also {
            // Drop pending retries and the delayed re-registration: a
            // retry scheduled before unbind must never act afterwards.
            handler.removeCallbacksAndMessages(null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                touchControllerOrNull()?.unregisterCallback(touchCallback)
            }
        }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            touchControllerOrNull()?.unregisterAllCallbacks()
        }
        super.onDestroy()
    }

    private fun onDown(event: MotionEvent) {
        // Delegate first: the app must see this press, and delegation is
        // only meaningful while the finger is still down. After this the
        // callback receives no further motion events for this press.
        // requestDelegating() throws only in DELEGATING or TOUCH_EXPLORING
        // (validateTransitionRequest) — delegation is legal in CLEAR,
        // TOUCH_INTERACTING, and DRAGGING — so skip exactly those two
        // states and log loudly; a swallowed throw there is what used to
        // leave presses intercepted (the edge-swipe symptom).
        // Only ever invoked from touchCallback, which is API 33+ only;
        // the guard keeps lint from flagging the touch-interaction calls.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val controller = touchControllerOrNull()
            if (controller != null) {
                val state = controller.getState()
                if (state == TouchInteractionController.STATE_DELEGATING ||
                    state == TouchInteractionController.STATE_TOUCH_EXPLORING
                ) {
                    Log.w(TAG, "Skipping requestDelegating: state=${TouchInteractionController.stateToString(state)}")
                } else {
                    try {
                        controller.requestDelegating()
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "requestDelegating refused (state=${TouchInteractionController.stateToString(controller.getState())})")
                    }
                }
            } else {
                Log.w(TAG, "Skipping requestDelegating: no touch controller")
            }
        }
        Log.i(TAG, "DOWN at (${event.x}, ${event.y})")
        if (doubleTapDetector.onDown(event.eventTime, event.x, event.y)) {
            Log.i(TAG, "Double-tap confirmed at (${event.x}, ${event.y})")
            handleDoubleTapAt(event.x, event.y)
        }
    }

    /** One owner for the select-all + delayed re-apply sequence. */
    private fun handleDoubleTapAt(x: Float, y: Float) {
        // Resolve the hit node now, while the finger is still down, and
        // retry on that same node. Resolving again 100 ms later is unsafe:
        // rootInActiveWindow then falls back to the input-focused window,
        // so a keyboard double-tap could hit a field behind the keyboard.
        val root = rootInActiveWindow ?: run {
            Log.w(TAG, "No active window for select-all at ($x, $y)")
            return
        }
        val node = findSelectableTextNodeAt(root, x, y) ?: run {
            Log.w(TAG, "No selectable text node under ($x, $y)")
            return
        }
        // The app will see this tap too and may select a word on its
        // UP; apply now and again shortly after so select-all wins.
        applySelectAllTo(node)
        scheduleSelectAllRetry(node)
    }

    /** Latest double-tap wins: cancel any pending retry before queueing. */
    private fun scheduleSelectAllRetry(node: AccessibilityNodeInfo) {
        handler.removeCallbacks(selectAllRetry)
        selectAllRetry.set(node)
        handler.postDelayed(selectAllRetry, RETRY_DELAY_MS)
    }

    /**
     * Try the resolved hit node, then its selectable ancestors,
     * first success wins. No fallback to the input-focused node:
     * a double-tap on the keyboard (repeated key presses) must not
     * select the focused field, or the next keystroke replaces all
     * its text.
     */
    private fun applySelectAllTo(start: AccessibilityNodeInfo) {
        var node: AccessibilityNodeInfo? = start
        while (node != null) {
            if (trySelectAll(node)) return
            node = node.parent
            while (node != null && !node.isSelectableTextNode()) node = node.parent
        }
        Log.w(TAG, "No selectable ancestor accepted select-all")
    }

    /** Apply ACTION_SET_SELECTION 0..length on [node]; true if accepted. */
    private fun trySelectAll(node: AccessibilityNodeInfo): Boolean {
        val text = node.text ?: return false
        if (text.isEmpty()) return false
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, text.length)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
        Log.i(
            TAG,
            "Select-all on ${node.className} (${text.length} chars) -> $ok",
        )
        return ok
    }

    /** Deepest selectable text node in [root] whose bounds contain the point. */
    private fun findSelectableTextNodeAt(
        root: AccessibilityNodeInfo,
        x: Float,
        y: Float,
    ): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestDepth = -1
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            if (!bounds.contains(x.toInt(), y.toInt())) return
            if (depth > bestDepth && node.isSelectableTextNode()) {
                best = node
                bestDepth = depth
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { visit(it, depth + 1) }
            }
        }
        visit(root, 0)
        return best
    }

    private fun AccessibilityNodeInfo.isSelectableTextNode(): Boolean {
        // isTextSelectable() is API 33; below that, editable nodes are the
        // only ones ACTION_SET_SELECTION applies to, and the touch path
        // that reaches here is API 33+ only anyway.
        val selectable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isTextSelectable()
        } else {
            false
        }
        return (selectable || isEditable()) && !text.isNullOrEmpty()
    }
}

private const val TAG = "IOSSelectAll"
private const val DISPLAY_ID = 0
private const val RETRY_DELAY_MS = 100L
