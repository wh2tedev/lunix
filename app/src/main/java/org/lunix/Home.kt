package org.lunix

import android.content.Context
import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Palettes = listOf("Aurora", "Violet", "Coral", "Ocean", "Wallpaper")

fun lunixColors(context: Context, palette: Int): ColorScheme {
    if (palette == 4 && Build.VERSION.SDK_INT >= 31) return dynamicDarkColorScheme(context)
    val (accent, container, back) = when (palette) {
        1 -> Triple(0xFFD3BBFF, 0xFF44307A, 0xFF15121D)
        2 -> Triple(0xFFFFB4A1, 0xFF73342A, 0xFF1B1210)
        3 -> Triple(0xFF9FCAFF, 0xFF16497A, 0xFF0F151D)
        else -> Triple(0xFF7FE7D0, 0xFF0B5045, 0xFF0D1715)
    }.let { Triple(Color(it.first), Color(it.second), Color(it.third)) }
    val raised = lerp(back, accent, 0.09f)
    return darkColorScheme(
        primary = accent, onPrimary = back, primaryContainer = container, secondaryContainer = container,
        background = back, surface = back, surfaceVariant = raised, surfaceContainer = raised,
        surfaceContainerHigh = raised, surfaceContainerHighest = lerp(back, accent, 0.14f),
    )
}

/** A button that squashes and morphs from a pill to a rounded square while pressed. */
@Composable
fun ExpressiveButton(
    label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, tonal: Boolean = false, spin: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bounce = spring<Float>(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)
    val corner by animateDpAsState(if (pressed) 12.dp else 32.dp, spring(0.6f), label = "corner")
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, bounce, label = "scale")
    val turn by animateFloatAsState(if (pressed && spin) 120f else 0f, bounce, label = "turn")
    val colors = if (tonal) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors()
    Button(
        onClick, modifier.heightIn(min = 60.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        enabled = enabled, shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        colors = colors, interactionSource = source,
    ) {
        Icon(icon, null, Modifier.graphicsLayer { rotationZ = turn })
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Floating moon with twinkling stars: outline, crescent or full according to the state. */
@Composable
private fun Moon(installed: Boolean, running: Boolean, label: String) {
    val loop = rememberInfiniteTransition(label = "sky")
    val float by loop.animateFloat(-1f, 1f, infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "float")
    val twinkle by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "twinkle")
    val phase by animateFloatAsState(if (running) 2f else if (installed) 0.55f else 0f, spring(0.8f, 60f), label = "phase")
    val accent = MaterialTheme.colorScheme.primary
    val night = MaterialTheme.colorScheme.background
    Canvas(Modifier.size(180.dp).semantics { contentDescription = label }) {
        val radius = size.minDimension * 0.30f
        val middle = center + Offset(0f, float * 5.dp.toPx())
        drawCircle(accent.copy(alpha = 0.07f + 0.04f * twinkle), radius * 1.55f, middle)
        drawCircle(accent.copy(alpha = 0.10f), radius * 1.25f, middle)
        listOf(0.12f to 0.2f, 0.86f to 0.14f, 0.9f to 0.72f, 0.16f to 0.82f).forEachIndexed { i, (x, y) ->
            val glow = if (i % 2 == 0) twinkle else 1f - twinkle
            drawCircle(accent.copy(alpha = 0.25f + 0.65f * glow), (1.5f + 2f * glow).dp.toPx(), Offset(size.width * x, size.height * y))
        }
        val disc = Path().apply { addOval(Rect(middle, radius)) }
        if (!installed && !running) drawPath(disc, accent, style = Stroke(3.dp.toPx()))
        else {
            // The shadow disc slides away as the moon fills.
            val shadow = Path().apply { addOval(Rect(middle + Offset(radius * phase, -radius * phase * 0.5f), radius)) }
            drawPath(Path.combine(PathOperation.Difference, disc, shadow), accent)
            if (running) drawCircle(night.copy(alpha = 0.14f), radius * 0.2f, middle + Offset(-radius * 0.3f, -radius * 0.2f))
        }
    }
}

@Composable
fun HomeScreen(
    distro: String, installed: Boolean, running: Boolean, busy: Boolean, status: String,
    onPrimary: () -> Unit, onRestart: () -> Unit, onStop: () -> Unit, onSettings: () -> Unit,
) {
    val state = if (running) "Session running" else if (installed) "Ready to start" else "Not installed"
    val entrance = remember { MutableTransitionState(false).apply { targetState = true } }

    val hero: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Moon(installed, running, state)
            Text("Lunix", fontSize = 52.sp, fontWeight = FontWeight.Black)
            Text("$distro on ARM64", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val actions: @Composable () -> Unit = {
        AnimatedVisibility(
            entrance,
            enter = fadeIn(tween(400)) + slideInVertically(spring(0.7f, Spring.StiffnessLow)) { it / 3 },
        ) {
            Column(
                Modifier.widthIn(max = 380.dp).animateContentSize(spring(0.7f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                    AnimatedContent(state, label = "state") { Text(it, Modifier.padding(20.dp, 8.dp)) }
                }
                ExpressiveButton(
                    if (!installed) "Install Ubuntu" else if (running) "Open terminal" else "Start session",
                    if (installed) Icons.Default.PlayArrow else Icons.Default.KeyboardArrowDown,
                    onPrimary, Modifier.fillMaxWidth(), enabled = !busy,
                )
                AnimatedVisibility(running, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ExpressiveButton("Restart", Icons.Default.Refresh, onRestart, Modifier.weight(1f), !busy, true, true)
                        ExpressiveButton("Stop", Icons.Default.Close, onStop, Modifier.weight(1f), !busy, true)
                    }
                }
                ExpressiveButton("Settings", Icons.Default.Settings, onSettings, Modifier.fillMaxWidth(), !busy, true, true)
                AnimatedVisibility(busy) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (status.isNotEmpty()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
            // Two equal panes, each centered and independently scrollable.
            listOf(hero, actions).forEach { pane ->
                Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = height).padding(20.dp),
                    contentAlignment = Alignment.Center) { pane() }
            }
        } else Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
        ) { hero(); actions() }
    }
}
