package com.skyglass.sensors

import com.skyglass.math.Matrix3
import com.skyglass.math.Vector3
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

class MagneticInterferenceTest {

    /** Bristol, from the World Magnetic Model: about 49 µT, dipping 66° below the horizontal. */
    private val strength = 49.0
    private val dipDeg = 66.0

    /** 20 ms, SENSOR_DELAY_GAME. */
    private val stepNanos = 20_000_000L

    private val up = Vector3(0.0, 0.0, 1.0)

    /** The field in magnetic ENU (+Y magnetic north, +Z up) for a total [strength] dipping [dipDeg] below the horizontal. */
    private fun earthField(strength: Double, dipDeg: Double): Vector3 {
        val dip = Math.toRadians(dipDeg)
        return Vector3(0.0, strength * cos(dip), -strength * sin(dip))
    }

    /** A phone pointed up at the sky and rolled a little, turned to [headingDeg]: device → world. */
    private fun pose(headingDeg: Double): Matrix3 =
        Matrix3.rotationZ(Math.toRadians(headingDeg)) * Matrix3.rotationX(Math.toRadians(70.0)) * Matrix3.rotationY(Math.toRadians(15.0))

    private var nowNanos = 0L

    /** Feeds [seconds] of readings of the world-frame [field], seen by a phone held at [device]. */
    private fun MagneticInterference.feed(field: Vector3, seconds: Double, device: Matrix3 = pose(30.0)): Boolean {
        val toDevice = device.transpose()
        var disturbed = isDisturbed
        repeat((seconds * 1e9 / stepNanos).toInt()) {
            nowNanos += stepNanos
            disturbed = onReading(toDevice * field, toDevice * up, nowNanos)
        }
        return disturbed
    }

    private fun detector() = MagneticInterference().apply { setExpected(strength, dipDeg) }

    @Test
    fun earthsFieldAlone_isNotDisturbed_inAnyPose() {
        val field = earthField(strength, dipDeg)
        for (device in listOf(Matrix3.IDENTITY, pose(0.0), pose(135.0), pose(-100.0), Matrix3.rotationX(Math.toRadians(90.0)))) {
            assertFalse(detector().feed(field, 3.0, device))
        }
    }

    @Test
    fun southernHemisphere_upwardDip_isNotDisturbed() {
        // Cape Town: about 25 µT, dipping 65° *above* the horizontal.
        val d = MagneticInterference().apply { setExpected(25.0, -65.0) }
        assertFalse(d.feed(earthField(25.0, -65.0), 3.0))
        assertTrue(d.feed(earthField(25.0, 65.0), 3.0))
    }

    @Test
    fun strongerField_isDisturbed() {
        assertTrue(detector().feed(earthField(strength * 1.3, dipDeg), 3.0))
    }

    @Test
    fun weakerField_isDisturbed() {
        assertTrue(detector().feed(earthField(strength * 0.7, dipDeg), 3.0))
    }

    @Test
    fun wrongDip_atTheRightStrength_isDisturbed() {
        assertTrue(detector().feed(earthField(strength, dipDeg - 12.0), 3.0))
    }

    @Test
    fun strayFieldTurningNorthBy60Degrees_isDisturbed() {
        // Horizontal and square to north, the hardest kind to see: east, sized to turn north by 60°.
        val earth = earthField(strength, dipDeg)
        val stray = Vector3(earth.y * tan(Math.toRadians(60.0)), 0.0, 0.0)
        assertTrue(detector().feed(earth + stray, 3.0))
    }

    @Test
    fun briefSpike_isNotDisturbed() {
        val d = detector()
        d.feed(earthField(strength, dipDeg), 2.0)
        assertFalse(d.feed(earthField(strength * 2.0, dipDeg), 0.1))
        assertFalse(d.feed(earthField(strength, dipDeg), 2.0))
    }

    @Test
    fun warningHasHysteresis() {
        val d = detector()
        assertFalse(d.feed(earthField(strength * 1.2, dipDeg), 5.0))
        assertTrue(d.feed(earthField(strength * 1.3, dipDeg), 5.0))
        assertTrue(d.feed(earthField(strength * 1.2, dipDeg), 5.0))
        assertFalse(d.feed(earthField(strength * 1.1, dipDeg), 5.0))
    }

    @Test
    fun withoutAnExpectedField_isNeverDisturbed() {
        assertFalse(MagneticInterference().feed(earthField(strength * 3.0, 0.0), 3.0))
    }

    @Test
    fun reset_clearsTheWarning() {
        val d = detector()
        assertTrue(d.feed(earthField(strength * 1.5, dipDeg), 3.0))
        d.reset()
        assertFalse(d.isDisturbed)
        assertFalse(d.feed(earthField(strength, dipDeg), 1.0))
    }
}
