### Apa yang Baru di FihaQuran Test v1.9.0-test

• **🗄️ Migrasi Database Mutasyabihat ke SQLite (`mutashabihat.db`)**:
  Seluruh 10 dataset JSON (~4,68 MB) kini dikompilasi menjadi 1 database SQLite terindeks (`4,64 MB`) dengan query langsung per ayat (`WITHOUT ROWID` & deduplikasi build-time). Memangkas drastis penggunaan RAM & waktu muat saat membuka panel Mutasyabihat.
• **⚡ Optimasi Cache & I/O**:
  - `QuranTextRepository`: caching status kelengkapan 604 halaman & pembacaan uncached agar pemindaian indeks tidak meng-evict halaman aktif di reader.
  - `MutashabihatEngine`: kompilasi ulang `Regex` dihilangkan, ranking memakai `distinctBookCount` yang dihitung sekali, dan pencarian referensi memakai query terindeks.
  - `HighlightManager`: penyimpanan coretan stabilo kini *atomic write* (`.tmp` → `renameTo`) agar lebih aman dari korup.
  - `QpcV2PageRenderer`: memakai `inMutable = true` saat decode bitmap agar tidak melakukan alokasi salinan ganda.
• **🧪 Tambahan Unit Test & Tooling**:
  Menambah `MutashabihatEngineTest` dan skrip `scripts/build_mutashabihat_db.py` (sumber JSON dipindahkan ke `data/mutashabihat/` agar tidak membebani APK).
