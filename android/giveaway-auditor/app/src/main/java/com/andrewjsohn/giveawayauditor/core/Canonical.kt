package com.andrewjsohn.giveawayauditor.core

import java.math.BigInteger
import java.security.MessageDigest

object Hex {
    fun encode(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun decode(hex: String): ByteArray {
        val clean = hex.trim().lowercase()
        require(clean.length % 2 == 0 && clean.all { it in '0'..'9' || it in 'a'..'f' }) { "not hex: $hex" }
        return ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}

object Sha256 {
    fun bytes(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach { md.update(it) }
        return md.digest()
    }

    fun hex(text: String): String = Hex.encode(bytes(text.toByteArray(Charsets.UTF_8)))
}

/**
 * Canonical text forms. These are what get hashed, exported and re-checked by verify.py and
 * the web verifier, so the format must never change for a given algorithm version.
 */
object Canonical {
    /** X usernames are 1-15 of [A-Za-z0-9_]. Anything else is rejected at import. */
    private val USERNAME = Regex("^[A-Za-z0-9_]{1,15}$")

    fun normalizeUsername(raw: String): String? {
        var s = raw.trim()
        // Accept profile links too: https://x.com/name or twitter.com/name
        val link = Regex("""(?:https?://)?(?:www\.|mobile\.)?(?:x|twitter)\.com/([A-Za-z0-9_]{1,15})""").find(s)
        if (link != null) s = link.groupValues[1]
        s = s.removePrefix("@").trim()
        return if (USERNAME.matches(s)) s else null
    }

    fun key(username: String): String = username.lowercase()

    /** One line of the locked entry list: "username,user_id" (user_id empty when unknown). */
    fun line(e: Entry): String = e.username + "," + (e.userId ?: "")

    /**
     * Entries in the order drand's `dchoose` uses: plain string sort of the lines (UTF-16 code
     * unit order, the same as JavaScript's default sort and Kotlin's String.compareTo).
     */
    fun sortEntries(entries: Collection<Entry>): List<Entry> = entries.sortedBy { line(it) }

    /** The locked list file: sorted lines joined with "\n", no trailing newline. */
    fun entryList(entries: List<Entry>): String = entries.joinToString("\n") { line(it) }

    fun parseEntryList(text: String): List<Entry> =
        text.trim().split('\n').filter { it.isNotEmpty() }.map { l ->
            val i = l.lastIndexOf(',')
            require(i > 0) { "bad line: $l" }
            Entry(l.substring(0, i), l.substring(i + 1).ifEmpty { null })
        }

    /** The order source rows are exported AND processed in, so verify.py sees them identically. */
    val SOURCE_ORDER: Comparator<SourceEntry> = compareBy({ key(it.username) }, { it.userId ?: "" }, { it.evidenceId ?: "" }, { it.origin })

    /** CSV of one source list, sorted, used for its fingerprint and export. */
    fun sourceCsv(entries: List<SourceEntry>): String = buildString {
        append("username,user_id,evidence_id,evidence_time,in_reply_to_id,origin\n")
        for (e in entries.sortedWith(SOURCE_ORDER)) {
            append(e.username).append(',').append(e.userId ?: "").append(',')
                .append(e.evidenceId ?: "").append(',').append(e.evidenceTime ?: "").append(',')
                .append(e.inReplyToId ?: "").append(',').append(e.origin).append('\n')
        }
    }
}

/**
 * The draw, byte-for-byte compatible with drand's official `dchoose` tool (v1.0.x), so anyone can
 * re-run it with `dchoose -f eligible_entries.txt -c <picks> -r <randomness>`.
 *
 *  - values = the entry lines, sorted (plain string sort).  L = values joined with "\n".
 *  - H = hex(SHA-256(L)), a 64-character lower-case string.
 *  - state = SHA-256(utf8(H) || R), with R = the 32 raw bytes of the drand round's randomness.
 *  - For each pick: state = SHA-256(state); n = entries still in the draw;
 *    index = (state read as a LITTLE-endian unsigned integer) mod n; that entry is removed and picked.
 *  - If picks >= number of entries, everyone is picked in list order (no randomness used).
 *
 * The modulo step's bias is below n / 2^256 (about 10^-70 for any real giveaway): negligible.
 */
object Draw {
    const val ALGORITHM = "dchoose-v1 (drand dchoose 1.0.x compatible)"

    fun listHash(entries: List<Entry>): String = Sha256.hex(Canonical.entryList(entries))

    fun pick(entries: List<Entry>, randomness: String, picks: Int, winners: Int): List<Pick> {
        require(entries.isNotEmpty()) { "No entries" }
        val sorted = Canonical.sortEntries(entries)
        if (picks <= 0) return emptyList()
        if (picks >= sorted.size) {
            return sorted.mapIndexed { i, e -> Pick(i + 1, i >= winners, 0, sorted.size - i, e.username, e.userId) }
        }
        val r = Hex.decode(randomness)
        require(r.size == 32) { "randomness must be 32 bytes" }
        val h = listHash(sorted).toByteArray(Charsets.US_ASCII)
        var state = Sha256.bytes(h, r)
        val pool = sorted.toMutableList()
        val out = mutableListOf<Pick>()
        for (k in 0 until picks) {
            state = Sha256.bytes(state)
            val n = pool.size
            val idx = BigInteger(1, state.reversedArray()).mod(BigInteger.valueOf(n.toLong())).toInt()
            val e = pool.removeAt(idx)
            out += Pick(k + 1, k >= winners, idx, n, e.username, e.userId)
        }
        return out
    }
}

/** Tamper-evident event log: each event's hash covers the previous event's hash. */
object AuditLog {
    const val GENESIS = "0000000000000000000000000000000000000000000000000000000000000000"

    fun hashOf(seq: Int, atMs: Long, type: String, details: Map<String, String>, prevHash: String): String {
        val body = buildString {
            append(prevHash).append('\n').append(seq).append('\n').append(atMs).append('\n').append(type).append('\n')
            for ((k, v) in details.toSortedMap()) {
                append(k).append('=').append(v.replace("\\", "\\\\").replace("\n", "\\n")).append('\n')
            }
        }
        return Sha256.hex(body)
    }

    fun append(log: List<AuditEvent>, atMs: Long, type: String, details: Map<String, String>): List<AuditEvent> {
        val prev = log.lastOrNull()?.hash ?: GENESIS
        val seq = log.size + 1
        return log + AuditEvent(seq, atMs, type, details, prev, hashOf(seq, atMs, type, details, prev))
    }

    /** Returns the 1-based position of the first broken event, or null if the chain is intact. */
    fun firstBroken(log: List<AuditEvent>): Int? {
        var prev = GENESIS
        log.forEachIndexed { i, e ->
            if (e.seq != i + 1 || e.prevHash != prev || e.hash != hashOf(e.seq, e.atMs, e.type, e.details, e.prevHash)) return i + 1
            prev = e.hash
        }
        return null
    }
}
