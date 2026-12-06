import io, sys

content = r'''package dev.funglass.xposed.hooks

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
 * Phase 2A: iOS 27 Liquid Glass for Control Center tiles + notification cards.
 *
 * REA evidence (device_dump/SystemUI.apk DEX):
 *  - com.vivo.systemui.qs.paneltile.PanelTileView#handleStateChanged()V
 *  - com.vivo.systemui.qs.tileimpl.QSTileBaseView#handleStateChanged()V
 *  - com.vivo.systemui.qs.tileimpl.QSTileView#handleStateChanged()V
 *  - com.android.systemui.qs.tileimpl.QSTileViewImpl#handleStateChanged()V
 *  - com.android.systemui.statusbar.notification.row.NotificationBackgroundView
 *      #setCustomBackground(Drawable) / #updateBackground()
 *
 * Every callback is wrapped in runCatching (zero SystemUI crash policy). Drawables
 * come from Ios27Tokens ConstantState caches so no building happens per frame;
 * all work happens on state changes only.
 */
object LiquidGlassHook {

    /** Both in-APK and plugin-package variants seen across Vivo builds. */
    private val TILE_CLASSES = arrayOf(
        "com.vivo.systemui.qs.paneltile.PanelTileView",
        "com.vivo.systemui.qs.tileimpl.QSTileView",
        "com.vivo.systemui.qs.tileimpl.QSTileBaseView",
        "com.android.systemui.qs.tileimpl.QSTileViewImpl",
        "com.vivo.systemuiplugin.qs.paneltile.PanelTileView",
        "com.vivo.systemuiplugin.qs.tileimpl.QSTileView",
        "com.vivo.systemuiplugin.qs.tileimpl.QSTileBaseView"
    )

    private const val NOTIF_VIEW =
        "com.android.systemui.statusbar.notification.row.NotificationBackgroundView"

    private val notifStyled = Collections.synchronizedMap(WeakHashMap<View, Boolean>())

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        val seen = HashSet<Class<*>>()
        for (name in TILE_CLASSES) {
            runCatching { hookTile(name, lpparam, seen) }
                .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass $name: $it") }
        }
        runCatching { hookNotifications(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass notifications: $it") }
    }

    private fun hookTile(
        name: String,
        lpparam: XC_LoadPackage.LoadPackageParam,
        seen: MutableSet<Class<*>>
    ) {
        val cls = XposedHelpers.findClassIfExists(name, lpparam.classLoader) ?: return
        if (!seen.add(cls)) return
        XposedBridge.hookAllMethods(cls, "handleStateChanged", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val tileView = param.thisObject as? View ?: return@runCatching
                    val active = tileView.isSelected || tileView.isActivated
                    tileView.background = Ios27Tokens.getQsTileGlass(tileView.resources, active)
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: LiquidGlass tile $name: $it")
                }
            }
        })
        XposedBridge.log("${MainHook.TAG} LiquidGlass tile hooked: $name")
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
'''

path = 'app/src/main/java/dev/funglass/xposed/hooks/LiquidGlassHook.kt'
with open(path, 'w', encoding='utf-8-sig', newline='') as f:
    f.write(content)
print('wrote', path)
