package com.weartak.plugin.hail

import android.content.Context
import android.content.SharedPreferences
import com.rain.hail.sdk.licensing.ILicenseServiceCallbacks
import com.rain.hail.sdk.licensing.IPairingCodeCallbacks
import com.rain.hail.sdk.licensing.LicensingManager

internal interface HailLicenseSdk {
    fun initialize(context: Context, deviceUid: String)
    fun isChecked(): Boolean
    fun isLicensed(): Boolean
    fun isSoftExpired(): Boolean
    fun isExpired(): Boolean
    fun isTokenValid(): Boolean
    fun checkLicense(onResult: (Boolean) -> Unit)
    fun fetchPairingCode(onResult: (Result<String>) -> Unit)
}

internal object RainHailLicenseSdk : HailLicenseSdk {
    override fun initialize(context: Context, deviceUid: String) {
        LicensingManager.initialize("com.rain.hail", context.applicationContext, deviceUid)
    }

    override fun isChecked() = LicensingManager.isLicenseChecked()
    override fun isLicensed() = LicensingManager.isLicensed()
    override fun isSoftExpired() = LicensingManager.isLicenseSoftExpired()
    override fun isExpired() = LicensingManager.isLicenseExpired()
    override fun isTokenValid() = LicensingManager.isTokenValid()

    override fun checkLicense(onResult: (Boolean) -> Unit) {
        LicensingManager.checkLicense(object : ILicenseServiceCallbacks {
            override fun onLicenseValid() = onResult(true)
            override fun onLicenseInvalid() = onResult(false)
        })
    }

    override fun fetchPairingCode(onResult: (Result<String>) -> Unit) {
        LicensingManager.fetchPairingCode(object : IPairingCodeCallbacks {
            override fun onPairingCodeSuccess(pairingCode: String) = onResult(Result.success(pairingCode))
            override fun onPairingCodeFailure(error: String) =
                onResult(Result.failure(IllegalStateException("Hail pairing request failed")))
        })
    }
}

internal class HailLicensing(
    private val context: Context,
    private val preferences: SharedPreferences,
    private val sdk: HailLicenseSdk = RainHailLicenseSdk,
) {
    enum class Initialization { READY, UID_UNAVAILABLE, IDENTITY_CONFLICT, WRITE_FAILED }
    enum class State { NOT_READY, NOT_CHECKED, CHECKING, VALID, SOFT_EXPIRED, EXPIRED, INVALID }

    private var initializedUid: String? = null
    private var checking = false
    private var lastCheckInvalid = false
    private var checkGeneration = 0L

    fun initialize(deviceUid: String?): Initialization = synchronized(lock) {
        if (deviceUid.isNullOrBlank()) return@synchronized Initialization.UID_UNAVAILABLE
        val savedUid = preferences.getString(KEY_LICENSE_UID, null)
        if ((savedUid != null && savedUid != deviceUid) ||
            (initializedUid != null && initializedUid != deviceUid)
        ) {
            return@synchronized Initialization.IDENTITY_CONFLICT
        }
        if (initializedUid == deviceUid) return@synchronized Initialization.READY
        if (!preferences.edit().putString(KEY_LICENSE_UID, deviceUid).commit()) {
            return@synchronized Initialization.WRITE_FAILED
        }
        sdk.initialize(context, deviceUid)
        initializedUid = deviceUid
        Initialization.READY
    }

    fun state(): State = synchronized(lock) {
        if (initializedUid == null) return@synchronized State.NOT_READY
        if (checking) return@synchronized State.CHECKING
        if (lastCheckInvalid) return@synchronized State.INVALID
        if (!sdk.isChecked()) return@synchronized State.NOT_CHECKED
        val licensed = sdk.isLicensed()
        when {
            licensed && sdk.isSoftExpired() -> State.SOFT_EXPIRED
            licensed -> State.VALID
            sdk.isTokenValid() && sdk.isExpired() -> State.EXPIRED
            else -> State.INVALID
        }
    }

    fun isInitializedFor(deviceUid: String): Boolean = synchronized(lock) {
        initializedUid != null && initializedUid == deviceUid
    }

    fun savedDeviceUid(): String? = synchronized(lock) {
        preferences.getString(KEY_LICENSE_UID, null)
    }

    fun checkLicense(onResult: (State) -> Unit) {
        val generation = synchronized(lock) {
            check(initializedUid != null) { "Hail licensing is not initialized" }
            check(!checking) { "Hail license check already in progress" }
            checking = true
            ++checkGeneration
        }
        try {
            sdk.checkLicense callback@ { valid ->
                val result = synchronized(lock) {
                    if (!checking || generation != checkGeneration) return@callback
                    checking = false
                    lastCheckInvalid = !valid
                    state()
                }
                onResult(result)
            }
        } catch (error: RuntimeException) {
            synchronized(lock) {
                if (generation == checkGeneration) {
                    checking = false
                    lastCheckInvalid = true
                }
            }
            throw error
        }
    }

    fun fetchPairingCode(onResult: (Result<String>) -> Unit) {
        check(synchronized(lock) { initializedUid != null }) { "Hail licensing is not initialized" }
        sdk.fetchPairingCode(onResult)
    }

    companion object {
        private const val KEY_LICENSE_UID = "license_device_uid"
        private val lock = Any()
    }
}
