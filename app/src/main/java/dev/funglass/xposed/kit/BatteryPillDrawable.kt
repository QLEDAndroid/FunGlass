package dev.funglass.xposed.kit

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable

/**
 * 1:1 iOS 27 solid horizontal battery pill (Apple Figma Kit exact geometry).
 *
 * 27dp x 13dp solid rounded capsule (6.5dp radius = height/2) + 2dp x 5dp right
 * terminal nub with 1dp gap. Translucent rounded track + SOLID proportional
 * fill clipped to the capsule. Bold centered percentage number WITHOUT '%'.
 *
 * Every paint / rect / path is created once. onDraw() only mutates cached
 * fields (paint colors, rect coords, path reset), so status-bar redraws stay
 * allocation-free on the Dimensity 7200.
 */
class BatteryPillDrawable(private val density: Float) : Drawable() {

    private val bodyW = 27f * density
    private val bodyH = 13f * density
    private val capW = 2f * density
    private val capH = 5f * density
    private val radius = bodyH / 2f   // 6.5dp full capsule
    private val gap = 1f * density
    private val textSize = 10f * density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = TRACK_DARK
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Ios27Tokens.BATTERY_NORMAL
    }
    private val nubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = NUB_COLOR
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = this@BatteryPillDrawable.textSize
        color = 0xFF000000.toInt()
    }

    private val bodyRect = RectF()
    private val fillRect = RectF()
    private val capRect = RectF()
    private val clipPath = Path()
    private val fontMetrics = Paint.FontMetrics()

    private var percent = 100
    private var charging = false
    private var powerSave = false
    private var darkMode = true
    private var alpha = 255
    private var text = "100"

    fun setBatteryState(percent: Int, charging: Boolean, powerSave: Boolean) {
        val clamped = percent.coerceIn(0, 100)
        val changed = clamped != this.percent
        this.percent = clamped
        this.charging = charging
        this.powerSave = powerSave
        if (changed) {
            text = clamped.toString()
            fitText()
        }
        invalidateSelf()
    }

    fun setDarkMode(dark: Boolean) {
        if (darkMode != dark) {
            darkMode = dark
            invalidateSelf()
        }
    }

    private fun fitText() {
        textPaint.textSize = textSize
        val maxWidth = bodyW - 2f * gap
        val measured = textPaint.measureText(text)
        if (measured > maxWidth && measured > 0f) {
            textPaint.textSize = textSize * (maxWidth / measured)
        }
    }

    override fun getIntrinsicWidth(): Int = (bodyW + gap + capW).toInt()
    override fun getIntrinsicHeight(): Int = bodyH.toInt()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val totalW = bodyW + gap + capW
        val left = bounds.exactCenterX() - totalW / 2f
        val top = bounds.exactCenterY() - bodyH / 2f
        bodyRect.set(left, top, left + bodyW, top + bodyH)
        capRect.set(
            bodyRect.right + gap,
            bounds.exactCenterY() - capH / 2f,
            bodyRect.right + gap + capW,
            bounds.exactCenterY() + capH / 2f
        )
    }

    override fun draw(canvas: Canvas) {
        val a24 = alpha shl 24
        // 1. translucent rounded track
        val trackColor = if (darkMode) TRACK_DARK else TRACK_LIGHT
        trackPaint.color = (trackColor and 0x00FFFFFF) or a24
        canvas.drawRoundRect(bodyRect, radius, radius, trackPaint)

        // 2. solid semantic fill, clipped to the rounded capsule
        val fillColor = when {
            charging -> Ios27Tokens.BATTERY_CHARGING
            powerSave -> Ios27Tokens.BATTERY_LOW_POWER
            percent <= 20 -> Ios27Tokens.BATTERY_CRITICAL
            else -> Ios27Tokens.BATTERY_NORMAL
        }
        fillPaint.color = (fillColor and 0x00FFFFFF) or a24
        val fillRight = bodyRect.left + bodyW * (percent / 100f)
        fillRect.set(bodyRect.left, bodyRect.top, fillRight, bodyRect.bottom)
        canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(bodyRect, radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)
        canvas.drawRect(fillRect, fillPaint)
        canvas.restore()

        // 3. rounded right terminal nub
        nubPaint.color = (NUB_COLOR and 0x00FFFFFF) or a24
        canvas.drawRoundRect(capRect, capW / 2f, capW / 2f, nubPaint)

        // 4. bold centered number WITHOUT '%' (black over bright fill)
        textPaint.color = if (isBright(fillColor)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        textPaint.alpha = alpha
        textPaint.getFontMetrics(fontMetrics)
        val cy = bodyRect.centerY() - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(text, bodyRect.centerX(), cy, textPaint)
    }

    private fun isBright(color: Int): Boolean {
        val lum = 0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)
        return lum >= 110f
    }

    override fun setAlpha(alpha: Int) {
        this.alpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        trackPaint.colorFilter = colorFilter
        fillPaint.colorFilter = colorFilter
        nubPaint.colorFilter = colorFilter
        textPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val TRACK_DARK = 0x59FFFFFF
        const val TRACK_LIGHT = 0x40000000
        const val NUB_COLOR = 0x73FFFFFF
    }
}
