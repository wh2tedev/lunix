package org.lunix

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

private const val LATEST = "https://api.github.com/repos/wh2tedev/lunix/releases/latest"

class Release(val version: String, val notes: String, val apkUrl: String, val hashUrl: String)

/** Process-wide update state, so a download continues while the user changes screens. */
object Updater {
    var message by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var available by mutableStateOf<Release?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private fun report(text: String) = main.post { message = text }

    fun installedVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    private fun newer(candidate: String, current: String): Boolean {
        val a = candidate.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (difference != 0) return difference > 0
        }
        return false
    }

    private fun open(url: String): HttpURLConnection {
        require(url.startsWith("https://")) { "Insecure update address" }
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "Lunix")
        when (val code = connection.responseCode) {
            200 -> return connection
            404 -> error("No published release found")
            403, 429 -> error("GitHub rate limit reached. Try again later.")
            else -> error("Server error $code")
        }
    }

    private fun task(start: String, work: () -> Unit) {
        if (busy) return
        busy = true
        message = start
        thread {
            val failure = runCatching(work).exceptionOrNull()
            main.post {
                busy = false
                if (failure != null) message = "Update failed: ${failure.message}"
            }
        }
    }

    fun check(context: Context) {
        val current = installedVersion(context)
        task("Checking for updates") {
            val json = JSONObject(open(LATEST).inputStream.bufferedReader().use { it.readText() })
            val version = json.getString("tag_name").removePrefix("v")
            val list = json.getJSONArray("assets")
            val assets = (0 until list.length()).map { list.getJSONObject(it) }
                .associate { it.getString("name") to it.getString("browser_download_url") }
            val release = if (!newer(version, current)) null else Release(
                version, json.optString("body"),
                assets["lunix.apk"] ?: error("The release has no APK"),
                assets["lunix.apk.sha256"] ?: error("The release has no checksum"),
            )
            main.post {
                available = release
                message = if (release == null) "Lunix $current is up to date" else "Version ${release.version} is available"
            }
        }
    }

    /** Downloads, verifies and hands the APK to Android, which asks the user to confirm. */
    fun install(context: Context, release: Release) {
        val app = context.applicationContext
        task("Downloading ${release.version}") {
            val expected = open(release.hashUrl).inputStream.bufferedReader().use { it.readText() }.trim().substringBefore(' ')
            val apk = File(app.cacheDir, "update.apk")
            val digest = MessageDigest.getInstance("SHA-256")
            val connection = open(release.apkUrl)
            val size = connection.contentLengthLong
            var total = 0L
            var shown = -1L
            connection.inputStream.use { input ->
                apk.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        total += n
                        val step = if (size > 0) total * 100 / size else total shr 20
                        if (step != shown) {
                            shown = step
                            report("Downloading ${release.version}: " + if (size > 0) "$step%" else "$step MB")
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(expected, ignoreCase = true)) { apk.delete(); error("Checksum mismatch") }
            val info = app.packageManager.getPackageArchiveInfo(apk.path, 0)
            check(info?.packageName == app.packageName) { "The file is not a Lunix package" }
            report("Waiting for Android to install")
            commit(app, apk)
            apk.delete()
        }
    }

    private fun commit(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        installer.openSession(id).use { session ->
            session.openWrite("lunix", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            // Mutable so that Android can add the installation status.
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val result = PendingIntent.getBroadcast(
                context, id, Intent(context, InstallReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable,
            )
            session.commit(result.intentSender)
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Updater.message = "Android could not open the installer" }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.message = "Update installed"
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.message = "Installation cancelled"
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Updater.message = "Android rejected the update. It must be signed with the same key as this app."
            else -> Updater.message = "Installation failed: " +
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        }
    }
}
