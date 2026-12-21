# Lyrics: Romanization & Translation live toggles

## Perubahan
- Menu Lyrics Translation memiliki sakelar terpisah untuk `Show Romanization (Latin)` dan `Show Translation`.
- Kedua pilihan disimpan pada SharedPreferences lokal dan diamati langsung oleh Compose, sehingga tampilan berubah tanpa reload lagu atau tombol Apply.
- Romanisasi bawaan dari sumber lirik tetap digunakan; sakelar hanya mengatur visibilitasnya.
- Sakelar terjemahan hanya menyembunyikan/menampilkan hasil yang tersedia dan tidak menghapus cache atau hasil terjemahan.
- Untuk dua baris duet dengan `agent` berbeda dan timestamp yang saling tumpang tindih, tampilan dikelompokkan: lirik + romanisasi penyanyi pertama, lirik + romanisasi penyanyi kedua, lalu terjemahan penyanyi pertama dan kedua.
- Baris non-duet tetap menampilkan terjemahannya setelah baris tersebut.

## Batasan yang masih berlaku
- Adapter terjemahan saat ini hanya benar-benar mendukung deteksi otomatis/Inggris ke Indonesia untuk mode Meaning.
- Mode Pronunciation dan Romanization pada pemilih `How to translate` masih berupa pilihan UI; belum ada engine untuk menghasilkan kedua jenis keluaran itu.
- Romanisasi ditampilkan hanya jika tersedia dari sumber lirik; fitur ini tidak membuat transliterasi baru.
- Tidak dilakukan build, compile, atau pengujian perangkat.
