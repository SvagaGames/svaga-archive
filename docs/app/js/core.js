import { useEffect, useState } from './preact.js';
import { STR, PLURALS, LOOKS } from './strings.js';
import { api, session, SESSION_KEY, setSignedOutHandler } from './api.js';
import { offlineRepository, applyLibraryMutations, withAccountSync, offlineChangeKey, announceOfflineChange } from './offline.js';

// ---------- language ----------
export const lang = { code: localStorage.getItem('svaga.lang') || ((navigator.language || 'ru').startsWith('ru') ? 'ru' : 'en') };
export const ru = () => lang.code === 'ru';

function format(raw, args) {
  let i = 0;
  return raw.replace(/%(?:(\d+)\$)?(0?)(\d*)([sd%])/g, (m, n, zero, width, k) => {
    if (k === '%') return '%';
    const v = n ? args[Number(n) - 1] : args[i++];
    if (v === undefined) return '';
    const str = String(v);
    return width ? str.padStart(Number(width), zero ? '0' : ' ') : str;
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
    library: 'Библиотека', catalog: 'Каталог игр', profile: 'Профиль', achievements: 'Достижения', settings: 'Настройки',
    login_title: 'Вход в Svaga Archive', login_sub: 'Свой аккаунт Svaga ID: почта и пароль, Google, VK или Telegram. Телефон не нужен; если Archive есть и на Android, аккаунт тот же.',
    forgot: 'Забыли пароль?', forgot_hint: 'Пришлём на почту код для нового пароля.', forgot_send: 'Прислать код', forgot_sent: 'Если такой аккаунт есть, код уже в письме. Он действует 15 минут.', forgot_new: 'Новый пароль (от 8 символов)', forgot_save: 'Сохранить и войти',
    with_phone: 'С телефона', with_email: 'E-mail', sign_up: 'Регистрация',
    phone_steps: '1. Открой Svaga Archive на Android.\n2. Настройки → «Войти на компьютере».\n3. Введи этот код.',
    phone_waiting: 'Ждём подтверждения…', phone_expired: 'Код устарел.', new_code: 'Новый код',
    phone_hint: 'Подходит для любого аккаунта — и с паролем, и с входом через Google, VK или Telegram.',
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
    season: 'Сезон', bingo: 'Бинго', events: 'События', friends: 'Друзья', more: 'Ещё',
    bonus_next: '+%1$d SP через %2$d очков', bonus_got: 'бонусов получено: %1$d',
    per_day: 'В этом сезоне за день засчитываются: пройденные игры — до %1$d, оценки — до %2$d, достижения — до %3$d, отзывы — до %4$d.',
    feed: 'Лента', requests: 'Заявки', find: 'Найти игроков', nick_search: 'Ник игрока', type2: 'Введи хотя бы 2 буквы ника',
    add: 'Добавить', accept: 'Принять', decline: 'Отклонить', cancel_req: 'Отменить заявку', unfriend: 'Удалить из друзей',
    incoming: 'Входящие', outgoing: 'Исходящие', no_requests: 'Заявок нет', lib_closed: 'Игрок скрыл свою библиотеку',
    diary: 'Дневник прохождений', holiday: 'Новогодний календарь',
    ny_sub: '20 декабря — 8 января: окошко с подарком каждый день. Пропущенные можно открыть позже.', ny_opened: 'Открыто: %1$d из 20', ny_coll: 'Новогодняя коллекция', ny_coll_hint: 'Можно получить только в праздники (20.12–14.01). Полученное остаётся навсегда.', ny_gift: '+%1$d SP к профилю', ny_decor: 'Новогоднее оформление', ny_snow: 'Снег', ny_open_cos: 'Открыть оформление',
    games_n: 'игр: %1$d · пройдено: %2$d', ach_n: 'Достижений: %1$d', show_more: 'Показать ещё',
    all_players: 'Все игроки', sort_new: 'Новые', sort_random: 'Вперемешку', sort_name: 'По имени', players_n: 'Игроков: %1$d',
    mutual_n: 'общих друзей: %1$d', friends_n: 'Друзей: %1$d', friends_of: 'Друзья: %1$s', seen_today: 'заходил(а) сегодня',
    seen_week: 'заходил(а) на этой неделе', seen_month: 'заходил(а) в этом месяце', seen_long: 'давно не заходил(а)',
    read_all: 'Прочитать все', clear_read: 'Очистить прочитанные', find_chat: 'Найти переписку', msg_many: '%1$s: новых сообщений — %2$d · %3$s',
    by_release: 'По выходу', by_story: 'По сюжету', story_note: 'Порядок событий внутри игрового мира. Игр серии вне этой хронологии: %1$d.',
    reports: 'Отчёты', reports_hint: 'Сервер, бинго, каталог, хронология', refresh: 'Обновить', done_btn: 'Готово',
    ev_now: 'Идут сейчас', ev_soon: 'Скоро', ev_past: 'Прошедшие', ev_none: 'Сейчас нет событий', ev_left: 'ещё %1$d дн.', ev_from: 'с %1$s',
    ev_ended: 'завершилось %1$s', ev_tba: 'дата уточняется', ev_tasks: 'Задания', ev_tasks_n: 'заданий %1$d/%2$d', ev_rewards: 'Награды',
    ev_players: 'Наград получили: %1$d', ev_hint: 'Засчитываются игры, пройденные, добавленные и оценённые во время события.',
    goal_of: '%1$d из %2$d игр пройдено всем сообществом', goal_reached: 'Цель достигнута! Награду получают все, кто внёс вклад.',
    goal_people: 'Участников: %1$d · твой вклад: %2$d', pred_lock: 'Приём прогнозов до %1$s (МСК)', pred_locked: 'Прогнозы закрыты',
    pred_stats: 'Мои прогнозы: %1$d/%2$d · очков: %3$d · угадано: %4$d', pts: '%1$d очк.', platform_games: 'Игры этой платформы',
    quiz: 'Викторина', wheel: 'Колесо', year: 'Мой год', collection: 'Моя коллекция', lists: 'Подборки', comments: 'Комментарии',
    notifications: 'Уведомления', cancel: 'Отмена', create_btn: 'Создать', remove_short: 'Убрать', delete: 'Удалить',
    copy_platform: 'Платформа', copy_region: 'Регион', currency: 'Валюта',
    win_host_hint: 'Режим создателя: нажми на номинанта, чтобы отметить победителя. Нажми ещё раз на победителя, чтобы снять отметку. Очки и награды игрокам начисляются сразу.',
    win_set_ask: 'Отметить «%1$s» победителем в номинации «%2$s»?', win_clear_ask: 'Снять победу с «%1$s»?',
    sign_with: 'Войти через %1$s', quick_title: 'Быстрый вход', quick_hint: 'Откроется окно входа. Когда войдёшь там, вернись сюда — вход завершится сам.',
    quick_wait: 'Ждём входа… Код: %1$s', or_other: 'Другие способы', svaga_id: 'Svaga ID — способы входа',
    svaga_id_hint: 'Привяжи Google, VK или Telegram, чтобы входить в один клик на всех устройствах.',
    link: 'Привязать', unlink: 'Отвязать', linked_ok: 'Привязано', not_linked: 'Не привязан',
    link_wait: 'Заверши привязку в открывшемся окне и вернись сюда.', email_pass: 'E-mail и пароль', has_pass: 'Задан', no_pass: 'Не задан',
    day_stats: 'Статистика по дням', my_events: 'Мои события', ev_empty: 'Здесь появятся твои действия: игры, друзья, комментарии и лайки.',
    tg_hello: 'Привет, %1$s!', tg_unlinked: 'Этот Telegram ещё не связан с аккаунтом Svaga Archive.',
    tg_logged_out: 'Вы вышли из профиля', tg_sign_in: 'Войти через Telegram',
    max_logged_out: 'Вы вышли из профиля', max_sign_in: 'Войти через MAX',
    max_unlinked: 'Этот MAX ещё не связан с аккаунтом Svaga Archive.',
    max_register: 'Зарегистрироваться через MAX', max_register_hint: 'Создаст новый профиль, который будет связан с этим MAX-аккаунтом.',
    max_have: 'Уже есть аккаунт?',
    max_only_inside: 'Привязать MAX можно в мини-приложении MAX.',
    tg_new: 'Создать аккаунт через Telegram', tg_new_hint: 'Новый профиль с твоим именем из Telegram. Позже его можно открыть на Android, ПК и в браузере.',
    tg_have: 'Уже есть аккаунт', tg_have_hint: 'Войди один раз — дальше Telegram будет входить в него сам.',
    tg_tab: 'Telegram', tg_steps: '1. Нажми «Открыть Telegram».\n2. В чате с ботом Svaga Archive нажми «Старт» и «Подтвердить».',
    tg_open: 'Открыть Telegram', tg_taken: 'Этот Telegram уже привязан к другому аккаунту Svaga Archive.',
    tg_title: 'Telegram', tg_linked: 'Привязан: %1$s', tg_not_linked: 'Не привязан', tg_notify: 'Уведомления в Telegram',
    tg_notify_hint: 'Бот пришлёт сообщение о новых друзьях, сообщениях, достижениях и событиях. Кнопка под ним откроет нужный экран.',
    tg_write_denied: 'Telegram не разрешил боту писать тебе. Открой чат с ботом и нажми «Старт».',
    tg_link_here: 'Привязать этот Telegram', tg_only_inside: 'Привязать Telegram можно в мини-приложении: открой бота Svaga Archive в Telegram и войди в этот аккаунт.',
    approve_title: 'Войти на другом устройстве', approve_hint: 'Введи код, который показывает Svaga Archive на компьютере или в браузере.',
    approve_btn: 'Подтвердить', approve_ok: 'Вход на устройстве «%1$s» подтверждён', approve_bad: 'Код не найден или устарел',
    approve_ask: 'Подтвердить вход в Svaga Archive на другом устройстве (код %1$s)? Подтверждай, только если вход начал ты сам.',
    messages: 'Сообщения', news: 'Журнал', flair: 'Оформление', integrations: 'Steam и RA', creator: 'Панель создателя', moderation: 'Модерация',
    share: 'Поделиться', list_share_text: '«%1$s» — подборка игр в Svaga Archive:', link_copied: 'Ссылка скопирована',
    ec_title: 'Подтвердите почту', ec_text: 'Мы отправили код на %s. Введите его, чтобы подтвердить, что почта ваша.', ec_code: 'Код из письма', ec_ok: 'Подтвердить',
    ec_again: 'Отправить код ещё раз', ec_sent: 'Новый код отправлен', ec_done: 'Почта подтверждена', ec_spam: 'Письма нет? Проверьте папку «Спам».', ec_wait: 'Новый код можно запросить через минуту',
    fb_title: 'Ошибка или идея', fb_hint: 'Нашли ошибку или есть идея? Напишите — создатель читает каждое сообщение.', fb_bug: 'Ошибка', fb_idea: 'Идея', fb_other: 'Другое',
    fb_text: 'Что случилось или что хотите предложить', fb_log: 'Приложить журнал ошибок приложения', fb_send: 'Отправить', fb_sent: 'Спасибо! Сообщение отправлено.',
    fb_tab: 'Отзывы', fb_empty: 'Новых отзывов нет', fb_new: 'Новые', fb_planned: 'В планах', fb_done: 'Сделано', fb_rejected: 'Отклонено', fb_show_log: 'Журнал', fb_guest: 'без входа',
    ps_title: 'Какие разделы открывают (30 дней)', ps_hint: 'Сколько раз раздел открыли хотя бы раз за запуск приложения. Без привязки к игрокам.', ps_empty: 'Данных пока нет.',
    pl_title: 'Svaga Life', pl_heroes: 'Героев в Svaga ID', pl_week: 'играли за 7 дней', pl_median: 'Средний уровень (медиана)', pl_max: 'макс.', pl_streak: 'Средняя серия дней',
    pl_streak7: 'Серия 7+ дней', pl_deeds: 'Дел у героя в среднем', pl_bosses: 'Боссов на героя', pl_chapters: 'Глав сюжета на героя', pl_levels: 'Уровни героев', pl_classes: 'Классы',
    pl_nocl: 'без класса', cl_warrior: 'Воин', cl_sage: 'Мудрец', cl_master: 'Мастер', cl_bard: 'Бард', cl_wanderer: 'Странник', cl_keeper: 'Хранитель',
    pulse: 'Пульс', pulse_today: 'Сегодня', pulse_week: 'За 7 дней', pulse_month: 'За 30 дней', pulse_players: 'Игроков всего', pulse_new: 'новых за неделю',
    pulse_daily: 'Игроков по дням', pulse_apps: 'Где играют (30 дней)', pulse_cohorts: 'Возвращаются ли новички', pulse_cohort_week: 'Неделя регистрации',
    pulse_w1: 'В первую неделю', pulse_d7: 'Через 7 дней', pulse_d30: 'Через 30 дней', pulse_wait: 'рано', pulse_since: 'Считается с %s. Только общие числа, без имён и содержимого.',
    pulse_empty: 'Данных пока нет: дни начнут считаться после обновления сервера.', app_android: 'Android', app_windows: 'Windows', app_web: 'Браузер', app_telegram: 'Telegram', app_life: 'Svaga Life', app_other: 'Прочее',
    write: 'Написать', cr_dups: 'Игры от игроков', cr_dups_empty: 'Новых игр от игроков нет', cr_hidden: 'Скрытые игры', cr_hidden_empty: 'Скрытых игр нет',
    cr_users: 'Игроки', cr_keep: 'Оставить', cr_merge: 'Объединить', cr_restore: 'Вернуть', cr_in_libs: 'В библиотеках: %1$d',
    cr_delete_game: 'Удалить игру из приложения', cr_delete_q: 'Игра пропадёт из каталога и библиотек. Вернуть можно в «Скрытых играх».', cr_deleted: 'Игра удалена',
    just_now: 'только что', min_ago: '%1$d мин назад', h_ago: '%1$d ч назад', d_ago: '%1$d дн. назад', rare: 'Редкое',
  },
  en: {
    library: 'Library', catalog: 'Game catalog', profile: 'Profile', achievements: 'Achievements', settings: 'Settings',
    login_title: 'Sign in to Svaga Archive', login_sub: 'Your own Svaga ID: e-mail and password, Google, VK or Telegram. No phone needed; with Archive on Android too, it is the same account.',
    forgot: 'Forgot password?', forgot_hint: 'We will send a code for a new password to your e-mail.', forgot_send: 'Send the code', forgot_sent: 'If the account exists, the code is in the letter. It works for 15 minutes.', forgot_new: 'New password (8+ characters)', forgot_save: 'Save and sign in',
    with_phone: 'With phone', with_email: 'E-mail', sign_up: 'Sign up',
    phone_steps: '1. Open Svaga Archive on Android.\n2. Settings → “Sign in on a computer”.\n3. Enter this code.',
    phone_waiting: 'Waiting for confirmation…', phone_expired: 'The code has expired.', new_code: 'New code',
    phone_hint: 'Works for any account — with a password or with Google, VK or Telegram sign-in.',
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
    diary: 'Completion diary', holiday: 'New Year calendar',
    ny_sub: '20 December — 8 January: a door with a gift every day. Missed doors can be opened later.', ny_opened: 'Opened: %1$d of 20', ny_coll: 'New Year collection', ny_coll_hint: 'Only during the holidays (20 Dec – 14 Jan). What you earn stays forever.', ny_gift: '+%1$d SP to your profile', ny_decor: 'New Year look', ny_snow: 'Snow', ny_open_cos: 'Open the flair',
    season: 'Season', bingo: 'Bingo', events: 'Events', friends: 'Friends', more: 'More',
    bonus_next: '+%1$d SP in %2$d points', bonus_got: 'bonuses earned: %1$d',
    per_day: 'This season counts per day: up to %1$d completed games, %2$d ratings, %3$d achievements, %4$d reviews.',
    feed: 'Feed', requests: 'Requests', find: 'Find players', nick_search: 'Player nickname', type2: 'Type at least 2 letters',
    add: 'Add', accept: 'Accept', decline: 'Decline', cancel_req: 'Cancel request', unfriend: 'Remove friend',
    incoming: 'Incoming', outgoing: 'Outgoing', no_requests: 'No requests', lib_closed: 'This player hides their library',
    games_n: 'games: %1$d · completed: %2$d', ach_n: 'Achievements: %1$d', show_more: 'Show more',
    all_players: 'All players', sort_new: 'Newest', sort_random: 'Shuffled', sort_name: 'By name', players_n: 'Players: %1$d',
    mutual_n: 'mutual friends: %1$d', friends_n: 'Friends: %1$d', friends_of: 'Friends of %1$s', seen_today: 'active today',
    seen_week: 'active this week', seen_month: 'active this month', seen_long: 'not active for a while',
    read_all: 'Read all', clear_read: 'Clear read', find_chat: 'Find a conversation', msg_many: '%1$s: %2$d new messages · %3$s',
    by_release: 'By release', by_story: 'By story', story_note: 'The order of events inside the game world. Games of the series outside it: %1$d.',
    reports: 'Reports', reports_hint: 'Server, bingo, catalog, chronology', refresh: 'Refresh', done_btn: 'Done',
    ev_now: 'On now', ev_soon: 'Coming soon', ev_past: 'Finished', ev_none: 'No events right now', ev_left: '%1$d d left', ev_from: 'from %1$s',
    ev_ended: 'ended %1$s', ev_tba: 'date TBA', ev_tasks: 'Tasks', ev_tasks_n: 'tasks %1$d/%2$d', ev_rewards: 'Rewards',
    ev_players: 'Rewards earned by: %1$d', ev_hint: 'Games completed, added and rated during the event count.',
    goal_of: '%1$d of %2$d games completed by the community', goal_reached: 'Goal reached! Everyone who contributed gets the reward.',
    goal_people: 'Players: %1$d · your contribution: %2$d', pred_lock: 'Predictions close at %1$s (Moscow)', pred_locked: 'Predictions are closed',
    pred_stats: 'My picks: %1$d/%2$d · points: %3$d · guessed: %4$d', pts: '%1$d pts', platform_games: 'Games for this platform',
    quiz: 'Quiz', wheel: 'Wheel', year: 'My year', collection: 'My collection', lists: 'Lists', comments: 'Comments',
    notifications: 'Notifications', cancel: 'Cancel', create_btn: 'Create', remove_short: 'Remove', delete: 'Delete',
    copy_platform: 'Platform', copy_region: 'Region', currency: 'Currency',
    win_host_hint: 'Creator mode: tap a nominee to mark the winner. Tap the winner again to clear it. Points and rewards go to players right away.',
    win_set_ask: 'Mark “%1$s” as the winner of “%2$s”?', win_clear_ask: 'Clear the win from “%1$s”?',
    sign_with: 'Sign in with %1$s', quick_title: 'Quick sign-in', quick_hint: 'A sign-in window opens. When you are done there, come back — it finishes by itself.',
    quick_wait: 'Waiting for sign-in… Code: %1$s', or_other: 'Other ways', svaga_id: 'Svaga ID — sign-in methods',
    svaga_id_hint: 'Link Google, VK or Telegram to sign in with one tap on every device.',
    link: 'Link', unlink: 'Unlink', linked_ok: 'Linked', not_linked: 'Not linked',
    link_wait: 'Finish linking in the window that opened and come back here.', email_pass: 'E-mail and password', has_pass: 'Set', no_pass: 'Not set',
    day_stats: 'Daily statistics', my_events: 'My events', ev_empty: 'Your actions will show here: games, friends, comments and likes.',
    tg_hello: 'Hi, %1$s!', tg_unlinked: 'This Telegram account is not linked to Svaga Archive yet.',
    tg_logged_out: 'You have signed out', tg_sign_in: 'Sign in with Telegram',
    max_logged_out: 'You have signed out', max_sign_in: 'Sign in with MAX',
    max_unlinked: 'This MAX account is not linked to Svaga Archive yet.',
    max_register: 'Register with MAX', max_register_hint: 'Creates a new profile linked to this MAX account.',
    max_have: 'Already have an account?',
    max_only_inside: 'MAX can be linked inside the MAX Mini App.',
    tg_new: 'Create an account with Telegram', tg_new_hint: 'A new profile with your Telegram name. Later you can open it on Android, PC and the web.',
    tg_have: 'I already have an account', tg_have_hint: 'Sign in once — after that Telegram signs you in by itself.',
    tg_tab: 'Telegram', tg_steps: '1. Tap “Open Telegram”.\n2. In the Svaga Archive bot chat tap “Start” and “Confirm”.',
    tg_open: 'Open Telegram', tg_taken: 'This Telegram account is already linked to another Svaga Archive account.',
    tg_title: 'Telegram', tg_linked: 'Linked: %1$s', tg_not_linked: 'Not linked', tg_notify: 'Notifications in Telegram',
    tg_notify_hint: 'The bot will message you about new friends, messages, achievements and events. The button under it opens the right screen.',
    tg_write_denied: 'Telegram did not let the bot write to you. Open the bot chat and tap “Start”.',
    tg_link_here: 'Link this Telegram', tg_only_inside: 'Telegram is linked in the Mini App: open the Svaga Archive bot in Telegram and sign in to this account.',
    approve_title: 'Sign in on another device', approve_hint: 'Enter the code Svaga Archive shows on the computer or in the browser.',
    approve_btn: 'Confirm', approve_ok: 'Signed in on “%1$s”', approve_bad: 'The code is wrong or expired',
    approve_ask: 'Confirm signing in to Svaga Archive on another device (code %1$s)? Confirm only if you started it yourself.',
    messages: 'Messages', news: 'Journal', flair: 'Profile look', integrations: 'Steam and RA', creator: 'Creator panel', moderation: 'Moderation',
    share: 'Share', list_share_text: '“%1$s” — a game list in Svaga Archive:', link_copied: 'Link copied',
    ec_title: 'Confirm your e-mail', ec_text: 'We sent a code to %s. Enter it to confirm the address is yours.', ec_code: 'Code from the letter', ec_ok: 'Confirm',
    ec_again: 'Send the code again', ec_sent: 'A new code is sent', ec_done: 'E-mail confirmed', ec_spam: 'No letter? Check the Spam folder.', ec_wait: 'You can ask for a new code in a minute',
    fb_title: 'Bug or idea', fb_hint: 'Found a bug or have an idea? Write it here — the creator reads every message.', fb_bug: 'Bug', fb_idea: 'Idea', fb_other: 'Other',
    fb_text: 'What happened or what you suggest', fb_log: 'Attach the app error log', fb_send: 'Send', fb_sent: 'Thank you! The message is sent.',
    fb_tab: 'Feedback', fb_empty: 'No new feedback', fb_new: 'New', fb_planned: 'Planned', fb_done: 'Done', fb_rejected: 'Rejected', fb_show_log: 'Log', fb_guest: 'not signed in',
    ps_title: 'Which sections are opened (30 days)', ps_hint: 'How many app runs opened the section at least once. Not linked to players.', ps_empty: 'No data yet.',
    pl_title: 'Svaga Life', pl_heroes: 'Heroes in Svaga ID', pl_week: 'played in 7 days', pl_median: 'Typical level (median)', pl_max: 'max', pl_streak: 'Average day streak',
    pl_streak7: 'Streak of 7+ days', pl_deeds: 'Deeds per hero', pl_bosses: 'Bosses per hero', pl_chapters: 'Story chapters per hero', pl_levels: 'Hero levels', pl_classes: 'Classes',
    pl_nocl: 'no class', cl_warrior: 'Warrior', cl_sage: 'Sage', cl_master: 'Master', cl_bard: 'Bard', cl_wanderer: 'Wanderer', cl_keeper: 'Keeper',
    pulse: 'Pulse', pulse_today: 'Today', pulse_week: 'Last 7 days', pulse_month: 'Last 30 days', pulse_players: 'Players in total', pulse_new: 'new this week',
    pulse_daily: 'Players by day', pulse_apps: 'Where they play (30 days)', pulse_cohorts: 'Do newcomers come back', pulse_cohort_week: 'Sign-up week',
    pulse_w1: 'In the first week', pulse_d7: 'After 7 days', pulse_d30: 'After 30 days', pulse_wait: 'too early', pulse_since: 'Counted since %s. Totals only, no names or content.',
    pulse_empty: 'No data yet: days are counted after the server update.', app_android: 'Android', app_windows: 'Windows', app_web: 'Browser', app_telegram: 'Telegram', app_life: 'Svaga Life', app_other: 'Other',
    write: 'Message', cr_dups: 'Player-added games', cr_dups_empty: 'No new player-added games', cr_hidden: 'Hidden games', cr_hidden_empty: 'No hidden games',
    cr_users: 'Players', cr_keep: 'Keep', cr_merge: 'Merge', cr_restore: 'Restore', cr_in_libs: 'In libraries: %1$d',
    cr_delete_game: 'Remove the game from the app', cr_delete_q: 'The game disappears from the catalog and libraries. It can be restored in “Hidden games”.', cr_deleted: 'Game removed',
    just_now: 'just now', min_ago: '%1$d min ago', h_ago: '%1$d h ago', d_ago: '%1$d d ago', rare: 'Rare',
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
    case 'invalid_response': return ru() ? 'Некорректный ответ сервера. Попробуй позже.' : 'Invalid server response. Try again later.';
    case 'library_conflict': return ru() ? 'Конфликт изменений библиотеки. Выбери версию.' : 'Library changes conflict. Choose a version.';
    case 'conditional_writes_unavailable': return ru() ? 'Сервер не подтвердил поддержку защищённой синхронизации. Изменения сохранены.' : 'Protected sync is unavailable. Your changes are saved.';
    case 'session_changed': return ru() ? 'Учётная запись изменилась.' : 'The account has changed.';
    case 'invalid_credentials': return t('err_login');
    case 'email_taken': return t('err_taken');
    case 'invalid_password': return t('err_password');
    case 'banned': return t('err_banned');
    case 'taken': return t('tg_taken');
    case 'write_denied': return t('tg_write_denied');
    case 'invalid_code': return t('approve_bad');
    case 'steam_not_configured': return a('err_steam_off');
    case 'last_method': return a('err_last_method');
    case 'too_soon': return t('ec_wait');
    default: return t('err_generic', e?.code || e?.message || '?');
  }
}

// ---------- the app state (one store, components re-render on change) ----------
const subs = new Set();
export const store = {
  signedIn: Boolean(session.get().access),
  sessionEpoch: session.revision(),
  profile: null,
  library: new Map(),
  libraryRevisions: null,
  games: new Map(),
  playtime: new Map(),
  libraryLoaded: false,
  syncing: false,
  syncedAt: null,
  syncError: null,
  toast: null,
  unread: 0,
  unreadMessages: 0,
  pendingSync: 0,
  libraryConflict: null,
};
export const isCreator = () => store.profile?.role === 'creator';
export const isStaff = () => ['creator', 'moderator'].includes(store.profile?.role);
export function update(patch) {
  if (patch.signedIn === false || (patch.signedIn === true && store.sessionEpoch !== session.revision())) {
    // Keep durable per-account records, but never display the previous account's
    // private library, hours or counters while another account is signing in.
    Object.assign(store, {
      profile: null, library: new Map(), libraryRevisions: null, games: new Map(), playtime: new Map(),
      libraryLoaded: false, pendingSync: 0, syncing: false, syncedAt: null,
      syncError: null, libraryConflict: null, unread: 0, unreadMessages: 0, toast: null,
    });
  }
  Object.assign(store, patch);
  if (patch.signedIn !== undefined) store.sessionEpoch = session.revision();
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

export function remember(list) {
  list.forEach((g) => store.games.set(g.id, g));
  const userId = currentUserId();
  if (userId && store.signedIn && store.libraryLoaded)
    offlineRepository.rememberGames(userId, list).catch(() => {});
}
function currentUserId() {
  if (store.sessionEpoch !== session.revision()) return '';
  return session.get().userId || store.profile?.id || '';
}
function sessionGuard() {
  const { userId } = session.get();
  const revision = session.revision();
  return () => store.signedIn && !!session.get().access && store.sessionEpoch === revision
    && session.revision() === revision && session.get().userId === userId;
}
function applyPendingHours(playtime, pending) {
  const next = new Map(playtime);
  for (const m of pending) {
    if (m.kind !== 'hours') continue;
    if (m.hours > 0) next.set(m.gameId, Math.round(m.hours * 3600));
    else next.delete(m.gameId);
  }
  return next;
}
async function restoreOfflineSnapshot(userId, active, force = false) {
  if (!userId || (!force && store.libraryLoaded)) return;
  const cached = await offlineRepository.load(userId);
  if (!active() || (!force && store.libraryLoaded)) return;
  const pending = cached.pending || [];
  const snapshot = cached.snapshot;
  if (!snapshot && !pending.length) return;
  const games = new Map((snapshot?.games || []).map((g) => [g.id, g]));
  const base = new Map((snapshot?.library || []).map((i) => [i.gameId, i]));
  update({
    games: new Map([...store.games, ...games]),
    library: applyLibraryMutations(base, pending),
    libraryRevisions: Array.isArray(cached.revisions) ? new Map(cached.revisions) : null,
    playtime: applyPendingHours(new Map(snapshot?.playtime || []), pending),
    libraryLoaded: true,
    pendingSync: pending.length,
    libraryConflict: pending[0]?.id === store.libraryConflict?.mutation.id ? store.libraryConflict : null,
  });
}
function displayedRevision(id) {
  return store.libraryRevisions === null ? null : (store.libraryRevisions.get(id) || 'missing');
}

setSignedOutHandler(() => update({ signedIn: false }));

let syncing = null, resolvingConflict = false;
export function sync() {
  if (resolvingConflict || !store.signedIn || store.sessionEpoch !== session.revision()) return Promise.resolve();
  const userId = currentUserId();
  if (!userId) return refreshAll(); // legacy sessions may need /me to recover the id
  const signedIn = sessionGuard();
  const active = () => signedIn() && currentUserId() === userId;
  if (!active()) return Promise.resolve();
  if (syncing?.active()) return syncing.promise;
  const job = { active, promise: null };
  syncing = job;
  update({ syncing: true });
  job.promise = (async () => {
    try {
      await withAccountSync(userId, async () => {
      if (!active()) return;
      // Reload the shared checkpoint AFTER acquiring the cross-tab lock.
      // A waiting tab must not reuse a queue captured before another tab flushed it.
      await restoreOfflineSnapshot(userId, active, true).catch(() => {});
      if (!active()) return;
      const guard = (fn) => (...args) => {
        if (!active()) throw Object.assign(new Error('session_changed'), { code: 'session_changed', http: 0 });
        return fn(...args);
      };
      // Re-negotiate support before sending any conditional write, including
      // after an API rollback. Old servers must never silently ignore a guard.
      const initial = await offlineRepository.pending(userId);
      if (!active()) return;
      const capability = initial.some(m => m.baseRevision !== undefined)
        ? (await api.libraryState()).conditionalWrites : false;
      if (!active()) return;
      const result = await offlineRepository.flush(userId, {
        updateLibrary: guard(api.updateLibrary),
        removeFromLibrary: guard(api.removeFromLibrary),
        setHours: guard(api.setHours),
      }, capability);
      if (!active()) return;
      update({ pendingSync: result.pending.length });
      const state = await api.libraryState();
      if (!active()) return;
      // Never attach old revisions to a newly fetched, unversioned snapshot.
      // A rollback is a temporary sync failure for a previously protected account.
      if (!state.conditionalWrites && store.libraryRevisions !== null)
        throw Object.assign(new Error('conditional_writes_unavailable'), { code: 'conditional_writes_unavailable' });
      const revisions = state.conditionalWrites ? state.items.map(i => [i.gameId, i.revision]) : undefined;
      const base = new Map(state.items.map((i) => [i.gameId, i]));
      const queued = await offlineRepository.pending(userId);
      if (!active()) return;
      const missing = [...applyLibraryMutations(base, queued).keys()].filter((id) => !store.games.has(id));
      let cards = [];
      if (missing.length) {
        try { cards = await api.gamesByIds(missing); } catch { /* Cached cards remain available offline. */ }
      }
      if (!active()) return;
      let playtimeError = null;
      const pt = await api.playtime().catch((error) => { playtimeError = error; return null; });
      if (!active()) return;
      // Commit confirmed library and matching revisions atomically before publishing.
      // Edits during the await still carry the previous displayed revision.
      const games = new Map([...store.games, ...cards.map(g => [g.id, g])]);
      const baseHours = pt ? new Map(pt.map(x => [x.gameId, x.seconds])) : store.playtime;
      const beforeCommit = await offlineRepository.pending(userId);
      if (!active()) return;
      try {
        await offlineRepository.saveSnapshot(userId, {
          library: [...base.values()], games: [...games.values()],
          playtime: [...applyPendingHours(baseHours, beforeCommit)],
        }, revisions);
      } catch (e) {
        // On an unavailable local disk the online view can still be displayed.
        // Do not misrepresent a failed checkpoint as a successful sync.
        playtimeError ||= e;
      }
      if (!active()) return;
      const pending = await offlineRepository.pending(userId);
      if (!active()) return;
      const error = result.error || playtimeError;
      const failed = result.failedMutation;
      const conflict = state.conditionalWrites && result.error?.code === 'library_conflict'
        && failed?.baseRevision !== undefined && pending[0]?.id === failed.id
        ? { mutation: failed, server: base.get(failed.gameId) || null } : null;
      const lib = applyLibraryMutations(base, pending);
      const now = new Date();
      update({
        games: new Map([...store.games, ...games]),
        playtime: applyPendingHours(baseHours, pending),
        library: lib, libraryRevisions: revisions ? new Map(revisions) : null,
        libraryLoaded: true, syncError: error ? errorText(error) : null,
        syncedAt: error || pending.length ? store.syncedAt : now.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
        pendingSync: pending.length, libraryConflict: conflict,
      });
      });
    } catch (e) {
      if (!active()) return;
      update({ syncError: errorText(e), libraryConflict: null });
      const pending = await offlineRepository.pending(userId).catch(() => null);
      if (active() && pending) update({ pendingSync: pending.length });
    } finally {
      if (syncing === job) {
        syncing = null;
        if (active()) {
          update({ syncing: false });
          announceOfflineChange(userId);
        }
      }
    }
  })();
  return job.promise;
}

/** Resolve only the exact reviewed queue head; a changed server row conflicts again. */
export async function resolveLibraryConflict(choice, reviewedId) {
  const userId = currentUserId(), active = sessionGuard();
  const conflict = store.libraryConflict;
  if (!userId || !active() || syncing || resolvingConflict || !conflict || conflict.mutation.id !== reviewedId) return false;
  resolvingConflict = true;
  try {
    const ok = await withAccountSync(userId, () => active()
      ? offlineRepository.resolveConflict(userId, reviewedId, conflict.server, choice) : false);
    if (!active()) return false;
    if (!ok) { update({ libraryConflict: null }); return false; }
    await restoreOfflineSnapshot(userId, active, true);
    if (!active()) return false;
    update({ libraryConflict: null });
    announceOfflineChange(userId);
  } catch (e) {
    if (active()) toast(errorText(e));
    return false;
  } finally { resolvingConflict = false; }
  if (!active()) return false;
  await sync();
  return true;
}

/** Refresh the profile, library and notification counters after sign-in. */
export async function refreshAll() {
  if (!store.signedIn) return;
  const active = sessionGuard();
  if (!active()) return;
  // Start restoring the known account immediately. An unavailable /me endpoint
  // must never block the cached library on an offline cold start.
  const library = currentUserId() ? sync() : null;
  try {
    const profile = await api.me();
    if (active()) update({ profile });
  } catch (e) {
    if (active() && !library) update({ syncError: errorText(e) });
  }
  if (!active()) return;
  await Promise.all([
    library || (currentUserId() ? sync() : Promise.resolve()),
    api.notifCount()
      .then((o) => { if (active()) update({ unread: o.unread || 0, unreadMessages: o.messages || 0 }); })
      .catch(() => {}),
  ]);
}

// All durable edits use the same ordered replay path as reconnect.
async function syncQueuedEdit(userId, active) {
  // If an earlier replay already captured its queue, wait for that job before
  // requesting another pass. No independent PUT/DELETE may overtake it.
  const previous = syncing;
  if (previous?.active()) await previous.promise;
  if (!active() || currentUserId() !== userId) return false;
  await sync();
  if (!active() || currentUserId() !== userId) return false;
  const remaining = await offlineRepository.pending(userId).catch(() => null);
  if (!active()) return false;
  if (remaining?.length) {
    update({ pendingSync: remaining.length });
    toast(store.syncError || (ru() ? 'Сохранено на устройстве. Изменения ожидают синхронизации.' : 'Saved on this device. Changes are awaiting sync.'));
  }
  return true; // The edit is durable even when the server has not accepted it yet.
}

/** Persist the optimistic edit before sending it through the ordered queue. */
export async function setEntry(id, fields) {
  const userId = currentUserId();
  const active = sessionGuard();
  if (!active()) return false;
  try {
    if (userId) {
      await restoreOfflineSnapshot(userId, active).catch(() => {});
      if (!active()) return false;
      await offlineRepository.enqueue(userId, { kind: 'library', gameId: id, fields, at: Date.now() }, displayedRevision(id));
      const pending = await offlineRepository.pending(userId);
      if (!active()) return false;
      update({ library: applyLibraryMutations(store.library, pending), pendingSync: pending.length });
      return await syncQueuedEdit(userId, active);
    }
    // Legacy session without a known account id: do not store anonymous data.
    const result = await api.updateLibrary(id, fields);
    if (!active()) return false;
    const lib = new Map(store.library);
    if (!result.status && result.rating == null && !result.note && !result.favorite) lib.delete(id);
    else lib.set(id, { ...(lib.get(id) || {}), ...result, gameId: id, updatedAt: result.updatedAt || new Date().toISOString() });
    update({ library: lib });
    return true;
  } catch (e) {
    if (active()) toast(errorText(e));
    return false;
  }
}

export async function removeEntry(id) {
  const userId = currentUserId();
  const active = sessionGuard();
  if (!active()) return false;
  try {
    if (userId) {
      await restoreOfflineSnapshot(userId, active).catch(() => {});
      if (!active()) return false;
      await offlineRepository.enqueue(userId, { kind: 'remove', gameId: id, at: Date.now() }, displayedRevision(id));
      const pending = await offlineRepository.pending(userId);
      if (!active()) return false;
      update({ library: applyLibraryMutations(store.library, pending), pendingSync: pending.length });
      return await syncQueuedEdit(userId, active);
    }
    await api.removeFromLibrary(id);
    if (!active()) return false;
    const library = new Map(store.library);
    library.delete(id);
    update({ library });
    return true;
  } catch (e) {
    if (active()) toast(errorText(e));
    return false;
  }
}

export async function setHoursOffline(id, hours) {
  const userId = currentUserId();
  const active = sessionGuard();
  if (!userId || !active()) return false;
  try {
    await restoreOfflineSnapshot(userId, active).catch(() => {});
    if (!active()) return false;
    await offlineRepository.enqueue(userId, { kind: 'hours', gameId: id, hours, at: Date.now() });
    const pending = await offlineRepository.pending(userId);
    if (!active()) return false;
    update({ playtime: applyPendingHours(store.playtime, pending), pendingSync: pending.length });
    return await syncQueuedEdit(userId, active);
  } catch (e) {
    if (active()) toast(errorText(e));
    return false;
  }
}

// A sibling tab only announces a durable change. Receivers reread their own
// account's checkpoint; they do not start another network replay or echo events.
globalThis.addEventListener?.('storage', event => {
  if (event.key === SESSION_KEY || event.key === null) {
    // Ignore token rotation, but erase private UI state on a different login
    // (including a new login to the same account) or logout in another tab.
    if (store.sessionEpoch !== session.revision()) {
      update({ signedIn: false });
      if (session.get().access) {
        update({ signedIn: true });
        refreshAll().catch(() => {});
      }
    }
    return;
  }
  const userId = currentUserId(), active = sessionGuard();
  if (!userId || !active() || event.key !== offlineChangeKey(userId) || syncing || resolvingConflict) return;
  restoreOfflineSnapshot(userId, () => active() && !syncing && !resolvingConflict, true).catch(() => {});
});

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

// ---------- dates ----------
export function mskDate(iso, withTime = false) {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const o = { timeZone: 'Europe/Moscow', day: 'numeric', month: '2-digit', year: 'numeric' };
  if (withTime) Object.assign(o, { hour: '2-digit', minute: '2-digit' });
  return d.toLocaleString(ru() ? 'ru-RU' : 'en-GB', o);
}
export const daysLeft = (iso) => (iso ? Math.floor((new Date(iso) - Date.now()) / 86400000) : null);
export function ago(iso) {
  const ms = Date.now() - new Date(iso);
  if (Number.isNaN(ms)) return '';
  const m = Math.floor(ms / 60000);
  if (m < 1) return t('just_now');
  if (m < 60) return t('min_ago', m);
  if (m < 1440) return t('h_ago', Math.floor(m / 60));
  if (m < 43200) return t('d_ago', Math.floor(m / 1440));
  return mskDate(iso);
}
export function seasonLabel(key) {
  const y = Number(String(key).slice(0, 4));
  if (!y) return key;
  const part = String(key).split('-')[1];
  if (part === 'winter') return a('pass_winter', y, (y + 1) % 100);
  if (['spring', 'summer', 'autumn'].includes(part)) return a(`pass_${part}`, y);
  return key;
}
export function rewardName(r) {
  const nm = (k) => (has(k) ? a(k) : r.code);
  if (r.kind === 'frame') return a('season_reward_frame', nm(`frame_${r.code}`));
  if (r.kind === 'background' || r.kind === 'bg') return a('season_reward_bg', nm(`bg_${r.code}`));
  if (r.kind === 'badge') return a('season_reward_badge', nm(`badge_${r.code}`));
  return r.code;
}

// the last errors of this page, so a player can attach them to a bug report (kept in memory only)
export const errLog = [];
const keepErr = (m) => { errLog.push(`${new Date().toISOString().slice(11, 19)} ${String(m).slice(0, 400)}`); if (errLog.length > 40) errLog.shift(); };
addEventListener('error', (e) => keepErr(`${e.message} @ ${(e.filename || '').split('/').pop()}:${e.lineno}`));
addEventListener('unhandledrejection', (e) => keepErr(`unhandled: ${e.reason?.message || e.reason}`));
