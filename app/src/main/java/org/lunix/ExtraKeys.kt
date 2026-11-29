package org.lunix

import android.view.KeyEvent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.terminal.KeyHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Optional row with a latching Ctrl key and arrow keys that repeat while held. */
@Composable
fun ExtraKeys(client: TerminalClient) {
    var control by remember { mutableStateOf(client.stickyControl) }
    Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Key("Ctrl", control, repeat = false) {
            control = !control
            client.stickyControl = control
        }
        listOf(
            "←" to KeyEvent.KEYCODE_DPAD_LEFT, "↑" to KeyEvent.KEYCODE_DPAD_UP,
            "↓" to KeyEvent.KEYCODE_DPAD_DOWN, "→" to KeyEvent.KEYCODE_DPAD_RIGHT,
        ).forEach { (label, code) ->
            Key(label, active = false, repeat = true) {
                client.view?.handleKeyCode(code, if (client.stickyControl) KeyHandler.KEYMOD_CTRL else 0)
            }
        }
    }
}

@Composable
private fun RowScope.Key(label: String, active: Boolean, repeat: Boolean, action: () -> Unit) {
    val current by rememberUpdatedState(action)
    var pressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Surface(
        Modifier.weight(1f).height(44.dp).pointerInput(Unit) {
            detectTapGestures(onPress = {
                pressed = true
                current()
                val repeating = if (repeat) scope.launch {
                    delay(400)
                    while (true) { current(); delay(60) }
                } else null
                try { tryAwaitRelease() } finally { repeating?.cancel(); pressed = false }
            })
        },
        shape = RoundedCornerShape(if (pressed) 8.dp else 22.dp),
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) { Text(label, fontSize = 16.sp) }
    }
}
