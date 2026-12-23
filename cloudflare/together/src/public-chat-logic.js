import { findLine, fitLog, newMessageId, quoteOf, randomHex8 } from './chat-lines.js';
import { normalizeRoomCode } from './protocol.js';

const ROOM_LINK = /(?:https:\/\/[^\s/]+|(?:aurely|aurely):\/)\/t\/([a-z2-9]{6})(?![a-z0-9])/i;

export function roomCodeOf(text, att) {
  const m = ROOM_LINK.exec(`${att?.url ?? ''} ${text ?? ''}`);
  return m ? normalizeRoomCode(m[1]) : null;
}

export const PCHAT = {
  maxConns: 200,
  perUid: 3,
  history: 100,
  welcomeLog: 50,
  ttlMs: 24 * 3_600_000,
  rate: { perSec: 1 / 3, burst: 3 },
  dupMs: 30_000,
  roomShareMs: 120_000,
  maxRoomMarks: 500,
  maxBuckets: 500,
  reportsPerHour: 10,
  maxReportMarks: 2000,
  profileEveryMs: 15_000,
  maxProfiles: 5000,
  pgetRate: { perSec: 1, burst: 8 },
  welcomeBudget: 12_000,
};

const err = (code, msg) => ({ t: 'err', code, ...(msg ? { msg } : {}) });

function take(b, cfg, now) {
  const elapsed = Math.max(0, now - b.t) / 1000;
  b.n = Math.min(cfg.burst, b.n + elapsed * cfg.perSec);
  b.t = now;
  if (b.n < 1) return false;
  b.n -= 1;
  return true;
}

export class PublicChatLogic {
  constructor({ makeId, log = [], profiles = [], config = PCHAT }) {
    this.makeId = makeId;
    this.cfg = config;
    this.log = log.slice(-config.history);
    this.seq = this.log.reduce((max, l) => Math.max(max, l.n ?? 0), 0);
    this.conns = new Map();
    this.buckets = new Map();
    this.reportMarks = new Set();
    this.reportBuckets = new Map();
    this.profiles = new Map(profiles.filter((p) => p?.id).map((p) => [p.id, p]));
    this.profileMarks = new Map();
    this.pgetBuckets = new Map();
    this.roomShares = new Map();
  }

  restoreMembers(list) {
    for (const m of list) if (m?.connId && m.joined) this.conns.set(m.connId, { connId: m.connId, id: m.id, name: m.name, uid: m.uid, acct: !!m.uid, avatar: m.avatar, joinedAt: m.joinedAt ?? 0 });
  }

  isJoined(connId) {
    return this.conns.has(connId);
  }

  attachmentOf(connId) {
    const m = this.conns.get(connId);
    return m ? { connId, joined: true, id: m.id, name: m.name, uid: m.uid, joinedAt: m.joinedAt, ...(m.avatar ? { avatar: m.avatar } : {}) } : null;
  }

  online() {
    return this.conns.size;
  }

  static #result() {
    const r = {
      effects: [],
      touched: [],
      saved: [],
      reports: [],
      profiles: [],
      removed: [],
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

  handle(connId, msg, now, { auth = null, fid = null } = {}) {
    const r = PublicChatLogic.#result();
    const member = this.conns.get(connId);
    switch (msg.t) {
      case 'hello':
        this.#hello(connId, member, msg, now, auth, fid, r);
        break;
      case 'chat':
        if (member) this.#chat(member, msg, now, r);
        break;
      case 'report':
        if (member) this.#report(member, msg, now, r);
        break;
      case 'profile':
        if (member) this.#profile(member, msg, now, r);
        break;
      case 'pget':
        if (member) this.#pget(member, msg, now, r);
        break;
      case 'bye':
        if (member) return this.disconnect(connId, now);
        break;
      default:
        break;
    }
    return r;
  }

  #hello(connId, member, msg, now, auth, fid, r) {
    if (member) {
      r.send(connId, err('forbidden', 'already_joined'));
      return;
    }
    if (this.conns.size >= this.cfg.maxConns) {
      r.send(connId, err('full'));
      r.close(connId, 1008, 'full');
      return;
    }
    const uid = auth?.uid ?? null;
    if (uid) {
      const mine = [...this.conns.values()].filter((m) => m.uid === uid).sort((a, b) => a.joinedAt - b.joinedAt);
      while (mine.length >= this.cfg.perUid) {
        const old = mine.shift();
        this.conns.delete(old.connId);
        r.send(old.connId, { t: 'closed', reason: 'replaced' });
        r.close(old.connId, 1000, 'replaced');
      }
    }
    const id = uid && fid ? fid : this.makeId();
    const joined = { connId, id, name: msg.name, uid, acct: !!uid, joinedAt: now, ...(auth?.picture ? { avatar: auth.picture } : {}) };
    this.conns.set(connId, joined);
    r.touched.push(connId);
    const cutoff = now - this.cfg.ttlMs;
    const log = fitLog(this.log.filter((l) => l.ts >= cutoff).slice(-this.cfg.welcomeLog), this.cfg.welcomeBudget);
    r.send(connId, { t: 'pwelcome', you: id, acct: !!uid, online: this.online(), log });
    r.broadcast(connId, { t: 'online', n: this.online() });
  }

  #chat(member, msg, now, r) {
    if (!member.uid) {
      r.send(member.connId, err('need_account'));
      return;
    }
    const text = typeof msg.text === 'string' ? msg.text : '';
    const att = msg.att ?? null;
    if (!text && !att) return;
    let b = this.buckets.get(member.uid);
    if (!b) {
      b = { n: this.cfg.rate.burst, t: now, lastText: '', lastAt: 0 };
      this.buckets.set(member.uid, b);
      this.#pruneBuckets(now);
    }
    if (!take(b, this.cfg.rate, now)) {
      r.send(member.connId, err('rate'));
      return;
    }
    const sig = `${text}\u0000${att?.url ?? ''}`;
    if (sig === b.lastText && now - b.lastAt < this.cfg.dupMs) {
      r.send(member.connId, err('rate'));
      return;
    }
    const roomCode = roomCodeOf(text, att);
    if (roomCode) {
      const last = this.roomShares.get(roomCode);
      if (last !== undefined && now - last < this.cfg.roomShareMs) {
        r.send(member.connId, err('room_rate'));
        return;
      }
      if (this.roomShares.size >= this.cfg.maxRoomMarks) {
        for (const [k, t] of this.roomShares) if (now - t >= this.cfg.roomShareMs) this.roomShares.delete(k);
        if (this.roomShares.size >= this.cfg.maxRoomMarks) this.roomShares.clear();
      }
      this.roomShares.set(roomCode, now);
    }
    b.lastText = sig;
    b.lastAt = now;
    const ref = msg.reply ? findLine(this.log, msg.reply) : null;
    this.seq += 1;
    const line = {
      t: 'chat',
      n: this.seq,
      mid: newMessageId(this.seq, randomHex8()),
      from: member.id,
      name: member.name,
      text,
      ...(member.avatar ? { avatar: member.avatar } : {}),
      ...(att ? { att } : {}),
      ...(ref ? { re: quoteOf(ref) } : {}),
      ts: now,
    };
    this.log.push(line);
    if (this.log.length > this.cfg.history) this.log.splice(0, this.log.length - this.cfg.history);
    r.saved.push(line);
    r.broadcast(null, line);
  }

  #report(member, msg, now, r) {
    if (!member.uid) {
      r.send(member.connId, err('need_account'));
      return;
    }
    const line = findLine(this.log, msg.mid);
    if (!line || line.from === member.id) return;
    const mark = `${member.uid}|${line.mid}`;
    if (this.reportMarks.has(mark)) return;
    let b = this.reportBuckets.get(member.uid);
    if (!b || now - b.since >= 3_600_000) {
      b = { count: 0, since: now };
      this.reportBuckets.set(member.uid, b);
    }
    if (b.count >= this.cfg.reportsPerHour) return;
    b.count += 1;
    if (this.reportMarks.size >= this.cfg.maxReportMarks) this.reportMarks.clear();
    this.reportMarks.add(mark);
    r.reports.push({ ts: now, mid: line.mid, from: line.from, name: line.name, text: line.text, ...(line.att ? { att: line.att.url } : {}), by: member.id, byName: member.name });
    r.send(member.connId, { t: 'reported', mid: line.mid });
  }

  #profile(member, msg, now, r) {
    if (!member.uid) {
      r.send(member.connId, err('need_account'));
      return;
    }
    const last = this.profileMarks.get(member.uid);
    if (last !== undefined && now - last < this.cfg.profileEveryMs) return;
    if (this.profileMarks.size >= this.cfg.maxBuckets) this.profileMarks.clear();
    this.profileMarks.set(member.uid, now);
    const { t: _t, ...summary } = msg;
    const prev = this.profiles.get(member.id);
    const rec = {
      id: member.id,
      name: member.name,
      ...(member.avatar ? { avatar: member.avatar } : {}),
      since: prev?.since ?? now,
      updatedAt: now,
      ...summary,
    };
    this.profiles.set(member.id, rec);
    r.profiles.push(rec);
    if (this.profiles.size > this.cfg.maxProfiles) {
      const oldest = [...this.profiles.values()].sort((a, b) => a.updatedAt - b.updatedAt).slice(0, this.profiles.size - this.cfg.maxProfiles);
      for (const p of oldest) {
        this.profiles.delete(p.id);
        r.removed.push(p.id);
      }
    }
  }

  #pget(member, msg, now, r) {
    let b = this.pgetBuckets.get(member.connId);
    if (!b) {
      b = { n: this.cfg.pgetRate.burst, t: now };
      this.pgetBuckets.set(member.connId, b);
    }
    if (!take(b, this.cfg.pgetRate, now)) return;
    const p = this.profiles.get(msg.id);
    if (!p) {
      r.send(member.connId, { t: 'pprofile', id: msg.id, none: true });
      return;
    }
    const { updatedAt: _u, ...pub } = p;
    r.send(member.connId, { t: 'pprofile', ...pub });
  }

  #pruneBuckets(now) {
    if (this.buckets.size <= this.cfg.maxBuckets) return;
    for (const [uid, b] of this.buckets) if (now - b.t >= 60_000) this.buckets.delete(uid);
    if (this.buckets.size > this.cfg.maxBuckets) this.buckets.clear();
  }

  disconnect(connId) {
    const r = PublicChatLogic.#result();
    this.pgetBuckets.delete(connId);
    if (this.conns.delete(connId)) r.broadcast(connId, { t: 'online', n: this.online() });
    return r;
  }
}
