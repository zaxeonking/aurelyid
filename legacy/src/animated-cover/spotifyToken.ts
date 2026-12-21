import { registerPlugin } from '@capacitor/core';

interface SpotifyTokenPlugin {
  mint(): Promise<{ accessToken: string; expiresAtMs: number }>;
}
const Native = registerPlugin<SpotifyTokenPlugin>('SpotifyToken');

/** Token anonim pemutar web Spotify (tanpa akun, tanpa token developer), di-cache sampai kedaluwarsa. */
export class SpotifyTokenProvider {
  private token: string | null = null;
  private expiresAt = 0;
  private pending: Promise<string | null> | null = null;

  constructor(private now: () => number = Date.now) {}

  async get(forceRefresh = false): Promise<string | null> {
    if (!forceRefresh && this.token && this.now() < this.expiresAt - 60_000) return this.token;
    this.pending ??= Native.mint()
      .then((r) => {
        this.token = r.accessToken;
        this.expiresAt = r.expiresAtMs || this.now() + 30 * 60_000;
        return this.token;
      })
      .catch(() => null)
      .finally(() => (this.pending = null));
    return this.pending;
  }
}
