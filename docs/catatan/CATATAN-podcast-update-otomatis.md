# Podcast: update otomatis, episode terbaru di paling atas (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji: `./gradlew :shared:allTests :androidApp:assembleDebug`.

## Perilaku
- Saat kamu tekan **Simpan ke Podcast** (langsung, bukan lewat pilih playlist) di halaman acara, acara itu otomatis **diikuti**.
- Episode baru dicek: tiap 6 jam (WorkManager, perlu internet), tiap aplikasi dibuka, dan tiap halaman Podcasts dibuka.
- Episode baru masuk **paling atas** playlist (urutan sumber, terbaru di depan).
- Episode yang pernah terlihat tidak ditambah lagi, jadi episode lama yang kamu hapus tidak hidup kembali.
- Playlist yang dihapus otomatis berhenti diikuti. Daftar ikuti ikut Cadangan (`mv:podcastFollows:v1`).

## Berkas
Baru: `shared/library/PodcastFollows.kt` (+ `PodcastFollowsTest`), `androidApp/.../podcast/PodcastUpdateWorker.kt`, `PodcastUpdateScheduler.kt`.
Diubah: `MusicVerseApp` (store, updater, jadwal), `PlaylistPickerModel` (`followPodcast`), `SearchScreen`, `AppRoot`.

## Batasan
- Hanya podcast yang disimpan LAGI lewat tombol Simpan ke Podcast yang diikuti. Playlist podcast lama perlu ditekan Simpan sekali.
- Jalur "pilih playlist" di sheet belum ikut mengikuti.
- Urutan terbaru-di-depan mengandalkan urutan dari YouTube Music (`podcastEpisodes`); belum ada tanggal rilis di `Track`.
- Belum ada tombol berhenti ikuti di UI (`PodcastFollowStore.unfollow` sudah ada).
