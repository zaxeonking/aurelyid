# Dipindah ke situs web

Halaman tautan bagikan `/p/<kode>` dan poster pratinjau `/api/og` sekarang ada di repo situs web (folder `web/`, proyek Vercel
`musicverseid`, Root Directory = `web`):

- `web/api/_share.mjs`: ambil data (Supabase untuk kode `a...`, Firestore untuk `u...`)
- `web/api/p.mjs`: halaman tautan + tag Open Graph
- `web/api/og.mjs`: poster 1200x630 (`@vercel/og`)

Env Vercel: `SUPABASE_SHARE_URL`, `SUPABASE_SHARE_KEY`, `FIREBASE_API_KEY`, `FIREBASE_PROJECT_ID`. Lihat `web/README.md`.
Domain tautan di aplikasi: `SHARE_WEB_BASE` di `shared/.../share/ShareCode.kt`.

## Gambar pratinjau tautan = poster aplikasi (27 Nov 2026)
`web-share/og.mjs` menggantikan `web/api/og.mjs`: menggambar poster playlist yang SAMA dengan aplikasi
(`PlaylistPoster.kt`): tiga sampul (tengah tegak, kiri-kanan miring), judul, jumlah lagu, 1200x630.
Ganti latar: `BACKDROP` di og.mjs dan `POSTER_BACKDROP` di PlaylistPoster.kt (`cover` / `paper`).
Pastikan `og:image` di `p.mjs` = `https://<domain>/api/og?c=<kode>` (+ `og:image:width/height` 1200/630, `twitter:card=summary_large_image`).
