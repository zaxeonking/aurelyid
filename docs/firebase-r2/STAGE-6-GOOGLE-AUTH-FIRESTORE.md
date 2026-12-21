# Stage 6 — Firebase Google Sign-In + Firestore profile bootstrap

## Project lock
- Firebase project ID: `musicverse-app`
- Project number: `841689535787`
- Web OAuth client ID: `841689535787-9e53mj8fju3hm6eq21g2d6d3mki91o06.apps.googleusercontent.com`
- Android application IDs: `com.musicverse.app` and `com.musicverse.app.dev`
- The `musicverse-515409` / `818842751313-...` OAuth client is not used.

## Implemented in this phase
- Android Credential Manager Google ID-token flow.
- Firebase Authentication sign-in with Google credential.
- Firebase profile bootstrap at `users/{uid}` using merge writes.
- Profile fields: `uid`, `provider`, `displayName`, `email`, `photoURL`, `createdAt`, `updatedAt`.
- Firebase sign-out.
- Account UI reads Firebase user name/email/photo; profile photo follows current theme fallback.
- Supabase Guest/Share code is unchanged.

## Required Firebase Console steps
1. Confirm Google provider is enabled in Firebase Authentication.
2. Confirm SHA-1 and SHA-256 for the actual release/debug signing certificates are registered for the matching Android app entries.
3. Confirm Google OAuth consent screen is configured and the Web client ID above belongs to `musicverse-app`.
4. Create/enable the Cloud Firestore database in `musicverse-app`.
5. Publish the repository `firestore.rules` rules to Firestore Rules.

## Firestore data layout (initial)
`users/{uid}` is the account profile document. Future sync collections should live below this path, e.g. `users/{uid}/settings/{docId}`, `users/{uid}/library/{docId}`, and `users/{uid}/playlists/{docId}`.

## Important migration boundary
This phase does not migrate the old Supabase Account Cloud Sync transport. Existing Supabase Account Auth and Sync implementation remains in the source as a compatibility path for old stored sessions and is not used by the new Account login card. Do not delete the Supabase Account backend or database until Firestore sync migration, merge semantics, account deletion, and rollback are implemented and tested. Supabase Guest/Share remains active.

## Validation status
- Source/config edits: written.
- Automated Android build: not run in this environment; Gradle wrapper JAR is absent in this source snapshot and no Android SDK/device is available here.
- Firebase network sign-in / Firestore write: requires user-side Firebase Console setup and device test.
