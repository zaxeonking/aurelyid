# Lagu berhenti di tengah dan tidak bisa diputar lagi padahal sinyal bagus (BELUM di-build, BELUM dites di perangkat)

Diagnosis dari membaca kode (belum bisa direproduksi); empat penyebab yang masuk akal, semuanya diperbaiki:

1. Kunci cache disk tidak memuat format/bitrate (`CoroutinePlaybackEffectRunner.cacheKeyOf`). Lagu yang sama bisa
   di-resolve ke format lain; data setengah jadi format lama tercampur dengan sisa stream baru = berkas rusak, lagu
   macet di titik yang sama dan putar ulang membaca cache rusak yang sama. Sekarang kunci + `|formatMime|bitrate`.
2. Stream proxy memakai kunci cache yang sama dengan tautan langsung (`Media3PlaybackEngine`): sekarang `<kunci>|proxy`.
3. Galat pemain tidak membuang cache lagu itu: sekarang dibuang saat `onPlayerError` (dan kunci proxy ikut) sebelum
   pemulihan, jadi muat ulang / tombol putar tidak mengulang galat yang sama.
4. `STATE_ENDED` jauh sebelum durasi (> 15 dtk tersisa) dianggap selesai: lagu "habis" di tengah lalu lanjut/berhenti.
   Sekarang dianggap stream terpotong: cache dibuang + `Failed(Network)` agar pulih. Dilewati untuk MP3 (durasi hanya
   perkiraan bitrate).
5. `trackRetries` (batas 6 per lagu) tidak pernah turun selama satu lagu; 6 gangguan kecil tersebar di lagu panjang
   berujung `Error` + berhenti. Sekarang direset setelah putar lancar 30 dtk lagu sejak gangguan terakhir
   (`MachineState.retryAtSeconds`, `PlaybackPolicy.HEALTHY_PLAY_RESET_SECONDS`).

## Perlu dicek
- Putar lagu panjang di sinyal naik-turun: tidak berhenti permanen; tekan play setelah gagal langsung jalan.
- Tes unit `PlaybackMachineTest` / `PlaybackInvariantsTest` belum dijalankan.
