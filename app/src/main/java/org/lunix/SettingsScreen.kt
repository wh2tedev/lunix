package org.lunix

import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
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
fun SettingsScreen(name: String, prefs: Prefs, storage: String, installed: Boolean, onDisplayChange: () -> Unit, onDelete: () -> Unit,
                   onBackup: (Uri) -> Unit, onRestore: (Uri) -> Unit, onAbout: () -> Unit) {
    var restoreFrom by remember { mutableStateOf<Uri?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gzip")) {
        if (it != null) onBackup(it)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }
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
        OutlinedButton(onClick = onAbout) { Text("About Lunix") }
        key(revision) {
            SectionCard("Cursor") {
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

            }
            SectionCard("Gestures") {
            Slide(prefs, HoldDelay)
            Slide(prefs, ScrollStep)
            Switcher(prefs, InvertScroll)
            Switcher(prefs, Haptics)
            Switcher(prefs, TapKeyboard)

            }
            SectionCard("Terminal") {
            Slide(prefs, FontSize)
            Slide(prefs, Scrollback)
            Switcher(prefs, VolumeKeys)
            Text("Three-finger tap: select and copy text. Volume up + N: next session.")
            Text("Volume down: Ctrl. Volume up + E: Esc, T: Tab, W A S D: arrows.")
            Switcher(prefs, Welcome)
            var greeting by remember { mutableStateOf(prefs.greeting) }
            OutlinedTextField(greeting, onValueChange = { greeting = it.take(120); prefs.greeting = greeting },
                label = { Text("Welcome message") }, modifier = Modifier.fillMaxWidth())

            }
            SectionCard("Extra keys") {
                Switcher(prefs, ShowExtraKeys)
                Slide(prefs, KeyWidth)
                Slide(prefs, KeyHeight)
                Slide(prefs, KeySpacing)
                ExtraKeysEditor(prefs)
            }
            SectionCard("Display") {
                var palette by remember { mutableIntStateOf(prefs.palette) }
                Text("Color")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Palettes.forEachIndexed { index, name ->
                        if (index < 4 || Build.VERSION.SDK_INT >= 31) FilterChip(palette == index, onClick = {
                            palette = index; prefs.palette = index; onDisplayChange()
                        }, label = { Text(name) })
                    }
                }
            Switcher(prefs, ThemeTerminal)
            Switcher(prefs, Fullscreen, onDisplayChange)
            Switcher(prefs, UseCutout)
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

            }
            SectionCard("Storage") {
            Text("$name uses $storage")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = installed, onClick = { create.launch("lunix-backup.tar.gz") }) { Text("Back up") }
                OutlinedButton(onClick = { open.launch(arrayOf("*/*")) }) { Text("Restore") }
            }
            Text("Backing up or restoring stops the session. Backups are not encrypted.")
            OutlinedButton(enabled = installed, onClick = { confirmDelete = true }) { Text("Delete $name") }

            if (Build.VERSION.SDK_INT >= 30) {
                val context = LocalContext.current
                Switcher(prefs, ShareStorage) {
                    if (prefs.get(ShareStorage) && !Environment.isExternalStorageManager()) context.startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:${context.packageName}")),
                    )
                }
                Text("Needs all files access. Commands in Linux can then change or delete your phone's files.")
            }

            }
            SectionCard("Background") {
                BatteryButton()
            }
            SectionCard("Diagnostics") {
            Diagnostics()

            }
            SectionCard("Reset") {
            OutlinedButton(onClick = { prefs.reset(); onDisplayChange(); revision++ }) { Text("Restore default settings") }
            }
        }
    }
    restoreFrom?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoreFrom = null },
            title = { Text("Restore this backup?") },
            text = { Text("It replaces the current $name system. Only restore backups you made yourself.") },
            confirmButton = { TextButton(onClick = { restoreFrom = null; onRestore(uri) }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { restoreFrom = null }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete $name?") },
        text = { Text("The session stops and all files and packages inside $name are permanently erased.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

/** Collapsible group with a springy expansion and rotating arrow. */
@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(title == "Cursor") }
    val turn by animateFloatAsState(if (open) 180f else 0f, spring(0.5f), label = "arrow")
    val corner by animateDpAsState(if (open) 32.dp else 20.dp, spring(0.7f), label = "corner")
    Surface(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.animateContentSize(spring(0.75f, Spring.StiffnessMediumLow))) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.Default.KeyboardArrowDown, if (open) "Collapse" else "Expand", Modifier.graphicsLayer { rotationZ = turn })
            }
            if (open) Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), content = content)
        }
    }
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
