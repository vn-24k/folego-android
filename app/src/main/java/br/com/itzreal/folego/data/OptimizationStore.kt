package br.com.itzreal.folego.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class OptimizationStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getProtectedPackages(): Set<String>? {
        if (!prefs.contains(KEY_PROTECTED)) return null
        return prefs.getStringSet(KEY_PROTECTED, emptySet())?.toSet() ?: emptySet()
    }

    fun setProtectedPackages(packages: Set<String>) {
        prefs.edit().putStringSet(KEY_PROTECTED, packages.toSet()).apply()
    }

    fun getPreferredAnimationScale(): Float {
        return prefs.getFloat(KEY_ANIM_SCALE, 0.5f)
    }

    fun setPreferredAnimationScale(scale: Float) {
        prefs.edit().putFloat(KEY_ANIM_SCALE, scale).apply()
    }

    fun getThermalAlertThresholdC(): Float {
        return prefs.getFloat(KEY_ALERT_THRESHOLD, 41.0f)
    }

    fun setThermalAlertThresholdC(thresholdC: Float) {
        prefs.edit().putFloat(KEY_ALERT_THRESHOLD, thresholdC).apply()
    }

    fun isMonitorEnabled(): Boolean {
        return prefs.getBoolean(KEY_MONITOR_ENABLED, false)
    }

    fun setMonitorEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MONITOR_ENABLED, enabled).apply()
    }

    fun getLastAlertTimestamp(): Long {
        return prefs.getLong(KEY_LAST_ALERT_MS, 0L)
    }

    fun setLastAlertTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_ALERT_MS, ts).apply()
    }

    fun appendTempSample(sample: TempSample) {
        val current = getTempSamples().toMutableList()
        val last = current.lastOrNull()
        // Avoid duplicating readings closer than 15s unless temperature changed meaningfully
        if (last != null && sample.timestampMs - last.timestampMs < 15_000L &&
            kotlin.math.abs(sample.tempC - last.tempC) < 0.2f
        ) {
            return
        }
        current.add(sample)
        val trimmed = if (current.size > MAX_TEMP_SAMPLES) {
            current.subList(current.size - MAX_TEMP_SAMPLES, current.size)
        } else current

        val arr = JSONArray()
        trimmed.forEach {
            arr.put(
                JSONObject()
                    .put("t", it.timestampMs)
                    .put("c", it.tempC.toDouble())
            )
        }
        prefs.edit().putString(KEY_TEMP_SAMPLES, arr.toString()).apply()
    }

    fun getTempSamples(): List<TempSample> {
        val raw = prefs.getString(KEY_TEMP_SAMPLES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        TempSample(
                            timestampMs = obj.optLong("t"),
                            tempC = obj.optDouble("c", 0.0).toFloat()
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addRecord(record: OptimizationRecord) {
        val list = getRecords().toMutableList()
        list.add(0, record)
        val trimmed = if (list.size > MAX_RECORDS) list.subList(0, MAX_RECORDS) else list

        val arr = JSONArray()
        trimmed.forEach { rec ->
            val obj = JSONObject()
                .put("id", rec.id)
                .put("ts", rec.timestampMs)
                .put("title", rec.title)
                .put("turbo", rec.usedTurbo)
                .put("summary", rec.summary)
                .put("ram", rec.freedRamMb)
                .put("storage", rec.freedStorageMb)
                .put("stopped", rec.stoppedAppsCount)
                .put("tb", rec.tempBeforeC.toDouble())
                .put("ta", rec.tempAfterC.toDouble())
            if (rec.animationScaleApplied != null) {
                obj.put("anim", rec.animationScaleApplied.toDouble())
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun getRecords(): List<OptimizationRecord> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        OptimizationRecord(
                            id = obj.optLong("id"),
                            timestampMs = obj.optLong("ts"),
                            title = obj.optString("title"),
                            usedTurbo = obj.optBoolean("turbo"),
                            summary = obj.optString("summary"),
                            freedRamMb = obj.optLong("ram"),
                            freedStorageMb = obj.optLong("storage"),
                            stoppedAppsCount = obj.optInt("stopped"),
                            tempBeforeC = obj.optDouble("tb", 0.0).toFloat(),
                            tempAfterC = obj.optDouble("ta", 0.0).toFloat(),
                            animationScaleApplied = if (obj.has("anim")) {
                                obj.optDouble("anim").toFloat()
                            } else null
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    companion object {
        private const val PREFS_NAME = "folego_prefs"
        private const val KEY_PROTECTED = "protected_pkgs"
        private const val KEY_ANIM_SCALE = "anim_scale"
        private const val KEY_ALERT_THRESHOLD = "alert_threshold_c"
        private const val KEY_MONITOR_ENABLED = "monitor_enabled"
        private const val KEY_LAST_ALERT_MS = "last_alert_ms"
        private const val KEY_TEMP_SAMPLES = "temp_samples"
        private const val KEY_HISTORY = "optimization_history"
        private const val MAX_TEMP_SAMPLES = 72
        private const val MAX_RECORDS = 40
    }
}
