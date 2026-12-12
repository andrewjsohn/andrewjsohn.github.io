package com.andrewjsohn.giveawayauditor.net

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.security.MessageDigest
import java.security.SecureRandom

@Serializable
data class OAuthTokens(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtMs: Long,
    val scope: String = "",
    val username: String = "",
)

/**
 * "Log in with X" using OAuth 2.0 Authorization Code + PKCE, as a public (native) client:
 * no client secret lives in the app. The host signs in as the giveaway account, which X needs
 * before it will list who liked the host's own post.
 */
object XOAuth {
    const val REDIRECT_URI = "giveawayauditor://oauth"
    const val AUTHORIZE_URL = "https://x.com/i/oauth2/authorize"
    const val SCOPES = "tweet.read users.read like.read follows.read offline.access"

    private val rng = SecureRandom()

    fun randomToken(bytes: Int = 48): String {
        val b = ByteArray(bytes).also(rng::nextBytes)
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    fun challenge(verifier: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(d, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    fun authorizeUrl(clientId: String, state: String, verifier: String): String =
        AUTHORIZE_URL + "?response_type=code" +
            "&client_id=" + urlEncode(clientId) +
            "&redirect_uri=" + urlEncode(REDIRECT_URI) +
            "&scope=" + urlEncode(SCOPES) +
            "&state=" + urlEncode(state) +
            "&code_challenge=" + urlEncode(challenge(verifier)) +
            "&code_challenge_method=S256"

    suspend fun exchangeCode(apiBase: String, clientId: String, code: String, verifier: String, http: Http = UrlHttp, nowMs: Long): OAuthTokens =
        tokenRequest(apiBase, http, nowMs, null, mapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to REDIRECT_URI,
            "client_id" to clientId,
            "code_verifier" to verifier,
        ))

    suspend fun refresh(apiBase: String, clientId: String, refreshToken: String, http: Http = UrlHttp, nowMs: Long): OAuthTokens =
        tokenRequest(apiBase, http, nowMs, refreshToken, mapOf(
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
            "client_id" to clientId,
        ))

    private suspend fun tokenRequest(apiBase: String, http: Http, nowMs: Long, oldRefresh: String?, form: Map<String, String>): OAuthTokens {
        val r = withContext(Dispatchers.IO) {
            http.request("POST", apiBase.trim().trimEnd('/') + "/2/oauth2/token",
                mapOf("Content-Type" to "application/x-www-form-urlencoded"), formEncode(form))
        }
        val o = runCatching { Json.parseToJsonElement(r.body).jsonObject }.getOrNull()
        if (r.code != 200 || o == null) {
            val msg = o?.let { (it["error_description"] ?: it["error"])?.jsonPrimitive?.contentOrNull } ?: XApi.errorText(o).ifEmpty { r.body.take(300) }
            throw XApiException("X sign-in failed (${r.code}): $msg", r.code)
        }
        val access = o["access_token"]?.jsonPrimitive?.contentOrNull ?: throw XApiException("No access_token in X response")
        val expiresIn = o["expires_in"]?.jsonPrimitive?.longOrNull ?: 7200
        return OAuthTokens(
            accessToken = access,
            refreshToken = o["refresh_token"]?.jsonPrimitive?.contentOrNull ?: oldRefresh,
            expiresAtMs = nowMs + expiresIn * 1000,
            scope = o["scope"]?.jsonPrimitive?.contentOrNull ?: "",
        )
    }
}
