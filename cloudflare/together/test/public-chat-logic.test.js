import { test } from 'node:test';
import assert from 'node:assert/strict';
import { PCHAT, PublicChatLogic } from '../src/public-chat-logic.js';
import { parseClientMessage } from '../src/protocol.js';

const T0 = 5_000_000;

function newChat(opts = {}) {
  let n = 0;
  return new PublicChatLogic({ makeId: () => `g${++n}`, ...opts });
}
const hello = (deviceId, name = 'Tamu') => ({ t: 'hello', name, deviceId });
const sentTo = (r, connId, t) => r.effects.filter((e) => e.to === connId && e.msg.t === t).map((e) => e.msg);
const bcast = (r, t) => r.effects.filter((e) => 'except' in e && e.msg.t === t);
const closes = (r) => r.effects.filter((e) => e.close !== undefined);
const wire = (chat, connId, raw, now) => {
  const p = parseClientMessage(JSON.stringify(raw));
  assert.ok(p.ok, JSON.stringify(raw));
  return chat.handle(connId, p.msg, now);
};
const login = (chat, connId, uid, name, now = T0) => chat.handle(connId, hello(`d-${connId}`, name), now, { auth: { uid }, fid: `f-${uid}` });

test('hello akun: pwelcome memuat id stabil, acct, jumlah online, dan riwayat kosong', () => {
  const chat = newChat();
  const r = login(chat, 'c1', 'u1', 'Dewi');
  const [w] = sentTo(r, 'c1', 'pwelcome');
  assert.equal(w.you, 'f-u1');
  assert.equal(w.acct, true);
  assert.equal(w.online, 1);
  assert.deepEqual(w.log, []);
  assert.deepEqual(r.touched, ['c1']);
});

test('hello tamu: boleh masuk membaca (acct false), id acak, tidak boleh menulis', () => {
  const chat = newChat();
  const r = chat.handle('c1', hello('d1', 'Tamu'), T0);
  const [w] = sentTo(r, 'c1', 'pwelcome');
  assert.equal(w.acct, false);
  assert.equal(w.you, 'g1');
  const w2 = chat.handle('c1', { t: 'chat', text: 'halo' }, T0 + 10);
  assert.equal(sentTo(w2, 'c1', 'err')[0].code, 'need_account');
  assert.equal(bcast(w2, 'chat').length, 0);
  assert.equal(w2.saved.length, 0);
});

test('chat akun: disiarkan ke semua termasuk pengirim, dicatat untuk disimpan, from = id stabil', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'Dewi');
  chat.handle('c2', hello('d2'), T0 + 1);
  const r = chat.handle('c1', { t: 'chat', text: 'halo dunia' }, T0 + 20);
  const [line] = bcast(r, 'chat');
  assert.equal(line.except, null);
  assert.equal(line.msg.from, 'f-u1');
  assert.equal(line.msg.name, 'Dewi');
  assert.equal(line.msg.n, 1);
  assert.ok(line.msg.mid);
  assert.deepEqual(r.saved, [line.msg]);
  assert.equal(line.msg.uid, undefined); // uid asli tidak pernah ikut
});

test('online: bergabung dan keluar disiarkan; pergi dua kali tidak menyiarkan lagi', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'A');
  const join = chat.handle('c2', hello('d2'), T0 + 1);
  assert.equal(bcast(join, 'online')[0].msg.n, 2);
  const left = chat.disconnect('c2');
  assert.equal(bcast(left, 'online')[0].msg.n, 1);
  assert.equal(chat.disconnect('c2').effects.length, 0);
});

test('riwayat: koneksi baru menerima maks. welcomeLog baris terakhir; baris kedaluwarsa tidak ikut', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'A');
  for (let i = 1; i <= 60; i++) chat.handle('c1', { t: 'chat', text: `p${i}` }, T0 + i * 4000);
  const w = sentTo(chat.handle('c2', hello('d2'), T0 + 300_000), 'c2', 'pwelcome')[0];
  assert.equal(w.log.length, PCHAT.welcomeLog);
  assert.equal(w.log.at(-1).text, 'p60');
  const old = sentTo(chat.handle('c3', hello('d3'), T0 + PCHAT.ttlMs + 5 * 4000 + 1), 'c3', 'pwelcome')[0];
  assert.ok(old.log.every((l) => l.ts >= T0 + 5 * 4000 + 1));
});

test('riwayat: dipotong ke PCHAT.history dan nomor urut berlanjut dari log pulihan', () => {
  const log = Array.from({ length: 150 }, (_, i) => ({ t: 'chat', n: i + 1, mid: `m${i + 1}`, from: 'x', name: 'X', text: `t${i + 1}`, ts: T0 }));
  const chat = newChat({ log });
  assert.equal(chat.log.length, PCHAT.history);
  login(chat, 'c1', 'u1', 'A');
  const line = bcast(chat.handle('c1', { t: 'chat', text: 'lanjut' }, T0 + 10), 'chat')[0].msg;
  assert.equal(line.n, 151);
});

test('laju per AKUN: banyak soket tidak melipatgandakan jatah; tamu lain tidak terpengaruh', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'A');
  login(chat, 'c2', 'u1', 'A');
  let rate = 0;
  for (let i = 0; i < 6; i++) {
    const conn = i % 2 ? 'c1' : 'c2';
    if (sentTo(chat.handle(conn, { t: 'chat', text: `s${i}` }, T0 + 10), conn, 'err')[0]?.code === 'rate') rate++;
  }
  assert.equal(rate, 6 - PCHAT.rate.burst);
  login(chat, 'c3', 'u2', 'B');
  assert.equal(bcast(chat.handle('c3', { t: 'chat', text: 'aku boleh' }, T0 + 10), 'chat').length, 1);
});

test('laju: pulih seiring waktu (1 pesan tiap ~3 detik)', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'A');
  for (let i = 0; i < PCHAT.rate.burst; i++) chat.handle('c1', { t: 'chat', text: `s${i}` }, T0);
  assert.equal(sentTo(chat.handle('c1', { t: 'chat', text: 'x' }, T0 + 100), 'c1', 'err')[0].code, 'rate');
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'y' }, T0 + 3_500), 'chat').length, 1);
});

test('pesan kembar beruntun dibuang (rate), boleh lagi setelah jendela atau teks beda', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'A');
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'spam' }, T0), 'chat').length, 1);
  assert.equal(sentTo(chat.handle('c1', { t: 'chat', text: 'spam' }, T0 + 4_000), 'c1', 'err')[0].code, 'rate');
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'beda' }, T0 + 8_000), 'chat').length, 1);
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'spam' }, T0 + 8_000 + PCHAT.dupMs + 10_000), 'chat').length, 1);
});

test('tautan: lampiran dibawa; tautan yang sama beruntun juga dihitung kembar', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'A');
  const a = wire(chat, 'c1', { t: 'chat', text: '', link: 'https://youtu.be/abc' }, T0);
  assert.deepEqual(bcast(a, 'chat')[0].msg.att, { k: 'link', url: 'https://youtu.be/abc' });
  assert.equal(sentTo(wire(chat, 'c1', { t: 'chat', link: 'https://youtu.be/abc' }, T0 + 4_000), 'c1', 'err')[0].code, 'rate');
  const img = wire(chat, 'c1', { t: 'chat', link: 'https://x.test/f.webp' }, T0 + 8_000);
  assert.equal(bcast(img, 'chat')[0].msg.att.k, 'image');
});

test('balasan: kutipan disalin dari pesan asli; mid tidak dikenal = tanpa kutipan', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'Dewi');
  login(chat, 'c2', 'u2', 'Budi');
  const orig = bcast(chat.handle('c1', { t: 'chat', text: 'siapa yang suka jazz?' }, T0), 'chat')[0].msg;
  const re = bcast(wire(chat, 'c2', { t: 'chat', text: 'aku!', reply: orig.mid }, T0 + 5_000), 'chat')[0].msg;
  assert.deepEqual(re.re, { mid: orig.mid, name: 'Dewi', text: 'siapa yang suka jazz?' });
  const none = bcast(wire(chat, 'c2', { t: 'chat', text: 'oke', reply: 'hilang' }, T0 + 10_000), 'chat')[0].msg;
  assert.equal(none.re, undefined);
});

test('maxConns: koneksi ke-(max+1) ditolak full; yang sudah masuk tidak terganggu', () => {
  const chat = newChat({ config: { ...PCHAT, maxConns: 2 } });
  chat.handle('c1', hello('d1'), T0);
  chat.handle('c2', hello('d2'), T0);
  const r = chat.handle('c3', hello('d3'), T0);
  assert.equal(sentTo(r, 'c3', 'err')[0].code, 'full');
  assert.equal(closes(r)[0].close, 'c3');
  assert.equal(chat.online(), 2);
});

test('perUid: koneksi ke-4 dari satu akun menggantikan yang tertua (replaced)', () => {
  const chat = newChat();
  for (let i = 1; i <= PCHAT.perUid; i++) login(chat, `c${i}`, 'u1', 'A', T0 + i);
  const r = login(chat, 'c9', 'u1', 'A', T0 + 100);
  assert.equal(closes(r)[0].close, 'c1');
  assert.equal(closes(r)[0].reason, 'replaced');
  assert.equal(chat.isJoined('c1'), false);
  assert.equal(chat.isJoined('c9'), true);
  assert.equal(chat.online(), PCHAT.perUid);
});

test('hello dua kali di soket yang sama ditolak; pesan selain chat/bye diabaikan', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'A');
  assert.equal(sentTo(login(chat, 'c1', 'u1', 'A'), 'c1', 'err')[0].code, 'forbidden');
  assert.equal(chat.handle('c1', { t: 'state', state: {} }, T0 + 5).effects.length, 0);
  assert.equal(chat.handle('cX', { t: 'chat', text: 'belum hello' }, T0 + 5).effects.length, 0);
});

test('bye = keluar dan online disiarkan', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'A');
  chat.handle('c2', hello('d2'), T0 + 1);
  const r = chat.handle('c2', { t: 'bye' }, T0 + 2);
  assert.equal(bcast(r, 'online')[0].msg.n, 1);
  assert.equal(chat.isJoined('c2'), false);
});

test('pemulihan dari hibernasi: anggota dari lampiran soket tetap bisa menulis (laju mulai segar)', () => {
  const chat = newChat();
  const r = login(chat, 'c1', 'u1', 'Dewi');
  const att = chat.attachmentOf('c1');
  assert.ok(r.touched.includes('c1'));
  const woke = newChat();
  woke.restoreMembers([att]);
  assert.equal(woke.online(), 1);
  const line = bcast(woke.handle('c1', { t: 'chat', text: 'aku bangun' }, T0 + 50), 'chat')[0].msg;
  assert.equal(line.from, 'f-u1');
  assert.equal(line.name, 'Dewi');
});

test('batas tabel laju terpangkas (maxBuckets) dan tetap berfungsi', () => {
  const chat = newChat({ config: { ...PCHAT, maxBuckets: 3 } });
  for (let i = 0; i < 10; i++) {
    login(chat, `c${i}`, `u${i}`, `N${i}`, T0);
    chat.handle(`c${i}`, { t: 'chat', text: 'x' }, T0 + i * 70_000);
  }
  assert.ok(chat.buckets.size <= 4);
});

test('welcome dipangkas ke anggaran ukuran: pesan terlama dibuang dulu, total JSON < batas klien 16.000', () => {
  const chat = newChat({ config: { ...PCHAT, rate: { perSec: 100, burst: 100 } } });
  login(chat, 'c1', 'u1', 'A');
  for (let i = 0; i < 50; i++) {
    wire(chat, 'c1', { t: 'chat', text: `${i} `.padEnd(300, 'x'), link: `https://example.test/${'p'.repeat(450)}${i}` }, T0 + i * 10);
  }
  const w = sentTo(chat.handle('c2', hello('d2'), T0 + 1000), 'c2', 'pwelcome')[0];
  assert.ok(w.log.length < 50 && w.log.length > 5);
  assert.ok(JSON.stringify(w).length < 16_000);
  assert.equal(w.log.at(-1).text.startsWith('49 '), true); // yang terbaru selalu ada
});

test('report: akun melapor pesan orang lain sekali; tamu, pesan sendiri, dan mid asing diabaikan', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'Dewi');
  login(chat, 'c2', 'u2', 'Budi');
  chat.handle('g', hello('dg', 'Tamu'), T0); // tamu
  const sent = wire(chat, 'c1', { t: 'chat', text: 'kasar' }, T0 + 10);
  const mid = sent.saved[0].mid;

  const ok = wire(chat, 'c2', { t: 'report', mid }, T0 + 20);
  assert.equal(ok.reports.length, 1);
  assert.equal(ok.reports[0].mid, mid);
  assert.equal(ok.reports[0].from, 'f-u1');
  assert.equal(ok.reports[0].by, 'f-u2');
  assert.equal(ok.reports[0].text, 'kasar');
  assert.equal(sentTo(ok, 'c2', 'reported').length, 1);

  assert.equal(wire(chat, 'c2', { t: 'report', mid }, T0 + 30).reports.length, 0, 'dobel dibuang');
  assert.equal(wire(chat, 'c1', { t: 'report', mid }, T0 + 40).reports.length, 0, 'pesan sendiri tidak bisa dilaporkan');
  assert.equal(wire(chat, 'c2', { t: 'report', mid: 'tidak-ada' }, T0 + 50).reports.length, 0);
  const guest = wire(chat, 'g', { t: 'report', mid }, T0 + 60);
  assert.equal(guest.reports.length, 0);
  assert.equal(sentTo(guest, 'g', 'err')[0].code, 'need_account');
});

test('report: dibatasi per akun per jam', () => {
  const chat = newChat({ config: { ...PCHAT, reportsPerHour: 2, rate: { perSec: 100, burst: 100 } } });
  login(chat, 'c1', 'u1', 'Dewi');
  login(chat, 'c2', 'u2', 'Budi');
  const mids = [];
  for (let i = 0; i < 3; i++) mids.push(wire(chat, 'c1', { t: 'chat', text: `pesan ${i}` }, T0 + 10 + i).saved[0].mid);
  assert.equal(wire(chat, 'c2', { t: 'report', mid: mids[0] }, T0 + 100).reports.length, 1);
  assert.equal(wire(chat, 'c2', { t: 'report', mid: mids[1] }, T0 + 101).reports.length, 1);
  assert.equal(wire(chat, 'c2', { t: 'report', mid: mids[2] }, T0 + 102).reports.length, 0);
  assert.equal(wire(chat, 'c2', { t: 'report', mid: mids[2] }, T0 + 3_700_000).reports.length, 1, 'jatah pulih sesudah satu jam');
});

// ---------- batas per room (tautan gabung) ----------

test('roomCodeOf: mengenali tautan web dan musicverse://, mengabaikan yang lain', async () => {
  const { roomCodeOf } = await import('../src/public-chat-logic.js');
  assert.equal(roomCodeOf('', { url: 'https://musicverseid.vercel.app/t/abc234' }), 'abc234');
  assert.equal(roomCodeOf('ayo musicverse://t/ABC234 sini'), 'abc234');
  assert.equal(roomCodeOf('https://contoh.id/lagu/abc234'), null);
  assert.equal(roomCodeOf('https://musicverseid.vercel.app/t/abc2345x'), null); // lebih panjang dari 6 = bukan kode
  assert.equal(roomCodeOf('halo semua'), null);
});

test('tautan gabung ke room yang sama: kedua kali dalam jangka batas ditolak room_rate, dari akun mana pun', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'Dewi');
  login(chat, 'c2', 'u2', 'Budi');
  const link = { url: 'https://musicverseid.vercel.app/t/abc234' };
  const r1 = chat.handle('c1', { t: 'chat', text: 'Dengar bareng', att: link }, T0 + 1000);
  assert.equal(bcast(r1, 'chat').length, 1);
  const r2 = chat.handle('c2', { t: 'chat', text: 'Gabung ya', att: link }, T0 + 2000);
  assert.equal(sentTo(r2, 'c2', 'err')[0]?.code, 'room_rate');
  assert.equal(bcast(r2, 'chat').length, 0);
  const r3 = chat.handle('c1', { t: 'chat', text: 'lagi', att: link }, T0 + PCHAT.roomShareMs / 2);
  assert.equal(sentTo(r3, 'c1', 'err')[0]?.code, 'room_rate');
});

test('tautan gabung: sesudah jangka batas lewat boleh dikirim lagi; room lain tidak terpengaruh', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'Dewi');
  const a = { url: 'https://musicverseid.vercel.app/t/abc234' };
  const b = { url: 'https://musicverseid.vercel.app/t/xyz789' };
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'A', att: a }, T0), 'chat').length, 1);
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'B', att: b }, T0 + 4000), 'chat').length, 1);
  const later = T0 + PCHAT.roomShareMs + 1000;
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'A lagi', att: a }, later), 'chat').length, 1);
});

test('pesan biasa tidak kena batas per room', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'Dewi');
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'halo' }, T0), 'chat').length, 1);
  assert.equal(bcast(chat.handle('c1', { t: 'chat', text: 'halo lagi' }, T0 + 4000), 'chat').length, 1);
});

// ---------------------------------------------------------------- profil publik

const profileMsg = (extra = {}) => ({
  t: 'profile',
  handle: '@Reza.Pahlevi',
  libSongs: 120,
  libLists: 6,
  libLikes: 48,
  totalPlays: 5200,
  topArtist: 'NIKI',
  persona: 'NightOwl',
  hourly: Array.from({ length: 24 }, (_, i) => i),
  weekly: [1, 2, 3, 4, 5, 6, 7],
  uniqueTracks: 300,
  uniqueArtists: 80,
  activeDays: 22,
  newTracks: 41,
  minutes: 2433,
  plays: 655,
  songs: [{ title: 'the cure', artist: 'Olivia Rodrigo', count: 42, cover: 'https://img.example/a.jpg' }],
  artists: [{ name: 'Olivia Rodrigo', img: 'https://img.example/o.jpg' }],
  ...extra,
});

test('profile: akun menyimpan ringkasan; pget dari siapa pun (juga tamu) mendapat profilnya tanpa updatedAt', () => {
  const chat = newChat();
  login(chat, 'c1', 'u1', 'ejaa');
  const saved = wire(chat, 'c1', profileMsg(), T0 + 100);
  assert.equal(saved.profiles.length, 1);
  assert.equal(saved.profiles[0].since, T0 + 100);
  chat.handle('c2', hello('d2', 'Tamu'), T0);
  const r = wire(chat, 'c2', { t: 'pget', id: 'f-u1' }, T0 + 200);
  const [p] = sentTo(r, 'c2', 'pprofile');
  assert.equal(p.id, 'f-u1');
  assert.equal(p.name, 'ejaa');
  assert.equal(p.handle, 'reza.pahlevi');
  assert.equal(p.plays, 655);
  assert.equal(p.libSongs, 120);
  assert.equal(p.libLists, 6);
  assert.equal(p.libLikes, 48);
  assert.equal(p.totalPlays, 5200);
  assert.equal(p.topArtist, 'NIKI');
  assert.equal(p.persona, 'NightOwl');
  assert.equal(p.hourly.length, 24);
  assert.deepEqual(p.weekly, [1, 2, 3, 4, 5, 6, 7]);
  assert.equal(p.activeDays, 22);
  assert.equal(p.songs[0].count, 42);
  assert.equal(p.minutes, 2433);
  assert.equal(p.songs[0].title, 'the cure');
  assert.equal(p.artists[0].img, 'https://img.example/o.jpg');
  assert.equal(p.since, T0 + 100);
  assert.equal('updatedAt' in p, false);
});

test('pget: id tidak dikenal = none; tamu tidak boleh mengirim profile; profile terlalu rapat dibuang; since tetap', () => {
  const chat = newChat();
  chat.handle('g', hello('dg', 'Tamu'), T0);
  assert.equal(sentTo(wire(chat, 'g', { t: 'pget', id: 'nope' }, T0 + 1), 'g', 'pprofile')[0].none, true);
  assert.equal(sentTo(wire(chat, 'g', profileMsg(), T0 + 2), 'g', 'err')[0].code, 'need_account');
  login(chat, 'c1', 'u1', 'Dewi');
  assert.equal(wire(chat, 'c1', profileMsg(), T0 + 10).profiles.length, 1);
  assert.equal(wire(chat, 'c1', profileMsg({ plays: 99 }), T0 + 5_000).profiles.length, 0); // < profileEveryMs
  const later = wire(chat, 'c1', profileMsg({ plays: 20 }), T0 + PCHAT.profileEveryMs + 20);
  assert.equal(later.profiles[0].plays, 20);
  assert.equal(later.profiles[0].since, T0 + 10);
});

test('profile: bilangan dan daftar dibersihkan (negatif, berlebih, url bukan https, handle liar)', () => {
  const p = parseClientMessage(
    JSON.stringify({
      t: 'profile',
      handle: ' <b>X</b>',
      minutes: 1.5,
      plays: 99_999_999_999,
      songs: [{ title: '  ' }, { title: 'ok', cover: 'http://x' }, 5, ...Array.from({ length: 9 }, (_, i) => ({ title: `s${i}` }))],
      artists: [{ name: 'A', img: 'javascript:alert(1)' }],
    }),
  );
  assert.ok(p.ok);
  assert.equal(p.msg.handle, 'bxb'); // simbol dibuang, huruf tetap: aman karena handle hanya a-z0-9._
  assert.equal(p.msg.minutes, 0);
  assert.equal(p.msg.plays, 10_000_000);
  assert.equal(p.msg.songs.length, 5);
  assert.equal('cover' in p.msg.songs[0], false);
  assert.equal('img' in p.msg.artists[0], false);
  assert.equal(parseClientMessage(JSON.stringify({ t: 'pget' })).ok, false);
  const q = parseClientMessage(JSON.stringify({ t: 'profile', persona: 'Hacker', hourly: [1, 2], weekly: [1, 2, 3, 4, 5, 6, 7], activeDays: 9999 }));
  assert.equal('persona' in q.msg, false);
  assert.deepEqual(q.msg.hourly, []); // panjang salah dibuang
  assert.equal(q.msg.weekly.length, 7);
  assert.equal(q.msg.activeDays, 366);
});

test('pget: dibatasi per koneksi (lonjakan 8)', () => {
  const chat = newChat();
  chat.handle('c', hello('d', 'Tamu'), T0);
  let answered = 0;
  for (let i = 0; i < 20; i += 1) answered += sentTo(wire(chat, 'c', { t: 'pget', id: `x${i}` }, T0 + i), 'c', 'pprofile').length;
  assert.ok(answered >= 8 && answered <= 9, String(answered));
});
