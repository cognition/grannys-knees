package com.aetherealmind.grannysknees.index

/**
 * Versioned weights for the slope-index scorer (`docs/contracts/slope-index.md`).
 *
 * Defaults match `scripts/slope_index.py`. Do not change constants silently —
 * bump [configVersion] when tuning.
 */
internal data class SlopeIndexConfig(
    /** Steady weather. Below is easing, above is provocative. */
    val baseline: Double = 0.0,
    /** Gain on the summed partial terms; widens the spread around [baseline]. */
    val reach: Double = 1.5,
    val pressureW: Double = 9.0 / 177.8,
    val coolW: Double = 0.50,
    /** Relief per °C/h of warming; subtracted from the score. */
    val warmW: Double = 0.25,
    val humidW: Double = 0.25,
    val gapW: Double = 0.25,
    val gapClamp: Double = 1.0,
    val deadbandT: Double = 0.0,
    val deadbandH: Double = 0.0,
    val deadbandG: Double = 0.0,
    val lo: Double = -5.0,
    val hi: Double = 5.0,
    val configVersion: String = CONFIG_VERSION,
) {
    companion object {
        const val CONFIG_VERSION: String = "slope-config/2.0.0"

        val DEFAULT: SlopeIndexConfig = SlopeIndexConfig()
    }
}
