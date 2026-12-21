// Tes lokal alur passkey Worker (Node 20+): `node cloudflare/test-passkey.mjs`
// Meniru authenticator Android (CBOR, tanda tangan DER, flag UP/UV), B2, JWKS Firebase, token Google, dan Identity Toolkit.
import assert from 'node:assert/strict';
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { dirname, join } from 'node:path';
import { tmpdir } from 'node:os';

const here = dirname(fileURLToPath(import.meta.url));
let src = readFileSync(join(here, 'dashboard-worker.js'), 'utf8');
src = src.replace('export default {', 'const worker = {') + '\nexport { worker, makeToken, handlePasskey, passkeyConfig };\n';
const tmp = join(tmpdir(), `mv-worker-${Date.now()}.mjs`);
writeFileSync(tmp, src);
const { worker, makeToken, handlePasskey, passkeyConfig } = await import(pathToFileURL(tmp).href);

const enc = new TextEncoder();
const b64u = (buf) => Buffer.from(buf).toString('base64url');
const sha256 = async (d) => new Uint8Array(await crypto.subtle.digest('SHA-256', typeof d === 'string' ? enc.encode(d) : d));
const cat = (...p) => Buffer.concat(p.map((x) => Buffer.from(x)));

/* ---------- kunci palsu: Firebase (JWKS) dan service account ---------- */
const rsaAlg = { name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' };
const fbKeys = await crypto.subtle.generateKey(rsaAlg, true, ['sign', 'verify']);
const fbJwk = { ...(await crypto.subtle.exportKey('jwk', fbKeys.publicKey)), kid: 'k1', alg: 'RS256', use: 'sig' };
const saKeys = await crypto.subtle.generateKey(rsaAlg, true, ['sign', 'verify']);
const saPem = '-----BEGIN PRIVATE KEY-----\n' + Buffer.from(await crypto.subtle.exportKey('pkcs8', saKeys.privateKey)).toString('base64').match(/.{1,64}/g).join('\n') + '\n-----END PRIVATE KEY-----\n';

const PROJECT = 'mv-test';
async function idToken(uid, { authAgeSec = 30, email = `${uid}@example.com` } = {}) {
  const now = Math.floor(Date.now() / 1000);
  const part = (o) => b64u(enc.encode(JSON.stringify(o)));
  const head = part({ alg: 'RS256', kid: 'k1', typ: 'JWT' });
  const body = part({ iss: `https://securetoken.google.com/${PROJECT}`, aud: PROJECT, sub: uid, user_id: uid, email, iat: now - 10, exp: now + 3000, auth_time: now - authAgeSec });
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', fbKeys.privateKey, enc.encode(`${head}.${body}`));
  return `${head}.${body}.${b64u(sig)}`;
}

/* ---------- fetch palsu ---------- */
const store = new Map(); // key B2 -> Buffer
const calls = { authDelete: [], tokenReq: 0 };
let userExists = true;
const realFetch = globalThis.fetch;
globalThis.fetch = async (input, init = {}) => {
  const url = new URL(typeof input === 'string' ? input : input.url);
  const method = (init.method || 'GET').toUpperCase();
  if (url.host === 'www.googleapis.com') return Response.json({ keys: [fbJwk] });
  if (url.host === 'oauth2.googleapis.com') {
    calls.tokenReq++;
    const [h, c, s] = new URLSearchParams(init.body).get('assertion').split('.');
    const ok = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', saKeys.publicKey, Buffer.from(s, 'base64url'), enc.encode(`${h}.${c}`));
    const claims = JSON.parse(Buffer.from(c, 'base64url').toString());
    if (!ok || claims.iss !== 'sa@mv-test.iam.gserviceaccount.com' || claims.scope !== 'https://www.googleapis.com/auth/identitytoolkit') return new Response('bad', { status: 400 });
    return Response.json({ access_token: 'ADMIN_TOKEN', expires_in: 3600 });
  }
  if (url.host === 'identitytoolkit.googleapis.com') {
    calls.authDelete.push({ path: url.pathname, auth: init.headers.authorization, body: JSON.parse(init.body) });
    if (!userExists) return new Response('{"error":{"code":400,"message":"USER_NOT_FOUND"}}', { status: 400 });
    userExists = false;
    return Response.json({});
  }
  if (url.host.endsWith('backblazeb2.com')) {
    const key = decodeURIComponent(url.pathname.replace(/^\/bkt\/?/, ''));
    const body = init.body === undefined ? Buffer.alloc(0) : Buffer.from(typeof init.body === 'string' ? enc.encode(init.body) : init.body);
    if (method === 'PUT') { store.set(key, body); return new Response(null, { status: 200 }); }
    if (method === 'DELETE') { store.delete(key); return new Response(null, { status: 204 }); }
    if (method === 'HEAD') return store.has(key) ? new Response(null, { status: 200, headers: { etag: '"e"', 'content-length': String(store.get(key).length) } }) : new Response(null, { status: 404 });
    if (url.searchParams.has('versions')) return new Response('<ListVersionsResult><IsTruncated>false</IsTruncated></ListVersionsResult>');
    if (url.searchParams.get('list-type') === '2') {
      const prefix = url.searchParams.get('prefix') || '';
      const keys = [...store.keys()].filter((k) => k.startsWith(prefix));
      return new Response(`<ListBucketResult><IsTruncated>false</IsTruncated>${keys.map((k) => `<Contents><Key>${k}</Key></Contents>`).join('')}</ListBucketResult>`);
    }
    return store.has(key) ? new Response(store.get(key), { status: 200, headers: { etag: '"e"', 'content-length': String(store.get(key).length) } }) : new Response(null, { status: 404 });
  }
  return realFetch(input, init);
};

/* ---------- authenticator tiruan ---------- */
const ORIGIN = 'android:apk-key-hash:TESTHASH';
const RP = 'musicverseid.vercel.app';
const cbor = {
  head: (major, n) => (n < 24 ? Buffer.from([(major << 5) | n]) : n < 256 ? Buffer.from([(major << 5) | 24, n]) : Buffer.from([(major << 5) | 25, n >> 8, n & 255])),
  uint: (n) => cbor.head(0, n),
  int: (n) => (n >= 0 ? cbor.head(0, n) : cbor.head(1, -1 - n)),
  bytes: (b) => cat(cbor.head(2, b.length), b),
  text: (s) => cat(cbor.head(3, enc.encode(s).length), enc.encode(s)),
  map: (pairs) => cat(cbor.head(5, pairs.length), ...pairs.flat()),
};
function rawToDer(raw) {
  const int = (b) => { let v = Buffer.from(b); while (v.length > 1 && v[0] === 0) v = v.subarray(1); if (v[0] & 0x80) v = cat([0], v); return cat([2, v.length], v); };
  const body = cat(int(raw.subarray(0, 32)), int(raw.subarray(32)));
  return cat([0x30, body.length], body);
}
class FakeAuthenticator {
  async init() {
    this.keys = await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
    this.credId = crypto.getRandomValues(new Uint8Array(32));
    this.counter = 0;
    return this;
  }
  async authData({ uv = true, up = true, withCred = false, rp = RP } = {}) {
    const flags = (up ? 1 : 0) | (uv ? 4 : 0) | (withCred ? 0x40 : 0);
    this.counter++;
    const base = cat(await sha256(rp), [flags], [(this.counter >>> 24) & 255, (this.counter >>> 16) & 255, (this.counter >>> 8) & 255, this.counter & 255]);
    if (!withCred) return base;
    const jwk = await crypto.subtle.exportKey('jwk', this.keys.publicKey);
    const cose = cbor.map([[cbor.int(1), cbor.int(2)], [cbor.int(3), cbor.int(-7)], [cbor.int(-1), cbor.int(1)], [cbor.int(-2), cbor.bytes(Buffer.from(jwk.x, 'base64url'))], [cbor.int(-3), cbor.bytes(Buffer.from(jwk.y, 'base64url'))]]);
    return cat(base, Buffer.alloc(16), [0, this.credId.length], this.credId, cose);
  }
  async create(options, o = {}) {
    const clientData = enc.encode(JSON.stringify({ type: 'webauthn.create', challenge: options.challenge, origin: o.origin ?? ORIGIN, androidPackageName: 'com.musicverse.app' }));
    const ad = await this.authData({ ...o, withCred: true });
    const att = cbor.map([[cbor.text('fmt'), cbor.text('none')], [cbor.text('attStmt'), cbor.map([])], [cbor.text('authData'), cbor.bytes(ad)]]);
    return { id: b64u(this.credId), rawId: b64u(this.credId), type: 'public-key', response: { clientDataJSON: b64u(clientData), attestationObject: b64u(att) } };
  }
  async get(options, o = {}) {
    const clientData = enc.encode(JSON.stringify({ type: o.type ?? 'webauthn.get', challenge: o.challenge ?? options.challenge, origin: o.origin ?? ORIGIN }));
    const ad = await this.authData(o);
    if (o.rewindCounter) { /* dipakai tes replay: counter sama dengan sebelumnya */ }
    const signed = cat(ad, await sha256(clientData));
    let sig = Buffer.from(await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, this.keys.privateKey, signed));
    if (o.tamper) sig[5] ^= 1;
    return { id: b64u(this.credId), rawId: b64u(this.credId), type: 'public-key', response: { clientDataJSON: b64u(clientData), authenticatorData: b64u(ad), signature: b64u(rawToDer(sig)), userHandle: o.userHandle ?? b64u(enc.encode(o.uid ?? 'alice')) } };
  }
}

/* ---------- pemanggil ---------- */
const env = {
  FIREBASE_PROJECT_ID: PROJECT, B2_KEY_ID: 'id', B2_APP_KEY: 'secret', B2_ENDPOINT: 's3.us-west-004.backblazeb2.com', B2_BUCKET: 'bkt',
  PASSKEY_ORIGINS: ORIGIN, FIREBASE_SERVICE_ACCOUNT: JSON.stringify({ client_email: 'sa@mv-test.iam.gserviceaccount.com', private_key: saPem }),
};
async function call(method, path, token, { body, ticket } = {}) {
  const headers = { authorization: `Bearer ${token}` };
  if (ticket) headers['x-delete-ticket'] = ticket;
  const res = await worker.fetch(new Request(`https://w.test${path}`, { method, headers, body: body ? JSON.stringify(body) : undefined }), env);
  return { status: res.status, json: await res.json().catch(() => null) };
}
let passed = 0;
const t = async (name, fn) => { await fn(); passed++; console.log(`  ok  ${name}`); };

const alice = await idToken('alice'), aliceOld = await idToken('alice', { authAgeSec: 3600 }), bob = await idToken('bob');
const dev = await new FakeAuthenticator().init();
store.set('backups/alice/latest.json', Buffer.from('{}')); store.set('avatars/alice/current', Buffer.from('x')); store.set('backups/bob/latest.json', Buffer.from('{}'));

await t('status: tersedia, belum terdaftar', async () => {
  const r = await call('GET', '/v1/passkey/status', alice);
  assert.deepEqual(r.json, { available: true, registered: false });
});
await t('status: tanpa token = 401; tanpa konfigurasi = available false', async () => {
  assert.equal((await call('GET', '/v1/passkey/status', 'x')).status, 401);
  const res = await handlePasskey(new Request('https://w.test/v1/passkey/status', { headers: { authorization: `Bearer ${alice}` } }), { ...env, PASSKEY_ORIGINS: '' }, null, new URL('https://w.test/v1/passkey/status'), {});
  assert.deepEqual(await res.json(), { available: false, registered: false });
});
await t('daftar: login lama (>10 menit) ditolak 403', async () => {
  assert.equal((await call('POST', '/v1/passkey/register/options', aliceOld)).status, 403);
});
let regOptions;
await t('daftar: opsi sesuai (ES256, UV wajib, rpId)', async () => {
  const r = await call('POST', '/v1/passkey/register/options', alice);
  assert.equal(r.status, 200);
  regOptions = r.json.options;
  assert.equal(regOptions.rp.id, RP);
  assert.deepEqual(regOptions.pubKeyCredParams, [{ type: 'public-key', alg: -7 }]);
  assert.equal(regOptions.authenticatorSelection.userVerification, 'required');
  assert.equal(Buffer.from(regOptions.user.id, 'base64url').toString(), 'alice');
});
await t('daftar: origin salah / tanpa UV / rpId salah / challenge user lain = 400', async () => {
  const cases = [[{ origin: 'https://evil.example' }, 'bad_origin'], [{ uv: false }, 'user_not_verified'], [{ rp: 'evil.example' }, 'bad_rp']];
  for (const [o, err] of cases) {
    const r = await call('POST', '/v1/passkey/register', alice, { body: await dev.create(regOptions, o) });
    assert.equal(r.status, 400); assert.equal(r.json.error, err);
  }
  const bobOpts = (await call('POST', '/v1/passkey/register/options', bob)).json.options;
  const r = await call('POST', '/v1/passkey/register', alice, { body: await dev.create(bobOpts) });
  assert.equal(r.json.error, 'bad_token');
});
await t('daftar: berhasil, tersimpan di B2, status = terdaftar', async () => {
  const r = await call('POST', '/v1/passkey/register', alice, { body: await dev.create(regOptions) });
  assert.equal(r.status, 201);
  assert.ok([...store.keys()].some((k) => k.startsWith('passkeys/alice/')));
  assert.deepEqual((await call('GET', '/v1/passkey/status', alice)).json, { available: true, registered: true });
  assert.deepEqual((await call('GET', '/v1/passkey/status', bob)).json, { available: true, registered: false });
});
await t('hapus: pengguna tanpa passkey = 404 no_passkey', async () => {
  assert.equal((await call('POST', '/v1/passkey/delete/options', bob)).json.error, 'no_passkey');
});
const getOptions = async (tok = alice) => (await call('POST', '/v1/passkey/delete/options', tok)).json.options;
await t('verifikasi: 25 tanda tangan berurutan (variasi DER) diterima, counter naik', async () => {
  for (let i = 0; i < 25; i++) {
    const r = await call('POST', '/v1/passkey/delete/verify', alice, { body: await dev.get(await getOptions(), { uid: 'alice' }) });
    assert.equal(r.status, 200, JSON.stringify(r.json));
    assert.ok(r.json.ticket);
  }
});
await t('verifikasi: tolak tanda tangan rusak, tanpa UV, origin salah, tipe salah, rpId salah', async () => {
  const cases = [[{ tamper: true }, 'bad_signature'], [{ uv: false }, 'user_not_verified'], [{ up: false }, 'user_not_present'], [{ origin: 'https://evil.example' }, 'bad_origin'], [{ type: 'webauthn.create' }, 'bad_client_data_type'], [{ rp: 'evil.example' }, 'bad_rp'], [{ userHandle: b64u(enc.encode('bob')) }, 'bad_user_handle']];
  for (const [o, err] of cases) {
    const r = await call('POST', '/v1/passkey/delete/verify', alice, { body: await dev.get(await getOptions(), { uid: 'alice', ...o }) });
    assert.equal(r.status, 400, `${err}: ${JSON.stringify(r.json)}`); assert.equal(r.json.error, err);
  }
});
await t('verifikasi: challenge kedaluwarsa, challenge tujuan lain, challenge user lain ditolak', async () => {
  const old = await makeToken(env, 'verify', 'alice', 120000, Date.now() - 3600e3);
  let r = await call('POST', '/v1/passkey/delete/verify', alice, { body: await dev.get({}, { uid: 'alice', challenge: old }) });
  assert.equal(r.json.error, 'token_expired');
  const wrongPurpose = await makeToken(env, 'register', 'alice', 120000);
  r = await call('POST', '/v1/passkey/delete/verify', alice, { body: await dev.get({}, { uid: 'alice', challenge: wrongPurpose }) });
  assert.equal(r.json.error, 'bad_token');
  const other = await makeToken(env, 'verify', 'bob', 120000);
  r = await call('POST', '/v1/passkey/delete/verify', alice, { body: await dev.get({}, { uid: 'alice', challenge: other }) });
  assert.equal(r.json.error, 'bad_token');
});
await t('verifikasi: counter mundur (replay) ditolak', async () => {
  dev.counter = 1;
  const r = await call('POST', '/v1/passkey/delete/verify', alice, { body: await dev.get(await getOptions(), { uid: 'alice' }) });
  assert.equal(r.json.error, 'counter_replay');
  dev.counter = 1000;
});
await t('verifikasi: passkey user lain tidak bisa dipakai untuk akun ini', async () => {
  const mallory = await new FakeAuthenticator().init();
  const r = await call('POST', '/v1/passkey/delete/verify', alice, { body: await mallory.get(await getOptions(), { uid: 'alice' }) });
  assert.equal(r.status, 404);
});
await t('DELETE /v1/account: tanpa tiket / tiket user lain / tiket rusak = 400, data utuh', async () => {
  assert.equal((await call('DELETE', '/v1/account', alice)).status, 400);
  const bobTicket = (await call('POST', '/v1/passkey/delete/verify', bob, { body: {} })).status; // bob tak punya passkey
  assert.notEqual(bobTicket, 200);
  const foreign = await makeToken(env, 'delete-ticket', 'bob', 300000);
  assert.equal((await call('DELETE', '/v1/account', alice, { ticket: foreign })).json.error, 'bad_token');
  assert.equal((await call('DELETE', '/v1/account', alice, { ticket: 'abc' })).status, 400);
  assert.ok(store.has('backups/alice/latest.json')); assert.equal(calls.authDelete.length, 0);
});
await t('DELETE /v1/account: tiket sah menghapus B2, akun Auth (service account), lalu passkey; data user lain utuh', async () => {
  const v = await call('POST', '/v1/passkey/delete/verify', alice, { body: await dev.get(await getOptions(), { uid: 'alice' }) });
  const r = await call('DELETE', '/v1/account', alice, { ticket: v.json.ticket });
  assert.equal(r.status, 200, JSON.stringify(r.json));
  assert.equal(r.json.deleted, 2);
  assert.deepEqual([...store.keys()].filter((k) => /alice/.test(k)), []);
  assert.ok(store.has('backups/bob/latest.json'));
  assert.deepEqual(calls.authDelete, [{ path: `/v1/projects/${PROJECT}/accounts:delete`, auth: 'Bearer ADMIN_TOKEN', body: { localId: 'alice' } }]);
  assert.equal(calls.tokenReq, 1);
});
await t('DELETE /v1/account: diulang saat akun sudah hilang tetap sukses (USER_NOT_FOUND)', async () => {
  const ticket = await makeToken(env, 'delete-ticket', 'alice', 300000);
  const r = await call('DELETE', '/v1/account', alice, { ticket });
  assert.equal(r.status, 200);
});
await t('rute lama /v1/account-data tetap menghapus (termasuk passkey)', async () => {
  store.set('passkeys/carol/x.json', Buffer.from('{}')); store.set('backups/carol/latest.json', Buffer.from('{}'));
  const carol = await idToken('carol');
  const r = await call('DELETE', '/v1/account-data', carol);
  assert.equal(r.status, 200); assert.equal(r.json.deleted, 2);
});
console.log(`\n${passed} tes lolos`);
