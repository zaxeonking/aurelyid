import assert from 'node:assert/strict';
import { test } from 'node:test';
import { handleAdmin } from '../admin.js';

function call({ uid = 'boss', method = 'POST', url = '/v1/together/admin/push', body = {}, pusher }) {
  const req = { method, url, headers: { origin: 'https://aurely.my.id' }, async *[Symbol.asyncIterator]() { yield JSON.stringify(body); } };
  const out = {};
  const res = { writeHead(s, h) { out.status = s; out.headers = h; return this; }, end(t) { out.body = t ? JSON.parse(t) : null; } };
  return handleAdmin(req, res, { uidOf: async () => uid, pusher, vars: { ADMIN_UIDS: 'boss' } }).then(() => out);
}

test('only the admin can send', async () => {
  const sent = [];
  const pusher = async (p) => { sent.push(p); return { status: 200, body: { sent: 1 } }; };
  assert.equal((await call({ uid: null, pusher })).status, 401);
  assert.equal((await call({ uid: 'other', pusher })).status, 403);
  assert.equal(sent.length, 0);
  assert.equal((await call({ body: { type: 'announcement', title: 'Hi' }, pusher })).status, 200);
  assert.deepEqual(sent[0].to, { topic: 'announcements' });
  assert.equal((await call({ body: { type: 'announcement', title: 'Hi', uids: [] }, pusher })).status, 400);
  assert.equal((await call({ method: 'OPTIONS', pusher })).status, 204);
});
