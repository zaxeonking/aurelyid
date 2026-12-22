#!/usr/bin/env node
// Aurely: kirim push "rilis baru" ke pengikut satu artis (topik FCM). Node 18+.
//   PUSH_URL=http://127.0.0.1:8787/v1/together/push PUSH_SECRET=<isi PUSH_SECRET di /etc/together.env> \
//   node send-artist-release.mjs "Nama Artis" "Judul rilis" "Teks singkat" [route]
// Topik dihitung SAMA dengan app (PushRegistrar.artistTopicForName): kunci nama = huruf/angka saja, huruf kecil;
// ASCII dipakai apa adanya (artist_taylorswift), selain itu artist_x + 16 heks pertama SHA-256 kunci UTF-8.
import { createHash } from 'node:crypto';

export function artistTopic(name) {
  const key = [...String(name).toLowerCase()].filter((c) => /[\p{L}\p{Nd}]/u.test(c)).join('');
  if (!key) return null;
  if (key.length <= 80 && /^[a-z0-9]+$/.test(key)) return `artist_${key}`;
  return `artist_x${createHash('sha256').update(key, 'utf8').digest('hex').slice(0, 16)}`;
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const [name, title, body = '', route = 'aurely://search'] = process.argv.slice(2);
  const { PUSH_URL, PUSH_SECRET } = process.env;
  const topic = name && artistTopic(name);
  if (!topic || !title || !PUSH_URL || !PUSH_SECRET) {
    console.error('Pakai: PUSH_URL=... PUSH_SECRET=... node send-artist-release.mjs "Artis" "Judul" ["Teks"] ["route"]');
    process.exit(2);
  }
  const res = await fetch(PUSH_URL, {
    method: 'POST',
    headers: { 'content-type': 'application/json', 'x-push-secret': PUSH_SECRET },
    body: JSON.stringify({ type: 'artist_release', title: `${name}: ${title}`.slice(0, 80), body, route, to: { topic } }),
  });
  console.log(res.status, await res.text());
  process.exit(res.ok ? 0 : 1);
}
