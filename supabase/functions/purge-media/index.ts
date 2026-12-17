// purge-media: run once a day by Supabase Cron (README → Supabase setup). Removes the files media_to_purge()
// lists (supabase/006_media.sql): beta media a week after its trip ends, and files nothing uses any more.
// Rows are marked removed only after their files are, so a failed run just tries again the next day.
// Also the public recap images of deleted trips (supabase/007_recap.sql), the same way, and first the blanking of
// what was deleted 30 days ago (supabase/008_purge.sql), so a storage hiccup can't hold back that privacy promise.
import { createClient } from 'jsr:@supabase/supabase-js@2'

Deno.serve(async () => {
  // Both come with every Edge Function: the service role passes the rules, as this job must.
  const db = createClient(Deno.env.get('SUPABASE_URL')!, Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!)
  const blanked = await db.rpc('purge_deleted')
  if (blanked.error) return new Response(blanked.error.message, { status: 500 })
  const { data, error } = await db.rpc('media_to_purge')
  if (error) return new Response(error.message, { status: 500 })
  const due = data as { id: string | null; path: string }[]
  if (due.length > 0) {
    const removed = await db.storage.from('media').remove(due.map((d) => d.path))
    if (removed.error) return new Response(removed.error.message, { status: 500 })
    const ids = due.flatMap((d) => (d.id ? [d.id] : []))
    const marked = await db.rpc('media_purged', { ids })
    if (marked.error) return new Response(marked.error.message, { status: 500 })
  }
  const recaps = await db.rpc('recaps_to_purge')
  if (recaps.error) return new Response(recaps.error.message, { status: 500 })
  const tokens = recaps.data as string[]
  if (tokens.length > 0) {
    const removed = await db.storage.from('recap').remove(tokens.map((t) => `${t}.png`))
    if (removed.error) return new Response(removed.error.message, { status: 500 })
    const purged = await db.rpc('recaps_purged', { tokens })
    if (purged.error) return new Response(purged.error.message, { status: 500 })
  }
  // At most 1000 a run (media_to_purge's limit); more simply wait for tomorrow.
  return Response.json({ blanked: blanked.data, removed: due.length, recaps: tokens.length })
})
