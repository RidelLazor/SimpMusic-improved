package com.maxrave.simpmusic.google

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.request.prepareDelete
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.HttpStatement
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Work-in-progress client for an explicitly configured HTTPS account origin.
 * The origin must come from trusted app configuration, never from a response or user data.
 * Tokens are bearer credentials: no request/response logging or redirects are allowed. */
internal data class DeviceLinkStart(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int,
)

internal sealed interface DeviceLinkPoll {
    data object Pending : DeviceLinkPoll
    data object SlowDown : DeviceLinkPoll
    data object Expired : DeviceLinkPoll
    data class Approved(val session: PoleSession) : DeviceLinkPoll
}

internal interface PoleAccountGateway {
    suspend fun challenge(): String
    suspend fun signIn(idToken: String, nonce: String): PoleSession
    suspend fun startDeviceLink(): DeviceLinkStart
    suspend fun pollDeviceLink(deviceCode: String): DeviceLinkPoll
    suspend fun getAccount(session: PoleSession): PoleSession
    suspend fun bindYouTubeAccess(session: PoleSession, googleAccessToken: String): BoundYouTubeAccess
    suspend fun youtubeAccessToken(session: PoleSession): BoundYouTubeAccess
    suspend fun logout(session: PoleSession)
    suspend fun deleteAccount(session: PoleSession)
}

internal class PoleAccountClient(engine: HttpClientEngine, origin: String) : PoleAccountGateway {
    private val base: String = validateOrigin(origin)
    private val client = HttpClient(engine) {
        followRedirects = false
        expectSuccess = false
        install(HttpTimeout) { connectTimeoutMillis = 10_000; requestTimeoutMillis = 15_000; socketTimeoutMillis = 15_000 }
    }
    companion object {
        private fun validateOrigin(origin: String): String {
            val url = URLBuilder(origin)
            require(url.protocol.name == "https" && url.host.isNotBlank() && url.user == null && url.password == null)
            require(url.build().encodedPath in listOf("", "/") && url.parameters.isEmpty() && url.fragment.isEmpty())
            return url.buildString().removeSuffix("/")
        }
    }

    override suspend fun challenge(): String {
        val response = request { client.preparePost("$base/v1/auth/challenge") }
        if (response.status != 200) throw PoleAccountException()
        return try {
            val nonce = Json.parseToJsonElement(response.body).jsonObject.getValue("nonce").jsonPrimitive.contentOrNull
            require(nonce != null && nonce.matches(Regex("[A-Za-z0-9_-]{43}")))
            nonce
        } catch (e: CancellationException) { throw e } catch (_: Exception) { throw PoleAccountException() }
    }

    /** Only send the ID token over HTTPS; the server must cryptographically validate it. */
    private fun parseSession(result: kotlinx.serialization.json.JsonObject): PoleSession {
        val account = result.getValue("account_id").jsonPrimitive.contentOrNull
        val token = result.getValue("session").jsonPrimitive.contentOrNull
        require(account != null && account.matches(Regex("[A-Za-z0-9_-]{43}")))
        require(token != null && token.matches(Regex("[A-Za-z0-9_-]{43}")))
        val acc = result["account"]?.jsonObject
        val name = acc?.get("name")?.jsonPrimitive?.contentOrNull
        val email = acc?.get("email")?.jsonPrimitive?.contentOrNull
        val picture = acc?.get("picture")?.jsonPrimitive?.contentOrNull?.takeIf { isSafeHttpsUrl(it) }
        val youtube = acc?.get("youtube_connected")?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() == true
        return PoleSession(account, token, name, email, picture, youtube)
    }

    override suspend fun signIn(idToken: String, nonce: String): PoleSession {
        require(idToken.isNotBlank() && idToken.length <= 16384)
        require(nonce.matches(Regex("[A-Za-z0-9_-]{43}")))
        val payload = buildJsonObject { put("id_token", idToken); put("nonce", nonce) }.toString()
        val response = request { client.preparePost("$base/v1/auth/session") { contentType(ContentType.Application.Json); setBody(payload) } }
        if (response.status != 200) throw PoleAccountException()
        return try { parseSession(Json.parseToJsonElement(response.body).jsonObject) }
        catch (e: CancellationException) { throw e } catch (_: Exception) { throw PoleAccountException() }
    }

    override suspend fun startDeviceLink(): DeviceLinkStart {
        val response = request { client.preparePost("$base/v1/device/start") }
        if (response.status != 200) throw PoleAccountException()
        return try {
            val o = Json.parseToJsonElement(response.body).jsonObject
            val deviceCode = o.getValue("device_code").jsonPrimitive.contentOrNull
            val userCode = o.getValue("user_code").jsonPrimitive.contentOrNull
            val url = o.getValue("verification_url").jsonPrimitive.contentOrNull
            val expires = o["expires_in"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            val interval = o["interval"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            require(deviceCode != null && deviceCode.matches(Regex("[A-Za-z0-9_-]{43}")))
            require(userCode != null && userCode.matches(Regex("[A-Z0-9-]{4,16}")))
            require(url != null && isSafeHttpsUrl(url))
            require(expires != null && expires in 30..3600)
            require(interval != null && interval in 1..60)
            DeviceLinkStart(deviceCode, userCode, url, expires, interval)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { throw PoleAccountException() }
    }

    override suspend fun pollDeviceLink(deviceCode: String): DeviceLinkPoll {
        require(deviceCode.matches(Regex("[A-Za-z0-9_-]{43}")))
        val payload = buildJsonObject { put("device_code", deviceCode) }.toString()
        val response = request { client.preparePost("$base/v1/device/token") { contentType(ContentType.Application.Json); setBody(payload) } }
        return try {
            val o = runCatching { Json.parseToJsonElement(response.body).jsonObject }.getOrNull()
            when (response.status) {
                200 -> {
                    val obj = o ?: throw PoleAccountException()
                    DeviceLinkPoll.Approved(parseSession(obj))
                }
                400 -> when (o?.get("error")?.jsonPrimitive?.contentOrNull) {
                    "authorization_pending" -> DeviceLinkPoll.Pending
                    "slow_down" -> DeviceLinkPoll.SlowDown
                    "expired_token" -> DeviceLinkPoll.Expired
                    else -> throw PoleAccountException()
                }
                else -> throw PoleAccountException()
            }
        } catch (e: CancellationException) { throw e } catch (e: PoleAccountException) { throw e } catch (_: Exception) { throw PoleAccountException() }
    }

    private fun isSafeHttpsUrl(url: String): Boolean = try {
        val u = URLBuilder(url)
        u.protocol.name == "https" && u.host.isNotBlank() && u.user == null && u.password == null
    } catch (_: Exception) { false }

    /** Verifies the Google token's subject against the signed-in account before playlist use.
     * The access token is sent to the configured account server for an HTTPS Google userinfo
     * lookup; it is not persisted. Discard the result when signing out or switching accounts. */
    override suspend fun bindYouTubeAccess(session: PoleSession, googleAccessToken: String): BoundYouTubeAccess {
        require(googleAccessToken.isNotBlank() && googleAccessToken.length <= 8192 && googleAccessToken.none { it.isWhitespace() })
        val payload = buildJsonObject { put("access_token", googleAccessToken) }.toString()
        val response = request {
            client.preparePost("$base/v1/auth/youtube/check") {
                header(HttpHeaders.Authorization, "Bearer ${session.token}")
                contentType(ContentType.Application.Json)
                setBody(payload)
            }
        }
        if (response.status != 204) throw PoleAccountException()
        return BoundYouTubeAccess.fromVerified(session.accountId, googleAccessToken)
    }

    override suspend fun logout(session: PoleSession) {
        val response = request { client.preparePost("$base/v1/auth/logout") { header(HttpHeaders.Authorization, "Bearer ${session.token}") } }
        if (response.status != 204) throw PoleAccountException()
    }

    /** Requires an explicit user action. Google access revocation is a separate operation. */
    override suspend fun getAccount(session: PoleSession): PoleSession {
        val response = request { client.prepareGet("$base/v1/account/me") { header(HttpHeaders.Authorization, "Bearer ${session.token}") } }
        if (response.status != 200) throw PoleAccountException()
        return try {
            val obj = Json.parseToJsonElement(response.body).jsonObject
            val id = obj.getValue("account_id").jsonPrimitive.contentOrNull
            require(id != null && id == session.accountId)
            val name = obj["name"]?.jsonPrimitive?.contentOrNull
            val email = obj["email"]?.jsonPrimitive?.contentOrNull
            val picture = obj["picture"]?.jsonPrimitive?.contentOrNull?.takeIf { isSafeHttpsUrl(it) }
            val youtube = obj["youtube_connected"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() == true
            PoleSession(session.accountId, session.token, name, email, picture, youtube)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { throw PoleAccountException() }
    }

    override suspend fun deleteAccount(session: PoleSession) {
        val response = request { client.prepareDelete("$base/v1/account/me") { header(HttpHeaders.Authorization, "Bearer ${session.token}") } }
        if (response.status != 204) throw PoleAccountException()
    }

    /** Fetches a YouTube access token linked on the account server (no native Google consent in the app). */
    override suspend fun youtubeAccessToken(session: PoleSession): BoundYouTubeAccess {
        val response = request { client.preparePost("$base/v1/youtube/token") { header(HttpHeaders.Authorization, "Bearer ${session.token}") } }
        if (response.status != 200) throw PoleAccountException()
        return try {
            val token = Json.parseToJsonElement(response.body).jsonObject.getValue("access_token").jsonPrimitive.contentOrNull
            require(token != null && token.isNotBlank() && token.length <= 8192 && token.none { it.isWhitespace() })
            BoundYouTubeAccess.fromVerified(session.accountId, token)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { throw PoleAccountException() }
    }

    suspend fun accountId(session: PoleSession): String {
        val response = request { client.prepareGet("$base/v1/account/me") { header(HttpHeaders.Authorization, "Bearer ${session.token}") } }
        if (response.status != 200) throw PoleAccountException()
        return try {
            val id = Json.parseToJsonElement(response.body).jsonObject.getValue("account_id").jsonPrimitive.contentOrNull
            require(id != null && id == session.accountId)
            id
        } catch (e: CancellationException) { throw e } catch (_: Exception) { throw PoleAccountException() }
    }
    fun close() = client.close()
    private class AccountResponse(val status: Int, val body: String)
    private suspend fun request(factory: suspend () -> HttpStatement): AccountResponse = try {
        factory().execute { response ->
            val status = response.status.value
            // Stream instead of letting Ktor's non-streaming response cache read an unbounded body.
            // Error/204 bodies are unnecessary and may contain private server details.
            if (status != 200) AccountResponse(status, "") else {
                val bytes = response.bodyAsChannel().readBuffer(32_769L).readByteArray()
                if (bytes.size > 32_768) throw PoleAccountException()
                AccountResponse(status, bytes.decodeToString(throwOnInvalidSequence = true))
            }
        }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { throw PoleAccountException() }
}
/** In-memory only; not persisted or logged. */
internal class PoleSession(val accountId: String, val token: String, val name: String? = null, val email: String? = null, val picture: String? = null, val youtubeConnected: Boolean = false)
/** Created only after the server confirms that the Google token belongs to the same account. */
internal class BoundYouTubeAccess private constructor(val accountId: String, val token: String) {
    companion object {
        internal fun fromVerified(accountId: String, token: String) = BoundYouTubeAccess(accountId, token)
    }
}
internal class PoleAccountException : Exception("PoleMusic account request failed")
