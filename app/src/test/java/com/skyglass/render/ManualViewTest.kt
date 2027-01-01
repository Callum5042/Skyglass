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

    /** A phone held to show [view], then turned by [rollDeg] about its line of sight. */
    private fun rolled(view: ManualView, rollDeg: Double, rotation: Int): Matrix4 {
        val screen = SkyViewMath.deviceToScreen(rotation)
        val level = view.deviceOrientation(declinationDeg, rotation).toMatrix3() * screen.transpose()
        return mvpFor(Quaternion.fromMatrix3(level * Matrix3.rotationZ(Math.toRadians(rollDeg)) * screen), rotation)
    }

    private val rolls = listOf(-179.0, -140.0, -90.0, -35.0, 0.0, 15.0, 60.0, 91.0, 140.0, 180.0)

    @Test
    fun takingOverFromAnyPhone_keepsTheCentreWhereItWas() {
        for (rotation in rotations) for (alt in listOf(-84.0, -60.0, -44.0, 10.0, 46.0, 74.9, 75.1, 84.0)) for (roll in rolls) {
            val point = project(mvp(ManualView.fromFrame(rolled(ManualView(alt, 200.0), roll, rotation)), rotation), enu(alt, 200.0))
            assertEquals("rotation $rotation alt $alt roll $roll", width / 2.0, point.x, 0.01)
            assertEquals("rotation $rotation alt $alt roll $roll", height / 2.0, point.y, 0.01)
        }
    }

    @Test
    fun takingOverNearTheZenithOrNadir_leavesTheWholePictureAlmostStill() {
        for (rotation in rotations) for (alt in listOf(-90.0, -86.0, -76.0, 76.0, 84.9, 85.1, 88.0, 89.9)) for (roll in rolls) {
            val before = rolled(ManualView(alt, 200.0), roll, rotation)
            val after = mvp(ManualView.fromFrame(before), rotation)
            for (direction in listOf(enu(alt, 200.0), enu(if (alt > 0) 74.0 else -74.0, 200.0), enu(if (alt > 0) 76.0 else -76.0, 110.0))) {
                val from = project(before, direction)
                val to = project(after, direction)
                assertEquals("rotation $rotation alt $alt roll $roll", 0.0, kotlin.math.hypot(to.x - from.x, to.y - from.y), 0.12 * height / 2)
            }
        }
    }

    /** How much of "up the screen" is toward the zenith: positive the right way up, negative upside down. */
    private fun uprightness(mvp: Matrix4) = mvp[1, 2]

    @Test
    fun takingOverFromAPhoneOnItsSide_putsTheSkyTheRightWayUp() {
        for (rotation in rotations) for (alt in listOf(46.0, 55.0, 60.0, -46.0, -60.0)) for (roll in listOf(80.0, 95.0, 120.0, -95.0, -120.0)) {
            val taken = mvp(ManualView.fromFrame(rolled(ManualView(alt, 200.0), roll, rotation)), rotation)
            assertTrue("rotation $rotation alt $alt roll $roll", uprightness(taken) > 0)
        }
    }

    @Test
    fun takingOverFromAPhoneTippedBackPastTheZenith_leavesThePictureAsItIs() {
        for (rotation in rotations) for (alt in listOf(100.0, 115.0, 130.0)) {
            val before = mvp(ManualView(alt, 20.0), rotation)
            val after = mvp(ManualView.fromFrame(before), rotation)
            for (direction in listOf(enu(alt, 20.0), enu(alt - 10, 20.0), enu(180 - alt, 205.0))) {
                assertEquals(project(before, direction).x, project(after, direction).x, 0.01)
                assertEquals(project(before, direction).y, project(after, direction).y, 0.01)
            }
        }
    }

    @Test
    fun theSkyFollowsTheFinger_inATiltedView_andPastTheZenith() {
        for (alt in listOf(62.0, -62.0, 115.0, -115.0)) for (roll in listOf(-80.0, 25.0)) {
            val view = ManualView(alt, 120.0, rollDeg = roll)
            val centre = enu(alt, 120.0)
            val focalPx = SkyViewMath.focalLengthPx(mvp(view), height)
            for ((dx, dy) in listOf(8.0 to 0.0, 0.0 to 8.0, -6.0 to 5.0)) {
                val moved = project(mvp(view.dragged(dx, dy, focalPx, height)), centre)
                assertEquals("alt $alt roll $roll dx", dx, moved.x - width / 2.0, 0.2)
                assertEquals("alt $alt roll $roll dy", dy, moved.y - height / 2.0, 0.2)
            }
        }
    }

    @Test
    fun draggingDownFromTheZenith_levelsTheView_andGoingBackDoesNotTiltItAgain() {
        var view = ManualView(85.0, 120.0, rollDeg = 30.0)
        var lastRoll = view.rollDeg
        while (view.altitudeDeg > 40.0) {
            view = view.dragged(0.0, -10.0, 2000.0, height)
            assertTrue("fades without a jump", view.rollDeg in 0.0..lastRoll && lastRoll - view.rollDeg < 1.0)
            lastRoll = view.rollDeg
        }
        assertEquals(0.0, view.rollDeg, 0.0)
        repeat(200) { view = view.dragged(0.0, 10.0, 2000.0, height) }
        assertEquals(90.0, view.altitudeDeg, 0.0)
        assertEquals(0.0, view.rollDeg, 0.0)
    }
}
