package com.andrewjsohn.giveawayauditor.core

/** Round arithmetic for the drand public randomness beacon (League of Entropy). */
object Drand {
    /** quicknet: a new round every 3 s, unchained BLS signatures on G1. */
    const val QUICKNET_CHAIN_HASH = "52db9ba70e0cc0f6eaf7803dd07447a1f5477735fd3f661792ba94600c84e971"

    val DEFAULT_RELAYS = listOf(
        "https://api.drand.sh",
        "https://api2.drand.sh",
        "https://api3.drand.sh",
        "https://drand.cloudflare.com",
    )

    /** Time (unix seconds) at which [round] is produced. Round 1 is at genesis. */
    fun roundTime(round: Long, genesis: Long, period: Long): Long = genesis + (round - 1) * period

    /** The first round produced at or after [unixSec]. */
    fun firstRoundAtOrAfter(unixSec: Long, genesis: Long, period: Long): Long {
        if (unixSec <= genesis) return 1
        val elapsed = unixSec - genesis
        return (elapsed + period - 1) / period + 1
    }

    /** drand defines randomness = SHA-256(signature). */
    fun randomnessMatches(signatureHex: String, randomnessHex: String): Boolean =
        runCatching { Hex.encode(Sha256.bytes(Hex.decode(signatureHex))) == randomnessHex.lowercase() }.getOrDefault(false)
}
