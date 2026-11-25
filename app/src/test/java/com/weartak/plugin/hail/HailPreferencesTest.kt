package com.weartak.plugin.hail

import android.content.Context
import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun importIsIdempotentAndDoesNotOverwriteLaterChanges() {
        val extras = migration(enabled = false, combatId = "-5")
        assertEquals(HailPreferences.MigrationResult.IMPORTED, preferences.importMigration(extras))
        assertEquals(HailPreferences.Settings(false, -5), preferences.settings())
        assertTrue(preferences.setEnabled(true))
        assertEquals(HailPreferences.MigrationResult.ALREADY_IMPORTED, preferences.importMigration(extras))
        assertEquals(HailPreferences.Settings(true, -5), preferences.settings())
    }

    @Test
    fun localSettingPreventsWholeImport() {
        assertTrue(preferences.setCombatId(42))
        assertEquals(
            HailPreferences.MigrationResult.LOCAL_SETTINGS_EXIST,
            preferences.importMigration(migration(enabled = true, combatId = "10")),
        )
        assertEquals(HailPreferences.Settings(null, 42), preferences.settings())
    }

    @Test
    fun malformedMigrationDoesNotWritePartialSettings() {
        val extras = migration(enabled = true, combatId = "2147483648")
        assertEquals(HailPreferences.MigrationResult.INVALID, preferences.importMigration(extras))
        assertEquals(HailPreferences.Settings(null, null), preferences.settings())
        extras.putString(HailPreferences.KEY_MIGRATION_COMBAT_ID, "1")
        extras.putString(HailPreferences.KEY_MIGRATION_ENABLED, "true")
        assertEquals(HailPreferences.MigrationResult.INVALID, preferences.importMigration(extras))
        assertEquals(HailPreferences.Settings(null, null), preferences.settings())
    }

    @Test
    fun missingCombatIdRemainsUnset() {
        assertEquals(HailPreferences.MigrationResult.IMPORTED, preferences.importMigration(migration(true)))
        assertNull(preferences.settings().combatId)
    }

    @Test
    fun generatedCombatIdMatchesLegacyAndRemainsStable() {
        assertEquals(1999408223, preferences.getOrCreateCombatId("  WEAROS_123  "))
        assertEquals(1999408223, preferences.getOrCreateCombatId("another-uid"))
    }

    @Test
    fun migratedCombatIdWinsOverGeneratedId() {
        assertEquals(HailPreferences.MigrationResult.IMPORTED, preferences.importMigration(migration(true, "0")))
        assertEquals(0, preferences.getOrCreateCombatId("wearos_123"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingUidDoesNotGenerateCombatId() {
        preferences.getOrCreateCombatId("   ")
    }

    private fun migration(enabled: Boolean, combatId: String? = null) = Bundle().apply {
        putInt(HailPreferences.KEY_MIGRATION_VERSION, 1)
        putString(HailPreferences.KEY_MIGRATION_ID, "384f2428-b469-4db4-b0c6-8936dc5139bd")
        putBoolean(HailPreferences.KEY_MIGRATION_ENABLED, enabled)
        if (combatId != null) putString(HailPreferences.KEY_MIGRATION_COMBAT_ID, combatId)
    }
}
