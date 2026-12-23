import { MAX_MEMBERS, MAX_PENDING, MAX_QUOTE, SERVER_CAPS, publicMember } from './protocol.js';
import { findLine, fitLog, newMessageId, pushPreview, quoteOf, randomHex8 } from './chat-lines.js';

export const LIMITS = {
  guest: {
    maxMembers: MAX_MEMBERS,
    state: { perSec: 5, burst: 5 },
    other: { perSec: 2, burst: 6 },
    hostGraceMs: 60_000,
    firstHostMs: 600_000,
    aloneMs: 600_000,
    seekJumpMs: 2_000,
    suggest: { perSec: 0.2, burst: 3 },
    ctl: { perSec: 2, burst: 6 },
    maxPending: MAX_PENDING,
    pendingMs: 120_000,
    maxAdmitted: 200,
    maxBanned: 32,
    chat: { perSec: 0.5, burst: 4 },
    chatLog: 20,
  },
  account: {
    state: { perSec: 5, burst: 5 },
    other: { perSec: 2, burst: 6 },
    suggest: { perSec: 0.5, burst: 5 },
    ctl: { perSec: 2, burst: 6 },
    chat: { perSec: 0.5, burst: 4 },
    room: { maxMembers: MAX_MEMBERS },
  },
};

export const CHAT_PUSH = { cooldownMs: 60_000, perHour: 120, windowMs: 3_600_000, maxUids: 8 };

const NEW_CODE_COOLDOWN_MS = 5_000;
const MAX_MUTED = 32;
export const CHAT_WELCOME_BUDGET = 6_000;
export const CHAT_INDEX = 200;

const idKeys = (deviceId, uid) => (uid ? [deviceId, `u:${uid}`] : [deviceId]);

const err = (code, msg) => ({ t: 'err', code, ...(msg ? { msg } : {}) });

function bucket(cfg, now) {
  return { n: cfg.burst, t: now };
}

function take(b, cfg, now) {
  const elapsed = Math.max(0, now - b.t) / 1000;
  b.n = Math.min(cfg.burst, b.n + elapsed * cfg.perSec);
  b.t = now;
  if (b.n < 1) return false;
  b.n -= 1;
  return true;
}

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
    pushes: [],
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
    this.guestControl = guestControl === true;
    this.guestRequests = guestRequests !== false;
    this.hostUid = null;
    this.conns = new Map();
    this.state = null;
    this.lastSeq = -1;
    this.hostEverJoined = false;
    this.hostLeftAt = null;
    this.aloneSince = null;
    this.closed = false;
    this.approval = false;
    this.chat = true;
    this.chatLog = [];
    this.chatUid = new Map();
    this.chatSeq = 0;
    this.chatPushAt = new Map();
    this.chatPushWin = { start: 0, count: 0 };
    this.muted = [];
    this.accountsOnly = false;
    this.admitted = [];
    this.banned = [];
    this.lastCodeAt = 0;
  }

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
    r.aloneSince = snap.aloneSince ?? null;
    r.approval = snap.approval === true;
    r.accountsOnly = snap.accountsOnly === true;
    r.chat = snap.chat !== false;
    r.admitted = Array.isArray(snap.admitted) ? snap.admitted.filter((d) => typeof d === 'string') : [];
    r.banned = Array.isArray(snap.banned) ? snap.banned.filter((d) => typeof d === 'string') : [];
    r.muted = Array.isArray(snap.muted) ? snap.muted.filter((d) => typeof d === 'string') : [];
    for (const m of members) r.conns.set(m.connId, r.#fresh(m, now));
    return r;
  }

  publicSummary(code) {
    if (!this.isPublic) return null;
    const members = [...this.conns.values()].filter((m) => !m.pending);
    const host = members.find((m) => m.role === 'host');
    if (!host) return null;
    const track = this.state?.track;
    const title = this.roomTitle || (typeof track?.title === 'string' && track.title.trim()
      ? track.title.trim().slice(0, 80)
      : 'Dengar bersama');
    const trackCover = typeof track?.cover === 'string' && track.cover.startsWith('https://') ? track.cover.slice(0, 2048) : '';
    const cover = this.roomCoverUrl || trackCover;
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
      aloneSince: this.aloneSince,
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

  isJoined(connId) {
    const m = this.conns.get(connId);
    return !!m && !m.pending;
  }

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
      ...(m.fid ? { fid: m.fid } : {}),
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
      fid: m.fid,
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

  roomLimits() {
    return this.hostUid && this.accountLimits.room ? { ...this.limits, ...this.accountLimits.room } : this.limits;
  }

  #limitsOf(member) {
    return member.uid ? this.accountLimits : this.limits;
  }

  #members() {
    return [...this.conns.values()].filter((m) => !m.pending).map((m) => publicMember(m, this.#isMuted(m)));
  }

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

  // Waktu sejak host tinggal sendirian. Permintaan gabung yang menunggu dihitung sebagai ada tamu.
  #syncAlone(now, r) {
    if (this.closed || !this.hostEverJoined) return;
    const hasGuest = [...this.conns.values()].some((m) => m.role !== 'host');
    if (hasGuest === (this.aloneSince === null)) return;
    this.aloneSince = hasGuest ? null : now;
    r.saveRoom = true;
    r.nextDeadline = this.nextDeadline();
  }

  #done(r) {
    r.nextDeadline = this.nextDeadline();
    return r;
  }

  nextDeadline() {
    if (this.closed) return null;
    const l = this.roomLimits();
    // Room tidak punya umur maksimum: hanya ditutup kalau host tidak pernah masuk atau pergi.
    let d = Infinity;
    if (!this.hostEverJoined) d = Math.min(d, this.createdAt + l.firstHostMs);
    else if (this.hostLeftAt !== null) d = Math.min(d, this.hostLeftAt + l.hostGraceMs);
    if (this.aloneSince !== null) d = Math.min(d, this.aloneSince + l.aloneMs);
    for (const m of this.conns.values()) if (m.pending) d = Math.min(d, m.joinedAt + l.pendingMs);
    return Number.isFinite(d) ? d : null;
  }

  tick(now) {
    const r = this.#tick(now);
    this.#syncAlone(now, r);
    return r;
  }

  #tick(now) {
    const r = newResult();
    if (this.closed) return r;
    const l = this.roomLimits();
    let reason = null;
    if (!this.hostEverJoined && now - this.createdAt >= l.firstHostMs) reason = 'expired';
    else if (this.hostEverJoined && this.hostLeftAt !== null && now - this.hostLeftAt >= l.hostGraceMs) reason = 'host_left';
    else if (this.aloneSince !== null && now - this.aloneSince >= l.aloneMs) reason = 'expired';
    if (reason) {
      this.#closeRoom(reason, r);
      return this.#done(r);
    }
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

  disconnect(connId, now) {
    const r = this.#disconnect(connId, now);
    this.#syncAlone(now, r);
    return r;
  }

  #disconnect(connId, now) {
    const r = newResult();
    const gone = this.conns.get(connId);
    if (this.closed || !gone) return this.#done(r);
    this.conns.delete(connId);
    if (gone.pending) {
      this.#sendRequests(r);
      return this.#done(r);
    }
    this.#syncHostPresence(now, r);
    r.broadcast(null, { t: 'members', members: this.#members() });
    return this.#done(r);
  }

  handle(connId, msg, now, opts = {}) {
    const r = this.#handle(connId, msg, now, opts);
    this.#syncAlone(now, r);
    return r;
  }

  #handle(connId, msg, now, { hostOk = false, auth = null, newHostToken = null } = {}) {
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
    const recovered = !hostOk && !!uid && this.hostUid === uid && this.#hostConn() === null;
    const asHost = hostOk || recovered;
    if (!asHost && this.banned.some((k) => keys.includes(k))) {
      r.send(connId, { t: 'closed', reason: 'kicked' });
      r.close(connId, 1008, 'kicked');
      return this.#done(r);
    }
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
        { connId, id: previous?.id ?? this.makeId(), deviceId: msg.deviceId, name: msg.name, face: msg.face, caps: msg.caps, uid, fid: auth?.fid, avatar, role: 'guest', pending: true },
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
    if (previous) {
      this.conns.delete(previous.connId);
      r.close(previous.connId, 1000, 'replaced');
    }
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
      if (uid && uid !== this.hostUid) {
        this.hostUid = uid;
        r.saveRoom = true;
      }
    }
    const joined = this.#fresh({ connId, id: previous?.id ?? this.makeId(), deviceId: msg.deviceId, name: msg.name, face: msg.face, caps: msg.caps, uid, fid: auth?.fid, avatar, role }, now);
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
        for (const waiting of this.#pendingMembers()) {
          const fullMembers = [...this.conns.values()].filter((m) => !m.pending).length;
          if (fullMembers >= this.roomLimits().maxMembers) this.#deny(waiting, r, 'full');
          else this.#admit(waiting, now, r);
        }
        this.#sendRequests(r);
      }
    }
    if (typeof msg.accountsOnly === 'boolean' && this.accountsOnly !== msg.accountsOnly) {
      if (msg.accountsOnly && !member.uid) {
        r.send(member.connId, err('need_account'));
      } else {
        this.accountsOnly = msg.accountsOnly;
        changed = true;
        if (this.accountsOnly) {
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
      this.#sendRequests(r);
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

  #transfer(member, msg, now, r, fresh) {
    if (!can(member, 'transfer')) {
      r.send(member.connId, err('forbidden'));
      return;
    }
    const target = [...this.conns.values()].find((m) => m.id === msg.id && !m.pending && m.role === 'guest');
    if (!target || !fresh?.token || !fresh?.hash) return;
    const targetKeys = idKeys(target.deviceId, target.uid);
    this.muted = this.muted.filter((k) => !targetKeys.includes(k));
    target.role = 'host';
    member.role = 'guest';
    this.hostTokenHash = fresh.hash;
    this.hostUid = target.uid ?? null;
    r.saveRoom = true;
    r.touched.push(target.connId, member.connId);
    r.send(target.connId, { t: 'role', role: 'host', hostToken: fresh.token, seq: this.lastSeq });
    r.send(member.connId, { t: 'role', role: 'guest', seq: this.lastSeq });
    r.broadcast(null, { t: 'members', members: this.#members() });
    r.send(member.connId, { t: 'requests', list: [] });
    r.send(target.connId, this.#requestsMsg());
  }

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
    if (!text && !att) return;
    const ref = msg.reply ? findLine(this.chatLog, msg.reply) : null;
    this.chatSeq += 1;
    const mid = newMessageId(this.chatSeq, randomHex8());
    const line = {
      t: 'chat',
      n: this.chatSeq,
      mid,
      from: member.id,
      ...(member.fid ? { fid: member.fid } : {}),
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

  #react(member, msg, now, r) {
    r.send(member.connId, err('chat_off'));
  }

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
    if (!take(member.bs, this.#limitsOf(member).state, now)) return;
    if (st.seq <= this.lastSeq) return;
    this.lastSeq = st.seq;

    const prev = this.state;
    const merged = { seq: st.seq, track: st.track, playing: st.playing, posMs: st.posMs, s: now };
    if (st.hs !== undefined) merged.hs = st.hs;
    if (st.vol !== undefined) merged.vol = st.vol;
    const queue = st.queue ?? prev?.queue;
    if (queue) merged.queue = queue;
    const index = st.index ?? prev?.index;
    if (queue && index !== undefined && index < queue.length) merged.index = index;
    const repeat = st.repeat ?? prev?.repeat;
    if (repeat !== undefined) merged.repeat = repeat;
    const shuffle = st.shuffle ?? prev?.shuffle;
    if (shuffle !== undefined) merged.shuffle = shuffle;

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

    r.broadcast(member.connId, { t: 'state', ...st, s: now });
  }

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
