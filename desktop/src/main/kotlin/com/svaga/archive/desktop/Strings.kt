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
        "login_sub" to "Тот же аккаунт, что и на телефоне: библиотека, оценки и достижения синхронизируются.",
        "login_phone" to "С телефона",
        "login_email" to "E-mail и пароль",
        "login_register" to "Регистрация",
        "phone_steps" to "1. Открой Svaga Archive на телефоне.\n2. Настройки → «Войти на компьютере».\n3. Введи этот код.",
        "phone_waiting" to "Ждём подтверждения на телефоне…",
        "phone_expired" to "Код устарел.",
        "phone_new" to "Новый код",
        "phone_hint" to "Подходит для любого аккаунта — и с паролем, и с входом через Google, VK или Яндекс.",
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
        "lib_empty" to "Здесь пока пусто. Найди игру в каталоге и добавь её.",
        "lib_search" to "Поиск в библиотеке",
        "sort_recent" to "Недавние",
        "sort_name" to "По названию",
        "sort_rating" to "По оценке",
        "sort_year" to "По году",
        "sync" to "Синхронизировать",
        "synced" to "Синхронизировано %1\$s",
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
    )

    private val EN = mapOf(
        "nav_home" to "Catalog",
        "nav_library" to "Library",
        "nav_profile" to "Profile",
        "nav_achievements" to "Achievements",
        "nav_settings" to "Settings",
        "login_title" to "Sign in to Svaga Archive",
        "login_sub" to "The same account as on your phone: library, ratings and achievements stay in sync.",
        "login_phone" to "With phone",
        "login_email" to "E-mail and password",
        "login_register" to "Sign up",
        "phone_steps" to "1. Open Svaga Archive on your phone.\n2. Settings → “Sign in on a computer”.\n3. Enter this code.",
        "phone_waiting" to "Waiting for confirmation on the phone…",
        "phone_expired" to "The code has expired.",
        "phone_new" to "New code",
        "phone_hint" to "Works for any account — with a password or with Google, VK or Yandex sign-in.",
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
        "lib_empty" to "Nothing here yet. Find a game in the catalog and add it.",
        "lib_search" to "Search the library",
        "sort_recent" to "Recent",
        "sort_name" to "By name",
        "sort_rating" to "By rating",
        "sort_year" to "By year",
        "sync" to "Sync",
        "synced" to "Synced at %1\$s",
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
