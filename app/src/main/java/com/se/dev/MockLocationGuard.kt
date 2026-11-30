package com.se.dev

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

enum class GuardCategory(val label: String) {
    FAKE_GPS("Fake-GPS / Mock"),
    TIME_TAMPER("Time-Tamper"),
    ROOT_ATTEMPT("Root / Tamper"),
    NON_ROOT_MOCK_ATTEMPT("Non-Root Mock Attempt")
}

sealed class GuardSecurityException(
    val code: String,
    val category: GuardCategory,
    override val message: String
) : SecurityException(message)

class FakeGpsDetectedException(message: String) :
    GuardSecurityException("ERR_FAKE_GPS", GuardCategory.FAKE_GPS, message)

class TimeTamperDetectedException(message: String) :
    GuardSecurityException("ERR_TIME_TAMPER", GuardCategory.TIME_TAMPER, message)

class RootAttemptDetectedException(message: String) :
    GuardSecurityException("ERR_ROOT_ATTEMPT", GuardCategory.ROOT_ATTEMPT, message)

class NonRootMockAttemptException(message: String) :
    GuardSecurityException("ERR_NON_ROOT_MOCK", GuardCategory.NON_ROOT_MOCK_ATTEMPT, message)

data class GuardLogEntry(
    val id: Long,
    val timestampMs: Long,
    val category: GuardCategory,
    val exceptionName: String,
    val code: String,
    val message: String,
    val rejected: Boolean = true
)

data class GuardAuditReport(
    val isTrusted: Boolean,
    val fakeGpsDetected: Boolean,
    val timeTamperDetected: Boolean,
    val rootDetected: Boolean,
    val nonRootMockAttemptDetected: Boolean,
    val exceptions: List<GuardSecurityException>
)

class MockLocationGuard(
    private val context: Context,
    private val mockBypassHelper: MockBypassHelper
) {
    companion object {
        private const val TAG = "MockLocationGuard"
        private const val MAX_WALL_DRIFT_MS = 5_000L
        private const val MAX_FUTURE_LOCATION_MS = 10_000L
        private const val MAX_ELAPSED_FUTURE_NS = 5_000_000_000L

        private val logSequence = AtomicLong(1L)

        fun isWallClockDrifted(
            anchorWallMs: Long,
            anchorElapsedMs: Long,
            currentWallMs: Long,
            currentElapsedMs: Long,
            toleranceMs: Long = MAX_WALL_DRIFT_MS
        ): Boolean {
            val expectedWallMs = anchorWallMs + (currentElapsedMs - anchorElapsedMs)
            return abs(currentWallMs - expectedWallMs) > toleranceMs
        }

        fun isSameBootClockDrifted(
            savedWallMs: Long,
            savedElapsedMs: Long,
            currentWallMs: Long,
            currentElapsedMs: Long,
            toleranceMs: Long = MAX_WALL_DRIFT_MS
        ): Boolean {
            if (currentElapsedMs < savedElapsedMs) {
                // Perangkat baru saja reboot sehingga elapsedRealtime ter-reset
                return false
            }
            return isWallClockDrifted(savedWallMs, savedElapsedMs, currentWallMs, currentElapsedMs, toleranceMs)
        }

        fun isBackdatedBeforeBuild(
            currentWallMs: Long,
            buildTimeMs: Long = Build.TIME
        ): Boolean {
            return buildTimeMs > 0L && currentWallMs < buildTimeMs - 86_400_000L
        }

        fun isLocationMarkedBySystem(location: Location): Boolean {
            val osMock = if (Build.VERSION.SDK_INT >= 31) {
                location.isMock
            } else {
                @Suppress("DEPRECATION")
                location.isFromMockProvider
            }
            return osMock || MockBypassHelper.isLocationMarkedMock(location)
        }

        fun isOwnStoppedMockTimestamp(
            ownMaxNanos: Long,
            stoppedAtMs: Long,
            locElapsedNanos: Long,
            currentElapsedMs: Long
        ): Boolean {
            if (ownMaxNanos <= 0L) return false
            if (locElapsedNanos <= ownMaxNanos + 2_000_000_000L) {
                return true
            }
            return stoppedAtMs > 0L &&
                (currentElapsedMs - stoppedAtMs) < 10_000L &&
                locElapsedNanos <= ownMaxNanos + 5_000_000_000L
        }
    }

    private val prefs by lazy {
        context.getSharedPreferences(AppStorageStealthManager.PREFS_CLOCK_ANCHOR, Context.MODE_PRIVATE)
    }

    private val clockLock = Any()

    @Volatile
    private var anchorWallMs: Long = System.currentTimeMillis()

    @Volatile
    private var anchorElapsedMs: Long = SystemClock.elapsedRealtime()

    fun isAutoTimeEnabled(): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME, 1) != 0
        } catch (_: Exception) {
            true
        }
    }

    fun auditAndReject(
        candidateLocation: Location? = null,
        isUserMockSessionActive: Boolean = false
    ): GuardAuditReport {
        val caughtExceptions = mutableListOf<GuardSecurityException>()

        // 1. Fake-GPS & Mock Location Checks
        checkFakeGps(candidateLocation, isUserMockSessionActive)?.let { ex ->
            logGuardException(ex)
            caughtExceptions.add(ex)
        }

        // 2. Time-Tamper Checks
        checkTimeTamper(candidateLocation)?.let { ex ->
            logGuardException(ex)
            caughtExceptions.add(ex)
        }

        // 3. Hook/Tamper & Non-Root Permission Checks
        val fakeGpsFound = caughtExceptions.any { it.category == GuardCategory.FAKE_GPS }
        if (detectHookTamper()) {
            val ex = RootAttemptDetectedException(
                "Framework hook/tamper eksternal (Xposed/Frida) terdeteksi dan ditolak."
            )
            logGuardException(ex)
            caughtExceptions.add(ex)
        } else if (detectNonRootMockAttempt(isUserMockSessionActive, fakeGpsFound)) {
            val message = if (isUserMockSessionActive) {
                "Izin mock di Opsi Pengembang belum aktif untuk sesi non-root."
            } else {
                "Percobaan mock location eksternal terdeteksi dan ditolak."
            }
            val ex = NonRootMockAttemptException(message)
            logGuardException(ex)
            caughtExceptions.add(ex)
        }

        return GuardAuditReport(
            isTrusted = caughtExceptions.isEmpty(),
            fakeGpsDetected = caughtExceptions.any { it.category == GuardCategory.FAKE_GPS },
            timeTamperDetected = caughtExceptions.any { it.category == GuardCategory.TIME_TAMPER },
            rootDetected = caughtExceptions.any { it.category == GuardCategory.ROOT_ATTEMPT },
            nonRootMockAttemptDetected = caughtExceptions.any { it.category == GuardCategory.NON_ROOT_MOCK_ATTEMPT },
            exceptions = caughtExceptions
        )
    }

    fun toLogEntries(exceptions: List<GuardSecurityException>): List<GuardLogEntry> {
        val now = System.currentTimeMillis()
        return exceptions.map { ex ->
            GuardLogEntry(
                id = logSequence.getAndIncrement(),
                timestampMs = now,
                category = ex.category,
                exceptionName = ex::class.java.simpleName,
                code = ex.code,
                message = ex.message,
                rejected = true
            )
        }
    }

    private fun isOwnStoppedMockLocation(location: Location): Boolean {
        return isOwnStoppedMockTimestamp(
            ownMaxNanos = mockBypassHelper.lastOwnMockElapsedNanos,
            stoppedAtMs = mockBypassHelper.lastOwnMockStoppedElapsedMs,
            locElapsedNanos = location.elapsedRealtimeNanos,
            currentElapsedMs = SystemClock.elapsedRealtime()
        )
    }

    private fun checkFakeGps(
        candidateLocation: Location?,
        isUserMockSessionActive: Boolean
    ): FakeGpsDetectedException? {
        try {
            if (isUserMockSessionActive) {
                if (!mockBypassHelper.isLastLocalMockClean()) {
                    throw FakeGpsDetectedException(
                        "Flag atau extra mock lokal gagal dibersihkan sebelum injeksi."
                    )
                }
                return null
            }

            if (candidateLocation != null &&
                isLocationMarkedBySystem(candidateLocation) &&
                !isOwnStoppedMockLocation(candidateLocation)
            ) {
                throw FakeGpsDetectedException(
                    "Flag mock/isMock eksternal terdeteksi pada provider ${candidateLocation.provider}."
                )
            }

            val fineGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val coarseGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            if (fineGranted || coarseGranted) {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                val providers = buildList {
                    add(LocationManager.GPS_PROVIDER)
                    add(LocationManager.NETWORK_PROVIDER)
                    if (Build.VERSION.SDK_INT >= 31) {
                        add(LocationManager.FUSED_PROVIDER)
                    }
                }
                for (provider in providers) {
                    val lastLoc = try {
                        lm?.getLastKnownLocation(provider)
                    } catch (_: SecurityException) {
                        null
                    }
                    if (lastLoc != null &&
                        isLocationMarkedBySystem(lastLoc) &&
                        !isOwnStoppedMockLocation(lastLoc)
                    ) {
                        throw FakeGpsDetectedException(
                            "LastKnownLocation pada provider $provider terdeteksi sebagai mock eksternal."
                        )
                    }
                }
            }

            return null
        } catch (ex: FakeGpsDetectedException) {
            return ex
        }
    }

    private fun checkTimeTamper(candidateLocation: Location?): TimeTamperDetectedException? {
        synchronized(clockLock) {
            try {
                val nowWall = System.currentTimeMillis()
                val nowElapsed = SystemClock.elapsedRealtime()
                val toleranceMs = if (isAutoTimeEnabled()) 60_000L else MAX_WALL_DRIFT_MS

                // 1. Tolak jika jam perangkat dimundurkan sebelum waktu build OS
                if (isBackdatedBeforeBuild(nowWall)) {
                    throw TimeTamperDetectedException(
                        "Jam perangkat lebih lampau dari waktu build OS; indikasi time-tamper ditolak."
                    )
                }

                // 2. Deteksi perubahan jam sistem saat aplikasi berjalan
                if (isWallClockDrifted(anchorWallMs, anchorElapsedMs, nowWall, nowElapsed, toleranceMs)) {
                    val expected = anchorWallMs + (nowElapsed - anchorElapsedMs)
                    val driftMs = abs(nowWall - expected)
                    if (isAutoTimeEnabled()) {
                        // Re-anchor setelah NTP/sinkronisasi jaringan sah agar tidak terkunci permanen
                        anchorWallMs = nowWall
                        anchorElapsedMs = nowElapsed
                    } else {
                        throw TimeTamperDetectedException(
                            "Selisih wall-clock terhadap monotonic clock terdeteksi (${driftMs} ms)."
                        )
                    }
                }

                // 3. Deteksi perubahan jam sistem antar-sesi dalam boot yang sama
                val savedWall = prefs.getLong("saved_wall_ms", -1L)
                val savedElapsed = prefs.getLong("saved_elapsed_ms", -1L)
                val sameBootDrifted = savedWall > 0L && savedElapsed >= 0L &&
                    isSameBootClockDrifted(savedWall, savedElapsed, nowWall, nowElapsed, toleranceMs)

                prefs.edit {
                    putLong("saved_wall_ms", nowWall)
                    putLong("saved_elapsed_ms", nowElapsed)
                }

                if (sameBootDrifted && !isAutoTimeEnabled()) {
                    val expected = savedWall + (nowElapsed - savedElapsed)
                    val driftMs = abs(nowWall - expected)
                    throw TimeTamperDetectedException(
                        "Manipulasi jam perangkat antar-sesi terdeteksi (${driftMs} ms)."
                    )
                }

                // 4. Validasi timestamp pada objek Location
                if (candidateLocation != null) {
                    if (candidateLocation.time - nowWall > MAX_FUTURE_LOCATION_MS) {
                        throw TimeTamperDetectedException(
                            "Timestamp lokasi berada di masa depan; indikasi time-tamper."
                        )
                    }
                    if (candidateLocation.elapsedRealtimeNanos - SystemClock.elapsedRealtimeNanos() > MAX_ELAPSED_FUTURE_NS) {
                        throw TimeTamperDetectedException(
                            "elapsedRealtimeNanos lokasi melebihi clock sistem."
                        )
                    }
                }

                return null
            } catch (ex: TimeTamperDetectedException) {
                return ex
            }
        }
    }

    private fun detectHookTamper(): Boolean {
        val xposedPresent = try {
            Class.forName("de.robv.android.xposed.XposedBridge")
            true
        } catch (_: Throwable) {
            false
        }
        if (xposedPresent) return true

        val fridaPaths = arrayOf("/data/local/tmp/frida-server", "/data/local/tmp/re.frida.server")
        for (path in fridaPaths) {
            try {
                if (File(path).exists()) return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    private fun detectNonRootMockAttempt(
        isUserMockSessionActive: Boolean,
        fakeGpsDetected: Boolean
    ): Boolean {
        if (isUserMockSessionActive) {
            return !mockBypassHelper.isDeviceRooted() &&
                !MockBypassHelper.isMockLocationSelectedInDevOptions(context)
        }
        return fakeGpsDetected
    }

    private fun logGuardException(exception: GuardSecurityException) {
        Log.w(
            TAG,
            "[REJECTED][${exception.code}][${exception.category.name}] ${exception.message}"
        )
    }
}
