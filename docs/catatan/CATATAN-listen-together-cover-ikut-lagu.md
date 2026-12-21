# Listen Together — cover room kembali mengikuti cover lagu
DITULIS, belum dikompilasi di perangkat (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`.

- `TogetherScreen.kt` (halaman Buat room): bagian "Cover room" (preview, tombol "Pilih dari galeri"/"Ganti cover", pesan error) dihapus, begitu juga state picker dan fungsi `encodeTogetherCover`. `createRoom(...)` tidak lagi mengirim cover.
- `cloudflare/together/src/room-logic.js` `publicSummary`: cover = cover custom room (bila ada, untuk room lama) kalau tidak, `track.cover` lagu yang sedang diputar host (https saja). Jadi cover di Public Rooms berganti mengikuti lagu.
- Tes `room-logic.test.js` diperbarui; 75 tes Worker lulus.
- Jalur backend upload cover (`coverBase64`, endpoint `/v1/together/cover`) dibiarkan, tidak dipakai klien. Param `coverBase64` di `TogetherModel/Controller/Transport` default-nya kosong, jadi tetap kompatibel.
- Perlu deploy ulang Worker agar lobi memakai cover lagu.
