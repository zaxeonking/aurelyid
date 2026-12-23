import { MAX_TOKEN_CHARS } from './auth.js';

export const PROTOCOL_VERSION = 1;
export const MAX_MESSAGE_CHARS = 16000;
export const MAX_QUEUE = 100;
export const MAX_MEMBERS = 100;
export const MAX_NAME = 24;
export const MAX_ROOM_TITLE = 80;
export const MAX_CHAT = 300;
export const MAX_MID = 40;
export const MAX_QUOTE = 80;
export const REACTIONS = ['\u{1F44D}', '\u2764\uFE0F', '\u{1F602}', '\u{1F62E}', '\u{1F622}', '\u{1F525}'];
export const ROOM_CODE_LENGTH = 6;
export const SERVER_CAPS = ['ready', 'hs', 'vol', 'restart'];
export const MAX_CAPS = 8;
const CAP_PATTERN = /^[a-z0-9_]{1,16}$/;
export const MAX_PENDING = 4;
export const MAX_SID = 40;
export const MAX_SUGGEST_TRACKS = 25;
export const MAX_SUGGEST_LABEL = 60;
const MAX_FACE = 16;

const MAX_TEXT = 200;
const MAX_URL = 500;
const MAX_ID = 200;
export const ROOM_CODE_ALPHABET = '23456789abcdefghjkmnpqrstuvwxyz';

const isObj = (v) => v !== null && typeof v === 'object' && !Array.isArray(v);
const clip = (s, n) => (s.length > n ? s.slice(0, n) : s);
const isInt = (v) => typeof v === 'number' && Number.isInteger(v);
const httpsUrl = (v) => (typeof v === 'string' && v.startsWith('https://') && v.length <= MAX_URL ? v : undefined);

export function normalizeRoomCode(input) {
  if (typeof input !== 'string') return null;
  const code = input.toLowerCase().replace(/[ -]/g, '');
  if (code.length !== ROOM_CODE_LENGTH) return null;
  for (const ch of code) if (!ROOM_CODE_ALPHABET.includes(ch)) return null;
  return code;
}

export function newRoomCode(randomBytes) {
  const n = ROOM_CODE_ALPHABET.length;
  const limit = 256 - (256 % n);
  let out = '';
  while (out.length < ROOM_CODE_LENGTH) {
    for (const b of randomBytes(16)) {
      if (b < limit) out += ROOM_CODE_ALPHABET[b % n];
      if (out.length === ROOM_CODE_LENGTH) break;
    }
  }
  return out;
}

export function cleanCaps(raw) {
  if (!Array.isArray(raw)) return [];
  const out = [];
  for (const c of raw) {
    if (out.length >= MAX_CAPS) break;
    if (typeof c === 'string' && CAP_PATTERN.test(c) && !out.includes(c)) out.push(c);
  }
  return out;
}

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

export function cleanFace(raw) {
  if (typeof raw !== 'string' || raw.length === 0 || raw.length > MAX_FACE) return null;
  return /^(?:\p{Extended_Pictographic}|\u200d|\ufe0f|[\u{1F3FB}-\u{1F3FF}])+$/u.test(raw) ? raw : null;
}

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
  if (isInt(m.hs) && m.hs > 0) out.hs = m.hs;
  if (isInt(m.vol) && m.vol >= 0 && m.vol <= 100) out.vol = m.vol;
  if (typeof m.repeat === 'string' && m.repeat.length <= 8) out.repeat = m.repeat;
  if (typeof m.shuffle === 'boolean') out.shuffle = m.shuffle;
  return out;
}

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
    case 'ready': {
      if (typeof m.tid !== 'string' || !m.tid || m.tid.length > MAX_ID) return { ok: false, code: 'bad_msg' };
      return { ok: true, msg: { t: 'ready', tid: m.tid } };
    }
    case 'settings': {
      if (m.approval !== undefined && typeof m.approval !== 'boolean') return { ok: false, code: 'bad_msg' };
      if (m.accountsOnly !== undefined && typeof m.accountsOnly !== 'boolean') return { ok: false, code: 'bad_msg' };
      if (m.chat !== undefined && typeof m.chat !== 'boolean') return { ok: false, code: 'bad_msg' };
      if (m.isPublic !== undefined && typeof m.isPublic !== 'boolean') return { ok: false, code: 'bad_msg' };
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
    case 'newcode':
      return { ok: true, msg: { t: 'newcode' } };
    case 'chat': {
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
      if (!sid || !track || track.local) return { ok: false, code: 'bad_msg' };
      const out = { t: 'suggest', sid, track };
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

export const MAX_PROFILE_SONGS = 5;
export const MAX_PROFILE_ARTISTS = 8;
const MAX_PROFILE_HANDLE = 24;
const nonNegInt = (v, max) => (isInt(v) && v >= 0 ? Math.min(v, max) : 0);
const PERSONAS = new Set(['Newcomer', 'Loyalist', 'NightOwl', 'EarlyBird', 'Repeater', 'Explorer', 'Balanced']);
const series = (v, len) => (Array.isArray(v) && v.length === len ? v.map((x) => nonNegInt(x, 1_000_000)) : []);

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

function memberRef(v) {
  return typeof v === 'string' && v.length > 0 && v.length <= MAX_ID ? v : null;
}

function messageRef(v) {
  return typeof v === 'string' && v.length > 0 && v.length <= MAX_MID ? v : null;
}

function suggestionId(v) {
  return typeof v === 'string' && v.length > 0 && v.length <= MAX_SID ? v : null;
}

export const publicMember = (m, muted = false) => ({
  id: m.id,
  name: m.name,
  role: m.role,
  acct: !!m.uid,
  ...(m.fid ? { fid: m.fid } : {}),
  ...(muted ? { muted: true } : {}),
  ...(m.avatar ? { avatar: m.avatar } : {}),
  ...(m.face ? { face: m.face } : {}),
  ...(m.caps && m.caps.length > 0 ? { caps: m.caps } : {}),
});
