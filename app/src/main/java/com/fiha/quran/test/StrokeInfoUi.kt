package com.fiha.quran.test

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Font khusus Al-Qur'an Rasm Uthmani (Amiri Quran) yang dibundel di dalam APK agar tidak ikut font bawaan HP. */
val MushafArabicFontFamily = FontFamily(Font(R.font.mushaf_arabic))

private const val INITIAL_VISIBLE_CARDS = 5

private sealed interface InfoState {
    data object Checking : InfoState
    data class NeedText(val have: Int) : InfoState
    data class Downloading(val done: Int, val total: Int) : InfoState
    data object Analyzing : InfoState
    data class Ready(val result: MutashabihatEngine.Result) : InfoState
    data class Failed(val message: String) : InfoState
}

private fun surahName(n: Int): String =
    QuranData.SURAHS.getOrNull(n - 1)?.name ?: "Surat $n"

private fun verseLabel(key: String): String {
    val parts = key.split(":")
    val s = parts.getOrNull(0)?.toIntOrNull() ?: return key
    return "QS. ${surahName(s)} ($key)"
}

/**
 * Menyimpan catatan hafalan pribadi per coretan stabilo di `/sdcard/FihaQuranTest/notes/stroke_<id>.txt`.
 */
object StrokeNoteStore {
    private val notesDir: File
        get() = File(Storage.root, "notes")

    private fun noteFile(strokeId: Long): File =
        File(notesDir, "stroke_$strokeId.txt")

    fun loadNote(strokeId: Long): String {
        val f = noteFile(strokeId)
        return if (f.exists()) runCatching { f.readText() }.getOrDefault("") else ""
    }

    fun saveNote(strokeId: Long, text: String) {
        runCatching {
            if (!notesDir.exists()) notesDir.mkdirs()
            val f = noteFile(strokeId)
            if (text.isBlank()) {
                if (f.exists()) f.delete()
            } else {
                f.writeText(text)
            }
        }
    }
}

/**
 * Popup "Ayat Mirip (Mutasyabihat)":
 * - Dapat dibuka dari coretan stabilo ([stroke]) maupun langsung dari ketukan ayat pada
 *   Mode Full Mutasyabihat ([verseKey]).
 * - Menampilkan pasangan ayat mutasyabihat yang tercatat di 9 kitab rujukan & Rujukan Huffaz
 *   dengan satu warna aksen, latar netral mengikuti tema terang/gelap, dan font Arab bundel aplikasi.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StrokeInfoSheet(
    page: Int,
    stroke: HighlightManager.BrushStroke? = null,
    verseKey: String? = null,
    prefs: Prefs,
    onOpenPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<InfoState>(InfoState.Checking) }
    var retry by remember { mutableIntStateOf(0) }

    val triggerKey: Any = stroke?.id ?: verseKey ?: page
    LaunchedEffect(triggerKey, retry) {
        val ready = withContext(Dispatchers.IO) { QuranTextRepository.isComplete() }
        if (!ready) {
            state = InfoState.NeedText(withContext(Dispatchers.IO) { QuranTextRepository.availableCount() })
            return@LaunchedEffect
        }
        state = InfoState.Analyzing
        var err: String? = null
        val result = try {
            withContext(Dispatchers.Default) {
                when {
                    stroke != null -> MutashabihatEngine.analyze(page, stroke, context)
                    verseKey != null -> MutashabihatEngine.analyzeVerse(verseKey, context)
                    else -> null
                }
            }
        } catch (e: Throwable) {
            err = e.message ?: e.javaClass.simpleName
            null
        }
        state = if (result != null) {
            InfoState.Ready(result)
        } else {
            InfoState.Failed(
                err ?: "Coretan tidak bisa dipetakan ke ayat. Coba sapu tepat di atas baris teks ayat."
            )
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = QuranColors.SurfacePrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Ayat Mirip (Mutasyabihat)",
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = QuranColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))

            when (val s = state) {
                InfoState.Checking, InfoState.Analyzing -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = QuranColors.PrimaryAccent
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Memuat rujukan mutasyabihat…", fontSize = 14.sp, color = QuranColors.TextSecondary)
                    }
                }

                is InfoState.NeedText -> {
                    Text(
                        text = "Untuk mendeteksi kalimat ayat dan menampilkan pasangan mutasyabihatnya secara offline, " +
                            "unduh data teks 604 halaman sekali saja (~2 MB) ke:\n${QuranTextRepository.textDir.absolutePath}\n\n" +
                            "Tersedia: ${s.have} / ${QuranData.TOTAL_PAGES} halaman.",
                        fontSize = 14.sp,
                        color = QuranColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                state = InfoState.Downloading(0, QuranData.TOTAL_PAGES)
                                val failed = QuranTextRepository.downloadAll { d, t ->
                                    state = InfoState.Downloading(d, t)
                                }
                                MutashabihatEngine.invalidate()
                                PageMutashabihatOverlay.invalidate()
                                if (failed > 0) {
                                    state = InfoState.Failed(
                                        "$failed halaman gagal diunduh. Periksa koneksi internet lalu tekan Coba Lagi."
                                    )
                                } else {
                                    retry++
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Unduh Data Teks Al-Qur'an (Sekali Saja)")
                    }
                }

                is InfoState.Downloading -> {
                    Text(
                        text = "Mengunduh data teks: ${s.done} / ${s.total} halaman",
                        fontSize = 14.sp,
                        color = QuranColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { if (s.total > 0) (s.done.toFloat() / s.total).coerceIn(0f, 1f) else 0f },
                        modifier = Modifier.fillMaxWidth(),
                        color = QuranColors.PrimaryAccent
                    )
                }

                is InfoState.Failed -> {
                    Text(text = s.message, fontSize = 14.sp, color = Color(0xFFD32F2F))
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { retry++ },
                        colors = ButtonDefaults.buttonColors(containerColor = QuranColors.PrimaryAccent),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Coba Lagi")
                    }
                }

                is InfoState.Ready -> ReadyContent(
                    strokeId = stroke?.id,
                    result = s.result,
                    onOpenPage = onOpenPage
                )
            }
        }
    }
}

@Composable
private fun ReadyContent(
    strokeId: Long?,
    result: MutashabihatEngine.Result,
    onOpenPage: (Int) -> Unit
) {
    var showAllMatches by remember(result.queryKeys) { mutableStateOf(false) }

    Text(
        text = if (strokeId != null) "Kalimat Ayat yang Distabilo" else "Ayat yang Dipilih",
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        color = QuranColors.TextSecondary
    )
    val lineSuffix = if (result.lines.isNotEmpty()) "  •  Baris ${result.lines.joinToString(", ")}" else ""
    Text(
        text = result.queryKeys.joinToString(", ") { verseLabel(it) } + lineSuffix,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = QuranColors.PrimaryAccent,
        modifier = Modifier.padding(top = 2.dp)
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Text(
            text = result.queryWords.joinToString(" "),
            fontFamily = MushafArabicFontFamily,
            fontSize = 22.sp,
            lineHeight = 42.sp,
            color = QuranColors.TextPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .background(QuranColors.CardSubtle, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }

    if (strokeId != null && result.usedWholeVerse) {
        Text(
            text = "Coretan pendek, menampilkan seluruh ayat yang tersentuh.",
            fontSize = 11.5.sp,
            color = QuranColors.TextSecondary,
            modifier = Modifier.padding(top = 6.dp)
        )
    }

    if (strokeId != null) {
        var personalNote by remember(strokeId) { mutableStateOf(StrokeNoteStore.loadNote(strokeId)) }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = personalNote,
            onValueChange = {
                personalNote = it
                StrokeNoteStore.saveNote(strokeId, it)
            },
            label = { Text("Catatan Hafalan Pribadi (Opsional)", fontSize = 12.sp) },
            placeholder = { Text("Tulis pengingat/catatan untuk ayat ini…", fontSize = 12.sp) },
            modifier = Modifier.fillMaxWidth()
        )
    }

    Spacer(modifier = Modifier.height(14.dp))
    HorizontalDivider(thickness = 0.5.dp, color = QuranColors.DividerColor)
    Spacer(modifier = Modifier.height(12.dp))

    Text(
        text = "Pasangan Mutasyabihat (${result.matches.size})",
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = QuranColors.TextPrimary
    )

    if (result.matches.isEmpty()) {
        Text(
            text = "Tidak ada pasangan mutasyabihat yang tercatat untuk ayat ini.",
            fontSize = 14.sp,
            color = QuranColors.TextSecondary,
            modifier = Modifier.padding(top = 8.dp)
        )
    } else {
        Text(
            text = "Ketuk teks ayat untuk langsung membuka halamannya di mushaf.",
            fontSize = 11.5.sp,
            color = QuranColors.TextSecondary,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
        )

        val visibleMatches = if (showAllMatches) {
            result.matches
        } else {
            result.matches.take(INITIAL_VISIBLE_CARDS)
        }

        visibleMatches.forEach { match ->
            MatchCard(
                match = match,
                onOpenPage = onOpenPage
            )
        }

        if (!showAllMatches && result.matches.size > INITIAL_VISIBLE_CARDS) {
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = { showAllMatches = true },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, QuranColors.PrimaryAccent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Tampilkan semua (${result.matches.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = QuranColors.PrimaryAccent
                )
            }
        }
    }
}

private data class GroupedBookSource(
    val assetFile: String,
    val bookAr: String,
    val authorAr: String,
    val isBaitManzuma: Boolean,
    val pagesLabel: String,
    val explanationAr: String
)

private fun groupBookSources(refs: List<MutashabihatEngine.BookReference>): List<GroupedBookSource> {
    if (refs.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<MutashabihatEngine.BookReference>>()
    for (r in refs) {
        val key = r.assetFile.ifBlank { r.bookId.ifBlank { r.bookAr } }
        grouped.getOrPut(key) { ArrayList() }.add(r)
    }
    return grouped.values.map { list ->
        val first = list.first()
        val pages = list.map { it.page }.filter { it > 0 }.distinct()
        val pagesLabel = if (pages.isEmpty()) "" else "hlm. ${pages.joinToString(", ")}"
        val combinedExp = list.map { it.explanationAr.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n\n")
        GroupedBookSource(
            assetFile = first.assetFile,
            bookAr = first.bookAr,
            authorAr = first.authorAr,
            isBaitManzuma = list.any { it.isBaitManzuma },
            pagesLabel = pagesLabel,
            explanationAr = combinedExp
        )
    }
}

/**
 * Baris judul sumber dua kolom (tanpa mencampur Arab & Latin dalam satu Text):
 * - Sisi kiri (LTR): "hlm. X", penanda "bait manzuma" (khusus Hidayatul Murtab), dan "Baca selengkapnya"/"Tutup".
 * - Sisi kanan (RTL): nama kitab + penulis Arab dengan [MushafArabicFontFamily], maks. 2 baris, rata kanan.
 */
@Composable
private fun BookSourceHeaderRow(
    src: GroupedBookSource,
    actionLabel: String?,
    isExpanded: Boolean,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Sisi kiri (LTR): metadata Latin bertumpuk rapi
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier.padding(top = 2.dp)
        ) {
            if (src.pagesLabel.isNotBlank()) {
                Text(
                    text = src.pagesLabel,
                    fontFamily = FontFamily.Default,
                    fontSize = 11.sp,
                    color = QuranColors.TextSecondary
                )
            }
            if (src.isBaitManzuma) {
                Text(
                    text = "bait manzuma",
                    fontFamily = FontFamily.Default,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent
                )
            }
            if (actionLabel != null) {
                Text(
                    text = actionLabel,
                    fontFamily = FontFamily.Default,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        // Sisi kanan (RTL): murni judul kitab + penulis Arab dengan font mushaf bundel
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Text(
                text = buildString {
                    append(src.bookAr)
                    if (src.authorAr.isNotBlank()) {
                        append(" — ")
                        append(src.authorAr)
                    }
                },
                fontFamily = MushafArabicFontFamily,
                fontSize = 14.5.sp,
                lineHeight = 24.sp,
                color = if (isExpanded) QuranColors.TextPrimary else QuranColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MatchCard(
    match: MutashabihatEngine.Match,
    onOpenPage: (Int) -> Unit
) {
    var firstExpanded by remember(match.verse.key) { mutableStateOf(false) }
    var firstHasOverflow by remember(match.verse.key) { mutableStateOf(false) }
    var expandedOtherIndices by remember(match.verse.key) { mutableStateOf(emptySet<Int>()) }

    val accent = QuranColors.PrimaryAccent
    val matchedWordColor = if (QuranColors.isDark) Color(0xFF81C784) else accent

    // Sorotan kata yang sama HANYA mengubah warna teks (tanpa kotak latar dan tanpa ubah fontWeight)
    // agar teks Arab mengalir natural dengan font mushaf, spasi seragam, dan tidak bergeser vertikal.
    val annotatedVerse = buildAnnotatedString {
        match.words.forEachIndexed { i, w ->
            if (i > 0) append(" ")
            withStyle(
                SpanStyle(
                    color = if (w.matched) matchedWordColor else QuranColors.TextPrimary
                )
            ) {
                append(w.text)
            }
        }
    }

    val groupedSources = remember(match.verse.key, match.bookReferences) {
        groupBookSources(match.bookReferences)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .background(QuranColors.CardSubtle, RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        // 1. Baris atas + Teks ayat pasangan (paling menonjol, ketuk untuk buka halaman)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenPage(match.verse.page) }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = verseLabel(match.verse.key),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
                Text(
                    text = "Hal. ${match.verse.page}",
                    fontSize = 11.5.sp,
                    color = QuranColors.TextSecondary
                )
            }
            if (match.isCuratedHuffaz) {
                Text(
                    text = if (groupedSources.isNotEmpty()) {
                        "Juga di Rujukan Huffaz"
                    } else {
                        "Rujukan Huffaz"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = annotatedVerse,
                    fontFamily = MushafArabicFontFamily,
                    fontSize = 23.sp,
                    lineHeight = 44.sp,
                    color = QuranColors.TextPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                )
            }
        }

        // 2. Sumber utama terbuka (pratinjau maks. 4 baris) + 3. Daftar sumber berikutnya dipisah garis tipis
        if (groupedSources.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 0.5.dp, color = QuranColors.DividerColor)
            Spacer(modifier = Modifier.height(10.dp))

            val firstSrc = groupedSources.first()
            Column(modifier = Modifier.fillMaxWidth()) {
                BookSourceHeaderRow(
                    src = firstSrc,
                    actionLabel = null,
                    isExpanded = true,
                    accent = accent
                )
                if (firstSrc.explanationAr.isNotBlank()) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = firstSrc.explanationAr,
                            fontFamily = MushafArabicFontFamily,
                            fontSize = 16.sp,
                            lineHeight = 29.sp,
                            color = QuranColors.TextPrimary,
                            maxLines = if (firstExpanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { layoutResult ->
                                if (!firstExpanded) {
                                    firstHasOverflow = layoutResult.hasVisualOverflow
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        )
                    }
                    if (firstHasOverflow || firstExpanded) {
                        Text(
                            text = if (firstExpanded) "Tutup" else "Baca selengkapnya",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = accent,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clickable { firstExpanded = !firstExpanded }
                        )
                    }
                }
            }

            groupedSources.drop(1).forEachIndexed { idx, src ->
                val isOpen = idx in expandedOtherIndices
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(thickness = 0.5.dp, color = QuranColors.DividerColor)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedOtherIndices = if (isOpen) {
                                expandedOtherIndices - idx
                            } else {
                                expandedOtherIndices + idx
                            }
                        }
                        .padding(top = 8.dp, bottom = 2.dp)
                ) {
                    BookSourceHeaderRow(
                        src = src,
                        actionLabel = if (isOpen) "Tutup" else "Baca selengkapnya",
                        isExpanded = isOpen,
                        accent = accent
                    )
                    if (isOpen && src.explanationAr.isNotBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = src.explanationAr,
                                fontFamily = MushafArabicFontFamily,
                                fontSize = 16.sp,
                                lineHeight = 29.sp,
                                color = QuranColors.TextPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
