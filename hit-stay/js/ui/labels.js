// Wording shared by the screens (mirrors the Android app's Labels.kt).
import { player } from '../engine.js';

/** "−1" with a true minus sign, otherwise the plain number. */
export const cardLabel = (v) => (v < 0 ? `−${-v}` : `${v}`);

export function phaseTitle(phase) {
  switch (phase) {
    case 'REVEAL': return 'Choosing cards';
    case 'BET1': return 'Betting';
    case 'HITS': return 'Hit or stay';
    case 'BET2': return 'Final betting';
    default: return 'Showdown';
  }
}

export function eventText(game, e) {
  const n = player(game, e.playerId).name;
  switch (e.t) {
    case 'reveal': return `${n} showed ${cardLabel(e.card)}`;
    case 'bet': return `${n} bet ${e.to}`;
    case 'raise': return `${n} raised to ${e.to}`;
    case 'call': return `${n} called ${e.to}`;
    case 'fold': return `${n} folded`;
    case 'hit': return `${n} hit and drew ${cardLabel(e.card)}`;
    case 'stay': return `${n} stayed`;
    default: return '';
  }
}

export function ordinal(n) {
  const suffix = n % 100 >= 11 && n % 100 <= 13 ? 'th' : ({ 1: 'st', 2: 'nd', 3: 'rd' }[n % 10] ?? 'th');
  return `${n}${suffix}`;
}

export const chips = (n) => (n === 1 ? '1 chip' : `${n} chips`);

/** Distinct player colours (same order as the Android app). */
export const PLAYER_COLORS = ['#E7C677', '#4CC2FF', '#FF6B81', '#41D3A0', '#A48BFF', '#FF9F43', '#B8E35A', '#FF7FD1'];
export const playerColor = (index) => PLAYER_COLORS[((index % PLAYER_COLORS.length) + PLAYER_COLORS.length) % PLAYER_COLORS.length];

export const indexOf = (game, id) => game.players.findIndex((p) => p.id === id);
