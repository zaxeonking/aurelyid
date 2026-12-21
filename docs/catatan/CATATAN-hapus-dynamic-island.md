# Dynamic Island dihapus

Atas permintaan pemilik, seluruh fitur Dynamic Island (pil pemutar lewat layanan aksesibilitas) dibuang, termasuk tahap lirik, warna
aksen kustom, gestur, gaya kaca, dan geser di tiruan layar. Dihapus: `IslandAccessibilityService`, `IslandOverlay`, `IslandPrefs`,
`IslandSettingsSection`, `res/xml/island_accessibility_config.xml`, deklarasi `<service>` di manifest, semua string `*island*`
(EN + ID), pemanggilan di `PlaybackSettingsScreen`, dan `CATATAN-dynamic-island.md`.
Dampak: aplikasi tidak lagi meminta/mengikat layanan aksesibilitas; Pengaturan > Pemutaran tidak punya bagian Dynamic Island.
Perubahan lain tetap: geser dari recent apps = musik berhenti (`CATATAN-geser-recent-hentikan-musik.md`).
DITULIS, belum dikompilasi dan belum dicoba di perangkat.
