# Catatan: Rekap dengar (`/history/recap`)

Sebelumnya rute ini masih `RoutePlaceholder`. Sekarang layar sungguhan, dibuka dari tombol "Rangkuman" di Riwayat,
menu samping (Rekap dengar), dan kartu Jelajah.

**Fitur**
- Pilih rentang: 7 hari, 30 hari, 1 tahun, Semua (pilihan bertahan saat layar diputar).
- Kartu utama: total putaran (angka naik), perbandingan dengan rentang sebelumnya (naik/turun %), waktu dengar, hari aktif, beruntun (streak) saat ini.
- Tipe pendengar: Pendengar Setia, Burung Hantu Malam, Si Pagi Cerah, Raja Putar Ulang, Penjelajah Musik, Pendengar Seimbang (min. 10 putaran).
- Empat angka ringkas: lagu berbeda, artis berbeda, penemuan baru, hari terpadat.
- Artis teratas (dengan porsi % dari semua putaran) dan lagu teratas (ketuk = putar, "Putar semua" = antrean 5 lagu).
- Kapan mendengar: grafik 24 jam + grafik 7 hari, jam dan hari favorit.
- Peta panas 12 minggu terakhir.
- Sorotan: lagu yang diputar >= 3 kali dalam satu hari, dan 3 penemuan baru (pertama kali diputar di rentang itu).
- Bagikan rekap (teks lewat share sheet) dan pintasan ke Riwayat.
- Kosong: pesan terpisah untuk "belum ada riwayat" dan "tidak ada putaran di rentang ini".

**Catatan perhitungan**
- Durasi yang tidak diketahui dihitung 3,5 menit. Waktu dengar = jumlah durasi lagu per putaran (perkiraan, bukan waktu dengar sebenarnya).
- Entri legacy tanpa waktu (`at <= 0`) hanya masuk rentang "Semua" dan tidak masuk grafik jam/hari.
- "Beruntun" dihitung dari seluruh riwayat (hari ini atau kemarin sebagai awal), bukan dari rentang terpilih.
- Zona waktu diberikan UI (sama seperti `groupHistoryByDay`), jadi fungsi tetap murni dan bisa diuji.

**File baru/berubah**
- `shared/.../history/RecapView.kt` (+ `RecapViewTest`): `computeRecap`, `classifyPersona`, `recapWeekdayOf`.
- `androidApp/.../ui/recap/RecapModel.kt`, `RecapScreen.kt`; string `recap_*`; wiring di `MusicVerseApp.kt` (`recapModel`) dan `AppRoot.kt`.

**Belum diverifikasi:** tidak ada Gradle/perangkat di sini, jadi belum dikompilasi, tesnya belum dijalankan, dan tampilannya belum dilihat di perangkat.
Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug` dulu, lalu cek `spotlessCheck` (urutan import).

## Crossfade bawaan 3 dtk (22 Nov 2026)
`DEFAULT_CROSSFADE_S` 5 -> 3 (`PlayerPrefs.kt`). Berlaku untuk pemasangan baru dan data tersimpan yang kosong/asing; pilihan yang sudah tersimpan
(mis. 5 atau 0) TIDAK diubah. Uji disesuaikan (`StoredPlayerSessionTest`, `PlayerTypesTest`; `CoroutinePlaybackEffectRunnerTest` memasang 5 dtk eksplisit
karena skenarionya memakai jendela 5 dtk). Belum dikompilasi/dijalankan.
