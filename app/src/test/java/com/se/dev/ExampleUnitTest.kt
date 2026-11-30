package com.se.dev

import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun mandatoryDecimal_rejectsIntegers_andFormatsSevenDecimals() {
    assertNull(MockLocationViewModel.parseMandatoryDecimalCoord("-6", -90.0, 90.0))
    assertNull(MockLocationViewModel.parseMandatoryDecimalCoord("106.", -180.0, 180.0))
    assertNull(MockLocationViewModel.parseMandatoryDecimalCoord("-95.1234567", -90.0, 90.0))

    val lat = MockLocationViewModel.parseMandatoryDecimalCoord("-6,175392", -90.0, 90.0)
    assertNotNull(lat)
    assertEquals("-6.1753920", MockLocationViewModel.format7(lat!!))
    assertEquals("106.8271535", MockLocationViewModel.format7(106.82715349))
  }

  @Test
  fun safeOffset1To3Meters_andMotionModes_areValid() {
    val anchorLat = -6.1753920
    val anchorLng = 106.8271530
    val (nextLat, nextLng) = MockLocationViewModel.computeOffsetMeters(anchorLat, anchorLng, 1.0, 2.2)
    val dist = MockLocationViewModel.distanceMetersBetween(anchorLat, anchorLng, nextLat, nextLng)
    assertTrue("Expected 1.0..3.0m offset, got $dist", dist in 0.95..3.05)

    assertNotNull(
      MockLocationViewModel.parseMandatoryDecimalCoord(
        MockLocationViewModel.format7(nextLat),
        -90.0,
        90.0
      )
    )
    val state = MockLocationUiState(safeModeEnabled = true, randomCoordinatesEnabled = false)
    assertTrue(state.safeModeEnabled)
    assertFalse(state.randomCoordinatesEnabled)
    assertTrue(state.isHookSafe)
    assertFalse(state.showGuardPopupDialog)

    val place = PlaceSearchResult(
      name = "Monas",
      address = "Gambir, Jakarta Pusat",
      latitude = MockLocationViewModel.round7(-6.1753924),
      longitude = MockLocationViewModel.round7(106.8271528)
    )
    assertEquals("Monas", place.name)
    assertEquals("-6.1753924", MockLocationViewModel.format7(place.latitude))
  }

  @Test
  fun random1mOffset_staysWithinOneMeterOfChosenDestination() {
    val anchorLat = -6.1753920
    val anchorLng = 106.8271530
    for (i in 0..10) {
      val angle = i * 0.6
      val factor = i / 10.0
      val (nextLat, nextLng) = MockLocationViewModel.computeRandom1mOffset(anchorLat, anchorLng, angle, factor)
      val dist = MockLocationViewModel.distanceMetersBetween(anchorLat, anchorLng, nextLat, nextLng)
      assertTrue("Expected offset <= 1.05m from chosen destination, got $dist", dist in 0.30..1.05)
    }
  }

  @Test
  fun safeModeManualDecimal_parsesCommaAndDot_andRespectsBlankAuto() {
    assertNull(MockLocationViewModel.parseOptionalDecimal("", 0.01, 500.0))
    assertNull(MockLocationViewModel.parseOptionalDecimal("   ", 0.01, 500.0))
    assertNull(MockLocationViewModel.parseOptionalDecimal("-", -500.0, 20000.0))

    assertEquals(1.75, MockLocationViewModel.parseOptionalDecimal("1,75", 0.01, 500.0)!!, 0.0001)
    assertEquals(180.5, MockLocationViewModel.parseOptionalDecimal("180.5", 0.0, 360.0)!!, 0.0001)
    assertEquals(-12.25, MockLocationViewModel.parseOptionalDecimal("-12,25", -500.0, 20000.0)!!, 0.0001)
    assertEquals(0.01, MockLocationViewModel.parseOptionalDecimal("0.0001", 0.01, 500.0)!!, 0.0001)

    assertEquals("12.34", MockLocationViewModel.normalizeDecimalFilter("12,3.4a", allowNegative = false))
    assertEquals("-45.6", MockLocationViewModel.normalizeDecimalFilter("-4-5,6", allowNegative = true))
    assertEquals("1.00", MockLocationViewModel.formatSafeFieldDecimal(1.0, 2))
    assertEquals("274.5", MockLocationViewModel.formatSafeFieldDecimal(274.52, 1))
  }
}
