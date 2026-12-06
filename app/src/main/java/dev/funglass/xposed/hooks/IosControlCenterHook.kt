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
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap

/**
 * Phase 2D: true full-screen iOS 27 Control Center.
 *
 * REA evidence (docs/vivo_v27_findings.md):
 *  - Shade root: com.android.systemui.shade.NotificationShadeWindowView
 *    (id legacy_window_root), full-screen 1080x2400.
 *  - Status bar window: com.android.systemui.statusbar.window.StatusBarWindowView,
 *    only the 88px status-bar strip, drawn ABOVE the shade.
 *  - Stock QS lives OUTSIDE QuickQSPanel; further pull switches to Funtouch's
 *    blank 15-dot expanded QS page; shade intercepts vertical slider drags.
 *
 * Design: ONE full-screen [Ios27ControlCenterOverlay] is attached to the
 * first full-screen root (NotificationShadeWindowView). A
 * [SplitEdgeGestureCatcher] strip is attached to every shade/status-bar root
 * and wired to that same overlay. Touches in the top-right 40% that drag down
 * are swallowed so Funtouch's stock QS never opens; left/center drags return
 * false so the normal notification shade is untouched.
 *
 * Crash safety: every callback is wrapped in runCatching and logs
 * [MainHook.TAG] ERROR on failure. Views are only added, never removed.
 */
object IosControlCenterHook {

    private const val TAG_OVERLAY = "FunGlass-overlay"
    private const val TAG_CATCHER = "FunGlass-catcher"

    private val attached = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())
    private var primaryOverlay: WeakReference<Ios27ControlCenterOverlay>? = null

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
        if (attached.containsKey(root)) return
        val baseRes = root.resources
        val ctx = root.context
        val density = baseRes.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()

        val statusBarHeight = runCatching {
            val id = baseRes.getIdentifier("status_bar_height", "dimen", "android")
            if (id != 0) baseRes.getDimensionPixelSize(id) else dp(28)
        }.getOrDefault(dp(28))

        // Reuse the one full-screen overlay across every root. Creating a
        // second one inside the 88px StatusBarWindowView clips it to the
        // status-bar strip, which is exactly the Phase 2C fallback we must
        // not reintroduce.
        val existing = primaryOverlay?.get()
        val shared: Ios27ControlCenterOverlay = if (existing != null && existing.parent != null) {
            existing
        } else {
            val moduleRes = runCatching {
                XModuleResources.createInstance(MainHook.modulePath, baseRes as? XResources)
            }.getOrNull() ?: baseRes
            val created = Ios27ControlCenterOverlay(root, moduleRes)
            primaryOverlay = WeakReference(created)
            addOverlay(root, created)
            created
        }

        if ((0 until root.childCount).none { root.getChildAt(it)?.tag == TAG_CATCHER }) {
            val catcher = SplitEdgeGestureCatcher(ctx).apply {
                tag = TAG_CATCHER
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    statusBarHeight + dp(48),
                    android.view.Gravity.TOP
                )
                onOpen = { shared.open() }
                isSuspended = { shared.isShowing }
            }
            runCatching {
                root.addView(catcher)
                XposedBridge.log("${MainHook.TAG} CC catcher attached to $root")
            }.onFailure {
                XposedBridge.log("${MainHook.TAG} ERROR: CC add catcher: $it")
            }
        }

        attached[root] = true
    }

    private fun addOverlay(root: ViewGroup, overlay: Ios27ControlCenterOverlay) {
        overlay.tag = TAG_OVERLAY
        overlay.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        runCatching {
            root.addView(overlay)
            XposedBridge.log("${MainHook.TAG} CC overlay attached to $root")
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC add overlay: $it")
        }
    }
}
