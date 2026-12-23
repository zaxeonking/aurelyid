import { randomBytes } from 'node:crypto';
import { readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const PER_HOUR = 30;
const MAX_PER_THREAD = 500;
const MAX_THREADS = 5000;
const clip = (v) => (typeof v === 'string' ? v.trim().slice(0, 2000) : '');

export function createChatStore(dataDir, { now = () => Date.now() } = {}) {
  const file = join(dataDir, 'official-chat.json');
  let threads = new Map();
  try {
    threads = new Map(JSON.parse(readFileSync(file, 'utf8')));
  } catch (e) {
    if (e.code !== 'ENOENT') throw e;
  }
  const hits = new Map();

  function save() {
    writeFileSync(`${file}.tmp`, JSON.stringify([...threads]), { mode: 0o600 });
    renameSync(`${file}.tmp`, file);
  }

  function append(uid, from, text) {
    const message = { id: randomBytes(8).toString('hex'), at: now(), from, text };
    threads.set(uid, [...(threads.get(uid) ?? []), message].slice(-MAX_PER_THREAD));
    save();
    return message;
  }

  return {
    fromAdmin(uid, input) {
      const text = clip(input);
      const id = typeof uid === 'string' ? uid.trim() : '';
      if (!text || !/^[A-Za-z0-9_-]{1,128}$/.test(id)) return null;
      return append(id, 'admin', text);
    },
    fromUser(uid, input) {
      const text = clip(input);
      if (!text) return { status: 400, body: { error: 'empty' } };
      const t = now();
      if (!threads.has(uid) && threads.size >= MAX_THREADS) return { status: 503, body: { error: 'full' } };
      if (hits.size > 5000) hits.clear();
      let hit = hits.get(uid);
      if (!hit || t - hit.start >= 3_600_000) hits.set(uid, (hit = { start: t, count: 0 }));
      if (++hit.count > PER_HOUR) return { status: 429, body: { error: 'rate' } };
      return { status: 200, body: { ok: true, message: append(uid, 'user', text) } };
    },
    messages: (uid) => threads.get(uid) ?? [],
    list: () => [...threads]
      .map(([uid, messages]) => ({ uid, last: messages.at(-1) }))
      .sort((a, b) => b.last.at - a.last.at),
    removeUser(uid) {
      if (threads.delete(uid)) save();
    },
  };
}
