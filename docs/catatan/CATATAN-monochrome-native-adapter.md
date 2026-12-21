# Monochrome native adapter — implementation update

- Monochrome is registered in the existing `audioSourcePlugins`, so automatic playback and `ManualSearcher` share the same provider adapter.
- Search follows the supplied official web client source: `GET https://apiv2.monochrome.st/catalog/search/tracks?q=...&limit=8`.
- Playback uses three distinct official listen URLs: `/listen/{id}?q=lossless`, `?q=high`, and `?q=low`, each carrying the current session as `s`.
- The existing `DownloadQuality` ordering path selects the matching actual endpoint rendition. The adapter does not fabricate quality by changing a display label.
- LOSSLESS is preflighted with `Range: bytes=0-41`; the `fLaC` signature and STREAMINFO fields are parsed before it is offered. Sample rate, channels, and bit depth flow into the existing Stream Info sheet.
- HIGH and LOW remain available if the lossless endpoint is missing or does not return FLAC. Their bitrate remains unknown until runtime; no unsupported bitrate claim is shown.
- The official `https://monochrome.st/challenge` WebView flow forwards only the challenge's origin-verified `monochrome-challenge` completion token to native code, which exchanges it at `POST https://apiv2.monochrome.st/session`.
- Session data is process-memory-only. Expiry is checked with the upstream 30-minute renewal margin; HTTP 401 clears the session. The user must complete the official challenge again to reactivate.
- `ApiHttp.getBytes` provides bounded binary reads and propagates coroutine cancellation.

## Validation limits

- Static source review only. No Gradle build, Gradle test, assemble, Kotlin compilation, or Android build was run.
- The archive does not include a Gradle wrapper JAR and this task explicitly prohibits builds.
- Live challenge completion, real session exchange, server availability, quality response MIME, and decoder behavior still require a real-device/network check.
- FLAC header/STREAMINFO verification does not prove an untranscoded master or bit-perfect device output.
