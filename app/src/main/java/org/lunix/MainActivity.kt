package org.lunix

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private var session by mutableStateOf<TerminalSession?>(null)
    private var status by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var installed by mutableStateOf(false)
    private lateinit var runtime: Runtime
    private lateinit var installer: Installer
    private lateinit var client: TerminalClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runtime = Runtime(this)
        installer = Installer(applicationContext, runtime, Ubuntu)
        client = TerminalClient(this) { session = null; status = "Session ended" }
        installed = installer.installed
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFB9C4FF), background = Color(0xFF10132A))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.safeDrawingPadding().imePadding()) {
                        session?.let { Console(it) } ?: Home()
                    }
                }
            }
        }
    }

    @Composable
    private fun Home() = Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Lunix", fontSize = 40.sp)
        Text("${Ubuntu.name}, ARM64. " + if (installed) "Installed" else "Not installed")
        Button(enabled = !busy, onClick = { if (installed) start() else install() }) {
            Text(if (installed) "Start session" else "Install")
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(status)
    }

    @Composable
    private fun Console(current: TerminalSession) = AndroidView(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        factory = { context ->
            TerminalView(context, null).apply {
                setTerminalViewClient(client)
                setTextSize((14 * resources.displayMetrics.scaledDensity).toInt())
                isFocusable = true
                isFocusableInTouchMode = true
                keepScreenOn = false
                client.view = this
                attachSession(current)
                requestFocus()
            }
        },
    )

    private fun install() {
        busy = true
        thread {
            val result = runCatching { installer.install { step -> runOnUiThread { status = step } } }
            runOnUiThread {
                busy = false
                installed = installer.installed
                status = result.exceptionOrNull()?.message ?: "Ready"
            }
        }
    }

    private fun start() {
        runCatching {
            installer.configureNetwork()
            val env = (runtime.hostEnv + ("TERM" to "xterm-256color")).map { "${it.key}=${it.value}" }
            TerminalSession(
                runtime.proot, filesDir.path,
                runtime.shellArgs(installer.rootfs, Ubuntu).toTypedArray(),
                env.toTypedArray(), 5000, client,
            )
        }.onSuccess { session = it }.onFailure { status = it.message ?: "Could not start" }
    }

    override fun onDestroy() {
        session?.finishIfRunning()
        super.onDestroy()
    }
}
