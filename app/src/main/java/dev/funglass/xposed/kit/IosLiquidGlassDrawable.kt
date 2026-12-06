package dev.funglass.xposed.kit

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable

/** Liquid Glass surface tint modes (iOS 27 semantic colors). */
enum class GlassMode {
    /** Clear luminous dark glass (#141418 @ 0.38). */
    DARK,
    /** iOS 27 System Blue (#0088FF) luminous glass. */
    BLUE,
    /** iOS 27 System Green (#30D158) for Cellular / active states. */
    GREEN
}

/**
 * Phase 2B: real Android 15 (API 35) GPU AGSL Liquid Glass surface.
 *
 * One cached [RuntimeShader] + one cached [Paint] per drawable. Nothing is
 * allocated in onDraw(); uniforms are pushed only on bounds / state changes.
 *
 * Shader model:
 *  - SDF rounded rect (`sdRoundedRect`) with analytic AA mask.
 *  - `gradSdRoundedRect` -> surface normal.
 *  - Angular Fresnel `abs(dot(grad, float2(cos(0.785), sin(0.785))))` so the
 *    specular rim catches opposing corners and fades smoothly along straight
 *    sides (no flat chalky border, no muddy vertical gray gradient).
 *  - Clear luminous dark Liquid Glass body + subtle inner depth shadow.
 *  - BLUE / GREEN luminous glass for active tiles.
 *  - Pressed state lifts the fill via a highlight uniform.
 *
 * Crash safety: every RuntimeShader / uniform call is wrapped in runCatching.
 * If the shader fails to compile or a uniform set throws, the drawable flips
 * to a cached software fallback and still draws a translucent rounded rect so
 * SystemUI can never crash from a bad shader. draw() also guards against a
 * software canvas (RuntimeShader is only valid on a hardware-accelerated
 * canvas) and falls back to a plain [Paint] rounded rect.
 */
class IosLiquidGlassDrawable @androidx.annotation.RequiresApi(33) constructor(
    radiusPx: Float,
    mode: GlassMode,
    active: Boolean = false
) : Drawable() {

    private var radius: Float = radiusPx
    private var width: Float = 0f
    private var height: Float = 0f
    private var activeMix: Float = if (active) 1f else 0f
    private var pressed: Boolean = false
    private var modeValue: Float = when (mode) {
        GlassMode.DARK -> 0f
        GlassMode.BLUE -> 1f
        GlassMode.GREEN -> 2f
    }

    private val shader: RuntimeShader? = runCatching { RuntimeShader(AGSL) }.getOrNull()
    @Volatile private var shaderFailed: Boolean = shader == null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this@IosLiquidGlassDrawable.shader?.let { s -> runCatching { this.shader = s }.onFailure { this@IosLiquidGlassDrawable.shaderFailed = true } }
    }

    // Cached fallback objects (zero per-frame allocation).
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isDither = true }
    private val fallbackRect = RectF()

    private fun setFloat(name: String, vararg values: Float) {
        val s = shader ?: return
        if (shaderFailed) return
        if (values.isEmpty()) return
        runCatching {
            if (values.size == 1) s.setFloatUniform(name, values[0])
            else s.setFloatUniform(name, values)
        }.onFailure { shaderFailed = true }
    }

    init {
        setFloat("uInactiveFill", 0.0784f, 0.0784f, 0.0941f, 0.38f)
        setFloat("uBlueFill", 0.0f, 0.5333f, 1.0f, 0.90f)
        setFloat("uGreenFill", 0.1882f, 0.8196f, 0.3451f, 0.90f)
        setFloat("uRadius", radiusPx)
        setFloat("uActive", activeMix)
        setFloat("uPress", 0f)
        setFloat("uMode", modeValue)
        setFloat("uSize", 1f, 1f)
        setFloat("uOrigin", 0f, 0f)
    }

    private fun fallbackColor(): Int = when {
        activeMix > 0.5f && modeValue > 1.5f -> 0xE630D158.toInt()
        activeMix > 0.5f -> 0xE60088FF.toInt()
        else -> 0x61141418.toInt()
    }

    fun update(active: Boolean) {
        val next = if (active) 1f else 0f
        if (next != activeMix) {
            activeMix = next
            setFloat("uActive", next)
            invalidateSelf()
        }
    }

    fun update(radiusPx: Float, active: Boolean) {
        if (radiusPx != radius) {
            radius = radiusPx
            setFloat("uRadius", radius)
        }
        update(active)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w == width && h == height) return
        width = w
        height = h
        setFloat("uSize", w, h)
        setFloat("uOrigin", 0f, 0f) // shader coords are drawable-local
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty || width <= 0f || height <= 0f) return
        val s = shader
        if (s != null && !shaderFailed && canvas.isHardwareAccelerated) {
            runCatching { canvas.drawRect(bounds, paint) }
                .onFailure {
                    shaderFailed = true
                    paint.shader = null
                }
            if (!shaderFailed) return
        }
        // Software canvas / shader failure fallback: plain rounded rect.
        fallbackPaint.color = fallbackColor()
        fallbackPaint.alpha = paint.alpha
        fallbackPaint.colorFilter = paint.colorFilter
        fallbackRect.set(bounds)
        runCatching { canvas.drawRoundRect(fallbackRect, radius, radius, fallbackPaint) }
    }

    override fun isStateful(): Boolean = true

    override fun onStateChange(state: IntArray): Boolean {
        val next = state.contains(android.R.attr.state_pressed)
        if (next != pressed) {
            pressed = next
            setFloat("uPress", if (next) 1f else 0f)
            invalidateSelf()
        }
        return true
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = -1
    override fun getIntrinsicHeight(): Int = -1

    override fun getConstantState(): ConstantState = GlassConstantState(radius, modeValue, activeMix)

    private inner class GlassConstantState(
        private val csRadius: Float,
        private val csMode: Float,
        private val csActive: Float
    ) : ConstantState() {
        override fun newDrawable(): Drawable =
            IosLiquidGlassDrawable(csRadius, glassMode(csMode), csActive > 0.5f)
        override fun newDrawable(res: android.content.res.Resources?): Drawable = newDrawable()
        override fun getChangingConfigurations(): Int = 0
    }

    private fun glassMode(value: Float): GlassMode = when {
        value > 1.5f -> GlassMode.GREEN
        value > 0.5f -> GlassMode.BLUE
        else -> GlassMode.DARK
    }

    companion object {
        /** Shared AGSL source; every drawable owns its own shader instance. */
        const val AGSL: String = """
uniform float2 uSize;
uniform float2 uOrigin;
uniform float uRadius;
uniform float uActive;
uniform float uPress;
uniform float uMode;
uniform float4 uInactiveFill;
uniform float4 uBlueFill;
uniform float4 uGreenFill;

float sdRoundedRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
}

float2 gradSdRoundedRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    float2 s = float2(sign(p.x + 0.000001), sign(p.y + 0.000001));
    if (q.x > 0.0 && q.y > 0.0) {
        return s * normalize(q);
    }
    if (q.x > q.y) {
        return float2(s.x, 0.0);
    }
    return float2(0.0, s.y);
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord - uOrigin - uSize * 0.5;
    float2 halfSize = uSize * 0.5;
    float r = min(uRadius, min(halfSize.x, halfSize.y));
    float d = sdRoundedRect(p, halfSize, r);
    float mask = 1.0 - smoothstep(-1.5, 1.5, d);
    if (mask <= 0.0) {
        return half4(0.0);
    }
    float2 n = gradSdRoundedRect(p, halfSize, r);
    // Angular Fresnel: highlights catch opposing corners, fade on straight sides.
    float fres = abs(dot(n, float2(0.70710678, 0.70710678)));
    float rim = 1.0 - smoothstep(0.0, 3.0, abs(d));
    float spec = pow(fres, 4.0) * rim;

    // Active fill: BLUE for DARK/BLUE tiles (iOS toggles), GREEN for Cellular.
    float4 activeFill = uBlueFill;
    if (uMode > 1.5) {
        activeFill = uGreenFill;
    }
    float4 fill = mix(uInactiveFill, activeFill, uActive);

    float vn = clamp((p.y + halfSize.y) / max(uSize.y, 1.0), 0.0, 1.0);
    float3 rgb = fill.rgb;
    // Inner depth shadow: bottom edge darkens subtly.
    rgb *= 1.0 - 0.18 * smoothstep(0.62, 1.0, vn);
    // Top sheen (very subtle, not a gradient band).
    rgb += float3(0.028) * (1.0 - vn) * 0.55;
    // Touch press highlight.
    rgb += float3(0.055) * uPress;

    // Specular rim.
    rgb = mix(rgb, float3(1.0), clamp(spec * 0.85, 0.0, 1.0));
    float a = max(fill.a, spec * 0.58);
    a = max(a, rim * 0.05);
    float alpha = a * mask;
    return half4(half3(rgb * alpha), half(alpha));
}
"""
    }
}
