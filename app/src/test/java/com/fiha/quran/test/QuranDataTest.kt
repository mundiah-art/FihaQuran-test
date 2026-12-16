package com.fiha.quran.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

internal class QuranDataTest {

    private val sut = QuranData

    @Test
    fun `When inspecting metadata then there are 114 surahs and 30 juz across 604 pages`() {
        assertEquals(604, sut.TOTAL_PAGES)
        assertEquals(114, sut.SURAHS.size)
        assertEquals(30, sut.JUZ_START_PAGE.size)
        assertEquals(30, sut.JUZ_HEADERS.size)
        assertEquals(30, sut.ARABIC_JUZ_TITLES.size)
        assertEquals(114, sut.ARABIC_SURAH_NAMES.size)
        assertEquals(144, sut.INTERLEAVED_SURAH_AND_JUZ.size)
    }

    @Test
    fun `When querying Arabic juz and surah calligraphy titles then expected Arabic labels are returned`() {
        assertEquals("الجزء الأول", sut.arabicJuzTitle(1))
        assertEquals("الجزء الثلاثون", sut.arabicJuzTitle(30))
        assertEquals("سورة الفاتحة", sut.arabicSurahTitle(1))
        assertEquals("سورة البقرة", sut.arabicSurahTitle(2))
        assertEquals("سورة الناس", sut.arabicSurahTitle(114))
    }

    @Test
    fun `When inspecting fallback Rub al-Hizb data then Juz 1 has 8 quarters across Hizb 1 and Hizb 2`() {
        val juz1 = sut.FALLBACK_RUB_PREVIEW.filter { it.juz == 1 }
        assertEquals(8, juz1.size)
        assertEquals(listOf(0, 1, 2, 3, 0, 1, 2, 3), juz1.map { it.quarter })
        assertEquals(listOf(1, 1, 1, 1, 2, 2, 2, 2), juz1.map { it.hizb })
        assertEquals(1, juz1.first().page)
        assertEquals(19, juz1.last().page)
    }

    @Test
    fun `When inspecting interleaved list then JuzHeader precedes SurahItem on the same page`() {
        val firstItem = sut.INTERLEAVED_SURAH_AND_JUZ[0]
        val secondItem = sut.INTERLEAVED_SURAH_AND_JUZ[1]

        assertTrue(firstItem is QuranListItem.JuzHeader)
        assertTrue(secondItem is QuranListItem.SurahItem)
        assertEquals(1, (firstItem as QuranListItem.JuzHeader).juzNumber)
        assertEquals(1, (secondItem as QuranListItem.SurahItem).number)
    }

    @TestFactory
    fun `When querying surahForPage then it returns expected surah`() = listOf(
        1 to "Al-Fatihah",
        2 to "Al-Baqarah",
        50 to "Ali 'Imran",
        604 to "Al-Ikhlas",
    ).map { (page, expectedName) ->
        dynamicTest("page = $page -> $expectedName") {
            val actual = sut.surahForPage(page).name
            assertEquals(expectedName, actual)
        }
    }

    @TestFactory
    fun `When querying juzForPage then it returns expected juz number`() = listOf(
        1 to 1,
        21 to 1,
        22 to 2,
        122 to 7,
        202 to 11,
        581 to 29,
        582 to 30,
        604 to 30,
    ).map { (page, expectedJuz) ->
        dynamicTest("page = $page -> juz $expectedJuz") {
            val actual = sut.juzForPage(page)
            assertEquals(expectedJuz, actual)
        }
    }
}
