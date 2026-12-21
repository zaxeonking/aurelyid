# CATATAN — Penguat volume (volume boost)

- Efek `LoudnessEnhancer` pada sesi audio pemutar: 0..12 dB, langkah 1 dB, 0 = mati (efek dilepas). Disimpan di KV `musicverse:boost:v1`, berlaku lintas lagu dan setelah aplikasi dibuka ulang.
- Satu sumber: `PlaybackHost.volumeBoost` (`VolumeBoostController` + `VolumeBoostEngine`), jadi pemutar penuh dan ambient selalu sama.
- Pemutar penuh: tombol garis tiga (Pengaturan suara) -> blok "Penguat volume" di paling atas sheet (penggeser + peringatan).
- Mode ambient: baris penggeser di bawah volume sistem (muncul bersama kontrol saat layar diketuk).
- Mulai 8 dB tampil peringatan suara bisa pecah. Perangkat tanpa efek: keterangan "tidak mendukung", lagu tetap jalan.
- Logika murni + tes: `shared/.../boost/VolumeBoost.kt`, `VolumeBoostTest.kt`. Belum dikompilasi di sandbox: mohon build + uji di perangkat.
