package dev.funglass.xposed

import android.app.AndroidAppHelper
import de.robv.android.xposed.XposedBridge
import java.io.File

/**
 * Bootloop Crash Guard.
 *
 * Counts SystemUI process initializations by appending an epoch-ms line to a
 * small guard file inside SystemUI's own cache dir before ANY hook is armed.
 * If 3+ inits happen inside a 25s window, FunGlass enters SAFE MODE: every
 * hook is skipped for that process, so a bad hook can never brick SystemUI in
 * a permanent restart loop.
 *
 * The guard file is intentionally NOT deleted on trigger; keeping the recent
 * timestamps means the next restart still evaluates to >= 3 and stays safe.
 */
object BootGuard {

    private const val WINDOW_MS = 25_000L
    private const val MAX_ENTRIES = 5
    private const val FILE_NAME = "funglass_boot_guard"

    @Volatile
    var active: Boolean = false
        private set

    /** Returns true when SAFE MODE must be enforced for this process. */
    fun checkAndArm(): Boolean {
        if (active) return true
        runCatching {
            val file = guardFile() ?: return false
            val now = System.currentTimeMillis()
            val version = moduleVersionTag()
            val raw = runCatching { file.readLines() }.getOrDefault(emptyList())
            // A fresh module build resets the counter: safe mode must never
            // outlive the APK that caused the loop (otherwise a fixed build
            // would stay disabled forever).
            val sameBuild = version != null && raw.firstOrNull()?.trim() == version
            val previous = (if (sameBuild) raw.drop(1) else emptyList())
                .mapNotNull { it.trim().toLongOrNull() }
                .filter { now - it in 0..WINDOW_MS }
            val count = previous.size + 1
            val lines = (previous + now).takeLast(MAX_ENTRIES)
            val payload = if (version != null) (listOf(version) + lines) else lines
            runCatching { file.parentFile?.mkdirs(); file.writeText(payload.joinToString("\n")) }
            if (count >= 3) {
                active = true
                XposedBridge.log("[FunGlass] SAFE MODE triggered")
                return true
            }
            if (count > 1) {
                XposedBridge.log("[FunGlass] boot guard $count/${3} in ${WINDOW_MS}ms")
            }
        }.onFailure {
            // Guard failure must never block normal operation.
            runCatching { XposedBridge.log("[FunGlass] boot guard unavailable: $it") }
        }
        return false
    }

    /** Identifies the installed FunGlass build so stale counters are discarded. */
    private fun moduleVersionTag(): String? = runCatching {
        val app = android.app.AndroidAppHelper.currentApplication() ?: return@runCatching null
        val info = app.packageManager.getPackageInfo("dev.funglass.xposed", 0)
        "#v${info.lastUpdateTime}"
    }.getOrNull()

    private fun guardFile(): File? {
        // Preferred: SystemUI's own cacheDir (context.cacheDir), exactly where
        // the app is guaranteed write access as its own uid.
        val app = runCatching { android.app.AndroidAppHelper.currentApplication() }.getOrNull()
        val cache = runCatching { app?.cacheDir }.getOrNull()
        if (cache != null) {
            val file = File(cache, FILE_NAME)
            if (runCatching { file.exists() || file.createNewFile() }.getOrDefault(false)) return file
        }
        val candidates = arrayOf(
            File("/data/user_de/0/${MainHook.SYSTEMUI_PKG}/cache"),
            File("/data/data/${MainHook.SYSTEMUI_PKG}/cache"),
            File("/data/user/0/${MainHook.SYSTEMUI_PKG}/cache")
        )
        for (dir in candidates) {
            val file = File(dir, FILE_NAME)
            if (runCatching { dir.exists() || dir.mkdirs() }.getOrDefault(false) &&
                (runCatching { file.exists() }.getOrDefault(false) || runCatching { file.createNewFile() }.getOrDefault(false))
            ) {
                return file
            }
        }
        return null
    }
}
