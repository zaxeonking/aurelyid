# Push FCM (Firebase Cloud Messaging) + Supabase

Alur: app mendaftar ke FCM -> token dicatat (tamu: Supabase `mv_push_devices`; login: Firestore `users/{uid}/pushDevices`) ->
server memanggil Edge Function `send-push` -> FCM mengirim pesan data-only -> `MvMessagingService` menampilkan notifikasi.
Siaran (pengumuman, rilis artis) memakai TOPIK FCM, jadi tidak butuh token tersimpan.

## Jenis push dan kanalnya
| type | kanal Android | target biasa | route contoh |
|---|---|---|---|
| `announcement` | Pengumuman | topik `announcements` | `musicverse://settings/update` |
| `together_invite` | Undangan Dengar bareng (tinggi) | `uids` / `install_ids` | `https://musicverseid.vercel.app/t/<kode>` |
| `share_updated` | Pembaruan playlist yang dibagikan | `uids` / `install_ids` | `musicverse://p/<kode>` |
| `artist_release` | Rilis baru artis | topik `artist_<kunci>` | `musicverse://search` |

Pengguna bisa mematikan tiap jenis di Pengaturan Android > Notifikasi > MusicVerse (kanal terpisah).

## Setup sekali jalan
1. **Firebase Console** (proyek `musicverse-app`): Cloud Messaging sudah aktif lewat `google-services.json` yang ada.
   Project settings > Service accounts > **Generate new private key** (JSON). Jangan di-commit.
2. **Supabase (proyek Guest/Share)**: SQL Editor > jalankan `docs/supabase/push-schema.sql` (setelah `anon-share-schema.sql`).
3. **Secrets + deploy** (Supabase CLI):
   ```
   supabase secrets set PUSH_SECRET="$(openssl rand -hex 32)"
   supabase secrets set FCM_SERVICE_ACCOUNT="$(cat service-account.json)"
   supabase functions deploy send-push --no-verify-jwt
   ```
4. **Firestore rules**: deploy `firestore.rules` (menambah koleksi `pushDevices`).
5. Build app. Izin `POST_NOTIFICATIONS` sudah diminta saat peluncuran.

## Contoh pengiriman
```
curl -X POST "https://<proyek>.supabase.co/functions/v1/send-push" \
  -H "x-push-secret: $PUSH_SECRET" -H "Content-Type: application/json" \
  -d '{"type":"announcement","title":"MusicVerse 6.1","body":"Ada fitur baru!","route":"musicverse://settings/update","to":{"topic":"announcements"}}'

# ke satu akun (mis. undangan Dengar bareng dari Worker)
-d '{"type":"together_invite","title":"Budi mengajak dengar bareng","body":"Ketuk untuk gabung","route":"https://musicverseid.vercel.app/t/ABCD12","to":{"uids":["<uid Firebase>"]}}'
```
Respons: `{"targets":n,"sent":n,"removed":n,"failed":n}`. Token yang dijawab FCM "UNREGISTERED" dihapus otomatis.

## Keamanan
- `x-push-secret` = satu-satunya kunci pengirim. Simpan HANYA di server/Worker (jangan di app/web). Ganti bila bocor.
- Service account FCM hanya ada di secret Supabase, bukan di APK. App hanya memakai kunci publik.
- Klien tidak percaya pesan: jenis harus dikenal, teks dibatasi, `route` hanya tautan MusicVerse (`PushPayloadParser`, teruji).
  Push khusus akun (`uid`) dibuang bila akun yang masuk di perangkat berbeda.
- Pendaftaran token lewat RPC dengan batas laju per IP (`share_allow`), tabel terkunci RLS.

## Pemicu otomatis (sudah tersambung di kode)
| Jenis | Pemicu | Yang perlu kamu siapkan |
|---|---|---|
| `share_updated` | Trigger SQL `shared_playlist_push` (BEFORE UPDATE di `shared_playlists`) memanggil `send-push` lewat pg_net ke topik `share_<kode>`. Penerima berlangganan saat menekan **Simpan ke Pustaka**. Maks. 1 push/jam/playlist. Hanya tautan tanpa akun (`a...`). | Jalankan `docs/supabase/push-triggers.sql`, lalu dua `vault.create_secret` di kepala berkasnya (`push_secret`, `push_url`). |
| `together_invite` | Worker `musicverse-together`: `POST /v1/together/invite` `{code, hostToken, uids[<=5], hostName?}`. Hanya host room (hostToken); maks. 10 undangan/jam/room; satu panggilan `send-push` per uid. | Di `cloudflare/together`: isi `PUSH_URL` di `wrangler.toml`, `npx wrangler secret put PUSH_SECRET` (nilai SAMA dengan Supabase), `npx wrangler deploy`. |
| `together_chat` | Worker `musicverse-together`: tiap pesan chat room memberi push ke anggota BERAKUN lain (satu panggilan `send-push` per uid; teks dipotong 120 karakter; judul = nama pengirim + judul room; rute = tautan room). Penjaga: cooldown 60 dtk per penerima, maks. 8 penerima per pesan, anggaran 120 push/jam/room. App menahannya saat tampil di depan; kanal sendiri (Pengaturan Android > MusicVerse > Pesan chat Dengar bareng). | Sama dengan `together_invite` (`PUSH_URL`, `PUSH_SECRET`); deploy ulang `send-push` (jenis baru): `npx supabase functions deploy send-push --no-verify-jwt`. |
| `artist_release` | App berlangganan topik `artist_<kunci>` otomatis dari daftar **Ikuti** (jeda 2 dtk, hanya selisih; maks. 200 artis). Server mengirim dengan `docs/supabase/send-artist-release.mjs`. | `PUSH_URL` dan `PUSH_SECRET` di lingkungan skrip. |
| `announcement` | `curl` di atas (topik `announcements`). | - |

Kunci topik artis = nama tanpa spasi/tanda baca, huruf kecil (`artist_taylorswift`); nama non-ASCII memakai `artist_x<16 heks SHA-256>`. Skrip
`send-artist-release.mjs` memakai aturan yang sama dengan app, jadi cukup beri nama artisnya.

```
PUSH_URL=https://<proyek>.supabase.co/functions/v1/send-push PUSH_SECRET=... \
  node docs/supabase/send-artist-release.mjs "Tulus" "Single baru" "Dengarkan sekarang"
```

Saklar **Pengaturan > Pemutaran > Notifikasi dorongan** mematikan/menyalakan semuanya (token dihapus, topik dilepas, lalu dipasang lagi saat dinyalakan).

## Batas yang perlu diketahui
- **Undangan Dengar bareng**: server sudah siap, tetapi app belum punya cara memilih siapa yang diundang (belum ada daftar teman / pencari akun),
  jadi belum ada tombol "Undang" di app. Begitu ada sumber `uid` (mis. anggota room sebelumnya), app cukup memanggil endpoint di atas.
- **Rilis artis**: tidak ada pendeteksi rilis otomatis. Server tidak tahu siapa mengikuti siapa (hanya topik), dan app tidak mengecek katalog di latar.
  Rilis dikirim lewat skrip di atas (manual, atau dijadwalkan dari sumber rilis yang kamu pilih).
- **Playlist bagikan mode akun** (`u...`, Firestore): belum ada pemicu push; hanya mode tanpa akun.
- Langganan `share_<kode>` tidak dilepas otomatis saat playlist dihapus dari Pustaka (tautan kedaluwarsa = tidak ada push lagi). Penerima bisa mematikan kanalnya di Android.
- Kunci lock dependensi (`lockAllConfigurations`): setelah menambah `firebase-messaging`, jalankan `./gradlew dependencies --write-locks`.
