# Menu profil Beranda: sidebar kaca (referensi "Glassy SideBar V5")

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat: `./gradlew :androidApp:assembleDebug`.

Diubah: `ui/home/HomeHeader.kt` (`HomeMenuDrawer`, `DrawerRow`, `DrawerHighlight`; baru: `DrawerSearchField`, `DrawerSection`,
`DrawerProfileRow`, `DrawerRailTooltip`, `rememberDrawerWindowBlur`), `res/values*/strings.xml` (`drawer_section_main/more`, `drawer_collapse/expand`, `drawer_account`).

- Ketuk avatar di Beranda -> panel kaca MELAYANG (sudut 34 dp, tidak menempel tepi), latar layar diburamkan (blur jendela, Android 12+;
  di bawahnya / blur dimatikan sistem panel dibuat lebih pekat), kilau putih di atas, pendar aksen di dasar, tepi bergradasi.
- Kepala logo + nama aplikasi, kolom cari kapsul (membuka Jelajah), label seksi UTAMA / LAINNYA, butir menu, Tutorial, lalu baris profil (foto + titik hijau + nama + email).
- Tombol bulat putih di tepi kanan atas: panel menciut jadi rail ikon (68 dp) dan melebar lagi dengan pegas. Ikon tidak bergeser, hanya teks memudar.
  Saat rail, butir yang disentuh memunculkan label kecil di sampingnya.
- Pil kaca sorotan tunggal meluncur ke butir di bawah jari (geser-tahan-lepas, getar tipis) tetap seperti sebelumnya; ikut menempel saat panel melebar/menciut.
- Tidak berubah: daftar tujuan, aturan `NavFeatures`, geser ke kiri untuk menutup, ketuk latar, tombol Kembali.
- Butir "Cari" kini berupa kolom cari di atas daftar (bukan baris menu lagi).

## Revisi: bagian tengah panel
- Panel kini setinggi isinya dan dipusatkan vertikal (dulu memanjang penuh layar sehingga ada ruang kosong besar di tengah).
- Butir menu ditambah supaya tengahnya terisi seperti referensi: Artis & Album (`AppRoute.Browse`), Podcast (`AppRoute.Podcasts`), Ekualiser (`Settings(Equalizer)`).
- String baru: `drawer_equalizer`. Daftar yang tampil tetap mengikuti `NavFeatures`.

## Revisi 3: turun dari profil, mulai sebagai rail, layout seperti foto
- Panel TURUN dari avatar profil di Beranda: foto profil di panel tepat menimpa avatar, tinggi tumbuh ke bawah dengan pegas (sedikit membal),
  isi memudar + turun mengikuti. Tutup = menyusut balik ke avatar. Berhenti dengan jarak 14 dp di atas navbar (isi menggulir bila lebih tinggi).
- Selalu MULAI sebagai rail mini. Melebar penuh lewat tombol bulat putih ATAU geser ke kanan (di panel maupun di area gelap).
  Geser ke kiri = ciutkan; geser ke kiri saat sudah rail = tutup. Ketuk area gelap = tutup.
- Latar tetap gelap (+ blur Android 12+) tetapi TIDAK menutupi navbar: jendela dialog diperpendek (`setLayout`, gravity atas) sampai tepat di atas navbar.
  Konsekuensi: ketukan di area navbar saat laci terbuka hanya menutup laci (jendela dialog modal).
- Layout mengikuti foto: akun di atas (foto + nama + email + panah) -> garis -> label MENU -> butir -> garis -> Ekualiser/Tema/Pengaturan -> garis -> Tutorial -> logo + nama MusicVerse di dasar.
  Kolom cari dihapus dari panel (sudah ada di Beranda). Pil sorotan/baris: bulat saat rail, sudut 16 dp saat lebar (animasi).
- Belum dikompilasi/dijalankan. Titik yang paling perlu dicek di perangkat: posisi panel menimpa avatar, tinggi jendela dialog vs navbar (terutama bila ada mini player), dan geser kanan/kiri.

## Revisi 4: kaca gelap netral
Warna kaca tidak lagi ikut tema (dasar `0D0D11` + blur, kilau/garis tepi putih tipis); tema hanya mewarnai ikon/teks butir aktif.
Isi panel dibungkus `MvDarkScope` + warna teks terang tetap, jadi terbaca juga di tema terang. Pil sorotan tanpa tint aksen.

## Revisi 5: foto profil laci = avatar Beranda (ukuran + tempat sama) (27 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan. Diubah: `ui/home/HomeHeader.kt`. Dari rekaman layar: foto di panel lebih kecil dari avatar Beranda dan bergeser.
- Ukuran: baris profil memakai `Modifier.size(48dp)` di dalam baris selebar 48 dp (rail 68 - padding 20) dikurangi `end = 4dp`, jadi foto DIJEPIT jadi 44 dp. Kini `requiredSize(avatarSize)` + `end` dihapus: persis sama dengan avatar Beranda dan terpusat di rail.
- Tempat: anchor kini `positionOnScreen()` avatar, dan titik nol jendela dialog diukur sendiri (`dialogOrigin`); panel = posisi avatar di layar - titik nol dialog. Dulu `boundsInRoot()` dipakai langsung sebagai posisi di jendela dialog (sistem koordinat beda).
- Avatar Beranda disembunyikan (alpha 0) selama laci terbuka, jadi hanya ada satu foto: yang di panel, tepat menimpa tempat avatar lalu ikut tumbuh ke bawah. Tutup = panel menyusut balik ke avatar, avatar Beranda muncul lagi.
- Cek di HP: foto panel pas menimpa avatar saat awal buka (tidak ada lompatan 1 frame; bila ada, tahan alpha panel sampai `dialogOrigin` terukur), dan titik hijau tidak menutupi tepi foto.

## Revisi 6: butir yang sudah ada di navbar dihapus dari laci (27 Nov 2026)
Belum dikompilasi. `HomeHeader.kt` (`DrawerItems`): Beranda, Pustaka, Unduhan dihapus dari laci karena sudah ada di navbar bawah. Sisa: Artis & Album, Podcast, Riwayat, Rekap, lalu Ekualiser/Tema/Pengaturan, Tutorial. Label seksi MENU pindah ke Artis & Album.

## Revisi 7: Tutorial dihapus dari laci (27 Nov 2026)
Belum dikompilasi. `HomeHeader.kt`: entri Tutorial + garis pemisah + baris footer dihapus. Parameter `onTutorial` di `HomeMenuDrawer`/`HomeHeader` dibiarkan (tidak dipakai) supaya pemanggil tidak berubah; hapus bila mau bersih. Kolom Cari memang sudah tidak ada di laci sejak Revisi 3 (hanya ada di Beranda).

## Revisi 8: foto laci masih lebih kecil + geser kiri-atas (27 Nov 2026)
Belum dikompilasi/dijalankan. `ui/home/HomeHeader.kt` (`HomeMenuDrawer`). Penyebab sebenarnya (dari rekaman: foto laci 88 px vs avatar Beranda 99 px, geser ~4 px kiri & ~11 px atas = rasio 1/1,125):
`MvTheme` menimpa `LocalDensity` = kepadatan asli x faktor ukuran UI, tetapi jendela `Dialog` memasang kepadatan layar ASLI sendiri. Jadi semua dp di dalam laci
(foto 44 dp, padding posisi, lebar rail) lebih kecil dari di Beranda, dan `leftDp/topDp` (dihitung dengan kepadatan tema) dikonversi ulang dengan kepadatan asli -> menyusut.
- Perbaikan: isi `Dialog` dibungkus `CompositionLocalProvider(LocalDensity provides density)` (kepadatan tema) -> ukuran + tempat foto sama persis dengan avatar Beranda; seluruh laci kini ikut ukuran UI.
- `screenW` (batas lebar panel penuh) dihitung dalam dp terskala tema, bukan `screenWidthDp` mentah.
- Cek di HP: foto laci menimpa avatar Beranda tanpa lompatan; rail jadi sedikit lebih besar bila "ukuran UI" > 100% (wajar); panel penuh tidak melewati tepi kanan.

## Revisi 9: ukuran foto laci diambil dari avatar Beranda yang terukur (28 Nov 2026)
Belum dikompilasi/dijalankan. `ui/home/HomeHeader.kt` (`HomeMenuDrawer`): `avatarSizeDp` = lebar avatar Beranda terukur (`anchorPx.width`, px -> dp kepadatan tema), cadangan `maxOf(44.dp, touch)`.
Dari rekaman 28 Nov: avatar Beranda 99 px (kiri 36, atas 58) vs foto laci 88 px (kiri 32, atas 48) = angka sebelum Revisi 8. Setelah dibangun ulang, keduanya harus 99 px dan menumpuk pas; bila foto laci masih bergeser kiri-atas, `LocalDensity` di dialog tidak berpengaruh dan posisi perlu dikunci langsung dalam piksel.

## Revisi 10: kartu ambient (bidikan dikunci, piringan ke kanan, X landscape)
Belum dikompilasi/dijalankan. `ui/player/AmbientCover.kt`: bidikan DIKUNCI di titik tetap tepi panel (`CROSSHAIR_T = 0.54` -> sekitar 0.505 w, 0.824 h, tempat yang dilingkari), tidak ikut progres; progres = garis yang berjalan sepanjang seluruh tepi (start 0, end = panjang). Seek hanya dari sentuhan dekat garis. `DISC_CX` 0.4536 -> 0.4836 (piringan geser ke kanan ~3% lebar).
`ui/player/AmbientMode.kt` (landscape pendek): kotak sampul diberi `padding(start = 56.dp, top = 12.dp, bottom = 28.dp)` supaya kartu mulai di kanan tombol X (48 dp + 8 dp) dan sedikit lebih kecil, pusat vertikal tetap.

## Revisi 11: laci tanpa kedip saat buka/tutup (dari rekaman 28 Nov, 12:42)
Belum dikompilasi/dijalankan. Diukur per frame: saat terbuka foto laci = avatar Beranda (selisih 0 px, Revisi 8/9 berhasil). Saat TUTUP foto laci naik 1 -> 4 -> 11 px sambil memudar lalu avatar Beranda muncul bersamaan (gambar dobel); saat BUKA foto mulai ~14 px terlalu bawah dan avatar Beranda hilang 2-3 frame sebelum foto laci tampil (kedip kosong). Pola waktunya ~150 ms = animasi jendela bawaan dialog.
`ui/home/HomeHeader.kt`: (1) `dialogWindow.setWindowAnimations(-1)` (animasi laci hanya lewat `progress`); (2) serah-terima: avatar Beranda disembunyikan hanya bila `drawer && drawerPhotoShown` (`progress >= 0.3`), dimunculkan lagi saat menutup di bawah 0.3 sementara foto laci masih menutupinya; (3) panel laci (termasuk foto) `alpha = progress / 0.3` sehingga bertukar halus dengan avatar di bawahnya, tanpa lingkaran rail yang tiba-tiba hilang.
Cek setelah build: foto laci tetap persis di atas avatar sepanjang animasi buka & tutup, tanpa bayangan dobel. Bila foto masih bergeser saat buka, `setWindowAnimations(-1)` terlambat berlaku untuk animasi masuk (jendela dibuat sebelum SideEffect) -> perlu cara lain (mis. tema dialog tanpa animasi).

## Revisi 12: ketukan notifikasi membuka layar tujuan
Belum dikompilasi/dijalankan. Notifikasi unduhan memakai intent peluncur biasa (`getLaunchIntentForPackage`), jadi mengetuknya hanya membuka app di layar terakhir/Beranda. Sekarang `AndroidDownloadNotifier` memakai `ACTION_VIEW` + `musicverse://downloads` ke `MainActivity` (singleTask + CLEAR_TOP; `onCreate`/`onNewIntent` -> `RouteCodec` -> `nav.openLink`), sama seperti notifikasi pembaruan. `AutoBackup`: `musicverse://settings/backup`. Rute Unduhan yang dimatikan fitur otomatis jatuh ke Pustaka (`AppRoute` normalisasi).
Belum diubah: notifikasi alur login (`LoginSyncFlow`), kerusakan (`CrashNotifier`), pemutar (sudah membuka pemutar penuh).
