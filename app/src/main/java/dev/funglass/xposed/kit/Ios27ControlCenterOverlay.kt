package dev.funglass.xposed.kit

import android.content.Context
import android.content.res.Resources
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import de.robv.android.xposed.XposedBridge
import dev.funglass.xposed.MainHook

/**
 * Phase 2D: true full-screen iOS 27 Control Center overlay.
 *
 * Unlike Phase 2C this is NOT injected into Vivo's QuickQSPanel. It is attached
 * directly to SystemUI's NotificationShadeWindowView as a MATCH_PARENT x
 * MATCH_PARENT, GONE-by-default FrameLayout. When opened it covers Funtouch's
 * date/data header, six circular toggles, brightness bar and the expanded
 * 15-dot QS page, so there is zero stock-UI fallback anywhere on screen.
 *
 * Backdrop: siblings of this overlay inside the shade window receive an
 * Android 15 RenderEffect blur (capped 18f, toggleable via
 * Settings.Global.funglass_cc_blur) plus a dark translucent scrim.
 *
 * Dismiss: tap empty background, swipe up from the bottom, or system back.
 * Every entry point is crash-guarded.
 */
class Ios27ControlCenterOverlay(
    private val host: ViewGroup,
    moduleRes: Resources
) : FrameLayout(host.context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density + 0.5f).toInt()
    private fun dpf(v: Int): Float = v * density

    private val scrim = View(context).apply {
        background = GradientDrawable().apply {
            setColor(0xB8000000.toInt())
        }
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    val contentView = Ios27ControlCenterView(
        context,
        moduleRes,
        topInsetPx = statusBarHeightPx()
    ).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP)
        onPowerHint = { showHint() }
    }

    private val hint = TextView(context).apply {
        setTextColor(0xFFFFFFFF.toInt())
        textSize = 12f
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(9), dp(16), dp(9))
        background = GradientDrawable().apply {
            cornerRadius = dpf(18)
            setColor(0xB31C1C1E.toInt())
        }
        alpha = 0f
        isClickable = false
        isFocusable = false
    }

    private var shown = false
    private var downX = 0f
    private var downY = 0f
    private var startFromBottom = false
    private var moved = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    val isShowing: Boolean get() = shown

    init {
        visibility = View.GONE
        clipChildren = false
        clipToPadding = false
        isClickable = true
        isFocusable = true
        isFocusableInTouchMode = true
        addView(scrim)
        addView(contentView)
        addView(hint, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(96)
        })
        setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP && shown) {
                close()
                true
            } else {
                false
            }
        }
    }

    fun open() {
        runCatching {
            if (shown) return
            shown = true
            visibility = View.VISIBLE
            bringToFront()
            contentView.animate().cancel()
            scrim.animate().cancel()
            contentView.alpha = 0f
            contentView.scaleX = 0.94f
            contentView.scaleY = 0.94f
            contentView.translationY = dpf(48)
            scrim.alpha = 0f
            applyBackdropBlur()
            contentView.refreshFromSystem()
            scrim.animate()
                .alpha(1f)
                .setDuration(220)
                .setInterpolator(DecelerateInterpolator())
                .start()
            contentView.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(320)
                .setInterpolator(OvershootInterpolator(1.1f))
                .start()
            requestFocus()
            XposedBridge.log("${MainHook.TAG} CC overlay opened")
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC overlay open: $it")
        }
    }

    fun close() {
        runCatching {
            if (!shown) return
            shown = false
            contentView.animate().cancel()
            scrim.animate().cancel()
            contentView.animate()
                .alpha(0f)
                .scaleX(0.96f)
                .scaleY(0.96f)
                .translationY(dpf(24))
                .setDuration(200)
                .setInterpolator(DecelerateInterpolator())
                .start()
            scrim.animate()
                .alpha(0f)
                .setDuration(180)
                .withEndAction {
                    runCatching {
                        visibility = View.GONE
                        clearBackdropBlur()
                        clearFocus()
                    }.onFailure {
                        XposedBridge.log("${MainHook.TAG} ERROR: CC overlay close end: $it")
                    }
                }
                .start()
            XposedBridge.log("${MainHook.TAG} CC overlay closed")
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC overlay close: $it")
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!shown) return false
        runCatching {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    moved = false
                    startFromBottom = event.y > height * 0.85f
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved) {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        if (dx * dx + dy * dy > touchSlop * touchSlop) moved = true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val swipeUp = startFromBottom && dy < -dpf(24) && kotlin.math.abs(dx) < kotlin.math.abs(dy)
                    if (swipeUp) {
                        close()
                    } else if (!moved && !isInsideContent(event.x, event.y)) {
                        close()
                    }
                }
            }
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC overlay touch: $it")
        }
        return true
    }

    private fun isInsideContent(x: Float, y: Float): Boolean {
        val c = contentView
        return x >= c.left && x <= c.right && y >= c.top && y <= c.bottom
    }

    private fun showHint() {
        runCatching {
            hint.text = "Hold the hardware Power key for the power menu"
            hint.animate().cancel()
            hint.alpha = 0f
            hint.animate().alpha(1f).setDuration(160).start()
            hint.animate().alpha(0f).setStartDelay(1600).setDuration(400).start()
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC overlay hint: $it")
        }
    }

    private fun blurEnabled(): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, "funglass_cc_blur", 1) != 0
    }.getOrDefault(true)

    private fun applyBackdropBlur() {
        if (!blurEnabled()) return
        if (Build.VERSION.SDK_INT < 31) return
        val effect = runCatching {
            RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP)
        }.getOrNull() ?: return
        for (i in 0 until host.childCount) {
            val child = host.getChildAt(i) ?: continue
            if (child === this || child is SplitEdgeGestureCatcher) continue
            runCatching { child.setRenderEffect(effect) }
        }
    }

    private fun clearBackdropBlur() {
        if (Build.VERSION.SDK_INT < 31) return
        for (i in 0 until host.childCount) {
            val child = host.getChildAt(i) ?: continue
            if (child === this || child is SplitEdgeGestureCatcher) continue
            runCatching { child.setRenderEffect(null) }
        }
    }

    private fun statusBarHeightPx(): Int = runCatching {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id != 0) resources.getDimensionPixelSize(id) else dp(28)
    }.getOrDefault(dp(28))

    override fun onDetachedFromWindow() {
        runCatching { clearBackdropBlur() }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC overlay detach: $it") }
        super.onDetachedFromWindow()
    }
}
