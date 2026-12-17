package com.fiha.quran.test

import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private val InvertAndroidFilter = ColorMatrixColorFilter(
    floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f
    )
)

private val BacksideDayFilter = ColorMatrixColorFilter(
    floatArrayOf(
        0.35f, 0f, 0f, 0f, 158f,
        0f, 0.34f, 0f, 0f, 152f,
        0f, 0f, 0.32f, 0f, 140f,
        0f, 0f, 0f, 0.42f, 0f
    )
)

private val BacksideNightFilter = ColorMatrixColorFilter(
    floatArrayOf(
        -0.35f, 0f, 0f, 0f, 95f,
        0f, -0.35f, 0f, 0f, 95f,
        0f, 0f, -0.35f, 0f, 98f,
        0f, 0f, 0f, 0.48f, 0f
    )
)

/**
 * Engine Interactive Paper Page Curl bebas jitter + Stabilo Kuas Organik + Book Riffling Physics:
 * - Mendukung mode Baca (membalik kertas 3D berbobot natural & pinch-to-zoom)
 * - Mendukung mode Book Riffling (`isScrubbing` / `scrubTargetPageFloat`): saat slider per-Juz digeser,
 *   kertas mushaf berkelebat (rapidly flipping/riffling) mengikuti pergerakan slider dengan inersia
 *   kertas berbobot, lalu melambat dan jatuh menutup dengan lembut (*gravity settle*) saat slider berhenti.
 * - Mendukung mode Stabilo Kuas (`isHighlightMode = true`): sekali sapu jari langsung membentuk
 *   coretan kuas organik yang dipermudah mengikuti baris ayat, atau mode Hapus (`isEraserMode = true`).
 * - Coretan stabilo digambar menyatu dengan lembar halaman sehingga ikut melengkung 3D saat kertas dibalik!
 */
@Composable
fun InteractivePageCurlReader(
    currentPage: Int,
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
    onPageChanged: (Int) -> Unit,
    onSingleTap: () -> Unit,
    isScrubbing: Boolean = false,
    scrubTargetPageFloat: Float = currentPage.toFloat(),
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val statusBarTopPx = WindowInsets.statusBars.getTop(densityObj).toFloat()
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(densityObj).toFloat()
    val mushafTypeface = remember(context) { QpcV2PageRenderer.ensureMushafTypeface(context) }

    var cacheVersion by remember { mutableIntStateOf(0) }

    // State Fisika Book Riffling (mengikuti pergerakan slider dengan inersia kertas & efek jatuh gravitasi)
    var riffleVisualPage by remember { mutableFloatStateOf(currentPage.toFloat()) }
    var riffleVelocity by remember { mutableFloatStateOf(0f) }
    var riffleSettleLift by remember { mutableFloatStateOf(0f) }
    var riffleLastDir by remember { mutableIntStateOf(1) }
    var isRiffleActive by remember { mutableStateOf(false) }

    // Gunakan rememberUpdatedState agar loop fisika withFrameNanos TIDAK pernah di-cancel/restart
    // setiap kali slider mengirim perubahan angka mikro!
    val latestIsScrubbing by rememberUpdatedState(isScrubbing)
    val latestScrubTargetFloat by rememberUpdatedState(scrubTargetPageFloat)
    val latestFullMutashabihat by rememberUpdatedState(fullMutashabihatMode)
    val latestOnMarkedVerseTapped by rememberUpdatedState(onMarkedVerseTapped)

    // Sinkronkan posisi visual saat berpindah halaman secara normal (di luar scrubbing)
    LaunchedEffect(currentPage, isScrubbing) {
        if (!isScrubbing && !isRiffleActive) {
            riffleVisualPage = currentPage.toFloat()
        }
    }

    // Aktifkan loop fisika saat slider disentuh atau target berubah
    LaunchedEffect(isScrubbing, scrubTargetPageFloat) {
        if (isScrubbing || abs(scrubTargetPageFloat - riffleVisualPage) > 0.01f) {
            isRiffleActive = true
        }
    }

    // Loop fisika tunggal 60/120fps yang berjalan kontinu tanpa pernah terputus selama riffling aktif
    LaunchedEffect(isRiffleActive) {
        if (!isRiffleActive) return@LaunchedEffect
        var lastNanos = 0L
        var filteredSliderTarget = latestScrubTargetFloat
        var prevRawSliderTarget = latestScrubTargetFloat
        var smoothedFingerSpeed = 0f
        var idleHoldSeconds = 0f

        while (true) {
            var keepGoing = true
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                lastNanos = nanos

                val rawSlider = latestScrubTargetFloat
                val scrubbing = latestIsScrubbing

                // 1. Deadband filter pada input slider: abaikan getaran mikro touchscreen (< 0.035 halaman)
                val rawDelta = rawSlider - prevRawSliderTarget
                val rawSpeed = if (abs(rawDelta) > 0.025f) {
                    prevRawSliderTarget = rawSlider
                    abs(rawDelta) / dt
                } else {
                    0f
                }
                smoothedFingerSpeed = smoothedFingerSpeed * 0.84f + rawSpeed * 0.16f

                if (abs(rawSlider - filteredSliderTarget) > 0.032f) {
                    filteredSliderTarget += (rawSlider - filteredSliderTarget) * (22f * dt).coerceAtMost(0.85f)
                }

                if (smoothedFingerSpeed < 0.25f) {
                    idleHoldSeconds += dt
                } else {
                    idleHoldSeconds = 0f
                }

                // 2. Target hanya snap ke halaman bulat saat slider dilepas ATAU jari benar-benar diam
                // menahan slider selama >= 180ms. Selama jari digeser pelan, target mengikuti jari secara
                // kontinu tanpa bolak-balik!
                val nearestIntTarget = filteredSliderTarget.roundToInt().coerceIn(1, QuranData.TOTAL_PAGES).toFloat()
                val shouldSettleToInt = !scrubbing || idleHoldSeconds >= 0.18f
                val target = if (shouldSettleToInt) nearestIntTarget else filteredSliderTarget
                val diff = target - riffleVisualPage

                // 3. Inersia lembaran kertas: mengejar target dengan redaman mulus bebas osilasi
                val stiffness = if (shouldSettleToInt) 13f else 16f
                val step = diff * (stiffness * dt).coerceAtMost(0.75f)
                riffleVisualPage += step
                val instVel = step / dt
                riffleVelocity = riffleVelocity * 0.82f + instVel * 0.18f

                // 4. Hysteresis arah yang kuat agar arah lipatan kertas tidak pernah bolak-balik
                if (riffleVelocity > 0.35f && rawDelta >= -0.01f) {
                    riffleLastDir = +1
                } else if (riffleVelocity < -0.35f && rawDelta <= 0.01f) {
                    riffleLastDir = -1
                } else if (diff > 0.16f) {
                    riffleLastDir = +1
                } else if (diff < -0.16f) {
                    riffleLastDir = -1
                }

                // 5. Tinggi angkatan kertas (riffleSettleLift): saat digeser pelan mengikuti progres pecahan
                // halaman secara tenang, saat berhenti perlahan jatuh ke 0 (gravity drop)
                val speedNorm = ((abs(riffleVelocity) - 0.12f).coerceAtLeast(0f) / 5.5f).coerceIn(0f, 1f)
                val fracFromInt = abs(riffleVisualPage - riffleVisualPage.roundToInt()) * 2f // 0 di bulat, 1 di X.5
                val desiredLift = if (shouldSettleToInt) {
                    (abs(nearestIntTarget - riffleVisualPage) * 1.8f).coerceIn(0f, 1f)
                } else {
                    maxOf(speedNorm, (fracFromInt * 0.85f).coerceIn(0f, 0.85f))
                }

                riffleSettleLift = if (desiredLift > riffleSettleLift) {
                    (riffleSettleLift + (desiredLift - riffleSettleLift) * (14f * dt).coerceAtMost(1f)).coerceIn(0f, 1f)
                } else {
                    val decay = riffleSettleLift * (1f - (8.5f * dt).coerceAtMost(0.4f)) - dt * 0.65f
                    decay.coerceAtLeast(0f)
                }

                if (!scrubbing && abs(diff) <= 0.003f && riffleSettleLift <= 0.004f) {
                    riffleVisualPage = nearestIntTarget
                    riffleVelocity = 0f
                    riffleSettleLift = 0f
                    isRiffleActive = false
                    keepGoing = false
                }
            }
            if (!keepGoing) break
        }
    }

    val activeCenterPage = if (isRiffleActive) {
        riffleVisualPage.roundToInt().coerceIn(1, QuranData.TOTAL_PAGES)
    } else {
        currentPage
    }

    val currBitmap = remember(currentPage, cacheVersion) { getCachedBitmap(currentPage) }
    val nextBitmap = remember(currentPage, cacheVersion) {
        if (currentPage < QuranData.TOTAL_PAGES) getCachedBitmap(currentPage + 1) else null
    }
    val prevBitmap = remember(currentPage, cacheVersion) {
        if (currentPage > 1) getCachedBitmap(currentPage - 1) else null
    }

    // Ambil daftar coretan stabilo untuk halaman saat ini & halaman tetangga
    val currStrokes = remember(currentPage, highlightVersion) {
        HighlightManager.getStrokes(currentPage)
    }
    val nextStrokes = remember(currentPage, highlightVersion) {
        if (currentPage < QuranData.TOTAL_PAGES) HighlightManager.getStrokes(currentPage + 1) else emptyList()
    }
    val prevStrokes = remember(currentPage, highlightVersion) {
        if (currentPage > 1) HighlightManager.getStrokes(currentPage - 1) else emptyList()
    }

    // Live preview titik sapuan jari saat pengguna sedang menarik kuas stabilo
    val activeBrushRawPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    var livePreviewStroke by remember { mutableStateOf<HighlightManager.BrushStroke?>(null) }

    // Preload ringan non-blocking untuk halaman yang sedang dilewati saat baca maupun saat riffling
    LaunchedEffect(activeCenterPage) {
        for (p in intArrayOf(activeCenterPage, activeCenterPage + 1, activeCenterPage - 1, activeCenterPage + 2)) {
            if (p in 1..QuranData.TOTAL_PAGES && getCachedBitmap(p) == null) {
                launch {
                    if (loadPageBitmap(p) != null) {
                        cacheVersion++
                    }
                }
            }
        }
    }

    var zoomScale by remember(currentPage) { mutableFloatStateOf(1f) }
    var zoomOffset by remember(currentPage) { mutableStateOf(Offset.Zero) }

    var curlDirection by remember { mutableIntStateOf(0) }
    var originCorner by remember { mutableStateOf(Offset.Zero) }
    var touchPoint by remember { mutableStateOf(Offset.Zero) }
    var isAnimatingRelease by remember { mutableStateOf(false) }

    val animProgress = remember { Animatable(0f) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val h = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val pagePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
        val highlightPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
        val backsideBitmapPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
        val backsidePaperPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
        val shadowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
        val creaseLinePaint = remember {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
        }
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
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
        }
        val dstRect = remember { Rect() }
        val pillRect = remember { RectF() }
        val reflectMatrix = remember { Matrix() }
        val householderMatrix = remember { Matrix() }

        val clipUnderPath = remember { Path() }
        val clipBacksidePath = remember { Path() }

        // Helper untuk menghitung Rect gambar halaman saat ini (memperhitungkan zoom/pan & tumpukan 3 halaman).
        // Halaman mushaf dipusatkan secara vertikal 100% penuh di tengah layar (persis aplikasi Quran asli)
        // tanpa didorong naik ke atas oleh badge nomor halaman!
        fun computePageRect(): Rect {
            val bmp = currBitmap
            val bw = (bmp?.width ?: 1024).toFloat().coerceAtLeast(1f)
            val bh = (bmp?.height ?: 1656).toFloat().coerceAtLeast(1f)
            val isRightPage = (currentPage % 2 == 1)
            val stackTotalWidth = 10f * density
            val availW = (w - stackTotalWidth).coerceAtLeast(1f)
            val pageAreaLeft = if (isRightPage) 0f else stackTotalWidth
            val scale = min(availW / bw, h / bh)
            val dw = (bw * scale).roundToInt()
            val dh = (bh * scale).roundToInt()
            val left = (pageAreaLeft + (availW - dw) * 0.5f).roundToInt()
            val top = ((h - dh) * 0.5f).roundToInt()
            return Rect(left, top, left + dw, top + dh)
        }

        fun screenToNormalizedPage(pos: Offset): Pair<Float, Float>? {
            // Undo zoom/pan transform first
            val unzoomedX = if (zoomScale > 1.01f) {
                (pos.x - (w / 2f + zoomOffset.x)) / zoomScale + w / 2f
            } else {
                pos.x
            }
            val unzoomedY = if (zoomScale > 1.01f) {
                (pos.y - (h / 2f + zoomOffset.y)) / zoomScale + h / 2f
            } else {
                pos.y
            }
            val r = computePageRect()
            if (r.width() <= 1 || r.height() <= 1) return null
            val nx = ((unzoomedX - r.left) / r.width().toFloat()).coerceIn(0.01f, 0.99f)
            val ny = ((unzoomedY - r.top) / r.height().toFloat()).coerceIn(0.01f, 0.99f)
            return nx to ny
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(currentPage, w, h, isHighlightMode, isEraserMode, selectedBrushColor) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (isAnimatingRelease) return@awaitEachGesture

                        // ====================================================
                        // MODE 1: STABILO KUAS ORGANIK / PENGHAPUS
                        // ====================================================
                        if (isHighlightMode) {
                            activeBrushRawPoints.clear()
                            livePreviewStroke = null
                            val startNorm = screenToNormalizedPage(down.position)
                            if (startNorm != null) {
                                if (isEraserMode) {
                                    if (HighlightManager.eraseStrokeAt(currentPage, startNorm.first, startNorm.second)) {
                                        onHighlightsModified()
                                    }
                                } else {
                                    activeBrushRawPoints.add(startNorm)
                                    livePreviewStroke = HighlightManager.buildGuidedOrganicStroke(
                                        activeBrushRawPoints,
                                        selectedBrushColor.id
                                    )
                                }
                            }
                            down.consume()

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break

                                // Jika pengguna menggunakan 2 jari di dalam mode stabilo, tetap izinkan pinch-to-zoom!
                                if (pressed.size >= 2) {
                                    activeBrushRawPoints.clear()
                                    livePreviewStroke = null
                                    val p1 = pressed[0].position
                                    val p2 = pressed[1].position
                                    val prevP1 = pressed[0].previousPosition
                                    val prevP2 = pressed[1].previousPosition
                                    val prevDist = (prevP1 - prevP2).getDistance()
                                    val currDist = (p1 - p2).getDistance()
                                    if (prevDist > 10f) {
                                        val zoomFactor = currDist / prevDist
                                        val newScale = (zoomScale * zoomFactor).coerceIn(1f, 3.5f)
                                        val pan = ((p1 + p2) * 0.5f) - ((prevP1 + prevP2) * 0.5f)
                                        zoomScale = newScale
                                        zoomOffset = if (newScale > 1.02f) zoomOffset + pan else Offset.Zero
                                    }
                                    pressed.forEach { it.consume() }
                                    continue
                                }

                                val change = pressed.first()
                                val norm = screenToNormalizedPage(change.position)
                                if (norm != null) {
                                    if (isEraserMode) {
                                        if (HighlightManager.eraseStrokeAt(currentPage, norm.first, norm.second)) {
                                            onHighlightsModified()
                                        }
                                    } else {
                                        activeBrushRawPoints.add(norm)
                                        livePreviewStroke = HighlightManager.buildGuidedOrganicStroke(
                                            activeBrushRawPoints,
                                            selectedBrushColor.id
                                        )
                                    }
                                }
                                change.consume()
                            }

                            // Jari dilepas -> jika hanya tap di atas coretan lama, buka popup Ayat Mirip!
                            if (!isEraserMode && activeBrushRawPoints.isNotEmpty()) {
                                val firstPt = activeBrushRawPoints.first()
                                val lastPt = activeBrushRawPoints.last()
                                val dragSpan = hypot(lastPt.first - firstPt.first, lastPt.second - firstPt.second)
                                val existingHit = if (dragSpan < 0.015f) {
                                    HighlightManager.findStrokeAt(currentPage, firstPt.first, firstPt.second)
                                } else null

                                if (existingHit != null) {
                                    activeBrushRawPoints.clear()
                                    livePreviewStroke = null
                                    onStrokeSelected(existingHit)
                                } else {
                                    val finalStroke = HighlightManager.buildGuidedOrganicStroke(
                                        activeBrushRawPoints.toList(),
                                        selectedBrushColor.id
                                    )
                                    activeBrushRawPoints.clear()
                                    livePreviewStroke = null
                                    if (finalStroke != null) {
                                        HighlightManager.addStroke(currentPage, finalStroke)
                                        onHighlightsModified()
                                        onStrokeSelected(finalStroke)
                                    }
                                }
                            } else {
                                activeBrushRawPoints.clear()
                                livePreviewStroke = null
                            }
                            return@awaitEachGesture
                        }

                        // ====================================================
                        // MODE 2: BACA MUSHAF & INTERACTIVE 3D PAGE CURL
                        // ====================================================
                        val downPos = down.position
                        var totalDx = 0f
                        var totalDy = 0f
                        var isDraggingCurl = false
                        var isPinching = false
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, downPos)

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                isPinching = true
                                isDraggingCurl = false
                                curlDirection = 0
                                val p1 = pressed[0].position
                                val p2 = pressed[1].position
                                val prevP1 = pressed[0].previousPosition
                                val prevP2 = pressed[1].previousPosition
                                val prevDist = (prevP1 - prevP2).getDistance()
                                val currDist = (p1 - p2).getDistance()
                                if (prevDist > 10f) {
                                    val zoomFactor = currDist / prevDist
                                    val newScale = (zoomScale * zoomFactor).coerceIn(1f, 3.5f)
                                    val pan = ((p1 + p2) * 0.5f) - ((prevP1 + prevP2) * 0.5f)
                                    zoomScale = newScale
                                    zoomOffset = if (newScale > 1.02f) zoomOffset + pan else Offset.Zero
                                }
                                pressed.forEach { it.consume() }
                                continue
                            }

                            val change = pressed.first()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val delta = change.positionChange()
                            totalDx += delta.x
                            totalDy += delta.y

                            if (zoomScale > 1.05f) {
                                if (hypot(totalDx, totalDy) > touchSlop) {
                                    zoomOffset += delta
                                    change.consume()
                                }
                                continue
                            }

                            if (!isDraggingCurl && !isPinching) {
                                val dist = hypot(totalDx, totalDy)
                                if (dist > touchSlop) {
                                    // Jika pengguna menggeser di area tengah halaman (25%..75% tinggi layar),
                                    // gunakan titik tengah tepi kertas (bukan memaksa pojok atas/bawah!)
                                    // sehingga kertas terlipat mendatar secara lurus & natural dari tengah.
                                    val isMiddleGrab = downPos.y in (h * 0.25f)..(h * 0.75f)
                                    val cornerY = when {
                                        downPos.y < h * 0.25f -> 0f
                                        downPos.y > h * 0.75f -> h
                                        else -> downPos.y
                                    }
                                    if (totalDx > 0f && currentPage < QuranData.TOTAL_PAGES) {
                                        curlDirection = +1
                                        originCorner = Offset(0f, cornerY)
                                        val initPt = computeWeightedManualCurlPoint(
                                            raw = change.position,
                                            origin = originCorner,
                                            dir = +1,
                                            w = w,
                                            h = h,
                                            isMiddleGrab = isMiddleGrab
                                        )
                                        touchPoint = initPt
                                        isDraggingCurl = true
                                        change.consume()
                                    } else if (totalDx < 0f && currentPage > 1) {
                                        curlDirection = -1
                                        originCorner = Offset(w, cornerY)
                                        val initPt = computeWeightedManualCurlPoint(
                                            raw = change.position,
                                            origin = originCorner,
                                            dir = -1,
                                            w = w,
                                            h = h,
                                            isMiddleGrab = isMiddleGrab
                                        )
                                        touchPoint = initPt
                                        isDraggingCurl = true
                                        change.consume()
                                    }
                                }
                            } else if (isDraggingCurl) {
                                val isMiddleGrab = originCorner.y in (h * 0.20f)..(h * 0.80f)
                                val targetWeighted = computeWeightedManualCurlPoint(
                                    raw = change.position,
                                    origin = originCorner,
                                    dir = curlDirection,
                                    w = w,
                                    h = h,
                                    isMiddleGrab = isMiddleGrab
                                )
                                // Redaman mikro (tactile paper inertia): kertas mengejar posisi jari dengan
                                // kelenturan halus sehingga tidak kaku seperti plastik/penggaris
                                touchPoint = Offset(
                                    x = touchPoint.x + (targetWeighted.x - touchPoint.x) * 0.64f,
                                    y = touchPoint.y + (targetWeighted.y - touchPoint.y) * 0.60f
                                )
                                change.consume()
                            }
                        }

                        if (!isDraggingCurl && !isPinching && hypot(totalDx, totalDy) <= touchSlop) {
                            val tapNorm = screenToNormalizedPage(downPos)
                            val tappedStroke = if (tapNorm != null) {
                                HighlightManager.findStrokeAt(currentPage, tapNorm.first, tapNorm.second)
                            } else null
                            if (tappedStroke != null) {
                                onStrokeSelected(tappedStroke)
                            } else {
                                val tappedMarkedVerse = if (latestFullMutashabihat && tapNorm != null) {
                                    PageMutashabihatOverlay.findMarkedVerseAt(currentPage, tapNorm.first, tapNorm.second)
                                } else null
                                if (tappedMarkedVerse != null) {
                                    latestOnMarkedVerseTapped(tappedMarkedVerse)
                                } else {
                                    onSingleTap()
                                }
                            }
                        } else if (isDraggingCurl && curlDirection != 0) {
                            val vx = velocityTracker.calculateVelocity().x
                            val startPt = touchPoint
                            val dir = curlDirection
                            val isMiddleGrab = originCorner.y in (h * 0.20f)..(h * 0.80f)
                            val completeFlip = if (dir == +1) {
                                startPt.x > w * 0.36f || vx > 400f
                            } else {
                                startPt.x < w * 0.64f || vx < -400f
                            }

                            // Target akhir diperluas sedikit melewati tepi luar (w * 2.15f / -w * 1.15f)
                            // agar lipatan, bayangan, dan garis tepi kertas benar-benar meluncur keluar layar
                            // 100% mulus sebelum state halaman berpindah (tidak ada efek "klik"/snap mendadak!)
                            val targetPt = if (completeFlip) {
                                if (dir == +1) {
                                    Offset(w * 2.15f, originCorner.y)
                                } else {
                                    Offset(-w * 1.15f, originCorner.y)
                                }
                            } else {
                                if (dir == +1) {
                                    Offset(0.1f, originCorner.y)
                                } else {
                                    Offset(w - 0.1f, originCorner.y)
                                }
                            }

                            // Busur jatuh gravitasi hanya untuk tarikan pojok (kalau tarikan tengah tetap lurus)
                            val gravityDropArc = if (isMiddleGrab) {
                                0f
                            } else if (completeFlip) {
                                h * 0.055f
                            } else {
                                h * 0.025f
                            }

                            isAnimatingRelease = true
                            scope.launch {
                                animProgress.snapTo(0f)
                                animProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = if (completeFlip) 440 else 320,
                                        easing = CubicBezierEasing(0.22f, 0.94f, 0.32f, 1f)
                                    )
                                ) {
                                    val t = value
                                    val parabolicSag = sin(t * Math.PI.toFloat()) * (1f - t) * gravityDropArc
                                    touchPoint = Offset(
                                        x = startPt.x + (targetPt.x - startPt.x) * t,
                                        y = startPt.y + (targetPt.y - startPt.y) * t + parabolicSag
                                    )
                                }
                                val targetPage = if (completeFlip) {
                                    (currentPage + dir).coerceIn(1, QuranData.TOTAL_PAGES)
                                } else {
                                    currentPage
                                }
                                if (targetPage != currentPage) {
                                    onPageChanged(targetPage)
                                }
                                curlDirection = 0
                                isAnimatingRelease = false
                            }
                        }
                    }
                }
        ) {
            val canvas = drawContext.canvas.nativeCanvas
            val bgCol = if (nightMode) android.graphics.Color.rgb(14, 14, 14) else android.graphics.Color.rgb(251, 248, 239)
            canvas.drawColor(bgCol)
            pagePaint.colorFilter = if (nightMode) InvertAndroidFilter else null

            val combinedCurrStrokes = if (livePreviewStroke != null) {
                currStrokes + livePreviewStroke!!
            } else {
                currStrokes
            }

            // Determine active curl state: either manual finger drag OR slider Book Riffling
            val effectiveDir: Int
            val topPageNum: Int
            val underPageNum: Int
            val topBmp: Bitmap?
            val underBmp: Bitmap?
            val topStrokes: List<HighlightManager.BrushStroke>
            val underStrokes: List<HighlightManager.BrushStroke>
            val ox: Float
            val oy: Float
            val tx: Float
            val ty: Float

            val pFloor = floor(riffleVisualPage).toInt().coerceIn(1, QuranData.TOTAL_PAGES)
            val pCeil = (pFloor + 1).coerceIn(1, QuranData.TOTAL_PAGES)
            val rawFrac = (riffleVisualPage - pFloor).coerceIn(0f, 1f)

            if (curlDirection != 0) {
                effectiveDir = curlDirection
                topPageNum = currentPage
                underPageNum = if (curlDirection == +1) {
                    (currentPage + 1).coerceAtMost(QuranData.TOTAL_PAGES)
                } else {
                    (currentPage - 1).coerceAtLeast(1)
                }
                topBmp = currBitmap
                underBmp = if (curlDirection == +1) nextBitmap else prevBitmap
                topStrokes = combinedCurrStrokes
                underStrokes = if (curlDirection == +1) nextStrokes else prevStrokes
                ox = originCorner.x
                oy = originCorner.y
                tx = touchPoint.x
                ty = touchPoint.y
            } else if (isRiffleActive && (riffleSettleLift > 0.015f || (rawFrac in 0.008f..0.992f && pFloor != pCeil))) {
                effectiveDir = riffleLastDir
                // Progress murni berdasarkan posisi kontinu lembaran (0..1) tanpa dikalikan fluktuasi kecepatan,
                // sehingga ketika slider ditahan atau digeser pelan lipatan kertas 100% stabil dan tidak bergetar!
                val sheetPhase = if (effectiveDir >= 0) rawFrac else (1f - rawFrac)
                val baseProgress = if (rawFrac in 0.008f..0.992f) {
                    sheetPhase
                } else {
                    0.18f * riffleSettleLift
                }
                val weightedProgress = baseProgress.coerceIn(0.01f, 0.96f)
                val archLift = sin(weightedProgress * Math.PI.toFloat()) * h * 0.09f

                if (effectiveDir >= 0) {
                    topPageNum = pFloor
                    underPageNum = pCeil
                    ox = 0f
                    oy = h * 0.88f
                    tx = (w * (0.04f + weightedProgress * 1.48f)).coerceIn(6f, w * 1.85f)
                    ty = (oy - archLift).coerceIn(h * 0.22f, h * 0.96f)
                } else {
                    topPageNum = pCeil
                    underPageNum = pFloor
                    ox = w
                    oy = h * 0.88f
                    tx = (w - w * (0.04f + weightedProgress * 1.48f)).coerceIn(-w * 0.85f, w - 6f)
                    ty = (oy - archLift).coerceIn(h * 0.22f, h * 0.96f)
                }
                topBmp = getCachedBitmap(topPageNum)
                underBmp = getCachedBitmap(underPageNum)
                topStrokes = HighlightManager.getStrokes(topPageNum)
                underStrokes = HighlightManager.getStrokes(underPageNum)
            } else {
                effectiveDir = 0
                topPageNum = currentPage
                underPageNum = currentPage
                topBmp = currBitmap
                underBmp = currBitmap
                topStrokes = combinedCurrStrokes
                underStrokes = combinedCurrStrokes
                ox = 0f
                oy = 0f
                tx = 0f
                ty = 0f
            }

            // Case 1: Idle (no active curl & no active riffling)
            // Baca versi overlay agar Canvas langsung redraw saat span halaman selesai dihitung di IO
            val drawFullMutashabihat = fullMutashabihatMode && mutashabihatOverlayVersion >= 0
            if (effectiveDir == 0) {
                canvas.save()
                if (zoomScale > 1.01f) {
                    canvas.translate(w / 2f + zoomOffset.x, h / 2f + zoomOffset.y)
                    canvas.scale(zoomScale, zoomScale)
                    canvas.translate(-w / 2f, -h / 2f)
                }
                drawPageWithArabicFooter(
                    canvas = canvas,
                    bmp = topBmp,
                    strokes = topStrokes,
                    pageNumber = topPageNum,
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
                    mushafTypeface = mushafTypeface,
                    fullMutashabihatMode = drawFullMutashabihat
                )
                canvas.restore()
                return@Canvas
            }

            // Case 2: Active Interactive Page Curl or Book Riffling
            val dx = tx - ox
            val dy = ty - oy
            val dist = hypot(dx, dy)
            if (dist < 2f) {
                drawPageWithArabicFooter(
                    canvas = canvas,
                    bmp = topBmp,
                    strokes = topStrokes,
                    pageNumber = topPageNum,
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
                    mushafTypeface = mushafTypeface,
                    fullMutashabihatMode = drawFullMutashabihat
                )
                return@Canvas
            }

            val mx = (ox + tx) * 0.5f
            val my = (oy + ty) * 0.5f
            val ux = -dx / dist
            val uy = -dy / dist

            // 1. Draw the TOP page across the full canvas first
            drawPageWithArabicFooter(
                canvas = canvas,
                bmp = topBmp,
                strokes = topStrokes,
                pageNumber = topPageNum,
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
                mushafTypeface = mushafTypeface,
                fullMutashabihatMode = drawFullMutashabihat
            )

            buildHalfPlanePolygon(clipUnderPath, w, h, mx, my, ux, uy)

            // 2. Inside the lifted region, draw the UNDERLYING page + its highlights + cast shadow
            canvas.save()
            canvas.clipPath(clipUnderPath.asAndroidPath())
            canvas.drawColor(bgCol)
            drawPageWithArabicFooter(
                canvas = canvas,
                bmp = underBmp,
                strokes = underStrokes,
                pageNumber = underPageNum,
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
                mushafTypeface = mushafTypeface,
                fullMutashabihatMode = drawFullMutashabihat
            )

            // Alpha bayangan & garis lipatan memudar lembut (fade-out) saat kertas hampir menempel rata
            // di awal atau akhir halaman, sehingga tidak ada efek "klik" / garis hilang mendadak!
            val startFade = ((dist - 2f * density) / (45f * density)).coerceIn(0f, 1f)
            val endEdgeDist = if (effectiveDir >= 0) (w - mx) else mx
            val endFade = (endEdgeDist / (55f * density)).coerceIn(0f, 1f)
            val edgeSoftAlpha = min(startFade, endFade)

            val dropShadowWidth = (dist * 0.28f).coerceIn(18f * density, 75f * density)
            shadowPaint.shader = LinearGradient(
                mx, my,
                mx + ux * dropShadowWidth, my + uy * dropShadowWidth,
                intArrayOf(
                    android.graphics.Color.argb((135 * edgeSoftAlpha).roundToInt(), 0, 0, 0),
                    android.graphics.Color.argb((55 * edgeSoftAlpha).roundToInt(), 0, 0, 0),
                    android.graphics.Color.argb(0, 0, 0, 0)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, shadowPaint)
            canvas.restore()

            // 3. Draw the BACKSIDE of the curled sheet (including faint bleed-through of highlights!)
            buildReflectedFlapPolygon(clipBacksidePath, w, h, mx, my, ux, uy)

            canvas.save()
            canvas.clipPath(clipBacksidePath.asAndroidPath())

            backsidePaperPaint.color = if (nightMode) {
                android.graphics.Color.rgb(34, 35, 38)
            } else {
                android.graphics.Color.rgb(243, 238, 224)
            }
            canvas.drawRect(0f, 0f, w, h, backsidePaperPaint)

            val r00 = 1f - 2f * ux * ux
            val r01 = -2f * ux * uy
            val r10 = -2f * ux * uy
            val r11 = 1f - 2f * uy * uy
            reflectMatrix.reset()
            reflectMatrix.postTranslate(-mx, -my)
            householderMatrix.setValues(
                floatArrayOf(
                    r00, r01, 0f,
                    r10, r11, 0f,
                    0f, 0f, 1f
                )
            )
            reflectMatrix.postConcat(householderMatrix)
            reflectMatrix.postTranslate(mx, my)

            canvas.save()
            canvas.concat(reflectMatrix)
            backsideBitmapPaint.colorFilter = if (nightMode) BacksideNightFilter else BacksideDayFilter
            drawPageWithArabicFooter(
                canvas = canvas,
                bmp = topBmp,
                strokes = topStrokes,
                pageNumber = topPageNum,
                w = w,
                h = h,
                density = density,
                dstRect = dstRect,
                pillRect = pillRect,
                pagePaint = backsideBitmapPaint,
                highlightPaint = highlightPaint,
                pillPaint = footerPillPaint,
                borderPaint = footerBorderPaint,
                mainTextPaint = footerMainTextPaint,
                nightMode = nightMode,
                drawFooter = false
            )
            canvas.restore()

            val flapWidth = (dist * 0.5f).coerceAtLeast(16f * density)
            val rollShadeWidth = min(flapWidth, 95f * density)
            shadowPaint.shader = LinearGradient(
                mx, my,
                mx - ux * rollShadeWidth, my - uy * rollShadeWidth,
                if (nightMode) {
                    intArrayOf(
                        android.graphics.Color.argb((120 * edgeSoftAlpha).roundToInt(), 0, 0, 0),
                        android.graphics.Color.argb((25 * edgeSoftAlpha).roundToInt(), 255, 255, 255),
                        android.graphics.Color.argb(0, 0, 0, 0),
                        android.graphics.Color.argb((95 * edgeSoftAlpha).roundToInt(), 0, 0, 0)
                    )
                } else {
                    intArrayOf(
                        android.graphics.Color.argb((75 * edgeSoftAlpha).roundToInt(), 0, 0, 0),
                        android.graphics.Color.argb((65 * edgeSoftAlpha).roundToInt(), 255, 255, 255),
                        android.graphics.Color.argb(0, 0, 0, 0),
                        android.graphics.Color.argb((55 * edgeSoftAlpha).roundToInt(), 0, 0, 0)
                    )
                },
                floatArrayOf(0f, 0.18f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, shadowPaint)

            creaseLinePaint.color = if (nightMode) {
                android.graphics.Color.argb((90 * edgeSoftAlpha).roundToInt(), 255, 255, 255)
            } else {
                android.graphics.Color.argb((95 * edgeSoftAlpha).roundToInt(), 120, 110, 95)
            }
            canvas.drawPath(clipBacksidePath.asAndroidPath(), creaseLinePaint)
            canvas.restore()

            val tangentX = -uy * (w + h)
            val tangentY = ux * (w + h)
            canvas.drawLine(
                mx - tangentX, my - tangentY,
                mx + tangentX, my + tangentY,
                creaseLinePaint.apply {
                    color = if (nightMode) {
                        android.graphics.Color.argb((110 * edgeSoftAlpha).roundToInt(), 90, 90, 90)
                    } else {
                        android.graphics.Color.argb((120 * edgeSoftAlpha).roundToInt(), 175, 165, 148)
                    }
                }
            )

            // 4. Saat mode Book Riffling aktif, gambar efek tumpukan lembaran kertas yang berkelebat
            // (multi-sheet fanning lines) paralel di sepanjang lipatan agar terasa seperti buku tebal yang di-riffle!
            if (isRiffleActive && riffleSettleLift > 0.08f) {
                val fanCount = 3
                val baseStep = (3.5f + 5.5f * riffleSettleLift) * density
                for (i in 1..fanCount) {
                    val offsetDist = i * baseStep
                    val fmx = mx + ux * offsetDist
                    val fmy = my + uy * offsetDist
                    val alpha = ((1f - i / (fanCount + 1f)) * 125f * riffleSettleLift).roundToInt().coerceIn(0, 140)
                    creaseLinePaint.color = if (nightMode) {
                        android.graphics.Color.argb(alpha, 210, 205, 190)
                    } else {
                        android.graphics.Color.argb(alpha, 130, 115, 92)
                    }
                    canvas.drawLine(
                        fmx - tangentX, fmy - tangentY,
                        fmx + tangentX, fmy + tangentY,
                        creaseLinePaint
                    )
                }
            }
        }
    }
}

/**
 * Menghitung posisi sudut kertas yang sedang ditarik secara manual dengan efek bobot kertas Mushaf (QPP):
 * 1. Tegangan angkat awal (*initial peel tension*): di 0..50% tarikan pertama kertas terasa agak berat
 *    dan padat, lalu mengayun lancar setelah melewati punggung tengah halaman.
 * 2. Jika ditarik dari area tengah halaman ([isMiddleGrab] = true), kertas terlipat mendatar secara lurus
 *    (garis lipatan tegak/sedikit miring halus mengikuti ayunan vertikal jari) tanpa memaksa pojok atas/bawah!
 * 3. Jika ditarik dari pojok atas/bawah ([isMiddleGrab] = false), kertas melengkung diagonal dari pojok tersebut.
 */
private fun computeWeightedManualCurlPoint(
    raw: Offset,
    origin: Offset,
    dir: Int,
    w: Float,
    h: Float,
    isMiddleGrab: Boolean
): Offset {
    if (isMiddleGrab) {
        return if (dir == +1) {
            val rawSpan = (raw.x / w).coerceIn(0.004f, 1.95f)
            val weightedX = if (rawSpan < 1f) {
                w * rawSpan.pow(1.18f)
            } else {
                raw.x
            }
            // Saat menarik dari tengah, izinkan sedikit kemiringan vertikal yang sangat lembut (0.18x)
            // agar lipatan kertas terasa organik namun tetap dominan membalik lurus dari tengah
            val gentleTiltY = origin.y + (raw.y - origin.y) * 0.18f
            Offset(weightedX.coerceIn(4f, w * 2.0f), gentleTiltY.coerceIn(h * 0.1f, h * 0.9f))
        } else {
            val rawSpan = ((w - raw.x) / w).coerceIn(0.004f, 1.95f)
            val weightedX = if (rawSpan < 1f) {
                w - w * rawSpan.pow(1.18f)
            } else {
                raw.x
            }
            val gentleTiltY = origin.y + (raw.y - origin.y) * 0.18f
            Offset(weightedX.coerceIn(-w * 1.0f, w - 4f), gentleTiltY.coerceIn(h * 0.1f, h * 0.9f))
        }
    }

    return if (dir == +1) {
        val rawSpan = (raw.x / w).coerceIn(0.004f, 1.85f)
        val weightedX = if (rawSpan < 1f) {
            w * rawSpan.pow(1.22f)
        } else {
            raw.x
        }
        val progress = (weightedX / w).coerceIn(0f, 1f)
        val gravitySag = sin(progress * Math.PI.toFloat()) * h * 0.036f
        val dampedY = origin.y + (raw.y - origin.y) * 0.86f + gravitySag
        constrainCurlPoint(
            touch = Offset(weightedX.coerceAtLeast(4f), dampedY),
            origin = origin,
            spineX = w,
            h = h
        )
    } else {
        val rawSpan = ((w - raw.x) / w).coerceIn(0.004f, 1.85f)
        val weightedX = if (rawSpan < 1f) {
            w - w * rawSpan.pow(1.22f)
        } else {
            raw.x
        }
        val progress = ((w - weightedX) / w).coerceIn(0f, 1f)
        val gravitySag = sin(progress * Math.PI.toFloat()) * h * 0.036f
        val dampedY = origin.y + (raw.y - origin.y) * 0.86f + gravitySag
        constrainCurlPoint(
            touch = Offset(weightedX.coerceAtMost(w - 4f), dampedY),
            origin = origin,
            spineX = 0f,
            h = h
        )
    }
}

private fun constrainCurlPoint(
    touch: Offset,
    origin: Offset,
    spineX: Float,
    h: Float
): Offset {
    var tx = touch.x
    var ty = touch.y

    val anchorY = if (origin.y <= h * 0.5f) 0f else h
    val spineAnchor = Offset(spineX, anchorY)
    val maxRadius = abs(spineX - origin.x).coerceAtLeast(1f)
    val dx = tx - spineAnchor.x
    val dy = ty - spineAnchor.y
    val dist = hypot(dx, dy)
    if (dist > maxRadius) {
        val ratio = maxRadius / dist
        tx = spineAnchor.x + dx * ratio
        ty = spineAnchor.y + dy * ratio
    }

    val oppAnchorY = if (anchorY == 0f) h else 0f
    val oppSpineAnchor = Offset(spineX, oppAnchorY)
    val maxDiagRadius = hypot(spineX - origin.x, oppAnchorY - origin.y).coerceAtLeast(1f)
    val odx = tx - oppSpineAnchor.x
    val ody = ty - oppSpineAnchor.y
    val odist = hypot(odx, ody)
    if (odist > maxDiagRadius) {
        val ratio = maxDiagRadius / odist
        tx = oppSpineAnchor.x + odx * ratio
        ty = oppSpineAnchor.y + ody * ratio
    }
    return Offset(tx, ty)
}

private fun buildHalfPlanePolygon(
    outPath: Path,
    w: Float,
    h: Float,
    mx: Float,
    my: Float,
    ux: Float,
    uy: Float
) {
    val rect = listOf(
        Offset(0f, 0f),
        Offset(w, 0f),
        Offset(w, h),
        Offset(0f, h)
    )
    val clipped = clipPolygonHalfPlane(rect, mx, my, ux, uy)
    outPath.reset()
    if (clipped.isNotEmpty()) {
        outPath.moveTo(clipped[0].x, clipped[0].y)
        for (i in 1 until clipped.size) {
            outPath.lineTo(clipped[i].x, clipped[i].y)
        }
        outPath.close()
    }
}

private fun buildReflectedFlapPolygon(
    outPath: Path,
    w: Float,
    h: Float,
    mx: Float,
    my: Float,
    ux: Float,
    uy: Float
) {
    val rect = listOf(
        Offset(0f, 0f),
        Offset(w, 0f),
        Offset(w, h),
        Offset(0f, h)
    )
    val lifted = clipPolygonHalfPlane(rect, mx, my, ux, uy)
    outPath.reset()
    if (lifted.isNotEmpty()) {
        val first = reflectPoint(lifted[0], mx, my, ux, uy)
        outPath.moveTo(first.x, first.y)
        for (i in 1 until lifted.size) {
            val pt = reflectPoint(lifted[i], mx, my, ux, uy)
            outPath.lineTo(pt.x, pt.y)
        }
        outPath.close()
    }
}

private fun reflectPoint(p: Offset, mx: Float, my: Float, ux: Float, uy: Float): Offset {
    val d = (p.x - mx) * ux + (p.y - my) * uy
    return Offset(p.x - 2f * d * ux, p.y - 2f * d * uy)
}

private fun clipPolygonHalfPlane(
    poly: List<Offset>,
    mx: Float,
    my: Float,
    ux: Float,
    uy: Float
): List<Offset> {
    if (poly.isEmpty()) return emptyList()
    val result = ArrayList<Offset>(8)
    var prev = poly.last()
    var prevDist = (prev.x - mx) * ux + (prev.y - my) * uy

    for (curr in poly) {
        val currDist = (curr.x - mx) * ux + (curr.y - my) * uy
        if (currDist >= 0f) {
            if (prevDist < 0f) {
                val t = prevDist / (prevDist - currDist)
                result.add(
                    Offset(
                        prev.x + (curr.x - prev.x) * t,
                        prev.y + (curr.y - prev.y) * t
                    )
                )
            }
            result.add(curr)
        } else if (prevDist >= 0f) {
            val t = prevDist / (prevDist - currDist)
            result.add(
                Offset(
                    prev.x + (curr.x - prev.x) * t,
                    prev.y + (curr.y - prev.y) * t
                )
            )
        }
        prev = curr
        prevDist = currDist
    }
    return result
}

/**
 * Menggambar kaligrafi Arab ala mushaf cetak fisik tepat di atas tepi mushaf:
 * - Pojok kanan atas mepet mushaf: nama Juz (`الجزء الأول`, dst.)
 * - Pojok kiri atas mepet mushaf: nama Surat (`سورة الفاتحة`, dst.)
 */
internal fun drawMushafTopCalligraphyHeader(
    canvas: android.graphics.Canvas,
    pageNumber: Int,
    pageDstRect: Rect,
    density: Float,
    statusBarTopPx: Float,
    mushafTypeface: Typeface?,
    textPaint: Paint,
    nightMode: Boolean
) {
    if (pageDstRect.width() <= 0 || pageDstRect.height() <= 0) return

    val juz = QuranData.juzForPage(pageNumber)
    val surah = QuranData.surahForPage(pageNumber)
    val juzTitle = QuranData.arabicJuzTitle(juz)
    val surahTitle = QuranData.arabicSurahTitle(surah.number)

    val prevTypeface = textPaint.typeface
    val prevAlign = textPaint.textAlign
    val prevSize = textPaint.textSize
    val prevColor = textPaint.color

    textPaint.typeface = mushafTypeface ?: Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    textPaint.textSize = 18f * density
    textPaint.color = if (nightMode) {
        android.graphics.Color.rgb(225, 218, 198)
    } else {
        android.graphics.Color.rgb(62, 49, 32)
    }

    val gapTop = statusBarTopPx
    val gapBottom = pageDstRect.top.toFloat()
    val minCenterY = gapTop + 14f * density
    val maxCenterY = (gapBottom - 12f * density).coerceAtLeast(minCenterY)
    val centerY = ((gapTop + gapBottom) * 0.5f).coerceIn(minCenterY, maxCenterY)
    val fm = textPaint.fontMetrics
    val baselineY = centerY - (fm.ascent + fm.descent) * 0.5f
    val sideInset = 12f * density

    // Pojok kanan atas -> Juz (di tengah antara status bar & baris pertama mushaf)
    textPaint.textAlign = Paint.Align.RIGHT
    canvas.drawText(juzTitle, pageDstRect.right - sideInset, baselineY, textPaint)

    // Pojok kiri atas -> Surat (di tengah antara status bar & baris pertama mushaf)
    textPaint.textAlign = Paint.Align.LEFT
    canvas.drawText(surahTitle, pageDstRect.left + sideInset, baselineY, textPaint)

    textPaint.typeface = prevTypeface
    textPaint.textAlign = prevAlign
    textPaint.textSize = prevSize
    textPaint.color = prevColor
}

internal fun drawPageWithArabicFooter(
    canvas: android.graphics.Canvas,
    bmp: Bitmap?,
    strokes: List<HighlightManager.BrushStroke>,
    pageNumber: Int,
    w: Float,
    h: Float,
    density: Float,
    dstRect: Rect,
    pillRect: RectF,
    pagePaint: Paint,
    highlightPaint: Paint,
    pillPaint: Paint,
    borderPaint: Paint,
    mainTextPaint: Paint,
    nightMode: Boolean,
    drawFooter: Boolean,
    statusBarTopPx: Float = 0f,
    navBarBottomPx: Float = 0f,
    mushafTypeface: Typeface? = null,
    fullMutashabihatMode: Boolean = false
) {
    // Indikator Halaman Kanan (Ganjil) vs Halaman Kiri (Genap) ala Mushaf Cetak & Aplikasi Quran Resmi:
    // - Halaman Ganjil (1, 3, 5...): Halaman Kanan -> Tumpukan 3 halaman di tepi KANAN luar, bayangan jilidan di KIRI dalam
    // - Halaman Genap (2, 4, 6...): Halaman Kiri -> Tumpukan 3 halaman di tepi KIRI luar, bayangan jilidan di KANAN dalam
    val isRightPage = (pageNumber % 2 == 1)
    val stackTotalWidth = 10f * density
    val availW = (w - stackTotalWidth).coerceAtLeast(1f)
    val pageAreaLeft = if (isRightPage) 0f else stackTotalWidth

    if (drawFooter) {
        drawMushafBookEdgesAndSpine(
            canvas = canvas,
            isRightPage = isRightPage,
            w = w,
            h = h,
            density = density,
            stackTotalWidth = stackTotalWidth,
            fillPaint = pillPaint,
            linePaint = borderPaint,
            nightMode = nightMode
        )
    }

    if (bmp != null) {
        val bw = bmp.width.toFloat().coerceAtLeast(1f)
        val bh = bmp.height.toFloat().coerceAtLeast(1f)
        val scale = min(availW / bw, h / bh)
        val dw = (bw * scale).roundToInt()
        val dh = (bh * scale).roundToInt()
        val left = (pageAreaLeft + (availW - dw) * 0.5f).roundToInt()
        val top = ((h - dh) * 0.5f).roundToInt()
        dstRect.set(left, top, left + dw, top + dh)
        canvas.drawBitmap(bmp, null, dstRect, pagePaint)

        // Penanda lembut Mode Full Mutasyabihat (di bawah stabilo pengguna agar tidak pernah menimpa stabilo)
        if (fullMutashabihatMode) {
            val spans = PageMutashabihatOverlay.getCachedSpans(pageNumber)
            if (!spans.isNullOrEmpty()) {
                PageMutashabihatOverlay.drawMarkers(
                    canvas = canvas,
                    spans = spans,
                    pageDstRect = dstRect,
                    paint = highlightPaint,
                    density = density,
                    nightMode = nightMode
                )
            }
        }

        // Gambar seluruh coretan Stabilo Kuas Organik di atas halaman mushaf
        if (strokes.isNotEmpty()) {
            HighlightManager.drawPageHighlights(
                canvas = canvas,
                strokes = strokes,
                pageDstRect = dstRect,
                paint = highlightPaint,
                nightMode = nightMode
            )
        }

        // Kaligrafi Juz (kanan atas) & Surat (kiri atas) mepet bingkai atas mushaf
        if (drawFooter) {
            drawMushafTopCalligraphyHeader(
                canvas = canvas,
                pageNumber = pageNumber,
                pageDstRect = dstRect,
                density = density,
                statusBarTopPx = statusBarTopPx,
                mushafTypeface = mushafTypeface,
                textPaint = mainTextPaint,
                nightMode = nightMode
            )
        }
    } else if (drawFooter) {
        // Jika halaman sedang dirender/diunduh (misal pertama kali membuka halaman V2 1421H),
        // tampilkan keterangan halus di tengah layar agar tidak terlihat kosong
        mainTextPaint.textSize = 14f * density
        mainTextPaint.color = if (nightMode) {
            android.graphics.Color.rgb(190, 195, 200)
        } else {
            android.graphics.Color.rgb(90, 85, 75)
        }
        canvas.drawText("Menyiapkan halaman $pageNumber…", pageAreaLeft + availW * 0.5f, h * 0.48f, mainTextPaint)
    }

    if (drawFooter) {
        drawMushafFooterCapsule(
            canvas = canvas,
            pageNumber = pageNumber,
            pageBottomPx = if (bmp != null) dstRect.bottom.toFloat() else (h * 0.84f),
            centerX = pageAreaLeft + availW * 0.5f,
            h = h,
            density = density,
            navBarBottomPx = navBarBottomPx,
            pillRect = pillRect,
            pillPaint = pillPaint,
            borderPaint = borderPaint,
            mainTextPaint = mainTextPaint,
            nightMode = nightMode
        )
    }
}

/**
 * Menggambar kapsul nomor halaman + Juz + يمين/يسار di tengah-tengah antara baris terakhir mushaf
 * dan batas bawah aman layar (di atas navigation bar), sehingga mudah dibaca dan tidak tertutup
 * kapsul kuas stabilo.
 */
internal fun drawMushafFooterCapsule(
    canvas: android.graphics.Canvas,
    pageNumber: Int,
    pageBottomPx: Float,
    centerX: Float,
    h: Float,
    density: Float,
    navBarBottomPx: Float,
    pillRect: RectF,
    pillPaint: Paint,
    borderPaint: Paint,
    mainTextPaint: Paint,
    nightMode: Boolean
) {
    val isRightPage = (pageNumber % 2 == 1)
    val (juz, pageInJuz) = pageInJuzTwenty(pageNumber)
    val maxInJuz = juzPageBounds(juz).maxPageInJuz
    val totalArabic = pageNumber.toArabicDigits()
    val juzPageArabic = pageInJuz.toArabicDigits()
    val juzMaxArabic = maxInJuz.toArabicDigits()
    val juzNumArabic = juz.toArabicDigits()
    val sideLabel = if (isRightPage) "يمين" else "يسار"

    val labelText = "$totalArabic   •   جُزْء $juzNumArabic  ( $juzPageArabic / $juzMaxArabic )   •   $sideLabel"

    mainTextPaint.textSize = 13f * density
    mainTextPaint.color = if (nightMode) {
        android.graphics.Color.rgb(230, 225, 210)
    } else {
        android.graphics.Color.rgb(45, 38, 28)
    }

    val textWidth = mainTextPaint.measureText(labelText)
    val padH = 13f * density
    val pillW = textWidth + padH * 2f
    val pillH = 22f * density

    val safeBottom = h - navBarBottomPx
    val minCenterY = pageBottomPx + pillH * 0.5f + 6f * density
    val maxCenterY = (safeBottom - pillH * 0.5f - 10f * density).coerceAtLeast(minCenterY)
    val centerY = ((pageBottomPx + safeBottom) * 0.5f).coerceIn(minCenterY, maxCenterY)
    val topY = centerY - pillH * 0.5f
    val bottomY = centerY + pillH * 0.5f

    pillRect.set(centerX - pillW * 0.5f, topY, centerX + pillW * 0.5f, bottomY)

    pillPaint.shader = null
    pillPaint.color = if (nightMode) {
        android.graphics.Color.argb(215, 28, 28, 30)
    } else {
        android.graphics.Color.argb(230, 244, 238, 223)
    }
    borderPaint.color = if (nightMode) {
        android.graphics.Color.argb(110, 190, 175, 140)
    } else {
        android.graphics.Color.argb(140, 175, 158, 125)
    }

    val radius = pillH * 0.5f
    canvas.drawRoundRect(pillRect, radius, radius, pillPaint)
    canvas.drawRoundRect(pillRect, radius, radius, borderPaint)

    val fm = mainTextPaint.fontMetrics
    val textBaseline = pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f
    canvas.drawText(labelText, centerX, textBaseline, mainTextPaint)
}

/**
 * Menggambar:
 * 1. Tumpukan 3 lembar halaman (*3-Page Stack Edge*) di pinggir luar halaman:
 *    - Di tepi KANAN untuk Halaman Ganjil (Halaman Kanan / [isRightPage] = true)
 *    - Di tepi KIRI untuk Halaman Genap (Halaman Kiri / [isRightPage] = false)
 * 2. Bayangan halus lekukan jilidan tengah buku (*Inner Spine / Gutter Shadow*) di sisi sebaliknya.
 */
internal fun drawMushafBookEdgesAndSpine(
    canvas: android.graphics.Canvas,
    isRightPage: Boolean,
    w: Float,
    h: Float,
    density: Float,
    stackTotalWidth: Float,
    fillPaint: Paint,
    linePaint: Paint,
    nightMode: Boolean
) {
    val stepW = stackTotalWidth / 3f
    val savedStrokeWidth = linePaint.strokeWidth
    linePaint.strokeWidth = (1.1f * density).coerceAtLeast(1f)

    // Warna 3 lapis tumpukan kertas (dari terdalam ke terluar semakin sedikit lebih teduh)
    val sheetBgColors = if (nightMode) {
        intArrayOf(
            android.graphics.Color.rgb(24, 24, 26),
            android.graphics.Color.rgb(31, 31, 34),
            android.graphics.Color.rgb(38, 38, 42)
        )
    } else {
        intArrayOf(
            android.graphics.Color.rgb(244, 239, 225),
            android.graphics.Color.rgb(236, 230, 214),
            android.graphics.Color.rgb(227, 220, 202)
        )
    }
    val creaseLineColor = if (nightMode) {
        android.graphics.Color.argb(150, 85, 82, 74)
    } else {
        android.graphics.Color.argb(175, 172, 158, 132)
    }

    fillPaint.shader = null
    linePaint.color = creaseLineColor

    if (isRightPage) {
        // Halaman Kanan (Ganjil): Tumpukan 3 lembar di tepi KANAN (w - stackTotalWidth .. w)
        val baseX = w - stackTotalWidth
        for (i in 0 until 3) {
            val l = baseX + i * stepW
            val r = l + stepW
            val insetY = (i + 1) * 3.5f * density
            fillPaint.color = sheetBgColors[i]
            canvas.drawRect(l, insetY, r, h - insetY, fillPaint)
            canvas.drawLine(l, insetY, l, h - insetY, linePaint)
            // Garis lipatan sudut atas & bawah tiap lembar tumpukan
            canvas.drawLine(l, insetY, r, insetY + 1.5f * density, linePaint)
            canvas.drawLine(l, h - insetY, r, h - insetY - 1.5f * density, linePaint)
        }

        // Bayangan jilidan tengah buku (Spine Shadow) di tepi KIRI (0 .. spineW)
        val spineW = 18f * density
        fillPaint.shader = LinearGradient(
            0f, 0f, spineW, 0f,
            if (nightMode) {
                intArrayOf(
                    android.graphics.Color.argb(135, 0, 0, 0),
                    android.graphics.Color.argb(45, 0, 0, 0),
                    android.graphics.Color.argb(0, 0, 0, 0)
                )
            } else {
                intArrayOf(
                    android.graphics.Color.argb(68, 95, 82, 60),
                    android.graphics.Color.argb(24, 95, 82, 60),
                    android.graphics.Color.argb(0, 95, 82, 60)
                )
            },
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, spineW, h, fillPaint)
        fillPaint.shader = null
    } else {
        // Halaman Kiri (Genap): Tumpukan 3 lembar di tepi KIRI (0 .. stackTotalWidth)
        for (i in 0 until 3) {
            // i = 0 paling dekat halaman utama, i = 2 paling luar kiri
            val r = stackTotalWidth - i * stepW
            val l = r - stepW
            val insetY = (i + 1) * 3.5f * density
            fillPaint.color = sheetBgColors[i]
            canvas.drawRect(l, insetY, r, h - insetY, fillPaint)
            canvas.drawLine(r, insetY, r, h - insetY, linePaint)
            canvas.drawLine(r, insetY, l, insetY + 1.5f * density, linePaint)
            canvas.drawLine(r, h - insetY, l, h - insetY - 1.5f * density, linePaint)
        }

        // Bayangan jilidan tengah buku (Spine Shadow) di tepi KANAN (w - spineW .. w)
        val spineW = 18f * density
        fillPaint.shader = LinearGradient(
            w, 0f, w - spineW, 0f,
            if (nightMode) {
                intArrayOf(
                    android.graphics.Color.argb(135, 0, 0, 0),
                    android.graphics.Color.argb(45, 0, 0, 0),
                    android.graphics.Color.argb(0, 0, 0, 0)
                )
            } else {
                intArrayOf(
                    android.graphics.Color.argb(68, 95, 82, 60),
                    android.graphics.Color.argb(24, 95, 82, 60),
                    android.graphics.Color.argb(0, 95, 82, 60)
                )
            },
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(w - spineW, 0f, w, h, fillPaint)
        fillPaint.shader = null
    }

    linePaint.strokeWidth = savedStrokeWidth
}
