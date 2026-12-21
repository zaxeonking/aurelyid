# Playlist podcast: episode belum pernah diputar tak bisa diputar/diunduh (23 Nov 2026)

Status: DITULIS, belum dikompilasi/diuji (tanpa Gradle). Uji: `./gradlew :shared:allTests`, lalu `:androidApp:assembleDebug`.

Penyebab: pemutar memakai "pin" (judul+acara -> id video) yang HANYA dipasang `PodcastSearch.pinEpisodes`, dan itu hanya dipanggil
`SearchModel.playEpisodes` (tab Cari). Dari playlist podcast tak ada pin, jadi `SourceMatcher` jatuh ke pencarian judul biasa dan sering gagal
(juga untuk unduhan, karena pakai `resolve` yang sama). Pin juga dibatasi 500 dan hilang bila playlist datang dari Cadangan/impor.

Perbaikan: `WantedTrack` kini membawa `trackId`; `podcastPickFromId()` (TrackMatch.kt) membuat pilihan sumber langsung dari id `ytpod:<videoId>`
(YouTube Music) atau `ytpod:apple.<id>` (Apple Podcasts); `SourceMatcher.resolveInternal` memakainya bila tak ada pin tersimpan.
Berlaku untuk putar, antrean, dan unduh dari mana pun. Tes baru: `PodcastPickFromIdTest`.
