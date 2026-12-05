package dev.funglass.xposed.hooks

import android.view.View
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.MainHook
import dev.funglass.xposed.kit.Ios27Tokens

/**
 * Phase 2: Lightweight iOS 27 Liquid Glass hook powered by Ios27Tokens cached drawables.
 */
object LiquidGlassHook {

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        val qsTileClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.qs.tileimpl.QSTileViewImpl",
            lpparam.classLoader
        ) ?: return

        XposedBridge.hookAllMethods(qsTileClass, "handleStateChanged", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val tileView = param.thisObject as? View ?: return
                    val isActive = tileView.isSelected || tileView.isActivated
                    tileView.background = Ios27Tokens.getQsTileGlass(tileView.resources, isActive)
                }.onFailure { XposedBridge.log("${MainHook.TAG} LiquidGlass callback error: $it") }
            }
        })
        XposedBridge.log("${MainHook.TAG} Hooked QSTileViewImpl with Ios27Tokens Liquid Glass")
    }
}