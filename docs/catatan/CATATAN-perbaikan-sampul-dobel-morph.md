# Catatan: sampul dobel + garis tepi tidak ikut saat pemutar penuh <-> mini

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

**Gejala (dari rekaman layar):** saat pemutar penuh menutup ke kartu mini, sampul tampak dua kali (salinan tajam di belakang
+ kotak sampul yang terbang) dan sisi kiri sampul menyembul keluar garis tepi kotak morph.

**Penyebab**
1. `FlagshipCover` menggambar `VideoBackdrop` (salinan sampul skala 1,25x + `blur`) dengan alfa `fullBgAlpha` (pekat sejak p = 0,1).
   Di bawah Android 12 `blur` tidak berefek, jadi salinan itu tajam dan tampak sebagai sampul kedua.
2. Kotak morph (garis tepi) menyusut linear dari layar penuh ke kartu, sedangkan sampul (kotak selebar layar+) ikut skala
   linear juga, jadi di tengah jalan sampul masih lebih lebar dari kartu.

**Perubahan**
- `FullPlayerGesture.kt`: `fullBackdropAlpha(p)` baru (smoothstep p 0,55 -> 1) dan `coverFlightProgress(p) = p^2` dipakai `coverFlight`
  untuk skala + posisi (ujung 0 dan 1 tetap).
- `ui/player/FullPlayer.kt`: latar buram di `FlagshipCover` memakai `fullBackdropAlpha` (bukan `fullBgAlpha`).

**Perlu dicek di HP:** garis tepi pas dengan sampul sepanjang transisi; bila sampul terasa terlalu lama kecil saat buka, turunkan
pangkat di `coverFlightProgress` (mis. 1,6-1,8). Di Android <12 latar layar penuh yang sudah terbuka tetap tajam di bawah fade sampul.
