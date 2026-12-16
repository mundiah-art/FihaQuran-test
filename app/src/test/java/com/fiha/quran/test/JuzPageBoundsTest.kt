package com.fiha.quran.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

internal class JuzPageBoundsTest {

    @Test
    fun `When computing juzPageBounds for Juz 1 then page 1 maps to offset 0 and page 21 maps to offset 20`() {
        val sut = juzPageBounds(1)

        assertEquals(1, sut.firstAbsPage)
        assertEquals(21, sut.lastAbsPage)
        assertEquals(0, sut.minPageInJuz)
        assertEquals(20, sut.maxPageInJuz)
        assertEquals(0, sut.absPageToJuzOffset(1))
        assertEquals(1, sut.absPageToJuzOffset(2))
        assertEquals(20, sut.absPageToJuzOffset(21))
    }

    @Test
    fun `When computing juzPageBounds for Juz 2 through 29 then each juz spans exactly 20 pages`() {
        for (juz in 2..29) {
            val sut = juzPageBounds(juz)
            assertEquals(1, sut.minPageInJuz, "Juz $juz minPageInJuz")
            assertEquals(20, sut.maxPageInJuz, "Juz $juz maxPageInJuz")
        }
    }

    @Test
    fun `When computing juzPageBounds for Juz 30 then it spans pages 582 to 604`() {
        val sut = juzPageBounds(30)

        assertEquals(582, sut.firstAbsPage)
        assertEquals(604, sut.lastAbsPage)
        assertEquals(1, sut.minPageInJuz)
        assertEquals(23, sut.maxPageInJuz)
    }

    @TestFactory
    fun `When converting integers to Arabic digits then Eastern Arabic numerals are returned`() = listOf(
        0 to "٠",
        1 to "١",
        20 to "٢٠",
        604 to "٦٠٤",
    ).map { (input, expected) ->
        dynamicTest("$input -> $expected") {
            val actual = input.toArabicDigits()
            assertEquals(expected, actual)
        }
    }

    @Test
    fun `When formatting bytes as megabytes then one decimal place is formatted`() {
        val actual = formatMb(2L * 1_048_576L + 524_288L)
        assertEquals("2.5 MB", actual)
    }
}
