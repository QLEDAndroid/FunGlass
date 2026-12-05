package dev.funglass.xposed.kit

import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable

/**
 * 1:1 iOS 27 Liquid Glass design tokens & cached lightweight drawable builders.
 * Zero per-frame allocations — safe for Vivo V27 5G (Dimensity 7200).
 */
object Ios27Tokens {

    // Core iOS 27 Dark Mode Liquid Glass colors
    const val GLASS_INACTIVE_DARK = 0x731C1C1E
    const val GLASS_ACTIVE_BLUE = -871725825 // 0xCC0A84FF
    const val GLASS_ACTIVE_GREEN = -869215912 // 0xCC30D158
    const val GLASS_CARD_DARK = -1944314850 // 0x8C1C1C1E
    const val RIM_TOP_LIGHT = 0x59FFFFFF
    const val RIM_BOTTOM_LIGHT = 0x14FFFFFF
    const val RIM_STROKE_LIGHT = 0x42FFFFFF

    // Battery semantic colors
    const val BATTERY_NORMAL = -1 // 0xFFFFFFFF
    const val BATTERY_CHARGING = -13577896 // 0xFF30D158
    const val BATTERY_LOW_POWER = -24822 // 0xFFFF9F0A
    const val BATTERY_CRITICAL = -47814 // 0xFFFF453A

    // Radii in dp
    const val RADIUS_QS_TILE_DP = 24f
    const val RADIUS_NOTIFICATION_DP = 22f
    const val RADIUS_SLIDER_DP = 28f
    const val RADIUS_DOCK_DP = 32f

    private var qsInactiveState: Drawable.ConstantState? = null
    private var qsActiveBlueState: Drawable.ConstantState? = null
    private var notifCardState: Drawable.ConstantState? = null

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

    fun getQsTileGlass(res: Resources, active: Boolean): Drawable {
        val cached = if (active) qsActiveBlueState else qsInactiveState
        if (cached != null) return cached.newDrawable(res)

        val d = res.displayMetrics.density
        val built = buildLiquidGlass(
            radiusPx = RADIUS_QS_TILE_DP * d,
            fillColor = if (active) GLASS_ACTIVE_BLUE else GLASS_INACTIVE_DARK,
            strokePx = (1f * d).toInt().coerceAtLeast(1)
        )
        if (active) qsActiveBlueState = built.constantState else qsInactiveState = built.constantState
        return built
    }

    fun getNotificationGlass(res: Resources): Drawable {
        notifCardState?.let { return it.newDrawable(res) }
        val d = res.displayMetrics.density
        val built = buildLiquidGlass(
            radiusPx = RADIUS_NOTIFICATION_DP * d,
            fillColor = GLASS_CARD_DARK,
            strokePx = (1f * d).toInt().coerceAtLeast(1)
        )
        notifCardState = built.constantState
        return built
    }
}
