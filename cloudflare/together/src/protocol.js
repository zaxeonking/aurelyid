// Listen Together v1: validasi pesan sisi server. Cerminan `TogetherProtocol.kt` (batas HARUS sama).
// Murni: tanpa akses jaringan/penyimpanan, bisa diuji dengan `node --test`. Ditulis sendiri; bukan turunan Metrolist (GPL-3.0).
// Catatan: docs/catatan/CATATAN-listen-together.md bagian 5.

import { MAX_TOKEN_CHARS } from './auth.js';

export const PROTOCOL_VERSION = 1;
export const MAX_MESSAGE_CHARS = 16000;
export const MAX_QUEUE = 100;
export const MAX_MEMBERS = 8;
export const MAX_NAME = 24;
export const MAX_ROOM_TITLE = 80; // nama room (titik kode); cerminan TOGETHER_MAX_ROOM_TITLE di klien
export const MAX_CHAT = 300; // karakter (titik kode) per pesan obrolan
export const MAX_MID = 40; // panjang id pesan obrolan (dibuat server)
export const MAX_QUOTE = 80; // kutipan balasan (titik kode)
// Reaksi pesan: daftar tetap (cerminan TOGETHER_REACTIONS di klien). Selain ini ditolak.
export const REACTIONS = ['\u{1F44D}', '\u2764\uFE0F', '\u{1F602}', '\u{1F62E}', '\u{1F622}', '\u{1F525}'];
export const ROOM_CODE_LENGTH = 6;
// Kemampuan (capability): klien menyebut yang dipahaminya di `hello.caps`, server menyebut miliknya di `welcome.caps`.
// Fitur opsional hanya dipakai bila kedua sisi punya, jadi klien/server lama tetap bekerja tanpa menunggu atau menjatuhkan pesan.
//   ready   = tamu mengirim `ready`, server meneruskannya ke host (mulai bareng)
//   hs      = `state.hs` (cap jam host)
//   vol     = `state.vol` (volume host, 0-100)
//   restart = klien paham `restarting` dan kode tutup 1012
export const SERVER_CAPS = ['ready', 'hs', 'vol', 'restart'];
export const MAX_CAPS = 8;
const CAP_PATTERN = /^[a-z0-9_]{1,16}$/;
// Tahap E: antrean tamu yang menunggu persetujuan host, dan panjang id saran lagu (dibuat klien).
export const MAX_PENDING = 4;
export const MAX_SID = 40;
// Saran playlist: satu pesan boleh membawa beberapa lagu. Cerminan TOGETHER_MAX_SUGGEST_TRACKS / _LABEL di klien.
export const MAX_SUGGEST_TRACKS = 25;
export const MAX_SUGGEST_LABEL = 60;
const MAX_FACE = 16;

const MAX_TEXT = 200;
const MAX_URL = 500;
const MAX_ID = 200;
// Sama dengan alfabet kode bagikan (ShareCode.kt): tanpa i, l, o, 0, 1.
export const ROOM_CODE_ALPHABET = '23456789abcdefghjkmnpqrstuvwxyz';

const isObj = (v) => v !== null && typeof v === 'object' && !Array.isArray(v);
const clip = (s, n) => (s.length > n ? s.slice(0, n) : s);
const isInt = (v) => typeof v === 'number' && Number.isInteger(v);
const httpsUrl = (v) => (typeof v === 'string' && v.startsWith('https://') && v.length <= MAX_URL ? v : undefined);

/** Kode dari pengguna -> kode baku, atau null. */
export function normalizeRoomCode(input) {
  if (typeof input !== 'string') return null;
  const code = input.toLowerCase().replace(/[ -]/g, '');
  if (code.length !== ROOM_CODE_LENGTH) return null;
  for (const ch of code) if (!ROOM_CODE_ALPHABET.includes(ch)) return null;
  return code;
}

/** Kode baru. `randomBytes` disuntik (di Worker: crypto.getRandomValues) supaya bisa diuji. Tanpa bias modulo. */
export function newRoomCode(randomBytes) {
  const n = ROOM_CODE_ALPHABET.length; // 31
  const limit = 256 - (256 % n); // buang byte >= limit agar merata
  let out = '';
  while (out.length < ROOM_CODE_LENGTH) {
    for (const b of randomBytes(16)) {
      if (b < limit) out += ROOM_CODE_ALPHABET[b % n];
      if (out.length === ROOM_CODE_LENGTH) break;
    }
  }
  return out;
}

/** Daftar kemampuan dari klien: hanya teks pendek huruf kecil/angka/garis bawah, tanpa kembar, maks. MAX_CAPS. Selain itu diabaikan (bukan galat). */
export function cleanCaps(raw) {
  if (!Array.isArray(raw)) return [];
  const out = [];
  for (const c of raw) {
    if (out.length >= MAX_CAPS) break;
    if (typeof c === 'string' && CAP_PATTERN.test(c) && !out.includes(c)) out.push(c);
  }
  return out;
}

/** Nama tampil: kontrol dibuang, spasi dirapikan, maks. 24; null bila kosong. */
export function cleanMemberName(raw) {
  if (typeof raw !== 'string') return null;
  let s = '';
  for (const ch of raw) {
    const c = ch.codePointAt(0);
    if (c >= 32 && c !== 127) s += ch;
  }
  const tidy = s.trim().split(' ').filter(Boolean).join(' ');
  if (!tidy) return null;
  return tidy.length > MAX_NAME ? tidy.slice(0, MAX_NAME).trimEnd() : tidy;
}

/** Nama room: kontrol dibuang, spasi dirapikan, maks. MAX_ROOM_TITLE. Kosong = '' (nama bawaan). */
export function cleanRoomTitle(raw) {
  if (typeof raw !== 'string') return '';
  let s = '';
  for (const ch of raw) {
    const c = ch.codePointAt(0);
    s += c < 32 || c === 127 ? ' ' : ch;
  }
  const chars = [...s.split(' ').filter(Boolean).join(' ')];
  return chars.length > MAX_ROOM_TITLE ? chars.slice(0, MAX_ROOM_TITLE).join('').trimEnd() : chars.join('');
}

/** Teks obrolan: karakter kontrol (termasuk baris baru) jadi spasi, spasi berulang dirapikan, maks. [MAX_CHAT] titik kode. Kosong = null. */
export function cleanChatText(raw) {
  if (typeof raw !== 'string' || raw.length > MAX_CHAT * 4) return null;
  let s = '';
  for (const ch of raw) {
    const c = ch.codePointAt(0);
    s += c < 32 || c === 127 ? ' ' : ch;
  }
  const tidy = s.replace(/ {2,}/g, ' ').trim();
  if (!tidy) return null;
  const chars = [...tidy];
  return chars.length > MAX_CHAT ? chars.slice(0, MAX_CHAT).join('').trimEnd() : tidy;
}

const IMAGE_PATH = /\.(?:jpe?g|png|gif|webp|avif)$/i;

/**
 * Tautan di pesan obrolan. Hanya https, tanpa spasi/kontrol, tanpa userinfo (`https://bank.com@jahat.com`), host wajib ada, maks. MAX_URL.
 * Jenis (`image` bila jalur berakhiran ekstensi gambar, selain itu `link`) ditentukan SERVER, bukan klien. Server TIDAK mengambil
 * tautannya; klien yang memuat, dan hanya setelah penerima mengetuk (supaya alamat IP anggota tidak bocor ke pengirim tautan).
 * Hasil: { k, url } atau null.
 */
export function cleanChatLink(raw) {
  if (typeof raw !== 'string' || raw.length === 0 || raw.length > MAX_URL || !raw.startsWith('https://')) return null;
  for (const ch of raw) {
    const c = ch.codePointAt(0);
    if (c <= 32 || c === 127) return null;
  }
  let u;
  try {
    u = new URL(raw);
  } catch {
    return null;
  }
  if (u.protocol !== 'https:' || !u.hostname || u.username || u.password) return null;
  const url = u.href;
  if (url.length > MAX_URL) return null;
  return { k: IMAGE_PATH.test(u.pathname) ? 'image' : 'link', url };
}

/**
 * Wajah/avatar anggota tanpa akun: SATU emoji (boleh urutan ZWJ/variasi/warna kulit), maks. 16 unit. Selain emoji = null.
 * Tidak ada foto di server: lampiran soket dibatasi 2 KB dan server tanpa penyimpanan; foto profil asli = tahap F (`avatar` URL).
 */
export function cleanFace(raw) {
  if (typeof raw !== 'string' || raw.length === 0 || raw.length > MAX_FACE) return null;
  return /^(?:\p{Extended_Pictographic}|\u200d|\ufe0f|[\u{1F3FB}-\u{1F3FF}])+$/u.test(raw) ? raw : null;
}

/** Lagu yang valid, atau null (seluruh pesan ditolak bila satu lagu rusak). Tidak pernah membawa URL audio. */
export function parseTrack(t) {
  if (!isObj(t)) return null;
  if (typeof t.id !== 'string' || !t.id.trim() || t.id.length > MAX_ID) return null;
  if (typeof t.title !== 'string' || !t.title.trim()) return null;
  const out = { id: t.id, title: clip(t.title.trim(), MAX_TEXT) };
  if (typeof t.artist === 'string' && t.artist.trim()) out.artist = clip(t.artist.trim(), MAX_TEXT);
  if (typeof t.album === 'string' && t.album.trim()) out.album = clip(t.album.trim(), MAX_TEXT);
  if (isInt(t.dur) && t.dur > 0) out.dur = t.dur;
  const cover = httpsUrl(t.cover);
  if (cover) out.cover = cover;
  const ext = httpsUrl(t.ext);
  if (ext) out.ext = ext;
  if (typeof t.isrc === 'string' && t.isrc.trim()) out.isrc = clip(t.isrc, 20);
  if (t.local === true) out.local = true;
  return out;
}

/** State dari host. Hasil TANPA `s` (server yang memberi stempel). Null bila ada bagian wajib yang rusak. */
export function parseState(m) {
  if (!isObj(m)) return null;
  if (!isInt(m.seq) || m.seq < 0) return null;
  if (typeof m.playing !== 'boolean') return null;
  if (!isInt(m.posMs)) return null;
  const out = { seq: m.seq, playing: m.playing, posMs: Math.max(0, m.posMs), track: null };
  if (m.track !== undefined && m.track !== null) {
    const track = parseTrack(m.track);
    if (!track) return null;
    out.track = track;
  }
  if (m.queue !== undefined && m.queue !== null) {
    if (!Array.isArray(m.queue) || m.queue.length > MAX_QUEUE) return null;
    const queue = [];
    for (const item of m.queue) {
      const t = parseTrack(item);
      if (!t) return null;
      queue.push(t);
    }
    out.queue = queue;
  }
  if (m.index !== undefined && m.index !== null) {
    if (!isInt(m.index) || m.index < 0) return null;
    if (out.queue && m.index >= out.queue.length) return null;
    out.index = m.index;
  }
  // `hs` = jam server menurut HOST saat posisi diambil (kompensasi latency kirim host). Hanya angka bulat; keabsahan dinilai penerima.
  if (isInt(m.hs) && m.hs > 0) out.hs = m.hs;
  // `vol` = volume host 0-100 (persen). Di luar rentang = diabaikan (state tetap sah).
  if (isInt(m.vol) && m.vol >= 0 && m.vol <= 100) out.vol = m.vol;
  if (typeof m.repeat === 'string' && m.repeat.length <= 8) out.repeat = m.repeat;
  if (typeof m.shuffle === 'boolean') out.shuffle = m.shuffle;
  return out;
}

/**
 * Membaca satu pesan klien. Hasil: { ok: true, msg } atau { ok: false, code } dengan code = `too_big` | `bad_msg` | `version`.
 * Pesan `hello` dijaga ketat; `idToken` (tahap F) hanya diteruskan sebagai teks <= MAX_TOKEN_CHARS: yang memverifikasinya `room.js`
 * (async, lewat `auth.js`), bukan di sini. `deviceId` tidak boleh memuat ':' (awalan `u:` dipakai server untuk kunci akun).
 */
export function parseClientMessage(text) {
  if (typeof text !== 'string') return { ok: false, code: 'bad_msg' };
  if (text.length > MAX_MESSAGE_CHARS) return { ok: false, code: 'too_big' };
  let m;
  try {
    m = JSON.parse(text);
  } catch {
    return { ok: false, code: 'bad_msg' };
  }
  if (!isObj(m) || typeof m.t !== 'string') return { ok: false, code: 'bad_msg' };
  switch (m.t) {
    case 'hello': {
      if (m.v !== PROTOCOL_VERSION) return { ok: false, code: 'version' };
      if (typeof m.deviceId !== 'string' || !m.deviceId || m.deviceId.length > MAX_ID || m.deviceId.includes(':')) return { ok: false, code: 'bad_msg' };
      const msg = { t: 'hello', name: cleanMemberName(m.name) ?? 'Tamu', deviceId: m.deviceId };
      if (typeof m.hostToken === 'string' && m.hostToken.length > 0 && m.hostToken.length <= 200) msg.hostToken = m.hostToken;
      if (typeof m.idToken === 'string' && m.idToken.length > 0) {
        // Terlalu panjang = pasti bukan token Firebase: ditolak sebagai gagal login, bukan diam-diam dianggap tamu.
        if (m.idToken.length > MAX_TOKEN_CHARS) return { ok: false, code: 'auth' };
        msg.idToken = m.idToken;
      }
      const face = cleanFace(m.face);
      if (face) msg.face = face;
      const caps = cleanCaps(m.caps);
      if (caps.length > 0) msg.caps = caps;
      return { ok: true, msg };
    }
    case 'sync':
      if (!isInt(m.c0)) return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'sync', c0: m.c0 } };
    case 'state': {
      const state = parseState(m);
      return state ? { ok: true, msg: { t: 'state', state } } : { ok: false, code: 'bad_msg' };
    }
    case 'bye':
      return { ok: true, msg: { t: 'bye' } };
    // Tamu selesai memuat lagu `tid` (siap diputar). Server hanya meneruskannya ke host (mulai bareng).
    case 'ready': {
      if (typeof m.tid !== 'string' || !m.tid || m.tid.length > MAX_ID) return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'ready', tid: m.tid } };
    }
    // ---- tahap E ----
    case 'settings': {
      // Sebagian bidang boleh hilang (klien lama hanya mengirim `approval`); minimal satu harus ada.
      if (m.approval !== undefined && typeof m.approval !== 'boolean') return { ok: false, code: 'bad_msg' };
      if (m.accountsOnly !== undefined && typeof m.accountsOnly !== 'boolean') return { ok: false, code: 'bad_msg' };
      if (m.chat !== undefined && typeof m.chat !== 'boolean') return { ok: false, code: 'bad_msg' };
      // Nama room dan tampil-di-Active-rooms bisa diubah host setelah room dibuat. Nama kosong = kembali ke nama bawaan.
      if (m.isPublic !== undefined && typeof m.isPublic !== 'boolean') return { ok: false, code: 'bad_msg' };
      // Dua izin tamu (kontrol musik / request lagu) bisa diubah host kapan saja, tidak hanya saat room dibuat.
      if (m.guestControl !== undefined && typeof m.guestControl !== 'boolean') return { ok: false, code: 'bad_msg' };
      if (m.guestRequests !== undefined && typeof m.guestRequests !== 'boolean') return { ok: false, code: 'bad_msg' };
      if (m.title !== undefined && (typeof m.title !== 'string' || m.title.length > MAX_ROOM_TITLE * 4)) return { ok: false, code: 'bad_msg' };
      if (m.approval === undefined && m.accountsOnly === undefined && m.chat === undefined && m.isPublic === undefined && m.guestControl === undefined && m.guestRequests === undefined && m.title === undefined) return { ok: false, code: 'bad_msg' };
      return {
        ok: true,
        msg: {
          t: 'settings',
          ...(m.approval !== undefined ? { approval: m.approval } : {}),
          ...(m.accountsOnly !== undefined ? { accountsOnly: m.accountsOnly } : {}),
          ...(m.chat !== undefined ? { chat: m.chat } : {}),
          ...(m.isPublic !== undefined ? { isPublic: m.isPublic } : {}),
          ...(m.guestControl !== undefined ? { guestControl: m.guestControl } : {}),
          ...(m.guestRequests !== undefined ? { guestRequests: m.guestRequests } : {}),
          ...(m.title !== undefined ? { title: cleanRoomTitle(m.title) } : {}),
        },
      };
    }
    // Host meminta kode room baru (kode lama berhenti berlaku). Tidak membawa data.
    case 'newcode':
      return { ok: true, msg: { t: 'newcode' } };
    case 'chat': {
      // Teks boleh kosong bila ada tautan/gambar. Teks berlebih ditolak (bukan dipotong diam-diam bersama tautan).
      if (m.text !== undefined && (typeof m.text !== 'string' || m.text.length > MAX_CHAT * 4)) return { ok: false, code: 'bad_msg' };
      const text = typeof m.text === 'string' ? cleanChatText(m.text) ?? '' : '';
      let att = null;
      if (m.link !== undefined && m.link !== null) {
        att = cleanChatLink(m.link);
        if (!att) return { ok: false, code: 'bad_msg' };
      }
      if (!text && !att) return { ok: false, code: 'bad_msg' };
      const reply = m.reply === undefined || m.reply === null ? null : messageRef(m.reply);
      if (m.reply !== undefined && m.reply !== null && !reply) return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'chat', text, ...(att ? { att } : {}), ...(reply ? { reply } : {}) } };
    }
    // Lapor pesan (chat publik): hanya `mid`; isi pesan dicari server dari riwayatnya sendiri (klien tidak bisa memalsukan isi laporan).
    case 'report': {
      const mid = messageRef(m.mid);
      if (!mid) return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'report', mid } };
    }
    case 'react': {
      const mid = messageRef(m.mid);
      if (!mid || typeof m.emoji !== 'string' || !REACTIONS.includes(m.emoji)) return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'react', mid, emoji: m.emoji } };
    }
    case 'mute': {
      const id = memberRef(m.id);
      if (!id || typeof m.muted !== 'boolean') return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'mute', id, muted: m.muted } };
    }
    case 'decide': {
      const id = memberRef(m.id);
      if (!id || typeof m.allow !== 'boolean') return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'decide', id, allow: m.allow } };
    }
    case 'kick':
    case 'transfer': {
      const id = memberRef(m.id);
      return id ? { ok: true, msg: { t: m.t, id } } : { ok: false, code: 'bad_msg' };
    }
    case 'suggest': {
      const sid = suggestionId(m.sid);
      const track = parseTrack(m.track);
      // Lagu lokal tidak berguna bagi host lain: ditolak sejak di pintu.
      if (!sid || !track || track.local) return { ok: false, code: 'bad_msg' };
      const out = { t: 'suggest', sid, track };
      // Saran playlist: `tracks` memuat semua lagu (termasuk yang pertama). Elemen rusak/lokal/kembar dilewati.
      if (Array.isArray(m.tracks)) {
        const more = [];
        for (const raw of m.tracks) {
          if (more.length >= MAX_SUGGEST_TRACKS - 1) break;
          const extra = parseTrack(raw);
          if (!extra || extra.local || extra.id === track.id || more.some((x) => x.id === extra.id)) continue;
          more.push(extra);
        }
        if (more.length > 0) out.tracks = [track, ...more];
      }
      if (typeof m.label === 'string' && m.label.trim()) out.label = clip(m.label.trim(), MAX_SUGGEST_LABEL);
      return { ok: true, msg: out };
    }
    case 'ctl': {
      if (!['pause', 'resume', 'toggle', 'next', 'prev', 'seek'].includes(m.act)) return { ok: false, code: 'bad_msg' };
      if (m.act === 'seek') {
        if (!Number.isFinite(m.pos) || m.pos < 0 || m.pos > 86_400_000) return { ok: false, code: 'bad_msg' };
        return { ok: true, msg: { t: 'ctl', act: 'seek', pos: Math.floor(m.pos) } };
      }
      return { ok: true, msg: { t: 'ctl', act: m.act } };
    }
    case 'suggest_reply': {
      const sid = suggestionId(m.sid);
      const to = memberRef(m.to);
      if (!sid || !to || typeof m.accept !== 'boolean') return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'suggest_reply', sid, to, accept: m.accept } };
    }
    // Profil publik: akun mengirim ringkasan miliknya sendiri; `pget` meminta profil anggota lain (id tampilan dari pesan obrolan).
    case 'profile':
      return { ok: true, msg: { t: 'profile', ...cleanProfileSummary(m) } };
    case 'pget': {
      const id = memberRef(m.id);
      if (!id) return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'pget', id } };
    }
    default:
      return { ok: false, code: 'bad_msg' };
  }
}


// ---- Profil publik (chat publik): ringkasan kebiasaan dengar yang dikirim akun SENDIRI untuk ditampilkan di kartu profilnya ----
export const MAX_PROFILE_SONGS = 5;
export const MAX_PROFILE_ARTISTS = 8;
const MAX_PROFILE_HANDLE = 24;
const nonNegInt = (v, max) => (isInt(v) && v >= 0 ? Math.min(v, max) : 0);
const PERSONAS = new Set(['Newcomer', 'Loyalist', 'NightOwl', 'EarlyBird', 'Repeater', 'Explorer', 'Balanced']);
/** Deret bilangan berpanjang TEPAT [len] (jam 24, hari 7); selain itu kosong. */
const series = (v, len) => (Array.isArray(v) && v.length === len ? v.map((x) => nonNegInt(x, 1_000_000)) : []);

/** @handle: huruf kecil, angka, titik, garis bawah (maks. 24). Selain itu dibuang; kosong = null. */
export function cleanHandle(raw) {
  if (typeof raw !== 'string') return null;
  const h = raw.toLowerCase().replace(/^@+/, '').replace(/[^a-z0-9._]/g, '').slice(0, MAX_PROFILE_HANDLE);
  return h.length >= 2 ? h : null;
}

const cleanLabel = (v, n) => {
  if (typeof v !== 'string') return '';
  let out = '';
  for (const ch of v) {
    const c = ch.codePointAt(0);
    out += c < 32 || c === 127 ? ' ' : ch;
  }
  return clip(out.replace(/ {2,}/g, ' ').trim(), n);
};

/**
 * Ringkasan profil dari klien (`profile`): bilangan bulat tak negatif dan daftar pendek. Tidak ada URL audio; hanya sampul/foto https.
 * Elemen rusak dilewati (tidak menggagalkan pesan). Hasil tidak memuat `t`.
 */
export function cleanProfileSummary(m) {
  const songs = [];
  if (Array.isArray(m.songs)) {
    for (const s of m.songs) {
      if (songs.length >= MAX_PROFILE_SONGS) break;
      if (!isObj(s)) continue;
      const title = cleanLabel(s.title, 80);
      if (!title) continue;
      const cover = httpsUrl(s.cover);
      songs.push({ title, artist: cleanLabel(s.artist, 80), count: nonNegInt(s.count, 1_000_000), ...(cover ? { cover } : {}) });
    }
  }
  const artists = [];
  if (Array.isArray(m.artists)) {
    for (const a of m.artists) {
      if (artists.length >= MAX_PROFILE_ARTISTS) break;
      if (!isObj(a)) continue;
      const name = cleanLabel(a.name, 60);
      if (!name) continue;
      const img = httpsUrl(a.img);
      artists.push({ name, count: nonNegInt(a.count, 1_000_000), ...(img ? { img } : {}) });
    }
  }
  const handle = cleanHandle(m.handle);
  return {
    ...(handle ? { handle } : {}),
    libSongs: nonNegInt(m.libSongs, 10_000_000),
    libLists: nonNegInt(m.libLists, 10_000_000),
    libLikes: nonNegInt(m.libLikes, 10_000_000),
    totalPlays: nonNegInt(m.totalPlays, 10_000_000),
    ...(cleanLabel(m.topArtist, 60) ? { topArtist: cleanLabel(m.topArtist, 60) } : {}),
    ...(PERSONAS.has(m.persona) ? { persona: m.persona } : {}),
    hourly: series(m.hourly, 24),
    weekly: series(m.weekly, 7),
    uniqueTracks: nonNegInt(m.uniqueTracks, 10_000_000),
    uniqueArtists: nonNegInt(m.uniqueArtists, 10_000_000),
    activeDays: nonNegInt(m.activeDays, 366),
    newTracks: nonNegInt(m.newTracks, 10_000_000),
    minutes: nonNegInt(m.minutes, 10_000_000),
    plays: nonNegInt(m.plays, 10_000_000),
    songs,
    artists,
  };
}

/** Rujukan ke anggota (id dari server): string tak kosong, tidak panjang. Null bila rusak. */
function memberRef(v) {
  return typeof v === 'string' && v.length > 0 && v.length <= MAX_ID ? v : null;
}

/** Id pesan obrolan (dibuat server): string tak kosong, maks. MAX_MID. Null bila rusak. */
function messageRef(v) {
  return typeof v === 'string' && v.length > 0 && v.length <= MAX_MID ? v : null;
}

/** Id saran lagu buatan klien (dipakai mencocokkan jawaban host). Null bila rusak. */
function suggestionId(v) {
  return typeof v === 'string' && v.length > 0 && v.length <= MAX_SID ? v : null;
}

/** Anggota untuk daftar (`welcome`/`members`). `acct` = true hanya bila ID token Firebase anggota lolos verifikasi (tahap F). */
export const publicMember = (m, muted = false) => ({
  id: m.id,
  name: m.name,
  role: m.role,
  acct: !!m.uid,
  ...(muted ? { muted: true } : {}),
  ...(m.avatar ? { avatar: m.avatar } : {}),
  ...(m.face ? { face: m.face } : {}),
  ...(m.caps && m.caps.length > 0 ? { caps: m.caps } : {}),
});
