package com.fiha.quran.test

import android.content.Context
import android.view.View
import android.widget.Button
import java.util.Locale
import kotlin.math.roundToInt

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

fun Button.setup(label: String, onClick: () -> Unit) {
    text = label
    isAllCaps = false
    visibility = View.VISIBLE
    setOnClickListener { onClick() }
}

fun formatMb(bytes: Long): String = String.format(Locale.ROOT, "%.1f MB", bytes / 1_048_576.0)

private val ARABIC_DIGITS = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

/** Mengubah angka integer (misal 604) menjadi angka Arab Timur (٦٠٤). */
fun Int.toArabicDigits(): String {
    val s = this.toString()
    val sb = StringBuilder(s.length)
    for (ch in s) {
        if (ch in '0'..'9') {
            sb.append(ARABIC_DIGITS[ch - '0'])
        } else {
            sb.append(ch)
        }
    }
    return sb.toString()
}

/**
 * Informasi rentang halaman untuk suatu Juz:
 * - [juz]: Nomor Juz (1..30)
 * - [firstAbsPage]..[lastAbsPage]: Rentang halaman mushaf absolut di dalam Juz ini
 * - [minPageInJuz]..[maxPageInJuz]: Skala halaman per-Juz (0..20 untuk Juz 1, 1..20 untuk Juz 2..29, 1..23 untuk Juz 30)
 */
data class JuzPageBounds(
    val juz: Int,
    val firstAbsPage: Int,
    val lastAbsPage: Int,
    val minPageInJuz: Int,
    val maxPageInJuz: Int
) {
    /** Mengonversi nilai halaman per-Juz (float kontinu dari slider) ke halaman absolut mushaf (float kontinu). */
    fun juzOffsetToAbsPageFloat(juzPageFloat: Float): Float {
        val clamped = juzPageFloat.coerceIn(minPageInJuz.toFloat(), maxPageInJuz.toFloat())
        return (firstAbsPage + (clamped - minPageInJuz)).coerceIn(firstAbsPage.toFloat(), lastAbsPage.toFloat())
    }

    /** Mengonversi halaman absolut mushaf ke nilai halaman di dalam Juz. */
    fun absPageToJuzOffset(absPage: Int): Int {
        return (absPage - firstAbsPage + minPageInJuz).coerceIn(minPageInJuz, maxPageInJuz)
    }
}

fun juzPageBounds(juz: Int): JuzPageBounds {
    val validJuz = juz.coerceIn(1, 30)
    val firstAbs = QuranData.JUZ_START_PAGE[validJuz - 1]
    val lastAbs = if (validJuz < 30) QuranData.JUZ_START_PAGE[validJuz] - 1 else QuranData.TOTAL_PAGES
    val minInJuz = if (validJuz == 1) 0 else 1
    val maxInJuz = minInJuz + (lastAbs - firstAbs)
    return JuzPageBounds(
        juz = validJuz,
        firstAbsPage = firstAbs,
        lastAbsPage = lastAbs,
        minPageInJuz = minInJuz,
        maxPageInJuz = maxInJuz
    )
}

/**
 * Menghitung nomor halaman di dalam Juz (٠ / ١ s/d ٢٠) untuk sebuah halaman mushaf (1..604).
 * - Khusus halaman 1 (Surat Al-Fatihah) adalah halaman 0 (٠) di dalam Juz 1, sehingga
 *   awal Surat Al-Baqarah (halaman 2) menjadi halaman 1 (١) hingga halaman 21 menjadi halaman 20 (٢٠).
 * - Setiap Juz 2..29 standar Mushaf Madinah terdiri dari 20 halaman:
 *   Awal juz = halaman ١ (1), akhir juz = halaman ٢٠ (20).
 */
fun pageInJuzTwenty(page: Int): Pair<Int, Int> {
    if (page == 1) return 1 to 0
    val juz = QuranData.juzForPage(page)
    val bounds = juzPageBounds(juz)
    val pageInJuz = bounds.absPageToJuzOffset(page)
    return juz to pageInJuz
}
