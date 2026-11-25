package com.weartak.plugin.hail

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HailPreferencesTest {
    private lateinit var preferences: HailPreferences

    @Before
    fun setUp() {
        val storage = RuntimeEnvironment.getApplication()
            .getSharedPreferences("hail-preferences-test", Context.MODE_PRIVATE)
        assertTrue(storage.edit().clear().commit())
        preferences = HailPreferences(storage)
    }

    @Test
    fun freshPreferencesAreUnsetAndCanBeConfigured() {
        assertEquals(HailPreferences.Settings(null, null), preferences.settings())
        assertTrue(preferences.setEnabled(true))
        assertTrue(preferences.setCombatId(42))
        assertEquals(HailPreferences.Settings(true, 42), preferences.settings())
    }

    @Test
    fun generatedCombatIdMatchesLegacyAndRemainsStable() {
        assertEquals(1999408223, preferences.getOrCreateCombatId("  WEAROS_123  "))
        assertEquals(1999408223, preferences.getOrCreateCombatId("another-uid"))
    }

    @Test
    fun savedCombatIdWinsOverGeneratedId() {
        assertTrue(preferences.setCombatId(0))
        assertEquals(0, preferences.getOrCreateCombatId("wearos_123"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingUidDoesNotGenerateCombatId() {
        preferences.getOrCreateCombatId("   ")
    }

}
