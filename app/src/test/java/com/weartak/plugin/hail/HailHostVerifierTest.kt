package com.weartak.plugin.hail

import com.weartak.plugin.sdk.model.PluginInitParcel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HailHostVerifierTest {
    private val digest = "1579b600cd84e619e76a91c2db6b031938c999bc2aad926b9a51ec2b166d348d"
        .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private val packages = listOf("com.aitech.weartak_civ", "com.weartak.wearos")
    private fun init(packageName: String) = PluginInitParcel(packageName, 123, "com.weartak.plugin.hail")

    @Test
    fun acceptsOnlyVerifiedHostAndRejectsForwardedBinder() {
        for (packageName in packages) {
            val verifier = HailHostVerifier { uid, requested ->
                if (requested == packageName) HailHostVerifier.CallerIdentity(uid, true, listOf(digest)) else null
            }
            val host = verifier.verify(init(packageName), 123)
            assertNotNull(host)
            assertEquals(packageName, host!!.packageName)
            assertTrue(verifier.isApprovedCaller(123))
            assertTrue(verifier.isCaller(host, 123))
            assertFalse(verifier.isCaller(host, 124))
            assertNull(verifier.verify(init(packageName), 124))
        }
    }

    @Test
    fun rejectsWrongSignerUidAndMultipleSigners() {
        for (packageName in packages) {
            val init = init(packageName)
            assertNull(HailHostVerifier { _, _ -> HailHostVerifier.CallerIdentity(123, true, listOf(ByteArray(32))) }
                .verify(init, 123))
            assertNull(HailHostVerifier { _, _ -> HailHostVerifier.CallerIdentity(124, true, listOf(digest)) }
                .verify(init, 123))
            assertNull(HailHostVerifier { _, _ -> HailHostVerifier.CallerIdentity(123, true, listOf(digest, digest)) }
                .verify(init, 123))
            assertNull(HailHostVerifier { _, _ -> HailHostVerifier.CallerIdentity(123, false, listOf(digest)) }
                .verify(init, 123))
            assertNull(HailHostVerifier { _, _ -> HailHostVerifier.CallerIdentity(123, true, listOf(digest)) }
                .verify(init.copy(hostPackageName = "other"), 123))
        }
    }

    @Test
    fun rechecksSignerForEveryCall() {
        var trusted = true
        for (packageName in packages) {
            trusted = true
            val verifier = HailHostVerifier { _, _ ->
                HailHostVerifier.CallerIdentity(123, true, listOf(if (trusted) digest else ByteArray(32)))
            }
            val host = verifier.verify(init(packageName), 123)!!
            trusted = false
            assertFalse(verifier.isCaller(host, 123))
            assertFalse(verifier.isApprovedCaller(123))
        }
    }

    @Test
    fun verifiesDeclaredPackageRatherThanAnotherInstalledHost() {
        var trustedPackage = packages[0]
        val verifier = HailHostVerifier { uid, packageName ->
            HailHostVerifier.CallerIdentity(uid, packageName == trustedPackage, listOf(digest))
        }
        val host = verifier.verify(init(packages[0]), 123)!!
        assertNull(verifier.verify(init(packages[1]), 123))
        trustedPackage = packages[1]
        assertTrue(verifier.isApprovedCaller(123))
        assertFalse(verifier.isCaller(host, 123))
        assertNull(verifier.verify(init(packages[0]), 123))
        assertNotNull(verifier.verify(init(packages[1]), 123))
    }
}
