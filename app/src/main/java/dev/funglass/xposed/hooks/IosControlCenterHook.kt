package dev.funglass.xposed.hooks

import android.content.res.XModuleResources
import android.content.res.XResources
import android.view.KeyEvent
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
 * Design: ONE full-screen [Ios27ControlCenterOverlay] is attached ONLY to the
 * full-screen NotificationShadeWindowView. A [SplitEdgeGestureCatcher] strip is
 * attached to every shade/status-bar root and wired to that same overlay.
 * Touches in the top-right 40% that drag down are swallowed so Funtouch's stock
 * QS never opens; left/center drags return false so the normal notification
 * shade is untouched. Back-key dismissal is hooked per-instance on the shade
 * root's own class (avoids a second SystemUI classloader lookup that fails on
 * some Vivo reloads).
 *
 * Crash safety: every callback is wrapped in runCatching and logs
 * [MainHook.TAG] ERROR on failure.
 */
object IosControlCenterHook {

    private const val TAG_OVERLAY = "FunGlass-overlay"
    private const val TAG_CATCHER = "FunGlass-catcher"

    private val attached = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())
    private val backKeyHooked = Collections.synchronizedSet(HashSet<String>())
    private var shadeRoot: WeakReference<ViewGroup>? = null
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

        val isShadeRoot = root.javaClass.name.contains("NotificationShadeWindowView")
        if (isShadeRoot) {
            shadeRoot = WeakReference(root)
            // The 88px StatusBarWindowView would clip a MATCH_PARENT overlay to
            // the status-bar strip (Phase 2C fallback), so the overlay is only
            // ever parented to the full-screen shade root.
            ensureOverlay()
            hookBackKey(root)
        }

        if ((0 until root.childCount).none { root.getChildAt(it)?.tag == TAG_CATCHER }) {
            val catcher = SplitEdgeGestureCatcher(ctx).apply {
                tag = TAG_CATCHER
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    statusBarHeight + dp(48),
                    android.view.Gravity.TOP
                )
                canOpen = { ensureOverlay() != null }
                onOpen = {
                    runCatching { ensureOverlay()?.open() }
                        .onFailure {
                            XposedBridge.log("${MainHook.TAG} ERROR: CC open from catcher: $it")
                        }
                }
                isSuspended = { primaryOverlay?.get()?.isShowing == true }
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

    private fun hookBackKey(root: ViewGroup) {
        val className = root.javaClass.name
        if (!backKeyHooked.add(className)) return
        runCatching {
            var cls: Class<*>? = root.javaClass
            var method: java.lang.reflect.Method? = null
            while (cls != null && method == null) {
                method = XposedHelpers.findMethodExactIfExists(
                    cls, "dispatchKeyEvent", KeyEvent::class.java
                )
                cls = cls.superclass
            }
            if (method == null) {
                XposedBridge.log("${MainHook.TAG} CC back-key hook skipped (no dispatchKeyEvent on $className)")
                return@runCatching
            }
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    runCatching {
                        val event = param.args.getOrNull(0) as? KeyEvent ?: return@runCatching
                        if (event.keyCode != KeyEvent.KEYCODE_BACK) return@runCatching
                        if (event.action != KeyEvent.ACTION_UP) return@runCatching
                        val overlay = primaryOverlay?.get() ?: return@runCatching
                        if (overlay.isShowing) {
                            overlay.close()
                            param.result = true
                        }
                    }.onFailure {
                        XposedBridge.log("${MainHook.TAG} ERROR: CC back key: $it")
                    }
                }
            })
            XposedBridge.log("${MainHook.TAG} CC back-key hooked on $className")
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC back-key hook setup: $it")
        }
    }

    private fun ensureOverlay(): Ios27ControlCenterOverlay? {
        val existing = primaryOverlay?.get()
        if (existing != null) {
            if (existing.parent == null) {
                shadeRoot?.get()?.let { addOverlay(it, existing) }
            }
            return existing
        }
        val root = shadeRoot?.get() ?: return null
        val baseRes = root.resources
        val moduleRes = runCatching {
            XModuleResources.createInstance(MainHook.modulePath, baseRes as? XResources)
        }.getOrNull() ?: baseRes
        val created = Ios27ControlCenterOverlay(root, moduleRes)
        primaryOverlay = WeakReference(created)
        addOverlay(root, created)
        return created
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