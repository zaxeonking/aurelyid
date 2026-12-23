import { createHash } from 'node:crypto';
const TYPES = new Set(['announcement', 'artist_release', 'share_updated', 'together_invite', 'together_chat', 'friend_request', 'friend_accept', 'friend_reject', 'friend_message']);

function corsHeaders(req, vars) {
  const origins = (vars.ADMIN_ORIGINS || 'https://aurely.my.id').split(',').map((s) => s.trim());
  const origin = req.headers.origin;
  const headers = { 'content-type': 'application/json', 'cache-control': 'no-store', vary: 'origin' };
  if (origin && origins.includes(origin)) {
    headers['access-control-allow-origin'] = origin;
    headers['access-control-allow-headers'] = 'authorization, content-type';
    headers['access-control-allow-methods'] = 'GET, POST, OPTIONS';
  }
  return headers;
}

async function readJson(req) {
  let raw = '';
  for await (const chunk of req) {
    raw += chunk;
    if (raw.length > 20_000) return { error: [413, 'too_large'] };
  }
  try { return { input: JSON.parse(raw) }; } catch { return { error: [400, 'bad_json'] }; }
}

const replier = (req, res, vars) => {
  const headers = corsHeaders(req, vars);
  return (status, obj) => res.writeHead(status, headers).end(obj ? JSON.stringify(obj) : '');
};

export async function handleFeedback(req, res, { uidOf, feedback, vars }) {
  const reply = replier(req, res, vars);
  if (req.method === 'OPTIONS') return reply(204);
  const path = req.url.split('?')[0];
  if (req.method === 'GET' && path === '/v1/together/feedback/mine') {
    const uid = await uidOf(req);
    return uid ? reply(200, { items: feedback.mine(uid) }) : reply(401, { error: 'unauthorized' });
  }
  if (req.method !== 'POST' || path !== '/v1/together/feedback') return reply(404, { error: 'not_found' });
  const uid = await uidOf(req);
  if (req.headers.authorization && !uid) return reply(401, { error: 'unauthorized' });
  if (uid && (vars.BLOCKED_UIDS || '').split(',').includes(uid)) return reply(403, { error: 'blocked' });
  const { input, error } = await readJson(req);
  if (error) return reply(error[0], { error: error[1] });
  const ip = String(req.headers['x-real-ip'] ?? req.socket?.remoteAddress ?? 'unknown');
  const out = feedback.add(input, { uid, ip });
  return reply(out.status, out.body);
}

export async function handleOfficialChat(req, res, { uidOf, chat, vars, pusher }) {
  const reply = replier(req, res, vars);
  if (req.method === 'OPTIONS') return reply(204);
  const uid = await uidOf(req);
  if (!uid) return reply(401, { error: 'unauthorized' });
  if (req.method === 'GET') return reply(200, { items: chat.messages(uid) });
  if (req.method !== 'POST') return reply(404, { error: 'not_found' });
  if ((vars.BLOCKED_UIDS || '').split(',').includes(uid)) return reply(403, { error: 'blocked' });
  const { input, error } = await readJson(req);
  if (error) return reply(error[0], { error: error[1] });
  const out = chat.fromUser(uid, input?.text);
  const admins = (vars.ADMIN_UIDS || '').split(',').map((s) => s.trim()).filter(Boolean);
  if (out.status === 200 && pusher && admins.length) {
    try {
      await pusher({ type: 'announcement', title: 'Chat baru di admin', body: out.body.message.text, to: { uids: admins } });
    } catch (e) {
      console.error('chat push', e.message);
    }
  }
  return reply(out.status, out.body);
}

const fidOf = (uid) => createHash('sha256').update(`pchat:${uid}`).digest('hex').slice(0, 12);
const uidList = (value) => (value || '').split(',').map((s) => s.trim()).filter(Boolean);

export async function handleRoles(req, res, { vars, boost }) {
  const reply = replier(req, res, vars);
  if (req.method === 'OPTIONS') return reply(204);
  if (req.method !== 'GET') return reply(404, { error: 'not_found' });
  const admin = uidList(vars.ADMIN_UIDS);
  const collaborator = uidList(vars.COLLAB_UIDS).filter((id) => !admin.includes(id));
  const admins = admin.map(fidOf);
  const fromEnv = collaborator.map(fidOf);
  if (!boost) return reply(200, { admin: admins, collaborator: fromEnv });
  const { all, users, collaborators } = boost.read();
  const merged = [...new Set([...fromEnv, ...collaborators])].filter((id) => !admins.includes(id));
  return reply(200, { admin: admins, collaborator: merged, stats: { all, users } });
}

export async function handleAdmin(req, res, { uidOf, pusher, vars, feedback, chat, boost }) {
  const reply = replier(req, res, vars);
  if (req.method === 'OPTIONS') return reply(204);

  const uid = await uidOf(req);
  if (!uid) return reply(401, { error: 'unauthorized' });
  if (!(vars.ADMIN_UIDS || '').split(',').map((s) => s.trim()).includes(uid)) return reply(403, { error: 'not_admin', uid });

  const path = req.url.split('?')[0];
  if (req.method === 'GET' && path === '/v1/together/admin/me') return reply(200, { uid, push: Boolean(pusher) });
  if (req.method === 'GET' && path === '/v1/together/admin/feedback') return reply(200, { items: feedback.list() });
  if (req.method === 'POST' && (path === '/v1/together/admin/feedback/reply' || path === '/v1/together/admin/feedback/delete')) {
    const { input, error } = await readJson(req);
    if (error) return reply(error[0], { error: error[1] });
    if (path.endsWith('/delete')) return feedback.remove(input?.id) ? reply(200, { ok: true }) : reply(404, { error: 'not_found' });
    const item = feedback.reply(input?.id, input?.reply);
    if (!item) return reply(400, { error: 'invalid_reply' });
    let notified = false;
    if (item.uid && pusher) {
      try {
        const out = await pusher({ type: 'announcement', title: 'Balasan dari Aurely', body: item.reply, to: { uids: [item.uid] } });
        notified = out.body?.sent > 0;
      } catch (e) {
        console.error('feedback push', e.message);
      }
    }
    return reply(200, { ok: true, notified });
  }
  if (req.method === 'GET' && path === '/v1/together/admin/chats') return reply(200, { items: chat.list() });
  if (req.method === 'GET' && path === '/v1/together/admin/chats/messages') {
    const target = new URL(req.url, 'http://x').searchParams.get('uid');
    return reply(200, { items: chat.messages(target) });
  }
  if (req.method === 'POST' && path === '/v1/together/admin/chats/send') {
    const { input, error } = await readJson(req);
    if (error) return reply(error[0], { error: error[1] });
    const message = chat.fromAdmin(input?.uid, input?.text);
    if (!message) return reply(400, { error: 'invalid_message' });
    let notified = false;
    if (pusher) {
      try {
        const out = await pusher({ type: 'announcement', title: 'Aurely', body: message.text, route: 'aurely://official', to: { uids: [input.uid.trim()] } });
        notified = out.body?.sent > 0;
      } catch (e) {
        console.error('chat push', e.message);
      }
    }
    return reply(200, { ok: true, message, notified });
  }
  if (boost && req.method === 'GET' && path === '/v1/together/admin/boost') {
    return reply(200, { ...boost.read(), envCollaborators: uidList(vars.COLLAB_UIDS).map(fidOf) });
  }
  if (boost && req.method === 'POST' && (path === '/v1/together/admin/boost/stats' || path === '/v1/together/admin/boost/collaborator')) {
    const { input, error } = await readJson(req);
    if (error) return reply(error[0], { error: error[1] });
    const saved = path.endsWith('/stats') ? boost.setStats(input?.fid ?? null, input?.values) : boost.setCollaborator(input?.fid, input?.on === true);
    return saved ? reply(200, { ok: true }) : reply(400, { error: 'invalid_input' });
  }
  if (req.method !== 'POST' || path !== '/v1/together/admin/push') return reply(404, { error: 'not_found' });
  if (!pusher) return reply(503, { error: 'push_not_configured' });

  const { input, error } = await readJson(req);
  if (error) return reply(error[0], { error: error[1] });
  if (!TYPES.has(input?.type)) return reply(400, { error: 'invalid_type' });
  const uids = Array.isArray(input.uids) ? input.uids : null;
  const to = uids ? { uids } : { topic: 'announcements' };
  if (uids && !uids.length) return reply(400, { error: 'no_target' });
  try {
    const out = await pusher({ type: input.type, title: input.title, body: input.body, route: input.route, to });
    return reply(out.status, out.body);
  } catch (e) {
    console.error('admin push', e.message);
    return reply(502, { error: 'push_failed' });
  }
}
