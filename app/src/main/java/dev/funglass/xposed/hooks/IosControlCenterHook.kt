package dev.funglass.xposed.hooks

import android.content.res.XModuleResources
import android.content.res.XResources
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.MainHook
import dev.funglass.xposed.kit.Ios27ControlCenterOverlay
import dev.funglass.xposed.kit.SplitEdgeGestureCatcher
import java.util.Collections
import java.util.WeakHashMap

/**
 * Phase 2D: true full-screen iOS 27 Control Center.
 *
 * REA evidence (docs/vivo_v27_findings.md):
 *  - Shade root: com.android.systemui.shade.NotificationShadeWindowView
 *    (id legacy_window_root)
 *  - NotificationPanelView (id notification_panel)
 *  - Stock QS lives OUTSIDE QuickQSPanel; further pull switches to Funtouch's
 *    blank 15-dot expanded QS page; shade intercepts vertical slider drags.
 *
 * Instead of injecting into QuickQSPanel, a full-screen
 * [Ios27ControlCenterOverlay] (MATCH_PARENT x MATCH_PARENT, GONE by default)
 * is attached directly to the shade root. A [SplitEdgeGestureCatcher] strip
 * pinned over the top-right 40% of the status bar intercepts downward drags,
 * consumes them so Funtouch's stock QS shade NEVER opens, and opens the iOS 27
 * overlay. Downward drags on the left/center are ignored so the normal
 * notification shade still works.
 *
 * Crash safety: every callback is wrapped in runCatching and logs
 * [MainHook.TAG] ERROR on failure. Views are only added, never removed.
 */
object IosControlCenterHook {

    private const val TAG_OVERLAY = "FunGlass-overlay"
    private const val TAG_CATCHER = "FunGlass-catcher"

    private val attached = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching { hookShadeRootAttach(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC init: $it") }
    }

    private fun hookShadeRootAttach(lpparam: XC_LoadPackage.LoadPackageParam) {
        val viewClass = XposedHelpers.findClass("android.view.View", lpparam.classLoader)
        XposedBridge.hookAllMethods(viewClass, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val root = param.thisObject as? ViewGroup ?: return@runCatching
                    val name = root.javaClass.name
                    if (!name.contains("NotificationShadeWindowView") &&
                        !name.contains("StatusBarWindowView")
                    ) return@runCatching
                    root.post {
                        runCatching { attachOverlay(root) }
                            .onFailure {
                                XposedBridge.log("${MainHook.TAG} ERROR: CC attach: $it")
                            }
                    }
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: CC root hook: $it")
                }
            }
        })
        XposedBridge.log("${MainHook.TAG} CC shade-root attach hooked (Phase 2D)")
    }

    private fun attachOverlay(root: ViewGroup) {
        val alreadyOverlay = (0 until root.childCount).any {
            root.getChildAt(it)?.tag == TAG_OVERLAY
        }
        if (alreadyOverlay || attached.containsKey(root)) {
            attached[root] = true
            return
        }

        val baseRes = root.resources
        val moduleRes = runCatching {
            XModuleResources.createInstance(MainHook.modulePath, baseRes as? XResources)
        }.getOrNull() ?: baseRes

        val ctx = root.context
        val density = baseRes.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()

        val statusBarHeight = runCatching {
            val id = baseRes.getIdentifier("status_bar_height", "dimen", "android")
            if (id != 0) baseRes.getDimensionPixelSize(id) else dp(28)
        }.getOrDefault(dp(28))

        val overlay = Ios27ControlCenterOverlay(root, moduleRes).apply {
            tag = TAG_OVERLAY
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val catcher = SplitEdgeGestureCatcher(ctx).apply {
            tag = TAG_CATCHER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                statusBarHeight + dp(48),
                android.view.Gravity.TOP
            )
        }

        catcher.onOpen = { overlay.open() }
        catcher.isSuspended = { overlay.isShowing }

        runCatching {
            root.addView(overlay)
            root.addView(catcher)
            attached[root] = true
            XposedBridge.log("${MainHook.TAG} CC overlay + catcher attached to $root")
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC add views: $it")
        }
    }
}
