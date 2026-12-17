package com.fiha.quran.test

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("fiha_quran", Context.MODE_PRIVATE)

    var lastPage: Int
        get() = sp.getInt(KEY_LAST_PAGE, 1).coerceIn(1, QuranData.TOTAL_PAGES)
        set(value) = sp.edit().putInt(KEY_LAST_PAGE, value).apply()

    var nightMode: Boolean
        get() = sp.getBoolean(KEY_NIGHT, false)
        set(value) = sp.edit().putBoolean(KEY_NIGHT, value).apply()

    /** Efek interaktif membalik lembaran kertas buku (Page Curl) seperti aplikasi pembaca buku/PDF. */
    var pageCurlEnabled: Boolean
        get() = sp.getBoolean(KEY_PAGE_CURL, true)
        set(value) = sp.edit().putBoolean(KEY_PAGE_CURL, value).apply()

    /** Mode Full Mutasyabihat: menandai seluruh ayat bermutasyabihat di halaman mushaf dan membuka daftar saat diketuk. */
    var fullMutashabihatMode: Boolean
        get() = sp.getBoolean(KEY_FULL_MUTASHABIHAT, false)
        set(value) = sp.edit().putBoolean(KEY_FULL_MUTASHABIHAT, value).apply()

    /**
     * Pilihan Tipe / Edisi Halaman Mushaf:
     * - `"classic"` (Default): Mushaf Madinah Classic (1405H / King Fahd Classic Image Layout)
     * - `"v2_1421h"`: Mushaf Madinah KFGQPC V2 (Cetakan 1421H Madani - QPC V2 Page Glyph Font)
     */
    var mushafLayout: String
        get() = sp.getString(KEY_MUSHAF_LAYOUT, LAYOUT_CLASSIC) ?: LAYOUT_CLASSIC
        set(value) = sp.edit().putString(KEY_MUSHAF_LAYOUT, value).apply()

    val isV2Layout: Boolean
        get() = mushafLayout == LAYOUT_V2_1421H

    private fun rawBookmarks(): Set<String> = sp.getStringSet(KEY_BOOKMARKS, null) ?: emptySet()

    fun bookmarks(): List<Int> = rawBookmarks().mapNotNull { it.toIntOrNull() }.sorted()

    fun isBookmarked(page: Int): Boolean = rawBookmarks().contains(page.toString())

    /** @return true jika ditambahkan, false jika dihapus. */
    fun toggleBookmark(page: Int): Boolean {
        val set = HashSet(rawBookmarks())
        val key = page.toString()
        val added = if (set.remove(key)) false else set.add(key)
        sp.edit().putStringSet(KEY_BOOKMARKS, set).apply()
        return added
    }

    companion object {
        const val LAYOUT_CLASSIC = "classic"
        const val LAYOUT_V2_1421H = "v2_1421h"

        private const val KEY_LAST_PAGE = "last_page"
        private const val KEY_NIGHT = "night_mode"
        private const val KEY_PAGE_CURL = "page_curl_enabled"
        private const val KEY_FULL_MUTASHABIHAT = "full_mutashabihat_mode"
        private const val KEY_MUSHAF_LAYOUT = "mushaf_layout_edition"
        private const val KEY_BOOKMARKS = "bookmarks"
    }
}
