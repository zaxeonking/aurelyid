# Geser aplikasi dari recent apps = musik berhenti

Sebelumnya (D12-15) lagu yang sedang memutar dibiarkan lanjut saat aplikasi digeser dari recent apps. Sekarang `taskRemovedActionOf`
selalu `PauseAndStop`: musik dijeda, layanan + notifikasi berhenti, sesi (lagu + posisi) tetap tersimpan dan dipulihkan saat aplikasi dibuka.
Tes `ServiceLifecycleTest.taskRemovedAlwaysPausesAndStops` menggantikan tes lama. DITULIS, belum dikompilasi dan belum dicoba di perangkat.
Catatan: sebagian ROM (HyperOS) tidak selalu memanggil `onTaskRemoved` untuk layanan foreground; bila musik tetap lanjut setelah ini,
kabari untuk tambahan penanganan lain (mis. hentikan lewat `Application`/aktivitas terakhir).
