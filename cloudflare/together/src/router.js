// Listen Together v1: router Worker. Tidak mengimpor API Cloudflare, jadi bisa dites di Node dengan `env` palsu.
// POST /v1/together/create        -> { v, code, hostToken }   (hostToken hanya muncul SEKALI)
// POST /v1/together/invite        -> { ok, accepted, total } (undangan push, hanya host)
// GET  /v1/together/ws?code=KODE  -> Upgrade WebSocket diteruskan ke Room
// GET  /v1/together/pchat/ws      -> Upgrade WebSocket ke chat PUBLIK (satu objek global `PublicChat`)
// GET  /v1/together/health        -> { ok: true }             (tidak menyentuh DO)
// Klien native (OkHttp), jadi CORS tidak diperlukan. Catatan: docs/catatan/CATATAN-listen-together.md bagian 4, 7.4.

import { PROTOCOL_VERSION, newRoomCode, normalizeRoomCode } from './protocol.js';
import { allowInvite, cleanUids, sendInvites } from './invite.js';
import { newHostToken, randomBytes, sha256Hex } from './util.js';

export const MAX_CREATE_BODY_BYTES = 320 * 1024; // metadata + cover JPEG base64 terkompresi
export const CREATE_LIMIT = { perHour: 10, windowMs: 3_600_000, maxTracked: 2000 };
const MAX_CREATE_TRIES = 3;

// Rem kasar per isolate (bagian 7.4): panggilan DO tambahan memakan jatah request harian, jadi tidak pakai DO pembatas.
// Isolate berbeda punya peta berbeda; ini penahan penyalahgunaan sederhana, bukan jaminan.
const createHits = new Map();
const inviteHits = new Map();

/** true = boleh membuat room. `hits` disuntik supaya bisa diuji. */
export function allowCreate(ip, now, hits = createHits, cfg = CREATE_LIMIT) {
  if (hits.size > cfg.maxTracked) {
    for (const [k, v] of hits) if (now - v.start >= cfg.windowMs) hits.delete(k);
    if (hits.size > cfg.maxTracked) hits.clear();
  }
  const cur = hits.get(ip);
  if (!cur || now - cur.start >= cfg.windowMs) {
    hits.set(ip, { start: now, count: 1 });
    return true;
  }
  if (cur.count >= cfg.perHour) return false;
  cur.count += 1;
  return true;
}

const json = (body, status = 200, extra = {}) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json', 'cache-control': 'no-store', ...extra },
  });

export async function handleRequest(request, env, { now = Date.now(), hits = createHits, invHits = inviteHits, fetchImpl = fetch } = {}) {
  const url = new URL(request.url);

  if (url.pathname === '/v1/together/health') {
    // `auth: true` hanya muncul bila FIREBASE_PROJECT_ID terisi (tahap F): cara cepat memastikan login sudah aktif setelah deploy.
    return request.method === 'GET' ? json({ ok: true, v: PROTOCOL_VERSION, ...(env?.FIREBASE_PROJECT_ID ? { auth: true } : {}) }) : json({ err: 'method' }, 405);
  }

  if (url.pathname === '/v1/together/create') {
    if (request.method !== 'POST') return json({ err: 'method' }, 405, { allow: 'POST' });
    const ip = request.headers.get('CF-Connecting-IP') ?? 'unknown';
    if (!allowCreate(ip, now, hits)) return json({ err: 'rate' }, 429, { 'retry-after': '600' });
    // Pembatas GLOBAL (binding Rate Limiting, dibagi antar-isolate). Tanpa binding (dev/tes) dilewati; galatnya tidak memblokir.
    if (env?.CREATE_LIMITER?.limit) {
      let allowed = true;
      try { allowed = (await env.CREATE_LIMITER.limit({ key: ip })).success !== false; } catch { /* binding gagal: jangan blokir */ }
      if (!allowed) return json({ err: 'rate' }, 429, { 'retry-after': '60' });
    }
    const declaredLength = Number(request.headers.get('Content-Length') || 0);
    if (declaredLength > MAX_CREATE_BODY_BYTES) return json({ err: 'too_large' }, 413);
    let createOptions = {};
    try {
      const raw = await request.text();
      if (new TextEncoder().encode(raw).byteLength > MAX_CREATE_BODY_BYTES) return json({ err: 'too_large' }, 413);
      if (raw) createOptions = JSON.parse(raw);
    } catch { return json({ err: 'bad_body' }, 400); }
    const isPublic = createOptions?.isPublic !== false;
    const guestControl = createOptions?.guestControl === true;
    const guestRequests = createOptions?.guestRequests !== false;
    const roomTitle = typeof createOptions?.title === 'string' ? createOptions.title.replace(/[\u0000-\u001f\u007f]/g, '').trim().slice(0, 80) : '';
    const roomDescription = typeof createOptions?.description === 'string' ? createOptions.description.replace(/[\u0000-\u001f\u007f]/g, '').trim().slice(0, 240) : '';
    const coverBase64 = typeof createOptions?.coverBase64 === 'string' && createOptions.coverBase64.length <= 310 * 1024 && /^[A-Za-z0-9+/]*={0,2}$/.test(createOptions.coverBase64) ? createOptions.coverBase64 : '';
    if (createOptions?.coverBase64 && !coverBase64) return json({ err: 'bad_cover' }, 400);
    if (coverBase64) {
      try { if (atob(coverBase64).length > 230_400) return json({ err: 'cover_too_large' }, 413); }
      catch { return json({ err: 'bad_cover' }, 400); }
    }
    const hostToken = newHostToken();
    const hostTokenHash = await sha256Hex(hostToken);
    for (let i = 0; i < MAX_CREATE_TRIES; i++) {
      const code = newRoomCode(randomBytes);
      const stub = env.ROOM.get(env.ROOM.idFromName(code));
      const coverUrl = coverBase64 ? new URL(`/v1/together/cover?code=${code}`, request.url).href : '';
      if (await stub.init({ hostTokenHash, code, isPublic, roomTitle, roomDescription, roomCoverUrl: coverUrl, coverBase64, guestControl, guestRequests })) return json({ v: PROTOCOL_VERSION, code, hostToken });
    }
    return json({ err: 'busy' }, 503);
  }

  // POST /v1/together/invite  { code, hostToken, uids: [uid Firebase, maks. 5], hostName? } -> { ok, accepted, total }
  // Hanya host room (hostToken) yang boleh mengundang; push dikirim lewat Edge Function Supabase (PUSH_URL + PUSH_SECRET).
  if (url.pathname === '/v1/together/invite') {
    if (request.method !== 'POST') return json({ err: 'method' }, 405, { allow: 'POST' });
    if (!env?.PUSH_URL || !env?.PUSH_SECRET) return json({ err: 'unavailable' }, 503);
    let body;
    try {
      const raw = await request.text();
      if (raw.length > 4096) return json({ err: 'too_large' }, 413);
      body = JSON.parse(raw);
    } catch { return json({ err: 'bad_body' }, 400); }
    const code = normalizeRoomCode(body?.code);
    const uids = cleanUids(body?.uids);
    if (!code) return json({ err: 'bad_code' }, 400);
    if (!uids) return json({ err: 'bad_uids' }, 400);
    const info = await env.ROOM.get(env.ROOM.idFromName(code)).verifyHost(body?.hostToken);
    if (!info) return json({ err: 'forbidden' }, 403);
    if (!allowInvite(code, now, invHits)) return json({ err: 'rate' }, 429, { 'retry-after': '600' });
    const res = await sendInvites({ env, fetchImpl, code, hostName: body?.hostName, roomTitle: info.title, uids });
    return json(res, res.ok ? 200 : 502);
  }

  if (url.pathname === '/v1/together/rooms') {
    if (request.method !== 'GET') return json({ err: 'method' }, 405, { allow: 'GET' });
    if (!env.DIRECTORY) return json({ err: 'unavailable' }, 503);
    try {
      const stub = env.DIRECTORY.get(env.DIRECTORY.idFromName('public'));
      const rooms = await stub.list(now);
      return json({ rooms });
    } catch {
      return json({ err: 'unavailable' }, 503);
    }
  }

  if (url.pathname === '/v1/together/cover') {
    if (request.method !== 'GET') return json({ err: 'method' }, 405, { allow: 'GET' });
    const code = normalizeRoomCode(url.searchParams.get('code'));
    if (!code) return json({ err: 'bad_code' }, 400);
    return env.ROOM.get(env.ROOM.idFromName(code)).fetch(request);
  }

  if (url.pathname === '/v1/together/ws') {
    if (request.method !== 'GET') return json({ err: 'method' }, 405);
    if (request.headers.get('Upgrade') !== 'websocket') return json({ err: 'expected_websocket' }, 426);
    // Kode salah ditolak di sini, sebelum menyentuh DO (hemat request).
    const code = normalizeRoomCode(url.searchParams.get('code'));
    if (!code) return json({ err: 'bad_code' }, 400);
    return env.ROOM.get(env.ROOM.idFromName(code)).fetch(request);
  }

  // Chat publik: satu ruang untuk semua pengguna (objek DO bernama 'global'). Membaca terbuka; menulis butuh akun (diperiksa di DO).
  if (url.pathname === '/v1/together/pchat/ws') {
    if (request.method !== 'GET') return json({ err: 'method' }, 405);
    if (request.headers.get('Upgrade') !== 'websocket') return json({ err: 'expected_websocket' }, 426);
    if (!env?.PCHAT) return json({ err: 'unavailable' }, 503);
    return env.PCHAT.get(env.PCHAT.idFromName('global')).fetch(request);
  }

  return json({ err: 'not_found' }, 404);
}
