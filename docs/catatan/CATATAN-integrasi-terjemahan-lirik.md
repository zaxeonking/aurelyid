# Integrasi terjemahan lirik Inggris → Indonesia

- Menu titik tiga `Terjemahkan lirik` sekarang memanggil `LyricsHost.translateEnglish(track)`.
- `LyricsHost` menunggu hasil lirik bertimestamp, meminta terjemahan ke adapter `GoogleEndpointLyricsTranslationEngine`, lalu menyimpan hasil per track dalam state sesi.
- `MvLyricsPanel` menggabungkan hasil terjemahan ke `LyricsResult.Synced`; `LyricLine.time`, `end`, dan data sinkronisasi lain tetap dipertahankan.
- `LyricsPanel` sudah menampilkan `LyricLine.translation` tepat di bawah teks asli. Field transliterasi/romanisasi tidak diubah.
- Cache terjemahan disimpan di SharedPreferences aplikasi dengan batas 2.000 entri.
- Adapter memakai endpoint konsumen Google Translate yang tidak terdokumentasi/resmi. Endpoint dapat berubah, menolak permintaan, atau membatasi laju; terjemahan membutuhkan koneksi internet. Tidak ada jaminan layanan stabil.
- Implementasi ditulis sebagai adapter independen dan tidak mengambil kode dari Mochy.

Pemeriksaan pada arsip ini bersifat statis. Build/compile dan pengujian perangkat tidak dijalankan.
