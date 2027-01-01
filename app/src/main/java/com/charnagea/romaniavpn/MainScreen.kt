package com.charnagea.romaniavpn

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A line of feedback under the buttons. */
data class Note(val text: String, val isError: Boolean)

private val Night = Color(0xFF0E1420)
private val Panel = Color(0xFF1A2334)
private val Ink = Color(0xFFEAF0FA)
private val Soft = Color(0xFFA3B0C7)
private val Dim = Color(0xFF34415A)
private val Blue = Color(0xFF4C82FF)
private val Yellow = Color(0xFFFFCF33)
private val Red = Color(0xFFF0485B)
private val ErrorText = Color(0xFFFF9AA5)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue, onPrimary = Color.White, background = Night, onBackground = Ink, surface = Night, onSurface = Ink,
        ),
        content = content,
    )
}

@Composable
fun MainScreen(
    status: Status,
    server: Server?,
    note: Note?,
    onToggle: () -> Unit,
    onPickFile: () -> Unit,
    onOpenProton: () -> Unit,
    onOpenVpnSettings: () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(Night).safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 420.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (server == null) Setup(note, onPickFile, onOpenProton)
            else Control(status, server, note, onToggle, onPickFile, onOpenVpnSettings)
        }
    }
}

@Composable
private fun Setup(note: Note?, onPickFile: () -> Unit, onOpenProton: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text("Add a Romanian server", color = Ink, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("You do this once. It takes a free Proton VPN account.", color = Soft, fontSize = 16.sp, lineHeight = 23.sp)
        Spacer(Modifier.height(28.dp))
        Step(1, Blue, "Sign in to Proton and scroll to WireGuard configuration.")
        Step(2, Yellow, "Choose Android, then a free server whose name starts with RO.")
        Step(3, Red, "Create and download the file, then come back and choose it here.")
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onOpenProton,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text("Open Proton", fontSize = 16.sp, fontWeight = FontWeight.Medium) }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onPickFile,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = Ink),
        ) { Text("Choose the file", fontSize = 16.sp, fontWeight = FontWeight.Medium) }
        NoteText(note, TextAlign.Start)
    }
}

@Composable
private fun Step(number: Int, color: Color, text: String) {
    Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.Top) {
        Text("$number", color = color, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.widthIn(min = 28.dp))
        Text(text, color = Ink, fontSize = 16.sp, lineHeight = 24.sp)
    }
}

@Composable
private fun Control(
    status: Status,
    server: Server,
    note: Note?,
    onToggle: () -> Unit,
    onPickFile: () -> Unit,
    onOpenVpnSettings: () -> Unit,
) {
    PowerRing(status, onToggle)
    Spacer(Modifier.height(36.dp))

    val (headline, detail) = describe(status)
    Column(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(headline, color = Ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        val isAddress = status is Status.On && status.seen?.country == "RO"
        Text(
            detail,
            color = Soft,
            fontSize = if (isAddress) 17.sp else 16.sp,
            lineHeight = 23.sp,
            fontFamily = if (isAddress) FontFamily.Monospace else FontFamily.Default,
            textAlign = TextAlign.Center,
        )
    }
    Spacer(Modifier.height(36.dp))

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Server", color = Soft, fontSize = 13.sp)
            Text(server.label ?: "From your file", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
        TextButton(onClick = onPickFile) { Text("Change", color = Ink, fontSize = 15.sp) }
    }
    NoteText(note, TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onOpenVpnSettings) { Text("Keep it always on", color = Soft, fontSize = 15.sp) }
}

/** One big button. Its ring lights up in three colours only when traffic really leaves through the server. */
@Composable
private fun PowerRing(status: Status, onToggle: () -> Unit) {
    val warning = status is Status.NoAnswer || (status is Status.On && status.seen?.country.let { it != null && it != "RO" })
    val lit = status is Status.On || status is Status.Connecting
    val a by animateColorAsState(if (warning) Yellow else if (lit) Blue else Dim, tween(400), label = "a")
    val b by animateColorAsState(if (warning || lit) Yellow else Dim, tween(400), label = "b")
    val c by animateColorAsState(if (warning) Yellow else if (lit) Red else Dim, tween(400), label = "c")

    val turn = if (status is Status.Connecting) {
        rememberInfiniteTransition(label = "turn").animateFloat(
            0f, 360f, infiniteRepeatable(tween(1_600, easing = LinearEasing)), label = "angle",
        ).value
    } else 0f

    Box(
        Modifier.size(228.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val width = 14.dp.toPx()
            val inset = width / 2 + 4.dp.toPx()
            val box = Size(size.width - 2 * inset, size.height - 2 * inset)
            listOf(a, b, c).forEachIndexed { i, color ->
                // Each colour gets a third of the ring. The round ends need a wider gap than they seem to.
                drawArc(color, 99f + turn + i * 120f, 102f, false, Offset(inset, inset), box, style = Stroke(width, cap = StrokeCap.Round))
            }
        }
        Text(
            when (status) {
                is Status.On, Status.NoAnswer -> "Turn off"
                Status.Connecting -> "Cancel"
                is Status.Failed -> "Try again"
                Status.Off -> "Connect"
            },
            color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun NoteText(note: Note?, align: TextAlign) {
    if (note == null) return
    Text(
        note.text,
        color = if (note.isError) ErrorText else Soft,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        textAlign = align,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}
