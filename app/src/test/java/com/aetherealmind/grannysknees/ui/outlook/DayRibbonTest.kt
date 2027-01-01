package com.aetherealmind.grannysknees.ui.outlook

import com.aetherealmind.grannysknees.ui.theme.IndexColoursDark
import com.aetherealmind.grannysknees.ui.theme.IndexColoursLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Day ribbon colouring: one two-sided ramp shared by every day.
 */
class DayRibbonTest {
    @Test
    fun `ribbon is slate at zero and takes each side's colour away from it`() {
        listOf(IndexColoursLight, IndexColoursDark).forEach { colours ->
            assertEquals(colours.steady, scoreRibbonColour(0f, colours))
            assertEquals(colours.relief, scoreRibbonColour(-5f, colours))
            assertEquals(colours.provocation, scoreRibbonColour(5f, colours))
            assertNotEquals(scoreRibbonColour(-1f, colours), scoreRibbonColour(1f, colours))
        }
    }

    @Test
    fun `smooth resampling keeps tip and end scores near the source`() {
        val scores = listOf(3f, 7f, 4f)
        val smoothed = smoothScores(
            scores = scores,
            sampleCount = 9,
            blurPasses = 1,
        )

        assertEquals(9, smoothed.size)
        assertEquals(scores.first(), smoothed.first(), 1.5f)
        assertEquals(scores.last(), smoothed.last(), 1.5f)
    }

    @Test
    fun `blur softens a sharp spike without changing length`() {
        val blurred = blurScores(listOf(4f, 10f, 4f), passes = 2)

        assertEquals(3, blurred.size)
        assertTrue(blurred[1] < 10f)
        assertTrue(blurred[1] > blurred[0])
    }
}
