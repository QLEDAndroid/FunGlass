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
    private val seenClasses = Collections.synchronizedSet(HashSet<String>())
    @Volatile
    private var completed = false

    fun init(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (!BuildConfig.DEBUG) return
        XposedHelpers.findAndHookMethod(
            View::class.java,
            "onAttachedToWindow",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    runCatching {
                        if (completed) return
                        val view = param.thisObject as? View ?: return
                        val cls = view.javaClass.name
                        val lower = cls.lowercase()
                        if (lower.contains("battery") ||
                            lower.contains("signal") ||
                            lower.contains("wifi") ||
                            lower.contains("statusbar") ||
                            lower.contains("qstile") ||
                            lower.contains("vivo")
                        ) {
                            if (seenClasses.add(cls)) {
                                val idName = runCatching {
                                    if (view.id != View.NO_ID) view.resources.getResourceEntryName(view.id) else "no_id"
                                }.getOrDefault("unknown")
                                XposedBridge.log("${MainHook.TAG} [INSPECT] View=$cls id=$idName")
                                if (seenClasses.size >= MAX_LOG_ENTRIES) {
                                    completed = true
                                    XposedBridge.log("${MainHook.TAG} [INSPECT] Reached $MAX_LOG_ENTRIES classes; inspector paused for zero overhead.")
                                }
                            }
                        }
                    }.onFailure { XposedBridge.log("${MainHook.TAG} [INSPECT] ERROR: $it") }
                }
            }
        )
    }
}