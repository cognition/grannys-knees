package com.aetherealmind.grannysknees.ui.today

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Presentational −5..+5 band for the experimental knee-weather index.
 *
 * The labels mirror the display bands in `docs/contracts/slope-index.md`.
 * This type is a UI concern only: it performs no scoring and makes no medical
 * claim. The underlying score is produced elsewhere (T04); here it is purely
 * fake/injected data used to lay the screen out.
 */
internal enum class TodayScoreBand(val scores: IntRange) {
    Easing(-5..-2),
    Steady(-1..1),
    Noticeable(2..2),
    Rough(3..4),
    Stormy(5..5),
    ;

    internal companion object {
        /** Lowest value of the index: weather easing fast. */
        const val MIN_SCORE: Int = -5

        /** Highest value of the index: weather at its most provocative. */
        const val MAX_SCORE: Int = 5

        private val ONE_DP = 1

        /**
         * Formats the index for on-screen use: one decimal with its sign, and
         * no sign on zero.
         */
        fun formatScore(score: BigDecimal): String {
            val rounded = score.setScale(ONE_DP, RoundingMode.HALF_UP)
            val sign = when (rounded.signum()) {
                1 -> "+"
                -1 -> "\u2212"
                else -> ""
            }
            return sign + rounded.abs().toPlainString()
        }

        /**
         * Map a whole-number score to its display band.
         *
         * Out-of-range input is clamped into the supported window so the
         * UI always has a band to show, even when handed unexpected fake data.
         */
        fun forScore(score: Int): TodayScoreBand {
            val clamped = score.coerceIn(MIN_SCORE, MAX_SCORE)
            return entries.first { clamped in it.scores }
        }

        /**
         * Map a one-decimal index to its band via half-up whole number.
         */
        fun forScore(score: BigDecimal): TodayScoreBand =
            forScore(score.setScale(0, RoundingMode.HALF_UP).intValueExact())
    }
}

