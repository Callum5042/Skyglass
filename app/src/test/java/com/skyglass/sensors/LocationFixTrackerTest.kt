package com.skyglass.sensors

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationFixTrackerTest {
    private val fixes = LocationFixTracker()
    private val hour = 3_600_000_000_000L

    @Test fun cachedAndLiveUpdatesCannotMoveBackwards() {
        assertTrue(fixes.accept(500))
        assertTrue(fixes.accept(800))
        assertFalse(fixes.accept(700))
        assertFalse(fixes.accept(800))
        assertFalse(fixes.isStale(hour + 750))
        assertTrue(fixes.accept(900))
    }

    @Test fun warnsAtOneHourUntilAFreshFixArrives() {
        assertFalse(fixes.isStale(hour))
        assertTrue(fixes.accept(100))
        assertFalse(fixes.isStale(hour + 99))
        assertTrue(fixes.isStale(hour + 100))
        assertTrue(fixes.accept(hour + 101))
        assertFalse(fixes.isStale(hour + 102))
    }
}
