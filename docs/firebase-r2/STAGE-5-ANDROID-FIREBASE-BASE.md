# Stage 5 — Android Firebase foundation

## Locked Firebase project

- Project ID: `musicverse-app`
- Production package: `com.musicverse.app`
- Debug package: `com.musicverse.app.dev`
- Android Firebase config: `androidApp/google-services.json`
- Debug variant config: `androidApp/src/debug/google-services.json`

Both JSON files were inspected and point to `musicverse-app`. Do not replace them with files from `musicverse-id`.

## Added

- Google Services Gradle plugin `4.6.0`
- Firebase Android BoM `35.2.0`
- Firebase Authentication Android SDK
- Cloud Firestore Android SDK
- `MusicVerseFirebase` service accessor

## Deliberately not migrated yet

- Existing Supabase Account Auth and Supabase Account Sync remain in place temporarily so the current account flow is not broken mid-migration.
- Supabase Guest/Share remains untouched and is a separate feature.
- R2 remains backup/object storage only; it is not used as the live sync database.

## Required Firebase Console checks

1. Enable Google as a sign-in provider in Firebase Authentication.
2. Confirm OAuth client IDs exist for both Android package variants and register the signing certificate SHA-1/SHA-256 fingerprints used for local and release builds.
3. Create/enable Cloud Firestore in the same `musicverse-app` project and deploy authenticated per-user rules before enabling writes.
4. Add a Web app OAuth client ID for Credential Manager's server client ID. The current Android JSON includes an Android OAuth client but does not expose a web client ID in this source archive. Do not substitute the API key or Android client ID.

## Build status

The source wiring is added, but a Gradle build has not been run in this environment. The repository snapshot has no Gradle wrapper JAR, so build verification must happen in the user's Android Studio/CI environment after Gradle sync.
