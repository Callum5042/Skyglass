package com.skyglass.sensors

import com.skyglass.math.Vector3
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.exp

/**
 * Spots a magnetic disturbance near the phone (a steel doorframe, a car, a magnetic case) by
 * comparing the magnetometer with the Earth's field expected where the observer is. The rotation
 * vector's accuracy reflects only the sensor's own calibration, so it stays high while nearby metal
 * turns north by tens of degrees. Metal strong enough to do that also changes the field's strength
 * or its dip below the horizontal, and neither needs the heading to check.
 *
 * Strength and dip each follow an exponential low-pass, so noise and the brief tilt mismatch while
 * the phone is swung (the magnetometer and the orientation arrive separately) do not trip it, and
 * the warning has hysteresis so it does not flicker at the edge.
 *
 * Pure. Not thread-safe; feed it from the thread the sensor callbacks arrive on.
 *
 * @property timeConstantSeconds how quickly the measured strength and dip follow the magnetometer
 */
class MagneticInterference(private val timeConstantSeconds: Double = DEFAULT_TIME_CONSTANT_SECONDS) {

    private var expectedStrength: Double? = null
    private var expectedDipRad = 0.0

    private var strength: Double? = null
    private var dipRad = 0.0
    private var lastNanos = 0L

    /** True while the field differs from the expected one by enough that north cannot be trusted. */
    var isDisturbed = false
        private set

    /**
     * @param strengthMicroTesla the expected total field strength
     * @param inclinationDeg the expected dip below the horizontal, positive downward
     */
    fun setExpected(strengthMicroTesla: Double, inclinationDeg: Double) {
        expectedStrength = strengthMicroTesla
        expectedDipRad = Math.toRadians(inclinationDeg)
    }

    /**
     * Takes a magnetometer reading. Never disturbed until [setExpected] has been called.
     *
     * @param field the reading in the device frame, µT
     * @param up the local vertical in the device frame, unit length
     * @return [isDisturbed]
     */
    fun onReading(field: Vector3, up: Vector3, timestampNanos: Long): Boolean {
        val expected = expectedStrength ?: return isDisturbed
        val measuredStrength = field.length()
        if (measuredStrength == 0.0) return isDisturbed
        val measuredDip = asin((-(field dot up) / measuredStrength).coerceIn(-1.0, 1.0))

        val current = strength
        if (current == null) {
            strength = measuredStrength
            dipRad = measuredDip
        } else {
            val dtSeconds = (timestampNanos - lastNanos).coerceAtLeast(0L) / 1e9
            val alpha = 1.0 - exp(-dtSeconds / timeConstantSeconds)
            strength = current + alpha * (measuredStrength - current)
            dipRad += alpha * (measuredDip - dipRad)
        }
        lastNanos = timestampNanos

        val strengthError = abs(strength!! / expected - 1.0)
        val dipErrorDeg = Math.toDegrees(abs(dipRad - expectedDipRad))
        isDisturbed = if (isDisturbed) {
            strengthError > CLEAR_STRENGTH_FRACTION || dipErrorDeg > CLEAR_DIP_DEG
        } else {
            strengthError > WARN_STRENGTH_FRACTION || dipErrorDeg > WARN_DIP_DEG
        }
        return isDisturbed
    }

    /** Forgets the measurements, keeping the expected field. */
    fun reset() {
        strength = null
        lastNanos = 0L
        isDisturbed = false
    }

    companion object {
        const val DEFAULT_TIME_CONSTANT_SECONDS = 1.0

        /**
         * Well clear of a calibrated magnetometer's error and of local crustal anomalies (a few
         * percent and a degree or two). The hardest case is a stray field that is horizontal and
         * square to north: it turns north without much change to either, and at a dip of 66°
         * (Britain) it is caught only once north is turned by about 45°. Any vertical part or part
         * along north shows much sooner.
         */
        const val WARN_STRENGTH_FRACTION = 0.25
        const val WARN_DIP_DEG = 8.0

        /** The warning clears only once both are back well inside the limits. */
        const val CLEAR_STRENGTH_FRACTION = 0.15
        const val CLEAR_DIP_DEG = 5.0
    }
}
