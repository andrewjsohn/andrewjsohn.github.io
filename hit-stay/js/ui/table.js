// The shared table: every seat's public cards, plus the panel for whoever acts.
import { useEffect, useRef, useState } from 'preact/hooks';
import { html } from './html.js';
import { Avatar, Button, CardBack, ChipIcon, DieWithCaption, Eyebrow, FlipCard, NumberCard, Tag, VerbName } from './components.js';
import {
  chipsLeft, handCards, handTotal, isAllIn, maxRaiseTo, minRaiseTo, player, pot, seat, toCall, visibleCards, high,
} from '../engine.js';
import { cardLabel, eventText, indexOf, phaseTitle } from './labels.js';
import { buzz } from '../haptics.js';

/** A full seat row is about 119px plus the 8px gap between rows. */
const FULL_ROW = 128;

/**
 * mode: 'revealing' (chosen cards flip together), 'handoff' (pass the phone first), or 'play'.
 * net (online play): {viewer, absent: Set, isHost, onActForAbsent(id)}. The panel then shows the
 * viewer's own controls on their turn and a waiting panel otherwise.
 */
export function TableScreen({ game, mode, actions, net = null, busy = false }) {
  const r = game.round;
  const seatsRef = useRef(null);
  const [compact, setCompact] = useState(false);
  useEffect(() => {
    const el = seatsRef.current;
    if (!el) return undefined;
    const measure = () => setCompact(el.clientHeight < FULL_ROW * r.order.length);
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(el);
    return () => ro.disconnect();
  }, [r.order.length]);

  // Keep the acting seat in view, when the seat list scrolls on its own (in landscape the whole
  // screen scrolls instead, and scrolling it would push the controls away).
  useEffect(() => {
    const seats = seatsRef.current;
    if (!seats || seats.scrollHeight <= seats.clientHeight + 1) return;
    seats.querySelector('.seat.acting')?.scrollIntoView?.({ block: 'nearest', behavior: 'smooth' });
  }, [r.toAct, r.phase]);

  let panel;
  if (net && mode === 'revealing') panel = html`<${NetRevealPanel} game=${game} />`;
  else if (net && r.toAct !== net.viewer) panel = html`<${NetWaitingPanel} game=${game} net=${net} />`;
  else if (mode === 'revealing') panel = html`<${RevealPanel} game=${game} onStart=${actions.onStart} />`;
  else if (mode === 'handoff') panel = html`<${HandoffPanel} game=${game} onTakeTurn=${actions.onTakeTurn} />`;
  else panel = html`<${ActionPanel} game=${game} actions=${actions} busy=${busy} />`;

  // Screen readers hear whose turn it is and the latest move.
  const last = r.events[r.events.length - 1];
  const turn = mode === 'revealing' ? 'Cards revealed.'
    : r.toAct == null ? ''
    : net && r.toAct === net.viewer ? 'Your turn.' : `${player(game, r.toAct).name}'s turn.`;
  const announce = `${last ? `${eventText(game, last)}. ` : ''}${turn}`;

  return html`<section class="screen" data-testid="table">
    <div class="sr-only" aria-live="polite">${announce}</div>
    <${TableHeader} r=${r} mode=${mode} />
    <div class=${`seats${compact ? ' compact' : ''}`} ref=${seatsRef}>
      ${r.order.map((id) => html`<${SeatRow} key=${id} game=${game} id=${id} mode=${mode} compact=${compact}
        you=${net?.viewer === id} offline=${!!net && net.absent.has(id)} />`)}
    </div>
    <div class="bottom-panel">${panel}</div>
  </section>`;
}

function TableHeader({ r, mode }) {
  const actor = r.toAct;
  const betting = r.phase === 'BET1' || r.phase === 'BET2';
  return html`<div class="table-header">
    <div class="col grow" style=${{ minWidth: 0 }}>
      <${Eyebrow}>Round ${r.number} · base bet ${r.baseBet}<//>
      <h2 class="headline-s mt-4 ellipsis">${mode === 'revealing' ? 'Cards revealed' : phaseTitle(r.phase)}</h2>
      <div class="row gap-6 mt-6">
        <${ChipIcon} size=${16} /><span class="title-s c-dim">Pot</span>
        <span class="num c-gold-bright" style=${{ fontSize: '20px' }} data-testid="pot">${pot(r)}</span>
        ${actor != null && mode === 'play' && betting && html`<span class="label-m c-dim" style=${{ marginLeft: '6px', letterSpacing: '0.02em' }}>Max bet <span class="c-text">${maxRaiseTo(r, actor)}</span></span>`}
      </div>
    </div>
    <${DieWithCaption} value=${r.limit} size=${60} />
  </div>`;
}

function SeatRow({ game, id, mode, compact, you, offline }) {
  const r = game.round;
  const s = seat(r, id);
  const p = player(game, id);
  const idx = indexOf(game, id);
  const revealing = mode === 'revealing';
  const acting = !revealing && r.toAct === id;
  // On the reveal screen the chosen cards start face-down and flip together.
  const [flipped, setFlipped] = useState(!revealing);
  useEffect(() => {
    if (!revealing) { setFlipped(true); return undefined; }
    setFlipped(false);
    const t = setTimeout(() => setFlipped(true), 350 + r.order.indexOf(id) * 160);
    return () => clearTimeout(t);
  }, [r.number, revealing]);
  const showing = flipped || s.hand.revealIndex == null ? cardLabel(visibleCards(s.hand).reduce((a, b) => a + b, 0)) : '–';
  const label = html`<span class="ellipsis">${p.name}</span>${you && html`<span class="c-dim" style=${{ flex: 'none', marginLeft: '4px' }}>(you)</span>`}`;
  const cls = `seat${acting ? ' acting' : ''}${s.folded ? ' folded' : ''}${compact ? ' compact' : ''}`;

  if (compact) {
    return html`<div class=${cls} data-testid=${`seat_${id}`}>
      <${Avatar} name=${p.name} index=${idx} size=${30} first=${id === r.first} />
      <div class="col" style=${{ flex: '0.9 1 0', minWidth: 0 }}>
        <span class="title-s row" style=${{ minWidth: 0 }}>${label}</span>
        <span class=${`body-s ellipsis ${offline ? 'c-ember' : 'c-dim'}`}>${offline ? `offline · ${chipsLeft(s)} left` : `${chipsLeft(s)} left`}</span>
      </div>
      <div style=${{ flex: '1.1 1 0', minWidth: `${3 * 24 + 2 * 3}px` }}><${HandStrip} s=${s} flipped=${flipped} w=${24} gap=${3} /></div>
      <div class="col seat-status" style=${{ alignItems: 'flex-end', flex: 'none' }}>
        <${StatusBadge} r=${r} s=${s} acting=${acting} single />
        <span class="num" style=${{ fontSize: '18px' }}>${showing}</span>
      </div>
    </div>`;
  }
  return html`<div class=${cls} data-testid=${`seat_${id}`}>
    <div class="row gap-10">
      <${Avatar} name=${p.name} index=${idx} size=${34} first=${id === r.first} />
      <div class="col grow" style=${{ minWidth: 0 }}>
        <span class="title-m row" style=${{ minWidth: 0 }}>${label}</span>
        <span class="row gap-6 body-s c-dim"><${ChipIcon} size=${12} />${chipsLeft(s)} left${offline && html`<span class="label-s c-ember" style=${{ marginLeft: '4px' }}>OFFLINE</span>`}</span>
      </div>
      <${StatusBadge} r=${r} s=${s} acting=${acting} />
    </div>
    <div class="row gap-8 mt-10">
      <div class="grow" style=${{ minWidth: 0 }}><${HandStrip} s=${s} flipped=${flipped} w=${34} gap=${5} /></div>
      <div class="col" style=${{ alignItems: 'flex-end' }}>
        <span class="label-s c-faint">SHOWING</span>
        <span class="num" style=${{ fontSize: '20px' }}>${showing}</span>
      </div>
    </div>
  </div>`;
}

/** Status tag plus this round's bet. `single` shows only the most important one (compact rows). */
function StatusBadge({ r, s, acting, single = false }) {
  let tag = null;
  if (s.folded) tag = html`<${Tag} text="Folded" color="var(--text-dim)" />`;
  else if (isAllIn(s)) tag = html`<${Tag} text="All in" color="var(--ember)" filled />`;
  else if (r.phase === 'HITS' && s.stayed) tag = html`<${Tag} text="Stayed" color="var(--mint)" />`;
  else if (acting) tag = html`<${Tag} text="To act" color="var(--gold)" filled />`;
  const showBet = !s.folded && (r.phase === 'BET1' || r.phase === 'BET2') && s.street > 0;
  if (single && tag) return tag;
  return html`<span class="row gap-6">${tag}${showBet && html`<span class="bet-pill"><${ChipIcon} size=${12} />${s.street}</span>`}</span>`;
}

/** Two face-down cards plus the face-up one, then every hit; scrolled so the newest card shows. */
function HandStrip({ s, flipped, w, gap }) {
  const ref = useRef(null);
  const hand = s.hand;
  // Keep the newest hit in view; with no hits the three dealt cards start at the left.
  useEffect(() => { if (ref.current && hand.hits.length) ref.current.scrollLeft = ref.current.scrollWidth; }, [hand.hits.length]);
  return html`<div class="hand-strip" style=${{ '--gap': `${gap}px` }} ref=${ref}>
    ${hand.dealt.map((v, i) => (i === hand.revealIndex
      ? html`<${FlipCard} value=${v} faceUp=${flipped} w=${w} />`
      : html`<${CardBack} w=${w} />`))}
    ${hand.hits.length > 0 && html`<span class="hand-sep"></span>`}
    ${hand.hits.map((v) => html`<${NumberCard} value=${v} w=${w} />`)}
  </div>`;
}

function RevealPanel({ game, onStart }) {
  const r = game.round;
  const first = r.toAct != null ? player(game, r.toAct).name : null;
  const text = r.phase === 'HITS'
    ? `Someone is all in from the base bet, so there's no betting this round. Hits start with ${first ?? 'the first player'}.`
    : first ? `Everyone's face-up card is on the table. ${first} opens the betting.` : "Everyone's face-up card is on the table.";
  return html`<div class="col">
    <p class="body-m c-dim t-center">${text}</p>
    <div class="mt-10"><${Button} wide onClick=${onStart} testid="start_betting">${r.phase === 'HITS' ? 'Start hits' : 'Start betting'}<//></div>
  </div>`;
}

function PanelHeader({ game, id, title }) {
  const r = game.round;
  const p = player(game, id);
  const last = r.events[r.events.length - 1];
  return html`<div class="row gap-10">
    <${Avatar} name=${p.name} index=${indexOf(game, id)} size=${28} />
    <div class="col grow" style=${{ minWidth: 0 }}>
      <span class="title-m ellipsis">${title}</span>
      <span class="body-s c-faint ellipsis">${last ? eventText(game, last) : phaseTitle(r.phase)}</span>
    </div>
  </div>`;
}

const controlsHeight = (r) => (r.phase === 'BET1' || r.phase === 'BET2' ? 114 : 56);

/**
 * Between turns. The next player's peek and buttons only appear once they confirm they hold the
 * phone; the row where the action buttons were is left inert, so a repeated tap there does nothing.
 */
function HandoffPanel({ game, onTakeTurn }) {
  const r = game.round;
  const id = r.toAct;
  if (id == null) return null;
  const p = player(game, id);
  return html`<div class="panel action p-14">
    <${PanelHeader} game=${game} id=${id} title=${`Pass the phone to ${p.name}`} />
    <div class="mt-10"><${Button} wide onClick=${() => onTakeTurn(id)} testid="take_turn"><${VerbName} verb="I'm" name=${p.name} /><//></div>
    <div class="mt-10 row" style=${{ minHeight: `${controlsHeight(r)}px`, justifyContent: 'center' }}>
      <span class="body-s c-faint t-center">Only ${p.name} should see the next screen.</span>
    </div>
  </div>`;
}

/** Controls for whoever's turn it is. */
/** `busy`: this phone's move is on its way to the host (online play); the controls wait for it. */
function ActionPanel({ game, actions, busy = false }) {
  const r = game.round;
  const id = r.toAct;
  if (id == null) return null;
  const p = player(game, id);
  return html`<div class="panel action p-14" data-testid="action_panel">
    <${PanelHeader} game=${game} id=${id} title=${`${p.name}'s turn`} />
    <div class="mt-10"><${PeekArea} key=${id} s=${seat(r, id)} limit=${r.limit} /></div>
    <div class="mt-10" style=${busy ? { opacity: 0.55, pointerEvents: 'none' } : null} aria-busy=${busy}>
      ${r.phase === 'HITS'
        ? html`<div class="row gap-10">
            <${Button} kind="secondary" style=${{ flex: 1 }} testid="stay" disabled=${busy} onClick=${() => { buzz(); actions.onStay(id); }}>Stay<//>
            <${Button} style=${{ flex: 1 }} testid="hit" disabled=${busy} onClick=${() => { buzz(); actions.onHit(id); }}>Hit<//>
          </div>`
        : html`<${BettingControls} key=${`${id}:${r.phase}:${high(r)}`} r=${r} id=${id} actions=${actions} />`}
    </div>
  </div>`;
}

/** Press and hold to see your own hidden cards; they disappear as soon as you let go. */
export function PeekArea({ s, limit }) {
  const [holding, setHolding] = useState(false);
  const timer = useRef(null);
  const start = (e) => {
    e.preventDefault();
    try { e.currentTarget.setPointerCapture?.(e.pointerId); } catch { /* not capturable */ }
    setHolding(true);
    buzz();
  };
  const stop = () => {
    setHolding(false);
    clearTimeout(timer.current);
  };
  // Keyboard and screen-reader users can't press and hold: activating shows the cards for 5 s.
  const toggle = (e) => {
    if (e.detail !== 0) return; // a real tap is handled by the pointer events
    clearTimeout(timer.current);
    setHolding((h) => !h);
    timer.current = setTimeout(() => setHolding(false), 5000);
  };
  useEffect(() => () => clearTimeout(timer.current), []);
  useEffect(() => {
    const hide = () => setHolding(false);
    document.addEventListener('visibilitychange', hide);
    window.addEventListener('blur', hide);
    return () => { document.removeEventListener('visibilitychange', hide); window.removeEventListener('blur', hide); };
  }, []);
  const total = handTotal(s.hand);
  const over = total > limit;
  return html`<button type="button" class=${`peek${holding ? ' on' : ''}`} data-testid="peek"
    aria-label=${holding ? `Your cards: ${handCards(s.hand).map(cardLabel).join(', ')}. Total ${total}, limit ${limit}.` : 'Hold to peek at your cards'}
    aria-live="polite"
    onPointerDown=${start} onPointerUp=${stop} onPointerCancel=${stop} onPointerLeave=${stop}
    onContextMenu=${(e) => e.preventDefault()} onClick=${toggle}>
    ${holding
      ? html`<div class="row gap-10" style=${{ width: '100%' }}>
          <div class="hand-strip grow" style=${{ '--gap': '5px' }}>
            ${handCards(s.hand).map((v, i) => {
              const hidden = i < s.hand.dealt.length && i !== s.hand.revealIndex;
              return html`<div class=${hidden ? 'hidden-ring' : ''} style=${{ borderRadius: '5px', flex: 'none' }}><${NumberCard} value=${v} w=${40} /></div>`;
            })}
          </div>
          <div class="col" style=${{ alignItems: 'flex-end', flex: 'none' }}>
            <span class=${`label-s ${over ? 'c-ember' : 'c-faint'}`}>${over ? 'OVER' : 'TOTAL'}</span>
            <span class="num" style=${{ fontSize: '20px', color: over ? 'var(--ember)' : 'var(--gold-bright)' }}>${cardLabel(total)} / ${limit}</span>
            <span class="c-faint" style=${{ fontSize: '9px', letterSpacing: '0.1em', fontWeight: 600 }}>GOLD = HIDDEN</span>
          </div>
        </div>`
      : html`<span>Hold to peek at your cards</span>`}
  </button>`;
}

function BettingControls({ r, id, actions }) {
  const owe = toCall(r, id);
  const min = minRaiseTo(r, id);
  const max = maxRaiseTo(r, id);
  const [amount, setAmount] = useState(min ?? 0);
  const s = seat(r, id);
  const allIn = min != null && s.paid - s.street + amount === s.startChips;
  const step = (v) => { setAmount(Math.max(min, Math.min(max, v))); buzz(4); };
  return html`<div class="col">
    ${min != null
      ? html`<div class="row" style=${{ gap: '0' }}>
          <button type="button" class="stepper" aria-label="Less" disabled=${amount <= min} onClick=${() => step(amount - 1)}>−</button>
          <div class="col grow" style=${{ alignItems: 'center' }}>
            <span class="label-s c-faint" style=${{ whiteSpace: 'nowrap' }}>${high(r) === 0 ? 'BET' : 'RAISE TO'}</span>
            <span class="num" style=${{ fontSize: '26px', fontWeight: 900, lineHeight: '30px' }} data-testid="amount">${amount}</span>
          </div>
          <button type="button" class="stepper" aria-label="More" disabled=${amount >= max} onClick=${() => step(amount + 1)}>+</button>
          <button type="button" class="quick" style=${{ marginLeft: '8px' }} disabled=${amount >= max} onClick=${() => step(amount + 5)}>+5</button>
          <button type="button" class="quick" style=${{ marginLeft: '6px' }} disabled=${amount >= max} onClick=${() => step(max)}>Max</button>
        </div>`
      : html`<p class="body-s c-faint" style=${{ marginBottom: '0' }}>Bets are capped this round: the poorest player still in can't cover more. Call or fold.</p>`}
    <div class="row gap-8 mt-10">
      <${Button} kind="secondary" compact accent="var(--text-dim)" style=${{ flex: 0.8 }} testid="fold" onClick=${() => { buzz(); actions.onFold(id); }}>Fold<//>
      ${owe > 0 && html`<${Button} kind="secondary" compact style=${{ flex: 1 }} testid="call" onClick=${() => { buzz(); actions.onCall(id); }}>Call ${owe}<//>`}
      ${min != null && html`<${Button} compact style=${{ flex: 1.1 }} testid="raise" onClick=${() => { buzz(); actions.onRaise(id, amount); }}>
        ${allIn ? 'All in' : high(r) === 0 ? `Bet ${amount}` : 'Raise'}
      <//>`}
    </div>
  </div>`;
}

// ---------------------------------------------------------------- online play

function NetRevealPanel({ game }) {
  const r = game.round;
  const first = r.toAct != null ? player(game, r.toAct).name : null;
  return html`<div class="panel p-18"><p class="body-m c-dim t-center">
    ${r.phase === 'HITS'
      ? `Someone is all in from the base bet, so there's no betting this round. Hits start with ${first ?? 'the first player'}.`
      : first ? `Everyone's face-up card is on the table. ${first} opens.` : "Everyone's face-up card is on the table."}
  </p></div>`;
}

/** On your own phone while someone else acts: your cards are a press away, and you see who's up. */
function NetWaitingPanel({ game, net }) {
  const r = game.round;
  const actor = r.toAct;
  const actorName = actor != null ? player(game, actor).name : null;
  const mine = r.seats[net.viewer];
  const last = r.events[r.events.length - 1];
  const absentActor = net.isHost && actor != null && net.absent.has(actor);
  return html`<div class="panel high p-14" data-testid="waiting_panel">
    <div class="row gap-10">
      ${actor != null && html`<${Avatar} name=${actorName} index=${indexOf(game, actor)} size=${28} />`}
      <div class="col grow" style=${{ minWidth: 0 }}>
        <span class="title-m ellipsis">${actorName ? `Waiting for ${actorName}` : 'Waiting…'}</span>
        <span class="body-s c-faint ellipsis">${last ? eventText(game, last) : phaseTitle(r.phase)}</span>
      </div>
    </div>
    <div class="mt-10">
      ${mine ? html`<${PeekArea} s=${mine} limit=${r.limit} />` : html`<p class="body-m c-dim">You're out of chips: watching the table.</p>`}
    </div>
    <div class="col mt-10" style=${{ minHeight: `${controlsHeight(r)}px`, justifyContent: 'center', alignItems: 'center' }}>
      ${absentActor
        ? html`<${Button} kind="secondary" wide accent="var(--ember)" testid="act_for_absent" onClick=${() => net.onActForAbsent(actor)}>
              <${VerbName} verb=${r.phase === 'HITS' ? 'Stay for' : 'Fold for'} name=${actorName} />
            <//>
            <span class="body-s c-faint t-center mt-6">${actorName} is offline. You can keep the game moving for them.</span>`
        : html`<span class="body-s c-faint t-center">${!mine ? '' : mine.folded ? 'You folded this round.' : 'Your buttons appear here on your turn.'}</span>`}
    </div>
  </div>`;
}
