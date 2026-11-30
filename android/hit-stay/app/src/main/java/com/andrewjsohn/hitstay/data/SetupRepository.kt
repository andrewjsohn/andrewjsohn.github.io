package com.andrewjsohn.hitstay.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.MAX_PLAYERS
import com.andrewjsohn.hitstay.game.MIN_PLAYERS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "hit_stay")

data class SavedSetup(
    val settings: HitStaySettings = HitStaySettings(),
    val playerCount: Int = 3,
    val names: List<String> = DEFAULT_NAMES,
    val randomFirst: Boolean = true,
) {
    companion object {
        val DEFAULT_NAMES = (1..MAX_PLAYERS).map { "Player $it" }
    }
}

class SetupRepository(private val context: Context) {
    private object Keys {
        val chips = intPreferencesKey("start_chips")
        val every = intPreferencesKey("raise_every")
        val haptics = booleanPreferencesKey("haptics")
        val count = intPreferencesKey("player_count")
        val names = stringPreferencesKey("player_names")
        val randomFirst = booleanPreferencesKey("random_first")
        val netName = stringPreferencesKey("net_name")
    }

    /** The name this phone uses at network tables. */
    suspend fun netName(): String = runCatching { context.dataStore.data.first()[Keys.netName] }.getOrNull() ?: ""

    suspend fun saveNetName(name: String) {
        runCatching { context.dataStore.edit { it[Keys.netName] = name } }
    }

    /**
     * A stable random id for this phone, so a dropped connection gets its seat back. It lives in
     * no-backup storage: a phone restored from another's backup must not share its identity.
     */
    suspend fun clientId(): String = withContext(Dispatchers.IO) {
        val file = File(context.noBackupFilesDir, CLIENT_ID_FILE)
        runCatching { file.readText().trim() }.getOrNull()?.takeIf { it.length >= 16 }
            ?: UUID.randomUUID().toString().also { id -> runCatching { file.writeText(id) } }
    }

    suspend fun load(): SavedSetup = runCatching {
        val p = context.dataStore.data.first()
        val d = HitStaySettings()
        val stored = p[Keys.names]?.split(SEP).orEmpty()
        SavedSetup(
            settings = HitStaySettings(
                startChips = (p[Keys.chips] ?: d.startChips).takeIf { it in HitStaySettings.START_CHIP_OPTIONS } ?: d.startChips,
                raiseBaseEvery = (p[Keys.every] ?: d.raiseBaseEvery).takeIf { it in HitStaySettings.RAISE_EVERY_OPTIONS } ?: d.raiseBaseEvery,
                haptics = p[Keys.haptics] ?: d.haptics,
            ),
            playerCount = (p[Keys.count] ?: 3).coerceIn(MIN_PLAYERS, MAX_PLAYERS),
            names = SavedSetup.DEFAULT_NAMES.mapIndexed { i, def -> stored.getOrNull(i)?.takeIf { it.isNotBlank() } ?: def },
            randomFirst = p[Keys.randomFirst] ?: true,
        )
    }.getOrDefault(SavedSetup())

    suspend fun save(s: SavedSetup) {
        runCatching {
            context.dataStore.edit { p ->
                p[Keys.chips] = s.settings.startChips
                p[Keys.every] = s.settings.raiseBaseEvery
                p[Keys.haptics] = s.settings.haptics
                p[Keys.count] = s.playerCount
                p[Keys.names] = s.names.joinToString(SEP)
                p[Keys.randomFirst] = s.randomFirst
            }
        }
    }

    private companion object {
        const val SEP = "\u001F"
        const val CLIENT_ID_FILE = "table_client_id"
    }
}
