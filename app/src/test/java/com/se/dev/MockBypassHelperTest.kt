package com.se.dev

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MockBypassHelperTest {

    @Test
    fun `sanitizeLocationMockFlags clears local mock flag and mock extras`() {
        val loc = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = -6.175392
            longitude = 106.827153
            isMock = true
            extras = Bundle().apply {
                putBoolean("mockLocation", true)
                putBoolean("isMock", true)
                putBoolean("isMockLocation", true)
                putString("fromMockProvider", "true")
                putString("spoofLocation", "true")
                putInt("satellites", 14)
            }
        }

        assertTrue(MockBypassHelper.isLocationMarkedMock(loc))

        MockBypassHelper.sanitizeLocationMockFlags(loc)

        assertFalse(MockBypassHelper.isLocationMarkedMock(loc))
        assertFalse(loc.isMock)
        assertNotNull(loc.extras)
        assertFalse(loc.extras!!.containsKey("mockLocation"))
        assertFalse(loc.extras!!.containsKey("isMock"))
        assertFalse(loc.extras!!.containsKey("isMockLocation"))
        assertFalse(loc.extras!!.containsKey("fromMockProvider"))
        assertFalse(loc.extras!!.containsKey("spoofLocation"))
        assertEquals(14, loc.extras!!.getInt("satellites"))
    }

    @Test
    fun `buildRealisticLocation produces unsuspicious AOSP telemetry and sanitized mock state`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = MockBypassHelper(context, null)

        val loc = helper.buildRealisticLocation(
            LocationManager.GPS_PROVIDER,
            -6.175392,
            106.827153,
            48.5,
            0.0f,
            0.02f,
            0.0f,
            true,
            true,
            MockBypassHelper.RtkMode.RTK_FIX,
            22,
            18,
            39.5f
        )

        assertFalse(MockBypassHelper.isLocationMarkedMock(loc))
        assertFalse(loc.isMock)
        assertTrue(loc.hasAltitude())
        assertTrue(loc.hasMslAltitude())
        assertNotNull(loc.extras)
        assertTrue(loc.extras!!.getInt("satellites") >= 6)
        assertTrue(loc.extras!!.getInt("satellitesUsedInFix") >= 1)
    }

    @Test
    fun `pushBypassMockLocation injects into GPS and Network providers when permissions granted`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            "android.permission.ACCESS_MOCK_LOCATION"
        )
        val appOps = app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        Shadows.shadowOf(appOps).setMode(
            AppOpsManager.OPSTR_MOCK_LOCATION,
            Process.myUid(),
            app.packageName,
            AppOpsManager.MODE_ALLOWED
        )

        assertTrue(MockBypassHelper.isMockLocationSelectedInDevOptions(app))

        val helper = MockBypassHelper(app, null)
        val pushed = helper.pushBypassMockLocation(
            -6.175392,
            106.827153,
            52.0,
            0.0f,
            0.02f,
            0.0f,
            true,
            true,
            MockBypassHelper.RtkMode.RTK_FIX,
            22,
            18,
            39.5f
        )

        assertTrue(pushed)
        assertTrue(locationManagerProvidersContainGps(app))

        helper.stopBypassMock()
    }

    private fun locationManagerProvidersContainGps(context: Context): Boolean {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)
    }
}
