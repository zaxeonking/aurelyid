# MusicVerse Listen Together — v30: room ringkas tanpa gulir, nav ikon saja, tombol Back di semua popup

Basis: `MusicVerse-listen-together-v29-room-name-code-queue.zip`.
STATUS: DITULIS, belum dikompilasi dan belum diuji (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.

## 1. Layout room (host = gambar 1, tamu = gambar 2)
- Header 44 dp, pemutar ringkas (sampul 48, tombol 36), pil aksi 36 dp, avatar 44 dp, jarak antarblok 8 dp.
- Host: Up next (lebar penuh) / [Tambah lagu | Permintaan] / Undang (lebar penuh).
- Tamu: Up next (lebar penuh) / [Minta lagu | Undang]. Bila host menutup request, Undang jadi satu-satunya pil di baris itu.
- Up next selalu tampil; redup + tidak bisa diketuk selama antrean belum ada.
- Anggota: satu baris tanpa gulir. Jumlah avatar mengikuti lebar layar (slot 64 dp); yang tidak muat jadi lingkaran "+N" -> popup daftar anggota penuh (host masih bisa mengetuk tamu untuk kelola dari sana).
- Chat mengisi sisa tinggi layar.
- `RoomChip` diganti `RoomPill`; `MemberAvatar` punya mode `compact`.

## 2. Bottom nav khusus room
- `MvChromeVisibility.navIconsOnly` + `MvNavIconsOnly()` (penghitung, pola sama dengan `MvHideMiniPlayer`), dipanggil di `RoomPage`.
- `MvBottomNav(iconsOnly)` -> `MvBottomNavItem`: tinggi nama tab = 0; lensa pilihan tetap muncul. Halaman lain tidak berubah.
- Tinggi bilah (56 dp) belum dikecilkan.

## 3. Tombol Back di semua popup Listen Together
- `PopupBackBar` (internal, `TogetherScreen.kt`) dipasang di: menu titik tiga, ganti nama, kode baru, keluarkan anggota, Undang, QR undangan, Up next, Permintaan (kelola), Pengaturan room (`HostSettingsDialog`), kelola anggota, daftar anggota.
- Popup yang dibuka dari popup lain kembali ke asalnya: ganti nama / kode baru / keluarkan anggota -> menu; QR -> Undang. Sisanya menutup popup.
- String baru `together_back` (EN + ID). Pemindai QR sudah punya tombol tutup sendiri; dialog "Keluar dari room?" sudah punya Batal.

## Berkas yang berubah
`ui/together/TogetherScreen.kt`, `ui/together/TogetherSheet.kt`, `shell/MvChromeVisibility.kt`, `shell/MvBottomNav.kt`, `shell/MvAppShell.kt`, `values/strings.xml`, `values-id/strings.xml`.

## Perlu dicek saat build pertama
- Kompilasi `TogetherScreen.kt` (BoxWithConstraints, parameter baru `compact`/`onBack`).
- Layar kecil (mis. 360x640): semua blok muat; chat menyusut paling akhir. Host dengan banyak anggota: "+N" muncul.
- Uji tombol Back tiap popup, termasuk jalur kembali ke menu / Undang.

## 4. QR langsung di popup Undang
- Popup Undang menampilkan QR (176 dp) tepat di bawah teks "Everyone in the room hears what you play". Tombol "Show QR code" dan popup QR terpisah dihapus (`showInviteQr` hilang). String `together_show_qr` dibiarkan (tak terpakai).

## 5. Bentuk nav di room (mengikuti mockup)
- Mode ikon saja kini berbentuk pil ramping: lebar 296 dp (normal maks. 448 dp), tinggi tombol 46 dp (normal 56 dp), tetap di tengah. Lensa dibatasi selebar lajurnya (maks. 72 dp).
- Animasi: masuk/keluar room bilah menyempit/melebar dengan pegas (lebar dibaca di fase layout, tinggi lewat `animateDpAsState`; langsung bila Kurangi gerakan). Semua animasi lensa tetap: meluncur, tahan + geser, lensa kaca terangkat, ikon membesar + efek ikon, haptic.
- `MvBottomNav(iconsOnly)`, `MvBottomNavItem(itemHeight)`. Jarak bawah bilah dari `MvAppShell` tidak diubah.

## 6. Up next = buka antrean aplikasi
- Tombol Up next memanggil `nav.openOverlay(Overlay.Queue)` (`TogetherScreen(onOpenQueue)` dari `AppRoot`): sheet antrean yang sama persis (gerak masuk, scrim, tarik ke bawah untuk tutup, Back).
- Host: isinya `MvQueuePanel` biasa (antrean pemutarnya sendiri, bisa diputar/diurutkan seperti antrean normal).
- Tamu di room: `MvTogetherQueuePanel` (`ui/player/QueuePanel.kt`) dengan tampilan yang sama (kepala Antrean + tutup, Sedang diputar berbatang aksen + batang bermain, "Berikutnya · N", baris bernomor + sampul + durasi) dari antrean host; hanya dilihat (tanpa tombol putar/pegangan seret), maks. 50 baris lalu "+N lagu lainnya". Bila antrean host belum ada, tombol Up next redup.
- Dihapus: popup Up next lama (`QueueCard`). String baru `queue_empty_together`.
- Catatan: saat tamu berada di room, membuka antrean dari tempat lain (mini player) juga menampilkan antrean room.

## 7. Tombol Permintaan (host) = daftar permintaan lagu
- Controller menyimpan riwayat permintaan lagu room ini (`songRequests`: `TogetherSongRequest(suggestion, status Pending/Accepted/Denied)`, maks. 100, dikosongkan saat room berganti). `answerSuggestion` memperbarui statusnya; `TogetherModel.songRequests` meneruskannya.
- Popup Permintaan (`HostControls`): permintaan gabung (bila ada) tetap di atas.
  - Auto-terima lagu NYALA: hanya daftar "Permintaan lagu (N)" (siapa meminta apa; terbaru di atas, centang bila sudah masuk antrean), tanpa tombol.
  - Auto-terima MATI: "Menunggu persetujuan (N)" dengan tombol Tambah/Tolak, lalu "Sudah diterima (N)" (daftar saja). Yang ditolak tidak ditampilkan.
- String baru `together_songreq_*` (EN + ID). Riwayat hanya ada selama aplikasi host hidup di room itu (tidak disimpan ke server/disk).
