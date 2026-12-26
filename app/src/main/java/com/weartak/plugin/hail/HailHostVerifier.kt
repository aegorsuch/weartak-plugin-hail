package com.weartak.plugin.hail

import android.content.pm.PackageManager
import android.util.Log
import com.weartak.plugin.sdk.model.PluginInitParcel
import java.security.MessageDigest

internal class HailHostVerifier(private val lookup: (Int, String) -> CallerIdentity?) {
    data class Host(val uid: Int, val packageName: String)
    data class CallerIdentity(val packageUid: Int, val ownsHostPackage: Boolean, val signerDigests: List<ByteArray>)

    constructor(packageManager: PackageManager) : this({ uid, packageName ->
        lookupIdentity(packageManager, uid, packageName)
    })

    fun verify(init: PluginInitParcel?, callingUid: Int): Host? {
        if (init == null || init.hostUid != callingUid || init.hostPackageName !in HOST_PACKAGES) {
            Log.w(TAG, "Host identity did not match initialization")
            return null
        }
        return if (isTrustedUid(callingUid, init.hostPackageName)) Host(callingUid, init.hostPackageName) else null
    }

    fun isCaller(host: Host, callingUid: Int): Boolean =
        host.uid == callingUid && host.packageName in HOST_PACKAGES && isTrustedUid(callingUid, host.packageName)

    fun isApprovedCaller(callingUid: Int): Boolean =
        HOST_PACKAGES.any { isTrustedUid(callingUid, it) }

    private fun isTrustedUid(callingUid: Int, packageName: String): Boolean {
        val identity = lookup(callingUid, packageName)
        if (identity == null || !identity.ownsHostPackage ||
            identity.packageUid != callingUid || identity.signerDigests.size != 1
        ) {
            Log.w(TAG, "WearTAK host package identity is invalid")
            return false
        }
        if (!MessageDigest.isEqual(identity.signerDigests.single(), APPROVED_HOST_SIGNER)) {
            Log.w(TAG, "WearTAK host signer is not approved")
            return false
        }
        return true
    }

    companion object {
        private const val TAG = "HailHostVerifier"
        private val HOST_PACKAGES = if (BuildConfig.BUILD_TYPE == "dev") {
            listOf("com.weartak.wearos.dev")
        } else {
            listOf("com.aitech.weartak_civ", "com.weartak.wearos")
        }
        private val APPROVED_HOST_SIGNER = (if (BuildConfig.BUILD_TYPE == "dev") {
            "a3ed63aa088d53fcd0b5e3f2dabeda4cf06775bbaa0b5d29e4d4a286a16d4830"
        } else {
            "1579b600cd84e619e76a91c2db6b031938c999bc2aad926b9a51ec2b166d348d"
        })
                .chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        private fun lookupIdentity(packageManager: PackageManager, uid: Int, packageName: String): CallerIdentity? {
            val info = try {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } catch (_: PackageManager.NameNotFoundException) {
                Log.w(TAG, "WearTAK host package is unavailable")
                return null
            } catch (_: SecurityException) {
                Log.w(TAG, "WearTAK host signature is inaccessible")
                return null
            }
            val packageUid = info.applicationInfo?.uid ?: return null
            val signatures = info.signingInfo?.apkContentsSigners ?: return null
            return CallerIdentity(
                packageUid = packageUid,
                ownsHostPackage = packageManager.getPackagesForUid(uid)?.contains(packageName) == true,
                signerDigests = signatures.map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()) },
            )
        }
    }
}
