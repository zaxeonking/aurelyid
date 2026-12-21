# Monochrome provider integration audit

This audit compares the uploaded MusicVerse project with both supplied upstream archives: `Mochy-Music-main.zip` and `monochrome-main.zip`.

## Upstream behavior verified from source

- Mochy's native module uses `https://tracks.monochrome.st/search/tracks` and `https://tracks.monochrome.st/track/{id}` for its built-in streamer, plus optional relay servers.
- Mochy's built-in streamer obtains a real Cloudflare Turnstile response from `https://monochrome.st/challenge`, then exchanges it with `POST https://apiv2.monochrome.st/session`.
- The supplied Monochrome web client has the current catalog flow at `https://apiv2.monochrome.st/catalog/search/tracks` and the quality-aware stream resolver at `https://apiv2.monochrome.st/listen/{id}?q=low|high|lossless`.
- The Monochrome web client's quality mapping is LOW → `q=low`, HIGH → `q=high`, LOSSLESS → `q=lossless`; the endpoint chooses the rendition. A label alone is not evidence of lossless output.
- The official client keeps session data in its playback-session module, uses the `s` query parameter for protected hosts, renews 30 minutes before expiry, and clears a session after an HTTP 401.
- Mochy's own module validates actual FLAC bytes and parses the STREAMINFO block before advertising a FLAC stream.

## MusicVerse integration

- `MonochromeSourcePlugin` is registered in `MusicVerseApp.audioSourcePlugins`; it is therefore used by both `SourceMatcher` and `ManualSearcher`, not by a parallel unused provider registry.
- The adapter uses the Monochrome web client's `/catalog/search/tracks` and `/listen/{id}` endpoints and keeps all existing YouTube, JioSaavn, and Apple Podcasts plugins intact.
- Search maps track ID, playable state, title, artists, album, duration, and artwork into the existing `SourceHit` model.
- Three distinct stream URLs are returned with real `q` parameters. The existing `DownloadQuality` ordering pipeline selects the matching rendition (LOSSLESS/HIGH/LOW); no label-only quality substitution is used.
- The lossless endpoint is requested with `Range: bytes=0-41`. Its `fLaC` signature and STREAMINFO header are checked for sample rate, channel count, and bit depth. If the lossless rendition is unavailable or is not FLAC, HIGH and LOW remain available; 401 clears the in-memory session and 429 is surfaced as a rate-limit failure.
- Source quality and validated FLAC STREAMINFO values are carried through `StreamSource`, `SourceMatcher`, and `ResolvedAudio` into the existing Stream Info sheet. Runtime decoder format remains separately reported by Media3.
- The official Turnstile WebView activation screen remains the only way to obtain a real session. Session values are held in process memory only; they are not hardcoded, logged, or persisted to plaintext storage.
- `ApiHttp.getBytes` adds a bounded, cancellation-aware binary range request without changing existing text/JSON networking behavior.

## Important limitations

- The `SourcePlugin.streams(hitId)` contract does not accept a requested quality. MusicVerse exposes the three distinct Monochrome renditions and adapts the existing `DownloadQuality` sorter to select among them.
- Monochrome session refresh requires the user to complete the official Turnstile challenge again. The app does not automate or bypass Cloudflare.
- Session state is intentionally memory-only; restarting the app requires another official activation. Encrypted persistent session storage has not been added.
- LOW/HIGH response MIME and exact bitrate are not asserted from provider labels. MusicVerse leaves bitrate unknown and relies on the decoder for runtime format; only LOSSLESS is preflight-validated as FLAC and its STREAMINFO fields are surfaced.
- A source-byte FLAC check proves the returned stream begins with a valid FLAC signature and plausible STREAMINFO fields. It does not prove the original master was never transcoded upstream or that Android output is bit-perfect.
- No Gradle build, test, assemble, Kotlin compilation, or Android build was run, as explicitly requested. Live API/WebView behavior still requires device validation.
