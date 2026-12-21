package com.musicverse.app.thermal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Suhu baterai (per sepuluh derajat C) mulai dianggap panas / sudah dingin lagi, untuk Android < 10 (histeresis). */
private const val BATTERY_HOT_TENTHS = 420
private const val BATTERY_COOL_TENTHS = 400

/**
 * Memantau apakah HP sedang panas, untuk peringatan "mungkin sedikit lag".
 * - Android 10+: status termal sistem ([PowerManager.addThermalStatusListener]); panas = MODERATE ke atas.
 * - Android 8-9: tidak ada API termal, jadi memakai suhu baterai (>= 42 °C panas, < 40 °C dingin lagi).
 * Hanya mendengarkan selama ada yang mengumpulkan flow-nya.
 */
class ThermalMonitor(
    context: Context,
) {
    private val app = context.applicationContext

    val hot: Flow<Boolean> =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) systemThermal() else batteryTemperature())
            .distinctUntilChanged()

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun systemThermal(): Flow<Boolean> =
        callbackFlow {
            val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                trySend(status >= PowerManager.THERMAL_STATUS_MODERATE)
            }
            trySend(pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE)
            pm.addThermalStatusListener(ContextCompat.getMainExecutor(app), listener)
            awaitClose { pm.removeThermalStatusListener(listener) }
        }

    private fun batteryTemperature(): Flow<Boolean> =
        callbackFlow {
            var hotNow = false
            fun update(intent: Intent?) {
                val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
                if (tenths < 0) return
                hotNow = if (hotNow) tenths >= BATTERY_COOL_TENTHS else tenths >= BATTERY_HOT_TENTHS
                trySend(hotNow)
            }
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) = update(intent)
                }
            update(
                ContextCompat.registerReceiver(
                    app,
                    receiver,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                ),
            )
            awaitClose { app.unregisterReceiver(receiver) }
        }
}
