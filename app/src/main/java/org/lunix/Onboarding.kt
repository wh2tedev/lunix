package org.lunix

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun unrestricted(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** Asks Android to stop limiting Lunix in the background. Some vendors add limits of their own. */
@SuppressLint("BatteryLife")
@Composable
fun BatteryButton() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(unrestricted(context)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        allowed = unrestricted(context)
    }
    if (allowed) Text("Battery optimization is off for Lunix.", color = MaterialTheme.colorScheme.primary)
    else OutlinedButton(onClick = {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        runCatching { request.launch(intent) }
    }) { Text("Allow background activity") }
}

private val Pages = listOf(
    "Welcome to Lunix" to "Ubuntu and Debian on your phone, without root. Programs run on the Android kernel; this is not a virtual machine.",
    "Your finger is the mouse" to "It works like a laptop touchpad.\nDrag: move\nTap: click, tap twice: double click\nTap, then drag: select or drag\nTwo-finger tap: right click, swipe: scroll\nThree-finger tap: paste selection\nFour-finger tap: show or hide the keyboard",
    "Keyboard" to "Four-finger tap shows or hides the keyboard. Back returns home.\nVolume down is Ctrl. Volume up + N switches sessions.\nExtra keys can be added in Settings.",
    "Keep sessions alive" to "Android may close background apps to save battery. You can let Lunix keep running. This uses more battery while sessions are open.",
)

@Composable
fun Onboarding(onDone: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    BackHandler(page > 0) { page-- }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(
            page, Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(0.8f, Spring.StiffnessLow)) { it * direction } + fadeIn())
                    .togetherWith(slideOutHorizontally { -it * direction / 2 } + fadeOut())
            },
            label = "page",
        ) { index ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Moon(installed = index > 0, running = index == Pages.lastIndex, label = "Moon")
                Text(Pages[index].first, fontSize = 28.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                Text(Pages[index].second, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (index == Pages.lastIndex) BatteryButton()
            }
        }
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pages.indices.forEach { index ->
                val width by animateDpAsState(if (index == page) 28.dp else 8.dp, spring(0.6f), label = "dot")
                Surface(Modifier.size(width.coerceAtLeast(0.dp), 8.dp), shape = MaterialTheme.shapes.small,
                    color = if (index == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant) {}
            }
        }
        ExpressiveButton(
            if (page == Pages.lastIndex) "Get started" else "Next", Icons.Default.PlayArrow,
            { if (page == Pages.lastIndex) onDone() else page++ }, Modifier.widthIn(max = 380.dp).fillMaxWidth(),
        )
        TextButton(onDone) { Text("Skip") }
    }
}
