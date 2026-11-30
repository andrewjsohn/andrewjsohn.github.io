// Shared visual building blocks: cards, die, chips, avatars, buttons, panels.
import { useEffect, useRef, useState } from 'preact/hooks';
import { html } from './html.js';
import { cardLabel, playerColor } from './labels.js';

const DIAMOND = 'M50 0 Q68 28 89 50 Q68 72 50 100 Q32 72 11 50 Q32 28 50 0 Z';

/** A face-up number card (−1 to 7). `w` is the width in px; everything scales with it. */
export function NumberCard({ value, w = 40, dim = false }) {
  const compact = w < 46;
  const neg = value < 0;
  const label = cardLabel(value);
  return html`
    <div class=${`card face${neg ? ' neg' : ''}${compact ? ' compact' : ''}${dim ? ' dim' : ''}`}
      style=${{ '--w': `${w}px` }} role="img" aria-label=${neg ? `minus ${-value}` : `${value}`}>
      ${!compact && html`<div class="frame"></div><span class="idx tl">${label}</span><span class="idx br">${label}</span>`}
      <span class="big">${label}</span>
    </div>`;
}

/** The patterned card back, with an optional short label ("?" or an initial). */
export function CardBack({ w = 40, label = null, dim = false }) {
  return html`
    <div class=${`card back${w < 46 ? ' dense' : ''}${dim ? ' dim' : ''}`} style=${{ '--w': `${w}px` }} role="img" aria-label="Face-down card">
      ${label
        ? html`<span class="lbl gold-text">${label}</span>`
        : html`<svg class="pip" viewBox="0 0 100 100" aria-hidden="true"><path d=${DIAMOND} fill="currentColor" /></svg>`}
    </div>`;
}

/** A card that flips between its face and its back. */
export function FlipCard({ value, faceUp, w = 40, dim = false }) {
  // Only the side that's showing is exposed to screen readers.
  return html`
    <div class=${`flip${faceUp ? '' : ' down'}`} style=${{ width: `${w}px` }}>
      <div class="flip-inner">
        <div aria-hidden=${!faceUp}><${NumberCard} value=${value} w=${w} dim=${dim} /></div>
        <div class="flip-back" aria-hidden=${faceUp}><${CardBack} w=${w} dim=${dim} /></div>
      </div>
    </div>`;
}

/** The 5–12 limit die: an octahedron seen from a vertex, showing `value`. */
export function LimitDie({ value = null, size = 64, label = null, cls = '' }) {
  return html`
    <div class=${`die ${cls}`} style=${{ width: `${size}px`, height: `${size}px` }} role="img" aria-label=${value != null ? `Limit ${value}` : 'Limit die'}>
      <svg viewBox="0 0 100 100" aria-hidden="true">
        <path d="M50 2 L6 50 L50 56 Z" fill="#E23A50" />
        <path d="M50 2 L94 50 L50 56 Z" fill="#B81E33" />
        <path d="M6 50 L50 98 L50 56 Z" fill="#8E1428" />
        <path d="M94 50 L50 98 L50 56 Z" fill="#6A0B1C" />
        <path d="M50 2 L94 50 L50 98 L6 50 Z" fill="none" stroke="rgba(231,198,119,.85)" stroke-width="2.5" stroke-linejoin="round" />
        <path d="M50 2 L50 56 M6 50 L50 56 M94 50 L50 56 M50 98 L50 56" stroke="rgba(231,198,119,.35)" stroke-width="1.2" />
      </svg>
      <span style=${{ fontSize: `${size * 0.34}px` }}>${label ?? (value ?? '?')}</span>
    </div>`;
}

export function DieWithCaption({ value, size = 56 }) {
  return html`<div class="col" style=${{ alignItems: 'center', flex: 'none' }}>
    <${LimitDie} value=${value} size=${size} />
    <div class="die-caption">LIMIT</div>
  </div>`;
}

/** A poker-chip glyph. */
export function ChipIcon({ size = 16, color = '#E7C677' }) {
  const spots = [0, 1, 2, 3, 4, 5].map((k) => {
    const a = ((k * 60 + 30) * Math.PI) / 180;
    return html`<circle cx=${50 + 39 * Math.cos(a)} cy=${50 + 39 * Math.sin(a)} r="7" fill="rgba(7,7,11,.55)" />`;
  });
  return html`<svg class="chip-icon" width=${size} height=${size} viewBox="0 0 100 100" aria-hidden="true">
    <circle cx="50" cy="50" r="50" fill=${color} />${spots}
    <circle cx="50" cy="50" r="26" fill="none" stroke="rgba(7,7,11,.35)" stroke-width="6" />
  </svg>`;
}

export function Avatar({ name, index, size = 36, first = false }) {
  const initial = (name || '?').trim().charAt(0).toUpperCase() || '?';
  return html`<div class="avatar" style=${{ width: `${size}px`, height: `${size}px`, background: playerColor(index), fontSize: `${Math.round(size * 0.42)}px` }} aria-hidden="true">
    ${initial}${first && html`<span class="first-marker" title="First player">1</span>`}
  </div>`;
}

export function FirstMarker({ size = 18 }) {
  return html`<span class="first-marker" style=${{ position: 'static', width: `${size}px`, height: `${size}px`, fontSize: `${size * 0.56}px`, boxShadow: 'none' }} aria-label="First player">1</span>`;
}

export function Tag({ text, color = 'var(--gold)', filled = false }) {
  return html`<span class=${`tag${filled ? ' filled' : ''}`} style=${{ '--tag': color }}>${text}</span>`;
}

export function Button({ kind = 'primary', children, onClick, disabled = false, wide = false, compact = false, accent, active = false, testid, style, label }) {
  const cls = `btn btn-${kind}${wide ? ' wide' : ''}${compact ? ' compact' : ''}${active ? ' active' : ''}`;
  return html`<button type="button" class=${cls} onClick=${onClick} disabled=${disabled} data-testid=${testid}
    aria-label=${label} style=${{ ...(accent ? { '--accent': accent } : {}), ...(style || {}) }}><span class="btn-label">${children}</span></button>`;
}

/** "Fold for <name>"-style label: the verb always shows; a long name is cut short. */
export const VerbName = ({ verb, name }) => html`<span class="verb-name"><span class="verb">${verb} </span><span class="name-clip">${name}</span></span>`;

export const Eyebrow = ({ children, color }) => html`<div class="eyebrow" style=${color ? { color } : null}>${children}</div>`;

export const Panel = ({ children, cls = '', style }) => html`<div class=${`panel ${cls}`} style=${style}>${children}</div>`;

export function TopBar({ title, onBack, onRules }) {
  return html`<div class="topbar">
    <button type="button" class="icon-btn" onClick=${onBack} aria-label="Back" data-testid="back">
      <svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true"><path d="M20 11H7.8l5.6-5.6L12 4l-8 8 8 8 1.4-1.4L7.8 13H20z" fill="currentColor"/></svg>
    </button>
    <h1 class="title ellipsis">${title}</h1>
    ${onRules && html`<button type="button" class="icon-btn" onClick=${onRules} aria-label="How to play">
      <svg width="22" height="22" viewBox="0 0 24 24" aria-hidden="true"><path d="M11 18h2v-2h-2v2zm1-16C6.5 2 2 6.5 2 12s4.5 10 10 10 10-4.5 10-10S17.5 2 12 2zm0 18c-4.4 0-8-3.6-8-8s3.6-8 8-8 8 3.6 8 8-3.6 8-8 8zm0-14c-2.2 0-4 1.8-4 4h2c0-1.1.9-2 2-2s2 .9 2 2c0 2-3 1.8-3 5h2c0-2.3 3-2.5 3-5 0-2.2-1.8-4-4-4z" fill="currentColor"/></svg>
    </button>`}
  </div>`;
}

export const PulseDot = ({ size = 8, color }) => html`<span class="pulse-dot" style=${{ width: `${size}px`, height: `${size}px`, ...(color ? { '--dot': color } : {}) }}></span>`;

/** A calm placeholder where a button would be, for players waiting on someone else. */
export const WaitingNote = ({ text }) => html`<div class="waiting" data-testid="waiting" role="status"><${PulseDot} /><span class="clamp-2">${text}</span></div>`;

export const Ornament = ({ width = 200 }) => html`<div class="ornament" style=${{ width: `${width}px` }} aria-hidden="true"><span></span></div>`;

export function Crown({ size = 72 }) {
  return html`<svg width=${size} height=${size} viewBox="0 0 100 100" aria-hidden="true">
    <defs><linearGradient id="crown-g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#F6DFA0"/><stop offset=".5" stop-color="#E7C677"/><stop offset="1" stop-color="#B8913F"/></linearGradient></defs>
    <path d="M14 74 L8 30 L32 50 L50 18 L68 50 L92 30 L86 74 Z" fill="url(#crown-g)" stroke="#7a5a1c" stroke-width="2" stroke-linejoin="round"/>
    <rect x="14" y="78" width="72" height="9" rx="3" fill="url(#crown-g)"/>
    <circle cx="50" cy="18" r="5" fill="#D6283F"/><circle cx="8" cy="30" r="4" fill="#D6283F"/><circle cx="92" cy="30" r="4" fill="#D6283F"/>
  </svg>`;
}

/** A soft pulsing radial glow filling its (relatively positioned) parent. */
export function Glow({ color, alpha = 0.35 }) {
  return html`<div class="glow" style=${{ background: `radial-gradient(circle, color-mix(in srgb, ${color} ${Math.round(alpha * 100)}%, transparent), transparent 70%)` }}></div>`;
}

/** A fixed-size stage with a glow behind its centred content. */
export const Halo = ({ color, size = 150, alpha = 0.35, children }) => html`
  <div style=${{ position: 'relative', width: `${size}px`, height: `${size}px`, display: 'grid', placeItems: 'center', flex: 'none' }}>
    <${Glow} color=${color} alpha=${alpha} /><div style=${{ position: 'relative', display: 'grid', placeItems: 'center' }}>${children}</div>
  </div>`;

export function Switch({ on, onChange, label }) {
  return html`<button type="button" role="switch" aria-checked=${on} aria-label=${label} class=${`switch${on ? ' on' : ''}`} onClick=${() => onChange(!on)}></button>`;
}

export function ChoiceRow({ options, value, onChange, format = (o) => `${o}`, testid, label }) {
  return html`<div class="choice-row" role="radiogroup" aria-label=${label}>
    ${options.map((o) => html`<button type="button" role="radio" aria-checked=${o === value} class=${`choice${o === value ? ' on' : ''}`}
      data-testid=${testid ? `${testid}_${o}` : undefined} onClick=${() => onChange(o)}>${format(o)}</button>`)}
  </div>`;
}

export function Dialog({ title, body, confirm, confirmColor = 'var(--ember)', cancel = 'Keep playing', onConfirm, onCancel }) {
  const box = useRef(null);
  const cancelRef = useRef(onCancel);
  cancelRef.current = onCancel;
  // Take focus while open (and keep Tab inside), then give it back.
  useEffect(() => {
    const before = document.activeElement;
    const buttons = () => [...(box.current?.querySelectorAll('button') ?? [])];
    buttons()[0]?.focus();
    const onKey = (e) => {
      if (e.key === 'Escape') cancelRef.current();
      if (e.key !== 'Tab') return;
      const b = buttons();
      if (!b.length) return;
      const i = b.indexOf(document.activeElement);
      e.preventDefault();
      b[(i + (e.shiftKey ? -1 : 1) + b.length) % b.length].focus();
    };
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('keydown', onKey);
      if (before && document.contains(before)) before.focus?.();
    };
  }, []);
  return html`<div class="scrim" onClick=${(e) => { if (e.target === e.currentTarget) onCancel(); }}>
    <div class="dialog" role="alertdialog" aria-modal="true" aria-labelledby="dialog-title" aria-describedby="dialog-body" ref=${box}>
      <h2 class="headline-s c-text" id="dialog-title">${title}</h2>
      <p class="body-m c-dim" id="dialog-body">${body}</p>
      <div class="actions">
        ${cancel && html`<button type="button" class="btn-text" style=${{ color: 'var(--gold)' }} onClick=${onCancel}>${cancel}</button>`}
        <button type="button" class="btn-text" style=${{ color: confirmColor }} onClick=${onConfirm} data-testid="confirm">${confirm}</button>
      </div>
    </div>
  </div>`;
}

/** Fades in once on mount (for staggered entrances). */
export function Rise({ delay = 0, children, style }) {
  return html`<div class="rise" style=${{ animationDelay: `${delay}ms`, ...(style || {}) }}>${children}</div>`;
}

/** Re-renders periodically while mounted (simple timers in screens). */
export function useNow(intervalMs) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), intervalMs);
    return () => clearInterval(t);
  }, [intervalMs]);
  return now;
}

/** True once `ms` has passed since the key last changed. */
export function useDelayed(key, ms) {
  const [done, setDone] = useState(false);
  const first = useRef(true);
  useEffect(() => {
    setDone(false);
    const t = setTimeout(() => setDone(true), ms);
    first.current = false;
    return () => clearTimeout(t);
  }, [key, ms]);
  return done;
}
