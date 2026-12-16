package com.fiha.quran.test

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.fiha.quran.test.ui.theme.FihaQuranTheme
import com.fiha.quran.test.ui.theme.applyFihaEdgeToEdge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Halaman Pengaturan Penuh (Full-Screen Activity) lengkap dengan:
 * - Pengaturan Pembaca Mushaf (Efek Membalik Kertas 3D & Mode Malam)
 * - Status Stabilo Kuas & Penyimpanan Assets Mushaf
 * - Cek Update Aplikasi dari GitHub Release
 * - Profil Pembuat Aplikasi (M. Maimun Murod) dengan Logo Platform (Saweria, Facebook, WhatsApp)
 * - Lisensi & Kredit Sumber Data Terbuka
 */
class SettingsActivity : ComponentActivity(), AssetDownloader.Listener {

    private lateinit var prefs: Prefs
    private var refreshJob: Job? = null
    private var pageCurlEnabled by mutableStateOf(true)
    private var nightMode by mutableStateOf(false)
    private var mushafLayout by mutableStateOf(Prefs.LAYOUT_CLASSIC)
    private var hasPermission by mutableStateOf(false)
    private var availablePages by mutableIntStateOf(0)
    private var v2AvailablePages by mutableIntStateOf(0)
    private var highlightedPagesCount by mutableIntStateOf(0)
    private var downloadState by mutableStateOf(AssetDownloader.state)
    private var updateState by mutableStateOf(AppUpdater.UpdateState())
    private var showUpdateDialog by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        refreshState()

        setContent {
            FihaQuranTheme(darkTheme = nightMode) {
                FullScreenSettingsView(
                    pageCurlEnabled = pageCurlEnabled,
                    nightMode = nightMode,
                    mushafLayout = mushafLayout,
                    hasPermission = hasPermission,
                    availablePages = availablePages,
                    v2AvailablePages = v2AvailablePages,
                    highlightedPagesCount = highlightedPagesCount,
                    downloadState = downloadState,
                    onBack = { finish() },
                    onTogglePageCurl = { enabled ->
                        prefs.pageCurlEnabled = enabled
                        pageCurlEnabled = enabled
                    },
                    onToggleNightMode = { enabled ->
                        prefs.nightMode = enabled
                        nightMode = enabled
                        QuranColors.isDark = enabled
                        applyFihaEdgeToEdge(enabled)
                    },
                    onSelectMushafLayout = { layout ->
                        prefs.mushafLayout = layout
                        mushafLayout = layout
                    },
                    onOpenSamplePage604 = {
                        prefs.lastPage = 604
                        startActivity(
                            Intent(this@SettingsActivity, ReaderActivity::class.java)
                                .putExtra(ReaderActivity.EXTRA_PAGE, 604)
                        )
                    },
                    onRefreshV2Count = {
                        v2AvailablePages = if (hasPermission) Storage.v2AvailableCount() else 0
                    },
                    onCheckUpdates = {
                        showUpdateDialog = true
                        AppUpdater.checkForUpdates(BuildConfig.VERSION_NAME) { st ->
                            updateState = st
                        }
                    },
                    onRequestPermission = { requestStoragePermission() },
                    onStartDownload = {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        AssetDownloader.start(BuildConfig.ASSETS_URL)
                        downloadState = AssetDownloader.state
                    },
                    onCancelDownload = { AssetDownloader.cancel() },
                    onOpenExternalUrl = { url -> openExternalLink(url) }
                )

                if (showUpdateDialog) {
                    AppUpdateDialog(
                        updateState = updateState,
                        onDownloadUpdate = { rel ->
                            AppUpdater.downloadAndInstall(this@SettingsActivity, rel) { st ->
                                updateState = st
                            }
                        },
                        onInstallReadyUpdate = { file ->
                            AppUpdater.installApk(this@SettingsActivity, file)
                        },
                        onRetryCheck = {
                            AppUpdater.checkForUpdates(BuildConfig.VERSION_NAME) { st ->
                                updateState = st
                            }
                        },
                        onDismiss = {
                            if (updateState.status != AppUpdater.Status.DOWNLOADING) {
                                showUpdateDialog = false
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AssetDownloader.listener = this
        refreshState()
    }

    override fun onPause() {
        AssetDownloader.listener = null
        super.onPause()
    }

    override fun onStateChanged(state: AssetDownloader.State) {
        downloadState = state
        if (state.phase == AssetDownloader.Phase.DONE || state.phase == AssetDownloader.Phase.ERROR) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            refreshState()
        }
    }

    private fun refreshState() {
        pageCurlEnabled = prefs.pageCurlEnabled
        nightMode = prefs.nightMode
        mushafLayout = prefs.mushafLayout
        QuranColors.isDark = nightMode
        applyFihaEdgeToEdge(nightMode)
        hasPermission = Storage.hasPermission(this)
        downloadState = AssetDownloader.state
        if (hasPermission) {
            if (Storage.quickIsClassicComplete()) {
                availablePages = QuranData.TOTAL_PAGES
            }
            if (Storage.quickIsV2Complete()) {
                v2AvailablePages = QuranData.TOTAL_PAGES
            }
            refreshJob?.cancel()
            refreshJob = lifecycleScope.launch(Dispatchers.IO) {
                val classicCnt = Storage.availableCount()
                val v2Cnt = Storage.v2AvailableCount()
                val hlCnt = HighlightManager.listHighlightedPages().size
                withContext(Dispatchers.Main) {
                    availablePages = classicCnt
                    v2AvailablePages = v2Cnt
                    highlightedPagesCount = hlCnt
                    if (mushafLayout == Prefs.LAYOUT_V2_1421H && v2Cnt < QuranData.TOTAL_PAGES) {
                        prefs.mushafLayout = Prefs.LAYOUT_CLASSIC
                        mushafLayout = Prefs.LAYOUT_CLASSIC
                    }
                }
            }
        } else {
            refreshJob?.cancel()
            availablePages = 0
            v2AvailablePages = 0
            highlightedPagesCount = 0
            if (mushafLayout == Prefs.LAYOUT_V2_1421H) {
                prefs.mushafLayout = Prefs.LAYOUT_CLASSIC
                mushafLayout = Prefs.LAYOUT_CLASSIC
            }
        }
    }

    private fun openExternalLink(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullScreenSettingsView(
    pageCurlEnabled: Boolean,
    nightMode: Boolean,
    mushafLayout: String,
    hasPermission: Boolean,
    availablePages: Int,
    v2AvailablePages: Int,
    highlightedPagesCount: Int,
    downloadState: AssetDownloader.State,
    onBack: () -> Unit,
    onTogglePageCurl: (Boolean) -> Unit,
    onToggleNightMode: (Boolean) -> Unit,
    onSelectMushafLayout: (String) -> Unit,
    onOpenSamplePage604: () -> Unit,
    onRefreshV2Count: () -> Unit,
    onCheckUpdates: () -> Unit,
    onRequestPermission: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    Scaffold(
        containerColor = QuranColors.SurfacePrimary,
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Kembali",
                                tint = QuranColors.IconTint
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "Pengaturan",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Normal,
                            color = QuranColors.TextPrimary
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = QuranColors.SurfacePrimary
                    )
                )
                HorizontalDivider(thickness = 1.dp, color = QuranColors.DividerColor)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .background(QuranColors.SurfacePrimary)
        ) {
            // ==================== SEKSI 1: TAMPILAN & PEMBACA MUSHAF ====================
            SettingsSectionHeader("TAMPILAN & PEMBACA MUSHAF")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTogglePageCurl(!pageCurlEnabled) }
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoStories,
                    contentDescription = null,
                    tint = QuranColors.PrimaryAccent,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Efek Membalik Kertas (3D Page Curl)",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        color = QuranColors.TextPrimary
                    )
                    Text(
                        text = "Lipatan lembaran kertas interaktif mengikuti jari dengan bayangan buku fisik. Matikan untuk geser datar standar.",
                        fontSize = 13.sp,
                        color = QuranColors.TextSecondary,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = pageCurlEnabled,
                    onCheckedChange = onTogglePageCurl,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = QuranColors.PrimaryAccent
                    )
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = QuranColors.DividerColor)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleNightMode(!nightMode) }
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.DarkMode,
                    contentDescription = null,
                    tint = QuranColors.IconTint,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mode Malam Mushaf",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        color = QuranColors.TextPrimary
                    )
                    Text(
                        text = "Latar belakang halaman gelap dengan teks terang agar mata tidak cepat lelah di tempat redup.",
                        fontSize = 13.sp,
                        color = QuranColors.TextSecondary,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = nightMode,
                    onCheckedChange = onToggleNightMode,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = QuranColors.PrimaryAccent
                    )
                )
            }

            // ==================== SEKSI 2: PILIHAN TIPE HALAMAN & FONT MUSHAF ====================
            SettingsSectionHeader("TIPE HALAMAN & FONT MUSHAF (CONTOH HAL. 604)")

            MushafLayoutSelectorSection(
                selectedLayout = mushafLayout,
                nightMode = nightMode,
                hasPermission = hasPermission,
                v2AvailablePages = v2AvailablePages,
                onSelectLayout = onSelectMushafLayout,
                onOpenSamplePage604 = onOpenSamplePage604,
                onRefreshV2Count = onRefreshV2Count,
                onRequestPermission = onRequestPermission
            )

            // ==================== SEKSI 3: HAFALAN & STABILO KUAS ====================
            SettingsSectionHeader("STABILO KUAS & DETEKSI MUTASYABIHAT")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Brush,
                    contentDescription = null,
                    tint = QuranColors.PrimaryAccent,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Stabilo Kuas Organik & Ayat Mirip",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        color = QuranColors.TextPrimary
                    )
                    Text(
                        text = "Sapu sekali pada kalimat ayat untuk menandai dan melihat daftar ayat lain yang mirip (Mutasyabihat).\n" +
                            "• Halaman bertanda stabilo: $highlightedPagesCount halaman\n" +
                            "• Lokasi file: ${HighlightManager.highlightsDir.absolutePath}",
                        fontSize = 13.sp,
                        color = QuranColors.TextSecondary,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }

            // ==================== SEKSI 3: PENYIMPANAN ASSETS MUSHAF ====================
            SettingsSectionHeader("PENYIMPANAN HALAMAN MUSHAF")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = QuranColors.IconTint,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Status Halaman: $availablePages / ${QuranData.TOTAL_PAGES} Halaman",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                            color = QuranColors.TextPrimary
                        )
                        Text(
                            text = "Path: ${Storage.pagesDir.absolutePath}\nFolder publik ini tetap aman walau aplikasi di-uninstall.",
                            fontSize = 13.sp,
                            color = QuranColors.TextSecondary,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }

                val isDownloading = downloadState.phase == AssetDownloader.Phase.DOWNLOADING ||
                    downloadState.phase == AssetDownloader.Phase.EXTRACTING

                if (!hasPermission) {
                    Button(
                        onClick = onRequestPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Berikan Izin Penyimpanan")
                    }
                } else if (isDownloading) {
                    val label = if (downloadState.phase == AssetDownloader.Phase.DOWNLOADING) {
                        "Mengunduh: ${formatMb(downloadState.done)}" +
                            if (downloadState.total > 0) " / ${formatMb(downloadState.total)}" else ""
                    } else {
                        "Mengekstrak: ${downloadState.done} / ${downloadState.total} halaman"
                    }
                    Text(label, fontSize = 13.sp, color = QuranColors.PrimaryAccent)
                    if (downloadState.total > 0) {
                        LinearProgressIndicator(
                            progress = { (downloadState.done.toFloat() / downloadState.total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = QuranColors.PrimaryAccent
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = QuranColors.PrimaryAccent
                        )
                    }
                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Batalkan Unduhan", color = QuranColors.TextPrimary)
                    }
                } else if (availablePages < QuranData.TOTAL_PAGES) {
                    Button(
                        onClick = onStartDownload,
                        colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unduh 604 Halaman Mushaf (~58 MB)")
                    }
                } else {
                    OutlinedButton(
                        onClick = onStartDownload,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, tint = QuranColors.PrimaryAccent)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Periksa / Unduh Ulang Assets Mushaf", color = QuranColors.PrimaryAccent)
                    }
                }
            }

            // ==================== SEKSI 4: PEMBARUAN APLIKASI ====================
            SettingsSectionHeader("PEMBARUAN APLIKASI")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCheckUpdates() }
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = QuranColors.PrimaryAccent,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cek Update Aplikasi",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        color = QuranColors.TextPrimary
                    )
                    Text(
                        text = "Versi terpasang: v${BuildConfig.VERSION_NAME} (Kode ${BuildConfig.VERSION_CODE})\nKetuk untuk memeriksa rilis terbaru & changelog dari GitHub.",
                        fontSize = 13.sp,
                        color = QuranColors.TextSecondary,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }

            // ==================== SEKSI 5: PROFIL PEMBUAT APLIKASI (AUTHOR) ====================
            SettingsSectionHeader("PEMBUAT APLIKASI & KONTAK")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(QuranColors.BannerBackground),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = QuranColors.PrimaryAccent,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "M. Maimun Murod",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = QuranColors.TextPrimary
                        )
                        Text(
                            text = "Pengembang FihaQuran • Hubungi melalui platform di bawah ini:",
                            fontSize = 12.5.sp,
                            color = QuranColors.TextSecondary,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }

                // 2 Tombol Logo Platform: Facebook & WhatsApp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Logo Facebook
                    PlatformLogoCard(
                        label = "Facebook",
                        borderColor = Color(0xFF1877F2),
                        bgColor = if (QuranColors.isDark) Color(0xFF162235) else Color(0xFFEFF6FF),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenExternalUrl("https://www.facebook.com/share/1A4M33pJ25/") }
                    ) {
                        FacebookLogoIcon(modifier = Modifier.size(32.dp))
                    }

                    // 2. Logo WhatsApp
                    PlatformLogoCard(
                        label = "WhatsApp",
                        borderColor = Color(0xFF25D366),
                        bgColor = if (QuranColors.isDark) Color(0xFF142A1E) else Color(0xFFE8F8EE),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenExternalUrl("https://wa.me/6281331990503") }
                    ) {
                        WhatsAppLogoIcon(modifier = Modifier.size(32.dp))
                    }
                }
            }

            // ==================== SEKSI 6: LISENSI & SUMBER DATA TERBUKA ====================
            SettingsSectionHeader("LISENSI & SUMBER TERBUKA")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = QuranColors.IconTint,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LicenseItem(
                            title = "Quran Mutashabihat Data",
                            detail = "Karya Qari Idrees Al-Asim & Waqar144 (github.com/Waqar144/Quran_Mutashabihat_Data) • Lisensi: CC0 1.0 Universal (Public Domain)."
                        )
                        LicenseItem(
                            title = "Mushaf Madinah Page Generator & Text API",
                            detail = "King Fahd Glorious Quran Printing Complex & Quran.com (github.com/quran/quran.com-images) • Open Source."
                        )
                        LicenseItem(
                            title = "Amiri Quran Font",
                            detail = "Khaled Hosny (Amiri Project) • Lisensi: SIL Open Font License 1.1 (OFL-1.1)."
                        )
                        LicenseItem(
                            title = "Android Jetpack Compose & Material 3",
                            detail = "Google / Android Open Source Project • Lisensi: Apache License 2.0."
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = QuranColors.DividerColor)
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun PlatformLogoCard(
    label: String,
    borderColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    logo: @Composable () -> Unit
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, borderColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            logo()
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = QuranColors.TextPrimary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun FacebookLogoIcon(modifier: Modifier = Modifier) {
    // Logo resmi Facebook: Lingkaran biru #1877F2 dengan huruf 'f' putih khas
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(
            color = Color(0xFF1877F2),
            radius = w * 0.48f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
        val fPath = Path().apply {
            // Batang vertikal + lengkung atas huruf 'f'
            moveTo(w * 0.63f, h * 0.27f)
            lineTo(w * 0.56f, h * 0.27f)
            cubicTo(w * 0.49f, h * 0.27f, w * 0.47f, h * 0.31f, w * 0.47f, h * 0.38f)
            lineTo(w * 0.47f, h * 0.82f)
            // Palang ngang huruf 'f'
            moveTo(w * 0.37f, h * 0.51f)
            lineTo(w * 0.61f, h * 0.51f)
        }
        drawPath(
            path = fPath,
            color = Color.White,
            style = Stroke(width = w * 0.115f, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun WhatsAppLogoIcon(modifier: Modifier = Modifier) {
    // Logo resmi WhatsApp: Balon chat hijau #25D366 dengan gagang telepon putih di tengah
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.48f)
        val r = w * 0.44f

        // Ekor balon chat di kiri bawah
        val tail = Path().apply {
            moveTo(w * 0.14f, h * 0.87f)
            lineTo(w * 0.22f, h * 0.67f)
            lineTo(w * 0.36f, h * 0.79f)
            close()
        }
        drawPath(tail, color = Color(0xFF25D366))
        drawCircle(color = Color(0xFF25D366), radius = r, center = center)

        // Ring putih tipis balon WhatsApp
        drawCircle(
            color = Color.White,
            radius = r * 0.82f,
            center = center,
            style = Stroke(width = w * 0.055f)
        )

        // Lengkungan gagang telepon putih di dalam balon
        val phonePath = Path().apply {
            moveTo(w * 0.38f, h * 0.37f)
            cubicTo(w * 0.35f, h * 0.45f, w * 0.42f, h * 0.57f, w * 0.53f, h * 0.62f)
            cubicTo(w * 0.58f, h * 0.64f, w * 0.62f, h * 0.61f, w * 0.64f, h * 0.57f)
        }
        drawPath(
            path = phonePath,
            color = Color.White,
            style = Stroke(width = w * 0.095f, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun LicenseItem(
    title: String,
    detail: String
) {
    Column {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = QuranColors.TextPrimary
        )
        Text(
            text = detail,
            fontSize = 12.5.sp,
            color = QuranColors.TextSecondary,
            modifier = Modifier.padding(top = 1.dp)
        )
    }
}

private val PreviewInvertMatrix = ColorMatrix(
    floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f
    )
)

/**
 * Pemilih Tipe Halaman Mushaf dengan Contoh Visual Halaman 604 (Surat Al-Ikhlas, Al-Falaq, An-Nas):
 * 1. Classic (1405H Madani)
 * 2. KFGQPC V2 (1421H Madani) — `zonetecde/mushaf-layout#v2` & `qul.tarteel.ai` / `fonts.quran.ws`
 */
@Composable
private fun MushafLayoutSelectorSection(
    selectedLayout: String,
    nightMode: Boolean,
    hasPermission: Boolean,
    v2AvailablePages: Int,
    onSelectLayout: (String) -> Unit,
    onOpenSamplePage604: () -> Unit,
    onRefreshV2Count: () -> Unit,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current

    val classicBitmap by produceState<Bitmap?>(initialValue = null) {
        value = QpcV2PageRenderer.loadClassicPreview604(context)
    }
    val v2Bitmap by produceState<Bitmap?>(initialValue = null) {
        value = QpcV2PageRenderer.loadV2Preview604(context)
    }

    var zoomedPreviewEdition by remember { mutableStateOf<String?>(null) }
    var v2ZipState by remember { mutableStateOf(QpcV2PageRenderer.zipState) }
    var pendingAutoSelectV2 by remember { mutableStateOf(false) }
    var showV2DownloadConfirmDialog by remember { mutableStateOf(false) }
    val isV2PackageComplete = hasPermission && v2AvailablePages >= QuranData.TOTAL_PAGES

    fun startV2FullDownloadAndAutoSelect() {
        if (!hasPermission) {
            Toast.makeText(
                context,
                "Izinkan penyimpanan terlebih dahulu untuk mengunduh paket V2 Madani",
                Toast.LENGTH_LONG
            ).show()
            onRequestPermission()
            return
        }
        pendingAutoSelectV2 = true
        if (!QpcV2PageRenderer.isZipRunning) {
            QpcV2PageRenderer.startZipDownload()
            v2ZipState = QpcV2PageRenderer.zipState
        } else {
            Toast.makeText(
                context,
                "Sedang mengunduh paket V2 1421H Madani, mohon tunggu hingga selesai…",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun trySelectV2OrPromptDownload() {
        if (isV2PackageComplete) {
            onSelectLayout(Prefs.LAYOUT_V2_1421H)
        } else if (QpcV2PageRenderer.isZipRunning) {
            pendingAutoSelectV2 = true
            Toast.makeText(
                context,
                "Sedang mengunduh paket V2 1421H Madani, mohon tunggu hingga selesai…",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            showV2DownloadConfirmDialog = true
        }
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        val listener = QpcV2PageRenderer.ZipListener { st ->
            v2ZipState = st
            if (st.phase == QpcV2PageRenderer.ZipPhase.DONE || st.phase == QpcV2PageRenderer.ZipPhase.ERROR) {
                onRefreshV2Count()
                if (st.phase == QpcV2PageRenderer.ZipPhase.DONE && Storage.isV2Complete()) {
                    if (pendingAutoSelectV2) {
                        pendingAutoSelectV2 = false
                        onSelectLayout(Prefs.LAYOUT_V2_1421H)
                        Toast.makeText(
                            context,
                            "Paket V2 1421H lengkap! Tipe halaman V2 1421H Madani diaktifkan.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        QpcV2PageRenderer.zipListener = listener
        onDispose {
            if (QpcV2PageRenderer.zipListener === listener) {
                QpcV2PageRenderer.zipListener = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Pilih gaya khat & tata letak Mushaf Madinah. Contoh di bawah adalah Surat Al-Ikhlas & Al-Falaq (Halaman 604). Untuk menggunakan V2 1421H Madani, paket penuh 604 halaman wajib diunduh terlebih dahulu.",
            fontSize = 13.sp,
            color = QuranColors.TextSecondary
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Pilihan 1: Classic (1405H)
            LayoutPreviewOptionCard(
                title = "Classic",
                subtitle = "Mushaf Klasik (1405H)",
                isSelected = selectedLayout == Prefs.LAYOUT_CLASSIC,
                bitmap = classicBitmap,
                nightMode = nightMode,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onSelect = {
                    pendingAutoSelectV2 = false
                    onSelectLayout(Prefs.LAYOUT_CLASSIC)
                },
                onZoom = { zoomedPreviewEdition = Prefs.LAYOUT_CLASSIC }
            )

            // Pilihan 2: Madani Mushaf (1421H) — wajib unduh paket V2 full 604 halaman terlebih dahulu
            LayoutPreviewOptionCard(
                title = "V2 1421H",
                subtitle = "Mushaf Madani (1421H)",
                isSelected = selectedLayout == Prefs.LAYOUT_V2_1421H,
                bitmap = v2Bitmap,
                nightMode = nightMode,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onSelect = { trySelectV2OrPromptDownload() },
                onZoom = { zoomedPreviewEdition = Prefs.LAYOUT_V2_1421H }
            )
        }

        // Tombol aksi cepat: Buka Halaman 604 dengan tipe yang dipilih
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onOpenSamplePage604,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.MenuBook,
                    contentDescription = null,
                    tint = QuranColors.PrimaryAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Coba Buka Hal. 604 (${if (selectedLayout == Prefs.LAYOUT_V2_1421H) "Madani 1421H" else "Classic"})",
                    fontSize = 13.sp,
                    color = QuranColors.PrimaryAccent
                )
            }
        }

        // Panel status & unduhan paket penuh V2 1421H Madani (selalu tampil agar pengguna dapat mengunduh sebelum memilih)
        Surface(
            color = QuranColors.CardSubtle,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Paket V2 1421H Madani: $v2AvailablePages / ${QuranData.TOTAL_PAGES} halaman" +
                        if (isV2PackageComplete) " (Lengkap & Siap Dipilih)" else " (Belum Lengkap)",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isV2PackageComplete) QuranColors.PrimaryAccent else QuranColors.TextPrimary
                )
                Text(
                    text = if (isV2PackageComplete) {
                        "Seluruh 604 halaman Mushaf Madinah 1421H sudah tersimpan offline di /sdcard/FihaQuranTest/v2_1421h/pages. Anda bebas memilih V2 1421H Madani kapan saja."
                    } else {
                        "Untuk memilih tipe halaman V2 1421H Madani, Anda harus mengunduh paket lengkap 604 halaman (~50 MB) terlebih dahulu. Setelah unduhan selesai, V2 1421H Madani akan otomatis diaktifkan."
                    },
                    fontSize = 12.sp,
                    color = QuranColors.TextSecondary
                )

                val isZipBusy = v2ZipState.phase == QpcV2PageRenderer.ZipPhase.DOWNLOADING ||
                    v2ZipState.phase == QpcV2PageRenderer.ZipPhase.EXTRACTING

                if (!hasPermission) {
                    Button(
                        onClick = onRequestPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Izinkan Penyimpanan untuk Mengunduh Paket V2")
                    }
                } else if (isZipBusy) {
                    val label = if (v2ZipState.phase == QpcV2PageRenderer.ZipPhase.DOWNLOADING) {
                        "Mengunduh Paket V2 1421H: ${formatMb(v2ZipState.done)}" +
                            if (v2ZipState.total > 0) " / ${formatMb(v2ZipState.total)}" else ""
                    } else {
                        "Mengekstrak Paket V2: ${v2ZipState.done} / ${v2ZipState.total} halaman"
                    }
                    Text(label, fontSize = 12.5.sp, color = QuranColors.PrimaryAccent)
                    if (v2ZipState.total > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (v2ZipState.done.toFloat() / v2ZipState.total.toFloat()).coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            color = QuranColors.PrimaryAccent
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = QuranColors.PrimaryAccent
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            pendingAutoSelectV2 = false
                            QpcV2PageRenderer.cancelZipDownload()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Batalkan Unduhan", color = QuranColors.TextPrimary)
                    }
                } else if (!isV2PackageComplete) {
                    if (v2ZipState.phase == QpcV2PageRenderer.ZipPhase.ERROR && v2ZipState.message.isNotBlank()) {
                        Text(
                            text = "Gagal: ${v2ZipState.message}",
                            fontSize = 12.sp,
                            color = Color(0xFFD32F2F)
                        )
                    }
                    Button(
                        onClick = {
                            pendingAutoSelectV2 = true
                            QpcV2PageRenderer.startZipDownload()
                            v2ZipState = QpcV2PageRenderer.zipState
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unduh Paket V2 Full (604 Halaman • ~50 MB)", fontSize = 13.sp)
                    }
                } else if (selectedLayout != Prefs.LAYOUT_V2_1421H) {
                    OutlinedButton(
                        onClick = { onSelectLayout(Prefs.LAYOUT_V2_1421H) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Aktifkan V2 1421H Madani Sekarang", fontSize = 13.sp, color = QuranColors.PrimaryAccent)
                    }
                }
            }
        }
    }

    // Dialog Konfirmasi Unduh Paket V2 Madani ketika pengguna memilih V2 1421H Madani namun paket belum diunduh
    if (showV2DownloadConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showV2DownloadConfirmDialog = false },
            containerColor = QuranColors.SurfacePrimary,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = QuranColors.PrimaryAccent
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Unduh Paket V2 Madani?",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = QuranColors.TextPrimary
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Untuk menggunakan tipe halaman V2 1421H Madani, Anda harus mengunduh paket lengkap 604 halaman (~50 MB) terlebih dahulu.",
                        fontSize = 14.sp,
                        color = QuranColors.TextPrimary
                    )
                    Text(
                        text = "Mau unduh paket V2 Madani sekarang? Setelah unduhan selesai, tampilan V2 1421H Madani akan otomatis diaktifkan.",
                        fontSize = 13.sp,
                        color = QuranColors.TextSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showV2DownloadConfirmDialog = false
                        startV2FullDownloadAndAutoSelect()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text("Ya, Unduh Sekarang")
                }
            },
            dismissButton = {
                TextButton(onClick = { showV2DownloadConfirmDialog = false }) {
                    Text("BATAL", color = QuranColors.TextSecondary)
                }
            }
        )
    }

    // Dialog Perbesar (Zoom) Contoh Halaman 604 (Al-Ikhlas & Al-Falaq)
    val zoomed = zoomedPreviewEdition
    if (zoomed != null) {
        val isV2 = zoomed == Prefs.LAYOUT_V2_1421H
        val bmp = if (isV2) v2Bitmap else classicBitmap
        AlertDialog(
            onDismissRequest = { zoomedPreviewEdition = null },
            containerColor = QuranColors.SurfacePrimary,
            title = {
                Text(
                    text = if (isV2) "Madani Mushaf (1421H)" else "Madani Mushaf Classic (1405H)",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = QuranColors.TextPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isV2) {
                            "The 1421 new Madani script from the King Fahd Quran Complex."
                        } else {
                            "Mushaf Madinah Klasik (Cetakan 1405H)."
                        },
                        fontSize = 12.5.sp,
                        color = QuranColors.TextSecondary
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.05f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (nightMode) Color(0xFF0E0E0E) else Color(0xFFFAF9F6))
                            .border(1.dp, QuranColors.DividerColor, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Contoh Halaman 604",
                                contentScale = ContentScale.Fit,
                                colorFilter = if (nightMode) ColorFilter.colorMatrix(PreviewInvertMatrix) else null,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            CircularProgressIndicator(color = QuranColors.PrimaryAccent)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        zoomedPreviewEdition = null
                        if (isV2) {
                            trySelectV2OrPromptDownload()
                        } else {
                            onSelectLayout(Prefs.LAYOUT_CLASSIC)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        when {
                            !isV2 -> "Gunakan Classic"
                            isV2PackageComplete -> "Gunakan V2 1421H"
                            else -> "Unduh & Gunakan V2 1421H"
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { zoomedPreviewEdition = null }) {
                    Text("TUTUP", color = QuranColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun LayoutPreviewOptionCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    bitmap: Bitmap?,
    nightMode: Boolean,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onZoom: () -> Unit
) {
    val borderColor = if (isSelected) QuranColors.PrimaryAccent else QuranColors.DividerColor
    val borderWidth = if (isSelected) 2.2.dp else 1.dp

    Surface(
        color = if (isSelected) QuranColors.BannerBackground else QuranColors.CardSubtle,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header Radio + Judul (tanpa ikon tambahan yang menggeser lebar teks saat dipilih,
            // sehingga tinggi kartu V1 dan V2 selalu 100% sejajar baik ketika V1 maupun V2 dipilih)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = isSelected,
                    onClick = onSelect,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = QuranColors.PrimaryAccent,
                        unselectedColor = QuranColors.TextSecondary
                    ),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = QuranColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = QuranColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Thumbnail Preview Resmi (snip_madani.png / snip_new_madani.png — Surat Al-Ikhlas & Al-Falaq)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.05f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (nightMode) Color(0xFF0E0E0E) else Color(0xFFFAF9F6))
                    .border(0.8.dp, QuranColors.DividerColor, RoundedCornerShape(8.dp))
                    .clickable(onClick = onZoom),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Preview $title (Hal. 604)",
                        contentScale = ContentScale.Crop,
                        colorFilter = if (nightMode) ColorFilter.colorMatrix(PreviewInvertMatrix) else null,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = QuranColors.PrimaryAccent
                    )
                }

                // Lencana Zoom di sudut kanan bawah gambar contoh
                Surface(
                    color = Color(0xB3000000),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clickable(onClick = onZoom)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ZoomIn,
                            contentDescription = "Perbesar Contoh",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Hal. 604",
                            fontSize = 10.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(QuranColors.SectionHeader)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = QuranColors.TextPrimary
        )
    }
}
