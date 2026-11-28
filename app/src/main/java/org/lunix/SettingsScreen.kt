package org.lunix

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsScreen(prefs: Prefs, storage: String, installed: Boolean, onDisplayChange: () -> Unit, onDelete: () -> Unit) {
    // Bumping the revision rebuilds the controls after a reset.
    var revision by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            message = if (prefs.importCursor(uri)) "" else "That file is not a supported image."
            revision++
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text("Settings", fontSize = 32.sp)
        key(revision) {
            Section("Cursor")
            val image = remember { prefs.cursorBitmap() }
            if (image != null) Image(image.asImageBitmap(), "Custom cursor", Modifier.size(48.dp))
            else Text("Using the built-in arrow")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { picker.launch("image/*") }) { Text("Choose image") }
                OutlinedButton(onClick = { prefs.cursorFile.delete(); revision++ }) { Text("Use arrow") }
            }
            Text("A PNG with a transparent background works best.")
            if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
            Slide(prefs, CursorSize)
            Slide(prefs, CursorSpeed)
            if (image != null) { Slide(prefs, HotspotX); Slide(prefs, HotspotY) }

            Section("Gestures")
            Slide(prefs, HoldDelay)
            Slide(prefs, ScrollStep)
            Switcher(prefs, InvertScroll)
            Switcher(prefs, Haptics)

            Section("Terminal")
            Slide(prefs, FontSize)
            Slide(prefs, Scrollback)
            Switcher(prefs, VolumeKeys)
            Text("Three-finger tap: select and copy text.")
            Text("Volume down: Ctrl. Volume up + E: Esc, T: Tab, W A S D: arrows.")
            Switcher(prefs, Welcome)
            var greeting by remember { mutableStateOf(prefs.greeting) }
            OutlinedTextField(greeting, onValueChange = { greeting = it.take(120); prefs.greeting = greeting },
                label = { Text("Welcome message") }, modifier = Modifier.fillMaxWidth())

            Section("Display")
            Switcher(prefs, Fullscreen, onDisplayChange)
            Switcher(prefs, KeepScreenOn)
            var orientation by remember { mutableIntStateOf(prefs.orientation) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Values of ActivityInfo.SCREEN_ORIENTATION_*.
                listOf(-1 to "Auto", 7 to "Portrait", 6 to "Landscape").forEach { (value, label) ->
                    FilterChip(orientation == value, onClick = {
                        orientation = value; prefs.orientation = value; onDisplayChange()
                    }, label = { Text(label) })
                }
            }

            Section("Storage")
            Text("Ubuntu uses $storage")
            OutlinedButton(enabled = installed, onClick = { confirmDelete = true }) { Text("Delete Ubuntu") }

            if (Build.VERSION.SDK_INT >= 30) {
                val context = LocalContext.current
                Switcher(prefs, ShareStorage) {
                    if (prefs.get(ShareStorage) && !Environment.isExternalStorageManager()) context.startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:${context.packageName}")),
                    )
                }
                Text("Needs all files access. Commands in Ubuntu can then change or delete your phone's files.")
            }

            Section("Diagnostics")
            Diagnostics()

            Section("Reset")
            OutlinedButton(onClick = { prefs.reset(); onDisplayChange(); revision++ }) { Text("Restore default settings") }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete Ubuntu?") },
        text = { Text("The session stops and all files and packages inside Ubuntu are permanently erased.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 24.dp, bottom = 12.dp))
    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Slide(prefs: Prefs, setting: Range) {
    var value by remember { mutableFloatStateOf(prefs.get(setting)) }
    val shown = if (setting.max > 10f) "%.0f".format(value) else "%.2f".format(value)
    Text("${setting.label}: $shown${setting.unit}", Modifier.padding(top = 8.dp))
    Slider(value, onValueChange = { value = it }, onValueChangeFinished = { prefs.set(setting, value) },
        valueRange = setting.min..setting.max)
}

@Composable
private fun Switcher(prefs: Prefs, setting: Toggle, onChange: () -> Unit = {}) {
    var on by remember { mutableStateOf(prefs.get(setting)) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(setting.label, Modifier.weight(1f))
        Switch(on, onCheckedChange = { on = it; prefs.set(setting, it); onChange() })
    }
}
