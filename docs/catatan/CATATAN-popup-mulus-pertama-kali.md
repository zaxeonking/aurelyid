# Popup/sheet tidak melompat saat pertama kali dibuka
Belum dikompilasi/dicoba di perangkat (tidak ada Gradle/SDK di lingkungan ini).

Penyebab (dari membaca kode): animasi masuk mulai berbarengan dengan penyusunan isi overlay. Frame pertama yang berat
ikut terhitung sebagai waktu animasi, sehingga geraknya melompat.

Perbaikan: isi disusun dan digambar dulu (`awaitFirstDraw`, sekitar 2 frame), baru bergerak.
- `designsystem/MvFirstDraw.kt` (baru)
- `designsystem/MvOverlayHost.kt`: semua bottom sheet; AnimatedVisibility diganti Animatable.
- `designsystem/MvModifiers.kt` (`mvPopIn`): dialog konfirmasi, pemberitahuan, Dengar bareng.
- `ui/home/HomeHeader.kt`: popover dan laci profil.

Tes di build release/preview: build debug tidak memakai baseline profile, jadi pembukaan pertama tetap lebih berat.
