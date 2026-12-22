const TYPES = new Set(['announcement', 'artist_release', 'share_updated', 'together_invite', 'together_chat', 'friend_request', 'friend_accept', 'friend_reject', 'friend_message']);

export async function handleAdmin(req, res, { uidOf, pusher, vars }) {
  const origins = (vars.ADMIN_ORIGINS || 'https://aurely.my.id').split(',').map((s) => s.trim());
  const origin = req.headers.origin;
  const headers = { 'content-type': 'application/json', 'cache-control': 'no-store', vary: 'origin' };
  if (origin && origins.includes(origin)) {
    headers['access-control-allow-origin'] = origin;
    headers['access-control-allow-headers'] = 'authorization, content-type';
    headers['access-control-allow-methods'] = 'GET, POST, OPTIONS';
  }
  const reply = (status, obj) => res.writeHead(status, headers).end(obj ? JSON.stringify(obj) : '');
  if (req.method === 'OPTIONS') return reply(204);

  const uid = await uidOf(req);
  if (!uid) return reply(401, { error: 'unauthorized' });
  if (!(vars.ADMIN_UIDS || '').split(',').map((s) => s.trim()).includes(uid)) return reply(403, { error: 'not_admin', uid });

  const path = req.url.split('?')[0];
  if (req.method === 'GET' && path === '/v1/together/admin/me') return reply(200, { uid, push: Boolean(pusher) });
  if (req.method !== 'POST' || path !== '/v1/together/admin/push') return reply(404, { error: 'not_found' });
  if (!pusher) return reply(503, { error: 'push_not_configured' });

  let raw = '';
  for await (const chunk of req) {
    raw += chunk;
    if (raw.length > 20_000) return reply(413, { error: 'too_large' });
  }
  let input;
  try { input = JSON.parse(raw); } catch { return reply(400, { error: 'bad_json' }); }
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
