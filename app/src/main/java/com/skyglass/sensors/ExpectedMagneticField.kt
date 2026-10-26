package com.skyglass.sensors

import android.hardware.GeomagneticField

/**
 * The Earth's magnetic field at a place and time, from the World Magnetic Model.
 *
 * @property declinationDeg angle between magnetic and true north, positive when magnetic north is east of true north
 * @property inclinationDeg dip of the field below the horizontal, positive downward (the northern hemisphere)
 * @property strengthMicroTesla total field strength
 */
data class ExpectedMagneticField(
    val declinationDeg: Double,
    val inclinationDeg: Double,
    val strengthMicroTesla: Double,
) {
    companion object {
        fun at(latitudeDeg: Double, longitudeDeg: Double, altitudeMeters: Double, timeMillis: Long): ExpectedMagneticField {
            val field = GeomagneticField(latitudeDeg.toFloat(), longitudeDeg.toFloat(), altitudeMeters.toFloat(), timeMillis)
            return ExpectedMagneticField(
                declinationDeg = field.declination.toDouble(),
                inclinationDeg = field.inclination.toDouble(),
                strengthMicroTesla = field.fieldStrength / 1000.0, // nanotesla
            )
        }
    }
}
