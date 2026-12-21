# Integrasi FLAC dan kualitas Monochrome

## Implementasi aktif
- Monochrome terdaftar sebagai `SourcePlugin` yang sama dengan provider lain dan dipakai oleh `SourceMatcher` serta `ManualSearcher`.
- Endpoint pencarian mengikuti web client Monochrome: `/catalog/search/tracks`.
- Endpoint streaming menggunakan `/listen/{id}?q=lossless|high|low` sehingga kualitas merupakan rendition server yang berbeda, bukan label UI.
- Rendition LOSSLESS diperiksa dengan HTTP Range untuk signature `fLaC` dan metadata STREAMINFO.
- Sample rate, channel, dan bit depth hasil STREAMINFO diteruskan ke `ResolvedAudio` dan ditampilkan pada Stream Info. Data decoder Media3 tetap ditampilkan terpisah.
- Jika rendition LOSSLESS tidak tersedia atau bukan FLAC, HIGH dan LOW tetap dapat dicoba. Bitrate HIGH/LOW tidak dikarang dan tetap ditampilkan Unknown.
- Session diperoleh hanya melalui Turnstile resmi Monochrome dan `POST /session`; session disimpan di memori proses, tidak di-hardcode atau disimpan plaintext.

## Batas verifikasi
- Session yang kedaluwarsa/ditolak harus diaktifkan ulang melalui Settings > Monochrome dan challenge resmi. Tidak ada bypass atau token buatan.
- Pemeriksaan STREAMINFO memvalidasi signature dan nilai header stream, bukan keaslian master, sumber rekaman, ketiadaan transcoding upstream, atau bit-perfect output.
- LOW/HIGH MIME dan bitrate aktual menunggu informasi decoder/runtime; adapter tidak mengklaim format berdasarkan parameter `q` saja.
- Belum dilakukan build, kompilasi, test Gradle, atau pengujian perangkat. Pemeriksaan pada tahap ini bersifat statis.
