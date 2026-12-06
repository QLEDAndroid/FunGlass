package dev.funglass.xposed.kit

import android.view.View
import de.robv.android.xposed.XposedBridge
import dev.funglass.xposed.MainHook
import java.util.Collections
import java.util.WeakHashMap

/**
 * API 35 backdrop blur bridge (REA evidence: docs/vivo_v27_findings.md run 1/2).
 *
 * 1. Android 15 native View.setBackgroundBlurRadius(px) for the translucent
 *    glass surfaces behind notifications + QS tiles.
 * 2. Vivo native blur node `com.vivo.blur.render.SafeBlurRenderView`
 *    (id `vivo_render_view`) if it exposes an int blur-radius setter.
 *
 * Every view is attempted once (WeakHashMap); every branch is wrapped in
 * runCatching, so an unsupported window can never crash SystemUI.
 */
object BackdropBlur {

    private const val BLUR_VIEW_ID = "vivo_render_view"
    private val applied = Collections.synchronizedMap(WeakHashMap<View, Boolean>())
    private val vivoLogged = Collections.synchronizedSet(HashSet<String>())

    fun apply(view: View, radiusPx: Int) {
        if (applied.put(view, true) != null) return
        runCatching {
            // API 31+: no-op on windows without blur-behind support, never fatal.
            de.robv.android.xposed.XposedHelpers.callMethod(view, "setBackgroundBlurRadius", radiusPx)
            log("backdrop blur ${view.javaClass.simpleName} radius=${radiusPx}px")
        }.onFailure {
            runCatching { applyVivoBlur(view, radiusPx) }
                .onFailure { log("backdrop blur unavailable ${view.javaClass.simpleName}") }
        }
    }

    private fun applyVivoBlur(view: View, radiusPx: Int) {
        val target = findVivoBlurView(view) ?: view
        val method = target.javaClass.methods.firstOrNull {
            it.name.contains("blur", ignoreCase = true) &&
                it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType
        } ?: throw NoSuchMethodException("no blur(int) on ${target.javaClass.name}")
        if (!vivoLogged.add("${target.javaClass.name}.${method.name}")) return
        method.invoke(target, radiusPx)
        log("vivo blur ${target.javaClass.simpleName}.${method.name}=${radiusPx}px")
    }

    private fun findVivoBlurView(view: View): View? {
        val res = view.resources
        for (pkg in arrayOf(MainHook.SYSTEMUI_PKG, "com.vivo.systemuiplugin", "android")) {
            val id = res.getIdentifier(BLUR_VIEW_ID, "id", pkg)
            if (id != 0) {
                view.rootView.findViewById<View>(id)?.let { return it }
            }
        }
        return null
    }

    private fun log(message: String) = XposedBridge.log("${MainHook.TAG} $message")
}
