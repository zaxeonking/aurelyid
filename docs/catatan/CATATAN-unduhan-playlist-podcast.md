# Unduhan: bagian Playlist dan Podcast dipisah (22 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests` dan `:androidApp:assembleDebug`.

- Daftar terunduh di layar Unduhan kini dua bagian: **Unduhan playlist** lalu **Unduhan podcast**, masing-masing dengan kepala (jumlah + ukuran)
  dan hanya tampil bila ada isinya. Antrean aktif, folder Lokal, dan ringkasan total di atas tidak berubah.
- **Podcast** = (a) playlist yang ditandai podcast (`mv:podcastPlaylists:v1`, sama dengan halaman Podcasts di Pustaka), dan (b) episode `ytpod:` yang
  terunduh tapi tidak ada di playlist/podcast mana pun ("Episode satuan"). **Playlist** = sisanya, termasuk "Lagu satuan".
- Teks podcast memakai kata "episode/podcast" (kepala kelompok, tombol hapus, dialog konfirmasi).
- Memindahkan playlist ke/dari Podcast di Pustaka langsung memindahkan kelompoknya di Unduhan (alirannya `LibraryModel.podcastIds`).
- Lagu yang ada di playlist biasa DAN podcast tampil di kedua bagian (berkas sama; hapus dari satu kelompok memakai peringatan "dipakai bersama" yang sudah ada).

Berkas: `shared/downloads/DownloadsLogic.kt` (`DownloadSections`, `splitDownloadGroups`, `isPodcastEpisode`, `PODCAST_SINGLES_GROUP_ID`, `RemoveConfirm.podcast`),
`DownloadsScreenState.kt` (`sections`, parameter `podcastIds`), `DownloadSectionsTest` (baru), `ui/downloads/DownloadedSection.kt`, `DownloadsModel.kt`,
`MusicVerseApp.kt` (`podcastIds = libraryModel.podcastIds`), string EN + ID (`dl_section_*`, `dl_pod_*`).

Perlu dicek: `libraryModel.podcastIds` dimuat di `LibraryModel.start`; bila layar Unduhan dibuka sebelum itu, semua playlist sesaat tampil di bagian Playlist.

## Unduhan podcast "100% lalu mengulang terus" (23 Nov 2026, belum diuji di perangkat)
Penyebab (dari kode): setelah 100%, `checkDownloadedFile` membandingkan durasi berkas dengan durasi sumber (perkiraan metadata) dan menolak bila selisih > 3 dtk
(`retrySame`). Untuk podcast 40 menit+ selisih itu wajar, jadi berkas ditolak, dibuang, dan DIUNDUH ULANG dari nol sampai 12 kali (`NET_RETRY_MAX`).
Perbaikan: (1) `DownloadRules.kt`: untuk unduhan `free` (episode `ytpod:`) toleransi = max(3 dtk, 5% durasi sumber); berkas terpotong sungguhan tetap tertangkap
(cek ukuran `declaredBytes` + selisih besar). Lagu biasa tidak berubah. (2) `DownloadJobRunner.kt`: berkas lengkap yang ditolak `retrySame` hanya diulang
maks. 2 kali (`REJECT_RETRY_MAX`), lalu gagal dengan pesan alasannya, bukan 12 kali. Tes baru: `longPodcastToleratesSmallSourceDurationDrift`.
Catatan: episode Spotify yang belum ketemu padanannya (`spotify-ep-…`, mis. "10 songs not found") BUKAN `ytpod:`, jadi tetap memakai aturan lagu dan bisa gagal.
