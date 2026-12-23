import { randomBytes } from 'node:crypto';
import { mkdirSync, readFileSync, renameSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { createServer, STATUS_CODES } from 'node:http';
import { register } from 'node:module';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { DatabaseSync } from 'node:sqlite';
import { WebSocketServer } from 'ws';
import { createHost, installGlobals } from './platform.js';
import { createPusher, sameSecret } from './push.js';
import { createShareStore } from './share.js';
import { createFriends, fidOf } from './friends.js';
import { handleAdmin, handleRoles, handleFeedback, handleOfficialChat } from './admin.js';
import { createChatStore } from './chat.js';
import { createFeedbackStore } from './feedback.js';
import { createBoostStore } from './boost.js';
import backupWorker from './backup-worker.js';

register('./loader.js', import.meta.url);
installGlobals();
const { Room } = await import('../src/room.js');
const { PublicRoomDirectory } = await import('../src/directory.js');
const { PublicChat } = await import('../src/public-chat.js');
const { handleRequest, MAX_CREATE_BODY_BYTES } = await import('../src/router.js');
const { LIMITS } = await import('../src/room-logic.js');
const { verifyFirebaseIdToken } = await import('../src/auth.js');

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

function imageType(b) {
  if (b.length > 3 && b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff) return 'image/jpeg';
  if (b.toString('latin1', 0, 4) === 'GIF8') return 'image/gif';
  if (b.toString('latin1', 0, 4) === 'RIFF' && b.toString('latin1', 8, 12) === 'WEBP') return 'image/webp';
  if (b.toString('latin1', 1, 4) === 'PNG') return 'image/png';
  return null;
}
const MAX_PUBLIC_AVATAR = 6 * 1024 * 1024;

const BACKUP_ROUTE = /^\/v1\/(backup|backup\/info|avatar|account-data|account|passkey\/[a-z/]+)$/;

function backupEnvFrom(vars, accountFile) {
  const need = ['B2_ENDPOINT', 'B2_BUCKET', 'B2_KEY_ID', 'B2_APP_KEY'];
  if (need.some((k) => !vars[k])) return null;
  const env = { FIREBASE_PROJECT_ID: vars.FIREBASE_PROJECT_ID ?? '' };
  for (const k of [...need, 'B2_REGION', 'ALLOWED_ORIGINS', 'MAX_BACKUP_BYTES', 'MAX_AVATAR_BYTES', 'PASSKEY_ORIGINS', 'PASSKEY_RP_ID', 'PASSKEY_SECRET']) {
    if (vars[k]) env[k] = vars[k];
  }
  try {
    env.FIREBASE_SERVICE_ACCOUNT = vars.FIREBASE_SERVICE_ACCOUNT || readFileSync(vars.FIREBASE_SERVICE_ACCOUNT_FILE || accountFile, 'utf8');
  } catch {  }
  return env;
}

export async function start({ port = 8787, host: bind = '127.0.0.1', dataDir = './data', vars = process.env } = {}) {
  mkdirSync(dataDir, { recursive: true });
  const env = {
    FIREBASE_PROJECT_ID: vars.FIREBASE_PROJECT_ID ?? '',
    BLOCKED_UIDS: vars.BLOCKED_UIDS ?? '',
    ADMIN_UIDS: vars.ADMIN_UIDS ?? '',
    COLLAB_UIDS: vars.COLLAB_UIDS ?? '',
    PUSH_URL: vars.PUSH_URL ?? '',
    PUSH_SECRET: vars.PUSH_SECRET ?? '',
    CREATE_LIMITER: rateLimiter(3, 60_000),
  };
  let pusher = null;
  let friends = null;
  const accountFile = vars.FCM_SERVICE_ACCOUNT_FILE || '/etc/together-fcm.json';
  try {
    const account = JSON.parse(readFileSync(accountFile, 'utf8'));
    pusher = createPusher(account);
    friends = createFriends(account.project_id, pusher);
    env.PUSH_SECRET ||= randomBytes(32).toString('hex');
    env.PUSH_URL = `http://127.0.0.1:${port}/v1/together/push`;
  } catch (e) {
    console.warn('push nonaktif:', e.code ?? e.message);
  }
  const backupEnv = backupEnvFrom(vars, accountFile);
  if (!backupEnv) console.warn('cadangan cloud nonaktif: B2_* belum diisi');
  const platform = createHost(resolve(dataDir), env);
  env.ROOM = platform.namespace('room', Room, { evict: true });
  env.DIRECTORY = platform.namespace('directory', PublicRoomDirectory);
  env.PCHAT = platform.namespace('pchat', PublicChat);

  for (const name of env.ROOM.storedNames()) {
    markHostsAway(join(env.ROOM.dir, `${encodeURIComponent(name)}.db`));
    env.ROOM.cell(name).evictIfEmpty();
  }

  const shares = createShareStore(resolve(dataDir), {
    onUpdate(code, title) {
      pusher?.({
        type: 'share_updated',
        title: 'Playlist diperbarui',
        body: `${title} punya perubahan baru`,
        route: `https://aurely.my.id/p/${code}`,
        to: { topic: `share_${code}` },
      }).catch((e) => console.error('push share', e.message));
    },
  });
  shares.sweep();
  const sweepTimer = setInterval(() => shares.sweep(), 6 * 3_600_000);
  sweepTimer.unref();
  const feedback = createFeedbackStore(resolve(dataDir));
  const chat = createChatStore(resolve(dataDir));
  const boost = createBoostStore(resolve(dataDir));
  const hits = new Map();
  const invHits = new Map();
  const publicUrl = vars.PUBLIC_URL?.replace(/\/+$/, '');

  const avatarDir = join(resolve(dataDir), 'avatars');
  mkdirSync(avatarDir, { recursive: true });
  const avatarHits = new Map();
  const blocked = (uid) => (env.BLOCKED_UIDS ?? '').split(',').includes(uid);
  const avatarUrl = (uid) => {
    if (blocked(uid)) return null;
    const fid = fidOf(uid);
    try {
      const version = Math.floor(statSync(join(avatarDir, fid)).mtimeMs).toString(36);
      return `${publicUrl ?? 'https://api.aurely.my.id'}/v1/avatar/p/${fid}?v=${version}`;
    } catch {
      return null;
    }
  };
  globalThis.aurelyAvatarUrl = avatarUrl;

  async function handleAvatar(req, res, fid) {
    const reply = (status, obj) => res.writeHead(status, { 'content-type': 'application/json', connection: 'close' }).end(JSON.stringify(obj));
    if (fid) {
      if (req.method !== 'GET') return reply(405, { error: 'method_not_allowed' });
      let data;
      try { data = readFileSync(join(avatarDir, fid)); } catch { return reply(404, { error: 'not_found' }); }
      res.writeHead(200, { 'content-type': imageType(data) ?? 'application/octet-stream', 'cache-control': 'public, max-age=86400', 'x-content-type-options': 'nosniff' });
      return res.end(data);
    }
    if (req.method !== 'PUT' && req.method !== 'DELETE') return reply(405, { error: 'method_not_allowed' });
    const uid = await uidOf(req);
    if (!uid || blocked(uid)) return reply(401, { error: 'unauthorized' });
    const file = join(avatarDir, fidOf(uid));
    if (req.method === 'DELETE') {
      rmSync(file, { force: true });
      return reply(200, { ok: true });
    }
    if (avatarHits.size > 5000) avatarHits.clear();
    let hit = avatarHits.get(uid);
    if (!hit || Date.now() - hit.start >= 3_600_000) avatarHits.set(uid, (hit = { start: Date.now(), count: 0 }));
    if (++hit.count > 10) return reply(429, { error: 'rate' });
    const chunks = [];
    let size = 0;
    for await (const chunk of req) {
      size += chunk.length;
      if (size > MAX_PUBLIC_AVATAR) return reply(413, { error: 'too_large' });
      chunks.push(chunk);
    }
    const data = Buffer.concat(chunks);
    if (!imageType(data)) return reply(415, { error: 'unsupported_image' });
    writeFileSync(`${file}.tmp`, data);
    renameSync(`${file}.tmp`, file);
    return reply(200, { url: avatarUrl(uid) });
  }

  async function dispatch(req, body) {
    const headers = new Headers();
    for (const [k, v] of Object.entries(req.headers)) if (typeof v === 'string' && !k.startsWith(':')) headers.set(k, v);
    headers.set('CF-Connecting-IP', req.headers['x-real-ip'] ?? req.socket.remoteAddress ?? 'unknown');
    if (headers.get('upgrade')?.toLowerCase() === 'websocket') headers.set('upgrade', 'websocket');
    const url = new URL(req.url.replace(/^\/+/, '/'), publicUrl ?? `http://${req.headers.host ?? 'localhost'}`);
    return handleRequest(new Request(url, { method: req.method, headers, body }), env, { hits, invHits });
  }

  async function uidOf(req) {
    const token = /^Bearer\s+(.+)$/i.exec(req.headers.authorization ?? '')?.[1];
    if (!token || !env.FIREBASE_PROJECT_ID) return null;
    try { return (await verifyFirebaseIdToken(token, env.FIREBASE_PROJECT_ID)).uid; } catch { return null; }
  }

  async function handleBackup(req, res) {
    const reply = (status, obj) => res.writeHead(status, { 'content-type': 'application/json', connection: 'close' }).end(JSON.stringify(obj));
    const limit = Math.max(Number(backupEnv.MAX_BACKUP_BYTES || 104857600), Number(backupEnv.MAX_AVATAR_BYTES || 6291456)) + 4096;
    if (Number(req.headers['content-length'] || 0) > limit) return reply(413, { error: 'too_large' });
    const chunks = [];
    let size = 0;
    if (req.method !== 'GET' && req.method !== 'HEAD') {
      for await (const chunk of req) {
        size += chunk.length;
        if (size > limit) return reply(413, { error: 'too_large' });
        chunks.push(chunk);
      }
    }
    const headers = new Headers();
    for (const [k, v] of Object.entries(req.headers)) {
      if (typeof v === 'string' && !k.startsWith(':') && !['host', 'connection', 'content-length', 'transfer-encoding'].includes(k)) headers.set(k, v);
    }
    if (size) headers.set('content-length', String(size));
    const url = new URL(req.url.replace(/^\/+/, '/'), publicUrl ?? `http://${req.headers.host ?? 'localhost'}`);
    const body = size ? Buffer.concat(chunks) : undefined;
    const out = await backupWorker.fetch(new Request(url, { method: req.method, headers, body }), backupEnv);
    if (req.method === 'DELETE' && out.ok && /^\/v1\/(account|account-data)$/.test(url.pathname)) {
      const uid = await uidOf(req);
      if (uid) rmSync(join(avatarDir, fidOf(uid)), { force: true });
    }
    if (req.method === 'DELETE' && out.ok && /^\/v1\/(account|account-data)$/.test(url.pathname)) {
      const uid = await uidOf(req);
      if (uid) {
        feedback.removeUser(uid);
        chat.removeUser(uid);
      }
    }
    if (friends && req.method === 'DELETE' && out.ok && /^\/v1\/(account|account-data)$/.test(url.pathname)) {
      const uid = await uidOf(req);
      if (uid) await friends.cleanup(uid).catch((e) => console.error('friends cleanup', e.message));
    }
    res.writeHead(out.status, Object.fromEntries(out.headers));
    res.end(Buffer.from(await out.arrayBuffer()));
  }

  const server = createServer(async (req, res) => {
    try {
      // Undangan lewat HTTP tanpa login: tidak dipakai app, dan bisa disalahgunakan untuk kirim notifikasi palsu.
      if (new URL(req.url.replace(/^\/+/, '/'), 'http://x').pathname === '/v1/together/invite') {
        res.writeHead(404, { 'content-type': 'application/json', connection: 'close' }).end('{"err":"not_found"}');
        return;
      }
      if ((req.url ?? '').split('?')[0] === '/v1/together/roles') return await handleRoles(req, res, { vars, boost });
      if ((req.url ?? '').startsWith('/v1/together/admin/')) return await handleAdmin(req, res, { uidOf, pusher, vars, feedback, chat, boost });
      if ((req.url ?? '').split('?')[0] === '/v1/together/official') return await handleOfficialChat(req, res, { uidOf, chat, vars, pusher });
      if (/^\/v1\/together\/feedback(\/mine)?$/.test((req.url ?? '').split('?')[0])) return await handleFeedback(req, res, { uidOf, feedback, vars });
      const avatar = /^\/v1\/avatar\/p(?:\/([0-9a-f]{12}))?$/.exec((req.url ?? '').split('?')[0]);
      if (avatar) return await handleAvatar(req, res, avatar[1]);
      if (backupEnv && BACKUP_ROUTE.test((req.url ?? '').split('?')[0])) return await handleBackup(req, res);
      let body;
      const sharePath = /^\/v1\/together\/share\/(save|get|update|revoke)$/.exec((req.url ?? '').split('?')[0]);
      if (sharePath) {
        let raw = '';
        if (req.method === 'POST') {
          const chunks = [];
          let size = 0;
          for await (const chunk of req) {
            size += chunk.length;
            if (size > 1_000_000) {
              res.writeHead(413, { 'content-type': 'application/json', connection: 'close' }).end('{"ok":false,"error":"too_large"}');
              return;
            }
            chunks.push(chunk);
          }
          raw = Buffer.concat(chunks).toString('utf8');
        }
        let input = {};
        try {
          input = req.method === 'POST' ? JSON.parse(raw || '{}') : Object.fromEntries(new URL(req.url, 'http://x').searchParams);
        } catch {  }
        const ip = req.headers['x-real-ip'] ?? req.socket.remoteAddress ?? 'unknown';
        const out = shares.handle(sharePath[1], input, String(ip));
        res.writeHead(200, { 'content-type': 'application/json', 'cache-control': 'no-store' }).end(JSON.stringify(out));
        return;
      }
      if (req.method === 'POST' && (req.url === '/v1/together/friends/notify' || req.url === '/v1/together/friends/retract')) {
        const reply = (status, obj) => res.writeHead(status, { 'content-type': 'application/json' }).end(JSON.stringify(obj));
        if (!friends) return reply(503, { error: 'push_not_configured' });
        const uid = await uidOf(req);
        if (!uid || (env.BLOCKED_UIDS ?? '').split(',').includes(uid)) return reply(401, { error: 'unauthorized' });
        let raw = '';
        for await (const chunk of req) {
          raw += chunk;
          if (raw.length > 500) return reply(413, { error: 'too_large' });
        }
        let input;
        try { input = JSON.parse(raw); } catch { return reply(400, { error: 'bad_json' }); }
        const out = req.url.endsWith('/retract')
          ? await friends.retract(uid, input?.to, input?.mid, input?.invite === true)
          : await friends.notify(uid, input?.to);
        return reply(out.status, out.body);
      }
      if (req.method === 'POST' && req.url === '/v1/together/push') {
        const reply = (status, obj) => res.writeHead(status, { 'content-type': 'application/json' }).end(JSON.stringify(obj));
        if (!pusher || !sameSecret(req.headers['x-push-secret'], env.PUSH_SECRET)) return reply(401, { error: 'unauthorized' });
        let raw = '';
        for await (const chunk of req) {
          raw += chunk;
          if (raw.length > 20_000) return reply(413, { error: 'too_large' });
        }
        let input;
        try { input = JSON.parse(raw); } catch { return reply(400, { error: 'bad_json' }); }
        const out = await pusher(input);
        return reply(out.status, out.body);
      }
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
    clearInterval(sweepTimer);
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
