package com.fiha.quran.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory

internal class ArabicTextTest {

    private val sut = ArabicText

    @TestFactory
    fun `When normalizing Arabic text then diacritics and letter variants are unified`() = listOf(
        "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ" to "بسم الله الرحمن الرحيم",
        "إِنَّا أَعْطَيْنَاكَ" to "انا اعطيناك",
        "آلِ عِمْرَانَ" to "ال عمران",
        "مُوسَىٰ" to "موسي",
        "الـقـرآن" to "القران",
    ).map { (input, expected) ->
        dynamicTest("normalize($input)") {
            val actual = sut.normalize(input)
            assertEquals(expected, actual)
        }
    }
}
