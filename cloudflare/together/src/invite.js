// Listen Together: undangan push ke akun tertentu. Worker TIDAK menyimpan token FCM; ia hanya memanggil Edge Function
// `send-push` (Supabase) memakai PUSH_SECRET (rahasia Worker). Logika murni di sini supaya bisa dites di Node.

export const INVITE_LIMIT = { perHour: 10, windowMs: 3_600_000, maxTracked: 2000 };
export const MAX_INVITE_UIDS = 5;
const UID_RE = /^[A-Za-z0-9_-]{1,128}$/;
export const WEB_BASE = 'https://musicverseid.vercel.app';

/** true = boleh mengirim undangan untuk room [code]. Rem kasar per isolate (sama seperti allowCreate); `hits` disuntik agar bisa diuji. */
export function allowInvite(code, now, hits, cfg = INVITE_LIMIT) {
  if (hits.size > cfg.maxTracked) {
    for (const [k, v] of hits) if (now - v.start >= cfg.windowMs) hits.delete(k);
    if (hits.size > cfg.maxTracked) hits.clear();
  }
  const cur = hits.get(code);
  if (!cur || now - cur.start >= cfg.windowMs) {
    hits.set(code, { start: now, count: 1 });
    return true;
  }
  if (cur.count >= cfg.perHour) return false;
  cur.count += 1;
  return true;
}

export const clean = (v, max) => (typeof v === 'string' ? v.replace(/[\u0000-\u001f\u007f]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, max) : '');

/** Daftar uid yang sah: unik, bentuk uid Firebase, maksimal [MAX_INVITE_UIDS]. Bukan array / kosong = null. */
export function cleanUids(raw) {
  if (!Array.isArray(raw)) return null;
  const out = [...new Set(raw.filter((u) => typeof u === 'string' && UID_RE.test(u)))].slice(0, MAX_INVITE_UIDS);
  return out.length ? out : null;
}

/** Isi permintaan ke `send-push` untuk SATU uid (satu uid = pesan ditandai uid, jadi akun lain di perangkat itu membuangnya). */
export function inviteMessage({ code, hostName, roomTitle, uid }) {
  const who = clean(hostName, 40) || 'Seseorang';
  const room = clean(roomTitle, 60);
  return {
    type: 'together_invite',
    title: `${who} mengajak dengar bareng`,
    body: room ? `${room} — ketuk untuk gabung` : 'Ketuk untuk gabung',
    route: `${WEB_BASE}/t/${code}`,
    to: { uids: [uid] },
  };
}

/** Kirim ke tiap uid (paralel). Mengembalikan jumlah uid yang diterima Edge Function (HTTP 2xx), bukan jumlah perangkat. */
export async function sendInvites({ env, fetchImpl = fetch, code, hostName, roomTitle, uids }) {
  if (!env?.PUSH_URL || !env?.PUSH_SECRET) return { ok: false, err: 'push_not_configured' };
  const results = await Promise.allSettled(
    uids.map((uid) =>
      fetchImpl(env.PUSH_URL, {
        method: 'POST',
        headers: { 'content-type': 'application/json', 'x-push-secret': env.PUSH_SECRET },
        body: JSON.stringify(inviteMessage({ code, hostName, roomTitle, uid })),
      }).then((r) => r.ok),
    ),
  );
  const accepted = results.filter((r) => r.status === 'fulfilled' && r.value === true).length;
  return { ok: accepted > 0, accepted, total: uids.length };
}
