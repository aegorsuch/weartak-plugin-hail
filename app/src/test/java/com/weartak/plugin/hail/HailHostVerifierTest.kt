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
    private val digest = (if (BuildConfig.BUILD_TYPE == "dev") {
        "a3ed63aa088d53fcd0b5e3f2dabeda4cf06775bbaa0b5d29e4d4a286a16d4830"
    } else {
        "1579b600cd84e619e76a91c2db6b031938c999bc2aad926b9a51ec2b166d348d"
    })
        .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private val packages = if (BuildConfig.BUILD_TYPE == "dev") {
        listOf("com.weartak.wearos.dev")
    } else {
        listOf("com.aitech.weartak_civ", "com.weartak.wearos")
    }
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
        if (packages.size < 2) return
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

    @Test
    fun rejectsOtherBuildsHostAndSigner() {
        val otherPackage = if (BuildConfig.BUILD_TYPE == "dev") "com.weartak.wearos" else "com.weartak.wearos.dev"
        val otherDigest = (if (BuildConfig.BUILD_TYPE == "dev") {
            "1579b600cd84e619e76a91c2db6b031938c999bc2aad926b9a51ec2b166d348d"
        } else {
            "a3ed63aa088d53fcd0b5e3f2dabeda4cf06775bbaa0b5d29e4d4a286a16d4830"
        }).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val verifier = HailHostVerifier { uid, _ -> HailHostVerifier.CallerIdentity(uid, true, listOf(digest)) }
        assertNull(verifier.verify(init(otherPackage), 123))
        val wrongSigner = HailHostVerifier { uid, _ -> HailHostVerifier.CallerIdentity(uid, true, listOf(otherDigest)) }
        assertNull(wrongSigner.verify(init(packages[0]), 123))
    }
}
