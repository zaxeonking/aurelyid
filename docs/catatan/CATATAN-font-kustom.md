# Font kustom (23 Nov 2026)

Status: **DITULIS, belum dikompilasi/dites** (sandbox tanpa Gradle/kotlinc). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.
Yang diverifikasi di luar Gradle: port Python parser SFNT pada font nyata (5 font bawaan, ~400 font sistem, 16 variabel) + fuzz 20.000 mutasi tanpa crash; vektor FNV-1a.

- Pengaturan > Tema > Font: pilih berkas TTF/OTF (maks. 20 MB) atau atur ulang. Mengganti font judul dan isi di seluruh aplikasi.
- `shared/designsystem/SfntInfo.kt` (parser tajuk: validasi, nama keluarga, sumbu wght), `CustomFont.kt` (pilihan di KV `mv2:custom-font:v1`, nama berkas dari hash isi, `CustomFontManager`).
- `androidApp`: `designsystem/CustomFontFiles.kt` (salinan di `filesDir/fonts/custom`, tulis atomik), `RuntimeFonts.kt` (`rememberMvFonts(custom=)`), `ui/settings/CustomFontModel.kt`, kartu di `ThemeScreen`.
- Belum pasti: `Typeface.Builder(file).build()` null bila gagal muat **[I]**; API < 26 tanpa pemeriksaan muat dan font variabel tampil satu bobot; sepersekian detik font bawaan di awal peluncuran.
