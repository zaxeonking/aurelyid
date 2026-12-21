import { artistMatches, titleMatches, type AnimatedCover, type AnimatedCoverSource, type HttpGet, type HttpResponse } from './animatedCover';

export type HttpPostJson = (url: string, body: unknown, headers?: Record<string, string>) => Promise<HttpResponse>;

export interface SpotifyCanvasConfig {
  /** sha256 persisted-query operasi Canvas dari pemutar web. Kosong = sumber nonaktif (bukan kredensial, tapi berganti). */
  canvasHash: string;
  /** Nama operasi GraphQL untuk hash di atas. */
  operationName: string;
  partnerUrl?: string;
}

/**
 * Sampul bergerak (Canvas) Spotify: cari lagu -> URI -> query persisted partner -> URL .mp4 canvaz.scdn.co.
 * Memakai token anonim pemutar web, tanpa token developer. Tidak resmi: bentuk balasan diparse longgar.
 */
export class SpotifyCanvasSource implements AnimatedCoverSource {
  constructor(
    private get: HttpGet,
    private post: HttpPostJson,
    private tokens: { get(force?: boolean): Promise<string | null> },
    private cfg: SpotifyCanvasConfig,
  ) {}

  async find(title: string, artist: string, _album: string): Promise<AnimatedCover | null> {
    if (!/^[0-9a-f]{64}$/.test(this.cfg.canvasHash) || !this.cfg.operationName) return null;
    const uri = await this.trackUri(title, artist);
    if (!uri) return null;
    const res = await this.authed((t) =>
      this.post(
        this.cfg.partnerUrl ?? 'https://api-partner.spotify.com/pathfinder/v1/query',
        {
          operationName: this.cfg.operationName,
          variables: { uri },
          extensions: { persistedQuery: { version: 1, sha256Hash: this.cfg.canvasHash } },
        },
        { Authorization: `Bearer ${t}`, 'Content-Type': 'application/json;charset=UTF-8' },
      ),
    );
    const url = res && /https:\/\/canvaz\.scdn\.co\/[^"\s\\]+?\.mp4/.exec(res.text)?.[0];
    return url ? { videoUrl: url, source: 'spotify' } : null;
  }

  private async trackUri(title: string, artist: string): Promise<string | null> {
    const q = encodeURIComponent(`${title} ${artist.split(',')[0]}`);
    const res = await this.authed((t) =>
      this.get(`https://api.spotify.com/v1/search?q=${q}&type=track&limit=5`, { Authorization: `Bearer ${t}` }),
    );
    if (!res) return null;
    let items: any[] = [];
    try {
      items = JSON.parse(res.text)?.tracks?.items ?? [];
    } catch {
      return null;
    }
    const hit = items.find(
      (i) =>
        titleMatches(title, i?.name ?? '') &&
        artistMatches(artist, (i?.artists ?? []).map((a: any) => a?.name).join(', ')),
    );
    return typeof hit?.uri === 'string' && hit.uri.startsWith('spotify:track:') ? hit.uri : null;
  }

  /** Satu kali ambil-ulang token bila 401/403. Galat lain = null. */
  private async authed(call: (token: string) => Promise<HttpResponse>): Promise<HttpResponse | null> {
    for (let attempt = 0; attempt < 2; attempt++) {
      const t = await this.tokens.get(attempt === 1);
      if (!t) return null;
      const r = await call(t);
      if (r.status >= 200 && r.status < 300) return r;
      if (r.status !== 401 && r.status !== 403) return null;
    }
    return null;
  }
}
