# Beranda personal menurut selera (artis + genre)

Status: kode ditulis dan ditinjau secara baca, BELUM dikompilasi dan BELUM dijalankan (tidak ada Kotlin/Gradle di
lingkungan penulisan). Jalankan `./gradlew :shared:testAndroidHostTest` (atau tugas tes `commonTest` yang biasa
dipakai) dan `spotlessCheck` sebelum dipakai.

## Cara kerja
`home/TasteProfile.kt` membangun profil selera dari data yang sudah ada di perangkat:

- Log putar: tiap putaran berbobot meluruh (paruh waktu 21 hari) jadi selera terkini menang atas selera lama.
  Skor per lagu diredam `ln(1 + x)` supaya satu lagu yang diulang 30 kali tidak mengalahkan artis dengan banyak lagu.
  Artis pendamping (feat.) bobotnya 0,4 dari artis utama.
- Riwayat cari: bonus kecil untuk artis yang namanya cocok dengan kata kunci yang pernah dicari.
- Judul playlist yang diputar ("Baru diputar"): kata penanda aliran (koplo, dangdut, indie, ...).
- Genre: `HomeFeedRunner.resolveTaste` mencari genre 6 artis teratas (lagu terbaru artis -> album -> genre album Deezer,
  cache 30 hari), lalu profil diperkaya.

Profil dianggap cukup bila log >= 8 putaran (`TASTE_MIN_PLAYS`). Di bawah itu Beranda sama persis dengan sebelumnya.

## Yang berubah di Beranda (profil cukup)
1. "Artis favorit" dan benih rekomendasi diurutkan menurut bobot terkini, bukan jumlah putaran seumur hidup
   (angka "N kali" tetap jumlah sebenarnya). Spanduk ikut karena memakai artis favorit.
2. Deretan bertanda (`ShelfDef.tags`) saling bertukar tempat menurut kecocokan dengan selera; deretan tanpa tanda
   (Rilis baru, Chart) tetap di posisinya supaya irama tata letak tidak rusak. Lihat `rankShelves`.
3. Dua bagian baru "More {genre} for you": lagu chart genre favorit yang BELUM pernah diputar. Tampil lewat
   `HomeBlock.Recommendation` yang sudah ada, tanpa komponen UI baru.

## Tambahan (putaran 2)
4. Sinyal dilewati / diputar sampai habis (`home/ListenSignals.kt`): `ListenTracker` di `PlaybackHost` menilai lagu
   SEBELUMNYA saat lagu baru mulai (dilewati = < 30 dtk dan < 35% durasi; selesai = >= 85% durasi; < 3 dtk, dijeda
   lama, atau sebagian = diabaikan). Disimpan per artis utama di `KeyValueStore` (`mv:taste:signals:k1`, maks. 200
   artis, tanpa migrasi SQL). Pengali bobot artis 0,3x..1,4x di `buildTasteProfile`. Lagu terakhir di antrean tidak
   dinilai (tidak ada lagu berikutnya yang memicu).
5. Kotak "Pilih suasanamu" (`home/HomeMoodPick.kt`): bentuk grid tetap, tetapi suasana pengisi tiap posisi dipilih
   dari 13 suasana menurut jam (semua pengguna) dan selera (bila profil cukup). Posisi terlebar = paling cocok.
   Jam diperiksa tiap menit (`HomeMoods.kt`) sehingga kotak berganti sendiri saat jam berubah.
   Pada jam tertentu pengguna baru pun melihat suasana yang berbeda dari bawaan (mis. "Bright morning" pagi hari).

6. Tanda suka: tidak ada tombol baru. Isi playlist "Lagu Disukai" (`my-liked`, diisi tombol suka dan geser kiri) dibaca
   dari `HomeInputs.mine`; tiap lagu memberi artis utamanya bonus 0,8 (pendamping 0,32), maksimal 4,0 per artis.
   Suka tidak punya waktu jadi tidak meluruh; lagu yang di-unlike otomatis berhenti dihitung.

## File
Putaran 2 baru: `ListenSignals.kt`, `HomeMoodPick.kt`, `ListenSignalsTest.kt`, `HomeMoodPickTest.kt`.
Putaran 2 diubah: `TasteProfile.kt`, `HomeFeedRunner.kt` (`HomeInputs.signals`), `PlaybackHost.kt`, `HomeModel.kt`,
`MusicVerseApp.kt`, `HomeMoods.kt`, `HomeSections.kt`, `HomeScreen.kt`.

Putaran 1:
Baru: `home/TasteProfile.kt`, `commonTest/.../TasteProfileTest.kt`.
Diubah: `HomeCatalog.kt` (`ShelfDef.tags`), `HomeDataSource.kt` (`artistGenreIds`, bawaan kosong), `HomeFeedService.kt`,
`HomeCache.kt` (kunci cache), `HomeFeedRunner.kt`, `HomeBlocks.kt`, `HomeTestSupport.kt`, `HomeFeedRunnerTest.kt`.

## Batas yang perlu diketahui
- Genre dari Deezer kasar: banyak artis Indonesia hanya berlabel "Pop" atau "Asian Music". Karena itu judul playlist
  ikut dipakai sebagai penanda (koplo/dangdut/indie).
- Profil dihitung sekali saat Beranda dibuka (seperti log putar di legacy), bukan live tiap lagu.
