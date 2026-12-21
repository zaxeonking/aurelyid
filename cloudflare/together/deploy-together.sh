#!/bin/bash
# Deploy Worker "musicverse-together" TANPA wrangler (cukup node + token Cloudflare).
# Taruh file ini di folder cloudflare/together (sejajar dengan folder src), lalu:
#   export CF_API_TOKEN=TOKEN_BARU        (template "Edit Cloudflare Workers")
#   bash deploy-together.sh               (deploy pertama: pasang migrasi Room)
#   bash deploy-together.sh ulang         (deploy ulang: tanpa migrasi, hanya bila Worker SUDAH punya semua kelas)
#   bash deploy-together.sh tambah v1     (Worker lama masih di migrasi v1 -> pasang PublicRoomDirectory + PublicChat)
#   bash deploy-together.sh tambah v2     (Worker lama sudah di v2 -> pasang PublicChat saja: chat publik)
# Opsional: export BLOCKED_UIDS="uid1,uid2" (blokir akun; uid ada di Firebase Console > Authentication)
# Opsional: export CF_ACCOUNT_ID=... (kalau tidak diisi, diambil otomatis dari token)

cd "$(dirname "$0")" || exit 1
MODE="${1:-pertama}"
export MODE
export OLD_TAG="${2:-v1}"

if [ -z "$CF_API_TOKEN" ]; then
  echo "CF_API_TOKEN belum diisi. Jalankan: export CF_API_TOKEN=TOKEN_BARU"
  exit 1
fi
if [ ! -d src ]; then
  echo "Folder src tidak ada. Jalankan dari cloudflare/together."
  exit 1
fi

node --input-type=module - <<'EOF'
import { readFileSync, readdirSync } from 'node:fs';

const API = 'https://api.cloudflare.com/client/v4';
const TOKEN = process.env.CF_API_TOKEN;
const NAME = 'musicverse-together';
const first = process.env.MODE === 'pertama';
const tambah = process.env.MODE === 'tambah';
const oldTag = process.env.OLD_TAG || 'v1';
const headers = { Authorization: `Bearer ${TOKEN}` };

async function cf(path, init = {}) {
  const res = await fetch(API + path, { ...init, headers: { ...headers, ...(init.headers || {}) } });
  const body = await res.json().catch(() => ({}));
  if (!res.ok || body.success === false) {
    console.error('GAGAL', res.status, path);
    console.error(JSON.stringify(body.errors || body, null, 2));
    process.exit(1);
  }
  return body.result;
}

// 1. Account ID
let account = process.env.CF_ACCOUNT_ID;
if (!account) {
  const accounts = await cf('/accounts');
  if (!accounts.length) { console.error('Token tidak melihat akun mana pun.'); process.exit(1); }
  account = accounts[0].id;
  if (accounts.length > 1) console.log('Ada >1 akun, memakai:', accounts[0].name, '(set CF_ACCOUNT_ID untuk memilih)');
}

// 2. Metadata: sama dengan wrangler.toml
const metadata = {
  main_module: 'index.js',
  compatibility_date: '2026-11-01',
  keep_bindings: ['secret_text'], // rahasia yang sudah diset (mis. PUSH_SECRET) jangan terhapus saat kode diganti
  bindings: [
    { type: 'durable_object_namespace', name: 'ROOM', class_name: 'Room' },
    { type: 'durable_object_namespace', name: 'DIRECTORY', class_name: 'PublicRoomDirectory' },
    { type: 'durable_object_namespace', name: 'PCHAT', class_name: 'PublicChat' },
    { type: 'plain_text', name: 'FIREBASE_PROJECT_ID', text: 'musicverse-app' },
    // Akun diblokir: export BLOCKED_UIDS="uid1,uid2" sebelum deploy. Harus diisi lagi tiap deploy (kosong = tidak ada yang diblokir).
    { type: 'plain_text', name: 'BLOCKED_UIDS', text: process.env.BLOCKED_UIDS || '' },
  ],
};
// Sama dengan [[migrations]] di wrangler.toml: v1 Room, v2 PublicRoomDirectory, v3 PublicChat (semuanya SQLite).
if (first) {
  metadata.migrations = {
    new_tag: 'v3',
    steps: [{ new_sqlite_classes: ['Room'] }, { new_sqlite_classes: ['PublicRoomDirectory'] }, { new_sqlite_classes: ['PublicChat'] }],
  };
}
if (tambah) {
  const steps = oldTag === 'v1' ? [{ new_sqlite_classes: ['PublicRoomDirectory'] }, { new_sqlite_classes: ['PublicChat'] }] : [{ new_sqlite_classes: ['PublicChat'] }];
  if (oldTag !== 'v1' && oldTag !== 'v2') { console.error('Argumen kedua harus v1 atau v2 (migrasi yang sudah terpasang sekarang).'); process.exit(1); }
  metadata.migrations = { old_tag: oldTag, new_tag: 'v3', steps };
}

// 3. Semua berkas src/*.js sebagai modul
const form = new FormData();
form.append('metadata', new Blob([JSON.stringify(metadata)], { type: 'application/json' }), 'metadata.json');
const files = readdirSync('src').filter((f) => f.endsWith('.js'));
for (const f of files) {
  form.append(f, new Blob([readFileSync('src/' + f)], { type: 'application/javascript+module' }), f);
}
console.log('Mengirim', files.length, 'berkas:', files.join(', '), '| mode:', first ? 'pertama (+migrasi v1-v3)' : tambah ? `tambah (migrasi ${oldTag} -> v3)` : 'ulang');

if (process.env.DRY_RUN) { console.log(JSON.stringify(metadata, null, 2)); process.exit(0); }

await cf(`/accounts/${account}/workers/scripts/${NAME}`, { method: 'PUT', body: form });
console.log('Kode terkirim.');

// 4. Hidupkan alamat workers.dev
await cf(`/accounts/${account}/workers/scripts/${NAME}/subdomain`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ enabled: true }),
});
const sub = await cf(`/accounts/${account}/workers/subdomain`);
const url = `https://${NAME}.${sub.subdomain}.workers.dev`;
console.log('\nSELESAI. Alamat server:', url);
console.log('Cek:', url + '/v1/together/health   (harus ada "auth":true)');
console.log('Cek chat publik:', url + '/v1/together/pchat/ws   (harus {"err":"expected_websocket"}, bukan not_found)');
EOF
