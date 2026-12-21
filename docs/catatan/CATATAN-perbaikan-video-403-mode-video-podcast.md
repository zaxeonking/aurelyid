# Perbaikan: mode Video / Podcast hanya jadi cover (HTTP 403) (18 Des 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle & jaringan). Uji: `./gradlew :shared:allTests`, build `:androidApp`, lalu di perangkat.

## Bukti dari rekaman layar (Screen_Recording_20261218_162645.mp4)
Urutan toast debug setelah pil Video diketuk (podcast Raditya Dika, video `nwl-UI`):
`tap pill video=true` -> `fetch? want=true has=false` -> `fetch done local=false ok=true` (URL stream didapat) ->
`exo ERROR_CODE_IO_BAD_HTTP_STATUS ... Response code: 403` -> `playErr id=nwl-UI` -> `exo ... 403` lagi -> `fetch?` lagi (klien berikutnya).
Jadi bukan soal tampilan/cover: googlevideo MENOLAK URL video (403), baik lewat jalur berpotongan maupun jalur polos, lalu
`VideoModeState.playbackError()` menukar klien sampai habis -> `fail()` -> kembali ke Audio (cover diam). Audio tetap jalan
karena URL audionya diterima.

## Penyebab (yang terlihat di kode)
1. `YoutubeStreamSession.videoStream()` mengambil video dari klien PERTAMA yang mengembalikan `video/mp4`, tanpa menguji URL-nya.
   Klien itu bisa saja bukan yang URL videonya diterima server (URL audio dan video sebuah klien nasibnya bisa beda).
2. Pemutar video memakai `DefaultHttpDataSource` (HttpURLConnection) + hanya `User-Agent`; mesin audio (yang jalan) dan Mochy
   memakai OkHttp. Mochy juga meneruskan seluruh `headers` + `clientName` dari backend-nya dan punya PO token (`po_token.html`).
3. Pada 403, `playbackError()` tetap mencoba jalur `plain` dulu (pasti 403 lagi), memperlambat pergantian klien.

## Perubahan
- `YoutubeApi.probeStatus(url, ua)` (baru): GET `Range: bytes=0-1`, hasil kode HTTP / null (jaringan).
- `YoutubeSourcePlugin.kt` `videoStream()`: tiap klien diuji dulu; 401/403/410 = lewati ke klien berikutnya; semua ditolak = null
  (UI langsung `fail()` dengan pesan "video tidak tersedia", tanpa putaran galat pemutar).
- `VideoMode.kt`: `lastErrorDetail`; galat 401/403/410 tidak lagi mencoba jalur polos, langsung ganti klien.
- `VideoCoverView.kt`: upstream HTTP jadi `OkHttpDataSource` (klien bersama `VideoHttp`), header `Accept: */*`, UA = klien peminta.
- `androidApp/build.gradle.kts`: tambah `media3-datasource-okhttp`.
- Tes: `videoStreamSkipsClientWhoseUrlIsForbidden`, `videoStreamReturnsNullWhenEveryClientIsForbidden`.

## Kalau masih jadi cover setelah ini
Berarti SEMUA klien (VISIONOS, ANDROID_VR, ANDROID, IOS) ditolak untuk video itu, kemungkinan besar karena googlevideo
mewajibkan PO token untuk format video (audio kadang masih lolos). Itu tak bisa diperbaiki dengan header; perlu PO token
(seperti `po_token.html` + solver di Mochy) atau sumber video lain. Toast debug akan menunjukkan `fetch done ... ok=false`.
