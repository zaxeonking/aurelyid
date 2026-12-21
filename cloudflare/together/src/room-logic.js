// Listen Together v1: logika satu room, MURNI (tanpa WebSocket/Durable Object/jam sistem). Dites dengan `node --test`.
// `room.js` hanya pembungkus tipis: mengubah pesan WebSocket menjadi panggilan ke sini lalu menjalankan "efek" yang dikembalikan.
// Ditulis sendiri; bukan turunan Metrolist (GPL-3.0). Catatan: docs/catatan/CATATAN-listen-together.md bagian 3, 5, 7.3, 10, 17.
//
// Efek (urutan dijaga):
//   { to: connId, msg }          kirim ke satu koneksi
//   { except: connId|null, msg } siarkan ke semua koneksi yang sudah `hello`, kecuali satu
//   { close: connId, code, reason }  tutup koneksi
// Hasil setiap panggilan: { effects, touched, saveRoom, wipe, nextDeadline }
//   touched  = connId yang lampirannya (serializeAttachment) harus ditulis ulang
//   saveRoom = snapshot() perlu disimpan ke SQL
//   wipe     = room selesai; hapus semua penyimpanan dan putuskan alarm
//   nextDeadline = waktu (ms) paling awal `tick()` perlu dipanggil lagi, atau null

import { MAX_MEMBERS, MAX_PENDING, MAX_QUOTE, SERVER_CAPS, publicMember } from './protocol.js';
import { findLine, fitLog, newMessageId, pushPreview, quoteOf, randomHex8 } from './chat-lines.js';

// Satu tabel batas per kelas identitas (bagian 17.1 butir 4). Batas tingkat room (anggota, umur, masa tunggu, daftar kick) hanya
// dibaca dari `guest`; `account` (tahap F) hanya mengisi batas laju PER ANGGOTA yang berbeda untuk anggota berakun.
export const LIMITS = {
  guest: {
    maxMembers: MAX_MEMBERS,
    // Token bucket. Rata-rata sesuai bagian 3 (host 5 state/dtk, lainnya 2 pesan/dtk), tetapi `other` punya lonjakan 6
    // supaya 5 sampel `sync` berturut-turut saat masuk tidak terbuang.
    state: { perSec: 5, burst: 5 },
    other: { perSec: 2, burst: 6 },
    hostGraceMs: 60_000, // host putus: menunggu sambung ulang sebelum room ditutup
    firstHostMs: 600_000, // host belum pernah tersambung: room dihapus setelah 10 menit
    maxAgeMs: 12 * 3_600_000, // umur maksimum room
    seekJumpMs: 2_000, // selisih posisi host dari perkiraan yang dianggap "geser" (state disimpan ke SQL)
    // ---- tahap E ----
    suggest: { perSec: 0.2, burst: 3 }, // saran lagu per tamu: lonjakan 3, lalu 1 tiap 5 dtk (host tidak dibanjiri)
    ctl: { perSec: 2, burst: 6 }, // perintah kontrol musik dari tamu (bila room mengizinkan)
    maxPending: MAX_PENDING, // yang menunggu persetujuan host
    pendingMs: 120_000, // menunggu persetujuan lebih lama dari ini = ditolak (`denied`)
    maxAdmitted: 32, // deviceId yang sudah pernah diterima (sambung ulang tidak perlu disetujui lagi)
    maxBanned: 32, // deviceId yang dikeluarkan host (tidak bisa masuk lagi ke room ini)
    chat: { perSec: 0.5, burst: 4 }, // obrolan per anggota: lonjakan 4, lalu 1 pesan tiap 2 dtk
    chatLog: 20, // pesan terakhir yang dikirim ke anggota baru (hanya di memori; hilang bila room tidur/ditutup)
  },
  // Tahap F: anggota yang ID token Firebase-nya terverifikasi. Pengirim state (host) dan sync sama dengan tamu: itu penjaga
  // biaya Durable Object, bukan soal kepercayaan. Yang lebih longgar hanya saran lagu (akun sulit dibuat massal).
  account: {
    state: { perSec: 5, burst: 5 },
    other: { perSec: 2, burst: 6 },
    suggest: { perSec: 0.5, burst: 5 },
    ctl: { perSec: 2, burst: 6 },
    chat: { perSec: 0.5, burst: 4 },
    // Batas TINGKAT ROOM bila host berakun (hostUid terisi): lebih longgar dari tamu. Dibaca lewat `roomLimits()`.
    room: { maxMembers: 12, maxAgeMs: 24 * 3_600_000 },
  },
};

/** Push pesan chat (lihat chatpush.js). Cooldown per penerima, anggaran per room per jam, dan batas penerima per pesan: penjaga biaya/spam. */
export const CHAT_PUSH = { cooldownMs: 60_000, perHour: 120, windowMs: 3_600_000, maxUids: 8 };

const NEW_CODE_COOLDOWN_MS = 5_000; // host tidak bisa memutar kode room lebih sering dari ini
const MAX_MUTED = 32; // identitas yang dibisukan host (bertahan lintas sambung ulang; ikut snapshot)
// Anggaran ukuran riwayat chat di `welcome` (karakter JSON). `welcome` juga memuat anggota + state/antrean, dan klien membuang pesan > 16.000 karakter.
export const CHAT_WELCOME_BUDGET = 6_000;
export const CHAT_INDEX = 200; // pesan obrolan terakhir yang disimpan di memori: masih bisa dibalas (kutipan disalin dari sini)

/** Kunci identitas untuk daftar `admitted`/`banned`: perangkat selalu, akun bila terverifikasi ('u:' + uid; deviceId tak boleh memuat ':'). */
const idKeys = (deviceId, uid) => (uid ? [deviceId, `u:${uid}`] : [deviceId]);

const err = (code, msg) => ({ t: 'err', code, ...(msg ? { msg } : {}) });

function bucket(cfg, now) {
  return { n: cfg.burst, t: now };
}

/** Ambil satu token. false = kelebihan, pesan dibuang. */
function take(b, cfg, now) {
  const elapsed = Math.max(0, now - b.t) / 1000;
  b.n = Math.min(cfg.burst, b.n + elapsed * cfg.perSec);
  b.t = now;
  if (b.n < 1) return false;
  b.n -= 1;
  return true;
}

/** Satu-satunya tempat aturan izin (bagian 17.1 butir 3). Tahap F cukup menambah aturan di sini. */
export function can(member, action) {
  switch (action) {
    case 'state':
    case 'close_room':
    case 'settings':
    case 'decide':
    case 'kick':
    case 'mute':
    case 'transfer':
    case 'newcode':
    case 'suggest_reply':
      return member.role === 'host' && !member.pending;
    case 'suggest':
    case 'ready':
    case 'ctl':
      return member.role === 'guest' && !member.pending;
    case 'chat':
    case 'react':
      return !member.pending;
    default:
      return false;
  }
}

function newResult() {
  const r = {
    effects: [],
    touched: [],
    saveRoom: false,
    wipe: false,
    pushes: [], // push yang harus dikirim Room (lihat chatpush.js); logika tidak menyentuh jaringan
    nextDeadline: null,
    send(to, msg) {
      r.effects.push({ to, msg });
    },
    broadcast(except, msg) {
      r.effects.push({ except, msg });
    },
    close(connId, code, reason) {
      r.effects.push({ close: connId, code, reason });
    },
  };
  return r;
}

function cleanRoomText(value, max) {
  return typeof value === 'string' ? value.replace(/[\u0000-\u001f\u007f]/g, '').trim().slice(0, max) : '';
}

export class RoomLogic {
  /**
   * @param {{hostTokenHash: string, createdAt: number, makeId: () => string, limits?: object}} opts
   */
  constructor({ hostTokenHash, createdAt, makeId, isPublic = true, roomTitle = "", roomDescription = "", roomCoverUrl = "", guestControl = false, guestRequests = true, limits = LIMITS.guest, accountLimits = LIMITS.account }) {
    this.hostTokenHash = hostTokenHash;
    this.createdAt = createdAt;
    this.makeId = makeId;
    this.limits = limits;
    this.accountLimits = accountLimits;
    this.isPublic = isPublic !== false;
    this.roomTitle = cleanRoomText(roomTitle, 80);
    this.roomDescription = cleanRoomText(roomDescription, 240);
    this.roomCoverUrl = typeof roomCoverUrl === 'string' && roomCoverUrl.startsWith('https://') ? roomCoverUrl.slice(0, 2048) : '';
    this.guestControl = guestControl === true; // setelan saat dibuat: tamu boleh jeda/lanjut/berikutnya/sebelumnya/geser
    this.guestRequests = guestRequests !== false; // setelan saat dibuat: tamu boleh menyarankan (request) lagu
    this.hostUid = null; // tahap F: uid akun host (bila host berakun); pemulihan host tanpa hostToken. Diganti saat serah host
    this.conns = new Map(); // connId -> anggota
    this.state = null; // state gabungan terakhir (untuk `welcome`), sudah bercap `s`
    this.lastSeq = -1;
    this.hostEverJoined = false;
    this.hostLeftAt = null;
    this.closed = false;
    this.approval = false; // tahap E: host harus menyetujui tamu baru
    this.chat = true; // obrolan room: hidup bawaan, host bisa mematikan (settings.chat). Hanya anggota berakun yang boleh menulis.
    this.chatLog = []; // pesan terakhir, maks. CHAT_INDEX (hanya memori; hilang bila DO tidur atau room ditutup). Anggota baru menerima `limits.chatLog` terakhir.
    this.chatUid = new Map(); // mid -> uid pengirim (tidak pernah dikirim ke klien): menentukan siapa yang diberi tahu saat pesannya dibalas
    this.chatSeq = 0; // nomor urut tampilan (reset bersama chatLog)
    this.chatPushAt = new Map(); // uid -> waktu push chat terakhir (hanya memori)
    this.chatPushWin = { start: 0, count: 0 }; // anggaran push chat per jam (hanya memori)
    this.muted = []; // identitas (deviceId / 'u:'+uid) yang dibisukan host: tidak bisa mengobrol/bereaksi
    this.accountsOnly = false; // tahap F: hanya anggota berakun (ID token terverifikasi) yang boleh masuk; host berakun yang menyalakan
    this.admitted = []; // deviceId yang sudah diterima
    this.banned = []; // deviceId yang dikeluarkan
    this.lastCodeAt = 0; // kapan kode room terakhir diganti (hanya memori; untuk jeda antarpergantian)
  }

  /** Pulih setelah DO bangun dari hibernasi. `members` = lampiran soket yang sudah `joined`. */
  static restore(snap, members, { makeId, limits = LIMITS.guest, accountLimits = LIMITS.account, now = Date.now() }) {
    const r = new RoomLogic({ hostTokenHash: snap.hostTokenHash, createdAt: snap.createdAt, makeId, limits, accountLimits });
    r.isPublic = snap.isPublic !== false;
    r.roomTitle = cleanRoomText(snap.roomTitle, 80);
    r.roomDescription = cleanRoomText(snap.roomDescription, 240);
    r.roomCoverUrl = typeof snap.roomCoverUrl === 'string' && snap.roomCoverUrl.startsWith('https://') ? snap.roomCoverUrl.slice(0, 2048) : '';
    r.guestControl = snap.guestControl === true;
    r.guestRequests = snap.guestRequests !== false;
    r.hostUid = typeof snap.hostUid === 'string' && snap.hostUid ? snap.hostUid : null;
    r.state = snap.state ?? null;
    r.lastSeq = Number.isInteger(snap.lastSeq) ? snap.lastSeq : -1;
    r.hostEverJoined = !!snap.hostEverJoined;
    r.hostLeftAt = snap.hostLeftAt ?? null;
    r.approval = snap.approval === true;
    r.accountsOnly = snap.accountsOnly === true;
    r.chat = snap.chat !== false; // room lama yang tersimpan chat=false tetap mati sampai host menyalakannya
    r.admitted = Array.isArray(snap.admitted) ? snap.admitted.filter((d) => typeof d === 'string') : [];
    r.banned = Array.isArray(snap.banned) ? snap.banned.filter((d) => typeof d === 'string') : [];
    r.muted = Array.isArray(snap.muted) ? snap.muted.filter((d) => typeof d === 'string') : [];
    for (const m of members) r.conns.set(m.connId, r.#fresh(m, now));
    return r;
  }

  /** Metadata aman untuk direktori room publik; tidak pernah memuat token atau identitas privat. */
  publicSummary(code) {
    if (!this.isPublic) return null;
    const members = [...this.conns.values()].filter((m) => !m.pending);
    const host = members.find((m) => m.role === 'host');
    if (!host) return null;
    const track = this.state?.track;
    const title = this.roomTitle || (typeof track?.title === 'string' && track.title.trim()
      ? track.title.trim().slice(0, 80)
      : 'Dengar bersama');
    // Cover room mengikuti cover lagu yang sedang diputar host (tanpa cover khusus).
    const trackCover = typeof track?.cover === 'string' && track.cover.startsWith('https://') ? track.cover.slice(0, 2048) : '';
    const cover = this.roomCoverUrl || trackCover;
    // "Judul · Artis" lagu yang sedang diputar, untuk subjudul kartu room. Kosong = belum ada lagu.
    const trackTitle = typeof track?.title === 'string' ? track.title.trim() : '';
    const trackArtist = typeof track?.artist === 'string' ? track.artist.trim() : '';
    const nowPlaying = trackTitle ? (trackArtist ? `${trackTitle} · ${trackArtist}` : trackTitle).slice(0, 120) : '';
    return {
      code,
      title,
      ...(nowPlaying ? { nowPlaying } : {}),
      ...(this.roomDescription ? { description: this.roomDescription } : {}),
      ...(cover ? { cover } : {}),
      host: host?.name || 'Host',
      listeners: members.length,
      updatedAt: Date.now(),
    };
  }

  /** Yang perlu bertahan lintas hibernasi. Anggota TIDAK ikut: mereka hidup di lampiran soket. */
  snapshot() {
    return {
      hostTokenHash: this.hostTokenHash,
      isPublic: this.isPublic,
      roomTitle: this.roomTitle,
      roomDescription: this.roomDescription,
      roomCoverUrl: this.roomCoverUrl,
      guestControl: this.guestControl,
      guestRequests: this.guestRequests,
      hostUid: this.hostUid,
      createdAt: this.createdAt,
      hostEverJoined: this.hostEverJoined,
      hostLeftAt: this.hostLeftAt,
      lastSeq: this.lastSeq,
      state: this.state,
      approval: this.approval,
      accountsOnly: this.accountsOnly,
      chat: this.chat,
      admitted: this.admitted,
      banned: this.banned,
      muted: this.muted,
    };
  }

  /** Anggota penuh (sudah `welcome`). Yang masih menunggu persetujuan host BUKAN anggota: tidak menerima siaran. */
  isJoined(connId) {
    const m = this.conns.get(connId);
    return !!m && !m.pending;
  }

  /** Lampiran soket untuk anggota (tanpa `acceptedAt`; itu milik pembungkus). */
  attachmentOf(connId) {
    const m = this.conns.get(connId);
    if (!m) return null;
    return {
      connId,
      joined: true,
      pending: !!m.pending,
      id: m.id,
      deviceId: m.deviceId,
      name: m.name,
      role: m.role,
      joinedAt: m.joinedAt,
      ...(m.face ? { face: m.face } : {}),
      ...(m.caps && m.caps.length > 0 ? { caps: m.caps } : {}),
      ...(m.uid ? { uid: m.uid } : {}),
      ...(m.avatar ? { avatar: m.avatar } : {}),
    };
  }

  #fresh(m, now) {
    const lim = m.uid ? this.accountLimits : this.limits;
    return {
      connId: m.connId,
      id: m.id,
      deviceId: m.deviceId,
      name: m.name,
      face: m.face,
      caps: m.caps,
      uid: m.uid,
      avatar: m.avatar,
      role: m.role,
      pending: !!m.pending,
      joinedAt: m.joinedAt ?? now,
      bs: bucket(lim.state, now),
      bo: bucket(lim.other, now),
      bg: bucket(lim.suggest, now),
      bc: bucket(lim.chat ?? lim.other, now),
      bk: bucket(lim.ctl ?? lim.other, now),
    };
  }

  /** Batas tingkat room: bila host berakun, anggota maksimum dan umur room memakai `accountLimits.room`. Sisanya tetap `limits`. */
  roomLimits() {
    return this.hostUid && this.accountLimits.room ? { ...this.limits, ...this.accountLimits.room } : this.limits;
  }

  /** Batas laju anggota ini: kelas akun bila terverifikasi, selain itu tamu. */
  #limitsOf(member) {
    return member.uid ? this.accountLimits : this.limits;
  }

  #members() {
    return [...this.conns.values()].filter((m) => !m.pending).map((m) => publicMember(m, this.#isMuted(m)));
  }

  /** Dibisukan host? Dicocokkan lewat deviceId ATAU akun, jadi sambung ulang / ganti ponsel tidak melepas bisu. Host tidak pernah dibisukan. */
  #isMuted(m) {
    if (m.role === 'host' || this.muted.length === 0) return false;
    return idKeys(m.deviceId, m.uid).some((k) => this.muted.includes(k));
  }

  #pendingMembers() {
    return [...this.conns.values()].filter((m) => m.pending);
  }

  #hostConn() {
    for (const m of this.conns.values()) if (m.role === 'host' && !m.pending) return m;
    return null;
  }

  /** Daftar yang menunggu, untuk host (pengganti penuh; tanpa diff supaya klien tak perlu menebak). */
  #requestsMsg() {
    return { t: 'requests', list: this.#pendingMembers().map((m) => ({ id: m.id, name: m.name })) };
  }

  #sendRequests(r) {
    const host = this.#hostConn();
    if (host) r.send(host.connId, this.#requestsMsg());
  }

  #remember(list, deviceId, max) {
    const i = list.indexOf(deviceId);
    if (i >= 0) list.splice(i, 1);
    list.push(deviceId);
    while (list.length > max) list.shift();
  }

  #hostPresent() {
    for (const m of this.conns.values()) if (m.role === 'host') return true;
    return false;
  }

  /** Setelah keanggotaan berubah: catat kapan host hilang / kembali. */
  #syncHostPresence(now, r) {
    if (!this.hostEverJoined) return;
    if (this.#hostPresent()) {
      if (this.hostLeftAt !== null) {
        this.hostLeftAt = null;
        r.saveRoom = true;
      }
    } else if (this.hostLeftAt === null) {
      this.hostLeftAt = now;
      r.saveRoom = true;
    }
  }

  #done(r) {
    r.nextDeadline = this.nextDeadline();
    return r;
  }

  /** Waktu paling awal sesuatu perlu terjadi tanpa pesan masuk. */
  nextDeadline() {
    if (this.closed) return null;
    const l = this.roomLimits();
    let d = this.createdAt + l.maxAgeMs;
    if (!this.hostEverJoined) d = Math.min(d, this.createdAt + l.firstHostMs);
    else if (this.hostLeftAt !== null) d = Math.min(d, this.hostLeftAt + l.hostGraceMs);
    for (const m of this.conns.values()) if (m.pending) d = Math.min(d, m.joinedAt + l.pendingMs);
    return d;
  }

  /** Dipanggil dari alarm. Menutup room bila waktunya. */
  tick(now) {
    const r = newResult();
    if (this.closed) return r;
    const l = this.roomLimits();
    let reason = null;
    if (now - this.createdAt >= l.maxAgeMs) reason = 'expired';
    else if (!this.hostEverJoined && now - this.createdAt >= l.firstHostMs) reason = 'expired';
    else if (this.hostEverJoined && this.hostLeftAt !== null && now - this.hostLeftAt >= l.hostGraceMs) reason = 'host_left';
    if (reason) {
      this.#closeRoom(reason, r);
      return this.#done(r);
    }
    // Permintaan gabung yang tidak dijawab host terlalu lama ditolak.
    let expired = false;
    for (const m of [...this.conns.values()]) {
      if (m.pending && now - m.joinedAt >= l.pendingMs) {
        this.conns.delete(m.connId);
        r.send(m.connId, { t: 'closed', reason: 'denied' });
        r.close(m.connId, 1000, 'denied');
        expired = true;
      }
    }
    if (expired) this.#sendRequests(r);
    return this.#done(r);
  }

  #closeRoom(reason, r) {
    for (const connId of this.conns.keys()) {
      r.send(connId, { t: 'closed', reason });
      r.close(connId, 1000, reason);
    }
    this.conns.clear();
    this.closed = true;
    r.wipe = true;
  }

  /** Koneksi terputus (tanpa `bye`). */
  disconnect(connId, now) {
    const r = newResult();
    const gone = this.conns.get(connId);
    if (this.closed || !gone) return this.#done(r);
    this.conns.delete(connId);
    if (gone.pending) {
      this.#sendRequests(r); // tamu yang menunggu pergi: host cukup melihat daftar baru
      return this.#done(r);
    }
    this.#syncHostPresence(now, r);
    r.broadcast(null, { t: 'members', members: this.#members() });
    return this.#done(r);
  }

  /**
   * Satu pesan klien yang sudah lolos `parseClientMessage`.
   * @param {{hostOk?: boolean, auth?: {uid: string, picture?: string}|null, newHostToken?: {token: string, hash: string}}} ctx
   *   hostOk = pembungkus sudah memeriksa `hello.hostToken` terhadap hash room. auth = hasil verifikasi `hello.idToken` oleh
   *   pembungkus (async; null = tamu atau tanpa token; token yang tidak sah sudah ditolak di pembungkus). newHostToken = token baru
   *   (dan hash-nya) yang disiapkan pembungkus untuk pesan `transfer` (hash itu async, logika ini sinkron).
   */
  handle(connId, msg, now, { hostOk = false, auth = null, newHostToken = null } = {}) {
    const r = newResult();
    if (this.closed) {
      r.send(connId, err('bad_code'));
      r.close(connId, 1008, 'bad_code');
      return this.#done(r);
    }
    const member = this.conns.get(connId);
    if (msg.t === 'hello') return this.#hello(connId, member, msg, now, hostOk, auth, r);
    if (!member) {
      r.send(connId, err('forbidden', 'hello_first'));
      r.close(connId, 1008, 'forbidden');
      return this.#done(r);
    }
    // Yang masih menunggu persetujuan hanya boleh menyinkronkan jam dan membatalkan.
    if (member.pending && msg.t !== 'sync' && msg.t !== 'bye') return this.#done(r);
    switch (msg.t) {
      case 'sync':
        if (take(member.bo, this.#limitsOf(member).other, now)) r.send(connId, { t: 'sync', c0: msg.c0, s: now });
        break;
      case 'state':
        this.#state(member, msg.state, now, r);
        break;
      case 'bye':
        this.#bye(member, now, r);
        break;
      case 'ready':
        this.#ready(member, msg, now, r);
        break;
      case 'settings':
        this.#settings(member, msg, now, r);
        break;
      case 'decide':
        this.#decide(member, msg, now, r);
        break;
      case 'kick':
        this.#kick(member, msg, now, r);
        break;
      case 'transfer':
        this.#transfer(member, msg, now, r, newHostToken);
        break;
      case 'chat':
        this.#chat(member, msg, now, r);
        break;
      case 'react':
        this.#react(member, msg, now, r);
        break;
      case 'mute':
        this.#mute(member, msg, now, r);
        break;
      case 'suggest':
        this.#suggest(member, msg, now, r);
        break;
      case 'suggest_reply':
        this.#suggestReply(member, msg, now, r);
        break;
      case 'ctl':
        this.#ctl(member, msg, now, r);
        break;
      case 'newcode': {
        // Pergantian kode butuh panggilan antar-objek (async), jadi dikerjakan pembungkus (`room.js`) lewat
        // `checkNewCode` + `applyNewCode`. Sampai di sini = salah jalur: hanya jawab galat bila pengirimnya bukan host.
        const gate = this.checkNewCode(connId, now);
        if (!gate.ok) return gate.res;
        break;
      }
      default:
        break;
    }
    return this.#done(r);
  }

  #hello(connId, member, msg, now, hostOk, auth, r) {
    if (member) {
      r.send(connId, err('forbidden', 'already_joined'));
      return this.#done(r);
    }
    const uid = auth?.uid;
    const avatar = auth?.picture;
    const keys = idKeys(msg.deviceId, uid);
    // Pemulihan host lewat akun (bagian 17.3): akun yang sama dengan host room, tanpa hostToken (token hanya di memori ponsel,
    // hilang bila app ditutup / ganti ponsel). Hanya bila SAAT INI tidak ada host tersambung, supaya membuka room dari ponsel lain
    // sebagai tamu tidak menendang host yang masih hidup. `hostUid` diganti saat serah host, jadi bekas host tidak bisa merebut balik.
    const recovered = !hostOk && !!uid && this.hostUid === uid && this.#hostConn() === null;
    const asHost = hostOk || recovered;
    // Dikeluarkan host: tidak boleh masuk lagi ke room ini (kecuali sebagai host). Akun dikenali lintas perangkat.
    if (!asHost && this.banned.some((k) => keys.includes(k))) {
      r.send(connId, { t: 'closed', reason: 'kicked' });
      r.close(connId, 1008, 'kicked');
      return this.#done(r);
    }
    // Room "hanya akun" (tahap F): tamu tanpa ID token terverifikasi ditolak. Host (token/pemulihan) tidak terkena.
    if (!asHost && this.accountsOnly && !uid) {
      r.send(connId, { t: 'closed', reason: 'accounts_only' });
      r.close(connId, 1008, 'accounts_only');
      return this.#done(r);
    }
    let previous = null;
    for (const m of this.conns.values()) {
      if (m.deviceId === msg.deviceId) {
        previous = m;
        break;
      }
    }
    const fullMembers = [...this.conns.values()].filter((m) => !m.pending).length;
    const role = asHost ? 'host' : 'guest';
    // Tamu baru saat persetujuan aktif menunggu host. Yang sudah pernah diterima (atau sedang jadi anggota lalu menyambung
    // ulang) langsung masuk.
    const knownMember = this.admitted.some((k) => keys.includes(k)) || (previous !== null && !previous.pending);
    const needsApproval = role === 'guest' && this.approval && !knownMember && this.#hostConn() !== null;
    if (needsApproval) {
      const waiting = this.#pendingMembers().filter((m) => m.deviceId !== msg.deviceId).length;
      if (waiting >= this.limits.maxPending || (!previous && fullMembers >= this.roomLimits().maxMembers)) {
        r.send(connId, err('full'));
        r.close(connId, 1008, 'full');
        return this.#done(r);
      }
      if (previous) {
        this.conns.delete(previous.connId);
        r.close(previous.connId, 1000, 'replaced');
      }
      const waitingMember = this.#fresh(
        { connId, id: previous?.id ?? this.makeId(), deviceId: msg.deviceId, name: msg.name, face: msg.face, caps: msg.caps, uid, avatar, role: 'guest', pending: true },
        now,
      );
      this.conns.set(connId, waitingMember);
      r.touched.push(connId);
      r.send(connId, { t: 'pending' });
      this.#sendRequests(r);
      return this.#done(r);
    }
    if (!previous && fullMembers >= this.roomLimits().maxMembers) {
      r.send(connId, err('full'));
      r.close(connId, 1008, 'full');
      return this.#done(r);
    }
    // Perangkat yang sama masuk lagi (sambung ulang): koneksi lama diganti, id anggota tetap.
    if (previous) {
      this.conns.delete(previous.connId);
      r.close(previous.connId, 1000, 'replaced');
    }
    // Dua host mengaku: yang membawa token cocok menang; host lama dicopot.
    if (role === 'host') {
      for (const m of [...this.conns.values()]) {
        if (m.role === 'host') {
          this.conns.delete(m.connId);
          r.close(m.connId, 1000, 'replaced');
        }
      }
      if (!this.hostEverJoined) {
        this.hostEverJoined = true;
        r.saveRoom = true;
      }
      // Host berakun: catat uid-nya. Tidak pernah dikosongkan di sini (sambung ulang tanpa token karena jaringan jangan menghapus
      // pemulihan); hanya `transfer` yang mengganti pewarisnya.
      if (uid && uid !== this.hostUid) {
        this.hostUid = uid;
        r.saveRoom = true;
      }
    }
    const joined = this.#fresh({ connId, id: previous?.id ?? this.makeId(), deviceId: msg.deviceId, name: msg.name, face: msg.face, caps: msg.caps, uid, avatar, role }, now);
    this.conns.set(connId, joined);
    if (role === 'guest' && !keys.every((k) => this.admitted.includes(k))) {
      for (const k of keys) this.#remember(this.admitted, k, this.limits.maxAdmitted);
      r.saveRoom = true;
    }
    this.#syncHostPresence(now, r);
    r.touched.push(connId);
    r.send(connId, this.#welcomeMsg(joined));
    r.broadcast(connId, { t: 'members', members: this.#members() });
    return this.#done(r);
  }

  /** `welcome` untuk anggota penuh. Host juga mendapat daftar yang sedang menunggu. */
  #welcomeMsg(member) {
    return {
      t: 'welcome',
      you: member.id,
      role: member.role,
      members: this.#members(),
      approval: this.approval,
      accountsOnly: this.accountsOnly,
      chat: this.chat,
      ...(this.chat && this.chatLog.length ? { chatLog: fitLog(this.chatLog.slice(-(this.limits.chatLog ?? 20)).map(({ t, ...line }) => line), CHAT_WELCOME_BUDGET) } : {}),
      guestControl: this.guestControl,
      guestRequests: this.guestRequests,
      title: this.roomTitle,
      isPublic: this.isPublic,
      caps: SERVER_CAPS,
      ...(member.role === 'host' ? { requests: this.#requestsMsg().list } : {}),
      ...(this.state ? { state: this.state } : {}),
    };
  }

  /** Pending -> anggota penuh. Dipanggil saat host menyetujui atau persetujuan dimatikan. */
  #admit(waiting, now, r) {
    waiting.pending = false;
    for (const k of idKeys(waiting.deviceId, waiting.uid)) this.#remember(this.admitted, k, this.limits.maxAdmitted);
    r.saveRoom = true;
    r.touched.push(waiting.connId);
    r.send(waiting.connId, this.#welcomeMsg(waiting));
    r.broadcast(waiting.connId, { t: 'members', members: this.#members() });
  }

  #deny(waiting, r, reason = 'denied') {
    this.conns.delete(waiting.connId);
    r.send(waiting.connId, { t: 'closed', reason });
    r.close(waiting.connId, 1000, reason);
  }

  #settings(member, msg, now, r) {
    if (!can(member, 'settings')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    let changed = false;
    if (typeof msg.approval === 'boolean' && this.approval !== msg.approval) {
      this.approval = msg.approval;
      changed = true;
      if (!this.approval) {
        // Persetujuan dimatikan: yang menunggu langsung diterima selama masih muat; sisanya ditolak (`full`).
        for (const waiting of this.#pendingMembers()) {
          const fullMembers = [...this.conns.values()].filter((m) => !m.pending).length;
          if (fullMembers >= this.roomLimits().maxMembers) this.#deny(waiting, r, 'full');
          else this.#admit(waiting, now, r);
        }
        this.#sendRequests(r);
      }
    }
    if (typeof msg.accountsOnly === 'boolean' && this.accountsOnly !== msg.accountsOnly) {
      // Hanya host berakun yang boleh menyalakan (tamu tidak bisa mengunci diri sendiri dari room-nya). Mematikan selalu boleh.
      if (msg.accountsOnly && !member.uid) {
        r.send(member.connId, err('need_account'));
      } else {
        this.accountsOnly = msg.accountsOnly;
        changed = true;
        if (this.accountsOnly) {
          // Yang sudah di dalam tanpa akun dikeluarkan (bukan masuk daftar larangan: boleh kembali setelah login / saat dimatikan).
          let left = false;
          for (const m of [...this.conns.values()]) {
            if (m.role === 'host' || m.uid) continue;
            this.conns.delete(m.connId);
            r.send(m.connId, { t: 'closed', reason: 'accounts_only' });
            r.close(m.connId, 1000, 'accounts_only');
            left = !m.pending ? true : left;
          }
          this.#sendRequests(r);
          if (left) r.broadcast(null, { t: 'members', members: this.#members() });
        }
      }
    }
    // Nama room + tampil di Active rooms (host, setelah room dibuat). Satu jatah laju untuk keduanya: direktori ikut diperbarui
    // tiap perubahan, jadi pesan berlebih dibuang.
    if ((msg.title !== undefined || typeof msg.isPublic === 'boolean') && take(member.bo, this.#limitsOf(member).other, now)) {
      if (msg.title !== undefined) {
        const title = cleanRoomText(msg.title, 80);
        if (title !== this.roomTitle) {
          this.roomTitle = title;
          changed = true;
        }
      }
      if (typeof msg.isPublic === 'boolean' && this.isPublic !== msg.isPublic) {
        this.isPublic = msg.isPublic;
        changed = true;
      }
    }
    // Izin tamu: kontrol musik dan request lagu. Dibaca langsung oleh #ctl / #suggest, jadi berlaku seketika.
    if ((typeof msg.guestControl === 'boolean' || typeof msg.guestRequests === 'boolean') && take(member.bo, this.#limitsOf(member).other, now)) {
      if (typeof msg.guestControl === 'boolean' && this.guestControl !== msg.guestControl) {
        this.guestControl = msg.guestControl;
        changed = true;
      }
      if (typeof msg.guestRequests === 'boolean' && this.guestRequests !== msg.guestRequests) {
        this.guestRequests = msg.guestRequests;
        changed = true;
      }
    }
    // Obrolan room: host menyalakan/mematikan. Mati = riwayat dibuang.
    if (typeof msg.chat === 'boolean' && this.chat !== msg.chat) {
      this.chat = msg.chat;
      if (!this.chat) {
        this.chatLog = [];
        this.chatUid.clear();
        this.chatSeq = 0;
      }
      changed = true;
    }
    if (!changed) return;
    r.saveRoom = true;
    r.broadcast(null, { t: 'settings', approval: this.approval, accountsOnly: this.accountsOnly, chat: this.chat, title: this.roomTitle, isPublic: this.isPublic, guestControl: this.guestControl, guestRequests: this.guestRequests });
  }

  /**
   * Host meminta kode baru. Langkah 1 (sinkron): boleh atau tidak. Langkah 2 (async, di `room.js`): mencari kode bebas dan
   * mendaftarkannya. Langkah 3: `applyNewCode`. Jeda 5 dtk antarpergantian; terlalu cepat = dibuang diam-diam (bukan galat fatal).
   * @returns {{ok: true} | {ok: false, res: object}}
   */
  checkNewCode(connId, now) {
    const r = newResult();
    const member = this.conns.get(connId);
    if (this.closed || !member || member.pending) return { ok: false, res: this.#done(r) };
    if (!can(member, 'newcode')) {
      r.send(connId, err('forbidden'));
      return { ok: false, res: this.#done(r) };
    }
    if (now - this.lastCodeAt < NEW_CODE_COOLDOWN_MS) return { ok: false, res: this.#done(r) };
    return { ok: true };
  }

  /** Kode baru sudah terdaftar: kabari semua anggota yang sudah masuk (mereka memperbarui kode untuk sambung ulang & undangan). */
  applyNewCode(code, now) {
    const r = newResult();
    this.lastCodeAt = now;
    r.saveRoom = true;
    r.broadcast(null, { t: 'code', code });
    return this.#done(r);
  }

  #decide(member, msg, now, r) {
    if (!can(member, 'decide')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    const waiting = this.#pendingMembers().find((m) => m.id === msg.id);
    if (!waiting) {
      this.#sendRequests(r); // sudah pergi / sudah diputuskan: sinkronkan daftar host
      return;
    }
    if (!msg.allow) {
      this.#deny(waiting, r);
    } else {
      const fullMembers = [...this.conns.values()].filter((m) => !m.pending).length;
      if (fullMembers >= this.roomLimits().maxMembers) this.#deny(waiting, r, 'full');
      else this.#admit(waiting, now, r);
    }
    this.#sendRequests(r);
  }

  #kick(member, msg, now, r) {
    if (!can(member, 'kick')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    const target = [...this.conns.values()].find((m) => m.id === msg.id && !m.pending && m.role !== 'host');
    if (!target) return;
    this.conns.delete(target.connId);
    for (const k of idKeys(target.deviceId, target.uid)) this.#remember(this.banned, k, this.limits.maxBanned);
    r.saveRoom = true;
    r.send(target.connId, { t: 'closed', reason: 'kicked' });
    r.close(target.connId, 1000, 'kicked');
    r.broadcast(null, { t: 'members', members: this.#members() });
  }

  /**
   * Host menyerahkan peran ke tamu lain. Token host LAMA dicabut: `hostTokenHash` diganti dengan hash token baru yang
   * hanya dikirim ke host baru. Host lama menjadi tamu biasa dan tidak bisa merebut kembali tanpa diserahi.
   */
  #transfer(member, msg, now, r, fresh) {
    if (!can(member, 'transfer')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    const target = [...this.conns.values()].find((m) => m.id === msg.id && !m.pending && m.role === 'guest');
    if (!target || !fresh?.token || !fresh?.hash) return;
    // Host baru tidak boleh tetap bisu (host tidak pernah dibisukan): lepas bisunya.
    const targetKeys = idKeys(target.deviceId, target.uid);
    this.muted = this.muted.filter((k) => !targetKeys.includes(k));
    target.role = 'host';
    member.role = 'guest';
    this.hostTokenHash = fresh.hash;
    this.hostUid = target.uid ?? null; // pewaris pemulihan host ikut pindah ke host baru
    r.saveRoom = true;
    r.touched.push(target.connId, member.connId);
    r.send(target.connId, { t: 'role', role: 'host', hostToken: fresh.token, seq: this.lastSeq });
    r.send(member.connId, { t: 'role', role: 'guest', seq: this.lastSeq });
    r.broadcast(null, { t: 'members', members: this.#members() });
    // Daftar yang menunggu pindah bersama peran host.
    r.send(member.connId, { t: 'requests', list: [] });
    r.send(target.connId, this.#requestsMsg());
  }

  /**
   * Host membisukan/melepas bisu satu anggota. Dibisukan = tidak bisa mengirim obrolan atau reaksi (dijawab `err muted`, tidak fatal);
   * tetap bisa membaca dan tetap mendengarkan musik. Disimpan di snapshot dan dikunci ke identitas (perangkat + akun), bukan koneksi.
   */
  #mute(member, msg, now, r) {
    if (!can(member, 'mute')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    const target = [...this.conns.values()].find((m) => m.id === msg.id && !m.pending && m.role !== 'host');
    if (!target) return;
    const was = this.#isMuted(target);
    if (was === msg.muted) return;
    const keys = idKeys(target.deviceId, target.uid);
    if (msg.muted) {
      for (const k of keys) this.#remember(this.muted, k, MAX_MUTED);
    } else {
      this.muted = this.muted.filter((k) => !keys.includes(k));
    }
    r.saveRoom = true;
    r.broadcast(null, { t: 'members', members: this.#members() });
  }

  /**
   * Obrolan room: teks, satu tautan https (jenis gambar/tautan ditentukan server, lihat `cleanChatLink`), dan balasan ke pesan lain.
   * Hanya anggota BERAKUN yang boleh menulis; tamu membaca. Tamu yang mencoba dijawab `need_account` (kode yang sudah dianggap
   * tidak fatal oleh klien). Yang dibisukan host dijawab `muted`; kelebihan laju `rate`.
   * Balasan: `msg.reply` = `mid` pesan yang dibalas. Kutipan (`re`) disalin dari pesan asli di server; bila pesannya sudah
   * terpotong dari riwayat, pesan tetap terkirim tanpa kutipan. Pesan disiarkan ke SEMUA anggota penuh (termasuk pengirim);
   * [CHAT_INDEX] terakhir disimpan di memori (20 terakhir dikirim ke anggota baru).
   */
  #chat(member, msg, now, r) {
    if (!this.chat) {
      r.send(member.connId, err('chat_off'));
      return;
    }
    if (!member.uid) {
      r.send(member.connId, err('need_account'));
      return;
    }
    if (this.#isMuted(member)) {
      r.send(member.connId, err('muted'));
      return;
    }
    if (!take(member.bc, this.#limitsOf(member).chat ?? this.#limitsOf(member).other, now)) {
      r.send(member.connId, err('rate'));
      return;
    }
    const text = typeof msg.text === 'string' ? msg.text : '';
    const att = msg.att ?? null;
    if (!text && !att) return; // teks atau tautan wajib ada
    const ref = msg.reply ? findLine(this.chatLog, msg.reply) : null;
    this.chatSeq += 1;
    const mid = newMessageId(this.chatSeq, randomHex8());
    const line = {
      t: 'chat',
      n: this.chatSeq,
      mid,
      from: member.id,
      name: member.name,
      text,
      ...(att ? { att } : {}),
      ...(ref ? { re: quoteOf(ref) } : {}),
      ts: now,
    };
    this.chatLog.push(line);
    this.chatUid.set(mid, member.uid);
    while (this.chatLog.length > CHAT_INDEX) this.chatUid.delete(this.chatLog.shift().mid);
    r.broadcast(null, line);
    this.#queueChatPush(member, pushPreview(text, att), now, r, ref ? this.chatUid.get(ref.mid) : null);
  }

  /**
   * Push pesan chat untuk anggota BERAKUN lain di room (tamu tanpa akun tidak punya token). Tidak tahu siapa yang sedang melihat
   * layar: klien membuang push saat app tampil. Cooldown per penerima, anggaran per jam, dan maksimum penerima per pesan.
   * [replyUid] = akun pemilik pesan yang dibalas: ia tidak terkena cooldown (balasan langsung ke dirinya layak sampai) dan
   * didahulukan, tetapi tetap memakai anggaran per jam.
   */
  #queueChatPush(sender, text, now, r, replyUid = null) {
    if (now - this.chatPushWin.start >= CHAT_PUSH.windowMs) this.chatPushWin = { start: now, count: 0 };
    const budget = CHAT_PUSH.perHour - this.chatPushWin.count;
    if (budget <= 0) return;
    const uids = [];
    for (const m of this.conns.values()) {
      if (m.pending || !m.uid || m.uid === sender.uid || uids.includes(m.uid)) continue;
      const last = this.chatPushAt.get(m.uid);
      const direct = replyUid !== null && m.uid === replyUid;
      if (!direct && last !== undefined && now - last < CHAT_PUSH.cooldownMs) continue;
      if (direct) uids.unshift(m.uid);
      else uids.push(m.uid);
    }
    const chosen = uids.slice(0, Math.min(CHAT_PUSH.maxUids, budget));
    if (!chosen.length) return;
    for (const u of chosen) this.chatPushAt.set(u, now);
    this.chatPushWin.count += chosen.length;
    if (this.chatPushAt.size > 64) for (const [u, ts] of this.chatPushAt) if (now - ts >= CHAT_PUSH.cooldownMs) this.chatPushAt.delete(u);
    r.pushes.push({ uids: chosen, fromName: sender.name, text, roomTitle: this.roomTitle });
  }

  /** Reaksi belum ada di versi sederhana. */
  #react(member, msg, now, r) {
    r.send(member.connId, err('chat_off'));
  }

  /** Tamu meminta host mengatur pemutar. Hanya bila room dibuat dengan "semua bisa mengontrol musik"; host yang menjalankan. */
  #ctl(member, msg, now, r) {
    if (!can(member, 'ctl') || !this.guestControl) {
      r.send(member.connId, err('forbidden', 'guest_control_off'));
      return;
    }
    if (!take(member.bk, this.#limitsOf(member).ctl ?? this.#limitsOf(member).other, now)) return;
    const host = this.#hostConn();
    if (!host) return;
    r.send(host.connId, { t: 'ctl', from: member.id, name: member.name, act: msg.act, ...(msg.pos !== undefined ? { pos: msg.pos } : {}) });
  }

  #suggest(member, msg, now, r) {
    if (!can(member, 'suggest')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    if (!this.guestRequests) {
      r.send(member.connId, { t: 'suggest_result', sid: msg.sid, accept: false });
      return;
    }
    if (!take(member.bg, this.#limitsOf(member).suggest, now)) {
      r.send(member.connId, { t: 'suggest_result', sid: msg.sid, accept: false });
      return;
    }
    const host = this.#hostConn();
    if (!host) {
      r.send(member.connId, { t: 'suggest_result', sid: msg.sid, accept: false });
      return;
    }
    const out = { t: 'suggestion', sid: msg.sid, from: member.id, name: member.name, track: msg.track };
    if (msg.tracks) out.tracks = msg.tracks;
    if (msg.label) out.label = msg.label;
    r.send(host.connId, out);
  }

  #suggestReply(member, msg, now, r) {
    if (!can(member, 'suggest_reply')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    const target = [...this.conns.values()].find((m) => m.id === msg.to && !m.pending);
    if (target) r.send(target.connId, { t: 'suggest_result', sid: msg.sid, accept: msg.accept });
  }

  #state(member, st, now, r) {
    if (!can(member, 'state')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    if (!take(member.bs, this.#limitsOf(member).state, now)) return; // kelebihan: dibuang
    if (st.seq <= this.lastSeq) return; // basi/ganda
    this.lastSeq = st.seq;

    const prev = this.state;
    const merged = { seq: st.seq, track: st.track, playing: st.playing, posMs: st.posMs, s: now };
    if (st.hs !== undefined) merged.hs = st.hs;
    // Volume host: bila host tak mengirim (mati/klien lama), nilai lama dihapus supaya tamu baru tidak memakai volume basi.
    if (st.vol !== undefined) merged.vol = st.vol;
    // Antrean/urutan/mode hanya dikirim host saat berubah; yang tidak dikirim dianggap tetap.
    const queue = st.queue ?? prev?.queue;
    if (queue) merged.queue = queue;
    const index = st.index ?? prev?.index;
    if (queue && index !== undefined && index < queue.length) merged.index = index;
    const repeat = st.repeat ?? prev?.repeat;
    if (repeat !== undefined) merged.repeat = repeat;
    const shuffle = st.shuffle ?? prev?.shuffle;
    if (shuffle !== undefined) merged.shuffle = shuffle;

    // Tulis ke SQL hanya untuk perubahan yang berarti; koreksi rutin (heartbeat 20-30 dtk) cukup di memori.
    const expected = prev ? (prev.playing ? prev.posMs + (now - prev.s) : prev.posMs) : 0;
    r.saveRoom =
      r.saveRoom ||
      !prev ||
      prev.track?.id !== merged.track?.id ||
      prev.playing !== merged.playing ||
      st.queue !== undefined ||
      prev.index !== merged.index ||
      Math.abs(merged.posMs - expected) > this.limits.seekJumpMs;
    this.state = merged;

    // Siaran memakai pesan host apa adanya (+ cap server), bukan state gabungan.
    r.broadcast(member.connId, { t: 'state', ...st, s: now });
  }

  /** Mulai bareng: tamu siap memutar `tid`. Hanya host yang perlu tahu; bukan siaran. Dibatasi seperti pesan biasa. */
  #ready(member, msg, now, r) {
    if (!can(member, 'ready')) return;
    if (!take(member.bo, this.#limitsOf(member).other, now)) return;
    const host = this.#hostConn();
    if (host) r.send(host.connId, { t: 'ready', tid: msg.tid, from: member.id });
  }

  #bye(member, now, r) {
    if (member.pending) {
      this.conns.delete(member.connId);
      r.close(member.connId, 1000, 'bye');
      this.#sendRequests(r);
      return;
    }
    if (can(member, 'close_room')) {
      this.#closeRoom('host_left', r);
      return;
    }
    this.conns.delete(member.connId);
    r.close(member.connId, 1000, 'bye');
    this.#syncHostPresence(now, r);
    r.broadcast(null, { t: 'members', members: this.#members() });
  }
}
