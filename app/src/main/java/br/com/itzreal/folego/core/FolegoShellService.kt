package br.com.itzreal.folego.core

import android.content.Context
import br.com.itzreal.folego.shizuku.IShellService
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Serviço executado fora do processo principal via Shizuku (privilégio ADB/shell sem root).
 * Expõe apenas ações específicas e seguras — sem execução arbitrária de shell.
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

    /**
     * Retorna métricas agregadas por pacote no formato: pacote|cpuPercent|rssMb
     * Usa `top -b -n 1` (toybox Android) e faz fallback para `ps -A`.
     */
    override fun getBatteryUseSummary(): String {
        val result = exec(arrayOf("dumpsys", "batterystats", "--charged"), timeoutSeconds = 12L, maxChars = 512_000)
        if (result.exitCode != 0) return ""
        return BatteryUseParser.parse(result.stdout)
    }

    override fun getTermuxProcessSummary(): String {
        val packages = exec(arrayOf("cmd", "package", "list", "packages", "-U", "com.termux"), timeoutSeconds = 5L, maxChars = 8000).stdout
        val uid = Regex("(?m)^package:com\\.termux\\s+uid:(\\d+)").find(packages)?.groupValues?.get(1)?.toIntOrNull()
            ?: return "UID do Termux indisponível no perfil consultado."
        val output = exec(arrayOf("top", "-b", "-n", "1", "-o", "USER,PID,%CPU,RES,NAME"), timeoutSeconds = 6L, maxChars = 100_000).stdout
        return TermuxProcessParser.parse(output, uid).ifEmpty { "Nenhum processo identificado ou leitura indisponível." }
    }

    override fun getProcessMetricsCsv(): String {
        val topOut = exec(
            arrayOf("top", "-b", "-n", "1", "-o", "%CPU,RES,ARGS"),
            timeoutSeconds = 6L,
            maxChars = 48_000
        ).stdout
        val aggregated = linkedMapOf<String, DoubleArray>()

        parseTopOrPsInto(topOut, isTop = true, target = aggregated)

        if (aggregated.isEmpty()) {
            val psOut = exec(
                arrayOf("ps", "-A", "-o", "PCPU,RSS,NAME"),
                timeoutSeconds = 5L,
                maxChars = 48_000
            ).stdout
            parseTopOrPsInto(psOut, isTop = false, target = aggregated)
        }

        return aggregated.entries
            .sortedWith(compareByDescending<Map.Entry<String, DoubleArray>> {
                it.value[0] * 12.0 + it.value[1]
            })
            .take(40)
            .joinToString("\n") { (pkg, vals) ->
                String.format(Locale.US, "%s|%.1f|%.1f", pkg, vals[0], vals[1])
            }
    }

    private fun parseTopOrPsInto(
        output: String,
        isTop: Boolean,
        target: MutableMap<String, DoubleArray>
    ) {
        output.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val parts = line.split(WHITESPACE_REGEX)
            if (parts.size < 3) return@forEach

            val cpu = parts[0].removeSuffix("%").replace(',', '.').toDoubleOrNull() ?: return@forEach
            val rssMb = if (isTop) {
                parseSizeToMb(parts[1])
            } else {
                // `ps -o RSS` geralmente vem em KiB
                (parts[1].toDoubleOrNull() ?: 0.0) / 1024.0
            }
            val cmdToken = parts[2].substringBefore(':').substringBefore(' ')
            if (!cmdToken.contains('.') || !isValidPackageName(cmdToken)) return@forEach
            if (ProtectedApps.isHardBlocked(cmdToken)) return@forEach

            val current = target.getOrPut(cmdToken) { doubleArrayOf(0.0, 0.0) }
            current[0] += cpu
            current[1] += rssMb
        }
    }

    private fun parseSizeToMb(raw: String): Double {
        val clean = raw.trim().uppercase(Locale.US)
        if (clean.isEmpty()) return 0.0
        val unit = clean.last()
        val numStr = if (unit.isLetter()) clean.dropLast(1) else clean
        val value = numStr.replace(',', '.').toDoubleOrNull() ?: return 0.0
        return when (unit) {
            'G' -> value * 1024.0
            'M' -> value
            'K' -> value / 1024.0
            'B' -> value / (1024.0 * 1024.0)
            else -> value / 1024.0
        }
    }

    override fun setAnimationScale(scale: Float): Boolean {
        val safe = scale.coerceIn(0f, 2f)
        val value = if (safe == 0f) "0" else String.format(Locale.US, "%.2f", safe)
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
        if (!r1 && exec(arrayOf("settings", "put", "global", "low_power", flag)).exitCode != 0) return false
        return isLowPowerMode() == enabled
    }

    override fun isLowPowerMode(): Boolean {
        val out = exec(arrayOf("settings", "get", "global", "low_power")).stdout.trim()
        check(out == "0" || out == "1" || out == "null") { "Economia de energia indisponível" }
        return out == "1"
    }

    override fun runBgDexopt(): String {
        val result = exec(arrayOf("cmd", "package", "bg-dexopt-job"), timeoutSeconds = 180L)
        return buildString {
            append(if (result.exitCode == 0) "OK" else "CODE=${result.exitCode}")
            if (result.stdout.isNotBlank()) {
                append(": ").append(result.stdout.trim().take(240))
            }
        }
    }

    override fun compilePackageSpeedProfile(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (!isValidPackageName(pkg)) return false
        return exec(
            arrayOf("cmd", "package", "compile", "-m", "speed-profile", "-f", pkg),
            timeoutSeconds = 90L
        ).exitCode == 0
    }

    override fun compilePackageSpeed(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (!isValidPackageName(pkg)) return false
        return exec(
            arrayOf("cmd", "package", "compile", "-m", "speed", "-f", pkg),
            timeoutSeconds = 120L
        ).exitCode == 0
    }

    override fun getThermalSummary(): String {
        return exec(arrayOf("dumpsys", "thermalservice"), timeoutSeconds = 5L, maxChars = 4500).stdout
    }

    override fun getMemoryPressureRaw(): String {
        val sb = StringBuilder()
        runCatching {
            val memFile = File("/proc/meminfo")
            if (memFile.canRead()) {
                memFile.useLines { lines ->
                    lines.forEach { line ->
                        if (line.startsWith("MemTotal:") ||
                            line.startsWith("MemAvailable:") ||
                            line.startsWith("SwapTotal:") ||
                            line.startsWith("SwapFree:") ||
                            line.startsWith("Cached:")
                        ) {
                            sb.appendLine(line)
                        }
                    }
                }
            }
        }
        runCatching {
            val psiFile = File("/proc/pressure/memory")
            if (psiFile.canRead()) {
                sb.appendLine("---PSI---")
                sb.appendLine(psiFile.readText().trim().take(400))
            }
        }
        return sb.toString()
    }

    override fun getWakelocksSummary(): String {
        val raw = exec(arrayOf("dumpsys", "power"), timeoutSeconds = 5L, maxChars = 16_000).stdout
        val sb = StringBuilder()
        var capturing = false
        var linesAdded = 0
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("Wake Locks:") || trimmed.startsWith("Suspend Blockers:")) {
                capturing = true
                sb.appendLine(trimmed)
                linesAdded++
                return@forEach
            }
            if (capturing) {
                if (trimmed.isEmpty() || linesAdded >= 30) {
                    capturing = false
                } else {
                    sb.appendLine(trimmed)
                    linesAdded++
                }
            }
        }
        return sb.toString()
    }

    override fun setScreenBrightness(value0to255: Int): Boolean {
        val clamped = value0to255.coerceIn(15, 255).toString()
        if (exec(arrayOf("settings", "put", "system", "screen_brightness_mode", "0")).exitCode != 0) return false
        return exec(arrayOf("settings", "put", "system", "screen_brightness", clamped)).exitCode == 0 &&
            getScreenBrightnessMode() == 0 && getScreenBrightness() == clamped.toInt()
    }

    override fun getScreenBrightness(): Int {
        val out = exec(arrayOf("settings", "get", "system", "screen_brightness")).stdout.trim()
        return out.toIntOrNull() ?: -1
    }

    override fun getScreenBrightnessMode(): Int {
        val out = exec(arrayOf("settings", "get", "system", "screen_brightness_mode")).stdout.trim()
        return out.toIntOrNull() ?: -1
    }

    override fun restoreScreenBrightness(mode: Int, value0to255: Int): Boolean {
        if (mode !in 0..1 || value0to255 !in 0..255) return false
        val valueOk = exec(arrayOf("settings", "put", "system", "screen_brightness", value0to255.toString())).exitCode == 0
        val modeOk = exec(arrayOf("settings", "put", "system", "screen_brightness_mode", mode.toString())).exitCode == 0
        return valueOk && modeOk && getScreenBrightnessMode() == mode &&
            (mode == 1 || getScreenBrightness() == value0to255)
    }

    override fun setPeakRefreshRate(hz: Float): Boolean {
        if (!hz.isFinite() || hz < 0f) return false
        val command = if (hz == 0f) arrayOf("settings", "delete", "system", "peak_refresh_rate")
            else arrayOf("settings", "put", "system", "peak_refresh_rate", hz.toString())
        return exec(command).exitCode == 0 && getPeakRefreshRate() == hz
    }

    override fun getPeakRefreshRate(): Float {
        val result = exec(arrayOf("settings", "get", "system", "peak_refresh_rate"))
        if (result.exitCode != 0) return -1f
        val out = result.stdout.trim()
        return if (out == "null") 0f else out.toFloatOrNull() ?: -1f
    }

    override fun setStandbyBucket(packageName: String?, bucket: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        val safeBucket = bucket?.trim()?.lowercase(Locale.US).orEmpty()
        if (!isValidPackageName(pkg) || ProtectedApps.isHardBlocked(pkg)) return false
        if (safeBucket !in ALLOWED_BUCKETS) return false
        return exec(arrayOf("am", "set-standby-bucket", pkg, safeBucket)).exitCode == 0
    }

    override fun getStandbyBucket(packageName: String?): String {
        val pkg = packageName?.trim().orEmpty()
        if (!isValidPackageName(pkg)) return ""
        return exec(arrayOf("am", "get-standby-bucket", pkg)).stdout.trim()
    }

    override fun setRunAnyInBackground(packageName: String?, mode: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        val safeMode = mode?.trim()?.lowercase(Locale.US).orEmpty()
        if (!isValidPackageName(pkg) || ProtectedApps.isHardBlocked(pkg)) return false
        if (safeMode !in ALLOWED_BG_MODES) return false
        return exec(arrayOf("cmd", "appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", safeMode)).exitCode == 0
    }

    override fun getRunAnyInBackground(packageName: String?): String {
        val pkg = packageName?.trim().orEmpty()
        if (!isValidPackageName(pkg)) return ""
        val out = exec(arrayOf("cmd", "appops", "get", pkg, "RUN_ANY_IN_BACKGROUND")).stdout.trim()
        return when {
            out.contains("ignore", ignoreCase = true) -> "ignore"
            out.contains("deny", ignoreCase = true) -> "deny"
            out.contains("allow", ignoreCase = true) -> "allow"
            else -> "default"
        }
    }

    override fun setPackageSuspended(packageName: String?, suspended: Boolean): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (!isValidPackageName(pkg) || ProtectedApps.isHardBlocked(pkg)) return false
        val verb = if (suspended) "suspend" else "unsuspend"
        return exec(arrayOf("pm", verb, "--user", "0", pkg)).exitCode == 0
    }

    override fun getSuspendedPackages(): String {
        val suspended = linkedSetOf<String>()
        var process: Process? = null
        try {
            process = ProcessBuilder("dumpsys", "package", "packages")
                .redirectErrorStream(true)
                .start()
            var currentPkg: String? = null
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    val trimmed = line.trim()
                    if (trimmed.startsWith("Package [")) {
                        val endIdx = trimmed.indexOf(']')
                        currentPkg = if (endIdx > 9) trimmed.substring(9, endIdx) else null
                    } else if (currentPkg != null && trimmed.contains("suspended=true")) {
                        val pkg = currentPkg!!
                        if (isValidPackageName(pkg) && !ProtectedApps.isHardBlocked(pkg)) {
                            suspended.add(pkg)
                        }
                    }
                    line = reader.readLine()
                }
            }
            process.waitFor(8L, TimeUnit.SECONDS)
        } catch (_: Exception) {
            // Ignora falhas silenciosamente
        } finally {
            runCatching { process?.destroyForcibly() }
        }
        return suspended.joinToString("\n")
    }

    private fun isValidPackageName(pkg: String): Boolean {
        if (pkg.length < 3 || pkg.length > 150) return false
        return PKG_REGEX.matches(pkg)
    }

    private fun exec(
        cmd: Array<String>,
        timeoutSeconds: Long = 12L,
        maxChars: Int = 8_000
    ): ShellResult {
        var process: Process? = null
        return try {
            process = ProcessBuilder(*cmd)
                .redirectErrorStream(true)
                .start()
            val running = process
            val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
            val watchdog = Thread {
                try {
                    if (!running.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                        timedOut.set(true)
                        running.destroyForcibly()
                    }
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }.apply { isDaemon = true; start() }
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                val buffer = CharArray(2048)
                var read = reader.read(buffer)
                while (read != -1 && sb.length < maxChars) {
                    val allowed = (maxChars - sb.length).coerceAtMost(read)
                    sb.append(buffer, 0, allowed)
                    read = reader.read(buffer)
                }
            }
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) { timedOut.set(true); process.destroyForcibly() }
            watchdog.interrupt()
            val exitCode = if (timedOut.get()) -2 else if (finished) process.exitValue() else -2
            ShellResult(exitCode, sb.toString())
        } catch (e: Exception) {
            ShellResult(-1, e.message.orEmpty())
        } finally {
            runCatching {
                if (process?.isAlive == true) process.destroyForcibly()
            }
        }
    }

    private data class ShellResult(val exitCode: Int, val stdout: String)

    companion object {
        private val PKG_REGEX = Regex("^[a-zA-Z0-9._]+$")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val ALLOWED_BUCKETS = setOf("active", "working_set", "frequent", "rare", "restricted")
        private val ALLOWED_BG_MODES = setOf("allow", "ignore", "default")
    }
}
