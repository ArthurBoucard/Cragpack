package app.cragpack.data

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** A signed-in Supabase session. [expiresAt] is in epoch seconds. */
internal data class Session(
    val userId: String,
    val email: String,
    val name: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

/** What Supabase said went wrong, in its own words ("Invalid login credentials"). */
class SupabaseException(message: String, val code: String?, val status: Int = 0) : Exception(message) {
    /** The server understood and said no (access rules, a constraint): sending it again won't help. */
    val refused get() = status in 400..499 && status !in setOf(401, 408, 429)
}

/** Supabase over plain HTTP (Auth, the REST API and Storage): only the calls the app makes. */
internal class Supabase(private val http: HttpClient, private val url: String, private val key: String) {

    /** Null when the account must be confirmed from the email first (Supabase's "Confirm email" is on). */
    suspend fun signUp(email: String, password: String, name: String): Session? = call(
        "signup",
        buildJsonObject {
            put("email", email)
            put("password", password)
            put("data", buildJsonObject { put("name", name) })
        },
    ).takeIf { "access_token" in it }?.let(::toSession)

    suspend fun signIn(email: String, password: String): Session =
        toSession(call("token?grant_type=password", buildJsonObject { put("email", email); put("password", password) }))

    /** Sign in with an ID token from Google (or Apple) got on the phone; [nonce] is the raw one whose hash went to the provider. */
    suspend fun signInWithIdToken(provider: String, idToken: String, nonce: String): Session = toSession(
        call("token?grant_type=id_token", buildJsonObject { put("provider", provider); put("id_token", idToken); put("nonce", nonce) }),
    )

    suspend fun refresh(refreshToken: String): Session =
        toSession(call("token?grant_type=refresh_token", buildJsonObject { put("refresh_token", refreshToken) }))

    suspend fun resendConfirmation(email: String) {
        call("resend", buildJsonObject { put("type", "signup"); put("email", email) })
    }

    /** Revokes the session on the server. */
    suspend fun signOut(accessToken: String) {
        call("logout", JsonObject(emptyMap()), accessToken)
    }

    /** Calls a Postgres function (from the supabase folder) as the signed-in user, or without one when [accessToken] is null. */
    suspend fun rpc(name: String, args: JsonObject, accessToken: String?): JsonElement =
        send("rest/v1/rpc/$name", args.toString(), accessToken ?: key)

    /**
     * Inserts [rows], or updates the columns they carry where a row with the same [keys] exists.
     * Every row must carry the same columns (PostgREST's rule for a batch).
     */
    suspend fun upsert(table: String, keys: List<String>, rows: JsonArray, accessToken: String) {
        send("rest/v1/$table?on_conflict=${keys.joinToString(",")}", rows.toString(), accessToken, "resolution=merge-duplicates,return=minimal")
    }

    /**
     * Sets [fields] on the one row whose [keys] match: an UPDATE, so the row's other columns stay as they are.
     * (An upsert with only some columns fails: Postgres checks NOT NULL on the row it would insert.)
     */
    suspend fun update(table: String, keys: Map<String, String>, fields: JsonObject, accessToken: String) {
        val filter = keys.entries.joinToString("&") { (k, v) -> "$k=eq.${v.encodeURLParameter()}" }
        send("rest/v1/$table?$filter", fields.toString(), accessToken, "return=minimal", HttpMethod.Patch)
    }

    /**
     * Puts a file in Storage. One already there (an earlier try that landed after all) counts as done: files never
     * change. Unless [replace]: then the new bytes take its place, cached for 5 minutes at most (the recap image).
     */
    suspend fun uploadFile(bucket: String, path: String, bytes: ByteArray, mime: String, accessToken: String, replace: Boolean = false) {
        val response = http.request("$url/storage/v1/object/$bucket/$path") {
            method = HttpMethod.Post
            header("apikey", key)
            header("Authorization", "Bearer $accessToken")
            if (replace) {
                header("x-upsert", "true")
                header("cache-control", "max-age=300")
            }
            contentType(ContentType.parse(mime))
            setBody(bytes)
        }
        if (response.status.isSuccess()) return
        val error = failure(response.status.value, response.bodyAsText())
        if (error.status == 409) return
        throw error
    }

    /** Where anyone can read a file in a public bucket, no key needed. */
    fun publicUrl(bucket: String, path: String) = "$url/storage/v1/object/public/$bucket/$path"

    /** A file from Storage, read with the caller's access (bucket rules apply). */
    suspend fun downloadFile(bucket: String, path: String, accessToken: String): ByteArray {
        val response = http.request("$url/storage/v1/object/authenticated/$bucket/$path") {
            method = HttpMethod.Get
            header("apikey", key)
            header("Authorization", "Bearer $accessToken")
        }
        if (!response.status.isSuccess()) throw failure(response.status.value, response.bodyAsText())
        return response.bodyAsBytes()
    }

    private suspend fun call(path: String, body: JsonObject, bearer: String = key): JsonObject =
        send("auth/v1/$path", body.toString(), bearer) as? JsonObject ?: JsonObject(emptyMap())

    private suspend fun send(path: String, body: String, bearer: String, prefer: String? = null, verb: HttpMethod = HttpMethod.Post): JsonElement {
        val response = http.request("$url/$path") {
            method = verb
            header("apikey", key)
            header("Authorization", "Bearer $bearer")
            prefer?.let { header("Prefer", it) }
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) throw failure(response.status.value, text)
        return runCatching { Json.parseToJsonElement(text) }.getOrDefault(JsonNull)
    }

    /**
     * What went wrong, from an error answer. Auth errors use msg + error_code (token errors: error_description + error);
     * the REST API, message + code; Storage, message + error and its own statusCode (older servers answer 400 for everything).
     */
    private fun failure(status: Int, text: String): SupabaseException {
        val json = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: JsonObject(emptyMap())
        val message = json.string("msg") ?: json.string("error_description") ?: json.string("message") ?: "Something went wrong ($status)"
        val code = json.string("error_code") ?: json.string("error") ?: json.string("hint") ?: json.string("code")
        return SupabaseException(message, code, json.string("statusCode")?.toIntOrNull() ?: status)
    }

    private fun toSession(json: JsonObject): Session = runCatching {
        val user = json.getValue("user").jsonObject
        Session(
            userId = user.string("id")!!,
            email = user.string("email").orEmpty(),
            name = user["user_metadata"]?.jsonObject?.let { it.string("name") ?: it.string("full_name") }.orEmpty(),
            accessToken = json.string("access_token")!!,
            refreshToken = json.string("refresh_token")!!,
            expiresAt = json.getValue("expires_at").jsonPrimitive.long,
        )
    }.getOrElse { throw SupabaseException("Supabase sent an answer the app doesn't understand", null) }

    private fun JsonObject.string(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        /** Null when this build has no Supabase keys in local.properties: the app stays on this phone. */
        fun fromConfig(): Supabase? =
            if (SupabaseConfig.URL.isBlank() || SupabaseConfig.KEY.isBlank()) null
            // No limit on a whole request (a 25 MB video on a slow line takes minutes); a stalled one still fails.
            else Supabase(
                HttpClient { install(HttpTimeout) { connectTimeoutMillis = 20_000; socketTimeoutMillis = 30_000 } },
                SupabaseConfig.URL.trimEnd('/'),
                SupabaseConfig.KEY,
            )
    }
}
