import { DurableObject } from 'cloudflare:workers';
import { verifyFirebaseIdToken } from './auth.js';
import { PCHAT, PublicChatLogic } from './public-chat-logic.js';
import { parseClientMessage } from './protocol.js';
import { blockedUids } from './room.js';
import { newShortId, sha256Hex } from './util.js';

const HELLO_DEADLINE_MS = 15_000;
const MAX_SOCKETS = PCHAT.maxConns + 50;
const ALLOWED = new Set(['hello', 'chat', 'report', 'profile', 'pget', 'bye']);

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

export class PublicChat extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.logic = null;
    this.alarmAt = null;
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('ping', 'pong'));
    ctx.blockConcurrencyWhile(async () => {
      ctx.storage.sql.exec('CREATE TABLE IF NOT EXISTS pchat (n INTEGER PRIMARY KEY, ts INTEGER NOT NULL, json TEXT NOT NULL)');
      const rows = [...ctx.storage.sql.exec('SELECT json FROM pchat WHERE ts >= ? ORDER BY n ASC LIMIT ?', Date.now() - PCHAT.ttlMs, PCHAT.history)];
      const log = [];
      for (const row of rows) {
        try {
          log.push(JSON.parse(row.json));
        } catch {
        }
      }
      ctx.storage.sql.exec('CREATE TABLE IF NOT EXISTS pchat_reports (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, json TEXT NOT NULL)');
      ctx.storage.sql.exec('CREATE TABLE IF NOT EXISTS pchat_profiles (id TEXT PRIMARY KEY, ts INTEGER NOT NULL, json TEXT NOT NULL)');
      const profiles = [];
      for (const row of ctx.storage.sql.exec('SELECT json FROM pchat_profiles ORDER BY ts DESC LIMIT ?', PCHAT.maxProfiles)) {
        try {
          profiles.push(JSON.parse(row.json));
        } catch {
        }
      }
      this.logic = new PublicChatLogic({ makeId: newShortId, log, profiles });
      const members = [];
      for (const ws of ctx.getWebSockets()) {
        const a = ws.deserializeAttachment();
        if (a?.joined) members.push(a);
      }
      this.logic.restoreMembers(members);
    });
  }

  async fetch(request) {
    if (request.headers.get('Upgrade') !== 'websocket') return new Response('expected websocket', { status: 426 });
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server);
    if (this.ctx.getWebSockets().length > MAX_SOCKETS) {
      sendWs(server, JSON.stringify({ t: 'err', code: 'full' }));
      closeWs(server, 1008, 'full');
      return new Response(null, { status: 101, webSocket: client });
    }
    server.serializeAttachment({ connId: newShortId(), joined: false, acceptedAt: Date.now() });
    await this.#reschedule();
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws, message) {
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
    if (!ALLOWED.has(parsed.msg.t)) return;
    let auth = null;
    let fid = null;
    if (parsed.msg.t === 'hello' && parsed.msg.idToken && !att.joined && this.env.FIREBASE_PROJECT_ID) {
      try {
        auth = await verifyFirebaseIdToken(parsed.msg.idToken, this.env.FIREBASE_PROJECT_ID);
      } catch (e) {
        const reason = e instanceof Error ? e.message : 'invalid';
        sendWs(ws, JSON.stringify({ t: 'err', code: 'auth', msg: reason.slice(0, 40) }));
        closeWs(ws, 1008, 'auth');
        return;
      }
      if (blockedUids(this.env).has(auth.uid)) {
        sendWs(ws, JSON.stringify({ t: 'closed', reason: 'blocked' }));
        closeWs(ws, 1008, 'blocked');
        return;
      }
      fid = (await sha256Hex(`pchat:${auth.uid}`)).slice(0, 12);
    }
    const res = this.logic.handle(att.connId, parsed.msg, Date.now(), { auth, fid });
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

  async #gone(ws) {
    const att = ws.deserializeAttachment();
    if (att?.joined) await this.#finish(this.logic.disconnect(att.connId, Date.now()));
    else await this.#reschedule();
  }

  async alarm() {
    this.alarmAt = null;
    const now = Date.now();
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment();
      if (!a?.joined && now - (a?.acceptedAt ?? 0) >= HELLO_DEADLINE_MS) {
        closeWs(ws, 1008, 'hello_timeout');
        if (a) ws.serializeAttachment({ ...a, acceptedAt: 0 });
      }
    }
    await this.#reschedule();
  }

  async #finish(res, att) {
    const byConn = new Map();
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment();
      if (a?.connId) byConn.set(a.connId, ws);
    }
    for (const connId of res.touched) {
      const ws = byConn.get(connId);
      const a = this.logic.attachmentOf(connId);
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
          if (connId !== e.except && this.logic.isJoined(connId)) sendWs(ws, text);
        }
      }
    }
    if (res.saved?.length) this.#persist(res.saved);
    if (res.reports?.length) this.#persistReports(res.reports);
    if (res.profiles?.length || res.removed?.length) this.#persistProfiles(res.profiles ?? [], res.removed ?? []);
    await this.#reschedule();
  }

  #persistReports(reports) {
    const sql = this.ctx.storage.sql;
    for (const rep of reports) {
      console.log('pchat-report', JSON.stringify(rep));
      sql.exec('INSERT INTO pchat_reports (ts, json) VALUES (?, ?)', rep.ts, JSON.stringify(rep));
    }
    sql.exec('DELETE FROM pchat_reports WHERE id NOT IN (SELECT id FROM pchat_reports ORDER BY id DESC LIMIT 200)');
  }

  #persistProfiles(upserts, removed) {
    const sql = this.ctx.storage.sql;
    for (const p of upserts) sql.exec('INSERT OR REPLACE INTO pchat_profiles (id, ts, json) VALUES (?, ?, ?)', p.id, p.updatedAt, JSON.stringify(p));
    for (const id of removed) sql.exec('DELETE FROM pchat_profiles WHERE id = ?', id);
  }

  #persist(lines) {
    const sql = this.ctx.storage.sql;
    for (const l of lines) sql.exec('INSERT OR REPLACE INTO pchat (n, ts, json) VALUES (?, ?, ?)', l.n, l.ts, JSON.stringify(l));
    const last = lines[lines.length - 1].n;
    sql.exec('DELETE FROM pchat WHERE n <= ? OR ts < ?', last - PCHAT.history, Date.now() - PCHAT.ttlMs);
  }

  async #reschedule() {
    let deadline = null;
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
