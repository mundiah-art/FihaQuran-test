package com.fiha.quran.test

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.fiha.quran.test.ui.theme.FihaQuranTheme
import com.fiha.quran.test.ui.theme.applyFihaEdgeToEdge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// 1. DESIGN SYSTEM & COLOR TOKENS (Responsif Mode Siang & Mode Malam)
// ============================================================================
object QuranColors {
    var isDark by mutableStateOf(false)

    val SurfacePrimary: Color
        get() = if (isDark) Color(0xFF121212) else Color(0xFFFFFFFF)
    val SectionHeader: Color
        get() = if (isDark) Color(0xFF1E2429) else Color(0xFFCFD8DC)
    val PrimaryAccent: Color
        get() = if (isDark) Color(0xFF64B5F6) else Color(0xFF1976D2)
    val InactiveTabText: Color
        get() = if (isDark) Color(0xFF90A4AE) else Color(0xFF78909C)
    val TextPrimary: Color
        get() = if (isDark) Color(0xFFECEFF1) else Color(0xFF212121)
    val TextSecondary: Color
        get() = if (isDark) Color(0xFFB0BEC5) else Color(0xFF757575)
    val IconTint: Color
        get() = if (isDark) Color(0xFFCFD8DC) else Color(0xFF424242)
    val DividerColor: Color
        get() = if (isDark) Color(0xFF263238) else Color(0xFFE0E0E0)
    val BannerBackground: Color
        get() = if (isDark) Color(0xFF1A2733) else Color(0xFFE3F2FD)
    val CardSubtle: Color
        get() = if (isDark) Color(0xFF1C2024) else Color(0xFFF5F7F9)
}

class MainActivity : ComponentActivity(), AssetDownloader.Listener {

    private lateinit var prefs: Prefs
    private var refreshJob: Job? = null
    private var hasPermission by mutableStateOf(false)
    private var assetsComplete by mutableStateOf(false)
    private var availablePages by mutableIntStateOf(0)
    private var downloadState by mutableStateOf(AssetDownloader.state)
    private var lastReadPage by mutableIntStateOf(1)
    private var nightMode by mutableStateOf(false)
    private var fullMutashabihatMode by mutableStateOf(false)
    private var bookmarks by mutableStateOf<List<Int>>(emptyList())
    private var highlightedPages by mutableStateOf<List<Pair<Int, Int>>>(emptyList())
    private var updateState by mutableStateOf(AppUpdater.UpdateState())
    private var showUpdateDialog by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        refreshState()

        // Auto-check update secara senyap di latar belakang ketika aplikasi dibuka (tanpa Toast).
        // Dialog update hanya otomatis tampil jika benar-benar ada versi baru di GitHub Release.
        if (savedInstanceState == null) {
            AppUpdater.checkForUpdates(BuildConfig.VERSION_NAME) { st ->
                updateState = st
                if (st.status == AppUpdater.Status.AVAILABLE) {
                    showUpdateDialog = true
                }
            }
        }

        setContent {
            FihaQuranTheme(darkTheme = nightMode) {
                QuranMainScreen(
                    hasPermission = hasPermission,
                    assetsComplete = assetsComplete,
                    availablePages = availablePages,
                    downloadState = downloadState,
                    lastReadPage = lastReadPage,
                    nightMode = nightMode,
                    fullMutashabihatMode = fullMutashabihatMode,
                    bookmarks = bookmarks,
                    highlightedPages = highlightedPages,
                    updateState = updateState,
                    showUpdateDialog = showUpdateDialog,
                    onRequestPermission = { requestStoragePermission() },
                    onStartDownload = { startAssetDownload() },
                    onCancelDownload = { AssetDownloader.cancel() },
                    onOpenPage = { page -> openReaderPage(page) },
                    onToggleNightMode = {
                        val next = !nightMode
                        prefs.nightMode = next
                        nightMode = next
                        QuranColors.isDark = next
                        applyFihaEdgeToEdge(next)
                    },
                    onToggleFullMutashabihat = {
                        val next = !fullMutashabihatMode
                        prefs.fullMutashabihatMode = next
                        fullMutashabihatMode = next
                        Toast.makeText(
                            this,
                            if (next) "Mode Full Mutasyabihat aktif"
                            else "Mode Full Mutasyabihat dimatikan",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onOpenSettings = {
                        startActivity(Intent(this, SettingsActivity::class.java))
                    },
                    onRemoveBookmark = { page ->
                        prefs.toggleBookmark(page)
                        bookmarks = prefs.bookmarks()
                    },
                    onRemoveHighlightedPage = { page ->
                        HighlightManager.clearPage(page)
                        highlightedPages = HighlightManager.listHighlightedPages()
                    },
                    onCheckUpdates = {
                        showUpdateDialog = true
                        AppUpdater.checkForUpdates(BuildConfig.VERSION_NAME) { st ->
                            updateState = st
                        }
                    },
                    onDownloadUpdate = { release ->
                        AppUpdater.downloadAndInstall(this, release) { st ->
                            updateState = st
                        }
                    },
                    onInstallReadyUpdate = { file ->
                        AppUpdater.installApk(this, file)
                    },
                    onDismissUpdateDialog = {
                        if (updateState.status != AppUpdater.Status.DOWNLOADING) {
                            showUpdateDialog = false
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AssetDownloader.listener = this
        val wasMissingPerm = !hasPermission
        refreshState()
        if (wasMissingPerm && hasPermission && !assetsComplete && !AssetDownloader.isRunning) {
            startAssetDownload()
        }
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
        hasPermission = Storage.hasPermission(this)
        downloadState = AssetDownloader.state
        lastReadPage = prefs.lastPage
        nightMode = prefs.nightMode
        fullMutashabihatMode = prefs.fullMutashabihatMode
        QuranColors.isDark = nightMode
        applyFihaEdgeToEdge(nightMode)
        bookmarks = prefs.bookmarks()

        if (hasPermission) {
            if (prefs.isV2Layout && !Storage.quickIsV2Complete()) {
                prefs.mushafLayout = Prefs.LAYOUT_CLASSIC
            }
            // Fast path instan di MainThread agar aplikasi langsung terbuka 0ms tanpa lag:
            if (Storage.quickIsClassicComplete()) {
                availablePages = QuranData.TOTAL_PAGES
                assetsComplete = true
            }
            // Hitung detail file di background coroutine (lifecycle-aware) agar UI tidak tertahan
            refreshJob?.cancel()
            refreshJob = lifecycleScope.launch(Dispatchers.IO) {
                val count = Storage.availableCount()
                val v2Complete = Storage.isV2Complete()
                val hl = HighlightManager.listHighlightedPages()
                withContext(Dispatchers.Main) {
                    if (prefs.isV2Layout && !v2Complete) {
                        prefs.mushafLayout = Prefs.LAYOUT_CLASSIC
                    }
                    availablePages = count
                    assetsComplete = count == QuranData.TOTAL_PAGES
                    highlightedPages = hl
                }
            }
        } else {
            refreshJob?.cancel()
            availablePages = 0
            assetsComplete = false
            highlightedPages = emptyList()
        }
    }

    private fun startAssetDownload() {
        if (!hasPermission) {
            requestStoragePermission()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        AssetDownloader.start(BuildConfig.ASSETS_URL)
        downloadState = AssetDownloader.state
    }

    private fun openReaderPage(page: Int) {
        if (!hasPermission) {
            Toast.makeText(this, "Izinkan akses penyimpanan terlebih dahulu", Toast.LENGTH_SHORT).show()
            requestStoragePermission()
            return
        }
        if (prefs.isV2Layout && !Storage.isV2Complete()) {
            prefs.mushafLayout = Prefs.LAYOUT_CLASSIC
        }
        val pageExists = if (prefs.isV2Layout) Storage.v2PageFile(page).exists() else Storage.pageFile(page).exists()
        if (!pageExists) {
            if (!AssetDownloader.isRunning) {
                Toast.makeText(this, "Mengunduh halaman mushaf terlebih dahulu…", Toast.LENGTH_SHORT).show()
                startAssetDownload()
            } else {
                Toast.makeText(this, "Sedang mengunduh halaman mushaf, mohon tunggu…", Toast.LENGTH_SHORT).show()
            }
            return
        }
        prefs.lastPage = page
        lastReadPage = page
        startActivity(Intent(this, ReaderActivity::class.java).putExtra(ReaderActivity.EXTRA_PAGE, page))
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

// ============================================================================
// 3. UI HIERARCHY & COMPONENT SPECIFICATIONS
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun QuranMainScreen(
    hasPermission: Boolean = true,
    assetsComplete: Boolean = true,
    availablePages: Int = QuranData.TOTAL_PAGES,
    downloadState: AssetDownloader.State = AssetDownloader.State(),
    lastReadPage: Int = 1,
    nightMode: Boolean = false,
    fullMutashabihatMode: Boolean = false,
    bookmarks: List<Int> = emptyList(),
    highlightedPages: List<Pair<Int, Int>> = emptyList(),
    updateState: AppUpdater.UpdateState = AppUpdater.UpdateState(),
    showUpdateDialog: Boolean = false,
    onRequestPermission: () -> Unit = {},
    onStartDownload: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onOpenPage: (Int) -> Unit = {},
    onToggleNightMode: () -> Unit = {},
    onToggleFullMutashabihat: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRemoveBookmark: (Int) -> Unit = {},
    onRemoveHighlightedPage: (Int) -> Unit = {},
    onCheckUpdates: () -> Unit = {},
    onDownloadUpdate: (AppUpdater.ReleaseInfo) -> Unit = {},
    onInstallReadyUpdate: (java.io.File) -> Unit = {},
    onDismissUpdateDialog: () -> Unit = {}
) {
    val tabs = listOf("SURAT", "JUZ'", "PENANDA")
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabs.size })
    val scope = rememberCoroutineScope()

    var isSearching by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        floatingActionButton = {
            AnimatedVisibility(visible = !isSearching && assetsComplete) {
                ExtendedFloatingActionButton(
                    onClick = { onOpenPage(lastReadPage) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.MenuBook,
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            text = "Lanjut Hal. $lastReadPage",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                )
            }
        },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                // A. Top App Bar
                if (!isSearching) {
                    TopAppBar(
                        title = {
                            Text(
                                text = "Quran",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        actions = {
                            // 0. Toggle Mode Full Mutasyabihat (langsung terlihat di toolbar atas beranda)
                            val accent = QuranColors.PrimaryAccent
                            Row(
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        if (fullMutashabihatMode) accent.copy(alpha = if (nightMode) 0.28f else 0.16f)
                                        else Color.Transparent
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (fullMutashabihatMode) accent else QuranColors.DividerColor,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .clickable { onToggleFullMutashabihat() }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CompareArrows,
                                    contentDescription = "Mode Full Mutasyabihat",
                                    tint = if (fullMutashabihatMode) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Mutasyabihat",
                                    fontSize = 11.5.sp,
                                    fontWeight = if (fullMutashabihatMode) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (fullMutashabihatMode) accent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            // 1. Dark / Light Theme toggle icon (touch target 48dp standar M3)
                            IconButton(onClick = onToggleNightMode) {
                                Icon(
                                    imageVector = if (nightMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    contentDescription = if (nightMode) "Mode terang" else "Mode gelap",
                                    tint = if (nightMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            // 2. Search icon
                            IconButton(onClick = { isSearching = true }) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Cari surat atau halaman",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            // 3. Overflow icon - Menu (Titik 3 Pojok)
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Menu lainnya",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false },
                                    modifier = Modifier.background(QuranColors.SurfacePrimary)
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Pengaturan",
                                                fontWeight = FontWeight.Medium,
                                                color = QuranColors.TextPrimary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.Settings,
                                                contentDescription = null,
                                                tint = QuranColors.IconTint
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenSettings()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Cek Update Aplikasi",
                                                color = QuranColors.TextPrimary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.SystemUpdate,
                                                contentDescription = null,
                                                tint = QuranColors.PrimaryAccent
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onCheckUpdates()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Lompat ke halaman…", color = QuranColors.TextPrimary) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.Numbers,
                                                contentDescription = null,
                                                tint = QuranColors.IconTint
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            showGoToPageDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            val surah = QuranData.surahForPage(lastReadPage)
                                            Text(
                                                "Terakhir dibaca (Hal. $lastReadPage - ${surah.name})",
                                                color = QuranColors.TextPrimary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.MenuBook,
                                                contentDescription = null,
                                                tint = QuranColors.IconTint
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenPage(lastReadPage)
                                        }
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = QuranColors.SurfacePrimary,
                            scrolledContainerColor = QuranColors.SurfacePrimary,
                            titleContentColor = QuranColors.TextPrimary,
                            actionIconContentColor = QuranColors.IconTint
                        )
                    )
                } else {
                    // Search Bar Mode
                    TopAppBar(
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    isSearching = false
                                    searchQuery = ""
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Tutup pencarian",
                                    tint = QuranColors.IconTint
                                )
                            }
                        },
                        title = {
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        text = "Cari surat, arti, atau halaman (1-604)…",
                                        fontSize = 15.sp,
                                        color = QuranColors.TextSecondary
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        val pageNum = searchQuery.trim().toIntOrNull()
                                        if (pageNum != null && pageNum in 1..QuranData.TOTAL_PAGES) {
                                            onOpenPage(pageNum)
                                        }
                                    }
                                ),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedTextColor = QuranColors.TextPrimary,
                                    unfocusedTextColor = QuranColors.TextPrimary,
                                    cursorColor = QuranColors.PrimaryAccent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        actions = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Hapus",
                                        tint = QuranColors.IconTint
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = QuranColors.SurfacePrimary
                        )
                    )
                }

                // B. Navigation Tab Bar
                TabRow(
                    selectedTabIndex = pagerState.currentPage,
                    containerColor = QuranColors.SurfacePrimary,
                    contentColor = QuranColors.PrimaryAccent,
                    indicator = { tabPositions ->
                        if (pagerState.currentPage in tabPositions.indices) {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[pagerState.currentPage]),
                                height = 2.5.dp,
                                color = QuranColors.PrimaryAccent
                            )
                        }
                    },
                    divider = {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = QuranColors.DividerColor
                        )
                    }
                ) {
                    tabs.forEachIndexed { index, title ->
                        val isSelected = pagerState.currentPage == index
                        Tab(
                            selected = isSelected,
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            },
                            text = {
                                Text(
                                    text = title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isSelected) {
                                        QuranColors.PrimaryAccent
                                    } else {
                                        QuranColors.InactiveTabText
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(QuranColors.SurfacePrimary)
        ) {
            AnimatedVisibility(visible = !hasPermission || !assetsComplete) {
                AssetSetupBanner(
                    hasPermission = hasPermission,
                    availablePages = availablePages,
                    downloadState = downloadState,
                    onRequestPermission = onRequestPermission,
                    onStartDownload = onStartDownload,
                    onCancelDownload = onCancelDownload
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { tabPage ->
                when (tabPage) {
                    0 -> SuratTabList(
                        searchQuery = searchQuery,
                        onOpenPage = onOpenPage
                    )
                    1 -> JuzTabList(
                        searchQuery = searchQuery,
                        onOpenPage = onOpenPage
                    )
                    2 -> PenandaTabList(
                        lastReadPage = lastReadPage,
                        bookmarks = bookmarks,
                        highlightedPages = highlightedPages,
                        onOpenPage = onOpenPage,
                        onRemoveBookmark = onRemoveBookmark,
                        onRemoveHighlightedPage = onRemoveHighlightedPage
                    )
                }
            }
        }
    }

    if (showUpdateDialog) {
        AppUpdateDialog(
            updateState = updateState,
            onDownloadUpdate = onDownloadUpdate,
            onInstallReadyUpdate = onInstallReadyUpdate,
            onRetryCheck = onCheckUpdates,
            onDismiss = onDismissUpdateDialog
        )
    }

    if (showGoToPageDialog) {
        GoToPageDialog(
            initialPage = lastReadPage,
            onDismiss = { showGoToPageDialog = false },
            onConfirm = { page ->
                showGoToPageDialog = false
                onOpenPage(page)
            }
        )
    }
}

// ============================================================================
// DIALOG UPDATE GITHUB RELEASE & CHANGELOG
// ============================================================================
@Composable
fun AppUpdateDialog(
    updateState: AppUpdater.UpdateState,
    onDownloadUpdate: (AppUpdater.ReleaseInfo) -> Unit,
    onInstallReadyUpdate: (java.io.File) -> Unit,
    onRetryCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = QuranColors.SurfacePrimary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = QuranColors.PrimaryAccent
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = when (updateState.status) {
                        AppUpdater.Status.CHECKING -> "Memeriksa Update…"
                        AppUpdater.Status.AVAILABLE -> "Update Tersedia!"
                        AppUpdater.Status.UP_TO_DATE -> "Aplikasi Sudah Terbaru"
                        AppUpdater.Status.DOWNLOADING -> "Mengunduh Update…"
                        AppUpdater.Status.READY_TO_INSTALL -> "Siap Di-install"
                        AppUpdater.Status.ERROR -> "Gagal Memeriksa Update"
                        AppUpdater.Status.IDLE -> "Cek Update"
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = QuranColors.TextPrimary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (updateState.status) {
                    AppUpdater.Status.CHECKING, AppUpdater.Status.IDLE -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp,
                                color = QuranColors.PrimaryAccent
                            )
                            Text(
                                text = "Menghubungi GitHub Release mundiah-art/FihaQuran-test…",
                                fontSize = 14.sp,
                                color = QuranColors.TextSecondary
                            )
                        }
                    }

                    AppUpdater.Status.AVAILABLE, AppUpdater.Status.UP_TO_DATE -> {
                        val rel = updateState.release
                        Text(
                            text = "Versi terpasang: v${BuildConfig.VERSION_NAME}",
                            fontSize = 13.sp,
                            color = QuranColors.TextSecondary
                        )
                        if (rel != null) {
                            Text(
                                text = "Versi terbaru di GitHub: ${rel.tagName}" +
                                    if (rel.apkSizeBytes > 0) " (${formatMb(rel.apkSizeBytes)})" else "",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (rel.isNewer) QuranColors.PrimaryAccent else QuranColors.TextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Changelog / Catatan Rilis:",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = QuranColors.TextPrimary
                            )
                            Surface(
                                color = QuranColors.CardSubtle,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 200.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    Text(
                                        text = rel.changelog,
                                        fontSize = 12.5.sp,
                                        color = QuranColors.TextPrimary
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Anda sudah menggunakan versi terbaru FihaQuran.",
                                fontSize = 14.sp,
                                color = QuranColors.TextPrimary
                            )
                        }
                    }

                    AppUpdater.Status.DOWNLOADING -> {
                        val done = updateState.downloadedBytes
                        val total = updateState.totalBytes
                        Text(
                            text = "Mengunduh ${updateState.release?.tagName ?: "APK"}: ${formatMb(done)}" +
                                if (total > 0) " / ${formatMb(total)}" else "",
                            fontSize = 14.sp,
                            color = QuranColors.TextPrimary
                        )
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = QuranColors.PrimaryAccent
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = QuranColors.PrimaryAccent
                            )
                        }
                    }

                    AppUpdater.Status.READY_TO_INSTALL -> {
                        Text(
                            text = "File update ${updateState.release?.tagName ?: ""} selesai diunduh. Tekan \"Install Sekarang\" jika jendela instalasi belum terbuka.",
                            fontSize = 14.sp,
                            color = QuranColors.TextPrimary
                        )
                    }

                    AppUpdater.Status.ERROR -> {
                        Text(
                            text = updateState.errorMessage,
                            fontSize = 13.5.sp,
                            color = Color(0xFFD32F2F)
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (updateState.status) {
                AppUpdater.Status.AVAILABLE -> {
                    val rel = updateState.release
                    if (rel != null) {
                        Button(
                            onClick = { onDownloadUpdate(rel) },
                            colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Update Sekarang")
                        }
                    }
                }
                AppUpdater.Status.UP_TO_DATE -> {
                    val rel = updateState.release
                    if (rel != null && rel.apkDownloadUrl.isNotEmpty()) {
                        TextButton(onClick = { onDownloadUpdate(rel) }) {
                            Text("UNDUH ULANG", color = QuranColors.PrimaryAccent)
                        }
                    }
                }
                AppUpdater.Status.READY_TO_INSTALL -> {
                    val file = updateState.apkFile
                    if (file != null) {
                        Button(
                            onClick = { onInstallReadyUpdate(file) },
                            colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Install Sekarang")
                        }
                    }
                }
                AppUpdater.Status.ERROR -> {
                    TextButton(onClick = onRetryCheck) {
                        Text("COBA LAGI", color = QuranColors.PrimaryAccent)
                    }
                }
                else -> {}
            }
        },
        dismissButton = {
            if (updateState.status != AppUpdater.Status.DOWNLOADING) {
                TextButton(onClick = onDismiss) {
                    Text("TUTUP", color = QuranColors.TextSecondary)
                }
            }
        }
    )
}

// ============================================================================
// TAB 0: "SURAT" (Interleaved JuzHeader & SurahItem)
// ============================================================================
@Composable
private fun SuratTabList(
    searchQuery: String,
    onOpenPage: (Int) -> Unit
) {
    val q = searchQuery.trim().lowercase()
    val filteredItems = remember(q) {
        if (q.isEmpty()) {
            QuranData.INTERLEAVED_SURAH_AND_JUZ
        } else {
            val numberQuery = q.toIntOrNull()
            buildList {
                if (numberQuery != null && numberQuery in 1..QuranData.TOTAL_PAGES) {
                    val s = QuranData.surahForPage(numberQuery)
                    add(
                        QuranListItem.JuzHeader(
                            juzNumber = QuranData.juzForPage(numberQuery),
                            title = "Buka Halaman $numberQuery (Surat ${s.name} • Juz' ${QuranData.juzForPage(numberQuery)})",
                            page = numberQuery
                        )
                    )
                }
                QuranData.SURAHS.filter { surah ->
                    surah.number.toString() == q ||
                        surah.name.lowercase().contains(q) ||
                        surah.translation.lowercase().contains(q) ||
                        surah.page.toString() == q
                }.forEach { add(it) }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        items(
            items = filteredItems,
            key = { item ->
                when (item) {
                    is QuranListItem.JuzHeader -> "juz_${item.juzNumber}_${item.page}_${item.title}"
                    is QuranListItem.SurahItem -> "surah_${item.number}"
                    is QuranListItem.RubAlHizbItem -> "rub_${item.rub}"
                }
            }
        ) { item ->
            when (item) {
                is QuranListItem.JuzHeader -> JuzHeaderRow(
                    item = item,
                    onClick = { onOpenPage(item.page) }
                )
                is QuranListItem.SurahItem -> SurahItemRow(
                    item = item,
                    onClick = { onOpenPage(item.page) }
                )
                is QuranListItem.RubAlHizbItem -> Unit
            }
        }
    }
}

// ============================================================================
// TAB 1: "JUZ'" (30 Juz beserta 240 Rub' al-Hizb: ● Hizb, ◔ 1/4, ◑ 1/2, ◕ 3/4)
// ============================================================================
@Composable
private fun JuzTabList(
    searchQuery: String,
    onOpenPage: (Int) -> Unit
) {
    val context = LocalContext.current
    val allRubItems = remember(context) { QuranData.loadRubAlHizb(context) }
    val mushafArabicFont = remember { FontFamily(Font(R.font.mushaf_arabic)) }
    val q = searchQuery.trim().lowercase()

    val flatItems = remember(allRubItems, q) {
        val grouped = allRubItems.groupBy { it.juz }
        buildList<QuranListItem> {
            for (header in QuranData.JUZ_HEADERS) {
                val rubList = grouped[header.juzNumber].orEmpty()
                val headerMatches = q.isEmpty() ||
                    header.title.lowercase().contains(q) ||
                    header.juzNumber.toString() == q ||
                    header.page.toString() == q
                val matchedRubs = if (headerMatches) {
                    rubList
                } else {
                    rubList.filter { item ->
                        val surah = QuranData.surahByNumber(item.surahNumber)
                        item.page.toString() == q ||
                            item.hizb.toString() == q ||
                            item.arabicSnippet.contains(q) ||
                            surah.name.lowercase().contains(q) ||
                            surah.translation.lowercase().contains(q) ||
                            "ayat ${item.ayahNumber}".contains(q)
                    }
                }
                if (matchedRubs.isNotEmpty() || (q.isEmpty())) {
                    add(header)
                    addAll(matchedRubs)
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        items(
            items = flatItems,
            key = { item ->
                when (item) {
                    is QuranListItem.JuzHeader -> "juz_tab_hdr_${item.juzNumber}"
                    is QuranListItem.RubAlHizbItem -> "juz_tab_rub_${item.rub}"
                    is QuranListItem.SurahItem -> "juz_tab_surah_${item.number}"
                }
            }
        ) { item ->
            when (item) {
                is QuranListItem.JuzHeader -> JuzHeaderRow(
                    item = item,
                    showPageNumber = true,
                    onClick = { onOpenPage(item.page) }
                )
                is QuranListItem.RubAlHizbItem -> RubAlHizbRow(
                    item = item,
                    arabicFont = mushafArabicFont,
                    onClick = { onOpenPage(item.page) }
                )
                is QuranListItem.SurahItem -> Unit
            }
        }
    }
}

/**
 * Indikator Pie Chart Rub' al-Hizb di sisi kiri tiap baris Tab Juz':
 * - quarter == 0: Lingkaran penuh biru dengan nomor Hizb (1..60) di tengah ([● 1])
 * - quarter == 1: 1/4 lingkaran biru ([◔] Rub')
 * - quarter == 2: 1/2 lingkaran biru ([◑] Nisf)
 * - quarter == 3: 3/4 lingkaran biru ([◕] Thalathah Arba')
 */
@Composable
private fun HizbQuarterIndicator(
    hizb: Int,
    quarter: Int,
    modifier: Modifier = Modifier
) {
    val fillColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val onFillColor = MaterialTheme.colorScheme.onPrimary

    Box(
        modifier = modifier.size(38.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 1.5.dp.toPx()
            val inset = strokePx * 0.5f
            val arcSize = androidx.compose.ui.geometry.Size(
                width = size.width - strokePx,
                height = size.height - strokePx
            )
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)

            if (quarter == 0) {
                drawCircle(color = fillColor)
            } else {
                drawCircle(color = trackColor)
                val sweep = when (quarter) {
                    1 -> 90f
                    2 -> 180f
                    else -> 270f
                }
                drawArc(
                    color = fillColor,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize
                )
                drawCircle(
                    color = fillColor,
                    radius = (size.minDimension - strokePx) * 0.5f,
                    style = Stroke(width = strokePx)
                )
            }
        }
        if (quarter == 0) {
            Text(
                text = hizb.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = onFillColor,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun RubAlHizbRow(
    item: QuranListItem.RubAlHizbItem,
    arabicFont: FontFamily,
    onClick: () -> Unit
) {
    val surah = remember(item.surahNumber) { QuranData.surahByNumber(item.surahNumber) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HizbQuarterIndicator(
                hizb = item.hizb,
                quarter = item.quarter
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.arabicSnippet,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = arabicFont,
                        fontSize = 18.sp,
                        lineHeight = 26.sp,
                        textDirection = TextDirection.Rtl
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Surat ${surah.name}, Ayat ${item.ayahNumber}",
                    modifier = Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Text(
                text = item.page.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End
            )
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

// ============================================================================
// TAB 2: "PENANDA" (Terakhir Dibaca, Stabilo Hafalan & Daftar Bookmark)
// ============================================================================
@Composable
private fun PenandaTabList(
    lastReadPage: Int,
    bookmarks: List<Int>,
    highlightedPages: List<Pair<Int, Int>>,
    onOpenPage: (Int) -> Unit,
    onRemoveBookmark: (Int) -> Unit,
    onRemoveHighlightedPage: (Int) -> Unit
) {
    val lastReadSurah = QuranData.surahForPage(lastReadPage)
    val lastReadJuz = QuranData.juzForPage(lastReadPage)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item(key = "header_last_read") {
            JuzHeaderRow(
                item = QuranListItem.JuzHeader(0, "Terakhir Dibaca", lastReadPage),
                onClick = { onOpenPage(lastReadPage) }
            )
        }

        item(key = "item_last_read") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(QuranColors.SurfacePrimary)
                    .clickable { onOpenPage(lastReadPage) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.width(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MenuBook,
                            contentDescription = null,
                            tint = QuranColors.PrimaryAccent
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Surat ${lastReadSurah.name} (${lastReadSurah.translation})",
                            fontSize = 16.sp,
                            color = QuranColors.TextPrimary
                        )
                        Text(
                            text = "Halaman $lastReadPage • Juz' $lastReadJuz",
                            modifier = Modifier.padding(top = 2.dp),
                            fontSize = 13.sp,
                            color = QuranColors.TextSecondary
                        )
                    }
                    Text(
                        text = lastReadPage.toString(),
                        fontSize = 14.sp,
                        color = QuranColors.TextSecondary
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = QuranColors.DividerColor)
            }
        }

        // Seksi Stabilo Ayat / Catatan Hafalan
        item(key = "header_highlights") {
            JuzHeaderRow(
                item = QuranListItem.JuzHeader(
                    0,
                    "Stabilo Ayat & Hafalan (${highlightedPages.size})",
                    highlightedPages.size
                ),
                showPageNumber = false
            )
        }

        if (highlightedPages.isEmpty()) {
            item(key = "empty_highlights") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Belum ada halaman dengan stabilo ayat. Ketuk ikon kuas di bagian atas saat membaca mushaf untuk menandai ayat mutasyabihat / hafalan.",
                        fontSize = 13.sp,
                        color = QuranColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(
                items = highlightedPages,
                key = { "hl_${it.first}" }
            ) { (page, count) ->
                val surah = QuranData.surahForPage(page)
                val (juz, pageInJuz) = pageInJuzTwenty(page)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(QuranColors.SurfacePrimary)
                        .clickable { onOpenPage(page) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.width(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Brush,
                                contentDescription = null,
                                tint = Color(0xFFFBC02D)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Surat ${surah.name} (${surah.translation})",
                                fontSize = 16.sp,
                                color = QuranColors.TextPrimary
                            )
                            Text(
                                text = "$count tanda stabilo • Hal. $page (Juz' $juz • ${pageInJuz.toArabicDigits()}/٢٠)",
                                modifier = Modifier.padding(top = 2.dp),
                                fontSize = 13.sp,
                                color = QuranColors.TextSecondary
                            )
                        }
                        Text(
                            text = page.toString(),
                            fontSize = 14.sp,
                            color = QuranColors.TextSecondary,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                        IconButton(onClick = { onRemoveHighlightedPage(page) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Hapus stabilo halaman",
                                tint = QuranColors.TextSecondary
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = QuranColors.DividerColor)
                }
            }
        }

        // Seksi Penanda Halaman (Bookmark)
        item(key = "header_bookmarks") {
            JuzHeaderRow(
                item = QuranListItem.JuzHeader(0, "Penanda Halaman (${bookmarks.size})", bookmarks.size),
                showPageNumber = false
            )
        }

        if (bookmarks.isEmpty()) {
            item(key = "empty_bookmarks") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Belum ada penanda halaman. Ketuk ikon pita penanda saat membaca mushaf untuk menyimpan halaman.",
                        fontSize = 13.sp,
                        color = QuranColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(
                items = bookmarks,
                key = { "bm_$it" }
            ) { page ->
                val surah = QuranData.surahForPage(page)
                val juz = QuranData.juzForPage(page)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(QuranColors.SurfacePrimary)
                        .clickable { onOpenPage(page) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.width(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmark,
                                contentDescription = null,
                                tint = QuranColors.PrimaryAccent
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Surat ${surah.name} (${surah.translation})",
                                fontSize = 16.sp,
                                color = QuranColors.TextPrimary
                            )
                            Text(
                                text = "Halaman $page • Juz' $juz",
                                modifier = Modifier.padding(top = 2.dp),
                                fontSize = 13.sp,
                                color = QuranColors.TextSecondary
                            )
                        }
                        Text(
                            text = page.toString(),
                            fontSize = 14.sp,
                            color = QuranColors.TextSecondary,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                        IconButton(onClick = { onRemoveBookmark(page) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Hapus penanda",
                                tint = QuranColors.TextSecondary
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = QuranColors.DividerColor)
                }
            }
        }
    }
}

// ============================================================================
// ITEM LAYOUTS (Exact Specification)
// ============================================================================
@Composable
fun JuzHeaderRow(
    item: QuranListItem.JuzHeader,
    showPageNumber: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { heading() }
            .let { mod -> if (onClick != null) mod.clickable(onClick = onClick) else mod }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (showPageNumber) {
            Text(
                text = "Hal. ${item.page}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SurahItemRow(
    item: QuranListItem.SurahItem,
    onClick: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = item.number.toString(),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "Surat ${item.name} (${item.translation})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.type} • ${item.ayahCount} ayat",
                    modifier = Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = item.page.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End
            )
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

// ============================================================================
// ASSET DOWNLOAD BANNER & DIALOGS
// ============================================================================
@Composable
private fun AssetSetupBanner(
    hasPermission: Boolean,
    availablePages: Int,
    downloadState: AssetDownloader.State,
    onRequestPermission: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit
) {
    Surface(
        color = QuranColors.BannerBackground,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (!hasPermission) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = QuranColors.PrimaryAccent
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Izin Penyimpanan (/sdcard/FihaQuranTest)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = QuranColors.TextPrimary
                        )
                        Text(
                            text = "Diperlukan agar 604 halaman mushaf tersimpan permanen di memori internal.",
                            fontSize = 12.sp,
                            color = QuranColors.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onRequestPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Izinkan", fontSize = 13.sp)
                    }
                }
            } else {
                val isRunning = downloadState.phase == AssetDownloader.Phase.DOWNLOADING ||
                    downloadState.phase == AssetDownloader.Phase.EXTRACTING

                if (isRunning) {
                    val statusText = if (downloadState.phase == AssetDownloader.Phase.DOWNLOADING) {
                        if (downloadState.done == 0L) "Menghubungkan ke GitHub Release…"
                        else "Mengunduh Mushaf: ${formatMb(downloadState.done)}" +
                            if (downloadState.total > 0) " / ${formatMb(downloadState.total)}" else ""
                    } else {
                        "Mengekstrak halaman: ${downloadState.done} / ${downloadState.total}"
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = statusText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = QuranColors.TextPrimary
                        )
                        TextButton(onClick = onCancelDownload) {
                            Text("Batal", fontSize = 12.sp, color = QuranColors.PrimaryAccent)
                        }
                    }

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
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = null,
                            tint = QuranColors.PrimaryAccent
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Unduh Halaman Mushaf ($availablePages / 604)",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = QuranColors.TextPrimary
                            )
                            val subtitle = if (downloadState.phase == AssetDownloader.Phase.ERROR) {
                                "Gagal: ${downloadState.message}"
                            } else {
                                "Unduh 604 halaman (~58 MB) ke /sdcard/FihaQuranTest/pages"
                            }
                            Text(
                                text = subtitle,
                                fontSize = 12.sp,
                                color = if (downloadState.phase == AssetDownloader.Phase.ERROR) Color(0xFFD32F2F) else QuranColors.TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onStartDownload,
                            colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text("Unduh", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
    HorizontalDivider(thickness = 1.dp, color = QuranColors.DividerColor)
}

@Composable
private fun GoToPageDialog(
    initialPage: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var text by remember { mutableStateOf(initialPage.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = QuranColors.SurfacePrimary,
        title = {
            Text("Lompat ke Halaman", fontSize = 18.sp, color = QuranColors.TextPrimary)
        },
        text = {
            Column {
                Text(
                    text = "Masukkan nomor halaman mushaf (1 – ${QuranData.TOTAL_PAGES}):",
                    fontSize = 14.sp,
                    color = QuranColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val p = text.toIntOrNull()
                            if (p != null && p in 1..QuranData.TOTAL_PAGES) onConfirm(p)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val p = text.toIntOrNull()
                    if (p != null && p in 1..QuranData.TOTAL_PAGES) onConfirm(p)
                }
            ) {
                Text("BUKA", color = QuranColors.PrimaryAccent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("BATAL", color = QuranColors.TextSecondary)
            }
        }
    )
}

@Preview(name = "Light", showBackground = true, backgroundColor = 0xFFFAFBFD)
@Composable
fun QuranMainScreenLightPreview() {
    FihaQuranTheme(darkTheme = false) {
        QuranMainScreen(lastReadPage = 42)
    }
}

@Preview(name = "Dark", showBackground = true, backgroundColor = 0xFF101317)
@Composable
fun QuranMainScreenDarkPreview() {
    FihaQuranTheme(darkTheme = true) {
        QuranMainScreen(lastReadPage = 42, nightMode = true)
    }
}
