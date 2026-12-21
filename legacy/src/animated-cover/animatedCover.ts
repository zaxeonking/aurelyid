// Sampul bergerak untuk MusicVerse legacy (Capacitor/React). Port dari overlay Kotlin v29
// (AnimatedCover.kt + AppleAnimatedCoverSource.kt). Tanpa dependensi framework.

export interface AnimatedCover {
  videoUrl: string;
  source: 'apple' | string;
}

export interface AnimatedCoverSource {
  /** null = tidak ada / tidak yakin cocok. Boleh melempar galat (tidak di-memo, dicoba lagi nanti). */
  find(title: string, artist: string, album: string): Promise<AnimatedCover | null>;
}

export interface HttpResponse {
  status: number;
  text: string;
}
/** Pembungkus HTTP. Di Capacitor pakai capacitorHttp.ts supaya tidak kena CORS. */
export type HttpGet = (url: string, headers?: Record<string, string>) => Promise<HttpResponse>;

const norm = (s: string) =>
  s
    .toLowerCase()
    .replace(/\([^)]*\)|\[[^\]]*\]/g, ' ')
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();

export function titleMatches(wanted: string, got: string): boolean {
  const a = norm(wanted);
  const b = norm(got);
  return !!a && !!b && (a === b || a.startsWith(b + ' ') || b.startsWith(a + ' '));
}

export function artistMatches(wanted: string, got: string): boolean {
  const a = norm(wanted);
  const b = norm(got);
  if (!a || !b) return false;
  const names = wanted.split(/[,&]/).map(norm).filter(Boolean);
  return a === b || names.some((n) => n === b || b.includes(n) || n.includes(b));
}

/**
 * Mencoba sumber berurutan. Hasil "ada" di-memo selama proses hidup, "tidak ada" selama missTtlMs.
 * Kunci = artis + album (lagu satu album berbagi hasil).
 */
export class AnimatedCoverRepository {
  private memo = new Map<string, { cover: AnimatedCover | null; at: number }>();
  private inflight = new Map<string, Promise<AnimatedCover | null>>();

  constructor(
    private sources: AnimatedCoverSource[],
    private opts: { missTtlMs?: number; memoSize?: number; now?: () => number } = {},
  ) {}

  find(title: string, artist: string, album: string): Promise<AnimatedCover | null> {
    const base = (album || title).trim().toLowerCase();
    const who = artist.trim().toLowerCase();
    if (!base || !who) return Promise.resolve(null);
    const key = `${who}|${base}`;
    const now = this.opts.now ?? Date.now;
    const hit = this.memo.get(key);
    if (hit && (hit.cover || now() - hit.at < (this.opts.missTtlMs ?? 6 * 3600_000))) {
      this.memo.delete(key);
      this.memo.set(key, hit); // segarkan urutan LRU
      return Promise.resolve(hit.cover);
    }
    const running = this.inflight.get(key);
    if (running) return running;
    const p = this.lookup(title, artist, album, key, now).finally(() => this.inflight.delete(key));
    this.inflight.set(key, p);
    return p;
  }

  private async lookup(title: string, artist: string, album: string, key: string, now: () => number) {
    let failed = false;
    let found: AnimatedCover | null = null;
    for (const s of this.sources) {
      try {
        found = await s.find(title, artist, album);
      } catch {
        failed = true;
        found = null;
      }
      if (found) break;
    }
    if (found || !failed) {
      this.memo.set(key, { cover: found, at: now() });
      const max = this.opts.memoSize ?? 200;
      while (this.memo.size > max) this.memo.delete(this.memo.keys().next().value as string);
    }
    return found;
  }
}

// ---------------------------------------------------------------- Apple Music

const WEB_BASE = 'https://music.apple.com';
const API_BASE = 'https://amp-api.music.apple.com';
const FALLBACK_TTL = 6 * 3600_000;
const SKEW = 60_000;

function b64urlJson(part: string): Record<string, unknown> | null {
  try {
    const pad = part.replace(/-/g, '+').replace(/_/g, '/');
    const bin = atob(pad + '='.repeat((4 - (pad.length % 4)) % 4));
    return JSON.parse(new TextDecoder().decode(Uint8Array.from(bin, (c) => c.charCodeAt(0))));
  } catch {
    return null;
  }
}

/**
 * Token pengembang pemutar web music.apple.com, dibaca dari bundel skrip halaman publik (tidak ditanam di kode).
 * Jalur TIDAK resmi: bila Apple mengubah halamannya, hasil null dan fitur diam-diam mati.
 */
export class AppleTokenProvider {
  private token: string | null = null;
  private expiresAt = 0;
  private pending: Promise<string | null> | null = null;

  constructor(private http: HttpGet, private now: () => number = Date.now) {}

  async get(forceRefresh = false): Promise<string | null> {
    if (!forceRefresh && this.token && this.now() < this.expiresAt - SKEW) return this.token;
    this.pending ??= this.fetchFresh().finally(() => (this.pending = null));
    return this.pending;
  }

  private async fetchFresh(): Promise<string | null> {
    const page = await this.http(`${WEB_BASE}/us/browse`);
    const script = page.status === 200 ? /\/assets\/index[^"'\s>]*\.js/.exec(page.text)?.[0] : undefined;
    if (!script) return this.set(null, 0);
    const js = await this.http(`${WEB_BASE}${script}`);
    if (js.status !== 200) return this.set(null, 0);
    for (const m of js.text.matchAll(/eyJ[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+/g)) {
      const payload = b64urlJson(m[0].split('.')[1]);
      if (!payload || payload.iss == null) continue; // token pemutar web membawa `iss`
      const exp = Number(payload.exp);
      return this.set(m[0], Number.isFinite(exp) && exp > 0 ? exp * 1000 : this.now() + FALLBACK_TTL);
    }
    return this.set(null, 0);
  }

  private set(t: string | null, exp: number) {
    this.token = t;
    this.expiresAt = exp;
    return t;
  }
}

/** Apple `editorialVideo` album: video persegi HLS (motionSquareVideo1x1, lalu motionDetailSquare). */
export class AppleAnimatedCoverSource implements AnimatedCoverSource {
  constructor(private http: HttpGet, private tokens: AppleTokenProvider, private storefront = 'us') {}

  async find(title: string, artist: string, album: string): Promise<AnimatedCover | null> {
    const wanted = album || title;
    const q = encodeURIComponent(`${artist} ${wanted}`);
    const found = await this.getJson(`${API_BASE}/v1/catalog/${this.storefront}/search?term=${q}&types=albums&limit=5`);
    const rows: any[] = found?.results?.albums?.data ?? [];
    const row = rows.find(
      (r) => titleMatches(wanted, r?.attributes?.name ?? '') && artistMatches(artist, r?.attributes?.artistName ?? ''),
    );
    if (!row?.id) return null;
    const detail = await this.getJson(
      `${API_BASE}/v1/catalog/${this.storefront}/albums/${encodeURIComponent(row.id)}?extend=editorialVideo`,
    );
    const video = detail?.data?.[0]?.attributes?.editorialVideo;
    for (const key of ['motionSquareVideo1x1', 'motionDetailSquare']) {
      const url = video?.[key]?.video;
      if (typeof url === 'string' && url.startsWith('https://')) return { videoUrl: url, source: 'apple' };
    }
    return null;
  }

  /** 401/403 memicu satu kali ambil-ulang token. Galat lain = null. */
  private async getJson(url: string): Promise<any | null> {
    for (let attempt = 0; attempt < 2; attempt++) {
      const token = await this.tokens.get(attempt === 1);
      if (!token) return null;
      const r = await this.http(url, {
        Authorization: `Bearer ${token}`,
        Origin: WEB_BASE,
        Accept: 'application/json',
      });
      if (r.status >= 200 && r.status < 300) {
        try {
          return JSON.parse(r.text);
        } catch {
          return null;
        }
      }
      if (r.status !== 401 && r.status !== 403) return null;
    }
    return null;
  }
}
