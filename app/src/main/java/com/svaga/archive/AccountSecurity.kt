package com.svaga.archive

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class AccountSecurityStatus(val email: String?, val emailVerified: Boolean,
    val hasPassword: Boolean, val mailOn: Boolean, val canDelete: Boolean)

data class ActiveIdSession(val id: String, val startedAt: String, val refreshedAt: String,
    val expiresAt: String, val legacy: Boolean, val current: Boolean)
internal val activeSessionId = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
internal fun parseActiveIdSessions(response: org.json.JSONObject): List<ActiveIdSession> {
    val items = response.optJSONArray("items") ?: throw ApiException("invalid_response", 0)
    val ids = mutableSetOf<String>()
    var currentCount = 0
    return (0 until items.length()).map { i ->
        val row = items.optJSONObject(i) ?: throw ApiException("invalid_response", 0)
        val id = row.opt("id") as? String ?: throw ApiException("invalid_response", 0)
        val current = row.opt("current") as? Boolean ?: throw ApiException("invalid_response", 0)
        val legacy = row.opt("legacy") as? Boolean ?: throw ApiException("invalid_response", 0)
        if (!activeSessionId.matches(id) || !ids.add(id.lowercase(java.util.Locale.ROOT)) ||
            (current && (legacy || ++currentCount > 1))) throw ApiException("invalid_response", 0)
        fun date(key: String): String {
            val value = row.opt(key) as? String ?: throw ApiException("invalid_response", 0)
            try { java.time.Instant.parse(value) } catch (_: Exception) { throw ApiException("invalid_response", 0) }
            return value
        }
        ActiveIdSession(id, date("startedAt"), date("refreshedAt"), date("expiresAt"), legacy, current)
    }
}

private fun accountText(ru: String, en: String) = if (isRussian()) ru else en
private fun validAccountPassword(value: String) =
    value.length >= 8 && value.toByteArray(Charsets.UTF_8).size <= 72

@Composable
private fun SecurityField(label: String, value: String, set: (String) -> Unit, enabled: Boolean, secret: Boolean = false) {
    OutlinedTextField(value = value, onValueChange = set, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
}

@Composable
private fun ActiveSessionsCard(vm: AppViewModel) {
    val identity = vm.api.sessionIdentity()
    val scope = rememberCoroutineScope()
    var items by remember(identity) { mutableStateOf<List<ActiveIdSession>?>(null) }
    var selected by remember(identity) { mutableStateOf<ActiveIdSession?>(null) }
    var busy by remember(identity) { mutableStateOf(false) }
    var error by remember(identity) { mutableStateOf("") }
    var message by remember(identity) { mutableStateOf("") }
    fun active() = identity != null && vm.api.sessionIdentity() == identity
    fun run(work: suspend () -> Unit) {
        if (busy || !active()) return
        busy = true; error = ""; message = ""
        scope.launch {
            try { work() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (active()) {
                    selected = null; items = null
                    error = if ((e as? ApiException)?.http == 404)
                        accountText("Список недоступен или сессия уже завершена. Обновите список.", "List unavailable or session already ended. Refresh the list.")
                    else accountText("Нет подтверждения сервера. Обновите список.", "Server confirmation unavailable. Refresh the list.")
                }
            } finally { if (active()) busy = false }
        }
    }
    suspend fun reload() {
        val rows = vm.api.activeSessions()
        if (active()) { items = rows; selected = null }
    }
    fun date(value: String) = runCatching {
        val locale = if (accountText("ru", "en") == "ru") java.util.Locale.forLanguageTag("ru-RU") else java.util.Locale.US
        java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM)
            .withLocale(locale).withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.parse(value))
    }.getOrDefault(value)
    Text(accountText("Активные сессии Svaga ID", "Active Svaga ID sessions"),
        style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 8.dp))
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(accountText("Общие сессии Svaga ID. Завершение входа не удаляет библиотеку и прогресс. Названия устройств пока недоступны.",
                "Shared Svaga ID sessions. Ending a session does not delete library or progress. Device names are not available yet."))
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            if (message.isNotBlank()) Text(message)
            OutlinedButton(onClick = { run { reload() } }, enabled = !busy) {
                Text(if (items == null) accountText("Показать сессии", "Show sessions") else accountText("Обновить список", "Refresh list"))
            }
            val rows = items
            val canRevoke = rows?.any { it.current } == true
            if (rows?.isEmpty() == true) Text(accountText("Активных сессий нет.", "No active sessions."))
            if (rows != null && !canRevoke) Text(accountText("Текущий вход не определён. Войдите заново для управления сессиями.", "Current session unknown. Sign in again to manage sessions."))
            rows.orEmpty().forEach { row ->
                HorizontalDivider()
                Text((if (row.current) accountText("Текущая сессия", "Current session") else accountText("Сессия", "Session")) +
                    " · " + row.id.takeLast(8) + if (row.legacy) accountText(" · старый формат", " · legacy") else "")
                Text(accountText("Вход: ", "Signed in: ") + date(row.startedAt))
                Text(accountText("Обновление токена: ", "Token refreshed: ") + date(row.refreshedAt))
                Text(accountText("Истекает: ", "Expires: ") + date(row.expiresAt))
                if (!row.current && canRevoke) OutlinedButton(onClick = { selected = row }, enabled = !busy) {
                    Text(accountText("Завершить сессию", "End session"))
                }
            }
        }
    }
    selected?.let { row ->
        AlertDialog(onDismissRequest = { if (!busy) selected = null },
            title = { Text(accountText("Завершить сессию?", "End session?")) },
            text = { Text(accountText("На другом устройстве потребуется повторный вход.", "The other device will need to sign in again.")) },
            confirmButton = { TextButton(enabled = !busy, onClick = { run {
                if (active() && items?.any { it.current } == true && items?.any { it.id == row.id && !it.current } == true) {
                    vm.api.revokeSession(row.id)
                    if (active()) {
                        items = null; selected = null
                        message = accountText("Сессия завершена.", "Session ended.")
                        reload()
                    }
                }
            } }) { Text(accountText("Подтвердить", "Confirm")) } },
            dismissButton = { TextButton(enabled = !busy, onClick = { selected = null }) { Text(accountText("Отмена", "Cancel")) } })
    }
}

@Composable
fun AccountSecurityCard(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<AccountSecurityStatus?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var sentTo by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    fun reset(next: String = "") {
        mode = next; sentTo = ""; code = ""; current = ""; password = ""; repeat = ""; confirmation = ""
        message = ""; error = ""
    }
    suspend fun reload() {
        val result = vm.api.accountSecurity()
        status = result
        email = result.email.orEmpty()
    }
    fun run(work: suspend () -> Unit) {
        if (busy) return
        busy = true; error = ""; message = ""
        scope.launch {
            try { work() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                error = when ((e as? ApiException)?.code) {
                    "invalid_credentials" -> accountText("Неверный текущий пароль.", "Incorrect current password.")
                    "invalid_code" -> accountText("Неверный или просроченный код.", "Invalid or expired code.")
                    "email_taken" -> accountText("Почта уже используется.", "Email is already in use.")
                    "too_soon" -> accountText("Подождите перед повторной отправкой.", "Wait before requesting another code.")
                    else -> accountText("Не удалось выполнить действие. Попробуйте позже.", "Unable to complete action. Try again later.")
                }
            } finally { busy = false }
        }
    }
    LaunchedEffect(vm.userId) { run { reload() } }
    Text(accountText("Безопасность Svaga ID", "Svaga ID security"),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 8.dp))
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            if (message.isNotBlank()) Text(message)
            val st = status
            if (st == null) {
                OutlinedButton(onClick = { run { reload() } }, enabled = !busy) { Text(accountText("Обновить состояние", "Retry")) }
            } else {
                Text(if (st.emailVerified) accountText("Почта подтверждена: ", "Verified email: ") + st.email.orEmpty()
                    else accountText("Почта не подтверждена", "Email not verified"))
                if (!st.emailVerified) {
                    OutlinedButton(onClick = { reset("email") }, enabled = !busy && st.mailOn) {
                        Text(accountText("Привязать почту", "Link email"))
                    }
                    if (!st.mailOn) Text(accountText("Отправка писем недоступна.", "Email delivery unavailable."))
                }
                if (st.hasPassword || st.emailVerified) {
                    OutlinedButton(onClick = { reset("password") }, enabled = !busy) {
                        Text(if (st.hasPassword) accountText("Сменить пароль", "Change password") else accountText("Установить пароль", "Set password"))
                    }
                }
                if (st.canDelete) {
                    OutlinedButton(onClick = { reset("delete") }, enabled = !busy) {
                        Text(accountText("Удалить аккаунт", "Delete account"), color = MaterialTheme.colorScheme.error)
                    }
                }
                if (mode == "email") {
                    SecurityField(accountText("Адрес почты", "Email address"), email, { email = it; sentTo = ""; code = "" }, !busy)
                    if (st.hasPassword) SecurityField(accountText("Текущий пароль", "Current password"), current, { current = it }, !busy, true)
                    Button(onClick = { run {
                        vm.api.emailLinkSend(email, current)
                        sentTo = email.trim(); current = ""
                        message = accountText("Код отправлен (15 минут).", "Code sent (15 minutes).")
                    } }, enabled = !busy && email.isNotBlank() && (!st.hasPassword || current.isNotEmpty())) {
                        Text(accountText("Отправить код", "Send code"))
                    }
                    if (sentTo.isNotBlank()) {
                        SecurityField(accountText("Код из письма", "Email code"), code, { code = it.filter { ch -> ch in '0'..'9' }.take(6) }, !busy)
                        Button(onClick = { run {
                            vm.api.emailLinkConfirm(sentTo, code)
                            reset(); reload(); vm.loadProfile(); vm.loadIdentities()
                            message = accountText("Почта привязана.", "Email linked.")
                        } }, enabled = !busy && code.length == 6) { Text(accountText("Подтвердить почту", "Verify email")) }
                    }
                }
                if (mode == "password") {
                    if (st.hasPassword) SecurityField(accountText("Текущий пароль", "Current password"), current, { current = it }, !busy, true)
                    SecurityField(accountText("Новый пароль", "New password"), password, { password = it }, !busy, true)
                    SecurityField(accountText("Повторите пароль", "Repeat password"), repeat, { repeat = it }, !busy, true)
                    Text(accountText("Не менее 8 символов (до 72 байт). После сохранения войдите снова.", "At least 8 characters (up to 72 bytes). Sign in again after saving."))
                    val pending = vm.pendingCount > 0
                    if (pending) Text(accountText("Дождитесь синхронизации библиотеки.", "Wait for library sync."))
                    Button(onClick = { run {
                        if (vm.offlineStore.pending().isNotEmpty() || vm.offlineStore.pendingHours().isNotEmpty()) {
                            message = accountText("Дождитесь синхронизации библиотеки.", "Wait for library sync.")
                        } else {
                            if (st.hasPassword) vm.api.passwordChange(current, password) else vm.api.passwordSet(password)
                            reset(); vm.forgetLocal()
                        }
                    } }, enabled = !busy && !pending && validAccountPassword(password) && password == repeat && (!st.hasPassword || current.isNotEmpty())) {
                        Text(accountText("Сохранить пароль", "Save password"))
                    }
                }
                if (mode == "delete") {
                    Text(accountText("Удаление необратимо: будет удалён общий Svaga ID и связанные данные, включая Svaga Archive и Svaga Life. Введите DELETE для подтверждения.",
                        "This permanently deletes your shared Svaga ID and associated data, including Svaga Archive and Svaga Life. Type DELETE to confirm."),
                        color = MaterialTheme.colorScheme.error)
                    if (st.hasPassword) SecurityField(accountText("Текущий пароль", "Current password"), current, { current = it }, !busy, true)
                    SecurityField("DELETE", confirmation, { confirmation = it }, !busy)
                    Button(onClick = { run {
                        vm.api.deleteAccount(current)
                        reset(); vm.forgetLocal(deleted = true)
                    } }, enabled = !busy && confirmation == "DELETE" && (!st.hasPassword || current.isNotEmpty()),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                        Text(accountText("Удалить навсегда", "Delete permanently"))
                    }
                }
                if (mode.isNotEmpty()) OutlinedButton(onClick = { reset() }, enabled = !busy) { Text(accountText("Отмена", "Cancel")) }
            }
        }
    }
    ActiveSessionsCard(vm)
}
