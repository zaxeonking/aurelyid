// web/api/og.mjs  (GANTI isi berkas lama dengan ini)
// Gambar pratinjau tautan /p/<kode>: DESAIN SAMA dengan poster playlist di aplikasi
// (androidApp/.../ui/library/PlaylistPoster.kt). Ukuran 1200x630. Angka tata letak di sini harus sama dengan di sana.
//
// Dipanggil: /api/og?c=<kode>[&l=en]   (l = bahasa teks "N lagu"/"N songs"; bawaan id)
// Env Vercel: SUPABASE_SHARE_URL, SUPABASE_SHARE_KEY (kode awalan "a"). Kode awalan "u" (Firestore) dibaca lewat ./_share.mjs.
import { ImageResponse } from '@vercel/og';

export const config = { runtime: 'edge' };

const W = 1200;
const H = 630;

// ---- Tata letak (samakan dengan PlaylistPoster.kt) ---------------------------------------------------------------
const CENTER = 330;
const SIDE = 290;
const SIDE_DX = 215;
const SIDE_DY = 28;
const ROT = 9;
const TOP = 56;
const RADIUS = 36;
const TITLE_BASELINE = 492;
const COUNT_BASELINE = 548;
const TEXT_MAX_W = 1020;

// Latar: 'cover' (sampul pertama diperbesar + gelap) atau 'paper' (kertas terang). Samakan dengan POSTER_BACKDROP di aplikasi.
const BACKDROP = 'cover';

const CODE_RE = /^[au][2-9a-hjkmnp-z]{9}$/;

async function loadShare(code) {
  if (code[0] === 'a') {
    const base = process.env.SUPABASE_SHARE_URL;
    const key = process.env.SUPABASE_SHARE_KEY;
    if (!base || !key) return null;
    const res = await fetch(`${base}/rest/v1/rpc/get_shared_playlist`, {
      method: 'POST',
      headers: { apikey: key, 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ p_code: code }),
    });
    if (!res.ok) return null;
    const data = await res.json();
    if (!data || data.ok !== true) return null;
    return { title: data.title, tracks: data.tracks };
  }
  // Kode "u": pakai pengambil data yang sudah ada di _share.mjs (sesuaikan nama fungsinya bila beda).
  const lib = await import('./_share.mjs').catch(() => null);
  const fn = lib && (lib.loadShare || lib.getShare || lib.fetchShare || lib.default);
  if (typeof fn !== 'function') return null;
  const out = await fn(code).catch(() => null);
  return out && out.title ? { title: out.title, tracks: out.tracks } : null;
}

// Kandidat sampul: alamat https unik urut dari lagu pertama (lebih dari 3 supaya ada cadangan bila ada yang rusak).
function candidatesOf(tracks, limit = 12) {
  const seen = new Set();
  const out = [];
  for (const t of Array.isArray(tracks) ? tracks : []) {
    const raw = t && (t.c || t.coverUrl || t.cover);
    if (typeof raw !== 'string' || !raw.startsWith('https://')) continue;
    // YouTube: varian webp tidak didukung pembuat gambar; jpg-nya selalu ada.
    const u = raw.replace(/\/vi_webp\/([^/?]+)\/([a-z0-9_]+)\.webp/i, '/vi/$1/$2.jpg');
    if (!seen.has(u)) {
      seen.add(u);
      out.push(u);
      if (out.length === limit) break;
    }
  }
  return out;
}

function sniff(b) {
  if (b.length > 3 && b[0] === 0xff && b[1] === 0xd8) return 'image/jpeg';
  if (b.length > 4 && b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47) return 'image/png';
  if (b.length > 3 && b[0] === 0x47 && b[1] === 0x49 && b[2] === 0x46) return 'image/gif';
  return null; // webp/avif/html galat dsb. ditolak
}

function toBase64(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return btoa(bin);
}

// Unduh + periksa satu sampul. Satu <img> rusak (404, kedaluwarsa, webp, lambat) membuat SELURUH gambar pratinjau gagal
// dibuat, jadi hanya sampul yang terbukti bisa dibaca yang diteruskan (sebagai data URL). Gagal = null.
async function fetchCover(url) {
  try {
    const ctl = new AbortController();
    const timer = setTimeout(() => ctl.abort(), 3500);
    const res = await fetch(url, { signal: ctl.signal, headers: { Accept: 'image/jpeg,image/png,image/gif,*/*;q=0.5' } });
    if (!res.ok) { clearTimeout(timer); return null; }
    const bytes = new Uint8Array(await res.arrayBuffer());
    clearTimeout(timer);
    if (bytes.length === 0 || bytes.length > 3_000_000) return null;
    const type = sniff(bytes);
    return type ? `data:${type};base64,${toBase64(bytes)}` : null;
  } catch {
    return null;
  }
}

// Ambil sampai 3 sampul yang berhasil dimuat; kurang dari 3 diulang berurutan (samakan dengan fanCovers() di aplikasi).
async function coversOf(tracks) {
  const cands = candidatesOf(tracks);
  const loaded = await Promise.all(cands.map(fetchCover));
  const ok = loaded.filter(Boolean).slice(0, 3);
  if (ok.length === 0) return [];
  const base = ok.slice();
  while (ok.length < 3) ok.push(base[ok.length % base.length]);
  return ok;
}

function ellipsize(text, maxChars) {
  const t = String(text || '').trim();
  return t.length > maxChars ? t.slice(0, maxChars - 1).trimEnd() + '…' : t;
}

function cover(url, size, cx, cy, rotation, seed) {
  const style = {
    position: 'absolute',
    left: cx - size / 2,
    top: cy - size / 2,
    width: size,
    height: size,
    borderRadius: RADIUS,
    overflow: 'hidden',
    display: 'flex',
    transform: `rotate(${rotation}deg)`,
    boxShadow: '0 14px 34px rgba(0,0,0,0.47)',
    background: seed,
  };
  if (url) {
    return { type: 'div', props: { style, children: { type: 'img', props: { src: url, width: size, height: size, style: { width: size, height: size, objectFit: 'cover' } } } } };
  }
  return {
    type: 'div',
    props: { style: { ...style, alignItems: 'center', justifyContent: 'center', color: 'rgba(255,255,255,0.3)', fontSize: size * 0.46 }, children: '♪' },
  };
}

function poster({ title, count, covers, lang }) {
  const dark = BACKDROP === 'cover';
  const ink = dark ? '#ffffff' : '#111111';
  const inkSoft = dark ? 'rgba(255,255,255,0.8)' : '#555555';
  const cx = W / 2;
  const cyCenter = TOP + CENTER / 2;
  const cySide = TOP + SIDE_DY + SIDE / 2;
  const gradients = ['linear-gradient(135deg,#6d28d9,#2563eb)', 'linear-gradient(135deg,#be185d,#f97316)', 'linear-gradient(135deg,#047857,#0ea5e9)'];
  const countLine = !count ? '' : lang === 'en' ? `${count} ${count === 1 ? 'song' : 'songs'}` : `${count} lagu`;

  const children = [];
  if (dark && covers[0]) {
    // Sampul pertama diperbesar + diburamkan + digelapkan (sama dengan latar di aplikasi).
    children.push({
      type: 'img',
      props: {
        src: covers[0],
        width: W,
        height: H,
        style: { position: 'absolute', left: -W * 0.15, top: -H * 0.15, width: W * 1.3, height: H * 1.3, objectFit: 'cover', filter: 'blur(40px) saturate(1.3)' },
      },
    });
  }
  if (dark) {
    children.push({ type: 'div', props: { style: { position: 'absolute', left: 0, top: 0, width: W, height: H, background: 'rgba(0,0,0,0.37)', display: 'flex' } } });
  }
  children.push(cover(covers[1], SIDE, cx - SIDE_DX, cySide, -ROT, gradients[1]));
  children.push(cover(covers[2], SIDE, cx + SIDE_DX, cySide, ROT, gradients[2]));
  children.push(cover(covers[0], CENTER, cx, cyCenter, 0, gradients[0]));
  children.push({
    type: 'div',
    props: {
      style: { position: 'absolute', left: (W - TEXT_MAX_W) / 2, top: TITLE_BASELINE - 50, width: TEXT_MAX_W, display: 'flex', justifyContent: 'center', color: ink, fontSize: 50, fontWeight: 700, letterSpacing: -1 },
      children: ellipsize(title, 38),
    },
  });
  children.push({
    type: 'div',
    props: { style: { position: 'absolute', left: 0, top: COUNT_BASELINE - 32, width: W, display: 'flex', justifyContent: 'center', color: inkSoft, fontSize: 32 }, children: countLine },
  });

  return {
    type: 'div',
    props: {
      style: {
        width: W,
        height: H,
        display: 'flex',
        position: 'relative',
        overflow: 'hidden',
        background: dark ? 'linear-gradient(135deg,#1f1b2e,#0f172a)' : 'linear-gradient(180deg,#ffffff,#d2d2d2)',
      },
      children,
    },
  };
}

export default async function handler(request) {
  const url = new URL(request.url);
  const code = (url.searchParams.get('c') || '').toLowerCase();
  const lang = url.searchParams.get('l') === 'en' ? 'en' : 'id';
  const share = CODE_RE.test(code) ? await loadShare(code).catch(() => null) : null;

  const tracks = share && Array.isArray(share.tracks) ? share.tracks : [];
  const model = share
    ? { title: share.title, count: tracks.length, covers: await coversOf(tracks), lang }
    : { title: 'Aurely', count: 0, covers: [], lang };

  return new ImageResponse(poster(model), {
    width: W,
    height: H,
    headers: { 'cache-control': share ? 'public, max-age=3600, s-maxage=3600' : 'public, max-age=60, s-maxage=60' },
  });
}
