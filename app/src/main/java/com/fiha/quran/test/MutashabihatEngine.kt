package com.fiha.quran.test

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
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
 * Mesin Pencari Ayat Mirip (Mutasyabihat) berbasis kitab & rujukan huffaz:
 * 1. Rujukan Kitab Huffaz (`assets/mutashabiha_data.json` dari Waqar144 / Qari Idrees Al-Asim, CC0 1.0).
 * 2. Seluruh file kitab `assets/mutashabiha_*.json` selain `mutashabiha_data.json`
 *    (mis. `mutashabiha_kisai.json`, `mutashabiha_abbad.json`, dan kitab tambahan berikutnya).
 *
 * Pencocokan matematis (trigram/bigram + LCS) dimatikan sebagai sumber hasil;
 * LCS hanya digunakan sebagai bantu baca untuk menyorot kata yang sama antarayat.
 */
object MutashabihatEngine {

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
        val bookReferences: List<BookReference> = emptyList()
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

    /** Peta dari verseKey ("2:2") -> daftar verseKey pasangannya menurut dataset Waqar144/Qari Idrees Al-Asim. */
    @Volatile
    private var curatedMap: Map<String, Set<String>>? = null

    /** Peta dari verseKey -> (targetVerseKey -> daftar rujukan dari seluruh file kitab mutashabiha_*.json). */
    @Volatile
    private var booksMap: Map<String, Map<String, List<BookReference>>>? = null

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

    /**
     * Mengubah indeks ayat 0-based (0..6235) menjadi format `"surah:ayah"` 1-based
     * (misal: `0 -> "1:1"`, `9 -> "2:3"`, `40 -> "2:34"`).
     */
    private fun absoluteAyahToKey(zeroBasedAyah: Int): String? {
        val absAyah = zeroBasedAyah + 1
        if (absAyah < 1 || absAyah > 6236) return null
        var sIdx = 0
        for (i in surahAyahOffsets.indices) {
            if (surahAyahOffsets[i] < absAyah) {
                sIdx = i
            } else {
                break
            }
        }
        val surahNum = sIdx + 1
        val ayahNum = absAyah - surahAyahOffsets[sIdx]
        return "$surahNum:$ayahNum"
    }

    @Synchronized
    private fun ensureCuratedMap(context: Context?): Map<String, Set<String>> {
        curatedMap?.let { return it }
        if (context == null) return emptyMap()
        val map = HashMap<String, MutableSet<String>>()
        try {
            val jsonText = context.assets.open("mutashabiha_data.json").bufferedReader().use { it.readText() }
            val root = JSONObject(jsonText)
            val keys = root.keys()
            while (keys.hasNext()) {
                val paraKey = keys.next()
                val arr = root.optJSONArray(paraKey) ?: continue
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val srcObj = item.optJSONObject("src") ?: continue
                    val srcKeys = extractAyahKeys(srcObj.opt("ayah"))
                    val mutsArr = item.optJSONArray("muts") ?: continue
                    val targetKeys = mutableListOf<String>()
                    for (j in 0 until mutsArr.length()) {
                        val mutObj = mutsArr.optJSONObject(j) ?: continue
                        targetKeys.addAll(extractAyahKeys(mutObj.opt("ayah")))
                    }
                    // Relasi dua arah (bidirectional): src <-> target
                    for (sk in srcKeys) {
                        val srcSet = map.getOrPut(sk) { LinkedHashSet() }
                        for (tk in targetKeys) {
                            if (tk != sk) {
                                srcSet.add(tk)
                                map.getOrPut(tk) { LinkedHashSet() }.add(sk)
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
        curatedMap = map
        return map
    }

    @Synchronized
    private fun ensureBooksMap(context: Context?): Map<String, Map<String, List<BookReference>>> {
        booksMap?.let { return it }
        if (context == null) return emptyMap()
        val merged = HashMap<String, HashMap<String, MutableList<BookReference>>>()
        try {
            val assetFiles = context.assets.list("")
                ?.filter { it.startsWith("mutashabiha_") && it.endsWith(".json") && it != "mutashabiha_data.json" }
                ?.sorted()
                .orEmpty()
            for (fileName in assetFiles) {
                try {
                    val jsonText = context.assets.open(fileName).bufferedReader().use { it.readText() }
                    mergeBookJsonInto(jsonText, fileName, merged)
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
        booksMap = merged
        return merged
    }

    internal fun parseBookJson(
        jsonText: String,
        assetFile: String = ""
    ): Map<String, Map<String, List<BookReference>>> {
        val map = HashMap<String, HashMap<String, MutableList<BookReference>>>()
        mergeBookJsonInto(jsonText, assetFile, map)
        return map
    }

    private fun mergeBookJsonInto(
        jsonText: String,
        assetFile: String,
        map: HashMap<String, HashMap<String, MutableList<BookReference>>>
    ) {
        val arr = JSONArray(jsonText)
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val srcObj = item.optJSONObject("src") ?: continue
            val srcKeys = extractAyahKeys(srcObj.opt("ayah"))
            val mutsArr = item.optJSONArray("muts") ?: continue
            val targetKeys = mutableListOf<String>()
            for (j in 0 until mutsArr.length()) {
                val mutObj = mutsArr.optJSONObject(j) ?: continue
                targetKeys.addAll(extractAyahKeys(mutObj.opt("ayah")))
            }
            val sourceObj = item.optJSONObject("source")
            val ref = BookReference(
                assetFile = assetFile,
                bookAr = sourceObj?.optString("book_ar", "").orEmpty(),
                authorAr = sourceObj?.optString("author_ar", "").orEmpty(),
                bookId = sourceObj?.optString("book_id", "").orEmpty(),
                page = sourceObj?.optInt("page", 0) ?: 0,
                phraseAr = item.optString("phrase_ar", ""),
                explanationAr = item.optString("explanation_ar", "")
            )
            // Relasi dua arah (bidirectional): src <-> target
            for (sk in srcKeys) {
                for (tk in targetKeys) {
                    if (tk != sk) {
                        addUniqueRef(map, sk, tk, ref)
                        addUniqueRef(map, tk, sk, ref)
                    }
                }
            }
        }
    }

    private fun addUniqueRef(
        map: HashMap<String, HashMap<String, MutableList<BookReference>>>,
        fromKey: String,
        toKey: String,
        ref: BookReference
    ) {
        val list = map.getOrPut(fromKey) { HashMap() }.getOrPut(toKey) { ArrayList() }
        if (list.none {
                it.bookId == ref.bookId &&
                    it.page == ref.page &&
                    it.explanationAr == ref.explanationAr
            }
        ) {
            list.add(ref)
        }
    }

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

    private fun extractAyahKeys(raw: Any?): List<String> {
        return when (raw) {
            is Number -> listOfNotNull(absoluteAyahToKey(raw.toInt()))
            is JSONArray -> {
                val list = ArrayList<String>(raw.length())
                for (i in 0 until raw.length()) {
                    val n = raw.optInt(i, -1)
                    if (n >= 0) absoluteAyahToKey(n)?.let { list.add(it) }
                }
                list
            }
            else -> emptyList()
        }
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
     * Membangun dan men-cache sekali di memori himpunan seluruh indeks ayat absolut (0..6235)
     * yang memiliki pasangan mutasyabihat tercatat (dari 9 kitab JSON atau Rujukan Huffaz).
     */
    @Synchronized
    fun ensureFullMutashabihatIndex(context: Context): Set<Int> {
        fullIndex?.let { return it.absAyahSet }
        val curated = ensureCuratedMap(context)
        val books = ensureBooksMap(context)
        val absSet = HashSet<Int>(4096)
        val bookCount = HashMap<String, Int>(4096)

        for ((vk, targets) in curated) {
            if (targets.isEmpty()) continue
            keyToAbsoluteAyah(vk)?.let { absSet.add(it) }
            bookCount.putIfAbsent(vk, 0)
        }
        for ((vk, targetMap) in books) {
            if (targetMap.isEmpty()) continue
            keyToAbsoluteAyah(vk)?.let { absSet.add(it) }
            val distinctBooks = HashSet<String>()
            for (refs in targetMap.values) {
                for (r in refs) distinctBooks.add(r.assetFile)
            }
            bookCount[vk] = distinctBooks.size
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

        val curated = ensureCuratedMap(context)
        val books = ensureBooksMap(context)
        val huffazTargetKeys = curated[verseKey].orEmpty()
        val bookTargetMap = books[verseKey].orEmpty()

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
            compareByDescending<Match> { m -> m.bookReferences.map { it.assetFile }.distinct().size }
                .thenBy { it.verse.surah }
                .thenBy { it.verse.ayah }
        )

        return Result(
            queryKeys = listOf(verseKey),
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
            val ws = QuranTextRepository.pageWords(p) ?: return null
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

        // Kumpulkan pasangan HANYA dari Rujukan Huffaz (mutashabiha_data.json)
        // dan seluruh file kitab (mutashabiha_*.json), digabung tanpa duplikasi.
        val curated = ensureCuratedMap(context)
        val books = ensureBooksMap(context)
        val huffazTargetKeys = HashSet<String>()
        val allTargetKeys = LinkedHashSet<String>()
        val bookRefsByTarget = HashMap<String, MutableList<BookReference>>()

        for (sk in selectedKeys) {
            curated[sk]?.forEach { tk ->
                huffazTargetKeys.add(tk)
                allTargetKeys.add(tk)
            }
            books[sk]?.forEach { (tk, refs) ->
                allTargetKeys.add(tk)
                val dest = bookRefsByTarget.getOrPut(tk) { ArrayList() }
                for (r in refs) {
                    if (dest.none {
                            it.bookId == r.bookId &&
                                it.page == r.page &&
                                it.explanationAr == r.explanationAr
                        }
                    ) {
                        dest.add(r)
                    }
                }
            }
        }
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
            compareByDescending<Match> { m -> m.bookReferences.map { it.assetFile }.distinct().size }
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
        val tokens = ArabicText.normalize(phraseAr)
            .split(Regex("[^\\u0621-\\u064A]+"))
            .filter { it.length >= 2 }
        return tokens.any { it in qTokenSet }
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
