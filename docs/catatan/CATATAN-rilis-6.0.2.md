# MusicVerse v6.0.2

Rilis lanjutan dari v6.0.1 (animasi seluruh aplikasi).

## Isi
- Versi dinaikkan 6.0.1 -> 6.0.2 (berkas `VERSION`). versionName = 6.0.2, versionCode = 6000200 (dihitung CI dengan skala ((maj*100+min)*100+pat)*100+rev).
- Perbaikan galat kompilasi `compileReleaseKotlin` (build CI v6.0.1 gagal):
  - `MvAppShell.kt` (`QueueSheet`): `MvTheme.motion` (getter @Composable) dipakai di dalam lambda/fungsi non-composable (`requestClose`, `settle`). Kini dibaca sekali di badan composable (`val motion = MvTheme.motion`) lalu dipakai di lambda.
  - `MyPlaylistScreen.kt`: `Modifier.mvItem()` diganti `mvItem()` (`mvItem` adalah ekstensi `LazyItemScope`, bukan `Modifier`).
- Pustaka: pil "Load playlist" di bawah tiga pil utama (History, Artists & Albums, Podcasts) dihapus (`LibraryScreen.kt`). Tombol "Load playlist" di tampilan Koleksi kosong tetap ada.
- `apk.yml`: rilis kini dibuat sebagai rilis biasa + "latest" (sebelumnya selalu pra-rilis), jadi langsung jadi pembaruan di app.
- Perbaikan animasi seluruh aplikasi dan sinkron lirik/provider berbagi dari v6.0.1 ikut terbawa.

## Cara merilis
1. Commit isi arsip ini ke branch `main`/`master`.
2. Workflow `.github/workflows/apk.yml` membaca `VERSION`, membuat tag `v6.0.2`, membuild dan menandatangani APK, lalu membuat GitHub Release `MusicVerse v6.0.2` di repo rilis.
3. Rilis langsung dibuat sebagai rilis biasa dan "latest" (tidak perlu mengubah manual).

## Syarat
- Secret `RELEASES_TOKEN`, `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (dan `ANDROID_KEY_PASSWORD` bila beda) sudah terisi.

## Belum diverifikasi
- Dua perbaikan di atas belum dikompilasi di sini (tanpa Gradle/jaringan); dicocokkan dengan galat log CI. Bila CI menampilkan galat baru, kirim lognya.
