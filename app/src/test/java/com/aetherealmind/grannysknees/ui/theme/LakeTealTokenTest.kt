package com.aetherealmind.grannysknees.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DE-01: locked lake-teal / soft-navy tokens must not drift back to cream paper
 * or purple brand accents.
 */
class LakeTealTokenTest {
    @Test
    fun `light primary is lake teal`() {
        assertEquals(Color(0xFF0E7C86), BrandColours.LakeTeal)
    }

    @Test
    fun `light ground is cool paper not cream scrapbook`() {
        assertEquals(Color(0xFFF4F8F9), BrandColours.CoolPaper)
        assertNotEquals(Color(0xFFF6E7D4), BrandColours.CoolPaper)
    }

    @Test
    fun `dark primary is mint teal on soft navy`() {
        assertEquals(Color(0xFF7FE0E8), BrandColours.MintTeal)
        assertEquals(Color(0xFF152033), BrandColours.SoftNavy)
        assertNotEquals(Color(0xFF161310), BrandColours.SoftNavy)
    }

    @Test
    fun `rough uses coral secondary not brand primary`() {
        assertEquals(Color(0xFFC24E2D), BrandColours.Rough)
        assertNotEquals(BrandColours.LakeTeal, BrandColours.Rough)
        assertNotEquals(Color(0xFF6B4C9A), BrandColours.LakeTeal)
        assertNotEquals(Color(0xFF6B4C9A), BrandColours.MintTeal)
    }

    @Test
    fun `index colours meet text contrast on the surfaces they sit on`() {
        val light = IndexColoursLight
        val dark = IndexColoursDark
        val personalLight = PersonalIndexColoursLight
        val personalDark = PersonalIndexColoursDark
        listOf(
            light.relief to BrandColours.CoolPaper,
            light.relief to BrandColours.LakeTealWell,
            light.onRelief to light.relief,
            light.provocation to BrandColours.CoolPaper,
            light.provocation to BrandColours.LakeTealWell,
            light.provocation to light.provocationWell,
            light.onProvocation to light.provocation,
            dark.relief to BrandColours.SoftNavy,
            dark.relief to BrandColours.SoftNavyRaised,
            dark.onRelief to dark.relief,
            dark.provocation to BrandColours.SoftNavy,
            dark.provocation to BrandColours.SoftNavyRaised,
            dark.provocation to dark.provocationWell,
            dark.onProvocation to dark.provocation,
            personalLight.relief to BrandColours.CoolPaper,
            personalLight.relief to BrandColours.LakeTealWell,
            personalLight.provocation to BrandColours.CoolPaper,
            personalLight.provocation to BrandColours.LakeTealWell,
            personalDark.relief to BrandColours.SoftNavy,
            personalDark.relief to BrandColours.SoftNavyRaised,
            personalDark.provocation to BrandColours.SoftNavy,
            personalDark.provocation to BrandColours.SoftNavyRaised,
        ).forEach { (text, ground) ->
            val ratio = contrast(text, ground)
            assertTrue("$text on $ground is $ratio", ratio >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dim, bright) = listOf(a.luminance(), b.luminance()).sorted()
        return (bright + 0.05f) / (dim + 0.05f)
    }
}
