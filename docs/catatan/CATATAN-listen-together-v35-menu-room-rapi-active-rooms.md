# Listen Together v35 — menu room dirapikan + "Show in Active rooms" sinkron

## Menu titik tiga (host)
- Dikelompokkan: Room name, Access (Show in Active rooms, Auto-approve join, Accounts only), Songs (auto-approve + 2 info "On/Off"),
  Manage (Remove a member, New code), Volume, lalu Copy debug report dan Close room.
- Semua pilihan memakai saklar yang sama (bukan campuran centang/saklar/baris redup). Setelan yang dipilih saat room dibuat jadi baris info baca-saja.
- Isi menu bisa digulir (maks 78% tinggi layar), jadi tidak lagi memenuhi layar.

## Show in Active rooms
- Controller menyimpan pilihan host (`hostPublicChoice`) dari form Create dan dari saklar menu; status UI langsung mengikuti.
- Sebelumnya UI hanya berubah bila server menyiarkan `isPublic`. Worker lama tidak mengirimnya (welcome dibaca "publik") dan menolak
  `settings` berisi `isPublic` saja, jadi centang tidak pernah berubah.
- PENTING: agar room benar-benar hilang/muncul di daftar Active rooms, deploy Worker terbaru: `cd cloudflare/together && npx wrangler deploy`.
- Build Android tidak diverifikasi di lingkungan ini (tidak ada gradle).

## Izin tamu bisa diubah setelah room dibuat
- "Everyone can control the music" dan "Members can request songs" kini saklar di menu (grup Songs), bukan info baca-saja.
- Protokol `settings` (klien -> server) dan siarannya (server -> semua) membawa `guestControl` / `guestRequests` (opsional).
- Server (`protocol.js`, `room-logic.js`): hanya host; berlaku seketika karena `#ctl` / `#suggest` membaca nilai live; masuk snapshot.
- Klien: reducer menerapkan nilai; controller menyimpan pilihan host seperti `hostPublicChoice` supaya tampilan langsung ikut.
- Tes: +3 tes Worker (86 lulus), +2 tes Kotlin (belum dijalankan; tidak ada gradle di sini).
- Worker HARUS di-deploy ulang agar perubahan benar-benar berlaku untuk tamu.
- Catatan: "Copy debug report" dihapus dari menu.

## Pil room di atas tengah pemutar penuh
- `ui/together/TogetherRoomChip.kt` (baru): pil kaca tipis (ikon siaran + "<nama room> · <jumlah anggota>"), hanya info. Nama kosong = "<nama host>'s room".
- `ui/player/FullPlayer.kt`: pil muncul di baris pertama blok atas (tepat di bawah handle, di tengah) selama status `InRoom`, untuk mode musik dan video; sampul/video turun sendiri karena pil ada di alur Column. Animasi masuk/keluar mengikuti Kurangi gerakan.
- Belum dikompilasi / dicoba di perangkat. Uji: musik, video, lirik terbuka, nama room panjang, gabung/keluar room.

## Pil room di mode lirik dan mini player
- Lirik: pil ada di Column blok atas, di luar `AnimatedContent` sampul/lirik dan di luar `fsCollapse`, jadi tetap tampil saat lirik terbuka maupun lirik layar penuh (belum dicoba di perangkat).
- Mini player: `MiniPlayerBody` / `MvMiniPlayer` punya parameter `togetherListeners: Int?`. Di room, ikon musik di kiri baris lirik diganti pil kecil (ikon siaran + jumlah anggota); lirik digeser jadi padding 56 dp agar tidak menimpa. Tinggi kartu tidak berubah, jadi morph ke pemutar penuh aman.
- `TogetherSheet.kt`: `rememberTogetherListeners()`; `MiniDock.kt` meneruskannya ke kartu dan ke "ghost" morph.
- Belum dikompilasi.

## Ketuk sampul di halaman room = buka pemutar penuh
- `TogetherScreen` / `RoomPage` / `NowPlayingStrip` punya parameter `onOpenPlayer`; `AppRoot.kt` mengisinya `nav.openOverlay(Overlay.FullPlayer)`.
- Animasi: memakai jalur yang sama seperti buka pemutar dari Cari / tautan (`FullPlayerLayer` menjalankan `sheet.settle(1f)` saat overlay terbuka). Mini player disembunyikan di halaman room, jadi sheet naik dari bawah (`fallbackTravelPx`), bukan terbang dari kartu mini.
- Sampul hanya bisa diketuk bila ada lagu; label aksesibilitas "Open player: <judul>"; tekan = mengecil sedikit (`mvTap`).
- Bila pemutar belum punya lagu (tamu belum memuat), `FullPlayerLayer` langsung menutup lagi. Belum dikompilasi / dicoba di perangkat.
