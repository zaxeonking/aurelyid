# Menu playlist Pustaka: "Tautkan ke Spotify / YouTube Music"

Status: **kode ditulis, BELUM dikompilasi dan BELUM dijalankan** (sandbox tanpa Gradle/Kotlin).
Urutan: `./gradlew :shared:testAndroidHostTest :shared:allTests`, lalu build `preview`, lalu uji di perangkat.

## Cara pakai (alur pengguna)
Pustaka > tahan lama kartu playlist buatan > **Tautkan ke Spotify / YouTube Music** (tidak ada untuk "Lagu Disukai").
Per layanan: belum masuk = tombol ke Pengaturan > Akun & sinkron; sudah masuk = **Buat playlist baru** (ekspor) atau
**Tautkan ke playlist yang sudah ada** (daftar playlist remote); sudah tertaut = nama remote + **Lepas tautan**.
Sinkron pertama berjalan otomatis saat tautan dibuat. Setelah itu "Sinkron sekarang" dan Worker punya sesuatu untuk dikerjakan.

## Berkas
| Bagian | Berkas |
|---|---|
| Logika (teruji) | `shared/.../sync/PlaylistLinkController.kt`, `PlaylistLinkControllerTest.kt` |
| Kunci bersama + buang tautan yatim | `SyncCoordinator.kt` (`exclusive`, `isLocalPlaylistMissing`) |
| Status layar | `ui/library/PlaylistLinkModel.kt` |
| Panel | `ui/library/PlaylistLinkPanel.kt` |
| Menu kartu | `ui/library/PlaylistCardMenu.kt` (mode `Link`), `LibraryActions.links` |
| Perakitan | `MusicVerseApp.kt` (`syncProviders`, `playlistLinkController`, `playlistLinkModel`), `AppRoot.kt` |
| String | `plmenu_link*`, `plink_*` (EN + ID) |

## Keputusan
- Pembuatan/pelepasan tautan berjalan di bawah `SyncCoordinator.exclusive` (kunci yang sama dengan `syncAll`).
- Playlist yang sudah tertaut ke layanan itu DITOLAK (`AlreadyLinked`), karena tabel `remote_link` berkunci
  (playlist, layanan) dan `INSERT OR REPLACE` akan menimpa tautan lama diam-diam.
- `deleteLinksOfPlaylist` di `RemoteLink.sq` tidak pernah dipanggil. Daripada mengubah alur hapus playlist,
  koordinator membuang tautan yatim saat sinkron (`sync_local_missing`) dan tidak menghitungnya sebagai galat.
- Arah sinkron selalu `TwoWay` (hanya menambah lagu). Belum ada pemilih arah.

## Belum ada / perlu diputuskan
1. **Ekspor yang gagal di tengah jalan** meninggalkan playlist remote yatim: `PlaylistSyncEngine.exportLocal` membuat
   playlist remote dulu, tautan baru disimpan di akhir `sync`. Bila `sync` gagal (mis. jaringan putus), mencoba lagi
   membuat playlist remote KEDUA. Perbaikan yang disarankan: simpan tautan tepat setelah `createPlaylist` berhasil.
   Tidak saya ubah karena menyentuh mesin yang sudah punya tes.
2. Impor playlist remote jadi playlist lokal baru (`engine.importRemote`) belum punya UI (bukan bagian menu playlist; cocok
   jadi tombol di kepala Pustaka).
3. Playlist remote yang sudah tertaut ke playlist lokal lain tidak ditandai di daftar pilihan.
4. Semua belum dikompilasi: pakai `SettingsIcons.RefreshCw` sebagai ikon sementara; pemakaian `collectAsState` /
   `LaunchedEffect` di dalam isi `showSheet` perlu dicek di perangkat.
