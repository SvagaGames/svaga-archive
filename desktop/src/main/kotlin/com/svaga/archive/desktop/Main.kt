package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

fun main() {
    ErrorLog.install()
    runApp()
}

fun runApp() = application {
    val app = remember { AppState() }
    val state = rememberWindowState(size = DpSize(1280.dp, 820.dp), position = WindowPosition(Alignment.Center))
    Window(
        onCloseRequest = ::exitApplication,
        state = state,
        title = "Svaga Archive",
        icon = painterResource("icon.png"),
        onPreviewKeyEvent = { e ->
            // Esc and mouse-less "back": close the opened game
            if (e.type == KeyEventType.KeyDown && (e.key == Key.Escape || e.key == Key.Backspace && e.isAltPressed) && app.stack.isNotEmpty()) {
                app.back()
                true
            } else {
                false
            }
        },
    ) {
        LaunchedEffect(Unit) {
            window.minimumSize = Dimension(1000, 660)
            // coming back to the window pulls changes made on the phone
            window.addWindowFocusListener(object : WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent?) {
                    if (app.signedIn && !app.syncing) app.sync()
                }
            })
        }
        SvagaTheme { Root(app) }
    }
}

@Composable
private fun Root(app: AppState) {
    // SVAGA_TOUR=1: walks through every section by itself (for screenshots in checks before a release)
    if (System.getenv("SVAGA_TOUR") != null) {
        LaunchedEffect(app.signedIn) {
            if (!app.signedIn) return@LaunchedEffect
            val pause = (System.getenv("SVAGA_TOUR_PAUSE")?.toLongOrNull() ?: 8L) * 1000
            delay(pause)
            listOf(Screen.Profile, Screen.Settings, Screen.Messages, Screen.Integrations).forEach {
                app.go(it)
                delay(pause)
            }
            app.library.keys.firstOrNull()?.let { app.open(Screen.GamePage(it)); delay(pause) }
        }
    }
    LaunchedEffect(app.signedIn) {
        if (app.signedIn) {
            app.refreshAll()
            app.checkUnread()
            var tick = 0
            while (true) {
                delay(60_000)
                app.checkUnread()
                if (++tick % 2 == 0) app.sync()
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        if (!app.signedIn) {
            LoginScreen(app)
        } else {
            Row(Modifier.fillMaxSize()) {
                Sidebar(app)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    EmailConfirmBar(app)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (val s = app.current) {
                        Screen.Catalog -> CatalogScreen(app)
                        Screen.Library -> LibraryScreen(app)
                        Screen.Profile -> ProfileScreen(app)
                        Screen.Achievements -> AchievementsScreen(app)
                        Screen.Settings -> SettingsScreen(app)
                        Screen.Season -> SeasonScreen(app)
                        Screen.Bingo -> BingoScreen(app)
                        Screen.Friends -> FriendsScreen(app)
                        Screen.Events -> EventsScreen(app)
                        is Screen.GamePage -> key(s.id) { GameScreen(app, s.id) }
                        is Screen.User -> key(s.id) { UserScreen(app, s.id) }
                        is Screen.Quest -> key(s.id) { QuestScreen(app, s.id) }
                        is Screen.Predict -> key(s.id) { PredictScreen(app, s.id) }
                        is Screen.ListPage -> key(s.id) { ListPage(app, s.id) }
                        is Screen.SeriesPage -> key(s.id) { SeriesScreen(app, s.id) }
                        Screen.Quiz -> QuizScreen(app)
                        Screen.Wheel -> WheelScreen(app)
                        Screen.Year -> YearScreen(app)
                        Screen.Diary -> DiaryScreen(app)
                        Screen.Holiday -> HolidayScreen(app)
                        Screen.Collection -> CollectionScreen(app)
                        Screen.Lists -> ListsScreen(app)
                        Screen.Notifications -> NotificationsScreen(app)
                        Screen.Comments -> AllCommentsScreen(app)
                        Screen.Messages -> MessagesScreen(app)
                        is Screen.Chat -> key(s.userId) { MessagesScreen(app, s.userId) }
                        Screen.News -> NewsScreen(app)
                        Screen.Integrations -> IntegrationsScreen(app)
                        Screen.Flair -> FlairScreen(app)
                        Screen.Creator -> CreatorScreen(app)
                    }
                    }
                }
            }
        }
        // New Year: a garland along the top and snow (a Canvas takes no clicks)
        if (Festive.on()) {
            Garland(Modifier.align(Alignment.TopCenter))
            if (Festive.snow) Snowfall(Modifier.fillMaxSize())
        }
        app.zoomImage?.let { url ->
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.93f)).clickable { app.zoomImage = null }.padding(24.dp),
                contentAlignment = Alignment.Center) {
                NetImage(url, Modifier.fillMaxSize(), ContentScale.Fit)
                SvButton("✕", { app.zoomImage = null }, Modifier.align(Alignment.TopEnd), kind = BtnKind.Secondary)
            }
        }
        app.toast?.let { t ->
            LaunchedEffect(t) {
                delay(3500)
                app.toast = null
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(24.dp).clip(RoundedCornerShape(12.dp)).background(Panel2).padding(horizontal = 18.dp, vertical = 12.dp)) {
                Body(t, color = Ink, size = 14.sp)
            }
        }
    }
}

@Composable
private fun Sidebar(app: AppState) {
    Column(Modifier.width(232.dp).fillMaxHeight().background(Panel).padding(14.dp)) {
        Box(Modifier.padding(start = 6.dp, top = 6.dp, bottom = 16.dp)) { NetLogo() }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        NavItem(Icons.AutoMirrored.Filled.LibraryBooks, L.t("nav_library"), app.section == Screen.Library) { app.go(Screen.Library) }
        NavItem(Icons.Filled.Search, L.t("nav_home"), app.section == Screen.Catalog) { app.go(Screen.Catalog) }
        NavItem(Icons.Filled.Person, L.t("nav_profile"), app.section == Screen.Profile) { app.go(Screen.Profile) }
        NavItem(Icons.Filled.EmojiEvents, L.t("nav_achievements"), app.section == Screen.Achievements) { app.go(Screen.Achievements) }
        Spacer(Modifier.height(10.dp))
        NavItem(Icons.Filled.Star, L.t("nav_season"), app.section == Screen.Season) { app.go(Screen.Season) }
        NavItem(Icons.Filled.GridView, L.t("nav_bingo"), app.section == Screen.Bingo) { app.go(Screen.Bingo) }
        NavItem(Icons.Filled.Celebration, L.t("nav_events"), app.section == Screen.Events) { app.go(Screen.Events) }
        NavItem(Icons.Filled.People, L.t("nav_friends"), app.section == Screen.Friends) { app.go(Screen.Friends) }
        Spacer(Modifier.height(10.dp))
        NavItem(Icons.Filled.Quiz, L.a("quiz_title"), app.section == Screen.Quiz) { app.go(Screen.Quiz) }
        NavItem(Icons.Filled.Casino, L.a("wheel_title"), app.section == Screen.Wheel) { app.go(Screen.Wheel) }
        NavItem(Icons.Filled.BarChart, L.a("year_title"), app.section == Screen.Year) { app.go(Screen.Year) }
        NavItem(Icons.Filled.CheckCircle, L.a("diary_title"), app.section == Screen.Diary) { app.go(Screen.Diary) }
        if (Festive.calendarOn()) NavItem(Icons.Filled.Celebration, "🎄 " + L.a("ny_title"), app.section == Screen.Holiday) { app.go(Screen.Holiday) }
        NavItem(Icons.Filled.Inventory2, L.a("collection_mine"), app.section == Screen.Collection) { app.go(Screen.Collection) }
        NavItem(Icons.AutoMirrored.Filled.List, L.a("lists_title"), app.section == Screen.Lists) { app.go(Screen.Lists) }
        NavItem(Icons.AutoMirrored.Filled.Chat, L.t("nav_comments"), app.section == Screen.Comments) { app.go(Screen.Comments) }
        NavItem(Icons.Filled.Mail, L.a("chat_title") + if (app.unreadMessages > 0) "  · ${app.unreadMessages}" else "", app.section == Screen.Messages) { app.go(Screen.Messages) }
        NavItem(Icons.Filled.Newspaper, L.a("feed_news"), app.section == Screen.News) { app.go(Screen.News) }
        NavItem(Icons.Filled.Palette, L.t("nav_flair"), app.section == Screen.Flair) { app.go(Screen.Flair) }
        NavItem(Icons.Filled.SportsEsports, L.t("nav_integrations"), app.section == Screen.Integrations) { app.go(Screen.Integrations) }
        if (app.isStaff) NavItem(Icons.Filled.Shield, if (app.isCreator) L.t("nav_creator") else L.a("mod_title"), app.section == Screen.Creator) { app.go(Screen.Creator) }
        Spacer(Modifier.height(10.dp))
        NavItem(Icons.Filled.Notifications, L.t("nav_notifications") + if (app.unread > 0) "  · ${app.unread}" else "", app.section == Screen.Notifications) { app.go(Screen.Notifications) }
        NavItem(Icons.Filled.Settings, L.t("nav_settings"), app.section == Screen.Settings) { app.go(Screen.Settings) }
        }
        Spacer(Modifier.height(8.dp))
        app.profile?.let { p ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { app.go(Screen.Profile) }.pointerHoverIcon(PointerIcon.Hand).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(p.id, p.avatarVersion, p.displayName.ifBlank { p.email }, 36.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Body(p.displayName.ifBlank { p.email }, weight = FontWeight.SemiBold, size = 14.sp, maxLines = 1)
                    Caption(L.t("level", p.level), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun NavItem(icon: ImageVector, text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) Cyan.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) Cyan else Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, color = if (selected) Cyan else Ink, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 15.sp)
    }
}
