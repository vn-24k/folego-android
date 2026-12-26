package br.com.itzreal.folego.core

import android.content.Context
import br.com.itzreal.folego.shizuku.IShellService
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

/**
 * Serviço executado fora do processo principal via Shizuku (privilégio ADB/shell sem root).
 * Expõe apenas ações específicas e seguras de otimização — sem execução arbitrária de shell.
 */
class FolegoShellService : IShellService.Stub {

    @Suppress("unused")
    constructor(context: Context?)

    constructor()

    override fun destroy() {
        Thread {
            runCatching { Thread.sleep(200) }
            exitProcess(0)
        }.start()
    }

    override fun trimCaches(): Boolean {
        val result = exec(arrayOf("pm", "trim-caches", "999999999999"))
        return result.exitCode == 0
    }

    override fun forceStopPackage(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (!isValidPackageName(pkg) || ProtectedApps.isHardBlocked(pkg)) return false
        return exec(arrayOf("am", "force-stop", pkg)).exitCode == 0
    }

    override fun forceStopPackagesCsv(packagesCsv: String?): Int {
        if (packagesCsv.isNullOrBlank()) return 0
        var stopped = 0
        for (raw in packagesCsv.lineSequence()) {
            val pkg = raw.trim()
            if (!isValidPackageName(pkg) || ProtectedApps.isHardBlocked(pkg)) continue
            if (exec(arrayOf("am", "force-stop", pkg)).exitCode == 0) {
                stopped++
            }
        }
        return stopped
    }

    override fun getRunningUserPackages(): String {
        val output = exec(arrayOf("ps", "-A", "-o", "NAME")).stdout
        val pkgSet = linkedSetOf<String>()
        output.lineSequence().forEach { line ->
            val name = line.trim().substringBefore(':')
            if (name.contains('.') && isValidPackageName(name) && !ProtectedApps.isHardBlocked(name)) {
                pkgSet.add(name)
            }
        }
        return pkgSet.joinToString("\n")
    }

    override fun setAnimationScale(scale: Float): Boolean {
        val safe = scale.coerceIn(0f, 2f)
        val value = if (safe == 0f) "0" else String.format(java.util.Locale.US, "%.2f", safe)
        val r1 = exec(arrayOf("settings", "put", "global", "window_animation_scale", value)).exitCode == 0
        val r2 = exec(arrayOf("settings", "put", "global", "transition_animation_scale", value)).exitCode == 0
        val r3 = exec(arrayOf("settings", "put", "global", "animator_duration_scale", value)).exitCode == 0
        return r1 && r2 && r3
    }

    override fun getAnimationScale(): Float {
        val out = exec(arrayOf("settings", "get", "global", "animator_duration_scale")).stdout.trim()
        return out.toFloatOrNull() ?: 1.0f
    }

    override fun setLowPowerMode(enabled: Boolean): Boolean {
        val flag = if (enabled) "1" else "0"
        val r1 = exec(arrayOf("cmd", "power", "set-mode", flag)).exitCode == 0
        if (r1) return true
        return exec(arrayOf("settings", "put", "global", "low_power", flag)).exitCode == 0
    }

    override fun isLowPowerMode(): Boolean {
        val out = exec(arrayOf("settings", "get", "global", "low_power")).stdout.trim()
        return out == "1"
    }

    override fun runBgDexopt(): String {
        val result = exec(arrayOf("cmd", "package", "bg-dexopt-job"))
        return buildString {
            append(if (result.exitCode == 0) "OK" else "CODE=${result.exitCode}")
            if (result.stdout.isNotBlank()) {
                append(": ").append(result.stdout.trim().take(240))
            }
        }
    }

    override fun getThermalSummary(): String {
        return exec(arrayOf("dumpsys", "thermalservice")).stdout.take(1200)
    }

    override fun setScreenBrightness(value0to255: Int): Boolean {
        val clamped = value0to255.coerceIn(15, 255).toString()
        exec(arrayOf("settings", "put", "system", "screen_brightness_mode", "0"))
        return exec(arrayOf("settings", "put", "system", "screen_brightness", clamped)).exitCode == 0
    }

    private fun isValidPackageName(pkg: String): Boolean {
        if (pkg.length < 3 || pkg.length > 150) return false
        return PKG_REGEX.matches(pkg)
    }

    private fun exec(cmd: Array<String>): ShellResult {
        return try {
            val process = ProcessBuilder(*cmd)
                .redirectErrorStream(true)
                .start()
            val stdout = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val exitCode = process.waitFor()
            ShellResult(exitCode, stdout)
        } catch (e: Exception) {
            ShellResult(-1, e.message.orEmpty())
        }
    }

    private data class ShellResult(val exitCode: Int, val stdout: String)

    companion object {
        private val PKG_REGEX = Regex("^[a-zA-Z0-9._]+$")
    }
}
