package com.skyglass.sensors

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Confirms the conventions that Coordinates.magneticToTrueEnu and MagneticInterference rely on:
 * GeomagneticField reports east declination as positive and a downward dip as positive, and its
 * strength converts to microtesla.
 */
@RunWith(AndroidJUnit4::class)
class ExpectedMagneticFieldTest {

    private val time = Instant.parse("2026-01-01T00:00:00Z").toEpochMilli()

    @Test
    fun seattle_hasStrongEastDeclination() {
        val d = ExpectedMagneticField.at(47.61, -122.33, 0.0, time).declinationDeg
        assertTrue("Seattle declination $d°", d in 12.0..18.0)
    }

    @Test
    fun capeTown_hasStrongWestDeclination() {
        val d = ExpectedMagneticField.at(-33.92, 18.42, 0.0, time).declinationDeg
        assertTrue("Cape Town declination $d°", d in -30.0..-22.0)
    }

    @Test
    fun seattle_dipsDownward_atAbout53MicroTesla() {
        val field = ExpectedMagneticField.at(47.61, -122.33, 0.0, time)
        assertTrue("Seattle inclination ${field.inclinationDeg}°", field.inclinationDeg in 64.0..72.0)
        assertTrue("Seattle strength ${field.strengthMicroTesla} µT", field.strengthMicroTesla in 49.0..57.0)
    }

    @Test
    fun capeTown_dipsUpward_atAbout25MicroTesla() {
        val field = ExpectedMagneticField.at(-33.92, 18.42, 0.0, time)
        assertTrue("Cape Town inclination ${field.inclinationDeg}°", field.inclinationDeg in -70.0..-60.0)
        assertTrue("Cape Town strength ${field.strengthMicroTesla} µT", field.strengthMicroTesla in 22.0..29.0)
    }
}
