import { useEffect, useState } from './preact.js';
import { STR, PLURALS, LOOKS } from './strings.js';
import { api, session, setSignedOutHandler } from './api.js';

// ---------- language ----------
export const lang = { code: localStorage.getItem('svaga.lang') || ((navigator.language || 'ru').startsWith('ru') ? 'ru' : 'en') };
export const ru = () => lang.code === 'ru';

function format(raw, args) {
  let i = 0;
  return raw.replace(/%(?:(\d+)\$)?([sd%])/g, (m, n, k) => {
    if (k === '%') return '%';
    const v = n ? args[Number(n) - 1] : args[i++];
    return v === undefined ? '' : String(v);
  });
}

/** A string from the Android app by name. */
export function a(name, ...args) {
  const raw = STR[lang.code]?.[name] ?? STR.en[name];
  if (raw === undefined) return name;
  return args.length ? format(raw, args) : raw;
}
export const has = (name) => name in STR[lang.code] || name in STR.en;

export function plural(name, n) {
  const forms = PLURALS[lang.code]?.[name] || PLURALS.en[name];
  if (!forms) return String(n);
  let k;
  if (ru()) {
    const x = n % 10;
    const y = n % 100;
    k = x === 1 && y !== 11 ? 'one' : x >= 2 && x <= 4 && (y < 12 || y > 14) ? 'few' : 'many';
  } else k = n === 1 ? 'one' : 'other';
  return format(forms[k] || forms.other || Object.values(forms)[0], [n]);
}

/** Web-only texts. */
const T = {
  ru: {
    library: 'Библиотека', catalog: 'Каталог', profile: 'Профиль', achievements: 'Достижения', settings: 'Настройки',
    login_title: 'Вход в Svaga Archive', login_sub: 'Тот же аккаунт, что в приложении: библиотека, оценки и достижения синхронизируются.',
    with_phone: 'С телефона', with_email: 'E-mail', sign_up: 'Регистрация',
    phone_steps: '1. Открой Svaga Archive на Android.\n2. Настройки → «Войти на компьютере».\n3. Введи этот код.',
    phone_waiting: 'Ждём подтверждения…', phone_expired: 'Код устарел.', new_code: 'Новый код',
    phone_hint: 'Подходит для любого аккаунта — и с паролем, и с входом через Google, VK или Яндекс.',
    email: 'E-mail', password: 'Пароль', nick: 'Ник (необязательно)', sign_in: 'Войти', create: 'Создать аккаунт',
    err_network: 'Нет связи с сервером. Проверь интернет.', err_login: 'Неверный e-mail или пароль.', err_taken: 'Этот e-mail уже занят.',
    err_password: 'Пароль — минимум 8 символов.', err_banned: 'Аккаунт заблокирован.', err_generic: 'Что-то пошло не так (%1$s).',
    retry: 'Повторить', search: 'Поиск игр', all_platforms: 'Все платформы', nothing: 'Ничего не найдено', loading_more: 'Загружаем ещё…',
    all: 'Все', fav: 'Избранное', lib_empty: 'Здесь пока пусто. Найди игру в каталоге и добавь её.', lib_search: 'Поиск в библиотеке',
    sort_recent: 'Недавние', sort_name: 'По названию', sort_rating: 'По оценке', sort_year: 'По году',
    synced: 'Синхронизировано в %1$s', back: 'Назад', my_rating: 'Моя оценка', favorite: 'Избранное',
    hours: 'Часы', save: 'Сохранить', note: 'Заметка', saved: 'Сохранено', remove: 'Убрать из библиотеки',
    about: 'Об игре', screens: 'Скриншоты', similar: 'Похожие игры', platforms: 'Платформы', genres: 'Жанры', released: 'Дата выхода',
    level: 'Уровень %1$d', sp_next: '%1$d SP до следующего уровня', games_total: 'Игр в библиотеке', games_done: 'Пройдено',
    hours_total: 'Часов', ach_got: 'Достижений', ach_done: 'Полученные', ach_progress: 'В процессе', tier: 'ступень %1$d из %2$d',
    rarity: 'есть у %1$s%% игроков', language: 'Язык', account: 'Аккаунт', logout: 'Выйти', version: 'Версия %1$s',
    install: 'Установить на iPhone', install_hint: 'В Safari нажми «Поделиться» (квадрат со стрелкой) → «На экран «Домой»». Svaga Archive откроется как приложение — без адресной строки, с иконкой на рабочем столе.',
    android: 'Svaga Archive для Android', windows: 'Svaga Archive для Windows',
    sync_hint: 'Данные хранятся на сервере Svaga: всё, что меняешь здесь, сразу видно в приложении на телефоне и на ПК.',
    change_photo: 'Сменить фото', remove_photo: 'Удалить фото',
  },
  en: {
    library: 'Library', catalog: 'Catalog', profile: 'Profile', achievements: 'Achievements', settings: 'Settings',
    login_title: 'Sign in to Svaga Archive', login_sub: 'The same account as in the app: library, ratings and achievements stay in sync.',
    with_phone: 'With phone', with_email: 'E-mail', sign_up: 'Sign up',
    phone_steps: '1. Open Svaga Archive on Android.\n2. Settings → “Sign in on a computer”.\n3. Enter this code.',
    phone_waiting: 'Waiting for confirmation…', phone_expired: 'The code has expired.', new_code: 'New code',
    phone_hint: 'Works for any account — with a password or with Google, VK or Yandex sign-in.',
    email: 'E-mail', password: 'Password', nick: 'Nickname (optional)', sign_in: 'Sign in', create: 'Create account',
    err_network: "Can't reach the server. Check your connection.", err_login: 'Wrong e-mail or password.', err_taken: 'This e-mail is already taken.',
    err_password: 'Password must be at least 8 characters.', err_banned: 'The account is blocked.', err_generic: 'Something went wrong (%1$s).',
    retry: 'Retry', search: 'Search games', all_platforms: 'All platforms', nothing: 'Nothing found', loading_more: 'Loading more…',
    all: 'All', fav: 'Favorites', lib_empty: 'Nothing here yet. Find a game in the catalog and add it.', lib_search: 'Search the library',
    sort_recent: 'Recent', sort_name: 'Name', sort_rating: 'Rating', sort_year: 'Year',
    synced: 'Synced at %1$s', back: 'Back', my_rating: 'My rating', favorite: 'Favorite',
    hours: 'Hours', save: 'Save', note: 'Note', saved: 'Saved', remove: 'Remove from library',
    about: 'About', screens: 'Screenshots', similar: 'Similar games', platforms: 'Platforms', genres: 'Genres', released: 'Release date',
    level: 'Level %1$d', sp_next: '%1$d SP to the next level', games_total: 'Games in library', games_done: 'Completed',
    hours_total: 'Hours', ach_got: 'Achievements', ach_done: 'Earned', ach_progress: 'In progress', tier: 'tier %1$d of %2$d',
    rarity: '%1$s%% of players have it', language: 'Language', account: 'Account', logout: 'Sign out', version: 'Version %1$s',
    install: 'Install on iPhone', install_hint: 'In Safari tap Share (the square with an arrow) → “Add to Home Screen”. Svaga Archive opens like an app — no address bar, with its own icon.',
    android: 'Svaga Archive for Android', windows: 'Svaga Archive for Windows',
    sync_hint: 'Your data lives on the Svaga server: whatever you change here shows up in the phone and PC apps right away.',
    change_photo: 'Change photo', remove_photo: 'Remove photo',
  },
};
export const t = (key, ...args) => {
  const raw = T[lang.code][key] ?? T.ru[key] ?? key;
  return args.length ? format(raw, args) : raw;
};

export const STATUSES = ['playing', 'backlog', 'completed', 'dropped', 'wont_play'];
export const statusName = (s) => a(`status_${s}`);
export const STATUS_COLOR = { playing: 'var(--cyan)', backlog: 'var(--blue)', completed: 'var(--green)', dropped: 'var(--red)', wont_play: 'var(--faint)' };

const ROMAN = ['I', 'II', 'III', 'IV', 'V', 'VI', 'VII', 'VIII', 'IX', 'X'];
export function levelName(l) {
  if (l <= 10) return a(`lvl_${Math.max(1, l)}`);
  if (l <= 100) return `${a(`rank_${Math.floor((l - 11) / 10) + 1}`)} ${ROMAN[(l - 11) % 10]}`;
  return a('rank_beyond', l - 100);
}

const NO_GOAL = new Set(['pioneer', 'founder', 'svaga_explorer', 'supporter', 'anniversary', 'full_house', 'perfectionist', 'ra_link', 'steam_link',
  'svaga_fan', 'hidden_gem', 'soulmate', 'time_capsule', 'old_soul', 'console_wars', 'blackout', 'dressed_up', 'triple_threat', 'same_day',
  'region_hunter', 'full_list', 'polyglot', 'chatterbox']);
export function achTitle(x) {
  if (x.title) return x.title;
  if (has(`ach2_${x.code}_t`)) return a(`ach2_${x.code}_t`);
  if (has(`ach_cat_${x.code}`)) return a(`ach_cat_${x.code}`);
  return x.code;
}
export function achDesc(x) {
  if (x.description) return format(x.description, [x.goal]);
  const k = `ach2_${x.code}_d`;
  if (!has(k)) return '';
  return NO_GOAL.has(x.code) ? a(k) : a(k, x.goal);
}
export const achLook = (x) => LOOKS[x.code] || LOOKS[x.category] || [x.emoji || '🏆', '#3EE0FF', '#B98BFF'];

export function errorText(e) {
  switch (e?.code) {
    case 'network': return t('err_network');
    case 'invalid_credentials': return t('err_login');
    case 'email_taken': return t('err_taken');
    case 'invalid_password': return t('err_password');
    case 'banned': return t('err_banned');
    default: return t('err_generic', e?.code || e?.message || '?');
  }
}

// ---------- the app state (one store, components re-render on change) ----------
const subs = new Set();
export const store = {
  signedIn: Boolean(session.get().access),
  profile: null,
  library: new Map(),
  games: new Map(),
  playtime: new Map(),
  libraryLoaded: false,
  syncing: false,
  syncedAt: null,
  syncError: null,
  toast: null,
};
export function update(patch) {
  Object.assign(store, patch);
  subs.forEach((f) => f());
}
export function useStore() {
  const [, set] = useState(0);
  useEffect(() => {
    const f = () => set((n) => n + 1);
    subs.add(f);
    return () => subs.delete(f);
  }, []);
  return store;
}
export function toast(text) {
  update({ toast: text });
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => update({ toast: null }), 3500);
}
export function setLang(code) {
  lang.code = code;
  localStorage.setItem('svaga.lang', code);
  document.documentElement.lang = code;
  update({});
}

export function remember(list) { list.forEach((g) => store.games.set(g.id, g)); }

setSignedOutHandler(() => update({ signedIn: false, profile: null, library: new Map(), libraryLoaded: false }));

let syncing = null;
export function sync() {
  if (!store.signedIn) return Promise.resolve();
  if (syncing) return syncing;
  update({ syncing: true });
  syncing = (async () => {
    try {
      const items = await api.library();
      const lib = new Map(items.map((i) => [i.gameId, i]));
      const missing = [...lib.keys()].filter((id) => !store.games.has(id));
      if (missing.length) remember(await api.gamesByIds(missing));
      const pt = await api.playtime().catch(() => null);
      if (pt) store.playtime = new Map(pt.map((x) => [x.gameId, x.seconds]));
      const now = new Date();
      update({ library: lib, libraryLoaded: true, syncError: null, syncedAt: `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}` });
    } catch (e) {
      update({ syncError: errorText(e) });
    } finally {
      syncing = null;
      update({ syncing: false });
    }
  })();
  return syncing;
}
export async function refreshAll() {
  api.me().then((p) => update({ profile: p })).catch(() => {});
  return sync();
}

/** Changes a library entry on the server and here. */
export async function setEntry(id, fields) {
  try {
    const r = await api.updateLibrary(id, fields);
    const lib = new Map(store.library);
    if (!r.status && r.rating == null && !r.note && !r.favorite) lib.delete(id);
    else lib.set(id, { ...(lib.get(id) || {}), ...r, gameId: id, updatedAt: new Date().toISOString() });
    update({ library: lib });
    return true;
  } catch (e) {
    toast(errorText(e));
    return false;
  }
}

// ---------- routing: #/library, #/catalog, #/game/123 ... ----------
export function useRoute() {
  const [h, setH] = useState(location.hash || '#/library');
  useEffect(() => {
    const f = () => { setH(location.hash || '#/library'); window.scrollTo(0, 0); };
    addEventListener('hashchange', f);
    return () => removeEventListener('hashchange', f);
  }, []);
  const parts = h.replace(/^#\/?/, '').split('/');
  return { name: parts[0] || 'library', arg: parts[1] };
}
export const go = (path) => { location.hash = path; };
export const back = () => (history.length > 1 ? history.back() : go('#/library'));
