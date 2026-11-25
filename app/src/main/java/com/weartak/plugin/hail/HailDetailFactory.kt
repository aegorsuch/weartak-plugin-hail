package com.weartak.plugin.hail

import com.rain.hail.sdk.HailDetail

internal object HailDetailFactory {
    fun create(
        combatId: Int,
        callsign: String,
        heartRateBpm: Int?,
        skinTemperatureF: Float?,
        weightKg: Int?,
        ageYears: Int?,
        activeManualEmergency: Boolean,
    ): HailDetail = HailDetail(combatId, callsign).apply {
        setHeartRate(heartRateBpm?.toShort() ?: 0)
        setSkinTemp(skinTemperatureF?.toInt()?.toShort() ?: 0)
        setWeight(weightKg?.toShort() ?: -1)
        setAge(ageYears?.toByte() ?: -1)
        setMedevent(activeManualEmergency)
    }
}
