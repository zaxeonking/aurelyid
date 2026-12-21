// Musicverse backup Worker (Backblaze B2) - SATU FILE, tanpa dependensi.
// Endpoint: /v1/backup (GET[?slot=previous]/POST/DELETE), /v1/backup/info (GET, waktu + ukuran dua slot), /v1/avatar (GET/PUT/DELETE, foto profil), /v1/account-data (DELETE).
// Opsional: MAX_AVATAR_BYTES (bawaan 6291456 = 6 MB).
// Passkey (6.1.2): /v1/passkey/status, /v1/passkey/register/options, /v1/passkey/register, /v1/passkey/delete/options, /v1/passkey/delete/verify, dan DELETE /v1/account (hapus akun lewat server, tanpa login ulang Google).
//   Variabel passkey : PASSKEY_ORIGINS (daftar origin, pisah koma: android:apk-key-hash:<sha256 sertifikat, base64url>), (opsional) PASSKEY_RP_ID (bawaan musicverseid.vercel.app)
//   Secret passkey   : FIREBASE_SERVICE_ACCOUNT (JSON service account, peran Firebase Authentication Admin), (opsional) PASSKEY_SECRET (bawaan: B2_APP_KEY)
// Versi lama (B2 menyimpan semua versi) dibuang otomatis setelah timpa/hapus; hapus akun membuang semua versi.
// Tempel ke Cloudflare Dashboard > Workers > Edit code. Variabel diisi di Settings > Variables and Secrets.
//   Variables : FIREBASE_PROJECT_ID, ALLOWED_ORIGINS, B2_ENDPOINT, B2_BUCKET, (opsional) MAX_BACKUP_BYTES
//   Secrets   : B2_KEY_ID, B2_APP_KEY

const JWKS_URL = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const JSON_HEADERS = { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' };
const enc = new TextEncoder();

/* ---------- util kripto ---------- */
const hex = (buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, '0')).join('');
const sha256Hex = async (data) => hex(await crypto.subtle.digest('SHA-256', typeof data === 'string' ? enc.encode(data) : data));
async function hmac(key, data) {
  const k = await crypto.subtle.importKey('raw', typeof key === 'string' ? enc.encode(key) : key, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return crypto.subtle.sign('HMAC', k, enc.encode(data));
}
const uriEnc = (s) => encodeURIComponent(s).replace(/[!'()*]/g, (c) => '%' + c.charCodeAt(0).toString(16).toUpperCase());
function b64urlToBytes(s) {
  const b = atob(s.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(s.length / 4) * 4, '='));
  return Uint8Array.from(b, (c) => c.charCodeAt(0));
}
const b64urlToJson = (s) => JSON.parse(new TextDecoder().decode(b64urlToBytes(s)));

/* ---------- AWS Signature V4 (untuk B2 S3 API) ---------- */
async function signV4({ method, url, headers = {}, payloadHash, accessKeyId, secretAccessKey, region, service = 's3', date = new Date() }) {
  const u = new URL(url);
  const amzDate = date.toISOString().replace(/[:-]|\.\d{3}/g, '');
  const dateStamp = amzDate.slice(0, 8);
  const h = {};
  for (const [k, v] of Object.entries(headers)) h[k.toLowerCase()] = String(v).trim().replace(/\s+/g, ' ');
  h.host = u.host;
  h['x-amz-content-sha256'] = payloadHash;
  h['x-amz-date'] = amzDate;
  const names = Object.keys(h).sort();
  const canonicalHeaders = names.map((n) => `${n}:${h[n]}\n`).join('');
  const signedHeaders = names.join(';');
  const query = [...u.searchParams.entries()].map(([k, v]) => [uriEnc(k), uriEnc(v)]).sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : a[1] < b[1] ? -1 : 1)).map(([k, v]) => `${k}=${v}`).join('&');
  const canonicalRequest = [method, u.pathname, query, canonicalHeaders, signedHeaders, payloadHash].join('\n');
  const scope = `${dateStamp}/${region}/${service}/aws4_request`;
  const stringToSign = ['AWS4-HMAC-SHA256', amzDate, scope, await sha256Hex(canonicalRequest)].join('\n');
  let k = await hmac('AWS4' + secretAccessKey, dateStamp);
  k = await hmac(k, region); k = await hmac(k, service); k = await hmac(k, 'aws4_request');
  const signature = hex(await hmac(k, stringToSign));
  h.authorization = `AWS4-HMAC-SHA256 Credential=${accessKeyId}/${scope}, SignedHeaders=${signedHeaders}, Signature=${signature}`;
  delete h.host; // fetch mengisi host sendiri
  return h;
}

/* ---------- adapter bucket B2 ---------- */
const clean = (v) => (v || '').replaceAll('"', '');
const xmlTag = (xml, tag) => { const m = xml.match(new RegExp(`<${tag}>([\\s\\S]*?)</${tag}>`)); return m ? m[1] : null; };
const xmlUnescape = (s) => s.replaceAll('&lt;', '<').replaceAll('&gt;', '>').replaceAll('&quot;', '"').replaceAll('&apos;', "'").replaceAll('&amp;', '&');

function createB2Bucket(env) {
  for (const k of ['B2_KEY_ID', 'B2_APP_KEY', 'B2_ENDPOINT', 'B2_BUCKET']) if (!env[k]) throw new Error(`missing_env_${k}`);
  const endpoint = env.B2_ENDPOINT.replace(/^https?:\/\//, '').replace(/\/+$/, '');
  const region = env.B2_REGION || (endpoint.match(/^s3\.([^.]+)\./) || [])[1];
  if (!region) throw new Error('cannot_derive_region');
  const base = `https://${endpoint}/${env.B2_BUCKET}`;
  const urlFor = (key) => `${base}/${key.split('/').map(uriEnc).join('/')}`;
  const send = async (method, url, { headers = {}, body } = {}) => {
    const payloadHash = await sha256Hex(body ?? '');
    const signed = await signV4({ method, url, headers, payloadHash, accessKeyId: env.B2_KEY_ID, secretAccessKey: env.B2_APP_KEY, region });
    return fetch(url, { method, headers: signed, body });
  };
  return {
    async head(key) {
      const res = await send('HEAD', urlFor(key));
      if (res.status === 404) return null;
      if (!res.ok) throw new Error(`b2_head_${res.status}`);
      return { key, etag: clean(res.headers.get('etag')), size: Number(res.headers.get('content-length') || 0), contentType: res.headers.get('content-type') || '', createdAt: res.headers.get('x-amz-meta-createdat') || null };
    },
    async get(key) {
      const res = await send('GET', urlFor(key));
      if (res.status === 404) { await res.body?.cancel(); return null; }
      if (!res.ok) throw new Error(`b2_get_${res.status}`);
      return { key, body: res.body, etag: clean(res.headers.get('etag')), size: Number(res.headers.get('content-length') || 0), contentType: res.headers.get('content-type') || '' };
    },
    async put(key, body, opts = {}) {
      const headers = { 'content-type': opts.httpMetadata?.contentType || 'application/octet-stream' };
      if (opts.httpMetadata?.cacheControl) headers['cache-control'] = opts.httpMetadata.cacheControl;
      if (opts.httpMetadata?.contentDisposition) headers['content-disposition'] = opts.httpMetadata.contentDisposition;
      for (const [k, v] of Object.entries(opts.customMetadata || {})) headers[`x-amz-meta-${k.toLowerCase()}`] = String(v);
      const res = await send('PUT', urlFor(key), { headers, body });
      if (!res.ok) throw new Error(`b2_put_${res.status}`);
    },
    async delete(keys) {
      for (const key of Array.isArray(keys) ? keys : [keys]) {
        const res = await send('DELETE', urlFor(key));
        if (!res.ok && res.status !== 404) throw new Error(`b2_delete_${res.status}`);
      }
    },
    // B2 menyimpan SEMUA versi (timpa/hapus tidak membuang versi lama). Dua fungsi ini dipakai untuk membuang versi itu.
    async listVersions({ prefix = '', keyMarker, versionIdMarker, limit = 1000 } = {}) {
      let q = `max-keys=${limit}&prefix=${uriEnc(prefix)}&versions=`;
      if (keyMarker) q += `&key-marker=${uriEnc(keyMarker)}`;
      if (versionIdMarker) q += `&version-id-marker=${uriEnc(versionIdMarker)}`;
      const res = await send('GET', `${base}?${q}`);
      if (!res.ok) throw new Error(`b2_versions_${res.status}`);
      const xml = await res.text();
      const versions = [...xml.matchAll(/<(Version|DeleteMarker)>([\s\S]*?)<\/\1>/g)].map((m) => ({
        key: xmlUnescape(xmlTag(m[2], 'Key') || ''),
        versionId: xmlUnescape(xmlTag(m[2], 'VersionId') || ''),
        latest: xmlTag(m[2], 'IsLatest') === 'true',
        marker: m[1] === 'DeleteMarker',
      })).filter((v) => v.key && v.versionId);
      const truncated = xmlTag(xml, 'IsTruncated') === 'true';
      const nextKey = xmlTag(xml, 'NextKeyMarker');
      const nextVersion = xmlTag(xml, 'NextVersionIdMarker');
      return { versions, truncated, keyMarker: truncated && nextKey ? xmlUnescape(nextKey) : undefined, versionIdMarker: truncated && nextVersion ? xmlUnescape(nextVersion) : undefined };
    },
    async deleteVersion(key, versionId) {
      const res = await send('DELETE', `${urlFor(key)}?versionId=${uriEnc(versionId)}`);
      if (!res.ok && res.status !== 404) throw new Error(`b2_delete_version_${res.status}`);
    },
    async list({ prefix = '', cursor, limit = 1000 } = {}) {
      let q = `list-type=2&max-keys=${limit}&prefix=${uriEnc(prefix)}`;
      if (cursor) q += `&continuation-token=${uriEnc(cursor)}`;
      const res = await send('GET', `${base}?${q}`);
      if (!res.ok) throw new Error(`b2_list_${res.status}`);
      const xml = await res.text();
      const objects = [...xml.matchAll(/<Key>([\s\S]*?)<\/Key>/g)].map((m) => ({ key: xmlUnescape(m[1]) }));
      const truncated = xmlTag(xml, 'IsTruncated') === 'true';
      const next = xmlTag(xml, 'NextContinuationToken');
      return { objects, truncated, cursor: truncated && next ? xmlUnescape(next) : undefined };
    },
  };
}

/* ---------- verifikasi ID token Firebase (RS256) ---------- */
let jwksCache = { keys: null, at: 0 };
async function getJwks() {
  if (jwksCache.keys && Date.now() - jwksCache.at < 3600e3) return jwksCache.keys;
  const res = await fetch(JWKS_URL);
  if (!res.ok) throw new Error('jwks_fetch_failed');
  const { keys } = await res.json();
  jwksCache = { keys, at: Date.now() };
  return keys;
}
async function verifyFirebaseClaims(token, projectId, nowSec = Math.floor(Date.now() / 1000)) {
  const parts = token.split('.');
  if (parts.length !== 3) throw new Error('malformed');
  const header = b64urlToJson(parts[0]);
  const payload = b64urlToJson(parts[1]);
  if (header.alg !== 'RS256' || !header.kid) throw new Error('bad_header');
  const jwk = (await getJwks()).find((k) => k.kid === header.kid);
  if (!jwk) throw new Error('unknown_kid');
  const key = await crypto.subtle.importKey('jwk', jwk, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']);
  const ok = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', key, b64urlToBytes(parts[2]), enc.encode(`${parts[0]}.${parts[1]}`));
  if (!ok) throw new Error('bad_signature');
  if (payload.iss !== `https://securetoken.google.com/${projectId}` || payload.aud !== projectId) throw new Error('bad_claims');
  if (typeof payload.exp !== 'number' || payload.exp <= nowSec) throw new Error('expired');
  if (typeof payload.iat !== 'number' || payload.iat > nowSec + 300) throw new Error('bad_iat');
  if (!payload.sub || typeof payload.sub !== 'string' || payload.sub.length > 128 || (payload.user_id && payload.user_id !== payload.sub)) throw new Error('invalid_subject');
  return payload;
}
const verifyFirebaseToken = async (...args) => (await verifyFirebaseClaims(...args)).sub;

/* ---------- buang versi lama di B2 ---------- */
// keepLatest: sisakan versi terbaru (dipakai setelah menimpa). exactKey: hanya key persis itu (bukan semua berawalan prefix).
async function purgeVersions(bucket, prefix, { keepLatest = false, exactKey = null } = {}) {
  let removed = 0, keyMarker, versionIdMarker;
  do {
    const page = await bucket.listVersions({ prefix, keyMarker, versionIdMarker });
    for (const v of page.versions) {
      if (exactKey && v.key !== exactKey) continue;
      if (keepLatest && v.latest) continue;
      await bucket.deleteVersion(v.key, v.versionId);
      removed++;
    }
    keyMarker = page.keyMarker; versionIdMarker = page.versionIdMarker;
  } while (keyMarker || versionIdMarker);
  return removed;
}
// Pembersihan versi lama tidak boleh menggagalkan unggah/hapus utama: galat ditelan.
const tidyVersions = async (bucket, key, keepLatest) => { try { return await purgeVersions(bucket, key, { keepLatest, exactKey: key }); } catch { return 0; } };

/* ---------- hapus semua objek satu uid ---------- */
const USER_PREFIXES = (uid, includePasskeys = true) => [`backups/${uid}/`, `avatars/${uid}/`, ...(includePasskeys ? [`passkeys/${uid}/`] : [])];
// includePasskeys=false: dipakai hapus akun lewat passkey, supaya passkey (bukti untuk mengulang) baru dibuang SESUDAH akun Auth terhapus.
async function purgeUserObjects(bucket, uid, { includePasskeys = true } = {}) {
  if (typeof uid !== 'string' || !uid || uid.includes('/') || uid.length > 128) throw new Error('invalid_uid');
  let deleted = 0;
  for (const prefix of USER_PREFIXES(uid, includePasskeys)) {
    let cursor;
    do {
      const page = await bucket.list({ prefix, cursor, limit: 1000 });
      const keys = page.objects.map((o) => o.key);
      if (keys.length) { await bucket.delete(keys); deleted += keys.length; }
      cursor = page.truncated ? page.cursor : undefined;
    } while (cursor);
    // Hapus juga semua versi lama + penanda hapus supaya benar-benar hilang dari bucket.
    await purgeVersions(bucket, prefix);
  }
  return deleted;
}

/* ---------- HTTP ---------- */
function json(data, status = 200, extra = {}) { return new Response(JSON.stringify(data), { status, headers: { ...JSON_HEADERS, ...extra } }); }
function cors(request, env) {
  const origin = request.headers.get('Origin') || '';
  const allowed = (env.ALLOWED_ORIGINS || '').split(',').map((v) => v.trim()).filter(Boolean);
  const headers = { 'access-control-allow-methods': 'GET,POST,PUT,DELETE,OPTIONS', 'access-control-allow-headers': 'Authorization,Content-Type,If-Match,X-Delete-Ticket', 'access-control-max-age': '86400', vary: 'Origin' };
  if (allowed.includes(origin)) headers['access-control-allow-origin'] = origin;
  return headers;
}
async function requireClaims(request, env) {
  const match = (request.headers.get('Authorization') || '').match(/^Bearer\s+(.+)$/i);
  if (!match) throw new Response(JSON.stringify({ error: 'unauthorized' }), { status: 401, headers: JSON_HEADERS });
  try { return await verifyFirebaseClaims(match[1], env.FIREBASE_PROJECT_ID); }
  catch { throw new Response(JSON.stringify({ error: 'invalid_token' }), { status: 401, headers: JSON_HEADERS }); }
}
async function requireUser(request, env) { return (await requireClaims(request, env)).sub; }
const keyFor = (uid) => `backups/${uid}/latest.json`;
// Slot kedua (6.1.1): salinan cadangan sebelumnya. Diputar hanya bila cadangan terbaru sudah berumur >= ROTATE_MIN_MS,
// supaya beberapa unggahan berturut-turut (mis. data rusak diunggah dua kali) tidak menimpa salinan lama yang masih baik.
const prevKeyFor = (uid) => `backups/${uid}/previous.json`;
const ROTATE_MIN_MS = 12 * 60 * 60 * 1000;
const createdMs = (v) => { if (!v) return NaN; const n = Number(v); return Number.isFinite(n) && n > 0 ? n : Date.parse(v); };
async function rotateIfDue(bucket, uid, nowMs = Date.now()) {
  const key = keyFor(uid), prevKey = prevKeyFor(uid);
  const latest = await bucket.head(key);
  if (!latest) return false;
  const prev = await bucket.head(prevKey);
  const age = nowMs - createdMs(latest.createdAt);
  // createdAt tak terbaca = anggap tua (lebih aman menyimpan salinan daripada kehilangannya).
  if (prev && Number.isFinite(age) && age < ROTATE_MIN_MS) return false;
  const obj = await bucket.get(key);
  if (!obj) return false;
  const buf = await new Response(obj.body).arrayBuffer();
  await bucket.put(prevKey, buf, { httpMetadata: { contentType: 'application/json', cacheControl: 'private, no-store' }, customMetadata: { uid, createdAt: String(latest.createdAt || '') } });
  await tidyVersions(bucket, prevKey, true);
  return true;
}
const avatarKeyFor = (uid) => `avatars/${uid}/current`;
const AVATAR_TYPES = new Set(['image/jpeg', 'image/png', 'image/gif', 'image/webp']);
// Jenis gambar ditentukan dari isi berkas (magic bytes), BUKAN dari header klien. null = bukan gambar yang didukung.
function sniffImageType(b) {
  const u = new Uint8Array(b);
  const at = (i, str) => [...str].every((c, k) => u[i + k] === c.charCodeAt(0));
  if (u.length >= 3 && u[0] === 0xff && u[1] === 0xd8 && u[2] === 0xff) return 'image/jpeg';
  if (u.length >= 8 && u[0] === 0x89 && at(1, 'PNG') && u[4] === 0x0d && u[5] === 0x0a && u[6] === 0x1a && u[7] === 0x0a) return 'image/png';
  if (u.length >= 6 && (at(0, 'GIF87a') || at(0, 'GIF89a'))) return 'image/gif';
  if (u.length >= 12 && at(0, 'RIFF') && at(8, 'WEBP')) return 'image/webp';
  return null;
}

/* ---------- passkey (WebAuthn, ES256) untuk hapus akun tanpa login ulang Google ---------- */
// Alur: (1) daftar passkey sekali (wajib login Google baru, auth_time <= 10 menit) -> kunci publik disimpan di B2 `passkeys/{uid}/{sha256(credId)}.json`.
// (2) hapus akun: Worker memberi challenge -> HP meminta sidik jari/wajah/PIN (userVerification wajib) -> Worker memeriksa tanda tangan -> tiket 5 menit.
// (3) DELETE /v1/account + tiket: Worker menghapus data B2 lalu akun Firebase Auth (service account), terakhir passkey. Challenge/tiket tanpa status (HMAC + kedaluwarsa).
const PASSKEY_DEFAULT_RP_ID = 'musicverseid.vercel.app';
const PASSKEY_CHALLENGE_TTL_MS = 2 * 60 * 1000;
const PASSKEY_TICKET_TTL_MS = 5 * 60 * 1000;
const PASSKEY_REGISTER_MAX_AUTH_AGE_S = 10 * 60;
const PASSKEY_MAX_PER_USER = 5;
const PASSKEY_MAX_BODY = 16 * 1024;
const passkeyPrefix = (uid) => `passkeys/${uid}/`;

const b64url = (buf) => {
  const u = new Uint8Array(buf);
  let bin = '';
  for (let i = 0; i < u.length; i++) bin += String.fromCharCode(u[i]);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
};
const concatBytes = (...parts) => {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let o = 0;
  for (const p of parts) { out.set(p, o); o += p.length; }
  return out;
};
const sameBytes = (a, b) => {
  if (a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a[i] ^ b[i];
  return d === 0;
};
const badRequest = (code) => new Response(JSON.stringify({ error: code }), { status: 400, headers: JSON_HEADERS });

/* CBOR minimal: cukup untuk attestationObject dan kunci COSE (int, bstr, tstr, array, map, true/false/null). */
function cborDecode(bytes, start = 0) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let off = start;
  const need = (n) => { if (off + n > bytes.length) throw new Error('cbor_eof'); };
  const readUint = (info) => {
    if (info < 24) return info;
    if (info === 24) { need(1); return bytes[off++]; }
    if (info === 25) { need(2); const v = view.getUint16(off); off += 2; return v; }
    if (info === 26) { need(4); const v = view.getUint32(off); off += 4; return v; }
    if (info === 27) {
      need(8);
      const v = view.getUint32(off) * 4294967296 + view.getUint32(off + 4);
      off += 8;
      if (!Number.isSafeInteger(v)) throw new Error('cbor_int');
      return v;
    }
    throw new Error('cbor_unsupported');
  };
  const item = (depth) => {
    if (depth > 8) throw new Error('cbor_depth');
    need(1);
    const ib = bytes[off++];
    const major = ib >> 5, info = ib & 31;
    if (major === 7) {
      if (info === 20) return false;
      if (info === 21) return true;
      if (info === 22 || info === 23) return null;
      throw new Error('cbor_simple');
    }
    const n = readUint(info);
    if (major === 0) return n;
    if (major === 1) return -1 - n;
    if (major === 2) { need(n); const v = bytes.slice(off, off + n); off += n; return v; }
    if (major === 3) { need(n); const v = new TextDecoder().decode(bytes.subarray(off, off + n)); off += n; return v; }
    if (major === 4) { if (n > 64) throw new Error('cbor_big'); const a = []; for (let i = 0; i < n; i++) a.push(item(depth + 1)); return a; }
    if (major === 5) { if (n > 64) throw new Error('cbor_big'); const m = new Map(); for (let i = 0; i < n; i++) { const k = item(depth + 1); m.set(k, item(depth + 1)); } return m; }
    throw new Error('cbor_unsupported');
  };
  const value = item(0);
  return { value, end: off };
}

function parseAuthData(a) {
  if (a.length < 37) throw new Error('authdata_short');
  const out = { rpIdHash: a.slice(0, 32), flags: a[32], signCount: new DataView(a.buffer, a.byteOffset, a.byteLength).getUint32(33) };
  if (out.flags & 0x40) { // AT: ada data kredensial (hanya saat pendaftaran). aaguid 37..52, panjang id 53..54, id mulai 55.
    if (a.length < 55) throw new Error('authdata_short');
    const idLen = (a[53] << 8) | a[54];
    if (idLen < 1 || idLen > 1023 || a.length < 55 + idLen) throw new Error('authdata_cred_id');
    out.credentialId = a.slice(55, 55 + idLen);
    out.cose = cborDecode(a, 55 + idLen).value;
  }
  return out;
}

function coseToJwk(cose) {
  if (!(cose instanceof Map)) throw new Error('cose_bad');
  const x = cose.get(-2), y = cose.get(-3);
  // Hanya ES256 (kty 2 = EC2, alg -7, crv 1 = P-256); opsi pendaftaran juga hanya meminta ini.
  if (cose.get(1) !== 2 || cose.get(3) !== -7 || cose.get(-1) !== 1) throw new Error('cose_alg');
  if (!(x instanceof Uint8Array) || !(y instanceof Uint8Array) || x.length !== 32 || y.length !== 32) throw new Error('cose_xy');
  return { kty: 'EC', crv: 'P-256', x: b64url(x), y: b64url(y) };
}

// Tanda tangan WebAuthn = ASN.1 DER (SEQUENCE{INTEGER r, INTEGER s}); WebCrypto minta r||s 64 byte.
function derToRaw(der) {
  let o = 0;
  const byte = () => { if (o >= der.length) throw new Error('bad_sig'); return der[o++]; };
  if (byte() !== 0x30) throw new Error('bad_sig');
  let len = byte();
  if (len & 0x80) { const nb = len & 0x7f; if (nb < 1 || nb > 2) throw new Error('bad_sig'); len = 0; for (let i = 0; i < nb; i++) len = (len << 8) | byte(); }
  if (o + len !== der.length) throw new Error('bad_sig');
  const readInt = () => {
    if (byte() !== 0x02) throw new Error('bad_sig');
    const l = byte();
    if (l & 0x80 || o + l > der.length) throw new Error('bad_sig');
    let v = der.slice(o, o + l); o += l;
    while (v.length > 32 && v[0] === 0) v = v.slice(1);
    if (v.length > 32 || v.length === 0) throw new Error('bad_sig');
    const out = new Uint8Array(32); out.set(v, 32 - v.length);
    return out;
  };
  const r = readInt(), s = readInt();
  if (o !== der.length) throw new Error('bad_sig');
  return concatBytes(r, s);
}

/* Challenge/tiket tanpa status: [16 acak][8 kedaluwarsa ms][32 HMAC(label|uid|head)]. Terikat pada tujuan dan uid. */
async function makeToken(env, purpose, uid, ttlMs, nowMs = Date.now()) {
  const head = new Uint8Array(24);
  crypto.getRandomValues(head.subarray(0, 16));
  new DataView(head.buffer).setBigUint64(16, BigInt(nowMs + ttlMs));
  const mac = new Uint8Array(await hmac(env.PASSKEY_SECRET || env.B2_APP_KEY, `pk1|${purpose}|${uid}|${hex(head)}`));
  return b64url(concatBytes(head, mac));
}
async function checkToken(env, purpose, uid, token, nowMs = Date.now()) {
  let raw;
  try { raw = b64urlToBytes(String(token)); } catch { throw badRequest('bad_token'); }
  if (raw.length !== 56) throw badRequest('bad_token');
  const head = raw.slice(0, 24);
  const mac = new Uint8Array(await hmac(env.PASSKEY_SECRET || env.B2_APP_KEY, `pk1|${purpose}|${uid}|${hex(head)}`));
  if (!sameBytes(mac, raw.slice(24))) throw badRequest('bad_token');
  if (Number(new DataView(head.buffer).getBigUint64(16)) < nowMs) throw badRequest('token_expired');
}

function passkeyConfig(env) {
  const origins = (env.PASSKEY_ORIGINS || '').split(',').map((v) => v.trim()).filter(Boolean);
  let adminOk = false;
  try { const sa = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT || ''); adminOk = Boolean(sa.client_email && sa.private_key); } catch { /* tidak diset */ }
  return { rpId: env.PASSKEY_RP_ID || PASSKEY_DEFAULT_RP_ID, origins, ready: origins.length > 0 && adminOk };
}

async function checkClientData(env, cfg, clientDataBytes, type, purpose, uid, nowMs) {
  let cd;
  try { cd = JSON.parse(new TextDecoder().decode(clientDataBytes)); } catch { throw badRequest('bad_client_data'); }
  if (cd.type !== type) throw badRequest('bad_client_data_type');
  if (!cfg.origins.includes(cd.origin) || cd.crossOrigin === true) throw badRequest('bad_origin');
  await checkToken(env, purpose, uid, (() => { try { return b64url(b64urlToBytes(cd.challenge)); } catch { throw badRequest('bad_challenge'); } })(), nowMs);
}

async function checkAuthDataBasics(cfg, auth) {
  if (!sameBytes(auth.rpIdHash, new Uint8Array(await crypto.subtle.digest('SHA-256', enc.encode(cfg.rpId))))) throw badRequest('bad_rp');
  if (!(auth.flags & 0x01)) throw badRequest('user_not_present');
  if (!(auth.flags & 0x04)) throw badRequest('user_not_verified'); // wajib sidik jari/wajah/PIN
}

async function verifyPasskeyRegistration(env, cfg, uid, body, nowMs = Date.now()) {
  const r = body?.response;
  if (!r || typeof r.clientDataJSON !== 'string' || typeof r.attestationObject !== 'string') throw badRequest('bad_request');
  let clientData, att;
  try { clientData = b64urlToBytes(r.clientDataJSON); att = cborDecode(b64urlToBytes(r.attestationObject)).value; } catch { throw badRequest('bad_attestation'); }
  await checkClientData(env, cfg, clientData, 'webauthn.create', 'register', uid, nowMs);
  const authData = att instanceof Map ? att.get('authData') : null;
  if (!(authData instanceof Uint8Array)) throw badRequest('bad_attestation');
  let auth, jwk;
  try { auth = parseAuthData(authData); } catch { throw badRequest('bad_auth_data'); }
  await checkAuthDataBasics(cfg, auth);
  if (!(auth.flags & 0x40) || !auth.credentialId) throw badRequest('no_credential_data');
  try { jwk = coseToJwk(auth.cose); await crypto.subtle.importKey('jwk', jwk, { name: 'ECDSA', namedCurve: 'P-256' }, false, ['verify']); } catch { throw badRequest('bad_public_key'); }
  return { credentialId: b64url(auth.credentialId), jwk, signCount: auth.signCount, createdAt: new Date(nowMs).toISOString() };
}

async function verifyPasskeyAssertion(env, cfg, uid, record, body, nowMs = Date.now()) {
  const r = body?.response;
  if (!r || typeof r.clientDataJSON !== 'string' || typeof r.authenticatorData !== 'string' || typeof r.signature !== 'string') throw badRequest('bad_request');
  let clientData, authData, sig, auth;
  try { clientData = b64urlToBytes(r.clientDataJSON); authData = b64urlToBytes(r.authenticatorData); sig = derToRaw(b64urlToBytes(r.signature)); auth = parseAuthData(authData); } catch { throw badRequest('bad_assertion'); }
  if (r.userHandle) { // bila ada, harus sama dengan uid yang mendaftar
    let handle; try { handle = b64urlToBytes(r.userHandle); } catch { throw badRequest('bad_user_handle'); }
    if (handle.length && !sameBytes(handle, enc.encode(uid))) throw badRequest('bad_user_handle');
  }
  await checkClientData(env, cfg, clientData, 'webauthn.get', 'verify', uid, nowMs);
  await checkAuthDataBasics(cfg, auth);
  if ((record.signCount || 0) > 0 || auth.signCount > 0) { if (auth.signCount <= (record.signCount || 0)) throw badRequest('counter_replay'); }
  const key = await crypto.subtle.importKey('jwk', record.jwk, { name: 'ECDSA', namedCurve: 'P-256' }, false, ['verify']);
  const signed = concatBytes(authData, new Uint8Array(await crypto.subtle.digest('SHA-256', clientData)));
  if (!(await crypto.subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, key, sig, signed))) throw badRequest('bad_signature');
  return auth.signCount;
}

/* penyimpanan kunci publik di B2 */
const passkeyKey = async (uid, credentialIdB64) => `${passkeyPrefix(uid)}${await sha256Hex(b64urlToBytes(credentialIdB64))}.json`;
async function listPasskeys(bucket, uid) {
  const page = await bucket.list({ prefix: passkeyPrefix(uid), limit: 50 });
  const out = [];
  for (const o of page.objects) {
    const obj = await bucket.get(o.key);
    if (!obj) continue;
    try { out.push({ key: o.key, ...(await new Response(obj.body).json()) }); } catch { /* berkas rusak: lewati */ }
  }
  return out;
}
const savePasskey = async (bucket, key, record) => {
  await bucket.put(key, JSON.stringify(record), { httpMetadata: { contentType: 'application/json', cacheControl: 'private, no-store' } });
  await tidyVersions(bucket, key, true);
};

/* hapus pengguna Firebase Auth lewat service account (tanpa syarat login baru) */
let adminTokenCache = { token: null, exp: 0 };
async function adminAccessToken(env, nowMs = Date.now()) {
  if (adminTokenCache.token && nowMs < adminTokenCache.exp - 60000) return adminTokenCache.token;
  const sa = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT);
  const iat = Math.floor(nowMs / 1000);
  const b64s = (o) => b64url(enc.encode(JSON.stringify(o)));
  const input = `${b64s({ alg: 'RS256', typ: 'JWT' })}.${b64s({ iss: sa.client_email, scope: 'https://www.googleapis.com/auth/identitytoolkit', aud: 'https://oauth2.googleapis.com/token', iat, exp: iat + 3600 })}`;
  const pem = String(sa.private_key).replace(/-----[A-Z ]+-----/g, '').replace(/\s+/g, '');
  const key = await crypto.subtle.importKey('pkcs8', Uint8Array.from(atob(pem), (c) => c.charCodeAt(0)), { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, enc.encode(input));
  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: `${input}.${b64url(sig)}` }),
  });
  if (!res.ok) throw new Error(`admin_token_${res.status}`);
  const { access_token: token, expires_in: expiresIn } = await res.json();
  adminTokenCache = { token, exp: nowMs + (Number(expiresIn) || 3600) * 1000 };
  return token;
}
async function deleteAuthUser(env, uid) {
  const token = await adminAccessToken(env);
  const res = await fetch(`https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/accounts:delete`, {
    method: 'POST',
    headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json' },
    body: JSON.stringify({ localId: uid }),
  });
  if (res.ok) return;
  const text = await res.text();
  if (res.status === 400 && text.includes('USER_NOT_FOUND')) return; // sudah terhapus: aman diulang
  throw new Error(`auth_delete_${res.status}`);
}

async function readSmallJson(request) {
  const text = await request.text();
  if (!text || text.length > PASSKEY_MAX_BODY) throw badRequest('bad_body');
  try { return JSON.parse(text); } catch { throw badRequest('bad_json'); }
}

const PASSKEY_ROUTES = {
  '/v1/passkey/status': 'GET',
  '/v1/passkey/register/options': 'POST',
  '/v1/passkey/register': 'POST',
  '/v1/passkey/delete/options': 'POST',
  '/v1/passkey/delete/verify': 'POST',
  '/v1/account': 'DELETE',
};
async function handlePasskey(request, env, bucket, url, corsHeaders, nowMs = Date.now()) {
  const want = PASSKEY_ROUTES[url.pathname];
  if (!want) return json({ error: 'not_found' }, 404, corsHeaders);
  if (request.method !== want) return json({ error: 'method_not_allowed' }, 405, { ...corsHeaders, allow: `${want}, OPTIONS` });
  const claims = await requireClaims(request, env);
  const uid = claims.sub;
  const cfg = passkeyConfig(env);
  if (url.pathname === '/v1/passkey/status') {
    if (!cfg.ready) return json({ available: false, registered: false }, 200, corsHeaders);
    return json({ available: true, registered: (await listPasskeys(bucket, uid)).length > 0 }, 200, corsHeaders);
  }
  if (!cfg.ready) return json({ error: 'passkey_not_configured' }, 501, corsHeaders);

  if (url.pathname === '/v1/passkey/register/options') {
    // Mencegah pihak yang hanya memegang HP terbuka mendaftarkan passkey miliknya: login Google harus baru saja dilakukan.
    const authTime = Number(claims.auth_time);
    if (!Number.isFinite(authTime) || nowMs / 1000 - authTime > PASSKEY_REGISTER_MAX_AUTH_AGE_S) return json({ error: 'recent_login_required' }, 403, corsHeaders);
    const existing = await listPasskeys(bucket, uid);
    if (existing.length >= PASSKEY_MAX_PER_USER) return json({ error: 'too_many_passkeys' }, 409, corsHeaders);
    return json({
      options: {
        challenge: await makeToken(env, 'register', uid, PASSKEY_CHALLENGE_TTL_MS, nowMs),
        rp: { name: 'MusicVerse', id: cfg.rpId },
        user: { id: b64url(enc.encode(uid)), name: claims.email || uid, displayName: claims.name || claims.email || 'MusicVerse' },
        pubKeyCredParams: [{ type: 'public-key', alg: -7 }],
        timeout: 60000,
        attestation: 'none',
        authenticatorSelection: { residentKey: 'required', requireResidentKey: true, userVerification: 'required' },
        excludeCredentials: existing.map((r) => ({ type: 'public-key', id: r.credentialId })),
      },
    }, 200, corsHeaders);
  }
  if (url.pathname === '/v1/passkey/register') {
    const authTime = Number(claims.auth_time);
    if (!Number.isFinite(authTime) || nowMs / 1000 - authTime > PASSKEY_REGISTER_MAX_AUTH_AGE_S) return json({ error: 'recent_login_required' }, 403, corsHeaders);
    const record = await verifyPasskeyRegistration(env, cfg, uid, await readSmallJson(request), nowMs);
    const existing = await listPasskeys(bucket, uid);
    if (existing.length >= PASSKEY_MAX_PER_USER && !existing.some((r) => r.credentialId === record.credentialId)) return json({ error: 'too_many_passkeys' }, 409, corsHeaders);
    await savePasskey(bucket, await passkeyKey(uid, record.credentialId), record);
    return json({ ok: true }, 201, corsHeaders);
  }
  if (url.pathname === '/v1/passkey/delete/options') {
    const existing = await listPasskeys(bucket, uid);
    if (!existing.length) return json({ error: 'no_passkey' }, 404, corsHeaders);
    return json({
      options: {
        challenge: await makeToken(env, 'verify', uid, PASSKEY_CHALLENGE_TTL_MS, nowMs),
        rpId: cfg.rpId,
        allowCredentials: existing.map((r) => ({ type: 'public-key', id: r.credentialId })),
        timeout: 60000,
        userVerification: 'required',
      },
    }, 200, corsHeaders);
  }
  if (url.pathname === '/v1/passkey/delete/verify') {
    const body = await readSmallJson(request);
    const id = typeof body?.id === 'string' ? body.id : '';
    let key;
    try { key = await passkeyKey(uid, id); } catch { throw badRequest('bad_request'); }
    const obj = await bucket.get(key);
    if (!obj) return json({ error: 'no_passkey' }, 404, corsHeaders);
    const record = await new Response(obj.body).json();
    const signCount = await verifyPasskeyAssertion(env, cfg, uid, record, body, nowMs);
    if (signCount !== record.signCount) await savePasskey(bucket, key, { ...record, signCount });
    return json({ ticket: await makeToken(env, 'delete-ticket', uid, PASSKEY_TICKET_TTL_MS, nowMs), expiresIn: PASSKEY_TICKET_TTL_MS / 1000 }, 200, corsHeaders);
  }
  // DELETE /v1/account: hapus data B2 (kecuali passkey) -> akun Firebase Auth -> passkey. Tiap langkah aman diulang.
  await checkToken(env, 'delete-ticket', uid, request.headers.get('X-Delete-Ticket') || '', nowMs);
  const deleted = await purgeUserObjects(bucket, uid, { includePasskeys: false });
  await deleteAuthUser(env, uid);
  await purgeUserObjects(bucket, uid); // sisa (passkey) dibuang paling akhir
  return json({ ok: true, deleted }, 200, corsHeaders);
}

export default {
  async fetch(request, env) {
    const corsHeaders = cors(request, env);
    if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers: corsHeaders });
    let bucket;
    try { bucket = createB2Bucket(env); } catch { return json({ error: 'server_misconfigured' }, 500, corsHeaders); }
    const url = new URL(request.url);
    const fail = (error) => {
      if (error instanceof Response) return new Response(error.body, { status: error.status, headers: { ...JSON_HEADERS, ...corsHeaders } });
      return json({ error: 'internal_error' }, 500, corsHeaders);
    };
    if (url.pathname.startsWith('/v1/passkey/') || url.pathname === '/v1/account') {
      try { return await handlePasskey(request, env, bucket, url, corsHeaders); } catch (error) { return fail(error); }
    }
    if (url.pathname === '/v1/account-data') {
      if (request.method !== 'DELETE') return json({ error: 'method_not_allowed' }, 405, { ...corsHeaders, allow: 'DELETE, OPTIONS' });
      try {
        const uid = await requireUser(request, env);
        return json({ ok: true, deleted: await purgeUserObjects(bucket, uid) }, 200, corsHeaders);
      } catch (error) { return fail(error); }
    }
    if (url.pathname === '/v1/avatar') {
      if (!['GET', 'PUT', 'DELETE'].includes(request.method)) return json({ error: 'method_not_allowed' }, 405, { ...corsHeaders, allow: 'GET, PUT, DELETE, OPTIONS' });
      try {
        const uid = await requireUser(request, env);
        const key = avatarKeyFor(uid);
        if (request.method === 'PUT') {
          const maxBytes = Number(env.MAX_AVATAR_BYTES || 6291456);
          const declared = Number(request.headers.get('Content-Length') || 0);
          if (declared > maxBytes) return json({ error: 'avatar_too_large', maxBytes }, 413, corsHeaders);
          const body = await request.arrayBuffer();
          if (body.byteLength === 0 || body.byteLength > maxBytes) return json({ error: 'invalid_avatar_size', maxBytes }, 413, corsHeaders);
          const type = sniffImageType(body);
          if (!type) return json({ error: 'unsupported_image' }, 415, corsHeaders);
          const ext = { 'image/jpeg': 'jpg', 'image/png': 'png', 'image/gif': 'gif', 'image/webp': 'webp' }[type];
          // Nama berkas tanpa ekstensi (`current`) membuat unduhan dari konsol B2 tampak seperti berkas biasa; beri nama + ekstensi gambar.
          // Salin cadangan lama ke slot "sebelumnya" dulu. Gagal menyalin = batalkan (jangan timpa satu-satunya salinan).
        await rotateIfDue(bucket, uid);
        await bucket.put(key, body, { httpMetadata: { contentType: type, cacheControl: 'private, no-store', contentDisposition: `inline; filename="avatar.${ext}"` }, customMetadata: { uid } });
          await tidyVersions(bucket, key, true);
          const saved = await bucket.head(key);
          return json({ ok: true, etag: saved?.etag || null, size: body.byteLength, contentType: type }, 201, corsHeaders);
        }
        if (request.method === 'GET') {
          const object = await bucket.get(key);
          if (!object) return json({ exists: false }, 404, corsHeaders);
          const type = AVATAR_TYPES.has(object.contentType) ? object.contentType : 'application/octet-stream';
          return new Response(object.body, { status: 200, headers: { ...corsHeaders, 'cache-control': 'private, no-store', 'x-content-type-options': 'nosniff', 'content-type': type, 'content-disposition': 'inline', etag: `"${object.etag}"`, 'content-length': String(object.size) } });
        }
        const existing = await bucket.head(key);
        if (existing) await bucket.delete(key);
        await tidyVersions(bucket, key, false); // buang semua versi lama + penanda hapus
        return json({ ok: true, deleted: Boolean(existing) }, 200, corsHeaders);
      } catch (error) { return fail(error); }
    }
    if (url.pathname === '/v1/backup/info') {
      if (request.method !== 'GET') return json({ error: 'method_not_allowed' }, 405, { ...corsHeaders, allow: 'GET, OPTIONS' });
      try {
        const uid = await requireUser(request, env);
        const slot = (o) => (o ? { createdAt: o.createdAt, size: o.size } : null);
        const [latest, previous] = await Promise.all([bucket.head(keyFor(uid)), bucket.head(prevKeyFor(uid))]);
        return json({ latest: slot(latest), previous: slot(previous) }, 200, corsHeaders);
      } catch (error) { return fail(error); }
    }
    if (url.pathname !== '/v1/backup') return json({ error: 'not_found' }, 404, corsHeaders);
    if (!['GET', 'POST', 'DELETE'].includes(request.method)) return json({ error: 'method_not_allowed' }, 405, { ...corsHeaders, allow: 'GET, POST, DELETE, OPTIONS' });
    try {
      const uid = await requireUser(request, env);
      const key = keyFor(uid);
      if (request.method === 'POST') {
        const maxBytes = Number(env.MAX_BACKUP_BYTES || 10485760);
        const declared = Number(request.headers.get('Content-Length') || 0);
        if (declared > maxBytes) return json({ error: 'backup_too_large', maxBytes }, 413, corsHeaders);
        const body = await request.arrayBuffer();
        if (body.byteLength === 0 || body.byteLength > maxBytes) return json({ error: 'invalid_backup_size', maxBytes }, 413, corsHeaders);
        let parsed;
        try { parsed = JSON.parse(new TextDecoder().decode(body)); } catch { return json({ error: 'invalid_json' }, 400, corsHeaders); }
        if (parsed?.format !== 'musicverse-backup' || !Number.isInteger(parsed?.schemaVersion) || parsed.schemaVersion < 1 || !parsed?.createdAt || !parsed?.payload || typeof parsed.payload !== 'object') {
          return json({ error: 'invalid_backup_schema' }, 400, corsHeaders);
        }
        const ifMatch = request.headers.get('If-Match');
        if (ifMatch) {
          const current = await bucket.head(key);
          if (!current || ifMatch.replaceAll('"', '') !== current.etag) return json({ error: 'etag_conflict', etag: current?.etag || null }, 409, corsHeaders);
        }
        // Salin cadangan lama ke slot "sebelumnya" dulu. Gagal menyalin = batalkan (jangan timpa satu-satunya salinan).
        await rotateIfDue(bucket, uid);
        await bucket.put(key, body, { httpMetadata: { contentType: 'application/json', cacheControl: 'private, no-store' }, customMetadata: { uid, schemaVersion: String(parsed.schemaVersion), createdAt: String(parsed.createdAt) } });
        await tidyVersions(bucket, key, true);
        const saved = await bucket.head(key);
        return json({ ok: true, etag: saved?.etag || null, size: body.byteLength, createdAt: parsed.createdAt }, 201, corsHeaders);
      }
      if (request.method === 'GET') {
        const object = await bucket.get(url.searchParams.get('slot') === 'previous' ? prevKeyFor(uid) : key);
        if (!object) return json({ exists: false }, 200, corsHeaders);
        return new Response(object.body, { status: 200, headers: { ...corsHeaders, ...JSON_HEADERS, 'content-type': 'application/json', etag: `"${object.etag}"`, 'content-length': String(object.size) } });
      }
      let deleted = false;
      for (const k of [key, prevKeyFor(uid)]) {
        const existing = await bucket.head(k);
        if (existing) { await bucket.delete(k); deleted = true; }
        await tidyVersions(bucket, k, false);
      }
      return json({ ok: true, deleted }, 200, corsHeaders);
    } catch (error) { return fail(error); }
  },
};
