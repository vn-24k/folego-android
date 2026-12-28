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

    fun isAutoThermalEnabled(): Boolean {
        return prefs.getBoolean(KEY_AUTO_THERMAL, true)
    }

    fun setAutoThermalEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_THERMAL, enabled).apply()
    }

    fun getFavoritePackages(): Set<String> {
        return prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()
    }

    fun setFavoritePackages(packages: Set<String>) {
        prefs.edit().putStringSet(KEY_FAVORITES, packages.toSet()).apply()
    }

    fun getArtCompiledTimes(): Map<String, Long> {
        val raw = prefs.getString(KEY_ART_TIMES, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, obj.optLong(key, 0L))
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun getSpeedCompiledPackages(): Set<String> =
        prefs.getStringSet(KEY_ART_SPEED, emptySet())?.toSet().orEmpty()

    fun saveArtCompiledTime(packageName: String, lastUpdateTime: Long, speed: Boolean = false) {
        val speedPackages = getSpeedCompiledPackages().toMutableSet()
        if (speed) speedPackages.add(packageName) else speedPackages.remove(packageName)
        val map = getArtCompiledTimes().toMutableMap()
        map[packageName] = lastUpdateTime
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_ART_TIMES, obj.toString())
            .putStringSet(KEY_ART_SPEED, speedPackages).apply()
    }

    fun getActiveProfile(): AppProfile {
        return AppProfile.fromId(prefs.getString(KEY_ACTIVE_PROFILE, AppProfile.DAILY.id))
    }

    fun setActiveProfile(profile: AppProfile) {
        prefs.edit().putString(KEY_ACTIVE_PROFILE, profile.id).apply()
    }

    fun getPreferredGameRefreshRate(): Float {
        return prefs.getFloat(KEY_GAME_REFRESH_RATE, 90.0f)
    }

    fun setPreferredGameRefreshRate(hz: Float) {
        prefs.edit().putFloat(KEY_GAME_REFRESH_RATE, hz).apply()
    }

    fun saveProfileRollback(snapshot: ProfileRollbackSnapshot?) {
        if (snapshot == null) {
            prefs.edit().remove(KEY_PROFILE_ROLLBACK).commit()
            return
        }
        val obj = JSONObject()
            .put("pid", snapshot.profileId)
            .put("br", snapshot.savedBrightness)
            .put("brm", snapshot.savedBrightnessMode)
            .put("lp", snapshot.savedLowPower)
            .put("rr", snapshot.savedRefreshRate.toDouble())
            .put("ts", snapshot.savedAtMs)
        check(prefs.edit().putString(KEY_PROFILE_ROLLBACK, obj.toString()).commit()) { "Não foi possível salvar os ajustes para restauração." }
    }

    fun getProfileRollback(): ProfileRollbackSnapshot? {
        val raw = prefs.getString(KEY_PROFILE_ROLLBACK, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            ProfileRollbackSnapshot(
                profileId = obj.optString("pid", AppProfile.DAILY.id),
                savedBrightness = obj.optInt("br", -1),
                savedBrightnessMode = obj.optInt("brm", -1),
                savedLowPower = obj.optBoolean("lp", false),
                savedRefreshRate = obj.optDouble("rr", -1.0).toFloat(),
                savedAtMs = obj.optLong("ts", 0L)
            )
        }.getOrNull()
    }

    fun getLastAlertTimestamp(): Long {
        return prefs.getLong(KEY_LAST_ALERT_MS, 0L)
    }

    fun setLastAlertTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_ALERT_MS, ts).apply()
    }

    fun getCoolSinceTimestamp(): Long {
        return prefs.getLong(KEY_COOL_SINCE_MS, 0L)
    }

    fun setCoolSinceTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_COOL_SINCE_MS, ts).apply()
    }

    fun getActiveThermalLevel(): Int {
        return prefs.getInt(KEY_THERMAL_LEVEL, 0)
    }

    fun setActiveThermalLevel(level: Int) {
        prefs.edit().putInt(KEY_THERMAL_LEVEL, level).apply()
    }

    fun saveThermalRollback(snapshot: ThermalRollbackSnapshot?) {
        if (snapshot == null) {
            prefs.edit().remove(KEY_THERMAL_ROLLBACK).commit()
            return
        }
        val obj = JSONObject()
            .put("lvl", snapshot.activeLevel)
            .put("br", snapshot.savedBrightness)
            .put("brm", snapshot.savedBrightnessMode)
            .put("lp", snapshot.savedLowPower)
            .put("rr", snapshot.savedRefreshRate.toDouble())
            .put("ts", snapshot.savedAtMs)
        check(prefs.edit().putString(KEY_THERMAL_ROLLBACK, obj.toString()).commit()) { "Não foi possível salvar os ajustes para restauração." }
    }

    fun getThermalRollback(): ThermalRollbackSnapshot? {
        val raw = prefs.getString(KEY_THERMAL_ROLLBACK, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            ThermalRollbackSnapshot(
                activeLevel = obj.optInt("lvl", 0),
                savedBrightness = obj.optInt("br", -1),
                savedBrightnessMode = obj.optInt("brm", -1),
                savedLowPower = obj.optBoolean("lp", false),
                savedRefreshRate = obj.optDouble("rr", -1.0).toFloat(),
                savedAtMs = obj.optLong("ts", 0L)
            )
        }.getOrNull()
    }

    fun getContainmentStates(): Map<String, ContainmentState> {
        val raw = prefs.getString(KEY_CONTAINMENTS, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pkg = obj.optString("pkg")
                    if (pkg.isBlank()) continue
                    put(
                        pkg,
                        ContainmentState(
                            packageName = pkg,
                            previousBucket = obj.optString("pb", "active"),
                            previousBgOp = obj.optString("pbg", "allow"),
                            wasSuspended = obj.optBoolean("ws", false),
                            isSuspendedNow = obj.optBoolean("sn", false),
                            appliedAtMs = obj.optLong("ts", 0L),
                            reason = obj.optString("rs", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveContainmentState(state: ContainmentState) {
        val map = getContainmentStates().toMutableMap()
        map[state.packageName] = state
        writeContainmentMap(map)
    }

    fun removeContainmentState(packageName: String) {
        val map = getContainmentStates().toMutableMap()
        if (map.remove(packageName) != null) {
            writeContainmentMap(map)
        }
    }

    fun clearContainmentStates() {
        prefs.edit().remove(KEY_CONTAINMENTS).commit()
    }

    private fun writeContainmentMap(map: Map<String, ContainmentState>) {
        val arr = JSONArray()
        map.values.forEach { st ->
            arr.put(
                JSONObject()
                    .put("pkg", st.packageName)
                    .put("pb", st.previousBucket)
                    .put("pbg", st.previousBgOp)
                    .put("ws", st.wasSuspended)
                    .put("sn", st.isSuspendedNow)
                    .put("ts", st.appliedAtMs)
                    .put("rs", st.reason)
            )
        }
        check(prefs.edit().putString(KEY_CONTAINMENTS, arr.toString()).commit()) { "Não foi possível salvar os ajustes para restauração." }
    }

    fun appendTempSample(sample: TempSample) {
        if (!sample.tempC.isFinite() || sample.tempC == 0f) return
        val current = getTempSamples().toMutableList()
        val last = current.lastOrNull()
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
                    val temp = obj.optDouble("c", 0.0).toFloat()
                    if (temp.isFinite() && temp != 0f) add(TempSample(obj.optLong("t"), temp))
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
        private const val KEY_AUTO_THERMAL = "auto_thermal_enabled"
        private const val KEY_LAST_ALERT_MS = "last_alert_ms"
        private const val KEY_COOL_SINCE_MS = "cool_since_ms"
        private const val KEY_THERMAL_LEVEL = "active_thermal_level"
        private const val KEY_THERMAL_ROLLBACK = "thermal_rollback_snapshot"
        private const val KEY_PROFILE_ROLLBACK = "profile_rollback_snapshot"
        private const val KEY_ACTIVE_PROFILE = "active_profile_id"
        private const val KEY_GAME_REFRESH_RATE = "game_refresh_rate"
        private const val KEY_FAVORITES = "favorite_art_pkgs"
        private const val KEY_ART_SPEED = "art_speed_pkgs"
        private const val KEY_ART_TIMES = "art_compiled_times"
        private const val KEY_CONTAINMENTS = "containment_states"
        private const val KEY_TEMP_SAMPLES = "temp_samples"
        private const val KEY_HISTORY = "optimization_history"
        private const val MAX_TEMP_SAMPLES = 72
        private const val MAX_RECORDS = 40
    }
}
