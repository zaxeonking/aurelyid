// Server dengar bareng + chat untuk VPS. Aturan aplikasi tetap di ../src (sama dengan versi Cloudflare).
import { mkdirSync } from 'node:fs';
import { createServer, STATUS_CODES } from 'node:http';
import { register } from 'node:module';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { DatabaseSync } from 'node:sqlite';
import { WebSocketServer } from 'ws';
import { createHost, installGlobals } from './platform.js';

register('./loader.js', import.meta.url);
installGlobals();
const { Room } = await import('../src/room.js');
const { PublicRoomDirectory } = await import('../src/directory.js');
const { PublicChat } = await import('../src/public-chat.js');
const { handleRequest, MAX_CREATE_BODY_BYTES } = await import('../src/router.js');
const { LIMITS } = await import('../src/room-logic.js');

/** Pengganti binding rate limit: 3 room per menit per IP. */
function rateLimiter(limit, periodMs) {
  const hits = new Map();
  return {
    async limit({ key }) {
      const now = Date.now();
      if (hits.size > 5000) hits.clear();
      let cur = hits.get(key);
      if (!cur || now - cur.start >= periodMs) hits.set(key, (cur = { start: now, count: 0 }));
      return { success: ++cur.count <= limit };
    },
  };
}

/**
 * Sesudah restart semua soket hilang. Tandai host sebagai "baru putus" supaya room yang ditinggalkan ditutup sesudah
 * masa tunggu biasa, bukan menggantung sampai umur maksimum.
 */
function markHostsAway(file) {
  const db = new DatabaseSync(file);
  try {
    const row = db.prepare("SELECT v FROM kv WHERE k = 'room'").get();
    if (!row) return;
    const stored = JSON.parse(row.v);
    const logic = stored.logic ?? stored;
    if (!logic.hostEverJoined) return;
    logic.hostLeftAt ??= Date.now();
    db.prepare("UPDATE kv SET v = ? WHERE k = 'room'").run(JSON.stringify(stored));
    db.prepare('INSERT OR REPLACE INTO _alarm (id, at) VALUES (1, ?)').run(logic.hostLeftAt + LIMITS.guest.hostGraceMs);
  } catch (e) {
    console.error('restore', file, e.message);
  } finally {
    db.close();
  }
}

export async function start({ port = 8787, host: bind = '127.0.0.1', dataDir = './data', vars = process.env } = {}) {
  mkdirSync(dataDir, { recursive: true });
  const env = {
    FIREBASE_PROJECT_ID: vars.FIREBASE_PROJECT_ID ?? '',
    BLOCKED_UIDS: vars.BLOCKED_UIDS ?? '',
    PUSH_URL: vars.PUSH_URL ?? '',
    PUSH_SECRET: vars.PUSH_SECRET ?? '',
    CREATE_LIMITER: rateLimiter(3, 60_000),
  };
  const platform = createHost(resolve(dataDir), env);
  env.ROOM = platform.namespace('room', Room, { evict: true });
  env.DIRECTORY = platform.namespace('directory', PublicRoomDirectory);
  env.PCHAT = platform.namespace('pchat', PublicChat);

  // Muat room tersimpan supaya alarmnya terpasang lagi.
  for (const name of env.ROOM.storedNames()) {
    markHostsAway(join(env.ROOM.dir, `${encodeURIComponent(name)}.db`));
    env.ROOM.cell(name).evictIfEmpty();
  }

  const hits = new Map();
  const invHits = new Map();
  const publicUrl = vars.PUBLIC_URL?.replace(/\/+$/, '');

  async function dispatch(req, body) {
    const headers = new Headers();
    for (const [k, v] of Object.entries(req.headers)) if (typeof v === 'string' && !k.startsWith(':')) headers.set(k, v);
    // Server hanya mendengarkan localhost; X-Real-IP diisi nginx (menimpa kiriman klien).
    headers.set('CF-Connecting-IP', req.headers['x-real-ip'] ?? req.socket.remoteAddress ?? 'unknown');
    if (headers.get('upgrade')?.toLowerCase() === 'websocket') headers.set('upgrade', 'websocket');
    const url = new URL(req.url.replace(/^\/+/, '/'), publicUrl ?? `http://${req.headers.host ?? 'localhost'}`);
    return handleRequest(new Request(url, { method: req.method, headers, body }), env, { hits, invHits });
  }

  const server = createServer(async (req, res) => {
    try {
      let body;
      if (req.method === 'POST') {
        const chunks = [];
        let size = 0;
        for await (const chunk of req) {
          size += chunk.length;
          if (size > MAX_CREATE_BODY_BYTES) {
            res.writeHead(413, { 'content-type': 'application/json', connection: 'close' }).end('{"err":"too_large"}');
            return;
          }
          chunks.push(chunk);
        }
        body = Buffer.concat(chunks);
      }
      const out = await dispatch(req, body);
      res.writeHead(out.status, Object.fromEntries(out.headers));
      res.end(Buffer.from(await out.arrayBuffer()));
    } catch (e) {
      console.error('http', e);
      if (!res.headersSent) res.writeHead(500);
      res.end();
    }
  });

  const wss = new WebSocketServer({ noServer: true, maxPayload: 128 * 1024 });
  server.on('upgrade', async (req, socket, head) => {
    socket.on('error', () => {});
    try {
      const out = await dispatch(req);
      if (out.status !== 101) {
        socket.end(`HTTP/1.1 ${out.status} ${STATUS_CODES[out.status]}\r\nConnection: close\r\nContent-Length: 0\r\n\r\n`);
        return;
      }
      const serverSocket = out.webSocket.server;
      const abort = () => { if (!serverSocket.ws) serverSocket.drop(); };
      if (socket.destroyed) return abort();
      socket.once('close', abort);
      wss.handleUpgrade(req, socket, head, (ws) => serverSocket.attach(ws));
    } catch (e) {
      console.error('upgrade', e);
      socket.destroy();
    }
  });

  // Putuskan koneksi mati (ponsel kehilangan sinyal tanpa menutup soket).
  const heartbeat = setInterval(() => {
    for (const ws of wss.clients) {
      if (!ws.isAlive) ws.terminate();
      else {
        ws.isAlive = false;
        ws.ping();
      }
    }
  }, 30_000);

  await new Promise((done, fail) => server.once('error', fail).listen(port, bind, done));

  async function stop() {
    if (platform.stopping) return;
    platform.stopping = true;
    clearInterval(heartbeat);
    server.close();
    for (const cell of env.ROOM.cells.values()) await cell.instance.announceRestart(5000);
    for (const ws of wss.clients) ws.close(1012, 'restart');
    await new Promise((done) => setTimeout(done, 500));
    for (const ws of wss.clients) ws.terminate();
    server.closeAllConnections();
    for (const ns of [env.ROOM, env.DIRECTORY, env.PCHAT]) {
      for (const cell of ns.cells.values()) {
        clearTimeout(cell.timer);
        cell.db.close();
      }
    }
  }

  return { server, stop, port: server.address().port, env };
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const app = await start({
    port: Number(process.env.PORT ?? 8787),
    host: process.env.HOST ?? '127.0.0.1',
    dataDir: process.env.DATA_DIR ?? './data',
  });
  console.log(`aurely-together di port ${app.port}`);
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => app.stop().then(() => process.exit(0)));
}
