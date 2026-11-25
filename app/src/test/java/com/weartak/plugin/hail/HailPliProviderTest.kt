package com.weartak.plugin.hail

import android.content.Context
import android.os.Bundle
import com.weartak.plugin.sdk.pli.v1.PliDetailContractV1
import com.weartak.plugin.sdk.pli.v1.PliSnapshotV1
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HailPliProviderTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var preferences: HailPreferences
    private lateinit var licensing: HailLicensing
    private lateinit var sdk: FakeSdk
    private lateinit var provider: HailPliProvider
    private var encodeCount = 0

    @Before
    fun setUp() {
        val storage = context.getSharedPreferences("hail-provider-test", Context.MODE_PRIVATE)
        assertTrue(storage.edit().clear().commit())
        preferences = HailPreferences(storage)
        sdk = FakeSdk()
        licensing = HailLicensing(context, storage, sdk)
        assertEquals(HailLicensing.Initialization.READY, licensing.initialize("device"))
        assertTrue(preferences.setEnabled(false))
        assertTrue(preferences.setCombatId(42))
        encodeCount = 0
        provider = HailPliProvider(preferences, licensing) { id, snapshot ->
            encodeCount++
            assertEquals(42, id)
            assertEquals("TEST", snapshot.callsign)
            "encoded"
        }
    }

    @Test
    fun managedEnableOverridesWithoutChangingLocalChoice() {
        assertEquals(PliDetailContractV1.DISABLED, status(provider.buildDetails(snapshot().toBundle())))
        val result = provider.buildDetails(snapshot(managed = true).toBundle())
        assertEquals(PliDetailContractV1.OK, status(result))
        val detail = result.getParcelableArrayList<Bundle>(PliDetailContractV1.KEY_DETAILS)!!.single()
        assertEquals("__hail", detail.getString(PliDetailContractV1.KEY_TAG))
        assertEquals("1", detail.getBundle(PliDetailContractV1.KEY_ATTRIBUTES)!!.getString("version"))
        assertEquals("encoded", detail.getString(PliDetailContractV1.KEY_TEXT))
        assertFalse(preferences.settings().enabled!!)
    }

    @Test
    fun managedDisableAndUnlicensedStateDoNotEncode() {
        assertTrue(preferences.setEnabled(true))
        assertEquals(PliDetailContractV1.DISABLED, status(provider.buildDetails(snapshot(managed = false).toBundle())))
        sdk.licensed = false
        assertEquals(PliDetailContractV1.UNLICENSED, status(provider.buildDetails(snapshot().toBundle())))
        assertEquals(0, encodeCount)
    }

    @Test
    fun mismatchedIdentityAndInvalidSnapshotDoNotEncode() {
        assertTrue(preferences.setEnabled(true))
        assertEquals(PliDetailContractV1.ERROR, status(provider.buildDetails(snapshot(uid = "other").toBundle())))
        assertEquals(PliDetailContractV1.ERROR, status(provider.buildDetails(Bundle())))
        assertEquals(0, encodeCount)
    }

    @Test
    fun localDisableDuringEncodingSuppressesDetail() {
        assertTrue(preferences.setEnabled(true))
        provider = HailPliProvider(preferences, licensing) { _, _ ->
            assertTrue(preferences.setEnabled(false))
            "encoded"
        }
        assertEquals(PliDetailContractV1.DISABLED, status(provider.buildDetails(snapshot().toBundle())))
        assertEquals(PliDetailContractV1.OK, status(provider.buildDetails(snapshot(managed = true).toBundle())))
    }

    @Test
    fun licenseRevokedDuringEncodingSuppressesDetail() {
        assertTrue(preferences.setEnabled(true))
        provider = HailPliProvider(preferences, licensing) { _, _ ->
            sdk.licensed = false
            "encoded"
        }
        assertEquals(PliDetailContractV1.UNLICENSED, status(provider.buildDetails(snapshot().toBundle())))
    }

    private fun snapshot(managed: Boolean? = null, uid: String = "device") =
        PliSnapshotV1("request", 100L, uid, "TEST", 90L, false, managedHailEnabled = managed)

    private fun status(result: Bundle) = result.getInt(PliDetailContractV1.KEY_STATUS)

    private class FakeSdk : HailLicenseSdk {
        var licensed = true
        override fun initialize(context: Context, deviceUid: String) = Unit
        override fun isChecked() = true
        override fun isLicensed() = licensed
        override fun isSoftExpired() = false
        override fun isExpired() = false
        override fun isTokenValid() = false
        override fun checkLicense(onResult: (Boolean) -> Unit) = Unit
        override fun fetchPairingCode(onResult: (Result<String>) -> Unit) = Unit
    }
}
