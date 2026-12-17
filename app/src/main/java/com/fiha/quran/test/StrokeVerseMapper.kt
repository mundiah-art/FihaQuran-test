package com.fiha.quran.test

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * [PERCOBAAN] Menganalisis gambar halaman mushaf untuk menemukan blok teks dan batas tiap baris,
 * dengan asumsi grid baris tetap: 15 baris (halaman 1 dan 2 memakai 8 baris).
 *
 * Semua koordinat ternormalisasi (0..1) terhadap seluruh gambar halaman,
 * sama dengan koordinat titik pada coretan stabilo.
 */
object PageLayoutAnalyzer {

    class LineBox(val line: Int, val xMin: Float, val xMax: Float)

    class Layout(
        val gridLines: Int,
        val top: Float,
        val bottom: Float,
        val boxes: Map<Int, LineBox>
    ) {
        /** Nomor baris (1..gridLines) untuk koordinat vertikal [ny]; di luar blok teks dijepit ke baris terdekat. */
        fun lineAt(ny: Float): Int {
            val pitch = (bottom - top) / gridLines
            if (pitch <= 0f) return 1
            return (floor((ny - top) / pitch).toInt() + 1).coerceIn(1, gridLines)
        }
    }

    private val cache = HashMap<Int, Layout>()

    @Synchronized
    fun analyze(page: Int): Layout? {
        cache[page]?.let { return it }
        val file = when {
            Storage.v2PageFile(page).exists() -> Storage.v2PageFile(page)
            Storage.pageFile(page).exists() -> Storage.pageFile(page)
            else -> return null
        }
        val gridLines = if (page <= 2) 8 else 15

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 700) sample *= 2
        val bmp = BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null

        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()

        fun isInk(c: Int): Boolean {
            if (Color.alpha(c) < 100) return false
            val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            return lum < 130
        }

        val rowInk = IntArray(h)
        for (y in 0 until h) {
            var cnt = 0
            val base = y * w
            for (x in 0 until w) if (isInk(px[base + x])) cnt++
            rowInk[y] = cnt
        }

        val threshold = max(3, (w * 0.01f).toInt())
        var top = -1
        var bottom = -1
        for (y in 0 until h) {
            if (rowInk[y] >= threshold) {
                if (top < 0) top = y
                bottom = y
            }
        }
        if (top < 0 || bottom - top < gridLines * 4) return null

        val pitch = (bottom - top + 1).toFloat() / gridLines
        val minX = IntArray(gridLines) { Int.MAX_VALUE }
        val maxX = IntArray(gridLines) { -1 }
        for (y in top..bottom) {
            val band = ((y - top) / pitch).toInt().coerceIn(0, gridLines - 1)
            val base = y * w
            for (x in 0 until w) {
                if (isInk(px[base + x])) {
                    if (x < minX[band]) minX[band] = x
                    if (x > maxX[band]) maxX[band] = x
                }
            }
        }

        val boxes = HashMap<Int, LineBox>()
        for (i in 0 until gridLines) {
            if (maxX[i] >= 0) {
                boxes[i + 1] = LineBox(i + 1, minX[i].toFloat() / w, (maxX[i] + 1).toFloat() / w)
            }
        }
        val layout = Layout(gridLines, top.toFloat() / h, (bottom + 1).toFloat() / h, boxes)
        cache[page] = layout
        return layout
    }
}

/**
 * [PERCOBAAN] Memetakan coretan stabilo (titik-titik ternormalisasi) ke kata-kata pada halaman.
 *
 * Perkiraan: baris ditentukan dari posisi vertikal (cukup akurat); kata dalam baris ditentukan dari
 * posisi horizontal dengan membagi lebar baris secara proporsional terhadap panjang tiap kata
 * (kanan ke kiri), sehingga batas kata bisa meleset satu kata.
 */
object StrokeVerseMapper {

    class Mapped(
        val words: List<QuranTextRepository.Word>,
        val lines: List<Int>
    )

    fun map(page: Int, stroke: HighlightManager.BrushStroke): Mapped? {
        val pageWords = QuranTextRepository.pageWords(page) ?: return null
        val layout = PageLayoutAnalyzer.analyze(page) ?: return null

        // Kelompokkan titik coretan berdasarkan nomor baris mushaf
        val xRange = HashMap<Int, FloatArray>()
        val pointCountPerLine = HashMap<Int, Int>()
        for (pt in stroke.points) {
            val line = layout.lineAt(pt.ny)
            pointCountPerLine[line] = (pointCountPerLine[line] ?: 0) + 1
            val cur = xRange[line]
            if (cur == null) {
                xRange[line] = floatArrayOf(pt.nx, pt.nx)
            } else {
                cur[0] = min(cur[0], pt.nx)
                cur[1] = max(cur[1], pt.nx)
            }
        }

        // Jika coretan mendatar sedikit menyenggol baris tetangga (kurang dari 20% titik),
        // fokuskan hanya pada baris utama agar tidak menarik ayat di baris atas/bawahnya.
        val maxPtsInSingleLine = pointCountPerLine.values.maxOrNull() ?: 0
        val lines = xRange.keys.filter { line ->
            val cnt = pointCountPerLine[line] ?: 0
            cnt >= max(1, (maxPtsInSingleLine * 0.22f).toInt())
        }.sorted()

        val selected = ArrayList<QuranTextRepository.Word>()
        for (line in lines) {
            val range = xRange[line] ?: continue
            // PENTING: Jangan gunakan .sortedBy { it.position } tanpa verseKey!
            // Di Quran.com API, `position` di-reset kembali ke 1 setiap ganti ayat baru pada baris yang sama.
            // Urutan asli di `pageWords` sudah kronologis sesuai urutan Mushaf (dari kanan ke kiri).
            val lineWords = pageWords.filter { it.line == line }
            if (lineWords.isEmpty()) continue

            val box = layout.boxes[line]
            val xMin = box?.xMin ?: 0.08f
            val xMax = box?.xMax ?: 0.92f
            val span = xMax - xMin

            val weights = lineWords.map { w ->
                if (w.isEnd) 1.2f else max(1, ArabicText.normalize(w.text).length).toFloat()
            }
            val total = weights.sum().coerceAtLeast(1f)

            val center = (range[0] + range[1]) / 2f
            val picked = ArrayList<QuranTextRepository.Word>()
            var nearest: QuranTextRepository.Word? = null
            var nearestDist = Float.MAX_VALUE
            var cum = 0f
            for ((i, w) in lineWords.withIndex()) {
                // teks Arab: kata pertama berada di sisi kanan
                val right = xMax - (cum / total) * span
                val left = xMax - ((cum + weights[i]) / total) * span
                cum += weights[i]
                if (w.isEnd) continue

                val overlap = min(right, range[1] + 0.006f) - max(left, range[0] - 0.006f)
                val width = (right - left).coerceAtLeast(0.0001f)
                if (overlap > 0f && overlap / width >= 0.35f) picked.add(w)

                val d = abs((left + right) / 2f - center)
                if (d < nearestDist) {
                    nearestDist = d
                    nearest = w
                }
            }
            if (picked.isEmpty() && nearest != null) picked.add(nearest)
            selected.addAll(picked)
        }
        return Mapped(selected, lines)
    }
}

/**
 * Penanda visual lembut untuk Mode Full Mutasyabihat pada halaman mushaf.
 * - Menghitung rentang koordinat ternormalisasi (0..1) per baris untuk setiap ayat yang memiliki
 *   pasangan mutasyabihat tercatat, lalu menyimpannya di cache memori per halaman agar geseran tetap ringan.
 * - Menggambar garis bawah bertitik lembut satu warna aksen tanpa menimpa stabilo pengguna.
 */
object PageMutashabihatOverlay {

    data class VerseLineSpan(
        val verseKey: String,
        val line: Int,
        val left: Float,
        val right: Float,
        val top: Float,
        val bottom: Float,
        val bookCount: Int
    )

    private val pageCache = HashMap<Int, List<VerseLineSpan>>()

    @Synchronized
    fun getCachedSpans(page: Int): List<VerseLineSpan>? = pageCache[page]

    @Synchronized
    fun invalidate() {
        pageCache.clear()
    }

    fun computePageSpans(page: Int, context: Context): List<VerseLineSpan> {
        getCachedSpans(page)?.let { return it }
        MutashabihatEngine.ensureFullMutashabihatIndex(context)
        val pageWords = QuranTextRepository.pageWords(page) ?: return emptyList()
        val layout = PageLayoutAnalyzer.analyze(page) ?: return emptyList()

        val pitch = (layout.bottom - layout.top) / layout.gridLines
        if (pitch <= 0f) return emptyList()

        val result = ArrayList<VerseLineSpan>()
        val wordsByLine = pageWords.groupBy { it.line }

        for ((line, lineWords) in wordsByLine) {
            if (line !in 1..layout.gridLines || lineWords.isEmpty()) continue
            val box = layout.boxes[line]
            val xMin = box?.xMin ?: 0.08f
            val xMax = box?.xMax ?: 0.92f
            val span = xMax - xMin
            val lineTop = layout.top + (line - 1) * pitch
            val lineBottom = layout.top + line * pitch

            val weights = lineWords.map { w ->
                if (w.isEnd) 1.2f else max(1, ArabicText.normalize(w.text).length).toFloat()
            }
            val total = weights.sum().coerceAtLeast(1f)

            // Kelompokkan kata berurutan milik ayat yang sama pada baris ini
            var cum = 0f
            var curVerse: String? = null
            var curLeft = 1f
            var curRight = 0f

            fun flushCur() {
                val vk = curVerse ?: return
                if (curRight > curLeft && MutashabihatEngine.hasMutashabihat(vk)) {
                    result.add(
                        VerseLineSpan(
                            verseKey = vk,
                            line = line,
                            left = curLeft.coerceIn(0f, 1f),
                            right = curRight.coerceIn(0f, 1f),
                            top = lineTop.coerceIn(0f, 1f),
                            bottom = lineBottom.coerceIn(0f, 1f),
                            bookCount = MutashabihatEngine.bookCountForVerse(vk)
                        )
                    )
                }
                curVerse = null
                curLeft = 1f
                curRight = 0f
            }

            for ((i, w) in lineWords.withIndex()) {
                val right = xMax - (cum / total) * span
                val left = xMax - ((cum + weights[i]) / total) * span
                cum += weights[i]
                if (w.isEnd) continue

                if (w.verseKey != curVerse) {
                    flushCur()
                    curVerse = w.verseKey
                    curLeft = left
                    curRight = right
                } else {
                    curLeft = min(curLeft, left)
                    curRight = max(curRight, right)
                }
            }
            flushCur()
        }

        synchronized(this) {
            pageCache[page] = result
        }
        return result
    }

    /** Menemukan ayat bertanda yang diketuk pada koordinat ternormalisasi (nx, ny) halaman. */
    fun findMarkedVerseAt(page: Int, nx: Float, ny: Float): String? {
        val spans = getCachedSpans(page) ?: return null
        val padX = 0.008f
        val padY = 0.006f
        for (s in spans) {
            if (nx in (s.left - padX)..(s.right + padX) &&
                ny in (s.top - padY)..(s.bottom + padY)
            ) {
                return s.verseKey
            }
        }
        return null
    }

    /**
     * Menggambar garis bawah bertitik lembut satu warna aksen (hijau zamrud lembut) pada ayat bermutasyabihat.
     * Dua tingkat halus: ayat yang dicatat >= 3 kitab sedikit lebih tegas dibanding 1–2 kitab/Huffaz.
     */
    fun drawMarkers(
        canvas: Canvas,
        spans: List<VerseLineSpan>,
        pageDstRect: Rect,
        paint: Paint,
        density: Float,
        nightMode: Boolean
    ) {
        if (spans.isEmpty() || pageDstRect.width() <= 1 || pageDstRect.height() <= 1) return
        val w = pageDstRect.width().toFloat()
        val h = pageDstRect.height().toFloat()
        val l = pageDstRect.left.toFloat()
        val t = pageDstRect.top.toFloat()

        val prevStyle = paint.style
        val prevStrokeWidth = paint.strokeWidth
        val prevPathEffect = paint.pathEffect
        val prevColor = paint.color

        val dashEffect = DashPathEffect(floatArrayOf(4.5f * density, 3.5f * density), 0f)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.pathEffect = dashEffect

        for (s in spans) {
            val isStrong = s.bookCount >= 3
            paint.color = if (nightMode) {
                if (isStrong) Color.argb(185, 102, 187, 154) else Color.argb(115, 102, 187, 154)
            } else {
                if (isStrong) Color.argb(175, 27, 122, 90) else Color.argb(105, 27, 122, 90)
            }
            paint.strokeWidth = (if (isStrong) 1.9f else 1.2f) * density
            val x1 = l + s.left * w
            val x2 = l + s.right * w
            val y = t + s.bottom * h - 1.5f * density
            canvas.drawLine(x1, y, x2, y, paint)
        }

        paint.style = prevStyle
        paint.strokeWidth = prevStrokeWidth
        paint.pathEffect = prevPathEffect
        paint.color = prevColor
    }
}
