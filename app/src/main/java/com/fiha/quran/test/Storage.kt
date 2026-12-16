package com.fiha.quran.test

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import java.io.File
import java.util.Locale

/** Lokasi assets: /sdcard/FihaQuranTest/pages/page001.png ... page604.png */
object Storage {

    @Suppress("DEPRECATION")
    val root: File
        get() = File(Environment.getExternalStorageDirectory(), "FihaQuranTest")

    val pagesDir: File
        get() = File(root, "pages")

    /** Direktori cache gambar/font untuk Mushaf KFGQPC V2 (1421H Madani): `/sdcard/FihaQuranTest/v2_1421h` */
    val v2RootDir: File
        get() = File(root, "v2_1421h")

    val v2PagesDir: File
        get() = File(v2RootDir, "pages")

    val v2FontsDir: File
        get() = File(v2RootDir, "fonts")

    val v2JsonDir: File
        get() = File(v2RootDir, "json")

    fun pageFile(page: Int): File =
        File(pagesDir, String.format(Locale.ROOT, "page%03d.png", page))

    fun v2PageFile(page: Int): File =
        File(v2PagesDir, String.format(Locale.ROOT, "page%03d.png", page))

    /** Pengecekan instan (< 1 ms) tanpa meloop 604 syscall stat() di MainThread. */
    fun quickIsClassicComplete(): Boolean =
        pageFile(1).exists() && pageFile(300).exists() && pageFile(604).exists()

    fun quickIsV2Complete(): Boolean =
        v2PageFile(1).exists() && v2PageFile(300).exists() && v2PageFile(604).exists()

    fun v2AvailableCount(): Int {
        val list = v2PagesDir.list() ?: return 0
        return list.count { it.startsWith("page") && it.endsWith(".png") }.coerceAtMost(QuranData.TOTAL_PAGES)
    }

    fun isV2Complete(): Boolean =
        v2AvailableCount() >= QuranData.TOTAL_PAGES

    fun availableCount(): Int {
        val list = pagesDir.list() ?: return 0
        return list.count { it.startsWith("page") && it.endsWith(".png") }.coerceAtMost(QuranData.TOTAL_PAGES)
    }

    fun missingPages(): List<Int> =
        (1..QuranData.TOTAL_PAGES).filter { !pageFile(it).exists() }

    fun isComplete(): Boolean =
        availableCount() >= QuranData.TOTAL_PAGES

    fun hasPermission(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
}
