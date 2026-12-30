package com.aadil.novaupdater.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build

/** Live readings reported by Android. Null means the phone/API does not provide a valid reading. */
data class LiveBattery(
    val level: Int?,
    val temperatureC: Float?,
    val voltageMv: Int?,
    val currentMicroA: Int?,
    val averageCurrentMicroA: Int?,
    val chargeCounterMicroAh: Int?,
    val energyNanoWh: Long?,
    val status: String,
    val powerSource: String,
    val condition: String,
    val cycleCount: Int?,
    val chargeEtaMillis: Long?,
    val technology: String?,
    val present: Boolean?,
)

/** Read-only platform API; no hidden APIs, extra privileges, background work or network access. */
object BatteryDiagnostics {
    internal fun level(level: Int, scale: Int): Int? =
        if (level < 0 || scale <= 0 || level > scale) null else (level.toLong() * 100 / scale).toInt()

    internal fun temperature(value: Int): Float? = value.takeIf { it in -400..1200 }?.div(10f)
    internal fun integerProperty(value: Int): Int? = value.takeUnless { it == Int.MIN_VALUE }
    internal fun longProperty(value: Long): Long? = value.takeUnless { it == Long.MIN_VALUE }
    internal fun positiveProperty(value: Int): Int? = integerProperty(value)?.takeIf { it > 0 }
    internal fun eta(value: Long): Long? = value.takeIf { it >= 0 }
    internal fun milliamps(value: Int): Float = value / 1000f
    internal fun milliampHours(value: Int): Float = value / 1000f
    internal fun wattHours(value: Long): Double = value / 1_000_000_000.0

    fun read(context: Context): LiveBattery {
        val b = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val manager = context.getSystemService(BatteryManager::class.java)
        fun field(key: String): Int = b?.getIntExtra(key, Int.MIN_VALUE) ?: Int.MIN_VALUE
        fun property(id: Int): Int? = manager?.let { runCatching { it.getIntProperty(id) }.getOrNull()?.let(::integerProperty) }
        val charging = field(BatteryManager.EXTRA_STATUS)
        val status = when (charging) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            else -> "Unknown"
        }
        val condition = when (field(BatteryManager.EXTRA_HEALTH)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Unspecified failure"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }
        return LiveBattery(
            level = level(field(BatteryManager.EXTRA_LEVEL), field(BatteryManager.EXTRA_SCALE)),
            temperatureC = temperature(field(BatteryManager.EXTRA_TEMPERATURE)),
            voltageMv = positiveProperty(field(BatteryManager.EXTRA_VOLTAGE)),
            currentMicroA = property(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),
            averageCurrentMicroA = property(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE),
            chargeCounterMicroAh = property(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.takeIf { it >= 0 },
            energyNanoWh = manager?.let {
                runCatching { it.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER) }.getOrNull()
            }?.let(::longProperty)?.takeIf { it >= 0 },
            status = status,
            powerSource = when (field(BatteryManager.EXTRA_PLUGGED)) {
                0 -> "Unplugged"
                BatteryManager.BATTERY_PLUGGED_AC -> "AC"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
                else -> "Unknown"
            },
            condition = condition,
            cycleCount = if (Build.VERSION.SDK_INT >= 34) field(BatteryManager.EXTRA_CYCLE_COUNT).takeIf { it >= 0 } else null,
            chargeEtaMillis = if (charging == BatteryManager.BATTERY_STATUS_CHARGING && Build.VERSION.SDK_INT >= 28)
                manager?.let { runCatching { it.computeChargeTimeRemaining() }.getOrNull() }?.let(::eta) else null,
            technology = b?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.take(40)?.takeIf(String::isNotBlank),
            present = if (b?.hasExtra(BatteryManager.EXTRA_PRESENT) == true) b.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false) else null,
        )
    }
}
