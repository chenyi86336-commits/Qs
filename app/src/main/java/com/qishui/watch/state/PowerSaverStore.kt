package com.qishui.watch.state

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.qishui.watch.ui.components.WearToastHost
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AutoPowerSaverPolicy(val id: String, val label: String, val desc: String) {
    LOW_BATTERY("low_battery", "低电量与系统联动 (推荐)", "低电量或系统省电时自动降耗，充电暂停"),
    FOLLOW_SYSTEM("follow_system", "仅跟随系统省电", "仅手表开启系统省电时自动降耗"),
    OFF("off", "关闭自动省电", "仅由手动开关控制");

    companion object {
        fun fromId(id: String?): AutoPowerSaverPolicy = entries.firstOrNull { it.id == id } ?: LOW_BATTERY
    }
}

enum class PowerSaverTriggerReason(val label: String) {
    NONE("正常模式"),
    MANUAL("手动开启"),
    SYSTEM("系统省电中"),
    LOW_BATTERY("低电量自动开启"),
}

data class PowerSaverState(
    val manualEnabled: Boolean = false,
    val autoPolicy: AutoPowerSaverPolicy = AutoPowerSaverPolicy.LOW_BATTERY,
    val lowBatteryThreshold: Int = 20,
    val systemPowerSaveActive: Boolean = false,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val lowBatteryLatched: Boolean = false,
) {
    val triggerReason: PowerSaverTriggerReason
        get() = when {
            manualEnabled -> PowerSaverTriggerReason.MANUAL
            isCharging -> PowerSaverTriggerReason.NONE
            autoPolicy == AutoPowerSaverPolicy.FOLLOW_SYSTEM && systemPowerSaveActive -> PowerSaverTriggerReason.SYSTEM
            autoPolicy == AutoPowerSaverPolicy.LOW_BATTERY && systemPowerSaveActive -> PowerSaverTriggerReason.SYSTEM
            autoPolicy == AutoPowerSaverPolicy.LOW_BATTERY && lowBatteryLatched -> PowerSaverTriggerReason.LOW_BATTERY
            else -> PowerSaverTriggerReason.NONE
        }

    val isEffectivePowerSaver: Boolean
        get() = triggerReason != PowerSaverTriggerReason.NONE

    val exitThreshold: Int
        get() = (lowBatteryThreshold + 5).coerceAtMost(95)

    fun shortSummary(): String = when {
        triggerReason == PowerSaverTriggerReason.MANUAL -> "省电中 · 手动"
        triggerReason == PowerSaverTriggerReason.SYSTEM -> "省电中 · 系统联动"
        triggerReason == PowerSaverTriggerReason.LOW_BATTERY -> "省电中 · 电量 ${batteryPercent}%"
        isCharging && autoPolicy != AutoPowerSaverPolicy.OFF -> "充电中 · 自动省电暂停"
        autoPolicy == AutoPowerSaverPolicy.LOW_BATTERY -> "自动 · 低于 ${lowBatteryThreshold}%"
        autoPolicy == AutoPowerSaverPolicy.FOLLOW_SYSTEM -> "自动 · 跟随系统"
        else -> "未开启"
    }
}

object PowerSaverStore {
    private const val PREF_NAME = "qishui_power_saver_prefs_v1"
    private const val KEY_MANUAL = "manual_power_saving_enabled"
    private const val KEY_POLICY = "auto_power_saving_policy"
    private const val KEY_THRESHOLD = "low_battery_threshold"

    val THRESHOLD_OPTIONS = listOf(10, 20, 30)

    private val _state = MutableStateFlow(PowerSaverState())
    val state: StateFlow<PowerSaverState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var receiverRegistered: Boolean = false

    @Synchronized
    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) return
        appContext = ctx
        val p = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

        var manual = p.getBoolean(KEY_MANUAL, false)
        if (!p.contains(KEY_MANUAL)) {
            val legacyPrefs = ctx.getSharedPreferences(AppearanceSettingsStore.PREF_NAME, Context.MODE_PRIVATE)
            if (legacyPrefs.contains(AppearanceSettingsStore.LEGACY_KEY_POWER_SAVER)) {
                manual = legacyPrefs.getBoolean(AppearanceSettingsStore.LEGACY_KEY_POWER_SAVER, false)
                p.edit().putBoolean(KEY_MANUAL, manual).apply()
                legacyPrefs.edit().remove(AppearanceSettingsStore.LEGACY_KEY_POWER_SAVER).apply()
            }
        }

        val policy = AutoPowerSaverPolicy.fromId(p.getString(KEY_POLICY, AutoPowerSaverPolicy.LOW_BATTERY.id))
        val threshold = p.getInt(KEY_THRESHOLD, 20).let { if (it in THRESHOLD_OPTIONS) it else 20 }

        val pm = ctx.getSystemService(PowerManager::class.java)
        val sysSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)

        val stickyBattery = runCatching {
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val (pct, charging) = parseBatteryIntent(stickyBattery)
        val latched = !charging && pct <= threshold

        _state.value = PowerSaverState(
            manualEnabled = manual,
            autoPolicy = policy,
            lowBatteryThreshold = threshold,
            systemPowerSaveActive = sysSave,
            batteryPercent = pct,
            isCharging = charging,
            lowBatteryLatched = latched,
        )

        if (!receiverRegistered) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    when (intent?.action) {
                        PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                            val nowSys = runCatching {
                                ctx.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
                            }.getOrDefault(false)
                            updateSystemState(newSystemSave = nowSys, notifyAutoChange = true)
                        }
                        Intent.ACTION_BATTERY_CHANGED -> {
                            val (nextPct, nextCharging) = parseBatteryIntent(intent)
                            updateSystemState(newBatteryPct = nextPct, newCharging = nextCharging, notifyAutoChange = true)
                        }
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
            }
            runCatching {
                ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                receiverRegistered = true
            }
        }
    }

    private fun parseBatteryIntent(intent: Intent?): Pair<Int, Boolean> {
        if (intent == null) return 100 to false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else 100
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    @Synchronized
    private fun updateSystemState(
        newSystemSave: Boolean? = null,
        newBatteryPct: Int? = null,
        newCharging: Boolean? = null,
        notifyAutoChange: Boolean = false,
    ) {
        val prev = _state.value
        val sysSave = newSystemSave ?: prev.systemPowerSaveActive
        val pct = newBatteryPct ?: prev.batteryPercent
        val charging = newCharging ?: prev.isCharging

        val nextLatched = when {
            charging -> false
            prev.lowBatteryLatched -> pct < prev.exitThreshold
            else -> pct <= prev.lowBatteryThreshold
        }

        val next = prev.copy(
            systemPowerSaveActive = sysSave,
            batteryPercent = pct,
            isCharging = charging,
            lowBatteryLatched = nextLatched,
        )
        _state.value = next

        if (notifyAutoChange && !prev.manualEnabled) {
            val wasActive = prev.isEffectivePowerSaver
            val nowActive = next.isEffectivePowerSaver
            if (!wasActive && nowActive) {
                val msg = when (next.triggerReason) {
                    PowerSaverTriggerReason.LOW_BATTERY -> "电量 ${pct}% · 已自动开启省电"
                    PowerSaverTriggerReason.SYSTEM -> "系统省电中 · 已降耗运行"
                    else -> ""
                }
                if (msg.isNotBlank()) WearToastHost.show(msg)
            } else if (wasActive && !nowActive) {
                val msg = if (charging && !prev.isCharging) "充电中 · 已暂停自动省电" else "已自动退出省电，恢复原外观"
                WearToastHost.show(msg)
            }
        }
    }

    @Synchronized
    fun setManualEnabled(enabled: Boolean) {
        val prev = _state.value
        _state.value = prev.copy(manualEnabled = enabled)
        appContext?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)?.edit()
            ?.putBoolean(KEY_MANUAL, enabled)?.apply()
    }

    @Synchronized
    fun setAutoPolicy(policy: AutoPowerSaverPolicy) {
        val prev = _state.value
        val nextLatched = !prev.isCharging && prev.batteryPercent <= prev.lowBatteryThreshold
        _state.value = prev.copy(autoPolicy = policy, lowBatteryLatched = nextLatched)
        appContext?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)?.edit()
            ?.putString(KEY_POLICY, policy.id)?.apply()
    }

    @Synchronized
    fun setLowBatteryThreshold(threshold: Int) {
        val safe = if (threshold in THRESHOLD_OPTIONS) threshold else 20
        val prev = _state.value
        val nextLatched = !prev.isCharging && prev.batteryPercent <= safe
        _state.value = prev.copy(lowBatteryThreshold = safe, lowBatteryLatched = nextLatched)
        appContext?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)?.edit()
            ?.putInt(KEY_THRESHOLD, safe)?.apply()
    }
}
