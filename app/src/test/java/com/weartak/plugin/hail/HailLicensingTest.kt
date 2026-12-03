package com.weartak.plugin.hail

import android.content.Context
import com.google.gson.Gson
import com.rain.hail.sdk.licensing.PairingCodeResponse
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
class HailLicensingTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val storage get() = context.getSharedPreferences("hail-license-test", Context.MODE_PRIVATE)
    private lateinit var sdk: FakeSdk
    private lateinit var licensing: HailLicensing

    @Before
    fun setUp() {
        assertTrue(storage.edit().clear().commit())
        sdk = FakeSdk()
        licensing = HailLicensing(context, storage, sdk)
    }

    @Test
    fun missingHostUidDoesNotInitializeSdk() {
        assertEquals(HailLicensing.Initialization.UID_UNAVAILABLE, licensing.initialize(null))
        assertEquals(HailLicensing.State.NOT_READY, licensing.state())
        assertEquals(emptyList<String>(), sdk.initializedUids)
    }

    @Test
    fun bundledSdkInitializesAndDecodesPairingResponse() {
        RainHailLicenseSdk.initialize(context, "WEAROS_test")
        val response = Gson().fromJson(
            """{"Success":true,"PairingCode":"123"}""",
            PairingCodeResponse::class.java,
        )
        assertTrue(response.Success)
        assertEquals("123", response.PairingCode)
    }

    @Test
    fun standaloneUidUsesWearTakFormatAndRejectsMissingIdentity() {
        assertEquals("WEAROS_a1b2c3", standaloneHailDeviceUid("a1b2c3"))
        assertEquals(null, standaloneHailDeviceUid(null))
        assertEquals(null, standaloneHailDeviceUid(""))
        assertEquals(null, standaloneHailDeviceUid("null"))
    }

    @Test
    fun refusesToReplaceExistingLicenseIdentityAcrossInstances() {
        assertEquals(HailLicensing.Initialization.READY, licensing.initialize("first"))
        val next = HailLicensing(context, storage, sdk)
        assertEquals("first", next.savedDeviceUid())
        assertEquals(HailLicensing.Initialization.IDENTITY_CONFLICT, next.initialize("second"))
        assertEquals(listOf("first"), sdk.initializedUids)
        assertEquals(HailLicensing.Initialization.READY, next.initialize("first"))
    }

    @Test
    fun reportsValidSoftExpiredAndExpiredStates() {
        licensing.initialize("device")
        assertEquals(HailLicensing.State.NOT_CHECKED, licensing.state())
        sdk.checked = true
        sdk.licensed = true
        assertEquals(HailLicensing.State.VALID, licensing.state())
        sdk.softExpired = true
        assertEquals(HailLicensing.State.SOFT_EXPIRED, licensing.state())
        sdk.licensed = false
        sdk.tokenValid = true
        sdk.expired = true
        assertEquals(HailLicensing.State.EXPIRED, licensing.state())
        sdk.tokenValid = false
        assertEquals(HailLicensing.State.INVALID, licensing.state())
    }

    @Test
    fun invalidCheckCallbackNeverReportsStaleValidState() {
        licensing.initialize("device")
        sdk.checked = true
        sdk.licensed = true
        var result: HailLicensing.State? = null
        licensing.checkLicense { result = it }
        assertEquals(HailLicensing.State.CHECKING, licensing.state())
        sdk.licenseCallback!!(false)
        assertEquals(HailLicensing.State.INVALID, result)
        assertEquals(HailLicensing.State.INVALID, licensing.state())
    }

    @Test
    fun lateCallbackCannotCompleteNewerCheck() {
        licensing.initialize("device")
        sdk.checked = true
        sdk.licensed = true
        licensing.checkLicense {}
        val previous = sdk.licenseCallback!!
        previous(true)
        var result: HailLicensing.State? = null
        licensing.checkLicense { result = it }
        previous(false)
        assertEquals(HailLicensing.State.CHECKING, licensing.state())
        sdk.licenseCallback!!(true)
        assertEquals(HailLicensing.State.VALID, result)
    }

    @Test
    fun validLicenseStoresAndExposesLicenseInfo() {
        licensing.initialize("device-123")
        sdk.fakeLicenseInfo = HailLicensing.LicenseInfo(
            expirationDate = "Tue Sep 30 00:00:00 CDT 2025",
            softExpirationDate = "Tue Sep 16 00:00:00 CDT 2025",
            accountNumber = "ACC-99",
            licenseId = "LIC-1234",
            deviceId = "device-123",
        )
        sdk.checked = true
        sdk.licensed = true
        licensing.checkLicense {}
        sdk.licenseCallback!!(true)

        val info = licensing.licenseInfo()
        assertEquals("Tue Sep 30 00:00:00 CDT 2025", info.expirationDate)
        assertEquals("ACC-99", info.accountNumber)
        assertEquals("LIC-1234", info.licenseId)
        assertEquals("device-123", info.deviceId)
    }

    private class FakeSdk : HailLicenseSdk {
        val initializedUids = mutableListOf<String>()
        var checked = false
        var licensed = false
        var softExpired = false
        var expired = false
        var tokenValid = false
        var licenseCallback: ((Boolean) -> Unit)? = null
        var fakeLicenseInfo = HailLicensing.LicenseInfo()

        override fun initialize(context: Context, deviceUid: String) { initializedUids.add(deviceUid) }
        override fun isChecked() = checked
        override fun isLicensed() = licensed
        override fun isSoftExpired() = softExpired
        override fun isExpired() = expired
        override fun isTokenValid() = tokenValid
        override fun checkLicense(onResult: (Boolean) -> Unit) { licenseCallback = onResult }
        override fun fetchPairingCode(onResult: (Result<String>) -> Unit) = Unit
        override fun licenseInfo() = fakeLicenseInfo
    }
}
