# Integrasi Supabase Account — status implementasi V2

## Proyek dan keamanan
- Account project: `https://iybqvgdpstbumbxyobnw.supabase.co`.
- Account terpisah dari Guest/Share. Jangan mencampur URL/key kedua proyek.
- Android dan web hanya memakai publishable key. Jangan pernah memasukkan `sb_secret_` / `service_role` ke aplikasi atau web.
- Password dikirim melalui HTTPS ke Supabase Auth; password tidak di-hash atau disimpan di client. Hash password dikelola Supabase Auth (bcrypt).
- Android access/refresh token disimpan AES-GCM di SharedPreferences dengan key non-exportable Android Keystore; file prefs dikecualikan dari backup. Sesi provider Spotify/YouTube Music/Apple tetap terpisah.

## Auth yang diimplementasikan
- Android: register (email/password/username), login, restore/refresh session, logout lokal (remote revoke best-effort), reset email, update password API.
- Web `/account`: register, login, logout, reset password, set password baru, persist session, auto-refresh.
- Username disimpan di Supabase Auth user metadata (`username`), format 3–24 karakter `[a-z0-9_]`.
- Redirect verifikasi/reset tetap memerlukan Site URL + Redirect URLs yang benar di Supabase Dashboard.

## Cloud Sync V1 yang diimplementasikan
- Android: transport REST Supabase, paginated fetch (Range), batched upsert, local/cloud merge engine, automatic WorkManager trigger.
- Merge playlist: gabungan berdasarkan playlist ID; lagu dideduplikasi memakai identitas track yang sudah dipakai domain; track cloud yang belum ada ditambahkan lokal.
- Playlist Liked Songs (`my-liked`) dan Liked Podcasts (`my-liked-podcasts`) disimpan kanonis di `mv_playlists` + `mv_playlist_tracks`; `mv_liked_tracks` sengaja tidak dipakai agar tidak dobel.
- Followed artists memakai `FollowedArtistStore` yang sudah ada.
- Settings memakai allowlist eksplisit (`mv_user_settings`) dan snapshot per key untuk mendeteksi perubahan. Awal merge memilih cloud bila sudah ada; konflik edit bersamaan memilih lokal.
- Sinkron langsung setelah login, periodik setiap 12 jam, perubahan playlist di-debounce, perubahan followed artist memicu sync. Settings akan ikut pada siklus berikutnya.
- Tidak ada DELETE/tombstone di V1. Penghapusan track/playlist belum disinkronkan; data cloud lama dapat muncul kembali. Jangan menambahkan penghapusan cloud sebelum sistem tombstone/outbox dirancang.

## Yang tetap harus dilakukan di dashboard
1. Jalankan `docs/supabase/account-sync-v1.sql` di project Account.
2. Jalankan `docs/supabase/verify-account-sync-v1.sql`; pastikan keenam tabel RLS aktif dan policy hanya `authenticated` + `auth.uid()`.
3. Aktifkan Email provider, atur Site URL dan Redirect URLs web, serta SMTP untuk email verifikasi/reset.
4. Android build: set `SUPABASE_ACCOUNT_URL` dan `SUPABASE_ACCOUNT_KEY` sebagai Gradle property/environment.
5. Web deploy: set `VITE_SUPABASE_ACCOUNT_URL` dan `VITE_SUPABASE_ACCOUNT_KEY`.

## Batas status
- Belum menjalankan build, unit test, instrumented test, SQL di Supabase, maupun network test. Sesuai instruksi pemilik, pengujian dilakukan setelah tahap implementasi.
- Web adalah portal Account/auth; sumber data playlist dan settings saat ini berada di Android. Web tidak mengedit playlist/settings.
- Username belum diberi constraint unik lintas akun; profil edit dan konflik username perlu tahap lanjutan.
