// Pengirim push FCM (HTTP v1) di VPS, pengganti Edge Function `send-push` Supabase. Format permintaan sama:
//   { type, title, body, route?, to: { topic } | { uids: [...] } }
// Token perangkat akun dibaca dari Firestore users/{uid}/pushDevices; server tidak menyimpan token.
import { createSign, timingSafeEqual } from 'node:crypto';

const TYPES = new Set(['announcement', 'together_invite', 'together_chat', 'share_updated', 'artist_release', 'friend_request', 'friend_accept', 'friend_message', 'friend_retract']);
const ROUTE_RE = /^(aurely:\/\/|https:\/\/aurely\.my\.id\/(p|t)\/)/i;
const UID_RE = /^[A-Za-z0-9_-]{1,128}$/;
const MAX_UIDS = 100;
const b64url = (v) => Buffer.from(v).toString('base64url');

export function sameSecret(a, b) {
  const x = Buffer.from(String(a ?? ''));
  const y = Buffer.from(String(b ?? ''));
  return x.length > 0 && x.length === y.length && timingSafeEqual(x, y);
}

/** [account] = isi JSON service account Firebase. */
export function createPusher(account, { fetchImpl = fetch, now = () => Date.now() } = {}) {
  const project = account.project_id;
  let cached = null;

  async function accessToken() {
    const t = Math.floor(now() / 1000);
    if (cached && cached.exp - 60 > t) return cached.token;
    const claim = {
      iss: account.client_email,
      scope: 'https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/datastore',
      aud: 'https://oauth2.googleapis.com/token',
      iat: t,
      exp: t + 3600,
    };
    const unsigned = `${b64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }))}.${b64url(JSON.stringify(claim))}`;
    const signature = createSign('RSA-SHA256').update(unsigned).sign(account.private_key, 'base64url');
    const res = await fetchImpl('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: `${unsigned}.${signature}` }).toString(),
      signal: AbortSignal.timeout(10_000),
    });
    if (!res.ok) throw new Error(`oauth ${res.status}`);
    const j = await res.json();
    cached = { token: j.access_token, exp: t + (j.expires_in ?? 3600) };
    return cached.token;
  }

  const call = (at, url, init = {}) =>
    fetchImpl(url, { ...init, headers: { authorization: `Bearer ${at}`, 'content-type': 'application/json' }, signal: AbortSignal.timeout(10_000) });

  async function deliver(at, target, data) {
    const invite = data.type === 'together_invite';
    const chat = data.type === 'together_chat';
    const friend = data.type.startsWith('friend_');
    const res = await call(at, `https://fcm.googleapis.com/v1/projects/${project}/messages:send`, {
      method: 'POST',
      body: JSON.stringify({
        message: {
          ...target,
          data,
          android: {
            priority: invite || chat || friend ? 'HIGH' : 'NORMAL',
            ttl: invite ? (data.room ? '600s' : '120s') : chat ? '300s' : '86400s',
            ...(chat ? { collapse_key: 'together_chat' } : {}),
          },
        },
      }),
    });
    if (res.ok) return 'sent';
    const text = await res.text();
    if (res.status === 404 || text.includes('UNREGISTERED')) return 'dead';
    console.error('fcm', res.status, text.slice(0, 200));
    return 'failed';
  }

  /** Mengembalikan { status, body } untuk jawaban HTTP. */
  async function send(p) {
    const type = String(p?.type ?? '');
    const title = String(p?.title ?? '').trim().slice(0, 80);
    const body = String(p?.body ?? '').trim().slice(0, 240);
    const route = String(p?.route ?? '').trim().slice(0, 512);
    const bad = (error) => ({ status: 400, body: { error } });
    if (!TYPES.has(type) || !title) return bad('invalid_message');
    if (route && !ROUTE_RE.test(route)) return bad('invalid_route');
    const room = String(p?.room ?? '').trim();
    if (room && !/^[A-Za-z0-9-]{4,16}$/.test(room)) return bad('invalid_room');
    const mid = String(p?.mid ?? '').trim();
    if (mid && !/^[A-Za-z0-9]{1,40}$/.test(mid)) return bad('invalid_mid');
    const data = { type, title, body, ...(route ? { route } : {}), ...(room ? { room } : {}), ...(mid ? { mid } : {}), ...(p?.invite === '1' ? { invite: '1' } : {}) };
    const { topic, uids } = p.to ?? {};
    const useTopic = typeof topic === 'string';
    if (useTopic && !/^[a-zA-Z0-9-_.~%]{1,900}$/.test(topic)) return bad('invalid_topic');
    if (!useTopic && !(Array.isArray(uids) && uids.length <= MAX_UIDS)) return bad('no_target');

    const at = await accessToken();
    if (useTopic) {
      const ok = (await deliver(at, { topic }, data)) === 'sent';
      return { status: ok ? 200 : 502, body: { sent: ok ? 1 : 0, mode: 'topic' } };
    }
    // Satu uid ditandai di pesan supaya klien membuang push sisa akun lain di perangkat itu.
    if (uids.length === 1) data.uid = String(uids[0]);
    const count = { targets: 0, sent: 0, removed: 0, failed: 0 };
    for (const uid of uids.map(String).filter((u) => UID_RE.test(u))) {
      const res = await call(at, `https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents/users/${uid}/pushDevices?pageSize=20`);
      if (!res.ok) {
        console.error('firestore', res.status);
        count.failed++;
        continue;
      }
      for (const doc of (await res.json()).documents ?? []) {
        const token = doc.fields?.token?.stringValue;
        if (!token) continue;
        count.targets++;
        const result = await deliver(at, { token }, data);
        if (result === 'sent') count.sent++;
        else if (result === 'failed') count.failed++;
        else {
          count.removed++;
          await call(at, `https://firestore.googleapis.com/v1/${doc.name}`, { method: 'DELETE' }).catch(() => {});
        }
      }
    }
    return { status: 200, body: count };
  }
  /** Panggilan Google API berotorisasi (dipakai friends.js). */
  send.api = async (url, init) => call(await accessToken(), url, init);
  return send;
}
