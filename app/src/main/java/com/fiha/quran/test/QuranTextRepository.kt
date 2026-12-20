package com.fiha.quran.test

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * [PERCOBAAN] Data teks Al-Qur'an per halaman mushaf (beserta nomor baris), diunduh dari
 * API Quran.com dan disimpan di /sdcard/FihaQuran/text/pageNNN.json.
 *
 * Dipakai untuk memetakan coretan stabilo (koordinat gambar) ke kata/ayat sebenarnya.
 */
object QuranTextRepository {

    /** [isEnd] = true untuk penanda non-kata (nomor ayat, tanda waqaf/sajdah) yang bukan bagian teks. */
    data class Word(
        val verseKey: String,
        val position: Int,
        val line: Int,
        val text: String,
        val isEnd: Boolean
    )

    val textDir: File
        get() = File(Storage.root, "text")

    private fun pageFile(page: Int): File =
        File(textDir, String.format(Locale.ROOT, "page%03d.json", page))

    private val pageCache = LruCache<Int, List<Word>>(64)
    private val pageFileRegex = Regex("^page(\\d{3})\\.json$")
    @Volatile
    private var cachedComplete: Boolean? = null

    private fun hasPage(page: Int): Boolean {
        val f = pageFile(page)
        return f.exists() && f.length() > 10
    }

    fun availableCount(): Int {
        val dir = textDir
        if (!dir.exists()) return 0
        val files = dir.listFiles() ?: return 0
        var count = 0
        for (f in files) {
            if (f.length() <= 10) continue
            val m = pageFileRegex.matchEntire(f.name) ?: continue
            val p = m.groupValues[1].toIntOrNull() ?: continue
            if (p in 1..QuranData.TOTAL_PAGES) count++
        }
        if (count == QuranData.TOTAL_PAGES) cachedComplete = true
        return count
    }

    fun isComplete(): Boolean {
        cachedComplete?.let { return it }
        val complete = availableCount() == QuranData.TOTAL_PAGES
        cachedComplete = complete
        return complete
    }

    @Synchronized
    fun clearCache() {
        pageCache.evictAll()
        cachedComplete = null
    }

    /**
     * Membaca kata halaman langsung dari disk tanpa memodifikasi [pageCache].
     * Dipakai oleh `MutashabihatEngine.ensureIndex()` agar pemindaian 604 halaman
     * tidak meng-evict halaman yang sedang aktif di reader.
     */
    fun pageWordsUncached(page: Int): List<Word>? {
        pageCache.get(page)?.let { return it }
        if (!hasPage(page)) return null
        return try {
            val root = JSONObject(pageFile(page).readText())
            val arr = root.getJSONArray("w")
            val list = ArrayList<Word>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    Word(
                        verseKey = o.getString("v"),
                        position = o.getInt("p"),
                        line = o.getInt("l"),
                        text = o.getString("t"),
                        isEnd = o.optInt("e", 0) == 1
                    )
                )
            }
            list
        } catch (_: Throwable) {
            pageFile(page).delete()
            cachedComplete = null
            null
        }
    }

    @Synchronized
    fun pageWords(page: Int): List<Word>? {
        pageCache.get(page)?.let { return it }
        val list = pageWordsUncached(page) ?: return null
        pageCache.put(page, list)
        return list
    }

    /**
     * Mengunduh halaman yang belum ada (3 permintaan paralel).
     * @return jumlah halaman yang gagal diunduh (0 = semua berhasil).
     */
    suspend fun downloadAll(onProgress: (done: Int, total: Int) -> Unit): Int =
        withContext(Dispatchers.IO) {
            textDir.mkdirs()
            val missing = (1..QuranData.TOTAL_PAGES).filter { !hasPage(it) }
            val total = missing.size
            val done = AtomicInteger(0)
            val failures = AtomicInteger(0)
            val gate = Semaphore(3)
            onProgress(0, total)
            coroutineScope {
                missing.map { p ->
                    async {
                        gate.withPermit {
                            if (!fetchPage(p)) failures.incrementAndGet()
                            onProgress(done.incrementAndGet(), total)
                        }
                    }
                }.awaitAll()
            }
            clearCache()
            failures.get()
        }

    private fun fetchPage(page: Int): Boolean {
        repeat(3) { attempt ->
            try {
                val out = JSONArray()
                var next: Int? = 1
                while (next != null) {
                    val url = URL(
                        "https://api.quran.com/api/v4/verses/by_page/$page" +
                            "?words=true&word_fields=line_number,page_number,text_uthmani" +
                            "&per_page=50&page=$next"
                    )
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15_000
                        readTimeout = 25_000
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("User-Agent", "FihaQuran")
                    }
                    val body = try {
                        if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                            throw IOException("HTTP ${conn.responseCode}")
                        }
                        conn.inputStream.bufferedReader().use { it.readText() }
                    } finally {
                        conn.disconnect()
                    }

                    val root = JSONObject(body)
                    val verses = root.getJSONArray("verses")
                    for (i in 0 until verses.length()) {
                        val v = verses.getJSONObject(i)
                        val key = v.getString("verse_key")
                        val words = v.getJSONArray("words")
                        for (j in 0 until words.length()) {
                            val w = words.getJSONObject(j)
                            val o = JSONObject()
                            o.put("v", key)
                            o.put("p", w.optInt("position"))
                            o.put("l", w.optInt("line_number"))
                            o.put("t", w.optString("text_uthmani", w.optString("text", "")))
                            o.put("e", if (w.optString("char_type_name", "word") == "word") 0 else 1)
                            out.put(o)
                        }
                    }
                    val pag = root.optJSONObject("pagination")
                    next = if (pag != null && !pag.isNull("next_page")) pag.getInt("next_page") else null
                }
                if (out.length() == 0) throw IOException("Data halaman kosong")

                textDir.mkdirs()
                val target = pageFile(page)
                val tmp = File(textDir, target.name + ".tmp")
                tmp.writeText(JSONObject().put("page", page).put("w", out).toString())
                if (!tmp.renameTo(target)) {
                    target.delete()
                    tmp.renameTo(target)
                }
                return true
            } catch (_: Throwable) {
                try {
                    Thread.sleep(400L * (attempt + 1))
                } catch (_: InterruptedException) {
                }
            }
        }
        return false
    }
}
