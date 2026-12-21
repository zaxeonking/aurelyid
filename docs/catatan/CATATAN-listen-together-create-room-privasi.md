# Listen Together — opsi publik / privat saat membuat room

## Perubahan
- Form Create Room menambahkan saklar Public room.
- Mode publik (default) muncul di daftar Public Rooms.
- Mode privat tidak diterbitkan ke direktori publik, tetapi tetap dapat dimasuki menggunakan kode undangan.
- Android mengirim `isPublic` pada `POST /v1/together/create`.
- Worker meneruskan pilihan ke Durable Object Room.
- `RoomLogic` menyimpan `isPublic` dalam snapshot agar pilihan bertahan setelah hibernasi/restart.
- Request lama tanpa body tetap kompatibel dan dianggap publik.
- Chat tidak diubah; tetap Coming Soon.

## Verifikasi
- `cd cloudflare/together && npm test`: 66 tes lulus, 0 gagal.
- Tes baru memeriksa opsi privat diteruskan oleh router, default tetap publik, dan room privat tidak menghasilkan ringkasan direktori serta tetap privat setelah restore.
- Build Android belum diverifikasi karena project tidak menyertakan `gradlew` dan executable Gradle tidak tersedia di lingkungan ini.
- Worker belum di-deploy. Perubahan baru berlaku setelah deploy Worker dan build APK terbaru.

## Belum dikerjakan
- Nama room dan deskripsi khusus (saat ini judul di direktori tetap mengikuti lagu host).
- Pilihan cover room khusus (saat ini cover mengikuti cover lagu host).
- QR Code / undangan.
