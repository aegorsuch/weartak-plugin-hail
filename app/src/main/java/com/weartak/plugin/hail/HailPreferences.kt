package com.weartak.plugin.hail

import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import java.io.IOException
import java.util.UUID

class HailPreferences(private val preferences: SharedPreferences) {
    data class Settings(val enabled: Boolean?, val combatId: Int?)

    enum class MigrationResult {
        IMPORTED,
        ALREADY_IMPORTED,
        LOCAL_SETTINGS_EXIST,
        INVALID,
        WRITE_FAILED,
    }

    fun settings(): Settings = synchronized(lock) {
        Settings(
            enabled = if (preferences.contains(KEY_ENABLED)) preferences.getBoolean(KEY_ENABLED, false) else null,
            combatId = if (preferences.contains(KEY_COMBAT_ID)) preferences.getInt(KEY_COMBAT_ID, 0) else null,
        )
    }

    fun setEnabled(enabled: Boolean): Boolean = synchronized(lock) {
        val previous = if (preferences.contains(KEY_ENABLED)) preferences.getBoolean(KEY_ENABLED, false) else null
        if (preferences.edit().putBoolean(KEY_ENABLED, enabled).commit()) return@synchronized true
        val rollback = preferences.edit()
        if (previous == null) rollback.remove(KEY_ENABLED) else rollback.putBoolean(KEY_ENABLED, previous)
        if (!rollback.commit()) Log.e(TAG, "Could not restore Hail setting after storage failure")
        false
    }

    fun setCombatId(combatId: Int): Boolean = synchronized(lock) {
        val previous = if (preferences.contains(KEY_COMBAT_ID)) preferences.getInt(KEY_COMBAT_ID, 0) else null
        if (preferences.edit().putInt(KEY_COMBAT_ID, combatId).commit()) return@synchronized true
        val rollback = preferences.edit()
        if (previous == null) rollback.remove(KEY_COMBAT_ID) else rollback.putInt(KEY_COMBAT_ID, previous)
        if (!rollback.commit()) Log.e(TAG, "Could not restore Hail combat ID after storage failure")
        false
    }

    fun getOrCreateCombatId(deviceUid: String): Int = synchronized(lock) {
        if (preferences.contains(KEY_COMBAT_ID)) {
            return@synchronized preferences.getInt(KEY_COMBAT_ID, 0)
        }
        val normalized = deviceUid.trim().lowercase()
        require(normalized.isNotEmpty()) { "Device UID is required" }
        val uuid = UUID.nameUUIDFromBytes(normalized.toByteArray(Charsets.UTF_8))
        val generated = ((uuid.mostSignificantBits xor uuid.leastSignificantBits) and 0x7fff_ffffL).toInt()
            .let { if (it == 0) 1 else it }
        if (!preferences.edit().putInt(KEY_COMBAT_ID, generated).commit()) {
            if (!preferences.edit().remove(KEY_COMBAT_ID).commit()) {
                Log.e(TAG, "Could not restore Hail combat ID after storage failure")
            }
            throw IOException("Failed to persist Hail combat ID")
        }
        generated
    }

    // Caller must verify the host before importing initialization extras.
    fun importMigration(extras: Bundle): MigrationResult = synchronized(lock) {
        if (extras.get(KEY_MIGRATION_VERSION) != 1) return@synchronized MigrationResult.INVALID
        val id = extras.get(KEY_MIGRATION_ID) as? String ?: return@synchronized MigrationResult.INVALID
        try {
            UUID.fromString(id)
        } catch (_: IllegalArgumentException) {
            return@synchronized MigrationResult.INVALID
        }
        val enabled = extras.get(KEY_MIGRATION_ENABLED) as? Boolean
            ?: return@synchronized MigrationResult.INVALID
        val combatId = if (extras.containsKey(KEY_MIGRATION_COMBAT_ID)) {
            val value = extras.get(KEY_MIGRATION_COMBAT_ID) as? String
                ?: return@synchronized MigrationResult.INVALID
            value.toIntOrNull() ?: return@synchronized MigrationResult.INVALID
        } else {
            null
        }

        val previousMigrationId = preferences.getString(KEY_IMPORTED_MIGRATION_ID, null)
        if (previousMigrationId == id) {
            return@synchronized MigrationResult.ALREADY_IMPORTED
        }
        if (preferences.contains(KEY_ENABLED) || preferences.contains(KEY_COMBAT_ID)) {
            return@synchronized MigrationResult.LOCAL_SETTINGS_EXIST
        }
        val editor = preferences.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_IMPORTED_MIGRATION_ID, id)
        if (combatId != null) editor.putInt(KEY_COMBAT_ID, combatId)
        if (editor.commit()) return@synchronized MigrationResult.IMPORTED
        val rollback = preferences.edit().remove(KEY_ENABLED).remove(KEY_COMBAT_ID)
        if (previousMigrationId == null) rollback.remove(KEY_IMPORTED_MIGRATION_ID)
        else rollback.putString(KEY_IMPORTED_MIGRATION_ID, previousMigrationId)
        if (!rollback.commit()) Log.e(TAG, "Could not restore Hail settings after migration failure")
        MigrationResult.WRITE_FAILED
    }

    companion object {
        const val KEY_MIGRATION_VERSION = "com.weartak.plugin.hail.migration.version"
        const val KEY_MIGRATION_ID = "com.weartak.plugin.hail.migration.id"
        const val KEY_MIGRATION_ENABLED = "com.weartak.plugin.hail.migration.enabled"
        const val KEY_MIGRATION_COMBAT_ID = "com.weartak.plugin.hail.migration.combatId"

        private const val KEY_ENABLED = "enable_hail"
        private const val KEY_COMBAT_ID = "combat_id"
        private const val KEY_IMPORTED_MIGRATION_ID = "imported_migration_id"
        private const val TAG = "HailPreferences"
        private val lock = Any()
    }
}
