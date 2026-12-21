# Account Cloud Sync — implementation note V2

The original V1 transport-only note is superseded by the implementation described in `CATATAN-integrasi-account-v1.md` and `../README-ACCOUNT-SYNC-V2.md`.

Implemented components now include:
- paginated Supabase REST fetch and chunked upsert transport;
- additive playlist/track merge using the existing repository and track identity rules;
- canonical liked-playlist mapping (`my-liked`, `my-liked-podcasts`);
- followed artist merge through `FollowedArtistStore`;
- allowlisted settings merge with per-key snapshot state;
- WorkManager immediate + 12-hour periodic sync scheduling.

Still intentionally absent in V1: cloud deletion/tombstones, a durable per-mutation outbox, and web-side playlist editing. See the integration note for setup and limitations. No tests/build/live SQL execution have been run yet.
