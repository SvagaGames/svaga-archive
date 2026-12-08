package com.svaga.archive.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The dark palette of the Android app
val Bg = Color(0xFF0A0C11)
val Panel = Color(0xFF14171F)
val Panel2 = Color(0xFF1C2029)
val Stroke = Color(0xFF262B36)
val Ink = Color(0xFFF3F5F9)
val Muted = Color(0xFF9AA3B5)
val Faint = Color(0xFF5B6375)
val Cyan = Color(0xFF3EE0FF)
val Blue = Color(0xFF4F7CFF)
val Green = Color(0xFF3DDC84)
val Amber = Color(0xFFFFB547)
val Red = Color(0xFFFF5A6A)
val Pink = Color(0xFFFF6EA9)
val Purple = Color(0xFFB98BFF)
val Gold = Color(0xFFFFC94D)

private object PixelHolder
val Pixel: FontFamily by lazy {
    runCatching {
        val bytes = PixelHolder::class.java.getResourceAsStream("/fonts/press_start_2p.ttf")!!.use { it.readBytes() }
        FontFamily(Font("press_start_2p", bytes))
    }.getOrDefault(FontFamily.Monospace)
}

fun statusColor(s: String?): Color = when (s) {
    "playing" -> Cyan
    "backlog" -> Blue
    "completed" -> Green
    "dropped" -> Red
    "wont_play" -> Faint
    else -> Muted
}

@Composable
fun SvagaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan, onPrimary = Color(0xFF00222B), secondary = Purple, background = Bg, surface = Panel, onSurface = Ink,
            onBackground = Ink, surfaceVariant = Panel2, outline = Stroke, error = Red,
        ),
        content = content,
    )
}

@Composable
fun Body(
    text: String, modifier: Modifier = Modifier, color: Color = Ink, size: TextUnit = 15.sp, weight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
) = Text(text, modifier, color = color, fontSize = size, fontWeight = weight, maxLines = maxLines, overflow = TextOverflow.Ellipsis, lineHeight = size * 1.35f)

@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = Muted, maxLines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color = color, fontSize = 13.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)

@Composable
fun Title(text: String, modifier: Modifier = Modifier, size: TextUnit = 24.sp) =
    Text(text, modifier, color = Ink, fontSize = size, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier.padding(top = 18.dp, bottom = 8.dp), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)

enum class BtnKind { Primary, Secondary, Danger }

@Composable
fun SvButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: BtnKind = BtnKind.Primary, enabled: Boolean = true,
    busy: Boolean = false, icon: ImageVector? = null, accent: Color = Cyan,
) {
    val shape = RoundedCornerShape(12.dp)
    val bg = when (kind) {
        BtnKind.Primary -> accent
        BtnKind.Secondary -> Panel2
        BtnKind.Danger -> Red.copy(alpha = 0.15f)
    }
    val fg = when (kind) {
        BtnKind.Primary -> Color(0xFF071318)
        BtnKind.Secondary -> Ink
        BtnKind.Danger -> Red
    }
    Row(
        modifier.clip(shape).background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .then(if (kind == BtnKind.Secondary) Modifier.border(1.dp, Stroke, shape) else Modifier)
            .clickable(enabled = enabled && !busy, onClick = onClick).pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = fg, strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, accent: Color = Cyan, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Text(
        text,
        modifier.clip(shape).background(if (selected) accent.copy(alpha = 0.18f) else Panel)
            .border(1.dp, if (selected) accent else Stroke, shape).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        color = if (selected) accent else Ink, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
    )
}

@Composable
fun Pill(text: String, color: Color, filled: Boolean = false) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(50)).background(if (filled) color.copy(alpha = 0.22f) else Color.Transparent)
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
        color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: Dp = 16.dp, border: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.clip(shape).background(Panel).border(1.dp, border ?: Stroke, shape).padding(padding), content = content)
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, password: Boolean = false,
    singleLine: Boolean = true, minLines: Int = 1, onDone: (() -> Unit)? = null, leading: ImageVector? = null,
) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = singleLine, minLines = minLines,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        leadingIcon = leading?.let { { Icon(it, null, tint = Muted) } },
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Cyan, unfocusedBorderColor = Stroke, focusedLabelColor = Cyan, unfocusedLabelColor = Muted,
            cursorColor = Cyan, focusedTextColor = Ink, unfocusedTextColor = Ink, focusedContainerColor = Panel, unfocusedContainerColor = Panel,
        ),
    )
}

@Composable
fun ProgressLine(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(Panel2)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Cyan) }
}

@Composable
fun ErrorBox(text: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Body(text, color = Muted)
        Spacer(Modifier.height(12.dp))
        SvButton(L.t("retry"), onRetry, kind = BtnKind.Secondary)
    }
}

@Composable
fun Empty(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) { Body(text, color = Muted) }
}

/** Error text for an exception from the API. */
fun errorText(e: Throwable): String = when ((e as? ApiException)?.code) {
    "network" -> L.t("err_network")
    "invalid_credentials" -> L.t("err_login")
    "email_taken" -> L.t("err_taken")
    "weak_password", "invalid_password" -> L.t("err_password")
    "banned" -> L.t("err_banned")
    "too_soon" -> L.a("ec_wait")
    "invalid_code" -> L.a("err_reset_code")
    null -> L.t("err_generic", e.message ?: e::class.simpleName ?: "?")
    else -> L.t("err_generic", (e as ApiException).code)
}

/** Game cover with a placeholder; shows the name on hover-less fallbacks. */
@Composable
fun Cover(url: String?, name: String, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    val shape = RoundedCornerShape(corner)
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(Panel2, Panel))), contentAlignment = Alignment.Center) {
        if (url == null) {
            Text(name.take(2).uppercase(), color = Faint, fontSize = 22.sp, fontWeight = FontWeight.Black)
        } else {
            NetImage(url, Modifier.fillMaxSize(), ContentScale.Crop) {
                Text(name.take(2).uppercase(), color = Faint, fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
fun Avatar(userId: String, version: Int, name: String, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Cyan, Purple))), contentAlignment = Alignment.Center) {
        val letter = @Composable { Text(name.take(1).uppercase().ifBlank { "?" }, color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Black) }
        if (version > 0) NetImage(avatarUrl(userId, version), Modifier.fillMaxSize(), ContentScale.Crop, letter) else letter()
    }
}

/** Grid tile for a game: cover, name, year, and the library status badge. */
@Composable
fun GameTile(g: Game, lib: LibraryItem?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(if (hover) Panel2 else Color.Transparent).hoverable(src)
            .clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(6.dp),
    ) {
        Box {
            Cover(g.cover, g.name, Modifier.fillMaxWidth().aspectRatio(3f / 4f))
            if (lib?.status != null) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(8.dp))
                        .background(statusColor(lib.status).copy(alpha = 0.92f)).padding(horizontal = 7.dp, vertical = 2.dp),
                ) { Text(statusName(lib.status), color = Color(0xFF071318), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
            if (lib?.rating != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xCC000000))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) { Text("★ ${lib.rating}", color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(g.name, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(lineHeight = 17.sp))
        Caption(listOfNotNull(g.year?.toString(), g.platforms.firstOrNull()).joinToString(" · "), maxLines = 1)
    }
}

/** Thin outline used for the sidebar selection. */
val selectedBorder = BorderStroke(1.dp, Cyan)
