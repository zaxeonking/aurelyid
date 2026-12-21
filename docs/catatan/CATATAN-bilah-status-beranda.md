# Bilah status Beranda menyatu dengan latar

Belum dikompilasi/diuji di perangkat.

- Penyebab pita gelap: `HomeTopGlow` baru mulai di bawah spacer bilah status.
- `MvAppShell`: Beranda tanpa spacer dan tanpa `mvTopEdgeFade`.
- `HomeScreen`: cahaya digambar sampai tepi atas; daftar tetap mulai di bawah bilah status.
- `AppRoot`: banner di Beranda diberi `statusBarsPadding`.
