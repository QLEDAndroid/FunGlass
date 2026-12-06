package dev.funglass.xposed.kit

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable

/**
 * 1:1 iOS 27 horizontal battery pill (26dp x 12.5dp body + 1.5dp x 4dp right cap).
 *
 * All paints / rects are created once. onDraw() only reuses cached objects and cached text,
 * so status-bar redraws stay allocation-free.
 */
class BatteryPillDrawable(density: Float) : Drawable() {

    private val bodyW = 26f * density
    private val bodyH = 12.5f * density
    private val capW = 1.5f * density
    private val capH = 4f * density
    private val radius = 3.5f * density
    private val gap = 1f * density
    private val strokeW = 1.1f * density
    private val textSize = 9f * density

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeW
        strokeJoin = Paint.Join.ROUND
        color = 0xFFFFFFFF.toInt()
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = this@BatteryPillDrawable.textSize
        color = 0xFFFFFFFF.toInt()
    }

    private val bodyRect = RectF()
    private val innerRect = RectF()
    private val capRect = RectF()

    private var percent = 100
    private var charging = false
    private var powerSave = false
    private var text = "100%"
    private var lastLevel = Int.MIN_VALUE

    fun setBatteryState(percent: Int, charging: Boolean, powerSave: Boolean) {
        val clamped = percent.coerceIn(0, 100)
        val textChanged = clamped != this.percent
        this.percent = clamped
        this.charging = charging
        this.powerSave = powerSave
        if (textChanged) {
            text = "$clamped%"
            fitText()
        }
        invalidateSelf()
    }

    private fun fitText() {
        textPaint.textSize = textSize
        val maxWidth = bodyW - 2f * gap - 2f * strokeW
        val measured = textPaint.measureText(text)
        if (measured > maxWidth && measured > 0f) {
            textPaint.textSize = textSize * (maxWidth / measured)
        }
    }

    override fun setLevel(level: Int): Boolean {
        if (level != lastLevel) {
            lastLevel = level
            val pct = if (level in 0..100) level else (level / 100).coerceIn(0, 100)
            setBatteryState(pct, charging, powerSave)
        }
        return super.setLevel(level)
    }

    override fun getIntrinsicWidth(): Int = (bodyW + capW + gap).toInt()
    override fun getIntrinsicHeight(): Int = bodyH.toInt()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val bw = bodyW.coerceAtMost(bounds.width().toFloat() - capW - gap)
        val bh = bodyH.coerceAtMost(bounds.height().toFloat())
        val left = cx - (bw + capW + gap) / 2f
        val top = cy - bh / 2f
        bodyRect.set(left, top, left + bw, top + bh)
        innerRect.set(
            bodyRect.left + strokeW + gap,
            bodyRect.top + strokeW + gap,
            bodyRect.right - strokeW - gap,
            bodyRect.bottom - strokeW - gap
        )
        capRect.set(
            bodyRect.right + gap,
            cy - capH.coerceAtMost(bh / 2f) / 2f,
            bodyRect.right + gap + capW,
            cy + capH.coerceAtMost(bh / 2f) / 2f
        )
    }

    override fun draw(canvas: Canvas) {
        val body = bodyRect
        if (body.width() <= 0f) return

        val color = when {
            charging -> Ios27Tokens.BATTERY_CHARGING
            percent <= 20 -> Ios27Tokens.BATTERY_CRITICAL
            powerSave -> Ios27Tokens.BATTERY_LOW_POWER
            else -> Ios27Tokens.BATTERY_NORMAL
        }

        // Outline body + right terminal cap.
        outlinePaint.color = color
        canvas.drawRoundRect(body, radius, radius, outlinePaint)
        fillPaint.color = color
        canvas.drawRoundRect(capRect, capW / 2f, capW / 2f, fillPaint)

        // Level fill clipped inside the body.
        val innerW = innerRect.width()
        if (innerW > 0f) {
            val fillW = innerW * percent / 100f
            if (fillW > 0.5f) {
                val r = radius.coerceAtMost(fillW / 2f)
                innerRect.right = innerRect.left + fillW
                canvas.drawRoundRect(innerRect, r, r, fillPaint)
                innerRect.right = innerRect.left + innerW
            }
        }

        // Centered percentage (black over the light fill, white on outline-only area).
        textPaint.color = if (percent >= 50) 0xFF000000.toInt() else color
        canvas.drawText(text, body.centerX(), body.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
    }

    override fun setAlpha(alpha: Int) {
        outlinePaint.alpha = alpha
        fillPaint.alpha = alpha
        textPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        outlinePaint.colorFilter = colorFilter
        fillPaint.colorFilter = colorFilter
        textPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


