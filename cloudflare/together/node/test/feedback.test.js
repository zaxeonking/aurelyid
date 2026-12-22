import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, test } from 'node:test';
import { handleAdmin, handleFeedback } from '../admin.js';
import { createFeedbackStore } from '../feedback.js';

const dir = mkdtempSync(join(tmpdir(), 'feedback-'));
after(() => rmSync(dir, { recursive: true, force: true }));
const feedback = createFeedbackStore(dir);
const sent = [];
const pusher = async (p) => { sent.push(p); return { status: 200, body: { sent: 1 } }; };

function call(handler, { uid = null, method = 'POST', url = '/v1/together/feedback', body = {}, ip = '1.1.1.1' }) {
  const headers = { origin: 'https://aurely.my.id', 'x-real-ip': ip, ...(uid ? { authorization: 'Bearer x' } : {}) };
  const req = { method, url, headers, async *[Symbol.asyncIterator]() { yield JSON.stringify(body); } };
  const out = {};
  const res = { writeHead(s, h) { out.status = s; out.headers = h; return this; }, end(t) { out.body = t ? JSON.parse(t) : null; } };
  return handler(req, res, { uidOf: async () => uid, feedback, pusher, vars: { ADMIN_UIDS: 'boss' } }).then(() => out);
}

test('send, reply, read back', async () => {
  const added = await call(handleFeedback, { uid: 'u1', body: { message: 'Halo admin', source: 'app' } });
  assert.equal(added.status, 200);
  assert.equal(added.headers['access-control-allow-origin'], 'https://aurely.my.id');
  const url = '/v1/together/admin/feedback/reply';
  assert.equal((await call(handleAdmin, { uid: 'u1', url, body: { id: added.body.id, reply: 'x' } })).status, 403);
  assert.equal((await call(handleAdmin, { uid: 'boss', url, body: { id: added.body.id, reply: 'Siap' } })).body.notified, true);
  assert.deepEqual(sent[0].to, { uids: ['u1'] });
  const mine = await call(handleFeedback, { uid: 'u1', method: 'GET', url: '/v1/together/feedback/mine' });
  assert.equal(mine.body.items[0].reply, 'Siap');
  assert.equal((await call(handleFeedback, { method: 'GET', url: '/v1/together/feedback/mine' })).status, 401);
  assert.equal(createFeedbackStore(dir).list().length, 1);
});

test('limits and account removal', async () => {
  assert.equal((await call(handleFeedback, { body: { message: ' ' } })).status, 400);
  for (let i = 0; i < 5; i++) assert.equal((await call(handleFeedback, { ip: '2.2.2.2', body: { message: 'tanpa login' } })).status, 200);
  assert.equal((await call(handleFeedback, { ip: '2.2.2.2', body: { message: 'tanpa login' } })).status, 429);
  feedback.removeUser('u1');
  assert.equal(feedback.mine('u1').length, 0);
});
