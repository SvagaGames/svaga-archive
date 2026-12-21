package com.svaga.archive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.delay

// ======================= root =======================

@Composable
fun App(vm: AppViewModel = viewModel()) {
    val context = LocalContext.current
    var crash by remember { mutableStateOf(CrashLog.read(context)) }
    LaunchedEffect(Unit) { Festive.load(context) }
    val crashText = crash
    Box(Modifier.fillMaxSize().background(Bg)) {
        Box(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            when {
                crashText != null -> CrashScreen(crashText, onSend = {
                    vm.sendFeedback(context, "bug", "Сбой приложения", true) { CrashLog.clear(context); crash = null }
                }) {
                    CrashLog.clear(context)
                    crash = null
                }
                !vm.loggedIn && !vm.guest -> AuthScreen(vm)
                else -> StorageAwareMainNav(vm)
            }
            if (vm.askAccount) AccountNeededDialog(vm)
            vm.inviteFriend?.let { name ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { vm.inviteFriend = null },
                    title = { Text("🤝 " + stringResource(R.string.invite_done_title)) },
                    text = { Text(stringResource(R.string.invite_done_text, name)) },
                    confirmButton = { androidx.compose.material3.TextButton({ vm.inviteFriend = null }) { Text(stringResource(R.string.done)) } },
                )
            }
            vm.longSession?.let { (ses, secs) -> LongSessionDialog(vm, ses, secs) }
            // New Year: a garland along the top and snow over everything (a Canvas takes no touches)
            if (Festive.on()) {
                Garland(Modifier.align(Alignment.TopCenter))
                if (Festive.snow) Snowfall(Modifier.fillMaxSize())
            }
            Column(Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) {
                val t = vm.toast
                if (t != null) {
                    LaunchedEffect(t) {
                        delay(3800)
                        vm.dismissToast()
                    }
                    AchievementToast(t) { vm.dismissToast() }
                }
                val n = vm.notice
                if (n != null) {
                    LaunchedEffect(n) {
                        delay(3500)
                        vm.dismissNotice()
                    }
                    NoticeBar(stringResource(n)) { vm.dismissNotice() }
                }
            }
        }
    }
}

@Composable
fun NoticeBar(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = Ink,
        fontSize = 14.sp,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(16.dp))
            .background(Panel2, RoundedCornerShape(16.dp))
            .border(1.dp, Cyan.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    )
}

@Composable
fun AchievementToast(t: UiToast, onClick: () -> Unit) {
    val title = if (t.kind == "level") stringResource(R.string.level_up_title) else stringResource(R.string.ach_unlocked)
    val line = if (t.kind == "level") {
        stringResource(R.string.level_n, t.level) + " · " + levelName(t.level)
    } else {
        achTitle(t.code) + " · " + tierName(t.tier) + "  +" + t.sp + " SP"
    }
    val color = if (t.kind == "level") Cyan else tierColor(t.tier)
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(20.dp))
            .background(Panel, RoundedCornerShape(20.dp))
            .border(1.dp, color, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).background(color.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Star, null, tint = color)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(line, color = Ink, fontSize = 15.sp, maxLines = 2)
        }
    }
}

@Composable
fun CrashScreen(text: String, onSend: () -> Unit = {}, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg).padding(16.dp)) {
        H2(stringResource(R.string.crash_title), color = Red)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(text, color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(12.dp))
        SvButton(stringResource(R.string.crash_send), onSend, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        SvButton(stringResource(R.string.crash_close), onClose, Modifier.fillMaxWidth(), kind = BtnKind.Secondary)
    }
}

// ======================= navigation =======================

object Routes {
    const val MAIN = "main"
    const val CATALOG = "catalog"
    const val ACHIEVEMENTS = "achievements"
    const val NOTIFICATIONS = "notifications"
    const val STATS = "stats"
    const val COMMUNITY_STATS = "community_stats"
    const val PLATFORMS = "platforms"
    const val ADD_GAME = "addgame"
    const val ADMIN = "admin"
    const val SETTINGS = "settings"
    const val PEOPLE = "people"
    const val NEWS_NEW = "news_new"
    const val MY_COMMENTS = "my_comments"
    const val COLLECTION = "collection"
    const val STEAM = "steam"
    const val RA = "retroachievements"
    const val LEADERBOARD = "leaderboard"
    const val CHALLENGES = "challenges"
    const val QUIZ = "quiz"
    const val BINGO = "bingo"
    const val COSMETICS = "cosmetics"
    const val SEASON = "season"
    const val WHEEL = "wheel"
    const val YEAR = "year"
    const val DIARY = "diary"
    const val HOLIDAY = "holiday"
    const val USER_GAMES = "user_games"
    const val EVENT_ACH = "event_achievements"
    const val QUESTS = "quests"
    fun quest(id: String) = "quest/$id"
    fun event(id: String) = "event/$id"
    fun news(id: Long) = "news/$id"
    fun series(id: Int) = "series/$id"
    const val LISTS = "lists"
    fun list(id: Long) = "list/$id"
    fun userLists(id: String) = "lists/user/$id"
    fun game(id: Int) = "game/$id"
    fun user(id: String) = "user/$id"
    fun chat(id: String) = "chat/$id"
    const val MESSAGES = "messages"
    const val NOTIFY_PREFS = "notify_prefs"
    const val MODERATION = "moderation"
    const val LEVELS = "levels"
    const val INVITE = "invite"
    const val CHILDHOOD = "childhood"
    const val REPORTS = "reports"
    fun report(id: String) = "report/$id"
}

/** Everything screens need to move around. */
class Nav(private val nav: NavHostController) {
    fun back() { nav.popBackStack() }
    fun go(route: String) = nav.navigate(route) { launchSingleTop = true }
    fun game(id: Int) = nav.navigate(Routes.game(id))
    fun user(id: String) = nav.navigate(Routes.user(id))
}

@Composable
fun MainNav(vm: AppViewModel) {
    val controller = rememberNavController()
    val nav = remember(controller) { Nav(controller) }
    // the widget or a notification asked for a game page
    val want = vm.openGameRequest
    LaunchedEffect(want, vm.loggedIn) {
        if (want != null && vm.loggedIn) {
            vm.openGameRequest = null
            nav.game(want)
        }
    }
    val wantChat = vm.openChatRequest
    LaunchedEffect(wantChat, vm.loggedIn) {
        if (wantChat != null && vm.loggedIn) {
            vm.openChatRequest = null
            nav.go(Routes.chat(wantChat))
        }
    }
    NextInSeriesDialog(vm, nav)
    DisposableEffect(controller) {
        val l = androidx.navigation.NavController.OnDestinationChangedListener { _, d, _ ->
            d.route?.substringBefore('/')?.substringBefore('?')?.takeIf { it != Routes.MAIN }?.let { Sections.opened(it) }
        }
        controller.addOnDestinationChangedListener(l)
        onDispose { controller.removeOnDestinationChangedListener(l) }
    }
    NavHost(navController = controller, startDestination = Routes.MAIN) {
        composable(Routes.MAIN) { MainScreen(vm, nav) }
        composable("game/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { e ->
            GameScreen(vm, e.arguments?.getInt("id") ?: 0, nav)
        }
        composable(Routes.user("{id}"), arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
            val id = e.arguments?.getString("id").orEmpty()
            if (id == vm.userId) ProfileScreen(vm, nav, standalone = true) else UserProfileScreen(vm, id, nav)
        }
        composable(Routes.CATALOG) { CatalogScreen(vm, nav) }
        composable(Routes.ACHIEVEMENTS) { AchievementsScreen(vm, nav) }
        composable(Routes.NOTIFICATIONS) { NotificationsScreen(vm, nav) }
        composable(Routes.STATS) { StatsScreen(vm, nav) }
        composable(Routes.COMMUNITY_STATS) { CommunityStatsScreen(vm, nav) }
        composable(Routes.MESSAGES) { MessagesScreen(vm, nav) }
        composable(Routes.NOTIFY_PREFS) { NotifyPrefsScreen(vm, nav) }
        composable(Routes.MODERATION) { ModerationScreen(vm, nav) }
        composable(Routes.LEVELS) { LevelsScreen(vm, nav) }
        composable(Routes.INVITE) { InviteScreen(vm, nav) }
        composable(Routes.CHILDHOOD) { ChildhoodScreen(vm, nav) }
        composable(Routes.REPORTS) { ReportsScreen(vm, nav) }
        composable("report/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
            ReportScreen(vm, nav, e.arguments?.getString("id").orEmpty())
        }
        composable("chat/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
            ChatScreen(vm, e.arguments?.getString("id").orEmpty(), nav)
        }
        composable(Routes.PLATFORMS) { PlatformsScreen(vm, nav) }
        composable(Routes.ADD_GAME) { AddGameScreen(vm, nav) }
        composable(Routes.ADMIN) { AdminScreen(vm, nav) }
        composable(Routes.SETTINGS) { SettingsScreen(vm, nav) }
        composable(Routes.PEOPLE) { PeopleScreen(vm, nav) }
        composable(Routes.NEWS_NEW) { NewsEditorScreen(vm, nav) }
        composable(Routes.MY_COMMENTS) { MyCommentsScreen(vm, nav) }
        composable(Routes.COLLECTION) { CollectionScreen(vm, nav) }
        composable(Routes.STEAM) { SteamImportScreen(vm, nav) }
        composable(Routes.RA) { RaScreen(vm, nav) }
        composable(Routes.LEADERBOARD) { LeaderboardScreen(vm, nav) }
        composable(Routes.CHALLENGES) { ChallengesAdminScreen(vm, nav) }
        composable(Routes.QUIZ) { QuizScreen(vm, nav) }
        composable(Routes.BINGO) { BingoScreen(vm, nav) }
        composable(Routes.COSMETICS) { CosmeticsScreen(vm, nav) }
        composable(Routes.SEASON) { SeasonScreen(vm, nav) }
        composable(Routes.WHEEL) { WheelScreen(vm, nav) }
        composable(Routes.YEAR) { YearScreen(vm, nav) }
        composable(Routes.DIARY) { DiaryScreen(vm, nav) }
        composable(Routes.HOLIDAY) { HolidayScreen(vm, nav) }
        composable(Routes.USER_GAMES) { UserGamesQueueScreen(vm, nav) }
        composable(Routes.EVENT_ACH) { EventAchievementsScreen(vm, nav) }
        composable(Routes.QUESTS) { EventsHubScreen(vm, nav) }
        composable("quest/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
            QuestScreen(vm, nav, e.arguments?.getString("id") ?: "")
        }
        composable("event/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
            EventScreen(vm, nav, e.arguments?.getString("id") ?: "tga2026")
        }
        composable("series/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { e ->
            SeriesTimelineScreen(vm, nav, e.arguments?.getInt("id") ?: 0)
        }
        composable("news/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
            NewsDetailScreen(vm, nav, e.arguments?.getLong("id") ?: 0L)
        }
        composable(Routes.LISTS) { ListsScreen(vm, nav) }
        composable("list/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
            ListScreen(vm, nav, e.arguments?.getLong("id") ?: 0L)
        }
        composable("lists/user/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
            ListsScreen(vm, nav, e.arguments?.getString("id"))
        }
    }
}

@Composable
fun MainScreen(vm: AppViewModel, nav: Nav) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var libraryStatus by rememberSaveable { mutableStateOf("all") }
    LaunchedEffect(tab) { Sections.opened(listOf("home", "library", "calendar", "feed", "profile").getOrElse(tab) { "home" }) }
    BackHandler(enabled = tab != 0) { tab = 0 }
    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize()) {
            if (vm.offline || vm.pendingCount > 0) {
                Text(
                    if (vm.pendingCount > 0) stringResource(R.string.offline_pending, vm.pendingCount) else stringResource(R.string.offline_banner),
                    color = Color(0xFF1A1200),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().background(Amber).padding(vertical = 4.dp, horizontal = 12.dp),
                )
            }
            UpdateBanner()
            if (vm.guest && !vm.loggedIn) GuestBanner(vm)
            SessionBar(vm) { nav.game(it) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    // a guest sees the catalog and the calendar; library, feed and profile need an account
                    vm.guest && !vm.loggedIn && tab in listOf(1, 3, 4) -> GuestWall(vm, tab)
                    else -> when (tab) {
                    0 -> HomeScreen(vm, nav, openLibrary = { s -> libraryStatus = s; tab = 1 }, openCalendar = { tab = 2 })
                    1 -> LibraryScreen(vm, nav, libraryStatus) { libraryStatus = it }
                    2 -> CalendarScreen(vm, nav)
                    3 -> FeedScreen(vm, nav)
                    else -> ProfileScreen(vm, nav, standalone = false, openLibrary = { s -> libraryStatus = s; tab = 1 })
                    }
                }
            }
        }
        BottomBar(vm, tab, onSelect = { tab = it }, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/** Space the floating bottom bar takes (plus the system navigation bar); scrolling content adds it at the end. */
val BottomBarSpace: androidx.compose.ui.unit.Dp
    @Composable get() = 124.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun BottomBar(vm: AppViewModel, tab: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val items: List<Pair<ImageVector?, Int>> = listOf(
        Icons.Filled.Home to R.string.tab_home,
        Icons.Filled.Star to R.string.tab_library,
        Icons.Filled.DateRange to R.string.tab_calendar,
        Icons.Filled.ThumbUp to R.string.tab_feed,
        null to R.string.tab_profile,
    )
    val shape = RoundedCornerShape(34.dp)
    Row(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .shadow(16.dp, shape)
            .clip(shape)
            .background(Panel.copy(alpha = 0.97f), shape)
            .border(1.dp, Stroke, shape)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, (icon, label) ->
            val sel = i == tab
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(if (sel) Panel2 else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    if (icon != null) {
                        Icon(icon, null, tint = if (sel) Cyan else Muted, modifier = Modifier.size(24.dp))
                    } else {
                        Avatar(
                            vm.userId, vm.avatarVersion, vm.displayName.ifBlank { vm.email }, 26.dp,
                            Modifier.border(2.dp, if (sel) Cyan else Stroke, CircleShape),
                        )
                    }
                    if (i == 3 && vm.friends.incoming.isNotEmpty()) {
                        CountBadge(vm.friends.incoming.size, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp))
                    }
                    if (i == 4 && vm.unread > 0) {
                        CountBadge(vm.unread, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp))
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(stringResource(label), color = if (sel) Ink else Muted, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}


// ======================= guest mode =======================

/** A thin line on top: "You're looking around as a guest — Sign in". */
@Composable
private fun GuestBanner(vm: AppViewModel) {
    Row(
        Modifier.fillMaxWidth().background(Cyan.copy(alpha = 0.16f)).clickable { vm.leaveGuest() }.padding(vertical = 6.dp, horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.guest_banner), color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.guest_sign_in), color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** What a guest sees on the Library, Feed and Profile tabs. */
@Composable
private fun GuestWall(vm: AppViewModel, tab: Int) {
    val (emoji, text) = when (tab) {
        1 -> "📚" to R.string.guest_wall_library
        3 -> "👥" to R.string.guest_wall_feed
        else -> "🦊" to R.string.guest_wall_profile
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp).padding(bottom = BottomBarSpace),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 56.sp)
        Spacer(Modifier.height(14.dp))
        H2(stringResource(R.string.guest_wall_title))
        Spacer(Modifier.height(8.dp))
        Caption(stringResource(text), maxLines = 6)
        Spacer(Modifier.height(20.dp))
        SvButton(stringResource(R.string.guest_create), { vm.leaveGuest() }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AccountNeededDialog(vm: AppViewModel) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { vm.askAccount = false },
        title = { Text(stringResource(R.string.guest_need_title)) },
        text = { Text(stringResource(R.string.guest_need_text)) },
        confirmButton = { androidx.compose.material3.TextButton({ vm.leaveGuest() }) { Text(stringResource(R.string.guest_sign_in)) } },
        dismissButton = { androidx.compose.material3.TextButton({ vm.askAccount = false }) { Text(stringResource(R.string.guest_later)) } },
    )
}


/** A timer that ran more than 12 hours was probably forgotten: count all of it, a few hours, or nothing. */
@Composable
private fun LongSessionDialog(vm: AppViewModel, s: PlaySession, secs: Long) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { vm.longSession = null },
        title = { Text(stringResource(R.string.session_long_title)) },
        text = { Text(stringResource(R.string.session_long_text, s.name, (secs / 3600).toInt())) },
        confirmButton = {
            androidx.compose.material3.TextButton({ vm.addSessionTime(s.gameId, secs) }) { Text(stringResource(R.string.session_long_all)) }
        },
        dismissButton = {
            Row {
                androidx.compose.material3.TextButton({ vm.addSessionTime(s.gameId, 2 * 3600L) }) { Text(stringResource(R.string.session_long_two)) }
                androidx.compose.material3.TextButton({ vm.longSession = null }) { Text(stringResource(R.string.session_long_none)) }
            }
        },
    )
}


@Composable
private fun StorageAwareMainNav(vm: AppViewModel) {
    key(vm.userId, vm.loggedIn) {
        var storageAllowed by remember { mutableStateOf(false) }
        var storageOpen by remember { mutableStateOf(false) }

        LaunchedEffect(vm.userId, vm.loggedIn) {
            storageAllowed = false

            if (vm.loggedIn) {
                try {
                    storageAllowed = vm.api.storageAccess()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    storageAllowed = false
                }
            }
        }

        if (storageAllowed && storageOpen) {
            StorageLibraryScreen(vm) {
                storageOpen = false
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                if (storageAllowed) {
                    androidx.compose.material3.TextButton(
                        onClick = { storageOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Svaga Storage · NES")
                    }
                }

                Box(Modifier.weight(1f)) {
                    MainNav(vm)
                }
            }
        }
    }
}
