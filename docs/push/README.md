# Push notifikasi (FCM) lewat VPS

Push dikirim server VPS (`cloudflare/together/node/push.js`, rute `POST /v1/together/push`, header `x-push-secret`). Supabase tidak dipakai lagi.

- Kunci: service account Firebase proyek `aurely-id` di `/etc/together-fcm.json` (diinstal root, dibaca user `together`). `PUSH_SECRET` ada di `/etc/together.env`.
- Notifikasi pengumuman ke semua pengguna: kirim `{"type":"announcement","title":"...","body":"...","to":{"topic":"announcements"}}`.
- Rilis artis (topik `artist_<kunci>`, dihitung sama dengan app): jalankan DI VPS

```bash
S=$(sudo grep '^PUSH_SECRET=' /etc/together.env | cut -d= -f2-)
PUSH_URL=http://127.0.0.1:8787/v1/together/push PUSH_SECRET="$S" \
  node send-artist-release.mjs "Nama Artis" "Judul rilis" "Teks singkat"
```

Untuk lainnya (undangan, chat, tautan diperbarui) push dikirim otomatis oleh server. Token perangkat akun dibaca dari Firestore `users/{uid}/pushDevices`.
