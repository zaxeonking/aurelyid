# Backup tema + pengaturan, restore menimpa & menyegarkan, foto profil rekonsiliasi (6.1.1)
DITULIS, belum dikompilasi / belum diuji (permintaan: tanpa build & tes).

## 1. Tema ikut backup
- Tema hidup di SharedPreferences `mv_theme`, bukan `kv`. `BackupExporter` kini punya `extraItems` (diisi `MusicVerseApp.themePrefsStorage.readMany(BACKUP_THEME_KEYS)`).
- `BACKUP_THEME_KEYS` (BackupFormat.kt): `musicverse:theme:v2`, `:v1`, `:theme:saved:v1`, `:reduce-motion:v1`, `:appearance:v1`. Berlaku untuk backup berkas DAN cloud (jalur `build` sama).

## 2. Kunci `mv2:` yang kini ikut
Ikut: speed, sponsorblock, skip-silence, speed-dial, speed-dial-surprise, speed-dial-links, dislikes, discovery-auto, playtime, sleep-log, `pod-bookmarks:v1:*`.
TIDAK ikut (sengaja): `scrobble:config` (API secret/session key/token) dan `shareReceipts` (token kelola tautan) = rahasia; `custom-font` (menunjuk berkas lokal yang tidak ikut backup); penanda/cache/antrean perangkat (`legacy-*`, `downloads-import`, `scrobble:pending`, `quickpicks`, `podcastEpisodes`, `lyric-index*`, `local-audio-asked`, `discovery-auto-done`, `speed-dial-links-refresh`, `cast-device`).
Tambahan: `musicverse:prepared-version:v1` dikecualikan (penanda versionCode perangkat).
`classifyLegacyKey` mengenali `mv2:` aman sebagai Setting (sebelumnya dibuang sebagai "Foreign" saat restore).

## 3. Restore menimpa + menyegarkan
- `runBackupRestore`: sesudah penggabungan, kunci di `BACKUP_OVERWRITE_KEYS` (pengaturan: unduhan, engine, EQ, boost, tombol notifikasi, penyedia lirik, mini player, radio, smart shuffle, pref koleksi/playlist, speed, sponsorblock, skip-silence, speed-dial, discovery-auto) MENIMPA nilai perangkat. Kunci data lain tetap "yang sudah ada menang".
- Tema: `restoreBackup` menulis kunci tema dari cadangan ke SharedPreferences lalu `ThemeModel.reload()` (baru, memanggil `ThemeStore.reload()`) di thread UI: tema, tema tersimpan, kurangi gerakan, ikon ikut tema LANGSUNG berlaku.
- Model pengaturan lain (pemutaran, unduhan, EQ, dll.) membaca nilai saat dibuat, jadi berlaku saat aplikasi dibuka lagi. Popup hasil menambahkan kalimat itu (`backup_restored_settings`, en + in).

## 4. Foto profil di akun (Firestore) + rekonsiliasi antar-HP
- Firestore `users/{uid}` kini punya `avatarUpdatedAt` (ms) dan `avatarHasCloud` (bool). Berkas foto tetap di B2 (`/v1/avatar`); Firestore hanya penanda. `firestore.rules` tidak perlu diubah.
- Lokal: `ProfileAvatarStore.localStamp/setLocalStamp/markChanged` (kv `profile_avatar_stamp:<uid>`). Stempel dicatat saat pengguna mengganti / memilih "Pakai foto Google" (`AccountSyncScreen`).
- `pushLocal` / `dropCloud` menulis penanda sesudah berhasil; gagal tulis penanda tidak fatal.
- `reconcile` (saat layar Akun dibuka), tanpa kerjaan tertunda: stempel cloud lebih baru -> foto cloud menggantikan lokal (atau lokal dihapus bila HP lain pakai foto Google); lokal lebih baru -> unggah ulang; sama -> diam. Penanda belum ada (akun lama) -> jalur lama + penanda dilengkapi. Kerjaan tertunda tetap diselesaikan lebih dulu.

## Berkas berubah
shared: `BackupFormat.kt`, `BackupExporter.kt`, `LegacyImportRunner.kt`, `LegacyKeys.kt`, `theme/ThemeStore.kt`.
androidApp: `MusicVerseApp.kt`, `ui/settings/{BackupModel,BackupScreen,ThemeModel,AccountSyncScreen}.kt`, `firebase/AvatarCloud.kt`, `ui/image/ProfileAvatarStore.kt`, `res/values{,-in}/strings.xml`.

## Belum / catatan
- Belum dikompilasi dan belum diuji (tes unit baru juga belum ditulis).
- Scrobble & font kustom tidak ikut backup (lihat alasan di atas); bila mau scrobble ikut, putuskan dulu soal rahasia di berkas backup.
- Restore pengaturan non-tema butuh buka ulang aplikasi untuk berlaku penuh.
- `VERSION` masih 6.1.0 (belum dinaikkan).
