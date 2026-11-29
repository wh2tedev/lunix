package org.lunix

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.FrameLayout
import androidx.compose.ui.graphics.toArgb
import com.termux.terminal.TerminalColors
import java.util.Properties
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalLayoutDirection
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
    private var palette by mutableIntStateOf(0)
    private var showAbout by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)
    private var storage by mutableStateOf("…")
    private lateinit var prefs: Prefs
    private lateinit var backups: Backup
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
        backups = Backup(applicationContext, Ubuntu)
        backups.recover()
        installed = installer.installed
        setContent {
            MaterialTheme(colorScheme = lunixColors(this, palette)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Screens() }
            }
        }
    }

    @Composable
    private fun Screens() {
        val terminal = session.takeIf { showTerminal }
        val target: Any = terminal ?: if (showAbout) "about" else if (showSettings) "settings" else "home"
        AnimatedContent(
            target,
            transitionSpec = {
                (fadeIn(tween(260, delayMillis = 60)) + scaleIn(spring(0.75f, Spring.StiffnessMediumLow), initialScale = 0.92f))
                    .togetherWith(fadeOut(tween(120)))
            },
            label = "screen",
        ) { screen ->
            val insets = WindowInsets.safeDrawing.asPaddingValues()
            val direction = LocalLayoutDirection.current
            // Equal side padding keeps content centered when a camera cutout is on one side.
            val side = maxOf(insets.calculateLeftPadding(direction), insets.calculateRightPadding(direction))
            val centered = Modifier.fillMaxSize()
                .padding(side, insets.calculateTopPadding(), side, insets.calculateBottomPadding())
            when {
                screen is TerminalSession -> {
                    BackHandler { showTerminal = false }
                    val themed = prefs.get(ThemeTerminal)
                    val colors = MaterialTheme.colorScheme
                    val back = if (themed) colors.background else Color.Black
                    applyTerminalColors(screen, themed, back.toArgb(), colors.onSurface.toArgb(), colors.primary.toArgb())
                    Column(Modifier.fillMaxSize().background(back).safeDrawingPadding()) {
                        Box(Modifier.weight(1f)) { Console(screen) }
                        if (prefs.get(ShowExtraKeys)) ExtraKeys(client, prefs) else client.stickyControl = false
                    }
                }
                screen == "about" -> Box(centered) {
                    BackHandler { showAbout = false }
                    AboutScreen()
                }
                screen == "settings" -> Box(centered) {
                    BackHandler { showSettings = false }
                    SettingsScreen(prefs, storage, installed && !busy, ::applyDisplay, ::deleteUbuntu, ::backup, ::restore) { showAbout = true }
                }
                else -> Box(centered) {
                    HomeScreen(
                        distro = Ubuntu.name,
                        installed = installed,
                        running = session != null,
                        busy = busy,
                        status = status,
                        onPrimary = { if (!installed) install() else if (session != null) showTerminal = true else start() },
                        onRestart = { stop(); start() },
                        onStop = { stop(); status = "Session stopped" },
                        onSettings = ::openSettings,
                    )
                }
            }
        }
    }

    @Composable
    private fun Console(current: TerminalSession) = AndroidView(
        modifier = Modifier.fillMaxSize(),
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

    /** Changes only background, text and cursor; the 16 ANSI colors stay standard. */
    private fun applyTerminalColors(current: TerminalSession, themed: Boolean, back: Int, text: Int, cursor: Int) {
        val properties = Properties()
        if (themed) {
            fun hex(color: Int) = "#%06x".format(color and 0xFFFFFF)
            properties["background"] = hex(back)
            properties["foreground"] = hex(text)
            properties["cursor"] = hex(cursor)
        }
        TerminalColors.COLOR_SCHEME.updateWith(properties)
        current.emulator?.mColors?.reset()
    }

    private fun keepAlive(title: String) =
        startForegroundService(Intent(this, SessionService::class.java).putExtra("title", title))

    private fun install() {
        keepAlive("Installing ${Ubuntu.name}")
        busy = true
        thread {
            val result = runCatching { installer.install { step -> runOnUiThread { status = step } } }
            runOnUiThread {
                busy = false
                installed = installer.installed
                status = result.exceptionOrNull()?.message ?: "Ready"
                stopService(Intent(this, SessionService::class.java))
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
            installer.syncTimeZone()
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
        palette = prefs.palette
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

    private fun backup(uri: Uri) = longTask("Backing up. Keep Lunix open", "Backup saved") {
        runCatching { backups.export(uri) }
            .onFailure { DocumentsContract.deleteDocument(contentResolver, uri) }.getOrThrow()
    }

    private fun restore(uri: Uri) = longTask("Restoring. Keep Lunix open", "Backup restored") { backups.restore(uri) }

    private fun longTask(running: String, done: String, work: () -> Unit) {
        if (busy) return
        stop()
        busy = true
        showSettings = false
        status = running
        thread {
            val result = runCatching(work)
            runOnUiThread {
                busy = false
                installed = installer.installed
                status = result.exceptionOrNull()?.message ?: done
            }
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
