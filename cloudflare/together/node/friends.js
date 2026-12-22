import { createHash } from 'node:crypto';

const FID_RE = /^[0-9a-f]{12}$/;
const PER_MINUTE = 40;

export const fidOf = (uid) => createHash('sha256').update(`pchat:${uid}`).digest('hex').slice(0, 12);

export function createFriends(project, send, { now = () => Date.now() } = {}) {
  const root = `https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents`;
  const hits = new Map();
  const sent = new Map();

  const requests = new Map();

  async function get(path) {
    const res = await send.api(`${root}/${path}`);
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`firestore ${res.status}`);
    return res.json();
  }

  const str = (f) => f?.stringValue ?? '';

  function limited(uid) {
    const t = now();
    if (hits.size > 5000) hits.clear();
    let h = hits.get(uid);
    if (!h || t - h.start >= 60_000) hits.set(uid, (h = { start: t, count: 0 }));
    return ++h.count > PER_MINUTE;
  }

  async function retract(uid, to, mid, invite = false) {
    const me = fidOf(uid);
    if (!FID_RE.test(String(to)) || to === me || !/^[A-Za-z0-9]{1,40}$/.test(String(mid))) return { status: 400, body: { error: 'invalid_target' } };
    if (limited(uid)) return { status: 429, body: { error: 'rate' } };
    const pair = me < to ? `${me}_${to}` : `${to}_${me}`;
    const skip = { status: 200, body: { sent: 0 } };
    const f = (await get(`friends/${pair}`))?.fields;
    if (!f || str(f.status) !== 'accepted') return skip;
    if (await get(`friends/${pair}/messages/${mid}`)) return skip;
    const target = str((await get(`pushTargets/${to}`))?.fields?.uid);
    if (!target) return skip;
    const name = str(f.names?.mapValue?.fields?.[me]) || me;
    return send({ type: 'friend_retract', title: name, body: 'Pesan dihapus', route: `aurely://friends/${me}`, mid: String(mid), ...(invite ? { invite: '1' } : {}), to: { uids: [target] } });
  }

  async function notify(uid, to) {
    const me = fidOf(uid);
    if (!FID_RE.test(String(to)) || to === me) return { status: 400, body: { error: 'invalid_target' } };
    if (limited(uid)) return { status: 429, body: { error: 'rate' } };

    const pair = me < to ? `${me}_${to}` : `${to}_${me}`;
    const skip = { status: 200, body: { sent: 0 } };
    const f = (await get(`friends/${pair}`))?.fields;
    if (!f) {
      const asked = requests.get(`${pair}:${to}`);
      if (!asked) return skip;
      requests.delete(`${pair}:${to}`);
      if (await get(`blocks/${to}/list/${me}`)) return skip;
      const uidOfAsker = str((await get(`pushTargets/${to}`))?.fields?.uid);
      if (!uidOfAsker) return skip;
      return send({ type: 'friend_reject', title: asked, body: 'Menolak permintaan pertemananmu', to: { uids: [uidOfAsker] } });
    }
    const status = str(f.status);
    const lastAt = f.lastAt?.timestampValue ?? '';
    const name = str(f.names?.mapValue?.fields?.[me]) || me;
    let type, body, mark, room;
    if (status === 'pending' && str(f.from) === me) {
      [type, body, mark] = ['friend_request', 'Mengirim permintaan pertemanan', `req:${f.createdAt?.timestampValue}`];
    } else if (status === 'accepted' && lastAt && str(f.lastFrom) === me) {
      [type, body, mark] = ['friend_message', str(f.lastText), `msg:${lastAt}`];
      if (str(f.lastKind) === 'invite' && str(f.lastText) === 'Ngajak Dengar Bareng' && /^[A-Za-z0-9-]{4,16}$/.test(str(f.lastRef))) {
        [type, body, room] = ['together_invite', 'Ngajak kamu Dengar Bareng', str(f.lastRef)];
      }
    } else if (status === 'accepted' && !lastAt && str(f.from) !== me) {
      [type, body, mark] = ['friend_accept', 'Menerima permintaan pertemananmu', `acc:${f.createdAt?.timestampValue}`];
    } else {
      return skip;
    }
    if (type === 'friend_request') {
      if (requests.size > 5000) requests.clear();
      requests.set(`${pair}:${me}`, str(f.names?.mapValue?.fields?.[to]) || to);
    }
    const key = `${pair}:${me}`;
    if (sent.get(key) === mark) return skip;
    if (await get(`blocks/${to}/list/${me}`)) return skip;
    const target = str((await get(`pushTargets/${to}`))?.fields?.uid);
    if (!target) return skip;
    if (sent.size > 5000) sent.clear();
    sent.set(key, mark);
    return send({ type, title: name, body, route: `aurely://friends/${me}`, ...(room ? { room } : {}), to: { uids: [target] } });
  }

  const drop = (name) => send.api(`https://firestore.googleapis.com/v1/${name}`, { method: 'DELETE' });

  async function dropAll(path) {
    for (let i = 0; i < 200; i++) {
      const docs = (await get(`${path}?pageSize=100`))?.documents ?? [];
      if (!docs.length) return;
      for (const d of docs) if (!(await drop(d.name)).ok) throw new Error('delete_failed');
    }
  }

  async function cleanup(uid) {
    const me = fidOf(uid);
    const res = await send.api(`${root}:runQuery`, {
      method: 'POST',
      body: JSON.stringify({
        structuredQuery: {
          from: [{ collectionId: 'friends' }],
          where: { fieldFilter: { field: { fieldPath: 'members' }, op: 'ARRAY_CONTAINS', value: { stringValue: me } } },
        },
      }),
    });
    if (!res.ok) throw new Error(`firestore ${res.status}`);
    for (const row of await res.json()) {
      if (!row.document) continue;
      const pair = row.document.name.split('/').pop();
      await dropAll(`friends/${pair}/messages`);
      await drop(row.document.name);
    }
    const owned = await send.api(`${root}:runQuery`, {
      method: 'POST',
      body: JSON.stringify({
        structuredQuery: {
          from: [{ collectionId: 'collabs' }],
          where: { fieldFilter: { field: { fieldPath: 'members' }, op: 'ARRAY_CONTAINS', value: { stringValue: me } } },
        },
      }),
    });
    if (!owned.ok) throw new Error(`firestore ${owned.status}`);
    for (const row of await owned.json()) {
      const doc = row.document;
      if (!doc) continue;
      const id = doc.name.split('/').pop();
      if (str(doc.fields?.owner) === me) {
        await dropAll(`collabs/${id}/tracks`);
        await dropAll(`collabs/${id}/plays`);
        await drop(doc.name);
        continue;
      }
      const members = (doc.fields?.members?.arrayValue?.values ?? []).filter((v) => v.stringValue !== me);
      const { [me]: _n, ...names } = doc.fields?.names?.mapValue?.fields ?? {};
      const { [me]: _p, ...photos } = doc.fields?.photos?.mapValue?.fields ?? {};
      const mask = ['members', 'names', 'photos'].map((f) => `updateMask.fieldPaths=${f}`).join('&');
      const res2 = await send.api(`https://firestore.googleapis.com/v1/${doc.name}?${mask}`, {
        method: 'PATCH',
        body: JSON.stringify({ fields: { members: { arrayValue: { values: members } }, names: { mapValue: { fields: names } }, photos: { mapValue: { fields: photos } } } }),
      });
      if (!res2.ok) throw new Error('update_failed');
    }
    const username = str((await get(`handles/${me}`))?.fields?.username);
    if (username) await drop(`projects/${project}/databases/(default)/documents/usernames/${username}`);
    await dropAll(`blocks/${me}/list`);
    for (const path of [`directory/${me}`, `profiles/${me}`, `handles/${me}`, `pushTargets/${me}`]) {
      await drop(`projects/${project}/databases/(default)/documents/${path}`);
    }
  }

  return { notify, retract, cleanup };
}
