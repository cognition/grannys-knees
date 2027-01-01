package com.aetherealmind.grannysknees.data

import com.aetherealmind.grannysknees.weather.FixtureSupport
import com.aetherealmind.grannysknees.weather.HourlyForecast
import com.aetherealmind.grannysknees.weather.OpenMeteoParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

/** Height and sensor bias must never look like weather. */
class LocalPressureBlendTest {
    @get:Rule
    val temporaryFolder: TemporaryFolder = TemporaryFolder()

    private val forecast: HourlyForecast =
        OpenMeteoParser.parse(FixtureSupport.inputBody("nominal"))

    /** Forecast surface pressure here is 1013.2 hPa, then 1011.8 an hour later. */
    private val now: Instant = Instant.ofEpochSecond(1_794_344_400L)
    private val hourPressure = 1013.2

    @Test
    fun `a first reading 100 m up only sets the gap`() {
        val result = evaluate(phone = hourPressure - 12.0, baseline = null)!!

        assertEquals(hourPressure, result.pressureHpa, TOLERANCE)
        assertEquals(-12.0, result.baseline.offsetHpa, TOLERANCE)
    }

    @Test
    fun `climbing between readings resets the gap instead of the score`() {
        val result = evaluate(phone = hourPressure - 12.0, baseline = baseline(0.5))!!

        assertEquals(hourPressure, result.pressureHpa, TOLERANCE)
        assertEquals(-12.0, result.baseline.offsetHpa, TOLERANCE)
    }

    @Test
    fun `going down is handled like going up`() {
        val result = evaluate(phone = hourPressure + 0.5, baseline = baseline(-12.0))!!

        assertEquals(hourPressure, result.pressureHpa, TOLERANCE)
        assertEquals(0.5, result.baseline.offsetHpa, TOLERANCE)
    }

    @Test
    fun `a small departure at the same height still refines the hour`() {
        val usual = baseline(-12.0)
        val result = evaluate(phone = hourPressure - 13.0, baseline = usual)!!

        assertEquals(hourPressure - 0.3, result.pressureHpa, TOLERANCE)
        assertEquals(usual, result.baseline)
    }

    @Test
    fun `evaluating the same reading twice gives the same answer`() {
        val first = evaluate(phone = hourPressure - 12.0, baseline = baseline(0.0))!!
        val second = evaluate(phone = hourPressure - 12.0, baseline = first.baseline)!!

        assertEquals(first, second)
    }

    @Test
    fun `a front between hours is not mistaken for a gap`() {
        val halfPast = now.plusSeconds(30 * 60)
        val result = LocalPressureBlend.evaluate(
            forecast = forecast,
            reading = LocalPressureReading(1012.5, halfPast),
            baseline = baseline(0.0),
            now = halfPast,
        )!!

        assertEquals(hourPressure, result.pressureHpa, TOLERANCE)
    }

    @Test
    fun `an old gap or another city's gap is measured again`() {
        val old = baseline(-1.0).copy(
            recordedAt = now.minusSeconds(LocalPressureBlend.MAX_BASELINE_AGE_SECONDS + 1),
        )
        val elsewhere = baseline(-1.0).copy(latitude = 51.05)

        listOf(old, elsewhere).forEach { stale ->
            val result = evaluate(phone = hourPressure, baseline = stale)!!
            assertEquals(hourPressure, result.pressureHpa, TOLERANCE)
            assertEquals(0.0, result.baseline.offsetHpa, TOLERANCE)
        }
    }

    @Test
    fun `missing or stale readings do not refine anything`() {
        assertNull(LocalPressureBlend.evaluate(forecast, null, null, now))
        val stale = LocalPressureReading(
            hourPressure,
            now.minusSeconds(LocalPressureBlend.MAX_READING_AGE_SECONDS + 1),
        )
        assertNull(LocalPressureBlend.evaluate(forecast, stale, null, now))
    }

    @Test
    fun `the gap survives a restart and a corrupt file is ignored`() {
        val file = temporaryFolder.newFile("baseline.json")
        val usual = baseline(-12.0)
        LocalPressureBaselineStore(file).write(usual)
        assertEquals(usual, LocalPressureBaselineStore(file).read())

        file.writeText("not json")
        assertNull(LocalPressureBaselineStore(file).read())
    }

    @Test
    fun `a gap that cannot be saved does not throw`() {
        val blocker = temporaryFolder.newFile("not-a-folder")
        val store = LocalPressureBaselineStore(java.io.File(blocker, "baseline.json"))

        store.write(baseline(-12.0))
        assertNull(store.read())
    }

    private fun evaluate(phone: Double, baseline: LocalPressureBaseline?) =
        LocalPressureBlend.evaluate(
            forecast = forecast,
            reading = LocalPressureReading(phone, now),
            baseline = baseline,
            now = now,
        ).also { assertNotNull(it) }

    private fun baseline(offset: Double) = LocalPressureBaseline(
        offsetHpa = offset,
        recordedAt = now.minusSeconds(3600),
        latitude = forecast.location.latitude,
        longitude = forecast.location.longitude,
    )

    private companion object {
        const val TOLERANCE = 1e-6
    }
}
