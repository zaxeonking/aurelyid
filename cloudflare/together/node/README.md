# Server VPS (Node.js)

Butuh Node.js >= 22.13 (SQLite bawaan). Aturan room/chat ada di `../src`, jadi salin folder `together` utuh.

## Tes di Termux (proot Debian)
    node -v                      # kalau < 22.13, pasang Node 22 dari nodejs.org (bukan apt Debian)
    cd cloudflare/together/node
    npm install
    npm test
    FIREBASE_PROJECT_ID=aurely-id npm start
    curl http://127.0.0.1:8787/v1/together/health

## Di VPS
1. Salin folder `together` ke `/opt/together`, lalu `cd /opt/together/node && npm install --omit=dev`.
2. `useradd --system --no-create-home together`
3. Salin `deploy/together.env.example` ke `/etc/together.env`, isi, `chmod 600`.
4. Salin `deploy/together.service` ke `/etc/systemd/system/`, lalu `systemctl enable --now together`.
5. Pasang `deploy/nginx.conf`, lalu jalankan certbot. Cek `/usr/bin/node` memang lokasi Node.

Log: `journalctl -u together`. Data: `/var/lib/together` (backup ke luar VPS saat servis berhenti, atau pakai `sqlite3 .backup`).
