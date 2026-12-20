package com.fiha.quran.test

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Menyimpan dan merender coretan Stabilo Kuas Organik (Organic Brush Highlighter)
 * untuk para penghafal Al-Qur'an.
 *
 * Keunggulan desain:
 * 1. Sekali sapu (single-stroke) langsung menutup kalimat ayat tanpa perlu gesek berulang-ulang.
 * 2. Auto-Guided Line Smoothing: meratakan kemiringan tangan agar mengikuti baris ayat dengan mudah,
 *    namun tetap mempertahankan karakter gerakan tangan pengguna.
 * 3. Bentuk kuas unik & organik setiap coretan: ujung kuas miring (chisel/calligraphy brush nib),
 *    variasi tekanan awal-tengah-akhir, dan tepi organik alami berdasarkan seed gerakan tangan.
 * 4. Tersimpan permanen di `/sdcard/FihaQuran/highlights/pageNNN.json` sehingga aman walau uninstall.
 */
object HighlightManager {

    enum class BrushColor(
        val id: Int,
        val label: String,
        val dayArgb: Int,
        val nightArgb: Int,
        val swatchColor: Long
    ) {
        YELLOW(
            id = 0,
            label = "Kuning (Mutasyabihat)",
            dayArgb = android.graphics.Color.argb(135, 255, 235, 59),
            nightArgb = android.graphics.Color.argb(120, 212, 175, 55),
            swatchColor = 0xFFFFEB3B
        ),
        GREEN(
            id = 1,
            label = "Hijau (Lancar / Hafal)",
            dayArgb = android.graphics.Color.argb(130, 129, 230, 133),
            nightArgb = android.graphics.Color.argb(120, 56, 168, 82),
            swatchColor = 0xFF66BB6A
        ),
        PINK(
            id = 2,
            label = "Merah Muda (Perlu Muraja'ah)",
            dayArgb = android.graphics.Color.argb(125, 255, 138, 168),
            nightArgb = android.graphics.Color.argb(120, 216, 75, 115),
            swatchColor = 0xFFEC407A
        ),
        BLUE(
            id = 3,
            label = "Biru (Tajwid / Catatan)",
            dayArgb = android.graphics.Color.argb(125, 120, 208, 255),
            nightArgb = android.graphics.Color.argb(120, 48, 135, 210),
            swatchColor = 0xFF29B6F6
        );

        companion object {
            fun fromId(id: Int): BrushColor = entries.find { it.id == id } ?: YELLOW
        }
    }

    /**
     * Titik sampel sapuan tangan dalam koordinat halaman ternormalisasi (0f..1f),
     * beserta faktor kecepatan/tekanan lokal (`pressure`: 0.6f..1.35f).
     */
    data class BrushPoint(
        val nx: Float,
        val ny: Float,
        val pressure: Float
    )

    data class BrushStroke(
        val id: Long,
        val colorId: Int,
        val seed: Int,
        val thicknessNorm: Float, // tinggi kuas relatif terhadap tinggi halaman (misal ~0.036f untuk 1 baris mushaf)
        val points: List<BrushPoint>
    )

    private val memoryCache = HashMap<Int, MutableList<BrushStroke>>()
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val pageFileRegex = Regex("^page(\\d{3})\\.json$")

    val highlightsDir: File
        get() = File(Storage.root, "highlights")

    private fun pageHighlightFile(page: Int): File =
        File(highlightsDir, String.format(java.util.Locale.ROOT, "page%03d.json", page))

    /**
     * Memuat cache stabilo halaman secara asinkron di IO thread agar `getStrokes()`
     * di UI thread tidak pernah memblokir render halaman.
     */
    suspend fun preloadStrokes(page: Int) {
        if (memoryCache.containsKey(page)) return
        withContext(Dispatchers.IO) {
            getStrokes(page)
        }
    }

    @Synchronized
    fun getStrokes(page: Int): List<BrushStroke> {
        memoryCache[page]?.let { return it.toList() }
        val file = pageHighlightFile(page)
        if (!file.exists()) {
            memoryCache[page] = mutableListOf()
            return emptyList()
        }
        val list = mutableListOf<BrushStroke>()
        try {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val ptsArr = obj.getJSONArray("pts")
                val pts = ArrayList<BrushPoint>(ptsArr.length())
                for (j in 0 until ptsArr.length()) {
                    val p = ptsArr.getJSONObject(j)
                    pts.add(
                        BrushPoint(
                            nx = p.getDouble("x").toFloat(),
                            ny = p.getDouble("y").toFloat(),
                            pressure = p.optDouble("p", 1.0).toFloat()
                        )
                    )
                }
                if (pts.isNotEmpty()) {
                    list.add(
                        BrushStroke(
                            id = obj.optLong("id", System.currentTimeMillis() + i),
                            colorId = obj.optInt("c", 0),
                            seed = obj.optInt("s", 1337 + i * 97),
                            thicknessNorm = obj.optDouble("t", 0.035).toFloat(),
                            points = pts
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        memoryCache[page] = list
        return list.toList()
    }

    @Synchronized
    fun addStroke(page: Int, stroke: BrushStroke): List<BrushStroke> {
        val current = memoryCache.getOrPut(page) { getStrokes(page).toMutableList() }
        current.add(stroke)
        val snapshot = current.toList()
        saveStrokesAsync(page, snapshot)
        return snapshot
    }

    @Synchronized
    fun undoLastStroke(page: Int): List<BrushStroke> {
        val current = memoryCache.getOrPut(page) { getStrokes(page).toMutableList() }
        if (current.isNotEmpty()) {
            current.removeAt(current.lastIndex)
            val snapshot = current.toList()
            saveStrokesAsync(page, snapshot)
            return snapshot
        }
        return current.toList()
    }

    /**
     * Mencari coretan stabilo yang berada pada koordinat halaman ternormalisasi `(nx, ny)`.
     */
    @Synchronized
    fun findStrokeAt(page: Int, nx: Float, ny: Float): BrushStroke? {
        val current = memoryCache.getOrPut(page) { getStrokes(page).toMutableList() }
        return current.lastOrNull { stroke ->
            val radius = max(stroke.thicknessNorm * 0.95f, 0.032f)
            stroke.points.any { pt ->
                hypot(pt.nx - nx, pt.ny - ny) <= radius
            }
        }
    }

    /**
     * Menghapus coretan yang disentuh pada koordinat halaman ternormalisasi `(nx, ny)`.
     * @return true jika ada coretan yang terhapus.
     */
    @Synchronized
    fun eraseStrokeAt(page: Int, nx: Float, ny: Float): Boolean {
        val current = memoryCache.getOrPut(page) { getStrokes(page).toMutableList() }
        val hitIndex = current.indexOfLast { stroke ->
            val radius = max(stroke.thicknessNorm * 0.85f, 0.028f)
            stroke.points.any { pt ->
                hypot(pt.nx - nx, pt.ny - ny) <= radius
            }
        }
        if (hitIndex >= 0) {
            current.removeAt(hitIndex)
            saveStrokesAsync(page, current.toList())
            return true
        }
        return false
    }

    @Synchronized
    fun clearPage(page: Int) {
        memoryCache[page] = mutableListOf()
        ioExecutor.execute {
            try {
                val f = pageHighlightFile(page)
                if (f.exists()) f.delete()
            } catch (_: Throwable) {
            }
        }
    }

    /** Daftar seluruh halaman (1..604) yang memiliki stabilo beserta jumlah coretannya. */
    @Synchronized
    fun listHighlightedPages(): List<Pair<Int, Int>> {
        val pages = HashSet<Int>()
        for ((page, strokes) in memoryCache) {
            if (strokes.isNotEmpty()) pages.add(page)
        }
        val dir = highlightsDir
        if (dir.exists()) {
            val files = dir.listFiles()
            if (files != null) {
                for (f in files) {
                    if (f.length() <= 4) continue
                    val m = pageFileRegex.matchEntire(f.name) ?: continue
                    val page = m.groupValues[1].toIntOrNull() ?: continue
                    if (page in 1..QuranData.TOTAL_PAGES && !memoryCache.containsKey(page)) {
                        pages.add(page)
                    }
                }
            }
        }
        if (pages.isEmpty()) return emptyList()
        val result = ArrayList<Pair<Int, Int>>(pages.size)
        for (page in pages.sorted()) {
            val count = getStrokes(page).size
            if (count > 0) {
                result.add(page to count)
            }
        }
        return result
    }

    private fun saveStrokesAsync(page: Int, strokes: List<BrushStroke>) {
        ioExecutor.execute {
            saveStrokes(page, strokes)
        }
    }

    private fun saveStrokes(page: Int, strokes: List<BrushStroke>) {
        try {
            val dir = highlightsDir
            if (!dir.exists()) dir.mkdirs()
            val f = pageHighlightFile(page)
            if (strokes.isEmpty()) {
                if (f.exists()) f.delete()
                return
            }
            val arr = JSONArray()
            for (s in strokes) {
                val obj = JSONObject()
                obj.put("id", s.id)
                obj.put("c", s.colorId)
                obj.put("s", s.seed)
                obj.put("t", s.thicknessNorm.toDouble())
                val ptsArr = JSONArray()
                for (p in s.points) {
                    val po = JSONObject()
                    po.put("x", (p.nx * 10000f).toInt() / 10000.0)
                    po.put("y", (p.ny * 10000f).toInt() / 10000.0)
                    po.put("p", (p.pressure * 100f).toInt() / 100.0)
                    ptsArr.put(po)
                }
                obj.put("pts", ptsArr)
                arr.put(obj)
            }
            val tmp = java.io.File(dir, f.name + ".tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * Mengubah daftar titik mentah dari sapuan jari pengguna menjadi `BrushStroke` yang:
     * - Tidak perlu digesek bolak-balik (sekali tarik langsung membentuk pita kuas penuh seukuran baris ayat)
     * - Meredam getaran vertikal tangan (Auto-Guided Horizontal Assist) jika arah sapuan dominan mendatar,
     *   namun tetap menyisakan lengkungan alami tangan pengguna.
     * - Jika pengguna hanya mengetuk singkat pada 1 kata, otomatis membuat sapuan kuas pendek di kata tersebut.
     */
    fun buildGuidedOrganicStroke(
        rawNormPoints: List<Pair<Float, Float>>,
        colorId: Int
    ): BrushStroke? {
        if (rawNormPoints.isEmpty()) return null

        val seed = ((rawNormPoints.first().first * 9973f).toInt() xor
            (rawNormPoints.last().second * 7919f).toInt() xor
            (System.nanoTime() and 0xFFFF).toInt())

        // Jika pengguna hanya tap atau tarik sangat pendek (< 1.8% lebar halaman), buat sapuan kuas 1 kata otomatis
        val first = rawNormPoints.first()
        val last = rawNormPoints.last()
        val totalSpan = hypot(last.first - first.first, last.second - first.second)
        val workingPoints: List<Pair<Float, Float>> = if (rawNormPoints.size <= 2 || totalSpan < 0.018f) {
            val cx = first.first.coerceIn(0.05f, 0.95f)
            val cy = first.second.coerceIn(0.03f, 0.97f)
            val halfWord = 0.042f
            listOf(
                (cx + halfWord) to cy,
                cx to (cy - 0.0012f),
                (cx - halfWord) to (cy + 0.0008f)
            )
        } else {
            rawNormPoints
        }

        // Hitung rentang horizontal vs vertikal
        val dxTotal = kotlin.math.abs(workingPoints.last().first - workingPoints.first().first)
        val dyTotal = kotlin.math.abs(workingPoints.last().second - workingPoints.first().second)
        val isMostlyHorizontal = dxTotal > dyTotal * 1.4f

        // Rata-rata Y terbobot untuk mempermudah stabilo lurus mengikuti baris mushaf tanpa terlihat kaku
        val avgY = workingPoints.map { it.second }.average().toFloat()

        // Subsample & smooth titik-titik agar kurva kuas mengalir lembut
        val resampled = ArrayList<BrushPoint>()
        val targetStep = 0.012f
        var prevX = workingPoints.first().first
        var prevY = if (isMostlyHorizontal) {
            workingPoints.first().second * 0.35f + avgY * 0.65f
        } else {
            workingPoints.first().second
        }
        resampled.add(BrushPoint(prevX, prevY, 1.05f))

        for (i in 1 until workingPoints.size) {
            val rx = workingPoints[i].first
            // Soft-guide Y نحو rata-rata baris tapi tetap simpan 35% gerakan asli tangan!
            val ry = if (isMostlyHorizontal) {
                workingPoints[i].second * 0.35f + avgY * 0.65f
            } else {
                workingPoints[i].second
            }
            val dist = hypot(rx - prevX, ry - prevY)
            if (dist >= targetStep || i == workingPoints.size - 1) {
                // Variasi tekanan alami berdasarkan kecepatan segmen & posisi sepanjang tarikan
                val progress = i.toFloat() / (workingPoints.size - 1).coerceAtLeast(1)
                val speedFactor = (0.022f / (dist + 0.008f)).coerceIn(0.78f, 1.24f)
                val archFactor = 0.92f + 0.16f * sin(progress * PI.toFloat())
                val pressure = (speedFactor * archFactor).coerceIn(0.76f, 1.28f)
                resampled.add(BrushPoint(rx, ry, pressure))
                prevX = rx
                prevY = ry
            }
        }

        if (resampled.size == 1) {
            val p = resampled.first()
            resampled.add(BrushPoint((p.nx - 0.04f).coerceAtLeast(0.02f), p.ny, 0.95f))
        }

        // Tinggi kuas sekitar 1 baris mushaf (3.4% tinggi gambar halaman)
        return BrushStroke(
            id = System.currentTimeMillis(),
            colorId = colorId,
            seed = seed,
            thicknessNorm = 0.034f,
            points = resampled
        )
    }

    // Reusable objects for zero-allocation Canvas drawing
    private val strokePath = Path()
    private val bristlePath = Path()
    private val darkMultiplyMode = PorterDuffXfermode(PorterDuff.Mode.DARKEN)
    private val nightScreenMode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)

    /**
     * Menggambar seluruh coretan stabilo di atas `pageDstRect` dengan tekstur sapuan kuas organik
     * (chisel tip miring, variasi tepi kuas unik per seed, dan blend mode yang menjaga huruf Al-Qur'an tetap tajam).
     */
    fun drawPageHighlights(
        canvas: Canvas,
        strokes: List<BrushStroke>,
        pageDstRect: Rect,
        paint: Paint,
        nightMode: Boolean
    ) {
        if (strokes.isEmpty()) return
        val rw = pageDstRect.width().toFloat()
        val rh = pageDstRect.height().toFloat()
        if (rw <= 1f || rh <= 1f) return

        val oldXfer = paint.xfermode
        val oldStyle = paint.style
        paint.style = Paint.Style.FILL
        paint.xfermode = if (nightMode) nightScreenMode else darkMultiplyMode

        for (stroke in strokes) {
            val brushColor = BrushColor.fromId(stroke.colorId)
            val baseColor = if (nightMode) brushColor.nightArgb else brushColor.dayArgb

            buildOrganicBrushRibbonPath(
                outMainPath = strokePath,
                outBristlePath = bristlePath,
                stroke = stroke,
                left = pageDstRect.left.toFloat(),
                top = pageDstRect.top.toFloat(),
                rw = rw,
                rh = rh
            )

            // 1. Lapisan utama sapuan kuas stabilo
            paint.color = baseColor
            canvas.drawPath(strokePath, paint)

            // 2. Lapisan aksen serat kuas dalam (memberi tekstur tinta kuas basah yang khas di tepi sapuan)
            val a = (android.graphics.Color.alpha(baseColor) * 0.45f).toInt()
            val r = android.graphics.Color.red(baseColor)
            val g = android.graphics.Color.green(baseColor)
            val b = android.graphics.Color.blue(baseColor)
            paint.color = android.graphics.Color.argb(a, r, g, b)
            canvas.drawPath(bristlePath, paint)
        }

        paint.xfermode = oldXfer
        paint.style = oldStyle
    }

    /**
     * Membentuk poligon pita kuas kaligrafi organik (Organic Brush Ribbon):
     * - Ujung awal & akhir memiliki potongan mata kuas miring (chisel angle ~28 derajat) + efek bulu kuas.
     * - Tepi atas dan bawah pita memiliki gelombang mikro organik unik dari `stroke.seed` & `point.pressure`
     *   sehingga setiap coretan memiliki siluet sapuan tangan yang unik (tidak pernah berupa kotak kaku).
     */
    private fun buildOrganicBrushRibbonPath(
        outMainPath: Path,
        outBristlePath: Path,
        stroke: BrushStroke,
        left: Float,
        top: Float,
        rw: Float,
        rh: Float
    ) {
        outMainPath.reset()
        outBristlePath.reset()
        val pts = stroke.points
        if (pts.size < 2) return

        val baseHalfH = (stroke.thicknessNorm * rh * 0.5f).coerceAtLeast(6f)
        val seedFloat = (stroke.seed and 0x7FFF).toFloat()

        // Hitung koordinat layar setiap titik
        val n = pts.size
        val sx = FloatArray(n)
        val sy = FloatArray(n)
        for (i in 0 until n) {
            sx[i] = left + pts[i].nx * rw
            sy[i] = top + pts[i].ny * rh
        }

        val upperX = FloatArray(n)
        val upperY = FloatArray(n)
        val lowerX = FloatArray(n)
        val lowerY = FloatArray(n)

        val innerUpperX = FloatArray(n)
        val innerUpperY = FloatArray(n)
        val innerLowerX = FloatArray(n)
        val innerLowerY = FloatArray(n)

        for (i in 0 until n) {
            val prevIdx = (i - 1).coerceAtLeast(0)
            val nextIdx = (i + 1).coerceAtMost(n - 1)
            var tx = sx[nextIdx] - sx[prevIdx]
            var ty = sy[nextIdx] - sy[prevIdx]
            val len = hypot(tx, ty).coerceAtLeast(0.001f)
            tx /= len
            ty /= len

            // Vektor normal tegak lurus arah sapuan
            val nx = -ty
            val ny = tx

            val t = i.toFloat() / (n - 1).coerceAtLeast(1)

            // Variasi organik unik per seed + tekanan tangan pengguna
            val waveTop = sin(t * 11.3f + seedFloat * 0.17f) * 0.09f +
                cos(t * 23.7f + seedFloat * 0.31f) * 0.05f
            val waveBot = cos(t * 13.1f + seedFloat * 0.23f) * 0.09f +
                sin(t * 19.3f + seedFloat * 0.41f) * 0.05f

            // Taper lembut di ujung awal (masuknya kuas) dan ujung akhir (angkatan kuas)
            val entryExitTaper = when {
                t < 0.08f -> 0.82f + 0.18f * (t / 0.08f)
                t > 0.88f -> 0.72f + 0.28f * ((1f - t) / 0.12f)
                else -> 1.0f
            }

            val p = pts[i].pressure * entryExitTaper
            val halfTop = baseHalfH * (p + waveTop).coerceIn(0.55f, 1.38f)
            val halfBot = baseHalfH * (p + waveBot).coerceIn(0.55f, 1.38f)

            // Kemiringan mata kuas kaligrafi (chisel slant) pada ujung awal & akhir
            val chiselSlant = when (i) {
                0 -> baseHalfH * 0.34f
                n - 1 -> -baseHalfH * 0.38f
                else -> 0f
            }

            upperX[i] = sx[i] + nx * halfTop + tx * chiselSlant
            upperY[i] = sy[i] + ny * halfTop + ty * chiselSlant
            lowerX[i] = sx[i] - nx * halfBot - tx * chiselSlant * 0.7f
            lowerY[i] = sy[i] - ny * halfBot - ty * chiselSlant * 0.7f

            // Pita serat kuas bagian dalam (sedikit bergeser untuk efek tekstur sapuan kuas asli)
            val bristleTop = halfTop * (0.68f + 0.12f * sin(t * 17f + seedFloat))
            val bristleBot = halfBot * (0.74f + 0.10f * cos(t * 15f + seedFloat))
            innerUpperX[i] = sx[i] + nx * bristleTop + tx * (chiselSlant * 0.6f)
            innerUpperY[i] = sy[i] + ny * bristleTop + ty * (chiselSlant * 0.6f)
            innerLowerX[i] = sx[i] - nx * bristleBot - tx * (chiselSlant * 0.4f)
            innerLowerY[i] = sy[i] - ny * bristleBot - ty * (chiselSlant * 0.4f)
        }

        buildSmoothClosedRibbon(outMainPath, upperX, upperY, lowerX, lowerY, n)
        buildSmoothClosedRibbon(outBristlePath, innerUpperX, innerUpperY, innerLowerX, innerLowerY, n)
    }

    private fun buildSmoothClosedRibbon(
        path: Path,
        ux: FloatArray,
        uy: FloatArray,
        lx: FloatArray,
        ly: FloatArray,
        n: Int
    ) {
        path.moveTo(ux[0], uy[0])
        for (i in 0 until n - 1) {
            val midX = (ux[i] + ux[i + 1]) * 0.5f
            val midY = (uy[i] + uy[i + 1]) * 0.5f
            path.quadTo(ux[i], uy[i], midX, midY)
        }
        path.lineTo(ux[n - 1], uy[n - 1])

        // Ujung akhir kuas sedikit melengkung organik
        val endMidX = (ux[n - 1] + lx[n - 1]) * 0.5f
        val endMidY = (uy[n - 1] + ly[n - 1]) * 0.5f
        path.quadTo(endMidX, endMidY, lx[n - 1], ly[n - 1])

        for (i in n - 1 downTo 1) {
            val midX = (lx[i] + lx[i - 1]) * 0.5f
            val midY = (ly[i] + ly[i - 1]) * 0.5f
            path.quadTo(lx[i], ly[i], midX, midY)
        }
        path.lineTo(lx[0], ly[0])

        val startMidX = (lx[0] + ux[0]) * 0.5f
        val startMidY = (ly[0] + uy[0]) * 0.5f
        path.quadTo(startMidX, startMidY, ux[0], uy[0])
        path.close()
    }
}
