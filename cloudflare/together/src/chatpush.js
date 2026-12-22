import { WEB_BASE, clean } from './invite.js';

export function chatMessage({ code, fromName, text, roomTitle, uid }) {
  const who = clean(fromName, 40) || 'Seseorang';
  const room = clean(roomTitle, 60);
  return {
    type: 'together_chat',
    title: room ? `${who} · ${room}` : who,
    body: clean(text, 120),
    route: `${WEB_BASE}/t/${code}`,
    to: { uids: [uid] },
  };
}

export async function sendChatPushes({ env, fetchImpl = fetch, code, pushes }) {
  if (!env?.PUSH_URL || !env?.PUSH_SECRET || !code) return { ok: false, err: 'push_not_configured' };
  const jobs = [];
  for (const p of pushes ?? []) {
    for (const uid of p.uids ?? []) {
      jobs.push(
        fetchImpl(env.PUSH_URL, {
          method: 'POST',
          headers: { 'content-type': 'application/json', 'x-push-secret': env.PUSH_SECRET },
          body: JSON.stringify(chatMessage({ code, fromName: p.fromName, text: p.text, roomTitle: p.roomTitle, uid })),
        }).then((r) => r.ok),
      );
    }
  }
  const results = await Promise.allSettled(jobs);
  const accepted = results.filter((r) => r.status === 'fulfilled' && r.value === true).length;
  return { ok: accepted > 0, accepted, total: jobs.length };
}
