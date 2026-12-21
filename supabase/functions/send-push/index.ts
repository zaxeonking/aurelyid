// MusicVerse: pengirim push FCM (HTTP v1). Deploy: `supabase functions deploy send-push --no-verify-jwt`
// (JWT Supabase dimatikan; pemanggil dibuktikan lewat header `x-push-secret`). Lihat docs/supabase/PUSH-SETUP.md.
//
// Permintaan (POST JSON):
//   { "type": "announcement" | "together_invite" | "together_chat" | "share_updated" | "artist_release",
//     "title": "...", "body": "...", "route": "musicverse://library",   // route opsional
//     "to": { "topic": "announcements" }                                // siaran / artis: "artist_<kunci>"
//         | { "install_ids": ["..."] }                                  // perangkat (tamu), tabel mv_push_devices
//         | { "uids": ["<uid Firebase>"] } }                            // akun, Firestore users/{uid}/pushDevices
// Pesan SELALU data-only (tanpa blok `notification`): tampilan dikendalikan app (kanal, ikon, rute).

const TYPES = new Set(["announcement", "together_invite", "together_chat", "share_updated", "artist_release"]);
const MAX_TARGETS = 500;
const SECRET = Deno.env.get("PUSH_SECRET") ?? "";
const SB_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SB_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const SA = JSON.parse(Deno.env.get("FCM_SERVICE_ACCOUNT") ?? "{}");
const PROJECT = SA.project_id as string | undefined;

const enc = new TextEncoder();
const b64url = (buf: ArrayBuffer | Uint8Array | string) => {
  const bytes = typeof buf === "string" ? enc.encode(buf) : new Uint8Array(buf as ArrayBuffer);
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

function safeEqual(a: string, b: string): boolean {
  if (a.length !== b.length || a.length === 0) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

// ---- OAuth2 service account (scope FCM + Firestore), di-cache sampai mendekati kedaluwarsa ----
let cached: { token: string; exp: number } | null = null;
async function accessToken(): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  if (cached && cached.exp - 60 > now) return cached.token;
  const pem = String(SA.private_key).replace(/-----[A-Z ]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const head = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = b64url(JSON.stringify({
    iss: SA.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/datastore",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  }));
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, enc.encode(`${head}.${claim}`));
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: `${head}.${claim}.${b64url(sig)}` }),
  });
  if (!res.ok) throw new Error(`oauth ${res.status}`);
  const j = await res.json();
  cached = { token: j.access_token, exp: now + (j.expires_in ?? 3600) };
  return cached.token;
}

// ---- Pencari token ----
type Dev = { token: string; remove: () => Promise<void> };

async function devicesByInstall(ids: string[]): Promise<Dev[]> {
  const clean = ids.filter((i) => /^[0-9a-f-]{36}$/.test(i));
  if (!clean.length) return [];
  const url = `${SB_URL}/rest/v1/mv_push_devices?install_id=in.(${clean.join(",")})&select=install_id,token`;
  const res = await fetch(url, { headers: { apikey: SB_KEY, Authorization: `Bearer ${SB_KEY}` } });
  if (!res.ok) return [];
  const rows = (await res.json()) as { install_id: string; token: string }[];
  return rows.map((r) => ({
    token: r.token,
    remove: async () => {
      await fetch(`${SB_URL}/rest/v1/mv_push_devices?install_id=eq.${r.install_id}`, {
        method: "DELETE",
        headers: { apikey: SB_KEY, Authorization: `Bearer ${SB_KEY}` },
      });
    },
  }));
}

async function devicesByUid(uids: string[], at: string): Promise<Dev[]> {
  const out: Dev[] = [];
  for (const uid of uids) {
    if (!/^[A-Za-z0-9_-]{1,128}$/.test(uid)) continue;
    const base = `https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents`;
    const res = await fetch(`${base}/users/${uid}/pushDevices?pageSize=20`, { headers: { Authorization: `Bearer ${at}` } });
    if (!res.ok) continue;
    const j = await res.json();
    for (const d of (j.documents ?? []) as { name: string; fields?: { token?: { stringValue?: string } } }[]) {
      const token = d.fields?.token?.stringValue;
      if (!token) continue;
      out.push({
        token,
        remove: async () => {
          await fetch(`https://firestore.googleapis.com/v1/${d.name}`, { method: "DELETE", headers: { Authorization: `Bearer ${at}` } });
        },
      });
    }
  }
  return out;
}

// ---- Kirim ----
function messageFor(target: { token?: string; topic?: string }, data: Record<string, string>, type: string) {
  const urgent = type === "together_invite";
  // Chat: pesan basi tidak berguna (ttl singkat) dan yang menumpuk saat perangkat offline diringkas jadi yang terbaru (collapse_key).
  const chat = type === "together_chat";
  return {
    message: {
      ...target,
      data,
      android: {
        priority: urgent || chat ? "HIGH" : "NORMAL",
        ttl: urgent ? "120s" : chat ? "300s" : "86400s",
        ...(chat ? { collapse_key: "together_chat" } : {}),
      },
    },
  };
}

async function send(at: string, body: unknown): Promise<{ ok: boolean; dead: boolean }> {
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${PROJECT}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${at}`, "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (res.ok) return { ok: true, dead: false };
  const txt = await res.text();
  return { ok: false, dead: res.status === 404 || txt.includes("UNREGISTERED") };
}

async function pool<T>(items: T[], n: number, fn: (x: T) => Promise<void>) {
  let i = 0;
  await Promise.all(Array.from({ length: Math.min(n, items.length) }, async () => {
    while (i < items.length) await fn(items[i++]);
  }));
}

const json = (status: number, obj: unknown) =>
  new Response(JSON.stringify(obj), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req) => {
  if (req.method !== "POST") return json(405, { error: "method" });
  if (!SECRET || !safeEqual(req.headers.get("x-push-secret") ?? "", SECRET)) return json(401, { error: "unauthorized" });
  if (!PROJECT || !SA.private_key || !SA.client_email) return json(500, { error: "fcm_not_configured" });

  let p: any;
  try { p = await req.json(); } catch { return json(400, { error: "bad_json" }); }
  const type = String(p.type ?? "");
  const title = String(p.title ?? "").trim().slice(0, 80);
  const text = String(p.body ?? "").trim().slice(0, 240);
  const route = p.route == null ? "" : String(p.route).trim().slice(0, 512);
  if (!TYPES.has(type) || !title) return json(400, { error: "invalid_message" });
  if (route && !/^(musicverse:\/\/|https:\/\/musicverseid\.vercel\.app\/(p|t)\/)/i.test(route)) return json(400, { error: "invalid_route" });

  const to = p.to ?? {};
  const at = await accessToken();
  const base: Record<string, string> = { type, title, body: text };
  if (route) base.route = route;

  // Siaran per topik
  if (typeof to.topic === "string") {
    if (!/^[a-zA-Z0-9-_.~%]{1,900}$/.test(to.topic)) return json(400, { error: "invalid_topic" });
    const r = await send(at, messageFor({ topic: to.topic }, base, type));
    return json(r.ok ? 200 : 502, { sent: r.ok ? 1 : 0, mode: "topic" });
  }

  // Tujuan per perangkat / akun
  let devices: Dev[] = [];
  let extra: Record<string, string> = {};
  if (Array.isArray(to.install_ids)) {
    if (to.install_ids.length > MAX_TARGETS) return json(400, { error: "too_many_targets" });
    devices = await devicesByInstall(to.install_ids.map(String));
  } else if (Array.isArray(to.uids)) {
    if (to.uids.length > MAX_TARGETS) return json(400, { error: "too_many_targets" });
    devices = await devicesByUid(to.uids.map(String), at);
    // Satu uid: ditandai di pesan supaya klien membuang push bila akun yang masuk di perangkat itu berbeda (token sisa akun lama).
    // Banyak uid: tidak ditandai (satu pesan tidak bisa memuat banyak uid); token lama tetap dibersihkan saat FCM menjawab UNREGISTERED.
    if (to.uids.length === 1) extra = { uid: String(to.uids[0]) };
  } else {
    return json(400, { error: "no_target" });
  }

  let sent = 0, removed = 0, failed = 0;
  await pool(devices, 10, async (d) => {
    const r = await send(at, messageFor({ token: d.token }, { ...base, ...extra }, type));
    if (r.ok) sent++;
    else if (r.dead) { removed++; await d.remove().catch(() => {}); }
    else failed++;
  });
  return json(200, { targets: devices.length, sent, removed, failed });
});
