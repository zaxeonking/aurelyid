import { test } from 'node:test';
import assert from 'node:assert/strict';
import { LIMITS, RoomLogic } from '../src/room-logic.js';

const L = LIMITS.guest;
const T0 = 1_000_000;

function newRoom(createdAt = T0) {
  let n = 0;
  return new RoomLogic({ hostTokenHash: 'h', createdAt, makeId: () => `m${++n}` });
}
const hello = (deviceId, name = 'Tamu') => ({ t: 'hello', name, deviceId });
const track = (id) => ({ id, title: `Lagu ${id}` });
const st = (seq, extra = {}) => ({ t: 'state', state: { seq, playing: true, posMs: 0, track: track('a'), ...extra } });
const sentTo = (r, connId, t) => r.effects.filter((e) => e.to === connId && e.msg.t === t).map((e) => e.msg);
const bcast = (r, t) => r.effects.filter((e) => 'except' in e && e.msg.t === t);
const closes = (r) => r.effects.filter((e) => e.close !== undefined);

function withHostAndGuest() {
  const room = newRoom();
  room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
  room.handle('c2', hello('d2', 'Tamu2'), T0 + 2);
  return room;
}

test('hello host: welcome berperan host, tanpa state, host tercatat hadir', () => {
  const room = newRoom();
  const r = room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
  const [w] = sentTo(r, 'c1', 'welcome');
  assert.equal(w.role, 'host');
  assert.equal(w.you, 'm1');
  assert.equal(w.state, undefined);
  assert.deepEqual(w.members, [{ id: 'm1', name: 'Host', role: 'host', acct: false }]);
  assert.equal(room.hostEverJoined, true);
  assert.deepEqual(r.touched, ['c1']);
  assert.ok(r.saveRoom);
});

test('hello tanpa token cocok = tamu; anggota lain diberi daftar baru', () => {
  const room = newRoom();
  room.handle('c1', hello('d1'), T0, { hostOk: true });
  const r = room.handle('c2', hello('d2', 'Budi'), T0 + 5);
  assert.equal(sentTo(r, 'c2', 'welcome')[0].role, 'guest');
  const [b] = bcast(r, 'members');
  assert.equal(b.except, 'c2');
  assert.equal(b.msg.members.length, 2);
});

test('hello dua kali pada koneksi sama ditolak tanpa menutup', () => {
  const room = newRoom();
  room.handle('c1', hello('d1'), T0, { hostOk: true });
  const r = room.handle('c1', hello('d1'), T0 + 1, { hostOk: true });
  assert.equal(sentTo(r, 'c1', 'err')[0].code, 'forbidden');
  assert.equal(closes(r).length, 0);
});

test('pesan sebelum hello: forbidden lalu tutup', () => {
  const room = newRoom();
  const r = room.handle('x', st(1), T0);
  assert.equal(sentTo(r, 'x', 'err')[0].code, 'forbidden');
  assert.equal(closes(r)[0].close, 'x');
});

test('room penuh: anggota ke-9 ditolak, perangkat yang sama masuk lagi tetap boleh', () => {
  const room = newRoom();
  for (let i = 0; i < L.maxMembers; i++) room.handle(`c${i}`, hello(`d${i}`), T0 + i, { hostOk: i === 0 });
  const full = room.handle('cx', hello('dx'), T0 + 100);
  assert.equal(sentTo(full, 'cx', 'err')[0].code, 'full');
  assert.equal(closes(full)[0].close, 'cx');
  const again = room.handle('cy', hello('d3'), T0 + 101);
  assert.equal(sentTo(again, 'cy', 'welcome').length, 1);
  assert.equal(sentTo(again, 'cy', 'welcome')[0].you, 'm4'); // id lama dipertahankan
  assert.equal(closes(again)[0].close, 'c3'); // koneksi lama diganti
  assert.equal(room.conns.size, L.maxMembers);
});

test('state dari tamu: forbidden, tidak disiarkan', () => {
  const room = withHostAndGuest();
  const r = room.handle('c2', st(1), T0 + 10);
  assert.equal(sentTo(r, 'c2', 'err')[0].code, 'forbidden');
  assert.equal(bcast(r, 'state').length, 0);
  assert.equal(room.state, null);
});

test('state dari host: disiarkan ke yang lain dengan cap server, dan tidak ke host', () => {
  const room = withHostAndGuest();
  const r = room.handle('c1', st(1, { posMs: 5000 }), T0 + 10);
  const [b] = bcast(r, 'state');
  assert.equal(b.except, 'c1');
  assert.equal(b.msg.s, T0 + 10);
  assert.equal(b.msg.posMs, 5000);
  assert.equal(b.msg.track.id, 'a');
  assert.ok(r.saveRoom); // state pertama disimpan
});

test('seq basi/ganda dibuang', () => {
  const room = withHostAndGuest();
  room.handle('c1', st(5), T0 + 10);
  assert.equal(bcast(room.handle('c1', st(5), T0 + 600), 'state').length, 0);
  assert.equal(bcast(room.handle('c1', st(3), T0 + 1200), 'state').length, 0);
  assert.equal(bcast(room.handle('c1', st(6), T0 + 1800), 'state').length, 1);
});

test('tamu baru mendapat state gabungan: antrean lama dipertahankan bila host tidak mengirim ulang', () => {
  const room = withHostAndGuest();
  const queue = [track('a'), track('b'), track('c')];
  room.handle('c1', st(1, { queue, index: 1, track: track('b'), repeat: 'all', shuffle: false }), T0 + 10);
  room.handle('c1', st(2, { posMs: 20_000, track: track('b') }), T0 + 5_000); // koreksi: tanpa antrean
  const r = room.handle('c3', hello('d3'), T0 + 6_000);
  const w = sentTo(r, 'c3', 'welcome')[0];
  assert.equal(w.state.queue.length, 3);
  assert.equal(w.state.index, 1);
  assert.equal(w.state.repeat, 'all');
  assert.equal(w.state.shuffle, false);
  assert.equal(w.state.posMs, 20_000);
  assert.equal(w.state.s, T0 + 5_000);
});

test('index yang tak cocok dengan antrean baru dibuang dari state gabungan', () => {
  const room = withHostAndGuest();
  room.handle('c1', st(1, { queue: [track('a'), track('b'), track('c')], index: 2 }), T0 + 10);
  room.handle('c1', st(2, { queue: [track('a')] }), T0 + 700);
  assert.equal(room.state.queue.length, 1);
  assert.equal(room.state.index, undefined);
});

test('koreksi rutin tidak ditulis ke SQL; ganti lagu/jeda/geser jauh ditulis', () => {
  const room = withHostAndGuest();
  room.handle('c1', st(1, { posMs: 0 }), T0 + 10);
  const heartbeat = room.handle('c1', st(2, { posMs: 25_000 }), T0 + 25_010);
  assert.equal(heartbeat.saveRoom, false);
  assert.ok(room.handle('c1', st(3, { posMs: 26_000, playing: false }), T0 + 26_010).saveRoom);
  assert.ok(room.handle('c1', st(4, { posMs: 26_000, playing: false, track: track('z') }), T0 + 27_000).saveRoom);
  assert.ok(room.handle('c1', st(5, { posMs: 1_000, playing: false, track: track('z') }), T0 + 28_000).saveRoom); // geser jauh
});

test('sync dibalas dengan jam server', () => {
  const room = withHostAndGuest();
  const r = room.handle('c2', { t: 'sync', c0: 123 }, T0 + 50);
  assert.deepEqual(sentTo(r, 'c2', 'sync'), [{ t: 'sync', c0: 123, s: T0 + 50 }]);
});

test('batas laju: sync berlebihan dibuang, 5 sampel saat masuk lolos', () => {
  const room = withHostAndGuest();
  let ok = 0;
  for (let i = 0; i < 5; i++) ok += sentTo(room.handle('c2', { t: 'sync', c0: i }, T0 + 100 + i * 20), 'c2', 'sync').length;
  assert.equal(ok, 5);
  let more = 0;
  for (let i = 0; i < 20; i++) more += sentTo(room.handle('c2', { t: 'sync', c0: i }, T0 + 300 + i), 'c2', 'sync').length;
  assert.ok(more <= 2, `terlalu banyak sync lolos: ${more}`);
});

test('batas laju state host: 5/dtk', () => {
  const room = withHostAndGuest();
  let passed = 0;
  for (let i = 0; i < 20; i++) passed += bcast(room.handle('c1', st(i + 1), T0 + 1000 + i), 'state').length;
  assert.ok(passed <= 6 && passed >= 5, `lolos ${passed}`);
});

test('host putus: daftar diperbarui, ada tenggat 60 dtk; kembali sebelum itu = room hidup', () => {
  const room = withHostAndGuest();
  const r = room.disconnect('c1', T0 + 10_000);
  assert.equal(bcast(r, 'members')[0].msg.members.length, 1);
  assert.equal(r.nextDeadline, T0 + 10_000 + L.hostGraceMs);
  assert.equal(room.tick(T0 + 40_000).wipe, false);
  const back = room.handle('c9', hello('d1', 'Host'), T0 + 50_000, { hostOk: true });
  assert.equal(sentTo(back, 'c9', 'welcome')[0].role, 'host');
  assert.equal(room.hostLeftAt, null);
  assert.equal(room.tick(T0 + 200_000).wipe, false);
});

test('host tidak kembali dalam 60 dtk: closed host_left ke semua lalu wipe', () => {
  const room = withHostAndGuest();
  room.disconnect('c1', T0 + 10_000);
  const r = room.tick(T0 + 10_000 + L.hostGraceMs);
  assert.ok(r.wipe);
  const c = sentTo(r, 'c2', 'closed');
  assert.equal(c[0].reason, 'host_left');
  assert.equal(closes(r)[0].close, 'c2');
  assert.equal(room.closed, true);
  assert.equal(r.nextDeadline, null);
});

test('host mengirim bye: room ditutup seketika', () => {
  const room = withHostAndGuest();
  const r = room.handle('c1', { t: 'bye' }, T0 + 20);
  assert.ok(r.wipe);
  assert.equal(sentTo(r, 'c2', 'closed')[0].reason, 'host_left');
});

test('tamu bye: hanya dia keluar, host tetap', () => {
  const room = withHostAndGuest();
  const r = room.handle('c2', { t: 'bye' }, T0 + 20);
  assert.equal(r.wipe, false);
  assert.equal(room.conns.size, 1);
  assert.equal(bcast(r, 'members')[0].msg.members.length, 1);
});

test('host tak pernah datang: room kedaluwarsa setelah 10 menit', () => {
  const room = newRoom();
  assert.equal(room.nextDeadline(), T0 + L.firstHostMs);
  assert.equal(room.tick(T0 + L.firstHostMs - 1).wipe, false);
  assert.ok(room.tick(T0 + L.firstHostMs).wipe);
});

test('umur maksimum 12 jam walau host masih ada', () => {
  const room = withHostAndGuest();
  assert.equal(room.nextDeadline(), T0 + L.maxAgeMs);
  const r = room.tick(T0 + L.maxAgeMs);
  assert.ok(r.wipe);
  assert.equal(sentTo(r, 'c1', 'closed')[0].reason, 'expired');
  assert.equal(sentTo(r, 'c2', 'closed')[0].reason, 'expired');
});

test('dua host mengaku: yang bertoken cocok menang, host lama dicopot', () => {
  const room = withHostAndGuest();
  const r = room.handle('c5', hello('d5', 'HostBaru'), T0 + 30, { hostOk: true });
  assert.equal(closes(r)[0].close, 'c1');
  assert.deepEqual([...room.conns.values()].filter((m) => m.role === 'host').map((m) => m.connId), ['c5']);
});

test('perangkat host sama tapi tanpa token: jadi tamu, host dianggap hilang', () => {
  const room = withHostAndGuest();
  room.handle('c7', hello('d1'), T0 + 30); // tanpa hostOk
  assert.equal(room.conns.get('c7').role, 'guest');
  assert.equal(room.hostLeftAt, T0 + 30);
});

test('room tertutup menolak koneksi baru', () => {
  const room = withHostAndGuest();
  room.handle('c1', { t: 'bye' }, T0 + 20);
  const r = room.handle('c8', hello('d8'), T0 + 30);
  assert.equal(sentTo(r, 'c8', 'err')[0].code, 'bad_code');
});

test('snapshot + restore: state, seq, dan kehadiran host pulih; anggota dari lampiran', () => {
  const room = withHostAndGuest();
  room.handle('c1', st(7, { queue: [track('a'), track('b')], index: 0 }), T0 + 10);
  room.disconnect('c1', T0 + 20_000);
  const snap = JSON.parse(JSON.stringify(room.snapshot()));
  const members = [room.attachmentOf('c2')];
  const back = RoomLogic.restore(snap, members, { makeId: () => 'zz', now: T0 + 30_000 });
  assert.equal(back.lastSeq, 7);
  assert.equal(back.hostLeftAt, T0 + 20_000);
  assert.equal(back.state.queue.length, 2);
  assert.ok(back.isJoined('c2'));
  assert.equal(bcast(back.handle('c2', st(7), T0 + 30_100), 'state').length, 0); // c2 tamu: forbidden
  const g = back.handle('c4', hello('d4'), T0 + 31_000);
  assert.equal(sentTo(g, 'c4', 'welcome')[0].state.seq, 7);
});

test('attachmentOf: bentuk lampiran', () => {
  const room = withHostAndGuest();
  assert.deepEqual(room.attachmentOf('c2'), { connId: 'c2', joined: true, pending: false, id: 'm2', deviceId: 'd2', name: 'Tamu2', role: 'guest', joinedAt: T0 + 2 });
  assert.equal(room.attachmentOf('nope'), null);
});

test('saran playlist: host menerima track + tracks + label dalam satu pesan', () => {
  const room = withHostAndGuest();
  const msg = { t: 'suggest', sid: 's1', track: track('a'), tracks: [track('a'), track('b')], label: 'Santai' };
  const r = room.handle('c2', msg, T0 + 10);
  const [s] = sentTo(r, 'c1', 'suggestion');
  assert.equal(s.track.id, 'a');
  assert.equal(s.tracks.length, 2);
  assert.equal(s.label, 'Santai');
});

test('ready dari tamu diteruskan HANYA ke host (mulai bareng)', () => {
  const room = withHostAndGuest();
  const r = room.handle('c2', { t: 'ready', tid: 'a' }, T0 + 10);
  const [msg] = sentTo(r, 'c1', 'ready');
  assert.deepEqual(msg, { t: 'ready', tid: 'a', from: 'm2' });
  assert.equal(sentTo(r, 'c2', 'ready').length, 0);
  assert.equal(bcast(r, 'ready').length, 0);
});

test('ready dari host diabaikan (bukan tamu), tidak diteruskan ke siapa pun', () => {
  const room = withHostAndGuest();
  const r = room.handle('c1', { t: 'ready', tid: 'a' }, T0 + 10);
  assert.equal(r.effects.filter((e) => e.msg?.t === 'ready').length, 0);
});

test('hs (jam server menurut host) ikut disiarkan dan masuk state gabungan', () => {
  const room = withHostAndGuest();
  const r = room.handle('c1', st(1, { hs: T0 + 5 }), T0 + 20);
  const [b] = bcast(r, 'state');
  assert.equal(b.msg.hs, T0 + 5);
  assert.equal(b.msg.s, T0 + 20);
  assert.equal(room.state.hs, T0 + 5);
});

test('caps anggota ikut di daftar anggota; welcome memuat caps server', () => {
  const room = newRoom();
  const r1 = room.handle('c1', { ...hello('d1', 'Host'), caps: ['ready', 'hs'] }, T0 + 1, { hostOk: true });
  const [w] = sentTo(r1, 'c1', 'welcome');
  assert.deepEqual(w.caps, ['ready', 'hs', 'vol', 'restart']);
  assert.deepEqual(w.members.find((m) => m.id === w.you).caps, ['ready', 'hs']);
  const r2 = room.handle('c2', hello('d2', 'Lama'), T0 + 2); // klien lama: tanpa caps
  const [w2] = sentTo(r2, 'c2', 'welcome');
  assert.equal(w2.members.find((m) => m.id === w2.you).caps, undefined);
  assert.deepEqual(room.attachmentOf('c1').caps, ['ready', 'hs']);
  assert.equal(room.attachmentOf('c2').caps, undefined);
});

test('caps bertahan lewat pemulihan dari hibernasi (lampiran soket)', () => {
  const room = newRoom();
  room.handle('c1', { ...hello('d1', 'Host'), caps: ['ready'] }, T0 + 1, { hostOk: true });
  const back = RoomLogic.restore(room.snapshot(), [{ ...room.attachmentOf('c1') }], { makeId: () => 'x', now: T0 + 5 });
  assert.deepEqual(back.attachmentOf('c1').caps, ['ready']);
});

test('vol host ikut disiarkan dan masuk state gabungan; state tanpa vol menghapusnya', () => {
  const room = withHostAndGuest();
  const r = room.handle('c1', st(1, { vol: 40 }), T0 + 20);
  assert.equal(bcast(r, 'state')[0].msg.vol, 40);
  assert.equal(room.state.vol, 40);
  room.handle('c1', st(2), T0 + 30);
  assert.equal(room.state.vol, undefined);
});

test('direktori publik memakai cover lagu yang sedang diputar sebagai cover room', () => {
  const room = newRoom();
  room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
  const state = st(1);
  state.state.track.cover = 'https://img.example/cover.jpg';
  room.handle('c1', state, T0 + 2);
  assert.equal(room.publicSummary('abc234').cover, 'https://img.example/cover.jpg');
});

test('direktori publik memuat nowPlaying (judul · artis) dari lagu host, dan tidak ada tanpa lagu', () => {
  const room = newRoom();
  room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
  assert.equal('nowPlaying' in room.publicSummary('abc234'), false);
  const state = st(1);
  state.state.track.title = 'Every Breath You Take';
  state.state.track.artist = 'The Police';
  room.handle('c1', state, T0 + 2);
  assert.equal(room.publicSummary('abc234').nowPlaying, 'Every Breath You Take · The Police');
  const next = st(2);
  next.state.track.id = 'lain';
  next.state.track.title = 'Roxanne';
  delete next.state.track.artist;
  room.handle('c1', next, T0 + 3);
  assert.equal(room.publicSummary('abc234').nowPlaying, 'Roxanne');
});

test('direktori publik hanya menampilkan host aktif dan metadata aman', () => {
  const room = newRoom();
  assert.equal(room.publicSummary('abc234'), null);
  room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
  room.handle('c2', hello('d2', 'Pendengar'), T0 + 2);
  const summary = room.publicSummary('abc234');
  assert.deepEqual(summary, {
    code: 'abc234',
    title: 'Dengar bersama',
    host: 'Host',
    listeners: 2,
    updatedAt: summary.updatedAt,
  });
  assert.equal('hostTokenHash' in summary, false);
  room.disconnect('c1', T0 + 3);
  assert.equal(room.publicSummary('abc234'), null);
});


test('room privat tidak menghasilkan ringkasan direktori publik dan status privasi bertahan di snapshot', () => {
  const r = new RoomLogic({ hostTokenHash: 'hash', createdAt: 1, makeId: () => 'id', isPublic: false });
  r.conns.set('host-conn', { connId: 'host-conn', role: 'host', name: 'Host', pending: false });
  assert.equal(r.publicSummary('ABC234'), null);
  assert.equal(r.snapshot().isPublic, false);
  const restored = RoomLogic.restore(r.snapshot(), [], { makeId: () => 'new' });
  assert.equal(restored.isPublic, false);
  assert.equal(restored.publicSummary('ABC234'), null);
});

test('identitas room mengalahkan judul lagu dan bertahan saat snapshot dipulihkan', () => {
  let n = 0;
  const room = new RoomLogic({ hostTokenHash: 'h', createdAt: T0, makeId: () => `m${++n}`, roomTitle: 'Ruang malam', roomDescription: 'Dengar santai', isPublic: true });
  room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
  room.handle('c1', st(1, { track: { id: 'a', title: 'Judul lagu', cover: 'https://music.example/cover.jpg' } }), T0 + 2);
  const summary = room.publicSummary('abc234');
  assert.equal(summary.title, 'Ruang malam');
  assert.equal(summary.description, 'Dengar santai');
  const restored = RoomLogic.restore(room.snapshot(), [room.attachmentOf('c1')], { makeId: () => 'restored' });
  assert.equal(restored.publicSummary('abc234').title, 'Ruang malam');
  assert.equal(restored.publicSummary('abc234').description, 'Dengar santai');
});

test('cover khusus room (bila ada) ikut snapshot dan menang atas cover lagu', () => {
  const room = new RoomLogic({ hostTokenHash: 'h', createdAt: T0, makeId: () => 'm1', isPublic: true, roomTitle: 'Ruang', roomCoverUrl: 'https://worker.example/v1/together/cover?code=abc234' });
  room.handle('host', hello('d-host', 'Host'), T0 + 1, { hostOk: true });
  const restored = RoomLogic.restore(room.snapshot(), [], { makeId: () => 'm2' });
  restored.conns.set('host', room.conns.get('host'));
  const summary = restored.publicSummary('abc234');
  assert.equal(summary.title, 'Ruang');
  assert.equal(summary.cover, 'https://worker.example/v1/together/cover?code=abc234');
});

const acct = (uid, extra = {}) => ({ auth: { uid }, ...extra });

function roomWithAccounts() {
  const room = newRoom();
  room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true, ...acct('uh') });
  room.handle('c2', hello('d2', 'Tamu2'), T0 + 2, acct('u2'));
  room.handle('c3', hello('d3', 'Tamu3'), T0 + 3); // tamu tanpa akun
  return room;
}

test('chat: welcome menyatakan chat hidup; akun menulis, semua anggota menerima siaran', () => {
  const room = roomWithAccounts();
  const r = room.handle('c2', { t: 'chat', text: 'halo semua' }, T0 + 30);
  const [line] = bcast(r, 'chat');
  assert.equal(line.except, null);
  assert.equal(line.msg.text, 'halo semua');
  assert.equal(line.msg.from, 'm2');
  assert.equal(line.msg.name, 'Tamu2');
  assert.equal(line.msg.n, 1);
  assert.equal(sentTo(r, 'c2', 'err').length, 0);
});

test('chat: tamu tanpa akun ditolak need_account (tidak fatal) dan tidak disiarkan', () => {
  const room = roomWithAccounts();
  const r = room.handle('c3', { t: 'chat', text: 'halo' }, T0 + 30);
  assert.equal(sentTo(r, 'c3', 'err')[0].code, 'need_account');
  assert.equal(bcast(r, 'chat').length, 0);
});

test('chat: anggota baru menerima riwayat 20 pesan terakhir saja', () => {
  const room = roomWithAccounts();
  for (let i = 1; i <= 25; i++) room.handle('c2', { t: 'chat', text: `p${i}` }, T0 + 1000 + i * 3000);
  const w = sentTo({ effects: room.handle('c4', hello('d4', 'Baru'), T0 + 200_000).effects }, 'c4', 'welcome')[0];
  assert.equal(w.chat, true);
  assert.equal(w.chatLog.length, 20);
  assert.equal(w.chatLog[0].text, 'p6');
  assert.equal(w.chatLog[19].text, 'p25');
  assert.equal(w.chatLog[0].t, undefined);
});

test('chat: dibisukan host = muted; kelebihan laju = rate; teks kosong diabaikan', () => {
  const room = roomWithAccounts();
  room.handle('c1', { t: 'mute', id: 'm2', muted: true }, T0 + 10);
  assert.equal(sentTo(room.handle('c2', { t: 'chat', text: 'x' }, T0 + 20), 'c2', 'err')[0].code, 'muted');
  room.handle('c1', { t: 'mute', id: 'm2', muted: false }, T0 + 30);
  const burst = LIMITS.account.chat.burst;
  let rate = 0;
  for (let i = 0; i < burst + 3; i++) {
    if (sentTo(room.handle('c2', { t: 'chat', text: `s${i}` }, T0 + 40), 'c2', 'err')[0]?.code === 'rate') rate++;
  }
  assert.equal(rate, 3);
  const empty = room.handle('c1', { t: 'chat', text: '' }, T0 + 50);
  assert.equal(bcast(empty, 'chat').length, 0);
});

test('chat: host mematikan = pesan ditolak chat_off dan riwayat dibuang; menyalakan lagi bekerja', () => {
  const room = roomWithAccounts();
  room.handle('c2', { t: 'chat', text: 'lama' }, T0 + 10);
  const off = room.handle('c1', { t: 'settings', chat: false }, T0 + 20);
  assert.equal(bcast(off, 'settings')[0].msg.chat, false);
  assert.equal(sentTo(room.handle('c2', { t: 'chat', text: 'x' }, T0 + 30), 'c2', 'err')[0].code, 'chat_off');
  room.handle('c1', { t: 'settings', chat: true }, T0 + 40);
  const w = sentTo({ effects: room.handle('c5', hello('d5', 'Lain'), T0 + 50).effects }, 'c5', 'welcome')[0];
  assert.equal(w.chat, true);
  assert.equal(w.chatLog, undefined); // riwayat lama sudah dibuang
});

test('chat: tamu (bukan host) tidak bisa mengubah pengaturan chat; snapshot membawa status chat', () => {
  const room = roomWithAccounts();
  room.handle('c2', { t: 'settings', chat: false }, T0 + 10);
  assert.equal(room.chat, true);
  assert.equal(room.snapshot().chat, true);
  const restored = RoomLogic.restore(room.snapshot(), [], { makeId: () => 'restored' });
  assert.equal(restored.chat, true);
  const old = RoomLogic.restore({ ...room.snapshot(), chat: false }, [], { makeId: () => 'x' });
  assert.equal(old.chat, false);
});

test('kontrol tamu: ditolak bila room tidak mengizinkan, diteruskan ke host bila diizinkan', () => {
  const mk = (guestControl) => {
    let n = 0;
    const room = new RoomLogic({ hostTokenHash: 'h', createdAt: T0, makeId: () => `m${++n}`, guestControl });
    room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
    room.handle('c2', hello('d2', 'Tamu'), T0 + 2);
    return room;
  };
  const off = mk(false);
  const rOff = off.handle('c2', { t: 'ctl', act: 'next' }, T0 + 3);
  assert.equal(rOff.effects.some((e) => e.to === 'c1' && e.msg.t === 'ctl'), false);
  assert.equal(rOff.effects.some((e) => e.to === 'c2' && e.msg.t === 'err'), true);
  const on = mk(true);
  const rOn = on.handle('c2', { t: 'ctl', act: 'seek', pos: 1234 }, T0 + 3);
  const fwd = rOn.effects.find((e) => e.to === 'c1' && e.msg.t === 'ctl');
  assert.equal(fwd.msg.act, 'seek');
  assert.equal(fwd.msg.pos, 1234);
  // host tidak boleh memakai ctl
  const rHost = on.handle('c1', { t: 'ctl', act: 'next' }, T0 + 4);
  assert.equal(rHost.effects.some((e) => e.msg.t === 'ctl'), false);
});

test('request lagu dimatikan: saran tamu ditolak tanpa sampai ke host; welcome memuat kedua setelan', () => {
  let n = 0;
  const room = new RoomLogic({ hostTokenHash: 'h', createdAt: T0, makeId: () => `m${++n}`, guestRequests: false, guestControl: true });
  const rh = room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
  const welcome = rh.effects.find((e) => e.msg.t === 'welcome').msg;
  assert.equal(welcome.guestControl, true);
  assert.equal(welcome.guestRequests, false);
  room.handle('c2', hello('d2', 'Tamu'), T0 + 2);
  const r = room.handle('c2', { t: 'suggest', sid: 's1', track: { id: 'a', title: 'x' } }, T0 + 3);
  assert.equal(r.effects.some((e) => e.msg.t === 'suggestion'), false);
  assert.equal(r.effects.find((e) => e.to === 'c2').msg.accept, false);
  const restored = RoomLogic.restore(room.snapshot(), [], { makeId: () => 'x' });
  assert.equal(restored.guestControl, true);
  assert.equal(restored.guestRequests, false);
});

test('host mengganti nama room dan tampil di Active rooms setelah room dibuat; semua anggota diberi tahu', () => {
  const room = withHostAndGuest();
  assert.equal(room.publicSummary('abc234').listeners, 2);
  const r = room.handle('c1', { t: 'settings', title: 'Ruang baru', isPublic: false }, T0 + 3);
  const [b] = bcast(r, 'settings');
  assert.equal(b.msg.title, 'Ruang baru');
  assert.equal(b.msg.isPublic, false);
  assert.ok(r.saveRoom);
  // disembunyikan = tidak ada ringkasan direktori
  assert.equal(room.publicSummary('abc234'), null);
  // ditampilkan lagi: judul direktori memakai nama room
  room.handle('c1', { t: 'settings', isPublic: true }, T0 + 4);
  assert.equal(room.publicSummary('abc234').title, 'Ruang baru');
  // nama kosong = kembali ke bawaan (judul lagu / "Dengar bersama")
  room.handle('c1', { t: 'settings', title: '' }, T0 + 5);
  assert.equal(room.publicSummary('abc234').title, 'Dengar bersama');
  // bertahan setelah pemulihan
  room.handle('c1', { t: 'settings', title: 'Tetap' }, T0 + 6);
  const restored = RoomLogic.restore(room.snapshot(), [], { makeId: () => 'x' });
  assert.equal(restored.roomTitle, 'Tetap');
});

test('tamu tidak boleh mengganti nama room atau menyembunyikannya', () => {
  const room = withHostAndGuest();
  const r = room.handle('c2', { t: 'settings', title: 'Curang', isPublic: false }, T0 + 3);
  assert.equal(sentTo(r, 'c2', 'err')[0].code, 'forbidden');
  assert.equal(room.roomTitle, '');
  assert.equal(room.isPublic, true);
});

test('welcome memuat nama room dan status publik', () => {
  let n = 0;
  const room = new RoomLogic({ hostTokenHash: 'h', createdAt: T0, makeId: () => `m${++n}`, roomTitle: 'Malam', isPublic: false });
  const r = room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true });
  const w = sentTo(r, 'c1', 'welcome')[0];
  assert.equal(w.title, 'Malam');
  assert.equal(w.isPublic, false);
});

test('kode baru: hanya host, ada jeda, dan semua anggota menerima kode baru', () => {
  const room = withHostAndGuest();
  const guest = room.checkNewCode('c2', T0 + 10_000);
  assert.equal(guest.ok, false);
  assert.equal(sentTo(guest.res, 'c2', 'err')[0].code, 'forbidden');
  const host = room.checkNewCode('c1', T0 + 10_000);
  assert.equal(host.ok, true);
  const applied = room.applyNewCode('xyz789', T0 + 10_000);
  const [b] = bcast(applied, 'code');
  assert.equal(b.msg.code, 'xyz789');
  assert.ok(applied.saveRoom);
  // terlalu cepat setelah pergantian: dibuang diam-diam
  const again = room.checkNewCode('c1', T0 + 11_000);
  assert.equal(again.ok, false);
  assert.equal(again.res.effects.length, 0);
  // setelah jeda boleh lagi
  assert.equal(room.checkNewCode('c1', T0 + 16_000).ok, true);
});

test('host mengubah izin tamu (kontrol musik, request lagu) setelah room dibuat; berlaku seketika dan bertahan', () => {
  const room = withHostAndGuest();
  // bawaan: tamu tidak boleh mengontrol, boleh request
  assert.equal(sentTo(room.handle('c2', { t: 'ctl', act: 'pause' }, T0 + 3), 'c2', 'err')[0].code, 'forbidden');
  const on = room.handle('c1', { t: 'settings', guestControl: true, guestRequests: false }, T0 + 4);
  const [b] = bcast(on, 'settings');
  assert.equal(b.msg.guestControl, true);
  assert.equal(b.msg.guestRequests, false);
  assert.ok(on.saveRoom);
  // kontrol kini diteruskan ke host; request ditolak
  assert.equal(sentTo(room.handle('c2', { t: 'ctl', act: 'pause' }, T0 + 5), 'c1', 'ctl').length, 1);
  assert.equal(sentTo(room.handle('c2', { t: 'suggest', sid: 's1', track: { id: 'a', title: 'x' } }, T0 + 6), 'c2', 'suggest_result')[0].accept, false);
  const restored = RoomLogic.restore(room.snapshot(), [], { makeId: () => 'x' });
  assert.equal(restored.guestControl, true);
  assert.equal(restored.guestRequests, false);
  // dimatikan lagi
  room.handle('c1', { t: 'settings', guestControl: false }, T0 + 7);
  assert.equal(sentTo(room.handle('c2', { t: 'ctl', act: 'pause' }, T0 + 8), 'c2', 'err')[0].code, 'forbidden');
});

test('tamu tidak boleh mengubah izin tamu', () => {
  const room = withHostAndGuest();
  const r = room.handle('c2', { t: 'settings', guestControl: true }, T0 + 3);
  assert.equal(sentTo(r, 'c2', 'err')[0].code, 'forbidden');
});

// ---- push pesan chat (chatpush.js): keputusan siapa yang dituju ada di logika ----

import { CHAT_PUSH } from '../src/room-logic.js';

function roomForPush() {
  const room = newRoom();
  room.handle('c1', hello('d1', 'Host'), T0 + 1, { hostOk: true, ...acct('uh') });
  room.handle('c2', hello('d2', 'Tamu2'), T0 + 2, acct('u2'));
  room.handle('c3', hello('d3', 'Tamu3'), T0 + 3); // tamu tanpa akun: tidak punya token
  room.handle('c4', hello('d4', 'Tamu4'), T0 + 4, acct('u4'));
  return room;
}

test('chat push: dituju anggota berakun lain; pengirim dan tamu tanpa akun tidak', () => {
  const room = roomForPush();
  const r = room.handle('c2', { t: 'chat', text: 'halo' }, T0 + 30);
  assert.equal(r.pushes.length, 1);
  assert.deepEqual([...r.pushes[0].uids].sort(), ['u4', 'uh']);
  assert.equal(r.pushes[0].fromName, 'Tamu2');
  assert.equal(r.pushes[0].text, 'halo');
});

test('chat push: cooldown per penerima, lalu boleh lagi setelah lewat', () => {
  const room = roomForPush();
  assert.equal(room.handle('c2', { t: 'chat', text: 'a' }, T0 + 30).pushes.length, 1);
  assert.equal(room.handle('c2', { t: 'chat', text: 'b' }, T0 + 3_000).pushes.length, 0);
  // penerima lain yang belum kena cooldown tetap dituju: c1 membalas, u2 belum pernah di-push
  const reply = room.handle('c1', { t: 'chat', text: 'c' }, T0 + 6_000);
  assert.deepEqual(reply.pushes[0].uids, ['u2']);
  assert.equal(room.handle('c2', { t: 'chat', text: 'd' }, T0 + 30 + CHAT_PUSH.cooldownMs + 1).pushes.length, 1);
});

test('chat push: dibisukan / chat mati / tamu = tidak ada push', () => {
  const room = roomForPush();
  room.handle('c1', { t: 'mute', id: 'm2', muted: true }, T0 + 10);
  assert.equal(room.handle('c2', { t: 'chat', text: 'x' }, T0 + 20).pushes.length, 0);
  assert.equal(room.handle('c3', { t: 'chat', text: 'x' }, T0 + 20).pushes.length, 0);
  room.handle('c1', { t: 'settings', chat: false }, T0 + 30);
  assert.equal(room.handle('c4', { t: 'chat', text: 'x' }, T0 + 40).pushes.length, 0);
});

test('chat push: anggaran per jam menghentikan push, jendela baru memulihkannya', () => {
  const room = roomForPush();
  room.chatPushWin = { start: T0, count: CHAT_PUSH.perHour };
  assert.equal(room.handle('c2', { t: 'chat', text: 'x' }, T0 + 30).pushes.length, 0);
  assert.equal(room.handle('c2', { t: 'chat', text: 'y' }, T0 + CHAT_PUSH.windowMs + 5_000).pushes.length, 1);
});

test('chat push: penerima per pesan dibatasi maxUids', () => {
  const room = newRoom();
  room.handle('c0', hello('d0', 'Host'), T0 + 1, { hostOk: true, ...acct('uh') });
  for (let i = 1; i <= 11; i++) room.handle(`c${i}`, hello(`d${i}`, `T${i}`), T0 + 1 + i, acct(`u${i}`));
  const r = room.handle('c1', { t: 'chat', text: 'ramai' }, T0 + 100);
  assert.ok(r.pushes[0].uids.length <= CHAT_PUSH.maxUids);
});

// ---- chat room: tautan, balasan (docs/catatan/CATATAN-chat-tautan-balasan-publik-v2.md) ----

import { CHAT_INDEX } from '../src/room-logic.js';
import { parseClientMessage } from '../src/protocol.js';

/** Pesan klien lewat validasi protokol (seperti di room.js), lalu ke logika. */
const wire = (room, connId, raw, now) => {
  const p = parseClientMessage(JSON.stringify(raw));
  assert.ok(p.ok, `pesan ditolak protokol: ${JSON.stringify(raw)}`);
  return room.handle(connId, p.msg, now);
};

test('chat: setiap pesan punya mid unik buatan server', () => {
  const room = roomWithAccounts();
  const a = bcast(room.handle('c2', { t: 'chat', text: 'satu' }, T0 + 30), 'chat')[0].msg;
  const b = bcast(room.handle('c1', { t: 'chat', text: 'dua' }, T0 + 40), 'chat')[0].msg;
  assert.ok(typeof a.mid === 'string' && a.mid.length > 0 && a.mid.length <= 40);
  assert.notEqual(a.mid, b.mid);
});

test('chat tautan: tautan saja (tanpa teks) disiarkan dengan lampiran; jenis ditentukan server', () => {
  const room = roomWithAccounts();
  const r1 = wire(room, 'c2', { t: 'chat', text: '', link: 'https://youtu.be/abc?t=5' }, T0 + 30);
  const m1 = bcast(r1, 'chat')[0].msg;
  assert.equal(m1.text, '');
  assert.deepEqual(m1.att, { k: 'link', url: 'https://youtu.be/abc?t=5' });
  const r2 = wire(room, 'c2', { t: 'chat', text: 'lihat', link: 'https://x.test/a/b.PNG' }, T0 + 10_000);
  assert.deepEqual(bcast(r2, 'chat')[0].msg.att, { k: 'image', url: 'https://x.test/a/b.PNG' });
});

test('chat tautan: bukan https / ada userinfo / spasi ditolak protokol (tidak sampai ke logika)', () => {
  for (const link of ['http://x.test/a', 'javascript:alert(1)', 'https://bank.com@jahat.com/x', 'https://x.test/a b', 'ftp://x.test']) {
    assert.equal(parseClientMessage(JSON.stringify({ t: 'chat', text: 'x', link })).ok, false, link);
  }
});

test('chat balasan: kutipan disalin server dari pesan asli, bukan dari klien', () => {
  const room = roomWithAccounts();
  const orig = bcast(room.handle('c2', { t: 'chat', text: 'lagu apa ini?' }, T0 + 30), 'chat')[0].msg;
  const r = wire(room, 'c1', { t: 'chat', text: 'Lofi mantap', reply: orig.mid }, T0 + 5_000);
  const line = bcast(r, 'chat')[0].msg;
  assert.deepEqual(line.re, { mid: orig.mid, name: 'Tamu2', text: 'lagu apa ini?' });
  assert.equal(line.text, 'Lofi mantap');
});

test('chat balasan: kutipan dipotong MAX_QUOTE; pesan asli bertautan membawa jenis (k)', () => {
  const room = roomWithAccounts();
  const long = room.handle('c2', { t: 'chat', text: 'x'.repeat(300) }, T0 + 30);
  const longMid = bcast(long, 'chat')[0].msg.mid;
  const rq = bcast(room.handle('c1', { t: 'chat', text: 'oke', reply: longMid }, T0 + 5_000), 'chat')[0].msg.re;
  assert.equal([...rq.text].length <= 80, true);
  const link = bcast(wire(room, 'c2', { t: 'chat', link: 'https://x.test/p.jpg' }, T0 + 20_000), 'chat')[0].msg;
  const rl = bcast(room.handle('c1', { t: 'chat', text: 'bagus', reply: link.mid }, T0 + 25_000), 'chat')[0].msg.re;
  assert.equal(rl.k, 'image');
  assert.equal(rl.text, '');
});

test('chat balasan: mid tidak dikenal = pesan tetap terkirim tanpa kutipan', () => {
  const room = roomWithAccounts();
  const r = room.handle('c2', { t: 'chat', text: 'halo', reply: 'tidak-ada' }, T0 + 30);
  const line = bcast(r, 'chat')[0].msg;
  assert.equal(line.text, 'halo');
  assert.equal(line.re, undefined);
});

test('chat balasan: pesan lama di luar 20 terakhir tetap bisa dikutip (indeks CHAT_INDEX), welcome tetap 20', () => {
  const room = roomWithAccounts();
  const first = bcast(room.handle('c2', { t: 'chat', text: 'paling awal' }, T0 + 1000), 'chat')[0].msg;
  for (let i = 1; i <= 30; i++) room.handle('c2', { t: 'chat', text: `p${i}` }, T0 + 1000 + i * 3000);
  const r = room.handle('c1', { t: 'chat', text: 'kembali ke awal', reply: first.mid }, T0 + 200_000);
  assert.equal(bcast(r, 'chat')[0].msg.re.text, 'paling awal');
  const w = sentTo(room.handle('c9', hello('d9', 'Baru'), T0 + 210_000), 'c9', 'welcome')[0];
  assert.equal(w.chatLog.length, 20);
  assert.ok(CHAT_INDEX >= 100);
});

test('chat balasan: riwayat di welcome membawa mid, lampiran, dan kutipan', () => {
  const room = roomWithAccounts();
  const orig = bcast(room.handle('c2', { t: 'chat', text: 'asli' }, T0 + 30), 'chat')[0].msg;
  wire(room, 'c1', { t: 'chat', text: 'balas', link: 'https://x.test/l', reply: orig.mid }, T0 + 5_000);
  const w = sentTo(room.handle('c9', hello('d9', 'Baru'), T0 + 6_000), 'c9', 'welcome')[0];
  assert.equal(w.chatLog.length, 2);
  assert.equal(w.chatLog[0].mid, orig.mid);
  assert.equal(w.chatLog[1].re.mid, orig.mid);
  assert.equal(w.chatLog[1].att.k, 'link');
});

test('chat balasan: chat dimatikan lalu dinyalakan = mid lama tidak lagi ada (tidak salah kutip)', () => {
  const room = roomWithAccounts();
  const orig = bcast(room.handle('c2', { t: 'chat', text: 'lama' }, T0 + 30), 'chat')[0].msg;
  room.handle('c1', { t: 'settings', chat: false }, T0 + 40);
  room.handle('c1', { t: 'settings', chat: true }, T0 + 50);
  room.handle('c2', { t: 'chat', text: 'baru' }, T0 + 60);
  const r = room.handle('c1', { t: 'chat', text: 'x', reply: orig.mid }, T0 + 5_000);
  assert.equal(bcast(r, 'chat')[0].msg.re, undefined);
});

test('chat push: pratinjau pesan tautan-saja = penanda + domain, bukan alamat lengkap', () => {
  const room = roomForPush();
  const link = room.handle('c2', parseClientMessage(JSON.stringify({ t: 'chat', link: 'https://www.youtube.com/watch?v=SECRET' })).msg, T0 + 30);
  assert.equal(link.pushes[0].text, '\u{1F517} youtube.com');
  const img = room.handle('c1', parseClientMessage(JSON.stringify({ t: 'chat', link: 'https://x.test/f.png' })).msg, T0 + 6_000);
  assert.equal(img.pushes[0].text, '\u{1F5BC}\uFE0F x.test');
});

test('chat push: balasan ke pesan seseorang menembus cooldown-nya, orang lain tetap terkena cooldown', () => {
  const room = roomForPush();
  const first = bcast(room.handle('c2', { t: 'chat', text: 'tanya' }, T0 + 30), 'chat')[0].msg; // u4 & uh di-push, cooldown dimulai
  room.handle('c1', { t: 'chat', text: 'jawab', reply: first.mid }, T0 + 1_000); // u2 di-push (cooldown u2 mulai); u4 masih cooldown
  const again = room.handle('c4', { t: 'chat', text: 'tambahan', reply: first.mid }, T0 + 2_000); // membalas pesan milik u2
  assert.deepEqual(again.pushes[0].uids, ['u2']); // u2 menembus cooldown; uh dan sisanya tidak
});

test('chat push: balasan ke diri sendiri tidak mem-push diri sendiri', () => {
  const room = roomForPush();
  const mine = bcast(room.handle('c2', { t: 'chat', text: 'catatan' }, T0 + 30), 'chat')[0].msg;
  const r = room.handle('c2', { t: 'chat', text: 'tambahan', reply: mine.mid }, T0 + 5_000);
  for (const p of r.pushes) assert.equal(p.uids.includes('u2'), false);
});

test('chat welcome: riwayat dengan tautan panjang dipangkas ke anggaran (welcome tidak melewati batas klien)', () => {
  const room = roomWithAccounts();
  for (let i = 0; i < 20; i++) {
    wire(room, 'c2', { t: 'chat', text: `${i} `.padEnd(300, 'x'), link: `https://example.test/${'p'.repeat(450)}${i}` }, T0 + 1000 + i * 3000);
  }
  const w = sentTo(room.handle('c9', hello('d9', 'Baru'), T0 + 100_000), 'c9', 'welcome')[0];
  assert.ok(w.chatLog.length >= 1 && w.chatLog.length < 20);
  assert.ok(JSON.stringify(w.chatLog).length <= 6_000);
  assert.equal(w.chatLog.at(-1).text.startsWith('19 '), true);
});
