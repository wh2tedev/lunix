package org.lunix

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF151936)
private val Moonlight = Color(0xFFF2E3A6)
private val Dusk = Color(0xFF272D57)
private val Haze = Color(0xFFB4BADF)

val LunixColors = darkColorScheme(
    primary = Moonlight, onPrimary = Night, background = Night, surface = Night,
    onBackground = Color(0xFFEDEEFA), onSurface = Color(0xFFEDEEFA), onSurfaceVariant = Haze,
    surfaceVariant = Dusk, surfaceContainerHigh = Dusk, secondaryContainer = Dusk, outline = Color(0xFF6C74A8),
)

/** The moon shows the state: outline when not installed, crescent when ready, full when running. */
@Composable
private fun Moon(installed: Boolean, running: Boolean, label: String) {
    Canvas(Modifier.size(128.dp).semantics { contentDescription = label }) {
        val radius = size.minDimension / 2 - 4.dp.toPx()
        val disc = Path().apply { addOval(Rect(center, radius)) }
        when {
            running -> {
                drawPath(disc, Moonlight)
                drawCircle(Night.copy(alpha = 0.12f), radius * 0.2f, center + Offset(-radius * 0.3f, -radius * 0.25f))
                drawCircle(Night.copy(alpha = 0.12f), radius * 0.13f, center + Offset(radius * 0.35f, radius * 0.3f))
            }
            installed -> {
                val shadow = Path().apply { addOval(Rect(center + Offset(radius * 0.55f, -radius * 0.3f), radius)) }
                drawPath(Path.combine(PathOperation.Difference, disc, shadow), Moonlight)
            }
            else -> drawPath(disc, Haze, style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
fun HomeScreen(
    distro: String, installed: Boolean, running: Boolean, busy: Boolean, status: String,
    onPrimary: () -> Unit, onRestart: () -> Unit, onStop: () -> Unit, onSettings: () -> Unit,
) {
    val state = if (running) "Session running" else if (installed) "Ready to start" else "Not installed"
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Moon(installed, running, state)
            Text("Lunix", fontSize = 44.sp, fontWeight = FontWeight.Light, letterSpacing = 4.sp)
            Text(state, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text("$distro on ARM64", color = Haze)
            Button(onClick = onPrimary, enabled = !busy, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(if (!installed) "Install Ubuntu" else if (running) "Open terminal" else "Start session")
            }
            if (running) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onRestart, Modifier.weight(1f), enabled = !busy) { Text("Restart") }
                OutlinedButton(onStop, Modifier.weight(1f), enabled = !busy) { Text("Stop") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status.isNotEmpty()) Text(status, color = Haze)
            TextButton(onSettings, enabled = !busy) { Text("Settings") }
        }
    }
}
