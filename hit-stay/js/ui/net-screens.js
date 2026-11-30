// Screens for playing on everyone's phones.
import { useEffect, useMemo, useState } from 'preact/hooks';
import { html } from './html.js';
import {
  Avatar, Button, CardBack, ChoiceRow, Dialog, Eyebrow, LimitDie, NumberCard, Panel, PulseDot, Switch, Tag, TopBar, WaitingNote,
} from './components.js';
import { ChooseScreen, GameOverScreen, ResultScreen, RoundIntroScreen } from './round.js';
import { PeekArea, TableScreen } from './table.js';
import { MAX_PLAYERS, MIN_PLAYERS, START_CHIP_OPTIONS, RAISE_EVERY_OPTIONS, player } from '../engine.js';
import { indexOf } from './labels.js';

/** A name that may be cut short, with "(you)" kept visible after it. */
function NameWithYou({ name, you, cls }) {
  return html`<span class="row grow" style=${{ minWidth: 0 }}>
    <span class=${`${cls} ellipsis`}>${name}</span>${you && html`<span class=${`${cls} c-dim`} style=${{ flex: 'none', marginLeft: '4px' }}>(you)</span>`}
  </span>`;
}

/** Everything for online play; `onExit` returns to the main menu. */
export function NetApp({ table, state, onExit, initialJoin, onConsumeJoin, backRef }) {
  const { role, snapshot: s, link, code, error, name, opening, resuming, restoring, pending, progress, ice } = state;
  const [joining, setJoining] = useState(!!initialJoin);
  const [checking, setChecking] = useState(false);
  const [confirmLeave, setConfirmLeave] = useState(false);
  const [joinCode, setJoinCode] = useState(initialJoin ?? '');
  // A join link that arrives while this screen is already showing.
  useEffect(() => {
    if (initialJoin && role === 'none') {
      setJoining(true);
      setJoinCode(initialJoin);
    }
  }, [initialJoin]);

  const stage = s?.stage ?? null;
  const othersSeated = (s?.table?.players?.length ?? 0) > 1;
  const askFirst = (stage && stage !== 'LOBBY' && stage !== 'OVER') || (role === 'host' && othersSeated && stage !== 'OVER');
  const leaveTable = () => (askFirst ? setConfirmLeave(true) : table.leave());
  const ended = role === 'client' && (link?.state === 'ended' || link?.state === 'refused');

  // The app's back button / gesture.
  if (backRef) backRef.current = () => {
    if (checking) setChecking(false);
    else if (restoring) table.cancelRestore();
    else if (confirmLeave) setConfirmLeave(false);
    else if (ended) table.leave();
    else if (role === 'none' && joining) { onConsumeJoin?.(); setJoining(false); }
    else if (role === 'none') onExit();
    else leaveTable();
  };

  let body;
  if (checking) {
    body = html`<${ConnectionCheckScreen} onBack=${() => setChecking(false)} />`;
  } else if (restoring && role === 'none') {
    body = html`<${NetMessageScreen} busy title=${restoring === 'host' ? 'Reopening your table…' : 'Rejoining the table…'}
      body="" onBack=${() => table.cancelRestore()} />`;
  } else if (ended && !s && progress && (link.stage || progress.failed) && !progress.stages.snapshot.startsWith('ok')) {
    // A join that never reached the lobby: show which step failed. (A seated player who lost the
    // table has a snapshot, and gets the "Connection lost" message below instead.)
    body = html`<${JoinFailedScreen} link=${link} progress=${progress} code=${code} ice=${ice}
      onRetry=${() => table.retryJoin()} onCheck=${() => setChecking(true)} onBack=${() => table.leave()} />`;
  } else if (ended) {
    body = html`<${NetMessageScreen} title=${link.state === 'refused' ? "Couldn't join" : link.title || 'Table closed'}
      body=${link.reason || ''} onBack=${() => table.leave()} />`;
  } else if (role === 'none' && !joining) {
    body = html`<${NetHomeScreen} name=${name} onName=${(n) => table.setName(n)} onHost=${() => table.openTable()}
      onJoin=${() => setJoining(true)} onBack=${onExit} error=${error} onDismissError=${() => table.clearError()}
      onCheck=${() => setChecking(true)} />`;
  } else if (role === 'none') {
    body = html`<${JoinScreen} name=${name} onName=${(n) => table.setName(n)} code=${joinCode} onCode=${setJoinCode}
      onJoin=${(c) => { onConsumeJoin?.(); table.join(c); }} onBack=${() => { onConsumeJoin?.(); setJoining(false); }}
      error=${error} onDismissError=${() => table.clearError()} />`;
  } else if (role === 'client' && !s) {
    body = html`<${JoinProgressScreen} code=${code} progress=${progress} onBack=${() => table.leave()} />`;
  } else if (!s || (role === 'host' && opening && !resuming)) {
    const hostErr = role === 'host' && link?.state === 'error';
    body = html`<${NetMessageScreen} busy=${!hostErr}
      title=${role === 'host' ? (hostErr ? "Couldn't open the table" : 'Opening your table…') : 'Joining the table…'}
      body=${hostErr ? link.message || '' : role === 'host' ? 'Connecting to the matchmaking service.' : (opening ? '' : 'Looking for the table…')}
      onBack=${() => table.leave()} />`;
  } else if (s.stage === 'LOBBY') {
    body = html`<${LobbyScreen} s=${s} isHost=${role === 'host'} code=${code} table=${table} onBack=${leaveTable}
      ready=${role === 'host' && link?.state === 'open'} hostLink=${role === 'host' ? link : null} ice=${ice} path=${role === 'client' ? progress?.path : null} />`;
  } else {
    body = html`<${NetGame} s=${s} isHost=${role === 'host'} table=${table} busy=${!!pending} />`;
  }

  const reconnecting = (role === 'client' && link?.state === 'reconnecting') || (role === 'host' && link?.state === 'reconnecting');
  const reopening = role === 'host' && resuming && !!s;
  return html`
    ${body}
    ${(reconnecting || reopening) && html`<div class="banner" role="status"><${PulseDot} color="#fff" />
      ${reopening ? 'Reopening your table…' : role === 'host' ? 'Reconnecting to the network…' : 'Reconnecting to the table…'}</div>`}
    ${confirmLeave && html`<${Dialog}
      title=${role === 'host' ? 'Close the table?' : 'Leave the table?'}
      body=${role !== 'host' ? 'You can rejoin from this phone with the same code while the game is on.' : stage === 'LOBBY' ? 'Everyone who joined is sent back.' : 'The game ends for everyone.'}
      confirm=${role === 'host' ? 'Close' : 'Leave'}
      onConfirm=${() => { setConfirmLeave(false); table.leave(); }} onCancel=${() => setConfirmLeave(false)} />`}
  `;
}

// ---------------------------------------------------------------- menus

function NameField({ name, onName, onEnter }) {
  return html`<div>
    <${Eyebrow}>Your name<//>
    <input class="textbox mt-10" value=${name} maxLength="16" placeholder="Name shown at the table" autocomplete="nickname"
      autocapitalize="words" enterkeyhint=${onEnter ? 'next' : 'done'} data-testid="net_name" aria-label="Your name"
      onInput=${(e) => onName(e.currentTarget.value)}
      onKeyDown=${(e) => {
        if (e.key !== 'Enter') return;
        e.preventDefault();
        if (onEnter) onEnter(); else e.currentTarget.blur();
      }} />
  </div>`;
}

function OptionCard({ title, body, enabled, onClick, testid, icon }) {
  return html`<button type="button" class="panel row gap-16" data-testid=${testid} disabled=${!enabled} onClick=${onClick}
    style=${{ width: '100%', padding: '18px', textAlign: 'left', gap: '16px', cursor: enabled ? 'pointer' : 'default',
      borderColor: enabled ? 'rgba(231,198,119,.6)' : 'var(--stroke-soft)', borderWidth: '1.5px', background: enabled ? 'rgba(255,255,255,.05)' : 'rgba(255,255,255,.02)' }}>
    <span style=${{ flex: 'none', width: '46px', display: 'grid', placeItems: 'center' }}>${icon}</span>
    <span class="col grow"><span class=${`title-l ${enabled ? 'c-text' : 'c-faint'}`}>${title}</span><span class="body-m c-dim mt-4">${body}</span></span>
  </button>`;
}

function NetHomeScreen({ name, onName, onHost, onJoin, onBack, error, onDismissError, onCheck }) {
  const ok = name.trim().length > 0;
  return html`<section class="screen" data-testid="net_home">
    <${TopBar} title="Everyone's phones" onBack=${onBack} />
    <div class="scroll pad">
      <p class="body-l c-dim mt-8">Everyone plays on their own phone, wherever they are. One player opens a table and the others join with its code. No app or account needed.</p>
      <div class="mt-22"><${NameField} name=${name} onName=${onName} /></div>
      <div class="col mt-22" style=${{ gap: '12px' }}>
        <${OptionCard} title="Host a table" body="This phone runs the game, and you play too. Others join you." enabled=${ok} onClick=${onHost} testid="host"
          icon=${html`<${LimitDie} label="★" size=${44} />`} />
        <${OptionCard} title="Join a table" body="Enter the code from the host's screen, or open their link." enabled=${ok} onClick=${onJoin} testid="join"
          icon=${html`<span class="row"><${CardBack} w=${26} /><span style=${{ marginLeft: '-12px' }}><${NumberCard} value=${7} w=${26} /></span></span>`} />
      </div>
      ${!ok && html`<p class="body-s c-faint mt-10">Enter your name to continue.</p>`}
      <button type="button" class="link-btn mt-16" onClick=${onCheck} data-testid="check_connection">Check this phone's connection</button>
      <div class="mt-24"></div>
    </div>
    ${error && html`<${Dialog} title="Something went wrong" body=${error} confirm="OK" confirmColor="var(--gold)" cancel=${null} onConfirm=${onDismissError} onCancel=${onDismissError} />`}
  </section>`;
}

function JoinScreen({ name, onName, code, onCode, onJoin, onBack, error, onDismissError }) {
  const [bad, setBad] = useState(false);
  const [parse, setParse] = useState(null);
  useEffect(() => { import('../net/protocol.js').then((m) => setParse(() => m.parseJoinInput)).catch(() => setParse(() => fallbackParse)); }, []);
  const submit = () => {
    const c = (parse ?? fallbackParse)(code);
    if (!c) { setBad(true); return; }
    onJoin(c);
  };
  const ok = name.trim().length > 0 && code.trim().length > 0;
  return html`<section class="screen" data-testid="join_screen">
    <${TopBar} title="Join a table" onBack=${onBack} />
    <div class="scroll pad">
      <div class="mt-8"><${NameField} name=${name} onName=${onName} onEnter=${() => document.querySelector('[data-testid=join_code]')?.focus()} /></div>
      <div class="mt-22"><${Eyebrow}>Table code<//></div>
      <input class="textbox code mt-10" value=${code} maxLength="80" placeholder="ABC123" autocomplete="off" autocapitalize="characters"
        spellcheck="false" enterkeyhint="go" data-testid="join_code" aria-label="Table code"
        aria-invalid=${bad} aria-describedby=${bad ? 'join-code-error' : undefined}
        onInput=${(e) => { onCode(e.currentTarget.value); setBad(false); }}
        onKeyDown=${(e) => { if (e.key === 'Enter') { e.preventDefault(); submit(); } }} />
      ${bad && html`<p class="body-s c-ember mt-6" id="join-code-error" role="alert">That doesn't look like a table code. It's shown on the host's screen.</p>`}
      <p class="body-s c-faint mt-12">The host's screen shows the code and a QR code. Scanning the QR code with your camera opens this page with the code filled in.</p>
      <div class="mt-24"></div>
    </div>
    <div class="bottom-bar"><${Button} wide disabled=${!ok} onClick=${submit} testid="join_with_code">Join table<//></div>
    ${error && html`<${Dialog} title="Something went wrong" body=${error} confirm="OK" confirmColor="var(--gold)" cancel=${null} onConfirm=${onDismissError} onCancel=${onDismissError} />`}
  </section>`;
}

/** Used until protocol.js has loaded: 6 letters/digits, from a bare code or a link. */
function fallbackParse(text) {
  const t = String(text || '').trim();
  const m = t.match(/#join=([A-Za-z0-9]+)/);
  const raw = (m ? m[1] : t).replace(/[\s-]/g, '').toUpperCase();
  return /^[A-Z0-9]{4,8}$/.test(raw) ? raw : null;
}

function QrCode({ text }) {
  const [svg, setSvg] = useState(null);
  useEffect(() => {
    let alive = true;
    import('../vendor/qrcode.mjs').then((m) => {
      const qr = m.default(0, 'M');
      qr.addData(text);
      qr.make();
      if (alive) setSvg(qr.createSvgTag({ cellSize: 4, margin: 0, scalable: true }));
    }).catch(() => setSvg(null));
    return () => { alive = false; };
  }, [text]);
  return html`<div class="qr" role="img" aria-label="QR code for the join link">
    ${svg ? html`<div style=${{ width: '160px', height: '160px' }} dangerouslySetInnerHTML=${{ __html: svg }}></div>` : html`<${PulseDot} />`}
  </div>`;
}

function LobbyScreen({ s, isHost, code, table, onBack, ready = false, hostLink = null, ice = null, path = null }) {
  const t = s.table;
  // The page's own settings (e.g. ?relay=1) travel with the link.
  const link = code ? `${location.origin}${location.pathname}${location.search}#join=${code}` : null;
  const [copied, setCopied] = useState(false);
  const share = async () => {
    if (!link) return;
    try {
      if (navigator.share) { await navigator.share({ title: 'Hit, Stay', text: `Join my Hit, Stay table (code ${code})`, url: link }); return; }
    } catch (e) { if (e?.name === 'AbortError') return; }
    try { await navigator.clipboard.writeText(link); setCopied(true); setTimeout(() => setCopied(false), 1800); } catch { /* no clipboard */ }
  };
  return html`<section class="screen" data-testid="lobby">
    <${TopBar} title=${isHost ? 'Your table' : `${t.hostName}'s table`} onBack=${onBack} />
    <div class="scroll pad">
      ${isHost
        ? html`<${Panel} cls="gold" style=${{ padding: '18px', display: 'flex', flexDirection: 'column', alignItems: 'center', textAlign: 'center' }}>
            <${Eyebrow}>Table code<//>
            <div class="num gold-text mt-6 selectable" style=${{ fontSize: '38px', fontWeight: 900, letterSpacing: '0.16em' }} data-testid="code">${code ?? '…'}</div>
            ${link && html`<div class="mt-12"><${QrCode} text=${link} /></div>`}
            <${ReadyBadge} ready=${ready} message=${hostLink?.message} />
            <p class="body-s c-dim mt-12">Others scan the QR code with their camera, or open this page and tap <b>Join a table</b>.</p>
            <div class="mt-12" style=${{ width: '100%' }}><${Button} kind="secondary" wide onClick=${share} testid="share">${copied ? 'Link copied' : 'Share link'}<//></div>
          <//>`
        : html`<p class="body-l c-dim mt-8">You're in. ${t.hostName} will start the game when everyone has joined.</p>
          ${path && html`<p class="body-s c-faint mt-6" data-testid="path_note">${path.kind === 'relay' ? 'Connected through the relay.' : 'Connected directly to the host.'}</p>`}`}
      <div class="row mt-20">
        <div class="grow"><${Eyebrow}>Players · ${t.players.length} of ${MAX_PLAYERS}<//></div>
        ${isHost && t.players.length > 1 && html`<button type="button" class="link-btn" onClick=${() => table.shuffleSeats()}>Shuffle seats</button>`}
      </div>
      <${Panel} cls="mt-8" style=${{ padding: '6px 0' }}>
        ${t.players.map((p, i) => html`<div class="row gap-12" style=${{ padding: '8px 14px' }} key=${p.id}>
          <span class="num c-faint" style=${{ width: '22px', fontSize: '15px' }}>${i + 1}</span>
          <${Avatar} name=${p.name} index=${i} size=${32} />
          <${NameWithYou} name=${p.name} you=${p.id === s.you} cls="title-m" />
          ${p.isHost ? html`<${Tag} text="Host" color="var(--gold)" />` : !p.connected ? html`<${Tag} text="Offline" color="var(--ember)" />` : null}
        </div>`)}
        ${t.players.length < MIN_PLAYERS && html`<p class="body-s c-faint" style=${{ padding: '8px 14px' }}>Waiting for players to join…</p>`}
      <//>
      <div class="mt-20"><${Eyebrow} color="var(--text-dim)">Table rules<//></div>
      ${isHost
        ? html`<${Panel} cls="p-16 mt-8">
            <span class="title-s">Starting chips</span>
            <div class="mt-8"><${ChoiceRow} options=${START_CHIP_OPTIONS} value=${t.settings.startChips} testid="net_chips" label="Starting chips" onChange=${(v) => table.updateSettings({ ...t.settings, startChips: v }, t.randomFirst)} /></div>
            <div class="mt-14"><span class="title-s">Base bet +1 every … rounds</span></div>
            <div class="mt-8"><${ChoiceRow} options=${RAISE_EVERY_OPTIONS} value=${t.settings.raiseBaseEvery} testid="net_every" label="Base bet rises every this many rounds" onChange=${(v) => table.updateSettings({ ...t.settings, raiseBaseEvery: v }, t.randomFirst)} /></div>
            <div class="row gap-12 mt-14">
              <div class="col grow"><span class="title-s">Draw for first player</span><span class="body-s c-faint">Off: seat 1 starts.</span></div>
              <${Switch} on=${t.randomFirst} label="Draw for first player" onChange=${(v) => table.updateSettings(t.settings, v)} />
            </div>
          <//>`
        : html`<p class="body-m c-dim mt-8">${t.settings.startChips} starting chips · base bet +1 every ${t.settings.raiseBaseEvery} rounds${t.randomFirst ? ' · random first player' : ''}</p>`}
      <div class="mt-24"></div>
    </div>
    <div class="bottom-bar">
      ${isHost
        ? html`<${Button} wide disabled=${t.players.length < MIN_PLAYERS} onClick=${() => table.startGame()} testid="start_game">
            ${t.players.length < MIN_PLAYERS ? 'Waiting for players' : `Start game · ${t.players.length} players`}
          <//>`
        : html`<${WaitingNote} text=${`Waiting for ${t.hostName} to start`} />`}
    </div>
  </section>`;
}

// ---------------------------------------------------------------- in game

function NetGame({ s, isHost, table, busy }) {
  const g = s.game;
  if (!g) return null;
  const host = s.table.hostName;
  const absent = new Set(s.table.players.filter((p) => !p.connected).map((p) => p.id));
  const r = g.round;
  switch (s.stage) {
    case 'INTRO':
      return html`<${RoundIntroScreen} key=${`intro${g.roundsPlayed}`} game=${g} rolled=${false} onRoll=${() => table.roll()} onDeal=${() => {}}
        waitingText=${isHost ? null : `Waiting for ${host} to roll the die`} />`;
    case 'ROLLED':
      return html`<${RoundIntroScreen} key=${`rolled${r.number}`} game=${g} rolled=${true} onRoll=${() => {}} onDeal=${() => table.deal()}
        waitingText=${isHost ? null : `Waiting for ${host} to deal`} />`;
    case 'CHOOSING': {
      const mine = r.seats[s.you];
      if (mine && mine.hand.revealIndex == null) {
        return html`<${ChooseScreen} key=${`choose${r.number}`} game=${g} id=${s.you} busy=${busy} onChoose=${(i) => table.act(s, { t: 'reveal', index: i })} />`;
      }
      return html`<${ChoosingWaitScreen} s=${s} isHost=${isHost} absent=${absent} onActForAbsent=${(id) => table.actForAbsent(s, id)} />`;
    }
    case 'TABLE':
      return html`<${NetTable} key=${`table${r.number}`} s=${s} isHost=${isHost} absent=${absent} table=${table} busy=${busy} />`;
    case 'RESULT':
      return html`<${ResultScreen} key=${`result${r.number}`} game=${g} onContinue=${() => table.nextRound()} waitingText=${isHost ? null : `Waiting for ${host}`} />`;
    case 'OVER':
      return html`<${GameOverScreen} game=${g} onPlayAgain=${() => table.playAgain()} onHome=${() => table.leaveFinished()}
        playAgainLabel="New game" waitingText=${isHost ? null : `Waiting for ${host} to start a new game`}
        homeLabel=${isHost ? 'Close table' : 'Leave table'} />`;
    default:
      return null;
  }
}

/** The table, after a short reveal animation at the start of each round. */
function NetTable({ s, isHost, absent, table, busy }) {
  const [revealing, setRevealing] = useState(true);
  useEffect(() => { const t = setTimeout(() => setRevealing(false), 2600); return () => clearTimeout(t); }, []);
  const actions = useMemo(() => ({
    onFold: () => table.act(s, { t: 'fold' }),
    onCall: () => table.act(s, { t: 'call' }),
    onRaise: (_, to) => table.act(s, { t: 'raise', to }),
    onHit: () => table.act(s, { t: 'hit' }),
    onStay: () => table.act(s, { t: 'stay' }),
  }), [s]);
  return html`<${TableScreen} game=${s.game} mode=${revealing ? 'revealing' : 'play'} actions=${actions} busy=${busy}
    net=${{ viewer: s.you, absent, isHost, onActForAbsent: (id) => table.actForAbsent(s, id) }} />`;
}

/** After choosing (or when out of the game): who's still deciding, with your face-up card. */
function ChoosingWaitScreen({ s, isHost, absent, onActForAbsent }) {
  const g = s.game;
  const r = g.round;
  const mine = r.seats[s.you];
  return html`<section class="screen" data-testid="choosing_wait">
    <div class="scroll pad">
      <div class="mt-14"><${Eyebrow}>Round ${r.number} · limit ${r.limit}<//></div>
      <h2 class="headline-s mt-4">Waiting for everyone to choose</h2>
      ${mine && html`<${Panel} cls="p-16 mt-18">
        <div class="row gap-12">
          <div class="row gap-6" style=${{ flex: 'none' }}>
            ${mine.hand.dealt.map((v, i) => (i === mine.hand.revealIndex
              ? html`<div class="hidden-ring" style=${{ borderRadius: '6px' }}><${NumberCard} value=${v} w=${44} /></div>`
              : html`<${CardBack} w=${44} />`))}
          </div>
          <p class="body-m c-dim">Your face-up card. The others stay secret.</p>
        </div>
        <div class="mt-12"><${PeekArea} s=${mine} limit=${r.limit} /></div>
      <//>`}
      <${Panel} cls="mt-16" style=${{ padding: '6px 0' }}>
        ${r.order.map((id) => {
          const p = player(g, id);
          const done = s.chosen.includes(id);
          let status;
          if (done) status = html`<${Tag} text="Chosen" color="var(--mint)" />`;
          else if (absent.has(id) && isHost) status = html`<button type="button" class="link-btn" style=${{ color: 'var(--ember)', fontSize: '12px', letterSpacing: '0.08em' }} onClick=${() => onActForAbsent(id)}>PICK FOR THEM</button>`;
          else if (absent.has(id)) status = html`<${Tag} text="Offline" color="var(--ember)" />`;
          else status = html`<${PulseDot} />`;
          return html`<div class="row gap-12" style=${{ padding: '8px 14px', minHeight: '44px' }} key=${id}>
            <${Avatar} name=${p.name} index=${indexOf(g, id)} size=${28} />
            <${NameWithYou} name=${p.name} you=${id === s.you} cls="title-s" />
            ${status}
          </div>`;
        })}
      <//>
      <div class="mt-24"></div>
    </div>
  </section>`;
}

function NetMessageScreen({ title, body, onBack, busy = false }) {
  return html`<section class="screen pad" data-testid="net_message">
    <div class="grow center-col">
      ${busy ? html`<${PulseDot} size=${14} />` : html`<${LimitDie} label="!" size=${64} />`}
      <h2 class="headline-m mt-20">${title}</h2>
      ${body && html`<p class="body-l c-dim mt-10">${body}</p>`}
    </div>
    <div class="bottom-bar" style=${{ paddingLeft: 0, paddingRight: 0 }}><${Button} kind="secondary" wide onClick=${onBack} testid="net_back">${busy ? 'Cancel' : 'Back'}<//></div>
  </section>`;
}

// ---------------------------------------------------------------- joining: progress and failures

const STAGE_LABELS = {
  lookup: 'Finding the table',
  negotiate: 'Connecting the two phones',
  channel: 'Opening the game channel',
  hello: 'Asking to join',
  snapshot: 'Receiving the lobby',
};
const STAGE_ORDER = ['lookup', 'negotiate', 'channel', 'hello', 'snapshot'];

/** The join steps with a mark for each: done, in progress, failed or still to come. */
function StageList({ progress }) {
  const stages = progress?.stages ?? {};
  return html`<ol class="stage-list" data-testid="join_progress">
    ${STAGE_ORDER.map((st) => {
      const state = stages[st] ?? 'pending';
      return html`<li class=${`stage ${state}`} data-testid=${`stage_${st}`} data-state=${state}>
        <span class="stage-mark" aria-hidden="true">${state === 'ok' ? '✓' : state === 'failed' ? '✗' : state === 'active' ? html`<${PulseDot} />` : '·'}</span>
        <span class="stage-label">${STAGE_LABELS[st]}</span>
        <span class="sr-only">${state === 'ok' ? 'done' : state === 'failed' ? 'failed' : state === 'active' ? 'in progress' : 'not started'}</span>
      </li>`;
    })}
  </ol>`;
}

function JoinProgressScreen({ code, progress, onBack }) {
  const waiting = progress?.waiting;
  return html`<section class="screen" data-testid="join_progress_screen">
    <${TopBar} title="Joining" onBack=${onBack} />
    <div class="scroll pad">
      <${Eyebrow}>Table ${code ?? ''}<//>
      <h2 class="headline-s mt-4">${waiting ? 'Waiting for the table…' : 'Joining the table…'}</h2>
      <p class="body-m c-dim mt-8" role="status">
        ${waiting
          ? "The table isn't online right now. The host's phone may be asleep or reconnecting: ask them to open the game. This phone keeps trying."
          : 'This usually takes a few seconds.'}
      </p>
      <div class="mt-18"><${StageList} progress=${progress} /></div>
      ${progress?.attempt > 1 && html`<p class="body-s c-faint mt-12">Attempt ${progress.attempt}</p>`}
      <div class="mt-24"></div>
    </div>
    <div class="bottom-bar"><${Button} kind="secondary" wide onClick=${onBack} testid="net_back">Cancel<//></div>
  </section>`;
}

/** Plain-text details a player can send to the host when a join fails. */
function failureDetails({ link, progress, code, ice }) {
  const lines = [
    `Hit, Stay join failure (${new Date().toISOString()})`,
    `Table: ${code ?? '?'}`,
    `Stopped at: ${STAGE_LABELS[link?.stage ?? progress?.failed?.stage] ?? 'unknown'} (${link?.code ?? progress?.failed?.code ?? 'no code'})`,
    `Steps: ${STAGE_ORDER.map((st) => `${st}=${progress?.stages?.[st] ?? '?'}`).join(', ')}`,
    `Attempts: ${progress?.attempt ?? '?'}`,
    `Relay: ${ice ? (ice.relay ? 'available' : `not available (${ice.error ?? 'unknown'})`) : 'unknown'}${relayParam() ? ', relay-only test mode' : ''}`,
    `Browser: ${navigator.userAgent}`,
  ];
  return lines.join('\n');
}

const relayParam = () => {
  try {
    return new URLSearchParams(location.search).get('relay') === '1';
  } catch {
    return false;
  }
};

function JoinFailedScreen({ link, progress, code, ice, onRetry, onCheck, onBack }) {
  const failedStage = link?.stage ?? progress?.failed?.stage ?? null;
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(failureDetails({ link, progress, code, ice }));
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch { /* no clipboard */ }
  };
  return html`<section class="screen" data-testid="join_failed">
    <${TopBar} title="Couldn't join" onBack=${onBack} />
    <div class="scroll pad">
      <${Eyebrow}>Table ${code ?? ''}<//>
      <h2 class="headline-s mt-4" data-testid="failed_stage" data-stage=${failedStage ?? ''}>
        Stopped at: ${STAGE_LABELS[failedStage] ?? 'joining'}
      </h2>
      <p class="body-m c-dim mt-8">${link?.reason ?? ''}</p>
      ${failedStage === 'negotiate' && ice && !ice.relay && html`<p class="body-s c-faint mt-8">The relay that connects phones on networks that block direct connections isn't available right now.</p>`}
      <div class="mt-18"><${StageList} progress=${progress} /></div>
      <div class="col mt-18" style=${{ gap: '8px', alignItems: 'flex-start' }}>
        <button type="button" class="link-btn" onClick=${copy} data-testid="copy_details">${copied ? 'Details copied' : 'Copy details for the host'}</button>
        <button type="button" class="link-btn" onClick=${onCheck}>Check this phone's connection</button>
      </div>
      <div class="mt-24"></div>
    </div>
    <div class="bottom-bar">
      <${Button} wide onClick=${onRetry} testid="retry_join">Try again<//>
      <${Button} kind="secondary" wide accent="var(--text-dim)" onClick=${onBack}>Back<//>
    </div>
  </section>`;
}

/** The host's lobby: whether players can find the table right now. */
function ReadyBadge({ ready, message }) {
  return html`<div class=${`ready-badge mt-12${ready ? ' on' : ''}`} data-testid="host_ready" data-ready=${ready ? '1' : '0'} role="status">
    <${PulseDot} color=${ready ? 'var(--mint)' : 'var(--gold)'} />
    <span>${ready ? 'Ready for players to join' : message || 'Getting the table online…'}</span>
  </div>`;
}

// ---------------------------------------------------------------- connection check

const CHECK_LABELS = {
  config: 'Relay credentials',
  stun: 'Public address (STUN)',
  relayUdp: 'Relay over UDP',
  relayTcp: 'Relay over TCP',
  relayTls: 'Relay over TLS (port 443)',
};

/** Runs the same checks as a WebRTC test page: STUN and each relay transport, on this phone's network. */
function ConnectionCheckScreen({ onBack }) {
  const [results, setResults] = useState(null);
  const [running, setRunning] = useState(false);
  const run = async () => {
    setRunning(true);
    setResults({});
    try {
      const { runConnectionCheck } = await import('../net/diagnostics.js');
      await runConnectionCheck((key, r) => setResults((prev) => ({ ...prev, [key]: r })));
    } catch (e) {
      setResults((prev) => ({ ...prev, config: { ok: false, detail: String(e?.message ?? e) } }));
    } finally {
      setRunning(false);
    }
  };
  useEffect(() => { run(); }, []);
  return html`<section class="screen" data-testid="connection_check">
    <${TopBar} title="Connection check" onBack=${onBack} />
    <div class="scroll pad">
      <p class="body-m c-dim mt-8">Checks whether this phone can reach the services online play uses. Run it on each phone that has trouble joining.</p>
      <div class="mt-18"><ol class="stage-list">
        ${Object.keys(CHECK_LABELS).map((k) => {
          const r = results?.[k];
          const state = !r ? (running ? 'active' : 'pending') : r.ok ? 'ok' : r.skipped ? 'pending' : 'failed';
          return html`<li class=${`stage ${state}`} data-testid=${`check_${k}`} data-state=${state}>
            <span class="stage-mark" aria-hidden="true">${state === 'ok' ? '✓' : state === 'failed' ? '✗' : state === 'active' ? html`<${PulseDot} />` : '·'}</span>
            <span class="col" style=${{ minWidth: 0 }}>
              <span class="stage-label">${CHECK_LABELS[k]}</span>
              ${r?.detail && html`<span class="body-s c-faint">${r.detail}</span>`}
            </span>
          </li>`;
        })}
      </ol></div>
      <div class="mt-24"></div>
    </div>
    <div class="bottom-bar"><${Button} kind="secondary" wide disabled=${running} onClick=${run}>${running ? 'Checking…' : 'Check again'}<//></div>
  </section>`;
}
