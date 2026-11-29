package org.lunix

import android.app.Activity
import android.view.KeyEvent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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

/** Every available key; code 0 is the latching Ctrl modifier. */
val KeyCatalog = linkedMapOf(
    "ctrl" to ("Ctrl" to 0), "esc" to ("Esc" to KeyEvent.KEYCODE_ESCAPE), "tab" to ("Tab" to KeyEvent.KEYCODE_TAB),
    "left" to ("←" to KeyEvent.KEYCODE_DPAD_LEFT), "up" to ("↑" to KeyEvent.KEYCODE_DPAD_UP),
    "down" to ("↓" to KeyEvent.KEYCODE_DPAD_DOWN), "right" to ("→" to KeyEvent.KEYCODE_DPAD_RIGHT),
    "home" to ("Home" to KeyEvent.KEYCODE_MOVE_HOME), "end" to ("End" to KeyEvent.KEYCODE_MOVE_END),
    "pgup" to ("PgUp" to KeyEvent.KEYCODE_PAGE_UP), "pgdn" to ("PgDn" to KeyEvent.KEYCODE_PAGE_DOWN),
    "next" to ("⇄" to -1),
    "keyboard" to ("⌨" to -2),
)

@Composable
fun ExtraKeys(client: TerminalClient, prefs: Prefs, onNext: () -> Unit) {
    val keys = prefs.keys
    var control by remember { mutableStateOf(client.stickyControl && "ctrl" in keys) }
    SideEffect { client.stickyControl = control }
    val alignment = listOf(Alignment.CenterStart, Alignment.Center, Alignment.CenterEnd)[prefs.keyAlignment]
    Box(Modifier.fillMaxWidth().padding(4.dp), contentAlignment = alignment) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(prefs.get(KeySpacing).dp),
        ) {
            keys.forEach { id ->
                val (label, code) = KeyCatalog.getValue(id)
                Key(label, code == 0 && control, code > 0, prefs.get(KeyWidth), prefs.get(KeyHeight)) {
                    if (code == 0) control = !control
                    else if (code == -1) onNext()
                    else if (code == -2) client.view?.let { view ->
                        view.requestFocus()
                        WindowCompat.getInsetsController((view.context as Activity).window, view).run {
                            val shown = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
                            if (shown) hide(WindowInsetsCompat.Type.ime()) else show(WindowInsetsCompat.Type.ime())
                        }
                    }
                    else client.view?.handleKeyCode(code, if (control) KeyHandler.KEYMOD_CTRL else 0)
                }
            }
        }
    }
}

@Composable
private fun Key(label: String, active: Boolean, repeat: Boolean, width: Float, height: Float, action: () -> Unit) {
    val current by rememberUpdatedState(action)
    var pressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Surface(
        Modifier.size(width.dp, height.dp).pointerInput(repeat) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    // Repeating starts only after a hold, so swiping the row does not type.
                    var repeated = false
                    val job = if (repeat) scope.launch {
                        delay(400)
                        repeated = true
                        while (true) { current(); delay(60) }
                    } else null
                    try { if (tryAwaitRelease() && !repeated) current() } finally { job?.cancel(); pressed = false }
                },
            )
        },
        shape = RoundedCornerShape(if (pressed) 6.dp else 14.dp),
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) { Text(label, fontSize = (height * 0.38f).sp, maxLines = 1) }
    }
}

/** Settings editor: pick keys, reorder them and choose size and position. */
@Composable
fun ExtraKeysEditor(prefs: Prefs) {
    var keys by remember { mutableStateOf(prefs.keys) }
    var alignment by remember { mutableIntStateOf(prefs.keyAlignment) }
    fun save(new: List<String>) { keys = new; prefs.keys = new }
    keys.forEachIndexed { index, id ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(KeyCatalog.getValue(id).first, Modifier.weight(1f))
            TextButton(enabled = index > 0, onClick = {
                save(keys.toMutableList().also { it.add(index - 1, it.removeAt(index)) })
            }) { Text("Earlier") }
            TextButton(enabled = index < keys.lastIndex, onClick = {
                save(keys.toMutableList().also { it.add(index + 1, it.removeAt(index)) })
            }) { Text("Later") }
            TextButton(onClick = { save(keys - id) }) { Text("Remove") }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (KeyCatalog.keys - keys.toSet()).forEach { id ->
            AssistChip(onClick = { save(keys + id) }, label = { Text("+ " + KeyCatalog.getValue(id).first) })
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Left", "Center", "Right").forEachIndexed { index, name ->
            FilterChip(alignment == index, onClick = { alignment = index; prefs.keyAlignment = index }, label = { Text(name) })
        }
    }
}
