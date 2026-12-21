# Cegah playlist kembar (22 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

Aturan (`shared/library/PlaylistDuplicate.kt`): dua playlist KEMBAR bila namanya sama (huruf kecil, tanda baca dibuang, spasi dipadatkan)
DAN isinya hampir sama (>= 70% lagu playlist yang lebih kecil ada di yang lain; lagu dikenali judul inti + artis utama, jadi
Spotify vs YouTube Music tetap cocok), atau salah satu kosong; atau `sourceId` Spotify sama. Nama sama tapi isi beda jauh = boleh.

Dipasang di:
1. Restore/gabung backup (`LegacyImportWriter.mergeAll`): playlist di berkas yang kembar dengan Koleksi/Playlist saya ditolak
   (juga kembar dengan sesama isi berkas). Dihitung di `LegacyMergeCounts.skippedDuplicates`, tampil di pesan pemulihan
   ("N playlist kembar dilewati"). Playlist dengan `id` sama tetap digabung seperti sebelumnya (tambah lagu baru saja).
2. Tambah dari tautan Spotify (`saveSourcePlaylist`): bila sudah ada playlist kembar (mis. dari backup) tidak dibuat baru;
   dianggap "sudah ada" tanpa menambah lagu.
3. Tambah dari akun Spotify / YouTube Music (`RemoteLibraryImporter.addToLibrary`): kembar dengan playlist mana pun di
   Pustaka (termasuk dari layanan satunya) -> `AlreadyInLibrary`.
Tes: `PlaylistDuplicateTest`. Belum: tes untuk jalur penulis (butuh SQLite sandbox) dan penyesuaian ambang 70% bila perlu.

## Pembaruan: nama sama = lagunya digabung (22 Nov 2026)
Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle).
Saat MENAMBAH playlist (tautan Spotify di Cari / tab Spotify & YouTube Music di Pustaka) dan sudah ada playlist buatan dengan
NAMA sama (`playlistNameKey`: huruf kecil, tanda baca dibuang) walau isinya beda jauh, lagunya digabung ke playlist itu
(lagu yang sudah ada dilewati) alih-alih ditolak / dibuat kembar. Jalur: `saveSourcePlaylist` (`existed = true`) dan
`RemoteLibraryImporter.addToLibrary` (hasil `Synced`). Kembar dengan playlist di Koleksi tetap ditolak. Restore backup TIDAK berubah
(tetap aturan nama + 70% isi, lihat di atas). Tes baru di `SaveSourcePlaylistTest`.
