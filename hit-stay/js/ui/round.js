// Between-turn screens: the die roll, the privacy curtain, choosing a card, results, standings.
import { useEffect, useState } from 'preact/hooks';
import { html } from './html.js';
import {
  Avatar, Button, CardBack, ChipIcon, Crown, DieWithCaption, Eyebrow, FirstMarker, Halo, LimitDie,
  NumberCard, Ornament, Rise, Tag, WaitingNote,
} from './components.js';
import { alive, baseBetFor, handTotal, handSize, handCards, inPlay, isOver, player, seat, standings, LIMIT_MIN, LIMIT_MAX } from '../engine.js';
import { cardLabel, chips, indexOf, ordinal, playerColor } from './labels.js';
import { buzz } from '../haptics.js';

/** Before a round: roll the limit die, then deal. On other players' phones `waitingText` replaces the buttons. */
export function RoundIntroScreen({ game, rolled, onRoll, onDeal, waitingText = null, animate = true }) {
  const r = game.round;
  const number = rolled ? r.number : game.roundsPlayed + 1;
  const first = rolled ? r.first : game.nextFirst;
  const living = alive(game);
  const base = rolled ? r.baseBet : Math.min(baseBetFor(game.settings, number), Math.min(...living.map((id) => game.chips[id])));
  const [shown, setShown] = useState(rolled && !animate ? r.limit : null);
  const [landed, setLanded] = useState(rolled && !animate);

  useEffect(() => {
    if (!rolled) { setShown(null); setLanded(false); return undefined; }
    if (!animate) { setShown(r.limit); setLanded(true); return undefined; }
    // Tumble through faces, then land on the limit.
    let cancelled = false;
    let k = 0;
    let wait = 40;
    const faces = LIMIT_MAX - LIMIT_MIN + 1;
    setLanded(false);
    const step = () => {
      if (cancelled) return;
      if (k < 14) {
        setShown(LIMIT_MIN + ((k * 5 + number) % faces));
        k++;
        wait += 12;
        setTimeout(step, wait);
      } else {
        setShown(r.limit);
        setLanded(true);
        buzz(30);
      }
    };
    step();
    return () => { cancelled = true; };
  }, [rolled, number]);

  const fp = player(game, first);
  const caption = !rolled ? 'The limit is set by an eight-sided die (5 to 12).' : landed ? `Limit ${r.limit}. Get close without going over.` : 'Rolling…';
  return html`<section class="screen" data-testid=${rolled ? 'rolled' : 'intro'}>
    <div class="scroll pad center-col">
      <div class="mt-24"></div>
      <${Rise}><${Eyebrow}>Hit, Stay · ${living.length} players left<//><//>
      <${Rise} delay=${60}><h1 class="display-m gold-text mt-10">ROUND ${number}</h1><//>
      <div class="mt-14"><${Ornament} /></div>
      <div class="mt-22"><${Halo} color="var(--crimson)" size=${150}>
        <${LimitDie} value=${shown} size=${112} cls=${rolled && !landed ? 'rolling' : landed ? 'landed' : ''} />
      <//></div>
      <p class=${`body-l mt-8 ${landed ? 'c-text' : 'c-dim'}`} role="status" aria-live="polite">${caption}</p>
      <div class="panel p-16 mt-22" style=${{ width: '100%', textAlign: 'left' }}>
        <div class="row gap-10"><${FirstMarker} size=${20} /><span class="title-s">${fp.name} is the first player</span></div>
        <div class="row gap-10 mt-10"><${ChipIcon} size=${20} />
          <div class="col"><span class="title-s">Base bet: ${chips(base)} each</span><span class="body-s c-faint">Rises by 1 after every ${game.settings.raiseBaseEvery} rounds</span></div>
        </div>
        <div class="col mt-14" style=${{ gap: '6px' }}>
          ${[...living].sort((a, b) => game.chips[b] - game.chips[a]).map((id) => {
            const p = player(game, id);
            return html`<div class="row gap-10" key=${id}>
              <${Avatar} name=${p.name} index=${indexOf(game, id)} size=${24} />
              <span class="body-m c-dim grow ellipsis">${p.name}</span>
              <${ChipIcon} size=${14} /><span class="num" style=${{ fontSize: '16px' }}>${game.chips[id]}</span>
            </div>`;
          })}
        </div>
      </div>
      <div class="mt-20"></div>
    </div>
    <div class="bottom-bar">
      ${waitingText != null
        ? html`<${WaitingNote} text=${rolled && !landed ? 'Rolling…' : waitingText} />`
        : !rolled
          ? html`<${Button} wide onClick=${onRoll} testid="roll">Roll the die<//>`
          : html`<${Button} wide onClick=${onDeal} disabled=${!landed} testid="deal">Deal the cards<//>`}
    </div>
  </section>`;
}

/** Privacy curtain before a player privately chooses their face-up card. */
export function PassScreen({ game, id, onReady }) {
  const p = player(game, id);
  const idx = indexOf(game, id);
  return html`<section class="screen pad" data-testid="pass">
    <div class="grow center-col">
      <${Rise}><${Halo} color=${playerColor(idx)} size=${150}><${Avatar} name=${p.name} index=${idx} size=${96} /><//><//>
      <div class="mt-24"><${Eyebrow} color="var(--text-dim)">Pass the phone to<//></div>
      <h1 class="display-m mt-8" style=${{ overflowWrap: 'anywhere' }}>${p.name}</h1>
      <div class="panel p-16 mt-18 row gap-12" style=${{ width: '100%', textAlign: 'left' }}>
        <div class="row" style=${{ flex: 'none' }}>${[0, 1, 2].map((i) => html`<div style=${{ marginLeft: i ? '-14px' : 0 }}><${CardBack} w=${30} /></div>`)}</div>
        <p class="body-m c-dim">Everyone else, look away. You'll see your three cards and pick the one to show the table.</p>
      </div>
    </div>
    <div class="bottom-bar" style=${{ paddingLeft: 0, paddingRight: 0 }}><${Button} wide onClick=${onReady} testid="ready">I'm ready<//></div>
  </section>`;
}

/** A player privately chooses which of their three cards everyone will see. */
export function ChooseScreen({ game, id, onChoose, busy = false }) {
  const r = game.round;
  const p = player(game, id);
  const hand = seat(r, id).hand;
  const [selected, setSelected] = useState(null);
  useEffect(() => setSelected(null), [id, r.number]);
  // Three cards across; on a phone held sideways, also small enough to fit the height.
  const cardW = Math.max(56, Math.min(108, Math.floor((Math.min(window.innerWidth, 560) - 40 - 28) / 3), Math.floor((window.innerHeight - 230) * 5 / 7)));
  return html`<section class="screen" data-testid="choose">
    <div class="row pad" style=${{ paddingTop: '14px' }}>
      <div class="col grow"><${Eyebrow}>Round ${r.number} · ${p.name}<//><h2 class="headline-s mt-4">Choose a card to show</h2></div>
      <${DieWithCaption} value=${r.limit} size=${52} />
    </div>
    <div class="grow center-col pad">
      <div class="row" style=${{ gap: '14px', paddingTop: '18px' }} role="radiogroup" aria-label="Your cards">
        ${hand.dealt.map((v, i) => html`<button type="button" role="radio" aria-checked=${selected === i} class=${`card-pick${selected === i ? ' on' : ''}`}
          data-testid=${`card_${i}`} onClick=${() => { setSelected(i); buzz(); }}>
          <${NumberCard} value=${v} w=${cardW} />
        </button>`)}
      </div>
      <p class="body-m c-dim mt-28">Your three cards total ${handTotal(hand)}. The card you pick goes face-up for everyone; the other two stay secret until the showdown.</p>
    </div>
    <div class="bottom-bar">
      <${Button} wide disabled=${selected == null || busy} testid="show_card" onClick=${() => selected != null && onChoose(selected)}>
        ${busy ? 'Showing…' : selected == null ? 'Tap a card' : `Show the ${cardLabel(hand.dealt[selected])}`}
      <//>
    </div>
  </section>`;
}

/** The round's outcome: hands shown, pot awarded, eliminations. */
export function ResultScreen({ game, onContinue, waitingText = null }) {
  const r = game.round;
  const res = r.result;
  const names = (ids) => ids.map((id) => player(game, id).name).join(' & ');
  const title = res.reason === 'ALL_OVER' ? 'Everyone went over' : res.winners.length > 1 ? 'Split pot' : `${names(res.winners)} wins`;
  let subtitle;
  if (res.reason === 'FOLDS') subtitle = `Everyone else folded. ${names(res.winners)} takes ${chips(res.pot)} without showing.`;
  else if (res.reason === 'ALL_OVER') subtitle = `Nobody stayed at or under ${r.limit}, so the ${chips(res.pot)} are shared.`;
  else if (res.winners.length > 1) subtitle = `${names(res.winners)} tie and share ${chips(res.pot)}.`;
  else {
    const w = seat(r, res.winners[0]).hand;
    const tieOnTotal = inPlay(r).filter((id) => handTotal(seat(r, id).hand) === handTotal(w)).length > 1;
    subtitle = `${handTotal(w)} against a limit of ${r.limit}${tieOnTotal ? ', winning the tie with more cards' : ''}. Takes ${chips(res.pot)}.`;
  }
  const outSoFar = game.eliminated.reduce((a, g) => a + g.length, 0);
  return html`<section class="screen" data-testid="result">
    <div class="row" style=${{ padding: '14px 16px 0 20px', gap: '12px' }}>
      <div class="col grow" style=${{ minWidth: 0 }}>
        <${Eyebrow}>Round ${r.number} · ${res.reason === 'FOLDS' ? 'result' : 'showdown'}<//>
        <h2 class="headline-m mt-4" style=${{ overflowWrap: 'anywhere' }}>${title}</h2>
        <p class="body-m c-dim mt-4">${subtitle}</p>
      </div>
      <${DieWithCaption} value=${r.limit} size=${56} />
    </div>
    <div class="scroll" style=${{ padding: '14px 16px 12px' }}>
      ${res.eliminated.map((id) => {
        const p = player(game, id);
        const place = game.players.length - outSoFar + 1;
        return html`<div class="panel crimson p-14 row gap-10" style=${{ marginBottom: '10px' }} key=${`out${id}`}>
          <${Avatar} name=${p.name} index=${indexOf(game, id)} size=${28} />
          <span class="body-m">${p.name} is out of chips and finishes ${ordinal(place)}${res.eliminated.length > 1 ? ' (shared).' : '.'}</span>
        </div>`;
      })}
      ${r.order.map((id, i) => html`<${ResultRow} game=${game} id=${id} index=${i} key=${id} />`)}
    </div>
    <div class="bottom-bar">
      ${waitingText != null
        ? html`<${WaitingNote} text=${waitingText} />`
        : html`<${Button} wide onClick=${onContinue} testid="continue">${isOver(game) ? 'Final standings' : 'Next round'}<//>`}
    </div>
  </section>`;
}

function ResultRow({ game, id, index }) {
  const r = game.round;
  const res = r.result;
  const s = seat(r, id);
  const p = player(game, id);
  const shown = res.shown.includes(id);
  const won = res.winners.includes(id);
  const change = game.chips[id] - s.startChips;
  const total = handTotal(s.hand);
  const over = shown && total > r.limit;
  const [flipped, setFlipped] = useState(false);
  useEffect(() => { const t = setTimeout(() => setFlipped(true), 200 + index * 150); return () => clearTimeout(t); }, [r.number, id]);
  const n = handSize(s.hand);
  const cards = handCards(s.hand);
  const avail = Math.min(window.innerWidth, 560) - 32 - 28 - 70;
  const gap = n > 1 ? Math.max(-24, Math.min(5, (avail - 36 * n) / (n - 1))) : 5;
  let tag = null;
  if (res.eliminated.includes(id)) tag = html`<${Tag} text="Out" color="var(--crimson)" filled />`;
  else if (won) tag = html`<${Tag} text=${res.winners.length > 1 ? 'Split' : 'Wins'} color="var(--gold)" filled />`;
  else if (s.folded) tag = html`<${Tag} text="Folded" color="var(--text-dim)" />`;
  else if (over) tag = html`<${Tag} text="Over" color="var(--ember)" />`;
  return html`<${Rise} delay=${index * 120}>
    <div class=${`panel p-14${won ? ' gold' : ''}`} style=${{ marginBottom: '10px' }} data-testid=${`result_${id}`}>
      <div class="row gap-10">
        <${Avatar} name=${p.name} index=${indexOf(game, id)} size=${30} />
        <span class="title-m grow ellipsis">${p.name}</span>
        ${tag}
        <span class="num" style=${{ fontSize: '18px', color: change > 0 ? 'var(--mint)' : change < 0 ? 'var(--ember)' : 'var(--text-dim)' }}>
          ${change > 0 ? '+' : change < 0 ? '−' : '±'}${Math.abs(change)}
        </span>
      </div>
      <div class="row mt-10 gap-8">
        <div class="row grow" style=${{ gap: `${gap}px` }}>
          ${cards.map((v, i) => {
            const isPublic = i >= s.hand.dealt.length || i === s.hand.revealIndex;
            return isPublic || (shown && flipped)
              ? html`<${NumberCard} value=${v} w=${36} dim=${s.folded} />`
              : html`<${CardBack} w=${36} dim=${s.folded} />`;
          })}
        </div>
        <div class="col" style=${{ alignItems: 'flex-end' }}>
          <span class="label-s c-faint">${shown ? 'TOTAL' : 'CHIPS'}</span>
          <span class="num" style=${{ fontSize: '20px', color: over ? 'var(--ember)' : won ? 'var(--gold-bright)' : 'var(--text)' }}>
            ${shown ? cardLabel(total) : game.chips[id]}
          </span>
        </div>
      </div>
      ${shown && html`<p class="body-s c-faint mt-6">${n} cards · now ${chips(game.chips[id])}</p>`}
    </div>
  <//>`;
}

/** Final standings. */
export function GameOverScreen({ game, onPlayAgain, onHome, waitingText = null, homeLabel = 'Main menu', playAgainLabel = 'Play again' }) {
  const groups = standings(game);
  const champ = groups[0][0];
  const outRound = {};
  for (const r of game.history) for (const id of r.result.eliminated) outRound[id] = r.number;
  let place = 1;
  const rows = [];
  for (const group of groups) {
    for (const id of group) {
      const p = player(game, id);
      const top = place === 1;
      rows.push(html`<div class=${`panel row gap-12${top ? ' gold' : ''}`} style=${{ padding: '12px 16px', marginBottom: '10px' }} key=${id}>
        <span class="num" style=${{ width: '34px', fontSize: '22px', fontWeight: 900, color: top ? 'var(--gold)' : 'var(--text-faint)' }}>${group.length > 1 ? '=' : ''}${place}</span>
        <${Avatar} name=${p.name} index=${indexOf(game, id)} size=${34} />
        <div class="col grow" style=${{ minWidth: 0 }}>
          <span class="title-m ellipsis">${p.name}</span>
          <span class="body-s c-faint">${outRound[id] ? `Out in round ${outRound[id]}` : chips(game.chips[id])}</span>
        </div>
      </div>`);
    }
    place += group.length;
  }
  return html`<section class="screen" data-testid="over">
    <div class="scroll pad center-col top">
      <div class="mt-28"><${Eyebrow}>Hit, Stay · final<//></div>
      <div style=${{ margin: '8px 0' }}><${Halo} color="var(--gold)" size=${140} alpha=${0.28}><${Crown} size=${72} /><//></div>
      <h1 class="display-s gold-text" style=${{ overflowWrap: 'anywhere', maxWidth: '100%' }}>${player(game, champ).name}</h1>
      <p class="body-l c-dim mt-6">is the last player standing with all ${chips(game.chips[champ])} after ${game.roundsPlayed} round${game.roundsPlayed === 1 ? '' : 's'}</p>
      <div class="mt-20"><${Ornament} width=${220} /></div>
      <div class="mt-20" style=${{ width: '100%', textAlign: 'left' }}>${rows}</div>
      <div class="mt-20"></div>
    </div>
    <div class="bottom-bar">
      ${waitingText != null ? html`<${WaitingNote} text=${waitingText} />` : html`<${Button} wide onClick=${onPlayAgain} testid="play_again">${playAgainLabel}<//>`}
      <${Button} kind="secondary" wide accent="var(--text-dim)" onClick=${onHome} testid="home_button">${homeLabel}<//>
    </div>
  </section>`;
}

