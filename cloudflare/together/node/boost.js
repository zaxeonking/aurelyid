import { readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

export const STAT_KEYS = ['songs', 'playlists', 'likes', 'minutes', 'plays', 'uniqueTracks', 'uniqueArtists', 'activeDays'];
const LIMIT = 1_000_000;
const MAX_USERS = 2000;
// Penanda "tak hingga"; sama dengan Int.MAX_VALUE di app.
export const INFINITE = 2147483647;
const FID = /^[0-9a-f]{12}$/;

// Angka tambahan dan role Collaborator yang diatur admin dari app.
export function createBoostStore(dataDir) {
  const file = join(dataDir, 'boost.json');
  let data = { all: {}, users: {}, collaborators: [] };
  try {
    data = { ...data, ...JSON.parse(readFileSync(file, 'utf8')) };
  } catch (e) {
    if (e.code !== 'ENOENT') throw e;
  }

  function save() {
    writeFileSync(`${file}.tmp`, JSON.stringify(data), { mode: 0o600 });
    renameSync(`${file}.tmp`, file);
  }

  return {
    read: () => structuredClone(data),
    /** fid null = semua pengguna. Nilai menggantikan bonus lama; 0 menghapus. */
    setStats(fid, values) {
      if (fid !== null && !(typeof fid === 'string' && FID.test(fid))) return false;
      if (!values || typeof values !== 'object') return false;
      const clean = {};
      for (const [key, value] of Object.entries(values)) {
        if (!STAT_KEYS.includes(key) || !Number.isInteger(value) || (Math.abs(value) > LIMIT && value !== INFINITE)) return false;
        if (value !== 0) clean[key] = value;
      }
      if (fid === null) data.all = clean;
      else if (!Object.keys(clean).length) delete data.users[fid];
      else if (data.users[fid] || Object.keys(data.users).length < MAX_USERS) data.users[fid] = clean;
      else return false;
      save();
      return true;
    },
    setCollaborator(fid, on) {
      if (typeof fid !== 'string' || !FID.test(fid)) return false;
      const rest = data.collaborators.filter((id) => id !== fid);
      if (on && rest.length >= MAX_USERS) return false;
      data.collaborators = on ? [...rest, fid] : rest;
      save();
      return true;
    },
  };
}
