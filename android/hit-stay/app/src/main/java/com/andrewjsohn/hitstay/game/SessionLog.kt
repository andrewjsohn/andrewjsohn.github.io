package com.andrewjsohn.hitstay.game

/**
 * A replayable record of a game: its setup plus every engine action. The engine is deterministic
 * for a given seed, so replaying rebuilds the exact state (used to survive process death).
 */
data class SessionLog(
    val settings: HitStaySettings,
    val players: List<Player>,
    val seed: Long,
    val first: Int,
    val actions: List<Action> = emptyList(),
) {
    sealed interface Action {
        data object Begin : Action
        data class Reveal(val id: Int, val index: Int) : Action
        data class Fold(val id: Int) : Action
        data class Call(val id: Int) : Action
        data class Raise(val id: Int, val to: Int) : Action
        data class Hit(val id: Int) : Action
        data class Stay(val id: Int) : Action
    }

    fun start(): GameState = HitStayEngine.start(settings, players, seed, first)

    fun replay(): GameState = actions.fold(start()) { s, a -> apply(s, a) }

    fun with(action: Action) = copy(actions = actions + action)

    fun encode(): String = listOf(
        VERSION,
        seed.toString(),
        first.toString(),
        with(settings) { listOf(startChips, baseBet, raiseBaseEvery, haptics).joinToString(",") },
        players.joinToString(NAME_SEP) { "${it.id}$ID_SEP${it.name}" },
        actions.joinToString(";") { a ->
            when (a) {
                Action.Begin -> "B"
                is Action.Reveal -> "V${a.id}:${a.index}"
                is Action.Fold -> "F${a.id}"
                is Action.Call -> "C${a.id}"
                is Action.Raise -> "R${a.id}:${a.to}"
                is Action.Hit -> "H${a.id}"
                is Action.Stay -> "S${a.id}"
            }
        },
    ).joinToString(FIELD_SEP)

    companion object {
        private const val VERSION = "hs1"
        private const val FIELD_SEP = "\u001E"
        private const val NAME_SEP = "\u001F"
        private const val ID_SEP = "\u001D"

        fun apply(s: GameState, a: Action): GameState = when (a) {
            Action.Begin -> HitStayEngine.beginRound(s)
            is Action.Reveal -> HitStayEngine.chooseReveal(s, a.id, a.index)
            is Action.Fold -> HitStayEngine.fold(s, a.id)
            is Action.Call -> HitStayEngine.call(s, a.id)
            is Action.Raise -> HitStayEngine.raiseTo(s, a.id, a.to)
            is Action.Hit -> HitStayEngine.hit(s, a.id)
            is Action.Stay -> HitStayEngine.stay(s, a.id)
        }

        fun decode(text: String?): SessionLog? = runCatching {
            val f = text!!.split(FIELD_SEP)
            require(f.size == 6 && f[0] == VERSION)
            val st = f[3].split(",")
            val settings = HitStaySettings(st[0].toInt(), st[1].toInt(), st[2].toInt(), st[3].toBooleanStrict())
            val players = f[4].split(NAME_SEP).map {
                val (id, name) = it.split(ID_SEP, limit = 2)
                Player(id.toInt(), name)
            }
            val actions = if (f[5].isEmpty()) emptyList() else f[5].split(";").map { t ->
                val body = t.drop(1)
                when (t[0]) {
                    'B' -> Action.Begin
                    'V' -> body.split(":").let { Action.Reveal(it[0].toInt(), it[1].toInt()) }
                    'F' -> Action.Fold(body.toInt())
                    'C' -> Action.Call(body.toInt())
                    'R' -> body.split(":").let { Action.Raise(it[0].toInt(), it[1].toInt()) }
                    'H' -> Action.Hit(body.toInt())
                    'S' -> Action.Stay(body.toInt())
                    else -> error("bad action $t")
                }
            }
            SessionLog(settings, players, f[1].toLong(), f[2].toInt(), actions)
        }.getOrNull()
    }
}
