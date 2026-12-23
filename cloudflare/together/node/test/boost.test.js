import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { handleAdmin, handleRoles } from '../admin.js';
import { createBoostStore } from '../boost.js';

const fid = (uid) => createHash('sha256').update(`pchat:${uid}`).digest('hex').slice(0, 12);
const dir = () => mkdtempSync(join(tmpdir(), 'boost-'));

async function call(handler, { method = 'GET', url, body }, ctx) {
  const req = { method, url, headers: {}, async *[Symbol.asyncIterator]() { if (body) yield JSON.stringify(body); } };
  const out = {};
  const res = { writeHead(s) { out.status = s; return this; }, end(t) { out.body = t ? JSON.parse(t) : null; } };
  await handler(req, res, ctx);
  return out;
}

test('bonus stats persist, replace, clear and reject bad input', () => {
  const where = dir();
  const store = createBoostStore(where);
  assert.equal(store.setStats('abcdef012345', { songs: 5, plays: 0 }), true);
  assert.equal(store.setStats(null, { minutes: 10 }), true);
  assert.deepEqual(createBoostStore(where).read().users, { abcdef012345: { songs: 5 } });
  assert.deepEqual(createBoostStore(where).read().all, { minutes: 10 });
  assert.equal(store.setStats('abcdef012345', {}), true);
  assert.deepEqual(store.read().users, {});
  for (const [id, values] of [['nope', { songs: 1 }], [null, { coins: 1 }], [null, { songs: 1.5 }], [null, { songs: 2_000_000 }], [null, null]]) {
    assert.equal(store.setStats(id, values), false);
  }
  assert.deepEqual(store.read().all, { minutes: 10 });
});

test('only admins can edit, and roles publish the result', async () => {
  const boost = createBoostStore(dir());
  const vars = { ADMIN_UIDS: 'boss', COLLAB_UIDS: 'helper' };
  const ctx = (uid) => ({ uidOf: async () => uid, vars, boost });
  const add = { method: 'POST', url: '/v1/together/admin/boost/collaborator', body: { fid: 'abcdef012345', on: true } };
  assert.equal((await call(handleAdmin, add, ctx('helper'))).status, 403);
  assert.equal((await call(handleAdmin, add, ctx('boss'))).status, 200);
  const stats = { method: 'POST', url: '/v1/together/admin/boost/stats', body: { fid: null, values: { likes: 3 } } };
  assert.equal((await call(handleAdmin, stats, ctx('boss'))).status, 200);
  const roles = (await call(handleRoles, { url: '/v1/together/roles' }, { vars, boost })).body;
  assert.deepEqual(roles.collaborator, [fid('helper'), 'abcdef012345']);
  assert.deepEqual(roles.stats, { all: { likes: 3 }, users: {} });
  const seen = (await call(handleAdmin, { url: '/v1/together/admin/boost' }, ctx('boss'))).body;
  assert.deepEqual(seen.envCollaborators, [fid('helper')]);
});

test('infinity is the one value allowed above the limit', () => {
  const store = createBoostStore(dir());
  assert.equal(store.setStats(null, { plays: 2147483647 }), true);
  assert.equal(store.setStats(null, { plays: 2147483646 }), false);
  assert.equal(store.setStats(null, { plays: -2147483647 }), false);
  assert.deepEqual(store.read().all, { plays: 2147483647 });
});
