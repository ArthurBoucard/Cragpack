package app.cragpack.feature

import app.cragpack.data.SupabaseException
import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.StringResource

/**
 * What to tell someone when an online action (invite, crew, account) fails: Supabase's own words when it said no
 * ("Only organisers can do that"), in the app's language when we know them, otherwise that the connection is the
 * likely problem. [action] is one of the error_action_* strings ("join").
 */
suspend fun explainFailure(e: Throwable, action: StringResource): String {
    val said = (e as? SupabaseException)?.takeIf { it.refused }?.message ?: return text(Res.string.error_offline, text(action))
    return inAppLanguage(said)
}

/** What Supabase [said], in the app's language when it's one of the messages we know. */
suspend fun inAppLanguage(said: String): String =
    serverWords.entries.firstOrNull { said.startsWith(it.key, ignoreCase = true) }?.let { text(it.value) } ?: said

/** Refusals by the server (the supabase SQL files) and Supabase Auth, by how they start. Anything else shows as sent. */
private val serverWords = mapOf(
    "Only the trip's creator can delete" to Res.string.server_creator_deletes,
    "Only the trip's crew can share" to Res.string.server_crew_shares,
    "Only the trip's crew can invite" to Res.string.server_crew_invites,
    "Only organisers can do that" to Res.string.server_organisers_only,
    "Only organisers can reset" to Res.string.server_organisers_reset,
    "Use Leave trip" to Res.string.server_use_leave,
    "Only organisers can delete" to Res.string.server_organisers_delete,
    "Sign in to join" to Res.string.server_sign_in_join,
    "This link has expired" to Res.string.server_link_expired,
    "Sign in first" to Res.string.server_sign_in_first,
    "Invalid login credentials" to Res.string.server_bad_login,
    "User already registered" to Res.string.server_already_registered,
    "Email not confirmed" to Res.string.server_email_not_confirmed,
    "Password should be at least" to Res.string.server_weak_password,
    "For security purposes" to Res.string.server_too_many,
    "Email rate limit exceeded" to Res.string.server_too_many,
)
