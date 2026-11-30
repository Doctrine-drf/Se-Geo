package com.se.dev

import android.content.Context
import android.os.Environment
import androidx.core.content.edit
import java.io.File

/**
 * Menyamarkan dan membersihkan jejak data aplikasi pada penyimpanan eksternal
 * (/storage/emulated/0/Android/data/<package>/) serta menjaga seluruh konfigurasi
 * tetap terisolasi di penyimpanan privat internal dengan penamaan netral.
 */
object AppStorageStealthManager {

    const val PREFS_CLOCK_ANCHOR = "sys_telemetry_anchor"
    const val PREFS_PROVIDER_CACHE = "sys_provider_cache"

    private const val LEGACY_PREFS_CLOCK = "mock_guard_clock_prefs"
    private const val LEGACY_PREFS_PROVIDER = "mock_bypass_state_prefs"

    @JvmStatic
    fun maskAndHidePackageExternalData(context: Context) {
        val appContext = context.applicationContext
        cleanupLegacyNamedPreferences(appContext)
        scrubAndMaskExternalPackageDirs(appContext)
    }

    @JvmStatic
    fun wipeAllAppTraces(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            appContext.getSharedPreferences(PREFS_CLOCK_ANCHOR, Context.MODE_PRIVATE)
                .edit { clear() }
            appContext.getSharedPreferences(PREFS_PROVIDER_CACHE, Context.MODE_PRIVATE)
                .edit { clear() }
        }
        cleanupLegacyNamedPreferences(appContext)
        scrubAndMaskExternalPackageDirs(appContext)
    }

    private fun cleanupLegacyNamedPreferences(context: Context) {
        runCatching { context.deleteSharedPreferences(LEGACY_PREFS_CLOCK) }
        runCatching { context.deleteSharedPreferences(LEGACY_PREFS_PROVIDER) }
    }

    private fun scrubAndMaskExternalPackageDirs(context: Context) {
        val state = runCatching { Environment.getExternalStorageState() }.getOrNull()
        if (state != Environment.MEDIA_MOUNTED) return

        val candidateRoots = linkedSetOf<File>()

        runCatching {
            context.getExternalFilesDir(null)?.let { filesDir ->
                candidateRoots.add(filesDir)
                filesDir.parentFile?.let { pkgRoot ->
                    candidateRoots.add(pkgRoot)
                }
            }
        }
        runCatching {
            context.externalCacheDir?.let { cacheDir ->
                candidateRoots.add(cacheDir)
                cacheDir.parentFile?.let { pkgRoot ->
                    candidateRoots.add(pkgRoot)
                }
            }
        }

        // Bersihkan file biasa yang terlihat di /Android/data/<package>/files & cache
        val subDirsToScrub = listOfNotNull(
            runCatching { context.getExternalFilesDir(null) }.getOrNull(),
            runCatching { context.externalCacheDir }.getOrNull()
        )
        for (dir in subDirsToScrub) {
            scrubNonHiddenContents(dir)
            ensureNoMediaMarker(dir)
        }

        // Pasang penanda .nomedia di root package /Android/data/<package> jika tersedia
        for (root in candidateRoots) {
            if (root.exists() && root.isDirectory) {
                ensureNoMediaMarker(root)
            }
        }

        // Bersihkan juga direktori media eksternal milik package jika pernah dibuat
        runCatching {
            @Suppress("DEPRECATION")
            context.externalMediaDirs?.filterNotNull()?.forEach { mediaDir ->
                if (mediaDir.exists()) {
                    scrubNonHiddenContents(mediaDir)
                    ensureNoMediaMarker(mediaDir)
                }
            }
        }
    }

    private fun scrubNonHiddenContents(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (name == ".nomedia" || name == ".hidden") continue
            runCatching {
                if (child.isDirectory) {
                    child.deleteRecursively()
                } else {
                    child.delete()
                }
            }
        }
    }

    private fun ensureNoMediaMarker(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        val noMedia = File(dir, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
    }
}
