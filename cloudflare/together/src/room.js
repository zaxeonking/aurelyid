// Listen Together v1: Durable Object `Room` (satu objek per kode room). Pembungkus tipis: semua aturan ada di `room-logic.js`.
// Memakai WebSocket Hibernation API: DO boleh tidur saat room sunyi (durasi tidak ditagih); anggota hidup di lampiran soket.
// BELUM DIJALANKAN di Cloudflare (sandbox tanpa wrangler). Yang sudah dites di Node: room-logic.js, router.js, util.js, protocol.js.
// Catatan: docs/catatan/CATATAN-listen-together.md bagian 3, 7.3.

import { DurableObject } from 'cloudflare:workers';
import { verifyFirebaseIdToken } from './auth.js';
import { sendChatPushes } from './chatpush.js';
import { newRoomCode, normalizeRoomCode, parseClientMessage } from './protocol.js';
import { LIMITS, RoomLogic } from './room-logic.js';
import { newHostToken, newShortId, randomBytes, sha256Hex, timingSafeEqual } from './util.js';

const HELLO_DEADLINE_MS = 15_000; // soket yang tak kunjung `hello` ditutup
const DIRECTORY_REFRESH_MS = 30_000;
const MAX_SOCKETS = LIMITS.guest.maxMembers * 2; // termasuk yang belum `hello`; mencegah soket kosong menumpuk
const ROW = 'room';
const DIRECTORY_KEY = 'public';
const FORWARD = 'forward'; // baris kv di objek ALIAS (kode baru): nama objek Room asli yang harus menerima koneksi
const ALIAS_TTL_MS = 25 * 3_600_000; // alias dibersihkan sendiri; lebih lama dari umur room terlama (24 jam)

function closeWs(ws, code, reason) {
  try {
    ws?.close(code, reason);
  } catch {
    // sudah tertutup
  }
}

function sendWs(ws, text) {
  try {
    ws?.send(text);
  } catch {
    // putus; webSocketClose akan membereskan
  }
}

/** Daftar uid yang diblokir dari variabel `BLOCKED_UIDS` (dipisah koma/spasi). Kosong = tidak ada. */
export function blockedUids(env) {
  const raw = typeof env?.BLOCKED_UIDS === 'string' ? env.BLOCKED_UIDS : '';
  return new Set(raw.split(/[\s,]+/).filter(Boolean));
}

export class Room extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.logic = null;
    this.code = null; // kode room SAAT INI (berubah bila host meminta kode baru)
    this.base = null; // kode awal = nama objek ini; tidak pernah berubah
    this.forward = null; // objek alias: nama objek Room asli (koneksi diteruskan ke sana)
    this.alarmAt = null;
    // Heartbeat teks "ping" dijawab tanpa membangunkan DO (tidak dihitung sebagai request).
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('ping', 'pong'));
    ctx.blockConcurrencyWhile(async () => {
      this.#ensureTable();
      this.#load();
    });
  }

  // ---------- penyimpanan ----------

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
      this.base = stored.base ?? this.code; // room lama (sebelum ada pergantian kode): kode = nama objek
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
    await this.#releaseAlias(this.code); // kode baru (alias) ikut dilepas supaya bisa dipakai room lain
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
    // Hemat kuota: panggil direktori hanya bila isinya berubah, atau baris publik perlu disegarkan (direktori menghapusnya sesudah 90 dtk).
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
      this.dirKey = undefined; // gagal: coba lagi pada pesan berikutnya
      // Direktori adalah indeks penemuan; kegagalannya tidak boleh memutus pemutaran room.
    }
  }

  async #removeDirectory() {
    this.dirKey = undefined;
    if (!this.code || !this.env.DIRECTORY) return;
    try {
      const stub = this.env.DIRECTORY.get(this.env.DIRECTORY.idFromName(DIRECTORY_KEY));
      await stub.remove(this.code);
    } catch {
      // Room tetap dapat ditutup meski indeks sedang tidak tersedia.
    }
  }

  /** Lepas objek alias untuk [code] (kecuali kode awal, yang adalah objek ini sendiri). Gagal = alias membersihkan diri lewat alarm. */
  async #releaseAlias(code) {
    if (!code || code === this.base) return;
    try {
      await this.env.ROOM.get(this.env.ROOM.idFromName(code)).releaseAlias();
    } catch {
      // alias akan kedaluwarsa sendiri (ALIAS_TTL_MS)
    }
  }

  // ---------- RPC dari router ----------

  /** Dipanggil router saat membuat room. false = kode sudah dipakai (router mencoba kode lain). */
  async init({ hostTokenHash, code, isPublic = true, roomTitle = "", roomDescription = "", roomCoverUrl = "", coverBase64 = "", guestControl = false, guestRequests = true }) {
    if (this.logic || this.forward) return false; // kode sedang dipakai room lain (sebagai kode asli atau alias)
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

  /**
   * Dipanggil router untuk undangan push: true bila [hostToken] cocok dengan host room ini. Kode alias (kode baru sesudah host
   * meminta ganti) meneruskan ke room asli. Mengembalikan { title } (judul room untuk teks undangan) atau null.
   */
  async verifyHost(hostToken) {
    if (this.forward) return this.env.ROOM.get(this.env.ROOM.idFromName(this.forward)).verifyHost(hostToken);
    if (!this.logic || typeof hostToken !== 'string' || hostToken.length < 20 || hostToken.length > 64) return null;
    const ok = timingSafeEqual(await sha256Hex(hostToken), this.logic.hostTokenHash);
    return ok ? { title: this.logic.roomTitle || '' } : null;
  }

  /**
   * Beri tahu semua anggota bahwa server akan dimulai ulang, lalu tutup soket dengan kode 1012 (Service Restart).
   * Klien yang paham (`caps` memuat `restart`) menyambung lagi sesudah `retryMs` tanpa menghitungnya sebagai kegagalan.
   * Room tidak dihapus (state ada di SQL). Cloudflare tidak memberi kabar sebelum deploy, jadi ini dipanggil manual/skrip bila perlu;
   * tidak ada pendaftaran semua room di satu tempat.
   */
  async announceRestart(retryMs = 5000) {
    const wait = Math.min(Math.max(Math.trunc(Number(retryMs)) || 5000, 1000), 60_000);
    const text = JSON.stringify({ t: 'restarting', retryMs: wait });
    for (const ws of this.ctx.getWebSockets()) {
      sendWs(ws, text);
      closeWs(ws, 1012, 'restart');
    }
  }

  /**
   * Dipanggil objek Room asli saat host meminta kode baru: objek ini (bernama kode baru) menjadi ALIAS. Koneksi ke kode baru
   * diteruskan ke [target]. false = kode ini sudah dipakai (room hidup atau alias lain); pemanggil mencoba kode lain.
   */
  async claimAlias(target) {
    if (this.logic || this.forward || typeof target !== 'string' || !normalizeRoomCode(target)) return false;
    this.forward = target;
    this.ctx.storage.sql.exec('INSERT OR REPLACE INTO kv (k, v) VALUES (?, ?)', FORWARD, target);
    await this.ctx.storage.setAlarm(Date.now() + ALIAS_TTL_MS);
    return true;
  }

  /** Kode ini tidak lagi alias (kode diganti lagi atau room berakhir): hapus semuanya, kode bebas dipakai lagi. */
  async releaseAlias() {
    if (!this.forward) return false;
    this.forward = null;
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
    this.#ensureTable();
    return true;
  }

  // ---------- WebSocket ----------

  async fetch(request) {
    const url = new URL(request.url);
    // Objek alias (kode baru): teruskan ke Room asli. Kodenya tetap yang diminta klien, jadi Room asli bisa mencocokkannya.
    if (this.forward) return this.env.ROOM.get(this.env.ROOM.idFromName(this.forward)).fetch(request);
    if (url.pathname.endsWith('/cover') && request.method === 'GET') {
      if (!this.logic) return new Response('not found', { status: 404 });
      const rows = [...this.ctx.storage.sql.exec('SELECT mime, data FROM room_cover WHERE id = 1')];
      if (!rows.length) return new Response('not found', { status: 404 });
      const data = rows[0].data;
      return new Response(data, { headers: { 'content-type': rows[0].mime, 'cache-control': 'private, max-age=300', 'x-content-type-options': 'nosniff' } });
    }
    if (request.headers.get('Upgrade') !== 'websocket') return new Response('expected websocket', { status: 426 });
    // Kode lama (sesudah host meminta kode baru) tidak lagi berlaku untuk masuk.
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
      // Pesan rusak biasa dibuang tanpa menutup koneksi; hanya versi salah dan terlalu besar yang dijawab.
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
    // Tahap F: ID token Firebase diverifikasi di sini (async). Hanya untuk `hello` pertama (soket yang sudah `joined` tidak perlu).
    // Token tidak sah = `err auth` + tutup (tidak diam-diam jadi tamu, supaya tidak ada identitas yang diakui palsu). Server tanpa
    // FIREBASE_PROJECT_ID mengabaikan token (semua jadi tamu; `acct` tetap false), jadi room tetap bisa dipakai.
    let auth = null;
    if (parsed.msg.t === 'hello' && parsed.msg.idToken && !att.joined && this.env.FIREBASE_PROJECT_ID) {
      try {
        auth = await verifyFirebaseIdToken(parsed.msg.idToken, this.env.FIREBASE_PROJECT_ID);
      } catch (e) {
        const reason = e instanceof Error ? e.message : 'invalid';
        // Kegagalan mengambil kunci Google (jwks_*) = masalah server/jaringan, bukan salah pengguna: tetap ditolak, klien boleh coba lagi.
        sendWs(ws, JSON.stringify({ t: 'err', code: 'auth', msg: reason.slice(0, 40) }));
        closeWs(ws, 1008, 'auth');
        return;
      }
    }
    // Tahap F: akun yang diblokir (BLOCKED_UIDS = uid dipisah koma, variabel Worker) tidak boleh membuat/memasuki room apa pun.
    // Karena host juga harus `hello`, ini sekaligus mencegah akun itu menjadi host.
    if (auth && blockedUids(this.env).has(auth.uid)) {
      sendWs(ws, JSON.stringify({ t: 'closed', reason: 'blocked' }));
      closeWs(ws, 1008, 'blocked');
      return;
    }
    // Kode baru: butuh panggilan ke objek lain (async), jadi dikerjakan di sini, bukan di logika yang sinkron.
    if (parsed.msg.t === 'newcode') {
      const res = await this.#rotateCode(att.connId);
      if (res) await this.#finish(res, att);
      return;
    }
    // Tahap E: serah host butuh token baru; hash-nya async, jadi disiapkan di sini dan diserahkan ke logika yang sinkron.
    let fresh = null;
    if (parsed.msg.t === 'transfer') {
      const token = newHostToken();
      fresh = { token, hash: await sha256Hex(token) };
    }
    if (!this.logic) return; // room ditutup selagi menunggu hash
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

  /**
   * Host memutar kode room. Objek ini tetap yang memegang room (nama objek = kode awal); kode baru didaftarkan sebagai alias
   * di objek lain yang meneruskan koneksi ke sini. Kode sebelumnya langsung berhenti berlaku. Anggota yang sudah di dalam
   * mendapat `code` baru lewat siaran. Hasil null = tidak ada yang perlu dijalankan (ditolak / gagal diam-diam).
   */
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
        // coba kode lain
      }
    }
    if (!fresh || !this.logic) return null;
    const previous = this.code;
    await this.#removeDirectory(); // baris direktori memakai kode lama
    this.code = fresh;
    await this.#releaseAlias(previous); // kode lama bebas lagi (kecuali kode awal: itu objek ini sendiri)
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
    // Objek alias yang kedaluwarsa (room asli sudah lama berakhir): bersihkan.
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
        // Soket yang sedang ditutup masih muncul di getWebSockets() sampai klien membalas. Tanpa ini #reschedule memasang alarm
        // bertenggat lampau untuknya, yang langsung menyala lagi, terus-menerus (menghabiskan kuota request Durable Object).
        if (a) ws.serializeAttachment({ ...a, acceptedAt: 0 });
      }
    }
    if (this.logic) await this.#finish(this.logic.tick(now));
    else await this.#reschedule();
  }

  // ---------- menjalankan hasil logika ----------

  async #finish(res, att) {
    const byConn = new Map();
    for (const ws of this.ctx.getWebSockets()) {
      const a = ws.deserializeAttachment();
      if (a?.connId) byConn.set(a.connId, ws);
    }
    // Lampiran dulu, supaya soket yang baru `hello` selamat dari hibernasi.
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

  /** Kirim push pesan chat tanpa menunggu (gagal = diam; chat di dalam room tidak boleh terhambat). */
  #pushChat(pushes) {
    if (!this.code) return;
    const job = sendChatPushes({ env: this.env, code: this.code, pushes }).catch(() => {});
    try {
      this.ctx.waitUntil(job);
    } catch {
      // promise tetap berjalan selama permintaan ini hidup
    }
  }

  /** Satu alarm: yang paling awal antara tenggat room dan tenggat soket yang belum `hello`. */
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
