# Editor foto profil (geser, zoom, putar)

Setelah memilih foto diam di Akun > Ganti foto, muncul editor layar penuh `AvatarCropDialog`:
- Geser dengan satu jari untuk memilih bagian yang tampil; cubit dua jari atau seret penggeser (tombol -/+) untuk zoom 1x-8x.
- Ketuk dua kali = zoom cepat 2,5x / kembali 1x. Tombol Putar (90 derajat), Reset, Batal, Simpan.
- Bingkai bulat = bentuk foto profil; di luar bingkai digelapkan; ada garis bantu sepertiga.
- Orientasi EXIF dihormati. Hasil: JPEG persegi 512 px lewat `ProfileAvatarStore.importCropped` (tidak diolah ulang),
  lalu alur lama (penanda perubahan + unggah cloud) berjalan sama.
- GIF/WebP bergerak tidak masuk editor (disalin apa adanya seperti sebelumnya).

Berkas: `ui/image/AvatarCropper.kt` (baru), `ProfileAvatarStore.kt` (+`importCropped`, `isStaticImage`),
`ui/settings/AccountScreen.kt` (alur pilih foto), string `avatar_crop_*` di values & values-in.
Belum dikompilasi di Gradle (tidak ada jaringan di sini) -> cek build dulu.
