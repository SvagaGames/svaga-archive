import { html, useState, useEffect } from './preact.js';
import { avatarUrl } from './api.js';
import { statusName, STATUS_COLOR, t } from './core.js';

export const Spinner = () => html`<div class="spin-wrap"><div class="spin"></div></div>`;

export const ErrorBox = ({ text, retry }) => html`
  <div class="empty"><p>${text}</p>${retry && html`<button class="btn sec" onClick=${retry}>${t('retry')}</button>`}</div>`;

export const Empty = ({ text }) => html`<div class="empty"><p>${text}</p></div>`;

export function Chip({ label, on, onClick, color }) {
  return html`<button class=${`chip${on ? ' on' : ''}`} style=${color ? `--accent:${color}` : ''} onClick=${onClick}>${label}</button>`;
}

export function Cover({ src, name, cls = '' }) {
  const [bad, setBad] = useState(false);
  useEffect(() => setBad(false), [src]);
  return html`<div class=${`cover ${cls}`}>
    ${src && !bad ? html`<img src=${src} alt="" loading="lazy" onError=${() => setBad(true)} />` : html`<span>${(name || '?').slice(0, 2).toUpperCase()}</span>`}
  </div>`;
}

export function Avatar({ id, v, name, size = 40 }) {
  const [bad, setBad] = useState(false);
  return html`<div class="avatar" style=${`width:${size}px;height:${size}px;font-size:${Math.round(size * 0.42)}px`}>
    ${v > 0 && !bad ? html`<img src=${avatarUrl(id, v)} alt="" onError=${() => setBad(true)} />` : (name || '?').slice(0, 1).toUpperCase()}
  </div>`;
}

export function GameTile({ g, lib, onClick }) {
  const year = g.releaseDate ? g.releaseDate.slice(0, 4) : '';
  return html`<a class="tile" href=${`#/game/${g.id}`} onClick=${onClick}>
    <div class="tile-cover">
      <${Cover} src=${g.cover} name=${g.name} />
      ${lib?.status && html`<span class="badge" style=${`background:${STATUS_COLOR[lib.status]}`}>${statusName(lib.status)}</span>`}
      ${lib?.rating != null && html`<span class="rating">★ ${lib.rating}</span>`}
    </div>
    <div class="tile-name">${g.name}</div>
    <div class="muted small">${[year, g.platforms?.[0]].filter(Boolean).join(' · ')}</div>
  </a>`;
}

export const Progress = ({ value, color = 'var(--cyan)' }) =>
  html`<div class="bar"><div style=${`width:${Math.max(0, Math.min(1, value)) * 100}%;background:${color}`}></div></div>`;
