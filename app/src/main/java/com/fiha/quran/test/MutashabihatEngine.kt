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
 * Mesin Hybrid Pencari Ayat Mirip (Mutasyabihat):
 * 1. Rujukan Kitab Huffaz (`assets/mutashabiha_data.json` dari Waqar144 / Qari Idrees Al-Asim, CC0 1.0):
 *    Menampilkan pasangan ayat yang paling sering mengecoh para penghafal Al-Qur'an.
 * 2. Pencocokan Frasa 3-Kata & Longest Common Subsequence (LCS) atas seluruh 6.236 ayat Al-Qur'an
 *    dengan ambang batas ketat **≥ 50% (`0.50f`)**:
 *    Menemukan kemiripan spesifik pada potongan kalimat yang digaris stabilo dan menyorot kata-kata yang SAMA.
 */
object MutashabihatEngine {

    /** Ambang batas minimal kemiripan untuk pencocokan matematis murni (50%). */
    private const val MIN_MATH_SIMILARITY = 0.50f

    class VerseEntry(
        val key: String,
        val surah: Int,
        val ayah: Int,
        val page: Int,
        val words: List<String>,
        val tokens: List<String>
    )

    class CandidateWord(val text: String, val matched: Boolean)

    data class KisaiReference(
        val bookAr: String,
        val authorAr: String,
        val bookId: String,
        val page: Int,
        val phraseAr: String,
        val explanationAr: String
    )

    class Match(
        val verse: VerseEntry,
        val score: Float,
        val isCuratedHuffaz: Boolean,
        val words: List<CandidateWord>,
        val kisaiReferences: List<KisaiReference> = emptyList()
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
        val byKey: HashMap<String, Int>,
        val trigrams: HashMap<String, IntArray>,
        val bigrams: HashMap<String, IntArray>
    )

    @Volatile
    private var index: Index? = null

    /** Peta dari verseKey ("2:2") -> daftar verseKey pasangannya menurut dataset Waqar144/Qari Idrees Al-Asim. */
    @Volatile
    private var curatedMap: Map<String, Set<String>>? = null

    /** Peta dari verseKey -> (targetVerseKey -> daftar rujukan kitab al-Kisa'i). */
    @Volatile
    private var kisaiMap: Map<String, Map<String, List<KisaiReference>>>? = null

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
     * Mengubah indeks ayat 0-based (0..6235) dari `mutashabiha_data.json` (Waqar144 / Qari Idrees Al-Asim)
     * menjadi format `"surah:ayah"` 1-based (misal: `0 -> "1:1"`, `9 -> "2:3"`, `40 -> "2:34"`).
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
    private fun ensureKisaiMap(context: Context?): Map<String, Map<String, List<KisaiReference>>> {
        kisaiMap?.let { return it }
        if (context == null) return emptyMap()
        val parsed = try {
            val jsonText = context.assets.open("mutashabiha_kisai.json").bufferedReader().use { it.readText() }
            parseKisaiJson(jsonText)
        } catch (_: Throwable) {
            emptyMap()
        }
        kisaiMap = parsed
        return parsed
    }

    internal fun parseKisaiJson(jsonText: String): Map<String, Map<String, List<KisaiReference>>> {
        val map = HashMap<String, HashMap<String, MutableList<KisaiReference>>>()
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
            val ref = KisaiReference(
                bookAr = sourceObj?.optString("book_ar", "مشتبهات القرآن").orEmpty().ifBlank { "مشتبهات القرآن" },
                authorAr = sourceObj?.optString("author_ar", "الكسائي").orEmpty().ifBlank { "الكسائي" },
                bookId = sourceObj?.optString("book_id", "Fiha Maktabah Digital 29986").orEmpty(),
                page = sourceObj?.optInt("page", 0) ?: 0,
                phraseAr = item.optString("phrase_ar", ""),
                explanationAr = item.optString("explanation_ar", "")
            )
            // Relasi dua arah (bidirectional): src <-> target
            for (sk in srcKeys) {
                for (tk in targetKeys) {
                    if (tk != sk) {
                        val fwd = map.getOrPut(sk) { HashMap() }.getOrPut(tk) { ArrayList() }
                        if (fwd.none { it.page == ref.page && it.explanationAr == ref.explanationAr }) {
                            fwd.add(ref)
                        }
                        val rev = map.getOrPut(tk) { HashMap() }.getOrPut(sk) { ArrayList() }
                        if (rev.none { it.page == ref.page && it.explanationAr == ref.explanationAr }) {
                            rev.add(ref)
                        }
                    }
                }
            }
        }
        return map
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
        val trigramMap = HashMap<String, ArrayList<Int>>()
        val bigramMap = HashMap<String, ArrayList<Int>>()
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
            if (tokens.size >= 2) {
                val seenBi = HashSet<String>()
                for (i in 0..tokens.size - 2) {
                    val bg = tokens[i] + " " + tokens[i + 1]
                    if (seenBi.add(bg)) bigramMap.getOrPut(bg) { ArrayList() }.add(idx)
                }
            }
            if (tokens.size >= 3) {
                val seenTri = HashSet<String>()
                for (i in 0..tokens.size - 3) {
                    val tg = tokens[i] + " " + tokens[i + 1] + " " + tokens[i + 2]
                    if (seenTri.add(tg)) trigramMap.getOrPut(tg) { ArrayList() }.add(idx)
                }
            }
        }
        val trigrams = HashMap<String, IntArray>(trigramMap.size * 2)
        for ((g, l) in trigramMap) trigrams[g] = l.toIntArray()
        val bigrams = HashMap<String, IntArray>(bigramMap.size * 2)
        for ((g, l) in bigramMap) bigrams[g] = l.toIntArray()

        val built = Index(verses, byKey, trigrams, bigrams)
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

        // Jika satu baris mushaf berisi lebih dari 1 ayat dan ujung kuas tidak sengaja menyenggol
        // 1 kata milik ayat tetangga (misal 4 kata di ayat A dan cuma 1 kata di ayat B),
        // saring agar fokus pada ayat utama yang benar-benar dicoret!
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

        // Hanya jika pengguna hanya mengetuk 1 kata tunggal (< 2 kata), perluas ke seluruh ayat yang diketuk
        if (qTokens.size < 2) {
            val ws = ArrayList<String>()
            for (k in selectedKeys) idx.byKey[k]?.let { ws.addAll(idx.verses[it].words) }
            if (ws.isNotEmpty()) {
                qWords = ws
                qTokens = ws.map { normalizedOrSelf(it) }
                wholeVerse = true
            }
        }

        val m = qTokens.size
        val minRequiredMatch = min(2, m)
        val selfSet = selectedKeys.toSet()

        // 1. Cek pasangan dari Rujukan Kitab Huffaz (Waqar144 / Qari Idrees Al-Asim)
        //    dan kitab klasik al-Kisa'i (mutashabiha_kisai.json), digabung tanpa duplikasi:
        val curated = ensureCuratedMap(context)
        val kisai = ensureKisaiMap(context)
        val curatedTargetKeys = LinkedHashSet<String>()
        val kisaiRefsByTarget = HashMap<String, MutableList<KisaiReference>>()
        for (sk in selectedKeys) {
            curated[sk]?.let { curatedTargetKeys.addAll(it) }
            kisai[sk]?.forEach { (tk, refs) ->
                curatedTargetKeys.add(tk)
                val dest = kisaiRefsByTarget.getOrPut(tk) { ArrayList() }
                for (r in refs) {
                    if (dest.none { it.page == r.page && it.explanationAr == r.explanationAr }) {
                        dest.add(r)
                    }
                }
            }
        }
        curatedTargetKeys.removeAll(selfSet)

        val matches = ArrayList<Match>()
        val addedKeys = HashSet<String>()

        for (targetKey in curatedTargetKeys) {
            val vi = idx.byKey[targetKey] ?: continue
            val v = idx.verses[vi]
            val kisaiRefs = kisaiRefsByTarget[targetKey].orEmpty()
            val matchedIdx = lcsMatchedIndices(qTokens, v.tokens)
            // Jika pengguna mencoret bagian ayat tertentu (bukan seluruh ayat),
            // pastikan rujukan Huffaz tersebut memang mengandung kata yang dicoret!
            val reqMatch = if (kisaiRefs.isNotEmpty()) 1 else minRequiredMatch
            if (!wholeVerse && matchedIdx.size < reqMatch) continue
            if (matchedIdx.isEmpty()) continue

            val denom = min(qTokens.size, v.tokens.size).coerceAtLeast(1)
            val lcsScore = (matchedIdx.size.toFloat() / denom).coerceIn(0.50f, 0.99f)
            matches.add(
                Match(
                    verse = v,
                    score = lcsScore,
                    isCuratedHuffaz = true,
                    words = v.words.mapIndexed { i, w -> CandidateWord(w, i in matchedIdx) },
                    kisaiReferences = kisaiRefs
                )
            )
            addedKeys.add(v.key)
        }
        matches.sortByDescending { it.score }

        // 2. Pencocokan frasa (3-gram & 2-gram) + LCS atas seluruh 6.236 ayat Al-Qur'an
        //    dengan ambang batas ketat >= 50% (MIN_MATH_SIMILARITY)
        val candidates = HashMap<Int, Int>()
        if (m >= 3) {
            val seenTri = HashSet<String>()
            for (i in 0..m - 3) {
                val tg = qTokens[i] + " " + qTokens[i + 1] + " " + qTokens[i + 2]
                if (!seenTri.add(tg)) continue
                idx.trigrams[tg]?.forEach { v -> candidates[v] = (candidates[v] ?: 0) + 3 }
            }
        }
        if (m >= 2) {
            val seenBi = HashSet<String>()
            for (i in 0..m - 2) {
                val bg = qTokens[i] + " " + qTokens[i + 1]
                if (!seenBi.add(bg)) continue
                idx.bigrams[bg]?.forEach { v -> candidates[v] = (candidates[v] ?: 0) + 1 }
            }
        }

        val ranked = candidates.entries
            .filter { idx.verses[it.key].key !in selfSet && idx.verses[it.key].key !in addedKeys }
            .sortedByDescending { it.value }
            .take(80)

        val algorithmicMatches = ArrayList<Match>()
        for ((vi, _) in ranked) {
            val v = idx.verses[vi]
            val matchedIdx = lcsMatchedIndices(qTokens, v.tokens)
            val lcs = matchedIdx.size
            if (lcs < minRequiredMatch) continue
            val ratio = lcs.toFloat() / m.coerceAtLeast(1)
            if (ratio < MIN_MATH_SIMILARITY) continue
            if (m >= 4 && lcs < 2) continue
            algorithmicMatches.add(
                Match(
                    verse = v,
                    score = ratio.coerceIn(MIN_MATH_SIMILARITY, 1.0f),
                    isCuratedHuffaz = false,
                    words = v.words.mapIndexed { i, w -> CandidateWord(w, i in matchedIdx) }
                )
            )
        }
        algorithmicMatches.sortWith(
            compareByDescending<Match> { it.words.count { w -> w.matched } }
                .thenByDescending { it.score }
        )
        matches.addAll(algorithmicMatches)

        return Result(
            queryKeys = selectedKeys,
            queryWords = qWords,
            lines = mapped.lines,
            usedWholeVerse = wholeVerse,
            matches = matches.take(15)
        )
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
