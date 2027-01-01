package com.skyglass.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.skyglass.math.Quaternion
import com.skyglass.math.Vector3
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

/**
 * Publishes the latest device orientation. It is read by the GL thread each frame, so it lives in
 * an [AtomicReference] instead of a Flow; smoothing is done by the renderer with [OrientationFilter].
 *
 * The sky needs an absolute heading, so this uses TYPE_ROTATION_VECTOR (which includes the
 * magnetometer), or on a phone with no gyroscope, where Android does not offer that one,
 * TYPE_GEOMAGNETIC_ROTATION_VECTOR: the same reading, but noisier. On its own its heading jumps
 * whenever the magnetometer recalibrates or is disturbed, which happens exactly when the phone is
 * swung around the sky, so where the phone also has TYPE_GAME_ROTATION_VECTOR (a gyroscope) the two
 * are combined by [HeadingFusion]: the gyroscope moves the sky and the magnetometer only steers
 * north, slowly.
 *
 * Neither can tell when nearby metal has turned north, so the raw magnetometer is also checked
 * against the field expected here by [MagneticInterference].
 *
 * Callbacks arrive on the main thread (no handler is given), which is the only thread that
 * touches [fusion].
 */
class OrientationSensor(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sensorManager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val gameSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val magnetometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val fusion = HeadingFusion()
    private val interference = MagneticInterference()

    private val latest = AtomicReference<Quaternion?>(null)

    private val _accuracy = MutableStateFlow(SensorManager.SENSOR_STATUS_ACCURACY_HIGH)

    /**
     * The magnetometer's accuracy, one of the `SensorManager.SENSOR_STATUS_*` values; low means the
     * compass needs calibrating. High until it has said otherwise. Not the rotation vector's accuracy:
     * Android reports that as high whatever the calibration.
     */
    val accuracy: StateFlow<Int> = _accuracy.asStateFlow()

    private val _magneticInterference = MutableStateFlow(false)

    /** True while something nearby disturbs the magnetic field enough that north is wrong. */
    val magneticInterference: StateFlow<Boolean> = _magneticInterference.asStateFlow()

    val isAvailable: Boolean get() = sensor != null

    /** Device → magnetic-ENU rotation, or null before the first reading. Thread-safe. */
    fun latestOrientation(): Quaternion? = latest.get()

    /** The field the magnetometer should see where the observer is. Call on the main thread. */
    fun setExpectedField(field: ExpectedMagneticField) {
        interference.setExpected(field.strengthMicroTesla, field.inclinationDeg)
    }

    fun start() {
        // The game frame's heading is arbitrary and may restart with each registration.
        fusion.reset()
        interference.reset()
        _magneticInterference.value = false
        sensor?.let { rotationVector ->
            sensorManager.registerListener(this, rotationVector, SensorManager.SENSOR_DELAY_GAME)
            gameSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
            magnetometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        // event.values is reused by the framework, so copy it out immediately.
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> {
                val q = Quaternion.fromRotationVector(event.values)
                if (gameSensor == null) latest.set(q) else fusion.onRotationVector(q, event.timestamp)?.let(latest::set)
            }
            Sensor.TYPE_GAME_ROTATION_VECTOR ->
                fusion.onGameRotation(Quaternion.fromRotationVector(event.values), event.timestamp)?.let(latest::set)
            Sensor.TYPE_MAGNETIC_FIELD -> {
                _accuracy.value = event.accuracy
                // The world's up in the device frame: the last row of device → ENU. Its tilt comes
                // from gravity, so a disturbed heading does not affect it.
                val r = latest.get()?.toMatrix3() ?: return
                val field = Vector3(event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble())
                _magneticInterference.value = interference.onReading(field, Vector3(r[2, 0], r[2, 1], r[2, 2]), event.timestamp)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) _accuracy.value = accuracy
    }
}
