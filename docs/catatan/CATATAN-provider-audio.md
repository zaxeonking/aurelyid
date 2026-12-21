# Catatan provider audio

Provider audio utama MusicVerse tetap memakai registry yang sudah ada: YouTube Music, YouTube, JioSaavn, Monochrome, dan Apple Podcasts khusus episode podcast.

Monochrome sudah terintegrasi sebagai `SourcePlugin` aktif. Aktivasi stream membutuhkan session resmi yang diperoleh melalui challenge Turnstile Monochrome; pencarian katalog tetap dapat dilakukan tanpa session. Stream LOSSLESS/HIGH/LOW menggunakan endpoint berbeda yang dipilih oleh pipeline kualitas MusicVerse. FLAC hanya dinyatakan terverifikasi setelah signature dan STREAMINFO dibaca dari byte stream.

Kegagalan Monochrome ditangani di batas plugin agar resolver tetap dapat melanjutkan ke provider lain. Session yang ditolak/expired perlu diaktifkan kembali melalui halaman Settings > Monochrome. Jangan menampilkan Monochrome sebagai sumber lossless terverifikasi jika pemeriksaan byte atau decoder belum mendukung klaim tersebut.
