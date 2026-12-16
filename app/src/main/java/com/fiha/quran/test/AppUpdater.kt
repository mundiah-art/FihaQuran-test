package com.fiha.quran.test

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Mengecek pembaruan aplikasi dari GitHub Releases (mundiah-art/FihaQuran-test),
 * menampilkan Changelog, mengunduh file APK terbaru, dan langsung memicu instalasi di dalam aplikasi.
 */
object AppUpdater {

    private const val RELEASES_API = "https://api.github.com/repos/mundiah-art/FihaQuran-test/releases"

    data class ReleaseInfo(
        val tagName: String,
        val versionName: String,
        val title: String,
        val changelog: String,
        val apkDownloadUrl: String,
        val apkSizeBytes: Long,
        val isNewer: Boolean
    )

    enum class Status { IDLE, CHECKING, AVAILABLE, UP_TO_DATE, DOWNLOADING, READY_TO_INSTALL, ERROR }

    data class UpdateState(
        val status: Status = Status.IDLE,
        val release: ReleaseInfo? = null,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val apkFile: File? = null,
        val errorMessage: String = ""
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    fun checkForUpdates(
        currentVersionName: String,
        onResult: (UpdateState) -> Unit
    ) {
        onResult(UpdateState(status = Status.CHECKING))
        thread(name = "FihaQuran-UpdateCheck") {
            try {
                val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "FihaQuran-Android")
                }
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IOException("GitHub API merespons HTTP $code")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val arr = JSONArray(body)
                var latestReleaseJson: JSONObject? = null
                var apkAssetJson: JSONObject? = null

                // Cari rilis terbaru yang memiliki file .apk (abaikan tag quran-assets)
                for (i in 0 until arr.length()) {
                    val rel = arr.getJSONObject(i)
                    val tag = rel.optString("tag_name", "")
                    if (tag == "quran-assets" || rel.optBoolean("draft", false)) continue
                    val assets = rel.optJSONArray("assets") ?: continue
                    for (j in 0 until assets.length()) {
                        val asset = assets.getJSONObject(j)
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            latestReleaseJson = rel
                            apkAssetJson = asset
                            break
                        }
                    }
                    if (latestReleaseJson != null) break
                }

                if (latestReleaseJson == null || apkAssetJson == null) {
                    mainHandler.post {
                        onResult(UpdateState(status = Status.UP_TO_DATE))
                    }
                    return@thread
                }

                val tagName = latestReleaseJson.optString("tag_name", "")
                val cleanRemoteVer = tagName.removePrefix("v").removePrefix("V").trim()
                val cleanLocalVer = currentVersionName.removePrefix("v").removePrefix("V").trim()
                val isNewer = compareSemVer(cleanRemoteVer, cleanLocalVer) > 0

                val rawTitle = if (latestReleaseJson.isNull("name")) "" else latestReleaseJson.optString("name", "")
                val rawBody = if (latestReleaseJson.isNull("body")) "" else latestReleaseJson.optString("body", "")

                val info = ReleaseInfo(
                    tagName = tagName,
                    versionName = cleanRemoteVer.ifEmpty { tagName },
                    title = rawTitle.takeIf { it.isNotBlank() && it != "null" } ?: "FihaQuran $tagName",
                    changelog = formatReleaseChangelog(tagName, rawBody),
                    apkDownloadUrl = apkAssetJson.optString("browser_download_url", ""),
                    apkSizeBytes = apkAssetJson.optLong("size", 0L),
                    isNewer = isNewer
                )

                mainHandler.post {
                    onResult(
                        UpdateState(
                            status = if (isNewer) Status.AVAILABLE else Status.UP_TO_DATE,
                            release = info
                        )
                    )
                }
            } catch (e: Throwable) {
                mainHandler.post {
                    onResult(
                        UpdateState(
                            status = Status.ERROR,
                            errorMessage = e.message ?: "Gagal memeriksa update"
                        )
                    )
                }
            }
        }
    }

    fun downloadAndInstall(
        context: Context,
        release: ReleaseInfo,
        onState: (UpdateState) -> Unit
    ) {
        onState(
            UpdateState(
                status = Status.DOWNLOADING,
                release = release,
                downloadedBytes = 0L,
                totalBytes = release.apkSizeBytes
            )
        )
        thread(name = "FihaQuran-ApkDownload") {
            try {
                val outFile = File(context.cacheDir, "FihaQuran-${release.versionName}.apk")
                if (outFile.exists()) outFile.delete()

                val conn = (URL(release.apkDownloadUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "FihaQuran-Android")
                }
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IOException("HTTP $code saat mengunduh APK")
                }
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
                var done = 0L
                var lastReport = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - lastReport > 120) {
                                lastReport = now
                                val snapshotDone = done
                                mainHandler.post {
                                    onState(
                                        UpdateState(
                                            status = Status.DOWNLOADING,
                                            release = release,
                                            downloadedBytes = snapshotDone,
                                            totalBytes = total
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                conn.disconnect()

                mainHandler.post {
                    onState(
                        UpdateState(
                            status = Status.READY_TO_INSTALL,
                            release = release,
                            downloadedBytes = done,
                            totalBytes = total,
                            apkFile = outFile
                        )
                    )
                    installApk(context, outFile)
                }
            } catch (e: Throwable) {
                mainHandler.post {
                    onState(
                        UpdateState(
                            status = Status.ERROR,
                            release = release,
                            errorMessage = e.message ?: "Gagal mengunduh update APK"
                        )
                    )
                }
            }
        }
    }

    fun installApk(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(permIntent)
                return
            }
        }
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    /**
     * Membersihkan teks markdown rilis GitHub dan menyediakan catatan rilis Bahasa Indonesia
     * yang lengkap jika body di GitHub hanya berisi link compare otomatis ("Full Changelog: ...").
     */
    private fun formatReleaseChangelog(tagName: String, rawBody: String): String {
        val cleaned = rawBody
            .replace("\r\n", "\n")
            .lines()
            .filterNot { it.trim().startsWith("**Full Changelog**:") || it.trim().startsWith("Full Changelog:") }
            .joinToString("\n") { line ->
                line.trimStart()
                    .removePrefix("### ")
                    .removePrefix("## ")
                    .removePrefix("# ")
                    .replace("**", "")
                    .replace("`", "")
            }
            .trim()

        if (cleaned.isNotBlank() && cleaned != "null") {
            return cleaned
        }

        return when (tagName.removePrefix("v").removePrefix("V")) {
            "1.7.1", "1.7.0" ->
                "• ✨ Sensasi Menyibak Lembaran Mushaf Cepat (Slider 1–20 Halaman per Juz): Geser slider halaman di bagian bawah untuk merasakan efek lembaran kertas yang tersibak halus mengikuti jari Anda, lengkap dengan penomoran 20 halaman penuh yang seragam (Juz 1–29) dan indikator progres per Juz.\n" +
                    "• 📖 Ayunan Kertas 3D Lebih Hidup & Mendarat Halus: Lipatan kertas terasa lentur saat ditarik dari tengah maupun sudut halaman dan menutup lembut tanpa hentakan.\n" +
                    "• 📚 Visual Tumpukan Lembaran & Lipatan Tengah Buku: Mudah membedakan halaman kanan (ganjil) dan kiri (genap) dengan tumpukan 3 lembar kertas di tepi luar serta bayangan jilidan tengah.\n" +
                    "• 🎯 Deteksi Ayat Mirip (Mutasyabihat) Lebih Fokus & 6.236 Ayat Lengkap: Hasil pencocokan disaring minimal kemiripan 50% dengan database 100% utuh 6.236 ayat.\n" +
                    "• 🕌 Penyempurnaan Mushaf V2 1421H & Tata Letak: Kaligrafi angka nomor ayat V2 Madani, mushaf presisi di tengah layar, dan kartu pilihan tipe halaman yang rapi."
            "1.6.1", "1.6.0" ->
                "• Pilihan Tipe Halaman Mushaf: Classic (1405H) & V2 1421H Madani (KFGQPC) dengan pratinjau Hal. 604.\n" +
                    "• Ornamen kepala surah hijau zamrud & penanda nomor ayat hijau sage resmi 1421H.\n" +
                    "• Dialog konfirmasi \"Mau unduh paket V2 Madani?\" untuk mengunduh paket penuh 604 halaman (~50 MB) sebelum mengaktifkan V2 Madani.\n" +
                    "• Perbaikan deteksi kata stabilo & pencocokan ayat mirip (Mutasyabihat).\n" +
                    "• Buka aplikasi jauh lebih cepat tanpa lag penyimpanan."
            else -> "Pembaruan FihaQuran $tagName"
        }
    }

    /** Membandingkan 2 versi semver seperti "1.3.0" vs "1.2.0". */
    private fun compareSemVer(v1: String, v2: String): Int {
        val p1 = v1.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val p2 = v2.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(p1.size, p2.size)
        for (i in 0 until maxLen) {
            val a = p1.getOrElse(i) { 0 }
            val b = p2.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }
}
