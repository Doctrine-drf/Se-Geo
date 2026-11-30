package com.se.dev;

import android.annotation.SuppressLint;
import android.app.AppOpsManager;
import android.content.Context;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.location.provider.ProviderProperties;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.Tasks;

import java.io.File;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

public class MockBypassHelper {

    public enum RtkMode {
        AUTONOMOUS,
        DUAL_FREQ,
        RTK_FLOAT,
        RTK_FIX
    }

    private static final Random RANDOM = new Random();

    private static final List<String> MOCK_EXTRA_KEYS = Arrays.asList(
            "mockLocation",
            "mock",
            "isMock",
            "isMockLocation",
            "mocking",
            "isFromMockProvider",
            "fromMockProvider",
            "mock_location",
            "noGPSLocation",
            "mockProvider",
            "fakeLocation",
            "isFake",
            "testProvider",
            "spoof",
            "spoofed",
            "spoofLocation",
            "android.location.extra.IS_MOCK",
            "is_mock",
            "mock_provider",
            "fake_gps",
            "mocked",
            "emulated",
            "simulated",
            "testLocation",
            "debugLocation",
            "bypassMock"
    );

    private final Context appContext;
    private final LocationManager locationManager;
    private final FusedLocationProviderClient fusedLocationClient;

    private boolean gpsTestProviderRegistered = false;
    private boolean networkTestProviderRegistered = false;
    private boolean fusedTestProviderRegistered = false;
    private boolean fusedMockActive = false;
    private boolean fusedKeepAliveActive = false;
    private LocationCallback fusedKeepAliveCallback = null;
    private boolean rootBypassApplied = false;
    private boolean lastFusedSuccess = false;
    private boolean lastGpsSuccess = false;
    private boolean lastNetworkSuccess = false;
    private boolean lastLocalMockClean = true;
    private long lastMonotonicElapsedNanos = 0L;
    private volatile long lastOwnMockElapsedNanos = 0L;
    private volatile long lastOwnMockStoppedElapsedMs = 0L;
    private float lastInjectedAccuracyMeters = 1.0f;
    private float lastInjectedBearingDegrees = 0.0f;
    private double lastInjectedAltitudeMeters = 40.0;
    private float lastInjectedAltitudeAccuracyMeters = 1.5f;

    public MockBypassHelper(Context context, FusedLocationProviderClient fusedLocationClient) {
        this.appContext = context.getApplicationContext();
        this.locationManager = (LocationManager) appContext.getSystemService(Context.LOCATION_SERVICE);
        this.fusedLocationClient = fusedLocationClient;
        restoreOwnMockTimestamps();
    }

    private void restoreOwnMockTimestamps() {
        try {
            android.content.SharedPreferences prefs = appContext.getSharedPreferences(
                    AppStorageStealthManager.PREFS_PROVIDER_CACHE,
                    Context.MODE_PRIVATE
            );
            long savedNanos = prefs.getLong("own_mock_elapsed_ns", 0L);
            long savedStoppedMs = prefs.getLong("own_mock_stopped_ms", 0L);
            long nowNanos = SystemClock.elapsedRealtimeNanos();
            if (savedNanos > 0L && nowNanos >= savedNanos) {
                lastOwnMockElapsedNanos = savedNanos;
                lastMonotonicElapsedNanos = savedNanos;
                if (savedStoppedMs > 0L && SystemClock.elapsedRealtime() >= savedStoppedMs) {
                    lastOwnMockStoppedElapsedMs = savedStoppedMs;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void persistOwnMockTimestamps() {
        try {
            appContext.getSharedPreferences(
                            AppStorageStealthManager.PREFS_PROVIDER_CACHE,
                            Context.MODE_PRIVATE
                    )
                    .edit()
                    .putLong("own_mock_elapsed_ns", lastOwnMockElapsedNanos)
                    .putLong("own_mock_stopped_ms", lastOwnMockStoppedElapsedMs)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Membersihkan flag & bundle extra pendeteksi mock pada objek Location.
     */
    public static void sanitizeLocationMockFlags(Location location) {
        if (location == null) return;

        // 1. Bersihkan key extra mencurigakan
        try {
            Bundle extras = location.getExtras();
            if (extras != null) {
                for (String key : MOCK_EXTRA_KEYS) {
                    extras.remove(key);
                }
                location.setExtras(extras);
            }
        } catch (Throwable ignored) {
        }

        // 2. Reset flag setIsMock(false) untuk Android 12+ (API 31+)
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                Method setIsMockMethod = Location.class.getMethod("setIsMock", boolean.class);
                setIsMockMethod.invoke(location, false);
            } catch (Throwable ignored) {
            }
        }

        // 3. Reset flag legacy setIsFromMockProvider(false)
        try {
            Method legacyMethod = Location.class.getMethod("setIsFromMockProvider", boolean.class);
            legacyMethod.invoke(location, false);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Mengecek apakah Location masih terbaca memiliki tanda mock oleh sistem/extras.
     */
    @SuppressWarnings("deprecation")
    public static boolean isLocationMarkedMock(Location location) {
        if (location == null) return false;

        boolean flaggedByOs;
        if (Build.VERSION.SDK_INT >= 31) {
            flaggedByOs = location.isMock();
        } else {
            flaggedByOs = location.isFromMockProvider();
        }

        boolean flaggedInExtras = false;
        try {
            Bundle extras = location.getExtras();
            if (extras != null) {
                for (String key : MOCK_EXTRA_KEYS) {
                    if (extras.containsKey(key) && (extras.getBoolean(key, false) ||
                            "true".equalsIgnoreCase(extras.getString(key)))) {
                        flaggedInExtras = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        return flaggedByOs || flaggedInExtras;
    }

    public static boolean isLikelyEmulator() {
        String fp = Build.FINGERPRINT != null ? Build.FINGERPRINT.toLowerCase(java.util.Locale.US) : "";
        String model = Build.MODEL != null ? Build.MODEL.toLowerCase(java.util.Locale.US) : "";
        String hw = Build.HARDWARE != null ? Build.HARDWARE.toLowerCase(java.util.Locale.US) : "";
        String product = Build.PRODUCT != null ? Build.PRODUCT.toLowerCase(java.util.Locale.US) : "";
        return fp.startsWith("generic")
                || fp.startsWith("unknown")
                || fp.contains("emulator")
                || model.contains("google_sdk")
                || model.contains("emulator")
                || model.contains("android sdk built for")
                || model.contains("sdk_gphone")
                || hw.contains("goldfish")
                || hw.contains("ranchu")
                || product.contains("sdk")
                || product.contains("emulator")
                || product.contains("vbox86p");
    }

    /**
     * Deteksi perangkat Root (Magisk / KernelSU / APatch / su binary fisik).
     */
    public boolean isDeviceRooted() {
        if (rootBypassApplied) {
            return true;
        }
        String[] managerPaths = new String[]{
                "/sbin/.magisk/busybox/su",
                "/sbin/magisk",
                "/data/adb/magisk.db",
                "/system/etc/init/magisk",
                "/data/adb/ksu/bin/su",
                "/data/adb/ap/bin/su",
                "/data/adb/magisk",
                "/data/adb/ksud",
                "/data/adb/apatch",
                "/system/app/Superuser.apk",
                "/system/app/Magisk.apk"
        };
        for (String path : managerPaths) {
            try {
                if (new File(path).exists()) return true;
            } catch (Exception ignored) {
            }
        }
        if (isLikelyEmulator()) {
            return false;
        }
        String[] suPaths = new String[]{
                "/system/bin/su",
                "/system/xbin/su",
                "/sbin/su",
                "/su/bin/su",
                "/vendor/bin/su",
                "/debug_ramdisk/su"
        };
        for (String path : suPaths) {
            try {
                if (new File(path).exists()) return true;
            } catch (Exception ignored) {
            }
        }
        String tags = Build.TAGS;
        return tags != null && tags.contains("test-keys");
    }

    /**
     * Khusus perangkat Root: izinkan AppOps mock_location & samarkan setting legacy mock_location=0.
     * Jalankan di background thread (bukan UI thread).
     */
    public boolean ensureRootMockAppOps(boolean maskLegacySetting) {
        String pkg = appContext.getPackageName();
        StringBuilder sb = new StringBuilder();
        sb.append("cmd appops set ").append(pkg).append(" android:mock_location allow");
        sb.append("; cmd appops set ").append(pkg).append(" android:coarse_location allow");
        sb.append("; cmd appops set ").append(pkg).append(" android:fine_location allow");
        sb.append("; cmd appops set ").append(pkg).append(" android:monitor_location allow");
        sb.append("; cmd appops set ").append(pkg).append(" android:monitor_location_high_power allow");
        if (maskLegacySetting) {
            sb.append("; settings put secure mock_location 0");
        }
        String cmd = sb.toString();

        String[] suBins = new String[]{
                "su",
                "/sbin/su",
                "/system/bin/su",
                "/system/xbin/su",
                "/vendor/bin/su",
                "/su/bin/su",
                "/data/adb/ksu/bin/su",
                "/data/adb/ap/bin/su",
                "/debug_ramdisk/su"
        };
        for (String su : suBins) {
            try {
                java.lang.Process process = new ProcessBuilder(su, "-c", cmd)
                        .redirectErrorStream(true)
                        .start();
                boolean finished;
                if (Build.VERSION.SDK_INT >= 26) {
                    finished = process.waitFor(2500L, TimeUnit.MILLISECONDS);
                } else {
                    process.waitFor();
                    finished = true;
                }
                if (finished && process.exitValue() == 0) {
                    return true;
                }
                if (!finished) {
                    process.destroy();
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * Mengirim lokasi dengan Bypass Mock (Fused + GPS + Network Provider sinkron & telemetri AOSP natural).
     */
    @SuppressLint("MissingPermission")
    public boolean pushBypassMockLocation(
            double latitude,
            double longitude,
            double altitudeMeters,
            float speedMps,
            float accuracyMeters,
            float bearingDegrees,
            boolean bypassMockEnabled,
            boolean rtkEnabled,
            RtkMode rtkMode,
            int satellitesVisible,
            int satellitesUsed,
            float meanCn0DbHz
    ) {
        return pushBypassMockLocation(
                latitude,
                longitude,
                altitudeMeters,
                speedMps,
                accuracyMeters,
                bearingDegrees,
                bypassMockEnabled,
                rtkEnabled,
                rtkMode,
                satellitesVisible,
                satellitesUsed,
                meanCn0DbHz,
                false
        );
    }

    /**
     * Mengirim lokasi dengan dukungan Safe Mode (akurasi acak 1-2m, bearing 360 derajat, altitude adaptif).
     */
    @SuppressLint("MissingPermission")
    public boolean pushBypassMockLocation(
            double latitude,
            double longitude,
            double altitudeMeters,
            float speedMps,
            float accuracyMeters,
            float bearingDegrees,
            boolean bypassMockEnabled,
            boolean rtkEnabled,
            RtkMode rtkMode,
            int satellitesVisible,
            int satellitesUsed,
            float meanCn0DbHz,
            boolean safeModeEnabled
    ) {
        if (bypassMockEnabled && isDeviceRooted() && !rootBypassApplied) {
            if (ensureRootMockAppOps(true)) {
                rootBypassApplied = true;
            }
        }

        // Hitung 1 snapshot telemetri sinkron agar Fused, GPS, & Network tidak saling berselisih (zero-anomaly)
        double sharedLat = round7Decimals(clampDouble(Double.isFinite(latitude) ? latitude : 0.0, -89.9999999, 89.9999999));
        double sharedLng = round7Decimals(clampDouble(Double.isFinite(longitude) ? longitude : 0.0, -179.9999999, 179.9999999));
        double sharedAlt = Double.isFinite(altitudeMeters) ? altitudeMeters : 40.0;
        float sharedSpd = Float.isFinite(speedMps) && speedMps >= 0.0f ? speedMps : 0.0f;
        float sharedBrg = ((Float.isFinite(bearingDegrees) ? bearingDegrees : 0.0f) % 360f + 360f) % 360f;
        float sharedAcc;
        if (safeModeEnabled) {
            sharedAcc = clampFloat(
                    (Float.isFinite(accuracyMeters) && accuracyMeters > 0.0f)
                            ? accuracyMeters
                            : 1.0f,
                    0.01f,
                    500.0f
            );
        } else if (bypassMockEnabled && rtkEnabled) {
            switch (rtkMode) {
                case RTK_FIX:
                    sharedAcc = clampFloat(0.02f + RANDOM.nextFloat() * 0.015f, 0.015f, 0.06f);
                    break;
                case RTK_FLOAT:
                    sharedAcc = clampFloat(0.32f + RANDOM.nextFloat() * 0.10f, 0.20f, 0.65f);
                    break;
                case DUAL_FREQ:
                    sharedAcc = clampFloat(1.05f + RANDOM.nextFloat() * 0.20f, 0.75f, 1.55f);
                    break;
                default:
                    sharedAcc = clampFloat(2.40f + RANDOM.nextFloat() * 0.60f, 2.0f, 4.2f);
                    break;
            }
        } else {
            sharedAcc = clampFloat(Float.isFinite(accuracyMeters) ? accuracyMeters : 1.5f, 0.01f, 500.0f);
        }

        boolean anySuccess = false;
        lastFusedSuccess = false;
        lastGpsSuccess = false;
        lastNetworkSuccess = false;
        boolean localClean = true;

        long nowElapsed = SystemClock.elapsedRealtimeNanos();
        long sharedElapsedNanos = Math.max(nowElapsed, lastMonotonicElapsedNanos + 1_000L);
        lastMonotonicElapsedNanos = sharedElapsedNanos;
        lastOwnMockElapsedNanos = sharedElapsedNanos;
        long sharedWallTimeMs = System.currentTimeMillis();

        // 1. Push ke Play Services FusedLocationProviderClient (optimal untuk device non-root)
        if (fusedLocationClient != null) {
            if (bypassMockEnabled) {
                ensureFusedKeepAlive();
            }
            try {
                Location fusedLoc = buildRealisticLocation(
                        LocationManager.GPS_PROVIDER,
                        sharedLat, sharedLng, sharedAlt, sharedSpd, sharedAcc, sharedBrg,
                        bypassMockEnabled, rtkEnabled, rtkMode, satellitesVisible, satellitesUsed, meanCn0DbHz,
                        safeModeEnabled, sharedWallTimeMs, sharedElapsedNanos
                );
                if (isLocationMarkedMock(fusedLoc)) {
                    localClean = false;
                }
                lastInjectedAccuracyMeters = fusedLoc.getAccuracy();
                lastInjectedBearingDegrees = fusedLoc.getBearing();
                lastInjectedAltitudeMeters = fusedLoc.getAltitude();
                if (Build.VERSION.SDK_INT >= 26 && fusedLoc.hasVerticalAccuracy()) {
                    lastInjectedAltitudeAccuracyMeters = fusedLoc.getVerticalAccuracyMeters();
                }
                if (!fusedMockActive) {
                    Tasks.await(fusedLocationClient.setMockMode(true), 800L, TimeUnit.MILLISECONDS);
                    fusedMockActive = true;
                }
                try {
                    Tasks.await(fusedLocationClient.setMockLocation(fusedLoc), 800L, TimeUnit.MILLISECONDS);
                } catch (Throwable retryIgnored) {
                    // Pada perangkat non-root GMS dapat memutus mock mode di latar belakang; aktifkan ulang sekali
                    Tasks.await(fusedLocationClient.setMockMode(true), 800L, TimeUnit.MILLISECONDS);
                    fusedMockActive = true;
                    Tasks.await(fusedLocationClient.setMockLocation(fusedLoc), 800L, TimeUnit.MILLISECONDS);
                }
                lastFusedSuccess = true;
                anySuccess = true;
            } catch (Throwable ignored) {
                fusedMockActive = false;
                lastFusedSuccess = false;
            }
        }

        // 1b. Android 12+ (API 31+): sinkronkan juga LocationManager.FUSED_PROVIDER untuk aplikasi non-root
        if (Build.VERSION.SDK_INT >= 31 && bypassMockEnabled) {
            if (pushToLocationManager(
                    LocationManager.FUSED_PROVIDER,
                    sharedLat, sharedLng, sharedAlt, sharedSpd, sharedAcc, sharedBrg,
                    true, rtkEnabled, rtkMode, satellitesVisible, satellitesUsed, meanCn0DbHz,
                    safeModeEnabled, sharedWallTimeMs, sharedElapsedNanos
            )) {
                lastFusedSuccess = true;
                anySuccess = true;
            }
        } else if (fusedTestProviderRegistered && Build.VERSION.SDK_INT >= 31) {
            removeProviderQuietly(LocationManager.FUSED_PROVIDER);
            fusedTestProviderRegistered = false;
        }

        // 2. Push ke GPS_PROVIDER
        if (pushToLocationManager(
                LocationManager.GPS_PROVIDER,
                sharedLat, sharedLng, sharedAlt, sharedSpd, sharedAcc, sharedBrg,
                bypassMockEnabled, rtkEnabled, rtkMode, satellitesVisible, satellitesUsed, meanCn0DbHz,
                safeModeEnabled, sharedWallTimeMs, sharedElapsedNanos
        )) {
            lastGpsSuccess = true;
            anySuccess = true;
        }

        // 3. Sinkronkan NETWORK_PROVIDER agar tidak ada 2 lokasi berbeda terbaca sistem
        if (bypassMockEnabled) {
            if (pushToLocationManager(
                    LocationManager.NETWORK_PROVIDER,
                    sharedLat, sharedLng, sharedAlt, sharedSpd, sharedAcc, sharedBrg,
                    true, rtkEnabled, rtkMode, satellitesVisible, satellitesUsed, meanCn0DbHz,
                    safeModeEnabled, sharedWallTimeMs, sharedElapsedNanos
            )) {
                lastNetworkSuccess = true;
                anySuccess = true;
            }
        } else if (networkTestProviderRegistered) {
            removeProviderQuietly(LocationManager.NETWORK_PROVIDER);
            networkTestProviderRegistered = false;
        }

        lastLocalMockClean = localClean;
        if (anySuccess) {
            persistOwnMockTimestamps();
        }
        return anySuccess;
    }

    /**
     * Membangun objek Location AOSP yang natural, monotonic timestamp, dan selaras dengan GNSS RTK.
     */
    public Location buildRealisticLocation(
            String provider,
            double latitude,
            double longitude,
            double altitudeMeters,
            float speedMps,
            float accuracyMeters,
            float bearingDegrees,
            boolean bypassMockEnabled,
            boolean rtkEnabled,
            RtkMode rtkMode,
            int satellitesVisible,
            int satellitesUsed,
            float meanCn0DbHz
    ) {
        return buildRealisticLocation(
                provider, latitude, longitude, altitudeMeters, speedMps, accuracyMeters, bearingDegrees,
                bypassMockEnabled, rtkEnabled, rtkMode, satellitesVisible, satellitesUsed, meanCn0DbHz, false
        );
    }

    public Location buildRealisticLocation(
            String provider,
            double latitude,
            double longitude,
            double altitudeMeters,
            float speedMps,
            float accuracyMeters,
            float bearingDegrees,
            boolean bypassMockEnabled,
            boolean rtkEnabled,
            RtkMode rtkMode,
            int satellitesVisible,
            int satellitesUsed,
            float meanCn0DbHz,
            boolean safeModeEnabled
    ) {
        long nowElapsed = SystemClock.elapsedRealtimeNanos();
        long monotonicElapsed = Math.max(nowElapsed, lastMonotonicElapsedNanos + 1_000L);
        lastMonotonicElapsedNanos = monotonicElapsed;
        return buildRealisticLocation(
                provider, latitude, longitude, altitudeMeters, speedMps, accuracyMeters, bearingDegrees,
                bypassMockEnabled, rtkEnabled, rtkMode, satellitesVisible, satellitesUsed, meanCn0DbHz,
                safeModeEnabled, System.currentTimeMillis(), monotonicElapsed
        );
    }

    private Location buildRealisticLocation(
            String provider,
            double latitude,
            double longitude,
            double altitudeMeters,
            float speedMps,
            float accuracyMeters,
            float bearingDegrees,
            boolean bypassMockEnabled,
            boolean rtkEnabled,
            RtkMode rtkMode,
            int satellitesVisible,
            int satellitesUsed,
            float meanCn0DbHz,
            boolean safeModeEnabled,
            long wallTimeMs,
            long monotonicElapsedNanos
    ) {
        boolean isNetwork = LocationManager.NETWORK_PROVIDER.equals(provider);

        double safeLat = round7Decimals(clampDouble(Double.isFinite(latitude) ? latitude : 0.0, -89.9999999, 89.9999999));
        double safeLng = round7Decimals(clampDouble(Double.isFinite(longitude) ? longitude : 0.0, -179.9999999, 179.9999999));
        double safeAlt = Double.isFinite(altitudeMeters) ? altitudeMeters : 40.0;
        float safeSpd = (Float.isFinite(speedMps) && speedMps >= 0.0f) ? speedMps : 0.0f;
        float safeBrg = ((Float.isFinite(bearingDegrees) ? bearingDegrees : 0.0f) % 360f + 360f) % 360f;

        float safeAcc = clampFloat(
                (Float.isFinite(accuracyMeters) && accuracyMeters > 0.0f) ? accuracyMeters : (safeModeEnabled ? 1.0f : 0.02f),
                safeModeEnabled ? 0.01f : (rtkEnabled ? 0.01f : 1.0f),
                500.0f
        );

        if (isNetwork) {
            safeAcc = safeModeEnabled
                    ? clampFloat(safeAcc, 0.01f, 500.0f)
                    : Math.max(safeAcc, 11.5f);
        }

        Location loc = new Location(provider);
        loc.setLatitude(safeLat);
        loc.setLongitude(safeLng);
        loc.setAccuracy(safeAcc);
        loc.setTime(wallTimeMs);
        loc.setElapsedRealtimeNanos(monotonicElapsedNanos);

        boolean isSubTwoMeterRtk = rtkEnabled && safeAcc < 2.0f;
        float safeAltitudeAccuracy = safeModeEnabled
                ? (1.0f + RANDOM.nextFloat() * 2.5f)
                : clampFloat(Math.max(0.03f, safeAcc * 1.15f), 0.03f, 2.4f);

        if (!isNetwork) {
            loc.setAltitude(safeAlt);
            loc.setSpeed(safeSpd);
            loc.setBearing(safeBrg);

            // Android 14+ MSL Altitude & altitudeAccuracy
            if (Build.VERSION.SDK_INT >= 34 && bypassMockEnabled) {
                double mslJitter = isSubTwoMeterRtk ? 0.04 : 0.18;
                loc.setMslAltitudeMeters(safeAlt - 28.4 + nextTriangularDouble(-mslJitter, mslJitter));
                float mslAcc = safeModeEnabled
                        ? safeAltitudeAccuracy
                        : (isSubTwoMeterRtk
                        ? clampFloat(safeAcc * (1.05f + RANDOM.nextFloat() * 0.20f), 0.03f, 2.5f)
                        : clampFloat(safeAcc * (1.05f + RANDOM.nextFloat() * 0.25f), 1.0f, 3.5f));
                loc.setMslAltitudeAccuracyMeters(mslAcc);
            }
        }

        // Kalibrasi clock ketidakpastian selalu tinggi (sub-milidetik)
        if (Build.VERSION.SDK_INT >= 29) {
            loc.setElapsedRealtimeUncertaintyNanos(120_000.0 + RANDOM.nextDouble() * 320_000.0);
        }

        // Android 8+ Vertical (coord.altitudeAccuracy), Speed & Bearing Accuracy
        if (Build.VERSION.SDK_INT >= 26 && !isNetwork) {
            loc.setVerticalAccuracyMeters(safeAltitudeAccuracy);
            loc.setSpeedAccuracyMetersPerSecond(0.04f + RANDOM.nextFloat() * 0.12f);
            loc.setBearingAccuracyDegrees(
                    safeModeEnabled
                            ? (1.0f + RANDOM.nextFloat() * 14.0f)
                            : (1.0f + RANDOM.nextFloat() * 1.4f)
            );
        }

        // Bundle Extras standar AOSP berkalibrasi tinggi (tanpa key mock/debug)
        Bundle extras = new Bundle();
        if (!isNetwork) {
            int sats = Math.max(22, satellitesVisible);
            int satsUsed = Math.max(18, Math.min(sats, satellitesUsed > 0 ? satellitesUsed : 20));

            extras.putInt("satellites", sats);
            if (bypassMockEnabled || rtkEnabled) {
                extras.putInt("satellitesUsedInFix", satsUsed);
                float cn0Base = clampFloat(Math.max(41.5f, meanCn0DbHz) + nextTriangularFloat(-0.35f, 0.35f), 41.0f, 48.0f);
                extras.putFloat("meanCn0", cn0Base);
                extras.putFloat("maxCn0", Math.min(49.5f, cn0Base + 4.8f));
                extras.putFloat("hdop", 0.62f + RANDOM.nextFloat() * 0.22f);
                extras.putFloat("pdop", 0.95f + RANDOM.nextFloat() * 0.25f);
                extras.putFloat("vdop", 0.85f + RANDOM.nextFloat() * 0.25f);
            }
        } else {
            extras.putString("networkLocationType", "wifi");
            if (bypassMockEnabled) {
                extras.putInt("wifiScan", 1);
            }
        }
        loc.setExtras(extras);

        sanitizeLocationMockFlags(loc);
        return loc;
    }

    private boolean pushToLocationManager(
            String provider,
            double latitude,
            double longitude,
            double altitudeMeters,
            float speedMps,
            float accuracyMeters,
            float bearingDegrees,
            boolean bypassMockEnabled,
            boolean rtkEnabled,
            RtkMode rtkMode,
            int satellitesVisible,
            int satellitesUsed,
            float meanCn0DbHz,
            boolean safeModeEnabled,
            long wallTimeMs,
            long monotonicElapsedNanos
    ) {
        if (locationManager == null) return false;
        boolean isNetwork = LocationManager.NETWORK_PROVIDER.equals(provider);
        boolean isFusedProvider = Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER.equals(provider);
        boolean isRegistered = isNetwork
                ? networkTestProviderRegistered
                : (isFusedProvider ? fusedTestProviderRegistered : gpsTestProviderRegistered);
        try {
            if (!isRegistered) {
                registerTestProvider(provider);
            }
            Location loc = buildRealisticLocation(
                    provider, latitude, longitude, altitudeMeters, speedMps, accuracyMeters, bearingDegrees,
                    bypassMockEnabled, rtkEnabled, rtkMode, satellitesVisible, satellitesUsed, meanCn0DbHz,
                    safeModeEnabled, wallTimeMs, monotonicElapsedNanos
            );
            if (!isNetwork && !isFusedProvider) {
                lastInjectedAccuracyMeters = loc.getAccuracy();
                lastInjectedBearingDegrees = loc.getBearing();
                lastInjectedAltitudeMeters = loc.getAltitude();
                if (Build.VERSION.SDK_INT >= 26 && loc.hasVerticalAccuracy()) {
                    lastInjectedAltitudeAccuracyMeters = loc.getVerticalAccuracyMeters();
                }
            }
            locationManager.setTestProviderLocation(provider, loc);
            return true;
        } catch (IllegalArgumentException e) {
            // Coba daftar ulang jika provider dihapus sistem
            try {
                registerTestProvider(provider);
                Location loc = buildRealisticLocation(
                        provider, latitude, longitude, altitudeMeters, speedMps, accuracyMeters, bearingDegrees,
                        bypassMockEnabled, rtkEnabled, rtkMode, satellitesVisible, satellitesUsed, meanCn0DbHz,
                        safeModeEnabled, wallTimeMs, monotonicElapsedNanos
                );
                if (!isNetwork && !isFusedProvider) {
                    lastInjectedAccuracyMeters = loc.getAccuracy();
                    lastInjectedBearingDegrees = loc.getBearing();
                    lastInjectedAltitudeMeters = loc.getAltitude();
                    if (Build.VERSION.SDK_INT >= 26 && loc.hasVerticalAccuracy()) {
                        lastInjectedAltitudeAccuracyMeters = loc.getVerticalAccuracyMeters();
                    }
                }
                locationManager.setTestProviderLocation(provider, loc);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        } catch (Throwable ignored) {
            if (isNetwork) networkTestProviderRegistered = false;
            else if (isFusedProvider) fusedTestProviderRegistered = false;
            else gpsTestProviderRegistered = false;
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    @SuppressLint("WrongConstant")
    private void registerTestProvider(String provider) {
        removeProviderQuietly(provider);
        boolean isNetwork = LocationManager.NETWORK_PROVIDER.equals(provider);
        boolean isFusedProvider = Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER.equals(provider);

        if (Build.VERSION.SDK_INT >= 31) {
            ProviderProperties properties = new ProviderProperties.Builder()
                    .setHasNetworkRequirement(isNetwork)
                    .setHasSatelliteRequirement(!isNetwork)
                    .setHasCellRequirement(isNetwork)
                    .setHasMonetaryCost(false)
                    .setHasAltitudeSupport(!isNetwork)
                    .setHasSpeedSupport(!isNetwork)
                    .setHasBearingSupport(!isNetwork)
                    .setPowerUsage(isNetwork ? ProviderProperties.POWER_USAGE_LOW : ProviderProperties.POWER_USAGE_MEDIUM)
                    .setAccuracy(isNetwork ? ProviderProperties.ACCURACY_COARSE : ProviderProperties.ACCURACY_FINE)
                    .build();
            locationManager.addTestProvider(provider, properties);
        } else {
            locationManager.addTestProvider(
                    provider,
                    false, false, false, false,
                    !isNetwork, !isNetwork, !isNetwork,
                    Criteria.POWER_LOW,
                    isNetwork ? Criteria.ACCURACY_COARSE : Criteria.ACCURACY_FINE
            );
        }
        locationManager.setTestProviderEnabled(provider, true);

        if (isNetwork) {
            networkTestProviderRegistered = true;
        } else if (isFusedProvider) {
            fusedTestProviderRegistered = true;
        } else {
            gpsTestProviderRegistered = true;
        }
    }

    private void removeProviderQuietly(String provider) {
        if (locationManager == null) return;
        try {
            locationManager.removeTestProvider(provider);
        } catch (Throwable ignored) {
        }
    }

    @SuppressLint("MissingPermission")
    private void ensureFusedKeepAlive() {
        if (fusedLocationClient == null || fusedKeepAliveActive) return;
        try {
            if (fusedKeepAliveCallback == null) {
                fusedKeepAliveCallback = new LocationCallback() {
                    @Override
                    public void onLocationResult(LocationResult locationResult) {
                        // Keep-alive agar Play Services FLP pada device non-root tetap mengunci sesi mock
                    }
                };
            }
            LocationRequest req = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 500L)
                    .setMinUpdateIntervalMillis(250L)
                    .build();
            fusedLocationClient.requestLocationUpdates(req, fusedKeepAliveCallback, Looper.getMainLooper());
            fusedKeepAliveActive = true;
        } catch (Throwable ignored) {
            fusedKeepAliveActive = false;
        }
    }

    private void stopFusedKeepAlive() {
        if (fusedLocationClient != null && fusedKeepAliveCallback != null && fusedKeepAliveActive) {
            try {
                fusedLocationClient.removeLocationUpdates(fusedKeepAliveCallback);
            } catch (Throwable ignored) {
            }
        }
        fusedKeepAliveActive = false;
    }

    @SuppressLint("MissingPermission")
    public void stopBypassMock() {
        stopFusedKeepAlive();
        lastOwnMockStoppedElapsedMs = SystemClock.elapsedRealtime();
        if (fusedLocationClient != null) {
            try {
                Tasks.await(fusedLocationClient.setMockMode(false), 600L, TimeUnit.MILLISECONDS);
                Tasks.await(fusedLocationClient.flushLocations(), 500L, TimeUnit.MILLISECONDS);
            } catch (Throwable ignored) {
            }
            fusedMockActive = false;
        }
        removeProviderQuietly(LocationManager.GPS_PROVIDER);
        removeProviderQuietly(LocationManager.NETWORK_PROVIDER);
        if (Build.VERSION.SDK_INT >= 31) {
            removeProviderQuietly(LocationManager.FUSED_PROVIDER);
        }
        gpsTestProviderRegistered = false;
        networkTestProviderRegistered = false;
        fusedTestProviderRegistered = false;
        rootBypassApplied = false;
        lastFusedSuccess = false;
        lastGpsSuccess = false;
        lastNetworkSuccess = false;
        persistOwnMockTimestamps();
    }

    public long getLastOwnMockElapsedNanos() {
        return lastOwnMockElapsedNanos;
    }

    public long getLastOwnMockStoppedElapsedMs() {
        return lastOwnMockStoppedElapsedMs;
    }

    public boolean isLastFusedSuccess() {
        return lastFusedSuccess;
    }

    public boolean isLastGpsSuccess() {
        return lastGpsSuccess;
    }

    public boolean isLastNetworkSuccess() {
        return lastNetworkSuccess;
    }

    public boolean isLastLocalMockClean() {
        return lastLocalMockClean;
    }

    public float getLastInjectedAccuracyMeters() {
        return lastInjectedAccuracyMeters;
    }

    public float getLastInjectedBearingDegrees() {
        return lastInjectedBearingDegrees;
    }

    public double getLastInjectedAltitudeMeters() {
        return lastInjectedAltitudeMeters;
    }

    public float getLastInjectedAltitudeAccuracyMeters() {
        return lastInjectedAltitudeAccuracyMeters;
    }

    @SuppressWarnings("deprecation")
    public static boolean isMockLocationSelectedInDevOptions(Context context) {
        try {
            AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode = (Build.VERSION.SDK_INT >= 29)
                    ? appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.getPackageName())
                    : appOps.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private static double nextTriangularDouble(double min, double max) {
        double mid = (RANDOM.nextDouble() + RANDOM.nextDouble()) * 0.5;
        return min + (max - min) * mid;
    }

    private static float nextTriangularFloat(float min, float max) {
        float mid = (RANDOM.nextFloat() + RANDOM.nextFloat()) * 0.5f;
        return min + (max - min) * mid;
    }

    private static double round7Decimals(double val) {
        return Math.round(val * 10_000_000.0) / 10_000_000.0;
    }

    private static double clampDouble(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }

    private static float clampFloat(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
