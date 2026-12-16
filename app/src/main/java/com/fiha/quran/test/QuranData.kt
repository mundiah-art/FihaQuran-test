package com.fiha.quran.test

import android.content.Context
import org.json.JSONArray

sealed interface QuranListItem {
    data class JuzHeader(
        val juzNumber: Int,
        val title: String,
        val page: Int
    ) : QuranListItem

    data class SurahItem(
        val number: Int,
        val name: String,
        val translation: String,
        val type: String,
        val ayahCount: Int,
        val page: Int
    ) : QuranListItem

    /**
     * Penanda 240 Rub' al-Hizb (60 Hizb x 4 bagian: 0 = Awal Hizb, 1 = 1/4, 2 = 1/2, 3 = 3/4).
     */
    data class RubAlHizbItem(
        val rub: Int,
        val juz: Int,
        val hizb: Int,
        val quarter: Int,
        val surahNumber: Int,
        val ayahNumber: Int,
        val page: Int,
        val arabicSnippet: String
    ) : QuranListItem
}

/** Data lengkap 114 Surat & 30 Juz Mushaf Madinah (604 halaman). */
object QuranData {
    const val TOTAL_PAGES = 604

    val SURAHS: List<QuranListItem.SurahItem> = listOf(
        QuranListItem.SurahItem(1, "Al-Fatihah", "Pembukaan", "Makkiyah", 7, 1),
        QuranListItem.SurahItem(2, "Al-Baqarah", "Sapi Betina", "Madaniyah", 286, 2),
        QuranListItem.SurahItem(3, "Ali 'Imran", "Keluarga 'Imran", "Madaniyah", 200, 50),
        QuranListItem.SurahItem(4, "An-Nisa'", "Wanita", "Madaniyah", 176, 77),
        QuranListItem.SurahItem(5, "Al-Ma'idah", "Hidangan", "Madaniyah", 120, 106),
        QuranListItem.SurahItem(6, "Al-An'am", "Binatang Ternak", "Makkiyah", 165, 128),
        QuranListItem.SurahItem(7, "Al-A'raf", "Tempat Tertinggi", "Makkiyah", 206, 151),
        QuranListItem.SurahItem(8, "Al-Anfal", "Rampasan Perang", "Madaniyah", 75, 177),
        QuranListItem.SurahItem(9, "At-Taubah", "Pengampunan", "Madaniyah", 129, 187),
        QuranListItem.SurahItem(10, "Yunus", "Yunus", "Makkiyah", 109, 208),
        QuranListItem.SurahItem(11, "Hud", "Hud", "Makkiyah", 123, 221),
        QuranListItem.SurahItem(12, "Yusuf", "Yusuf", "Makkiyah", 111, 235),
        QuranListItem.SurahItem(13, "Ar-Ra'd", "Guruh", "Madaniyah", 43, 249),
        QuranListItem.SurahItem(14, "Ibrahim", "Ibrahim", "Makkiyah", 52, 255),
        QuranListItem.SurahItem(15, "Al-Hijr", "Hijr", "Makkiyah", 99, 262),
        QuranListItem.SurahItem(16, "An-Nahl", "Lebah", "Makkiyah", 128, 267),
        QuranListItem.SurahItem(17, "Al-Isra'", "Memperjalankan Malam Hari", "Makkiyah", 111, 282),
        QuranListItem.SurahItem(18, "Al-Kahf", "Gua", "Makkiyah", 110, 293),
        QuranListItem.SurahItem(19, "Maryam", "Maryam", "Makkiyah", 98, 305),
        QuranListItem.SurahItem(20, "Taha", "Taha", "Makkiyah", 135, 312),
        QuranListItem.SurahItem(21, "Al-Anbiya'", "Para Nabi", "Makkiyah", 112, 322),
        QuranListItem.SurahItem(22, "Al-Hajj", "Haji", "Madaniyah", 78, 332),
        QuranListItem.SurahItem(23, "Al-Mu'minun", "Orang-Orang Mukmin", "Makkiyah", 118, 342),
        QuranListItem.SurahItem(24, "An-Nur", "Cahaya", "Madaniyah", 64, 350),
        QuranListItem.SurahItem(25, "Al-Furqan", "Pembeda", "Makkiyah", 77, 359),
        QuranListItem.SurahItem(26, "Asy-Syu'ara'", "Para Penyair", "Makkiyah", 227, 367),
        QuranListItem.SurahItem(27, "An-Naml", "Semut", "Makkiyah", 93, 377),
        QuranListItem.SurahItem(28, "Al-Qasas", "Kisah-Kisah", "Makkiyah", 88, 385),
        QuranListItem.SurahItem(29, "Al-'Ankabut", "Laba-Laba", "Makkiyah", 69, 396),
        QuranListItem.SurahItem(30, "Ar-Rum", "Romawi", "Makkiyah", 60, 404),
        QuranListItem.SurahItem(31, "Luqman", "Luqman", "Makkiyah", 34, 411),
        QuranListItem.SurahItem(32, "As-Sajdah", "Sajdah", "Makkiyah", 30, 415),
        QuranListItem.SurahItem(33, "Al-Ahzab", "Golongan yang Bersekutu", "Madaniyah", 73, 418),
        QuranListItem.SurahItem(34, "Saba'", "Saba'", "Makkiyah", 54, 428),
        QuranListItem.SurahItem(35, "Fatir", "Pencipta", "Makkiyah", 45, 434),
        QuranListItem.SurahItem(36, "Yasin", "Yasin", "Makkiyah", 83, 440),
        QuranListItem.SurahItem(37, "As-Saffat", "Barisan-Barisan", "Makkiyah", 182, 446),
        QuranListItem.SurahItem(38, "Sad", "Sad", "Makkiyah", 88, 453),
        QuranListItem.SurahItem(39, "Az-Zumar", "Rombongan", "Makkiyah", 75, 458),
        QuranListItem.SurahItem(40, "Gafir", "Maha Pengampun", "Makkiyah", 85, 467),
        QuranListItem.SurahItem(41, "Fussilat", "Yang Dijelaskan", "Makkiyah", 54, 477),
        QuranListItem.SurahItem(42, "Asy-Syura", "Musyawarah", "Makkiyah", 53, 483),
        QuranListItem.SurahItem(43, "Az-Zukhruf", "Perhiasan", "Makkiyah", 89, 489),
        QuranListItem.SurahItem(44, "Ad-Dukhan", "Kabut", "Makkiyah", 59, 496),
        QuranListItem.SurahItem(45, "Al-Jasiyah", "Berlutut", "Makkiyah", 37, 499),
        QuranListItem.SurahItem(46, "Al-Ahqaf", "Bukit Pasir", "Makkiyah", 35, 502),
        QuranListItem.SurahItem(47, "Muhammad", "Muhammad", "Madaniyah", 38, 507),
        QuranListItem.SurahItem(48, "Al-Fath", "Kemenangan", "Madaniyah", 29, 511),
        QuranListItem.SurahItem(49, "Al-Hujurat", "Kamar-Kamar", "Madaniyah", 18, 515),
        QuranListItem.SurahItem(50, "Qaf", "Qaf", "Makkiyah", 45, 518),
        QuranListItem.SurahItem(51, "Az-Zariyat", "Angin yang Menerbangkan", "Makkiyah", 60, 520),
        QuranListItem.SurahItem(52, "At-Tur", "Bukit Tursina", "Makkiyah", 49, 523),
        QuranListItem.SurahItem(53, "An-Najm", "Bintang", "Makkiyah", 62, 526),
        QuranListItem.SurahItem(54, "Al-Qamar", "Bulan", "Makkiyah", 55, 528),
        QuranListItem.SurahItem(55, "Ar-Rahman", "Yang Maha Pengasih", "Madaniyah", 78, 531),
        QuranListItem.SurahItem(56, "Al-Waqi'ah", "Hari Kiamat", "Makkiyah", 96, 534),
        QuranListItem.SurahItem(57, "Al-Hadid", "Besi", "Madaniyah", 29, 537),
        QuranListItem.SurahItem(58, "Al-Mujadilah", "Gugatan", "Madaniyah", 22, 542),
        QuranListItem.SurahItem(59, "Al-Hasyr", "Pengusiran", "Madaniyah", 24, 545),
        QuranListItem.SurahItem(60, "Al-Mumtahanah", "Wanita yang Diuji", "Madaniyah", 13, 549),
        QuranListItem.SurahItem(61, "As-Saff", "Barisan", "Madaniyah", 14, 551),
        QuranListItem.SurahItem(62, "Al-Jumu'ah", "Hari Jumat", "Madaniyah", 11, 553),
        QuranListItem.SurahItem(63, "Al-Munafiqun", "Orang-Orang Munafik", "Madaniyah", 11, 554),
        QuranListItem.SurahItem(64, "At-Tagabun", "Hari Ditampakkan Kesalahan", "Madaniyah", 18, 556),
        QuranListItem.SurahItem(65, "At-Talaq", "Talak", "Madaniyah", 12, 558),
        QuranListItem.SurahItem(66, "At-Tahrim", "Pengharaman", "Madaniyah", 12, 560),
        QuranListItem.SurahItem(67, "Al-Mulk", "Kerajaan", "Makkiyah", 30, 562),
        QuranListItem.SurahItem(68, "Al-Qalam", "Pena", "Makkiyah", 52, 564),
        QuranListItem.SurahItem(69, "Al-Haqqah", "Hari Kiamat yang Pasti", "Makkiyah", 52, 566),
        QuranListItem.SurahItem(70, "Al-Ma'arij", "Tempat-Tempat Naik", "Makkiyah", 44, 568),
        QuranListItem.SurahItem(71, "Nuh", "Nuh", "Makkiyah", 28, 570),
        QuranListItem.SurahItem(72, "Al-Jinn", "Jin", "Makkiyah", 28, 572),
        QuranListItem.SurahItem(73, "Al-Muzzammil", "Orang yang Berselimut", "Makkiyah", 20, 574),
        QuranListItem.SurahItem(74, "Al-Muddassir", "Orang yang Berkemul", "Makkiyah", 56, 575),
        QuranListItem.SurahItem(75, "Al-Qiyamah", "Hari Kiamat", "Makkiyah", 40, 577),
        QuranListItem.SurahItem(76, "Al-Insan", "Manusia", "Madaniyah", 31, 578),
        QuranListItem.SurahItem(77, "Al-Mursalat", "Malaikat yang Diutus", "Makkiyah", 50, 580),
        QuranListItem.SurahItem(78, "An-Naba'", "Berita Besar", "Makkiyah", 40, 582),
        QuranListItem.SurahItem(79, "An-Nazi'at", "Malaikat yang Mencabut", "Makkiyah", 46, 583),
        QuranListItem.SurahItem(80, "'Abasa", "Bermuka Masam", "Makkiyah", 42, 585),
        QuranListItem.SurahItem(81, "At-Takwir", "Menggulung", "Makkiyah", 29, 586),
        QuranListItem.SurahItem(82, "Al-Infitar", "Terbelah", "Makkiyah", 19, 587),
        QuranListItem.SurahItem(83, "Al-Mutaffifin", "Orang-Orang yang Curang", "Makkiyah", 36, 587),
        QuranListItem.SurahItem(84, "Al-Insyiqaq", "Terbelah", "Makkiyah", 25, 589),
        QuranListItem.SurahItem(85, "Al-Buruj", "Gugusan Bintang", "Makkiyah", 22, 590),
        QuranListItem.SurahItem(86, "At-Tariq", "Yang Datang di Malam Hari", "Makkiyah", 17, 591),
        QuranListItem.SurahItem(87, "Al-A'la", "Yang Paling Tinggi", "Makkiyah", 19, 591),
        QuranListItem.SurahItem(88, "Al-Gasyiyah", "Hari Pembalasan", "Makkiyah", 26, 592),
        QuranListItem.SurahItem(89, "Al-Fajr", "Fajar", "Makkiyah", 30, 593),
        QuranListItem.SurahItem(90, "Al-Balad", "Negeri", "Makkiyah", 20, 594),
        QuranListItem.SurahItem(91, "Asy-Syams", "Matahari", "Makkiyah", 15, 595),
        QuranListItem.SurahItem(92, "Al-Lail", "Malam", "Makkiyah", 21, 595),
        QuranListItem.SurahItem(93, "Ad-Duha", "Waktu Duha", "Makkiyah", 11, 596),
        QuranListItem.SurahItem(94, "Asy-Syarh", "Melapangkan", "Makkiyah", 8, 596),
        QuranListItem.SurahItem(95, "At-Tin", "Buah Tin", "Makkiyah", 8, 597),
        QuranListItem.SurahItem(96, "Al-'Alaq", "Segumpal Darah", "Makkiyah", 19, 597),
        QuranListItem.SurahItem(97, "Al-Qadr", "Kemuliaan", "Makkiyah", 5, 598),
        QuranListItem.SurahItem(98, "Al-Bayyinah", "Bukti yang Nyata", "Madaniyah", 8, 598),
        QuranListItem.SurahItem(99, "Az-Zalzalah", "Kegoncangan", "Madaniyah", 8, 599),
        QuranListItem.SurahItem(100, "Al-'Adiyat", "Kuda Perang yang Berlari Kencang", "Makkiyah", 11, 599),
        QuranListItem.SurahItem(101, "Al-Qari'ah", "Hari Kiamat", "Makkiyah", 11, 600),
        QuranListItem.SurahItem(102, "At-Takasur", "Bermegah-Megahan", "Makkiyah", 8, 600),
        QuranListItem.SurahItem(103, "Al-'Asr", "Masa", "Makkiyah", 3, 601),
        QuranListItem.SurahItem(104, "Al-Humazah", "Pengumpat", "Makkiyah", 9, 601),
        QuranListItem.SurahItem(105, "Al-Fil", "Gajah", "Makkiyah", 5, 601),
        QuranListItem.SurahItem(106, "Quraisy", "Suku Quraisy", "Makkiyah", 4, 602),
        QuranListItem.SurahItem(107, "Al-Ma'un", "Barang-Barang yang Berguna", "Makkiyah", 7, 602),
        QuranListItem.SurahItem(108, "Al-Kausar", "Nikmat yang Berlimpah", "Makkiyah", 3, 602),
        QuranListItem.SurahItem(109, "Al-Kafirun", "Orang-Orang Kafir", "Makkiyah", 6, 603),
        QuranListItem.SurahItem(110, "An-Nasr", "Pertolongan", "Madaniyah", 3, 603),
        QuranListItem.SurahItem(111, "Al-Lahab", "Gejolak Api", "Makkiyah", 5, 603),
        QuranListItem.SurahItem(112, "Al-Ikhlas", "Ikhlas", "Makkiyah", 4, 604),
        QuranListItem.SurahItem(113, "Al-Falaq", "Waktu Subuh", "Makkiyah", 5, 604),
        QuranListItem.SurahItem(114, "An-Nas", "Manusia", "Makkiyah", 6, 604)
    )

    val JUZ_START_PAGE = intArrayOf(
        1, 22, 42, 62, 82, 102, 122, 142, 162, 182,
        202, 222, 242, 262, 282, 302, 322, 342, 362, 382,
        402, 422, 442, 462, 482, 502, 522, 542, 562, 582
    )

    val JUZ_HEADERS: List<QuranListItem.JuzHeader> = JUZ_START_PAGE.mapIndexed { idx, page ->
        QuranListItem.JuzHeader(
            juzNumber = idx + 1,
            title = "Juz' ${idx + 1}",
            page = page
        )
    }

    /**
     * Daftar kronologis interleaved antara JuzHeader dan SurahItem berdasarkan halaman mushaf.
     * Jika JuzHeader dan SurahItem berada di halaman yang sama, JuzHeader tampil terlebih dahulu.
     */
    val INTERLEAVED_SURAH_AND_JUZ: List<QuranListItem> by lazy {
        val result = ArrayList<QuranListItem>(SURAHS.size + JUZ_HEADERS.size)
        var sIdx = 0
        var jIdx = 0
        while (sIdx < SURAHS.size || jIdx < JUZ_HEADERS.size) {
            val nextSurah = SURAHS.getOrNull(sIdx)
            val nextJuz = JUZ_HEADERS.getOrNull(jIdx)
            when {
                nextJuz != null && (nextSurah == null || nextJuz.page <= nextSurah.page) -> {
                    result.add(nextJuz)
                    jIdx++
                }
                nextSurah != null -> {
                    result.add(nextSurah)
                    sIdx++
                }
            }
        }
        result
    }

    /** Surat yang berada di halaman ini. */
    fun surahForPage(page: Int): QuranListItem.SurahItem {
        var current = SURAHS.first()
        for (s in SURAHS) {
            if (s.page == page) return s
            if (s.page < page) current = s else break
        }
        return current
    }

    /** Nomor juz (1-based) untuk halaman tertentu. */
    fun juzForPage(page: Int): Int {
        var juz = 1
        for (i in JUZ_START_PAGE.indices) {
            if (JUZ_START_PAGE[i] <= page) juz = i + 1 else break
        }
        return juz
    }

    /** Nama Arab kaligrafi untuk 30 Juz ala mushaf cetak Madinah. */
    val ARABIC_JUZ_TITLES: List<String> = listOf(
        "الجزء الأول",
        "الجزء الثاني",
        "الجزء الثالث",
        "الجزء الرابع",
        "الجزء الخامس",
        "الجزء السادس",
        "الجزء السابع",
        "الجزء الثامن",
        "الجزء التاسع",
        "الجزء العاشر",
        "الجزء الحادي عشر",
        "الجزء الثاني عشر",
        "الجزء الثالث عشر",
        "الجزء الرابع عشر",
        "الجزء الخامس عشر",
        "الجزء السادس عشر",
        "الجزء السابع عشر",
        "الجزء الثامن عشر",
        "الجزء التاسع عشر",
        "الجزء العشرون",
        "الجزء الحادي والعشرون",
        "الجزء الثاني والعشرون",
        "الجزء الثالث والعشرون",
        "الجزء الرابع والعشرون",
        "الجزء الخامس والعشرون",
        "الجزء السادس والعشرون",
        "الجزء السابع والعشرون",
        "الجزء الثامن والعشرون",
        "الجزء التاسع والعشرون",
        "الجزء الثلاثون",
    )

    /** Nama Arab untuk 114 Surat (1-indexed via [arabicSurahTitle]). */
    val ARABIC_SURAH_NAMES: List<String> = listOf(
        "الفاتحة", "البقرة", "آل عمران", "النساء", "المائدة", "الأنعام",
        "الأعراف", "الأنفال", "التوبة", "يونس", "هود", "يوسف",
        "الرعد", "إبراهيم", "الحجر", "النحل", "الإسراء", "الكهف",
        "مريم", "طه", "الأنبياء", "الحج", "المؤمنون", "النور",
        "الفرقان", "الشعراء", "النمل", "القصص", "العنكبوت", "الروم",
        "لقمان", "السجدة", "الأحزاب", "سبأ", "فاطر", "يس",
        "الصافات", "ص", "الزمر", "غافر", "فصلت", "الشورى",
        "الزخرف", "الدخان", "الجاثية", "الأحقاف", "محمد", "الفتح",
        "الحجرات", "ق", "الذاريات", "الطور", "النجم", "القمر",
        "الرحمن", "الواقعة", "الحديد", "المجادلة", "الحشر", "الممتحنة",
        "الصف", "الجمعة", "المنافقون", "التغابن", "الطلاق", "التحريم",
        "الملك", "القلم", "الحاقة", "المعارج", "نوح", "الجن",
        "المزمل", "المدثر", "القيامة", "الإنسان", "المرسلات", "النبأ",
        "النازعات", "عبس", "التكوير", "الانفطار", "المطففين", "الانشقاق",
        "البروج", "الطارق", "الأعلى", "الغاشية", "الفجر", "البلد",
        "الشمس", "الليل", "الضحى", "الشرح", "التين", "العلق",
        "القدر", "البينة", "الزلزلة", "العاديات", "القارعة", "التكاثر",
        "العصر", "الهمزة", "الفيل", "قريش", "الماعون", "الكوثر",
        "الكافرون", "النصر", "المسد", "الإخلاص", "الفلق", "الناس",
    )

    fun arabicJuzTitle(juz: Int): String =
        ARABIC_JUZ_TITLES[(juz - 1).coerceIn(0, ARABIC_JUZ_TITLES.lastIndex)]

    fun arabicSurahTitle(surahNumber: Int): String =
        "سورة ${ARABIC_SURAH_NAMES[(surahNumber - 1).coerceIn(0, ARABIC_SURAH_NAMES.lastIndex)]}"

    @Volatile
    private var cachedRubAlHizb: List<QuranListItem.RubAlHizbItem>? = null

    fun surahByNumber(surahNumber: Int): QuranListItem.SurahItem =
        SURAHS[(surahNumber - 1).coerceIn(0, SURAHS.lastIndex)]

    fun parseRubAlHizbJson(json: String): List<QuranListItem.RubAlHizbItem> {
        val arr = JSONArray(json)
        val list = ArrayList<QuranListItem.RubAlHizbItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                QuranListItem.RubAlHizbItem(
                    rub = o.getInt("rub"),
                    juz = o.getInt("juz"),
                    hizb = o.getInt("hizb"),
                    quarter = o.getInt("quarter"),
                    surahNumber = o.getInt("surah"),
                    ayahNumber = o.getInt("ayah"),
                    page = o.getInt("page"),
                    arabicSnippet = o.getString("text")
                )
            )
        }
        return list
    }

    fun loadRubAlHizb(context: Context): List<QuranListItem.RubAlHizbItem> {
        cachedRubAlHizb?.let { return it }
        return synchronized(this) {
            cachedRubAlHizb?.let { return it }
            val loaded = runCatching {
                context.assets.open("rub_al_hizb.json").bufferedReader().use { it.readText() }
            }.mapCatching { parseRubAlHizbJson(it) }
                .getOrElse { FALLBACK_RUB_PREVIEW }
            cachedRubAlHizb = loaded
            loaded
        }
    }

    /** Data sampel Juz 1 & awal Juz 2 untuk fallback / Compose Preview. */
    val FALLBACK_RUB_PREVIEW: List<QuranListItem.RubAlHizbItem> = listOf(
        QuranListItem.RubAlHizbItem(1, 1, 1, 0, 1, 1, 1, "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ"),
        QuranListItem.RubAlHizbItem(2, 1, 1, 1, 2, 26, 5, "إِنَّ اللَّهَ لَا يَسْتَحْيِي أَنْ..."),
        QuranListItem.RubAlHizbItem(3, 1, 1, 2, 2, 44, 7, "أَتَأْمُرُونَ النَّاسَ بِالْبِرِّ..."),
        QuranListItem.RubAlHizbItem(4, 1, 1, 3, 2, 60, 9, "وَإِذِ اسْتَسْقَىٰ مُوسَىٰ لِقَوْمِهِ..."),
        QuranListItem.RubAlHizbItem(5, 1, 2, 0, 2, 75, 11, "أَفَتَطْمَعُونَ أَنْ يُؤْمِنُوا لَكُمْ..."),
        QuranListItem.RubAlHizbItem(6, 1, 2, 1, 2, 92, 14, "وَلَقَدْ جَاءَكُمْ مُوسَىٰ..."),
        QuranListItem.RubAlHizbItem(7, 1, 2, 2, 2, 106, 17, "مَا نَنْسَخْ مِنْ آيَةٍ أَوْ نُنْسِهَا..."),
        QuranListItem.RubAlHizbItem(8, 1, 2, 3, 2, 124, 19, "وَإِذِ ابْتَلَىٰ إِبْرَاهِيمَ رَبُّهُ..."),
        QuranListItem.RubAlHizbItem(9, 2, 3, 0, 2, 142, 22, "سَيَقُولُ السُّفَهَاءُ مِنَ النَّاسِ..."),
    )
}
