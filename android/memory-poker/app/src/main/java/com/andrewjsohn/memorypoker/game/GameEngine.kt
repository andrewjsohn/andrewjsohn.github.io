package com.andrewjsohn.memorypoker.game

import kotlin.random.Random

/** Shown between Ladder duels. */
data class LadderUpdate(
    val event: LadderEvent,
    val orderBefore: List<Int>,
    val ladder: LadderState,
)

/**
 * Complete, immutable game state. All transitions live in [GameEngine] and are pure, so the
 * whole game can be unit-tested without Android.
 */
data class GameState(
    val mode: GameMode,
    val settings: GameSettings,
    val players: List<Player>,
    val seed: Long,
    val dealsMade: Int = 0,
    val round: RoundState? = null,
    val roundsCompleted: Int = 0,
    val scores: Map<Int, Int> = players.associate { it.id to 0 },
    val history: List<RoundRecord> = emptyList(),
    val ladder: LadderState? = null,
    val ladderUpdate: LadderUpdate? = null,
    val isOver: Boolean = false,
) {
    fun player(id: Int): Player = players.first { it.id == id }

    /** Score standings as tied groups, best first (Showdown / Solo). */
    val scoreStandings: List<List<Int>>
        get() = players.map { it.id }
            .groupBy { scores[it] ?: 0 }
            .toSortedMap(compareByDescending { it })
            .values.toList()
}

object GameEngine {

    fun start(
        mode: GameMode,
        settings: GameSettings,
        players: List<Player>,
        seed: Long = Random.nextLong(),
    ): GameState {
        require(players.isNotEmpty() && players.size <= MAX_PLAYERS)
        require(players.map { it.id }.toSet().size == players.size) { "Duplicate player ids" }
        when (mode) {
            GameMode.SOLO -> require(players.size == 1) { "Solo is for one player" }
            GameMode.SHOWDOWN -> require(players.size >= 2) { "Showdown needs two or more players" }
            GameMode.LADDER -> require(players.size >= 2) { "Ladder needs two or more players" }
        }
        val base = GameState(mode = mode, settings = settings, players = players, seed = seed)
        return when (mode) {
            GameMode.SOLO, GameMode.SHOWDOWN -> base.withNewRound(RoundKind.REGULAR, 1, players.map { it.id }, shift = 0)
            GameMode.LADDER -> {
                val zone = settings.eliminationSpots.coerceIn(1, players.size - 1)
                val ladder = LadderState.start(players.map { it.id }, zone)
                base.copy(ladder = ladder).withDuel(ladder, RoundKind.DUEL)
            }
        }
    }

    /** Moves past an Intro, Pass, memorize-only Board, Reveal, or the ladder screen. */
    fun advance(state: GameState): GameState {
        if (state.isOver) return state
        state.ladderUpdate?.let { upd -> return afterLadderUpdate(state, upd) }
        val round = checkNotNull(state.round)
        return when (val step = round.step) {
            is Step.Board -> {
                check(!step.pick) { "This board ends with a pick; call submitPick" }
                state.nextStep()
            }
            Step.Reveal -> finishRound(state)
            else -> state.nextStep()
        }
    }

    fun submitPick(state: GameState, playerId: Int, pick: PlayerPick): GameState {
        val round = checkNotNull(state.round)
        val step = round.step
        check(step is Step.Board && step.pick && step.viewerId == playerId) { "Not $playerId's turn to pick" }
        return state.copy(round = round.copy(picks = round.picks + (playerId to pick))).nextStep()
    }

    // ---- internals ----

    private fun GameState.nextStep(): GameState {
        val round = checkNotNull(round)
        val idx = round.stepIndex + 1
        check(idx < round.steps.size)
        var next = round.copy(stepIndex = idx)
        if (next.step == Step.Reveal) {
            check(next.picks.keys == next.participants.toSet()) { "Missing picks" }
            next = next.copy(outcome = RoundOutcome.of(next.deal, next.picks))
        }
        return copy(round = next)
    }

    private fun finishRound(state: GameState): GameState {
        val round = checkNotNull(state.round)
        val outcome = checkNotNull(round.outcome)
        return when (state.mode) {
            GameMode.SOLO -> {
                val s = state.recorded(round, outcome, setOf(round.participants.single()))
                    .copy(roundsCompleted = state.roundsCompleted + 1)
                if (s.roundsCompleted >= s.settings.rounds) s.over()
                else s.withNewRound(RoundKind.REGULAR, round.number + 1, s.players.map { it.id }, shift = round.number)
            }

            GameMode.SHOWDOWN -> {
                if (outcome.isTopTie && state.settings.replayTies) {
                    val s = state.recorded(round, outcome, emptySet())
                    // Keep the settled round's order for the tied players, rotating once per replay.
                    val attempts = s.history.count { it.number == round.number && it.kind == RoundKind.TIEBREAK }
                    s.withNewRound(RoundKind.TIEBREAK, round.number, round.participants.filter { it in outcome.topGroup }, shift = attempts)
                } else {
                    val winners = outcome.topGroup.toSet()
                    val s = state.recorded(round, outcome, winners).copy(
                        scores = state.scores.mapValues { (id, pts) -> if (id in winners) pts + 1 else pts },
                        roundsCompleted = state.roundsCompleted + 1,
                    )
                    if (s.roundsCompleted >= s.settings.rounds) s.over()
                    // Regular rounds rotate by round number, so tiebreaks never disturb the cycle.
                    else s.withNewRound(RoundKind.REGULAR, round.number + 1, s.players.map { it.id }, shift = round.number)
                }
            }

            GameMode.LADDER -> {
                val ladder = checkNotNull(state.ladder)
                val winner = if (outcome.isTopTie) null else outcome.topGroup.single()
                val (next, event) = LadderRules.applyDuel(ladder, winner)
                state.recorded(round, outcome, setOfNotNull(winner)).copy(
                    ladder = next,
                    round = null,
                    ladderUpdate = LadderUpdate(event, ladder.order, next),
                    scores = if (winner != null) state.scores.mapValues { (id, w) -> if (id == winner) w + 1 else w } else state.scores,
                )
            }
        }
    }

    private fun afterLadderUpdate(state: GameState, upd: LadderUpdate): GameState {
        val ladder = upd.ladder
        val cleared = state.copy(ladderUpdate = null)
        if (ladder.isSettled) return cleared.over()
        val kind = if (upd.event is LadderEvent.Tied) RoundKind.REMATCH else RoundKind.DUEL
        return cleared.withDuel(ladder, kind)
    }

    private fun GameState.withDuel(ladder: LadderState, kind: RoundKind): GameState {
        val c = checkNotNull(ladder.challenger)
        val d = checkNotNull(ladder.defender)
        // Alternate who picks first from duel to duel.
        val order = if (ladder.duelsPlayed % 2 == 0) listOf(c, d) else listOf(d, c)
        return withNewRound(kind, ladder.duelsPlayed + 1, order, shift = 0)
    }

    private fun GameState.recorded(round: RoundState, outcome: RoundOutcome, credited: Set<Int>) =
        copy(history = history + RoundRecord(round.kind, round.number, round.deal, round.picks, outcome, credited))

    private fun GameState.over() = copy(isOver = true, round = null, ladderUpdate = null)

    /** Starts a round with [participants] rotated left by [shift], so nobody always picks first (or last). */
    private fun GameState.withNewRound(
        kind: RoundKind,
        number: Int,
        participants: List<Int>,
        shift: Int,
    ): GameState {
        val deal = Deal.random(Random(seed + dealsMade * 1_000_003L))
        val order = if (participants.size > 1) {
            val k = shift.mod(participants.size)
            participants.drop(k) + participants.take(k)
        } else participants
        return copy(
            dealsMade = dealsMade + 1,
            round = RoundState(
                kind = kind,
                number = number,
                participants = order,
                deal = deal,
                steps = stepsFor(order, settings.memorizeStyle, mode == GameMode.SOLO),
            ),
        )
    }

    fun stepsFor(participants: List<Int>, style: MemorizeStyle, solo: Boolean): List<Step> = buildList {
        add(Step.Intro)
        if (solo || participants.size == 1) {
            add(Step.Board(participants.single(), memorize = true, pick = true))
        } else when (style) {
            MemorizeStyle.PRIVATE -> participants.forEach {
                add(Step.Pass(it))
                add(Step.Board(it, memorize = true, pick = true))
            }
            MemorizeStyle.TOGETHER -> {
                add(Step.Board(null, memorize = true, pick = false))
                participants.forEach {
                    add(Step.Pass(it))
                    add(Step.Board(it, memorize = false, pick = true))
                }
            }
        }
        if (!(solo || participants.size == 1)) add(Step.Pass(null))
        add(Step.Reveal)
    }
}
