import assert from 'node:assert/strict';
import { generateKeyPairSync } from 'node:crypto';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { createPusher, sameSecret } from '../push.js';
import { createShareStore } from '../share.js';

const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048, privateKeyEncoding: { type: 'pkcs8', format: 'pem' }, publicKeyEncoding: { type: 'spki', format: 'pem' } });

test('kirim ke akun, token mati dihapus', async () => {
  const log = [];
  const fetchImpl = async (url, init = {}) => {
    log.push([init.method ?? 'GET', url]);
    if (url.includes('oauth2')) return Response.json({ access_token: 't', expires_in: 3600 });
    if (url.includes('pushDevices?')) return Response.json({ documents: ['ok', 'mati'].map((v) => ({ name: `d/${v}`, fields: { token: { stringValue: v } } })) });
    if (url.includes('messages:send')) return JSON.parse(init.body).message.token === 'mati' ? new Response('UNREGISTERED', { status: 404 }) : Response.json({});
    return Response.json({});
  };
  const send = createPusher({ project_id: 'p', client_email: 'e', private_key: privateKey }, { fetchImpl });
  const out = await send({ type: 'together_chat', title: 'A', to: { uids: ['u1'] } });
  assert.deepEqual(out.body, { targets: 2, sent: 1, removed: 1, failed: 0 });
  assert(log.some(([m, u]) => m === 'DELETE' && u.endsWith('d/mati')));
  assert.equal((await send({ type: 'x', title: 'A', to: { uids: [] } })).status, 400);
  assert.equal(sameSecret('', ''), false);
});

test('push playlist hanya saat berubah, sekali per jam', () => {
  let t = 1_000_000_000;
  const sent = [];
  const store = createShareStore(mkdtempSync(join(tmpdir(), 's-')), { now: () => t, onUpdate: (code) => sent.push(code) });
  const { code, token } = store.handle('save', { title: 'a', tracks: [1] }, 'ip');
  const update = (title) => store.handle('update', { code, token, title, tracks: [1] }, 'ip');
  update('a');
  update('b');
  update('c');
  t += 3_600_000;
  update('d');
  assert.equal(sent.length, 2);
});
