package com.svaga.archive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun StorageLibraryScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
) {
    if (!vm.loggedIn) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    key(vm.userId) {
        StorageLibraryContent(vm, onBack)
    }
}

@Composable
private fun StorageLibraryContent(
    vm: AppViewModel,
    onBack: () -> Unit,
) {
    val owner = vm.userId
    val scope = rememberCoroutineScope()

    var authorized by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(true) }

    var stats by remember {
        mutableStateOf<StorageLibraryStats?>(null)
    }

    var query by remember { mutableStateOf("") }

    var filter by remember {
        mutableStateOf(StorageLibraryFilter.ALL)
    }

    var games by remember {
        mutableStateOf<List<StorageLibraryGame>>(emptyList())
    }

    var total by remember { mutableStateOf(0) }
    var nextOffset by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }

    var selected by remember {
        mutableStateOf<String?>(null)
    }

    var details by remember {
        mutableStateOf<StorageLibraryDetails?>(null)
    }

    var detailLoading by remember { mutableStateOf(false) }

    LaunchedEffect(owner, refresh) {
        checking = true

        try {
            authorized = vm.api.storageAccess()

            if (authorized) {
                stats = vm.api.storageLibraryStats()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            authorized = false
            error = "Не удалось подключиться к хранилищу"
        } finally {
            checking = false
        }
    }

    LaunchedEffect(owner, authorized, query, filter, refresh) {
        games = emptyList()
        nextOffset = 0
        hasMore = false
        total = 0

        if (!authorized) return@LaunchedEffect

        loading = true
        error = ""

        try {
            delay(300)

            val page = vm.api.storageLibraryPage(
                query = query,
                filter = filter,
            )

            check(vm.loggedIn && vm.userId == owner)

            games = page.items
            total = page.total
            nextOffset = page.nextOffset
            hasMore = page.hasMore
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Не удалось загрузить коллекцию"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(owner, selected, authorized) {
        details = null

        val id = selected ?: return@LaunchedEffect

        if (!authorized) return@LaunchedEffect

        detailLoading = true
        error = ""

        try {
            val result = vm.api.storageLibraryDetails(id)

            check(vm.loggedIn && vm.userId == owner)
            check(result.game.libraryId == id)

            details = result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Не удалось открыть карточку"
        } finally {
            detailLoading = false
        }
    }

    BackHandler {
        if (selected != null) {
            selected = null
            details = null
            error = ""
        } else {
            onBack()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(
                onClick = {
                    if (selected != null) {
                        selected = null
                        details = null
                        error = ""
                    } else {
                        onBack()
                    }
                }
            ) {
                Text("Назад")
            }

            TextButton(
                onClick = {
                    selected = null
                    details = null
                    refresh++
                },
                enabled = !checking,
            ) {
                Text("Обновить")
            }
        }

        Text(
            "Svaga Storage",
            color = Ink,
            fontSize = 26.sp,
        )

        Text(
            "Личная коллекция NES",
            color = Muted,
        )

        if (checking) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }

        if (!authorized) {
            Text(
                error.ifBlank { "Хранилище недоступно" },
                color = Ink,
            )
            return@Column
        }

        if (selected != null) {

            if (detailLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            if (error.isNotBlank()) {
                Text(error, color = Ink)
            }

            val item = details

            if (item != null) {
                StorageLibraryDetailsContent(vm, item)
            }

            return@Column
        }

        stats?.let { data ->
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Архивов: ${data.totalArchives}")
                    Text("Карточек: ${data.totalGroups}")
                    Text("Доступно: ${data.availableArchives}")
                    Text("Ожидают: ${data.pendingArchives}")
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(120) },
            label = { Text("Поиск игр") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StorageLibraryFilter.values().forEach { option ->
                FilterChip(
                    selected = filter == option,
                    onClick = { filter = option },
                    label = { Text(option.label) },
                )
            }
        }

        Text("Найдено: $total", color = Muted)

        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        if (error.isNotBlank()) {
            Text(error, color = Ink)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = games,
                key = { it.libraryId },
            ) { game ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selected = game.libraryId
                        }
                ) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(game.title, fontSize = 16.sp)

                        Text(
                            StorageLibraryPresentation.languageLabel(
                                game.languages
                            )
                        )

                        Text(
                            "Доступно: ${game.availableVersions}" +
                                " из ${game.versionCount}"
                        )
                    }
                }
            }

            if (hasMore) {
                item {
                    Button(
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val requestedQuery = query
                            val requestedFilter = filter
                            val requestedOffset = nextOffset

                            loading = true

                            scope.launch {
                                try {
                                    val page =
                                        vm.api.storageLibraryPage(
                                            query = requestedQuery,
                                            filter = requestedFilter,
                                            offset = requestedOffset,
                                        )

                                    check(vm.loggedIn && vm.userId == owner)

                                    if (
                                        query == requestedQuery &&
                                        filter == requestedFilter &&
                                        nextOffset == requestedOffset
                                    ) {
                                        games = (games + page.items)
                                            .distinctBy { it.libraryId }

                                        total = page.total
                                        nextOffset = page.nextOffset
                                        hasMore = page.hasMore
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    error = "Ошибка загрузки страницы"
                                } finally {
                                    loading = false
                                }
                            }
                        },
                    ) {
                        Text("Загрузить ещё")
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageLibraryDetailsContent(
    vm: AppViewModel,
    details: StorageLibraryDetails,
) {
    val game = details.game

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                game.title,
                color = Ink,
                fontSize = 22.sp,
            )

            Text(
                "Версий: ${game.versionCount}",
                color = Muted,
            )
        }

        items(
            StorageLibraryPresentation.sortedVersions(
                details.versions
            ),
            key = { it.storageId },
        ) { version ->
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(version.title)

                    Text(
                        StorageLibraryPresentation.languageLabel(
                            version.languages
                        )
                    )

                    Text(StorageFormat.size(version.size))

                    Text(
                        StorageLibraryPresentation.statusLabel(
                            version.status
                        )
                    )

                    version.flags.forEach { flag ->
                        Text(
                            StorageLibraryPresentation.qualityLabel(flag)
                        )
                    }
                }
            }
        }

        item {
            StoragePrivateDownloadButtons(
                vm = vm,
                libraryId = game.libraryId,
                versions = details.versions,
            )
        }
    }
}
