// Svaga Archive inside MAX (Mini App). MAX Bridge is loaded by max.html.
// In a normal browser everything here is off (inMax = false).
const W = globalThis.WebApp;
export const MAX = W && W.initData ? W : null;
export const inMax = Boolean(MAX);
export const initData = () => MAX?.initData || '';
export const maxUser = () => MAX?.initDataUnsafe?.user || null;
export const loginCode = () => {
  const value = String(MAX?.initDataUnsafe?.start_param || '');
  const match = /^login_([a-z0-9-]{8,32})$/i.exec(value);
  return match?.[1] || '';
};

const START_ROUTES = { game: '/game/', user: '/user/', list: '/list/', quest: '/quest/', predict: '/predict/' };

/** Called once before the app draws: route, external links and MAX back button. */
export function setupMax() {
  if (!MAX) return;
  document.documentElement.classList.add('max');

  const qs = new URLSearchParams(location.search);
  let route = qs.get('r') || '';
  const sp = MAX.initDataUnsafe?.start_param || '';
  const m = /^([a-z]+)_([\w-]+)$/i.exec(sp);
  if (m && START_ROUTES[m[1]]) route = START_ROUTES[m[1]] + m[2];
  else if (sp && /^[a-z]+$/.test(sp)) route = `/${sp}`;
  if (!/^\/[\w/-]*$/.test(route)) route = '';
  history.replaceState(null, '', `${location.pathname}#${route || '/library'}`);

  // Open external pages through MAX so links leave the Mini App safely.
  document.addEventListener('click', (e) => {
    const el = e.target.closest?.('a[href]');
    if (!el) return;
    const href = el.getAttribute('href');
    if (!/^https?:/i.test(href) || new URL(href).origin === location.origin || el.hasAttribute('download')) return;
    e.preventDefault();
    try { MAX.openLink?.(href); } catch { window.open(href, '_blank', 'noopener'); }
  }, true);

  try {
    MAX.BackButton?.onClick(() => {
      if (history.length > 1) history.back(); else location.hash = '#/library';
    });
  } catch { /* an older MAX client may not expose BackButton */ }
}

/** The MAX back arrow: shown on inner screens, hidden on main tabs. */
export function syncBackButton(isMain) {
  if (!MAX?.BackButton) return;
  try { if (isMain) MAX.BackButton.hide(); else MAX.BackButton.show(); } catch { /* ignore */ }
}

export function haptic(kind = 'light') {
  try {
    if (kind === 'success' || kind === 'error' || kind === 'warning') MAX?.HapticFeedback?.notificationOccurred(kind);
    else MAX?.HapticFeedback?.impactOccurred(kind);
  } catch { /* ignore */ }
}

export function confirmMax(text) {
  return new Promise((res) => {
    if (MAX?.showConfirm) {
      try { MAX.showConfirm(text, (ok) => res(Boolean(ok))); return; } catch { /* below */ }
    }
    res(window.confirm(text));
  });
}