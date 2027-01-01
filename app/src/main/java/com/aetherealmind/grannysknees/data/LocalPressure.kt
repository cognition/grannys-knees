package com.aetherealmind.grannysknees.data

import com.aetherealmind.grannysknees.weather.HourlyForecast
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** A recent phone barometer sample, stored only on the device. */
internal data class LocalPressureReading(
    val pressureHpa: Double,
    val recordedAt: Instant,
)

/** Small, best-effort local store for the latest barometer sample. */
internal class LocalPressureStore(
    private val file: File,
    private val json: Json = Json,
) {
    fun read(): LocalPressureReading? {
        return try {
            if (!file.exists()) return null
            val root = json.parseToJsonElement(file.readText()).jsonObject
            val pressure = root["pressureHpa"]?.jsonPrimitive?.doubleOrNull ?: return null
            val epoch = root["recordedAtEpoch"]?.jsonPrimitive?.longOrNull ?: return null
            if (!pressure.isFinite() || pressure <= 0.0) null
            else LocalPressureReading(pressure, Instant.ofEpochSecond(epoch))
        } catch (_: Exception) {
            null
        }
    }

    fun write(reading: LocalPressureReading) {
        val payload = buildJsonObject {
            put("pressureHpa", reading.pressureHpa)
            put("recordedAtEpoch", reading.recordedAt.epochSecond)
        }.toString()
        AtomicFileWriter.writeText(file, payload)
    }
}

/**
 * Usual gap between this phone and the forecast at one height.
 *
 * The gap combines the phone's height above or below the forecast elevation
 * with its sensor bias. Neither is weather, so neither may move the score.
 */
internal data class LocalPressureBaseline(
    val offsetHpa: Double,
    val recordedAt: Instant,
    val latitude: Double,
    val longitude: Double,
)

/** Small, best-effort local store for the latest [LocalPressureBaseline]. */
internal class LocalPressureBaselineStore(
    private val file: File,
    private val json: Json = Json,
) {
    fun read(): LocalPressureBaseline? {
        return try {
            if (!file.exists()) return null
            val root = json.parseToJsonElement(file.readText()).jsonObject
            val offset = root["offsetHpa"]?.jsonPrimitive?.doubleOrNull ?: return null
            val epoch = root["recordedAtEpoch"]?.jsonPrimitive?.longOrNull ?: return null
            val latitude = root["latitude"]?.jsonPrimitive?.doubleOrNull ?: return null
            val longitude = root["longitude"]?.jsonPrimitive?.doubleOrNull ?: return null
            if (!offset.isFinite()) null
            else LocalPressureBaseline(
                offsetHpa = offset,
                recordedAt = Instant.ofEpochSecond(epoch),
                latitude = latitude,
                longitude = longitude,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun write(baseline: LocalPressureBaseline) {
        val payload = buildJsonObject {
            put("offsetHpa", baseline.offsetHpa)
            put("recordedAtEpoch", baseline.recordedAt.epochSecond)
            put("latitude", baseline.latitude)
            put("longitude", baseline.longitude)
        }.toString()
        try {
            AtomicFileWriter.writeText(file, payload)
        } catch (_: IOException) {
            // The gap is measured again next time; never fail the screen for it.
        }
    }
}

/**
 * Refines only the nearest forecast hour with a recent local pressure reading.
 * The forecast remains the source for future hours; this avoids pretending a
 * single phone reading can predict the whole day.
 *
 * A raw phone reading is never mixed with the forecast. Pressure falls about
 * 12 hPa per 100 m climbed, so a phone up a hill or a tower would otherwise
 * look like a storm. Only movement away from the phone's usual gap to the
 * forecast counts, and a jump too large to be forecast error is treated as a
 * change of height and becomes the new gap.
 */
internal object LocalPressureBlend {
    const val LOCAL_WEIGHT: Double = 0.30
    const val MAX_READING_AGE_SECONDS: Long = 30 * 60
    const val MAX_FORECAST_DISTANCE_SECONDS: Long = 90 * 60

    /** A larger departure from the usual gap (about 17 m of height) is not weather. */
    const val MAX_WEATHER_DEPARTURE_HPA: Double = 2.0

    /** An older gap may hide sensor drift, so it is measured again. */
    const val MAX_BASELINE_AGE_SECONDS: Long = 24 * 60 * 60

    /**
     * @property pressureHpa pressure for the nearest forecast hour.
     * @property baseline gap to keep for the next evaluation.
     */
    data class Result(
        val pressureHpa: Double,
        val baseline: LocalPressureBaseline,
    )

    /** Null when the reading or forecast cannot support a refinement. */
    fun evaluate(
        forecast: HourlyForecast,
        reading: LocalPressureReading?,
        baseline: LocalPressureBaseline?,
        now: Instant,
    ): Result? {
        if (reading == null) return null
        if (now.epochSecond - reading.recordedAt.epochSecond !in 0..MAX_READING_AGE_SECONDS) {
            return null
        }
        val hour = forecast.hours.minByOrNull { abs(it.epoch - now.epochSecond) } ?: return null
        if (abs(hour.epoch - now.epochSecond) > MAX_FORECAST_DISTANCE_SECONDS) return null
        val hourPressure = hour.surfacePressure ?: return null
        val forecastAtReading =
            forecastPressureAt(forecast, reading.recordedAt.epochSecond) ?: return null

        val offset = reading.pressureHpa - forecastAtReading
        val usable = baseline?.takeIf { it.appliesTo(forecast, reading.recordedAt) }
        val departure = usable?.let { offset - it.offsetHpa }
        if (departure == null || abs(departure) > MAX_WEATHER_DEPARTURE_HPA) {
            return Result(
                pressureHpa = hourPressure,
                baseline = LocalPressureBaseline(
                    offsetHpa = offset,
                    recordedAt = reading.recordedAt,
                    latitude = forecast.location.latitude,
                    longitude = forecast.location.longitude,
                ),
            )
        }
        return Result(
            pressureHpa = hourPressure + (LOCAL_WEIGHT * departure),
            baseline = usable,
        )
    }

    private fun LocalPressureBaseline.appliesTo(
        forecast: HourlyForecast,
        at: Instant,
    ): Boolean = latitude == forecast.location.latitude &&
        longitude == forecast.location.longitude &&
        at.epochSecond - recordedAt.epochSecond in 0..MAX_BASELINE_AGE_SECONDS

    /**
     * Forecast pressure at [epoch], interpolated between the hours around it so
     * a fast front is not mistaken for a gap. Null when either hour is missing.
     */
    private fun forecastPressureAt(forecast: HourlyForecast, epoch: Long): Double? {
        val before = forecast.hours.lastOrNull { it.epoch <= epoch } ?: return null
        val start = before.surfacePressure ?: return null
        if (before.epoch == epoch) return start
        val after = forecast.hours.firstOrNull { it.epoch > epoch } ?: return null
        val end = after.surfacePressure ?: return null
        val share = (epoch - before.epoch).toDouble() / (after.epoch - before.epoch)
        return start + ((end - start) * share)
    }
}
