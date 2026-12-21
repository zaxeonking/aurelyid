-- MusicVerse: database BAGIKAN PLAYLIST TANPA AKUN (proyek Supabase "tanpa akun").
-- Jalankan SEKALI di SQL Editor proyek itu (idempoten: aman dijalankan ulang).
-- Prinsip: tabel DIKUNCI (RLS aktif, TANPA policy, hak tabel dicabut). Satu-satunya jalan masuk = 4 fungsi RPC di bawah.
-- Semua fungsi mengembalikan JSON {"ok":true,...} atau {"ok":false,"error":"<kode>"} dengan HTTP 200, supaya aplikasi
-- bisa membedakan "terlalu sering" dari "tidak ditemukan". Kode galat: rate_limited, invalid_title, invalid_tracks,
-- empty, too_large, invalid_code, not_found, forbidden, busy.
-- Token kelola: dibuat server saat simpan, dikirim SEKALI ke pembuat tautan; di database hanya hash SHA-256-nya.
-- Masa berlaku: tiap tautan hidup 30 HARI sejak dibuat atau terakhir DIPERBARUI pemiliknya (kolom expires_at). Dibaca penerima
-- TIDAK memperpanjang. Lewat batas = dijawab not_found; barisnya dibersihkan harian oleh pg_cron (dan tetap ada pembersihan cadangan saat save).

create extension if not exists pgcrypto with schema extensions;

-- Tabel utama ---------------------------------------------------------------------------------------------------------
create table if not exists public.shared_playlists (
  code         text primary key check (code ~ '^a[2-9a-hjkmnp-z]{9}$'),
  title        text not null check (char_length(title) between 1 and 60),
  tracks       jsonb not null check (jsonb_typeof(tracks) = 'array' and jsonb_array_length(tracks) between 1 and 1000),
  token_hash   text not null,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now(),
  last_read_at timestamptz not null default now(),
  expires_at   timestamptz not null default now() + interval '30 days'
);
-- Tabel lama (dibuat sebelum ada masa berlaku): tambahkan kolomnya; baris lama dapat 30 hari dari sekarang.
alter table public.shared_playlists add column if not exists expires_at timestamptz not null default now() + interval '30 days';
create index if not exists shared_playlists_expires_idx on public.shared_playlists (expires_at);
alter table public.shared_playlists enable row level security;
revoke all on public.shared_playlists from anon, authenticated;

-- Pembatas laju (per IP, per jam) ---------------------------------------------------------------------------------------
create table if not exists public.share_rate (
  bucket       text not null,
  window_start timestamptz not null,
  hits         int not null default 0,
  primary key (bucket, window_start)
);
alter table public.share_rate enable row level security;
revoke all on public.share_rate from anon, authenticated;

-- Pembantu internal (TIDAK diberi hak ke anon) -----------------------------------------------------------------------------
create or replace function public.share_new_code()
returns text
language plpgsql
volatile
set search_path = public, extensions
as $$
declare
  alphabet constant text := '23456789abcdefghjkmnpqrstuvwxyz'; -- 31 huruf/angka, tanpa i, l, o, 0, 1
  bytes bytea := gen_random_bytes(9);
  result text := 'a';                                         -- awalan 'a' = database tanpa akun
  i int;
begin
  for i in 0..8 loop
    result := result || substr(alphabet, (get_byte(bytes, i) % 31) + 1, 1);
  end loop;
  return result;
end $$;

create or replace function public.share_allow(p_kind text, p_limit int)
returns boolean
language plpgsql
volatile
security definer
set search_path = public, extensions
as $$
declare
  hdrs   json := coalesce(nullif(current_setting('request.headers', true), ''), '{}')::json;
  ip     text := coalesce(nullif(trim(split_part(coalesce(hdrs->>'x-forwarded-for', ''), ',', 1)), ''), 'unknown');
  win    timestamptz := date_trunc('hour', now());
  b      text := p_kind || ':' || encode(digest(ip, 'sha256'), 'hex');
  n      int;
begin
  insert into public.share_rate as r (bucket, window_start, hits)
  values (b, win, 1)
  on conflict (bucket, window_start) do update set hits = r.hits + 1
  returning r.hits into n;
  if random() < 0.02 then
    delete from public.share_rate where window_start < now() - interval '2 days';
  end if;
  return n <= p_limit;
end $$;

create or replace function public.share_check_payload(p_title text, p_tracks jsonb)
returns text  -- null = sah; selain itu kode galat
language plpgsql
immutable
as $$
begin
  if p_title is null or char_length(btrim(p_title)) not between 1 and 60 then return 'invalid_title'; end if;
  if p_tracks is null or jsonb_typeof(p_tracks) <> 'array' then return 'invalid_tracks'; end if;
  if jsonb_array_length(p_tracks) = 0 then return 'empty'; end if;
  if jsonb_array_length(p_tracks) > 1000 then return 'too_large'; end if;
  if octet_length(p_tracks::text) > 400000 then return 'too_large'; end if;
  return null;
end $$;

-- Simpan: dapat kode + token kelola -------------------------------------------------------------------------------------------
create or replace function public.save_shared_playlist(p_title text, p_tracks jsonb)
returns jsonb
language plpgsql
volatile
security definer
set search_path = public, extensions
as $$
declare
  problem text := public.share_check_payload(p_title, p_tracks);
  new_code text;
  raw_token text;
  tries int := 0;
begin
  if problem is not null then return jsonb_build_object('ok', false, 'error', problem); end if;
  if not public.share_allow('save', 20) then return jsonb_build_object('ok', false, 'error', 'rate_limited'); end if;
  -- Pembersihan malas: sesekali buang tautan yang sudah lewat masa berlaku lebih dari sehari.
  if random() < 0.05 then
    delete from public.shared_playlists where expires_at < now() - interval '1 day';
  end if;
  raw_token := translate(encode(gen_random_bytes(24), 'base64'), '+/=', '-_');
  loop
    new_code := public.share_new_code();
    begin
      insert into public.shared_playlists (code, title, tracks, token_hash)
      values (new_code, btrim(p_title), p_tracks, encode(digest(raw_token, 'sha256'), 'hex'));
      return jsonb_build_object('ok', true, 'code', new_code, 'token', raw_token);
    exception when unique_violation then
      tries := tries + 1;
      if tries >= 5 then return jsonb_build_object('ok', false, 'error', 'busy'); end if;
    end;
  end loop;
end $$;

-- Ambil per kode (publik; penerima tidak perlu login) --------------------------------------------------------------------------
create or replace function public.get_shared_playlist(p_code text)
returns jsonb
language plpgsql
volatile
security definer
set search_path = public, extensions
as $$
declare
  row_ public.shared_playlists%rowtype;
begin
  if p_code is null or p_code !~ '^a[2-9a-hjkmnp-z]{9}$' then return jsonb_build_object('ok', false, 'error', 'invalid_code'); end if;
  if not public.share_allow('get', 600) then return jsonb_build_object('ok', false, 'error', 'rate_limited'); end if;
  select * into row_ from public.shared_playlists where code = p_code and expires_at > now();
  if not found then return jsonb_build_object('ok', false, 'error', 'not_found'); end if;
  if row_.last_read_at < now() - interval '1 day' then
    update public.shared_playlists set last_read_at = now() where code = p_code;
  end if;
  return jsonb_build_object('ok', true, 'title', row_.title, 'tracks', row_.tracks, 'updated_at', row_.updated_at, 'expires_at', row_.expires_at);
end $$;

-- Perbarui isi tautan sendiri (butuh token kelola) --------------------------------------------------------------------------------
create or replace function public.update_shared_playlist(p_code text, p_token text, p_title text, p_tracks jsonb)
returns jsonb
language plpgsql
volatile
security definer
set search_path = public, extensions
as $$
declare
  problem text := public.share_check_payload(p_title, p_tracks);
  changed int;
begin
  if p_code is null or p_code !~ '^a[2-9a-hjkmnp-z]{9}$' then return jsonb_build_object('ok', false, 'error', 'invalid_code'); end if;
  if problem is not null then return jsonb_build_object('ok', false, 'error', problem); end if;
  if not public.share_allow('manage', 60) then return jsonb_build_object('ok', false, 'error', 'rate_limited'); end if;
  -- Tautan yang sudah lewat masa berlaku dianggap tidak ada (aplikasi lalu membuat tautan baru).
  delete from public.shared_playlists where code = p_code and expires_at <= now();
  update public.shared_playlists
     set title = btrim(p_title), tracks = p_tracks, updated_at = now(), expires_at = now() + interval '30 days'
   where code = p_code and token_hash = encode(digest(coalesce(p_token, ''), 'sha256'), 'hex');
  get diagnostics changed = row_count;
  if changed = 0 then return jsonb_build_object('ok', false, 'error', 'forbidden'); end if;
  return jsonb_build_object('ok', true);
end $$;

-- Cabut tautan sendiri (butuh token kelola) ---------------------------------------------------------------------------------------
create or replace function public.revoke_shared_playlist(p_code text, p_token text)
returns jsonb
language plpgsql
volatile
security definer
set search_path = public, extensions
as $$
declare
  removed int;
begin
  if p_code is null or p_code !~ '^a[2-9a-hjkmnp-z]{9}$' then return jsonb_build_object('ok', false, 'error', 'invalid_code'); end if;
  if not public.share_allow('manage', 60) then return jsonb_build_object('ok', false, 'error', 'rate_limited'); end if;
  delete from public.shared_playlists
   where code = p_code and token_hash = encode(digest(coalesce(p_token, ''), 'sha256'), 'hex');
  get diagnostics removed = row_count;
  if removed = 0 then return jsonb_build_object('ok', false, 'error', 'forbidden'); end if;
  return jsonb_build_object('ok', true);
end $$;

-- Hak eksekusi: hanya 4 fungsi publik untuk anon; pembantu tertutup -------------------------------------------------------------------
revoke all on function public.share_new_code() from public, anon, authenticated;
revoke all on function public.share_allow(text, int) from public, anon, authenticated;
revoke all on function public.share_check_payload(text, jsonb) from public, anon, authenticated;
revoke all on function public.save_shared_playlist(text, jsonb) from public;
revoke all on function public.get_shared_playlist(text) from public;
revoke all on function public.update_shared_playlist(text, text, text, jsonb) from public;
revoke all on function public.revoke_shared_playlist(text, text) from public;
grant execute on function public.save_shared_playlist(text, jsonb) to anon, authenticated;
grant execute on function public.get_shared_playlist(text) to anon, authenticated;
grant execute on function public.update_shared_playlist(text, text, text, jsonb) to anon, authenticated;
grant execute on function public.revoke_shared_playlist(text, text) to anon, authenticated;

-- Pembersihan terjadwal setiap hari pukul 03:17 UTC.
-- Pastikan pg_cron tersedia/diaktifkan di Supabase: Dashboard > Database > Extensions.
create extension if not exists pg_cron with schema pg_catalog;
-- Idempoten: hapus jadwal lama dengan nama yang sama sebelum memasang ulang.
select cron.unschedule(jobid)
from cron.job
where jobname = 'musicverse-share-cleanup';
select cron.schedule(
  'musicverse-share-cleanup',
  '17 3 * * *',
  $$delete from public.shared_playlists where expires_at < now()$$
);
