package dev.funglass.xposed.kit

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * Solid iOS 27 status-bar battery capsule drawn directly in onDraw().
 *
 * 25dp x 12.5dp iOS 27 rounded rectangle (3.5dp corner radius, flat top/bottom
 * edges) + 2dp x 5dp terminal nub (1dp gap). Translucent
 * track + solid proportional fill (#30D158 charging / #FFFFFFFF normal /
 * #FF9F0A low-power / #FF453A <= 20%), centered bold digits WITHOUT '%'.
 *
 * Geometry is derived from the real view width/height (never a Drawable whose
 * bounds could be 0x0), and every Paint/RectF/Path is cached so onDraw() is
 * allocation-free.
 */
class IosBatteryPillView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val capW = 2f * density
    private val gap = 1f * density
    private val capH = 5f * density
    private val radius = 3.5f * density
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
        textSize = this@IosBatteryPillView.textSize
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
    private var text = "100"

    init {
        setWillNotDraw(false)
    }

    fun update(level: Int, charging: Boolean, powerSave: Boolean) {
        val clamped = level.coerceIn(0, 100)
        val changed = clamped != percent || charging != this.charging || powerSave != this.powerSave
        percent = clamped
        this.charging = charging
        this.powerSave = powerSave
        if (text != clamped.toString()) {
            text = clamped.toString()
            fitText()
        }
        if (changed) invalidate()
    }

    private fun fitText() {
        textPaint.textSize = textSize
        val maxW = (width.toFloat() - capW - gap) - 4f * density
        if (maxW <= 0f) return
        val w = textPaint.measureText(text)
        if (w > maxW && w > 0f) textPaint.textSize = textSize * (maxW / w)
    }

    private fun isNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val bodyW = (w - capW - gap).coerceAtLeast(1f)
        val bodyH = h
        val top = (h - bodyH) / 2f
        bodyRect.set(0f, top, bodyW, top + bodyH)

        val findFill = when {
            charging -> Ios27Tokens.BATTERY_CHARGING
            powerSave -> Ios27Tokens.BATTERY_LOW_POWER
            percent <= 20 -> Ios27Tokens.BATTERY_CRITICAL
            else -> Ios27Tokens.BATTERY_NORMAL
        }

        // 1. translucent rounded track
        trackPaint.color = if (isNight()) TRACK_DARK else TRACK_LIGHT
        canvas.drawRoundRect(bodyRect, radius, radius, trackPaint)

        // 2. solid proportional fill clipped to the capsule
        fillPaint.color = findFill
        val fillRight = 0f + bodyW * (percent / 100f)
        fillRect.set(0f, top, fillRight, top + bodyH)
        clipPath.reset()
        clipPath.addRoundRect(bodyRect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(fillRect, fillPaint)
        canvas.restore()

        // 3. right terminal nub
        val capLeft = bodyW + gap
        capRect.set(capLeft, (h - capH) / 2f, capLeft + capW, (h + capH) / 2f)
        nubPaint.color = if (isNight()) NUB_COLOR else NUB_LIGHT
        canvas.drawRoundRect(capRect, capW / 2f, capW / 2f, nubPaint)

        // 4. bold centered number WITHOUT '%'
        textPaint.color = if (isBright(findFill)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        textPaint.getFontMetrics(fontMetrics)
        val cy = (h / 2f) - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText(text, bodyW / 2f, cy, textPaint)
    }

    private fun isBright(color: Int): Boolean {
        val lum = 0.299f * ((color shr 16) and 0xFF) +
            0.587f * ((color shr 8) and 0xFF) +
            0.114f * (color and 0xFF)
        return lum >= 110f
    }

    private companion object {
        const val TRACK_DARK = 0x59FFFFFF
        const val TRACK_LIGHT = 0x40000000
        const val NUB_COLOR = 0x73FFFFFF
        const val NUB_LIGHT = 0x40000000
    }
}
