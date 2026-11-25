package com.weartak.plugin.hail

import android.content.SharedPreferences
import android.util.Log
import java.io.IOException
import java.util.UUID

class HailPreferences(private val preferences: SharedPreferences) {
    data class Settings(val enabled: Boolean?, val combatId: Int?)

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

    companion object {
        private const val KEY_ENABLED = "enable_hail"
        private const val KEY_COMBAT_ID = "combat_id"
        private const val TAG = "HailPreferences"
        private val lock = Any()
    }
}
