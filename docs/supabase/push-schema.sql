-- MusicVerse: token push FCM (proyek Supabase Guest/Share, SAMA dengan anon-share-schema.sql).
-- Jalankan SEKALI di SQL Editor SETELAH anon-share-schema.sql (memakai fungsi public.share_allow). Idempoten.
-- Prinsip sama dengan bagikan tanpa akun: tabel DIKUNCI (RLS aktif, TANPA policy, hak tabel dicabut); satu-satunya jalan
-- masuk dari app = 2 fungsi RPC. Hanya Edge Function `send-push` (service_role) yang membaca token.
-- Token FCM bukan rahasia akun, tapi tetap jangan bisa dibaca anon: dengan token orang bisa mengirim push palsu bila kunci server bocor.

create table if not exists public.mv_push_devices (
  install_id  text primary key check (install_id ~ '^[0-9a-f-]{36}$'),
  token       text not null check (char_length(token) between 20 and 400),
  locale      text check (locale is null or char_length(locale) <= 16),
  app_version text check (app_version is null or char_length(app_version) <= 32),
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now()
);
create unique index if not exists mv_push_devices_token_key on public.mv_push_devices (token);
create index if not exists mv_push_devices_updated_idx on public.mv_push_devices (updated_at);
alter table public.mv_push_devices enable row level security;
revoke all on public.mv_push_devices from anon, authenticated;

create or replace function public.register_push_device(
  p_install_id text, p_token text, p_locale text default null, p_app_version text default null)
returns jsonb
language plpgsql
volatile
security definer
set search_path = public, extensions
as $$
begin
  if p_install_id is null or p_install_id !~ '^[0-9a-f-]{36}$' then
    return jsonb_build_object('ok', false, 'error', 'invalid_install');
  end if;
  if p_token is null or char_length(p_token) not between 20 and 400 then
    return jsonb_build_object('ok', false, 'error', 'invalid_token');
  end if;
  if not public.share_allow('push', 30) then
    return jsonb_build_object('ok', false, 'error', 'rate_limited');
  end if;
  -- Token yang sama dari pemasangan lain (mis. data app dihapus lalu pasang ulang) = pindahkan, jangan dobel.
  delete from public.mv_push_devices where token = p_token and install_id <> p_install_id;
  insert into public.mv_push_devices as d (install_id, token, locale, app_version)
  values (p_install_id, p_token, left(p_locale, 16), left(p_app_version, 32))
  on conflict (install_id) do update
    set token = excluded.token, locale = excluded.locale, app_version = excluded.app_version, updated_at = now();
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.unregister_push_device(p_install_id text)
returns jsonb
language plpgsql
volatile
security definer
set search_path = public, extensions
as $$
begin
  if p_install_id is null or p_install_id !~ '^[0-9a-f-]{36}$' then
    return jsonb_build_object('ok', false, 'error', 'invalid_install');
  end if;
  if not public.share_allow('push', 30) then
    return jsonb_build_object('ok', false, 'error', 'rate_limited');
  end if;
  delete from public.mv_push_devices where install_id = p_install_id;
  return jsonb_build_object('ok', true);
end $$;

grant execute on function public.register_push_device(text, text, text, text) to anon, authenticated;
grant execute on function public.unregister_push_device(text) to anon, authenticated;

-- Token yang tidak diperbarui 90 hari dianggap mati (app mendaftar ulang tiap <= 7 hari bila dibuka).
select cron.unschedule(jobid) from cron.job where jobname = 'musicverse-push-cleanup';
select cron.schedule(
  'musicverse-push-cleanup',
  '41 3 * * *',
  $$delete from public.mv_push_devices where updated_at < now() - interval '90 days'$$
);
