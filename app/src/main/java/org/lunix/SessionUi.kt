package org.lunix

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun DistroPicker(selected: Distro, enabled: Boolean, onSelect: (Distro) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Distros.forEach { distro ->
            FilterChip(distro == selected, { onSelect(distro) }, { Text(distro.shortName) }, enabled = enabled)
        }
    }
}

/** Open sessions of every distribution, plus a button to add one for the selected distribution. */
@Composable
fun SessionList(
    enabled: Boolean, onOpen: (LinuxSession) -> Unit, onClose: (LinuxSession) -> Unit,
    onRestart: (LinuxSession) -> Unit, onNew: (() -> Unit)?,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Sessions.list.forEach { session ->
            Surface(onClick = { onOpen(session) }, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(session.title, Modifier.weight(1f))
                    IconButton({ onRestart(session) }, enabled = enabled) { Icon(Icons.Default.Refresh, "Restart ${session.title}") }
                    IconButton({ onClose(session) }) { Icon(Icons.Default.Close, "Close ${session.title}") }
                }
            }
        }
        if (onNew != null && Sessions.list.isNotEmpty()) {
            OutlinedButton(onNew, Modifier.fillMaxWidth(), enabled = enabled && Sessions.list.size < MAX_SESSIONS) { Text("New session") }
        }
    }
}
