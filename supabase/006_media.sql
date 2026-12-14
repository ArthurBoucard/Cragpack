-- Cragpack · Phase 3 · media sync, crew offline status, trip delete by its creator. Run after 005_gear_kind.sql. Safe to re-run.
-- Re-running an earlier file (001 drops every policy on the synced tables) means running this one again after it.
--
-- Beta photos, topos, videos and trip covers (tech spec §4):
--   files   a private Storage bucket "media", one object per file at <trip id>/<media id>.<jpg|mp4>
--   rows    the media table, synced like any other. A phone pushes the row only after its file is up,
--           so a media row on the server always means its file is there for the crew to download.
-- Files are never deleted by a phone: the purge-media Edge Function (supabase/functions) removes, once a day,
-- beta media a week after the trip ends and files nothing uses any more. Covers and trip data stay.

-- ── Tables ─────────────────────────────────────────────────────────────────────────

create table if not exists media (
    id uuid primary key,
    trip_id uuid not null references trip,
    owner_id uuid not null,
    mime text not null check (mime in ('image/jpeg', 'video/mp4')),
    size_bytes bigint not null check (size_bytes between 0 and 26214400),
    created_at bigint not null,
    updated_at bigint not null,
    deleted_at bigint,                -- set by purge-media: gone from the server (phones that have the file keep it)
    server_updated_at timestamptz not null default now()
);

-- Each climber's offline copy of a trip (Crew, 07): how much of the trip's beta their phone holds.
-- One row per climber, not per phone: the last phone to report wins.
create table if not exists member_offline (
    trip_id uuid not null references trip,
    user_id uuid not null,
    saved_bytes bigint not null,
    total_bytes bigint not null,
    updated_at bigint not null,
    deleted_at bigint,
    server_updated_at timestamptz not null default now(),
    primary key (trip_id, user_id)
);
-- Why a copy isn't full: saving (still fetching, or waiting for Wi-Fi or space), paused (by the climber), or partial
-- (everything they kept is there, but they removed some days in Settings → Storage).
alter table member_offline add column if not exists state text not null default 'saving'
    check (state in ('saving', 'paused', 'partial'));

create or replace function synced_tables() returns text[] language sql immutable as $$
    select array['profile', 'trip', 'trip_member', 'media', 'sector', 'day', 'objective', 'interest', 'plan_item', 'beta_item',
        'gear_item', 'gear_claim', 'log_entry', 'member_offline']
$$;

-- A path's trip folder ("<trip id>/<media id>.jpg"), or null when the path isn't one of ours.
create or replace function media_trip(path text) returns uuid language sql immutable as $$
    select case when path ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|mp4)$'
        then split_part(path, '/', 1)::uuid end
$$;
revoke execute on function media_trip(text) from public, anon;
grant execute on function media_trip(text) to authenticated;

-- The file a media row stands for is in the bucket. security definer: reads Storage's own table, so it answers
-- only about your own trips (nobody probes for files elsewhere).
create or replace function media_uploaded(trip uuid, media_id uuid, mime text) returns boolean language sql stable security definer set search_path = public as $$
    select is_member(trip) and exists (select 1 from storage.objects o where o.bucket_id = 'media'
        and o.name = trip::text || '/' || media_id::text || case mime when 'video/mp4' then '.mp4' else '.jpg' end)
$$;
revoke execute on function media_uploaded(uuid, uuid, text) from public, anon;
grant execute on function media_uploaded(uuid, uuid, text) to authenticated;

do $$
declare t text; p record;
begin
    foreach t in array array['media', 'member_offline'] loop
        execute format('drop trigger if exists touch on %I', t);
        execute format('create trigger touch before insert or update on %I for each row execute function touch()', t);
        execute format('alter table %I enable row level security', t);
        execute format('grant select, insert, update on %I to authenticated', t);
        execute format('revoke all on %I from anon', t);
        execute format('create index if not exists %I on %I (trip_id, server_updated_at)', t || '_pull', t);
        for p in select policyname from pg_policies where schemaname = 'public' and tablename = t loop
            execute format('drop policy %I on %I', p.policyname, t);
        end loop;
    end loop;
end $$;

drop trigger if exists keep_columns on media;
create trigger keep_columns before update on media for each row execute function keep_columns('owner_id', 'trip_id');
drop trigger if exists keep_columns on member_offline;
create trigger keep_columns before update on member_offline for each row execute function keep_columns('trip_id', 'user_id');

-- The crew sees a trip's media; you add your own, and only once its file is in the bucket.
create policy member_read on media for select using (is_member(trip_id));
create policy own_add on media for insert with check (owner_id = auth.uid() and is_member(trip_id) and media_uploaded(trip_id, id, mime));
create policy own_edit on media for update using (owner_id = auth.uid()) with check (owner_id = auth.uid() and is_member(trip_id));

create policy member_read on member_offline for select using (is_member(trip_id));
create policy own_add on member_offline for insert with check (user_id = auth.uid() and is_member(trip_id));
create policy own_edit on member_offline for update using (user_id = auth.uid()) with check (user_id = auth.uid() and is_member(trip_id));

-- ── Storage ────────────────────────────────────────────────────────────────────────
-- 25 MB a file (a 2-minute 720p video is ~22 MB), JPEG and MP4 only: what the phone makes at import.

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('media', 'media', false, 26214400, array['image/jpeg', 'video/mp4'])
on conflict (id) do update set public = false, file_size_limit = excluded.file_size_limit, allowed_mime_types = excluded.allowed_mime_types;

-- Members read and add files in their trip's folder. No update (a file never changes) and no delete (purge-media does it).
drop policy if exists cragpack_media_read on storage.objects;
drop policy if exists cragpack_media_add on storage.objects;
create policy cragpack_media_read on storage.objects for select to authenticated
    using (bucket_id = 'media' and public.is_member(public.media_trip(name)));
create policy cragpack_media_add on storage.objects for insert to authenticated
    with check (bucket_id = 'media' and public.is_member(public.media_trip(name)));

-- ── Only the trip's creator deletes it (decided 2026-12-11, replaces organisers in 003) ──
-- Leaving still removes a trip when its last climber goes (leave_trip runs as its owner, not as the caller).
create or replace function trip_delete_guard() returns trigger language plpgsql as $$
begin
    if current_user = 'authenticated' and old.deleted_at is null and new.deleted_at is not null and old.owner_id is distinct from auth.uid() then
        raise exception 'Only the trip''s creator can delete it' using errcode = '42501';
    end if;
    return new;
end $$;

-- ── Join (10): "Save offline · 412 MB" ─────────────────────────────────────────────
-- 002's preview, plus what saving the trip offline would download: the files of its live beta on the server now.
create or replace function invite_preview(token text) returns jsonb language sql stable security definer set search_path = public as $$
    select case when i.revoked_at is not null or t.deleted_at is not null then jsonb_build_object('expired', true)
    else jsonb_build_object(
        'expired', false,
        'trip_id', t.id, 'name', t.name, 'crag', t.crag, 'start_date', t.start_date, 'end_date', t.end_date,
        'inviter', coalesce((
            select jsonb_build_object('name', coalesce(p.name, ''), 'color_index', m.color_index)
            from trip_member m left join profile p on p.id = m.user_id
            where m.trip_id = t.id and m.role = 'organiser' and m.deleted_at is null order by m.joined_at limit 1
        ), jsonb_build_object('name', '', 'color_index', 1)),
        'crew', coalesce((
            select jsonb_agg(jsonb_build_object('name', coalesce(p.name, ''), 'color_index', m.color_index) order by m.joined_at)
            from trip_member m left join profile p on p.id = m.user_id
            where m.trip_id = t.id and m.deleted_at is null
        ), '[]'),
        'media_bytes', (select coalesce(sum(m.size_bytes), 0) from media m where m.trip_id = t.id and m.deleted_at is null
            and exists (select 1 from beta_item b join objective o on o.id = b.objective_id
                where b.media_id = m.id and b.deleted_at is null and o.deleted_at is null))
    ) end
    from invite i join trip t on t.id = i.trip_id
    where i.token = invite_preview.token
$$;
grant execute on function invite_preview(text) to anon, authenticated;

-- ── purge-media (daily): what to remove, and marking it removed ─────────────────────
-- A file stays while it's a live trip's cover, or beta on a live project in a trip that ended at most 7 days ago.
-- Anything else goes after a day's grace (a new file's beta row or cover may still be on its way up),
-- and so do files in the bucket with no live media row (an upload whose row never followed).
create or replace function media_to_purge() returns table (id uuid, path text) language sql stable security definer set search_path = public as $$
    (select m.id, m.trip_id::text || '/' || m.id::text || case m.mime when 'video/mp4' then '.mp4' else '.jpg' end
    from media m
    where m.deleted_at is null and m.server_updated_at < now() - interval '1 day'
      and not exists (select 1 from trip t where t.cover_media_id = m.id and t.deleted_at is null)
      and not exists (
          select 1 from beta_item b join objective o on o.id = b.objective_id join trip t on t.id = o.trip_id
          where b.media_id = m.id and b.deleted_at is null and o.deleted_at is null and t.deleted_at is null
            and current_date <= t.end_date::date + 7))
    union all
    (select null, o.name from storage.objects o
    where o.bucket_id = 'media' and o.created_at < now() - interval '1 day'
      and not exists (select 1 from media m where m.deleted_at is null and public.media_trip(o.name) = m.trip_id
          and o.name = m.trip_id::text || '/' || m.id::text || case m.mime when 'video/mp4' then '.mp4' else '.jpg' end))
    limit 1000
$$;

-- Their files are gone: the rows become tombstones, so every phone hears on its next pull.
create or replace function media_purged(ids uuid[]) returns void language sql security definer set search_path = public as $$
    update media set deleted_at = now_ms(), updated_at = now_ms() where id = any(ids) and deleted_at is null
$$;

-- media_uploaded stays callable by authenticated: the media insert rule runs it as the caller.
revoke execute on function media_to_purge(), media_purged(uuid[]) from public, anon, authenticated;
revoke execute on function media_uploaded(uuid, uuid, text) from public, anon;
grant execute on function media_uploaded(uuid, uuid, text) to authenticated;
grant execute on function media_to_purge(), media_purged(uuid[]) to service_role;
