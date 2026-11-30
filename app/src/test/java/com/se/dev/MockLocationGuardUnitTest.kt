package com.se.dev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MockLocationGuardUnitTest {

    @Test
    fun `isWallClockDrifted detects forward and backward time tamper`() {
        val anchorWall = 1_700_000_000_000L
        val anchorElapsed = 10_000L

        assertFalse(
            MockLocationGuard.isWallClockDrifted(
                anchorWallMs = anchorWall,
                anchorElapsedMs = anchorElapsed,
                currentWallMs = anchorWall + 2_000L,
                currentElapsedMs = anchorElapsed + 1_900L
            )
        )

        assertTrue(
            MockLocationGuard.isWallClockDrifted(
                anchorWallMs = anchorWall,
                anchorElapsedMs = anchorElapsed,
                currentWallMs = anchorWall + 20_000L,
                currentElapsedMs = anchorElapsed + 1_000L
            )
        )

        assertTrue(
            MockLocationGuard.isWallClockDrifted(
                anchorWallMs = anchorWall,
                anchorElapsedMs = anchorElapsed,
                currentWallMs = anchorWall - 10_000L,
                currentElapsedMs = anchorElapsed + 2_000L
            )
        )
    }

    @Test
    fun `guard security exceptions carry expected codes and categories`() {
        val fakeGps = FakeGpsDetectedException("fake gps")
        val timeTamper = TimeTamperDetectedException("time tamper")
        val rootAttempt = RootAttemptDetectedException("root attempt")
        val nonRootMock = NonRootMockAttemptException("non-root mock")

        assertEquals("ERR_FAKE_GPS", fakeGps.code)
        assertEquals(GuardCategory.FAKE_GPS, fakeGps.category)

        assertEquals("ERR_TIME_TAMPER", timeTamper.code)
        assertEquals(GuardCategory.TIME_TAMPER, timeTamper.category)

        assertEquals("ERR_ROOT_ATTEMPT", rootAttempt.code)
        assertEquals(GuardCategory.ROOT_ATTEMPT, rootAttempt.category)

        assertEquals("ERR_NON_ROOT_MOCK", nonRootMock.code)
        assertEquals(GuardCategory.NON_ROOT_MOCK_ATTEMPT, nonRootMock.category)
    }

    @Test
    fun `isSameBootClockDrifted handles reboot reset and detects same-boot drift`() {
        val savedWall = 1_750_000_000_000L
        val savedElapsed = 50_000L

        // Rebooted: currentElapsed < savedElapsed must NOT be treated as clock tamper
        assertFalse(
            MockLocationGuard.isSameBootClockDrifted(
                savedWallMs = savedWall,
                savedElapsedMs = savedElapsed,
                currentWallMs = savedWall + 300_000L,
                currentElapsedMs = 5_000L
            )
        )

        // Same boot with real clock manipulation
        assertTrue(
            MockLocationGuard.isSameBootClockDrifted(
                savedWallMs = savedWall,
                savedElapsedMs = savedElapsed,
                currentWallMs = savedWall + 90_000L,
                currentElapsedMs = savedElapsed + 2_000L
            )
        )
    }

    @Test
    fun `isBackdatedBeforeBuild detects clock set before OS build timestamp`() {
        val buildTime = 1_750_000_000_000L
        assertTrue(MockLocationGuard.isBackdatedBeforeBuild(buildTime - 172_800_000L, buildTime))
        assertFalse(MockLocationGuard.isBackdatedBeforeBuild(buildTime + 1_000L, buildTime))
    }

    @Test
    fun `isOwnStoppedMockTimestamp ignores own cached mock but catches newer external mock`() {
        val ownMaxNanos = 500_000_000_000L
        val stoppedAtMs = 500_000L

        // Never started GeoMock -> external mock must be detected
        assertFalse(
            MockLocationGuard.isOwnStoppedMockTimestamp(
                ownMaxNanos = 0L,
                stoppedAtMs = 0L,
                locElapsedNanos = ownMaxNanos,
                currentElapsedMs = stoppedAtMs + 1_000L
            )
        )

        // Cached LastKnownLocation from GeoMock's just-stopped session -> ignored
        assertTrue(
            MockLocationGuard.isOwnStoppedMockTimestamp(
                ownMaxNanos = ownMaxNanos,
                stoppedAtMs = stoppedAtMs,
                locElapsedNanos = ownMaxNanos,
                currentElapsedMs = stoppedAtMs + 3_000L
            )
        )

        // Newer external fake-GPS injection 15 seconds after stopping -> detected
        assertFalse(
            MockLocationGuard.isOwnStoppedMockTimestamp(
                ownMaxNanos = ownMaxNanos,
                stoppedAtMs = stoppedAtMs,
                locElapsedNanos = ownMaxNanos + 15_000_000_000L,
                currentElapsedMs = stoppedAtMs + 15_000L
            )
        )
    }
}
