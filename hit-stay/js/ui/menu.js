// Home, setup and rules screens.
import { html } from './html.js';
import { Button, CardBack, ChoiceRow, Eyebrow, LimitDie, NumberCard, Ornament, Panel, Switch, TopBar, Avatar } from './components.js';
import { MIN_PLAYERS, MAX_PLAYERS, START_CHIP_OPTIONS, RAISE_EVERY_OPTIONS, DECK_COMPOSITION } from '../engine.js';

export function HomeScreen({ onPlay, onOnline, onRules, resumeLabel, onResume }) {
  const fan = [5, -1, null, 7];
  return html`<section class="screen pad" data-testid="home">
    <div class="grow center-col">
      <div class="hero" aria-hidden="true">
        ${fan.map((v, i) => {
          const off = i - 1.5;
          // The entrance animation sets its own transform, so the fan's rotation lives one level in.
          return html`<div class="rise" style=${{
            position: 'absolute', left: `${150 - 41 + off * 44}px`, top: `${Math.abs(off) * 10 + 8}px`,
            animationDelay: `${i * 70}ms`, filter: 'drop-shadow(0 14px 18px rgba(0,0,0,.55))',
          }}><div style=${{ transform: `rotate(${off * 12}deg)`, transformOrigin: '50% 120%' }}>
            ${v == null ? html`<${CardBack} w=${82} label="?" />` : html`<${NumberCard} value=${v} w=${82} />`}
          </div></div>`;
        })}
        <div style=${{ position: 'absolute', right: '6px', bottom: '-18px', transform: 'rotate(8deg)' }}><${LimitDie} value=${9} size=${70} /></div>
      </div>
      <div class="mt-28"></div>
      <${Eyebrow}>Get close. Don't go over.<//>
      <h1 class="display-l hero-title mt-12">
        <span class="gold-text">HIT</span><span class="c-crimson">,</span> <span>STAY</span>
      </h1>
      <div class="mt-18"><${Ornament} /></div>
      <p class="body-l c-dim mt-18" style=${{ textWrap: 'balance', maxWidth: '340px' }}>A die sets the limit. Bet on your hidden cards, then hit or stay. Last player with chips wins.</p>
    </div>
    <div class="bottom-bar" style=${{ paddingLeft: 0, paddingRight: 0, paddingBottom: '20px' }}>
      ${onResume && html`<${Button} kind="secondary" wide onClick=${onResume} testid="resume">${resumeLabel}<//>`}
      <${Button} wide onClick=${onPlay} testid="play">Pass and play<//>
      <${Button} kind="secondary" wide onClick=${onOnline} testid="play_online">Play on everyone's phones<//>
      <button type="button" class="btn-text" onClick=${onRules}>How to play</button>
    </div>
  </section>`;
}

function Section({ children }) {
  return html`<div class="section-label">${children}</div>`;
}

function LabelValue({ label, value, note }) {
  return html`<div class="row" style=${{ justifyContent: 'space-between' }}>
    <span class="title-s c-text">${label}</span>
    <span class="row gap-8">${note && html`<span class="body-s c-faint">${note}</span>`}<span class="num c-gold-bright" style=${{ fontSize: '17px' }}>${value}</span></span>
  </div>`;
}

function ToggleRow({ title, body, on, onChange }) {
  return html`<div class="row gap-12">
    <div class="col grow"><span class="title-s c-text">${title}</span><span class="body-s c-faint">${body}</span></div>
    <${Switch} on=${on} onChange=${onChange} label=${title} />
  </div>`;
}

export function SetupScreen({ setup, onChange, onShuffle, onStart, onBack, onRules }) {
  const s = setup.settings;
  const setSettings = (patch) => onChange({ ...setup, settings: { ...s, ...patch } });
  const counts = [];
  for (let n = MIN_PLAYERS; n <= MAX_PLAYERS; n++) counts.push(n);
  return html`<section class="screen" data-testid="setup">
    <${TopBar} title="New game" onBack=${onBack} onRules=${onRules} />
    <div class="scroll pad">
      <${Section}>Players<//>
      <${ChoiceRow} options=${counts} value=${setup.playerCount} testid="count" label="Number of players" onChange=${(n) => onChange({ ...setup, playerCount: n })} />
      <div class="col mt-12" style=${{ gap: '8px' }}>
        ${setup.names.slice(0, setup.playerCount).map((name, i) => html`<div class="row gap-10" key=${i}>
          <span class="num c-faint" style=${{ width: '22px', fontSize: '15px' }}>${i + 1}</span>
          <${Avatar} name=${name} index=${i} size=${34} />
          <input class="textbox" value=${name} maxLength="16" autocomplete="off" autocapitalize="words" enterkeyhint=${i + 1 < setup.playerCount ? 'next' : 'done'}
            aria-label=${`Player ${i + 1} name`} data-testid=${`name_${i}`}
            onInput=${(e) => { const names = [...setup.names]; names[i] = e.currentTarget.value.slice(0, 16); onChange({ ...setup, names }); }}
            onFocus=${(e) => e.currentTarget.select()}
            onKeyDown=${(e) => {
              if (e.key !== 'Enter') return;
              e.preventDefault();
              const next = document.querySelector(`[data-testid=name_${i + 1}]`);
              if (next) next.focus(); else e.currentTarget.blur();
            }} />
        </div>`)}
      </div>
      <p class="body-s c-faint mt-10">Seats go clockwise in this order; the first player moves one seat each round.${setup.playerCount > 5 ? " The show had 5 players; 6 is a house rule." : ''}</p>
      <button type="button" class="link-btn mt-4" onClick=${onShuffle}>Shuffle seats</button>

      <${Section}>Chips<//>
      <${Panel} cls="p-16">
        <${LabelValue} label="Starting chips" value=${s.startChips} note=${s.startChips === 30 ? 'show rule' : null} />
        <div class="mt-8"><${ChoiceRow} options=${START_CHIP_OPTIONS} value=${s.startChips} testid="chips" label="Starting chips" onChange=${(v) => setSettings({ startChips: v })} /></div>
        <div class="mt-16"><${LabelValue} label="Base bet +1 every" value=${`${s.raiseBaseEvery} rounds`} note=${s.raiseBaseEvery === 10 ? 'show rule' : null} /></div>
        <div class="mt-8"><${ChoiceRow} options=${RAISE_EVERY_OPTIONS} value=${s.raiseBaseEvery} testid="every" label="Base bet rises every this many rounds" onChange=${(v) => setSettings({ raiseBaseEvery: v })} /></div>
        <p class="body-s c-faint mt-12">Everyone puts in the base bet (1 chip at first) before the die is rolled.</p>
      <//>

      <${Section}>Table<//>
      <${Panel} cls="p-16">
        <${ToggleRow} title="Draw for first player" body="Pick the first seat at random, like the show's lottery ball. Off: seat 1 starts."
          on=${setup.randomFirst} onChange=${(v) => onChange({ ...setup, randomFirst: v })} />
        <div class="mt-14"></div>
        <${ToggleRow} title="Vibration" body="Buzz on actions and the die roll (on phones that support it)."
          on=${s.haptics} onChange=${(v) => setSettings({ haptics: v })} />
      <//>
      <div class="mt-24"></div>
    </div>
    <div class="bottom-bar"><${Button} wide onClick=${onStart} testid="start_game">Start game<//></div>
  </section>`;
}

function Step({ n, title, body }) {
  return html`<div class="row" style=${{ alignItems: 'flex-start', gap: '14px', marginBottom: '16px' }}>
    <span class="num" style=${{ flex: 'none', width: '30px', height: '30px', borderRadius: '50%', display: 'grid', placeItems: 'center', background: 'rgba(231,198,119,.1)', border: '1px solid rgba(231,198,119,.6)', color: 'var(--gold)', fontSize: '14px' }}>${n}</span>
    <div class="col grow"><span class="title-m c-text">${title}</span><span class="body-m c-dim mt-4">${body}</span></div>
  </div>`;
}

export function RulesScreen({ onBack }) {
  return html`<section class="screen" data-testid="rules">
    <${TopBar} title="How to play" onBack=${onBack} />
    <div class="scroll pad selectable">
      <p class="body-l c-dim mt-8">Hit, Stay is blackjack with a moving target and secret cards. Win chips by ending closest to the limit without going over. Lose all your chips and you're out; the last player with chips wins.</p>
      <div class="mt-20"></div>
      <${Step} n=${1} title="Base bet & limit" body="Everyone puts in the base bet (1 chip; +1 after every 10 rounds). Then an eight-sided die marked 5–12 sets this round's limit." />
      <${Step} n=${2} title="Three cards, one shown" body="Each player gets three cards and secretly chooses one to turn face-up. All chosen cards are revealed together." />
      <${Step} n=${3} title="First betting round" body="Starting with the first player: bet, call, raise or fold (there is no checking). Nobody can put in more this round than the poorest player still in it has. Betting ends when everyone left has matched the highest bet." />
      <${Step} n=${4} title="Hit or stay" body="From the first player, one card at a time: hit to take a face-up card, or stay to stop for good. You may keep hitting even after going over (a −1 might save you). It ends when everyone stays or the deck runs out." />
      <${Step} n=${5} title="Second betting round" body="Same as the first (skipped if someone is all in)." />
      <${Step} n=${6} title="Showdown" body="Closest to the limit without going over takes the whole pot. Same total: more cards wins. Still tied: split. Everyone over: split among everyone still in. Odd chips go to the player nearest the first player. If everyone else folds, the last player takes the pot without showing." />
      <${Step} n=${7} title="Elimination" body="Run out of chips and you're out. Players are ranked by the order they go out. The first player passes one seat clockwise each round." />

      <div class="mt-8"><${Eyebrow}>The deck · 35 cards<//></div>
      <div class="row mt-12" style=${{ gap: '10px', flexWrap: 'wrap' }}>
        ${DECK_COMPOSITION.map(([v, n]) => html`<div class="col" style=${{ alignItems: 'center', gap: '4px' }}>
          <${NumberCard} value=${v} w=${34} /><span class="label-m c-dim">×${n}</span>
        </div>`)}
      </div>
      <p class="body-s c-faint mt-8">No zeros. The deck is reshuffled every round.</p>

      <div class="mt-24"><${Eyebrow} color="var(--text-dim)">Pass and play<//></div>
      <ul class="body-m c-dim mt-8" style=${{ paddingLeft: '18px', margin: '8px 0 0' }}>
        <li>Choosing your face-up card happens behind a "pass the phone" screen.</li>
        <li>At the table everything shown is public. To check your hidden cards, press and hold the peek panel; they vanish when you let go.</li>
        <li>Pass the phone to whoever's name is on the action panel; they tap "I'm …" before their peek and buttons appear.</li>
        <li>Table talk and bluffing are part of the game, as on the show, but nobody ever has to show a folded hand.</li>
      </ul>

      <div class="mt-24"><${Eyebrow} color="var(--text-dim)">Everyone's phones<//></div>
      <ul class="body-m c-dim" style=${{ paddingLeft: '18px', margin: '8px 0 0' }}>
        <li>One player opens a table and plays too. The others join by scanning its QR code, opening its link, or typing its code. Phones can be on any network.</li>
        <li>Each phone only ever receives its owner's hidden cards. Choose, peek and act on your own phone.</li>
        <li>The host's phone runs the game, so keep the page open there. A phone that drops out rejoins its seat; meanwhile the host can act for it.</li>
      </ul>

      <div class="mt-24"><${Eyebrow} color="var(--text-dim)">Show rules vs. house rules<//></div>
      <p class="body-s c-dim mt-8">From the show: the deck, the 5–12 die, 30 starting chips, the base bet and its schedule, one card shown of three, call/raise/fold with the poorest-player cap, hit/stay order, the showdown and tie rules, and elimination order.</p>
      <p class="body-s c-dim mt-8">House rules: pass-and-play or one phone each, peeking, a lowered base bet if someone can't afford it, and adjustable starting chips. The show's players also had 10 bonus chips and Pieces converted to chips.</p>
      <p class="body-s c-faint mt-20">Based on "Hit, Stay" (힛, 스테이), the Day 6 main match of The Devil's Plan: Dead Again (Season 3). Fan-made; not affiliated with Netflix.</p>
      <div class="mt-28"></div>
    </div>
  </section>`;
}

