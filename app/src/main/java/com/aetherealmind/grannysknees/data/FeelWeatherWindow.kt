package com.aetherealmind.grannysknees.data

import com.aetherealmind.grannysknees.index.HourIndex
import com.aetherealmind.grannysknees.index.HourStatus
import java.time.Duration
import java.time.Instant

/**
 * Builds a [FeelWeatherCapture] from scored Standard hours around a Feel save.
 */
internal object FeelWeatherWindow {

    /** Hours included on each side of the report time. */
    val HALF_WINDOW: Duration = Duration.ofHours(3)

    /** Puts the −5..+5 index on the 0–10 rating scale that Feel compares it with. */
    const val RATING_SCALE_OFFSET: Double = 5.0

    /**
     * Mean AVAILABLE index in [T−3h, T+3h], on the 0–10 rating scale, plus
     * nearest-hour slope drivers.
     *
     * Pressure uses the 12 h net change ([HourIndex.pressureTrend3hHpa] / dP12).
     * Humidity and temperature use the four-hour slopes on [HourIndex.subScores].
     */
    fun capture(
        hours: List<HourIndex>,
        at: Instant,
    ): FeelWeatherCapture {
        val centreEpoch = at.epochSecond
        val start = centreEpoch - HALF_WINDOW.seconds
        val end = centreEpoch + HALF_WINDOW.seconds
        val inWindow = hours.filter { hour ->
            hour.status == HourStatus.AVAILABLE &&
                hour.indexScore != null &&
                hour.epoch in start..end
        }
        val windowMean = if (inWindow.isEmpty()) {
            null
        } else {
            inWindow.map { it.indexScore!!.toDouble() }.average() + RATING_SCALE_OFFSET
        }
        val nearest = hours
            .filter { it.status == HourStatus.AVAILABLE }
            .minByOrNull { hour -> kotlin.math.abs(hour.epoch - centreEpoch) }
        return FeelWeatherCapture(
            weatherWindowMean = windowMean,
            deltaPressure = nearest?.pressureTrend3hHpa?.toDouble(),
            deltaHumidity = nearest?.subScores?.humidity?.toDouble(),
            deltaTemperature = nearest?.subScores?.temperature?.toDouble(),
        )
    }
}
