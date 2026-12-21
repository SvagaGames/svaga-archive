package com.svaga.archive

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.File

@Composable
fun StorageDownloadButton(vm: AppViewModel, gameId: Int) {
    if (!vm.loggedIn) return

    key(vm.userId, gameId) {
        StorageDownloadContent(vm, gameId)
    }
}

@Composable
private fun StorageDownloadContent(
    vm: AppViewModel,
    gameId: Int,
    suppliedFiles: List<StorageFile>? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = vm.userId

    var availability by remember {
        mutableStateOf(StorageAvailability())
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var pendingFile by remember { mutableStateOf<File?>(null) }
    var pendingInfo by remember { mutableStateOf<StorageFile?>(null) }

    LaunchedEffect(owner, gameId, suppliedFiles) {
        availability = StorageAvailability()

        try {
            if (vm.api.storageAccess()) {
                availability = if (suppliedFiles != null) {
                    StorageAvailability(
                        available = suppliedFiles.isNotEmpty(),
                        files = suppliedFiles,
                    )
                } else {
                    vm.api.storageAvailability(gameId)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            availability = StorageAvailability()
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val source = pendingFile
        val info = pendingInfo

        scope.launch {
            try {
                if (uri != null && source != null && info != null) {
                    check(vm.loggedIn && vm.userId == owner)
                    StorageFileSaver.save(context, source, uri, info)
                    message = "Игра успешно сохранена"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Ошибка сохранения файла"
            } finally {
                source?.delete()
                pendingFile = null
                pendingInfo = null
                busy = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFile?.delete()
        }
    }

    if (!availability.available) return

    Column(
        Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Svaga Storage", color = Ink)

        availability.files.forEach { file ->
            Text("${file.title} · ${file.platform}", color = Ink)
            Text(
                "${StorageFormat.language(file.language)} · ${file.region} · ZIP · ${StorageFormat.size(file.size)}",
                color = Muted
            )

            Button(
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    message = ""
                    scope.launch {
                        var temp: File? = null
                        try {
                            val target = File.createTempFile(
                                "svaga-storage-", ".zip", context.cacheDir
                            )
                            temp = target
                            pendingFile = target
                            vm.api.storageDownload(file, target)
                            ensureActive()
                            check(vm.loggedIn && vm.userId == owner)
                            pendingInfo = file
                            saveLauncher.launch("${file.storageId}.zip")
                        } catch (e: CancellationException) {
                            temp?.delete()
                            throw e
                        } catch (_: Exception) {
                            temp?.delete()
                            pendingFile = null
                            pendingInfo = null
                            busy = false
                            message = "Не удалось скачать игру"
                        }
                    }
                }
            ) {
                Text(if (busy) "Загрузка..." else "Скачать")
            }
        }

        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (message.isNotBlank()) {
            Text(message, color = Ink)
        }
    }
}


@Composable
internal fun StoragePrivateDownloadButtons(
    vm: AppViewModel,
    libraryId: String,
    versions: List<StorageLibraryVersion>,
) {
    if (!vm.loggedIn) return

    val files = remember(versions) {
        StorageLibraryPresentation.sortedVersions(versions)
            .filter { it.downloadEnabled && it.verified }
            .map { it.toDownloadFile() }
    }

    key(vm.userId, libraryId) {
        StorageDownloadContent(
            vm = vm,
            gameId = 0,
            suppliedFiles = files,
        )
    }
}
