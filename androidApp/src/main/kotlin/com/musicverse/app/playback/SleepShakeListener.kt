package com.musicverse.app.playback

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.musicverse.shared.domain.player.sleep.ShakeDetector

/**
 * Pendengar goyangan untuk sleep timer. Akselerometer HANYA didaftarkan selama timer menit berjalan ([setActive]),
 * jadi tidak ada biaya baterai saat timer mati. Tanpa izin khusus; tanpa sensor = tidak melakukan apa pun.
 * Dipanggil dari thread utama (coroutine host), callback sensor datang di thread utama juga (handler bawaan).
 */
class SleepShakeListener(
    context: Context,
    private val nowMs: () -> Long,
    private val onShake: () -> Unit,
) : SensorEventListener {
    private val manager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val detector = ShakeDetector()
    private var registered = false

    fun setActive(active: Boolean) {
        val m = manager ?: return
        val s = sensor ?: return
        if (active && !registered) {
            detector.reset()
            registered = m.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
        } else if (!active && registered) {
            m.unregisterListener(this)
            registered = false
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (v.size >= 3 && detector.onSample(v[0], v[1], v[2], nowMs())) onShake()
    }

    override fun onAccuracyChanged(
        sensor: Sensor?,
        accuracy: Int,
    ) = Unit
}
