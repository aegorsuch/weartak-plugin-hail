package com.weartak.plugin.hail

import org.junit.Assert.assertTrue
import org.junit.Test

class HailDetailFactoryTest {
    @Test
    fun mapsValuesToLegacyHailDetail() {
        val detail = HailDetailFactory.create(
            combatId = 42,
            callsign = "TEST",
            heartRateBpm = 72,
            skinTemperatureF = 98.9f,
            weightKg = 80,
            ageYears = 35,
            activeManualEmergency = true,
        ).toString()

        assertTrue(detail.contains("combatId=42, callsign='TEST', heartRate=72"))
        assertTrue(detail.contains("skinTemp=98"))
        assertTrue(detail.contains("age=35, medevent=true"))
        assertTrue(detail.contains("weight=80"))
    }

    @Test
    fun usesLegacyDefaultsForMissingVitals() {
        val detail = HailDetailFactory.create(1, "TEST", null, null, null, null, false).toString()

        assertTrue(detail.contains("heartRate=0"))
        assertTrue(detail.contains("skinTemp=0"))
        assertTrue(detail.contains("age=-1, medevent=false"))
        assertTrue(detail.contains("weight=-1"))
    }
}
