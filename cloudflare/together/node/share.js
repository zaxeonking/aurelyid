// Bagikan playlist TANPA AKUN untuk VPS (pengganti RPC Supabase). Satu tautan = satu berkas JSON di <dataDir>/shares/<kode>.json.
// Jalur: /v1/together/share/{save,get,update,revoke} (di bawah /v1/together/ supaya nginx tidak perlu diubah).
// Jawaban selalu HTTP 200 {"ok":true,...} atau {"ok":false,"error":"<kode>"} (kode sama dengan versi Supabase lama).
// Masa berlaku: 30 hari sejak dibuat atau terakhir DIPERBARUI pemilik; dibaca penerima tidak memperpanjang.
import { createHash, randomBytes, randomInt, timingSafeEqual } from 'node:crypto';
import { mkdirSync, readdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

export const CODE_RE = /^a[2-9a-hjkmnp-z]{9}$/; // sama dengan ShareCode.kt (awalan a = tanpa akun)
const ALPHABET = '23456789abcdefghjkmnpqrstuvwxyz'; // 31 karakter, tanpa i l o 0 1
export const TTL_MS = 30 * 24 * 3_600_000;
export const MAX_TRACKS_BYTES = 380_000; // badan total dibatasi 400k oleh nginx
const LIMITS = { save: 20, update: 60, revoke: 60 }; // per IP per jam

const sha = (s) => createHash('sha256').update(s).digest('hex');
const ok = (extra = {}) => ({ ok: true, ...extra });
const fail = (error) => ({ ok: false, error });

export function createShareStore(dataDir, { now = () => Date.now(), onUpdate } = {}) {
  const dir = join(dataDir, 'shares');
  mkdirSync(dir, { recursive: true });
  const hits = new Map();
  const file = (code) => join(dir, `${code}.json`);

  function read(code) {
    try {
      const row = JSON.parse(readFileSync(file(code), 'utf8'));
      if (row.expiresAt <= now()) return null;
      return row;
    } catch {
      return null;
    }
  }
  function write(code, row) {
    const tmp = `${file(code)}.tmp`;
    writeFileSync(tmp, JSON.stringify(row));
    renameSync(tmp, file(code)); // tulis atomik: pembaca tidak pernah melihat berkas setengah jadi
  }
  function allow(kind, ip) {
    const t = now();
    if (hits.size > 5000) hits.clear();
    const key = `${kind}:${ip}`;
    const cur = hits.get(key);
    if (!cur || t - cur.start >= 3_600_000) { hits.set(key, { start: t, count: 1 }); return true; }
    return ++cur.count <= LIMITS[kind];
  }
  function check(body) {
    const title = typeof body?.title === 'string' ? body.title.trim() : '';
    if (title.length < 1 || title.length > 60) return fail('invalid_title');
    const tracks = body?.tracks;
    if (!Array.isArray(tracks)) return fail('invalid_tracks');
    if (tracks.length === 0) return fail('empty');
    if (tracks.length > 1000) return fail('too_large');
    const text = JSON.stringify(tracks);
    if (Buffer.byteLength(text) > MAX_TRACKS_BYTES) return fail('too_large');
    return { title, tracks };
  }
  const owner = (code, token) => {
    const row = typeof code === 'string' && CODE_RE.test(code) ? read(code) : null;
    if (!row) return { err: fail(typeof code === 'string' && CODE_RE.test(code) ? 'not_found' : 'invalid_code') };
    const a = Buffer.from(sha(String(token ?? '')));
    const b = Buffer.from(row.tokenHash);
    if (a.length !== b.length || !timingSafeEqual(a, b)) return { err: fail('forbidden') };
    return { row };
  };

  return {
    sweep() {
      let n = 0;
      for (const name of readdirSync(dir)) {
        const code = name.replace(/\.json$/, '');
        if (!name.endsWith('.json') || !CODE_RE.test(code)) continue;
        try {
          if (JSON.parse(readFileSync(join(dir, name), 'utf8')).expiresAt <= now() - 86_400_000) { rmSync(join(dir, name)); n++; }
        } catch { /* berkas rusak: biarkan */ }
      }
      return n;
    },
    /** fn: save | get | update | revoke. */
    handle(fn, body, ip) {
      if (fn === 'get') {
        const row = typeof body?.code === 'string' && CODE_RE.test(body.code) ? read(body.code) : null;
        return row ? ok({ title: row.title, tracks: row.tracks }) : fail(CODE_RE.test(body?.code ?? '') ? 'not_found' : 'invalid_code');
      }
      if (!(fn in LIMITS)) return fail('not_found');
      if (!allow(fn, ip)) return fail('rate_limited');
      if (fn === 'save') {
        const v = check(body);
        if (v.ok === false) return v;
        for (let i = 0; i < 5; i++) {
          let code = 'a';
          for (let j = 0; j < 9; j++) code += ALPHABET[randomInt(ALPHABET.length)];
          if (read(code)) continue;
          const token = randomBytes(24).toString('base64url');
          write(code, { title: v.title, tracks: v.tracks, tokenHash: sha(token), expiresAt: now() + TTL_MS });
          return ok({ code, token });
        }
        return fail('busy');
      }
      const o = owner(body?.code, body?.token);
      if (o.err) return o.err;
      if (fn === 'revoke') { rmSync(file(body.code), { force: true }); return ok(); }
      const v = check(body);
      if (v.ok === false) return v;
      // Push "playlist diperbarui": hanya bila judul/isi berubah, maksimal sekali per jam per tautan.
      const changed = v.title !== o.row.title || JSON.stringify(v.tracks) !== JSON.stringify(o.row.tracks);
      const notify = changed && now() - (o.row.pushedAt ?? 0) >= 3_600_000;
      write(body.code, { ...o.row, title: v.title, tracks: v.tracks, expiresAt: now() + TTL_MS, ...(notify ? { pushedAt: now() } : {}) });
      if (notify) onUpdate?.(body.code, v.title);
      return ok();
    },
  };
}
