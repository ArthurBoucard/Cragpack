-- Cragpack · Phase 4 · public recap links (tech spec §7). Run after 006_media.sql. Safe to re-run.
--
-- Copy link on the share card (28): one link per trip, made by any member. The phone uploads the card's PNG
-- to the public bucket "recap" as <token>.png, replacing the last one, and the link is that file's public URL.
-- Whoever has it sees the image and nothing else: anon can't list the bucket or read these tables.
-- Links don't expire; once the trip is deleted, purge-media removes the file and the row (decided 2026-12-14).

create table if not exists recap (
    token text primary key,
    trip_id uuid not null unique references trip,
    created_by uuid not null,
    created_at timestamptz not null default now()
);
alter table recap enable row level security; -- no policies: only the functions below touch it

-- The trip's recap token, made the first time a member shares it (the same token every time after).
create or replace function recap_token(trip uuid) returns text language plpgsql security definer set search_path = public as $$
declare t text;
begin
    if not is_member(trip) or not exists (select 1 from trip where id = recap_token.trip and deleted_at is null) then
        raise exception 'Only the trip''s crew can share its recap' using errcode = '42501';
    end if;
    insert into recap (token, trip_id, created_by) values (new_invite_token(), trip, auth.uid()) on conflict (trip_id) do nothing;
    select token into t from recap where trip_id = trip;
    return t;
end $$;

-- The trip a "<token>.png" path in the bucket belongs to, for the Storage rules.
create or replace function recap_trip(path text) returns uuid language sql stable security definer set search_path = public as $$
    select trip_id from recap where token || '.png' = path
$$;

-- For purge-media: the recaps of deleted trips. Their rows go only after their files have (recaps_purged).
create or replace function recaps_to_purge() returns setof text language sql stable security definer set search_path = public as $$
    select r.token from recap r join trip t on t.id = r.trip_id where t.deleted_at is not null
$$;

create or replace function recaps_purged(tokens text[]) returns void language sql security definer set search_path = public as $$
    delete from recap where token = any(tokens)
$$;

revoke all on table recap from anon, authenticated;
revoke execute on function recap_token(uuid), recap_trip(text) from public, anon;
grant execute on function recap_token(uuid), recap_trip(text) to authenticated;
revoke execute on function recaps_to_purge(), recaps_purged(text[]) from public, anon, authenticated;
grant execute on function recaps_to_purge(), recaps_purged(text[]) to service_role;

-- ── Storage ────────────────────────────────────────────────────────────────────────
-- Public: served at /storage/v1/object/public/recap/<token>.png to anyone with the link. A card is ~0.2–2 MB.

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('recap', 'recap', true, 5242880, array['image/png'])
on conflict (id) do update set public = true, file_size_limit = excluded.file_size_limit, allowed_mime_types = excluded.allowed_mime_types;

-- Members put and replace their trip's image (replacing needs select and update too). No delete: purge-media does it.
drop policy if exists cragpack_recap_read on storage.objects;
drop policy if exists cragpack_recap_add on storage.objects;
drop policy if exists cragpack_recap_replace on storage.objects;
create policy cragpack_recap_read on storage.objects for select to authenticated
    using (bucket_id = 'recap' and public.is_member(public.recap_trip(name)));
create policy cragpack_recap_add on storage.objects for insert to authenticated
    with check (bucket_id = 'recap' and public.is_member(public.recap_trip(name)));
create policy cragpack_recap_replace on storage.objects for update to authenticated
    using (bucket_id = 'recap' and public.is_member(public.recap_trip(name)))
    with check (bucket_id = 'recap' and public.is_member(public.recap_trip(name)));
