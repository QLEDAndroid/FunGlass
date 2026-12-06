package dev.funglass.xposed.hooks

import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewOutlineProvider
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.MainHook
import dev.funglass.xposed.kit.Ios27Tokens
import dev.funglass.xposed.kit.IosLiquidGlassDrawable
import java.util.Collections
import java.util.WeakHashMap

/**
 * Phase 2B: iOS 27 Liquid Glass for notification cards only.
 *
 * QS tile recoloring was REMOVED in Phase 2B - the stock Funtouch OS Control
 * Center is replaced wholesale by [IosControlCenterHook] /
 * [dev.funglass.xposed.kit.Ios27ControlCenterView].
 *
 * REA evidence (device_dump/SystemUI.apk DEX):
 *  - com.android.systemui.statusbar.notification.row.NotificationBackgroundView
 *      #setCustomBackground(Drawable) / #updateBackground()
 *
 * Every callback is wrapped in runCatching (zero SystemUI crash policy). Glass
 * drawables use Ios27Tokens caches so nothing is built per frame.
 */
object LiquidGlassHook {

    private const val NOTIF_VIEW =
        "com.android.systemui.statusbar.notification.row.NotificationBackgroundView"

    private val notifStyled = Collections.synchronizedMap(WeakHashMap<View, Boolean>())

    /** Rounded clip so Vivo's inner row/background views cannot paint square corners. */
    private val roundedOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(
                0, 0, view.width, view.height,
                view.resources.displayMetrics.density * Ios27Tokens.RADIUS_NOTIFICATION_DP
            )
        }
    }

    private fun clipRounded(view: View) {
        view.outlineProvider = roundedOutline
        view.clipToOutline = true
    }

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching { hookNotifications(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass notifications: $it") }
    }

    private fun hookNotifications(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = XposedHelpers.findClassIfExists(NOTIF_VIEW, lpparam.classLoader) ?: return

        guardBackgroundCasts(cls)

        // Never swap the argument: Vivo keeps the passed drawable as
        // mCustomBackground and hard-casts it (GradientDrawable / LayerDrawable).
        // Instead let Vivo finish its own books, then paint our glass on top.
        XposedBridge.hookAllMethods(cls, "setCustomBackground", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    val view = param.thisObject as? View ?: return@runCatching
                    val d = param.args.firstOrNull() as? GradientDrawable ?: return@runCatching
                    // Keep Vivo's internal state iOS-shaped for later re-applies.
                    d.cornerRadius = Ios27Tokens.RADIUS_NOTIFICATION_DP *
                        view.resources.displayMetrics.density
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass notif radii: $it")
                }
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val view = param.thisObject as? View ?: return@runCatching
                    if (param.args.firstOrNull() !is Drawable) return@runCatching
                    view.background = Ios27Tokens.getNotificationGlass(view.resources)
                    clipRounded(view)
                    notifStyled[view] = true
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass notif background: $it")
                }
            }
        })

        // Some rows never call setCustomBackground; style them once after the
        // first background/radius update pass instead.
        XposedBridge.hookAllMethods(cls, "updateBackground", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val view = param.thisObject as? View ?: return@runCatching
                    if (notifStyled.putIfAbsent(view, true) != null) return@runCatching
                    // Never pass glass into Vivo's setCustomBackground (it stores
                    // and later casts it). Paint it directly instead.
                    view.background = Ios27Tokens.getNotificationGlass(view.resources)
                    clipRounded(view)
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass notif update: $it")
                }
            }
        })

        XposedBridge.log("${MainHook.TAG} LiquidGlass notifications hooked")
    }

    /**
     * Vivo NotificationBackgroundView hard-casts its background drawable:
     *  - updateBackgroundRadii(): (GradientDrawable) background
     *  - getBaseBackgroundLayer(): (LayerDrawable) background
     * When our AGSL glass is installed those casts crash. Short-circuit both
     * methods while the glass is active; Vivo keeps its own drawable in
     * mCustomBackground (GradientDrawable) so its internal state stays valid.
     */
    private fun guardBackgroundCasts(cls: Class<*>) {
        // getBaseBackgroundLayer() is declared to return LayerDrawable, so the
        // fallback must be one too (only the inner tint layer is materialised
        // here; the visible background stays the AGSL glass).
        val fallback = LayerDrawable(arrayOf(GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = Ios27Tokens.RADIUS_NOTIFICATION_DP * 3f // ~23dp @3x density
            setColor(Ios27Tokens.GLASS_CARD_DARK)
        }))
        fun isGlass(view: Any?): Boolean =
            view is View && view.background is IosLiquidGlassDrawable

        XposedBridge.hookAllMethods(cls, "updateBackgroundRadii", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    if (isGlass(param.thisObject)) param.result = null
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass radii guard: $it")
                }
            }
        })

        XposedBridge.hookAllMethods(cls, "getBaseBackgroundLayer", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    if (isGlass(param.thisObject)) param.result = fallback
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass layer guard: $it")
                }
            }
        })
    }
}
