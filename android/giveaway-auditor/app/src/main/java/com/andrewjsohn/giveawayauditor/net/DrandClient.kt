package com.andrewjsohn.giveawayauditor.net

import com.andrewjsohn.giveawayauditor.core.Drand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

data class ChainInfo(val publicKey: String, val period: Long, val genesis: Long, val hash: String, val scheme: String)
data class Beacon(val round: Long, val randomness: String, val signature: String, val previousSignature: String?)

class DrandException(message: String, val tooEarly: Boolean = false) : Exception(message)

class DrandClient(private val http: Http = UrlHttp) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun info(relay: String, chain: String): ChainInfo {
        val o = getJson("$relay/$chain/info")
        val info = ChainInfo(
            publicKey = o.s("public_key") ?: throw DrandException("info: no public_key"),
            period = o.l("period") ?: throw DrandException("info: no period"),
            genesis = o.l("genesis_time") ?: throw DrandException("info: no genesis_time"),
            hash = o.s("hash") ?: chain,
            scheme = o.s("schemeID") ?: o.s("scheme") ?: "",
        )
        if (!info.hash.equals(chain, ignoreCase = true)) throw DrandException("Relay $relay returned chain ${info.hash}, expected $chain")
        return info
    }

    suspend fun round(relay: String, chain: String, round: Long): Beacon {
        val o = getJson("$relay/$chain/public/$round")
        val b = Beacon(
            round = o.l("round") ?: throw DrandException("no round"),
            randomness = o.s("randomness")?.lowercase() ?: throw DrandException("no randomness"),
            signature = o.s("signature")?.lowercase() ?: throw DrandException("no signature"),
            previousSignature = o.s("previous_signature")?.lowercase(),
        )
        if (b.round != round) throw DrandException("$relay returned round ${b.round}, asked for $round")
        if (!Drand.randomnessMatches(b.signature, b.randomness)) throw DrandException("$relay: randomness is not SHA-256(signature)")
        return b
    }

    private suspend fun getJson(url: String): JsonObject {
        val r = withContext(Dispatchers.IO) { http.request("GET", url, mapOf("Accept" to "application/json"), null) }
        if (r.code == 425 || (r.code == 404 && url.contains("/public/"))) throw DrandException("Round not produced yet", tooEarly = true)
        if (r.code != 200) throw DrandException("HTTP ${r.code} from $url")
        return json.parseToJsonElement(r.body).jsonObject
    }
}

private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
