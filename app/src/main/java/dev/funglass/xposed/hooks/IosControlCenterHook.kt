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
 * Phase 2C: full iOS 27 Control Center replacement.
 *
 * REA evidence (docs/vivo_v27_findings.md):
 *  - QuickStatusBarHeader (id header): date + data usage + brightness/Auto row
 *  - QuickQSPanel (id quick_qs_panel) and QQSPanelTileLayout
 *      (id quick_qs_panel_tile_layout): stock six-circle QS row
 *  - PagedTileLayout (id qs_pager) / SideLabelTileLayout (id tile_page)
 *  - FooterView / FooterViewButton (id manage_text): expanded QS footer
 *  - com.android.systemui.shade.NotificationsQuickSettingsContainer
 *
 * Every stock child above is hidden in both quick-pull and full-expand states.
 * The native [Ios27ControlCenterView] is injected once into QuickQSPanel.
 *
 * Crash safety: all callbacks wrapped in runCatching; all view mutations are
 * posted; hidden views are only ever set to GONE (never removed).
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

    /** Stock ids from REA evidence; resolved against SystemUI + Vivo plugin. */
    private val STOCK_IDS = arrayOf(
        "header",
        "date",
        "quick_qs_panel_tile_layout",
        "qs_pager",
        "tile_page",
        "footer",
        "manage_text"
    )

    private val STOCK_CLASSES = arrayOf(
        "QuickStatusBarHeader",
        "QQSPanelTileLayout",
        "PagedTileLayout",
        "FooterView"
    )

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
     * QSPanel/QuickQSPanel live in the Vivo plugin class loader, so hook the
     * generic View.onAttachedToWindow and route by concrete class name.
     */
    private fun hookViewAttach(lpparam: XC_LoadPackage.LoadPackageParam) {
        XposedBridge.hookAllMethods(View::class.java, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val view = param.thisObject as? ViewGroup ?: return@runCatching
                    val name = view.javaClass.name
                    when {
                        name.contains("QuickQSPanel") -> view.post {
                            runCatching {
                                injectInto(view)
                                scheduleStockSweep(view)
                            }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC qqs attach: $it") }
                        }
                        name.contains("QuickStatusBarHeader") -> view.post {
                            runCatching { hideView(view, "header") }
                                .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC hide header: $it") }
                        }
                        name.contains("QSPanel") -> view.post {
                            runCatching {
                                hideStockChildren(view)
                                lazyInjectQuickQs(view)
                                scheduleStockSweep(view)
                            }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC qs attach: $it") }
                        }
                        name.contains("NotificationsQuickSettingsContainer") -> view.post {
                            runCatching {
                                hideAllStock(view)
                                lazyInjectQuickQs(view)
                                scheduleStockSweep(view)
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
                    panel.post {
                        runCatching {
                            if (full || panel.javaClass.name.contains("QuickQSPanel")) {
                                injectInto(panel)
                            } else {
                                hideStockChildren(panel)
                                lazyInjectQuickQs(panel)
                            }
                            scheduleStockSweep(panel)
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
                        runCatching { hideView(header, "header") }
                            .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC hide header: $it") }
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
                            hideAllStock(root)
                            (root as? ViewGroup)?.let {
                                lazyInjectQuickQs(it)
                                scheduleStockSweep(it)
                            }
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
                    scheduleStockSweep(target)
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
            for (rid in arrayOf("quick_qs_panel", "quick_settings_panel")) {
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

    /** Full replacement: hide stock QS UI, attach the iOS 27 view once. */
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
            hideAllStock(panel)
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
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            val d = context.resources.displayMetrics.density
            (lp as? ViewGroup.MarginLayoutParams)?.let {
                it.topMargin = (8 * d + 0.5f).toInt()
                it.bottomMargin = (12 * d + 0.5f).toInt()
            }
            cc.layoutParams = lp

            // Stock panels clip their children to an old, shorter height.
            panel.clipChildren = false
            panel.clipToPadding = false
            runCatching {
                val panelLp = panel.layoutParams
                if (panelLp != null && panelLp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                    panelLp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    panel.layoutParams = panelLp
                }
            }
            panel.addView(cc)
            panel.requestLayout()
            scheduleStockSweep(panel)
            XposedBridge.log("${MainHook.TAG} Ios27ControlCenterView injected into ${panel.javaClass.simpleName}")
        }.onFailure {
            injected.remove(panel)
            XposedBridge.log("${MainHook.TAG} ERROR: CC inject: $it")
        }
    }

    /**
     * Bounded repeat sweep: Vivo re-inflates stock QuickQS/header/footer on
     * expand/collapse, so enforce GONE a few times after each attach. Never
     * scans beyond the shade subtree and never removes views.
     */
    private fun scheduleStockSweep(root: ViewGroup) {
        for (delay in longArrayOf(250L, 600L, 1200L)) {
            runCatching {
                root.postDelayed({
                    runCatching { hideAllStock(root) }
                        .onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC stock sweep: $it") }
                }, delay)
            }
        }
    }

    /** Hides every known stock QS surface at or above [origin]. */
    private fun hideAllStock(origin: View) {
        val scope = shadeScope(origin)
        for (name in STOCK_IDS) hideById(scope, name)
        hideStockContainers(scope)
    }

    /** Nearest stable shade scope: container or notification panel. */
    private fun shadeScope(origin: View): View {
        var p: View? = origin
        var best: View = origin
        var guard = 0
        while (p != null && guard < 12) {
            val name = p.javaClass.name
            if (name.contains("NotificationsQuickSettingsContainer")) return p
            if (name.contains("NotificationPanelView")) best = p
            p = runCatching { p?.parent as? View }.getOrNull()
            guard++
        }
        return best
    }

    /** Bounded class-name sweep for stock containers that carry no usable id. */
    private fun hideStockContainers(root: View) {
        if (root !is ViewGroup) return
        val queue = ArrayDeque<View>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 400) {
            val v = queue.removeFirst()
            visited++
            if (v !== root) {
                val name = v.javaClass.name
                if (STOCK_CLASSES.any { name.contains(it) } && !hasCcAncestor(v)) {
                    hideView(v, "footer/header container")
                }
            }
            val vg = v as? ViewGroup ?: continue
            for (i in 0 until vg.childCount) {
                vg.getChildAt(i)?.let { queue.add(it) }
            }
        }
    }

    /**
     * Hides stock children, keeping the injected iOS 27 view visible.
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

    private fun hideView(view: View, label: String) {
        runCatching {
            if (view.visibility == View.GONE) return
            view.visibility = View.GONE
            if (view.tag != TAG_HIDDEN) {
                view.tag = TAG_HIDDEN
                XposedBridge.log("${MainHook.TAG} CC hid stock $label")
            }
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC hide $label: $it")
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
            if (id == 0) id = res.getIdentifier(name, "id", "com.android.systemui")
            if (id == 0) return@runCatching
            val view = runCatching { root.findViewById<View>(id) }.getOrNull() ?: return@runCatching
            hideView(view, name)
        }
    }
}