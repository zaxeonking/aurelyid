// Listen Together tahap F: verifikasi ID token Firebase (RS256) untuk login opsional. Tidak butuh service account atau rahasia:
// hanya kunci publik Google (JWKS) dan ID proyek. Logika klaim sama dengan `verifyFirebaseClaims` di `cloudflare/dashboard-worker.js`
// (iss/aud = proyek, exp, iat, sub), ditambah penyegaran JWKS bila `kid` tidak dikenal (kunci Google berganti berkala).
// Catatan: docs/catatan/CATATAN-listen-together.md bagian 17.4 dan 31.

const JWKS_URL = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const JWKS_TTL_MS = 3_600_000; // 1 jam
const JWKS_MIN_REFETCH_MS = 60_000; // `kid` asing tidak boleh memicu unduh ulang lebih sering dari ini
export const MAX_TOKEN_CHARS = 4096; // ID token Firebase ~1 KB; selebihnya pasti bukan token
const MAX_UID = 128;
const MAX_PICTURE = 300; // lampiran soket DO dibatasi 2 KB; foto Google biasanya ~100-150 karakter
const CLOCK_SKEW_SEC = 300;

const enc = new TextEncoder();

function b64urlToBytes(s) {
  const pad = '='.repeat((4 - (s.length % 4)) % 4);
  const bin = atob(s.replaceAll('-', '+').replaceAll('_', '/') + pad);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function b64urlToJson(s) {
  return JSON.parse(new TextDecoder().decode(b64urlToBytes(s)));
}

let jwksCache = { keys: null, at: 0 };

async function defaultFetchJwks() {
  // `cf` hanya dikenal Workers (diabaikan di Node): biarkan tepi Cloudflare menyimpan JWKS selama 1 jam juga.
  const res = await fetch(JWKS_URL, { cf: { cacheTtl: 3600, cacheEverything: true } });
  if (!res.ok) throw new Error('jwks_fetch_failed');
  const body = await res.json();
  if (!Array.isArray(body?.keys)) throw new Error('jwks_bad');
  return body.keys;
}

/** Kunci untuk `kid`. Cache 1 jam; `kid` tak dikenal -> satu kali unduh ulang (paling sering tiap 60 dtk). */
async function findKey(kid, fetchJwks, nowMs) {
  const fresh = jwksCache.keys && nowMs - jwksCache.at < JWKS_TTL_MS;
  if (fresh) {
    const hit = jwksCache.keys.find((k) => k.kid === kid);
    if (hit) return hit;
    if (nowMs - jwksCache.at < JWKS_MIN_REFETCH_MS) return null;
  }
  jwksCache = { keys: await fetchJwks(), at: nowMs };
  return jwksCache.keys.find((k) => k.kid === kid) ?? null;
}

/** Hanya untuk tes/diagnosis: kosongkan cache JWKS. */
export function resetJwksCache() {
  jwksCache = { keys: null, at: 0 };
}

const cleanText = (v, max) => {
  if (typeof v !== 'string') return undefined;
  let out = '';
  for (const ch of v) {
    const c = ch.codePointAt(0);
    if (c >= 32 && c !== 127) out += ch;
  }
  const t = out.trim();
  return t && t.length <= max ? t : undefined;
};

/**
 * Memverifikasi ID token Firebase. Mengembalikan `{ uid, name?, picture? }` atau melempar Error (kode pendek di `message`:
 * `malformed`, `bad_header`, `unknown_kid`, `bad_signature`, `bad_claims`, `expired`, `bad_iat`, `invalid_subject`, `jwks_*`).
 * `picture` hanya dikembalikan bila URL https yang cukup pendek (dari token, jadi tidak bisa dipalsukan klien).
 * @param {{fetchJwks?: () => Promise<object[]>, now?: number}} opts disuntik supaya bisa diuji di Node.
 */
export async function verifyFirebaseIdToken(token, projectId, { fetchJwks = defaultFetchJwks, now = Date.now() } = {}) {
  if (typeof token !== 'string' || token.length === 0 || token.length > MAX_TOKEN_CHARS) throw new Error('malformed');
  if (typeof projectId !== 'string' || !projectId) throw new Error('no_project');
  const parts = token.split('.');
  if (parts.length !== 3) throw new Error('malformed');
  let header;
  let payload;
  try {
    header = b64urlToJson(parts[0]);
    payload = b64urlToJson(parts[1]);
  } catch {
    throw new Error('malformed');
  }
  if (header?.alg !== 'RS256' || typeof header.kid !== 'string' || !header.kid) throw new Error('bad_header');
  const jwk = await findKey(header.kid, fetchJwks, now);
  if (!jwk) throw new Error('unknown_kid');
  const key = await crypto.subtle.importKey('jwk', jwk, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']);
  let ok = false;
  try {
    ok = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', key, b64urlToBytes(parts[2]), enc.encode(`${parts[0]}.${parts[1]}`));
  } catch {
    ok = false;
  }
  if (!ok) throw new Error('bad_signature');
  const nowSec = Math.floor(now / 1000);
  if (payload.iss !== `https://securetoken.google.com/${projectId}` || payload.aud !== projectId) throw new Error('bad_claims');
  if (typeof payload.exp !== 'number' || payload.exp <= nowSec) throw new Error('expired');
  if (typeof payload.iat !== 'number' || payload.iat > nowSec + CLOCK_SKEW_SEC) throw new Error('bad_iat');
  const uid = payload.sub;
  if (typeof uid !== 'string' || !uid || uid.length > MAX_UID || uid.includes(':') || (payload.user_id && payload.user_id !== uid)) {
    throw new Error('invalid_subject');
  }
  const out = { uid };
  const name = cleanText(payload.name, 80);
  if (name) out.name = name;
  const picture = cleanText(payload.picture, MAX_PICTURE);
  if (picture?.startsWith('https://')) out.picture = picture;
  return out;
}
