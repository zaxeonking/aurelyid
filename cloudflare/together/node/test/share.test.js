// Bagikan tanpa akun: simpan, baca, ubah, cabut, kedaluwarsa, batas laju. Memakai berkas sementara.
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync, existsSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { CODE_RE, TTL_MS, createShareStore } from '../share.js';

const tracks = [{ t: 'Lagu', a: 'Artis', c: 'https://img/x.jpg' }];
const fresh = (opts) => {
  const dir = mkdtempSync(join(tmpdir(), 'share-'));
  return { dir, store: createShareStore(dir, opts), done: () => rmSync(dir, { recursive: true, force: true }) };
};

test('simpan lalu baca', () => {
  const { store, done } = fresh();
  const saved = store.handle('save', { title: ' Favorit ', tracks }, '1.1.1.1');
  assert.equal(saved.ok, true);
  assert.match(saved.code, CODE_RE);
  assert.ok(saved.token.length >= 30);
  assert.deepEqual(store.handle('get', { code: saved.code }, 'x'), { ok: true, title: 'Favorit', tracks });
  done();
});

test('validasi isi dan kode', () => {
  const { store, done } = fresh();
  assert.equal(store.handle('save', { title: '', tracks }, 'a').error, 'invalid_title');
  assert.equal(store.handle('save', { title: 'x'.repeat(61), tracks }, 'a').error, 'invalid_title');
  assert.equal(store.handle('save', { title: 'x', tracks: 'no' }, 'a').error, 'invalid_tracks');
  assert.equal(store.handle('save', { title: 'x', tracks: [] }, 'a').error, 'empty');
  assert.equal(store.handle('save', { title: 'x', tracks: new Array(1001).fill({ t: 'a' }) }, 'a').error, 'too_large');
  assert.equal(store.handle('get', { code: '../etc/passwd' }, 'a').error, 'invalid_code');
  assert.equal(store.handle('get', { code: 'a234567893' }, 'a').error, 'not_found');
  done();
});

test('ubah dan cabut butuh token', () => {
  const { store, done } = fresh();
  const { code, token } = store.handle('save', { title: 'Satu', tracks }, 'a');
  assert.equal(store.handle('update', { code, token: 'salah', title: 'Dua', tracks }, 'a').error, 'forbidden');
  assert.equal(store.handle('update', { code, token, title: 'Dua', tracks }, 'a').ok, true);
  assert.equal(store.handle('get', { code }, 'a').title, 'Dua');
  assert.equal(store.handle('revoke', { code, token: 'salah' }, 'a').error, 'forbidden');
  assert.equal(store.handle('revoke', { code, token }, 'a').ok, true);
  assert.equal(store.handle('get', { code }, 'a').error, 'not_found');
  done();
});

test('kedaluwarsa 30 hari, diperbarui memperpanjang, dibersihkan', () => {
  let t = 1_000_000;
  const { dir, store, done } = fresh({ now: () => t });
  const { code, token } = store.handle('save', { title: 'A', tracks }, 'a');
  t += TTL_MS - 1000;
  assert.equal(store.handle('get', { code }, 'a').ok, true);
  assert.equal(store.handle('update', { code, token, title: 'A', tracks }, 'a').ok, true);
  t += TTL_MS - 1000;
  assert.equal(store.handle('get', { code }, 'a').ok, true);
  t += 2000;
  assert.equal(store.handle('get', { code }, 'a').error, 'not_found');
  assert.equal(store.sweep(), 0); // belum lewat sehari
  t += 86_400_000;
  assert.equal(store.sweep(), 1);
  assert.equal(existsSync(join(dir, 'shares', `${code}.json`)), false);
  done();
});

test('batas laju simpan 20 per jam per IP', () => {
  let t = 0;
  const { store, done } = fresh({ now: () => t });
  for (let i = 0; i < 20; i++) assert.equal(store.handle('save', { title: 'x', tracks }, 'ip').ok, true);
  assert.equal(store.handle('save', { title: 'x', tracks }, 'ip').error, 'rate_limited');
  assert.equal(store.handle('save', { title: 'x', tracks }, 'lain').ok, true);
  t += 3_600_000;
  assert.equal(store.handle('save', { title: 'x', tracks }, 'ip').ok, true);
  done();
});
