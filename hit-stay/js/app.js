// Entry point: navigation between menus, the pass-and-play game and online play.
import { render } from 'preact';
import { useCallback, useEffect, useRef, useState } from 'preact/hooks';
import { html } from './ui/html.js';
import { Dialog } from './ui/components.js';
import { HomeScreen, RulesScreen, SetupScreen } from './ui/menu.js';
import { ChooseScreen, GameOverScreen, PassScreen, ResultScreen, RoundIntroScreen } from './ui/round.js';
import { TableScreen } from './ui/table.js';
import { NetApp } from './ui/net-screens.js';
import { LocalGame, loadSetup, saveSetup, safeStorage } from './flow.js';
import { OnlineTable } from './online.js';
import { setHaptics } from './haptics.js';

const storage = safeStorage();
const local = new LocalGame(storage);
const online = new OnlineTable(storage);
const SCREEN_KEY = 'hitstay.screen.v1';

/** A table code from a join link (…/hit-stay/#join=ABC123), if the page was opened with one. */
function joinFromHash() {
  const m = location.hash.match(/join=([A-Za-z0-9-]{3,12})/);
  return m ? m[1].replace(/-/g, '').toUpperCase() : null;
}

function useStore(store, select) {
  const [, force] = useState(0);
  useEffect(() => store.subscribe(() => force((n) => n + 1)), [store]);
  return select(store);
}

/** Keeps the screen awake while a game is on (where the browser allows it). */
function useWakeLock(active) {
  useEffect(() => {
    if (!active || !('wakeLock' in navigator)) return undefined;
    let lock = null;
    let cancelled = false;
    const acquire = async () => {
      try {
        if (document.visibilityState === 'visible') lock = await navigator.wakeLock.request('screen');
      } catch { /* denied (battery saver, unsupported): fine */ }
    };
    const onVis = () => { if (document.visibilityState === 'visible' && !cancelled) acquire(); };
    acquire();
    document.addEventListener('visibilitychange', onVis);
    return () => {
      cancelled = true;
      document.removeEventListener('visibilitychange', onVis);
      lock?.release?.().catch(() => {});
    };
  }, [active]);
}

/** Removes a join link's code from the address (it's kept in state), so reloads don't reuse it. */
function stripHash() {
  if (location.hash) history.replaceState(history.state, '', location.pathname + location.search);
}

function App() {
  // A join link's table code, until the join screen has used it.
  const [join, setJoin] = useState(() => joinFromHash());
  const [screen, setScreenState] = useState(() => {
    // Opened from a join link, or reloaded while hosting or seated at a table: back to online play.
    if (join || online.hasSavedHost() || online.recentJoin()) return 'net';
    const saved = (() => { try { return storage.getItem(SCREEN_KEY); } catch { return null; } })();
    if (saved === 'game' && local.hasGame) return 'game';
    if (saved === 'net') return 'net';
    return 'home';
  });
  const [rulesFrom, setRulesFrom] = useState('home');
  const [setup, setSetup] = useState(() => loadSetup(storage));
  const [confirmQuit, setConfirmQuit] = useState(false);
  /** A join link that arrived during a pass-and-play game, waiting for "leave this game?". */
  const [joinAfterQuit, setJoinAfterQuit] = useState(null);
  const netBack = useRef(null);
  const game = useStore(local, (s) => ({ g: s.game, flow: s.flow }));
  const net = useStore(online, (s) => s.state);

  const setScreen = useCallback((s) => {
    setScreenState(s);
    try { storage.setItem(SCREEN_KEY, s); } catch { /* ignore */ }
  }, []);

  useEffect(() => { stripHash(); }, []);

  /**
   * A join link opened while the app is already showing (same tab, or an installed app catching
   * the link) arrives as a fragment navigation, not a page load. Returns true if it was one.
   */
  const handleJoinLink = () => {
    const code = joinFromHash();
    if (!code) return false;
    // The link's history entry becomes our trap entry (the app is about to leave the home screen),
    // so it doesn't add an extra back press on the way out.
    history.replaceState({ hs: 'trap' }, '', location.pathname + location.search);
    lastJoinLinkAt.current = Date.now();
    const st = online.state;
    const seated = st.role === 'host' || (st.role === 'client' && st.snapshot && !['ended', 'refused'].includes(st.link?.state));
    if (seated || st.restoring) return true; // already at a table: ignore the invitation
    if (st.role === 'client') online.leave(); // a finished or still-connecting attempt gives way to the new link
    if (screenRef.current === 'game' && local.hasGame && local.flow?.k !== 'over') {
      setJoinAfterQuit(code);
      setConfirmQuit(true);
      return true;
    }
    setJoin(code);
    setScreen('net');
    return true;
  };
  const lastJoinLinkAt = useRef(0);
  const joinLinkRef = useRef(handleJoinLink);
  joinLinkRef.current = handleJoinLink;
  useEffect(() => {
    const onHash = () => joinLinkRef.current();
    window.addEventListener('hashchange', onHash);
    return () => window.removeEventListener('hashchange', onHash);
  }, []);

  useEffect(() => { setHaptics(screen === 'game' ? game.g?.settings?.haptics !== false : setup.settings.haptics); }, [screen, game.g, setup]);

  // Leaving the page hides private screens behind their curtain again.
  useEffect(() => {
    const onVis = () => { if (document.visibilityState === 'hidden') local.onHidden(); };
    document.addEventListener('visibilitychange', onVis);
    window.addEventListener('pagehide', onVis);
    return () => { document.removeEventListener('visibilitychange', onVis); window.removeEventListener('pagehide', onVis); };
  }, []);

  // Keep the screen awake through a game, and at an online table (a sleeping phone drops its seat).
  useWakeLock((screen === 'game' && !!game.g) || (screen === 'net' && net.role !== 'none'));

  // Warn before closing the tab in the middle of something.
  useEffect(() => {
    const busy = (screen === 'game' && game.g && game.flow?.k !== 'over') || (screen === 'net' && net.role !== 'none');
    if (!busy) return undefined;
    const onUnload = (e) => { e.preventDefault(); e.returnValue = ''; };
    window.addEventListener('beforeunload', onUnload);
    return () => window.removeEventListener('beforeunload', onUnload);
  }, [screen, game.g, game.flow, net.role]);

  // The phone's back button/gesture: handled in-app while off the home screen.
  const onBack = () => {
    if (screen === 'setup') setScreen('home');
    else if (screen === 'rules') setScreen(rulesFrom);
    else if (screen === 'game') {
      if (game.flow?.k === 'over') { local.clear(); setScreen('home'); } else if (confirmQuit) { setConfirmQuit(false); setJoinAfterQuit(null); } else setConfirmQuit(true);
    } else if (screen === 'net') netBack.current?.();
  };
  const backRef = useRef(onBack);
  backRef.current = onBack;
  useEffect(() => {
    if (screen === 'home') {
      // Home was reached with an in-app button, leaving our extra history entry on top: the
      // next back press only pops that entry, so carry on out of the app as the user meant.
      if (history.state?.hs !== 'trap') return undefined;
      const onPop = () => {
        if (joinLinkRef.current() || Date.now() - lastJoinLinkAt.current < 300) return;
        history.back();
      };
      window.addEventListener('popstate', onPop, { once: true });
      return () => window.removeEventListener('popstate', onPop);
    }
    if (history.state?.hs !== 'trap') history.pushState({ hs: 'trap' }, '');
    const onPop = () => {
      // A join link opened in this tab is a navigation, not a back press.
      if (!joinLinkRef.current() && Date.now() - lastJoinLinkAt.current > 300) backRef.current();
      // Stay in the app: re-arm the trap unless we went home.
      setTimeout(() => { if (history.state?.hs !== 'trap' && screenRef.current !== 'home') history.pushState({ hs: 'trap' }, ''); }, 0);
    };
    window.addEventListener('popstate', onPop);
    return () => window.removeEventListener('popstate', onPop);
  }, [screen === 'home']);
  const screenRef = useRef(screen);
  screenRef.current = screen;

  // A finished game was left from its last screen: back to the menu.
  useEffect(() => { if (screen === 'game' && !game.g) setScreen('home'); }, [screen, game.g]);

  const openRules = () => { setRulesFrom(screen); setScreen('rules'); };
  const updateSetup = (s) => { setSetup(s); saveSetup(s, storage); };

  let body;
  if (screen === 'setup') {
    body = html`<${SetupScreen} setup=${setup} onChange=${updateSetup}
      onShuffle=${() => {
        const active = setup.names.slice(0, setup.playerCount);
        for (let i = active.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [active[i], active[j]] = [active[j], active[i]]; }
        updateSetup({ ...setup, names: [...active, ...setup.names.slice(setup.playerCount)] });
      }}
      onStart=${() => { local.start({ names: setup.names.slice(0, setup.playerCount), settings: setup.settings, randomFirst: setup.randomFirst }); setScreen('game'); }}
      onBack=${() => setScreen('home')} onRules=${openRules} />`;
  } else if (screen === 'rules') {
    body = html`<${RulesScreen} onBack=${() => setScreen(rulesFrom)} />`;
  } else if (screen === 'game' && game.g) {
    body = html`<${GameContent} g=${game.g} flow=${game.flow} />`;
  } else if (screen === 'net') {
    body = html`<${NetApp} table=${online} state=${net} backRef=${netBack} initialJoin=${join}
      onConsumeJoin=${() => setJoin(null)}
      onExit=${() => { setJoin(null); setScreen('home'); }} />`;
  } else {
    body = html`<${HomeScreen} onPlay=${() => setScreen('setup')} onOnline=${() => setScreen('net')} onRules=${openRules}
      resumeLabel="Resume game" onResume=${local.hasGame && game.flow?.k !== 'over' ? () => setScreen('game') : null} />`;
  }

  return html`
    ${body}
    ${confirmQuit && screen === 'game' && html`<${Dialog} title=${joinAfterQuit ? 'Leave this game to join a table?' : 'Leave this game?'}
      body="Chips and progress will be lost." confirm="Leave"
      onConfirm=${() => {
        setConfirmQuit(false);
        local.clear();
        if (joinAfterQuit) { setJoin(joinAfterQuit); setJoinAfterQuit(null); setScreen('net'); } else setScreen('home');
      }}
      onCancel=${() => { setConfirmQuit(false); setJoinAfterQuit(null); }} />`}
  `;
}

/** The pass-and-play game: one screen per step. Callbacks carry the state they were drawn from. */
function GameContent({ g, flow }) {
  const f = flow;
  const key = screenKey(g, f);
  let el;
  switch (f.k) {
    case 'intro': el = html`<${RoundIntroScreen} game=${g} rolled=${false} onRoll=${() => local.rollDie(g)} onDeal=${() => {}} />`; break;
    case 'rolled': el = html`<${RoundIntroScreen} game=${g} rolled=${true} onRoll=${() => {}} onDeal=${() => local.deal(g)} />`; break;
    case 'pass': el = html`<${PassScreen} game=${g} id=${f.id} onReady=${() => local.readyToChoose(g, f.id)} />`; break;
    case 'choose': el = html`<${ChooseScreen} game=${g} id=${f.id} onChoose=${(i) => local.choose(g, f.id, i)} />`; break;
    case 'revealing': case 'table': case 'handoff':
      el = html`<${TableScreen} game=${g} mode=${f.k === 'revealing' ? 'revealing' : f.k === 'handoff' ? 'handoff' : 'play'}
        actions=${{
          onStart: () => local.startBetting(g),
          onTakeTurn: (id) => local.takeTurn(g, id),
          onFold: (id) => local.fold(g, id),
          onCall: (id) => local.call(g, id),
          onRaise: (id, to) => local.raiseTo(g, id, to),
          onHit: (id) => local.hit(g, id),
          onStay: (id) => local.stay(g, id),
        }} />`;
      break;
    case 'result': el = html`<${ResultScreen} game=${g} onContinue=${() => local.continueAfterResult(g)} />`; break;
    default: el = html`<${GameOverScreen} game=${g} onPlayAgain=${() => local.playAgain()} onHome=${() => local.leaveFinished()} />`;
  }
  // Keyed so each new screen animates in, but betting within the table doesn't.
  return html`<div key=${key} style=${{ display: 'contents' }}>${el}</div>`;
}

function screenKey(g, f) {
  const n = g.round?.number ?? 0;
  switch (f.k) {
    case 'table': case 'revealing': case 'handoff': return `table:${n}`;
    case 'pass': return `pass:${n}:${f.id}`;
    case 'choose': return `choose:${n}:${f.id}`;
    case 'intro': return `intro:${g.roundsPlayed}`;
    case 'rolled': return `rolled:${n}`;
    case 'result': return `result:${n}`;
    default: return `over:${g.seed}`;
  }
}

// Leaving a finished game goes home.
local.subscribe((s) => {
  if (!s.hasGame) {
    try { if (storage.getItem(SCREEN_KEY) === 'game') storage.setItem(SCREEN_KEY, 'home'); } catch { /* ignore */ }
  }
});

// Reopen a table this phone was hosting, or rejoin one it had joined, after a reload. Started
// before the first render, so the Host/Join choices never flash up meanwhile.
if (!joinFromHash()) online.restore();

window.__hsStarted = true;
render(html`<${App} />`, document.getElementById('app'));

// Offline support and installability. Updates apply on the next visit.
if ('serviceWorker' in navigator && location.protocol === 'https:') {
  window.addEventListener('load', () => navigator.serviceWorker.register('./sw.js').catch(() => {}));
}
