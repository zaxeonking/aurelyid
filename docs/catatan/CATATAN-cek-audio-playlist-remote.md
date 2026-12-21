# Cek audio otomatis di playlist Spotify / YouTube Music (Pustaka > Akun)

Status: ditulis, BELUM dikompilasi/dijalankan.

Membuka playlist remote (`RemoteLibraryScreen` > `RemotePlaylistDetail`) kini menjalankan cek audio otomatis begitu
isi termuat, sama seperti playlist yang diimpor lewat tautan di Cari (`AvailabilityPanel`, PAR-LIB-07).
- `RemoteLibraryScreen` menerima `tools: PlaylistToolsModel` + `isOnline`; `ensureAvailabilityCheck("remote:<layanan>:<id>:<jumlah>")`
  (membuka ulang playlist yang sama tidak mengulang dari nol). Offline = panel menjelaskan. Keluar layar = `clearAvailability()`.
- `RemotePlaylistDetail` menampilkan panel di bawah tombol "Sinkron ulang / Tambah ke Pustaka".
- "Cari manual" memakai sheet yang sama; pesan hasilnya tampil di kotak pesan layar.
- `AppRoot` meneruskan `app.playlistToolsModel` dan `app.networkStatus`.

## Kunci putar selama cek audio berjalan (22 Nov 2026)
Belum dikompilasi/dijalankan. Selama cek berjalan, lagu yang BELUM dicek DAN yang sudah "tidak ketemu" diredupkan dan tidak bisa diputar/menu/digeser; hanya yang "ada" boleh diputar. "Putar semua"/"Acak" juga dikunci. Setelah cek selesai/dihentikan semua terbuka (yang tak ketemu bisa dicari manual lewat panel).
Celah awal ditutup: sebelum cek mulai (online, playlist tampil, hasil kosong) dianggap sedang cek (`checkPending` di `SearchScreen`). `isTrackLocked` kini `checking && state != Available`.
Catatan: daftar playlist Spotify/YouTube Music di Pustaka > Akun (`RemotePlaylistDetail`) memang belum punya pemutaran, jadi tidak ada yang dikunci di sana.

## Menu "Sync to YouTube Music / Spotify" dihapus (22 Nov 2026)
Belum dikompilasi. Item menu playlist (MyPlaylistScreen, sheet tiga titik) dibuang; satu-satunya pintu masuk ke `PlaylistLinkPanel`. Kode mesin/tautan (`sync/`, `PlaylistLinkModel`, `SyncWorker`) SENGAJA belum dihapus (parameter `links`/`onOpenAccounts` jadi tak terpakai). Tautan lama yang sudah tersimpan masih bisa disinkron otomatis oleh Worker.
