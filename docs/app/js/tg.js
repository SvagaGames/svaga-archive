// Svaga Archive inside Telegram (Mini App): the same web version, opened from the bot. Loaded by tg.html together with
// Telegram's telegram-web-app.js. In a normal browser everything here is off (inTg = false).
const W = window.Telegram?.WebApp;
export const TG = W && W.initData ? W : null;
export const inTg = Boolean(TG);
export const initData = () => TG?.initData || '';
export const tgUser = () => TG?.initDataUnsafe?.user || null;

/** A sign-in code from another device to confirm (?login=CODE or startapp=login_CODE). */
export const pending = { login: null };

const START_ROUTES = { game: '/game/', user: '/user/', list: '/list/', quest: '/quest/', predict: '/predict/' };

/** Called once before the app draws: theme, full height, the screen to open. */
export function setupTelegram() {
  if (!TG) return;
  document.documentElement.classList.add('tg');
  try {
    TG.ready();
    TG.expand();
    TG.setHeaderColor?.('#0A0C11');
    TG.setBackgroundColor?.('#0A0C11');
    TG.setBottomBarColor?.('#0A0C11');
    TG.disableVerticalSwipes?.();
  } catch { /* an older Telegram: the defaults are fine */ }

  // where to open: ?r=/game/12 from bot buttons, startapp=game_12 from t.me links; Telegram's own data sits in the hash
  const qs = new URLSearchParams(location.search);
  let route = qs.get('r') || '';
  const login = qs.get('login');
  const sp = TG.initDataUnsafe?.start_param || '';
  const m = /^([a-z]+)_([\w-]+)$/i.exec(sp);
  if (m && m[1].toLowerCase() === 'login') pending.login = m[2].toUpperCase();
  else if (m && START_ROUTES[m[1]]) route = START_ROUTES[m[1]] + m[2];
  else if (sp && /^[a-z]+$/.test(sp)) route = `/${sp}`;
  if (login && /^[A-Z0-9]{8}$/i.test(login)) pending.login = login.toUpperCase();
  if (!/^\/[\w/-]*$/.test(route)) route = '';
  history.replaceState(null, '', `${location.pathname}#${route || '/library'}`);

  // links to other sites open outside Telegram (the apk, the .exe, Steam, RetroAchievements)
  document.addEventListener('click', (e) => {
    const el = e.target.closest?.('a[href]');
    if (!el) return;
    const href = el.getAttribute('href');
    if (!/^https?:/i.test(href)) return;
    if (new URL(href).origin === location.origin && !el.hasAttribute('download')) return;
    e.preventDefault();
    if (/^https:\/\/t\.me\//i.test(href)) TG.openTelegramLink(href); else TG.openLink(href);
  }, true);

  TG.BackButton.onClick(() => {
    if (history.length > 1) history.back(); else location.hash = '#/library';
  });
}

/** The Telegram "back" arrow: shown on inner screens, hidden on the main tabs. */
export function syncBackButton(isMain) {
  if (!TG) return;
  try { if (isMain) TG.BackButton.hide(); else TG.BackButton.show(); } catch { /* ignore */ }
}

export function haptic(kind = 'light') {
  try {
    if (kind === 'success' || kind === 'error' || kind === 'warning') TG?.HapticFeedback.notificationOccurred(kind);
    else TG?.HapticFeedback.impactOccurred(kind);
  } catch { /* ignore */ }
}

/** Asks Telegram to let the bot write to the player. Resolves true / false. */
export function askWriteAccess() {
  return new Promise((res) => {
    if (!TG?.requestWriteAccess) { res(true); return; }
    try { TG.requestWriteAccess((ok) => res(Boolean(ok))); } catch { res(false); }
  });
}

export function confirmTg(text) {
  return new Promise((res) => {
    if (TG?.showConfirm) { try { TG.showConfirm(text, (ok) => res(Boolean(ok))); return; } catch { /* below */ } }
    res(window.confirm(text));
  });
}
