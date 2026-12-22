import { randomBytes } from 'node:crypto';
import { readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const MAX_ITEMS = 2000;
const PER_HOUR = 5;
const clip = (v, n) => (typeof v === 'string' ? v.trim().slice(0, n) : '');

export function createFeedbackStore(dataDir, { now = () => Date.now() } = {}) {
  const file = join(dataDir, 'feedback.json');
  let items = [];
  try {
    items = JSON.parse(readFileSync(file, 'utf8'));
  } catch (e) {
    if (e.code !== 'ENOENT') throw e;
  }
  const hits = new Map();

  function save() {
    writeFileSync(`${file}.tmp`, JSON.stringify(items), { mode: 0o600 });
    renameSync(`${file}.tmp`, file);
  }

  return {
    add(input, { uid, ip }) {
      const message = clip(input?.message, 2000);
      if (message.length < 3) return { status: 400, body: { error: 'empty' } };
      const t = now();
      if (hits.size > 5000) hits.clear();
      let hit = hits.get(ip);
      if (!hit || t - hit.start >= 3_600_000) hits.set(ip, (hit = { start: t, count: 0 }));
      if (++hit.count > PER_HOUR) return { status: 429, body: { error: 'rate' } };
      if (items.length >= MAX_ITEMS) {
        const old = items.findIndex((i) => i.reply);
        if (old < 0) return { status: 503, body: { error: 'full' } };
        items.splice(old, 1);
      }
      const item = {
        id: randomBytes(8).toString('hex'),
        at: t,
        uid: uid ?? null,
        source: input.source === 'app' ? 'app' : 'web',
        version: clip(input.version, 20),
        contact: clip(input.contact, 120),
        message,
        reply: null,
        repliedAt: null,
      };
      items.push(item);
      save();
      return { status: 200, body: { ok: true, id: item.id } };
    },
    list: () => [...items].reverse(),
    mine: (uid) => items.filter((i) => i.uid === uid).reverse().map(({ id, at, message, reply, repliedAt }) => ({ id, at, message, reply, repliedAt })),
    reply(id, text) {
      const item = items.find((i) => i.id === id);
      const reply = clip(text, 2000);
      if (!item || !reply) return null;
      item.reply = reply;
      item.repliedAt = now();
      save();
      return item;
    },
    remove(id) {
      const before = items.length;
      items = items.filter((i) => i.id !== id);
      if (items.length === before) return false;
      save();
      return true;
    },
    removeUser(uid) {
      items = items.filter((i) => i.uid !== uid);
      save();
    },
  };
}
