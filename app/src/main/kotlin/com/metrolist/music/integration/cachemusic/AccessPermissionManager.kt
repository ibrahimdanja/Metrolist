/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Verifies caller identity and signature compatibility before serving audio streams,
 * metadata, artwork, or authorized deletion operations from MetroList's ContentProvider.
 */
@Singleton
class AccessPermissionManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun isCallerAuthorized(callingPackage: String?): Boolean {
        val callingUid = Binder.getCallingUid()
        if (callingUid == Process.myUid()) return true

        val pm = context.packageManager
        val expectedPermission = CacheMusicContract.permissionForPackage(context.packageName)
        if (!callingPackage.isNullOrBlank()) {
            if (pm.checkPermission(expectedPermission, callingPackage) == PackageManager.PERMISSION_GRANTED &&
                hasMatchingSignature(callingPackage)
            ) {
                return true
            }
        }

        val packages = pm.getPackagesForUid(callingUid).orEmpty()
        return packages.any { pkg ->
            hasMatchingSignature(pkg) &&
                pm.checkPermission(expectedPermission, pkg) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requireAuthorizedCaller(callingPackage: String?) {
        if (!isCallerAuthorized(callingPackage)) {
            throw SecurityException(
                "Caller uid=${Binder.getCallingUid()} pkg=$callingPackage is not authorized for CacheMusicProvider",
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun hasMatchingSignature(otherPackage: String): Boolean {
        val pm = context.packageManager
        if (otherPackage == context.packageName) return true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val result = runCatching {
                pm.checkSignatures(context.packageName, otherPackage)
            }.getOrDefault(PackageManager.SIGNATURE_NO_MATCH)
            return result == PackageManager.SIGNATURE_MATCH
        }

        val selfFlags = PackageManager.GET_SIGNATURES
        val selfSigs = runCatching {
            pm.getPackageInfo(context.packageName, selfFlags).signatures?.toList().orEmpty()
        }.getOrDefault(emptyList())
        val otherSigs = runCatching {
            pm.getPackageInfo(otherPackage, selfFlags).signatures?.toList().orEmpty()
        }.getOrDefault(emptyList())
        return selfSigs.isNotEmpty() && selfSigs.any { sig -> otherSigs.contains(sig) }
    }
}
