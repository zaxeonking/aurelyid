package id.my.aurely.shared.legal

sealed interface LegalBlock {
    data class Paragraph(val text: String) : LegalBlock

    data class Bullets(val items: List<String>) : LegalBlock
}

data class LegalSection(val id: String, val title: String, val body: List<LegalBlock>)

data class LegalDoc(
    val slug: String,
    val title: String,
    val updated: String,
    val intro: String,
    val sections: List<LegalSection>,
)

const val LEGAL_CONTACT_URL: String = "https://github.com/zaxeonking/aurelyid/issues"

object LegalDocs {
    val Privacy: LegalDoc =
        LegalDoc(
            slug = "privacy",
            title = "Privacy Policy",
            updated = "December 23, 2026",
            intro =
                "Aurely is a music player app for Android. This page explains what data is processed, where it goes, and what you can control. In short: an account is optional, there are no ads and no trackers, and your playlists and play history only leave your device if you sign in and use sync or cloud backup, or use a sharing feature.",
            sections =
                listOf(
                    LegalSection(
                        id = "ringkasan",
                        title = "1. Summary",
                        body =
                            listOf(
                                LegalBlock.Bullets(
                                    listOf(
                                        "No sign-up or login. We do not ask for your name, email, or phone number to use the app.",
                                        "Your playlists, play history, settings, and downloaded songs are stored on your device. Copies go to a server only as described in section 4, when you use an account or a sharing feature.",
                                        "There are no ads, analytics SDKs, or automatic error reporting in the app.",
                                        "To search for and play songs, the app talks directly to third-party services. Those services can see your IP address and the requests you send. Details are in section 4.",
                                    ),
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "pengelola",
                        title = "2. Who runs it",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "Aurely is developed and run by an independent developer (referred to as “we”). How to contact us is described in section 11.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "data-perangkat",
                        title = "3. Data stored on your device",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "The app stores the following locally so that it can work:",
                                ),
                                LegalBlock.Bullets(
                                    listOf(
                                        "Playlists you load or create, your Collection, and the history of songs you played.",
                                        "Settings (equalizer, playback, downloads, mini player mode, and similar).",
                                        "Song and cover files you download, along with the download index and lyrics saved for offline use.",
                                    ),
                                ),
                                LegalBlock.Paragraph(
                                    "All of it lives in the app’s storage (the app’s own folder under Android/data). If you turn on the option to copy to the Music folder in download settings, a copy of each song is also placed in your device’s Music folder. Downloaded song files are never sent to us. It is lost if you clear the app’s data or uninstall the app, except for backup files you saved yourself through the Backup menu or copies in the Music folder.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "pihak-ketiga",
                        title = "4. Data sent to third-party services",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "The app contacts the following services directly from your device, only when the related feature is used. Each service has its own privacy policy and we do not control it. All services automatically receive your IP address and basic technical information (for example the device type) from your connection.",
                                ),
                                LegalBlock.Bullets(
                                    listOf(
                                        "Music, audio, video, podcast, and metadata services: your search keywords, links you paste, and song titles and artists, to search, play, or download and to fetch cover art.",
                                        "Lyrics services: song title, artist, and duration.",
                                        "Song matching services: title and artist, to match songs whose titles are in a different script and for song suggestions.",
                                        "Backup metadata service: links you paste, only if fetching them directly fails.",
                                        "Third-party backup audio source: song links. This feature is OFF by default and only becomes active if you turn it on in download settings.",
                                        "GitHub (github.com, api.github.com): checking for and downloading app updates. GitHub receives your IP address as with any ordinary web request.",
                                        "Google Fonts (fonts.googleapis.com, fonts.gstatic.com): loading display fonts when you are online. Google receives your IP address. Without internet, the app uses system fonts.",
                                        "Aurely account and sync (Google Firebase: Google Sign-In, Firebase Authentication, and Cloud Firestore): only if you sign in. Your email address, name, profile photo address, playlists, followed artists, some settings, your play history (the source of Listening Recap), your Recently played list, your listening-time log, and your sleep timer log are stored under your account ID, and only your account can read them. Deleting your account removes them.",
                                        "Cloud backup and custom profile photo (our own server, stored on Backblaze B2): only if you sign in and tap Back up to cloud or set a custom photo. The backup file and this copy of the photo are stored under your account ID and are deleted together with your account. A custom photo is also public: a second copy is uploaded to our own server so it can be shown on your profile and in chats and rooms. It is not private, and anyone who has its link can view it without signing in. Removing the photo or deleting your account deletes this public copy, although devices or caches that already loaded it may keep it for a while.",
                                        "Playlist share links (our own server, or Firestore if made with an account): only if you create a link. The playlist name and song details (not audio files) are stored and can be seen by anyone who has the link. The creator can revoke the link.",
                                        "Friends and private chat (Google Firebase Cloud Firestore and Cloud Messaging, plus our own server): only if you sign in and use them. We store your ID, username, friend requests, friend list, block list, private messages (including songs and Listen Together invites you send), when messages were delivered and read, title points, and, unless you turn it off, the song you are playing, which your accepted friends can see. Shared playlists store the playlist name, members, songs, who added them, and who played which song and when; anyone with the invite link can see the name and members, and only friends of the owner can join. There is no public user list: other signed-in users who know your exact ID can see your name, photo, username, title points, and listening summary. The summary is sent automatically when you are signed in and open the app: library counts, minutes and plays, listening patterns by hour and day, and your top songs and artists, never your full play history. A username is created from your account name if you have not chosen one. Messages are readable by you and that friend; they are not end-to-end encrypted, so we can technically access them. Removing a friend hides the chat but keeps the history, which returns if you become friends again. Deleting a chat only hides it on that phone; it is not removed from the server or from your friend's phone. To deliver notifications our server reads the request or message and passes it through Google. Deleting your account removes this data, except songs you added and your play history in shared playlists owned by others, which stay stored with your ID.",
                                        "Listen Together (our own server): only while you are in a room, if you are the host, the app sends the details of the song being played and of your play queue (up to 100 songs: title, artist, album, duration, cover and song link, but never audio files or audio addresses), play/pause and position to the other members of that room. Every member's chosen first name and emoji avatar are shown to the room, and short emoji reactions are passed on to the other members without being stored. A random device code is used so a reconnecting device keeps its place. If you are signed in to a Aurely account and choose to join with it (you can join as a guest instead), the app sends a Firebase sign-in token to this server only to verify the account; the room then shows your first name, your profile photo address and an account mark to its members, and your account ID is remembered for that room only, to restore the host role and to keep removed people out. If a guest suggests a song, its title, artist, album, duration, cover and song link are passed to the host only; if the host requires approval, the guest's display name is shown to the host while the guest waits, and a random device code of people the host removed is remembered for that room so they cannot rejoin. Nothing is kept after the room closes; rooms are deleted when they end and after at most 12 hours.",
                                    ),
                                ),
                                LegalBlock.Paragraph(
                                    "We do not build profiles, do not combine data across services, and do not sell or share data with anyone.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "izin",
                        title = "5. Android permissions and why",
                        body =
                            listOf(
                                LegalBlock.Bullets(
                                    listOf(
                                        "Internet and network state: searching, playing, and downloading songs, and knowing whether you are on Wi-Fi or mobile data.",
                                        "Foreground service (media playback and data sync) and keeping the device awake: so that music and downloads do not stop when the screen turns off.",
                                        "Notifications: showing player controls and download progress.",
                                        "Ignoring battery optimization: preventing the system from stopping music in the background. The app only opens the system settings screen, and the decision stays with you.",
                                        "Installing packages: installing app updates (APK) that you chose to download yourself.",
                                    ),
                                ),
                                LegalBlock.Paragraph(
                                    "Aurely does not request access to contacts, location, microphone, SMS, or photos. The camera is requested only when you tap Scan QR code to join a Listen Together room; frames are analyzed on your device and are never stored or uploaded.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "tidak-dilakukan",
                        title = "6. What we do not do",
                        body =
                            listOf(
                                LegalBlock.Bullets(
                                    listOf(
                                        "We do not show ads or sell ad space.",
                                        "We do not install third-party analytics, trackers, or error reporting.",
                                        "We do not send the contents of your playlists, history, or download list to our own servers. The exceptions are share links you create and the play queue a Listen Together host shares with their room (section 4), which is not stored, and the account sync you turn on by signing in: your playlists, followed artists, some settings, your play history (the source of Listening Recap), your Recently played list, your listening-time log, and your sleep timer log are then stored in Firebase under your account (and cloud backups, if you use them, on Backblaze B2 through our server), only you can read them (a custom profile photo is the exception: it has a public copy, see section 4), and they are deleted when you delete your account.",
                                        "We do not sell any data.",
                                    ),
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "situs",
                        title = "7. Website",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "The Aurely website is only an information page with download links. The site does not use accounts, tracking cookies, or analytics. The hosting provider and CDN may record standard access logs (for example IP address and browser type) for security and operations. The download button takes you to GitHub, which has its own privacy policy. The suggestion and review form, on the website and in the app, sends its contents to our server: your message, star rating, and any contact you enter; the website also sends the name and device you type, and the app sends your device model, Android version, and app version. If you are signed in to the app, your account ID is stored with the message so we can reply to you. Your IP address is used to limit how many messages can be sent. Messages are read by the maintainer and kept until deleted; deleting your account also deletes the ones linked to it.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "keamanan",
                        title = "8. Storage and security",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "The security of data on your device depends on your device (screen lock, system updates). Account data is restricted so only your account can read it. Backup files you export are not encrypted, so keep them somewhere you trust. No system is completely risk-free, and we cannot guarantee absolute security.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "anak",
                        title = "9. Children",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "The app does not require personal data from anyone, and we do not knowingly collect children’s data beyond what the optional features in section 4 need. Parents or guardians who are concerned about what their child plays should supervise their use of the app.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "kontrol",
                        title = "10. Your choices and controls",
                        body =
                            listOf(
                                LegalBlock.Bullets(
                                    listOf(
                                        "Delete playlists, history, or downloads directly inside the app.",
                                        "Delete all app data through Android Settings > Apps > Aurely > Storage, or uninstall the app.",
                                        "Revoke the notification permission at any time through system settings.",
                                        "Leave the third-party backup audio source option turned off.",
                                    ),
                                ),
                                LegalBlock.Paragraph(
                                    "If you have an account, you can delete it inside the app; synced data, backups, your photo, and account share links are deleted with it. For data held by the third-party services in section 4, contact those services directly.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "perubahan",
                        title = "11. Changes and contact",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "If this policy changes, the date at the top of the page is updated and important changes are noted in the release notes. Questions about privacy can be sent through the contact below.",
                                ),
                            ),
                    ),
                ),
        )

    val Terms: LegalDoc =
        LegalDoc(
            slug = "terms",
            title = "Terms of Service",
            updated = "November 6, 2026",
            intro =
                "By installing or using Aurely, you agree to the terms below. If you do not agree, do not install or use the app.",
            sections =
                listOf(
                    LegalSection(
                        id = "tentang",
                        title = "1. About Aurely",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "Aurely is a music player app. We do not store, provide, or sell music. The app only helps you organize playlists and search for and play songs from third-party services, then play them on your device.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "pemakaian",
                        title = "2. Permitted use",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "You may use Aurely for personal, non-commercial purposes. You agree not to:",
                                ),
                                LegalBlock.Bullets(
                                    listOf(
                                        "sell, rent, or redistribute songs you download through the app;",
                                        "use the app to break the law or violate the rights of others;",
                                        "overload or disrupt the third-party services the app uses, for example with excessive automated requests;",
                                        "sell or distribute modified versions of the app using the Aurely name or logo.",
                                    ),
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "konten",
                        title = "3. Music and copyright",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "All songs, lyrics, and covers belong to their respective creators, labels, or rights holders. We do not grant you a license to that content.",
                                ),
                                LegalBlock.Paragraph(
                                    "You are responsible for making sure the way you use the app, including playing, downloading, and saving songs for offline listening, complies with the copyright law that applies where you are and with the terms of service of the sources. These rules can differ between countries and can change.",
                                ),
                                LegalBlock.Paragraph(
                                    "Rights holders who believe there has been an infringement can contact us through the contact in section 12, naming the song or content concerned. We will respond reasonably.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "pihak-ketiga",
                        title = "4. Third-party services",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "Aurely depends on services we do not control. Those services can change, block requests, or stop at any time, and that can cause some or all features (search, playback, downloads, lyrics) to fail without notice. We do not guarantee that any particular song can always be found or played.",
                                ),
                                LegalBlock.Paragraph(
                                    "Aurely is an independent app and is not affiliated with Apple, Google, or any music service. All names and brands belong to their respective owners.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "pemasangan",
                        title = "5. Installation and updates",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "Aurely is distributed as an APK file through the official GitHub releases page linked from this site. Android will ask for the “install from this source” permission because the app does not come through an app store. Install only from that official link. We are not responsible for APKs you get from elsewhere, because their contents may have been altered by others.",
                                ),
                                LegalBlock.Paragraph(
                                    "Updates are optional. Some visual updates can be downloaded in the background and applied when the app is reopened.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "data-kuota",
                        title = "6. Data, quota, and battery",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "Playing and downloading songs uses internet data and battery. Set download limits (for example Wi-Fi only) in Settings. You are responsible for data charges from your carrier. Keep a backup from the Backup menu so your playlists are not lost when app data is cleared.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "tanpa-jaminan",
                        title = "7. No warranty",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "Aurely is provided as is and as available, without warranty of any kind, including that the app will always run, be error-free, or be fit for a particular purpose.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "tanggung-jawab",
                        title = "8. Limitation of liability",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "To the extent permitted by applicable law, the developer is not liable for indirect or consequential damages, loss of data, or disruption arising from use of the app or from third-party services. These terms do not remove rights that cannot be waived under the law.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "kekayaan",
                        title = "9. Intellectual property",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "The Aurely name, logo, appearance, and app code belong to the developer, except open-source components that are subject to their respective licenses.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "penghentian",
                        title = "10. Termination",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "You can stop using Aurely at any time by uninstalling the app. We may stop or change the app at any time, including removing features or closing distribution.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "perubahan",
                        title = "11. Changes to the terms",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "These terms may be updated. The date at the top of the page shows the latest version, and important changes are noted in the release notes. If you keep using the app after a change, you are considered to have accepted the new terms.",
                                ),
                            ),
                    ),
                    LegalSection(
                        id = "hukum",
                        title = "12. Governing law and contact",
                        body =
                            listOf(
                                LegalBlock.Paragraph(
                                    "These terms are governed by the laws of the Republic of Indonesia. Questions, complaints, or copyright notices can be sent through the contact below.",
                                ),
                            ),
                    ),
                ),
        )
}
