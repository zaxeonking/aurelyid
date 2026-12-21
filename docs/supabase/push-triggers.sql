-- MusicVerse: pemicu push otomatis "playlist bagikan diperbarui" (proyek Supabase Guest/Share). Idempoten.
-- Jalankan SETELAH anon-share-schema.sql dan push-schema.sql.
--
-- Cara kerja: saat pemilik memperbarui tautan (update_shared_playlist), pemicu BEFORE UPDATE memanggil Edge Function `send-push`
-- lewat pg_net (tidak menunggu, tidak memblokir pembaruan; galat apa pun ditelan). Tujuannya topik FCM `share_<kode>`:
-- penerima berlangganan topik itu saat menekan "Simpan ke Pustaka" di app, jadi server tidak menyimpan siapa penerimanya.
-- Dibatasi 1 push per playlist per jam (kolom push_notified_at). Hanya kode tanpa akun (a...): tautan akun ada di Firestore.
--
-- Prasyarat SEKALI (ganti nilai; PUSH_SECRET harus SAMA dengan secret Edge Function):
--   select vault.create_secret('<PUSH_SECRET>', 'push_secret');
--   select vault.create_secret('https://<ref-proyek>.supabase.co/functions/v1/send-push', 'push_url');
-- Mengganti nilai kemudian: select vault.update_secret(id, '<nilai baru>') dari vault.secrets (cari lewat name).

create extension if not exists pg_net with schema extensions;

alter table public.shared_playlists add column if not exists push_notified_at timestamptz;

create or replace function public.shared_playlist_push()
returns trigger
language plpgsql
volatile
security definer
set search_path = public, extensions, vault
as $$
declare
  v_secret text;
  v_url    text;
begin
  -- Hanya bila judul/isi lagu benar-benar berubah (memperpanjang masa berlaku saja tidak memicu push).
  if new.tracks is not distinct from old.tracks and new.title is not distinct from old.title then
    return new;
  end if;
  if old.push_notified_at is not null and old.push_notified_at > now() - interval '1 hour' then
    return new;
  end if;
  begin
    select decrypted_secret into v_secret from vault.decrypted_secrets where name = 'push_secret';
    select decrypted_secret into v_url    from vault.decrypted_secrets where name = 'push_url';
    if v_secret is null or v_url is null then
      return new; -- belum disiapkan: diam, jangan ganggu pembaruan
    end if;
    perform net.http_post(
      url     := v_url,
      headers := jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', v_secret),
      body    := jsonb_build_object(
        'type',  'share_updated',
        'title', 'Playlist diperbarui',
        'body',  left(new.title, 100) || ' punya perubahan baru',
        'route', 'musicverse://p/' || new.code,
        'to',    jsonb_build_object('topic', 'share_' || new.code)
      ),
      timeout_milliseconds := 5000
    );
    new.push_notified_at := now();
  exception when others then
    null; -- push gagal tidak boleh menggagalkan pembaruan playlist
  end;
  return new;
end $$;

revoke all on function public.shared_playlist_push() from public, anon, authenticated;

drop trigger if exists shared_playlist_push_trg on public.shared_playlists;
create trigger shared_playlist_push_trg
  before update on public.shared_playlists
  for each row execute function public.shared_playlist_push();
