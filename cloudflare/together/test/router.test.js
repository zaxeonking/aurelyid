import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ROOM_CODE_ALPHABET } from '../src/protocol.js';
import { CREATE_LIMIT, allowCreate, handleRequest } from '../src/router.js';
import { newHostToken, sha256Hex, timingSafeEqual } from '../src/util.js';

function fakeEnv({ taken = new Set() } = {}) {
  const calls = { init: [], fetch: [] };
  return {
    calls,
    ROOM: {
      idFromName: (name) => name,
      get: (id) => ({
        init: async (arg) => {
          calls.init.push({ id, ...arg });
          if (taken.has(id)) return false;
          taken.add(id);
          return true;
        },
        fetch: async (req) => {
          calls.fetch.push({ id, url: req.url });
          return new Response('proxied', { status: 200 });
        },
      }),
    },
  };
}
const req = (path, init = {}) => new Request(`https://together.example${path}`, init);

test('create: kode 6 karakter dari alfabet, token sekali, hash sampai ke Room', async () => {
  const env = fakeEnv();
  const res = await handleRequest(req('/v1/together/create', { method: 'POST' }), env, { hits: new Map() });
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('cache-control'), 'no-store');
  const body = await res.json();
  assert.equal(body.v, 1);
  assert.equal(body.code.length, 6);
  for (const ch of body.code) assert.ok(ROOM_CODE_ALPHABET.includes(ch));
  assert.equal(body.hostToken.length, 43);
  assert.equal(env.calls.init.length, 1);
  assert.equal(env.calls.init[0].id, body.code);
  assert.equal(env.calls.init[0].hostTokenHash, await sha256Hex(body.hostToken));
  assert.notEqual(env.calls.init[0].hostTokenHash, body.hostToken);
});

test('create: opsi privat diteruskan ke Durable Object; default tetap publik', async () => {
  const privateEnv = fakeEnv();
  const privateReq = req('/v1/together/create', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ isPublic: false }) });
  assert.equal((await handleRequest(privateReq, privateEnv, { hits: new Map() })).status, 200);
  assert.equal(privateEnv.calls.init[0].isPublic, false);
  const publicEnv = fakeEnv();
  assert.equal((await handleRequest(req('/v1/together/create', { method: 'POST' }), publicEnv, { hits: new Map() })).status, 200);
  assert.equal(publicEnv.calls.init[0].isPublic, true);
});

test('create: kode bentrok -> coba lagi; 3 kali gagal -> 503', async () => {
  let n = 0;
  const env = {
    ROOM: { idFromName: (x) => x, get: () => ({ init: async () => ++n >= 2 }) },
  };
  assert.equal((await handleRequest(req('/v1/together/create', { method: 'POST' }), env, { hits: new Map() })).status, 200);
  assert.equal(n, 2);
  const busy = { ROOM: { idFromName: (x) => x, get: () => ({ init: async () => false }) } };
  assert.equal((await handleRequest(req('/v1/together/create', { method: 'POST' }), busy, { hits: new Map() })).status, 503);
});

test('create: hanya POST', async () => {
  const res = await handleRequest(req('/v1/together/create'), fakeEnv(), { hits: new Map() });
  assert.equal(res.status, 405);
});

test('create: batas 10 per jam per IP, IP lain tidak terpengaruh, jendela baru membuka lagi', () => {
  const hits = new Map();
  for (let i = 0; i < CREATE_LIMIT.perHour; i++) assert.ok(allowCreate('1.1.1.1', 0, hits));
  assert.equal(allowCreate('1.1.1.1', 1000, hits), false);
  assert.ok(allowCreate('2.2.2.2', 1000, hits));
  assert.ok(allowCreate('1.1.1.1', CREATE_LIMIT.windowMs, hits));
});

test('create: 429 bila kelebihan', async () => {
  const hits = new Map();
  const env = fakeEnv();
  const mk = () => req('/v1/together/create', { method: 'POST', headers: { 'CF-Connecting-IP': '9.9.9.9' } });
  for (let i = 0; i < CREATE_LIMIT.perHour; i++) assert.equal((await handleRequest(mk(), env, { hits })).status, 200);
  const res = await handleRequest(mk(), env, { hits });
  assert.equal(res.status, 429);
  assert.equal(env.calls.init.length, CREATE_LIMIT.perHour); // yang ditolak tidak menyentuh DO
});

test('public rooms: GET membaca direktori dan tidak cache; method selain GET ditolak', async () => {
  const env = {
    DIRECTORY: {
      idFromName: (name) => name,
      get: (id) => ({ list: async (now) => {
        assert.equal(id, 'public');
        assert.equal(now, 1234);
        return [{ code: 'abc234', title: 'Lagu malam', host: 'Rani', listeners: 3 }];
      } }),
    },
  };
  const res = await handleRequest(req('/v1/together/rooms'), env, { now: 1234 });
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('cache-control'), 'no-store');
  assert.deepEqual(await res.json(), { rooms: [{ code: 'abc234', title: 'Lagu malam', host: 'Rani', listeners: 3 }] });
  assert.equal((await handleRequest(req('/v1/together/rooms', { method: 'POST' }), env)).status, 405);
});

test('public rooms: 503 bila direktori belum dikonfigurasi', async () => {
  const res = await handleRequest(req('/v1/together/rooms'), {});
  assert.equal(res.status, 503);
});

test('ws: kode salah ditolak 400 tanpa menyentuh DO', async () => {
  const env = fakeEnv();
  for (const code of ['', 'abc', 'abcdefg', 'abcde1', 'ABCDEO']) {
    const res = await handleRequest(req(`/v1/together/ws?code=${code}`, { headers: { Upgrade: 'websocket' } }), env);
    assert.equal(res.status, 400, code);
  }
  assert.equal(env.calls.fetch.length, 0);
});

test('ws: tanpa Upgrade = 426; kode benar (huruf besar/tanda hubung dirapikan) diteruskan ke DO kode baku', async () => {
  const env = fakeEnv();
  assert.equal((await handleRequest(req('/v1/together/ws?code=abc234'), env)).status, 426);
  const res = await handleRequest(req('/v1/together/ws?code=ABC-234', { headers: { Upgrade: 'websocket' } }), env);
  assert.equal(res.status, 200);
  assert.equal(env.calls.fetch[0].id, 'abc234');
});

test('health dan 404', async () => {
  const env = fakeEnv();
  assert.deepEqual(await (await handleRequest(req('/v1/together/health'), env)).json(), { ok: true, v: 1 });
  assert.equal((await handleRequest(req('/lain'), env)).status, 404);
});

test('util: token host unik dan base64url; hash tetap; banding waktu-konstan', async () => {
  const a = newHostToken();
  assert.match(a, /^[A-Za-z0-9_-]{43}$/);
  assert.notEqual(a, newHostToken());
  assert.equal(await sha256Hex('abc'), 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad');
  assert.ok(timingSafeEqual('abc', 'abc'));
  assert.equal(timingSafeEqual('abc', 'abd'), false);
  assert.equal(timingSafeEqual('abc', 'abcd'), false);
  assert.equal(timingSafeEqual('abc', undefined), false);
});

test('create: metadata identitas room dibersihkan dan diteruskan ke Durable Object', async () => {
  const env = fakeEnv();
  const body = JSON.stringify({ isPublic: false, title: '  Ruang malam  ', description: '  Dengarkan bareng teman.  ' });
  const response = await handleRequest(req('/v1/together/create', { method: 'POST', headers: { 'content-type': 'application/json' }, body }), env, { hits: new Map() });
  assert.equal(response.status, 200);
  assert.equal(env.calls.init[0].isPublic, false);
  assert.equal(env.calls.init[0].roomTitle, 'Ruang malam');
  assert.equal(env.calls.init[0].roomDescription, 'Dengarkan bareng teman.');
});

test('create: body metadata terlalu besar ditolak sebelum membuat room', async () => {
  const env = fakeEnv();
  const response = await handleRequest(req('/v1/together/create', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ title: 'x'.repeat(330_000) }),
  }), env, { hits: new Map() });
  assert.equal(response.status, 413);
  assert.equal(env.calls.init.length, 0);
});

test('create: cover JPEG base64 diteruskan ke Durable Object dan URL cover dibuat dari origin Worker', async () => {
  const env = fakeEnv();
  const coverBase64 = Buffer.from('jpeg-data').toString('base64');
  const response = await handleRequest(req('/v1/together/create', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ coverBase64 }) }), env, { hits: new Map() });
  assert.equal(response.status, 200);
  assert.equal(env.calls.init[0].coverBase64, coverBase64);
  assert.match(env.calls.init[0].roomCoverUrl, /^https:\/\/together\.example\/v1\/together\/cover\?code=/);
});

test('cover endpoint: hanya GET dan kode valid diteruskan ke Room DO', async () => {
  const env = fakeEnv();
  const response = await handleRequest(req('/v1/together/cover?code=abc234'), env, { hits: new Map() });
  assert.equal(response.status, 200);
  const wrongMethod = await handleRequest(req('/v1/together/cover?code=abc234', { method: 'POST' }), env, { hits: new Map() });
  assert.equal(wrongMethod.status, 405);
});

test('create: cover dengan base64 tidak valid atau ukuran terlampau besar ditolak', async () => {
  const env = fakeEnv();
  const invalid = await handleRequest(req('/v1/together/create', { method: 'POST', body: JSON.stringify({ coverBase64: 'A=' }) }), env, { hits: new Map() });
  assert.equal(invalid.status, 400);
  const tooLarge = await handleRequest(req('/v1/together/create', { method: 'POST', body: JSON.stringify({ coverBase64: Buffer.alloc(230_401).toString('base64') }) }), env, { hits: new Map() });
  assert.equal(tooLarge.status, 413);
  assert.equal(env.calls.init.length, 0);
});

// ---- Undangan push ----
test('invite: host sah -> memanggil send-push per uid dengan rahasia di header', async () => {
  const calls = [];
  const env = {
    PUSH_URL: 'https://x.supabase.co/functions/v1/send-push',
    PUSH_SECRET: 's3cret',
    ROOM: { idFromName: (n) => n, get: () => ({ verifyHost: async (t) => (t === 'T'.repeat(43) ? { title: 'Santai' } : null) }) },
  };
  const fetchImpl = async (url, init) => { calls.push({ url, init }); return new Response('{}', { status: 200 }); };
  const r = await handleRequest(
    req('/v1/together/invite', { method: 'POST', body: JSON.stringify({ code: 'ABCDEF', hostToken: 'T'.repeat(43), hostName: 'Budi', uids: ['u1', 'u2', 'u1', 'bad uid!'] }) }),
    env, { invHits: new Map(), fetchImpl },
  );
  assert.equal(r.status, 200);
  assert.deepEqual(await r.json(), { ok: true, accepted: 2, total: 2 });
  assert.equal(calls.length, 2);
  assert.equal(calls[0].init.headers['x-push-secret'], 's3cret');
  const sent = JSON.parse(calls[0].init.body);
  assert.equal(sent.type, 'together_invite');
  assert.deepEqual(sent.to, { uids: ['u1'] });
  assert.match(sent.route, /^https:\/\/musicverseid\.vercel\.app\/t\/[A-Z0-9]{6}$/i);
  assert.equal(sent.title, 'Budi mengajak dengar bareng');
});

test('invite: bukan host -> 403 tanpa memanggil push; tanpa konfigurasi -> 503; uid kosong -> 400', async () => {
  let called = 0;
  const fetchImpl = async () => { called++; return new Response('{}'); };
  const env = { PUSH_URL: 'https://x', PUSH_SECRET: 's', ROOM: { idFromName: (n) => n, get: () => ({ verifyHost: async () => null }) } };
  const post = (e, b) => handleRequest(req('/v1/together/invite', { method: 'POST', body: JSON.stringify(b) }), e, { invHits: new Map(), fetchImpl });
  assert.equal((await post(env, { code: 'ABCDEF', hostToken: 'x'.repeat(43), uids: ['u1'] })).status, 403);
  assert.equal((await post({ ROOM: env.ROOM }, { code: 'ABCDEF', hostToken: 'x', uids: ['u1'] })).status, 503);
  assert.equal((await post(env, { code: 'ABCDEF', hostToken: 'x', uids: [] })).status, 400);
  assert.equal(called, 0);
});

test('invite: batas 10 per jam per room', async () => {
  const env = { PUSH_URL: 'https://x', PUSH_SECRET: 's', ROOM: { idFromName: (n) => n, get: () => ({ verifyHost: async () => ({ title: '' }) }) } };
  const hits = new Map();
  const fetchImpl = async () => new Response('{}');
  const post = () => handleRequest(req('/v1/together/invite', { method: 'POST', body: JSON.stringify({ code: 'ABCDEF', hostToken: 'x'.repeat(43), uids: ['u1'] }) }), env, { invHits: hits, fetchImpl, now: 1000 });
  for (let i = 0; i < 10; i++) assert.equal((await post()).status, 200);
  assert.equal((await post()).status, 429);
});

// ---- chat publik: GET /v1/together/pchat/ws ----

function pchatEnv() {
  const calls = [];
  return {
    calls,
    PCHAT: {
      idFromName: (name) => name,
      get: (id) => ({
        fetch: async (r) => {
          calls.push({ id, url: r.url });
          return new Response('proxied', { status: 200 });
        },
      }),
    },
  };
}

test('pchat ws: tanpa Upgrade = 426; dengan Upgrade diteruskan ke objek global tunggal', async () => {
  const env = pchatEnv();
  assert.equal((await handleRequest(req('/v1/together/pchat/ws'), env)).status, 426);
  assert.equal(env.calls.length, 0);
  const res = await handleRequest(req('/v1/together/pchat/ws', { headers: { Upgrade: 'websocket' } }), env);
  assert.equal(res.status, 200);
  assert.equal(env.calls.length, 1);
  assert.equal(env.calls[0].id, 'global');
});

test('pchat ws: metode selain GET = 405; tanpa binding PCHAT = 503 (tidak error)', async () => {
  assert.equal((await handleRequest(req('/v1/together/pchat/ws', { method: 'POST' }), pchatEnv())).status, 405);
  const res = await handleRequest(req('/v1/together/pchat/ws', { headers: { Upgrade: 'websocket' } }), {});
  assert.equal(res.status, 503);
});
