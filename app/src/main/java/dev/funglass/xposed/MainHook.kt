package dev.funglass.xposed

import de.robv.android.xposed.IXposedHookInitPackageResources
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_InitPackageResources
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.hooks.IosControlCenterHook
import dev.funglass.xposed.hooks.LiquidGlassHook
import dev.funglass.xposed.hooks.StatusBarIconsHook
import dev.funglass.xposed.hooks.SystemUiInspectorHook

class MainHook : IXposedHookZygoteInit, IXposedHookLoadPackage, IXposedHookInitPackageResources {

    companion object {
        const val TAG = "[FunGlass]"
        const val SYSTEMUI_PKG = "com.android.systemui"
        lateinit var modulePath: String
    }

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        runCatching {
            modulePath = startupParam.modulePath
        }.onFailure { XposedBridge.log("$TAG initZygote error: $it") }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching {
            if (lpparam.packageName != SYSTEMUI_PKG) return
            // Main SystemUI process only; secondary processes must not count
            // toward the boot guard or receive duplicate hooks.
            val proc = runCatching { lpparam.processName }.getOrNull()
            if (proc != null && proc != SYSTEMUI_PKG) return

            // Bootloop Crash Guard: 3+ SystemUI inits in 25s => skip all hooks.
            if (BootGuard.checkAndArm()) {
                XposedBridge.log("$TAG hook init skipped (safe mode)")
                return
            }

            XposedBridge.log("$TAG Hooking $SYSTEMUI_PKG on Funtouch OS 15 (Phase 2D iOS 27 Control Center)")
            runCatching { SystemUiInspectorHook.init(lpparam) }
                .onFailure { XposedBridge.log("$TAG Inspector error: $it") }
            runCatching { StatusBarIconsHook.initLoadPackage(lpparam) }
                .onFailure { XposedBridge.log("$TAG StatusBar hook error: $it") }
            runCatching { LiquidGlassHook.init(lpparam) }
                .onFailure { XposedBridge.log("$TAG LiquidGlass hook error: $it") }
            runCatching { IosControlCenterHook.init(lpparam) }
                .onFailure { XposedBridge.log("$TAG ControlCenter hook error: $it") }
        }.onFailure { XposedBridge.log("$TAG handleLoadPackage error: $it") }
    }

    override fun handleInitPackageResources(resparam: XC_InitPackageResources.InitPackageResourcesParam) {
        runCatching {
            if (resparam.packageName != SYSTEMUI_PKG) return
            if (BootGuard.active) return

            runCatching { StatusBarIconsHook.initResources(resparam, modulePath) }
                .onFailure { XposedBridge.log("$TAG Resource hook error: $it") }
        }.onFailure { XposedBridge.log("$TAG handleInitPackageResources error: $it") }
    }
}

