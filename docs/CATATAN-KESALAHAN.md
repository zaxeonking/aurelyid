# Catatan kesalahan (baca sebelum mengubah kode Kotlin)

Tujuannya supaya kesalahan yang sama tidak terulang. Tambahkan entri baru tiap build merah.

## Daftar cek sebelum kirim

- [ ] Tidak ada variabel/parameter bernama `id` di lingkup yang menulis nama lengkap `id.my.aurely...` (pakai `import`, atau ganti nama variabel).
- [ ] Parameter baru tidak ditaruh setelah lambda terakhir (`onClick`); semua pemanggil fungsinya sudah dicek.
- [ ] Sesudah edit otomatis (cari-ganti), perubahan dipastikan masuk ke fungsi yang benar, bukan fungsi lain yang isinya mirip.
- [ ] Kalau belum di-compile, katakan terus terang. Penentu akhirnya build GitHub Actions.

## Riwayat

### 22 Des 2026, build V3 merah (`compileReleaseKotlin`)

| File | Pesan error | Sebab | Perbaikan |
| --- | --- | --- | --- |
| `push/PushNotifier.kt` | `Unresolved reference 'my' on receiver of type 'Int'` | `val id` menutupi paket `id.my.aurely` | Ganti jadi `notificationId` |
| `ui/home/HomeHeader.kt` | `No value passed for parameter 'onClick'` | `dot` ditambah setelah `onClick`, jadi lambda di belakang masuk ke `dot` | `dot` dipindah sebelum `onClick` di `DrawerEntry` |
| `ui/home/HomeHeader.kt` | `No parameter with name 'dot' found` | `dot` masuk ke `DrawerProfileRow`, bukan `DrawerRow` | Dipindah ke `DrawerRow` |

### 22 Des 2026, V3.23 - V3.27 (ketemu saat cek, belum sempat di-build)

| File | Masalah | Sebab | Perbaikan (V3.28) |
| --- | --- | --- | --- |
| `res/values*/strings.xml` | String `friends_you` ganda (build akan gagal di penggabungan resource) | Menambah string tanpa mencari nama yang sudah ada | Ganti jadi `friends_you_prefix`. Selalu `grep` nama string sebelum menambah |

### 22 Des 2026, build V3 merah (`compileReleaseKotlin`), ChatNotification

| File | Pesan error | Sebab | Perbaikan (V3.38) |
| --- | --- | --- | --- |
| `push/ChatNotification.kt` | `Unresolved reference 'AppearancePrefs'` | File baru memakai objek dari paket lain tanpa `import` | Tambah `import id.my.aurely.app.appearance.AppearancePrefs`. File baru: cek semua `import`-nya |
