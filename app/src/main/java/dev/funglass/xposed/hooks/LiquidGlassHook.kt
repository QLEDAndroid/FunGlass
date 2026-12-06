package dev.funglass.xposed.hooks

import android.graphics.drawable.Drawable
import android.view.View
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.MainHook
import dev.funglass.xposed.kit.Ios27Tokens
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

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching { hookNotifications(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass notifications: $it") }
    }

    private fun hookNotifications(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = XposedHelpers.findClassIfExists(NOTIF_VIEW, lpparam.classLoader) ?: return

        // Swap the notification's custom background for iOS 27 glass before the
        // system stores it, so Vivo's own tint/alpha pass still applies on top.
        XposedBridge.hookAllMethods(cls, "setCustomBackground", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching {
                    val view = param.thisObject as? View ?: return@runCatching
                    if (param.args.size != 1 || param.args[0] !is Drawable) return@runCatching
                    param.args[0] = Ios27Tokens.getNotificationGlass(view.resources)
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
                    XposedHelpers.callMethod(
                        view,
                        "setCustomBackground",
                        Ios27Tokens.getNotificationGlass(view.resources)
                    )
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass notif update: $it")
                }
            }
        })

        XposedBridge.log("${MainHook.TAG} LiquidGlass notifications hooked")
    }
}
