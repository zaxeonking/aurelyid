import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { test } from 'node:test';
import { handleRoles } from '../admin.js';
import { publicMember } from '../../src/protocol.js';
import { RoomLogic } from '../../src/room-logic.js';

const fid = (uid) => createHash('sha256').update(`pchat:${uid}`).digest('hex').slice(0, 12);

function call({ method = 'GET', vars }) {
  const req = { method, url: '/v1/together/roles', headers: {} };
  const out = {};
  const res = { writeHead(s) { out.status = s; return this; }, end(t) { out.body = t ? JSON.parse(t) : null; } };
  return handleRoles(req, res, { vars }).then(() => out);
}

test('roles are public hashed ids from env only, and admin wins', async () => {
  const vars = { ADMIN_UIDS: 'boss, two', COLLAB_UIDS: 'two,helper' };
  assert.equal((await call({ method: 'POST', vars })).status, 404);
  assert.deepEqual((await call({ vars })).body, { admin: [fid('boss'), fid('two')], collaborator: [fid('helper')] });
  assert.deepEqual((await call({ vars: {} })).body, { admin: [], collaborator: [] });
});

test('members expose fid only when the server set one', () => {
  assert.equal(publicMember({ id: 'a', name: 'A', role: 'guest', uid: 'u' }).fid, undefined);
  assert.equal(publicMember({ id: 'a', name: 'A', role: 'guest', uid: 'u', fid: 'f' }).fid, 'f');
});

test('a client cannot claim a fid, and it survives a restore', () => {
  let n = 0;
  const makeId = () => `m${++n}`;
  const room = new RoomLogic({ hostTokenHash: 'h', createdAt: 0, makeId });
  room.handle('c1', { t: 'hello', v: 1, name: 'Fake', deviceId: 'd1', fid: fid('boss') }, 1, { hostOk: true });
  room.handle('c2', { t: 'hello', v: 1, name: 'Boss', deviceId: 'd2' }, 2, { auth: { uid: 'boss', fid: fid('boss') } });
  assert.equal(room.attachmentOf('c1').fid, undefined);
  const restored = RoomLogic.restore(room.snapshot(), [room.attachmentOf('c2')], { makeId });
  assert.equal(restored.attachmentOf('c2').fid, fid('boss'));
});
