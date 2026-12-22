import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createFriends, fidOf } from '../friends.js';

const a = fidOf('uidA');
const b = fidOf('uidB');
const pair = a < b ? `${a}_${b}` : `${b}_${a}`;
const s = (v) => ({ stringValue: v });

function fake(docs) {
  const pushed = [];
  const send = async (p) => (pushed.push(p), { status: 200, body: { sent: 1 } });
  send.api = async (url) => {
    const path = url.split('/documents/')[1];
    return docs[path] ? Response.json({ fields: docs[path] }) : new Response('', { status: 404 });
  };
  return { send, pushed };
}

const friend = (extra) => ({ status: s('pending'), from: s(a), names: { mapValue: { fields: { [a]: s('Ani') } } }, createdAt: { timestampValue: 't0' }, ...extra });

test('permintaan teman dikirim sekali ke uid tujuan', async () => {
  const { send, pushed } = fake({ [`friends/${pair}`]: friend(), [`pushTargets/${b}`]: { uid: s('uidB') } });
  const f = createFriends('p', send);
  await f.notify('uidA', b);
  await f.notify('uidA', b);
  assert.equal(pushed.length, 1);
  assert.deepEqual(pushed[0], { type: 'friend_request', title: 'Ani', body: 'Mengirim permintaan pertemanan', route: `aurely://friends/${a}`, to: { uids: ['uidB'] } });
});

test('pesan diambil dari dokumen; diblokir dan tanpa hubungan diabaikan', async () => {
  const msg = friend({ status: s('accepted'), lastFrom: s(a), lastText: s('halo'), lastAt: { timestampValue: 't1' } });
  const ok = fake({ [`friends/${pair}`]: msg, [`pushTargets/${b}`]: { uid: s('uidB') } });
  await createFriends('p', ok.send).notify('uidA', b);
  assert.equal(ok.pushed[0].body, 'halo');

  const blocked = fake({ [`friends/${pair}`]: msg, [`pushTargets/${b}`]: { uid: s('uidB') }, [`blocks/${b}/list/${a}`]: { name: s('x') } });
  await createFriends('p', blocked.send).notify('uidA', b);
  const none = fake({ [`pushTargets/${b}`]: { uid: s('uidB') } });
  await createFriends('p', none.send).notify('uidA', b);
  assert.equal(blocked.pushed.length + none.pushed.length, 0);
});

test('tujuan tidak sah dan banjir ditolak', async () => {
  const f = createFriends('p', fake({}).send);
  assert.equal((await f.notify('uidA', a)).status, 400);
  assert.equal((await f.notify('uidA', '../x')).status, 400);
  let last;
  for (let i = 0; i < 41; i++) last = await f.notify('uidA', b);
  assert.equal(last.status, 429);
});

test('cabut notifikasi hanya untuk pesan yang sudah dihapus', async () => {
  const docs = { [`friends/${pair}`]: friend({ status: s('accepted') }), [`pushTargets/${b}`]: { uid: s('uidB') } };
  const gone = fake(docs);
  await createFriends('p', gone.send).retract('uidA', b, 'm1', true);
  assert.equal(gone.pushed[0].type, 'friend_retract');
  assert.equal(gone.pushed[0].mid, 'm1');
  assert.equal(gone.pushed[0].invite, '1');

  const still = fake({ ...docs, [`friends/${pair}/messages/m1`]: { text: s('halo') } });
  await createFriends('p', still.send).retract('uidA', b, 'm1');
  assert.equal(still.pushed.length, 0);
  assert.equal((await createFriends('p', still.send).retract('uidA', b, '../x')).status, 400);
});
