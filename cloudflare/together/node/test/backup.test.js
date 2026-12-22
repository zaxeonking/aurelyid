// Cadangan cloud / foto profil di VPS: token Firebase dan B2 dipalsukan lewat fetch global; tanpa jaringan.
import assert from 'node:assert/strict';
import { generateKeyPairSync, createSign } from 'node:crypto';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';
import { start } from '../server.js';

const PROJECT = 'aurely-id';
const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
const jwk = { ...publicKey.export({ format: 'jwk' }), kid: 'k1', alg: 'RS256', use: 'sig' };
const b64u = (b) => Buffer.from(b).toString('base64url');
function token(uid, over = {}) {
  const now = Math.floor(Date.now() / 1000);
  const head = b64u(JSON.stringify({ alg: 'RS256', kid: 'k1' }));
  const body = b64u(JSON.stringify({ iss: `https://securetoken.google.com/${PROJECT}`, aud: PROJECT, sub: uid, iat: now, exp: now + 600, auth_time: now, ...over }));
  const sig = createSign('RSA-SHA256').update(`${head}.${body}`).sign(privateKey).toString('base64url');
  return `${head}.${body}.${sig}`;
}

// B2 (S3) tiruan: satu versi per key.
const store = new Map();
const realFetch = globalThis.fetch;
globalThis.fetch = async (input, init = {}) => {
  const url = new URL(typeof input === 'string' ? input : input.url);
  if (url.hostname === 'www.googleapis.com') return Response.json({ keys: [jwk] });
  if (url.hostname !== 's3.us-west-004.backblazeb2.com') return realFetch(input, init);
  const key = decodeURIComponent(url.pathname.replace(/^\/bkt\/?/, ''));
  const m = (init.method ?? 'GET').toUpperCase();
  if (!key) {
    if (url.searchParams.has('versions')) return new Response('<ListVersionsResult><IsTruncated>false</IsTruncated></ListVersionsResult>');
    const prefix = url.searchParams.get('prefix') ?? '';
    const keys = [...store.keys()].filter((k) => k.startsWith(prefix));
    return new Response(`<ListBucketResult><IsTruncated>false</IsTruncated>${keys.map((k) => `<Contents><Key>${k}</Key></Contents>`).join('')}</ListBucketResult>`);
  }
  if (m === 'PUT') {
    const h = {};
    for (const [k, v] of Object.entries(init.headers ?? {})) h[k.toLowerCase()] = v;
    store.set(key, { body: Buffer.from(init.body), ct: h['content-type'], meta: h });
    return new Response(null, { status: 200, headers: { etag: '"e1"' } });
  }
  if (m === 'DELETE') { store.delete(key); return new Response(null, { status: 204 }); }
  const o = store.get(key);
  if (!o) return new Response(null, { status: 404 });
  const headers = { etag: `"e${o.body.length}"`, 'content-length': String(o.body.length), 'content-type': o.ct, 'x-amz-meta-createdat': o.meta['x-amz-meta-createdat'] ?? '' };
  return new Response(m === 'HEAD' ? null : o.body, { status: 200, headers });
};

let app, base;
before(async () => {
  app = await start({
    port: 0,
    dataDir: mkdtempSync(join(tmpdir(), 'bk-')),
    vars: { FIREBASE_PROJECT_ID: PROJECT, B2_ENDPOINT: 's3.us-west-004.backblazeb2.com', B2_BUCKET: 'bkt', B2_KEY_ID: 'id', B2_APP_KEY: 'secret', FCM_SERVICE_ACCOUNT_FILE: '/nonexistent' },
  });
  base = `http://127.0.0.1:${app.port}`;
});
after(async () => { await app.stop(); });

const auth = (uid) => ({ authorization: `Bearer ${token(uid)}` });
const backupBody = (n = 'a') => JSON.stringify({ format: 'aurely-backup', schemaVersion: 1, createdAt: new Date().toISOString(), payload: { n } });

test('tanpa token = 401, token project lain = 401', async () => {
  assert.equal((await fetch(`${base}/v1/backup`)).status, 401);
  const other = await fetch(`${base}/v1/backup`, { headers: { authorization: `Bearer ${token('u1', { aud: 'aurely-id', iss: 'https://securetoken.google.id/my/aurely-app' })}` } });
  assert.equal(other.status, 401);
});

test('cadangan: simpan, baca, info, hapus', async () => {
  const post = await fetch(`${base}/v1/backup`, { method: 'POST', headers: auth('u1'), body: backupBody('satu') });
  assert.equal(post.status, 201);
  assert.ok(store.has('backups/u1/latest.json'));
  const got = await fetch(`${base}/v1/backup`, { headers: auth('u1') });
  assert.equal((await got.json()).payload.n, 'satu');
  const info = await (await fetch(`${base}/v1/backup/info`, { headers: auth('u1') })).json();
  assert.ok(info.latest.size > 0);
  // akun lain tidak melihat milik u1
  assert.equal((await (await fetch(`${base}/v1/backup`, { headers: auth('u2') })).json()).exists, false);
  const del = await fetch(`${base}/v1/backup`, { method: 'DELETE', headers: auth('u1') });
  assert.equal((await del.json()).deleted, true);
  assert.ok(!store.has('backups/u1/latest.json'));
});

test('cadangan: skema salah 400, terlalu besar 413', async () => {
  const bad = await fetch(`${base}/v1/backup`, { method: 'POST', headers: auth('u1'), body: '{"x":1}' });
  assert.equal(bad.status, 400);
  const big = await fetch(`${base}/v1/backup`, { method: 'POST', headers: auth('u1'), body: Buffer.alloc(11 * 1024 * 1024, 97) });
  assert.equal(big.status, 413);
});

test('foto profil: unggah PNG, unduh, tolak bukan gambar, hapus; tidak menyentuh cadangan', async () => {
  await fetch(`${base}/v1/backup`, { method: 'POST', headers: auth('u3'), body: backupBody('x') });
  const png = Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), Buffer.alloc(100, 1)]);
  const put = await fetch(`${base}/v1/avatar`, { method: 'PUT', headers: auth('u3'), body: png });
  assert.equal(put.status, 201);
  const got = await fetch(`${base}/v1/avatar`, { headers: auth('u3') });
  assert.equal(got.headers.get('content-type'), 'image/png');
  assert.deepEqual(Buffer.from(await got.arrayBuffer()), png);
  assert.ok(!store.has('backups/u3/previous.json'));
  const txt = await fetch(`${base}/v1/avatar`, { method: 'PUT', headers: auth('u3'), body: 'bukan gambar' });
  assert.equal(txt.status, 415);
  assert.equal((await fetch(`${base}/v1/avatar`, { method: 'DELETE', headers: auth('u3') })).status, 200);
  assert.equal((await fetch(`${base}/v1/avatar`, { headers: auth('u3') })).status, 404);
});

test('hapus data akun membuang semua objek uid itu saja', async () => {
  await fetch(`${base}/v1/backup`, { method: 'POST', headers: auth('u4'), body: backupBody() });
  await fetch(`${base}/v1/backup`, { method: 'POST', headers: auth('u5'), body: backupBody() });
  const del = await fetch(`${base}/v1/account-data`, { method: 'DELETE', headers: auth('u4') });
  assert.equal(del.status, 200);
  assert.ok(![...store.keys()].some((k) => k.includes('/u4/')));
  assert.ok(store.has('backups/u5/latest.json'));
});

test('rute dengar bareng tetap jalan', async () => {
  const r = await fetch(`${base}/v1/together/health`);
  assert.ok(r.status < 500);
});
