import { DurableObject } from 'cloudflare:workers';
import { verifyFirebaseIdToken } from './auth.js';
import { sendChatPushes } from './chatpush.js';
import { newRoomCode, normalizeRoomCode, parseClientMessage } from './protocol.js';
import { LIMITS, RoomLogic } from './room-logic.js';
import { newHostToken, newShortId, randomBytes, sha256Hex, timingSafeEqual } from './util.js';

const HELLO_DEADLINE_MS = 15_000;
const DIRECTORY_REFRESH_MS = 30_000;
const MAX_SOCKETS = LIMITS.guest.maxMembers * 2;
const ROW = 'room';
const DIRECTORY_KEY = 'public';
const FORWARD = 'forward';
const ALIAS_TTL_MS = 25 * 3_600_000;

function closeWs(ws, code, reason) {
  try {
    ws?.close(code, reason);
  } catch {
  }
}

function sendWs(ws, text) {
  try {
    ws?.send(text);
  } catch {
  }
}

function roleUids(env) {
  return new Set(`${env?.ADMIN_UIDS ?? ''},${env?.COLLAB_UIDS ?? ''}`.split(',').map((s) => s.trim()).filter(Boolean));
}

export function blockedUids(env) {
  const raw = typeof env?.BLOCKED_UIDS === 'string' ? env.BLOCKED_UIDS : '';
  return new Set(raw.split(/[\s,]+/).filter(Boolean));
}

export class Room extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.logic = null;
    this.code = null;
    this.base = null;
    this.forward = null;
    this.alarmAt = null;
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('ping', 'pong'));
    ctx.blockConcurrencyWhile(async () => {
      this.#ensureTable();
      this.#load();
    });
  }

  #ensureTable() {
    this.ctx.storage.sql.exec('CREATE TABLE IF NOT EXISTS kv (k TEXT PRIMARY KEY, v TEXT NOT NULL)');
    this.ctx.storage.sql.exec('CREATE TABLE IF NOT EXISTS room_cover (id INTEGER PRIMARY KEY CHECK (id = 1), mime TEXT NOT NULL, data BLOB NOT NULL)');
  }

  #load() {
    const alias = [...this.ctx.storage.sql.exec('SELECT v FROM kv WHERE k = ?', FORWARD)];
    if (alias.length > 0) this.forward = alias[0].v;
    const rows = [...this.ctx.storage.sql.exec('SELECT v FROM kv WHERE k = ?', ROW)];
    if (rows.length === 0) return;
    let snap;
    try {
      const stored = JSON.parse(rows[0].v);
      this.code = stored.code ?? null;
      this.base = stored.base ?? this.code;
      snap = stored.logic ?? stored;
    } catch {
      return;
    }
    const members = [];
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment();
      if (a?.joined) members.push(a);
    }
    this.logic = RoomLogic.restore(snap, members, { makeId: newShortId });
  }

  #save() {
    if (!this.logic) return;
    this.ctx.storage.sql.exec('INSERT OR REPLACE INTO kv (k, v) VALUES (?, ?)', ROW, JSON.stringify({ code: this.code, base: this.base, logic: this.logic.snapshot() }));
  }

  async #wipe() {
    for (const ws of this.ctx.getWebSockets()) closeWs(ws, 1000, 'closed');
    await this.#removeDirectory();
    await this.#releaseAlias(this.code);
    this.logic = null;
    this.code = null;
    this.base = null;
    this.alarmAt = null;
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
    this.#ensureTable();
  }

  async #publishDirectory() {
    if (!this.logic || !this.code || !this.env.DIRECTORY) return;
    const summary = this.logic.publicSummary(this.code);
    const key = summary ? JSON.stringify(summary) : '';
    const now = Date.now();
    if (key === this.dirKey && (!summary || now - this.dirAt < DIRECTORY_REFRESH_MS)) return;
    this.dirKey = key;
    this.dirAt = now;
    try {
      const stub = this.env.DIRECTORY.get(this.env.DIRECTORY.idFromName(DIRECTORY_KEY));
      if (summary) await stub.upsert(summary);
      else await stub.remove(this.code);
    } catch {
      this.dirKey = undefined;
    }
  }

  async #removeDirectory() {
    this.dirKey = undefined;
    if (!this.code || !this.env.DIRECTORY) return;
    try {
      const stub = this.env.DIRECTORY.get(this.env.DIRECTORY.idFromName(DIRECTORY_KEY));
      await stub.remove(this.code);
    } catch {
    }
  }

  async #releaseAlias(code) {
    if (!code || code === this.base) return;
    try {
      await this.env.ROOM.get(this.env.ROOM.idFromName(code)).releaseAlias();
    } catch {
    }
  }

  async init({ hostTokenHash, code, isPublic = true, roomTitle = "", roomDescription = "", roomCoverUrl = "", coverBase64 = "", guestControl = false, guestRequests = true }) {
    if (this.logic || this.forward) return false;
    this.code = code;
    this.base = code;
    this.logic = new RoomLogic({ hostTokenHash, createdAt: Date.now(), makeId: newShortId, isPublic, roomTitle, roomDescription, roomCoverUrl, guestControl, guestRequests });
    if (coverBase64) {
      const binary = atob(coverBase64);
      if (binary.length > 230_400) { this.logic = null; this.code = null; return false; }
      const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0));
      this.ctx.storage.sql.exec('INSERT OR REPLACE INTO room_cover (id, mime, data) VALUES (1, ?, ?)', 'image/jpeg', bytes);
    }
    this.#save();
    await this.#reschedule();
    await this.#publishDirectory();
    return true;
  }

  async verifyHost(hostToken) {
    if (this.forward) return this.env.ROOM.get(this.env.ROOM.idFromName(this.forward)).verifyHost(hostToken);
    if (!this.logic || typeof hostToken !== 'string' || hostToken.length < 20 || hostToken.length > 64) return null;
    const ok = timingSafeEqual(await sha256Hex(hostToken), this.logic.hostTokenHash);
    return ok ? { title: this.logic.roomTitle || '' } : null;
  }

  async announceRestart(retryMs = 5000) {
    const wait = Math.min(Math.max(Math.trunc(Number(retryMs)) || 5000, 1000), 60_000);
    const text = JSON.stringify({ t: 'restarting', retryMs: wait });
    for (const ws of this.ctx.getWebSockets()) {
      sendWs(ws, text);
      closeWs(ws, 1012, 'restart');
    }
  }

  async claimAlias(target) {
    if (this.logic || this.forward || typeof target !== 'string' || !normalizeRoomCode(target)) return false;
    this.forward = target;
    this.ctx.storage.sql.exec('INSERT OR REPLACE INTO kv (k, v) VALUES (?, ?)', FORWARD, target);
    await this.ctx.storage.setAlarm(Date.now() + ALIAS_TTL_MS);
    return true;
  }

  async releaseAlias() {
    if (!this.forward) return false;
    this.forward = null;
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
    this.#ensureTable();
    return true;
  }

  async fetch(request) {
    const url = new URL(request.url);
    if (this.forward) return this.env.ROOM.get(this.env.ROOM.idFromName(this.forward)).fetch(request);
    if (url.pathname.endsWith('/cover') && request.method === 'GET') {
      if (!this.logic) return new Response('not found', { status: 404 });
      const rows = [...this.ctx.storage.sql.exec('SELECT mime, data FROM room_cover WHERE id = 1')];
      if (!rows.length) return new Response('not found', { status: 404 });
      const data = rows[0].data;
      return new Response(data, { headers: { 'content-type': rows[0].mime, 'cache-control': 'private, max-age=300', 'x-content-type-options': 'nosniff' } });
    }
    if (request.headers.get('Upgrade') !== 'websocket') return new Response('expected websocket', { status: 426 });
    const asked = normalizeRoomCode(url.searchParams.get('code'));
    const staleCode = !!this.logic && !!asked && !!this.code && asked !== this.code;
    const existing = this.ctx.getWebSockets().length;
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server);
    if (!this.logic || staleCode || existing >= MAX_SOCKETS) {
      const code = this.logic && !staleCode ? 'full' : 'bad_code';
      sendWs(server, JSON.stringify({ t: 'err', code }));
      closeWs(server, 1008, code);
      return new Response(null, { status: 101, webSocket: client });
    }
    server.serializeAttachment({ connId: newShortId(), joined: false, acceptedAt: Date.now() });
    await this.#reschedule();
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws, message) {
    if (!this.logic) {
      closeWs(ws, 1008, 'bad_code');
      return;
    }
    if (typeof message !== 'string') {
      closeWs(ws, 1003, 'text_only');
      return;
    }
    const att = ws.deserializeAttachment();
    if (!att?.connId) {
      closeWs(ws, 1008, 'forbidden');
      return;
    }
    const parsed = parseClientMessage(message);
    if (!parsed.ok) {
      if (parsed.code === 'version' || parsed.code === 'too_big' || parsed.code === 'auth') {
        sendWs(ws, JSON.stringify({ t: 'err', code: parsed.code }));
        closeWs(ws, 1008, parsed.code);
      }
      return;
    }
    let hostOk = false;
    if (parsed.msg.t === 'hello' && parsed.msg.hostToken) {
      hostOk = timingSafeEqual(await sha256Hex(parsed.msg.hostToken), this.logic.hostTokenHash);
    }
    let auth = null;
    if (parsed.msg.t === 'hello' && parsed.msg.idToken && !att.joined && this.env.FIREBASE_PROJECT_ID) {
      try {
        auth = await verifyFirebaseIdToken(parsed.msg.idToken, this.env.FIREBASE_PROJECT_ID);
      } catch (e) {
        const reason = e instanceof Error ? e.message : 'invalid';
        sendWs(ws, JSON.stringify({ t: 'err', code: 'auth', msg: reason.slice(0, 40) }));
        closeWs(ws, 1008, 'auth');
        return;
      }
    }
    if (auth && roleUids(this.env).has(auth.uid)) {
      auth = { ...auth, fid: (await sha256Hex(`pchat:${auth.uid}`)).slice(0, 12) };
    }
    if (auth && blockedUids(this.env).has(auth.uid)) {
      sendWs(ws, JSON.stringify({ t: 'closed', reason: 'blocked' }));
      closeWs(ws, 1008, 'blocked');
      return;
    }
    if (parsed.msg.t === 'newcode') {
      const res = await this.#rotateCode(att.connId);
      if (res) await this.#finish(res, att);
      return;
    }
    let fresh = null;
    if (parsed.msg.t === 'transfer') {
      const token = newHostToken();
      fresh = { token, hash: await sha256Hex(token) };
    }
    if (!this.logic) return;
    const res = this.logic.handle(att.connId, parsed.msg, Date.now(), { hostOk, auth, newHostToken: fresh });
    await this.#finish(res, att);
  }

  async webSocketClose(ws) {
    await this.#gone(ws);
    closeWs(ws, 1000, 'closed');
  }

  async webSocketError(ws) {
    await this.#gone(ws);
    closeWs(ws, 1011, 'error');
  }

  async #rotateCode(connId) {
    if (!this.logic || !this.code || !this.base) return null;
    const now = Date.now();
    const gate = this.logic.checkNewCode(connId, now);
    if (!gate.ok) return gate.res;
    let fresh = null;
    for (let i = 0; i < 4 && !fresh; i++) {
      const candidate = newRoomCode(randomBytes);
      if (candidate === this.code || candidate === this.base) continue;
      try {
        if (await this.env.ROOM.get(this.env.ROOM.idFromName(candidate)).claimAlias(this.base)) fresh = candidate;
      } catch {
      }
    }
    if (!fresh || !this.logic) return null;
    const previous = this.code;
    await this.#removeDirectory();
    this.code = fresh;
    await this.#releaseAlias(previous);
    return this.logic.applyNewCode(fresh, now);
  }

  async #gone(ws) {
    const att = ws.deserializeAttachment();
    if (this.logic && att?.joined) {
      const res = this.logic.disconnect(att.connId, Date.now());
      await this.#finish(res);
    } else {
      await this.#reschedule();
    }
  }

  async alarm() {
    if (this.forward && !this.logic) {
      this.forward = null;
      await this.ctx.storage.deleteAll();
      this.#ensureTable();
      return;
    }
    this.alarmAt = null;
    const now = Date.now();
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment();
      if (!a?.joined && now - (a?.acceptedAt ?? 0) >= HELLO_DEADLINE_MS) {
        closeWs(ws, 1008, 'hello_timeout');
        if (a) ws.serializeAttachment({ ...a, acceptedAt: 0 });
      }
    }
    if (this.logic) await this.#finish(this.logic.tick(now));
    else await this.#reschedule();
  }

  async #finish(res, att) {
    const byConn = new Map();
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment();
      if (a?.connId) byConn.set(a.connId, ws);
    }
    for (const connId of res.touched) {
      const ws = byConn.get(connId);
      const a = this.logic?.attachmentOf(connId);
      if (ws && a) ws.serializeAttachment({ ...a, acceptedAt: att?.acceptedAt ?? Date.now() });
    }
    for (const e of res.effects) {
      if (e.close !== undefined) {
        closeWs(byConn.get(e.close), e.code, e.reason);
      } else if (e.to !== undefined) {
        sendWs(byConn.get(e.to), JSON.stringify(e.msg));
      } else {
        const text = JSON.stringify(e.msg);
        for (const [connId, ws] of byConn) {
          if (connId !== e.except && this.logic?.isJoined(connId)) sendWs(ws, text);
        }
      }
    }
    if (res.pushes?.length) this.#pushChat(res.pushes);
    if (res.wipe) {
      await this.#wipe();
      return;
    }
    if (res.saveRoom) this.#save();
    await this.#publishDirectory();
    await this.#reschedule();
  }

  #pushChat(pushes) {
    if (!this.code) return;
    const job = sendChatPushes({ env: this.env, code: this.code, pushes }).catch(() => {});
    try {
      this.ctx.waitUntil(job);
    } catch {
    }
  }

  async #reschedule() {
    let deadline = this.logic?.nextDeadline() ?? null;
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment();
      if (a && !a.joined && a.acceptedAt) {
        const d = a.acceptedAt + HELLO_DEADLINE_MS;
        deadline = deadline === null ? d : Math.min(deadline, d);
      }
    }
    if (deadline === null) {
      if (this.alarmAt !== null) {
        await this.ctx.storage.deleteAlarm();
        this.alarmAt = null;
      }
      return;
    }
    if (deadline !== this.alarmAt) {
      await this.ctx.storage.setAlarm(deadline);
      this.alarmAt = deadline;
    }
  }
}
