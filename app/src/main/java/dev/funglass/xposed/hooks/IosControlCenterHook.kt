package dev.funglass.xposed.hooks

import android.content.res.XModuleResources
import android.content.res.XResources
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
 * The stock Funtouch OS QS children are replaced with a native
 * [Ios27ControlCenterView]. Only the panel's own children are touched, so
 * shade expand/collapse gestures on the parent container keep working.
 *
 * Crash safety:
 *  - Injection is never done synchronously inside onAttachedToWindow; it is
 *    always posted to the panel's own message queue after attach.
 *  - Injection is idempotent via a view tag, so repeated attaches cannot
 *    stack duplicate views.
 *  - Only the QuickQSPanel gets the full replacement; the wider QSPanel
 *    containers only have the stock header hidden to avoid nested injection.
 *  - Every hook callback and every view mutation is wrapped in runCatching.
 */
object IosControlCenterHook {

    private const val QUICK_QS = "com.vivo.systemuiplugin.android.systemui.qs.QuickQSPanel"
    private const val QS_PANEL = "com.android.systemui.qs.QSPanel"
    private const val VIVO_QS_PANEL = "com.vivo.systemuiplugin.android.systemui.qs.QSPanel"
    private const val HEADER = "com.vivo.systemuiplugin.android.systemui.qs.QuickStatusBarHeader"
    private const val CONTAINER = "com.android.systemui.shade.NotificationsQuickSettingsContainer"

    private const val TAG_CC = "FunGlass-cc"
    private const val TAG_HIDDEN = "FunGlass-hidden"

    private val injected = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching { hookViewAttach(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC view attach: $it") }
        runCatching { hookPanel(QUICK_QS, lpparam, full = true) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC panel $QUICK_QS: $it") }
        for (name in arrayOf(QS_PANEL, VIVO_QS_PANEL)) {
            runCatching { hookPanel(name, lpparam, full = false) }
                .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC panel $name: $it") }
        }
        runCatching { hookHeader(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC header: $it") }
        runCatching { hookContainer(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC container: $it") }
    }

    /**
     * QSPanel/QuickQSPanel live in the Vivo plugin class loader and do not
     * declare onAttachedToWindow themselves, so hooking that method on those
     * classes never fires. Hook View.onAttachedToWindow once and route by the
     * concrete class name. Filter is a cheap string check, wrapped in runCatching.
     */
    private fun hookViewAttach(lpparam: XC_LoadPackage.LoadPackageParam) {
        XposedBridge.hookAllMethods(View::class.java, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val view = param.thisObject as? ViewGroup ?: return@runCatching
                    val name = view.javaClass.name
                    when {
                        name.contains("QuickQSPanel") -> view.post {
                            runCatching { injectInto(view) }
                                .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC qqs attach: $it") }
                        }
                        name.contains("QuickStatusBarHeader") -> view.post {
                            runCatching {
                                if (view.tag != TAG_HIDDEN) {
                                    view.tag = TAG_HIDDEN
                                    view.visibility = View.GONE
                                    XposedBridge.log("${MainHook.TAG} CC hid stock header")
                                }
                            }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC hide header: $it") }
                        }
                        name.contains("QSPanel") -> view.post {
                            runCatching {
                                hideStockChildren(view)
                                lazyInjectQuickQs(view)
                            }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC qs attach: $it") }
                        }
                        name.contains("NotificationsQuickSettingsContainer") -> view.post {
                            runCatching {
                                hideById(view, "header")
                                lazyInjectQuickQs(view)
                            }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC container attach: $it") }
                        }
                    }
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: CC view hook: $it")
                }
            }
        })
        XposedBridge.log("${MainHook.TAG} CC view attach hooked (View.onAttachedToWindow)")
    }

    private fun hookPanel(name: String, lpparam: XC_LoadPackage.LoadPackageParam, full: Boolean) {
        val cls = XposedHelpers.findClassIfExists(name, lpparam.classLoader) ?: return
        XposedBridge.hookAllMethods(cls, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val panel = param.thisObject as? ViewGroup ?: return@runCatching
                    // Never mutate the hierarchy during attach; post instead.
                    panel.post {
                        runCatching {
                            if (full) {
                                injectInto(panel)
                            } else if (panel.javaClass.name.contains("QuickQSPanel")) {
                                injectInto(panel)
                            } else {
                                hideStockChildren(panel)
                                lazyInjectQuickQs(panel)
                            }
                        }.onFailure {
                            XposedBridge.log("${MainHook.TAG} ERROR: CC post $name: $it")
                        }
                    }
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
                    header.post {
                        runCatching {
                            if (header.tag != TAG_HIDDEN) {
                                header.tag = TAG_HIDDEN
                                header.visibility = View.GONE
                                XposedBridge.log("${MainHook.TAG} CC hid stock header")
                            }
                        }.onFailure {
                            XposedBridge.log("${MainHook.TAG} ERROR: CC hide header: $it")
                        }
                    }
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: CC header attach: $it")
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
                    root.post {
                        runCatching {
                            hideById(root, "header")
                            (root as? ViewGroup)?.let { lazyInjectQuickQs(it) }
                        }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC container: $it") }
                    }
                }.onFailure {
                    XposedBridge.log("${MainHook.TAG} ERROR: CC container attach: $it")
                }
            }
        })
    }

    /**
     * The Vivo QuickQSPanel class lives in the plugin class loader, so its hook
     * may never resolve. When a stock QSPanel attaches, search its (bounded)
     * subtree for the actual Vivo QuickQSPanel view and inject into that once.
     */
    private fun lazyInjectQuickQs(root: ViewGroup) = scheduleLazyInject(root, 0)

    private fun scheduleLazyInject(root: ViewGroup, attempt: Int) {
        root.postDelayed({
            runCatching {
                if (root.findViewWithTag<View>(TAG_CC) != null) return@runCatching
                val target = findQuickQs(root)
                if (target != null) {
                    XposedBridge.log("${MainHook.TAG} CC lazy target: ${target.javaClass.name}")
                    injectInto(target)
                    return@runCatching
                }
                if (attempt < 6) scheduleLazyInject(root, attempt + 1)
            }.onFailure {
                XposedBridge.log("${MainHook.TAG} ERROR: CC lazy inject: $it")
            }
        }, if (attempt == 0) 250L else 400L)
    }

    private fun findQuickQs(panel: ViewGroup): ViewGroup? {
        runCatching {
            for (rid in arrayOf("quick_qs_panel", "quick_settings_panel", "expanded_qs_scroll_view")) {
                var id = panel.resources.getIdentifier(rid, "id", MainHook.SYSTEMUI_PKG)
                if (id == 0) id = panel.resources.getIdentifier(rid, "id", "com.vivo.systemuiplugin")
                if (id == 0) id = panel.resources.getIdentifier(rid, "id", "com.android.systemui")
                if (id == 0) continue
                val v = runCatching { panel.findViewById<View>(id) }.getOrNull()
                if (v is ViewGroup && v !== panel) return v
            }
        }
        val queue = ArrayDeque<View>()
        queue.add(panel)
        var depth = 0
        while (queue.isNotEmpty() && depth < 10) {
            val size = queue.size
            repeat(size) {
                val v = queue.removeFirst()
                val vg = v as? ViewGroup ?: return@repeat
                if (vg !== panel && vg.javaClass.name.contains("QuickQSPanel")) return vg
                for (i in 0 until vg.childCount) {
                    val c = vg.getChildAt(i) ?: continue
                    queue.add(c)
                }
            }
            depth++
        }
        return null
    }
    /** Full replacement: hide stock QS children, attach the iOS 27 view once. */
    private fun injectInto(panel: ViewGroup) {
        if (!panel.isAttachedToWindow) {
            injected.remove(panel)
            return
        }
        if (panel.findViewWithTag<View>(TAG_CC) != null) return
        if (hasCcAncestor(panel)) return
        val already = synchronized(injected) { injected[panel] != null }
        if (already) return
        synchronized(injected) { injected[panel] = true }
        runCatching {
            hideStockChildren(panel)
            val context = panel.context
            val moduleRes = runCatching {
                XModuleResources.createInstance(MainHook.modulePath, context.resources as? XResources)
            }.getOrNull()
            if (moduleRes == null) {
                XposedBridge.log("${MainHook.TAG} ERROR: CC module resources unavailable")
                injected.remove(panel)
                return
            }
            val cc = Ios27ControlCenterView(context, moduleRes)
            cc.tag = TAG_CC
            val base = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            val lp = runCatching {
                XposedHelpers.callMethod(panel, "generateLayoutParams", base) as? ViewGroup.LayoutParams
            }.getOrNull() ?: base
            cc.layoutParams = lp
            panel.addView(cc)
            XposedBridge.log("${MainHook.TAG} Ios27ControlCenterView injected into ${panel.javaClass.simpleName}")
        }.onFailure {
            injected.remove(panel)
            XposedBridge.log("${MainHook.TAG} ERROR: CC inject: $it")
        }
    }

    /**
     * Hides stock children, keeping the injected iOS 27 view visible.
     *
     * Never hides an ancestor of the injected view (outer QSPanel must keep the
     * QuickQSPanel visible) and never hides the QuickQSPanel subtree itself.
     */
    private fun hideStockChildren(panel: ViewGroup) {
        runCatching {
            for (i in 0 until panel.childCount) {
                val child = panel.getChildAt(i) ?: continue
                if (child.tag == TAG_CC) continue
                if (isCcAncestor(child)) {
                    if (child.visibility != View.VISIBLE) child.visibility = View.VISIBLE
                    continue
                }
                if (child.javaClass.name.contains("QuickQSPanel")) continue
                if (containsQuickQs(child)) continue
                if (child.visibility != View.GONE) child.visibility = View.GONE
            }
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC hide children: $it")
        }
    }

    private fun hasCcAncestor(view: View): Boolean = runCatching {
        var p = view.parent
        while (p is View) {
            if ((p as View).findViewWithTag<View>(TAG_CC) != null) return true
            p = (p as View).parent
        }
        false
    }.getOrDefault(false)

    private fun containsQuickQs(view: View): Boolean = runCatching {
        if (view.javaClass.name.contains("QuickQSPanel")) return true
        val vg = view as? ViewGroup ?: return false
        for (i in 0 until vg.childCount) {
            if (containsQuickQs(vg.getChildAt(i) ?: continue)) return true
        }
        false
    }.getOrDefault(false)

    private fun isCcAncestor(view: View): Boolean = runCatching {
        view.findViewWithTag<View>(TAG_CC) != null
    }.getOrDefault(false)

    private fun hideById(root: View, name: String) {
        runCatching {
            val res = root.resources
            var id = res.getIdentifier(name, "id", MainHook.SYSTEMUI_PKG)
            if (id == 0) id = res.getIdentifier(name, "id", "com.vivo.systemuiplugin")
            if (id == 0) return@runCatching
            val view = runCatching { root.findViewById<View>(id) }.getOrNull() ?: return@runCatching
            if (view.tag != TAG_HIDDEN) {
                view.tag = TAG_HIDDEN
                view.post {
                    runCatching { view.visibility = View.GONE }
                        .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC hide $name: $it") }
                }
            }
        }
    }
}
