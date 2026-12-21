// Tiruan secukupnya untuk bagian Durable Objects yang dipakai src/: storage SQL, alarm, soket, dan RPC antar-objek.
// Satu objek = satu berkas SQLite di <dataDir>/<kelas>/<nama>.db.
import { mkdirSync, readdirSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { DatabaseSync } from 'node:sqlite';

const NativeResponse = globalThis.Response;

// Response bawaan Node menolak status 101 (dipakai src/ untuk menerima WebSocket).
class UpgradeResponse extends NativeResponse {
  constructor(body, init = {}) {
    if (init?.status !== 101) {
      super(body, init);
      return;
    }
    super(null);
    Object.defineProperties(this, { status: { value: 101 }, webSocket: { value: init.webSocket } });
  }
}

const logError = (where) => (e) => console.error(where, e);

/** Soket sisi server. Kirim/tutup sebelum koneksi asli terpasang ditampung dulu. */
class ServerSocket {
  owner = null;
  ws = null;
  attachment = null;
  queue = [];
  chain = Promise.resolve();

  serializeAttachment(value) {
    this.attachment = structuredClone(value);
  }

  deserializeAttachment() {
    return this.attachment && structuredClone(this.attachment);
  }

  send(text) {
    if (this.ws) this.ws.send(text);
    else this.queue.push(() => this.ws.send(text));
  }

  close(code, reason) {
    if (this.ws) this.ws.close(code, reason);
    else this.queue.push(() => this.ws.close(code, reason));
  }

  attach(ws) {
    this.ws = ws;
    ws.isAlive = true;
    ws.on('pong', () => { ws.isAlive = true; });
    ws.on('error', () => {}); // 'close' selalu menyusul
    ws.on('message', (data, isBinary) => {
      ws.isAlive = true;
      const message = isBinary ? data : data.toString('utf8');
      if (message === 'ping') ws.send('pong');
      else this.run((obj) => obj.webSocketMessage(this, message));
    });
    ws.on('close', () => this.drop());
    for (const op of this.queue.splice(0)) op();
  }

  drop() {
    const owner = this.owner;
    if (!owner?.sockets.delete(this) || owner.host.stopping) return;
    this.run((obj) => obj.webSocketClose(this));
  }

  /** Kejadian dari satu soket dijalankan berurutan (hello selesai dulu, baru chat). */
  run(fn) {
    const owner = this.owner;
    this.chain = this.chain.then(() => owner.call(fn)).catch(logError('ws'));
  }
}

/** Satu "Durable Object": instance kelas, database, soket, alarm. */
class Cell {
  sockets = new Set();
  timer = null;
  busy = 0;
  instance = null;

  constructor(host, ns, name) {
    this.host = host;
    this.ns = ns;
    this.name = name;
    this.file = join(ns.dir, `${encodeURIComponent(name)}.db`);
    this.db = new DatabaseSync(this.file);
    this.db.exec('CREATE TABLE IF NOT EXISTS _alarm (id INTEGER PRIMARY KEY, at INTEGER NOT NULL)');
  }

  start() {
    this.instance = new this.ns.Class(this.ctx(), this.host.env);
    const at = this.alarmTime();
    if (at !== null) this.arm(at);
  }

  ctx() {
    return {
      storage: {
        sql: { exec: (query, ...args) => this.db.prepare(query).all(...args) },
        setAlarm: async (at) => {
          this.db.prepare('INSERT OR REPLACE INTO _alarm (id, at) VALUES (1, ?)').run(Math.trunc(at));
          this.arm(at);
        },
        deleteAlarm: async () => this.clearAlarm(),
        deleteAll: async () => {
          for (const table of this.tables()) this.db.exec(`DROP TABLE "${table}"`);
        },
      },
      blockConcurrencyWhile: (fn) => fn().catch(logError('init')),
      setWebSocketAutoResponse: () => {}, // ping/pong ditangani ServerSocket
      acceptWebSocket: (socket) => {
        socket.owner = this;
        this.sockets.add(socket);
      },
      getWebSockets: () => [...this.sockets],
      waitUntil: (promise) => promise.catch(logError('waitUntil')),
    };
  }

  tables() {
    return this.db.prepare("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != '_alarm'").all().map((r) => r.name);
  }

  alarmTime() {
    return this.db.prepare('SELECT at FROM _alarm WHERE id = 1').get()?.at ?? null;
  }

  arm(at) {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => {
      this.clearAlarm();
      this.call((obj) => obj.alarm()).catch(logError('alarm'));
    }, Math.max(0, at - Date.now()));
  }

  clearAlarm() {
    clearTimeout(this.timer);
    this.timer = null;
    this.db.prepare('DELETE FROM _alarm').run();
  }

  async call(fn) {
    this.busy++;
    try {
      return await fn(this.instance);
    } finally {
      this.busy--;
      this.evictIfEmpty();
    }
  }

  /** Buang objek kosong (mis. kode room asal tebak) beserta berkasnya. */
  evictIfEmpty() {
    if (!this.ns.evict || this.host.stopping || this.busy || this.sockets.size || this.ns.cells.get(this.name) !== this) return;
    if (this.alarmTime() !== null) return;
    if (this.tables().some((t) => this.db.prepare(`SELECT 1 FROM "${t}" LIMIT 1`).get())) return;
    this.ns.cells.delete(this.name);
    this.db.close();
    rmSync(this.file, { force: true });
  }
}

class Namespace {
  cells = new Map();

  constructor(host, label, Class, { evict = false } = {}) {
    this.host = host;
    this.Class = Class;
    this.evict = evict;
    this.dir = join(host.dataDir, label);
    mkdirSync(this.dir, { recursive: true });
  }

  cell(name) {
    let cell = this.cells.get(name);
    if (!cell) {
      cell = new Cell(this.host, this, name);
      this.cells.set(name, cell);
      cell.start();
    }
    return cell;
  }

  storedNames() {
    return readdirSync(this.dir).filter((f) => f.endsWith('.db')).map((f) => decodeURIComponent(f.slice(0, -3)));
  }

  idFromName(name) {
    return name;
  }

  get(name) {
    return new Proxy({}, {
      get: (_, method) => (...args) => this.cell(name).call((obj) => obj[method](...args)),
    });
  }
}

export function installGlobals() {
  globalThis.Response = UpgradeResponse;
  globalThis.WebSocketRequestResponsePair = class {};
  globalThis.WebSocketPair = class {
    constructor() {
      const server = new ServerSocket();
      this[0] = { server };
      this[1] = server;
    }
  };
}

export function createHost(dataDir, env) {
  const host = { dataDir, env, stopping: false };
  host.namespace = (label, Class, opts) => new Namespace(host, label, Class, opts);
  return host;
}
