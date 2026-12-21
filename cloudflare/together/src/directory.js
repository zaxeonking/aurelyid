import { DurableObject } from 'cloudflare:workers';

const MAX_ROOMS = 100;
const MAX_AGE_MS = 90_000;
const clean = (value, max) => typeof value === 'string' ? value.replace(/[\u0000-\u001f\u007f]/g, '').trim().slice(0, max) : '';

/** Indeks penemuan room publik. Tidak menyimpan token, uid, atau daftar anggota. */
export class PublicRoomDirectory extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    ctx.blockConcurrencyWhile(async () => {
      ctx.storage.sql.exec("CREATE TABLE IF NOT EXISTS public_rooms (code TEXT PRIMARY KEY, title TEXT NOT NULL, description TEXT NOT NULL DEFAULT '', host TEXT NOT NULL, listeners INTEGER NOT NULL, cover TEXT, updated_at INTEGER NOT NULL)");
      try { ctx.storage.sql.exec('ALTER TABLE public_rooms ADD COLUMN cover TEXT'); } catch { /* kolom sudah ada */ }
      try { ctx.storage.sql.exec('ALTER TABLE public_rooms ADD COLUMN now_playing TEXT'); } catch { /* kolom sudah ada */ }
    });
  }

  async upsert(input) {
    const code = clean(input?.code, 6).toLowerCase();
    if (!/^[a-z2-9]{6}$/.test(code)) return false;
    const title = clean(input?.title, 80) || 'Dengar bersama';
    const description = clean(input?.description, 240);
    const host = clean(input?.host, 24) || 'Host';
    const listeners = Math.max(0, Math.min(8, Math.trunc(Number(input?.listeners) || 0)));
    let cover = '';
    try {
      const parsed = new URL(input?.cover);
      if (parsed.protocol === 'https:' && parsed.hostname && !parsed.username && !parsed.password) cover = parsed.href.slice(0, 2048);
    } catch { /* tanpa cover */ }
    // Lagu yang sedang diputar saat host terakhir mengirim pembaruan; baris ini tidak ikut berubah sampai pembaruan berikutnya.
    const nowPlaying = clean(input?.nowPlaying, 120);
    const updatedAt = Date.now();
    this.ctx.storage.sql.exec(
      'INSERT OR REPLACE INTO public_rooms (code, title, description, host, listeners, cover, now_playing, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)',
      code, title, description, host, listeners, cover, nowPlaying, updatedAt,
    );
    this.ctx.storage.sql.exec('DELETE FROM public_rooms WHERE updated_at < ?', updatedAt - MAX_AGE_MS);
    this.ctx.storage.sql.exec('DELETE FROM public_rooms WHERE code NOT IN (SELECT code FROM public_rooms ORDER BY updated_at DESC LIMIT ?)', MAX_ROOMS);
    return true;
  }

  async remove(code) {
    const normalized = clean(code, 6).toLowerCase();
    this.ctx.storage.sql.exec('DELETE FROM public_rooms WHERE code = ?', normalized);
    return true;
  }

  async list(now = Date.now()) {
    this.ctx.storage.sql.exec('DELETE FROM public_rooms WHERE updated_at < ?', now - MAX_AGE_MS);
    return [...this.ctx.storage.sql.exec(
      'SELECT code, title, description, host, listeners, cover, now_playing FROM public_rooms ORDER BY updated_at DESC LIMIT ?', MAX_ROOMS,
    )].map((row) => ({
      code: row.code,
      title: row.title,
      ...(row.description ? { description: row.description } : {}),
      host: row.host,
      listeners: row.listeners,
      ...(row.cover ? { cover: row.cover } : {}),
      ...(row.now_playing ? { nowPlaying: row.now_playing } : {}),
    }));
  }
}
