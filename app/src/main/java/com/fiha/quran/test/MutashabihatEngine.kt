package com.fiha.quran.test

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import kotlin.math.max
import kotlin.math.min

object ArabicText {
    /**
     * Normalisasi untuk perbandingan: buang harakat, tanda baca Al-Qur'an, dan tatwil,
     * serta samakan bentuk alif dan ya.
     */
    fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val c = ch.code
            if (c in 0x064B..0x065F || c in 0x0610..0x061A || c in 0x06D6..0x06ED ||
                c in 0x08D3..0x08FF || c == 0x0670 || c == 0x0640 || c == 0x200C || c == 0x200D
            ) continue
            when (ch) {
                '\u0671', '\u0623', '\u0625', '\u0622' -> sb.append('\u0627') // ٱ أ إ آ -> ا
                '\u0649' -> sb.append('\u064A') // ى -> ي
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}

/**
 * Mesin Pencari Ayat Mirip (Mutasyabihat) berbasis database SQLite pre-compiled
 * (`assets/mutashabihat.db`, dibangun dari `data/mutashabihat/mutashabiha_*.json`
 * via `scripts/build_mutashabihat_db.py`):
 * 1. Rujukan Kitab Huffaz (`curated_links` dari Waqar144 / Qari Idrees Al-Asim, CC0 1.0).
 * 2. 9 kitab klasik (`books`, `book_entries`, `book_links`).
 *
 * Pencocokan matematis (trigram/bigram + LCS) dimatikan sebagai sumber hasil;
 * LCS hanya digunakan sebagai bantu baca untuk menyorot kata yang sama antarayat.
 */
object MutashabihatEngine {

    private const val DB_ASSET_NAME = "mutashabihat.db"
    private const val DB_FILE_NAME = "mutashabihat.db"
    private const val DB_MARKER_NAME = "mutashabihat.db.ver"
    private const val DB_SCHEMA_VERSION = "1"

    class VerseEntry(
        val key: String,
        val surah: Int,
        val ayah: Int,
        val page: Int,
        val words: List<String>,
        val tokens: List<String>
    )

    class CandidateWord(val text: String, val matched: Boolean)

    data class BookReference(
        val assetFile: String,
        val bookAr: String,
        val authorAr: String,
        val bookId: String,
        val page: Int,
        val phraseAr: String,
        val explanationAr: String
    ) {
        val isBaitManzuma: Boolean
            get() = assetFile.contains("hidayatulmurtab", ignoreCase = true) ||
                bookAr.contains("هداية المرتاب")
    }

    class Match(
        val verse: VerseEntry,
        val isCuratedHuffaz: Boolean,
        val words: List<CandidateWord>,
        val bookReferences: List<BookReference> = emptyList(),
        val distinctBookCount: Int = if (bookReferences.isEmpty()) 0 else {
            val s = HashSet<String>(bookReferences.size)
            for (r in bookReferences) s.add(r.assetFile)
            s.size
        }
    )

    class Result(
        val queryKeys: List<String>,
        val queryWords: List<String>,
        val lines: List<Int>,
        val usedWholeVerse: Boolean,
        val matches: List<Match>
    )

    private class Index(
        val verses: List<VerseEntry>,
        val byKey: HashMap<String, Int>
    )

    @Volatile
    private var index: Index? = null

    @Volatile
    private var database: SQLiteDatabase? = null

    private class FullMutashabihatIndex(
        val absAyahSet: Set<Int>,
        val bookCountByKey: Map<String, Int>
    )

    @Volatile
    private var fullIndex: FullMutashabihatIndex? = null

    private val surahAyahOffsets: IntArray by lazy {
        val offsets = IntArray(QuranData.SURAHS.size)
        var acc = 0
        for (i in QuranData.SURAHS.indices) {
            offsets[i] = acc
            acc += QuranData.SURAHS[i].ayahCount
        }
        offsets
    }

    private val nonArabicLettersRegex = Regex("[^\\u0621-\\u064A]+")

    private data class RefKey(val bookId: String, val page: Int, val explanationAr: String)

    /**
     * Urutan prioritas kitab di dalam kartu:
     * al-Abbad -> al-Kisa'i -> Hidayatul Murtab -> Fathurrahman -> Durratut Tanzil ->
     * Milak at-Ta'wil -> Kasyful Ma'ani -> al-Kirmani -> al-Buhairi -> kitab lain (alfabetis).
     */
    private val bookPriorityKeys = listOf(
        "abbad",
        "kisai",
        "hidayatulmurtab",
        "fathurrahman",
        "durratuttanzil",
        "milak",
        "kasyfulmaani",
        "kirmani",
        "buhairi"
    )

    private fun bookSortRank(ref: BookReference): Int {
        val lower = ref.assetFile.lowercase()
        val idx = bookPriorityKeys.indexOfFirst { lower.contains(it) }
        return if (idx >= 0) idx else bookPriorityKeys.size
    }

    @Synchronized
    private fun ensureDb(context: Context?): SQLiteDatabase? {
        database?.let { if (it.isOpen) return it }
        val ctx = context?.applicationContext ?: return null
        return try {
            val baseDir = ctx.noBackupFilesDir ?: ctx.filesDir
            val dbFile = File(baseDir, DB_FILE_NAME)
            val markerFile = File(baseDir, DB_MARKER_NAME)
            val expectedMarker = "$DB_SCHEMA_VERSION:${BuildConfig.VERSION_CODE}:${BuildConfig.VERSION_NAME}"

            val needsCopy = !dbFile.exists() ||
                dbFile.length() == 0L ||
                !markerFile.exists() ||
                runCatching { markerFile.readText().trim() }.getOrNull() != expectedMarker

            if (needsCopy) {
                baseDir.mkdirs()
                val tmpDb = File(baseDir, "$DB_FILE_NAME.tmp")
                ctx.assets.open(DB_ASSET_NAME).use { input ->
                    tmpDb.outputStream().buffered().use { output ->
                        input.copyTo(output)
                    }
                }
                if (!tmpDb.renameTo(dbFile)) {
                    dbFile.delete()
                    tmpDb.renameTo(dbFile)
                }
                markerFile.writeText(expectedMarker)
            }

            val opened = SQLiteDatabase.openDatabase(
                dbFile.path,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )
            database = opened
            opened
        } catch (_: Throwable) {
            null
        }
    }

    private fun queryCuratedTargets(db: SQLiteDatabase, sourceKeys: List<String>): Set<String> {
        if (sourceKeys.isEmpty()) return emptySet()
        val placeholders = sourceKeys.joinToString(",") { "?" }
        val out = LinkedHashSet<String>()
        db.rawQuery(
            "SELECT DISTINCT to_key FROM curated_links WHERE from_key IN ($placeholders)",
            sourceKeys.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                out.add(c.getString(0))
            }
        }
        return out
    }

    private fun queryBookRefs(
        db: SQLiteDatabase,
        sourceKeys: List<String>
    ): Map<String, MutableList<BookReference>> {
        if (sourceKeys.isEmpty()) return emptyMap()
        val placeholders = sourceKeys.joinToString(",") { "?" }
        val out = HashMap<String, MutableList<BookReference>>()
        val seenByTarget = HashMap<String, HashSet<RefKey>>()
        db.rawQuery(
            """
            SELECT bl.to_key, b.asset_file, b.book_ar, b.author_ar, b.book_id,
                   be.page, be.phrase_ar, be.explanation_ar
            FROM book_links bl
            INNER JOIN book_entries be ON be.id = bl.entry_id
            INNER JOIN books b ON b.id = be.book_fk
            WHERE bl.from_key IN ($placeholders)
            """.trimIndent(),
            sourceKeys.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                val targetKey = c.getString(0)
                val ref = BookReference(
                    assetFile = c.getString(1),
                    bookAr = c.getString(2),
                    authorAr = c.getString(3),
                    bookId = c.getString(4),
                    page = c.getInt(5),
                    phraseAr = c.getString(6),
                    explanationAr = c.getString(7)
                )
                val seen = seenByTarget.getOrPut(targetKey) { HashSet() }
                if (seen.add(RefKey(ref.bookId, ref.page, ref.explanationAr))) {
                    out.getOrPut(targetKey) { ArrayList() }.add(ref)
                }
            }
        }
        return out
    }

    /** Mengubah format `"surah:ayah"` 1-based menjadi indeks ayat absolut 0-based (0..6235). */
    fun keyToAbsoluteAyah(verseKey: String): Int? {
        val parts = verseKey.split(":")
        val s = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val a = parts.getOrNull(1)?.toIntOrNull() ?: return null
        if (s !in 1..QuranData.SURAHS.size) return null
        val maxA = QuranData.SURAHS[s - 1].ayahCount
        if (a !in 1..maxA) return null
        return surahAyahOffsets[s - 1] + (a - 1)
    }

    /**
     * Memuat sekali dari tabel `verse_summary` himpunan seluruh indeks ayat absolut (0..6235)
     * yang memiliki pasangan mutasyabihat tercatat (tanpa mem-parse JSON ke RAM).
     */
    @Synchronized
    fun ensureFullMutashabihatIndex(context: Context): Set<Int> {
        fullIndex?.let { return it.absAyahSet }
        val db = ensureDb(context) ?: return emptySet()
        val absSet = HashSet<Int>(4096)
        val bookCount = HashMap<String, Int>(4096)

        try {
            db.rawQuery(
                "SELECT verse_key, abs_ayah, distinct_book_count FROM verse_summary",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val vk = c.getString(0)
                    absSet.add(c.getInt(1))
                    bookCount[vk] = c.getInt(2)
                }
            }
        } catch (_: Throwable) {
        }

        val built = FullMutashabihatIndex(absSet, bookCount)
        fullIndex = built
        return built.absAyahSet
    }

    fun hasMutashabihat(verseKey: String): Boolean {
        val fi = fullIndex ?: return false
        val absIdx = keyToAbsoluteAyah(verseKey) ?: return false
        return absIdx in fi.absAyahSet
    }

    fun bookCountForVerse(verseKey: String): Int =
        fullIndex?.bookCountByKey?.get(verseKey) ?: 0

    /**
     * Menganalisis satu ayat penuh berdasarkan [verseKey] (mis. `"2:49"`) untuk Mode Full Mutasyabihat
     * tanpa perlu menstabilo terlebih dahulu.
     */
    fun analyzeVerse(
        verseKey: String,
        context: Context? = null
    ): Result? {
        val idx = ensureIndex() ?: return null
        val viSelf = idx.byKey[verseKey] ?: return null
        val selfEntry = idx.verses[viSelf]
        val qTokens = selfEntry.tokens

        val db = ensureDb(context)
        val keys = listOf(verseKey)
        val huffazTargetKeys = if (db != null) queryCuratedTargets(db, keys) else emptySet()
        val bookTargetMap = if (db != null) queryBookRefs(db, keys) else emptyMap()

        val allTargetKeys = LinkedHashSet<String>()
        allTargetKeys.addAll(huffazTargetKeys)
        allTargetKeys.addAll(bookTargetMap.keys)
        allTargetKeys.remove(verseKey)

        val matches = ArrayList<Match>()
        for (targetKey in allTargetKeys) {
            val vi = idx.byKey[targetKey] ?: continue
            val v = idx.verses[vi]
            val isHuffaz = targetKey in huffazTargetKeys
            val refs = bookTargetMap[targetKey]
                ?.sortedWith(compareBy<BookReference>({ bookSortRank(it) }, { it.assetFile }, { it.page }))
                .orEmpty()
            val matchedIdx = lcsMatchedIndices(qTokens, v.tokens)
            matches.add(
                Match(
                    verse = v,
                    isCuratedHuffaz = isHuffaz,
                    words = v.words.mapIndexed { i, w -> CandidateWord(w, i in matchedIdx) },
                    bookReferences = refs
                )
            )
        }

        matches.sortWith(
            compareByDescending<Match> { it.distinctBookCount }
                .thenBy { it.verse.surah }
                .thenBy { it.verse.ayah }
        )

        return Result(
            queryKeys = keys,
            queryWords = selfEntry.words,
            lines = emptyList(),
            usedWholeVerse = true,
            matches = matches
        )
    }

    @Synchronized
    fun invalidate() {
        index = null
    }

    @Synchronized
    private fun ensureIndex(): Index? {
        index?.let { return it }
        if (!QuranTextRepository.isComplete()) return null

        val order = ArrayList<String>()
        val wordsByKey = HashMap<String, ArrayList<String>>()
        val pageByKey = HashMap<String, Int>()
        for (p in 1..QuranData.TOTAL_PAGES) {
            val ws = QuranTextRepository.pageWordsUncached(p) ?: return null
            for (w in ws) {
                if (w.isEnd) continue
                val list = wordsByKey.getOrPut(w.verseKey) {
                    order.add(w.verseKey)
                    pageByKey[w.verseKey] = p
                    ArrayList()
                }
                list.add(w.text)
            }
        }

        val verses = ArrayList<VerseEntry>(order.size)
        val byKey = HashMap<String, Int>(order.size * 2)
        for (key in order) {
            val ws = wordsByKey[key] ?: continue
            val tokens = ws.map { w ->
                val n = ArabicText.normalize(w)
                if (n.isEmpty()) w else n
            }
            val parts = key.split(":")
            val entry = VerseEntry(
                key = key,
                surah = parts[0].toInt(),
                ayah = parts[1].toInt(),
                page = pageByKey[key] ?: 1,
                words = ws,
                tokens = tokens
            )
            val idx = verses.size
            verses.add(entry)
            byKey[key] = idx
        }

        val built = Index(verses, byKey)
        index = built
        return built
    }

    /** @return null jika data teks belum lengkap atau coretan tidak bisa dipetakan ke kata. */
    fun analyze(
        page: Int,
        stroke: HighlightManager.BrushStroke,
        context: Context? = null
    ): Result? {
        val idx = ensureIndex() ?: return null
        val mapped = StrokeVerseMapper.map(page, stroke) ?: return null
        if (mapped.words.isEmpty()) return null

        // Saring jika ujung kuas tidak sengaja menyenggol 1 kata milik ayat tetangga
        val countByVerse = mapped.words.groupingBy { it.verseKey }.eachCount()
        val dominantCount = countByVerse.values.maxOrNull() ?: 1
        val filteredWords = if (countByVerse.size > 1 && dominantCount >= 2) {
            mapped.words.filter { w ->
                val c = countByVerse[w.verseKey] ?: 0
                c >= 2 && c >= (dominantCount * 0.35f).toInt()
            }.ifEmpty { mapped.words }
        } else {
            mapped.words
        }

        val selectedKeys = filteredWords.map { it.verseKey }.distinct()
        var qWords = filteredWords.map { it.text }
        var qTokens = qWords.map { normalizedOrSelf(it) }
        var wholeVerse = false

        // Jika pengguna hanya mengetuk 1 kata tunggal (< 2 kata), perluas ke seluruh ayat yang diketuk
        if (qTokens.size < 2) {
            val ws = ArrayList<String>()
            for (k in selectedKeys) idx.byKey[k]?.let { ws.addAll(idx.verses[it].words) }
            if (ws.isNotEmpty()) {
                qWords = ws
                qTokens = ws.map { normalizedOrSelf(it) }
                wholeVerse = true
            }
        }

        val qTokenSet = qTokens.toSet()
        val selfSet = selectedKeys.toSet()
        val minRequiredMatch = min(2, qTokens.size)

        val db = ensureDb(context)
        val huffazTargetKeys = if (db != null) queryCuratedTargets(db, selectedKeys) else emptySet()
        val bookRefsByTarget = if (db != null) queryBookRefs(db, selectedKeys) else emptyMap()

        val allTargetKeys = LinkedHashSet<String>()
        allTargetKeys.addAll(huffazTargetKeys)
        allTargetKeys.addAll(bookRefsByTarget.keys)
        allTargetKeys.removeAll(selfSet)

        val matches = ArrayList<Match>()
        for (targetKey in allTargetKeys) {
            val vi = idx.byKey[targetKey] ?: continue
            val v = idx.verses[vi]
            val isHuffaz = targetKey in huffazTargetKeys
            val refs = bookRefsByTarget[targetKey]
                ?.sortedWith(compareBy<BookReference>({ bookSortRank(it) }, { it.assetFile }, { it.page }))
                .orEmpty()

            // LCS hanya untuk bantu baca (sorotan kata yang sama) & relevansi frasa yang distabilo
            val matchedIdx = lcsMatchedIndices(qTokens, v.tokens)
            val phraseRelevant = refs.any { ref -> phraseOverlapsQuery(ref.phraseAr, qTokenSet) }

            if (!wholeVerse) {
                val keep = if (refs.isNotEmpty()) {
                    matchedIdx.isNotEmpty() || phraseRelevant
                } else {
                    matchedIdx.size >= minRequiredMatch
                }
                if (!keep) continue
            }

            matches.add(
                Match(
                    verse = v,
                    isCuratedHuffaz = isHuffaz,
                    words = v.words.mapIndexed { i, w -> CandidateWord(w, i in matchedIdx) },
                    bookReferences = refs
                )
            )
        }

        // Urutkan kartu hasil: pasangan yang dicatat paling banyak kitab tampil paling atas;
        // bila sama, urut surah:ayat pasangan.
        matches.sortWith(
            compareByDescending<Match> { it.distinctBookCount }
                .thenBy { it.verse.surah }
                .thenBy { it.verse.ayah }
        )

        return Result(
            queryKeys = selectedKeys,
            queryWords = qWords,
            lines = mapped.lines,
            usedWholeVerse = wholeVerse,
            matches = matches
        )
    }

    private fun phraseOverlapsQuery(phraseAr: String, qTokenSet: Set<String>): Boolean {
        if (phraseAr.isBlank() || qTokenSet.isEmpty()) return false
        val tokens = ArabicText.normalize(phraseAr).split(nonArabicLettersRegex)
        for (t in tokens) {
            if (t.length >= 2 && t in qTokenSet) return true
        }
        return false
    }

    private fun normalizedOrSelf(w: String): String {
        val n = ArabicText.normalize(w)
        return if (n.isEmpty()) w else n
    }

    /** Indeks (pada [b]) dari kata yang termasuk Longest Common Subsequence antara [a] dan [b]. */
    private fun lcsMatchedIndices(a: List<String>, b: List<String>): Set<Int> {
        val n = a.size
        val m = b.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else max(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val res = HashSet<Int>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            if (a[i] == b[j]) {
                res.add(j)
                i++
                j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                i++
            } else {
                j++
            }
        }
        return res
    }
}
