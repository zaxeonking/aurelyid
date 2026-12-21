# Ikuti artis

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle/Kotlin). Uji di perangkat:
`./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`.

## Perilaku
- Halaman artis (hero) punya tombol **Ikuti** di bawah pil penggemar. Belum diikuti = pil hijau aksen "+ Ikuti"; sudah = pil netral
  "✓ Mengikuti". Ketuk lagi = berhenti mengikuti. Setiap ketukan menampilkan pesan singkat ("Mengikuti X" / "Berhenti mengikuti X").
- Tab Cari > mode Artis, kondisi kosong: bagian baru **Artis yang kamu ikuti** (baris gelembung, terbaru diikuti di depan) di atas
  "Terakhir dibuka". Petunjuk "Ketik nama artis..." hanya tampil bila diikuti dan riwayat sama-sama kosong.
- Baris hasil cari artis memberi tanda "· Mengikuti" pada artis yang sudah diikuti.
- Membuka artis dari daftar diikuti memakai jalur yang sama dengan "Terakhir dibuka" (`open(artist, fromRecent = true)`), jadi
  tombol kembali mengarah ke daftar kosong mode Artis.

## Penyimpanan
- Kunci `kv`: `mv:artistFollowed:v1` (JSON `[{id,name,picture,fans,at}]`, terbaru di depan, maks. 500).
- Berawalan `mv:` jadi ikut **Cadangan/Pulihkan** (`isBackupKey`) dan, bila muncul di berkas lama, dibaca sebagai `Setting`
  (`classifyLegacyKey`). Tidak ada perubahan skema SQL.
- Pembaca toleran seperti `ArtistRecentStore.parse` (elemen rusak dilewati, id kembar hanya yang pertama).

## Berkas
- Baru: `shared/.../search/FollowedArtists.kt` (logika murni + `FollowedArtistStore`),
  `shared/src/commonTest/.../search/FollowedArtistsTest.kt` (8 tes),
  `androidApp/.../ui/search/FollowedArtistsModel.kt`, `androidApp/.../ui/search/ArtistFollow.kt` (`ArtistFollowButton`).
- Diubah: `ui/search/{ArtistHero,ArtistPanelSection,SearchModel,SearchScreen}.kt`, `MusicVerseApp.kt` (`followedArtistsModel`,
  diteruskan ke `SearchModel.follows`), `res/values/strings.xml` + `res/values-in/strings.xml` (7 string).

## Perlu diketahui
- `FollowedArtistsModel.toggle` menunggu pemuatan awal selesai sebelum mengubah daftar, supaya ketukan sangat awal tidak menimpa
  data tersimpan dengan daftar kosong. Penulisan ke `kv` diserialkan (`Mutex`) dan selalu menulis keadaan terbaru.
- Mengikuti hanya menyimpan artis secara lokal; belum ada notifikasi rilis baru dan belum ada sinkron ke akun Spotify/YouTube Music.
- Belum ada rak "Artis diikuti" di Beranda atau Pustaka; datanya sudah siap lewat `FollowedArtistsModel.list`.
- Ikon "+" memakai `LibraryIcons.Plus` dan "✓" memakai `MvIcons.Check` (jalur sudah ada, belum dilihat di perangkat).
