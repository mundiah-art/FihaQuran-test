package com.fiha.quran.test

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.util.LruCache
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.fiha.quran.test.ui.theme.FihaQuranTheme
import com.fiha.quran.test.ui.theme.applyFihaEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AutoFixNormal
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Layar baca Mushaf 604 halaman:
 * - Interactive 3D Paper Page Curl bebas jitter & mode Geser Standar (HorizontalPager RTL)
 * - Stabilo Kuas Organik (Single-Stroke Guided Calligraphy Brush Highlighter) untuk menandai
 *   kalimat ayat mirip (mutasyabihat) atau susah dengan sekali sapu tanpa perlu gesek berulang-ulang.
 * - Nomor halaman Arab (١٢٣٤٥٦٧٨٩٠) di bawah tengah mushaf (keseluruhan & 1-20 per Juz).
 */
class ReaderActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PAGE = "page"
    }

    private lateinit var prefs: Prefs
    private val bitmapCache: LruCache<Int, Bitmap> = object : LruCache<Int, Bitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L).toInt() / 8).coerceIn(16 * 1024, 64 * 1024)
    ) {
        override fun sizeOf(key: Int, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        applyFihaEdgeToEdge(prefs.nightMode)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val initialPage = (savedInstanceState?.getInt(EXTRA_PAGE)
            ?: intent.getIntExtra(EXTRA_PAGE, prefs.lastPage))
            .coerceIn(1, QuranData.TOTAL_PAGES)

        val screenWidth = resources.displayMetrics.widthPixels.coerceAtLeast(1080)

        setContent {
            FihaQuranTheme(darkTheme = prefs.nightMode) {
                ReaderScreen(
                    initialPage = initialPage,
                    prefs = prefs,
                    getCachedBitmap = { page -> bitmapCache.get(page) },
                    loadPageBitmap = { page -> loadBitmap(page, screenWidth) },
                    onBack = { finish() }
                )
            }
        }
    }

    private suspend fun loadBitmap(page: Int, reqWidth: Int): Bitmap? {
        bitmapCache.get(page)?.let { return it }
        return withContext(Dispatchers.IO) {
            HighlightManager.preloadStrokes(page)
            bitmapCache.get(page)?.let { return@withContext it }
            val bmp = if (prefs.isV2Layout) {
                QpcV2PageRenderer.loadOrRenderPage(this@ReaderActivity, page, reqWidth)
            } else {
                val file = Storage.pageFile(page)
                if (!file.exists()) return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= reqWidth) sample *= 2
                BitmapFactory.decodeFile(
                    file.path,
                    BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
            if (bmp != null) bitmapCache.put(page, bmp)
            bmp
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            bitmapCache.trimToSize(bitmapCache.maxSize() / 2)
        }
    }

    override fun onDestroy() {
        bitmapCache.evictAll()
        super.onDestroy()
    }
}

private val InvertColorMatrix = ColorMatrix(
    floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f
    )
)

private val PaperBackground = Color(0xFFFBF8EF)
private val NightBackground = Color(0xFF0E0E0E)
private val OverlayBarColor = Color(0xD91A1A1A)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderScreen(
    initialPage: Int,
    prefs: Prefs,
    getCachedBitmap: (Int) -> Bitmap?,
    loadPageBitmap: suspend (Int) -> Bitmap?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentPage by remember { mutableIntStateOf(initialPage) }
    var pageCurlEnabled by remember { mutableStateOf(prefs.pageCurlEnabled) }
    var showBars by remember { mutableStateOf(false) }
    var nightMode by remember { mutableStateOf(prefs.nightMode) }
    var isBookmarked by remember(currentPage) { mutableStateOf(prefs.isBookmarked(currentPage)) }

    // States untuk Mode Stabilo Kuas Organik & Popup Ayat Mirip (Mutasyabihat)
    var isHighlightMode by remember { mutableStateOf(false) }
    var isEraserMode by remember { mutableStateOf(false) }
    var selectedBrushColor by remember { mutableStateOf(HighlightManager.BrushColor.YELLOW) }
    var highlightVersion by remember { mutableIntStateOf(0) }
    var inspectedStroke by remember { mutableStateOf<HighlightManager.BrushStroke?>(null) }
    var inspectedVerseKey by remember { mutableStateOf<String?>(null) }
    var fullMutashabihatMode by remember { mutableStateOf(prefs.fullMutashabihatMode) }
    var mutashabihatOverlayVersion by remember { mutableIntStateOf(0) }
    var pillAtTop by remember { mutableStateOf(false) }
    var pillDragOffset by remember { mutableStateOf(Offset.Zero) }

    // States untuk Slider Per-Juz (1-20) & Animasi Book Riffling / Classic Rapid Glide
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubTargetPageFloat by remember { mutableFloatStateOf(initialPage.toFloat()) }
    var classicGlideVisualPage by remember { mutableFloatStateOf(initialPage.toFloat()) }
    var isClassicGliding by remember { mutableStateOf(false) }

    val pagerState = rememberPagerState(
        initialPage = initialPage - 1,
        pageCount = { QuranData.TOTAL_PAGES }
    )

    val latestIsScrubbing by rememberUpdatedState(isScrubbing)
    val latestScrubTargetFloat by rememberUpdatedState(scrubTargetPageFloat)

    LaunchedEffect(pageCurlEnabled, isScrubbing) {
        if (!pageCurlEnabled && isScrubbing) {
            isClassicGliding = true
        }
    }

    // Loop fisika untuk Mode Swipe Classic ketika slider per-Juz digeser (rapid horizontal deck glide)
    LaunchedEffect(pageCurlEnabled, isClassicGliding) {
        if (!pageCurlEnabled && isClassicGliding) {
            var lastNanos = 0L
            var filteredTarget = latestScrubTargetFloat
            while (true) {
                var keepGoing = true
                withFrameNanos { nanos ->
                    val dt = if (lastNanos == 0L) 0.016f else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                    lastNanos = nanos
                    val raw = latestScrubTargetFloat
                    val scrubbing = latestIsScrubbing
                    if (abs(raw - filteredTarget) > 0.025f) {
                        filteredTarget += (raw - filteredTarget) * (22f * dt).coerceAtMost(0.85f)
                    }
                    val target = if (scrubbing) {
                        filteredTarget
                    } else {
                        raw.roundToInt().coerceIn(1, QuranData.TOTAL_PAGES).toFloat()
                    }
                    val diff = target - classicGlideVisualPage
                    val stiffness = if (scrubbing) 17f else 22f
                    classicGlideVisualPage += diff * (stiffness * dt).coerceAtMost(0.85f)

                    if (!scrubbing && abs(diff) <= 0.005f) {
                        classicGlideVisualPage = target
                        isClassicGliding = false
                        keepGoing = false
                    }
                }
                if (!keepGoing) break
            }
            val settled = classicGlideVisualPage.roundToInt().coerceIn(1, QuranData.TOTAL_PAGES)
            if (pagerState.currentPage != settled - 1) {
                pagerState.scrollToPage(settled - 1)
            }
        }
    }

    LaunchedEffect(pagerState, pageCurlEnabled) {
        if (!pageCurlEnabled) {
            snapshotFlow { pagerState.currentPage + 1 }
                .distinctUntilChanged()
                .collect { page ->
                    if (!isScrubbing && !isClassicGliding) {
                        currentPage = page
                        scrubTargetPageFloat = page.toFloat()
                        classicGlideVisualPage = page.toFloat()
                        prefs.lastPage = page
                        isBookmarked = prefs.isBookmarked(page)
                    }
                }
        }
    }

    LaunchedEffect(pageCurlEnabled) {
        if (!pageCurlEnabled && pagerState.currentPage != currentPage - 1) {
            pagerState.scrollToPage(currentPage - 1)
        }
        scrubTargetPageFloat = currentPage.toFloat()
        classicGlideVisualPage = currentPage.toFloat()
    }

    // Muat indeks Full Mutasyabihat sekali di latar belakang dan preload span halaman aktif + tetangga
    LaunchedEffect(fullMutashabihatMode, currentPage) {
        if (!fullMutashabihatMode) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            MutashabihatEngine.ensureFullMutashabihatIndex(context)
            val pagesToWarm = intArrayOf(currentPage, currentPage + 1, currentPage - 1)
            for (p in pagesToWarm) {
                if (p in 1..QuranData.TOTAL_PAGES && PageMutashabihatOverlay.getCachedSpans(p) == null) {
                    PageMutashabihatOverlay.computePageSpans(p, context)
                }
            }
        }
        mutashabihatOverlayVersion++
    }

    val displayPage = if (isScrubbing) {
        scrubTargetPageFloat.roundToInt().coerceIn(1, QuranData.TOTAL_PAGES)
    } else {
        currentPage
    }
    val currentSurah = QuranData.surahForPage(displayPage)
    val (currentJuz, currentPageInJuz) = pageInJuzTwenty(displayPage)
    val juzBounds = remember(currentJuz) { juzPageBounds(currentJuz) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (nightMode) NightBackground else PaperBackground)
    ) {
        if (pageCurlEnabled) {
            InteractivePageCurlReader(
                currentPage = currentPage,
                nightMode = nightMode,
                isHighlightMode = isHighlightMode,
                isEraserMode = isEraserMode,
                selectedBrushColor = selectedBrushColor,
                highlightVersion = highlightVersion,
                onHighlightsModified = { highlightVersion++ },
                onStrokeSelected = { stroke ->
                    inspectedVerseKey = null
                    inspectedStroke = stroke
                },
                fullMutashabihatMode = fullMutashabihatMode,
                mutashabihatOverlayVersion = mutashabihatOverlayVersion,
                onMarkedVerseTapped = { vk ->
                    inspectedStroke = null
                    inspectedVerseKey = vk
                },
                getCachedBitmap = getCachedBitmap,
                loadPageBitmap = loadPageBitmap,
                onPageChanged = { newPage ->
                    currentPage = newPage
                    scrubTargetPageFloat = newPage.toFloat()
                    classicGlideVisualPage = newPage.toFloat()
                    prefs.lastPage = newPage
                    isBookmarked = prefs.isBookmarked(newPage)
                },
                onSingleTap = { showBars = !showBars },
                isScrubbing = isScrubbing,
                scrubTargetPageFloat = scrubTargetPageFloat,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isClassicGliding) {
            // Animasi Rapid Horizontal Glide saat slider per-Juz digeser pada mode Swipe Classic
            ClassicRapidGlideView(
                visualPageFloat = classicGlideVisualPage,
                nightMode = nightMode,
                highlightVersion = highlightVersion,
                getCachedBitmap = getCachedBitmap,
                loadPageBitmap = loadPageBitmap
            )
        } else {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !isHighlightMode,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    val pageNumber = pageIndex + 1
                    MushafPageView(
                        pageNumber = pageNumber,
                        nightMode = nightMode,
                        isHighlightMode = isHighlightMode,
                        isEraserMode = isEraserMode,
                        selectedBrushColor = selectedBrushColor,
                        highlightVersion = highlightVersion,
                        onHighlightsModified = { highlightVersion++ },
                        onStrokeSelected = { stroke ->
                            inspectedVerseKey = null
                            inspectedStroke = stroke
                        },
                        fullMutashabihatMode = fullMutashabihatMode,
                        mutashabihatOverlayVersion = mutashabihatOverlayVersion,
                        onMarkedVerseTapped = { vk ->
                            inspectedStroke = null
                            inspectedVerseKey = vk
                        },
                        getCachedBitmap = getCachedBitmap,
                        loadPageBitmap = loadPageBitmap,
                        onSingleTap = { showBars = !showBars }
                    )
                }
            }
        }

        // Popup Bottom Sheet Ayat Mirip (Mutasyabihat) dari stabilo ATAU ketukan ayat Mode Full Mutasyabihat
        val activeInspected = inspectedStroke
        val activeVerseKey = inspectedVerseKey
        if (activeInspected != null || activeVerseKey != null) {
            StrokeInfoSheet(
                page = currentPage,
                stroke = activeInspected,
                verseKey = activeVerseKey,
                prefs = prefs,
                onOpenPage = { targetPage ->
                    inspectedStroke = null
                    inspectedVerseKey = null
                    currentPage = targetPage
                    prefs.lastPage = targetPage
                    isBookmarked = prefs.isBookmarked(targetPage)
                    if (!pageCurlEnabled) {
                        scope.launch { pagerState.scrollToPage(targetPage - 1) }
                    }
                },
                onDismiss = {
                    inspectedStroke = null
                    inspectedVerseKey = null
                }
            )
        }

        // Tombol Toggle Mode Full Mutasyabihat yang SELALU terlihat di bagian atas halaman mushaf
        // (tanpa perlu mengetuk layar atau membuka menu) saat toolbar tersembunyi dan bukan mode stabilo.
        AnimatedVisibility(
            visible = !showBars && !isHighlightMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 4.dp)
        ) {
            val accent = QuranColors.PrimaryAccent
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (fullMutashabihatMode) accent.copy(alpha = if (nightMode) 0.32f else 0.18f)
                        else if (nightMode) Color(0xCC1C2024) else Color(0xE6F7F3E7)
                    )
                    .border(
                        width = 1.dp,
                        color = if (fullMutashabihatMode) accent
                        else if (nightMode) Color(0x44FFFFFF) else Color(0x33706040),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .clickable {
                        fullMutashabihatMode = !fullMutashabihatMode
                        prefs.fullMutashabihatMode = fullMutashabihatMode
                        if (fullMutashabihatMode && !QuranTextRepository.isComplete()) {
                            Toast.makeText(
                                context,
                                "Mode Mutasyabihat aktif. Unduh data teks ayat sekali saja via Stabilo agar penanda tampil.",
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                if (fullMutashabihatMode) "Mode Full Mutasyabihat aktif — ketuk ayat bertanda"
                                else "Mode Full Mutasyabihat dimatikan",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    .padding(horizontal = 11.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CompareArrows,
                    contentDescription = "Mode Full Mutasyabihat",
                    tint = if (fullMutashabihatMode) accent else if (nightMode) Color(0xFFCFD8DC) else Color(0xFF4E4639),
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Mutasyabihat",
                    fontSize = 11.5.sp,
                    fontWeight = if (fullMutashabihatMode) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (fullMutashabihatMode) accent else if (nightMode) Color(0xFFCFD8DC) else Color(0xFF4E4639)
                )
            }
        }

        // Top Bar Overlay (Hanya muncul saat showBars == true dan TIDAK sedang mode stabilo,
        // sehingga saat mode stabilo aktif seluruh baris ayat bagian atas 100% terbuka dan bebas dicoret!)
        AnimatedVisibility(
            visible = showBars && !isHighlightMode,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OverlayBarColor)
                    .statusBarsPadding()
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Kembali",
                        tint = Color.White
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = "${currentSurah.number}. Surat ${currentSurah.name}",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                    Text(
                        text = "Juz' $currentJuz (${currentPageInJuz.toArabicDigits()}/${juzBounds.maxPageInJuz.toArabicDigits()})  •  Hal. ${displayPage.toArabicDigits()} ($displayPage)",
                        fontSize = 11.5.sp,
                        color = Color(0xFFCFD8DC)
                    )
                }

                // Tombol Mode Stabilo Kuas Hafalan (Otomatis sembunyikan Top Bar & munculkan kapsul melayang)
                IconButton(
                    onClick = {
                        isHighlightMode = true
                        isEraserMode = false
                        showBars = false
                        pillDragOffset = Offset.Zero
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Brush,
                        contentDescription = "Stabilo Ayat",
                        tint = Color.White
                    )
                }

                // Quick toggle Page Curl vs Standard Swipe
                IconButton(
                    onClick = {
                        pageCurlEnabled = !pageCurlEnabled
                        prefs.pageCurlEnabled = pageCurlEnabled
                        Toast.makeText(
                            context,
                            if (pageCurlEnabled) "Efek Membalik Kertas (Page Curl) aktif"
                            else "Mode Geser Standar aktif",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Icon(
                        imageVector = if (pageCurlEnabled) Icons.Outlined.AutoStories else Icons.Outlined.Swipe,
                        contentDescription = "Ganti Efek Balik Kertas",
                        tint = if (pageCurlEnabled) Color(0xFF64B5F6) else Color.White
                    )
                }

                IconButton(
                    onClick = {
                        val added = prefs.toggleBookmark(currentPage)
                        isBookmarked = added
                        Toast.makeText(
                            context,
                            if (added) "Halaman $currentPage ditambahkan ke Penanda"
                            else "Penanda halaman $currentPage dihapus",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = "Penanda",
                        tint = if (isBookmarked) Color(0xFF64B5F6) else Color.White
                    )
                }

                IconButton(
                    onClick = {
                        nightMode = !nightMode
                        prefs.nightMode = nightMode
                        QuranColors.isDark = nightMode
                    }
                ) {
                    Icon(
                        imageVector = if (nightMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "Mode Malam",
                        tint = Color.White
                    )
                }
            }
            // Baris toggle Mode Full Mutasyabihat (ikon + label jelas, tersimpan antar sesi)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (fullMutashabihatMode) QuranColors.PrimaryAccent
                            else Color(0x26FFFFFF)
                        )
                        .border(
                            width = 1.dp,
                            color = if (fullMutashabihatMode) QuranColors.PrimaryAccent else Color(0x55FFFFFF),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable {
                            fullMutashabihatMode = !fullMutashabihatMode
                            prefs.fullMutashabihatMode = fullMutashabihatMode
                            if (fullMutashabihatMode && !QuranTextRepository.isComplete()) {
                                Toast.makeText(
                                    context,
                                    "Mode Mutasyabihat aktif. Unduh data teks ayat sekali saja via Stabilo agar penanda tampil.",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                Toast.makeText(
                                    context,
                                    if (fullMutashabihatMode) "Mode Full Mutasyabihat aktif — ketuk ayat bertanda untuk melihat pasangan"
                                    else "Mode Full Mutasyabihat dimatikan",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CompareArrows,
                        contentDescription = "Mode Full Mutasyabihat",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (fullMutashabihatMode) "Mutasyabihat: Aktif" else "Mutasyabihat",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }
            }
            }
        }

        // KAPSUL KUAS MELAYANG (Compact Movable Floating Brush Pill):
        // - Ramping 1 baris (tidak pernah memenuhi layar dan tidak ada teks yang bisa terlipat vertikal)
        // - Bisa dipindah Atas/Bawah dengan tombol ⇅ atau digeser bebas dengan jari agar tidak pernah menutupi ayat!
        AnimatedVisibility(
            visible = isHighlightMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(if (pillAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                .let { mod ->
                    if (pillAtTop) mod.statusBarsPadding().padding(top = 8.dp)
                    else mod.navigationBarsPadding().padding(bottom = 4.dp)
                }
                .offset {
                    IntOffset(pillDragOffset.x.roundToInt(), pillDragOffset.y.roundToInt())
                }
        ) {
            Surface(
                color = Color(0xE622252A),
                shape = RoundedCornerShape(28.dp),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .wrapContentWidth()
                    .padding(horizontal = 8.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            pillDragOffset += dragAmount
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    // Tombol Pindah Atas / Bawah (⇅) agar tidak menghalangi ayat yang sedang dicoret
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0x33FFFFFF))
                            .clickable {
                                pillAtTop = !pillAtTop
                                pillDragOffset = Offset.Zero
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwapVert,
                            contentDescription = "Pindah Posisi Palet Atas/Bawah",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // 4 Pilihan Warna Kuas Stabilo
                    HighlightManager.BrushColor.entries.forEach { brushCol ->
                        val isSelected = !isEraserMode && selectedBrushColor == brushCol
                        Box(
                            modifier = Modifier
                                .size(if (isSelected) 28.dp else 23.dp)
                                .clip(CircleShape)
                                .background(Color(brushCol.swatchColor))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) Color.White else Color.Black.copy(alpha = 0.35f),
                                    shape = CircleShape
                                )
                                .clickable {
                                    selectedBrushColor = brushCol
                                    isEraserMode = false
                                }
                        )
                    }

                    // Mode Penghapus (ketuk coretan untuk hapus)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (isEraserMode) Color(0xFFD32F2F) else Color.Transparent)
                            .clickable { isEraserMode = !isEraserMode },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoFixNormal,
                            contentDescription = "Hapus Coretan yang Disentuh",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Undo coretan terakhir
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable {
                                HighlightManager.undoLastStroke(currentPage)
                                highlightVersion++
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = "Urungkan (Undo)",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Bersihkan semua coretan di halaman ini
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable {
                                HighlightManager.clearPage(currentPage)
                                highlightVersion++
                                Toast.makeText(
                                    context,
                                    "Stabilo halaman $currentPage dibersihkan",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = "Bersihkan Halaman",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Tombol Selesai (Ikon Centang Bulat Ramping — tidak mungkin terlipat vertikal!)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(QuranColors.PrimaryAccent)
                            .clickable {
                                isHighlightMode = false
                                isEraserMode = false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selesai",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Bottom Bar Overlay (Per-Juz 1-20 Page Slider RTL untuk Hafidz + Book Riffling / Rapid Glide)
        AnimatedVisibility(
            visible = showBars && !isHighlightMode,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OverlayBarColor)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                val maxInJuzArabic = juzBounds.maxPageInJuz.toArabicDigits()
                val denomSpan = (juzBounds.maxPageInJuz - juzBounds.minPageInJuz).coerceAtLeast(1)
                val pctInJuz = (((currentPageInJuz - juzBounds.minPageInJuz).toFloat() / denomSpan) * 100f)
                    .roundToInt()
                    .coerceIn(0, 100)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Juz' $currentJuz (${currentPageInJuz.toArabicDigits()} / $maxInJuzArabic • $pctInJuz%)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF90CAF9)
                    )
                    Text(
                        text = "Hal. ${displayPage.toArabicDigits()} / ${QuranData.TOTAL_PAGES.toArabicDigits()} ($displayPage)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                    Text(
                        text = currentSurah.name,
                        fontSize = 12.sp,
                        color = Color(0xFFCFD8DC)
                    )
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    var juzSliderValue by remember(currentJuz) {
                        mutableFloatStateOf(juzBounds.absPageToJuzOffset(currentPage).toFloat())
                    }
                    LaunchedEffect(currentPage, isScrubbing) {
                        if (!isScrubbing) {
                            juzSliderValue = juzBounds.absPageToJuzOffset(currentPage).toFloat()
                        }
                    }

                    Slider(
                        value = juzSliderValue.coerceIn(
                            juzBounds.minPageInJuz.toFloat(),
                            juzBounds.maxPageInJuz.toFloat()
                        ),
                        onValueChange = { newVal ->
                            isScrubbing = true
                            juzSliderValue = newVal
                            val targetAbsFloat = juzBounds.juzOffsetToAbsPageFloat(newVal)
                            scrubTargetPageFloat = targetAbsFloat
                            val roundedAbs = targetAbsFloat.roundToInt().coerceIn(1, QuranData.TOTAL_PAGES)
                            if (roundedAbs != currentPage) {
                                currentPage = roundedAbs
                                prefs.lastPage = roundedAbs
                                isBookmarked = prefs.isBookmarked(roundedAbs)
                            }
                        },
                        onValueChangeFinished = {
                            val finalAbs = juzBounds.juzOffsetToAbsPageFloat(juzSliderValue)
                                .roundToInt()
                                .coerceIn(1, QuranData.TOTAL_PAGES)
                            juzSliderValue = juzBounds.absPageToJuzOffset(finalAbs).toFloat()
                            scrubTargetPageFloat = finalAbs.toFloat()
                            currentPage = finalAbs
                            prefs.lastPage = finalAbs
                            isBookmarked = prefs.isBookmarked(finalAbs)
                            isScrubbing = false
                        },
                        valueRange = juzBounds.minPageInJuz.toFloat()..juzBounds.maxPageInJuz.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF64B5F6),
                            activeTrackColor = Color(0xFF1976D2),
                            inactiveTrackColor = Color(0xFF546E7A)
                        )
                    )
                }
            }
        }
    }
}

/**
 * Mode Swipe Classic Rapid Glide:
 * Saat pengguna menggeser slider per-Juz pada mode Geser Standar (Classic Swipe),
 * halaman mushaf bergeser dengan sangat cepat dan mulus secara horizontal (RTL)
 * mengikuti kecepatan tangan di slider tanpa membebani performa.
 */
@Composable
private fun ClassicRapidGlideView(
    visualPageFloat: Float,
    nightMode: Boolean,
    highlightVersion: Int,
    getCachedBitmap: (Int) -> Bitmap?,
    loadPageBitmap: suspend (Int) -> Bitmap?
) {
    val context = LocalContext.current
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val statusBarTopPx = WindowInsets.statusBars.getTop(densityObj).toFloat()
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(densityObj).toFloat()
    val mushafTypeface = remember(context) { QpcV2PageRenderer.ensureMushafTypeface(context) }
    var cacheVersion by remember { mutableIntStateOf(0) }

    val centerPage = visualPageFloat.roundToInt().coerceIn(1, QuranData.TOTAL_PAGES)
    LaunchedEffect(centerPage) {
        for (p in intArrayOf(centerPage, centerPage + 1, centerPage - 1, centerPage + 2)) {
            if (p in 1..QuranData.TOTAL_PAGES && getCachedBitmap(p) == null) {
                launch {
                    if (loadPageBitmap(p) != null) {
                        cacheVersion++
                    }
                }
            }
        }
    }

    val pFloor = floor(visualPageFloat).toInt().coerceIn(1, QuranData.TOTAL_PAGES)
    val pCeil = (pFloor + 1).coerceIn(1, QuranData.TOTAL_PAGES)
    val frac = (visualPageFloat - pFloor).coerceIn(0f, 1f)

    val bmpFloor = remember(pFloor, cacheVersion) { getCachedBitmap(pFloor) }
    val bmpCeil = remember(pCeil, cacheVersion) { getCachedBitmap(pCeil) }
    val strokesFloor = remember(pFloor, highlightVersion) { HighlightManager.getStrokes(pFloor) }
    val strokesCeil = remember(pCeil, highlightVersion) { HighlightManager.getStrokes(pCeil) }

    val pagePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    val highlightPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val footerPillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val footerBorderPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
    }
    val footerMainTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
        }
    }
    val dividerPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val dstRect = remember { Rect() }
    val pillRect = remember { android.graphics.RectF() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val canvas = drawContext.canvas.nativeCanvas
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val bgCol = if (nightMode) android.graphics.Color.rgb(14, 14, 14) else android.graphics.Color.rgb(251, 248, 239)
        canvas.drawColor(bgCol)
        pagePaint.colorFilter = if (nightMode) {
            android.graphics.ColorMatrixColorFilter(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        } else null

        // Dalam RTL mushaf: halaman yang lebih besar (pCeil) masuk dari sisi KIRI (-w -> 0),
        // sedangkan halaman sebelumnya (pFloor) bergeser keluar ke arah KANAN (0 -> +w).
        val gap = 14f * density
        val slideSpan = w + gap

        // 1. Gambar halaman pFloor yang bergeser ke kanan sebesar +frac * slideSpan
        canvas.save()
        canvas.translate(frac * slideSpan, 0f)
        drawPageWithArabicFooter(
            canvas = canvas,
            bmp = bmpFloor,
            strokes = strokesFloor,
            pageNumber = pFloor,
            w = w,
            h = h,
            density = density,
            dstRect = dstRect,
            pillRect = pillRect,
            pagePaint = pagePaint,
            highlightPaint = highlightPaint,
            pillPaint = footerPillPaint,
            borderPaint = footerBorderPaint,
            mainTextPaint = footerMainTextPaint,
            nightMode = nightMode,
            drawFooter = true,
            statusBarTopPx = statusBarTopPx,
            navBarBottomPx = navBarBottomPx,
            mushafTypeface = mushafTypeface
        )
        canvas.restore()

        // 2. Gambar halaman pCeil yang masuk dari kiri sebesar (frac - 1f) * slideSpan
        if (pCeil != pFloor && frac > 0.002f) {
            canvas.save()
            canvas.translate((frac - 1f) * slideSpan, 0f)
            drawPageWithArabicFooter(
                canvas = canvas,
                bmp = bmpCeil,
                strokes = strokesCeil,
                pageNumber = pCeil,
                w = w,
                h = h,
                density = density,
                dstRect = dstRect,
                pillRect = pillRect,
                pagePaint = pagePaint,
                highlightPaint = highlightPaint,
                pillPaint = footerPillPaint,
                borderPaint = footerBorderPaint,
                mainTextPaint = footerMainTextPaint,
                nightMode = nightMode,
                drawFooter = true,
                statusBarTopPx = statusBarTopPx,
                navBarBottomPx = navBarBottomPx,
                mushafTypeface = mushafTypeface
            )
            canvas.restore()

            // Garis pemisah lembut di celah antar halaman saat meluncur cepat
            val seamX = frac * slideSpan - gap * 0.5f
            dividerPaint.color = if (nightMode) {
                android.graphics.Color.argb(90, 255, 255, 255)
            } else {
                android.graphics.Color.argb(70, 120, 108, 88)
            }
            dividerPaint.strokeWidth = 1.5f * density
            canvas.drawLine(seamX, h * 0.04f, seamX, h * 0.94f, dividerPaint)
        }
    }
}

@Composable
private fun MushafPageView(
    pageNumber: Int,
    nightMode: Boolean,
    isHighlightMode: Boolean,
    isEraserMode: Boolean,
    selectedBrushColor: HighlightManager.BrushColor,
    highlightVersion: Int,
    onHighlightsModified: () -> Unit,
    onStrokeSelected: (HighlightManager.BrushStroke) -> Unit = {},
    fullMutashabihatMode: Boolean = false,
    mutashabihatOverlayVersion: Int = 0,
    onMarkedVerseTapped: (String) -> Unit = {},
    getCachedBitmap: (Int) -> Bitmap?,
    loadPageBitmap: suspend (Int) -> Bitmap?,
    onSingleTap: () -> Unit
) {
    val context = LocalContext.current
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val statusBarTopPx = WindowInsets.statusBars.getTop(densityObj).toFloat()
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(densityObj).toFloat()
    val mushafTypeface = remember(context) { QpcV2PageRenderer.ensureMushafTypeface(context) }
    val headerTextPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val footerPillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val footerBorderPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
    }
    val footerMainTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
        }
    }
    val pillRect = remember { android.graphics.RectF() }
    val cached = remember(pageNumber) { getCachedBitmap(pageNumber) }
    val bitmap by produceState<Bitmap?>(initialValue = cached, key1 = pageNumber) {
        if (value == null) {
            value = loadPageBitmap(pageNumber)
        }
    }

    val strokes = remember(pageNumber, highlightVersion) {
        HighlightManager.getStrokes(pageNumber)
    }
    val activeRawPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    var livePreviewStroke by remember { mutableStateOf<HighlightManager.BrushStroke?>(null) }

    var scale by remember(pageNumber) { mutableFloatStateOf(1f) }
    var offset by remember(pageNumber) { mutableStateOf(Offset.Zero) }

    val isRightPage = (pageNumber % 2 == 1)
    val (juz, pageInJuz) = remember(pageNumber) { pageInJuzTwenty(pageNumber) }
    val arabicFooter = remember(pageNumber) {
        val maxInJuz = juzPageBounds(juz).maxPageInJuz.toArabicDigits()
        val sideLabel = if (isRightPage) "يمين" else "يسار"
        "${pageNumber.toArabicDigits()}   •   جُزْء ${juz.toArabicDigits()}  ( ${pageInJuz.toArabicDigits()} / $maxInJuz )   •   $sideLabel"
    }

    val highlightPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val edgeFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val edgeLinePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val dstRect = remember { Rect() }

    val latestFullMutashabihat by rememberUpdatedState(fullMutashabihatMode)
    val latestOnMarkedVerseTapped by rememberUpdatedState(onMarkedVerseTapped)
    val latestOnStrokeSelected by rememberUpdatedState(onStrokeSelected)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .let { mod ->
                if (!isHighlightMode && scale > 1.01f) {
                    mod.pointerInput(pageNumber) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 3.5f)
                            scale = newScale
                            offset = if (newScale > 1.01f) offset + pan else Offset.Zero
                        }
                    }
                } else {
                    mod
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val h = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val stackTotalWidth = 10f * density
        val availW = (w - stackTotalWidth).coerceAtLeast(1f)
        val pageAreaLeft = if (isRightPage) 0f else stackTotalWidth

        // Halaman mushaf dipusatkan secara vertikal 100% penuh di tengah layar (persis aplikasi Quran asli)
        fun computePageRect(): Rect {
            val bmp = bitmap
            val bw = (bmp?.width ?: 1024).toFloat().coerceAtLeast(1f)
            val bh = (bmp?.height ?: 1656).toFloat().coerceAtLeast(1f)
            val s = min(availW / bw, h / bh)
            val dw = (bw * s).roundToInt()
            val dh = (bh * s).roundToInt()
            val left = (pageAreaLeft + (availW - dw) * 0.5f).roundToInt()
            val top = ((h - dh) * 0.5f).roundToInt()
            return Rect(left, top, left + dw, top + dh)
        }

        val bmp = bitmap
        if (bmp != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .let { mod ->
                        if (!isHighlightMode) {
                            mod.pointerInput(pageNumber, w, h) {
                                detectTapGestures(
                                    onTap = { tapPos ->
                                        val r = computePageRect()
                                        val nx = if (r.width() > 1) (tapPos.x - r.left) / r.width() else -1f
                                        val ny = if (r.height() > 1) (tapPos.y - r.top) / r.height() else -1f
                                        val inBounds = nx in 0f..1f && ny in 0f..1f
                                        val tappedStroke = if (inBounds) {
                                            HighlightManager.findStrokeAt(pageNumber, nx, ny)
                                        } else null
                                        if (tappedStroke != null) {
                                            latestOnStrokeSelected(tappedStroke)
                                        } else {
                                            val markedVerse = if (latestFullMutashabihat && inBounds) {
                                                PageMutashabihatOverlay.findMarkedVerseAt(pageNumber, nx, ny)
                                            } else null
                                            if (markedVerse != null) {
                                                latestOnMarkedVerseTapped(markedVerse)
                                            } else {
                                                onSingleTap()
                                            }
                                        }
                                    },
                                    onDoubleTap = {
                                        if (scale > 1.05f) {
                                            scale = 1f
                                            offset = Offset.Zero
                                        } else {
                                            scale = 2f
                                        }
                                    }
                                )
                            }
                        } else {
                            mod
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Halaman $pageNumber",
                    contentScale = ContentScale.Fit,
                    colorFilter = if (nightMode) ColorFilter.colorMatrix(InvertColorMatrix) else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = if (isRightPage) 10.dp else 0.dp,
                            end = if (isRightPage) 0.dp else 10.dp
                        )
                )

                val allStrokes = if (livePreviewStroke != null) strokes + livePreviewStroke!! else strokes
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .let { m ->
                            if (isHighlightMode) {
                                m.pointerInput(pageNumber, isEraserMode, selectedBrushColor, w, h) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        activeRawPoints.clear()
                                        livePreviewStroke = null
                                        val r = computePageRect()
                                        if (r.width() > 1 && r.height() > 1) {
                                            val nx = ((down.position.x - r.left) / r.width()).coerceIn(0.01f, 0.99f)
                                            val ny = ((down.position.y - r.top) / r.height()).coerceIn(0.01f, 0.99f)
                                            if (isEraserMode) {
                                                if (HighlightManager.eraseStrokeAt(pageNumber, nx, ny)) {
                                                    onHighlightsModified()
                                                }
                                            } else {
                                                activeRawPoints.add(nx to ny)
                                                livePreviewStroke = HighlightManager.buildGuidedOrganicStroke(
                                                    activeRawPoints,
                                                    selectedBrushColor.id
                                                )
                                            }
                                        }
                                        down.consume()

                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val pressed = ev.changes.filter { it.pressed }
                                            if (pressed.isEmpty()) break
                                            val ch = pressed.first()
                                            if (r.width() > 1 && r.height() > 1) {
                                                val nx = ((ch.position.x - r.left) / r.width()).coerceIn(0.01f, 0.99f)
                                                val ny = ((ch.position.y - r.top) / r.height()).coerceIn(0.01f, 0.99f)
                                                if (isEraserMode) {
                                                    if (HighlightManager.eraseStrokeAt(pageNumber, nx, ny)) {
                                                        onHighlightsModified()
                                                    }
                                                } else {
                                                    activeRawPoints.add(nx to ny)
                                                    livePreviewStroke = HighlightManager.buildGuidedOrganicStroke(
                                                        activeRawPoints,
                                                        selectedBrushColor.id
                                                    )
                                                }
                                            }
                                            ch.consume()
                                        }

                                        if (!isEraserMode && activeRawPoints.isNotEmpty()) {
                                            val firstPt = activeRawPoints.first()
                                            val lastPt = activeRawPoints.last()
                                            val dragSpan = kotlin.math.hypot(
                                                lastPt.first - firstPt.first,
                                                lastPt.second - firstPt.second
                                            )
                                            val existingHit = if (dragSpan < 0.015f) {
                                                HighlightManager.findStrokeAt(pageNumber, firstPt.first, firstPt.second)
                                            } else null

                                            if (existingHit != null) {
                                                activeRawPoints.clear()
                                                livePreviewStroke = null
                                                onStrokeSelected(existingHit)
                                            } else {
                                                val finalStroke = HighlightManager.buildGuidedOrganicStroke(
                                                    activeRawPoints.toList(),
                                                    selectedBrushColor.id
                                                )
                                                activeRawPoints.clear()
                                                livePreviewStroke = null
                                                if (finalStroke != null) {
                                                    HighlightManager.addStroke(pageNumber, finalStroke)
                                                    onHighlightsModified()
                                                    onStrokeSelected(finalStroke)
                                                }
                                            }
                                        } else {
                                            activeRawPoints.clear()
                                            livePreviewStroke = null
                                        }
                                    }
                                }
                            } else {
                                m
                            }
                        }
                ) {
                    val nativeCanvas = drawContext.canvas.nativeCanvas
                    // Gambar tumpukan 3 lembar halaman di pinggir luar & bayangan jilidan tengah
                    drawMushafBookEdgesAndSpine(
                        canvas = nativeCanvas,
                        isRightPage = isRightPage,
                        w = w,
                        h = h,
                        density = density,
                        stackTotalWidth = stackTotalWidth,
                        fillPaint = edgeFillPaint,
                        linePaint = edgeLinePaint,
                        nightMode = nightMode
                    )
                    val pageRect = computePageRect()
                    dstRect.set(pageRect)
                    drawMushafTopCalligraphyHeader(
                        canvas = nativeCanvas,
                        pageNumber = pageNumber,
                        pageDstRect = dstRect,
                        density = density,
                        statusBarTopPx = statusBarTopPx,
                        mushafTypeface = mushafTypeface,
                        textPaint = headerTextPaint,
                        nightMode = nightMode
                    )
                    if (fullMutashabihatMode && mutashabihatOverlayVersion >= 0) {
                        val spans = PageMutashabihatOverlay.getCachedSpans(pageNumber)
                        if (!spans.isNullOrEmpty()) {
                            PageMutashabihatOverlay.drawMarkers(
                                canvas = nativeCanvas,
                                spans = spans,
                                pageDstRect = dstRect,
                                paint = highlightPaint,
                                density = density,
                                nightMode = nightMode
                            )
                        }
                    }
                    if (allStrokes.isNotEmpty()) {
                        HighlightManager.drawPageHighlights(
                            canvas = nativeCanvas,
                            strokes = allStrokes,
                            pageDstRect = dstRect,
                            paint = highlightPaint,
                            nightMode = nightMode
                        )
                    }
                    drawMushafFooterCapsule(
                        canvas = nativeCanvas,
                        pageNumber = pageNumber,
                        pageBottomPx = dstRect.bottom.toFloat(),
                        centerX = pageAreaLeft + availW * 0.5f,
                        h = h,
                        density = density,
                        navBarBottomPx = navBarBottomPx,
                        pillRect = pillRect,
                        pillPaint = footerPillPaint,
                        borderPaint = footerBorderPaint,
                        mainTextPaint = footerMainTextPaint,
                        nightMode = nightMode
                    )
                }
            }
        } else {
            CircularProgressIndicator(color = QuranColors.PrimaryAccent)
        }
    }
}
