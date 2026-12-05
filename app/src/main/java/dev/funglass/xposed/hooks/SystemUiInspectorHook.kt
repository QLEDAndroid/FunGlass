package dev.funglass.xposed.hooks

import android.view.View
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.BuildConfig
import dev.funglass.xposed.MainHook
import java.util.Collections

/**
 * Phase 0: Lightweight runtime discovery for Vivo Funtouch OS 15 SystemUI.
 * Automatically stops inspecting after MAX_LOG_ENTRIES unique classes to keep SystemUI fast.
 */
object SystemUiInspectorHook {
    private const val MAX_LOG_ENTRIES = 80

    /** Case-insensitive substrings that identify status bar / QS / notification views. No allocation. */
    private val FILTER_KEYWORDS = arrayOf(
        "battery", "signal", "wifi", "statusbar", "status_bar", "qstile", "quick",
        "clock", "network", "mobile", "cellular", "notification", "vivo"
    )

    private val seenClasses = Collections.synchronizedSet(HashSet<String>(MAX_LOG_ENTRIES))

    @Volatile
    private var completed = false

    private fun isInteresting(className: String): Boolean {
        for (keyword in FILTER_KEYWORDS) {
            if (className.contains(keyword, ignoreCase = true)) return true
        }
        return false
    }

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (!BuildConfig.DEBUG) return
        val hooked = XposedHelpers.findAndHookMethod(
            View::class.java,
            "onAttachedToWindow",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    runCatching {
                        if (completed) return
                        val view = param.thisObject as? View ?: return
                        val cls = view.javaClass.name
                        if (!isInteresting(cls)) return
                        if (!seenClasses.add(cls)) return

                        val idName = runCatching {
                            if (view.id != View.NO_ID) view.resources.getResourceEntryName(view.id) else "no_id"
                        }.getOrDefault("unknown")
                        XposedBridge.log("${MainHook.TAG} [INSPECT] View=$cls id=$idName")

                        if (seenClasses.size >= MAX_LOG_ENTRIES) {
                            completed = true
                            XposedBridge.log("${MainHook.TAG} [INSPECT] Reached $MAX_LOG_ENTRIES classes; inspector paused for zero overhead.")
                        }
                    }.onFailure { XposedBridge.log("${MainHook.TAG} [INSPECT] ERROR: $it") }
                }
            }
        )
        XposedBridge.log("${MainHook.TAG} Inspector attached=${hooked != null} maxEntries=$MAX_LOG_ENTRIES")
    }
}