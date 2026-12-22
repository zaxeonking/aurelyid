import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, test } from 'node:test';
import { handleAdmin, handleOfficialChat } from '../admin.js';
import { createChatStore } from '../chat.js';

const dir = mkdtempSync(join(tmpdir(), 'chat-'));
after(() => rmSync(dir, { recursive: true, force: true }));
const chat = createChatStore(dir);
const sent = [];
const pusher = async (p) => { sent.push(p); return { status: 200, body: { sent: 1 } }; };

function call(handler, { uid = null, method = 'POST', url = '/v1/together/official', body = {} }) {
  const req = { method, url, headers: {}, async *[Symbol.asyncIterator]() { yield JSON.stringify(body); } };
  const out = {};
  const res = { writeHead(s) { out.status = s; return this; }, end(t) { out.body = t ? JSON.parse(t) : null; } };
  return handler(req, res, { uidOf: async () => uid, chat, pusher, vars: { ADMIN_UIDS: 'boss' } }).then(() => out);
}

test('user can start a chat and admins are notified', async () => {
  assert.equal((await call(handleOfficialChat, { uid: 'u2', body: { text: 'halo' } })).status, 200);
  assert.deepEqual(sent.at(-1).to, { uids: ['boss'] });
  assert.equal(chat.list()[0].uid, 'u2');
  chat.removeUser('u2');
  sent.length = 0;
});

test('admin starts, user answers, account removal', async () => {
  const send = { url: '/v1/together/admin/chats/send', body: { uid: 'u1', text: 'Hai' } };
  assert.equal((await call(handleAdmin, { uid: 'u1', ...send })).status, 403);
  assert.equal((await call(handleAdmin, { uid: 'boss', ...send })).body.notified, true);
  assert.deepEqual(sent[0].to, { uids: ['u1'] });
  assert.equal((await call(handleOfficialChat, { uid: 'u1', body: { text: 'Hai juga' } })).status, 200);
  const read = await call(handleAdmin, { uid: 'boss', method: 'GET', url: '/v1/together/admin/chats/messages?uid=u1' });
  assert.deepEqual(read.body.items.map((m) => m.from), ['admin', 'user']);
  assert.equal(createChatStore(dir).list()[0].uid, 'u1');
  assert.equal((await call(handleOfficialChat, { method: 'GET' })).status, 401);
  chat.removeUser('u1');
  assert.equal(createChatStore(dir).list().length, 0);
});
