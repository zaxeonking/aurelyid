# Catatan: item nyasar saat tarik/turunkan mini <-> pemutar penuh

Belum dikompilasi dan belum dilihat di perangkat (tidak ada Gradle/SDK di lingkungan ini). Jalankan build dan cek di HP.

**Gejala:** saat sheet ditarik dari mini atau diturunkan dari penuh, muncul blok hitam bersudut membulat yang menutupi mini player + bottom nav, dan thumbnail sampul kecil (44 dp) tampak melayang di atasnya.

**Penyebab:** lapisan pemutar penuh punya latar `bg` solid sejak progres 0. Legacy (`FullPlayer.tsx` `renderSheet`) memudarkan latar masuk dengan opacity `p / BG_FADE` (0,18). `fullBgAlpha` sudah ada di shared tapi tidak dipakai.

**Perubahan**
- `shell/MvAppShell.kt` (`FullPlayerLayer`): `.background(bg)` diganti `drawBehind { drawRect(bg, alpha = fullBgAlpha(progress)) }`; warna dibaca di dalam `MvDarkScope`.
- `ui/player/FullPlayer.kt`: gradient rona sampul ikut dikalikan `fullBgAlpha(progress)`.
- `ui/player/MiniDock.kt`: sampul mini disembunyikan (alpha 0) saat `progress > 0.002` supaya tidak ganda dengan sampul yang terbang (legacy `src.visibility = hidden`).

# Kartu mini -> disc (geser samping): morph clip-path seperti legacy

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

**Sebelumnya:** kartu hanya bergeser ke samping + mengecil 30% + memudar, disc pratinjau memudar masuk di pojok (bukan `applyRoll` legacy).

**Sekarang (port `applyRoll`, `MiniPlayer.tsx`):**
- Kartu dipotong (`inset(t r b l round radius)`) mengerut ke pojok tempat disc menempel; radius 24 -> 36 dp; isi memudar mulai 30% sampai 85%. Kartu tidak lagi bergeser/mengecil.
- Disc pratinjau di ATAS kartu: lahir dari sampul kecil (44 dp), membesar jadi lingkaran lalu meroda ke pojok (satu putaran penuh per ~keliling, mendarat di sudut 0). Latar piringan, cincin progres, dan lubang tengah muncul bertahap. Sampul asli di kartu langsung disembunyikan (disc yang membawanya).
- Serah-terima: crossfade presentasi dimatikan (`motion.handoff`) dan gerak ditahan di e = 1 sampai disc asli tampil, baru direset; sebelumnya kartu penuh sempat muncul lagi selama crossfade 220 ms.
- Lepas sebelum batas = pegas kembali (progres berbalik, morph ikut mundur).

**File:** `shared/.../playerui/MiniRollMorph.kt` (+ `MiniRollMorphTest`), `ui/player/MiniRollDisc.kt` (baru), `ui/player/MiniDock.kt`.

**Belum dikerjakan (sengaja, satu-satu):** disc -> kartu (animasi `card-from-*`), tombol pegangan "perkecil" (`flyToBubble`), disc di mode gulir halaman (`scrollDisc`, masih crossfade 220 ms).
**Titik yang perlu dicek di HP:** posisi akhir disc preview vs disc asli (di layar lebar, kartu lebih sempit dari dock), sudut sampul awal (12 dp = `rowLarge`).

# Disc -> kartu mini: kartu tumbuh dari disc + disc terbang ke sampul

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.

**Sebelumnya:** ketuk disc = crossfade 220 ms (disc memudar, kartu memudar masuk).

**Sekarang (port `card-from-*` + `runDiscFly`):**
- Kartu dibuka dari lingkaran 72 dp di pojok disc ke bentuk penuh (clip-path `inset(..) round 36 -> inset(-48) round 24`), 460 ms, kurva `cubic-bezier(0.32,0.72,0,1)`; alfa 0,4 -> 1 di 35% pertama.
- Disc terbang (600 ms) dari posisi + sudut piringan disc asli: meroda ke arah sampul di kartu (kurva `0.3,0.1,0.2,1`, putaran sebanding jarak), lalu mulai 20% berubah bentuk lingkaran -> bentuk sampul dan mengecil sampai pas; cincin dan lubang memudar di 35% pertama. Mendarat tegak (kelipatan 360). Lalu disc memudar 140 ms sementara sampul asli di kartu memudar masuk.
- Titik tujuan dibaca tiap frame dari kotak sampul (legacy `place()`), jadi ikut bila dock bergeser.
- Presentasi berganti tanpa crossfade (`motion.handoff`); sudut piringan ditulis `MvMiniBubble` lewat `angleSink`.
- Mode kurangi gerakan: langsung buka kartu seperti dulu.

**File:** `shared/.../playerui/MiniDiscFly.kt` (+ `MiniDiscFlyTest`), `ui/player/MiniDock.kt` (`expandFromDisc`), `ui/player/MiniPlayer.kt` (`angleSink`), memakai ulang `MiniRollDisc.kt`.

**Perlu dicek di HP:** kemulusan sambungan disc asli -> disc terbang di frame pertama (ukuran cincin 3 dp vs legacy), dan arah putaran.

## Susulan: kotak kosong sampul (slot) + semua pemicu disc -> kartu

- **Slot (`data-mini-slot`):** kotak kosong 12 dp (`veil/10` + garis tipis) digambar di belakang sampul kartu. Disc terbang: membesar + memudar masuk 0,4 -> 1 di 330 ms, bertahan, lalu memudar keluar 200 ms setelah mendarat (total terbang jadi 800 ms). Kartu -> disc (geser): slot mengecil 1 -> 0,6 dan memudar bersama kartu (`applyCoverSlot`). Rumus: `miniFlySlot`, `miniRollSlot`.
- **Pemicu lain:** disc -> kartu karena papan ketik menutup atau halaman kembali ke atas sekarang memakai animasi yang sama dengan ketukan. `MvMiniDock` menggambar `displayed` yang mengikuti `presentation` satu langkah di belakang, supaya `LaunchedEffect(presentation)` sempat menyiapkan keadaan terbang (sudut piringan, sisi) sebelum kartu tampil, tanpa bingkai kartu penuh.
- Sisi sebaliknya (kartu -> disc karena papan ketik terbuka / gulir halaman) masih crossfade 220 ms; sengaja tidak dikerjakan.
