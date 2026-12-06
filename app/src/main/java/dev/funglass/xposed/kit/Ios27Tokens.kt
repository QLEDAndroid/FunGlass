package dev.funglass.xposed.kit

import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable

/**
 * 1:1 iOS 27 Liquid Glass design tokens & drawable builders.
 *
 * API 33+ (Android 15 / API 35 target device): returns a real GPU
 * [IosLiquidGlassDrawable] (AGSL RuntimeShader, angular Fresnel specular rim).
 * Below API 33: lightweight LayerDrawable fallback.
 *
 * Note: GPU glass drawables each own a RuntimeShader, so they are NOT cached by
 * ConstantState. They are built once per view on attach / state change - never
 * inside onDraw / onLayout / scroll callbacks.
 */
object Ios27Tokens {

    // --- iOS 27 exact system colors (Apple Figma Kit) ---
    /** iOS 27 System Blue `#0088FF`. */
    const val IOS27_SYSTEM_BLUE = -16742145        // 0xFF0088FF
    /** iOS 27 System Green `#30D158`. */
    const val IOS27_SYSTEM_GREEN = -13577896        // 0xFF30D158
    /** iOS 27 Destructive Red `#FF383C`. */
    const val IOS27_DESTRUCTIVE_RED = -51140       // 0xFFFF383C

    // Core iOS 27 Dark Mode Liquid Glass colors (fallback path only)
    const val GLASS_INACTIVE_DARK = 0x731C1C1E
    const val GLASS_ACTIVE_BLUE = -872380161       // 0xCC0088FF
    const val GLASS_ACTIVE_GREEN = -869215912      // 0xCC30D158
    const val GLASS_CARD_DARK = -1944314850        // 0x8C1C1C1E
    const val RIM_TOP_LIGHT = 0x59FFFFFF
    const val RIM_BOTTOM_LIGHT = 0x14FFFFFF
    const val RIM_STROKE_LIGHT = 0x42FFFFFF

    // Battery semantic colors
    const val BATTERY_NORMAL = -1                  // 0xFFFFFFFF
    const val BATTERY_CHARGING = -13577896         // 0xFF30D158
    const val BATTERY_LOW_POWER = -24822           // 0xFFFF9F0A
    const val BATTERY_CRITICAL = -47814            // 0xFFFF453A

    // --- iOS 27 exact corner radii (dp) (Apple Figma Kit) ---
    const val RADIUS_QS_TILE_DP = 33f
    const val RADIUS_GLASS_BUTTON_DP = 25f
    const val RADIUS_NOTIFICATION_DP = 23f
    const val RADIUS_NOTIFICATION_LARGE_DP = 26f
    const val RADIUS_SLIDER_DP = 28f
    const val RADIUS_DOCK_DP = 32f

    @Volatile private var qsInactiveState: Drawable.ConstantState? = null
    @Volatile private var qsActiveBlueState: Drawable.ConstantState? = null
    @Volatile private var notifCardState: Drawable.ConstantState? = null
    @Volatile private var notifCardLargeState: Drawable.ConstantState? = null

    private fun buildLiquidGlass(radiusPx: Float, fillColor: Int, strokePx: Int): LayerDrawable {
        val fill = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
        }
        val specular = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(RIM_TOP_LIGHT, RIM_BOTTOM_LIGHT)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setStroke(strokePx, RIM_STROKE_LIGHT)
        }
        return LayerDrawable(arrayOf(fill, specular))
    }

    /** AGSL glass, or null if shader compile fails (falls back to LayerDrawable). */
    private fun agslOrNull(radiusPx: Float, mode: GlassMode, active: Boolean = false): IosLiquidGlassDrawable? =
        runCatching { IosLiquidGlassDrawable(radiusPx = radiusPx, mode = mode, active = active) }.getOrNull()

    /**
     * AGSL glass wrapped as a single-layer LayerDrawable. Required by Vivo's
     * NotificationBackgroundView which casts custom backgrounds to LayerDrawable
     * (getBaseBackgroundLayer). Never return a raw IosLiquidGlassDrawable there.
     */
    private fun layeredGlassOrNull(radiusPx: Float, mode: GlassMode): LayerDrawable? =
        runCatching {
            LayerDrawable(arrayOf(agslOrNull(radiusPx, mode) ?: return null))
        }.getOrNull()
    fun getQsTileGlass(res: Resources, active: Boolean): Drawable {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val d = res.displayMetrics.density
            agslOrNull(RADIUS_QS_TILE_DP * d, GlassMode.BLUE, active)?.let { return it }
        }
        val cached = if (active) qsActiveBlueState else qsInactiveState
        if (cached != null) return cached.newDrawable(res)

        val d = res.displayMetrics.density
        val built = buildLiquidGlass(
            radiusPx = RADIUS_QS_TILE_DP * d,
            fillColor = if (active) GLASS_ACTIVE_BLUE else GLASS_INACTIVE_DARK,
            strokePx = (d).toInt().coerceAtLeast(1)
        )
        if (active) qsActiveBlueState = built.constantState else qsInactiveState = built.constantState
        return built
    }

    fun getNotificationGlass(res: Resources): Drawable {
        // Vivo NotificationBackgroundView.setCustomBackground -> setTint ->
        // getBaseBackgroundLayer() hard-casts the background to LayerDrawable.
        // AGSL glass MUST be wrapped or SystemUI crashes with ClassCastException.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val d = res.displayMetrics.density
            layeredGlassOrNull(RADIUS_NOTIFICATION_DP * d, GlassMode.DARK)?.let { return it }
        }
        notifCardState?.let { return it.newDrawable(res) }
        val d = res.displayMetrics.density
        val built = buildLiquidGlass(
            radiusPx = RADIUS_NOTIFICATION_DP * d,
            fillColor = GLASS_CARD_DARK,
            strokePx = (d).toInt().coerceAtLeast(1)
        )
        notifCardState = built.constantState
        return built
    }

    /** Large notification card (26dp radius). */
    fun getNotificationGlassLarge(res: Resources): Drawable {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val d = res.displayMetrics.density
            layeredGlassOrNull(RADIUS_NOTIFICATION_LARGE_DP * d, GlassMode.DARK)?.let { return it }
        }
        notifCardLargeState?.let { return it.newDrawable(res) }
        val d = res.displayMetrics.density
        val built = buildLiquidGlass(
            radiusPx = RADIUS_NOTIFICATION_LARGE_DP * d,
            fillColor = GLASS_CARD_DARK,
            strokePx = (d).toInt().coerceAtLeast(1)
        )
        notifCardLargeState = built.constantState
        return built
    }
}