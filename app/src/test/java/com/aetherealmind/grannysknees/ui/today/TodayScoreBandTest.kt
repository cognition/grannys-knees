package com.aetherealmind.grannysknees.ui.today

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class TodayScoreBandTest {
    @Test
    fun `every in-range score maps to the contract band`() {
        val expected = mapOf(
            -5 to TodayScoreBand.Easing,
            -4 to TodayScoreBand.Easing,
            -3 to TodayScoreBand.Easing,
            -2 to TodayScoreBand.Easing,
            -1 to TodayScoreBand.Steady,
            0 to TodayScoreBand.Steady,
            1 to TodayScoreBand.Steady,
            2 to TodayScoreBand.Noticeable,
            3 to TodayScoreBand.Rough,
            4 to TodayScoreBand.Rough,
            5 to TodayScoreBand.Stormy,
        )

        expected.forEach { (score, band) ->
            assertEquals("score $score", band, TodayScoreBand.forScore(score))
        }
    }

    @Test
    fun `bands span the whole range without gaps`() {
        val covered = TodayScoreBand.entries.flatMap { it.scores }.toSet()

        assertEquals((TodayScoreBand.MIN_SCORE..TodayScoreBand.MAX_SCORE).toSet(), covered)
    }

    @Test
    fun `out of range scores clamp into the supported window`() {
        assertEquals(TodayScoreBand.Easing, TodayScoreBand.forScore(-99))
        assertEquals(TodayScoreBand.Stormy, TodayScoreBand.forScore(99))
    }

    @Test
    fun `labels carry a sign except at zero`() {
        assertEquals("+2.1", TodayScoreBand.formatScore(BigDecimal("2.1")))
        assertEquals("\u22122.1", TodayScoreBand.formatScore(BigDecimal("-2.1")))
        assertEquals("0.0", TodayScoreBand.formatScore(BigDecimal("0.0")))
        assertEquals("0.0", TodayScoreBand.formatScore(BigDecimal("-0.04")))
    }
}
