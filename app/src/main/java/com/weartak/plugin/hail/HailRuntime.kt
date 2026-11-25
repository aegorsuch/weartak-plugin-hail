package com.weartak.plugin.hail

import android.content.Context
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.RemoteException
import android.provider.Settings
import android.util.Log
import com.weartak.plugin.sdk.DeviceStatusContract
import com.weartak.plugin.sdk.aidl.IWearTakPluginControl
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal class HailRuntime private constructor(private val context: Context) {
    data class Snapshot(
        val enabled: Boolean,
        val licenseState: HailLicensing.State,
        val message: String,
        val pairingCode: String? = null,
    ) {
        override fun toString(): String = "HailRuntime.Snapshot([redacted])"
    }

    private val lock = Any()
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val observers = CopyOnWriteArrayList<(Snapshot) -> Unit>()
    private val storage = context.getSharedPreferences("hail", Context.MODE_PRIVATE)
    val preferences = HailPreferences(storage)
    private val licensing = HailLicensing(context, storage)
    private val provider = HailPliProvider(preferences, licensing)
    private var hostControl: IWearTakPluginControl? = null
    private var hostAttached = false
    private var hostGeneration = 0L
    private var hostIdentityReady = false
    private var migrationReady = true
    private var pairingGeneration = 0L
    private var message = "Waiting for WearTAK or pairing"
    private var pairingCode: String? = null

    init {
        executor.execute {
            val uid = licensing.savedDeviceUid() ?: return@execute
            val ready = synchronized(lock) {
                if (hostAttached) return@execute
                initialize(uid)
            }
            notifyObservers()
            if (ready) checkLicense()
        }
    }

    fun snapshot(): Snapshot = synchronized(lock) {
        Snapshot(preferences.settings().enabled ?: false, licensing.state(), message, pairingCode)
    }

    fun addObserver(observer: (Snapshot) -> Unit) {
        observers.add(observer)
        observer(snapshot())
    }

    fun removeObserver(observer: (Snapshot) -> Unit) {
        observers.remove(observer)
    }

    fun attachHost(control: IWearTakPluginControl?, extras: Bundle) {
        val generation = synchronized(lock) {
            hostAttached = true
            hostControl = control
            hostIdentityReady = false
            pairingCode = null
            migrationReady = importMigration(extras)
            message = if (migrationReady) "Waiting for WearTAK device identity" else "Migration failed"
            ++hostGeneration
        }
        notifyObservers()
        if (migrationReady) executor.execute { resolveHostIdentity(generation) }
    }

    fun detachHost() {
        synchronized(lock) {
            hostGeneration++
            hostAttached = false
            hostControl = null
            hostIdentityReady = false
            migrationReady = true
            message = "WearTAK disconnected"
        }
        notifyObservers()
    }

    fun buildPliDetails(snapshot: Bundle?): Bundle {
        if (!synchronized(lock) { hostAttached && hostIdentityReady && migrationReady }) {
            return com.weartak.plugin.sdk.pli.v1.PliDetailContractV1.providerResult(
                com.weartak.plugin.sdk.pli.v1.PliDetailContractV1.ERROR,
            )
        }
        return provider.buildDetails(snapshot)
    }

    fun setEnabled(enabled: Boolean): Boolean {
        val saved = preferences.setEnabled(enabled)
        if (!saved) setMessage("Could not save Hail setting")
        else notifyObservers()
        return saved
    }

    fun requestPairingCode() {
        executor.execute {
            var generation = 0L
            var request = 0L
            val ready = synchronized(lock) {
                generation = hostGeneration
                request = ++pairingGeneration
                if (hostAttached) {
                    if (!hostIdentityReady) {
                        message = "Waiting for WearTAK device identity"
                        false
                    } else {
                        true
                    }
                } else {
                    val uid = licensing.savedDeviceUid() ?: try {
                        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                    } catch (_: SecurityException) {
                        Log.e(TAG, "Standalone device identity is inaccessible")
                        null
                    }
                    initialize(uid)
                }
            }
            if (!ready) {
                notifyObservers()
                return@execute
            }
            setMessage("Requesting pairing code")
            try {
                licensing.fetchPairingCode { result ->
                    synchronized(lock) {
                        if (generation != hostGeneration || request != pairingGeneration) return@fetchPairingCode
                        pairingCode = result.getOrNull()?.takeIf { it.isNotBlank() }
                        message = if (pairingCode != null) "Pairing code ready" else "Could not fetch pairing code"
                    }
                    notifyObservers()
                }
            } catch (_: RuntimeException) {
                Log.e(TAG, "Hail pairing request failed")
                setMessage("Could not fetch pairing code")
            }
        }
    }

    fun refreshLicense() {
        executor.execute { checkLicense() }
    }

    private fun resolveHostIdentity(generation: Long) {
        val control = synchronized(lock) {
            if (!hostAttached || generation != hostGeneration || !migrationReady) return
            hostControl
        }
        val uid = try {
            control?.deviceStatus?.telemetry?.getString(DeviceStatusContract.KEY_TAK_UID)
        } catch (_: RemoteException) {
            Log.w(TAG, "Could not read WearTAK device identity")
            null
        } catch (_: SecurityException) {
            Log.w(TAG, "WearTAK denied device identity access")
            null
        }
        if (uid.isNullOrBlank() || uid == "WEAROS_null" || uid == "WEAROS_") {
            synchronized(lock) {
                if (!hostAttached || generation != hostGeneration) return
                message = "Waiting for WearTAK device identity"
            }
            notifyObservers()
            executor.schedule({ resolveHostIdentity(generation) }, UID_RETRY_SECONDS, TimeUnit.SECONDS)
            return
        }
        val ready = synchronized(lock) {
            if (!hostAttached || generation != hostGeneration) return
            initialize(uid).also { hostIdentityReady = it }
        }
        notifyObservers()
        if (ready) checkLicense()
    }

    private fun initialize(uid: String?): Boolean {
        val result = try {
            licensing.initialize(uid)
        } catch (_: RuntimeException) {
            Log.e(TAG, "Hail SDK initialization failed")
            message = "Hail initialization failed"
            return false
        }
        when (result) {
            HailLicensing.Initialization.UID_UNAVAILABLE -> message = "Device identity unavailable"
            HailLicensing.Initialization.IDENTITY_CONFLICT -> message = "Hail is paired to another device identity"
            HailLicensing.Initialization.WRITE_FAILED -> message = "Could not save Hail device identity"
            HailLicensing.Initialization.READY -> {
                try {
                    preferences.getOrCreateCombatId(checkNotNull(uid))
                } catch (_: IOException) {
                    Log.e(TAG, "Could not save Hail combat ID")
                    message = "Could not save Hail combat ID"
                    return false
                }
                message = "Hail identity ready"
                return true
            }
        }
        return false
    }

    private fun checkLicense() {
        if (synchronized(lock) { hostAttached && !hostIdentityReady }) {
            setMessage("WearTAK identity unavailable or Hail pairing does not match")
            return
        }
        val state = licensing.state()
        if (state == HailLicensing.State.NOT_READY) {
            setMessage("Hail identity is not ready")
            return
        }
        if (state == HailLicensing.State.CHECKING) return
        if (!hasNetwork() && state != HailLicensing.State.NOT_CHECKED) {
            reportLicenseState(state)
            return
        }
        setMessage("Checking Hail license")
        val generation = synchronized(lock) { hostGeneration }
        try {
            licensing.checkLicense { result ->
                executor.execute {
                    if (synchronized(lock) { generation != hostGeneration }) {
                        checkLicense()
                    } else {
                        reportLicenseState(result)
                    }
                }
            }
        } catch (_: RuntimeException) {
            Log.e(TAG, "Hail license check failed")
            setMessage("Could not check Hail license")
        }
    }

    private fun reportLicenseState(state: HailLicensing.State) {
        setMessage(when (state) {
            HailLicensing.State.VALID -> "Hail license active"
            HailLicensing.State.SOFT_EXPIRED -> "Hail license in grace period"
            HailLicensing.State.EXPIRED -> "Hail license expired"
            HailLicensing.State.INVALID -> "Hail license invalid; request a pairing code"
            else -> "Hail license unavailable"
        })
        if (state == HailLicensing.State.INVALID) requestPairingCode()
    }

    private fun hasNetwork(): Boolean = try {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager?.activeNetwork
        network != null && manager?.getNetworkCapabilities(network) != null
    } catch (_: SecurityException) {
        Log.w(TAG, "Network state is unavailable")
        false
    }

    private fun importMigration(extras: Bundle): Boolean {
        if (!extras.containsKey(HailPreferences.KEY_MIGRATION_VERSION)) return true
        return when (preferences.importMigration(extras)) {
            HailPreferences.MigrationResult.IMPORTED,
            HailPreferences.MigrationResult.ALREADY_IMPORTED,
            HailPreferences.MigrationResult.LOCAL_SETTINGS_EXIST -> true
            HailPreferences.MigrationResult.INVALID,
            HailPreferences.MigrationResult.WRITE_FAILED -> {
                Log.e(TAG, "Hail settings migration failed")
                false
            }
        }
    }

    private fun setMessage(value: String) {
        synchronized(lock) { message = value }
        notifyObservers()
    }

    private fun notifyObservers() {
        val current = snapshot()
        observers.forEach { it(current) }
    }

    companion object {
        private const val TAG = "HailRuntime"
        private const val UID_RETRY_SECONDS = 5L
        @Volatile private var instance: HailRuntime? = null

        fun get(context: Context): HailRuntime = instance ?: synchronized(this) {
            instance ?: HailRuntime(context.applicationContext).also { instance = it }
        }
    }
}
