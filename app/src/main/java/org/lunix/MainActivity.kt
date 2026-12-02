package org.lunix

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.WindowManager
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
    private var current by mutableStateOf<LinuxSession?>(null)
    private var distro by mutableStateOf(Ubuntu)
    private var showTerminal by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var installed by mutableStateOf(false)
    private var palette by mutableIntStateOf(0)
    private var showAbout by mutableStateOf(false)
    private var showIntro by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)
    private var storage by mutableStateOf("…")
    private lateinit var prefs: Prefs
    private lateinit var runtime: Runtime
    private lateinit var client: TerminalClient
    private val installer get() = Installer(applicationContext, runtime, distro)
    private val backups get() = Backup(applicationContext, distro)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(applicationContext)
        showIntro = !prefs.introSeen
        applyDisplay()
        runtime = Runtime(this)
        client = TerminalClient(applicationContext, ::sessionExited)
        client.onNext = ::nextSession
        Sessions.list.forEach { it.terminal.updateTerminalSessionClient(client) }
        distro = Distros.firstOrNull { it.id == prefs.distro } ?: Ubuntu
        Distros.forEach { Backup(applicationContext, it).recover() }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (savedInstanceState == null && prefs.get(AutoCheck)) Updater.check(applicationContext)
        installed = installer.installed
        setContent {
            MaterialTheme(colorScheme = lunixColors(this, palette)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Screens() }
            }
        }
    }

    @Composable
    private fun Screens() {
        val terminal = current.takeIf { showTerminal }
        val target: Any = terminal ?: if (showIntro) "intro" else if (showAbout) "about" else if (showSettings) "settings" else "home"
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
                screen is LinuxSession -> {
                    BackHandler { showTerminal = false }
                    val themed = prefs.get(ThemeTerminal)
                    val colors = MaterialTheme.colorScheme
                    val back = if (themed) colors.background else Color.Black
                    applyTerminalColors(screen.terminal, themed, back.toArgb(), colors.onSurface.toArgb(), colors.primary.toArgb())
                    // With the cutout in use, keep clear of only the keyboard and visible system bars.
                    val area = if (prefs.get(UseCutout)) {
                        Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.systemBars))
                    } else Modifier.safeDrawingPadding()
                    Column(Modifier.fillMaxSize().background(back).then(area)) {
                        Box(Modifier.weight(1f)) { Console(screen.terminal) }
                        if (prefs.get(ShowExtraKeys)) ExtraKeys(client, prefs, ::nextSession)
                        else client.stickyControl = false
                    }
                }
                screen == "intro" -> Box(centered) {
                    Onboarding {
                        prefs.introSeen = true
                        showIntro = false
                    }
                }
                screen == "about" -> Box(centered) {
                    BackHandler { showAbout = false }
                    AboutScreen { showAbout = false; showSettings = false; showIntro = true }
                }
                screen == "settings" -> Box(centered) {
                    BackHandler { showSettings = false }
                    SettingsScreen(distro.shortName, prefs, storage, installed && !busy, ::applyDisplay, ::deleteDistro, ::backup, ::restore) { showAbout = true }
                }
                else -> Box(centered) {
                    val mine = Sessions.list.filter { it.distro == distro }
                    HomeScreen(
                        distro = distro.name,
                        installed = installed,
                        running = mine.isNotEmpty(),
                        busy = busy,
                        status = status.ifEmpty {
                            Updater.available?.let { "Update ${it.version} available in Settings > About Lunix" }.orEmpty()
                        },
                        onPrimary = {
                            if (!installed) install() else if (mine.isEmpty()) start()
                            else show(current?.takeIf { it in mine } ?: mine.last())
                        },
                        onSettings = ::openSettings,
                        selector = {
                            DistroPicker(distro, !busy) {
                                distro = it
                                prefs.distro = it.id
                                status = ""
                                installed = installer.installed
                            }
                        },
                        sessions = {
                            SessionList(!busy, ::show, ::close, ::restart, if (installed) ::start else null)
                        },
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
                val layer = CursorLayer(context, terminal)
                client.onOutput = layer::outputArrived
                addView(layer)
                terminal.post { showKeyboard(terminal) }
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

    private fun show(session: LinuxSession) {
        current = session
        showTerminal = true
    }

    private fun nextSession() {
        val list = Sessions.list
        if (showTerminal && list.size > 1) current = list[(list.indexOf(current) + 1) % list.size]
    }

    /** One foreground notification covers all sessions. */
    private fun updateService(title: String? = null) {
        val count = Sessions.list.size
        val intent = Intent(this, SessionService::class.java)
        // Android may refuse a start from the background; the old notification then remains.
        runCatching {
            if (title == null && count == 0) stopService(intent)
            else startForegroundService(intent.putExtra("title", title ?: "Linux sessions running: $count"))
        }
    }

    private fun sessionExited(terminal: TerminalSession) {
        val ended = Sessions.list.firstOrNull { it.terminal === terminal } ?: return
        close(ended)
        status = "${ended.title} ended"
    }

    private fun close(session: LinuxSession) {
        Sessions.close(session)
        if (current === session) {
            current = null
            showTerminal = false
        }
        updateService()
    }

    private fun restart(session: LinuxSession) {
        if (busy) return
        close(session)
        launch(session.distro, session.number)
    }

    private fun install() {
        val target = installer
        updateService("Installing ${distro.name}")
        busy = true
        thread {
            val result = runCatching { target.install { step -> runOnUiThread { status = step } } }
            runOnUiThread {
                busy = false
                installed = installer.installed
                status = result.exceptionOrNull()?.message ?: "Ready"
                updateService()
            }
        }
    }

    private fun start() = launch(distro, Sessions.nextNumber(distro))

    private fun launch(target: Distro, number: Int) {
        if (busy) return
        if (Sessions.list.size >= MAX_SESSIONS) {
            status = "Close a session first (limit: $MAX_SESSIONS)"
            return
        }
        busy = true
        status = "Checking filesystem"
        val setup = Installer(applicationContext, runtime, target)
        thread {
            val result = runCatching {
                setup.repairLinks()
                setup.configureNetwork()
                setup.registerGroups()
                setup.syncTimeZone()
                setup.writeWelcome(prefs.get(Welcome), prefs.greeting)
            }
            runOnUiThread {
                busy = false
                status = result.exceptionOrNull()?.message ?: ""
                if (result.isSuccess) runCatching {
                    val env = (runtime.hostEnv + ("TERM" to "xterm-256color")).map { "${it.key}=${it.value}" }
                    val terminal = TerminalSession(
                        runtime.proot, filesDir.path,
                        runtime.shellArgs(setup.rootfs, target).toTypedArray(),
                        env.toTypedArray(), prefs.get(Scrollback).toInt(), client,
                    )
                    val session = LinuxSession(terminal, target, number)
                    Sessions.list.add(session)
                    show(session)
                    updateService()
                }.onFailure { status = it.message ?: "Could not start" }
            }
        }
    }

    private fun stopSelected() = Sessions.list.filter { it.distro == distro }.forEach { close(it) }

    private fun applyDisplay() {
        palette = prefs.palette
        requestedOrientation = prefs.orientation
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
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
        stopSelected()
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

    private fun deleteDistro() {
        if (busy) return
        stopSelected()
        val target = installer
        val name = distro.shortName
        busy = true
        showSettings = false
        status = "Deleting $name"
        thread {
            val result = runCatching { target.uninstall() }
            runOnUiThread {
                busy = false
                installed = installer.installed
                status = result.exceptionOrNull()?.message ?: "$name deleted"
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyDisplay()
    }
}
