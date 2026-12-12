package com.andrewjsohn.giveawayauditor

import android.content.Context
import com.andrewjsohn.giveawayauditor.core.PastGiveaway
import com.andrewjsohn.giveawayauditor.core.Project
import kotlinx.serialization.builtins.ListSerializer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import com.andrewjsohn.giveawayauditor.core.Settings
import com.andrewjsohn.giveawayauditor.net.OAuthTokens
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Saves the giveaway (project.json), the settings (settings.json) and, separately, the X sign-in
 * tokens. Tokens stay in private app storage and are never put in an export.
 */
class Store(context: Context) {
    private val dir = context.filesDir
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val writer = Executors.newSingleThreadExecutor()
    private val pending = AtomicReference<Project?>(null)

    fun loadProject(): Project = read("project.json") { json.decodeFromString(Project.serializer(), it) } ?: Project()

    /** Saves off the main thread; only the latest project is written if saves pile up. */
    fun saveProject(p: Project) {
        if (pending.getAndSet(p) == null) writer.execute {
            pending.getAndSet(null)?.let { write("project.json", json.encodeToString(Project.serializer(), it)) }
        }
    }

    /** Blocks until queued saves are on disk (tests, and before reading the file back). */
    fun flush() { writer.submit {}.get() }

    /** Summaries of earlier giveaways on this device (kept when starting a new one). */
    fun loadHistory(): List<PastGiveaway> = read("history.json") { json.decodeFromString(ListSerializer(PastGiveaway.serializer()), it) } ?: emptyList()
    fun saveHistory(h: List<PastGiveaway>) = write("history.json", json.encodeToString(ListSerializer(PastGiveaway.serializer()), h))

    fun loadSettings(): Settings = read("settings.json") { json.decodeFromString(Settings.serializer(), it) } ?: Settings()
    fun saveSettings(s: Settings) = write("settings.json", json.encodeToString(Settings.serializer(), s))

    var tokens: OAuthTokens?
        get() = prefs.getString("tokens", null)?.let { runCatching { json.decodeFromString(OAuthTokens.serializer(), it) }.getOrNull() }
        set(v) { prefs.edit().apply { if (v == null) remove("tokens") else putString("tokens", json.encodeToString(OAuthTokens.serializer(), v)) }.apply() }

    /** Optional app-only Bearer Token pasted from the X Developer Console (fallback to signing in). */
    var manualBearer: String?
        get() = prefs.getString("bearer", null)?.takeIf { it.isNotBlank() }
        set(v) { prefs.edit().apply { if (v.isNullOrBlank()) remove("bearer") else putString("bearer", v.trim()) }.apply() }

    /** PKCE verifier and state for a sign-in in progress (the browser round trip can outlive the process). */
    var pendingAuth: Pair<String, String>?
        get() {
            val v = prefs.getString("pkce_verifier", null) ?: return null
            val s = prefs.getString("pkce_state", null) ?: return null
            return v to s
        }
        set(v) { prefs.edit().apply {
            if (v == null) { remove("pkce_verifier"); remove("pkce_state") } else { putString("pkce_verifier", v.first); putString("pkce_state", v.second) }
        }.apply() }

    private fun <T> read(name: String, parse: (String) -> T): T? {
        val f = File(dir, name)
        if (!f.exists()) return null
        return runCatching { parse(f.readText()) }.getOrElse {
            // Never let an unreadable file be overwritten by an empty giveaway: keep a copy first.
            runCatching { f.copyTo(File(dir, "$name.unreadable-${System.currentTimeMillis()}"), overwrite = false) }
            null
        }
    }

    /** Write to a temp file then rename, so a crash mid-write never corrupts the saved giveaway. */
    @Synchronized
    private fun write(name: String, text: String) {
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(File(dir, name))) {
            File(dir, name).writeText(text)
            tmp.delete()
        }
    }
}
