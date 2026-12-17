-- Cragpack · Phase 5 · deleted data leaves the server within 30 days (site/privacy.md). Run after 007_recap.sql. Safe to re-run.
--
-- What was deleted more than 30 days ago loses what it said (names, notes, links, places): an undone climb, a
-- deleted objective, everything in a deleted trip, and the climbs of a deleted account (003_crew.sql tombstones them).
-- The rows stay, blank (ids, dates, deleted_at): a phone that was offline all month still hears the row went, and
-- blanks its own copy. Deleting the rows outright would leave that phone showing them for good.
-- Logbooks outlive trips (D2): a climb on a deleted trip is blanked only once its climber deletes it.
-- purge-media (supabase/functions) runs it daily. Returns how many rows it blanked; a second run blanks none.

create or replace function purge_deleted() returns bigint language plpgsql security definer set search_path = public as $$
declare
    stamp bigint := now_ms();
    due bigint := now_ms() - 30 * 86400000::bigint;
    gone uuid[] := array(select id from trip where deleted_at < due);
    n bigint := 0;
    k bigint;
begin
    update trip set name = '', crag = '', cover_media_id = null, updated_at = stamp
        where id = any(gone) and (name <> '' or crag <> '' or cover_media_id is not null);
    get diagnostics k = row_count; n := n + k;
    -- A deleted trip's rows were never deleted one by one: here they become tombstones too.
    update sector set name = '', approach_note = null, deleted_at = coalesce(deleted_at, stamp), updated_at = stamp
        where (deleted_at < due or trip_id = any(gone)) and (deleted_at is null or name <> '' or approach_note is not null);
    get diagnostics k = row_count; n := n + k;
    update day set notes = '', deleted_at = coalesce(deleted_at, stamp), updated_at = stamp
        where (deleted_at < due or trip_id = any(gone)) and (deleted_at is null or notes <> '');
    get diagnostics k = row_count; n := n + k;
    update objective set name = '', lat = null, lng = null, deleted_at = coalesce(deleted_at, stamp), updated_at = stamp
        where (deleted_at < due or trip_id = any(gone)) and (deleted_at is null or name <> '' or lat is not null or lng is not null);
    get diagnostics k = row_count; n := n + k;
    update beta_item set url = null, text = null, deleted_at = coalesce(deleted_at, stamp), updated_at = stamp
        where (deleted_at < due or trip_id = any(gone)) and (deleted_at is null or url is not null or text is not null);
    get diagnostics k = row_count; n := n + k;
    update gear_item set name = '', deleted_at = coalesce(deleted_at, stamp), updated_at = stamp
        where (deleted_at < due or trip_id = any(gone)) and (deleted_at is null or name <> '');
    get diagnostics k = row_count; n := n + k;
    -- Nothing to blank in these: in a deleted trip they only become tombstones.
    update interest set deleted_at = stamp, updated_at = stamp where trip_id = any(gone) and deleted_at is null;
    get diagnostics k = row_count; n := n + k;
    update plan_item set deleted_at = stamp, updated_at = stamp where trip_id = any(gone) and deleted_at is null;
    get diagnostics k = row_count; n := n + k;
    update gear_claim set deleted_at = stamp, updated_at = stamp where trip_id = any(gone) and deleted_at is null;
    get diagnostics k = row_count; n := n + k;
    -- A logged climb is append-only for everyone else (001_sync.sql); only this job blanks one. Both statements
    -- commit together, so no other write ever sees the guard off.
    alter table log_entry disable trigger append_only;
    update log_entry set snapshot_name = '', snapshot_crag = '', updated_at = stamp
        where deleted_at < due and (snapshot_name <> '' or snapshot_crag <> '');
    get diagnostics k = row_count; n := n + k;
    alter table log_entry enable trigger append_only;
    return n;
end $$;

revoke execute on function purge_deleted() from public, anon, authenticated;
grant execute on function purge_deleted() to service_role;
