package com.skyglass.render

import com.skyglass.astro.Coordinates
import com.skyglass.astro.Horizontal
import com.skyglass.math.Matrix3
import com.skyglass.math.Matrix4
import com.skyglass.math.Quaternion
import com.skyglass.math.Vector3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where the view looks while the user drags the sky instead of pointing the phone. Wherever the horizon
 * can be in sight it is level, so an altitude and an azimuth are enough; a view taken over from a phone
 * looking steeply up or down keeps its tilt ([rollDeg]) until it is dragged away from there. It stands in
 * for the sensor's orientation ([deviceOrientation]), so everything after that is the same in both modes.
 *
 * @property altitudeDeg of the centre of the view, -90..90, or beyond for a view tipped over backwards
 *   past the zenith (or forwards past the nadir), with the sky behind the user upside down
 * @property azimuthDeg the way the user faces, from true north through east, [0, 360): the azimuth of the
 *   centre of the view, or its opposite past the zenith or nadir
 * @property rollDeg how far the screen is turned anticlockwise about its centre from level
 * @property smoothingSeconds the orientation filter's time constant while the view moves here
 */
data class ManualView(
    val altitudeDeg: Double,
    val azimuthDeg: Double,
    val smoothingSeconds: Double = DRAG_SMOOTHING_SECONDS,
    val rollDeg: Double = 0.0,
) {

    /**
     * The view after a finger moved by ([dxPx], [dyPx]), y down: the sky goes with the finger, so
     * dragging right turns the view left and dragging down tilts it up. Exact at the centre of the view.
     *
     * A degree of azimuth covers less sky higher up, so the turn is divided by cos(altitude), but only
     * down to a limit, or a small drag near the zenith would spin the view. The limit shrinks as the
     * view narrows, because the zenith then has to be that much nearer to be on screen.
     *
     * The tilt fades as the view comes down from the zenith (or up from the nadir) and never grows back.
     */
    fun dragged(dxPx: Double, dyPx: Double, focalPx: Double, heightPx: Int): ManualView {
        val minCosAltitude = MIN_COS_ALTITUDE_PER_HALF_VIEW * min(1.0, heightPx / 2.0 / focalPx)
        // The finger's step along and across the level view that this one is turned from.
        val roll = Math.toRadians(rollDeg)
        val acrossPx = dxPx * cos(roll) + dyPx * sin(roll)
        val downPx = dyPx * cos(roll) - dxPx * sin(roll)
        // Past the zenith or nadir the sky turns the other way for the same azimuth.
        val cosAltitude = cos(Math.toRadians(altitudeDeg))
        val turn = Math.toDegrees(acrossPx / focalPx) / max(abs(cosAltitude), minCosAltitude) * if (cosAltitude < 0) -1 else 1
        // Only a view already tipped over past the zenith or nadir may stay there.
        val limitDeg = if (abs(altitudeDeg) > 90.0) 180.0 - LEVEL_ALTITUDE_DEG else 90.0
        val newAltitudeDeg = (altitudeDeg + Math.toDegrees(downPx / focalPx)).coerceIn(-limitDeg, limitDeg)
        val tiltBefore = tiltKept(altitudeDeg)
        return ManualView(
            altitudeDeg = newAltitudeDeg,
            azimuthDeg = normalizeDeg(azimuthDeg - turn),
            rollDeg = if (tiltBefore == 0.0) 0.0 else rollDeg * min(1.0, tiltKept(newAltitudeDeg) / tiltBefore),
        )
    }

    /** What the rotation vector sensor would report (device → *magnetic* ENU) for a phone held to show this view. */
    fun deviceOrientation(declinationDeg: Double, displayRotation: Int): Quaternion {
        val azimuth = Math.toRadians(azimuthDeg)
        val forward = Coordinates.horizontalToEnu(Horizontal(Math.toRadians(altitudeDeg), azimuth))
        val right = levelRight(azimuth) // defined at the zenith too, unlike forward × up
        val screenToTrueEnu = Matrix3.fromColumns(right, right cross forward, -forward) * Matrix3.rotationZ(Math.toRadians(rollDeg))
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

        /**
         * The tilt of a view taken over is kept whole above the second altitude (up or down), not at all
         * below the first, where the horizon comes into sight, and in proportion between.
         */
        private const val LEVEL_ALTITUDE_DEG = 45.0
        private const val TILTED_ALTITUDE_DEG = 75.0

        /** Beyond this altitude (up or down) the centre's azimuth says little about which way the user faces. */
        private const val STEEP_ALTITUDE_DEG = 85.0

        /** Well clear of 90°, so that a phone held on its side is levelled the right way up. */
        private const val TIPPED_OVER_ROLL_DEG = 135.0

        /** How far, as a fraction of half the view's height, the centre may move to make a steep view level. */
        private const val MAX_LEVELLING_SHIFT = 0.1

        /** 1 near the zenith and nadir, where a tilt is kept, falling to 0 toward the horizon. */
        private fun tiltKept(altitudeDeg: Double): Double {
            val steepnessDeg = 90.0 - abs(abs(altitudeDeg) - 90.0)
            return ((steepnessDeg - LEVEL_ALTITUDE_DEG) / (TILTED_ALTITUDE_DEG - LEVEL_ALTITUDE_DEG)).coerceIn(0.0, 1.0)
        }

        private fun levelRight(azimuthRad: Double) = Vector3(cos(azimuthRad), -sin(azimuthRad), 0.0)

        /**
         * The view looking the same way as the frame drawn with [horizonMvp] (`SkyRenderInputs.lastHorizonMvp`).
         * Its centre stays put, and it is level except near the zenith and nadir. There, making it level
         * would spin the sky about the centre, or else move the centre by tens of degrees, so the tilt is kept.
         */
        fun fromFrame(horizonMvp: Matrix4): ManualView {
            // Clip w is the depth along the view axis and clip y grows up the screen, so their rows are
            // the view's forward direction and (scaled) its up direction in true ENU.
            val forward = Vector3(horizonMvp[3, 0], horizonMvp[3, 1], horizonMvp[3, 2]).normalized()
            val horizontal = Coordinates.enuToHorizontal(forward)
            val altitudeDeg = Math.toDegrees(horizontal.altRad)
            val screenRight = Vector3(horizonMvp[0, 0], horizonMvp[0, 1], horizonMvp[0, 2]).normalized()

            // At the zenith or nadir (a phone lying on a table) the centre's azimuth is arbitrary, and the
            // sides of the screen say which way the user faces, if that moves the centre by next to nothing.
            if (abs(altitudeDeg) > STEEP_ALTITUDE_DEG) {
                val facing = atan2(-screenRight.y, screenRight.x)
                val halfView = 1.0 / Vector3(horizonMvp[1, 0], horizonMvp[1, 1], horizonMvp[1, 2]).length()
                if (abs(forward dot levelRight(facing)) <= MAX_LEVELLING_SHIFT * halfView) {
                    val ahead = forward.x * sin(facing) + forward.y * cos(facing)
                    return ManualView(Math.toDegrees(atan2(forward.z, ahead)), normalizeDeg(Math.toDegrees(facing)))
                }
            }

            val right = levelRight(horizontal.azRad)
            val rollDeg = Math.toDegrees(atan2(screenRight dot (right cross forward), screenRight dot right))
            val azimuthDeg = Math.toDegrees(horizontal.azRad)
            val kept = tiltKept(altitudeDeg)
            // Nearly upside down is a phone tipped over past the zenith or nadir, not one turned on its side.
            if (abs(rollDeg) > TIPPED_OVER_ROLL_DEG && kept > 0.0) {
                return ManualView(
                    altitudeDeg = (if (altitudeDeg > 0) 180.0 else -180.0) - altitudeDeg,
                    azimuthDeg = normalizeDeg(azimuthDeg + 180.0),
                    rollDeg = (rollDeg - if (rollDeg > 0) 180.0 else -180.0) * kept,
                )
            }
            return ManualView(altitudeDeg, azimuthDeg, rollDeg = rollDeg * kept)
        }

        private fun normalizeDeg(deg: Double): Double = Math.toDegrees(Coordinates.normalizeRadians(Math.toRadians(deg)))
    }
}
