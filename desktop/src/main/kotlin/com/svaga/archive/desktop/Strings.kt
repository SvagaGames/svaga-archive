package com.svaga.archive.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** Texts: the Android app's strings.xml (copied in at build time) plus the PC-only ones below. */
object L {
    var lang by mutableStateOf(Store.lang.takeIf { it == "ru" || it == "en" } ?: "ru")
        private set

    fun set(code: String) {
        lang = code
        Store.lang = code
    }

    val ru: Boolean get() = lang == "ru"

    private val cache = mutableMapOf<String, Pair<Map<String, String>, Map<String, Map<String, String>>>>()

    private fun unescape(s: String): String {
        val out = StringBuilder()
        var i = 0
        val t = s.trim().removeSurrounding("\"")
        while (i < t.length) {
            val c = t[i]
            if (c == '\\' && i + 1 < t.length) {
                when (val n = t[i + 1]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    else -> out.append(n)
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun load(code: String): Pair<Map<String, String>, Map<String, Map<String, String>>> = cache.getOrPut(code) {
        val strings = mutableMapOf<String, String>()
        val plurals = mutableMapOf<String, Map<String, String>>()
        runCatching {
            val input = L::class.java.getResourceAsStream("/strings/$code.xml") ?: return@runCatching
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input)
            val s = doc.getElementsByTagName("string")
            for (i in 0 until s.length) {
                val e = s.item(i) as Element
                strings[e.getAttribute("name")] = unescape(e.textContent)
            }
            val p = doc.getElementsByTagName("plurals")
            for (i in 0 until p.length) {
                val e = p.item(i) as Element
                val items = e.getElementsByTagName("item")
                plurals[e.getAttribute("name")] = (0 until items.length).associate {
                    val x = items.item(it) as Element
                    x.getAttribute("quantity") to unescape(x.textContent)
                }
            }
        }
        strings to plurals
    }

    /** A string from the Android app by its name (falls back to English, then to the name). */
    fun a(name: String, vararg args: Any): String {
        val raw = load(lang).first[name] ?: load("en").first[name] ?: return name
        return if (args.isEmpty()) raw else runCatching { String.format(raw, *args) }.getOrDefault(raw)
    }

    fun has(name: String): Boolean = load(lang).first.containsKey(name) || load("en").first.containsKey(name)

    /** Plural from the Android app ("one", "few", "many", "other"). */
    fun plural(name: String, n: Int): String {
        val forms = load(lang).second[name] ?: load("en").second[name] ?: return n.toString()
        val q = if (ru) {
            val a = n % 10
            val b = n % 100
            when {
                a == 1 && b != 11 -> "one"
                a in 2..4 && b !in 12..14 -> "few"
                else -> "many"
            }
        } else if (n == 1) "one" else "other"
        val raw = forms[q] ?: forms["other"] ?: forms.values.first()
        return runCatching { String.format(raw, n) }.getOrDefault(raw)
    }

    /** PC-only texts. */
    fun t(key: String, vararg args: Any): String {
        val raw = (if (ru) RU[key] else EN[key]) ?: RU[key] ?: key
        return if (args.isEmpty()) raw else runCatching { String.format(raw, *args) }.getOrDefault(raw)
    }

    private val RU = mapOf(
        "nav_home" to "Каталог",
        "nav_library" to "Библиотека",
        "nav_profile" to "Профиль",
        "nav_achievements" to "Достижения",
        "nav_settings" to "Настройки",
        "login_title" to "Вход в Svaga Archive",
        "login_sub" to "Свой аккаунт Svaga ID: почта и пароль, Google, VK или Telegram. Телефон не нужен; если Archive есть и на Android, аккаунт тот же.",
        "login_quick" to "Google · VK · Telegram", "forgot" to "Забыли пароль?", "forgot_hint" to "Пришлём на почту код для нового пароля.",
        "forgot_send" to "Прислать код", "forgot_sent" to "Если такой аккаунт есть, код уже в письме. Он действует 15 минут.", "forgot_new" to "Новый пароль (от 8 символов)", "forgot_save" to "Сохранить и войти",
        "login_phone" to "С телефона",
        "share_link" to "Скопировать ссылку", "link_copied" to "Ссылка скопирована",
        "list_share_text" to "«%1\$s» — подборка игр в Svaga Archive: %2\$s",
        "fb_title" to "Ошибка или идея",
        "fb_hint" to "Нашли ошибку или есть идея? Напишите — создатель читает каждое сообщение.",
        "fb_bug" to "Ошибка", "fb_idea" to "Идея", "fb_other" to "Другое",
        "fb_text" to "Что случилось или что хотите предложить",
        "fb_log" to "Приложить журнал ошибок приложения",
        "fb_send" to "Отправить", "fb_sent" to "Спасибо! Сообщение отправлено.",
        "sign_with" to "Войти через %1\$s",
        "quick_hint" to "Откроется браузер. Когда войдёшь там, вернись сюда — вход завершится сам. Или введи код ниже в Svaga Archive на телефоне.",
        "svaga_id" to "Svaga ID — способы входа",
        "svaga_id_hint" to "Привяжи Google, VK или Telegram, чтобы входить в один клик на всех устройствах.",
        "email_pass" to "E-mail и пароль", "has_pass" to "Задан", "no_pass" to "Не задан",
        "linked_ok" to "Привязано", "not_linked" to "Не привязан", "link" to "Привязать", "unlink" to "Отвязать",
        "link_wait" to "Заверши привязку в браузере — здесь всё обновится само.",
        "ev_empty" to "Здесь появятся твои действия: игры, друзья, комментарии и лайки.",
        "login_email" to "E-mail и пароль",
        "login_register" to "Регистрация",
        "phone_steps" to "1. Открой Svaga Archive на телефоне.\n2. Настройки → «Войти на компьютере».\n3. Введи этот код.",
        "phone_waiting" to "Ждём подтверждения на телефоне…",
        "phone_expired" to "Код устарел.",
        "phone_new" to "Новый код",
        "phone_hint" to "Подходит для любого аккаунта — и с паролем, и с входом через Google, VK или Telegram.",
        "tg_confirm" to "Подтвердить в Telegram",
        "tg_confirm_hint" to "Или открой бота Svaga Archive в Telegram: нажми «Старт» и «Подтвердить».",
        "email" to "E-mail",
        "password" to "Пароль",
        "nick" to "Ник (необязательно)",
        "sign_in" to "Войти",
        "sign_up" to "Создать аккаунт",
        "err_network" to "Нет связи с сервером. Проверь интернет.",
        "err_login" to "Неверный e-mail или пароль.",
        "err_taken" to "Этот e-mail уже занят.",
        "err_password" to "Пароль — минимум 8 символов.",
        "err_banned" to "Аккаунт заблокирован.",
        "err_generic" to "Что-то пошло не так (%1\$s).",
        "retry" to "Повторить",
        "search" to "Поиск игр",
        "all_platforms" to "Все платформы",
        "platform" to "Платформа",
        "nothing" to "Ничего не найдено",
        "loading_more" to "Загружаем ещё…",
        "lib_all" to "Все",
        "lib_fav" to "Избранное",
        "hide_added" to "Скрыть добавленные",
        "lib_empty" to "Здесь пока пусто. Найди игру в каталоге и добавь её.",
        "lib_search" to "Поиск в библиотеке",
        "sort_recent" to "Недавние",
        "sort_name" to "По названию",
        "sort_rating" to "По оценке",
        "sort_year" to "По году",
        "sync" to "Синхронизировать",
        "synced" to "Синхронизировано %1\$s",
        "offline_pending" to "Ожидают синхронизации: %1\\$d",
        "back" to "Назад",
        "add_to_library" to "Добавить в библиотеку",
        "remove" to "Убрать из библиотеки",
        "my_rating" to "Моя оценка",
        "clear" to "Сбросить",
        "favorite" to "Избранное",
        "hours" to "Часы в игре",
        "hours_save" to "Сохранить часы",
        "note" to "Заметка",
        "note_save" to "Сохранить заметку",
        "saved" to "Сохранено",
        "about_game" to "Об игре",
        "screens" to "Скриншоты",
        "similar" to "Похожие игры",
        "developers" to "Разработчики",
        "genres" to "Жанры",
        "platforms" to "Платформы",
        "released" to "Дата выхода",
        "igdb_rating" to "Рейтинг IGDB",
        "level" to "Уровень %1\$d",
        "sp_to_next" to "%1\$d SP до следующего уровня",
        "games_total" to "Игр в библиотеке",
        "games_done" to "Пройдено",
        "hours_total" to "Часов наиграно",
        "ach_got" to "Получено достижений",
        "ach_all" to "Все",
        "ach_done" to "Полученные",
        "ach_progress" to "В процессе",
        "ach_tier" to "Ступень %1\$d из %2\$d",
        "ach_rarity" to "Есть у %1\$s%% игроков",
        "language" to "Язык",
        "account" to "Аккаунт",
        "logout" to "Выйти",
        "about" to "О программе",
        "version" to "Версия %1\$s",
        "updates" to "Скачать последнюю версию",
        "phone_app" to "Svaga Archive для Android",
        "sync_hint" to "Данные хранятся на сервере Svaga: всё, что меняешь здесь, сразу появляется на телефоне, и наоборот.",
        "refresh_auto" to "Библиотека обновляется автоматически каждые 2 минуты и при возвращении в окно.",
        "bonus_next" to "+%1\$d SP через %2\$d очков",
        "bonus_got" to "бонусов получено: %1\$d",
        "per_day" to "В этом сезоне за день засчитываются: пройденные игры — до %1\$d, оценки — до %2\$d, достижения — до %3\$d, отзывы — до %4\$d.",
        "nav_season" to "Сезон",
        "nav_bingo" to "Бинго",
        "nav_friends" to "Друзья",
        "nav_events" to "События",
        "feed" to "Лента",
        "friends" to "Друзья",
        "requests" to "Заявки",
        "find_players" to "Найти игроков",
        "all_players" to "Все игроки",
        "sort_new" to "Новые",
        "sort_random" to "Вперемешку",
        "sort_name" to "По имени",
        "players_n" to "Игроков: %1\$d",
        "mutual_n" to "общих друзей: %1\$d",
        "friends_n" to "Друзей: %1\$d",
        "seen_today" to "заходил(а) сегодня",
        "seen_week" to "заходил(а) на этой неделе",
        "seen_month" to "заходил(а) в этом месяце",
        "seen_long" to "давно не заходил(а)",
        "read_all" to "Прочитать все",
        "clear_read" to "Очистить прочитанные",
        "find_chat" to "Найти переписку",
        "msg_many" to "%1\$s: новых сообщений — %2\$d · %3\$s",
        "by_release" to "По выходу",
        "by_story" to "По сюжету",
        "story_note" to "Порядок событий внутри игрового мира. Игр серии вне этой хронологии: %1\$d.",
        "reports" to "Отчёты",
        "refresh" to "Обновить",
        "done_btn" to "Готово",
        "rep_cancel" to "Отмена",
        "players_search" to "Ник игрока",
        "add_friend" to "Добавить",
        "accept" to "Принять",
        "decline" to "Отклонить",
        "cancel_request" to "Отменить заявку",
        "remove_friend" to "Удалить из друзей",
        "request_sent" to "Заявка отправлена",
        "incoming" to "Входящие",
        "outgoing" to "Исходящие",
        "no_requests" to "Заявок нет",
        "type_to_search" to "Введи хотя бы 2 буквы ника",
        "library_closed" to "Игрок скрыл свою библиотеку",
        "games_n" to "игр: %1\$d · пройдено: %2\$d",
        "achievements_n" to "Достижений: %1\$d",
        "more" to "Показать ещё",
        "ev_now" to "Идут сейчас",
        "ev_soon" to "Скоро",
        "ev_past" to "Прошедшие",
        "ev_none" to "Сейчас нет событий",
        "ev_left" to "ещё %1\$d дн.",
        "ev_starts" to "с %1\$s",
        "ev_ended" to "завершилось %1\$s",
        "ev_tba" to "дата уточняется",
        "ev_tasks" to "Задания",
        "ev_tasks_n" to "заданий %1\$d/%2\$d",
        "ev_rewards" to "Награды",
        "ev_players" to "Наград получили: %1\$d",
        "ev_hint" to "Засчитываются игры, пройденные, добавленные и оценённые во время события.",
        "goal_of" to "%1\$d из %2\$d игр пройдено всем сообществом",
        "goal_reached" to "Цель достигнута! Награду получают все, кто внёс вклад.",
        "goal_people" to "Участников: %1\$d · твой вклад: %2\$d",
        "pred_lock" to "Приём прогнозов до %1\$s (МСК)",
        "pred_locked" to "Прогнозы закрыты",
        "pred_stats" to "Мои прогнозы: %1\$d/%2\$d · очков: %3\$d · угадано: %4\$d",
        "pred_points" to "%1\$d очк.",
        "pred_people" to "участников: %1\$d",
        "platform_games" to "Игры этой платформы",
        "nav_flair" to "Оформление",
        "nav_integrations" to "Steam и RetroAchievements",
        "nav_creator" to "Панель создателя",
        "cr_dups" to "Игры от игроков",
        "cr_dups_empty" to "Новых игр от игроков нет",
        "cr_hidden" to "Скрытые игры",
        "cr_hidden_empty" to "Скрытых игр нет",
        "cr_users" to "Игроки",
        "cr_keep" to "Оставить",
        "cr_reject" to "Удалить",
        "cr_merge" to "Объединить",
        "cr_restore" to "Вернуть",
        "cr_in_libraries" to "В библиотеках: %1\$d",
        "cr_delete_game" to "Удалить игру из приложения",
        "cr_delete_game_q" to "Игра пропадёт из каталога и библиотек. Вернуть можно в «Скрытых играх».",
        "cr_deleted" to "Игра удалена",
        "nav_comments" to "Комментарии",
        "nav_notifications" to "Уведомления",
    )

    private val EN = mapOf(
        "nav_home" to "Catalog",
        "nav_library" to "Library",
        "nav_profile" to "Profile",
        "nav_achievements" to "Achievements",
        "nav_settings" to "Settings",
        "login_title" to "Sign in to Svaga Archive",
        "login_sub" to "Your own Svaga ID: e-mail and password, Google, VK or Telegram. No phone needed; with Archive on Android too, it is the same account.",
        "login_quick" to "Google · VK · Telegram", "forgot" to "Forgot password?", "forgot_hint" to "We will send a code for a new password to your e-mail.",
        "forgot_send" to "Send the code", "forgot_sent" to "If the account exists, the code is in the letter. It works for 15 minutes.", "forgot_new" to "New password (8+ characters)", "forgot_save" to "Save and sign in",
        "login_phone" to "From the phone",
        "share_link" to "Copy link", "link_copied" to "Link copied",
        "list_share_text" to "“%1\$s” — a game list in Svaga Archive: %2\$s",
        "fb_title" to "Bug or idea",
        "fb_hint" to "Found a bug or have an idea? Write it here — the creator reads every message.",
        "fb_bug" to "Bug", "fb_idea" to "Idea", "fb_other" to "Other",
        "fb_text" to "What happened or what you suggest",
        "fb_log" to "Attach the app error log",
        "fb_send" to "Send", "fb_sent" to "Thank you! The message is sent.",
        "sign_with" to "Sign in with %1\$s",
        "quick_hint" to "A browser opens. When you are done there, come back — it finishes by itself. Or type the code below in Svaga Archive on your phone.",
        "svaga_id" to "Svaga ID — sign-in methods",
        "svaga_id_hint" to "Link Google, VK or Telegram to sign in with one click on every device.",
        "email_pass" to "E-mail and password", "has_pass" to "Set", "no_pass" to "Not set",
        "linked_ok" to "Linked", "not_linked" to "Not linked", "link" to "Link", "unlink" to "Unlink",
        "link_wait" to "Finish linking in the browser — this updates by itself.",
        "ev_empty" to "Your actions will show here: games, friends, comments and likes.",
        "login_email" to "E-mail and password",
        "login_register" to "Sign up",
        "phone_steps" to "1. Open Svaga Archive on your phone.\n2. Settings → “Sign in on a computer”.\n3. Enter this code.",
        "phone_waiting" to "Waiting for confirmation on the phone…",
        "phone_expired" to "The code has expired.",
        "phone_new" to "New code",
        "phone_hint" to "Works for any account — with a password or with Google, VK or Telegram sign-in.",
        "tg_confirm" to "Confirm in Telegram",
        "tg_confirm_hint" to "Or open the Svaga Archive bot in Telegram: tap “Start” and “Confirm”.",
        "email" to "E-mail",
        "password" to "Password",
        "nick" to "Nickname (optional)",
        "sign_in" to "Sign in",
        "sign_up" to "Create account",
        "err_network" to "Can't reach the server. Check your connection.",
        "err_login" to "Wrong e-mail or password.",
        "err_taken" to "This e-mail is already taken.",
        "err_password" to "Password must be at least 8 characters.",
        "err_banned" to "The account is blocked.",
        "err_generic" to "Something went wrong (%1\$s).",
        "retry" to "Retry",
        "search" to "Search games",
        "all_platforms" to "All platforms",
        "platform" to "Platform",
        "nothing" to "Nothing found",
        "loading_more" to "Loading more…",
        "lib_all" to "All",
        "lib_fav" to "Favorites",
        "hide_added" to "Hide added games",
        "lib_empty" to "Nothing here yet. Find a game in the catalog and add it.",
        "lib_search" to "Search the library",
        "sort_recent" to "Recent",
        "sort_name" to "By name",
        "sort_rating" to "By rating",
        "sort_year" to "By year",
        "sync" to "Sync",
        "synced" to "Synced at %1\$s",
        "offline_pending" to "Waiting to sync: %1\\$d",
        "back" to "Back",
        "add_to_library" to "Add to library",
        "remove" to "Remove from library",
        "my_rating" to "My rating",
        "clear" to "Clear",
        "favorite" to "Favorite",
        "hours" to "Hours played",
        "hours_save" to "Save hours",
        "note" to "Note",
        "note_save" to "Save note",
        "saved" to "Saved",
        "about_game" to "About",
        "screens" to "Screenshots",
        "similar" to "Similar games",
        "developers" to "Developers",
        "genres" to "Genres",
        "platforms" to "Platforms",
        "released" to "Release date",
        "igdb_rating" to "IGDB rating",
        "level" to "Level %1\$d",
        "sp_to_next" to "%1\$d SP to the next level",
        "games_total" to "Games in library",
        "games_done" to "Completed",
        "hours_total" to "Hours played",
        "ach_got" to "Achievements earned",
        "ach_all" to "All",
        "ach_done" to "Earned",
        "ach_progress" to "In progress",
        "ach_tier" to "Tier %1\$d of %2\$d",
        "ach_rarity" to "%1\$s%% of players have it",
        "language" to "Language",
        "account" to "Account",
        "logout" to "Sign out",
        "about" to "About",
        "version" to "Version %1\$s",
        "updates" to "Download the latest version",
        "phone_app" to "Svaga Archive for Android",
        "sync_hint" to "Your data lives on the Svaga server: whatever you change here shows up on your phone right away, and the other way round.",
        "refresh_auto" to "The library refreshes every 2 minutes and when you come back to the window.",
        "bonus_next" to "+%1\$d SP in %2\$d points",
        "bonus_got" to "bonuses earned: %1\$d",
        "per_day" to "This season counts per day: up to %1\$d completed games, %2\$d ratings, %3\$d achievements, %4\$d reviews.",
        "nav_season" to "Season",
        "nav_bingo" to "Bingo",
        "nav_friends" to "Friends",
        "nav_events" to "Events",
        "feed" to "Feed",
        "friends" to "Friends",
        "requests" to "Requests",
        "find_players" to "Find players",
        "all_players" to "All players",
        "sort_new" to "Newest",
        "sort_random" to "Shuffled",
        "sort_name" to "By name",
        "players_n" to "Players: %1\$d",
        "mutual_n" to "mutual friends: %1\$d",
        "friends_n" to "Friends: %1\$d",
        "seen_today" to "active today",
        "seen_week" to "active this week",
        "seen_month" to "active this month",
        "seen_long" to "not active for a while",
        "read_all" to "Read all",
        "clear_read" to "Clear read",
        "find_chat" to "Find a conversation",
        "msg_many" to "%1\$s: %2\$d new messages · %3\$s",
        "by_release" to "By release",
        "by_story" to "By story",
        "story_note" to "The order of events inside the game world. Games of the series outside it: %1\$d.",
        "reports" to "Reports",
        "refresh" to "Refresh",
        "done_btn" to "Done",
        "rep_cancel" to "Cancel",
        "players_search" to "Player nickname",
        "add_friend" to "Add",
        "accept" to "Accept",
        "decline" to "Decline",
        "cancel_request" to "Cancel request",
        "remove_friend" to "Remove friend",
        "request_sent" to "Request sent",
        "incoming" to "Incoming",
        "outgoing" to "Outgoing",
        "no_requests" to "No requests",
        "type_to_search" to "Type at least 2 letters of a nickname",
        "library_closed" to "This player hides their library",
        "games_n" to "games: %1\$d · completed: %2\$d",
        "achievements_n" to "Achievements: %1\$d",
        "more" to "Show more",
        "ev_now" to "On now",
        "ev_soon" to "Coming soon",
        "ev_past" to "Finished",
        "ev_none" to "No events right now",
        "ev_left" to "%1\$d d left",
        "ev_starts" to "from %1\$s",
        "ev_ended" to "ended %1\$s",
        "ev_tba" to "date TBA",
        "ev_tasks" to "Tasks",
        "ev_tasks_n" to "tasks %1\$d/%2\$d",
        "ev_rewards" to "Rewards",
        "ev_players" to "Rewards earned by: %1\$d",
        "ev_hint" to "Games completed, added and rated during the event count.",
        "goal_of" to "%1\$d of %2\$d games completed by the community",
        "goal_reached" to "Goal reached! Everyone who contributed gets the reward.",
        "goal_people" to "Players: %1\$d · your contribution: %2\$d",
        "pred_lock" to "Predictions close at %1\$s (Moscow)",
        "pred_locked" to "Predictions are closed",
        "pred_stats" to "My picks: %1\$d/%2\$d · points: %3\$d · guessed: %4\$d",
        "pred_points" to "%1\$d pts",
        "pred_people" to "players: %1\$d",
        "platform_games" to "Games for this platform",
        "nav_flair" to "Profile look",
        "nav_integrations" to "Steam and RetroAchievements",
        "nav_creator" to "Creator panel",
        "cr_dups" to "Player-added games",
        "cr_dups_empty" to "No new player-added games",
        "cr_hidden" to "Hidden games",
        "cr_hidden_empty" to "No hidden games",
        "cr_users" to "Players",
        "cr_keep" to "Keep",
        "cr_reject" to "Delete",
        "cr_merge" to "Merge",
        "cr_restore" to "Restore",
        "cr_in_libraries" to "In libraries: %1\$d",
        "cr_delete_game" to "Remove the game from the app",
        "cr_delete_game_q" to "The game disappears from the catalog and libraries. It can be restored in “Hidden games”.",
        "cr_deleted" to "Game removed",
        "nav_comments" to "Comments",
        "nav_notifications" to "Notifications",
    )
}

fun statusName(s: String?): String = if (s == null) L.t("lib_all") else L.a("status_$s")

fun sectionName(s: String): String = L.a("sec_$s")

private val ROMAN = listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

fun levelName(level: Int): String = when {
    level <= 10 -> L.a("lvl_${level.coerceAtLeast(1)}")
    level <= 100 -> L.a("rank_${(level - 11) / 10 + 1}") + " " + ROMAN[(level - 11) % 10]
    else -> L.a("rank_beyond", level - 100)
}

private val NO_GOAL = setOf(
    "pioneer", "founder", "svaga_explorer", "supporter", "anniversary", "full_house", "perfectionist", "ra_link", "steam_link", "svaga_fan",
    "hidden_gem", "soulmate", "time_capsule", "old_soul", "console_wars", "blackout", "dressed_up", "triple_threat", "same_day", "region_hunter",
    "full_list", "polyglot", "chatterbox",
)

fun achTitle(a: AchItem): String = when {
    a.title != null -> a.title
    L.has("ach2_${a.code}_t") -> L.a("ach2_${a.code}_t")
    L.has("ach_cat_${a.code}") -> L.a("ach_cat_${a.code}")
    else -> a.code
}

fun achDescription(a: AchItem): String {
    a.description?.let { return runCatching { String.format(it, a.goal) }.getOrDefault(it) }
    val key = "ach2_${a.code}_d"
    if (!L.has(key)) return ""
    return if (a.code in NO_GOAL) L.a(key) else L.a(key, a.goal)
}
