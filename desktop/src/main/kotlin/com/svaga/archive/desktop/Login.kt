package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(app: AppState) {
    var tab by remember { mutableIntStateOf(0) }
    Box(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF14233A), Bg), radius = 1400f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(520.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            NetLogo()
            Spacer(Modifier.height(18.dp))
            Title(L.t("login_title"), size = 26.sp)
            Spacer(Modifier.height(6.dp))
            Body(L.t("login_sub"), color = Muted, size = 14.sp)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(L.t("login_phone"), tab == 0, { tab = 0 })
                Chip(L.t("login_email"), tab == 1, { tab = 1 })
                Chip(L.t("login_register"), tab == 2, { tab = 2 })
            }
            Spacer(Modifier.height(16.dp))
            Card(Modifier.fillMaxWidth(), padding = 22.dp) {
                when (tab) {
                    0 -> PhoneLogin(app)
                    1 -> EmailLogin(app, register = false)
                    else -> EmailLogin(app, register = true)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Русский", L.ru, { L.set("ru") })
                Chip("English", !L.ru, { L.set("en") })
            }
        }
    }
}

@Composable
fun NetLogo() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource("icon.png"), null, Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)),
        )
        Spacer(Modifier.width(14.dp))
        Column {
            Text("SVAGA", color = Cyan, fontFamily = Pixel, fontSize = 20.sp)
            Text("ARCHIVE", color = Ink, fontFamily = Pixel, fontSize = 12.sp)
        }
    }
}

/** The PC shows a code; the player confirms it on the phone; we poll until the session arrives. */
@Composable
private fun PhoneLogin(app: AppState) {
    var code by remember { mutableStateOf<DeviceCode?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var expired by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var bot by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { bot = runCatching { app.api.telegramBot() }.getOrNull() }
    LaunchedEffect(attempt) {
        code = null
        error = null
        expired = false
        val c = try {
            app.api.deviceStart()
        } catch (e: Exception) {
            error = errorText(e)
            return@LaunchedEffect
        }
        code = c
        val until = System.currentTimeMillis() + c.expiresIn * 1000L
        while (System.currentTimeMillis() < until) {
            delay(c.interval * 1000L)
            val st = runCatching { app.api.devicePoll(c.pollToken) }.getOrElse { e ->
                if ((e as? ApiException)?.code == "banned") { error = errorText(e); return@LaunchedEffect }
                "pending"
            }
            when (st) {
                "ok" -> { app.onSignedIn(); return@LaunchedEffect }
                "expired" -> break
            }
        }
        expired = true
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Body(L.t("phone_steps"), size = 14.sp)
        Spacer(Modifier.height(18.dp))
        val c = code
        when {
            error != null -> {
                Body(error!!, color = Red)
                Spacer(Modifier.height(10.dp))
                SvButton(L.t("retry"), { attempt++ }, kind = BtnKind.Secondary)
            }
            expired -> {
                Body(L.t("phone_expired"), color = Amber)
                Spacer(Modifier.height(10.dp))
                SvButton(L.t("phone_new"), { attempt++ })
            }
            c == null -> CircularProgressIndicator(color = Cyan)
            else -> {
                SelectionContainer {
                    Text(
                        c.code,
                        Modifier.clip(RoundedCornerShape(16.dp)).background(Panel2).border(2.dp, Cyan, RoundedCornerShape(16.dp))
                            .padding(horizontal = 28.dp, vertical = 16.dp),
                        color = Cyan, fontSize = 40.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, letterSpacing = 4.sp,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Muted, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Caption(L.t("phone_waiting"))
                }
                bot?.let { b ->
                    Spacer(Modifier.height(14.dp))
                    SvButton("✈ " + L.t("tg_confirm"), { browse("https://t.me/$b?start=login_${c.code.replace("-", "")}") }, kind = BtnKind.Secondary)
                    Spacer(Modifier.height(6.dp))
                    Caption(L.t("tg_confirm_hint"), maxLines = 2)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Caption(L.t("phone_hint"), maxLines = 3)
    }
}

@Composable
private fun EmailLogin(app: AppState, register: Boolean) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nick by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val submit: () -> Unit = {
        if (!busy && email.isNotBlank() && password.isNotBlank()) {
            busy = true
            error = null
            scope.launch {
                try {
                    if (register) app.api.register(email, password, nick) else app.api.login(email, password)
                    app.onSignedIn()
                } catch (e: Exception) {
                    error = errorText(e)
                } finally {
                    busy = false
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(email, { email = it; error = null }, L.t("email"), leading = Icons.Filled.Email)
        Field(password, { password = it; error = null }, L.t("password"), password = true, leading = Icons.Filled.Lock, onDone = { submit() })
        if (register) Field(nick, { nick = it.take(40) }, L.t("nick"), leading = Icons.Filled.Person, onDone = { submit() })
        error?.let { Body(it, color = Red, size = 14.sp) }
        SvButton(L.t(if (register) "sign_up" else "sign_in"), { submit() }, Modifier.fillMaxWidth(), busy = busy,
            enabled = email.isNotBlank() && password.isNotBlank())
        if (register) Caption(L.t("err_password"), Modifier.fillMaxWidth(), maxLines = 2)
    }
}
