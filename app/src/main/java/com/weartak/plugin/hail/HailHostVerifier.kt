package com.weartak.plugin.hail

import android.content.pm.PackageManager
import android.util.Log
import com.weartak.plugin.sdk.model.PluginInitParcel
import java.security.MessageDigest

internal class HailHostVerifier(private val lookup: (Int) -> CallerIdentity?) {
    data class Host(val uid: Int, val packageName: String)
    data class CallerIdentity(val packageUid: Int, val ownsHostPackage: Boolean, val signerDigests: List<ByteArray>)

    constructor(packageManager: PackageManager) : this({ uid -> lookupIdentity(packageManager, uid) })

    fun verify(init: PluginInitParcel?, callingUid: Int): Host? {
        if (init == null || init.hostUid != callingUid || init.hostPackageName != HOST_PACKAGE) {
            Log.w(TAG, "Host identity did not match initialization")
            return null
        }
        return if (isTrustedUid(callingUid)) Host(callingUid, HOST_PACKAGE) else null
    }

    fun isCaller(host: Host, callingUid: Int): Boolean =
        host.uid == callingUid && host.packageName == HOST_PACKAGE && isTrustedUid(callingUid)

    fun isApprovedCaller(callingUid: Int): Boolean = isTrustedUid(callingUid)

    private fun isTrustedUid(callingUid: Int): Boolean {
        val identity = lookup(callingUid)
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
        private const val HOST_PACKAGE = "com.aitech.weartak_civ"
        private val APPROVED_HOST_SIGNER =
            "1579b600cd84e619e76a91c2db6b031938c999bc2aad926b9a51ec2b166d348d"
                .chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        private fun lookupIdentity(packageManager: PackageManager, uid: Int): CallerIdentity? {
            val info = try {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(HOST_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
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
                ownsHostPackage = packageManager.getPackagesForUid(uid)?.contains(HOST_PACKAGE) == true,
                signerDigests = signatures.map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()) },
            )
        }
    }
}
