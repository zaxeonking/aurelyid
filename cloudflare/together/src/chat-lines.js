// Listen Together: pembantu murni untuk baris obrolan, dipakai bersama oleh chat room (room-logic.js) dan chat publik
// (public-chat-logic.js). Tanpa akses jaringan/penyimpanan; diuji lewat kedua logika itu.

import { MAX_QUOTE } from './protocol.js';

/** Id pesan buatan server: nomor urut (basis 36) + 8 heksa acak, jadi tidak bentrok walau nomor urut direset (DO tidur / chat dimatikan). */
export function newMessageId(seq, randomHex) {
  return `${seq.toString(36)}${randomHex}`;
}

/** 8 heksa acak dari crypto (ada di Workers dan Node 20+). */
export function randomHex8() {
  const b = new Uint8Array(4);
  crypto.getRandomValues(b);
  let out = '';
  for (const x of b) out += x.toString(16).padStart(2, '0');
  return out;
}

/** Cari pesan menurut `mid` dari yang terbaru (balasan hampir selalu ke pesan baru). null bila sudah terpotong / tidak ada. */
export function findLine(lines, mid) {
  if (typeof mid !== 'string' || !mid) return null;
  for (let i = lines.length - 1; i >= 0; i--) if (lines[i].mid === mid) return lines[i];
  return null;
}

/**
 * Kutipan balasan, disalin server dari pesan ASLI (klien tidak bisa memalsukan isi kutipan). `k` ada bila pesan asli
 * membawa lampiran (klien menampilkan ikon tautan/gambar bila teksnya kosong). Tautan lengkap tidak disalin.
 */
export function quoteOf(line) {
  const chars = [...(line.text ?? '')];
  const text = chars.length > MAX_QUOTE ? chars.slice(0, MAX_QUOTE).join('').trimEnd() : chars.join('');
  return { mid: line.mid, name: line.name, text, ...(line.att ? { k: line.att.k } : {}) };
}

/** Domain dari tautan https tanpa `www.` (untuk pratinjau push; alamat lengkap tidak dikirim lewat Supabase/FCM). */
export function hostOf(url) {
  try {
    return new URL(url).hostname.replace(/^www\./, '');
  } catch {
    return '';
  }
}

/** Teks pratinjau push: teks pesan, atau penanda + domain bila pesan hanya berisi tautan/gambar. */
export function pushPreview(text, att) {
  if (text) return text;
  if (!att) return '';
  const host = hostOf(att.url);
  return `${att.k === 'image' ? '\u{1F5BC}\uFE0F' : '\u{1F517}'}${host ? ` ${host}` : ''}`;
}

/**
 * Pangkas riwayat yang dikirim di `welcome`/`pwelcome` supaya total JSON-nya <= [budget] karakter (yang terlama dibuang lebih dulu).
 * Perlu karena klien MEMBUANG pesan lebih panjang dari 16.000 karakter (TOGETHER_MAX_MESSAGE_CHARS); `welcome` yang terbuang berarti
 * sesi tidak pernah dimulai, sedangkan baris dengan tautan (maks. 500) + teks (maks. 300) + kutipan bisa mendekati 1 KB per baris.
 */
export function fitLog(lines, budget) {
  let used = 0;
  let from = lines.length;
  for (let i = lines.length - 1; i >= 0; i--) {
    used += JSON.stringify(lines[i]).length + 1;
    if (used > budget) break;
    from = i;
  }
  return lines.slice(from);
}
