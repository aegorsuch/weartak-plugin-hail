package com.weartak.plugin.hail

import com.weartak.plugin.sdk.model.PluginInitParcel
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
    private val init = PluginInitParcel("com.aitech.weartak_civ", 123, "com.weartak.plugin.hail")

    @Test
    fun acceptsOnlyVerifiedHostAndRejectsForwardedBinder() {
        val verifier = HailHostVerifier { uid ->
            HailHostVerifier.CallerIdentity(uid, true, listOf(digest))
        }
        val host = verifier.verify(init, 123)
        assertNotNull(host)
        assertTrue(verifier.isCaller(host!!, 123))
        assertFalse(verifier.isCaller(host, 124))
        assertNull(verifier.verify(init, 124))
    }

    @Test
    fun rejectsWrongSignerUidAndMultipleSigners() {
        assertNull(HailHostVerifier { HailHostVerifier.CallerIdentity(123, true, listOf(ByteArray(32))) }
            .verify(init, 123))
        assertNull(HailHostVerifier { HailHostVerifier.CallerIdentity(124, true, listOf(digest)) }
            .verify(init, 123))
        assertNull(HailHostVerifier { HailHostVerifier.CallerIdentity(123, true, listOf(digest, digest)) }
            .verify(init, 123))
        assertNull(HailHostVerifier { HailHostVerifier.CallerIdentity(123, false, listOf(digest)) }
            .verify(init, 123))
        assertNull(HailHostVerifier { HailHostVerifier.CallerIdentity(123, true, listOf(digest)) }
            .verify(init.copy(hostPackageName = "other"), 123))
    }

    @Test
    fun rechecksSignerForEveryCall() {
        var trusted = true
        val verifier = HailHostVerifier { HailHostVerifier.CallerIdentity(123, true, listOf(if (trusted) digest else ByteArray(32))) }
        val host = verifier.verify(init, 123)!!
        trusted = false
        assertFalse(verifier.isCaller(host, 123))
    }
}
