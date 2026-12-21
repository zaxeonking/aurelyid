# Catatan: disc yang diangkat morph dari posisi lepas (bukan balik ke bawah dulu)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

**Gejala:** disc diangkat/dilempar ke atas lalu dilepas -> disc seolah balik ke posisi dasar di bawah, baru morph jadi kartu.

**Penyebab:** disc terbang (`miniFlyDisc`) dan tumbuh kartu (`miniCardGrow`) selalu berangkat dari posisi dasar disc; offset seret (`dragX/dragY`) hilang saat lapisan gelembung diganti kartu.

**Perubahan**
- `MiniDock.kt`: `MiniBubbleLayer` mencatat offset seret saat membuka (`expandHere` -> `releaseSink`); `prepareFlight` memindahkannya ke `motion.flyDx/flyDy` (dp) lalu membersihkan sink. Titik awal disc terbang (x0/y0) dan awal tumbuh kartu ditambah offset itu.
- `MiniDiscFly.kt`: `miniCardGrow(..., offX, offY)` (default 0, perilaku lama tak berubah); lingkaran awal klip ikut offset. Tes `cardGrowStartsFromLiftedDisc`.

**Perlu dicek di HP:** skala seret 1,08 hilang sesaat saat lepas (disc terbang mulai 1,0); kartu di layar lebar lebih sempit dari dock (offset x dihitung dari dock).

## Susulan 6.1.1: disc berkedip/melompat ke atas saat diketuk -> kartu
Belum dikompilasi dan belum dilihat di perangkat.

**Gejala:** ketuk disc -> disc sempat berkedip/naik sedikit, baru animasi jalan (tidak konsisten).
**Penyebab:** disc terbang digambar di frame yang sama saat kartu baru dipasang. `cardWindow[0]` (diisi `onGloballyPositioned`) masih `Rect.Zero`, jadi `x0/y0` = `(dock - 0)` dan disc tergambar di posisi salah selama 1 frame. Karena itu array biasa (bukan state), tidak ada redraw sampai `flyMs` bergerak. Kapan terjadinya bergantung urutan layout, makanya tidak konsisten.
**Perbaikan (`MiniDock.kt`, blok disc terbang):** `card = cardWindow[0]` dipakai hanya bila sudah terukur (lebar/tinggi > 0); selain itu pakai `dockBounds` (kartu menempel di dasar dock, titik awal sama dengan disc asli).
**Bila masih berkedip di HP:** kandidat berikutnya = frame tumpang tindih disc asli (skala seret 1,08 -> 1) dengan disc terbang di `Crossfade`, atau `cardHeightPx` 0 pada pembukaan pertama.

## Susulan 6.1.1 (2): disc lompat ke atas 1 frame saat diketuk -> kartu (terkonfirmasi dari rekaman)
Belum dikompilasi dan belum dilihat di perangkat.

**Bukti:** rekaman layar, frame ke-100 (ketukan ke-2): disc asli tergambar di tepi ATAS area setinggi kartu selama 1 frame, lalu disc terbang mulai dari posisi dasar.
**Penyebab sebenarnya:** `Crossfade` membungkus anak-anaknya dalam `Box` beralinyemen kiri-atas (bawaan). Walau durasinya 0 (`handoff`), disc lama (tinggi 72 dp) masih ikut digambar satu frame bersama kartu yang lebih tinggi, jadi disc lama ditaruh di atas lalu hilang.
**Perbaikan (`MiniDock.kt`):** `Crossfade` diganti `AnimatedContent(contentAlignment = BottomCenter, fadeIn/fadeOut tween(fadeMs), sizeTransform = null)`, isinya dibungkus `Box(contentAlignment = BottomCenter)` supaya `Modifier.align(BottomStart)` disc pratinjau/terbang tetap bekerja. Durasi tetap 0 saat `handoff`, 220 ms selain itu. Disc lama kini tetap di dasar dock = tepat di bawah disc terbang, jadi tidak ada lompatan.
