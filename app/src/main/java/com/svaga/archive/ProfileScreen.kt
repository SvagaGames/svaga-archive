package com.svaga.archive

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter
import java.util.Locale

// ======================= shared profile parts =======================

/** Big profile header: ringed avatar, name, level, "since" line. */
@Composable
private fun ProfileHeader(
    userId: String,
    avatarVersion: Int,
    name: String,
    createdAt: String,
    level: Int,
    creator: Boolean,
    frame: String = "none",
    background: String = "none",
    badge: String? = null,
    onAvatar: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(24.dp)).profileBackground(background)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FramedAvatar(userId, avatarVersion, name, 112.dp, frame, Modifier.then(if (onAvatar != null) Modifier.clickable(onClick = onAvatar) else Modifier))
            if (onAvatar != null) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(34.dp).background(AccentBrush, CircleShape).border(3.dp, Bg, CircleShape).clickable(onClick = onAvatar),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Edit, null, tint = Color(0xFF071018), modifier = Modifier.size(16.dp)) }
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 30.sp, modifier = Modifier.weight(1f, fill = false))
                NickBadge(badge, 22.sp)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(stringResource(R.string.level_n, level), Cyan)
                if (creator) {
                    Spacer(Modifier.width(6.dp))
                    Pill(stringResource(R.string.creator_badge), Amber)
                }
            }
            Spacer(Modifier.height(6.dp))
            Caption(levelName(level), maxLines = 1)
            val since = parseInstant(createdAt)?.year
            if (since != null) Caption(stringResource(R.string.profile_since_year, since), maxLines = 1)
        }
    }
}

@Composable
private fun NumbersRow(items: List<Pair<String, String>>) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)) {
        items.forEach { (v, l) -> StatNumber(v, l, Modifier.weight(1f)) }
    }
}

@Composable
private fun LevelBar(level: Int, sp: Int, from: Int, to: Int) {
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body(levelName(level), Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 1)
            Text(stringResource(R.string.level_progress, sp, to), color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        ProgressLine(if (to > from) (sp - from).toFloat() / (to - from) else 1f, Cyan)
    }
}

/** Achievement badge for the horizontal row on profiles. */
@Composable
fun AchBadge(code: String, tier: Int, modifier: Modifier = Modifier, secret: Boolean = false) {
    Column(modifier.width(100.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AchievementArt(code, if (secret) 0 else tier, unlocked = true, size = 84.dp)
        Spacer(Modifier.height(6.dp))
        Text(achTitle(code), color = Ink, fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 15.sp)
    }
}

@Composable
private fun StatusGrid(library: Collection<LibraryItem>, onOpen: ((String) -> Unit)?) {
    val keys = listOf("backlog", "playing", "completed", "dropped")
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        keys.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { k ->
                    StatusTile(
                        k, library.count { it.status == k },
                        Modifier.weight(1f),
                        onClick = onOpen?.let { f -> { f(k) } },
                    )
                }
            }
        }
    }
}

/** "16 нояб  [cover] Game · status" rows of the latest library changes. */
@Composable
private fun EventsList(items: List<LibraryItem>, vm: AppViewModel, nav: Nav) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale(Lang.code)) }
    items.forEach { item ->
        val g = vm.gamesCache[item.gameId]
        Row(
            Modifier.fillMaxWidth().clickable { nav.game(item.gameId) }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(parseInstant(item.updatedAt)?.format(fmt) ?: "", color = Muted, fontSize = 14.sp, modifier = Modifier.width(64.dp))
            Cover(g?.cover, Modifier.width(48.dp).aspectRatio(0.75f), RoundedCornerShape(10.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Body(g?.name ?: "#${item.gameId}", size = 15.sp, weight = FontWeight.SemiBold, maxLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    item.status?.let { StatusPill(it, filled = false) }
                    if (item.favorite) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.Favorite, null, tint = Pink, modifier = Modifier.size(14.dp))
                    }
                }
            }
            item.rating?.let { StarBadge(it.toString(), color = Cyan) }
        }
    }
}

/** Library changes and friends / comments / likes together, newest first. */
@Composable
private fun MixedEvents(lib: List<LibraryItem>, social: List<MyEvent>, vm: AppViewModel, nav: Nav) {
    val all = remember(lib, social) {
        (lib.map { (parseInstant(it.updatedAt)?.toInstant()?.toEpochMilli() ?: 0L) to (it as Any) } +
            social.map { (parseInstant(it.at)?.toInstant()?.toEpochMilli() ?: 0L) to (it as Any) })
            .sortedByDescending { it.first }.take(8).map { it.second }
    }
    all.forEach { x ->
        when (x) {
            is LibraryItem -> EventsList(listOf(x), vm, nav)
            is MyEvent -> SocialEventRow(x, vm, nav)
        }
    }
}

@Composable
private fun SocialEventRow(e: MyEvent, vm: AppViewModel, nav: Nav) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale(Lang.code)) }
    val game = e.gameId?.let { vm.gamesCache[it] }
    val gameName = game?.name ?: e.gameId?.let { "#$it" } ?: ""
    val (icon, title) = when (e.kind) {
        "friend" -> "👥" to stringResource(R.string.myev_friend, e.name ?: "")
        "comment" -> "💬" to stringResource(R.string.myev_comment, gameName)
        "news_comment" -> "💬" to stringResource(R.string.myev_news_comment, e.name ?: "")
        "like_comment" -> "❤️" to stringResource(R.string.myev_like_comment, e.name ?: "", gameName)
        "like_list" -> "❤️" to stringResource(R.string.myev_like_list, e.name ?: "")
        "like_news" -> "❤️" to stringResource(R.string.myev_like_news, e.name ?: "")
        else -> "•" to e.kind
    }
    val open: () -> Unit = {
        when (e.kind) {
            "friend" -> e.userId?.let { nav.user(it) }
            "comment", "like_comment" -> e.gameId?.let { nav.game(it) }
            "news_comment", "like_news" -> e.ref?.let { nav.go(Routes.news(it)) }
            "like_list" -> e.ref?.let { nav.go(Routes.list(it)) }
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(parseInstant(e.at)?.format(fmt) ?: "", color = Muted, fontSize = 14.sp, modifier = Modifier.width(64.dp))
        if (game != null && (e.kind == "comment" || e.kind == "like_comment")) {
            Cover(game.cover, Modifier.width(48.dp).aspectRatio(0.75f), RoundedCornerShape(10.dp))
        } else {
            Box(Modifier.width(48.dp).aspectRatio(0.75f).clip(RoundedCornerShape(10.dp)).background(Panel2), contentAlignment = Alignment.Center) {
                Text(icon, fontSize = 20.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(title, size = 15.sp, weight = FontWeight.SemiBold, maxLines = 2)
            e.text?.takeIf { it.isNotBlank() }?.let { Caption("«$it»", maxLines = 2) }
        }
    }
}

// ======================= my profile =======================

@Composable
fun ProfileScreen(vm: AppViewModel, nav: Nav, standalone: Boolean, openLibrary: (String) -> Unit = {}) {
    LaunchedEffect(Unit) {
        vm.loadProfile()
        vm.loadAchievements()
        vm.loadMyComments()
        vm.loadActivity()
        vm.loadPlaytime()
        vm.extras.loadRa()
    }
    var share by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) vm.uploadAvatar(uri) }
    val name = vm.displayName.ifBlank { vm.email }
    val ach = vm.ach
    val lib = vm.library.values.filter { it.status != null || it.favorite }
    val got = ach?.items.orEmpty().filter { it.tier > 0 }
    val shownAch = (got.filter { it.featured } + got.filter { !it.featured }.sortedByDescending { it.unlockedAt ?: "" }).take(12)
    val activeDays = vm.activity?.count { it.count > 0 }

    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (standalone) IconBtn(Icons.AutoMirrored.Filled.ArrowBack, nav::back)
            else IconBtn(Icons.Filled.Notifications, { nav.go(Routes.NOTIFICATIONS) }, badge = vm.unread)
            Spacer(Modifier.weight(1f))
            IconBtn(Icons.Filled.Face, { nav.go(Routes.COSMETICS) })
            Spacer(Modifier.width(8.dp))
            IconBtn(Icons.Filled.Share, { share = true })
            Spacer(Modifier.width(8.dp))
            IconBtn(Icons.Filled.Settings, { nav.go(Routes.SETTINGS) })
        }
        LaunchedEffect(Unit) { vm.flair.loadCosmetics() }
        val cos = vm.flair.cos
        ProfileHeader(
            vm.userId, vm.avatarVersion, name, vm.createdAt, ach?.level ?: vm.level, vm.role == "creator",
            frame = cos?.frame ?: "none", background = cos?.background ?: "none", badge = cos?.badge,
        ) { picker.launch("image/*") }
        vm.profileError?.let { Body(stringResource(it), Modifier.padding(horizontal = 20.dp), color = Red) }
        NumbersRow(
            listOf(
                compact(lib.size) to stringResource(R.string.num_games),
                compact(lib.count { it.status == "completed" }) to stringResource(R.string.num_completed),
                (vm.playSeconds?.let { hours(it) } ?: "—") to stringResource(R.string.num_hours),
                (activeDays?.let { compact(it) } ?: compact(ach?.stats?.get("rated") ?: 0)) to
                    stringResource(if (activeDays != null) R.string.num_days else R.string.num_rated),
            ),
        )
        LevelBar(ach?.level ?: vm.level, ach?.sp ?: vm.sp, ach?.levelFrom ?: 0, ach?.levelTo ?: 100)

        Spacer(Modifier.height(12.dp))
        SectionHeader(stringResource(R.string.ach_title), count = got.size, onMore = { nav.go(Routes.ACHIEVEMENTS) })
        if (shownAch.isEmpty()) {
            Caption(stringResource(R.string.ach_none), Modifier.padding(horizontal = 16.dp))
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(shownAch, key = { it.code }) { a -> AchBadge(a.code, a.tier, Modifier.clickable { nav.go(Routes.ACHIEVEMENTS) }, secret = a.secret) }
            }
        }

        val days = vm.activity
        if (days != null) {
            Spacer(Modifier.height(12.dp))
            SectionHeader(stringResource(R.string.activity_title), onMore = { nav.go(Routes.STATS) })
            ActivityHeatmap(days)
        }

        Spacer(Modifier.height(12.dp))
        SectionHeader(stringResource(R.string.section_status), trailing = {
            vm.playSeconds?.let { s ->
                Text(
                    stringResource(R.string.hours_short, hours(s)),
                    color = Cyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.border(1.dp, Cyan.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        })
        StatusGrid(lib, onOpen = openLibrary)

        val recent = lib.sortedByDescending { it.updatedAt }.take(8)
        if (recent.isNotEmpty() || vm.myEvents.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionHeader(stringResource(R.string.my_events), onMore = { openLibrary("all") })
            MixedEvents(recent, vm.myEvents, vm, nav)
        }

        val raState = vm.extras.ra
        if (raState?.linked == true) {
            Spacer(Modifier.height(12.dp))
            RaProfileCard(raState, onClick = { nav.go(Routes.RA) })
        }

        Spacer(Modifier.height(12.dp))
        SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), padding = 0.dp) {
            SettingRow(Icons.Filled.Star, stringResource(R.string.board_title), onClick = { nav.go(Routes.LEADERBOARD) })
            Divider1()
            SettingRow(Icons.Filled.ThumbUp, stringResource(R.string.cs_title), onClick = { nav.go(Routes.COMMUNITY_STATS) })
            Divider1()
            SettingRow(Icons.Filled.Star, stringResource(R.string.levels_title), subtitle = stringResource(R.string.levels_row_hint), onClick = { nav.go(Routes.LEVELS) })
            Divider1()
            SettingRow(Icons.Filled.Home, stringResource(R.string.collection_mine), onClick = { nav.go(Routes.COLLECTION) })
            Divider1(Modifier.padding(start = 64.dp))
            SettingRow(Icons.Filled.Menu, stringResource(R.string.lists_mine), onClick = { nav.go(Routes.LISTS) })
            Divider1()
            SettingRow(Icons.Filled.Favorite, stringResource(R.string.people_friends), value = vm.friends.friends.size.toString(), onClick = { nav.go(Routes.PEOPLE) })
            Divider1()
            SettingRow(Icons.Filled.Edit, stringResource(R.string.my_comments_title), value = vm.myComments.size.toString(), onClick = { nav.go(Routes.MY_COMMENTS) })
            Divider1()
            SettingRow(Icons.Filled.Star, stringResource(R.string.stats_title), onClick = { nav.go(Routes.STATS) })
            Divider1()
            SettingRow(androidx.compose.material.icons.Icons.Filled.DateRange, stringResource(R.string.year_title), onClick = { nav.go(Routes.YEAR) })
            SettingRow(androidx.compose.material.icons.Icons.Filled.CheckCircle, stringResource(R.string.diary_title), onClick = { nav.go(Routes.DIARY) })
            Divider1()
            SettingRow(Icons.Filled.Star, stringResource(R.string.ev_ach_profile_title), onClick = { nav.go(Routes.EVENT_ACH) })
        }
        Spacer(Modifier.height(if (standalone) 24.dp else BottomBarSpace))
    }
    if (share) ShareDialog(stringResource(R.string.share_profile_text) + " " + DOWNLOAD_PAGE, { share = false }) { ProfileShareCard(vm) }
}

@Composable
fun MyCommentsScreen(vm: AppViewModel, nav: Nav) {
    LaunchedEffect(Unit) { vm.loadMyComments() }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.my_comments_title), nav::back)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (vm.myComments.isEmpty()) item { EmptyState(stringResource(R.string.my_comments_empty)) }
            items(vm.myComments, key = { it.id }) { c ->
                CommentCard(c, true, { vm.toggleLike(c) }, { vm.deleteComment(c) }, onOpenGame = { nav.game(c.gameId) })
            }
        }
    }
}

// ======================= other players =======================

@Composable
fun UserProfileScreen(vm: AppViewModel, id: String, nav: Nav) {
    LaunchedEffect(id) {
        vm.loadProfileOf(id)
        vm.loadActivityOf(id)
    }
    var libTab by rememberSaveable { mutableStateOf("all") }
    val prof = vm.viewedProfile
    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            IconBtn(Icons.AutoMirrored.Filled.ArrowBack, nav::back)
        }
        if (prof == null || prof.person.id != id) {
            LoadingBox()
            return@Column
        }
        val p = prof.person
        ProfileHeader(p.id, p.avatarVersion, p.name, p.createdAt, prof.level, p.creator, frame = prof.frame, background = prof.background, badge = prof.badge)
        val lib = prof.library
        NumbersRow(
            listOf(
                compact(p.library) to stringResource(R.string.num_games),
                compact(p.completed) to stringResource(R.string.num_completed),
                compact(prof.achievements) to stringResource(R.string.num_achievements),
                compact(lib?.count { it.rating != null } ?: 0) to stringResource(R.string.num_rated),
            ),
        )
        UserSocialRow(vm, prof, nav)
        if (p.id != vm.userId) CompatCard(vm, nav, p.id)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when (p.relation) {
                "none" -> SvButton(stringResource(R.string.friend_add), { vm.friendAction(p.id, "add") }, Modifier.weight(1f))
                "outgoing" -> SvButton(stringResource(R.string.friend_cancel), { vm.friendAction(p.id, "remove") }, Modifier.weight(1f), kind = BtnKind.Secondary)
                "incoming" -> {
                    SvButton(stringResource(R.string.friend_accept), { vm.friendAction(p.id, "accept") }, Modifier.weight(1f))
                    SvButton(stringResource(R.string.friend_decline), { vm.friendAction(p.id, "remove") }, Modifier.weight(1f), kind = BtnKind.Danger)
                }
                "friends" -> {
                    SvButton(stringResource(R.string.chat_write), { nav.go(Routes.chat(p.id)) }, Modifier.weight(1f))
                    SvButton(stringResource(R.string.friend_remove), { vm.friendAction(p.id, "remove") }, Modifier.weight(1f), kind = BtnKind.Danger)
                }
                else -> {}
            }
        }
        Spacer(Modifier.height(12.dp))
        LevelBar(prof.level, prof.sp, prof.levelFrom, prof.levelTo)
        SvButton(stringResource(R.string.lists_of_player), { nav.go(Routes.userLists(id)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), kind = BtnKind.Secondary, icon = Icons.Filled.Menu)
        if (prof.featured.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionHeader(stringResource(R.string.ach_title), count = prof.achievements)
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(prof.featured, key = { it.code }) { a -> AchBadge(a.code, a.tier) }
            }
        }
        val days = vm.viewedActivity
        if (!days.isNullOrEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionHeader(stringResource(R.string.activity_title))
            ActivityHeatmap(days)
        }
        Spacer(Modifier.height(12.dp))
        SectionHeader(stringResource(R.string.tab_library), count = lib?.size)
        if (lib == null) {
            EmptyState(stringResource(R.string.user_library_hidden))
        } else if (lib.isEmpty()) {
            EmptyState(stringResource(R.string.library_empty))
        } else {
            StatusGrid(lib, onOpen = { libTab = it })
            Spacer(Modifier.height(8.dp))
            ChipRow {
                listOf("all", "playing", "backlog", "completed", "dropped", "fav").forEach { k ->
                    SvChip(statusLabel(k), libTab == k, { libTab = k }, accent = statusColor(k), icon = if (k == "all") null else statusIcon(k))
                }
            }
            val shown = lib.filter {
                when (libTab) {
                    "all" -> true
                    "fav" -> it.favorite
                    else -> it.status == libTab
                }
            }.sortedByDescending { it.updatedAt }.take(60)
            Spacer(Modifier.height(8.dp))
            shown.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { item ->
                        val g = vm.gamesCache[item.gameId]
                        Box(Modifier.weight(1f)) {
                            if (g != null) PosterCard(g, { nav.game(item.gameId) }, status = item.status, myRating = item.rating)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (vm.viewedComments.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionHeader(stringResource(R.string.comments_title), count = vm.viewedComments.size)
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                vm.viewedComments.forEach { c ->
                    CommentCard(
                        c,
                        canDelete = vm.role == "creator",
                        onLike = { vm.toggleLike(c) },
                        onDelete = { vm.deleteComment(c) },
                        onOpenGame = { nav.game(c.gameId) },
                        onReport = { vm.reportComment(c.id) },
                    )
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}


/** Friends of the player, friends in common and when they were last here. Tapping the count opens their friends. */
@Composable
private fun UserSocialRow(vm: AppViewModel, prof: PublicProfile, nav: Nav) {
    var showFriends by remember { mutableStateOf(false) }
    val seen = when (prof.lastSeen) {
        "today" -> R.string.seen_today; "week" -> R.string.seen_week; "month" -> R.string.seen_month; "long" -> R.string.seen_long; else -> null
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.user_friends_n, prof.friendsCount), color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(enabled = prof.friendsCount > 0) { vm.loadUserFriends(prof.person.id); showFriends = true }.padding(vertical = 4.dp),
            )
            if (seen != null && prof.person.id != vm.userId) {
                Text("  ·  " + stringResource(seen), color = Muted, fontSize = 13.sp)
            }
        }
        if (prof.mutualFriends.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                prof.mutualFriends.take(6).forEach { f ->
                    Box(Modifier.padding(end = 4.dp).clickable { nav.user(f.id) }) { Avatar(f.id, f.avatarVersion, f.name, 28.dp) }
                }
                Spacer(Modifier.width(6.dp))
                Caption(
                    stringResource(R.string.people_mutual, prof.person.mutual.coerceAtLeast(prof.mutualFriends.size)) + ": " +
                        prof.mutualFriends.take(3).joinToString(", ") { it.name },
                    maxLines = 1,
                )
            }
        }
    }
    if (showFriends) {
        androidx.compose.ui.window.Dialog({ showFriends = false }) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(18.dp)).background(Panel)) {
                Text(stringResource(R.string.user_friends_title, prof.person.name), color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                val list = vm.viewedFriends
                if (list == null) LoadingBox() else LazyColumn {
                    items(list, key = { it.id }) { f ->
                        PersonRow(f, { showFriends = false; nav.user(f.id) }, { vm.friendAction(f.id, it) })
                    }
                }
            }
        }
    }
}
