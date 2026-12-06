package dev.funglass.xposed.hooks

import android.content.res.XModuleResources
import android.view.View
import android.view.ViewGroup
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.MainHook
import dev.funglass.xposed.kit.Ios27ControlCenterView
import java.util.Collections
import java.util.WeakHashMap

/**
 * Phase 2B: full iOS 27 Control Center replacement.
 *
 * REA evidence (docs/vivo_v27_findings.md):
 *  - com.vivo.systemuiplugin.android.systemui.qs.QuickQSPanel (id quick_qs_panel)
 *  - com.vivo.systemuiplugin.android.systemui.qs.QuickStatusBarHeader (id header)
 *  - com.android.systemui.shade.NotificationsQuickSettingsContainer
 *
 * The stock Funtouch OS QS children (Vivo header, Wi-Fi/Cellular pills, six
 * circular toggles, brightness bar) are hidden with View.GONE; a native
 * [Ios27ControlCenterView] is attached in their place. Only the panel's own
 * children are touched, so shade expand/collapse gestures on the parent
 * container keep working.
 */
object IosControlCenterHook {

    private const val QUICK_QS = "com.vivo.systemuiplugin.android.systemui.qs.QuickQSPanel"
    private const val QS_PANEL = "com.android.systemui.qs.QSPanel"
    private const val VIVO_QS_PANEL = "com.vivo.systemuiplugin.android.systemui.qs.QSPanel"
    private const val HEADER = "com.vivo.systemuiplugin.android.systemui.qs.QuickStatusBarHeader"
    private const val CONTAINER = "com.android.systemui.shade.NotificationsQuickSettingsContainer"

    private const val PHASE = "FunGlass"

    private val injected = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        for (name in arrayOf(QUICK_QS, QS_PANEL, VIVO_QS_PANEL)) {
            runCatching { hookPanel(name, lpparam) }
                .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC panel $name: $it") }
        }
        runCatching { hookHeader(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC header: $it") }
        runCatching { hookContainer(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC container: $it") }
    }

    private fun hookPanel(name: String, lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = XposedHelpers.findClassIfExists(name, lpparam.classLoader) ?: return
        XposedBridge.hookAllMethods(cls, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val panel = param.thisObject as? ViewGroup ?: return@runCatching
                    injectInto(panel)
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: CC attach $name: $it")
                }
            }
        })
        XposedBridge.log("${MainHook.TAG} CC panel hooked: $name")
    }

    private fun hookHeader(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = XposedHelpers.findClassIfExists(HEADER, lpparam.classLoader) ?: return
        XposedBridge.hookAllMethods(cls, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val header = param.thisObject as? View ?: return@runCatching
                    header.visibility = View.GONE
                    XposedBridge.log("${MainHook.TAG} CC hid stock header")
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: CC hide header: $it")
                }
            }
        })
    }

    private fun hookContainer(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = XposedHelpers.findClassIfExists(CONTAINER, lpparam.classLoader) ?: return
        XposedBridge.hookAllMethods(cls, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val root = param.thisObject as? View ?: return@runCatching
                    hideById(root, "header")
                    XposedBridge.log("${MainHook.TAG} CC container scanned")
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: CC container: $it")
                }
            }
        })
    }

    /** Hides every stock child of the QS panel, then attaches the iOS 27 view. */
    private fun injectInto(panel: ViewGroup) {
        if (injected.putIfAbsent(panel, true) != null) return
        runCatching {
            val context = panel.context
            val moduleRes = XModuleResources.createInstance(MainHook.modulePath, context.resources as? android.content.res.XResources)
            for (i in 0 until panel.childCount) {
                val child = panel.getChildAt(i) ?: continue
                child.visibility = View.GONE
            }
            val cc = Ios27ControlCenterView(context, moduleRes)
            cc.tag = "$PHASE-cc"
            // Ask the host panel for its own LayoutParams subclass so no
            // ClassCast / IllegalArgumentException can occur on Vivo ViewGroups.
            val base = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            cc.layoutParams = (XposedHelpers.callMethod(panel, "generateLayoutParams", base) as? ViewGroup.LayoutParams) ?: base
            panel.addView(cc)
            XposedBridge.log("${MainHook.TAG} Ios27ControlCenterView injected into ${panel.javaClass.simpleName}")
        }.onFailure {
            injected.remove(panel)
            XposedBridge.log("${MainHook.TAG} ERROR: CC inject: $it")
        }
    }

    private fun hideById(root: View, name: String) {
        runCatching {
            val res = root.resources
            val id = res.getIdentifier(name, "id", MainHook.SYSTEMUI_PKG).takeIf { it != 0 }
                ?: res.getIdentifier(name, "id", "com.vivo.systemuiplugin")
            if (id != 0) {
                root.findViewById<View>(id)?.visibility = View.GONE
            }
        }
    }
}
