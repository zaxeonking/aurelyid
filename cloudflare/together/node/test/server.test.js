// Tes ujung-ke-ujung: server Node asli + klien WebSocket asli (memakai room.js, directory.js, public-chat.js).
import assert from 'node:assert/strict';
import { existsSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, test } from 'node:test';
import WebSocket from 'ws';
import { start } from '../server.js';
import { PROTOCOL_VERSION } from '../../src/protocol.js';

const dataDir = mkdtempSync(join(tmpdir(), 'together-'));
let app = await start({ port: 0, dataDir, vars: {} });
after(async () => {
  await app.stop();
  rmSync(dataDir, { recursive: true, force: true });
});

const url = (path, scheme = 'http') => `${scheme}://127.0.0.1:${app.port}${path}`;

function connect(path) {
  const ws = new WebSocket(url(path, 'ws'));
  const inbox = [];
  const waiting = [];
  ws.on('message', (d) => {
    const text = d.toString();
    inbox.push(text === 'pong' ? { t: 'pong' } : JSON.parse(text));
    for (const check of [...waiting]) check();
  });
  const closed = new Promise((done) => ws.on('close', (code) => done(code)));
  const next = (type) => new Promise((done, fail) => {
    const timer = setTimeout(() => fail(new Error(`tidak ada pesan ${type}: ${JSON.stringify(inbox)}`)), 3000);
    const check = () => {
      const i = inbox.findIndex((m) => m.t === type);
      if (i < 0) return;
      clearTimeout(timer);
      waiting.splice(waiting.indexOf(check), 1);
      done(inbox.splice(i, 1)[0]);
    };
    waiting.push(check);
    check();
  });
  const send = (msg) => ws.send(JSON.stringify({ v: PROTOCOL_VERSION, ...msg }));
  return { ws, next, send, closed, open: new Promise((done, fail) => ws.on('open', done).on('error', fail)) };
}

async function createRoom(body = {}) {
  const res = await fetch(url('/v1/together/create'), { method: 'POST', body: JSON.stringify(body) });
  assert.equal(res.status, 200);
  return res.json();
}

async function join_(code, name, extra = {}) {
  const c = connect(`/v1/together/ws?code=${code}`);
  await c.open;
  c.send({ t: 'hello', name, deviceId: `device-${name}-12345678`, ...extra });
  await c.next('welcome');
  return c;
}

test('health, create, join, ping, direktori, cover', async () => {
  assert.equal((await fetch(url('/v1/together/health'))).status, 200);
  const coverBase64 = Buffer.from('gambar').toString('base64');
  const { code, hostToken } = await createRoom({ title: 'Santai', coverBase64 });
  const host = await join_(code, 'Host', { hostToken });
  const guest = await join_(code, 'Tamu');
  await host.next('members');
  guest.ws.send('ping');
  await guest.next('pong');
  guest.send({ t: 'sync', c0: 1 });
  assert.equal((await guest.next('sync')).c0, 1);
  const { rooms } = await (await fetch(url('/v1/together/rooms'))).json();
  assert.equal(rooms[0].code, code);
  const cover = await fetch(url(`/v1/together/cover?code=${code}`));
  assert.equal(await cover.text(), 'gambar');
  host.send({ t: 'bye' });
  await guest.next('closed');
});

test('kode salah ditolak dan tidak meninggalkan berkas', async () => {
  const c = connect('/v1/together/ws?code=abcdef');
  assert.equal((await c.next('err')).code, 'bad_code');
  assert.equal(await c.closed, 1008);
  await new Promise((done) => setTimeout(done, 100)); // server menerima 'close' sedikit lebih lambat
  assert.equal(existsSync(join(dataDir, 'room', 'abcdef.db')), false);
});

test('kode baru (alias antar-objek)', async () => {
  const { code, hostToken } = await createRoom();
  const host = await join_(code, 'Host', { hostToken });
  host.send({ t: 'newcode' });
  const msg = await host.next('code');
  assert.notEqual(msg.code, code);
  (await join_(msg.code, 'Tamu')).ws.close();
  const old = connect(`/v1/together/ws?code=${code}`);
  assert.equal((await old.next('err')).code, 'bad_code');
  host.send({ t: 'bye' });
  await host.closed;
});

test('chat publik tersambung; room bertahan sesudah restart', async () => {
  const chat = connect('/v1/together/pchat/ws');
  await chat.open;
  chat.send({ t: 'hello', name: 'Pembaca', deviceId: 'device-pembaca-12345678' });
  await chat.next('pwelcome');

  const { code, hostToken } = await createRoom();
  const host = await join_(code, 'Host', { hostToken });
  await app.stop();
  assert.equal(await host.closed, 1012);
  app = await start({ port: 0, dataDir, vars: {} });
  const again = await join_(code, 'Host', { hostToken });
  again.send({ t: 'bye' });
  await again.closed;
});
