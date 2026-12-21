// Listen Together v1: utilitas kecil yang dipakai router dan Room. Hanya Web Crypto (ada di Workers dan Node 20+).
// Catatan: docs/catatan/CATATAN-listen-together.md bagian 7.

const HEX = '0123456789abcdef';

/** Byte acak dari crypto.getRandomValues (BUKAN Math.random). Dipakai sebagai `randomBytes` untuk `newRoomCode`. */
export function randomBytes(n) {
  const out = new Uint8Array(n);
  crypto.getRandomValues(out);
  return out;
}

/** Token host: 32 byte acak, base64url tanpa padding (43 karakter). Dikembalikan ke pembuat room SEKALI. */
export function newHostToken() {
  let bin = '';
  for (const b of randomBytes(32)) bin += String.fromCharCode(b);
  return btoa(bin).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
}

/** SHA-256 teks -> heksadesimal huruf kecil. Yang disimpan server hanya hash ini, bukan tokennya. */
export async function sha256Hex(text) {
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text)));
  let out = '';
  for (const b of digest) out += HEX[b >> 4] + HEX[b & 15];
  return out;
}

/** Banding string tanpa berhenti di karakter pertama yang beda (waktu tetap untuk panjang yang sama). */
export function timingSafeEqual(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/** ID pendek acak (10 heksa) untuk koneksi dan anggota. */
export function newShortId() {
  let out = '';
  for (const b of randomBytes(5)) out += HEX[b >> 4] + HEX[b & 15];
  return out;
}
