# Listen Together — checkpoint Identitas Room v23

Basis: `MusicVerse-listen-together-v22-create-room-privacy.zip`.

## Yang diubah pada checkpoint ini
- Form Create Room Android sekarang memiliki kolom nama room (maks. 80 karakter) dan deskripsi (maks. 240 karakter).
- Preview teks identitas room ditampilkan sebelum room dibuat.
- Android mengirim `isPublic`, `title`, dan `description` pada `POST /v1/together/create`.
- Shared `TogetherController` dan `TogetherTransport` meneruskan metadata ke transport.
- Cloudflare Worker membersihkan karakter kontrol, membatasi panjang metadata, dan menolak body create lebih dari 4 KiB.
- RoomLogic menyimpan nama/deskripsi ke snapshot Durable Object sehingga tetap ada setelah hibernasi/restore.
- Public summary menggunakan nama room khusus jika diisi; jika kosong, judul lagu masih menjadi fallback judul agar kompatibel dengan room lama.
- Deskripsi ikut diteruskan ke public directory.
- Cover lagu TIDAK lagi dipakai sebagai cover room di public summary. Ini mencegah cover room berubah mengikuti lagu.
- Tidak ada Cloudflare R2 yang ditambahkan.

## Belum selesai — Tahap A belum boleh dianggap tuntas
- Pemilih cover dari galeri Android.
- Kompresi gambar dan upload cover ke Worker.
- Penyimpanan gambar cover persisten di Durable Object dan endpoint pengambilan cover.
- Preview visual cover sebelum room dibuat.
- Menampilkan deskripsi/cover identitas di kartu lobi.
- Uji integrasi Android ↔ Worker dan uji antarperangkat.

## Keamanan dan kompatibilitas
- Host token tetap hanya dikembalikan sekali oleh endpoint create; tidak ditambahkan ke public directory.
- Room privat tetap tidak menghasilkan public summary.
- Metadata dibatasi dan dibersihkan pada Worker.
- Body create dibatasi maksimal 4 KiB.
- Room lama yang tidak memiliki `roomTitle`/`roomDescription` tetap dipulihkan dengan nilai kosong dan perilaku judul lama.

## Pengujian
- `cd cloudflare/together && npm test`: 69 tes lulus, 0 gagal.
- Android build belum dijalankan: ZIP sumber ini tidak menyertakan `gradlew` dan lingkungan saat pengerjaan tidak memiliki perintah `gradle`.
- Worker belum dideploy; endpoint produksi belum diverifikasi.

## Berikutnya
Lanjutkan cover custom tanpa R2: pilih rancangan penyimpanan gambar yang sesuai batas Durable Object, implementasikan picker/kompresi di Android, endpoint upload dan baca cover yang hanya dapat ditulis host, lalu tambahkan pengujian Worker dan integrasi. Setelah itu uji build Android di lingkungan pengguna.


## Update v24
Lihat `CATATAN-listen-together-identitas-room-v24.md`. Cover galeri kini dikompresi di Android dan dikirim saat create, lalu disimpan sebagai SQLite BLOB pada Durable Object tanpa R2. 73 tes backend lulus; build Android dan runtime Cloudflare belum diverifikasi.
