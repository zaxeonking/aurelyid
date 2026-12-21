import { test } from 'node:test';
import assert from 'node:assert/strict';
import { chatMessage, sendChatPushes } from '../src/chatpush.js';

test('chatMessage: bentuk pesan, teks dibersihkan dan dipotong, rute tautan room', () => {
  const m = chatMessage({ code: 'ABCDEF', fromName: '  Budi\n', text: 'a\u0000b\n\nc'.padEnd(300, 'x'), roomTitle: 'Santai', uid: 'u1' });
  assert.equal(m.type, 'together_chat');
  assert.equal(m.title, 'Budi · Santai');
  assert.ok(m.body.length <= 120);
  assert.ok(!/[\u0000-\u001f]/.test(m.body));
  assert.equal(m.route, 'https://musicverseid.vercel.app/t/ABCDEF');
  assert.deepEqual(m.to, { uids: ['u1'] });
  assert.equal(chatMessage({ code: 'ABCDEF', fromName: '', text: 'x', roomTitle: '', uid: 'u1' }).title, 'Seseorang');
});

test('sendChatPushes: satu panggilan per uid dengan rahasia; tanpa konfigurasi tidak memanggil apa pun', async () => {
  const calls = [];
  const fetchImpl = async (url, init) => { calls.push({ url, init }); return new Response('{}'); };
  const env = { PUSH_URL: 'https://x/send', PUSH_SECRET: 's3cret' };
  const res = await sendChatPushes({ env, fetchImpl, code: 'ABCDEF', pushes: [{ uids: ['u1', 'u2'], fromName: 'A', text: 'hai', roomTitle: '' }] });
  assert.deepEqual(res, { ok: true, accepted: 2, total: 2 });
  assert.equal(calls[0].init.headers['x-push-secret'], 's3cret');
  assert.deepEqual(JSON.parse(calls[1].init.body).to, { uids: ['u2'] });
  const none = await sendChatPushes({ env: {}, fetchImpl, code: 'ABCDEF', pushes: [{ uids: ['u1'], fromName: 'A', text: 'x' }] });
  assert.equal(none.ok, false);
  assert.equal(calls.length, 2);
});

test('sendChatPushes: jaringan gagal tidak melempar', async () => {
  const fetchImpl = async () => { throw new Error('down'); };
  const res = await sendChatPushes({ env: { PUSH_URL: 'https://x', PUSH_SECRET: 's' }, fetchImpl, code: 'ABCDEF', pushes: [{ uids: ['u1'], fromName: 'A', text: 'x' }] });
  assert.equal(res.ok, false);
  assert.equal(res.accepted, 0);
});
