# Tombol Kembali = tempat terakhir dikunjungi (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

Masalah: tombol kembali di halaman (`nav.up`) melompat ke "induk logis" bila induk tidak tepat di bawahnya. Contoh: Pustaka > Podcast > satu podcast >
Kembali langsung ke Pustaka (melewati Podcast). Tombol Kembali sistem sudah benar (mundur satu langkah).

Perbaikan:
- `NavState.up()` kini sama dengan `back()`: tutup lapisan dulu, lalu lepas rute teratas (riwayat sungguhan). Tumpukan tautan dalam sudah memuat induk (`openLink`).
- `SearchScreen`: Kembali dari "Semua lagu" dan detail (mood/genre/playlist/album) memakai `env.up()` (dulu `navigate(Search())` yang mengatur ulang tumpukan ke tab Cari).
- `BrowseScreen` (Artis & Album): Kembali memakai `env.up()` (dulu `navigate(Library)` yang mengatur ulang tumpukan).
- Tes `NavStateTest.upGoesToLastVisitedPlace` menggantikan `upGoesToParentWhetherOrNotItIsBelow`.
- `parentOf` tetap dipakai untuk membangun tumpukan tautan dalam.
