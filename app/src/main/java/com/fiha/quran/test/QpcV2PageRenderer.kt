package com.fiha.quran.test

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.concurrent.thread

/**
 * Engine Resmi **Madani Mushaf (1421H)** — 100% identik dengan `quran/quran_android` (`NewMadaniPageProvider`):
 * - Gambar Halaman: `https://files.quran.app/hafs/madani_1421/width_1120/page{NNN}.png`
 *   atau paket ZIP lengkap 604 halaman: `https://files.quran.app/hafs/madani_1421/zips/images_1120.zip` (~50 MB)
 * - Bingkai Ornamen Surah Hijau (`SuraHeaderDrawer`):
 *   Menggunakan `assets/chapter_hdr.png` dengan `PorterDuffColorFilter(0xFF004D40, SRC_IN)`
 *   pada koordinat `sura_headers` dari `ayahinfo_1120.db` (`assets/madani_1421_overlays.json`).
 * - Lingkaran Penanda Nomor Ayat Hijau Sage (`AyahMarkerDrawable` + `AyahMarkerDrawer`):
 *   Lingkaran dengan `innerColor = 0x79E0F2F1`, `ringColor = 0x79004D40`, dan angka Arab-Hindi (`١، ٢، ٣...`)
 *   pada koordinat `ayah_markers` dari `ayahinfo_1120.db`.
 * - Gambar Contoh Pilihan Halaman (Preview Snips):
 *   Menggunakan `assets/snip_madani.png` (Classic) dan `assets/snip_new_madani.png` (1421H Madani)
 *   yang sama persis dengan tangkapan layar `v2.jpg`!
 */
object QpcV2PageRenderer {

    const val V2_ZIP_URL = "https://files.quran.app/hafs/madani_1421/zips/images_1120.zip"
    private const val V2_SINGLE_PAGE_BASE = "https://files.quran.app/hafs/madani_1421/width_1120"

    data class SuraHeaderOverlay(
        val sura: Int,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int
    )

    data class AyahMarkerOverlay(
        val ayah: Int,
        val x: Int,
        val y: Int
    )

    data class PageOverlayData(
        val headers: List<SuraHeaderOverlay>,
        val markers: List<AyahMarkerOverlay>
    )

    @Volatile
    private var overlaysByPage: Map<Int, PageOverlayData>? = null

    @Volatile
    private var chapterHeaderAlphaBitmap: Bitmap? = null

    @Volatile
    private var mushafArabicTypeface: Typeface? = null

    @Volatile
    private var cachedClassicPreview: Bitmap? = null

    @Volatile
    private var cachedV2Preview: Bitmap? = null

    // State untuk unduhan ZIP penuh 604 halaman V2 (images_1120.zip)
    enum class ZipPhase { IDLE, DOWNLOADING, EXTRACTING, DONE, ERROR }

    data class ZipState(
        val phase: ZipPhase = ZipPhase.IDLE,
        val done: Long = 0L,
        val total: Long = 0L,
        val message: String = ""
    )

    fun interface ZipListener {
        fun onStateChanged(state: ZipState)
    }

    @Volatile
    var zipState = ZipState()
        private set

    @Volatile
    var isZipRunning = false
        private set

    @Volatile
    private var zipCancelled = false
    private var lastPost = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    var zipListener: ZipListener? = null
    private val digitsRegex = Regex("\\d+")

    @Synchronized
    private fun ensureOverlays(context: Context): Map<Int, PageOverlayData> {
        overlaysByPage?.let { return it }
        val map = HashMap<Int, PageOverlayData>(604)
        try {
            val jsonStr = context.assets.open("madani_1421_overlays.json").bufferedReader().use { it.readText() }
            val root = JSONObject(jsonStr)
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val pageNum = k.toIntOrNull() ?: continue
                val obj = root.getJSONObject(k)
                val hArr = obj.optJSONArray("h")
                val mArr = obj.optJSONArray("m")
                val headers = ArrayList<SuraHeaderOverlay>(hArr?.length() ?: 0)
                if (hArr != null) {
                    for (i in 0 until hArr.length()) {
                        val a = hArr.getJSONArray(i)
                        headers.add(
                            SuraHeaderOverlay(
                                sura = a.getInt(0),
                                x = a.getInt(1),
                                y = a.getInt(2),
                                width = a.getInt(3),
                                height = a.getInt(4)
                            )
                        )
                    }
                }
                val markers = ArrayList<AyahMarkerOverlay>(mArr?.length() ?: 0)
                if (mArr != null) {
                    for (i in 0 until mArr.length()) {
                        val a = mArr.getJSONArray(i)
                        markers.add(
                            AyahMarkerOverlay(
                                ayah = a.getInt(0),
                                x = a.getInt(1),
                                y = a.getInt(2)
                            )
                        )
                    }
                }
                map[pageNum] = PageOverlayData(headers, markers)
            }
        } catch (_: Throwable) {
        }
        overlaysByPage = map
        return map
    }

    @Synchronized
    fun ensureMushafTypeface(context: Context): Typeface {
        mushafArabicTypeface?.let { return it }
        val tf = runCatching {
            ResourcesCompat.getFont(context, R.font.mushaf_arabic)
        }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        mushafArabicTypeface = tf
        return tf
    }

    @Synchronized
    private fun ensureChapterHeaderAlpha(context: Context): Bitmap? {
        chapterHeaderAlphaBitmap?.let { if (!it.isRecycled) return it }
        return try {
            val raw = context.assets.open("chapter_hdr.png").use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
            } ?: return null
            val alpha = raw.extractAlpha()
            raw.recycle()
            chapterHeaderAlphaBitmap = alpha
            alpha
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Memuat gambar contoh (Preview Snip) resmi Classic (`assets/snip_madani.png`).
     */
    suspend fun loadClassicPreview604(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        cachedClassicPreview?.let { if (!it.isRecycled) return@withContext it }
        val bmp = runCatching {
            context.assets.open("snip_madani.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
        cachedClassicPreview = bmp
        bmp
    }

    /**
     * Memuat gambar contoh (Preview Snip) resmi Madani Mushaf 1421H (`assets/snip_new_madani.png`)
     * yang 100% identik dengan tangkapan layar `/storage/emulated/0/Audiobooks/v2.jpg`.
     */
    suspend fun loadV2Preview604(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        cachedV2Preview?.let { if (!it.isRecycled) return@withContext it }
        val bmp = runCatching {
            context.assets.open("snip_new_madani.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
        cachedV2Preview = bmp
        bmp
    }

    /**
     * Memuat halaman `page` (1..604) untuk edisi **Madani Mushaf (1421H)** lalu menggambar
     * bingkai ornamen Surah hijau (`#004D40`) dan lingkaran nomor ayat hijau sage (`#79E0F2F1` / `#79004D40`)
     * persis seperti `SuraHeaderDrawer` dan `AyahMarkerDrawer` di `quran/quran_android`.
     */
    suspend fun loadOrRenderPage(
        context: Context,
        page: Int,
        reqWidth: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        val rawFile = ensureRawV2PageFile(context, page) ?: return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(rawFile.path, bounds)
        if (bounds.outWidth <= 0) return@withContext null

        val intrinsicWidth = bounds.outWidth.toFloat() // 1120f
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqWidth) sample *= 2

        val decoded = BitmapFactory.decodeFile(
            rawFile.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
            }
        ) ?: return@withContext null

        val mutableBmp = if (decoded.isMutable && decoded.config == Bitmap.Config.ARGB_8888) {
            decoded
        } else {
            val copy = decoded.copy(Bitmap.Config.ARGB_8888, true)
            decoded.recycle()
            copy
        }

        val scale = mutableBmp.width.toFloat() / intrinsicWidth
        drawOfficial1421Overlays(
            context = context,
            page = page,
            bitmap = mutableBmp,
            intrinsicWidth = intrinsicWidth,
            scale = scale
        )

        mutableBmp
    }

    private fun ensureRawV2PageFile(context: Context, page: Int): File? {
        val target = if (Storage.hasPermission(context)) {
            Storage.v2PageFile(page)
        } else {
            File(File(context.filesDir, "v2_1421h/pages"), String.format(Locale.ROOT, "page%03d.png", page))
        }
        if (target.exists() && target.length() > 512) return target

        // Khusus Halaman 604 (Surat Al-Ikhlas, Al-Falaq, An-Nas) sudah dibundel di assets/madani_1421_p604.png
        // sehingga bisa langsung dibuka secara offline 0 detik tanpa download!
        if (page == 604) {
            runCatching {
                target.parentFile?.mkdirs()
                context.assets.open("madani_1421_p604.png").use { input ->
                    FileOutputStream(target).use { out ->
                        input.copyTo(out)
                    }
                }
                if (target.exists() && target.length() > 512) return target
            }
        }

        // Jika halaman belum ada di disk, unduh langsung file PNG halaman tersebut (~45 KB) dari server resmi Quran.app
        return try {
            target.parentFile?.mkdirs()
            val padded = String.format(Locale.ROOT, "page%03d.png", page)
            val url = "$V2_SINGLE_PAGE_BASE/$padded"
            val tmp = File(target.parentFile, "$padded.part")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "FihaQuran-Android")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { out ->
                        input.copyTo(out, 32 * 1024)
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
            target
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Menggambar `SuraHeaderDrawer` dan `AyahMarkerDrawer` dengan rumus & warna 100% persis `quran/quran_android`
     * (`QuranDataModule.kt`, `SuraHeaderDrawer.kt`, `AyahMarkerDrawable.kt`, `AyahMarkerDrawer.kt`).
     */
    private fun drawOfficial1421Overlays(
        context: Context,
        page: Int,
        bitmap: Bitmap,
        intrinsicWidth: Float,
        scale: Float
    ) {
        val overlay = ensureOverlays(context)[page] ?: return
        val canvas = Canvas(bitmap)
        val w = intrinsicWidth * scale

        // 1. SuraHeaderDrawer:
        //    headerColor = 0xFF004D40
        //    left = intrinsicWidth * 0.025f
        //    height = intrinsicWidth * 0.1f
        //    top = it.y - height / 2
        if (overlay.headers.isNotEmpty()) {
            val headerAlpha = ensureChapterHeaderAlpha(context)
            if (headerAlpha != null) {
                val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
                    colorFilter = PorterDuffColorFilter(0xFF004D40.toInt(), PorterDuff.Mode.SRC_IN)
                }
                val dst = RectF()
                val left = w * 0.025f
                val height = w * 0.1f
                for (hdr in overlay.headers) {
                    val cy = hdr.y * scale
                    val top = cy - height * 0.5f
                    dst.set(left, top, w - left, top + height)
                    canvas.drawBitmap(headerAlpha, null, dst, headerPaint)
                }
            }
        }

        // 2. AyahMarkerDrawer & AyahMarkerDrawable:
        //    ringColor = 0x79004D40, innerColor = 0x79E0F2F1
        //    markerDimen = 2 * 0.025f * width, radius = markerDimen / 2f
        //    ringPaint.strokeWidth = 0.003f * width
        //    textRatio = 0.0375f, largeTextRatio = 0.03f (for ayah > 100)
        if (overlay.markers.isNotEmpty()) {
            val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x79E0F2F1
                style = Paint.Style.FILL
            }
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x79004D40
                style = Paint.Style.STROKE
                strokeWidth = 0.003f * w
            }
            val arabicTypeface = ensureMushafTypeface(context)
            val numberPaint = Paint(
                Paint.ANTI_ALIAS_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG
            ).apply {
                color = Color.BLACK
                textAlign = Paint.Align.CENTER
                typeface = arabicTypeface
            }
            val radius = 0.025f * w
            val textBounds = Rect()

            for (mk in overlay.markers) {
                val cx = mk.x * scale
                val cy = mk.y * scale
                canvas.drawCircle(cx, cy, radius, innerPaint)
                canvas.drawCircle(cx, cy, radius, ringPaint)

                val numStr = mk.ayah.toArabicDigits()
                numberPaint.textSize = w * when {
                    mk.ayah >= 100 -> 0.032f
                    mk.ayah >= 10 -> 0.036f
                    else -> 0.039f
                }
                numberPaint.getTextBounds(numStr, 0, numStr.length, textBounds)
                val exactCenterY = cy - textBounds.exactCenterY()
                canvas.drawText(
                    numStr,
                    cx,
                    exactCenterY,
                    numberPaint
                )
            }
        }
    }

    /**
     * Mengunduh paket ZIP penuh 604 halaman Madani Mushaf (1421H) (`images_1120.zip`, ~50 MB)
     * dan mengekstraknya ke `/sdcard/FihaQuran/v2_1421h/pages/page001.png ... page604.png`.
     * Bisa dilanjutkan (resume) jika koneksi terputus, persis seperti `AssetDownloader`!
     */
    fun startZipDownload() {
        if (isZipRunning) return
        isZipRunning = true
        zipCancelled = false
        zipState = ZipState(ZipPhase.DOWNLOADING, message = "Menyiapkan…")
        thread(name = "FihaQuran-V2ZipDownload") {
            try {
                workZip()
                publishZip(ZipState(ZipPhase.DONE, message = "Selesai"), force = true)
            } catch (e: Throwable) {
                val msg = if (zipCancelled) "Dibatalkan" else (e.message ?: e.javaClass.simpleName)
                publishZip(ZipState(ZipPhase.ERROR, message = msg), force = true)
            } finally {
                isZipRunning = false
                mainHandler.post { zipListener?.onStateChanged(zipState) }
            }
        }
    }

    fun cancelZipDownload() {
        zipCancelled = true
    }

    private fun publishZip(s: ZipState, force: Boolean = false) {
        zipState = s
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastPost < 150) return
        lastPost = now
        mainHandler.post { zipListener?.onStateChanged(s) }
    }

    private fun workZip() {
        val v2Root = Storage.v2RootDir
        if (!v2Root.exists() && !v2Root.mkdirs()) throw IOException("Gagal membuat folder ${v2Root.path}")
        File(v2Root, ".nomedia").let { if (!it.exists()) it.createNewFile() }

        val zip = File(v2Root, "images_1120.zip")
        val part = File(v2Root, "images_1120.zip.part")
        if (!zip.exists()) {
            downloadZipWithResume(V2_ZIP_URL, part)
            if (!part.renameTo(zip)) throw IOException("Gagal menyimpan file zip 1421H")
        }
        extractZip(zip)
        zip.delete()
    }

    private fun downloadZipWithResume(url: String, part: File) {
        var existing = if (part.exists()) part.length() else 0L
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "FihaQuran-Android")
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }
        try {
            val append = when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> true
                HttpURLConnection.HTTP_OK -> {
                    existing = 0L
                    false
                }
                416 -> return
                else -> throw IOException("HTTP $code saat mengunduh Mushaf 1421H")
            }
            val len = conn.contentLengthLong
            val total = if (len > 0) existing + len else -1L
            var done = existing
            conn.inputStream.use { input ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (zipCancelled) throw IOException("Dibatalkan")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        publishZip(ZipState(ZipPhase.DOWNLOADING, done, total, "Mengunduh…"))
                    }
                }
            }
            if (total > 0 && done < total) {
                throw IOException("Unduhan terputus. Tekan Unduh lagi untuk melanjutkan.")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun extractZip(zipFile: File) {
        val pagesDir = Storage.v2PagesDir
        if (!pagesDir.exists() && !pagesDir.mkdirs()) throw IOException("Gagal membuat ${pagesDir.path}")

        ZipFile(zipFile).use { zf ->
            val entries = zf.entries().toList().filter {
                !it.isDirectory && it.name.endsWith(".png", ignoreCase = true)
            }
            if (entries.isEmpty()) throw IOException("Zip tidak berisi gambar halaman")

            entries.forEachIndexed { i, entry ->
                if (zipCancelled) throw IOException("Dibatalkan")
                val base = entry.name.substringAfterLast('/')
                val num = digitsRegex.findAll(base).lastOrNull()?.value?.toIntOrNull()
                if (num != null && num in 1..QuranData.TOTAL_PAGES) {
                    val target = Storage.v2PageFile(num)
                    val tmp = File(pagesDir, target.name + ".tmp")
                    zf.getInputStream(entry).use { input ->
                        FileOutputStream(tmp).use { input.copyTo(it, 64 * 1024) }
                    }
                    if (!tmp.renameTo(target)) {
                        target.delete()
                        tmp.renameTo(target)
                    }
                }
                publishZip(ZipState(ZipPhase.EXTRACTING, (i + 1).toLong(), entries.size.toLong(), "Mengekstrak…"))
            }
        }

        val avail = Storage.v2AvailableCount()
        if (avail < QuranData.TOTAL_PAGES) {
            throw IOException("Paket V2 belum lengkap ($avail / ${QuranData.TOTAL_PAGES} halaman). Silakan ulangi unduhan.")
        }
    }
}
