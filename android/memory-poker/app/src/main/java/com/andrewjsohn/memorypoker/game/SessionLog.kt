package com.andrewjsohn.memorypoker.game

/**
 * A compact record of a game: how it started plus every action taken. The engine is deterministic,
 * so replaying the log rebuilds the exact state. Used to survive process death.
 */
data class SessionLog(
    val mode: GameMode,
    val settings: GameSettings,
    val players: List<Player>,
    val seed: Long,
    val actions: List<Action> = emptyList(),
) {
    sealed interface Action {
        data object Advance : Action
        data class Pick(val playerId: Int, val pick: PlayerPick) : Action
    }

    fun start(): GameState = GameEngine.start(mode, settings, players, seed)

    fun replay(): GameState = actions.fold(start()) { s, a ->
        when (a) {
            Action.Advance -> GameEngine.advance(s)
            is Action.Pick -> GameEngine.submitPick(s, a.playerId, a.pick)
        }
    }

    fun with(action: Action): SessionLog = copy(actions = actions + action)

    fun encode(): String = listOf(
        VERSION,
        mode.name,
        seed.toString(),
        with(settings) {
            listOf(memorizeSeconds, pickSeconds, rounds, memorizeStyle.name, replayTies, eliminationSpots, haptics).joinToString(",")
        },
        players.joinToString(NAME_SEP) { "${it.id}$ID_SEP${it.name}" },
        actions.joinToString(";") { a ->
            when (a) {
                Action.Advance -> "A"
                is Action.Pick -> "P${a.playerId}:${a.pick.slots.joinToString(",")}:${a.pick.autoFilled}"
            }
        },
    ).joinToString(FIELD_SEP)

    companion object {
        private const val VERSION = "v1"
        private const val FIELD_SEP = "\u001E"
        private const val NAME_SEP = "\u001F"
        private const val ID_SEP = "\u001D"

        /** Parses an encoded log, or returns null if it is missing or malformed. */
        fun decode(text: String?): SessionLog? = runCatching {
            val f = text!!.split(FIELD_SEP)
            require(f.size == 6 && f[0] == VERSION)
            val s = f[3].split(",")
            val settings = GameSettings(
                memorizeSeconds = s[0].toInt(),
                pickSeconds = s[1].toInt(),
                rounds = s[2].toInt(),
                memorizeStyle = MemorizeStyle.valueOf(s[3]),
                replayTies = s[4].toBooleanStrict(),
                eliminationSpots = s[5].toInt(),
                haptics = s[6].toBooleanStrict(),
            )
            val players = f[4].split(NAME_SEP).map {
                val (id, name) = it.split(ID_SEP, limit = 2)
                Player(id.toInt(), name)
            }
            val actions = if (f[5].isEmpty()) emptyList() else f[5].split(";").map { a ->
                if (a == "A") Action.Advance
                else {
                    val (id, slots, auto) = a.removePrefix("P").split(":")
                    Action.Pick(id.toInt(), PlayerPick(slots.split(",").map(String::toInt), auto.toInt()))
                }
            }
            SessionLog(GameMode.valueOf(f[1]), settings, players, f[2].toLong(), actions)
        }.getOrNull()
    }
}
