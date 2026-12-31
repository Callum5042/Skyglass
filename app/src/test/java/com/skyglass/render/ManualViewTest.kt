package com.skyglass.render

import com.skyglass.assertAngleDegEquals
import com.skyglass.astro.Coordinates
import com.skyglass.astro.Horizontal
import com.skyglass.math.Matrix3
import com.skyglass.math.Matrix4
import com.skyglass.math.Quaternion
import com.skyglass.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ManualViewTest {

    private val width = 1080
    private val height = 2340
    private val declinationDeg = 10.0
    private val rotations = 0..3

    private fun enu(altDeg: Double, azDeg: Double): Vector3 =
        Coordinates.horizontalToEnu(Horizontal(Math.toRadians(altDeg), Math.toRadians(azDeg)))

    private fun mvpFor(orientation: Quaternion, rotation: Int, fovYDeg: Double = 60.0): Matrix4 =
        SkyViewMath.horizonModelViewProjection(orientation, declinationDeg, rotation, fovYDeg, width.toDouble() / height)

    private fun mvp(view: ManualView, rotation: Int = 0, fovYDeg: Double = 60.0): Matrix4 =
        mvpFor(view.deviceOrientation(declinationDeg, rotation), rotation, fovYDeg)

    private fun project(mvp: Matrix4, direction: Vector3): ScreenPoint =
        checkNotNull(SkyProjection.project(mvp, direction, width, height))

    @Test
    fun theViewIsCentredOnItsAltitudeAndTrueAzimuth_inEveryDisplayRotation() {
        for (rotation in rotations) for (alt in listOf(-60.0, 0.0, 35.0, 80.0)) for (az in listOf(0.0, 90.0, 200.0, 315.0)) {
            val point = project(mvp(ManualView(alt, az), rotation), enu(alt, az))
            assertEquals(width / 2.0, point.x, 1e-6)
            assertEquals(height / 2.0, point.y, 1e-6)
        }
    }

    @Test
    fun theHorizonIsLevel_withEastToTheRightOfNorth_inEveryDisplayRotation() {
        for (rotation in rotations) {
            val m = mvp(ManualView(0.0, 0.0), rotation)
            val east = project(m, enu(0.0, 10.0))
            val west = project(m, enu(0.0, -10.0))
            assertTrue(east.x > width / 2.0 && west.x < width / 2.0)
            assertEquals(height / 2.0, east.y, 1e-6)
            assertEquals(height / 2.0, west.y, 1e-6)
            assertTrue(project(m, enu(10.0, 0.0)).y < height / 2.0) // higher sky is further up the screen
        }
    }

    @Test
    fun theSkyFollowsTheFinger() {
        for (fov in listOf(60.0, 1.0)) for (alt in listOf(-40.0, 0.0, 50.0)) {
            val view = ManualView(alt, 120.0)
            val focalPx = SkyViewMath.focalLengthPx(mvp(view, fovYDeg = fov), height)
            for ((dx, dy) in listOf(40.0 to 0.0, -40.0 to 0.0, 0.0 to 40.0, 0.0 to -40.0, 30.0 to -25.0)) {
                val moved = project(mvp(view.dragged(dx, dy, focalPx, height), fovYDeg = fov), enu(alt, 120.0))
                assertEquals("fov $fov alt $alt dx", dx, moved.x - width / 2.0, 1.5)
                assertEquals("fov $fov alt $alt dy", dy, moved.y - height / 2.0, 1.5)
            }
        }
    }

    @Test
    fun draggingStopsAtTheZenithAndNadir_andAzimuthWraps() {
        val focalPx = 2000.0
        assertEquals(90.0, ManualView(80.0, 10.0).dragged(0.0, 5000.0, focalPx, height).altitudeDeg, 0.0)
        assertEquals(-90.0, ManualView(-80.0, 10.0).dragged(0.0, -5000.0, focalPx, height).altitudeDeg, 0.0)
        // 1 radian per focal length: 0.1 rad = 5.7296° at the horizon.
        assertEquals(355.2704, ManualView(0.0, 1.0).dragged(200.0, 0.0, focalPx, height).azimuthDeg, 1e-3)
        assertEquals(4.7296, ManualView(0.0, 359.0).dragged(-200.0, 0.0, focalPx, height).azimuthDeg, 1e-3)
    }

    @Test
    fun aDragAtTheZenith_turnsTheViewButDoesNotSpinIt() {
        for (fov in listOf(90.0, 60.0, 1.0)) {
            val focalPx = SkyViewMath.focalLengthPx(mvp(ManualView(90.0, 0.0), fovYDeg = fov), height)
            val turned = ManualView(90.0, 180.0).dragged(width / 2.0, 0.0, focalPx, height).azimuthDeg
            assertTrue("fov $fov: turned to $turned", abs(turned - 180.0) in 10.0..90.0)
        }
    }

    @Test
    fun takingOverFromAFrame_keepsWhereItLooks() {
        for (rotation in rotations) for (alt in listOf(-90.0, -80.0, -30.0, 0.0, 45.0, 85.0, 90.0)) for (az in listOf(20.0, 170.0, 290.0)) {
            val taken = ManualView.fromFrame(mvp(ManualView(alt, az), rotation))
            assertEquals(alt, taken.altitudeDeg, 1e-5)
            assertAngleDegEquals(az, taken.azimuthDeg, 1e-5)
        }
    }

    @Test
    fun takingOverFromATiltedPhone_levelsItAboutTheCentre() {
        val level = ManualView(40.0, 250.0).deviceOrientation(declinationDeg, 0).toMatrix3()
        val rolled = Quaternion.fromMatrix3(level * Matrix3.rotationZ(Math.toRadians(35.0)))
        val taken = ManualView.fromFrame(mvpFor(rolled, 0))
        assertEquals(40.0, taken.altitudeDeg, 1e-6)
        assertAngleDegEquals(250.0, taken.azimuthDeg, 1e-6)
    }

    @Test
    fun aPhoneFlatOnATable_facesWhereItsTopEdgePoints() {
        // The identity orientation: face up, top edge toward magnetic north, which is declination east of true north.
        val taken = ManualView.fromFrame(mvpFor(Quaternion.IDENTITY, 0))
        assertEquals(-90.0, taken.altitudeDeg, 1e-5)
        assertAngleDegEquals(declinationDeg, taken.azimuthDeg, 1e-5)
    }
}
