# Chat publik + tautan + balasan, sisi klien (20 Des 2026)

Status: DITULIS. Worker Node: 134 tes lulus (`cd cloudflare/together && node --test`). Kotlin/Compose BELUM dikompilasi dan BELUM dicoba di
perangkat (sandbox tanpa Gradle/jaringan). Jalankan: `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`.
Server (Durable Object `PublicChat`, `public-chat-logic.js`) dan protokol klien (`TogetherPublicChat`, `decodePublicChatMessage`) sudah ada
dari sesi sebelumnya; sesi ini menyambungkan jaringan dan tampilannya.

## Yang ditambahkan
- `OkHttpTogetherTransport.openPublicChat` membuka `wss://<worker>/v1/together/pchat/ws`. Null bila alamat Worker kosong (klien menampilkan
  "tidak tersedia di build ini"). `open(code, ...)` dan `openPublicChat` memakai satu fungsi `connect` (OkHttpSocket yang sama).
- `TogetherModel`: `publicChatState`, `publicChatLines`, `publicChatUnread`, `publicChatNotices`, `startPublicChat`, `stopPublicChat`,
  `retryPublicChat`, `setPublicChatOpen`, `sendPublicChat(text, replyTo)`. Memakai identitas dan ID token yang sama dengan room.
- `ui/together/TogetherChat.kt` (dipakai bersama oleh Chat room dan Chat publik):
  - Kutipan balasan di dalam gelembung (nama + teks 2 baris; ketuk = gulir ke pesan asli bila masih ada).
  - Kartu tautan: domain + alamat; ketuk = buka di peramban. Tidak ada pratinjau/permintaan otomatis ke tautan.
  - Gambar TIDAK dimuat otomatis: kotak pengganti "Ketuk untuk memuat gambar" + domain; baru diunduh setelah diketuk (status disimpan
    `rememberSaveable` per pesan). Gagal = kotak kembali dengan pesan, ketuk = buka tautan. Gambar yang sudah dimuat: ketuk = buka tautan.
  - Balas: tekan-lama di gelembung (getar singkat) ATAU ikon balas di sisi gelembung. Bilah "Membalas <nama>" di atas kolom tulis (X = batal).
    Hanya baris yang punya `mid` yang bisa dibalas; server room lama tidak mengirim `mid`, jadi Chat room v1 tidak menampilkan aksi balas.
  - `PublicChatPanel`: tersambung selagi panel tampil (`start`/`stop` di `DisposableEffect`); kepala "N online"; tamu membaca saja (petunjuk
    akun); kegagalan (`blocked`, `replaced`, `full`, `unconfigured`, lainnya) + tombol Coba lagi; petunjuk singkat 3 dtk untuk `rate`.
- `TogetherScreen.kt`: tab "Chat publik" di halaman room memakai `PublicChatPanel` (menggantikan "segera hadir" + kolom redup). Tab lobi
  "Obrolan publik": halaman tidak digulir (daftar pesan menggulir sendiri, `imePadding`), kepala maskot disembunyikan agar pesan lega.
  Catatan teknis: `LazyColumn` tidak boleh di dalam `verticalScroll`, makanya tab itu memakai tata letak tinggi-terbatas (`weight(1f)`).
- String: `together_chat_reply*`, `together_chat_quote_*`, `together_chat_image_*`, `together_chat_open_link`, `together_public_*` (EN + ID).
  `together_lobby_public_soon(_hint)` dihapus.
- Tes: `TogetherPublicChatTest` (12 tes: hello dengan/tanpa token, tamu tak bisa menulis, pemisahan tautan + balasan, lampiran/kutipan,
  siaran ganda, hitungan belum dibaca, notice rate/need_account, backoff + stop, blocked/replaced/full + retry, auth ditolak -> token
  baru -> tamu, transport tanpa dukungan, bawaan `openPublicChat` null, pesan rusak).

## Perilaku yang perlu diketahui
- Chat publik tidak disimpan di perangkat; keluar dari layar = putus dan kosong. Riwayat (maks. 50 baris terakhir, 24 jam) datang dari server.
- Menulis butuh akun (ID token terverifikasi server); satu akun maks. 3 koneksi (yang tertua `replaced`); laju 1 pesan / 3 dtk (lonjakan 3).
- Pesan yang dibalas terpangkas dari riwayat: pilihan balasan dilepas otomatis supaya tidak mengirim `reply` ke pesan yang tidak ada.
- Geometri ikon baru (balas, tautan, gambar) belum dilihat di perangkat, sama seperti ikon pemutar lain.

## Deploy
Worker (`npx wrangler deploy`; binding `PCHAT` + migrasi sudah di `wrangler.toml`) dan APK baru. Tanpa Worker baru, tab chat publik
menampilkan "tidak terjangkau" + Coba lagi (tidak mengganggu fitur lain).

## Belum ada
Reaksi emoji di chat publik (server publik tidak menerima `react`), notifikasi push chat publik, penanda belum dibaca di tab saat
panel tertutup (sambungan sengaja hanya saat tampil).
