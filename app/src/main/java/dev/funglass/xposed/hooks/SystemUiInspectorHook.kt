package dev.funglass.xposed.hooks

import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.BuildConfig
import dev.funglass.xposed.MainHook
import java.util.Collections

/**
 * Phase 0: Lightweight runtime discovery for Vivo Funtouch OS 15 SystemUI.
 *
 * Pass 2: skips keyguard/magazine noise, focuses on QS tiles + status icons, raises the cap to
 * 160 classes, and deep-probes the drawables of `wifi_combo`, `mobile_combo` and
 * `batteryRemainingIcon` so Phase 1 hooks get exact ImageView targets.
 */
object SystemUiInspectorHook {
    /** Phase 1: discovery is complete; keep zero overhead unless explicitly re-enabled. */
    private const val ENABLE_INSPECTOR = false

    private const val MAX_LOG_ENTRIES = 160
    private const val MAX_CHILD_ENTRIES = 160
    private const val MAX_PROBE_DEPTH = 4

    /** Case-insensitive substrings that identify status bar / QS / notification views. No allocation. */
    private val FILTER_KEYWORDS = arrayOf(
        "qstile", "quick", "control", "tile", "battery", "wifi", "mobile", "signal", "notif"
    )

    /** Lock-screen wallpaper magazine views are pure noise for Phase 0/1. */
    private val EXCLUDE_KEYWORDS = arrayOf("keyguard", "magazine")

    /** Exact Funtouch OS 15 targets confirmed in discovery run 1. */
    private val DEEP_TARGETS = arrayOf(
        "VivoBatteryMeterView",
        "ModernStatusBarWifiView",
        "ModernStatusBarMobileView",
    )

    private val seenClasses = Collections.synchronizedSet(HashSet<String>(MAX_LOG_ENTRIES))
    private val seenChildren = Collections.synchronizedSet(HashSet<String>(MAX_CHILD_ENTRIES))
    private val probedTargets = Collections.synchronizedSet(HashSet<String>(8))

    @Volatile
    private var completed = false

    private fun isInteresting(className: String): Boolean {
        for (keyword in EXCLUDE_KEYWORDS) {
            if (className.contains(keyword, ignoreCase = true)) return false
        }
        for (keyword in FILTER_KEYWORDS) {
            if (className.contains(keyword, ignoreCase = true)) return true
        }
        return false
    }

    private fun deepTargetOf(className: String): String? {
        for (target in DEEP_TARGETS) {
            if (className.contains(target)) return target
        }
        return null
    }

    private fun idName(view: View): String = runCatching {
        if (view.id != View.NO_ID) view.resources.getResourceEntryName(view.id) else "no_id"
    }.getOrDefault("unknown")

    private fun drawableName(view: View): String {
        val drawable: Drawable? = runCatching { (view as? ImageView)?.drawable }.getOrNull()
        return drawable?.javaClass?.name ?: "none"
    }

    private fun logChild(view: View, targetName: String, role: String) {
        if (seenChildren.size >= MAX_CHILD_ENTRIES) return
        val id = idName(view)
        if (!seenChildren.add("$targetName#$role#$id")) return
        XposedBridge.log(
            "${MainHook.TAG} [INSPECT] Child=$targetName role=$role view=${view.javaClass.name} id=$id drawable=${drawableName(view)}"
        )
    }

    private fun probe(target: View, targetName: String) {
        logChild(target, targetName, "self")
        walk(target, targetName, 0)
    }

    private fun walk(view: View, targetName: String, depth: Int) {
        if (depth > MAX_PROBE_DEPTH) return
        val group = view as? ViewGroup ?: return
        val count = group.childCount
        for (i in 0 until count) {
            val child = group.getChildAt(i) ?: continue
            if (child is ImageView) logChild(child, targetName, "child")
            walk(child, targetName, depth + 1)
        }
    }

    /** An ImageView attaching later than its parent still needs to be attributed to its ancestor. */
    private fun probeImageAncestors(view: View) {
        if (view !is ImageView) return
        var parent: View? = runCatching { view.parent as? View }.getOrNull()
        var hops = 0
        while (parent != null && hops < 6) {
            val target = deepTargetOf(parent.javaClass.name)
            if (target != null) {
                logChild(view, target, "late")
                return
            }
            parent = runCatching { parent!!.parent as? View }.getOrNull()
            hops++
        }
    }

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (!BuildConfig.DEBUG || !ENABLE_INSPECTOR) return
        val hooked = XposedHelpers.findAndHookMethod(
            View::class.java,
            "onAttachedToWindow",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    runCatching {
                        if (completed) return
                        val view = param.thisObject as? View ?: return
                        val cls = view.javaClass.name

                        val target = deepTargetOf(cls)
                        if (target != null && probedTargets.add(cls)) {
                            runCatching { probe(view, target) }
                        }

                        if (!isInteresting(cls)) {
                            probeImageAncestors(view)
                            return
                        }
                        if (!seenClasses.add(cls)) return

                        XposedBridge.log(
                            "${MainHook.TAG} [INSPECT] View=$cls id=${idName(view)} drawable=${drawableName(view)}"
                        )

                        if (seenClasses.size >= MAX_LOG_ENTRIES) {
                            completed = true
                            XposedBridge.log("${MainHook.TAG} [INSPECT] Reached $MAX_LOG_ENTRIES classes; inspector paused for zero overhead.")
                        }
                    }.onFailure { XposedBridge.log("${MainHook.TAG} [INSPECT] ERROR: $it") }
                }
            }
        )
        XposedBridge.log("${MainHook.TAG} Inspector pass=2 attached=${hooked != null} maxEntries=$MAX_LOG_ENTRIES deepTargets=${DEEP_TARGETS.joinToString()}")
    }
}

