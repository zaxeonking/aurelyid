# Lobi Listen Together bergaya daftar room + Bloub (18 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.

## Penggabungan
- `MusicVerse-lirik-v6-final.zip` (patch: LyricSync, LyricTiming, LyricTimingTest, LyricsPanel, MiniLyricLine) ditimpa ke `MusicVerse-listen-together-popup-v20`. Basis cocok (selisih = persis isi revert di `CATATAN-lirik-sinkron-kembali-v6.md`).

## Lobi baru (halaman awal Together, sebelum Buat/Gabung)
- `ui/together/TogetherLobby.kt` (baru) + `TogetherScreen.kt` (cabang `selectedMode == null` diganti).
- Kepala: Bloub (`playful`) di atas dua blob aksen yang pelan berputar (22 dtk, berhenti saat Kurangi gerakan), judul + keterangan.
- Tab geser Room / Obrolan publik (kapsul aksen meluncur). Dua kartu aksi berdampingan (Buka room = berlatar aksen, Gabung pakai kode = permukaan Raised), blob hiasan di pojok.
- Daftar "Room aktif": ubin blob berinisial + judul + host + pendengar. Ketuk = buka form Gabung dengan kode terisi.
- Beda dari referensi (sengaja tidak meniru): kartu berdampingan, bukan tombol pil panjang; tab kapsul aksen; ubin blob, bukan sampul persegi; warna semua dari tema.
- Form Create/Join lama tidak diubah.

## Belum ada (butuh server)
- Daftar room publik: `rooms = emptyList()` di `StartPage`, jadi yang tampil keadaan kosong ber-Bloub. Perlu endpoint worker (`cloudflare/together`) yang mengembalikan room publik (kode, judul, host, jumlah) + opsi "room publik" saat membuat room, lalu isi `LobbyRoom`.
- Tab Obrolan publik: hanya keadaan "segera hadir".
- String baru `together_lobby_*` hanya EN (proyek belum punya values-id).
- Video referensi (isi room: sedang diputar, anggota, antrean, obrolan, undangan QR) belum dikerjakan; hanya lobi dari tangkapan layar.

## Implementasi Public Room Directory (18 Des 2026)
- Worker: menambahkan Durable Object `PublicRoomDirectory` dengan migrasi v2, penyimpanan SQLite, batas 100 room, dan TTL indeks 90 detik.
- Room menerbitkan ringkasan aman (kode, judul lagu aktif/fallback, nama host, jumlah anggota) ketika room berubah. Ringkasan dihapus saat host tidak lagi hadir atau room ditutup. Token host, UID, dan daftar anggota tidak masuk direktori.
- Endpoint `GET /v1/together/rooms` mengembalikan direktori tanpa cache. `GET` saja; jika binding belum tersedia, mengembalikan 503.
- Android: `OkHttpTogetherTransport.fetchPublicRooms()` mengambil daftar, `TogetherModel` menyimpan StateFlow, dan lobi memperbarui daftar tiap 15 detik.
- Chat tetap Coming Soon dan tidak disentuh.
- Validasi Node: `npm test` 63/63 lulus. Build Android belum dijalankan (paket sumber ini tidak menyertakan `gradlew`, dan lingkungan tidak menyediakan Gradle).
- Belum dideploy ke Cloudflare. Sebelum deploy perlu `npx wrangler deploy` dari `cloudflare/together` dan memastikan `TOGETHER_API_URL` aplikasi menunjuk ke Worker yang sama.
- Batas MVP: pembuatan room belum memiliki pilihan privat/publik; room aktif yang dibuat pada versi ini otomatis muncul di direktori publik. Pengaturan privasi perlu diselesaikan sebelum rilis publik. Sampul lagu juga belum ditampilkan pada daftar.
