import test from 'node:test';
import assert from 'node:assert/strict';
import {
  MAX_QUEUE,
  MAX_MESSAGE_CHARS,
  ROOM_CODE_ALPHABET,
  ROOM_CODE_LENGTH,
  cleanMemberName,
  newRoomCode,
  normalizeRoomCode,
  parseClientMessage,
  cleanRoomTitle,
  parseState,
} from '../src/protocol.js';

const ok = (obj) => parseClientMessage(JSON.stringify(obj));
const tr = (id = 't1') => ({ id, title: 'Lagu', artist: 'A', dur: 200 });

test('kode room dinormalkan seperti klien', () => {
  assert.equal(normalizeRoomCode('ABC-234'), 'abc234');
  assert.equal(normalizeRoomCode(' abc 234 '), 'abc234');
  assert.equal(normalizeRoomCode('abc23'), null);
  assert.equal(normalizeRoomCode('abc2345'), null);
  assert.equal(normalizeRoomCode('abc10o'), null);
  assert.equal(normalizeRoomCode(42), null);
});

test('kode baru: panjang, alfabet, dan merata', () => {
  const rnd = (n) => Uint8Array.from({ length: n }, (_, i) => (i * 37 + 11) % 256);
  const code = newRoomCode(rnd);
  assert.equal(code.length, ROOM_CODE_LENGTH);
  for (const ch of code) assert.ok(ROOM_CODE_ALPHABET.includes(ch));
  assert.equal(normalizeRoomCode(code), code);
  // byte >= 248 (256 - 256 % 31) dibuang, bukan dilipat
  const onlyHigh = [255, 250, 249, 248, 0, 1, 2, 3, 4, 5, 6, 7];
  let calls = 0;
  const feed = () => (calls++ === 0 ? Uint8Array.from(onlyHigh) : Uint8Array.from([8, 9, 10, 11]));
  const c2 = newRoomCode(feed);
  assert.equal(c2.slice(0, 6), [...onlyHigh.slice(4), 8, 9].slice(0, 6).map((b) => ROOM_CODE_ALPHABET[b % 31]).join(''));
});

test('nama dibersihkan', () => {
  assert.equal(cleanMemberName('  Budi   Santoso '), 'Budi Santoso');
  assert.equal(cleanMemberName('A\u0000B'), 'AB');
  assert.equal(cleanMemberName('   '), null);
  assert.equal(cleanMemberName('x'.repeat(100)).length, 24);
  assert.equal(cleanMemberName(5), null);
});

test('hello: valid, versi salah, tanpa deviceId, idToken diteruskan (diverifikasi room.js)', () => {
  const r = ok({ t: 'hello', v: 1, name: ' Dewi ', deviceId: 'd1', hostToken: 'tok', idToken: 'jwt' });
  assert.deepEqual(r, { ok: true, msg: { t: 'hello', name: 'Dewi', deviceId: 'd1', hostToken: 'tok', idToken: 'jwt' } });
  assert.equal(ok({ t: 'hello', v: 2, deviceId: 'd' }).code, 'version');
  assert.equal(ok({ t: 'hello', v: 1 }).code, 'bad_msg');
  assert.equal(ok({ t: 'hello', v: 1, deviceId: 'd', name: '   ' }).msg.name, 'Tamu');
});

test('sync dan bye', () => {
  assert.deepEqual(ok({ t: 'sync', c0: 5 }), { ok: true, msg: { t: 'sync', c0: 5 } });
  assert.equal(ok({ t: 'sync', c0: 'a' }).code, 'bad_msg');
  assert.equal(ok({ t: 'sync', c0: 1.5 }).code, 'bad_msg');
  assert.deepEqual(ok({ t: 'bye' }), { ok: true, msg: { t: 'bye' } });
});

test('pesan rusak atau kebesaran ditolak', () => {
  assert.equal(parseClientMessage('').code, 'bad_msg');
  assert.equal(parseClientMessage('bukan json').code, 'bad_msg');
  assert.equal(parseClientMessage('[1]').code, 'bad_msg');
  assert.equal(ok({ t: 'aneh' }).code, 'bad_msg');
  assert.equal(ok({ x: 1 }).code, 'bad_msg');
  assert.equal(parseClientMessage(JSON.stringify({ t: 'bye', pad: 'x'.repeat(MAX_MESSAGE_CHARS) })).code, 'too_big');
  assert.equal(parseClientMessage(null).code, 'bad_msg');
});

test('state valid tanpa s; negatif dijepit', () => {
  const r = ok({ t: 'state', seq: 3, track: tr(), playing: true, posMs: -10, s: 999, repeat: 'all', shuffle: false });
  assert.equal(r.ok, true);
  assert.equal(r.msg.state.posMs, 0);
  assert.equal('s' in r.msg.state, false); // stempel server tidak diteruskan dari klien
  assert.equal(r.msg.state.repeat, 'all');
  assert.equal(r.msg.state.shuffle, false);
});

test('state: bagian wajib', () => {
  assert.equal(ok({ t: 'state', track: null, playing: true, posMs: 1 }).ok, false); // tanpa seq
  assert.equal(ok({ t: 'state', seq: 1, track: null, posMs: 1 }).ok, false); // tanpa playing
  assert.equal(ok({ t: 'state', seq: 1, track: null, playing: true }).ok, false); // tanpa posMs
  assert.equal(ok({ t: 'state', seq: -1, track: null, playing: true, posMs: 1 }).ok, false);
  assert.equal(ok({ t: 'state', seq: 1, playing: false, posMs: 0 }).ok, true); // track absen = tidak ada lagu
});

test('state: lagu rusak menolak seluruh pesan', () => {
  assert.equal(ok({ t: 'state', seq: 1, track: { id: 'a', title: ' ' }, playing: true, posMs: 1 }).ok, false);
  assert.equal(ok({ t: 'state', seq: 1, track: { title: 'x' }, playing: true, posMs: 1 }).ok, false);
});

test('state: antrean, indeks, dan batas', () => {
  const good = ok({ t: 'state', seq: 1, track: tr('a'), playing: true, posMs: 0, queue: [tr('a'), tr('b')], index: 1 });
  assert.equal(good.ok, true);
  assert.equal(good.msg.state.queue.length, 2);
  assert.equal(good.msg.state.index, 1);
  const badIndex = ok({ t: 'state', seq: 1, track: null, playing: true, posMs: 0, queue: [tr('a')], index: 4 });
  assert.equal(badIndex.ok, false);
  const big = Array.from({ length: MAX_QUEUE + 1 }, (_, i) => ({ id: `i${i}`, title: 'x' }));
  assert.equal(ok({ t: 'state', seq: 1, track: null, playing: false, posMs: 0, queue: big }).ok, false);
});

test('URL tidak aman dibuang dari lagu', () => {
  const r = parseState({ seq: 1, playing: true, posMs: 0, track: { id: 'a', title: 'x', cover: 'http://evil', ext: 'javascript:alert(1)' } });
  assert.equal(r.track.cover, undefined);
  assert.equal(r.track.ext, undefined);
});

test('lagu lokal ditandai dan field asing dibuang', () => {
  const r = parseState({ seq: 1, playing: true, posMs: 0, track: { id: 'a', title: 'x', local: true, url: 'https://x/stream.mp3', audio: 'https://x/a.mp3' } });
  assert.equal(r.track.local, true);
  assert.equal('url' in r.track, false);
  assert.equal('audio' in r.track, false); // tidak pernah meneruskan URL audio
});

test('suggest satu lagu: tanpa tracks/label, seperti sebelumnya', () => {
  const r = ok({ t: 'suggest', sid: 's1', track: tr('a') });
  assert.equal(r.ok, true);
  assert.equal(r.msg.tracks, undefined);
  assert.equal(r.msg.label, undefined);
});

test('suggest playlist: tracks dirapikan (kembar, lokal, rusak dibuang), label dipotong, maks. 25', () => {
  const many = Array.from({ length: 40 }, (_, i) => tr(`t${i}`));
  const r = ok({
    t: 'suggest',
    sid: 's2',
    track: many[0],
    tracks: [...many, many[3], { id: 'x', title: 'Lokal', local: true }, { nope: 1 }],
    label: 'P'.repeat(100),
  });
  assert.equal(r.ok, true);
  assert.equal(r.msg.tracks.length, 25);
  assert.equal(r.msg.tracks[0].id, 't0');
  assert.equal(new Set(r.msg.tracks.map((x) => x.id)).size, 25);
  assert.equal(r.msg.label.length, 60);
});

test('suggest: track pertama lokal tetap ditolak', () => {
  assert.equal(ok({ t: 'suggest', sid: 's3', track: { id: 'l', title: 'L', local: true }, tracks: [tr('a')] }).ok, false);
});

test('ready: tid wajib string tak kosong', () => {
  assert.deepEqual(parseClientMessage('{"t":"ready","tid":"abc"}'), { ok: true, msg: { t: 'ready', tid: 'abc' } });
  assert.equal(parseClientMessage('{"t":"ready"}').ok, false);
  assert.equal(parseClientMessage('{"t":"ready","tid":""}').ok, false);
  assert.equal(parseClientMessage('{"t":"ready","tid":5}').ok, false);
});

test('state: hs hanya angka bulat positif', () => {
  const ok = parseClientMessage('{"t":"state","seq":1,"playing":true,"posMs":10,"hs":12345}');
  assert.equal(ok.msg.state.hs, 12345);
  const bad = parseClientMessage('{"t":"state","seq":1,"playing":true,"posMs":10,"hs":"x"}');
  assert.equal(bad.msg.state.hs, undefined);
});

test('hello: caps dibersihkan (pola, kembar, maks. 8); tanpa caps = bidang tidak ada', () => {
  const hello = (extra) => parseClientMessage(JSON.stringify({ t: 'hello', v: 1, deviceId: 'd1', name: 'A', ...extra }));
  assert.deepEqual(hello({ caps: ['ready', 'hs', 'ready', 'Bad Cap', 5, 'vol'] }).msg.caps, ['ready', 'hs', 'vol']);
  assert.equal(hello({}).msg.caps, undefined);
  assert.equal(hello({ caps: 'ready' }).msg.caps, undefined);
  assert.equal(hello({ caps: [] }).msg.caps, undefined);
  const many = Array.from({ length: 20 }, (_, i) => `c${i}`);
  assert.equal(hello({ caps: many }).msg.caps.length, 8);
});

test('state: vol hanya bilangan bulat 0-100', () => {
  const st = (vol) => parseClientMessage(JSON.stringify({ t: 'state', seq: 1, playing: true, posMs: 10, vol }));
  assert.equal(st(0).msg.state.vol, 0);
  assert.equal(st(100).msg.state.vol, 100);
  assert.equal(st(101).msg.state.vol, undefined);
  assert.equal(st(-1).msg.state.vol, undefined);
  assert.equal(st(50.5).msg.state.vol, undefined);
  assert.equal(st('9').msg.state.vol, undefined);
  assert.equal(st(101).ok, true); // state tetap sah
});

test('settings: nama room dan isPublic diterima; nama dirapikan dan dipotong', () => {
  const ok = parseClientMessage(JSON.stringify({ t: 'settings', title: '  Ruang   malam\n ', isPublic: false }));
  assert.equal(ok.ok, true);
  assert.equal(ok.msg.title, 'Ruang malam');
  assert.equal(ok.msg.isPublic, false);
  assert.equal(cleanRoomTitle('x'.repeat(200)).length, 80);
  assert.equal(cleanRoomTitle('   '), '');
  assert.equal(parseClientMessage(JSON.stringify({ t: 'settings', isPublic: 'ya' })).ok, false);
  assert.equal(parseClientMessage(JSON.stringify({ t: 'settings', title: 5 })).ok, false);
  // nama kosong sah (kembali ke bawaan)
  assert.deepEqual(parseClientMessage(JSON.stringify({ t: 'settings', title: '' })).msg, { t: 'settings', title: '' });
});

test('newcode: pesan tanpa data diterima', () => {
  assert.deepEqual(parseClientMessage(JSON.stringify({ t: 'newcode' })), { ok: true, msg: { t: 'newcode' } });
});

test('settings: guestControl dan guestRequests diterima sebagai boolean', () => {
  const ok = parseClientMessage(JSON.stringify({ t: 'settings', guestControl: true, guestRequests: false }));
  assert.equal(ok.ok, true);
  assert.deepEqual(ok.msg, { t: 'settings', guestControl: true, guestRequests: false });
  assert.equal(parseClientMessage(JSON.stringify({ t: 'settings', guestControl: 'ya' })).ok, false);
  assert.equal(parseClientMessage(JSON.stringify({ t: 'settings', guestRequests: 1 })).ok, false);
});
