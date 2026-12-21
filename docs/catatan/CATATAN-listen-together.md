# Listen Together: rencana lengkap + tahap kerja (28 Nov 2026)

Status: **HANYA RENCANA. Belum ada kode.** Ditulis dari pembacaan `musicverse-6-1-8-rev12.zip` (VERSION 6.1.0).
Menggantikan bagian "Listen Together (ditunda)" di `CATATAN-rencana-akun-supabase-bagikan.md` (bagian 5). Isi bagian itu tetap benar
sebagai latar; yang baru di sini: server dipilih, protokol ditetapkan, tahap kerja dipecah.

Tanda: **[K]** terbaca dari kode/zip, **[W]** dari dokumentasi web (dicek 28 Nov 2026), **[I]** dugaan, harus dicek saat dikerjakan.

---------------------------------------------------------------------------------------------------

## 1. Tujuan dan batas

Beberapa orang mendengarkan lagu yang sama pada saat yang sama, masing-masing di ponselnya sendiri. Satu orang jadi **host**; yang
lain **tamu**. Tiap ponsel memutar audio SENDIRI (tidak ada audio yang dikirim lewat server). Server hanya menyampaikan
"lagu apa, play/jeda, posisi berapa".

Di luar cakupan: obrolan, suara/voice chat, siaran audio dari satu ponsel, akun wajib, daftar room publik.

## 2. Keputusan

### Terkunci
- **Server: Cloudflare Workers + Durable Objects (SQLite-backed), paket Free.** Dipilih karena gratis, WebSocket bawaan (`wss` otomatis),
  satu room = satu objek, tanpa rawat server. Pilihan pemilik: "yang gratis dan bisa banyak request, baca tulis banyak".
- **Protokol ditulis sendiri dari nol.** Metrolist berlisensi GPL-3.0; dilarang menyalin atau mengadaptasi kodenya (lihat bagian 12).
- **Versi pertama = minimal** (bagian 13, tahap A-C): buat room, gabung dengan kode, host mengontrol, tamu mengikuti.
- **Tamu v1 hanya pendengar.** Kontrol bersama (tamu bisa jeda/geser) = tahap lanjutan.
- **Audio diputar lokal di tiap ponsel.** Tiap ponsel me-resolve lagunya sendiri dari identitas lagu.

### Terbuka (putuskan sebelum tahap yang disebut)
- ~~T-1 login~~ **DIPUTUSKAN (28 Nov 2026): dua mode.** Mode **Tanpa akun** dikerjakan dulu sampai fitur penuh (tahap A-E).
  Mode **Dengan akun (login Google)** diintegrasikan SETELAH fitur penuh selesai (tahap F). Lihat bagian 17.
- T-2 (sebelum B): nama pengguna di room. Usul: tanpa akun = "Tamu" + 4 karakter acak (bisa diubah, maks. 24 karakter); dengan akun = nama dari profil.
- T-3 (sebelum C): tamu tanpa lagu itu (tidak bisa di-resolve) lompat otomatis atau menunggu? Usul: menunggu + pesan, lagu berikutnya lanjut.
- T-4 (sebelum D): koreksi drift kecil dengan `setSpeed` (mis. 1.03x) atau cukup `seekTo`? Usul: mulai `seekTo` saja.
- T-5 (sebelum E): domain/nama Worker. Usul: Worker BARU terpisah dari `musicverse-b2-backup` (lihat bagian 7.5).

## 3. Batas gratis Cloudflare dan anggaran **[W]**

Dari dokumentasi Durable Objects (Workers Free), dicek 28 Nov 2026:

| Sumber daya | Batas gratis | Catatan |
|---|---|---|
| Request DO | 100.000 / hari | koneksi WebSocket = 1 request; **pesan masuk dihitung 1:20** |
| Durasi | 13.000 GB-s / hari | DO 128 MB = 0,125 GB, jadi sekitar 104.000 detik DO-aktif / hari bila tak ada hibernasi **[I: hitungan sendiri]** |
| Baris SQL dibaca | 5 juta / hari | |
| Penyimpanan SQL | 5 GB | |
| Pesan WebSocket keluar | tidak dihitung | siaran ke tamu gratis |
| Ping protokol WebSocket masuk | tidak dihitung | |

- Bila batas harian terlampaui, operasi jenis itu **gagal sampai 00:00 UTC**. Jadi tidak ada tagihan kejutan, tapi fitur bisa mati sehari.
- Free plan hanya boleh membuat DO berpenyimpanan **SQLite** (`new_sqlite_classes`), bukan KV.
- Hitungan kasar: 100.000 request/hari = sekitar 2 juta pesan masuk/hari (rasio 20:1). Room dua orang dengan host mengirim satu pesan
  tiap beberapa detik masih sangat longgar. Yang berbahaya BUKAN jumlah pesan, melainkan **durasi** bila DO tidak hibernasi.

### Aturan hemat (wajib)
1. **Pakai WebSocket Hibernation API** (`ctx.acceptWebSocket`, handler `webSocketMessage/Close`). DO boleh tidur saat room sunyi;
   durasi tidak ditagih saat tidur.
2. **Heartbeat lewat auto-response** (`setWebSocketAutoResponse` untuk `ping` -> `pong`) supaya DO tidak dibangunkan hanya untuk ping.
3. **Event-driven, bukan streaming posisi.** Host kirim pesan hanya saat: ganti lagu, play, jeda, geser, antrean berubah, ditambah
   **koreksi tiap 20-30 dtk**. Tamu menghitung posisi sendiri dari jam (bagian 6). Tidak boleh kirim posisi tiap detik.
4. **State room di memori DO**; tulis ke SQL hanya saat perlu pulih (host-token, kode, anggota). Bukan tiap pesan.
5. **Batas laju**: host maks. 5 pesan state/detik, tamu maks. 2 pesan/detik; kelebihan dibuang.
6. **Room kedaluwarsa**: kosong 10 menit = dihapus (`alarm()` atau cek saat bangun). Umur maks. 12 jam.
7. **Batas ukuran**: pesan maks. 16 KB, antrean maks. 100 lagu, anggota maks. 8 per room (v1).

## 4. Arsitektur

```
Ponsel host --wss--\
                    >-- Worker (router) --> Durable Object "Room:<KODE>" (satu per room)
Ponsel tamu --wss--/                              |
                                                  +-- daftar anggota, state terakhir, jam server
```

- Worker (router): `POST /v1/together/create` membuat kode + host token; `GET /v1/together/ws?code=` (Upgrade) meneruskan ke DO
  `idFromName(kode)`. Tolak bila kode bukan format yang benar sebelum menyentuh DO (hemat request).
- DO `Room`: memegang state, siaran ke tamu, memberi stempel waktu server, menegakkan peran (hanya host boleh kirim `state`).
- Klien Android: `ListenTogetherController` (logika murni di `shared/commonMain`) + transport WebSocket (`androidMain`, OkHttp).
- **Tanpa dependensi baru:** OkHttp sudah ada (`ktor-client-okhttp` di `shared`, `coil-network-okhttp` di `androidApp`) **[K]**. `WebSocket` bawaan OkHttp
  cukup, jadi berkas kunci Gradle TIDAK perlu ditulis ulang. Jangan menambah `ktor-client-websockets` kecuali terpaksa **[I]**.

## 5. Protokol v1 (JSON teks; semua pesan punya `t` = tipe)

Versi protokol dikirim di `hello` (`v: 1`). Server menolak versi tak dikenal dengan `err` kode `version`.

### Klien -> server
| `t` | Isi | Siapa | Keterangan |
|---|---|---|---|
| `hello` | `v`, `name`, `deviceId`, `hostToken?`, `idToken?` | semua | pesan pertama. `hostToken` hanya dari pembuat room. `idToken` dicadangkan untuk login (tahap F); v1 server mengabaikannya |
| `sync` | `c0` (jam klien, ms) | semua | permintaan jam; dipakai 5x saat masuk dan tiap 60 dtk |
| `state` | lihat di bawah | host | satu-satunya pesan yang mengubah apa yang didengar tamu |
| `bye` | - | semua | keluar baik-baik |

### Server -> klien
| `t` | Isi | Keterangan |
|---|---|---|
| `welcome` | `you` (id anggota), `role` (`host`/`guest`), `members[]` (`id`, `name`, `role`, `acct`, `avatar?`; v1 `acct` selalu false), `state?` | jawaban `hello`; tamu baru langsung dapat `state` terakhir |
| `sync` | `c0`, `s` (jam server, ms) | balasan `sync` |
| `state` | sama seperti di bawah + `s` (stempel server) | siaran ke tamu |
| `members` | `members[]` | daftar berubah (masuk/keluar) |
| `closed` | `reason` (`host_left`, `expired`, `kicked`) | room ditutup / anggota dikeluarkan |
| `err` | `code`, `msg?` | `bad_code`, `full`, `version`, `rate`, `forbidden`, `too_big` |

### Isi `state` (dikirim host)
```
{ t:"state", seq, track:{id,title,artist,album,durSec,cover,ext,isrc}|null, queue?:[track...], index?,
  playing:bool, posMs, repeat?, shuffle? }
```
- `seq` naik 1 tiap pesan dari host; tamu membuang `seq` yang lebih kecil dari yang terakhir diterima.
- **`track.id` = kunci buram milik host.** ID lagu legacy tidak stabil antar-perangkat (`r0-<id>`, `lagu-<id>`, `ytpod:<id>`, ... **[K]**). Tamu memakainya apa adanya sebagai `TrackId`
  dan me-resolve audio dari `ext`/judul/artis (jalur yang sama dengan penerima tautan bagikan). Hanya awalan `ytpod:` yang bermakna di penerima.
- `track` = salinan field `Track` (`shared/.../domain/track/Track.kt` **[K]**: `id`, `title`, `artistText`, `album`, `durationSeconds`,
  `coverUrl`, `externalUrl`, `isrc`). **Tidak boleh** berisi URL audio hasil resolve (terikat sesi/host, bisa kedaluwarsa).
- Server menimpa/menambah `s` = jam server saat menerima; `posMs` adalah posisi host pada saat `s` itu.
- Lagu lokal (`externalUrl` = `local:<id>`) dan lagu unduhan: tamu tidak punya berkasnya. Host menandai `track.local = true`;
  tamu memperlakukan sebagai "tidak tersedia" (T-3). Tidak ada kirim berkas.

### Kode room
- 6 karakter dari alfabet bagikan (`23456789abcdefghjkmnpqrstuvwxyz`, tanpa i/l/o/0/1) **[K]** (`ShareCode.kt`). Kode room pendek karena
  hidupnya singkat; ruang 31^6 ~ 887 juta cukup. Dibuat di Worker dengan `crypto.getRandomValues`, bukan `Math.random`.
- Awalan `t` dipakai agar tidak tertukar dengan kode bagikan (`a`/`u`) **[I]**: kode room = `t` + 5 karakter? **Putuskan di tahap B**; bila awalan
  dipakai, ruang jadi 31^5 ~ 28 juta (masih cukup dengan batas laju pembuatan).

## 6. Sinkron waktu dan posisi (inti kualitas)

Tujuan: dua ponsel terdengar serempak (< ~150 ms terasa menyatu; < ~300 ms masih bisa diterima).

1. **Offset jam** (gaya NTP): klien kirim `sync{c0}`, terima `sync{c0,s}` pada jam lokal `c1`.
   `rtt = c1 - c0`; `offset = s - (c0 + rtt/2)`. Ambil 5 sampel saat masuk, **pakai sampel dengan RTT terkecil**. Ulangi tiap 60 dtk (1 request
   per 60 dtk per anggota, murah).
2. **Jam server perkiraan** di klien: `serverNow = localNow + offset`. Gunakan jam monoton (`SystemClock.elapsedRealtime`), bukan jam dinding,
   supaya perubahan jam HP tidak merusak.
3. **Posisi target tamu** untuk `state` terakhir: bila `playing`, `target = posMs + (serverNow - s)`; bila jeda, `target = posMs`.
4. **Koreksi drift** (dihitung saat `state` baru dan tiap 5 dtk lokal): `drift = posisiMesinTamu - target`.
   - `|drift| < 250 ms`: biarkan.
   - `|drift| >= 250 ms` (mulai; angka disetel di perangkat): `seekTo(target)`. Beri jeda minimal 3 dtk antar koreksi agar tidak "bergetar".
   - Lanjutan (T-4): koreksi halus lewat `setSpeed(1.03/0.97)` bila `PlaybackEngine.setSpeed` mendukung tanpa artefak **[I]**.
5. **Mulai lagu baru**: tamu me-resolve audio (bisa 0,5-3 dtk). Setelah siap, hitung ulang `target` dengan jam terbaru lalu `load(startAtSeconds = target)`.
   Jangan mulai dari 0 lalu loncat.
6. **Penyangga**: tamu yang masih memuat/`buffering` menampilkan "Menyinkronkan..." dan TIDAK melaporkan apa pun ke host.

## 7. Server (Cloudflare)

### 7.1 Berkas (usul, Worker BARU, di luar `dashboard-worker.js`)
```
cloudflare/together/
  wrangler.toml
  src/index.js        router (create, ws upgrade, CORS tidak perlu: klien native)
  src/room.js         class Room extends DurableObject
  src/protocol.js     validasi pesan, batas ukuran, konstanta (satu sumber kebenaran sisi server)
  test/room.test.mjs  uji node (tanpa wrangler) untuk validasi protokol
```

### 7.2 `wrangler.toml` (sketsa)
```
name = "musicverse-together"
main = "src/index.js"
compatibility_date = "2026-11-01"

[[durable_objects.bindings]]
name = "ROOM"
class_name = "Room"

[[migrations]]
tag = "v1"
new_sqlite_classes = ["Room"]
```
Free plan WAJIB `new_sqlite_classes` **[W]**.

### 7.3 Perilaku `Room`
- Satu DO per kode (`env.ROOM.idFromName(kode)`). Anggota = WebSocket yang diterima dengan `ctx.acceptWebSocket(ws)`; metadata anggota di
  `ws.serializeAttachment()` supaya selamat dari hibernasi.
- `webSocketMessage`: parse JSON (batas 16 KB), cek `t`, cek peran. `state` dari non-host -> `err forbidden`.
- Host token: dibuat saat `create`, dikembalikan SEKALI ke pembuat; disimpan **hash**-nya (SHA-256) di SQL room. Hanya yang membawa token itu
  jadi host. Bila host putus, beri **grace 60 dtk** untuk menyambung ulang sebelum room ditutup (`closed host_left`).
- `state` terakhir disimpan di memori + SQL (satu baris, ditimpa) agar tamu yang masuk saat DO baru bangun tetap dapat `welcome.state`.
- `alarm()`: bersihkan room kosong/kedaluwarsa dan tutup bila lewat 12 jam.
- Tidak ada log berisi nama lagu/nama pengguna.

### 7.4 Batas laju pembuatan room (di router)
- Per IP: maks. 10 room baru / jam. Simpan penghitung di DO kecil terpisah ("Limiter") atau cukup in-memory per isolate sebagai
  rem kasar **[I]**. Hati-hati: setiap panggilan DO tambahan memakan jatah 100.000 request/hari.

### 7.5 Pemasangan
- Worker lama (`musicverse-b2-backup`) dipasang dengan menempel `dashboard-worker.js` (lihat `CATATAN-termux-deploy-dan-rollback.md`).
  DO butuh **migrasi kelas** yang umumnya dikerjakan lewat `wrangler deploy` **[I: cek apakah `deploy.sh` Termux bisa mengirim metadata migrasi]**.
- Karena itu pakai Worker BARU: tidak mengganggu backup/avatar/passkey yang sudah jalan.
- Alamat Worker dimasukkan ke app lewat `BuildConfig`/pengaturan seperti alamat backup yang sudah ada **[I: cari konstantanya]**.

## 8. Klien Android/Kotlin

### 8.1 Berkas baru (usul)
```
shared/src/commonMain/kotlin/com/musicverse/shared/together/
  TogetherProtocol.kt     data class pesan + encode/decode (JsonElement defensif, tanpa plugin @Serializable; sama dengan gaya SharedPlaylist.kt) [K]
  TogetherClock.kt        penghitung offset (murni, bertes)
  TogetherSync.kt         hitung target posisi + keputusan koreksi drift (murni, bertes)
  TogetherSession.kt      status sesi: Idle/Connecting/InRoom(role, members)/Error (StateFlow)
  TogetherController.kt   penghubung: dengar PlaybackCoordinator (host) / terapkan state (tamu)
shared/src/commonTest/kotlin/com/musicverse/shared/together/   (repo memakai commonTest; dijalankan lewat :shared:testAndroidHostTest)
  TogetherClockTest.kt, TogetherSyncTest.kt, TogetherProtocolTest.kt, TogetherSessionTest.kt, (nanti) TogetherControllerTest.kt
androidApp/src/main/kotlin/com/musicverse/app/together/
  OkHttpTogetherTransport.kt   WebSocket OkHttp, sambung ulang dengan backoff
  TogetherModel.kt             ViewModel/model UI
androidApp/src/main/kotlin/com/musicverse/app/ui/together/
  TogetherSheet.kt             lembar: Buat room / Gabung dengan kode / daftar anggota / Keluar
```
Gaya proyek: logika murni di `commonMain` + tes; Android hanya perekat. Port `TogetherTransport` (antarmuka) di `commonMain`
supaya `TogetherController` bisa dites dengan transport palsu, seperti `PlaybackEngine`/`EngineEventSink` **[K]**.

### 8.2 Titik sambung ke pemutar **[K]**
- Semua perubahan pemutar masuk lewat `PlaybackCoordinator.dispatch(PlayerEvent)` dan keadaan terbaca dari `PlaybackCoordinator.snapshot`
  (`StateFlow<PlayerSnapshot>`; `PlaybackState`: `status`, `currentTrack`, `queue`, `currentIndex`).
- **Host**: kumpulkan `snapshot`; saat `currentTrack`, `status` (Playing/Paused), atau `queue` berubah, atau posisi melompat (seek), kirim `state`.
  Posisi tepat: `PlaybackEngine`/host punya posisi hidup (`livePositionSeconds` di `PlaybackHost` **[K]**). Cek namanya saat menulis.
- **Tamu**: terjemahkan `state` -> `UserAction` (`PlayQueue(queue, index, startAtSeconds)`, `Pause`, `Resume`, `Seek`) lewat `dispatch`.
  Itu memakai jalur yang sama dengan pengguna, jadi notifikasi/layar kunci/Android Auto ikut benar.
- **Pencegah gema (loop)**: perubahan yang datang dari room ditandai (`applyingRemote = true` selama dispatch + pemilik lagu) supaya
  `TogetherController` tidak menganggapnya perintah lokal dan mengirim balik. Wajib dites.
- **Tamu mengontrol lokal**: bila tamu menjeda/geser/ganti lagu sendiri, ia **keluar sinkron** (banner "Tidak sinkron . Sinkron lagi"); tombol itu
  menerapkan `state` terakhir. Tidak dikirim ke room (v1).
- Interaksi fitur lain yang harus ditolak/diatur saat dalam room: **Cast/DLNA** (`SwitchablePlaybackEngine`; v1 nonaktifkan Listen Together
  saat Cast aktif, atau sebaliknya), **crossfade**, **kecepatan putar**, **skip silence**, **sleep timer** (hanya berlaku lokal; tamu yang tidur keluar sinkron).
  Tamu: abaikan `shuffle` host; ikuti urutan antrean yang dikirim.
- **Layanan latar**: koneksi harus hidup selama musik jalan di latar. Tempel ke siklus `PlaybackService`/`PlaybackHost` (bukan Activity) **[I]**;
  putus otomatis saat pemutar `Stop`. Cek kebijakan baterai Android untuk WebSocket di latar.

### 8.3 Sambung ulang
- Putus tak sengaja: coba lagi dengan backoff 1, 2, 4, 8, 15 dtk (maks. 15). Setelah tersambung: `hello` ulang (+ `hostToken` bila host) dan `sync` baru.
- Tamu yang kembali menerima `welcome.state` dan langsung menyusul.
- Banner koneksi sudah ada di app (`CATATAN-banner-koneksi-atas-nav.md`): pakai ulang untuk "Menyambung ulang ke room".

## 9. UI (v1)

- Pintu masuk: tombol "Dengar bareng" di pemutar penuh (baris alat, di samping Cast **[K]**: `PlayerIcons`, `PlayerSheets`) dan di Pengaturan.
  Ikon baru digambar dari path lucide seperti ikon Cast (geometri dilihat di perangkat).
- `TogetherSheet` (sheet bawah, gaya yang sama dengan `PlayerSheets.castDevice()`):
  - Belum di room: **Buat room** | **Gabung** (kolom kode 6 karakter, tempel dari papan klip).
  - Di room: kode besar + tombol **Salin** / **Bagikan** (lembar bagikan Android), daftar anggota (host bertanda), **Keluar** (host: "Tutup room").
  - Tamu tidak sinkron: tombol **Sinkron lagi**.
- Tautan gabung (tahap lanjut): `https://musicverseid.vercel.app/t/<kode>` -> `musicverse://t/<kode>` (butuh App Links; `CATATAN-rencana-akun-supabase-bagikan.md` bagian 3-4).
- String: tambahkan EN + ID (`values/strings.xml`, `values-in/strings.xml`) dengan awalan `together_`.
- Tidak memakai kata "Cast" di UI ini (sudah dipakai DLNA).

## 10. Penanganan kasus tepi

| Kasus | Perilaku |
|---|---|
| Tamu tak bisa me-resolve lagu | tampil "Lagu tidak tersedia di perangkat ini", tunggu `state` berikutnya (T-3) |
| Host jeda lama | tamu ikut jeda; room tetap hidup (DO tidur) |
| Host menutup app / mati | grace 60 dtk, lalu `closed host_left`; tamu berhenti dan diberi tahu |
| Jam HP tamu salah | tidak berpengaruh: pakai offset ke server dan jam monoton |
| Jaringan buruk (RTT tinggi/berubah) | ambil sampel RTT terkecil; bila RTT > 2 dtk, tampilkan "Koneksi lemah" |
| Dua host mengaku | hanya yang `hostToken`-nya cocok; yang lain `forbidden` |
| Kode salah/room tidak ada | `err bad_code` |
| Room penuh | `err full` |
| Lagu sama dikirim ulang | tamu membandingkan `track.id`; tidak memuat ulang bila sama, hanya koreksi posisi |
| Podcast | v1 tetap bisa (identitas sama), tetapi uji dulu; bookmark/kecepatan lokal tidak ikut **[I]** |
| Lagu radio/otomatis (RadioController) | host yang menentukan; antrean yang dikirim = antrean host saat itu |

## 11. Keamanan, privasi, penyalahgunaan

- Kode = kunci masuk. Acak kuat, pendek umur, tidak ada daftar room publik.
- **Tanpa data audio dan tanpa URL sumber** di server. Hanya metadata lagu yang sudah publik (judul, artis, ID).
- Server tidak menyimpan riwayat; room dihapus setelah selesai. Nama tampil bebas tapi dibatasi 24 karakter dan dibersihkan.
- Kebijakan privasi (`LegalDocs.kt` **[K]**) perlu satu paragraf: "Dengar bareng mengirim metadata lagu yang sedang diputar dan nama tampilmu ke
  anggota room; tidak disimpan setelah room ditutup." Tambahkan di tahap D.
- Batas laju + batas ukuran (bagian 3) melindungi jatah gratis dari penyalahgunaan.
- Hanya `wss://`. `network_security_config` melarang cleartext selain 127.0.0.1 **[K]**; `wss` aman.
- Jangan menaruh token/service account di klien. Worker ini TIDAK butuh rahasia di v1 (host token dibuat di server).
- Bila login dipakai (tahap F, bagian 17): verifikasi ID token Firebase di Worker seperti `dashboard-worker.js` (`JWKS_URL`) **[K]**.

## 12. Lisensi

- Metrolist = GPL-3.0. **Dilarang** menyalin, menerjemahkan, atau menyusun ulang `Protocol.kt` / manajer klien mereka.
- Protokol di bagian 5 dirancang dari kebutuhan sendiri (WebSocket + JSON + jam server). Tidak membuka kode Metrolist saat menulis.
- Kompatibilitas dengan server Metrolist TIDAK dicari. Bila pemilik mau, dibahas terpisah dan berisiko lisensi.

## 13. Tahap kerja

**A. Fondasi murni (tanpa jaringan, tanpa UI)** - bisa dikerjakan dan dites di sandbox
- [x] `TogetherProtocol` (data class + encode/decode + batas ukuran) + tes  (ditulis 28 Nov 2026, belum dikompilasi)
- [x] `TogetherClock` (offset dari sampel RTT terkecil) + tes  (ditulis, belum dikompilasi)
- [x] `TogetherSync` (target posisi, koreksi drift, langkah tamu `guestStepsFor`, `acceptSeq`) + tes  (ditulis, belum dikompilasi)
- [x] `TogetherSession` (`TogetherIdentity`, `TogetherStatus`, `reduceTogetherStatus`) + tes  (ditulis, belum dikompilasi)
- [x] `cloudflare/together/src/protocol.js` + `test/protocol.test.js` (12 tes **LULUS** di Node 22, 28 Nov 2026)

**B. Server**
- [x] T-2 dan awalan kode room dipakai sesuai usul (bagian 19): nama dibuat klien, kode tanpa awalan. T-1 sudah diputuskan: tanpa akun dulu
- [x] `cloudflare/together/src/` `router.js` + `index.js` + `room-logic.js` + `room.js` + `util.js` + `wrangler.toml` (ditulis 28 Nov 2026; `room.js` belum dijalankan di Cloudflare)
- [x] Uji node: `room-logic.test.js` + `router.test.js` + tes protokol lama = 46 tes LULUS di Node 22
- [ ] Uji manual dengan `wscat` dua jendela (butuh Worker terpasang)
- [ ] Deploy Worker baru lewat `wrangler` (T-5); catat alamatnya

**C. Klien: tersambung dan mengikuti** (inti v1)
- [x] `TogetherTransport` + `OkHttpTogetherTransport` (sambung ulang + backoff di controller) (ditulis 28 Nov 2026, belum dikompilasi)
- [x] `TogetherController` host: pantau `snapshot` -> kirim `state` (ditulis, belum dikompilasi)
- [x] `TogetherController` tamu: `state` -> `dispatch(UserAction)`; pencegah gema; keluar-sinkron (ditulis, belum dikompilasi)
- [ ] Tes `TogetherController` dengan transport palsu (gema, urutan `seq`, tamu masuk di tengah lagu, host putus) - SENGAJA belum ditulis/dijalankan (permintaan pemilik: tanpa tes di sesi tahap C)

**D. UI dan finishing v1**
- [x] `TogetherSheet` + tombol di pemutar penuh + string EN/ID (ditulis 28 Nov 2026, belum dikompilasi; pintu di Pengaturan BELUM)
- [x] Banner "Menyambung ulang", "Tidak sinkron" (di pemutar penuh, di bawah baris alat)
- [x] Paragraf kebijakan privasi (`LegalDocs.kt` bagian 4 + catatan di bagian 6)
- [ ] Uji dua ponsel sungguhan (lihat bagian 14)

**E. Lanjutan (urut usul)**
1. [x] Persetujuan gabung oleh host (ditulis 28 Nov 2026, belum dikompilasi/dijalankan; bagian 22)
2. [x] Antrean saran dari tamu (host menyetujui) (ditulis, belum dikompilasi/dijalankan; bagian 22)
3. [x] Pindah host / kick (ditulis, belum dikompilasi/dijalankan; bagian 22)
4. [DICABUT 28 Nov 2026, bagian 29] Kontrol bersama (tamu boleh jeda/geser, dengan aturan siapa menang) (sempat ditulis; bagian 23)
5. [x] Koreksi drift halus (`setSpeed`) (ditulis 28 Nov 2026, belum dikompilasi/dijalankan; bagian 24)
6. [x] Tautan gabung + App Links (`/t/<kode>`) (ditulis 28 Nov 2026, belum dikompilasi/dijalankan; bagian 25)
7. Login opsional (nama dan avatar dari profil)
8. [x] Daftar anggota dengan foto (emoji; foto asli = tahap F); reaksi singkat (emoji); kolom nama depan + profil sebelum room (ditulis 28 Nov 2026, belum dikompilasi/dijalankan; bagian 26)

**F. Integrasi login (SETELAH A-E selesai dan stabil)** - lihat bagian 17 dan 31
- [x] Verifikasi ID token Firebase di Worker (`hello.idToken`) (ditulis 28 Nov 2026, belum dikompilasi/dijalankan; bagian 31)
- [x] Nama/avatar dari profil, penanda "akun" di daftar anggota (ditulis, belum dikompilasi/dijalankan)
- [x] Fitur khusus akun, sebagian: pemulihan host lewat akun, ban lintas perangkat, saran lagu lebih longgar (ditulis; bagian 31.4). Belum: room "hanya akun", daftar teman, riwayat pribadi, akun diblokir
- [ ] Uji: tamu tanpa akun dan pengguna akun berada di satu room (belum; sesi ini diminta tanpa tes)

## 14. Tes dan kriteria selesai (v1)

Perintah: `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug` (build belum pernah dijalankan di sesi-sesi sandbox; laporkan galat nyata).

Uji dua ponsel (Wi-Fi sama, lalu Wi-Fi vs data seluler):
1. A buat room, B gabung dengan kode. B langsung mendengar lagu A pada posisi yang sama (selisih terasa < ~0,3 dtk).
2. A jeda/lanjut/geser/ganti lagu: B mengikuti dalam < 1 dtk.
3. B masuk di tengah lagu: langsung menyusul.
4. B jeda sendiri: muncul "Tidak sinkron"; "Sinkron lagi" menyusul A.
5. Matikan data B 10 dtk lalu nyalakan: tersambung ulang dan menyusul tanpa tindakan.
6. A keluar app (musik jalan di latar): B tetap ikut; A swipe dari recent: room tutup setelah grace.
7. Layar kunci/notifikasi di B menampilkan lagu yang benar.
8. Lagu lokal/unduhan di A: B tidak crash, tampil "tidak tersedia".
9. Cek dasbor Cloudflare: request dan GB-s tetap jauh di bawah jatah harian setelah 30 menit uji.

## 15. Risiko dan hal belum diketahui

- **[I] Perbedaan latensi mesin audio** (buffer Media3 per perangkat) membuat selisih tetap beberapa puluh ms; tidak bisa dihilangkan.
- **[I] Lagu YouTube/YT Music**: me-resolve bisa lama atau gagal di salah satu ponsel; selisih mulai lagu pertama bisa terasa.
- **[I] Android membatasi jaringan di latar** (Doze/penghemat baterai); WebSocket bisa putus. Uji di ponsel dengan penghemat baterai ketat.
- **[I] Batas gratis bisa berubah**; periksa lagi halaman harga DO sebelum rilis.
- **[I]** Kode `PlaybackCoordinator`/`PlaybackHost` belum dibaca sampai tuntas. Sebelum tahap C, baca: `PlaybackCoordinator.kt`, `PlaybackMachine.kt`,
  `PlaybackHost.kt`, `SwitchablePlaybackEngine.kt`, `PlaybackEvents.kt` (tidak hanya yang terlihat di sini).
- Tidak ada Gradle/kompiler di sandbox sesi ini; semua kode baru akan ditulis tanpa dikompilasi dan harus dibangun pemilik.

## 16. Urutan sesi berikutnya (usul)

1. Sesi 1: tahap A (4 berkas murni + tes) + `protocol.js` sisi server. Sandbox bisa menjalankan tes Node untuk protokol server.
2. Sesi 2: tahap B (Worker + Room). Pemilik deploy dan uji dengan `wscat`.
3. Sesi 3: tahap C (klien). Pemilik build dan laporkan galat.
4. Sesi 4: tahap D (UI + privasi) lalu uji dua ponsel.

---------------------------------------------------------------------------------------------------

## 17. Dua mode: tanpa akun dan dengan akun (diputuskan 28 Nov 2026)

Urutan: **tanpa akun sampai fitur penuh dulu, baru login.** Karena itu semua kode tahap A-E harus sudah "siap login" supaya tahap F
hanya menambah, tidak membongkar.

### 17.1 Aturan agar tahap F tinggal menambah
1. **Identitas anggota lewat satu antarmuka.** `TogetherIdentity(memberId, displayName, avatarUrl?, isAccount: Boolean)`.
   Tanpa akun: `memberId` = `deviceId` acak (disimpan di KV lokal), `isAccount = false`. Dengan akun nanti: `memberId` = `uid` Firebase.
   Tidak ada kode room/UI yang boleh mengandaikan "pasti tamu".
2. **Protokol sudah menyediakan tempatnya.** `hello` punya field opsional `idToken` (dicadangkan di v1, server MENGABAIKAN-nya sampai tahap F).
   `members[]` punya `acct: bool` dan `avatar?` (selalu `false`/kosong di v1). Tidak perlu naik versi protokol.
3. **Peran dan izin dari server, bukan dari klien.** Semua cek izin (host, kick, setujui gabung) ada di `Room`, dalam satu fungsi `can(member, action)`.
   Tahap F cukup menambah aturan di fungsi itu.
4. **Batas laju dipisah per kelas identitas.** Satu tabel batas (`LIMITS.guest`, `LIMITS.account`); v1 hanya mengisi `guest`.
5. **Tidak ada penyimpanan permanen di server untuk mode tanpa akun.** Semua hilang bersama room. Ini juga menyederhanakan kebijakan privasi.
6. **UI tidak menyembunyikan akun, hanya menunda.** Komponen daftar anggota sudah punya slot foto dan penanda; v1 menampilkan inisial.

### 17.2 Perilaku v1 (tanpa akun)
- Siapa pun yang punya kode boleh masuk (sampai penuh). Host tidak bisa dikenali lintas sesi; `hostToken` hanya berlaku selama room hidup.
- Pembuatan room dibatasi per IP (bagian 7.4). Tidak ada riwayat room, tidak ada "room saya".
- Nama tampil bebas, tidak unik, dibersihkan.

### 17.3 Fitur yang dicadangkan untuk akun (tahap F, usul)
- Nama dan foto profil asli di daftar anggota; penanda akun.
- Batas room lebih longgar (anggota lebih banyak, umur room lebih panjang).
- Room **dengan kunci**: host bisa mewajibkan peserta berakun, atau daftar putih akun.
- Host tetap host walau ganti ponsel (pemulihan host lewat `uid`, bukan `hostToken`).
- Daftar teman/undangan langsung (butuh data sosial; keputusan terpisah, belum dirancang).
- Riwayat "dengar bareng" pribadi di profil (opsional; privasi: hanya milik sendiri).
- Pencegahan penyalahgunaan: akun yang diblokir tidak bisa membuat room.

### 17.4 Pemasangan login (tahap F)
- Worker memverifikasi ID token Firebase dengan JWKS `securetoken@system.gserviceaccount.com`, seperti `dashboard-worker.js`
  (`JWKS_URL`, `FIREBASE_PROJECT_ID`) **[K]**. Tambahkan variabel `FIREBASE_PROJECT_ID` di Worker baru; TIDAK butuh service account.
- Token dikirim di `hello.idToken`; kedaluwarsa 1 jam, jadi sambung ulang harus membawa token baru (ambil dari Firebase Auth di klien).
- Token yang tidak sah = diperlakukan sebagai tanpa akun atau ditolak? **Putuskan di tahap F** (usul: ditolak dengan `err auth`, supaya tidak ada pembajakan identitas diam-diam).
- Firestore tidak diperlukan untuk Listen Together; jangan menambah beban baca/tulis Firestore.
- Jangan mengubah konfigurasi OAuth/Firebase yang sudah berfungsi (`CATATAN PROJECT 6.1.0.md` bagian 3, 6).

---------------------------------------------------------------------------------------------------

## 18. Status tahap A (28 Nov 2026)

**Ditulis, belum dikompilasi** (sandbox tanpa Gradle/kotlinc). Satu-satunya yang benar-benar dijalankan: tes Node server.

### Berkas
```
shared/src/commonMain/kotlin/com/musicverse/shared/together/
  TogetherProtocol.kt   pesan klien/server, TogetherTrack/State/Member, encode(), decodeServerMessage(), normalizeRoomCode, cleanMemberName
  TogetherClock.kt      MonotonicClock, ClockSample, TogetherClock (sampel RTT terkecil)
  TogetherSync.kt       targetPositionMs, acceptSeq, DriftCorrector/SyncDecision, GuestStep + guestStepsFor
  TogetherSession.kt    TogetherIdentity, TogetherStatus, reduceTogetherStatus
shared/src/commonTest/kotlin/com/musicverse/shared/together/
  TogetherProtocolTest.kt, TogetherClockTest.kt, TogetherSyncTest.kt, TogetherSessionTest.kt   (~55 tes)
cloudflare/together/
  package.json, src/protocol.js, test/protocol.test.js   (12 tes, lulus)
```
Tidak ada berkas lama yang diubah. Tidak ada dependensi baru.

### Cara uji
- Server: `cd cloudflare/together && node --test "test/*.test.js"` (butuh Node 20+).
- Klien: `./gradlew :shared:testAndroidHostTest`. Laporkan galat nyata.

### Titik risiko kompilasi Kotlin (periksa dulu bila galat)
1. `TogetherProtocol.kt`: `state.toJson().forEach { (k, v) -> put(k, v) }` di dalam `buildJsonObject` (destrukturisasi `Map.Entry`).
2. `TogetherProtocol.kt`: `return null` di dalam lambda `array.map { ... }` (return non-lokal dari fungsi inline; seharusnya sah).
3. `TogetherClock.kt`: `kotlin.collections.ArrayDeque` (sengaja TIDAK memakai `reversed()` karena bentrok `List.reversed()` JDK 21 **[I]**).
4. `TogetherSession.kt`: `when` atas `sealed interface ServerMessage` harus lengkap; bila pesan baru ditambah, tambahkan cabangnya.
5. Format ktlint/Spotless: `./gradlew spotlessApply` bila `spotlessCheck` mengeluh (batas baris 140 sudah dijaga).

### Keputusan kecil yang diambil di tahap A (ubah bila tidak cocok)
- `track.id` = kunci buram host (lihat bagian 5). Kunci JSON panjang dan terbaca (`title`, `artist`, `dur`, `cover`, `ext`), bukan disingkat: pesan kecil, tidak perlu hemat byte.
- Pesan yang tak bisa dibaca = `null`, dibuang tanpa menutup koneksi.
- URL cover/ext harus `https://` (sama dengan tautan bagikan). Lagu lokal: `ext` dikosongkan, `local = true`.
- Kode room: 6 karakter dari alfabet bagikan, **tanpa awalan** (keputusan awalan `t` masih terbuka, bagian 5). `newRoomCode` membuang byte >= 248 agar merata.
- `hello` menolak versi selain 1 dengan `err version`; `idToken` DIABAIKAN server dan tidak diteruskan (bagian 17).
- Koreksi drift: abaikan < 250 ms, jeda minimal 3 dtk antar `seek`, `immediate` melewati jeda (host geser / lagu baru).
- `guestStepsFor`: lagu beda -> `LoadTrack`; jeda -> `Pause, SeekCheck`; lanjut -> `SeekCheck, Resume`; antrean beda -> `UpdateQueue`.
- Host yang menyambung ulang harus melanjutkan `seq` dari `max(seq lokal, welcome.state.seq) + 1` (dicatat untuk tahap C).

### Berikutnya
Tahap B: `index.js` (router: `POST /v1/together/create`, upgrade WS) + `room.js` (Durable Object, hibernasi, peran, jam server, grace host)
+ `wrangler.toml`, memakai `protocol.js` ini. Tes `room.js` bisa dipisah: logika Room ditulis sebagai kelas murni (state + fungsi `handle(member, msg)`)
yang dites di Node, dan DO hanya pembungkus tipis.


---------------------------------------------------------------------------------------------------

## 19. Status tahap B (28 Nov 2026)

**Server ditulis dan logikanya dites di Node (46 tes lulus). `room.js` (pembungkus Durable Object) BELUM pernah jalan di Cloudflare**:
sandbox tanpa wrangler/workerd, hanya `node --check` untuk sintaks. Kotlin tahap A masih belum dikompilasi.

### Berkas baru (semua di `cloudflare/together/`)
```
wrangler.toml          Worker "musicverse-together", DO "ROOM", migrasi new_sqlite_classes = ["Room"]
src/index.js           pintu masuk: export Room + fetch -> router
src/router.js          POST /v1/together/create, GET /v1/together/ws?code=, GET /v1/together/health (tanpa API Cloudflare, dites dengan env palsu)
src/room-logic.js      SEMUA aturan room, murni: hello, peran, state+seq, batas laju, grace host, kedaluwarsa, snapshot/restore
src/room.js            DO tipis: Hibernation API, auto-response ping/pong, lampiran soket, alarm, SQL satu baris
src/util.js            token host acak, SHA-256, banding waktu-konstan, id pendek
test/room-logic.test.js, test/router.test.js
```
`package.json` ditambah skrip `dev` dan `deploy` (tanpa dependensi). Berkas tahap A (`protocol.js` dan tesnya) tidak diubah.

### Keputusan kecil di tahap B (ubah bila tidak cocok)
- **T-2:** klien membuat nama ("Tamu" + 4 karakter acak, bisa diubah, maks. 24); server hanya membersihkan, kosong jadi "Tamu".
- **Kode room tanpa awalan** (sesuai `newRoomCode` Kotlin yang sudah ada). Bentrok kode ditangani: `Room.init` mengembalikan false, router mencoba kode lain (maks. 3 kali).
- **T-5:** Worker baru `musicverse-together`, terpisah dari `musicverse-b2-backup`.
- **Host token:** dibuat router, hanya hash SHA-256 yang disimpan di Room; token dikembalikan sekali di respons `create`.
- **Kosong 10 menit** diterapkan sebagai: host belum pernah tersambung dalam 10 menit sejak dibuat = room dihapus. Setelah host pernah hadir, host hilang > 60 dtk = `closed host_left` (anggota tak berhost tidak ditahan 10 menit).
- **Batas laju** memakai token bucket: tamu rata-rata 2 pesan/dtk **dengan lonjakan 6** (supaya 5 sampel `sync` saat masuk tidak terbuang; bagian 3 hanya menulis "2/dtk"), host 5 state/dtk.
- **Pesan rusak biasa dibuang diam-diam**; hanya `version` dan `too_big` dijawab `err` lalu koneksi ditutup. Pesan sebelum `hello` = `err forbidden` + tutup. Soket yang tak `hello` dalam 15 dtk ditutup.
- **Perangkat yang sama masuk lagi** (deviceId sama): koneksi lama diganti, id anggota tetap. **Host dengan token cocok** menggantikan host lama (koneksi lama ditutup dengan alasan `replaced`; klien JANGAN langsung menyambung ulang bila ditutup karena `replaced`; catat untuk tahap C).
- **Host kirim `bye`** = room ditutup seketika (`closed host_left`).
- **`seq <= seq terakhir` dibuang** (ganda/basi). Host yang menyambung ulang wajib melanjutkan dari `welcome.state.seq + 1` (sudah dicatat di tahap A).
- **`state` gabungan untuk tamu baru:** `queue`/`index`/`repeat`/`shuffle` yang tidak dikirim ulang host dianggap tetap. Siaran ke tamu lama memakai pesan host apa adanya + cap `s`.
- **Tulis ke SQL hanya untuk perubahan berarti** (state pertama, ganti lagu, play/jeda, antrean dikirim, geser > 2 dtk dari perkiraan, host masuk/keluar). Koreksi rutin tiap 20-30 dtk hanya di memori.

### Cara uji
- `cd cloudflare/together && node --test "test/*.test.js"` (Node 20+; 46 tes).
- Deploy: `cd cloudflare/together && npx wrangler login && npx wrangler deploy`; catat alamat `*.workers.dev`.
- Uji manual (dua terminal):
  1. `curl -X POST https://<alamat>/v1/together/create` -> catat `code` dan `hostToken`.
  2. `npx wscat -c "wss://<alamat>/v1/together/ws?code=<code>"`, kirim `{"t":"hello","v":1,"name":"Host","deviceId":"d1","hostToken":"<token>"}` -> harus dapat `welcome` dengan `role:"host"`.
  3. Terminal kedua: kode sama, `hello` tanpa `hostToken`, `deviceId:"d2"` -> `welcome` `role:"guest"`, terminal pertama dapat `members`.
  4. Host kirim `{"t":"state","seq":1,"playing":true,"posMs":0,"track":{"id":"x","title":"Tes"}}` -> tamu menerima `state` ber-`s`.
  5. Tamu kirim `state` -> `err forbidden`. Kirim `ping` (teks) -> `pong`.

### Titik risiko di `room.js` (periksa dulu bila galat saat deploy)
1. `server.send(...)`/`close(...)` dipanggil sebelum `Response 101` dikembalikan untuk kasus `bad_code`/`full`. Bila klien tidak menerima `err`-nya, pindahkan kirim+tutup ke `ctx.waitUntil`/setelah respons, atau jawab HTTP 404/409 sebelum Upgrade.
2. `blockConcurrencyWhile` di konstruktor memakai `ctx.getWebSockets()` + `deserializeAttachment()`; periksa anggota pulih benar setelah hibernasi (uji: diamkan room >10 dtk, lalu host kirim state).
3. `setWebSocketAutoResponse` memakai global `WebSocketRequestResponsePair` (ada di runtime Workers).
4. RPC `stub.init(...)` butuh `compatibility_date` yang cukup baru (diset 2026-11-01).
5. **Batas "rows written"** SQL di paket Free (sepengetahuanku 100.000/hari) tidak tercantum di tabel bagian 3 dan BELUM dicek di dokumentasi; penulisan hemat di atas dirancang menjaganya jauh di bawah itu. Periksa halaman harga DO sebelum rilis.

### Berikutnya
Tahap C (klien): `TogetherTransport` + `OkHttpTogetherTransport`, `TogetherController` host/tamu. Sebelum itu baca `PlaybackCoordinator.kt`, `PlaybackMachine.kt`, `PlaybackHost.kt`, `SwitchablePlaybackEngine.kt`, `PlaybackEvents.kt` (bagian 15). Disarankan: deploy dan uji `wscat` tahap B dulu, supaya tahap C punya server nyata.


---------------------------------------------------------------------------------------------------

## 20. Status tahap C (28 Nov 2026)

**Ditulis, BELUM dikompilasi, TIDAK ada tes yang ditulis atau dijalankan** (permintaan pemilik). Build pertama: `./gradlew :androidApp:assembleDebug`; laporkan galat nyata.

### Berkas baru
```
shared/src/commonMain/kotlin/com/musicverse/shared/together/
  TogetherTransport.kt      port: TogetherTransport (createRoom + open), TogetherSocket, TogetherSocketListener, TogetherPlayer, CreateRoomResult
  TogetherController.kt     host + tamu, sambung ulang (backoff 1-2-4-8-15 dtk), sinkron jam (5 sampel + tiap 60 dtk), koreksi drift, keluar-sinkron
  TogetherIdentityStore.kt  deviceId acak + nama "Tamu XXXX" di KeyValueStore (mv2:together:device:v1, mv2:together:name:v1)
androidApp/src/main/kotlin/com/musicverse/app/together/
  OkHttpTogetherTransport.kt  OkHttp WebSocket + POST create (org.json), ping protokol tiap 25 dtk
  TogetherModel.kt            pemegang per proses: adaptor PlaybackHost -> TogetherPlayer, fungsi untuk UI tahap D
```
### Berkas lama yang diubah (kecil)
- `PlaybackHost.kt`: + `fun castActive()` (dibaca dari `engine.castState`).
- `MusicVerseApp.kt`: + `val togetherModel by lazy` (belum dipakai UI mana pun; tahap D).
- `androidApp/build.gradle.kts`: + `TOGETHER_API_URL` (validasi https, `buildConfigField`).
- `gradle.properties`: + `TOGETHER_API_URL=` (KOSONG; isi setelah deploy Worker. Kosong = `Failed("unconfigured")`).
Tidak ada dependensi baru.

### Keputusan kecil di tahap C (ubah bila tidak cocok)
- **Sambung ulang di controller, bukan di transport** (bisa dites di commonMain). Sebelum pernah masuk room: menyerah setelah 3 gagal (`network`). Setelah pernah masuk: tanpa batas, status `Reconnecting`.
  Ditutup dengan alasan `replaced` = TIDAK menyambung ulang (`Ended("replaced")`). HTTP 400/404 saat upgrade = `bad_code`.
- **Heartbeat** = ping protokol WebSocket OkHttp (bukan teks `ping`), tidak dihitung kuota dan tidak membangunkan DO.
- **Host `playing`**: `Playing`/`Buffering` = memutar; `Resolving`/`Loading` = jeda (tamu tidak boleh mendahului host yang masih memuat).
- **Host kirim `state`** saat tanda tangan berubah (lagu, playing, id antrean, indeks, repeat, shuffle), saat posisi melompat > 2 dtk dari perkiraan (geser),
  dan koreksi tiap 25 dtk selama memutar. Antrean hanya ikut bila id/indeks berubah; > 100 lagu dipotong (20 lagu sebelum lagu aktif ikut).
  `repeat` dikirim sebagai `storedName` (`off`/`once`/`one`), bukan `all`.
- **Host menutup pemutar (Stop)** = room ditutup (`bye`), status `Ended("host_stopped")`.
- **Tamu memuat lagu** dengan `PlayQueue(antrean host tanpa lagu lokal, indeks, startAtSeconds = posisi target)`; host jeda = `Pause` segera setelahnya.
  Setelah pemutar tamu `Playing`/`Paused`, koreksi drift langsung (`immediate`) karena resolve bisa makan beberapa detik.
- **Antrean berubah tanpa ganti lagu** (`UpdateQueue`): v1 hanya disimpan; mesin belum punya aksi "ganti antrean tanpa ganti lagu".
- **Pencegah gema**: tamu tidak pernah mengirim apa pun. Perubahan pemutar tamu yang tidak cocok dengan state room dan terjadi > 1,5 dtk setelah perintah room terakhir
  = pengguna mengontrol sendiri -> `outOfSync`. Termasuk: jeda/lanjut sendiri, ganti lagu, geser (posisi melompat > 2,5 dtk), jeda karena fokus audio/headset/sleep timer.
  Pengecualian: lagu berganti saat sisa < 4 dtk atau status `Ended` (tamu selesai sedikit lebih dulu dari host) bukan tindakan pengguna.
- **Tamu menutup pemutar** = keluar room. **Host pergi** (`host_left`/`expired`) = tamu yang masih mengikuti dijeda, status `Ended`.
- **Lagu tidak tersedia** (lagu lokal host, atau pemutar tamu `Error`): `trackUnavailable = true`, tamu dijeda, menunggu lagu berikutnya (T-3).
- **Cast/DLNA aktif** saat membuat/gabung = `Failed("cast")`. Mematikan Cast selama di room belum dikunci (UI tahap D memakai `togetherModel.inSession`).
- `crossfade`, kecepatan, skip silence tetap lokal (tidak diatur). Shuffle tamu tidak dimatikan; bila urutan lanjut-otomatis berbeda, `state` host berikutnya memuat lagu yang benar.

### Titik risiko kompilasi (periksa dulu bila galat)
1. `OkHttpTogetherTransport.kt`: `response.body?.string()` (OkHttp 4 nullable / OkHttp 5 non-null: hanya peringatan). `okhttp3` harus terlihat di androidApp (sudah dipakai `OfflineCoverInterceptor.kt`).
2. `TogetherController.kt`: `val (queue, index) = if (...) queueWindow(st) else null to null` (inferensi `Pair<List<TogetherTrack>?, Int?>`).
3. `TogetherController.kt`: smart cast `state.track.id` setelah `if (state.track == null) return` (properti data class modul sama; seharusnya sah).
4. `while (isActive)` di dalam `scope.launch` = `CoroutineScope.isActive` (properti controller sengaja dinamai `inSession` agar tidak bentrok).
5. Format: `./gradlew spotlessApply` bila `spotlessCheck` mengeluh.

### Berikutnya
Tahap D: `TogetherSheet` + tombol "Dengar bareng" di pemutar penuh (pakai `MusicVerseApp.togetherModel`), banner "Menyambung ulang"/"Tidak sinkron . Sinkron lagi"/"Lagu tidak tersedia",
string EN/ID (`together_`), kunci Cast saat `inSession`, paragraf privasi di `LegalDocs.kt`. Sebelum uji dua ponsel: deploy Worker tahap B dan isi `TOGETHER_API_URL`.
Tes `TogetherController` (transport/pemutar palsu) masih utang; disarankan ditulis sebelum rilis.


---------------------------------------------------------------------------------------------------

## 21. Status tahap D (28 Nov 2026)

**Ditulis, BELUM dikompilasi, tanpa tes** (sama dengan tahap C). Uji dua ponsel (bagian 14) belum: butuh Worker terpasang + `TOGETHER_API_URL` terisi.

### Berkas baru
- `androidApp/src/main/kotlin/com/musicverse/app/ui/together/TogetherSheet.kt`
  - `TogetherSheetContent`: Idle/Ended/Failed = Buat room, kolom kode + Gabung, Tempel kode (ambil 6 karakter dari pesan bagikan), ubah nama.
    Connecting = "Membuat room..."/"Masuk ke room ABC DEF..." + Keluar. Reconnecting = kode + Keluar/Tutup.
    InRoom = kode besar "ABC DEF", Salin, Bagikan (lembar bagikan Android), status host/tamu, koneksi lemah, lagu tidak tersedia,
    Tidak sinkron + Sinkron lagi, daftar anggota (host dulu, inisial; slot foto untuk tahap F), Keluar room / Tutup room (host).
  - `TogetherBanner`: pil kecil di pemutar penuh; hanya muncul saat Connecting/Reconnecting, tamu tidak sinkron (+ tombol Sinkron lagi),
    lagu tidak tersedia, koneksi lemah, atau tamu masih menyinkronkan. Ketuk = buka lembar.
  - Pesan `Ended`/`Failed` dipetakan dari alasan/kode server dan konstanta `TogetherController`.

### Berkas lama yang diubah
- `PlayerIcons.kt`: + `Users` (lucide `users`, ISC; lingkaran sebagai dua busur; geometri belum dilihat di perangkat).
- `PlayerSheets.kt`: + `fun together()`, judul `together`, penyedia model malas (`app.togetherModel`); lembar Cast menampilkan
  "Tidak tersedia selama Dengar bareng" dan menonaktifkan pilihan perangkat lain selama `inSession`.
- `FullPlayer.kt`: tombol "Dengar bareng" (ikon Users, aksen saat di room) di baris alat sebelum Cast; banner di bawah baris alat.
- `values/strings.xml`, `values-in/strings.xml`: 51 string `together_*`.
- `shared/.../legal/LegalDocs.kt`: butir Listen Together di bagian 4 (data yang dikirim, tidak disimpan, room maks. 12 jam) + pengecualian antrean host di bagian 6.
  Kebijakan hanya ada versi Inggris; tidak ada versi Indonesia di kode.

### Keputusan kecil di tahap D (ubah bila tidak cocok)
- Pintu masuk hanya di pemutar penuh; entri di Pengaturan (bagian 9) ditunda.
- Baris alat pemutar penuh kini 5 item (Ulang, Lirik, Dengar bareng, Cast, Suara). Cek di layar sempit; bila sesak, pindahkan Dengar bareng ke lembar Suara.
- Kode ditampilkan huruf besar berkelompok "ABC DEF"; yang disalin = 6 huruf besar tanpa spasi. `normalizeRoomCode` menerima keduanya.
- Teks bagikan tanpa tautan (App Links = tahap E butir 6).
- Ikon sementara memakai yang sudah ada: Salin/Tempel = Copy, Nama = Pencil, Sinkron lagi = Refresh, Keluar = Close.

### Titik risiko kompilasi
1. `TogetherBanner`: `return` dini di dalam `when` dan smart cast `s.weakConnection` setelah cabang `s !is InRoom -> return`.
2. `PlayerSheets`: properti `togetherModel` (lambda) vs fungsi `together()` sengaja dibedakan namanya.
3. `TogetherSheet.kt`: referensi fungsi lokal `::join` sebagai `() -> Unit`.
4. `FullPlayer.kt`: `fsCollapse`/`fpItem` dipakai di luar `Row` alat, di kolom yang sama dengan baris alat.

### Berikutnya
Deploy Worker (tahap B) -> isi `TOGETHER_API_URL` -> build -> uji dua ponsel (bagian 14). Utang: tes `TogetherController`, entri Pengaturan.
Lalu tahap E (persetujuan gabung, saran antrean, pindah host/kick, kontrol bersama, drift halus, tautan /t/<kode>).


---------------------------------------------------------------------------------------------------

## 22. Status tahap E, butir 1-3 (28 Nov 2026)

**Ditulis, BELUM dikompilasi, BELUM dijalankan, TANPA tes baru** (permintaan pemilik: tanpa tes apa pun di sesi ini). Tes lama
(46 tes Node, ~55 tes Kotlin) tidak dijalankan ulang; perubahan di `room-logic.js` dan `TogetherSession.kt` bisa memengaruhinya
(lihat "Titik risiko"). Butir 4-8 tahap E belum dikerjakan: kontrol bersama, drift halus, tautan gabung, login, foto/reaksi.

### Protokol (tetap versi 1; semua tambahan bersifat aditif)
Klien -> server (semua hanya untuk host, kecuali `suggest`):
| `t` | Isi | Keterangan |
|---|---|---|
| `settings` | `approval` | wajibkan persetujuan tamu baru; dimatikan = yang menunggu langsung diterima (yang tak muat ditolak `full`) |
| `decide` | `id`, `allow` | setujui/tolak permintaan gabung |
| `kick` | `id` | keluarkan anggota; deviceId-nya dilarang masuk lagi ke room ini |
| `transfer` | `id` | serahkan peran host ke tamu |
| `suggest` | `sid`, `track` | TAMU: sarankan lagu; `sid` dibuat klien; lagu lokal ditolak |
| `suggest_reply` | `sid`, `to`, `accept` | host menjawab saran |

Server -> klien: `pending` (tamu menunggu), `requests {list}` (host; daftar LENGKAP yang menunggu, bukan selisih), `settings {approval}`,
`suggestion {sid, from, name, track}` (host), `suggest_result {sid, accept}` (tamu), `role {role, hostToken?, seq}`.
`welcome` kini juga membawa `approval` dan, untuk host, `requests`. `closed` punya alasan baru `denied`. Server tidak menyimpan saran
(stateless): host offline = saran hilang, pengirim mendapat `suggest_result accept:false`.

### Aturan server (`room-logic.js`)
- **Persetujuan**: hanya berlaku bila ada host yang hadir. Tamu baru jadi `pending` (bukan anggota: tidak menerima siaran, tidak dihitung penuh,
  hanya boleh `sync`/`bye`). Maks. 4 menunggu (`full` bila lebih), kedaluwarsa 120 dtk (`denied`, lewat `tick`/alarm).
- **`admitted`** (maks. 32 deviceId, disimpan di snapshot): yang sudah pernah diterima atau pernah jadi anggota tidak perlu disetujui lagi
  saat sambung ulang. **`banned`** (maks. 32): yang di-kick; `hello` tanpa token host dijawab `closed kicked`.
- **Serah host**: `room.js` menyiapkan token baru + hash (async), `RoomLogic.#transfer` menukar peran dan MENGGANTI `hostTokenHash`;
  token lama tak berlaku lagi. Host baru menerima `role` + token baru + `seq` terakhir server; host lama menerima `role guest`.
- **Saran**: ember laju sendiri per tamu (lonjakan 3, lalu 1 tiap 5 dtk). Izin tetap lewat satu fungsi `can()`.
- Pending ikut tersimpan di lampiran soket (`pending: true`) sehingga selamat dari hibernasi.

### Klien
- `TogetherProtocol.kt`: pesan baru + `TogetherJoinRequest`. `TogetherSession.kt`: `TogetherStatus.Waiting`, `InRoom.approval/requests`,
  `TogetherSuggestion`, `TogetherSuggestResult`; `reduceTogetherStatus` menangani pesan baru.
- `TogetherController.kt`: `setApproval`, `decide`, `kick`, `transfer`, `answerSuggestion` (host); `suggest(track)` (tamu); flow `suggestions`
  dan `suggestResults`. `onRoleChanged` mengganti peran TANPA memutus sesi: keadaan tamu dibuang di kedua arah; host baru melanjutkan `seq`
  dari `max(hostSeq, role.seq)`; host lama jadi tamu dengan `lastSeq = role.seq`. Saran diterima = `AddToQueue(End, fromSearch = true)`
  oleh host (perintah pengguna biasa, bukan `remote`), jadi antrean baru ikut ke tamu lewat `state` yang sudah ada.
- UI (`TogetherSheet.kt`): saklar persetujuan, daftar menunggu (Terima/Tolak), daftar saran (Tambah/Tolak), ketuk anggota = "Jadikan host"/"Keluarkan",
  layar `Waiting` untuk tamu, banner host ("N menunggu masuk", "N saran lagu") dan toast hasil saran untuk tamu.
- Pintu saran untuk tamu: menu lagu hasil Cari (`SearchTrackMenu.kt`), muncul hanya bagi tamu yang sedang di room. Menu lagu lain
  (Playlist saya, pemutar penuh) BELUM; tambahkan bila diperlukan.
- `LegalDocs.kt` bagian 4: kalimat tentang saran lagu, persetujuan, dan deviceId yang dikeluarkan. 25 string `together_*` baru (EN + ID).

### Keputusan kecil (ubah bila tidak cocok)
- Antrean tamu yang menunggu tidak menahan slot anggota; saat host menyetujui dan room ternyata penuh, tamu ditolak dengan `full`.
- Tamu yang di-kick tidak bisa gabung lagi walau persetujuan mati. Tidak ada "buka blokir" selama room hidup.
- Menyerahkan host membatalkan saran yang belum dijawab di host lama (daftarnya dikosongkan; saran tidak ikut pindah).
- Tamu tidak mendapat umpan balik bila host menutup layar saat saran dikirim; saran dianggap hilang.

### Titik risiko (periksa dulu bila galat)
1. `room-logic.js`: `welcome` kini membawa `approval` (dan `requests` untuk host); tes yang membandingkan seluruh objek `welcome` bisa gagal.
2. `TogetherSession.kt`: `when (message)` di `reduceTogetherStatus` harus lengkap; tes lama yang membangun `InRoom` posisional tetap sah (kolom baru berdefault).
3. `TogetherController.kt`: `suggest(...)` memakai `clock.nowMs()` dalam `sid`; panjang dijaga `take(TOGETHER_MAX_SID)`.
4. `TogetherSheet.kt`: `LaunchedEffect` + `Toast` di banner dipanggil SEBELUM `return` dini di dalam `when`; periksa urutan bila Compose mengeluh.
5. `SearchTrackMenu.kt`: mengakses `app.togetherModel` (lazy) saat menu dibuka; membuat model bila belum ada (murah, tidak membuka koneksi).
6. Perilaku `AddToQueue` saat host belum punya lagu aktif belum dibaca; uji host kosong menerima saran.

### Uji manual (dua sampai tiga ponsel)
1. Host aktifkan "Setujui orang baru"; B gabung -> B melihat "Menunggu"; host melihat banner + daftar; Terima -> B masuk dan menyusul. Tolak -> B `Ended(denied)`.
2. B sudah diterima, putus data lalu tersambung ulang: masuk tanpa persetujuan baru.
3. B cari lagu -> menu -> "Sarankan ke room": host melihat saran; Tambah -> lagu muncul di antrean B juga; B melihat toast.
4. Host ketuk B -> "Jadikan host": B mengontrol musik; host lama mengikuti B tanpa terputus. Cek `seq` tidak dibuang (state B sampai ke A).
5. Host "Keluarkan" C: C `Ended(kicked)`; C memasukkan kode lagi -> ditolak.
6. Host menutup app saat ada yang menunggu: semua `closed host_left` setelah grace.

### Berikutnya
Butir 4 (kontrol bersama), 5 (drift halus; baca `PlaybackEngine.setSpeed` dulu), 6 (App Links), 7 (login opsional = tahap F), 8 (foto/reaksi).
Utang tetap: tes `TogetherController` dan tes tahap E (sengaja belum ditulis), deploy Worker + isi `TOGETHER_API_URL`, uji dua ponsel nyata, entri di Pengaturan.


---------------------------------------------------------------------------------------------------

## 23. Status tahap E, butir 4: kontrol bersama (28 Nov 2026)

**Ditulis, BELUM dikompilasi, BELUM dijalankan, TANPA tes** (permintaan pemilik: tanpa tes apa pun). Hanya `node --check` untuk sintaks
`room-logic.js` dan `protocol.js`. Butir 5-8 belum. Kolom nama + foto profil sebelum membuat room (nama depan saja) BELUM: itu ikut butir 8
(foto), sedangkan pengisian otomatis dari login ikut tahap F.

### Aturan siapa menang: HOST
Tamu hanya **meminta**; host yang menjalankan. Hasilnya sampai ke semua orang lewat `state` yang sudah ada. Jadi tetap satu sumber
kebenaran dan satu urutan `seq`; tidak ada dua pihak yang menulis state. Perintah dijalankan host sesuai urutan tiba.

### Protokol (versi 1, aditif)
| Arah | `t` | Isi | Keterangan |
|---|---|---|---|
| klien -> server | `mode` | `shared` (bool) | host menyalakan/mematikan kontrol bersama (bawaan mati) |
| klien -> server | `ctl` | `act` = `play`/`pause`/`seek`/`next`/`prev`/`jump`; `posMs` (seek); `id` (jump, id lagu di antrean) | TAMU, hanya saat mode aktif |
| server -> klien | `mode` | `shared` | siaran ke semua |
| server -> host | `ctl` | `from`, `name`, `act`, `posMs?`, `id?` | diteruskan apa adanya |
`welcome` membawa `shared: true` hanya bila aktif. Server: `can()` punya aksi `mode` (host) dan `ctl` (tamu); batas laju `LIMITS.guest.ctl`
(lonjakan 4, lalu 1/dtk); `shared` ikut `snapshot()/restore()`. `ctl` yang tidak sah (mode mati, bukan tamu, host offline, kelebihan laju)
**dibuang diam-diam**, bukan `err forbidden`: klien menutup sesi bila menerima `err`, padahal host bisa saja baru mematikan mode.

### Klien
- Host (`onControl`): `play`->`Resume`, `pause`->`Pause`, `next`->`Next`, `prev`->`Previous`, `jump`->`PlayQueueItem(indeks id itu)`, `seek`->`Seek`
  lalu `sendHostState(force)` 250 ms kemudian. Perintah biasa (bukan `remote`), jadi `state` keluar lewat jalur lama. Flow `controlEvents` -> toast
  "Dina menjeda musik" di banner.
- Tamu: bila kontrol bersama aktif, penyimpangan lokal yang tadinya membuat "Tidak sinkron" (jeda/lanjut sendiri, geser, ganti lagu) kini
  menjadi `ctl`. Ganti lagu diterjemahkan: indeks+1 = `next`, indeks-1 = `prev`, lainnya di antrean room = `jump`. Lagu di LUAR antrean room tetap
  membuat "Tidak sinkron". Pemutar tamu sudah berubah (terasa instan).
- `pendingCtl`: selama menunggu konfirmasi, state room yang belum mencerminkan perintah (mis. detak basi) hanya disimpan, koreksi drift dan deteksi
  penyimpangan dihentikan (tidak ada kirim ulang / tarik balik sesaat). Dikonfirmasi bila state: play=playing, pause=!playing, seek=posisi target dalam 2 dtk,
  ganti lagu=lagu baru. Lewat `CTL_WAIT_MS` (4 dtk) tanpa konfirmasi = **host menang**: state room terakhir diterapkan lagi. Mode dimatikan saat menunggu = sama.
- UI: saklar "Kontrol bersama" di kontrol host (lembar), catatan untuk tamu saat aktif. 10 string `together_*` baru (EN + ID). `LegalDocs.kt`: satu kalimat.

### Keputusan kecil (ubah bila tidak cocok)
- Bawaan MATI; hanya host yang mengubahnya; ikut pindah bersama room saat host diserahkan.
- Tamu tidak bisa mengubah antrean/shuffle/repeat lewat kontrol bersama (hanya jeda, geser, ganti lagu dalam antrean). Saran lagu tetap lewat host.
- Kecepatan dua langkah (tamu -> server -> host -> server -> tamu) sekitar 2 RTT; terasa bila jaringan lambat, tetapi pemutar tamu sudah berubah lebih dulu.
- Penolakan diam-diam: tamu tidak diberi tahu bila host offline; setelah 4 dtk ia ditarik kembali ke state room.

### Titik risiko (periksa dulu bila galat)
1. `TogetherController.kt`: `when (message.action)` di `onControl` harus lengkap (enum 6 nilai); smart cast `queue`/`rs` di `onTrackDeviation`.
2. `TogetherSession.kt`: `when (message)` di `reduceTogetherStatus` kini punya `Mode` dan `Control`; tes lama yang membandingkan `Welcome`/`InRoom` posisional tetap sah (kolom baru berdefault).
3. Tes server lama yang membandingkan seluruh objek `welcome` tetap lolos karena `shared` hanya muncul bila true.
4. Pemutar tamu menyimpang lebih dari satu hal sebelum `pendingCtl` terkonfirmasi (mis. jeda lalu geser dalam 1 dtk): perintah kedua ditahan sampai yang pertama selesai/kedaluwarsa. Uji di perangkat.
5. Host menekan "Berikutnya" bersamaan dengan permintaan tamu: keduanya dijalankan berurutan (dua lompatan); host menang hanya dalam arti urutan akhir.

### Uji manual (dua ponsel)
1. Host nyalakan "Kontrol bersama"; tamu melihat catatan. Tamu jeda: host ikut jeda, toast di host, tamu tetap "sinkron".
2. Tamu geser: host menyusul, tamu tidak ditarik balik. Tamu Berikutnya: host pindah lagu.
3. Tamu memilih lagu lain dari antrean (`jump`). Tamu memutar lagu dari Cari sendiri: tetap "Tidak sinkron".
4. Host matikan mode: tamu jeda sendiri -> "Tidak sinkron" seperti biasa.
5. Matikan data host 5 dtk saat tamu jeda: setelah ~4 dtk tamu ditarik kembali.


---------------------------------------------------------------------------------------------------

## 24. Status tahap E, butir 5: koreksi drift halus (28 Nov 2026)

**Ditulis, BELUM dikompilasi, BELUM dijalankan, TANPA tes** (permintaan pemilik). Menjawab T-4: mulai `seek` saja -> kini `seek` untuk selisih besar
DAN penyesuaian kecepatan untuk selisih kecil.

### Aturan
- Selisih = posisi lokal tamu - target (bagian 6). **>= 250 ms: `seek`** (seperti sebelumnya). **60-250 ms: kecepatan diubah**, di bawah 25 ms normal lagi
  (histeresis 60/25 supaya tidak bergantian). Tamu di depan = 0.98x (selisih <= 120 ms) atau 0.97x; tertinggal = 1.02x atau 1.03x. Nada tetap:
  `Media3PlaybackEngine.setSpeed` memakai `PlaybackParameters(s, 1f)` **[K]**.
- Dievaluasi tiap detak 1 dtk (`guestTick` -> `nudgeDrift`), bukan tiap 5 dtk; `seek` besar tetap tiap 5 dtk dengan jeda 3 dtk.
- Hanya aktif bila tamu mengikuti room, lagu sama, host `playing`, pemutar tamu `Playing`, tanpa `pendingCtl`. Selain itu (jeda, lagu dimuat, tidak sinkron,
  `seek`, ganti peran, keluar room) kecepatan DIKEMBALIKAN (`releaseNudge`).

### Berkas
- `TogetherSync.kt`: `DriftNudger` (murni) + konstanta `SYNC_NUDGE_*`.
- `TogetherTransport.kt`: `TogetherPlayer.nudgeSpeed(factor)` (bawaan no-op).
- `TogetherController.kt`: `nudgeDrift`, `releaseNudge`.
- `PlaybackHost.kt`: `nudgeSpeed(factor)` = `engine.setSpeed(clampSpeed(kecepatanPengguna x factor))`, TIDAK menulis ke pengaturan. `TogetherModel.kt`: penerus.

### Keputusan kecil dan risiko
- Faktor relatif terhadap kecepatan pilihan pengguna. Bila pengguna memutar bukan 1x, posisi tamu memang tidak akan cocok dengan host (kecepatan tetap lokal, tahap C);
  `seek` akan sering terjadi. Belum dikunci; usul: abaikan kecepatan pengguna selama di room bila ini terasa mengganggu.
- Mengubah kecepatan di tengah koreksi oleh pengguna: `speed.set` menimpa nilai mesin, koreksi berikutnya dihitung ulang (satu detak tanpa koreksi).
- Angka 60/25/120 ms dan 2%/3% adalah tebakan awal; setel di perangkat (konstanta di `TogetherSync.kt`).
- Cast/DLNA: `RemoteRendererEngine.setSpeed` no-op, tetapi Listen Together tidak berjalan bersama Cast.
- Uji dua ponsel: dengarkan 5 menit dengan sedikit selisih; tidak boleh terdengar "melayang" atau loncat. Cek speed kembali 1x setelah keluar room.



---------------------------------------------------------------------------------------------------

## 25. Status tahap E, butir 6: tautan gabung + App Links (28 Nov 2026)

**Ditulis, BELUM dikompilasi, BELUM dideploy, TANPA tes** (permintaan pemilik). Satu-satunya yang dijalankan: `node --check` dan satu pemanggilan
sekilas `api/t.mjs` dengan permintaan palsu (bukan tes resmi).

### Bentuk tautan
`https://musicverseid.vercel.app/t/<kode>` (juga `musicverse://t/<kode>`). Kode = kode room 6 karakter yang sama. Tautan **hanya membuka lembar
Dengar bareng dengan kode terisi**; pengguna tetap mengetuk Gabung (aturan proyek: tautan tidak memicu aksi). Bila sudah di room / sedang menyambung,
tautan diabaikan (lembar menampilkan room itu; tautan tidak memindahkan pengguna).

### Berkas
- App: `shared/.../together/TogetherLink.kt` (`togetherJoinUrl`, `parseTogetherLink`; host lain ditolak), `MainActivity.linkFrom` (dicek SEBELUM tautan playlist
  dan `RouteCodec`), `PendingLink.togetherCode`, `AppRoot` (membuka lembar lewat `LocalMvOverlays`), `TogetherModel.offerCode/consumeOfferedCode`,
  `TogetherSheet` (kolom kode terisi + catatan "Kode room terisi dari tautan"), `AndroidManifest.xml` (filter `autoVerify` yang sudah ada + `pathPrefix /t/`).
- Teks Bagikan di room kini membawa tautan + kode (string `together_share_text` berubah jadi dua argumen: tautan, kode; EN + ID).
- Web (zip terpisah): `api/t.mjs`, rewrite di `vercel.json`, catatan di README dan `CATATAN-web-terpisah.md`. `assetlinks.json` tidak berubah.

### Risiko / periksa
1. `intent.dataString?.let(::parseTogetherLink)` (referensi fungsi top-level ke `(String) -> String?`).
2. App Links: verifikasi per host, jadi `/t/` ikut terverifikasi bila `/p/` sudah. Tanpa verifikasi, tautan terbuka di peramban dan tombol "Buka di MusicVerse" yang bekerja.
3. Tautan ketuk saat lembar Dengar bareng lain sudah terbuka: lembar kedua bertumpuk; belum ditangani.
4. Kode di tautan tidak diperiksa ke server (room bisa sudah bubar): pengguna baru tahu saat Gabung (`bad_code`).
5. Room hanya hidup selama host ada; tautan lama membuka lembar dengan kode mati (pesan galat standar saat Gabung).

### Uji manual
1. Buka `https://.../t/abc234` di Chrome Android: halaman tampil; "Buka di MusicVerse" membuka app dengan lembar Dengar bareng, kolom kode terisi, belum bergabung.
2. Ketuk Gabung: masuk seperti biasa. Dengan app sudah di room: tautan tidak mengubah apa pun.
3. Bagikan dari room: teks berisi tautan + kode; tempel ke WhatsApp, ketuk tautan.
4. `/t/salah!` = 404 halaman "Tautan tidak valid".


---------------------------------------------------------------------------------------------------

## 26. Status tahap E, butir 8: profil, wajah anggota, reaksi (28 Nov 2026)

**Ditulis, BELUM dikompilasi, BELUM dijalankan, TANPA tes** (permintaan pemilik). Hanya `node --check` untuk `protocol.js`/`room-logic.js`.
Login (butir 7) tetap ditunda ke tahap F.

### Profil sebelum membuat/gabung room (permintaan pemilik)
Lembar belum-di-room kini punya kolom **nama depan** (spasi tidak bisa diketik; `firstNameOf` = kata pertama, maks. 24) dan deretan **emoji** (12 pilihan + "Aa" = inisial).
Tersimpan lokal (`mv2:together:name:v1`, `mv2:together:face:v1`) lewat `TogetherIdentityStore.setProfile`, lalu dikirim di `hello.face`. `TogetherModel.createRoom(name, face)` /
`joinRoom(code, name, face)` menyimpan profil LALU memulai di satu coroutine (supaya `hello` memakai profil baru). Nama bawaan "Tamu AB12" yang tidak diubah dibiarkan utuh.
**Setelah login (tahap F)** kolom ini terisi otomatis dari profil (`TogetherIdentity.avatarUrl/displayName` sudah ada; UI tinggal mengisi nilai awal).

### Keputusan: "foto" tanpa akun = emoji, BUKAN gambar
Server tanpa penyimpanan dan lampiran soket Hibernation maksimal 2 KB; foto mini (~2 KB) per anggota juga melewati batas pesan 16 KB di daftar anggota.
Jadi tanpa akun: emoji (maks. 16 unit, divalidasi server dengan `Extended_Pictographic`). Dengan akun (tahap F): foto profil lewat `members[].avatar` (URL https; model dan parser sudah ada,
UI belum menggambar gambar dari URL). Bila pemilik tetap mau foto tanpa akun, perlu penyimpanan (R2/KV) dan itu keputusan terpisah.

### Reaksi
Klien -> server `react {key}` (`heart`/`fire`/`clap`/`laugh`/`wow`/`music`), semua anggota penuh (host dan tamu); server menyiarkan `react {from, key}` ke yang lain, tidak disimpan.
Batas laju `LIMITS.guest.react` (lonjakan 5, lalu 1/dtk); kelebihan dibuang. Klien: `controller.react(key)`, flow `reactions` (termasuk gema `mine`), baris 6 tombol emoji di lembar room,
pil "Dina 🔥" 3 detik di banner pemutar penuh. Kunci di kabel (bukan emoji) supaya validasi server sederhana.

### Berkas
Server: `protocol.js` (`cleanFace`, `REACT_KEYS`, `react`, `hello.face`, `publicMember.face`), `room-logic.js` (`face` di anggota/lampiran, `#react`, `can('react')`).
Klien: `TogetherProtocol.kt` (`TogetherReactionKey`, `TOGETHER_FACES`, `firstNameOf`, `React`, `Hello.face`, `TogetherMember.face`), `TogetherSession.kt` (`face`, `TogetherReaction`),
`TogetherIdentityStore.kt`, `TogetherController.kt`, `TogetherModel.kt`, `TogetherSheet.kt`, 3 string baru + placeholder (EN + ID), `LegalDocs.kt`.

### Risiko / periksa
1. `cleanFace` memakai regex `\p{Extended_Pictographic}` dengan flag `u` (Node 20+ / workerd mendukung); emoji sangat baru bisa ditolak (diabaikan, jadi inisial).
2. Tombol reaksi hanya ada di lembar room dan pil hanya di pemutar penuh: reaksi cepat dari pemutar (tanpa membuka lembar) belum ada. Usul: baris reaksi di banner bila di room.
3. `Role`/`selected` dari `androidx.compose.ui.semantics`; `horizontalScroll` di dalam lembar yang sudah bisa digulir (vertikal) harusnya aman.
4. String lama `together_name`, `together_name_hint`, `together_name_save` tidak dipakai lagi (peringatan lint; aman dihapus). `setDisplayName`/`loadDisplayName` di model juga tidak terpakai.
5. Tes lama yang membandingkan `publicMember` atau `hello` tetap lolos (field baru hanya muncul bila ada).

### Uji manual
1. Buka Dengar bareng: isi "Dina Putri" -> hanya "Dina" tersimpan; pilih emoji; Buat room. Ponsel kedua gabung dengan nama dan emoji lain: daftar anggota menampilkan emoji masing-masing.
2. Kosongkan nama: dapat nama acak "Tamu XXXX". Pilih "Aa": tampil inisial.
3. Ketuk reaksi di salah satu ponsel: ponsel lain melihat pil "Dina 🔥" 3 detik di pemutar penuh; mengetuk cepat >5 kali: sebagian dibuang diam-diam.

---

## Halaman Dengar bareng dari Beranda (digabung ke tahap E butir 8)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.

- Rute baru `AppRoute.Together` (`/together`, induk = Beranda); `RouteCodec`, `NavState`, `ShellLabels` ikut diperbarui.
- Beranda (`HomeHeader`): menu filter punya dua baris baru, "Buat room" dan "Gabung room"; memanggil `TogetherModel.offerMode(Create|Join)` lalu membuka `/together`.
- `TogetherScreen.kt` (baru): halaman penuh, membaca `currentStartMode()` bila belum di room. `TogetherSheet.kt`: `ReactionBar`, `HostControls`, `initialsOf`, `readClipboard`, `copyToClipboard` jadi `internal` supaya dipakai bersama.
- Tombol Dengar bareng DIHAPUS dari pemutar penuh (`FullPlayer.kt`); pintu masuk kini hanya dari Beranda. `sheets::together` mungkin tidak terpakai lagi (periksa peringatan lint).
- String baru (EN + ID): `home_filter_together_hint`, `together_page_title`, `together_page_desc`, `together_create_short`, `together_clear`, `together_copy_link`, `together_link_copied`, `together_you_short`, `together_join_title`, `together_join_hint`, `together_create_page_desc`, `together_join_page_desc`.
- Uji: Beranda > filter > Buat room / Gabung room membuka halaman dengan mode yang benar; tombol Back kembali ke Beranda; pemutar penuh tidak lagi punya tombol Dengar bareng.

### Lanjutan: keadaan menyambung didesain ulang, banner dan lembar lama dihapus
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

- `TogetherScreen.kt` > `PendingPage` (baru): menyambung, menunggu persetujuan, dan menyambung ulang kini halaman kartu (spinner di lingkaran, judul, penjelasan, kartu kode room, tombol merah Keluar; host yang menyambung ulang melihat "Tutup room"). 6 string baru (EN + ID): `together_creating_page_desc`, `together_connecting_title`, `together_connecting_page_desc`, `together_waiting_title`, `together_reconnecting_title`, `together_reconnecting_page_desc`.
- DIHAPUS: `TogetherBanner` (banner kecil di pemutar penuh), seluruh lembar lama (`TogetherSheetContent`, `StartContent`, `RoomContent`, dst.), dan `PlayerSheets.together()`.
- Dipertahankan: toast jawaban host atas saran lagu dan toast kontrol tamu untuk host, dipindah ke `TogetherToasts(model)` (tanpa tampilan, dipasang di tempat banner dulu).
- Tautan gabung (`/t/<kode>`) tidak lagi membuka lembar: kini membuka halaman `/together` dengan kode terisi di kolom (mode Gabung).
- HILANG bersama banner (belum ada penggantinya): pil reaksi "Dina 🔥" 3 detik di pemutar penuh dan hitungan permintaan gabung/saran di pemutar. Masih ada di halaman room.
- KEMBALI (versi baru): peringatan di slot status di bawah bar seek pemutar penuh (menggantikan "Memuat/Dijeda" selama ada peringatan). Urutan: menyambung ulang; tamu tidak sinkron (+ tombol "Sinkron lagi"; baris naik jadi 36 dp, animasi 300 ms); tamu lagu tidak tersedia; koneksi lemah. Titik merah = peringatan, abu = info. `rememberTogetherNotice` + `TogetherNoticeLine` di `TogetherSheet.kt`; string baru `together_unavailable_short`. Disembunyikan di panggung video (baris status memang terlipat di sana).
- Uji: buat room di jaringan lambat (halaman menyambung), gabung ke room dengan persetujuan (halaman menunggu), matikan data lalu hidupkan (menyambung ulang); buka tautan /t/<kode> dari luar aplikasi.

### Ganti tab utama tanpa animasi
DITULIS, belum dikompilasi. `shell/PageTransition.kt`: berpindah antar `/`, `/search`, `/library`, `/downloads` (bilah bawah) kini langsung tukar (tanpa fade/skala/geser), supaya ringan dan tidak lag. Masuk ke halaman dalam (mis. Beranda > Dengar bareng, Pustaka > Podcast) dan kembali tetap beranimasi seperti biasa. Animasi gulir tidak disentuh.

## 27. Fitur reaksi dihapus (28 Nov 2026)
DITULIS, belum dikompilasi/dijalankan di perangkat (sandbox tanpa Gradle). Menggantikan butir reaksi di bagian 26.

- Klien: `TogetherReactionKey`, `ClientMessage.React`, `ServerMessage.React`, `TogetherReaction`, `controller.react/reactions`, `TogetherModel.react/reactions`, `ReactionBar` (baris 6 emoji di halaman room), string `together_reactions` (en + in) dihapus. Foto/wajah anggota tetap ada.
- Server (`cloudflare/together`): `REACT_KEYS`, kasus `react` di validasi, `can`, dan penanganan di `room-logic.js`, serta batas laju `react`, dihapus. Server wajib dideploy ulang bersama klien baru; klien lama yang masih mengirim `react` ditolak sebagai pesan tak dikenal.
- Uji server: `node --test test/*.test.js` = 45 lulus, 1 gagal (`attachmentOf: bentuk lampiran`); kegagalan yang sama juga ada di zip asli sebelum perubahan ini, jadi bukan dari penghapusan reaksi.

## 28. Pengaturan room (host) digabung jadi satu entri + popup (28 Nov 2026)
DITULIS, belum dikompilasi/dijalankan di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.

- Sebelumnya di halaman room (host) ada dua baris terpisah: "Approve new people" dan "Shared control". Sekarang satu baris "Room settings" (ikon gerigi) yang membuka popup berisi dua saklar (`MvSettingSwitchRow`) + tombol Selesai. Saklar langsung berlaku (`model.setApproval` / `model.setShared`), tanpa tombol simpan.
- Dipilih popup (bukan halaman sendiri) karena isinya hanya dua saklar. Bila nanti pengaturannya bertambah banyak, entri yang sama bisa diarahkan ke halaman penuh tanpa mengubah baris di halaman room.
- Daftar permintaan gabung dan saran lagu tetap di kartu host (butuh keputusan cepat), tidak dipindah ke popup.
- Berkas: `ui/together/TogetherSheet.kt` (`HostControls`, `HostSettingsDialog` baru). String baru (en + in): `together_room_settings`, `_hint`, `_done`, `together_approval_label`, `together_shared_label`. String lama `together_approval_on/off` dan `together_shared_on/off` tidak dipakai lagi (belum dihapus).
- Popup memakai pola `MvConfirmDialog` (Dialog + `mvPopIn` + `mvPopupSurface`).

---------------------------------------------------------------------------------------------------

## 29. Kontrol bersama DICABUT: tamu tidak bisa mengatur lagu (28 Nov 2026)
DITULIS, belum dikompilasi/dijalankan di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`.

Permintaan pemilik: hapus fitur yang membuat tamu bisa mengatur lagu. Yang dicabut adalah seluruh "Kontrol bersama" (bagian 23). Bagian 23 tetap di sini hanya sebagai riwayat.

**Perilaku sekarang (kembali ke v1):** hanya host yang menentukan apa yang didengar. Tamu yang menjeda/melanjutkan/menggeser/ganti lagu sendiri langsung keluar sinkron (banner "Tidak sinkron" + tombol "Sinkron lagi"); tidak ada yang dikirim ke host.

**Server (`cloudflare/together`)**
- `protocol.js`: pesan `mode` dan `ctl` serta `CTL_ACTS` dihapus (klien lama yang mengirimnya mendapat `bad_msg`).
- `room-logic.js`: `#mode`, `#ctl`, kolom `shared`, batas laju `LIMITS.guest.ctl`, bucket `bc`, aksi `mode`/`ctl` di `can()`, dan `shared` di `welcome`/`snapshot`/`restore` dihapus. Snapshot lama yang masih memuat `shared` diabaikan dengan aman.

**Klien Kotlin (`shared/.../together`)**
- `TogetherProtocol.kt`: `TogetherControlAction`, `ClientMessage.SetShared`/`Control`, `ServerMessage.Mode`/`Control`, dan `Welcome.shared` dihapus.
- `TogetherSession.kt`: `InRoom.shared`, penanganan `Mode`, dan `TogetherControlEvent` dihapus.
- `TogetherController.kt`: `pendingCtl`, `onMode`, `onControl`, `onUserDeviation`, `onTrackDeviation`, `requestControl`, `ctlSatisfied`, `giveUpPendingCtl`, `setShared`, `controlEvents`, dan konstanta `CTL_*` dihapus. Semua penyimpangan tamu kini langsung memanggil `markOutOfSync()`.
- `LegalDocs.kt`: kalimat tentang kontrol bersama dihapus.

**Android**
- `TogetherModel.kt`: `setShared`, `controlEvents`. `TogetherSheet.kt`: saklar di popup "Pengaturan room" (kini hanya persetujuan orang baru) dan toast "Dina menjeda". `TogetherScreen.kt`: catatan untuk tamu.
- String dihapus (en + in): `together_shared_*` (5) dan `together_ctl_*` (6). Teks `together_room_settings_hint` diubah.

**Sengaja TIDAK dicabut:** "Saran lagu dari tamu" (tamu mengusulkan, host menyetujui). Di situ host tetap yang memutuskan. Bila itu juga mau dicabut, katakan.

**Uji:** `npm test` di `cloudflare/together`: 45 lulus, 1 gagal (`attachmentOf: bentuk lampiran`, kolom `pending: false`). Kegagalan itu sudah ada di zip asli, tidak terkait perubahan ini. Kotlin/Android belum dikompilasi. Uji manual: tamu jeda/geser/ganti lagu = "Tidak sinkron"; host tetap bisa mengatur semuanya; Pengaturan room hanya berisi satu saklar.

---------------------------------------------------------------------------------------------------

## 30. Kontrol pemutar tamu dikunci (28 Nov 2026)
DITULIS, belum dikompilasi/dijalankan di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`.

Permintaan pemilik (dari rekaman layar): selama jadi tamu di room, tombol putar/jeda, sebelumnya/berikutnya, dan bar progres tidak bisa dipakai. Diredupkan seperti di rekaman, dan aksinya benar-benar ditolak (bukan hanya disembunyikan).

**Dua lapis**
1. **Gerbang** di `PlaybackHost`: `dispatch()` (jalur aksi pengguna: UI, notifikasi, sesi media/headset/Bluetooth) membuang aksi yang dikunci selama `transportLocked`. Jalur baru `dispatchSystem()` TIDAK dikunci: dipakai perintah dari room (`TogetherModel.player.dispatch`) dan jeda siklus hidup layanan (`PlaybackService.onTaskRemoved`/`onDestroy`). Audio focus / headset dicabut memakai `SystemEvent`, jadi tidak ikut terkunci.
2. **Tampilan**: komponen diberi parameter `enabled` (bawaan true): `MvToggleControl`, `MvPlayPauseButton`, `MvRepeatToggle`, `MvFullControls(locked)`, `MvMiniPlayer(controlsLocked)`; `MvSeekBar` yang sudah punya `enabled` kini meredupkan trek. Dipasang di pemutar penuh, kartu mini player, dan kontrol mode ambient lewat `rememberGuestLocked()` (`TogetherSheet.kt`).

**Yang dikunci** (`isGuestLockedAction`, `shared/.../together/TogetherGuestLock.kt`): `Pause`, `Resume`, `TogglePlayPause`, `Next`, `Previous`, `Seek`, `PlayQueueItem`, `ToggleShuffle`, `CycleRepeat`.
**Sengaja tidak dikunci:** `Stop` (geser tutup = keluar room), `Retry`, `PlayQueue` (memutar lagu lain dari Cari/Pustaka: tamu jadi "Tidak sinkron" dan bisa "Sinkron lagi"), timer tidur, crossfade, volume, sukai lagu.

**Kapan terkunci:** `TogetherModel.guestLocked` = status `InRoom` atau `Reconnecting` dengan peran Guest. Terbuka lagi saat keluar room, room ditutup, atau tamu dijadikan host (peran berubah).

**Berkas:** baru `TogetherGuestLock.kt` + `TogetherGuestLockTest.kt`; ubah `PlaybackHost.kt`, `PlaybackService.kt`, `TogetherModel.kt`, `PlayerControls.kt`, `SeekBar.kt`, `FullPlayer.kt`, `MiniPlayer.kt`, `MiniDock.kt`, `AmbientMode.kt`, `TogetherSheet.kt`. Tanpa string baru.

**Keterbatasan / cek di perangkat**
- Mode gelembung/disc mini player: gestur (ketuk, ketuk 2x = berikutnya) tidak diredupkan, tetapi aksinya dibuang gerbang, jadi tidak berefek.
- Tombol di notifikasi/layar kunci tetap tampak aktif, namun ditekan pun tidak berefek.
- Geser di sampul mode ambient (`MvAmbientCover.onSeek`) tidak diredupkan; aksinya dibuang gerbang.
- Uji: tamu masuk room: tombol acak/sebelumnya/putar/berikutnya/ulang dan bar progres redup dan tidak merespons; notifikasi jeda tidak berefek; host jeda: tamu ikut jeda; tamu keluar room: semua normal lagi. Host sendiri tidak terpengaruh.

---------------------------------------------------------------------------------------------------

## 31. Status tahap F: login terhubung ke Listen Together (28 Nov 2026)
DITULIS, belum dikompilasi/dijalankan di perangkat dan TIDAK ADA tes yang dijalankan (permintaan pemilik: tanpa tes). Satu-satunya pemeriksaan: `node --check` (sintaks) pada `auth.js` dan `room.js`. Bangun dengan `./gradlew :androidApp:assembleDebug`; server perlu dideploy ulang (`cd cloudflare/together && npx wrangler deploy`).

### 31.1 Alur
1. Klien yang login (Firebase `currentUser`) dan tidak memilih "tamu" memakai identitas akun: nama = nama depan profil, foto = foto profil. `deviceId` tetap dikirim (kunci sambung-ulang).
2. Saat soket terbuka, controller mengambil ID token segar (`getIdToken(false)`; batas tunggu 6 dtk) dan mengirimnya di `hello.idToken`. Token gagal/lambat = `hello` tanpa token (masuk sebagai tamu, nama sama).
3. `room.js` memverifikasi token (`auth.js`): tanda tangan RS256 dengan JWKS Google, `iss`/`aud` = `FIREBASE_PROJECT_ID`, `exp`, `iat`, `sub`. Lolos = anggota berisi `uid` + `avatar` (klaim `picture`, https, maks. 300 karakter); `members[].acct = true`.
4. Token tidak sah = `err auth` + tutup 1008. Klien mencoba SEKALI lagi dengan token baru (`getIdToken(true)`), lalu `Failed("auth")` (teks `together_fail_auth`). Keputusan T-1: ditolak, bukan diam-diam jadi tamu.
5. Server tanpa `FIREBASE_PROJECT_ID` mengabaikan token (semua tamu). `GET /v1/together/health` memuat `"auth":true` bila login aktif (cara cek setelah deploy).

### 31.2 Server (`cloudflare/together`)
- Baru `src/auth.js`: `verifyFirebaseIdToken(token, projectId, {fetchJwks, now})` -> `{uid, name?, picture?}`. JWKS di-cache 1 jam per isolate (+ cache tepi Cloudflare); `kid` tak dikenal = satu unduh ulang (maks. tiap 60 dtk). Tanpa service account/rahasia.
- `protocol.js`: `hello.idToken` diteruskan (panjang maks. `MAX_TOKEN_CHARS` = 4096, lebih = `auth`); `deviceId` dilarang memuat `:` (awalan `u:` dipakai server untuk kunci akun); `publicMember` memuat `acct` dan `avatar`.
- `room.js`: memanggil `verifyFirebaseIdToken` hanya untuk `hello` pada soket yang belum `joined`.
- `room-logic.js`: `LIMITS.account` (hanya batas laju per anggota; saran lagu 0,5/dtk lonjakan 5, lainnya sama dengan tamu); `hostUid`; lampiran soket menyimpan `uid` dan `avatar` (tetap di bawah 2 KB).
- `router.js`: `health` memuat `auth: true` bila variabel terisi. `wrangler.toml`: `[vars] FIREBASE_PROJECT_ID = "musicverse-app"` (ID proyek itu publik).
- Tes lama `protocol.test.js` ("idToken diabaikan") diubah sesuai perilaku baru (tidak dijalankan). Tes baru untuk fase F BELUM ditulis.

### 31.3 Klien
- `TogetherSession.kt`: `TogetherAccountInfo(displayName, photoUrl)` dan `TogetherIdentity.withAccount(info)`. KDoc `TogetherIdentity` diperbarui: `memberId` TETAP `deviceId` (bukan `uid` seperti rencana bagian 17.1), karena server membaca `uid` dari token terverifikasi, bukan dari klaim klien, dan membuka room dari dua ponsel milik satu akun tidak boleh saling menggantikan.
- `TogetherController.kt`: parameter `idToken: suspend (forceRefresh) -> String?`; `handleOpen` kini mengambil token lalu mengirim `hello` (di coroutine); `onAuthRejected()` (coba ulang sekali); `FAIL_AUTH`; `TogetherConfig.tokenTimeoutMs`.
- `TogetherModel.kt`: parameter `account` (StateFlow profil) dan `idToken`; `useAccount` + `setUseAccount()` (disimpan di `mv2:together:useAccount:v1`; bawaan hidup); identitas dihitung tiap sambungan.
- `MusicVerseApp.kt`: `account` = `accountAuthModel.ui` dipetakan (nama: displayName, lalu bagian depan email) dan `idToken` = `FirebaseAuth.currentUser.getIdToken(force)`.
- `ui/together/TogetherScreen.kt`: halaman mulai menampilkan baris akun (foto + nama depan + keterangan) menggantikan kolom nama + emoji, dengan tautan "Masuk sebagai tamu saja" / "Pakai akunku (Nama)". `MemberAvatar`: foto profil (cincin aksen untuk host) + centang kecil untuk `acct`.
- String baru (en + in): `together_acct_hint`, `together_acct_use_guest`, `together_acct_use_account`, `together_acct_badge`, `together_fail_auth`. `LegalDocs.kt`: satu kalimat tentang akun di bagian Listen Together (bahasa Inggris saja, seperti dokumen lainnya).

### 31.4 Fitur khusus akun yang dikerjakan
- **Pemulihan host lewat akun:** server menyimpan `hostUid` (uid host berakun). Akun itu masuk lagi (ponsel baru / app ditutup, `hostToken` hilang) dan SAAT ITU tidak ada host tersambung -> langsung jadi host. Bila host masih tersambung, ia masuk sebagai tamu (tidak menendang host hidup). `transfer` mengganti `hostUid` ke host baru (tanpa akun = kosong), jadi bekas host tidak bisa merebut balik.
- **Kick lintas perangkat:** host mengeluarkan anggota berakun -> `deviceId` DAN `u:<uid>` masuk daftar larangan. Akun yang sama tidak bisa masuk lagi dari ponsel lain. Persetujuan gabung (`admitted`) juga dikenali per akun.
- **Saran lagu lebih longgar** untuk akun (batas laju per anggota).

### 31.5 Keterbatasan / hal yang perlu diketahui
- Foto yang dilihat anggota lain = foto dari token Firebase (foto Google). Foto kustom yang diunggah di profil MusicVerse ada di R2 di balik login, jadi tidak ikut. Nama dikirim klien (tidak diverifikasi, sama seperti nama tamu); yang terverifikasi hanya `acct` dan foto.
- Foto/nama di token baru berubah setelah token diperbarui Firebase; foto lama bisa tampil sampai sambungan berikutnya.
- Satu akun di dua ponsel bisa berada di satu room sebagai dua anggota (sambung-ulang dikunci `deviceId`).
- `getIdToken(false)` butuh jaringan bila token hampir habis; token tidak didapat dalam 6 dtk = masuk sebagai tamu (nama akun, tanpa penanda akun/foto, tanpa pemulihan host).
- Belum dikerjakan (usul 17.3): room "hanya akun", daftar teman/undangan, riwayat pribadi, akun diblokir, batas room/umur lebih longgar untuk host berakun (batas tingkat room hanya dibaca dari `LIMITS.guest`).
- Belum ada tes untuk `auth.js`, pemulihan host, dan kick per akun.

### 31.6 Deploy dan uji manual (urutan usul)
1. `cd cloudflare/together && npx wrangler deploy`; buka `/v1/together/health`: harus memuat `"auth":true`.
2. Build app; login Google di Akun. Beranda > Dengar bareng > Buat: baris akun (foto + nama depan) muncul; buat room.
3. Ponsel kedua tanpa login gabung: anggota 1 tampil dengan foto + centang, anggota 2 dengan emoji/inisial tanpa centang.
4. Host tutup app (tanpa menutup room) dalam 60 dtk lalu buka lagi dan gabung dengan kode: harus jadi host lagi (tanpa `hostToken`).
5. Host mengeluarkan tamu berakun; tamu itu mencoba masuk dari akun yang sama di ponsel lain: harus ditolak (`kicked`).
6. Matikan "pakai akun" (tautan "Masuk sebagai tamu saja"): anggota tampil sebagai tamu walau sedang login.
7. Uji token ditolak (mis. ubah `FIREBASE_PROJECT_ID` di Worker): klien mencoba sekali lagi lalu menampilkan "Login-mu tidak bisa diverifikasi".


## 32. Fitur akun tahap F lanjutan (28 Nov 2026)
DITULIS, belum dikompilasi/dideploy. Server: `node --check` + uji asap manual (45+ tes lama tetap sama; 1 gagal lama `attachmentOf` belum diperbaiki). Tes baru belum ditulis.

- **Room "hanya akun":** `settings.accountsOnly` (host berakun saja; host tanpa akun dijawab `err need_account`, tidak fatal). Menyalakan = tamu tanpa akun yang sudah di dalam/menunggu dikeluarkan (`closed accounts_only`, tidak masuk daftar larangan); tamu baru tanpa token terverifikasi ditolak `accounts_only`. Host (token/pemulihan) tidak terkena. Disimpan di snapshot; ikut `welcome` dan siaran `settings`. `settings` kini boleh membawa `approval` dan/atau `accountsOnly` (klien lama yang hanya mengirim `approval` tetap jalan).
- **Batas room lebih longgar untuk host berakun:** `LIMITS.account.room` = 12 anggota, umur 24 jam (tamu: 8, 12 jam). Berlaku selama `hostUid` terisi (`roomLimits()`); serah host ke tamu mengembalikan batas tamu.
- **Akun diblokir:** variabel Worker `BLOCKED_UIDS` (uid dipisah koma). Uid terblokir ditolak di `hello` (`closed blocked`), jadi tidak bisa jadi host maupun tamu. Tanpa Firestore. `deploy-together.sh` meneruskan `BLOCKED_UIDS` dari lingkungan; harus diisi lagi tiap deploy.
- **Klien:** `ClientMessage.Settings(approval?, accountsOnly?)`, `Welcome/Settings/InRoom.accountsOnly`, `TogetherController.setAccountsOnly`, saklar "Hanya akun" di popup pengaturan room (muncul bila host berakun), pesan `accounts_only`/`blocked` (en + in).
- **Belum:** daftar putih akun, daftar teman/undangan, riwayat pribadi (menunggu fitur teman). Server wajib dideploy ulang bersama klien baru.

### 32.1 Host menambah playlist ke antrean room (29 Nov 2026)
DITULIS, belum dikompilasi/diuji. `TogetherController.addToQueueAsHost(tracks)`: hanya host; membuang lagu lokal dan yang sudah di antrean, maks. `MAX_HOST_ADD` = 100; tiap lagu `UserAction.AddToQueue(End, fromSearch = true)` (perintah biasa, bukan `remote`), jadi lagu yang sedang jalan, posisi, dan jeda/putar tidak berubah; antrean baru ikut ke tamu lewat `state`. Menu: `TogetherSuggestAction` kini menampilkan "Tambah playlist ke antrean room" untuk HOST (playlist saja; semua menu playlist yang sudah memakainya ikut). Lagu satuan memakai entri "Tambah ke antrean" yang sudah ada di menu lagu (cara kerjanya sama), tidak digandakan. Tidak ada perubahan server.

## 33. Obrolan room (29 Nov 2026)
DITULIS, belum dikompilasi/dideploy/diuji; tes baru belum ditulis. Server uji asap manual (kirim, batas laju, matikan/nyalakan, riwayat untuk yang baru masuk); tes lama sama seperti sebelumnya (49 lulus, 1 gagal lama `attachmentOf`).
- **Protokol:** klien `{t:"chat", text}` (dirapikan server: karakter kontrol jadi spasi, maks. 300 titik kode, kosong ditolak diam-diam). Server menyiarkan `{t:"chat", n, from, name, text, ts}` ke SEMUA anggota penuh, termasuk pengirim (tidak ada tampilan optimistis). `settings` boleh membawa `chat: bool` (host). `welcome` memuat `chat` (hidup?) dan `chatLog` (20 pesan terakhir) bila ada.
- **Server:** `RoomLogic.chat/chatSeq/chatLog`. Batas laju per anggota `LIMITS.*.chat` = lonjakan 4 lalu 1 pesan tiap 2 dtk (kelebihan dijawab `err rate`, diabaikan klien). `chat` mati: `err chat_off` (tidak fatal) dan riwayat dibuang. `chat` disimpan di snapshot SQL; `chatLog` HANYA di memori (hilang bila DO tidur atau room ditutup). `chatSeq` ikut reset bila DO tidur, jadi `n` hanya untuk tampilan, bukan kunci unik. Anggota yang menunggu persetujuan tidak bisa mengobrol. Pembatas biaya tetap: satu pesan = satu request masuk + satu siaran per anggota.
- **Klien:** `TogetherChatMessage`, `ClientMessage.Chat`, `ServerMessage.Chat`, `Welcome.chat/chatLog`, `InRoom.chatEnabled`; `TogetherController.chat/chatUnread/sendChat/setChatOpen/setChatEnabled` (daftar maks. `TOGETHER_MAX_CHAT_LOG` = 100, dikosongkan saat keluar room; welcome tanpa riwayat mempertahankan daftar yang ada). UI: kartu "Obrolan" di halaman room (hitungan pesan baru di petunjuk) membuka dialog obrolan (`TogetherChat.kt`); saklar "Obrolan" di pengaturan room host.
- **Perbaikan yang ikut:** `TOGETHER_MAX_MEMBERS` klien 8 -> 12. Sebelumnya daftar anggota >8 (room host berakun, batas 12 dari bagian 32) ditolak parser klien.
- **Belum / sengaja tidak ada:** laporan, riwayat permanen. (Bisukan per anggota, tautan/gambar, balasan/reaksi, dan notifikasi sistem sudah ada: bagian 33.1.) Server wajib dideploy ulang bersama klien baru; klien lama mengabaikan pesan `chat` (dibuang parser) dan tidak punya UI-nya.

### 33.1 Obrolan lanjutan: bisukan anggota, tautan/gambar, balasan, reaksi, notifikasi (29 Nov 2026)
DITULIS, belum dikompilasi/dideploy/diuji (permintaan pemilik: tanpa tes apa pun; tes baru tidak ditulis, tes lama tidak dijalankan). Server wajib dideploy ulang bersama klien baru; klien lama mengabaikan bidang baru (`att`, `re`, `reacts`, `mid`, `muted`) dan pesan `react`, dan pesan berisi tautan-saja dibuang parser lamanya (teks kosong).

**Protokol (server `protocol.js` + `room-logic.js`, klien `TogetherProtocol.kt`):**
- `mute` (host): `{t:"mute", id, muted}`. Server menyimpan identitas yang dibisukan (`deviceId` dan `u:<uid>`, maks. 32) di `RoomLogic.muted`, ikut `snapshot()`, jadi sambung ulang / ganti ponsel tidak melepas bisu. Yang dibisukan: `chat` dan `react` dijawab `err muted` (tidak fatal). Tetap bisa membaca dan mendengarkan. Host tidak bisa dibisukan; serah host melepas bisu pewarisnya. Daftar anggota (`welcome`/`members`) memuat `muted:true` hanya bila dibisukan.
- Tautan/gambar: `chat` boleh membawa `link` (string https, maks. 500, tanpa spasi/kontrol, tanpa userinfo). Server menentukan jenis (`att:{k:"image"|"link", url}`; gambar = jalur berakhiran jpg/jpeg/png/gif/webp/avif). Teks boleh kosong bila ada `link`. Server TIDAK mengambil tautan itu. Klien memisahkan tautan https pertama dari teks (`splitChatLink`) supaya tautan panjang tidak terpotong batas 300 karakter teks.
- Balasan: `chat.reply = mid`. Server mencari pesan itu di `chatIdx` (200 pesan terakhir, hanya memori) lalu menyalin `re:{mid,name,text<=80,k?}`; kutipan tak bisa dipalsukan klien, rujukan tak ditemukan diabaikan (pesan tetap terkirim tanpa kutipan).
- Reaksi: `{t:"react", mid, emoji}` (toggle). Emoji harus salah satu dari 6 (`REACTIONS` di server = `TOGETHER_REACTIONS` di klien: jempol, hati, tawa, kaget, sedih, api). Siaran selisih `{t:"react", mid, emoji, from, on}` ke semua; pesan di `chatLog` untuk anggota baru memuat `reacts:{emoji:[idAnggota]}`. Laju memakai bucket `other`. Reaksi pada pesan di luar `chatIdx` (server tidur / terlalu lama) diabaikan.
- Setiap pesan kini punya `mid` (id pendek dari server). Tanpa `mid` (server lama) UI tidak menawarkan balasan/reaksi.
- `chatIdx` dan reaksi hanya di memori: hilang bila DO tidur atau room ditutup (sama seperti `chatLog`). Mematikan obrolan membuang keduanya.

**Klien:**
- `TogetherChatMessage` + `mid`, `attachment`, `reply`, `reactions` (semua berdefault, jadi pemanggil lama tetap valid); tipe baru `TogetherChatAttachment/Kind`, `TogetherChatQuote`; `TogetherMember.muted`.
- `TogetherController`: `sendChat(text, replyTo)` (menolak bila dibisukan), `sendReaction`, `setMuted`, `chatIncoming` (siaran langsung pesan orang lain, bukan riwayat), `isChatOpen`. `TogetherModel` meneruskan semuanya.
- UI `TogetherChat.kt`: ketuk gelembung = baris reaksi + "Balas"; chip reaksi di bawah gelembung (punyamu berbingkai aksen); bilah "Membalas ..." di atas kolom ketik; kutipan di dalam gelembung. Tautan = kartu domain, ketuk = buka di peramban (`LocalUriHandler`). GAMBAR TIDAK DIMUAT OTOMATIS: kartu penampung "Ketuk untuk menampilkan gambar", baru setelah diketuk diambil lewat Coil (alasan: memuat gambar membuka alamat IP penerima ke situs pengirim). Gagal dimuat = jatuh ke kartu tautan. Yang dibisukan melihat catatan, tanpa kolom ketik.
- `TogetherScreen.kt`: popup kelola anggota (host) + aksi "Bisukan/Lepas bisu" (ikon `PlayerIcons.VolumeX/Volume2`); lencana speaker dicoret merah di avatar anggota yang dibisukan.
- Notifikasi sistem `together/TogetherChatNotifier.kt` (didaftarkan di `MusicVerseApp` di samping `TogetherRequestNotifier`): satu notifikasi per room, diperbarui (gaya kotak masuk, maks. 5 baris, ringkasan "N pesan baru"), kanal baru `mv_together_chat` (penting tinggi). Muncul untuk pesan orang lain bila layar obrolan tertutup, atau app tidak di depan; tidak muncul bila obrolan terbuka dan app di depan. Dibuang saat hitungan belum dibaca kembali 0 (obrolan dibuka / keluar room). Izin notifikasi ditolak = diam. Ketukan membuka halaman room.
- String baru (EN + ID): `together_chat_reply*`, `together_chat_attach_*`, `together_chat_image_*`, `together_chat_link_open`, `together_chat_muted_*`, `together_mute*`, `together_unmute*`, `together_member_muted`, `together_notif_chat_*`; `together_chat_placeholder` diubah ("...atau tempel tautan").

**Belum / sengaja tidak ada:** mengirim gambar dari galeri (server tanpa penyimpanan; hanya tautan gambar), pratinjau judul halaman tautan (butuh server mengambil URL), balas langsung dari notifikasi, melompat ke pesan yang dikutip, daftar reaksi per orang (hanya jumlah), bisukan lokal (sembunyikan pesan seseorang hanya di ponselku), pengaturan terpisah untuk mematikan notifikasi obrolan (matikan lewat kanal di pengaturan sistem).

**Uji manual (urutan usul):** (1) deploy server, build app. (2) Host + 2 tamu: host bisukan tamu A -> avatar A berlencana, A melihat catatan dibisukan dan tak bisa mengetik; A keluar-masuk lagi -> tetap bisu; host lepas bisu -> A bisa mengetik. (3) Tempel `https://contoh.com/foto.jpg` -> penerima melihat kartu "Ketuk untuk menampilkan gambar", belum ada permintaan jaringan; ketuk -> gambar muncul; tautan biasa -> kartu domain. (4) `http://...` / `javascript:...` tidak jadi lampiran (tetap teks biasa, tidak jadi tautan). (5) Ketuk gelembung -> reaksi dan Balas; dua anggota memberi reaksi sama -> jumlah 2; ketuk lagi mencabut. Anggota baru masuk melihat reaksi pesan lama. (6) Balas pesan -> kutipan tampil di semua ponsel. (7) Tamu ke latar belakang, anggota lain mengirim pesan -> satu notifikasi, pesan berikutnya memperbarui notifikasi yang sama; buka obrolan -> notifikasi hilang. (8) Serah host ke anggota yang sedang dibisukan -> bisunya lepas.

## 34. Mulai bareng, cap jam host, nudge proporsional (29 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Server perlu `npx wrangler deploy` (ada pesan baru `ready` + bidang `hs`); `npm test` di `cloudflare/together` lulus (55 tes). Ide-idenya (menunggu semua tamu siap sebelum mulai, koreksi kecepatan halus) terinspirasi dari membaca cara kerja Metrolist, tetapi KODE ditulis sendiri (Metrolist berlisensi GPL-3.0; berkas ini tidak menyalin kodenya).
**Protokol (kompatibel mundur, `PROTOCOL_VERSION` tetap 1)**
- Klien -> server `ready {tid}` (hanya tamu): "lagu `tid` sudah dimuat". Server meneruskannya HANYA ke host: `ready {tid, from}`. Tidak disiarkan; memakai ember laju `other`.
- `state` dari host boleh membawa `hs` (jam server menurut host saat posisi diambil). Server meneruskannya apa adanya dan menyimpannya di state gabungan.
**Mulai bareng (host, `TogetherController`)**
- Lagu BARU dimulai + ada tamu + host memang sedang memutar + bukan lagu lokal + bukan lanjut otomatis di akhir lagu (`hostNearEnd`, < 4 dtk) -> `HostBarrier`: host menjeda pemutarnya sendiri dan mengabarkan `playing=false` (lewat `hostSigOf`), tamu memuat lagu dalam keadaan jeda di awal lalu mengirim `ready`. Semua tamu yang ada siap (atau `barrierTimeoutMs` = 5 dtk, atau tamu yang ditunggu keluar) -> host `Resume`; state "memutar" terkirim lewat snapshot biasa begitu benar-benar berbunyi.
- Jeda pertama bisa kalah balapan dengan mulai-putar: dalam `barrierReassertMs` (1,5 dtk) host dijeda lagi; setelah itu "memutar" dianggap host menekan putar sendiri = barrier selesai.
- Tamu: `sendReady` sekali per lagu, dari (a) selesai memuat (`Playing`/`Paused`), (b) gagal memuat (agar host tak menunggu), (c) pemutar sudah memegang lagu room (lanjut otomatis).
- PENTING: tamu versi lama tidak mengirim `ready`, jadi tiap lagu baru host menunggu 5 dtk penuh. Perbarui semua perangkat.
**Cap jam host (`hs`)**
- Host mengambil `serverNow()` seketika setelah posisi. Tamu memakai `stampOf(state)`: `hs` bila tidak lebih baru dari cap server dan tidak lebih tua dari 3 dtk, selain itu cap server. Menghilangkan bias latency naik host.
**Koreksi drift**
- `DriftNudger` proporsional: selisih/15 dtk, dijepit ±1,5%, dibulatkan kelipatan 0,25% (agar kecepatan mesin tak diubah tiap detik), mulai di 50 ms, berhenti di 20 ms. `seek` hanya di atas 750 ms. Tamu yang sedang JEDA di-`seek` bila selisih >= 150 ms (`pausedSeekThresholdMs`) tepat sebelum lanjut.
**Tidak dikerjakan:** laporan drift dihitung server (diganti cap jam host), nomor generasi untuk membatalkan pekerjaan async tamu (pemuatan sudah dijaga `loadingTrackId` + masa tenggang 10 dtk), `requestSync` ke server (tamu memakai `roomState` terakhir lewat `resync()`).
**Uji:** (1) host + 1-2 tamu, host ganti lagu: host diam sebentar (< 1-2 dtk), lalu semua mulai hampir bersamaan, tamu tidak `seek` setelah muat; (2) tamu dengan jaringan lambat: host menunggu paling lama 5 dtk; (3) lanjut otomatis di akhir lagu: tanpa jeda tambahan; (4) host jeda/lanjut/geser seperti biasa; (5) tamu keluar saat ditunggu: host tidak menunggu sia-sia.

## 35. Kemampuan (caps), restart server, volume host, laporan debug, barrier 15 dtk (29 Nov 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. `npm test` di `cloudflare/together` lulus (60 tes). Server perlu `npx wrangler deploy`. Semua kode ditulis sendiri; Metrolist (GPL-3.0) hanya dibaca daftar fiturnya, tidak ada kode yang disalin.
**1. Negosiasi kemampuan (`caps`), menggantikan peringatan di bagian 34 soal tamu lama**
- `PROTOCOL_VERSION` tetap 1. Klien mengirim `hello.caps` (`ready`, `hs`, `vol`, `restart`); server menjawab `welcome.caps` (daftar yang sama) dan menyertakan `caps` tiap anggota di `members`. Server membersihkan `caps` (huruf kecil/angka/_ , maks. 16 karakter, maks. 8, tanpa kembar). Tersimpan di lampiran soket (selamat dari hibernasi).
- Host hanya menunggu (barrier) tamu yang punya `ready`, dan hanya bila server punya `ready`. Tamu lama / server lama dilewati: host tidak lagi menunggu penuh untuk pesan yang tak akan datang. Tamu tidak mengirim `ready` bila server tak punya `ready`.
- Server lama (tanpa `caps`) = fitur opsional mati, perilaku sama seperti sebelum bagian 34.
**2. Restart server**
- Server -> klien `restarting {retryMs}` (1-60 dtk) lalu tutup soket 1012 alasan `restart`. `Room.announceRestart(retryMs)` (RPC Durable Object). Cloudflare TIDAK memberi kabar sebelum deploy dan tidak ada daftar semua room, jadi fungsi ini belum dipanggil otomatis oleh apa pun; pemanggilnya (skrip/admin per room) belum ada.
- Klien juga menganggap kode tutup 1012/1001 dan alasan `restart` sebagai restart: sambung ulang setelah `retryMs` (bawaan 5 dtk) TANPA menambah `failedAttempts` dan tanpa backoff menumpuk; status `Reconnecting`. Sebelum pernah `welcome`, atau setelah 10 restart beruntun tanpa `welcome` (`maxRestartStreak`), diperlakukan sebagai putus biasa.
**3. Volume host (opsional, bawaan mati dua-duanya)**
- `state.vol` 0-100 (persen). Host: "Bagikan volume saya"; tamu: "Ikuti volume host" (layar room, di bawah tombol keluar). Yang dibaca/disetel adalah volume media SISTEM (`STREAM_MUSIC`), karena pemutar tidak punya volume tingkat pengguna (volume mesin dipakai ducking). Tamu: panel volume sistem muncul saat disetel.
- Host mengirim ulang state hanya setelah volume stabil satu detak (1 dtk), supaya menggeser slider tidak membanjiri room. State tanpa `vol` menghapus `vol` di server (menyalakan lalu mematikan berbagi bekerja). Tamu baru yang masuk menerima volume terakhir lewat `welcome.state`. Hanya diterapkan saat nilainya berubah; tamu yang mengubah volume sendiri tidak ditimpa sampai host mengubahnya lagi, dan itu bukan "Tidak sinkron".
**4. Laporan debug**
- Layar room: tombol "Salin laporan debug" -> papan klip. Isi: perangkat/versi, protokol, caps, status, jam (offset/rtt), jumlah anggota (peran + caps saja), 300 baris catatan (buka/tutup, welcome, state kirim/terima, barrier, koreksi drift, sync otomatis, restart). TIDAK memuat token, kode room, nama anggota, atau judul lagu.
**5. Barrier**: `barrierTimeoutMs` 5 -> 15 dtk (tamu streaming yang lambat tidak lagi tertinggal di awal lagu). Karena tamu/server lama tidak lagi ditunggu (butir 1), nilai besar tidak menambah jeda untuk mereka.
**Uji**: (1) host baru + tamu lama: host tidak menunggu; (2) tamu baru dengan jaringan lambat: host menunggu sampai ~15 dtk; (3) matikan jaringan server/restart lokal `wrangler dev`: klien menyambung lagi tanpa "Gagal"; (4) volume: host geser slider, tamu (opsi menyala) ikut dalam ~2 dtk, tamu yang mematikan opsi tidak berubah; (5) salin laporan debug dan periksa tidak ada kode room/nama.
**Tidak dikerjakan**: pemanggil otomatis `announceRestart`; tes controller dengan transport palsu (belum ada kerangka tes controller; hanya tes protokol Kotlin + Node).

## Halaman room didesain ulang: pemutar ringkas + avatar baris + chat dominan (19 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.
- `ui/together/TogetherScreen.kt` `RoomPage` ditulis ulang: satu kolom tanpa kartu bertumpuk (tidak menggulir). Urutan: `RoomHeader` (kembali, judul + kode room, menu titik tiga) -> `NowPlayingStrip` (sampul, status, waktu, judul, artis, garis progres) -> catatan keadaan -> `RoomChip` (Undang; Berikutnya untuk tamu; Kelola + angka untuk host) -> baris avatar (`MemberAvatar` lama) -> panel chat mengisi sisa layar.
- Chat tetap "segera hadir": panel + `ChatInputPlaceholder` (redup, tidak bisa diketuk). Tidak ada perubahan protokol/server.
- Dipindah ke popup: kode room/salin/bagikan/QR (Undang), `QueueCard` (Berikutnya, tamu), `HostControls` (Kelola, host), volume + laporan diagnostik + Keluar/Tutup room (menu titik tiga). Popup kelola anggota (ketuk avatar) tetap.
- `TogetherModel`: `nowPlaying`, `nowPlayingActive`, `positionSeconds()` (dari `host.snapshot`). Posisi disampel 0,5 dtk hanya di `NowPlayingStrip`.
- String baru: together_invite, together_up_next, together_manage, together_menu, together_nothing_playing, together_state_playing/paused, together_chat_input_hint (EN + ID).
- Request lagu dari dalam room belum ada (saran lagu masih lewat Cari/Perpustakaan), jadi tidak ada tombolnya.
- Uji: host dan tamu; tidak ada lagu; jeda/putar; 1 vs banyak anggota (gulir samping); host dengan permintaan gabung (angka di Kelola); tablet; layar kecil (chat tidak boleh menyusut jadi nol).

## Mini player/disc disembunyikan di room + kontrol & animasi di pemutar room (19 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`. Menggantikan catatan "kontrol putar tetap di mini player" pada entri desain ulang di atas.
- `shell/MvChromeVisibility.kt`: penghitung baru `miniPlayerHidden` + `MvHideMiniPlayer()` (pola sama dengan `MvHideShellHeader`, aman untuk Crossfade).
- `shell/MvAppShell.kt`: di awal fungsi, `player` lokal = null bila `miniPlayerHidden` (menaungi parameter; MvMiniDock di layout sempit dan lebar, padding dok, dan `hasPlayer` ikut menganggap "tidak ada lagu"). Pemutar penuh tidak dibuka dari dok saat disembunyikan.
- `TogetherScreen.kt` `RoomPage` memanggil `MvHideMiniPlayer()`: mini player/disc hilang hanya selama di room (InRoom), kembali saat keluar atau di halaman Mulai/Menyambung.
- `NowPlayingStrip` kini punya tombol putar/jeda + berikutnya (`TogetherModel.togglePlayPause()/skipNext()`, jalur dispatch yang sama dengan mini player). Tamu terkunci (`guestLocked`): tombol redup dan tidak bisa diketuk; host dan room dengan kontrol tamu aktif bisa.
- Animasi (instan bila Kurangi gerakan; tidak ada yang berulang): sampul meluncur keluar/masuk searah saat lagu berganti; judul + artis naik bergantian (artis menyusul 40 ms); judul panjang bergeser lewat `MvMarqueeText` selagi diputar; label status memudar; ikon putar/jeda saling memudar; garis progres meluncur linear antar-sampel 0,5 dtk (langsung ke 0 saat lagu baru).
- Tidak ada tombol Sebelumnya di strip (ruang sempit); Sebelumnya/seek tersedia di pemutar penuh bila perlu. Arah luncur selalu "berikutnya" (lagu berganti dari host juga).
- Uji: host (putar/jeda/next), tamu terkunci (tombol redup), tamu kontrol aktif; keluar room = mini player muncul lagi; tablet/sidebar; ganti lagu dari host = sampul dan judul beranimasi; Kurangi gerakan aktif.

## Halaman request/tambah lagu + menu host sesuai fitur kita (19 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.
- `TogetherScreen.kt`: chip aksi kini: Berikutnya (tamu), **Minta lagu** (tamu, hanya bila `guestRequestsAllowed`) / **Tambah lagu** (host), **Permintaan** (host; angka = permintaan gabung + saran lagu, membuka `HostControls`), Undang.
- `SongRequestPage` (baru, di `TogetherScreen.kt`): halaman sendiri di dalam layar Together (`AnimatedContent` geser + `BackHandler`, BUKAN `AppRoute` baru, jadi tanpa ubah 5 berkas navigasi di shared). Kolom cari (jeda ketik 350 ms, min. 2 huruf) -> `DeezerApi.searchTracks(q, 20)` -> daftar sampul/judul/artis. Tamu: "Kirim" = `model.suggest(track)` (host memutuskan); host: "Tambah" = `model.addToRoomQueue`. Baris berubah jadi centang setelah terkirim/ditambahkan. Status: kosong / memuat / gagal / tidak ada.
- Menu titik tiga host: tiga setelan yang sudah ada jadi baris bercentang (setujui otomatis tamu baru, hanya akun, setujui otomatis saran lagu), dua setelan tetap bercentang tak bisa diubah (semua bisa mengontrol musik; anggota bisa minta lagu: ditentukan saat room dibuat, belum ada setter live), Keluarkan anggota (daftar), volume, diagnostik, Tutup room. Tamu: volume, diagnostik, Keluar.
- Tidak dibuat (belum ada di backend): nama room, tampil di Active rooms setelah room dibuat, kode baru, game Tebak Lagu. Berikutnya untuk host belum ada (`queueView` hanya terisi untuk tamu).
- Uji: tamu kirim request -> muncul di Permintaan host; host Tambah -> masuk antrean; duplikat -> toast; offline -> pesan gagal; Back dari halaman lagu kembali ke room (bukan keluar room); room dengan request dimatikan -> chip Minta lagu hilang.
