package com.fiha.quran.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

internal class MutashabihatEngineTest {

    @TestFactory
    fun `When converting valid verse keys then absolute ayah index is accurate`() = listOf(
        "1:1" to 0,
        "1:7" to 6,
        "2:1" to 7,
        "2:2" to 8,
        "114:6" to 6235,
    ).map { (key, expected) ->
        dynamicTest("keyToAbsoluteAyah($key) == $expected") {
            assertEquals(expected, MutashabihatEngine.keyToAbsoluteAyah(key))
        }
    }

    @TestFactory
    fun `When converting invalid verse keys then null is returned`() = listOf(
        "",
        "0:1",
        "1:0",
        "1:8",
        "115:1",
        "114:7",
        "abc:def",
    ).map { key ->
        dynamicTest("keyToAbsoluteAyah($key) == null") {
            assertNull(MutashabihatEngine.keyToAbsoluteAyah(key))
        }
    }

    @Test
    fun `Match distinctBookCount counts unique asset files`() {
        val dummyVerse = MutashabihatEngine.VerseEntry(
            key = "1:1",
            surah = 1,
            ayah = 1,
            page = 1,
            words = listOf("بِسْمِ"),
            tokens = listOf("بسم")
        )
        val refA1 = MutashabihatEngine.BookReference("mutashabiha_abbad.json", "b1", "a1", "1", 10, "", "")
        val refA2 = MutashabihatEngine.BookReference("mutashabiha_abbad.json", "b1", "a1", "1", 12, "", "")
        val refB1 = MutashabihatEngine.BookReference("mutashabiha_kisai.json", "b2", "a2", "2", 20, "", "")

        val emptyMatch = MutashabihatEngine.Match(dummyVerse, isCuratedHuffaz = false, words = emptyList())
        val multiMatch = MutashabihatEngine.Match(
            dummyVerse,
            isCuratedHuffaz = true,
            words = emptyList(),
            bookReferences = listOf(refA1, refA2, refB1)
        )

        assertEquals(0, emptyMatch.distinctBookCount)
        assertEquals(2, multiMatch.distinctBookCount)
    }

    @Test
    fun `BookReference isBaitManzuma detects Hidayatul Murtab`() {
        val bait = MutashabihatEngine.BookReference("mutashabiha_hidayatulmurtab.json", "", "", "", 1, "", "")
        val other = MutashabihatEngine.BookReference("mutashabiha_abbad.json", "كتاب", "", "", 1, "", "")
        assertTrue(bait.isBaitManzuma)
        assertFalse(other.isBaitManzuma)
    }
}
