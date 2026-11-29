package org.lunix

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun UpdateSection() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context.applicationContext) }
    var automatic by remember { mutableStateOf(prefs.get(AutoCheck)) }
    var confirm by remember { mutableStateOf<Release?>(null) }

    fun start(release: Release) {
        if (context.packageManager.canRequestPackageInstalls()) Updater.install(context, release)
        else {
            Updater.message = "Allow Lunix to install apps, then tap Download and install again."
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                )
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { Updater.check(context) }, enabled = !Updater.busy) { Text("Check for updates") }
        if (Updater.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (Updater.message.isNotEmpty()) Text(Updater.message)
        Updater.available?.let { release ->
            if (release.notes.isNotBlank()) Text(release.notes.trim(), style = MaterialTheme.typography.bodySmall)
            Button(enabled = !Updater.busy, onClick = {
                if (Sessions.list.isEmpty()) start(release) else confirm = release
            }) { Text("Download and install") }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(AutoCheck.label, Modifier.weight(1f))
            Switch(automatic, onCheckedChange = { automatic = it; prefs.set(AutoCheck, it) })
        }
    }
    confirm?.let { release ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Update Lunix?") },
            text = { Text("Installing the update closes all open Linux sessions. Save your work first.") },
            confirmButton = { TextButton(onClick = { confirm = null; start(release) }) { Text("Continue") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}
