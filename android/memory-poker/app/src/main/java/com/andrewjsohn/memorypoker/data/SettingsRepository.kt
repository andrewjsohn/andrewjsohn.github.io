package com.andrewjsohn.memorypoker.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.andrewjsohn.memorypoker.game.GameMode
import com.andrewjsohn.memorypoker.game.GameSettings
import com.andrewjsohn.memorypoker.game.MAX_PLAYERS
import com.andrewjsohn.memorypoker.game.MemorizeStyle
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "memory_poker")

/** What the setup screen remembers between launches. */
data class SavedSetup(
    val settings: GameSettings = GameSettings(),
    val playerCount: Int = 2,
    val names: List<String> = DEFAULT_NAMES,
    val multiMode: GameMode = GameMode.SHOWDOWN,
) {
    companion object {
        val DEFAULT_NAMES = (1..MAX_PLAYERS).map { "Player $it" }
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val memorize = intPreferencesKey("memorize_seconds")
        val pick = intPreferencesKey("pick_seconds")
        val rounds = intPreferencesKey("rounds")
        val style = stringPreferencesKey("memorize_style")
        val replayTies = booleanPreferencesKey("replay_ties")
        val zone = intPreferencesKey("elimination_spots")
        val haptics = booleanPreferencesKey("haptics")
        val count = intPreferencesKey("player_count")
        val names = stringPreferencesKey("player_names")
        val mode = stringPreferencesKey("multi_mode")
    }

    suspend fun load(): SavedSetup = runCatching {
        val p = context.dataStore.data.first()
        read(p)
    }.getOrDefault(SavedSetup())

    suspend fun save(setup: SavedSetup) {
        runCatching { context.dataStore.edit { write(it, setup) } }
    }

    private fun read(p: Preferences): SavedSetup {
        val d = GameSettings()
        val settings = GameSettings(
            memorizeSeconds = (p[Keys.memorize] ?: d.memorizeSeconds).coerceIn(GameSettings.MEMORIZE_RANGE),
            pickSeconds = (p[Keys.pick] ?: d.pickSeconds).takeIf { it in GameSettings.PICK_OPTIONS } ?: d.pickSeconds,
            rounds = (p[Keys.rounds] ?: d.rounds).takeIf { it in GameSettings.ROUND_OPTIONS } ?: d.rounds,
            memorizeStyle = p[Keys.style]?.let { runCatching { MemorizeStyle.valueOf(it) }.getOrNull() } ?: d.memorizeStyle,
            replayTies = p[Keys.replayTies] ?: d.replayTies,
            eliminationSpots = (p[Keys.zone] ?: d.eliminationSpots).coerceIn(1, 2),
            haptics = p[Keys.haptics] ?: d.haptics,
        )
        val stored = p[Keys.names]?.split(SEP).orEmpty()
        val names = SavedSetup.DEFAULT_NAMES.mapIndexed { i, def -> stored.getOrNull(i)?.takeIf { it.isNotBlank() } ?: def }
        val mode = p[Keys.mode]?.let { runCatching { GameMode.valueOf(it) }.getOrNull() }
            ?.takeIf { it != GameMode.SOLO } ?: GameMode.SHOWDOWN
        return SavedSetup(settings, (p[Keys.count] ?: 2).coerceIn(1, MAX_PLAYERS), names, mode)
    }

    private fun write(p: MutablePreferences, s: SavedSetup) {
        p[Keys.memorize] = s.settings.memorizeSeconds
        p[Keys.pick] = s.settings.pickSeconds
        p[Keys.rounds] = s.settings.rounds
        p[Keys.style] = s.settings.memorizeStyle.name
        p[Keys.replayTies] = s.settings.replayTies
        p[Keys.zone] = s.settings.eliminationSpots
        p[Keys.haptics] = s.settings.haptics
        p[Keys.count] = s.playerCount
        p[Keys.names] = s.names.joinToString(SEP)
        p[Keys.mode] = s.multiMode.name
    }

    private companion object {
        const val SEP = "\u001F"
    }
}
