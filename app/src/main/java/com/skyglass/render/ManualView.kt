package com.skyglass.render

import com.skyglass.astro.Coordinates
import com.skyglass.astro.Horizontal
import com.skyglass.math.Matrix3
import com.skyglass.math.Matrix4
import com.skyglass.math.Quaternion
import com.skyglass.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where the view looks while the user drags the sky instead of pointing the phone. The horizon is
 * always level, so an altitude and an azimuth are enough. It stands in for the sensor's orientation
 * ([deviceOrientation]), so everything after that is the same in both modes.
 *
 * @property altitudeDeg of the centre of the view, -90..90
 * @property azimuthDeg of the centre of the view, from true north through east, [0, 360)
 * @property smoothingSeconds the orientation filter's time constant while the view moves here
 */
data class ManualView(val altitudeDeg: Double, val azimuthDeg: Double, val smoothingSeconds: Double = DRAG_SMOOTHING_SECONDS) {

    /**
     * The view after a finger moved by ([dxPx], [dyPx]), y down: the sky goes with the finger, so
     * dragging right turns the view left and dragging down tilts it up. Exact at the centre of the view.
     *
     * A degree of azimuth covers less sky higher up, so the turn is divided by cos(altitude), but only
     * down to a limit, or a small drag near the zenith would spin the view. The limit shrinks as the
     * view narrows, because the zenith then has to be that much nearer to be on screen.
     */
    fun dragged(dxPx: Double, dyPx: Double, focalPx: Double, heightPx: Int): ManualView {
        val minCosAltitude = MIN_COS_ALTITUDE_PER_HALF_VIEW * min(1.0, heightPx / 2.0 / focalPx)
        val turn = Math.toDegrees(dxPx / focalPx) / max(cos(Math.toRadians(altitudeDeg)), minCosAltitude)
        return ManualView(
            altitudeDeg = (altitudeDeg + Math.toDegrees(dyPx / focalPx)).coerceIn(-90.0, 90.0),
            azimuthDeg = normalizeDeg(azimuthDeg - turn),
        )
    }

    /** What the rotation vector sensor would report (device → *magnetic* ENU) for a phone held to show this view. */
    fun deviceOrientation(declinationDeg: Double, displayRotation: Int): Quaternion {
        val azimuth = Math.toRadians(azimuthDeg)
        val forward = Coordinates.horizontalToEnu(Horizontal(Math.toRadians(altitudeDeg), azimuth))
        val right = Vector3(cos(azimuth), -sin(azimuth), 0.0) // defined at the zenith too, unlike forward × up
        val screenToTrueEnu = Matrix3.fromColumns(right, right cross forward, -forward)
        val trueToMagneticEnu = Coordinates.magneticToTrueEnu(Math.toRadians(declinationDeg)).transpose()
        return Quaternion.fromMatrix3(trueToMagneticEnu * screenToTrueEnu * SkyViewMath.deviceToScreen(displayRotation))
    }

    companion object {
        /** Short, so the sky stays under the finger, but enough to level a tilted view smoothly when a drag takes over. */
        const val DRAG_SMOOTHING_SECONDS = 0.04

        /** Turning to a search result: slow enough to see which way the view went. */
        const val TURN_SMOOTHING_SECONDS = 0.25

        /** Where the view starts on a phone that cannot tell where it points: south, with the horizon in sight. */
        val WITHOUT_SENSOR = ManualView(altitudeDeg = 25.0, azimuthDeg = 180.0)

        private const val MIN_COS_ALTITUDE_PER_HALF_VIEW = 0.6

        /** Beyond this altitude (up or down) the top of the screen says better than its centre which way the view faces. */
        private const val STEEP_ALTITUDE_DEG = 75.0

        /** The level view looking the same way as the frame drawn with [horizonMvp] (`SkyRenderInputs.lastHorizonMvp`). */
        fun fromFrame(horizonMvp: Matrix4): ManualView {
            // Clip w is the depth along the view axis and clip y grows up the screen, so their rows are
            // the view's forward direction and (scaled) its up direction in true ENU.
            val forward = Vector3(horizonMvp[3, 0], horizonMvp[3, 1], horizonMvp[3, 2]).normalized()
            val horizontal = Coordinates.enuToHorizontal(forward)
            val altitudeDeg = Math.toDegrees(horizontal.altRad)
            if (abs(altitudeDeg) <= STEEP_ALTITUDE_DEG) return ManualView(altitudeDeg, Math.toDegrees(horizontal.azRad))
            // Near the zenith or nadir (a phone lying on a table) the centre's azimuth is arbitrary.
            // Looking down, the top of the screen is toward the azimuth faced; looking up, away from it.
            val up = Vector3(horizonMvp[1, 0], horizonMvp[1, 1], horizonMvp[1, 2]).normalized()
            val facing = Coordinates.enuToHorizontal(if (altitudeDeg > 0) -up else up)
            return ManualView(altitudeDeg, Math.toDegrees(facing.azRad))
        }

        private fun normalizeDeg(deg: Double): Double = Math.toDegrees(Coordinates.normalizeRadians(Math.toRadians(deg)))
    }
}
