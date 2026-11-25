package com.weartak.plugin.hail

import android.os.Bundle
import android.util.Log
import com.weartak.plugin.sdk.pli.v1.PliDetailContractV1
import com.weartak.plugin.sdk.pli.v1.PliDetailV1
import com.weartak.plugin.sdk.pli.v1.PliSnapshotV1

internal class HailPliProvider(
    private val preferences: HailPreferences,
    private val licensing: HailLicensing,
    private val encode: (Int, PliSnapshotV1) -> String = { combatId, snapshot ->
        HailDetailFactory.create(
            combatId = combatId,
            callsign = snapshot.callsign,
            heartRateBpm = snapshot.heartRateBpm,
            skinTemperatureF = snapshot.skinTemperatureF,
            weightKg = snapshot.weightKg,
            ageYears = snapshot.ageYears,
            activeManualEmergency = snapshot.activeManualEmergency,
        ).toCotDetailBody()
    },
) {
    fun buildDetails(input: Bundle?): Bundle {
        val snapshot = input?.let(PliSnapshotV1::fromBundle)
        if (snapshot == null || snapshot.deviceUid.isBlank()) {
            Log.w(TAG, "Invalid PLI snapshot")
            return PliDetailContractV1.providerResult(PliDetailContractV1.ERROR)
        }

        val settings = preferences.settings()
        val enabled = snapshot.managedHailEnabled ?: (settings.enabled ?: false)
        if (!enabled) return PliDetailContractV1.providerResult(PliDetailContractV1.DISABLED)
        if (!licensing.isInitializedFor(snapshot.deviceUid)) {
            Log.w(TAG, "Hail license identity is not ready for this device")
            return PliDetailContractV1.providerResult(PliDetailContractV1.ERROR)
        }
        when (licensing.state()) {
            HailLicensing.State.VALID, HailLicensing.State.SOFT_EXPIRED -> Unit
            else -> return PliDetailContractV1.providerResult(PliDetailContractV1.UNLICENSED)
        }
        val combatId = settings.combatId
        if (combatId == null) {
            Log.w(TAG, "Hail combat ID is not ready")
            return PliDetailContractV1.providerResult(PliDetailContractV1.ERROR)
        }
        val body = try {
            encode(combatId, snapshot)
        } catch (_: RuntimeException) {
            Log.e(TAG, "Hail detail encoding failed")
            return PliDetailContractV1.providerResult(PliDetailContractV1.ERROR)
        }
        if (body.isBlank()) {
            Log.e(TAG, "Hail SDK returned an empty detail")
            return PliDetailContractV1.providerResult(PliDetailContractV1.ERROR)
        }
        if (snapshot.managedHailEnabled != true && preferences.settings().enabled != true) {
            return PliDetailContractV1.providerResult(PliDetailContractV1.DISABLED)
        }
        when (licensing.state()) {
            HailLicensing.State.VALID, HailLicensing.State.SOFT_EXPIRED -> Unit
            else -> return PliDetailContractV1.providerResult(PliDetailContractV1.UNLICENSED)
        }
        return PliDetailContractV1.providerResult(
            PliDetailContractV1.OK,
            listOf(PliDetailV1("__hail", mapOf("version" to "1"), body)),
        )
    }

    companion object {
        private const val TAG = "HailPliProvider"
    }
}
