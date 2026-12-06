package dev.funglass.xposed.kit

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import de.robv.android.xposed.XposedBridge
import dev.funglass.xposed.MainHook

/**
 * Phase 2D split-edge pull catcher.
 *
 * Transparent strip pinned over the top status-bar zone of SystemUI's shade
 * root. Only touches starting in the top-right 40% are tracked; a downward
 * drag > 20dp there consumes the whole gesture so Funtouch's stock QS shade
 * can never start opening, then calls [onOpen] to show the iOS 27 overlay.
 * Touches starting left of 60% (and all touches while the overlay is open)
 * are ignored, so the normal notification shade is untouched.
 */
class SplitEdgeGestureCatcher(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private fun dpf(v: Int): Float = v * density

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var tracking = false
    private var downX = 0f
    private var downY = 0f
    private var fired = false

    /** Called when the right-edge pull crosses the 20dp threshold. */
    var onOpen: () -> Unit = {}

    /** Gate checked on ACTION_DOWN; false lets the stock status bar handle it. */
    var canOpen: () -> Boolean = { true }

    /** Suppresses the catcher while the overlay is visible. */
    var isSuspended: () -> Boolean = { false }

    init {
        isClickable = false
        isFocusable = false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        try {
            if (isSuspended()) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    fired = false
                    if (event.x < width * 0.60f || !canOpen()) {
                        tracking = false
                        return false
                    }
                    tracking = true
                    downX = event.x
                    downY = event.y
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!tracking) return false
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (!fired && dy > dpf(20) && dy > kotlin.math.abs(dx)) {
                        fired = true
                        onOpen()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasTracking = tracking
                    tracking = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return wasTracking
                }
            }
            return tracking
        } catch (t: Throwable) {
            XposedBridge.log("${MainHook.TAG} ERROR: CC split-edge touch: $t")
            tracking = false
            return false
        }
    }
}