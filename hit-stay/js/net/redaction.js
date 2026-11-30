// What each player is allowed to see (port of the Android app's Redaction.kt).

import { Phase } from '../engine.js';

/** Stands in for a card the viewer is not allowed to know. */
export const UNKNOWN_CARD = 0;

/**
 * The game as `viewer` is allowed to see it: their own cards, everyone's face-up cards, and the
 * hands shown at a showdown. Everything else is blanked: other players' hidden cards, anyone's
 * chosen card until all have chosen, the remaining deck (its order would reveal future hits), and
 * the shuffle seed (which would let a device recompute every deck).
 */
export function redactedFor(game, viewer) {
  return {
    ...game,
    seed: 0,
    round: game.round == null ? null : redactRound(game.round, viewer),
    history: game.history.map((r) => redactRound(r, viewer)),
  };
}

export function redactRound(r, viewer) {
  const shownAtShowdown = new Set(r.phase === Phase.DONE ? (r.result?.shown ?? []) : []);
  const choosing = r.phase === Phase.REVEAL;
  const seats = {};
  for (const [key, s] of Object.entries(r.seats)) {
    if (s.id === viewer || shownAtShowdown.has(s.id)) {
      seats[key] = s;
      continue;
    }
    // While players are still choosing, nobody's choice is public yet.
    const publicReveal = choosing ? null : s.hand.revealIndex;
    seats[key] = {
      ...s,
      hand: {
        dealt: s.hand.dealt.map((v, i) => (i === publicReveal ? v : UNKNOWN_CARD)),
        revealIndex: publicReveal,
        hits: s.hand.hits,
      },
    };
  }
  return {
    ...r,
    deck: r.deck.map(() => UNKNOWN_CARD),
    seats,
    events: choosing ? r.events.filter((e) => e.t !== 'reveal' || e.playerId === viewer) : r.events,
  };
}
