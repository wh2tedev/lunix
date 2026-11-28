package org.lunix

import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
    private var showTerminal by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var installed by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)
    private var storage by mutableStateOf("…")
    private lateinit var prefs: Prefs
    private lateinit var runtime: Runtime
    private lateinit var installer: Installer
    private lateinit var client: TerminalClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(applicationContext)
        applyDisplay()
        runtime = Runtime(this)
        installer = Installer(applicationContext, runtime, Ubuntu)
        client = TerminalClient(applicationContext) {
            if (SessionService.session?.isRunning != true) { stop(); status = "Session ended" }
        }
        session = SessionService.session?.takeIf { it.isRunning }
        session?.updateTerminalSessionClient(client)
        showTerminal = session != null
        WindowCompat.setDecorFitsSystemWindows(window, false)
        installed = installer.installed
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFB9C4FF), background = Color(0xFF10132A))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.background(if (session != null && showTerminal) Color.Black else Color.Transparent).safeDrawingPadding().imePadding()) {
                        val current = session
                        if (current != null && showTerminal) {
                            BackHandler { showTerminal = false }
                            key(current) { Console(current) }
                        } else if (showSettings) {
                            BackHandler { showSettings = false }
                            SettingsScreen(prefs, storage, installed && !busy, ::applyDisplay, ::deleteUbuntu)
                        } else Home()
                    }
                }
            }
        }
    }

    @Composable
    private fun Home() = Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Lunix", fontSize = 40.sp)
        Text("${Ubuntu.name}, ARM64. " + if (installed) "Installed" else "Not installed")
        Button(enabled = !busy, onClick = { if (!installed) install() else if (session != null) showTerminal = true else start() }) {
            Text(if (!installed) "Install" else if (session != null) "Open terminal" else "Start session")
        }
        if (session != null) {
            OutlinedButton(enabled = !busy, onClick = { stop(); start() }) { Text("Restart session") }
            OutlinedButton(onClick = { stop(); status = "Session stopped" }) { Text("Stop session") }
        }
        OutlinedButton(enabled = !busy, onClick = ::openSettings) { Text("Settings") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(status)
    }

    @Composable
    private fun Console(current: TerminalSession) = AndroidView(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        factory = { context ->
            val terminal = TerminalView(context, null).apply {
                setTerminalViewClient(client)
                setTextSize((prefs.get(FontSize) * resources.displayMetrics.scaledDensity).toInt())
                keepScreenOn = prefs.get(KeepScreenOn)
                isFocusable = true
                isFocusableInTouchMode = true
                client.view = this
                attachSession(current)
                requestFocus()
            }
            FrameLayout(context).apply {
                addView(terminal)
                addView(CursorLayer(context, terminal))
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
        if (busy) return
        busy = true
        status = "Checking filesystem"
        thread {
            val result = runCatching { installer.repairLinks() }
            runOnUiThread {
                busy = false
                status = result.exceptionOrNull()?.message ?: ""
                if (result.isSuccess) launchShell()
            }
        }
    }

    private fun launchShell() {
        runCatching {
            installer.configureNetwork()
            installer.registerGroups()
            installer.writeWelcome(prefs.get(Welcome), prefs.greeting)
            val env = (runtime.hostEnv + ("TERM" to "xterm-256color")).map { "${it.key}=${it.value}" }
            TerminalSession(
                runtime.proot, filesDir.path,
                runtime.shellArgs(installer.rootfs, Ubuntu).toTypedArray(),
                env.toTypedArray(), prefs.get(Scrollback).toInt(), client,
            )
        }.onSuccess {
            SessionService.session = it
            session = it
            showTerminal = true
            startForegroundService(Intent(this, SessionService::class.java))
        }.onFailure { status = it.message ?: "Could not start" }
    }

    private fun stop() {
        val old = SessionService.session
        SessionService.session = null
        session = null
        showTerminal = false
        old?.finishIfRunning()
        stopService(Intent(this, SessionService::class.java))
    }

    private fun applyDisplay() {
        requestedOrientation = prefs.orientation
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (prefs.get(Fullscreen)) hide(WindowInsetsCompat.Type.systemBars())
            else show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun openSettings() {
        showSettings = true
        storage = "…"
        thread {
            val result = runCatching { installer.usage() }.getOrDefault("an unknown amount")
            runOnUiThread { storage = result }
        }
    }

    private fun deleteUbuntu() {
        if (busy) return
        stop()
        busy = true
        showSettings = false
        status = "Deleting Ubuntu"
        thread {
            val result = runCatching { installer.uninstall() }
            runOnUiThread {
                busy = false
                installed = installer.installed
                status = result.exceptionOrNull()?.message ?: "Ubuntu deleted"
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyDisplay()
    }
}
