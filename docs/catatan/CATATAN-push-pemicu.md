# Push FCM: pemicu tersambung

Status: DITULIS. Tes Node Worker `cloudflare/together` dijalankan (89 lulus, termasuk 3 tes undangan baru). Kotlin, SQL, dan skrip BELUM
dikompilasi/dijalankan (sandbox tanpa Gradle/Supabase). Uji: `./gradlew :shared:testAndroidHostTest :androidApp:assembleDebug`.

- Rilis artis: `PushRegistrar.syncArtistTopics(names)` dipanggil dari `MusicVerseApp.onCreate` mengikuti `followedArtistsModel.list`
  (menunggu `awaitLoaded()`, jeda 2 dtk lewat `collectLatest`). Hanya selisih langganan yang dikirim; yang gagal dicoba lagi.
  Topik: `PushRegistrar.artistTopicForName` (ASCII apa adanya, selain itu `artist_x<16 heks SHA-256>`); `send-artist-release.mjs` identik.
- Playlist bagikan: `ImportShareModel.onSaved` -> `PushRegistrar.setShareFollowed(kode, true)` (topik `share_<kode>`, hanya `a...`).
  Server: `docs/supabase/push-triggers.sql` (trigger + pg_net + Vault).
- Dengar bareng: `POST /v1/together/invite` (router.js, invite.js, `Room.verifyHost`). Belum ada UI pemilih akun di app.
- Saklar: `PushSettingsModel` + `PushSection` di Pengaturan > Pemutaran (string EN/ID, ikon `SettingsIcons.Bell`).
