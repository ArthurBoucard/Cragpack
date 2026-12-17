// Runs the supabase/*.sql files on an in-memory Postgres (PGlite) with a stand-in for Supabase's auth,
// then checks the access rules and the pull function. Nothing touches the real project.
//   npm i --no-save @electric-sql/pglite && node supabase/check.mjs
import { readFileSync, readdirSync } from 'node:fs'
import assert from 'node:assert/strict'

const { PGlite } = await import(process.env.PGLITE ?? '@electric-sql/pglite')
const db = new PGlite()
const dir = new URL('.', import.meta.url)

// Supabase gives us auth.users, auth.uid() (the caller, from the JWT) and the "authenticated" role.
await db.exec(`
  create schema auth;
  create table auth.users (id uuid primary key);
  create function auth.uid() returns uuid language sql stable as
    $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
  create role authenticated;
  create role anon;
  create role service_role;
  grant usage on schema auth to authenticated, anon;
  grant usage on schema public to authenticated, anon, service_role;
  -- Storage: the two tables 006 uses, with row-level security on as in Supabase.
  create schema storage;
  create table storage.buckets (id text primary key, name text not null, public boolean default false,
    file_size_limit bigint, allowed_mime_types text[]);
  create table storage.objects (id uuid primary key default gen_random_uuid(), bucket_id text references storage.buckets,
    name text not null, created_at timestamptz not null default now(), unique (bucket_id, name));
  alter table storage.objects enable row level security;
  grant usage on schema storage to authenticated, anon;
  -- Supabase grants Storage's tables to its roles; only the policies decide.
  grant select, insert, update, delete on storage.objects to authenticated;
  grant select on storage.objects to anon;
`)
// Like a new Supabase project: no table grants to the app's roles, so the files must grant what they need.
// Functions keep Postgres's default (anyone may run them); the files revoke what's internal. Run twice: safe to re-run.
for (let i = 0; i < 2; i++) {
  for (const file of readdirSync(dir).filter(f => f.endsWith('.sql')).sort()) {
    await db.exec(readFileSync(new URL(file, dir), 'utf8'))
  }
}

const LEA = '00000000-0000-4000-8000-00000000000a'
const TOM = '00000000-0000-4000-8000-00000000000b'
const TRIP = '00000000-0000-4000-8000-0000000000f1'
const OBJ = '00000000-0000-4000-8000-0000000000b1'
await db.exec(`insert into auth.users values ('${LEA}'), ('${TOM}')`)

/** Runs sql as the given signed-in user (or anon without one), like PostgREST does. */
async function as(user, sql, params = []) {
  await db.exec(`set role ${user ? 'authenticated' : 'anon'}; select set_config('request.jwt.claim.sub', '${user ?? ''}', false);`)
  try { return await db.query(sql, params) } finally { await db.exec('reset role') }
}
const fails = async (user, sql) => assert.rejects(as(user, sql), /row-level security|violates/, sql)

// Léa creates a trip, joins it as organiser, adds an objective and stars it.
await as(LEA, `insert into profile (id, name, updated_at) values ('${LEA}', 'Léa', 1)`)
await as(LEA, `insert into trip (id, name, crag, start_date, end_date, owner_id, created_at, updated_at)
  values ('${TRIP}', 'Font Easter', 'Fontainebleau', '2026-04-17', '2026-04-21', '${LEA}', 1, 1)
  on conflict (id) do update set name = excluded.name`) // the phone's push is always an upsert
await as(LEA, `insert into trip_member values ('${TRIP}', '${LEA}', 'organiser', 1, 1, 1)
  on conflict (trip_id, user_id) do update set role = excluded.role`)
await fails(LEA, `insert into objective (id, trip_id, name, style, grade_scale, grade_value, created_by, created_at, updated_at)
  values (gen_random_uuid(), '${TRIP}', 'Forged', 'boulder', 'Font', '6A', '${TOM}', 1, 1)`) // made by someone else? no
await as(LEA, `insert into objective (id, trip_id, name, style, grade_scale, grade_value, created_by, created_at, updated_at)
  values ('${OBJ}', '${TRIP}', 'La Joker', 'boulder', 'Font', '7A', '${LEA}', 1, 1)`)
await as(LEA, `insert into interest (objective_id, user_id, updated_at) values ('${OBJ}', '${LEA}', 1)`)
assert.equal((await as(LEA, `select trip_id from interest`)).rows[0].trip_id, TRIP, 'interest takes its trip from the objective')

// An edit is pushed as an update of just the changed fields (PostgREST PATCH), like the phone does.
assert.equal((await as(LEA, `update trip set name = 'Font Easter!', updated_at = 2 where id = '${TRIP}'`)).affectedRows, 1)
await assert.rejects(as(LEA, `update trip set owner_id = '${TOM}' where id = '${TRIP}'`), /owner_id can't change/)

// A logged climb can be undone (deleted_at) but not rewritten.
const LOG = '00000000-0000-4000-8000-0000000000c1'
await as(LEA, `insert into log_entry (id, user_id, style, date, trip_id, objective_id, snapshot_name, snapshot_grade_scale,
  snapshot_grade_value, snapshot_crag, created_at, updated_at) values ('${LOG}', '${LEA}', 'sent', '2026-04-18', '${TRIP}', '${OBJ}',
  'La Joker', 'Font', '7A', 'Fontainebleau', 1, 1) on conflict (id) do update set style = excluded.style`)
assert.equal((await as(LEA, `update log_entry set deleted_at = 3, updated_at = 3 where id = '${LOG}'`)).affectedRows, 1)
await assert.rejects(as(LEA, `update log_entry set style = 'flash' where id = '${LOG}'`), /only be undone/)

// Tom isn't in the trip: he sees nothing and can't write into it or add himself.
assert.equal((await as(TOM, `select * from trip`)).rows.length, 0)
assert.equal((await as(TOM, `select * from objective`)).rows.length, 0)
assert.equal((await as(TOM, `select * from profile where id = '${LEA}'`)).rows.length, 0)
await fails(TOM, `insert into trip_member values ('${TRIP}', '${TOM}', 'member', 2, 1, 1)`)
await fails(TOM, `insert into sector (id, trip_id, name, created_at, updated_at) values (gen_random_uuid(), '${TRIP}', 'Bas Cuvier', 1, 1)`)
await fails(TOM, `insert into interest (objective_id, user_id, updated_at) values ('${OBJ}', '${TOM}', 1)`)
assert.equal((await as(TOM, `update trip set name = 'Mine' where id = '${TRIP}'`)).affectedRows ?? 0, 0)
await fails(TOM, `insert into trip (id, name, crag, start_date, end_date, owner_id, created_at, updated_at)
  values (gen_random_uuid(), 'x', 'x', '2026-01-01', '2026-01-01', '${LEA}', 1, 1)`)

// Léa can't star or claim on someone else's behalf.
await fails(LEA, `insert into interest (objective_id, user_id, updated_at) values ('${OBJ}', '${TOM}', 2)`)

// Pull: everything on a new trip; nothing new after the cursor; Tom gets nothing.
const pull = async (user, cursors) => (await as(user, `select sync_pull($1::jsonb) as r`, [JSON.stringify(cursors)])).rows[0].r
const first = await pull(LEA, {})
assert.deepEqual(first.trips, [TRIP])
assert.equal(first.trip[0].name, 'Font Easter!')
assert.equal(first.objective.length, 1)
assert.equal(first.interest.length, 1)
assert.equal(first.profile[0].name, 'Léa')
// Inside the 30 s overlap the same rows come again (harmless: the phone upserts them)…
const again = await pull(LEA, { [TRIP]: first.cursor, me: first.cursor })
assert.equal(again.trip.length, 1)
// …and after it, nothing has changed.
const later = await pull(LEA, { [TRIP]: new Date().toISOString(), me: new Date().toISOString() })
assert.equal(later.trip.length + later.objective.length, 0)
const tom = await pull(TOM, {})
assert.deepEqual([tom.trips, tom.trip, tom.objective], [[], [], []])

// ── Invites (002) ──
const fn = async (user, sql) => Object.values((await as(user, sql)).rows[0])[0]
const token = await fn(LEA, `select invite_token('${TRIP}')`)
assert.equal(await fn(LEA, `select invite_token('${TRIP}')`), token, 'one live link per trip')
await assert.rejects(as(TOM, `select invite_token('${TRIP}')`), /crew can invite/)
await assert.rejects(as(null, `select join_trip('${token}')`), /permission denied|Sign in/)
await assert.rejects(as(null, `select * from invite`), /permission denied/)

const preview = await fn(null, `select invite_preview('${token}')`) // no account needed to see it
assert.deepEqual([preview.expired, preview.name, preview.inviter.name, preview.inviter.color_index, preview.crew.length], [false, 'Font Easter!', 'Léa', 1, 1])
assert.equal(await fn(null, `select invite_preview('nope')`), null)

assert.equal(await fn(TOM, `select join_trip('${token}')`), TRIP)
assert.equal(await fn(TOM, `select join_trip('${token}')`), TRIP, 'joining twice is harmless')
assert.equal((await as(TOM, `select * from objective`)).rows.length, 1, 'a new member sees the trip')
const tomPull = await pull(TOM, {})
assert.deepEqual([tomPull.trips, tomPull.objective.length, tomPull.profile.length], [[TRIP], 1, 1])
assert.equal((await as(TOM, `select color_index from trip_member where user_id = '${TOM}'`)).rows[0].color_index, 2)

await assert.rejects(as(TOM, `select reset_invite('${TRIP}')`), /Only organisers/)

// Crew changes only through the functions: no promoting yourself, moving your membership, or editing removals.
await assert.rejects(as(TOM, `update trip_member set role = 'organiser' where user_id = '${TOM}'`), /Crew changes go through/)
await assert.rejects(as(TOM, `update trip_member set trip_id = gen_random_uuid() where user_id = '${TOM}'`), /trip_id can't change/)
await assert.rejects(as(LEA, `update trip_member set deleted_at = 9 where user_id = '${LEA}'`), /Crew changes go through/)
await as(LEA, `select remove_climber('${TRIP}', '${TOM}')`) // the organiser removes Tom
assert.equal((await as(TOM, `select * from objective`)).rows.length, 0, 'removed: the trip is gone')
// A climb Tom logged offline before being removed still reaches his logbook on the server (D2).
await as(TOM, `insert into log_entry (id, user_id, style, date, trip_id, objective_id, snapshot_name, snapshot_grade_scale,
  snapshot_grade_value, snapshot_crag, created_at, updated_at) values (gen_random_uuid(), '${TOM}', 'flash', '2026-04-18', '${TRIP}', '${OBJ}',
  'La Joker', 'Font', '7A', 'Fontainebleau', 1, 1)`)
await assert.rejects(as(TOM, `update trip_member set deleted_at = null where user_id = '${TOM}'`), /Crew changes go through/)
assert.equal(await fn(TOM, `select join_trip('${token}')`), TRIP, '…until he joins again with the link')
const fresh = await fn(LEA, `select reset_invite('${TRIP}')`)
assert.notEqual(fresh, token)
assert.equal((await fn(null, `select invite_preview('${token}')`)).expired, true)
await assert.rejects(as(TOM, `select join_trip('${token}')`), /expired/)

// ── Crew (003) ──
const role = async (user) => (await db.query(`select role, deleted_at from trip_member where trip_id = '${TRIP}' and user_id = '${user}'`)).rows[0]
await assert.rejects(as(TOM, `select make_organiser('${TRIP}', '${TOM}')`), /Only organisers/)
await as(LEA, `select make_organiser('${TRIP}', '${TOM}')`)
assert.equal((await role(TOM)).role, 'organiser')

await as(LEA, `select leave_trip('${TRIP}')`)
assert.equal((await as(LEA, `select * from objective`)).rows.length, 0, 'left: the trip is gone')
await assert.rejects(as(LEA, `select remove_climber('${TRIP}', '${TOM}')`), /Only organisers/)

await fn(LEA, `select join_trip('${fresh}')`) // back as a plain member
// Only the trip's creator deletes it (006): Tom is an organiser, but Léa made the trip.
await assert.rejects(as(TOM, `update trip set deleted_at = 1 where id = '${TRIP}'`), /Only the trip's creator/)
await assert.rejects(as(TOM, `select remove_climber('${TRIP}', '${TOM}')`), /Leave trip/)

await as(TOM, `select leave_trip('${TRIP}')`) // the last organiser goes: Léa, the longest-standing climber, takes over
assert.equal((await role(LEA)).role, 'organiser')

await as(LEA, `select delete_account()`) // Léa was the last climber: the trip goes with her account
assert.notEqual((await db.query(`select deleted_at from trip where id = '${TRIP}'`)).rows[0].deleted_at, null)
assert.equal((await fn(null, `select invite_preview('${fresh}')`)).expired, true, 'and its link with it')
assert.notEqual((await db.query(`select deleted_at from log_entry where id = '${LOG}'`)).rows[0].deleted_at, null)
assert.equal((await db.query(`select * from auth.users where id = '${LEA}'`)).rows.length, 0)
assert.equal((await db.query(`select * from profile where id = '${LEA}'`)).rows.length, 0)

// ── Conflicts (004): the server says who moved a plan item, whatever the phone sends ──
const TRIP2 = '00000000-0000-4000-8000-0000000000f2', OBJ2 = '00000000-0000-4000-8000-0000000000b2', DAY = '00000000-0000-4000-8000-0000000000d1'
await as(TOM, `insert into trip (id, name, crag, start_date, end_date, owner_id, created_at, updated_at) values ('${TRIP2}', 'Magic Wood', 'Averstal', '2026-07-01', '2026-07-05', '${TOM}', 1, 1)`)
await as(TOM, `insert into trip_member values ('${TRIP2}', '${TOM}', 'organiser', 1, 1, 1)`)
await as(TOM, `insert into objective (id, trip_id, name, style, grade_scale, grade_value, created_by, created_at, updated_at)
  values ('${OBJ2}', '${TRIP2}', 'Bügeleisen', 'boulder', 'Font', '7B', '${TOM}', 1, 1)`)
await as(TOM, `insert into plan_item (objective_id, day_id, order_key, updated_at, updated_by) values ('${OBJ2}', '${DAY}', 'a', 1, '${LEA}')`)
assert.equal((await db.query(`select updated_by from plan_item where objective_id = '${OBJ2}'`)).rows[0].updated_by, TOM)

// Internal helpers aren't callable from the app.
await assert.rejects(as(TOM, `select keep_an_organiser('${TRIP2}')`), /permission denied/)
await assert.rejects(as(TOM, `select leave_as('${TRIP2}', '${TOM}')`), /permission denied/)

// ── Media (006) ──
const SAM = '00000000-0000-4000-8000-00000000000c'
const PHOTO = '00000000-0000-4000-8000-0000000000e1', BETA = '00000000-0000-4000-8000-0000000000e2'
await db.exec(`insert into auth.users values ('${SAM}')`)
const file = (id, trip = TRIP2, ext = 'jpg') => `insert into storage.objects (bucket_id, name) values ('media', '${trip}/${id}.${ext}')`
const mediaRow = (id, owner = TOM, trip = TRIP2) => `insert into media (id, trip_id, owner_id, mime, size_bytes, created_at, updated_at)
  values ('${id}', '${trip}', '${owner}', 'image/jpeg', 400000, 1, 1)`
await fails(SAM, file(PHOTO)) // not in the trip
await fails(TOM, `insert into storage.objects (bucket_id, name) values ('media', '${TRIP2}/notes.txt')`) // not one of ours
await fails(TOM, mediaRow(PHOTO)) // the row before its file: no
await as(TOM, file(PHOTO))
await fails(TOM, mediaRow(PHOTO, SAM)) // in someone else's name: no
await as(TOM, mediaRow(PHOTO))
assert.equal((await as(TOM, `update storage.objects set name = 'x'`)).affectedRows, 0, 'media files never change')
assert.equal((await as(TOM, `delete from storage.objects`)).affectedRows, 0, 'only purge-media removes them')
await as(TOM, `insert into beta_item (id, objective_id, type, media_id, created_by, created_at, updated_at)
  values ('${BETA}', '${OBJ2}', 'photo', '${PHOTO}', '${TOM}', 1, 1)`)
assert.equal((await as(SAM, `select * from media`)).rows.length, 0, 'outsiders see no media')
assert.equal((await as(SAM, `select * from storage.objects`)).rows.length, 0, 'nor files')
assert.equal((await as(SAM, `select media_uploaded('${TRIP2}', '${PHOTO}', 'image/jpeg') as up`)).rows[0].up, false, 'nor can they probe for one')
const COVER = '00000000-0000-4000-8000-0000000000e3'
await as(TOM, file(COVER))
await as(TOM, mediaRow(COVER))
await as(TOM, `update trip set cover_media_id = '${COVER}' where id = '${TRIP2}'`) // a cover: Save offline doesn't fetch it
const sam = await fn(TOM, `select invite_token('${TRIP2}')`)
assert.equal((await fn(null, `select invite_preview('${sam}')`)).media_bytes, 400000, 'Join shows what Save offline fetches')
await db.exec(`update trip set cover_media_id = null where id = '${TRIP2}'; delete from media where id = '${COVER}'; delete from storage.objects where name like '%${COVER}%'`)
await fn(SAM, `select join_trip('${sam}')`)
assert.equal((await pull(SAM, {})).media[0].id, PHOTO, 'a new member pulls the media rows')
assert.equal((await as(SAM, `select * from storage.objects`)).rows.length, 1, 'and can download the file')
await assert.rejects(as(SAM, `update trip set deleted_at = 1 where id = '${TRIP2}'`), /Only the trip's creator/)

// Crew offline status: everyone reads it, each climber writes only their own.
await as(SAM, `insert into member_offline (trip_id, user_id, saved_bytes, total_bytes, updated_at) values ('${TRIP2}', '${SAM}', 1, 2, 1)`)
await fails(SAM, `insert into member_offline (trip_id, user_id, saved_bytes, total_bytes, updated_at) values ('${TRIP2}', '${TOM}', 2, 2, 1)`)
assert.equal((await pull(TOM, {})).member_offline[0].saved_bytes, 1)
assert.equal((await pull(TOM, {})).member_offline[0].state, 'saving')
await as(SAM, `update member_offline set state = 'paused' where user_id = '${SAM}'`)
await fails(SAM, `update member_offline set state = 'gone' where user_id = '${SAM}'`)

// purge-media: only the service role asks; nothing is due while the trip is live and the files are new.
await assert.rejects(as(TOM, `select * from media_to_purge()`), /permission denied/)
await assert.rejects(as(TOM, `select media_purged(array['${PHOTO}'::uuid])`), /permission denied/)
const due = async () => (await db.query(`select id, path from media_to_purge()`)).rows
assert.deepEqual(await due(), [])
// Two days on (replica mode: touch() would stamp the row with now()).
await db.exec(`set session_replication_role = replica; update media set server_updated_at = now() - interval '2 days'; set session_replication_role = default; update storage.objects set created_at = now() - interval '2 days'`)
await db.exec(`update trip set end_date = '2099-01-01' where id = '${TRIP2}'`)
assert.deepEqual(await due(), [], 'live beta stays')
await db.exec(`update trip set end_date = to_char(current_date - 8, 'YYYY-MM-DD') where id = '${TRIP2}'`)
assert.deepEqual(await due(), [{ id: PHOTO, path: `${TRIP2}/${PHOTO}.jpg` }], 'a week after the trip, beta goes')
await db.exec(`update trip set cover_media_id = '${PHOTO}' where id = '${TRIP2}'`)
assert.deepEqual(await due(), [], 'covers stay')
await db.exec(`update trip set cover_media_id = null, end_date = '2099-01-01' where id = '${TRIP2}'; update beta_item set deleted_at = 5 where id = '${BETA}'`)
assert.deepEqual(await due(), [{ id: PHOTO, path: `${TRIP2}/${PHOTO}.jpg` }], 'deleted beta goes')
await db.exec(`insert into storage.objects (bucket_id, name, created_at) values ('media', '${TRIP2}/${OBJ2}.mp4', now() - interval '2 days')`)
assert.equal((await due()).length, 2, 'and so does a file whose row never came')
await db.exec(`set role service_role`)
await db.exec(`select media_purged(array['${PHOTO}'::uuid])`)
await db.exec(`reset role`)
assert.notEqual((await db.query(`select deleted_at from media where id = '${PHOTO}'`)).rows[0].deleted_at, null)
assert.equal((await pull(SAM, {})).media[0].deleted_at !== null, true, 'phones hear it was removed')

// ── Recap links (007) ──
const recap = await fn(TOM, `select recap_token('${TRIP2}')`)
assert.match(recap, /^[0-9a-f]{16}$/)
assert.equal(await fn(SAM, `select recap_token('${TRIP2}')`), recap, 'one link per trip, for any member')
await assert.rejects(as(LEA, `select recap_token('${TRIP2}')`), /crew can share/)
await assert.rejects(as(null, `select recap_token('${TRIP2}')`), /permission denied/)
await assert.rejects(as(TOM, `select * from recap`), /permission denied/)
await assert.rejects(as(null, `select * from recap`), /permission denied/)
const card = `insert into storage.objects (bucket_id, name) values ('recap', '${recap}.png')`
await fails(LEA, card) // an outsider can't put one up
await fails(TOM, `insert into storage.objects (bucket_id, name) values ('recap', 'f00df00df00df00d.png')`) // nor a member, for no trip
await as(TOM, card)
const replace = `update storage.objects set created_at = now() where bucket_id = 'recap'`
assert.equal((await as(SAM, replace)).affectedRows, 1, 'another member replaces it')
assert.equal((await as(LEA, replace)).affectedRows, 0, 'an outsider can not')
assert.equal((await as(TOM, `delete from storage.objects where bucket_id = 'recap'`)).affectedRows, 0, 'only purge-media removes it')
assert.equal((await as(null, `select * from storage.objects where bucket_id = 'recap'`)).rows.length, 0, 'nobody can list the bucket')
assert.equal((await as(LEA, `select * from storage.objects where bucket_id = 'recap'`)).rows.length, 0, 'not even signed in')

// purge-media: the recap goes once its trip is deleted, then the row.
await assert.rejects(as(TOM, `select * from recaps_to_purge()`), /permission denied/)
await assert.rejects(as(TOM, `select recaps_purged(array['${recap}'])`), /permission denied/)
const recapsDue = async () => (await db.query(`select * from recaps_to_purge() as token`)).rows.map(r => r.token)
assert.deepEqual(await recapsDue(), [], 'a live trip keeps its link')
await as(TOM, `update trip set deleted_at = 9, updated_at = 9 where id = '${TRIP2}'`)
await assert.rejects(as(TOM, `select recap_token('${TRIP2}')`), /crew can share/, 'no new link for a deleted trip')
assert.deepEqual(await recapsDue(), [recap])
await db.exec(`set role service_role`)
await db.exec(`select recaps_purged(array['${recap}'])`)
await db.exec(`reset role`)
assert.deepEqual(await recapsDue(), [])

// ── Purge (008): what was deleted 30 days ago is blanked; the tombstones stay, so phones still hear ──
// Every deleted_at above is a few milliseconds into 1970, so all of it is due, except Font Easter, which went with
// Léa's account just now (its trip row keeps its name; her climbs, undone at 3, are blanked).
await assert.rejects(as(TOM, `select purge_deleted()`), /permission denied/)
const purge = async () => {
  await db.exec(`set role service_role`)
  try { return Number((await db.query(`select purge_deleted() as n`)).rows[0].n) } finally { await db.exec('reset role') }
}
const one = async (sql) => (await db.query(sql)).rows[0]
assert.ok(await purge() > 0)
assert.deepEqual(await one(`select snapshot_name, snapshot_crag from log_entry where id = '${LOG}'`), { snapshot_name: '', snapshot_crag: '' })
assert.equal((await one(`select count(*)::int as n from log_entry where deleted_at is null and snapshot_name = 'La Joker'`)).n, 1, "Tom's climb stays")
assert.deepEqual(await one(`select name, crag from trip where id = '${TRIP2}'`), { name: '', crag: '' }, 'a trip deleted a month ago is blanked')
assert.equal((await one(`select name from trip where id = '${TRIP}'`)).name, 'Font Easter!', 'one deleted today is not')
const gone = (await pull(SAM, {})).objective.find(o => o.id === OBJ2)
assert.equal(gone.name, '', "the trip's objectives are blanked")
assert.notEqual(gone.deleted_at, null, 'and become tombstones, which phones pull')
assert.equal(await purge(), 0, 'a second run changes nothing, so phones pull nothing new')
await assert.rejects(as(TOM, `update log_entry set snapshot_name = 'x' where user_id = '${TOM}'`), /only be undone/, 'the guard is back on')

console.log('supabase check: all good')
