package org.lunix

import android.content.Context
import android.net.ConnectivityManager
import android.system.Os
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.TimeZone

class Installer(private val context: Context, private val runtime: Runtime, private val distro: Distro) {
    private val base = File(context.filesDir, "distros/${distro.id}")
    val rootfs = File(base, "rootfs")
    val installed get() = rootfs.isDirectory

    /** Blocking. Work happens in a staging directory that is renamed only on success. */
    fun install(progress: (String) -> Unit) {
        base.mkdirs()
        val staging = File(base, "rootfs.partial")
        val archive = File(base, distro.archive)
        remove(staging)
        File(base, "links.ok").delete()

        progress("Fetching checksum")
        val expected = URL(distro.baseUrl + "SHA256SUMS").readText().lineSequence()
            .firstOrNull { it.endsWith(distro.archive) }?.substringBefore(' ')
            ?: error("Checksum not listed for ${distro.archive}")

        if (!archive.exists() || sha256(archive) != expected) {
            download(archive, progress)
            if (sha256(archive) != expected) { archive.delete(); error("Checksum mismatch. Try again.") }
        }

        progress("Extracting")
        check(staging.mkdirs()) { "Cannot create staging directory" }
        val log = File(base, "extract.log")
        val process = ProcessBuilder(
            runtime.proot, "--link2symlink", "-0", "/system/bin/tar",
            "-xzf", archive.path, "-C", staging.path,
        ).redirectErrorStream(true).redirectOutput(log)
        process.environment().putAll(runtime.hostEnv)
        val code = process.start().waitFor()
        check(code == 0) { "Extraction failed ($code): ${log.readText().takeLast(500)}" }

        progress("Configuring")
        configureNetwork(staging)
        File(staging, "etc/apt/apt.conf.d/99lunix").writeText("APT::Sandbox::User \"root\";\n")
        check(staging.renameTo(rootfs)) { "Cannot activate installation" }
        repairLinks()
        archive.delete()
    }

    /**
     * PRoot's --link2symlink stores absolute host paths. Links created while extracting
     * still point into the staging directory, so redirect them to the final one.
     */
    fun repairLinks() {
        val done = File(base, "links.ok")
        if (done.exists()) return
        val list = File(base, "links.list")
        val find = ProcessBuilder("/system/bin/find", rootfs.path, "-type", "l").redirectOutput(list).start()
        check(find.waitFor() == 0) { "Cannot scan the filesystem" }
        list.forEachLine { path ->
            val target = Os.readlink(path)
            if ("/rootfs.partial/" in target) {
                Os.remove(path)
                Os.symlink(target.replace("/rootfs.partial/", "/rootfs/"), path)
            }
        }
        list.delete()
        done.createNewFile()
    }

    /** Continues a partial file when the server accepts a range request. */
    private fun download(target: File, progress: (String) -> Unit) {
        val have = target.length()
        val connection = URL(distro.baseUrl + distro.archive).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        if (have > 0) connection.setRequestProperty("Range", "bytes=$have-")
        if (connection.responseCode == 416) { target.delete(); error("Partial download was invalid. Try again.") }
        val resumed = connection.responseCode == 206
        var total = if (resumed) have else 0L
        var shown = -1L
        connection.inputStream.use { input ->
            FileOutputStream(target, resumed).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    total += n
                    val mb = total shr 20
                    if (mb != shown) { shown = mb; progress("Downloading ${distro.name}: $mb MB") }
                }
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Names Android's supplementary groups so that `groups` stops warning at login. */
    fun registerGroups() {
        val file = File(rootfs, "etc/group")
        val known = file.readLines().mapNotNull { it.split(':').getOrNull(2) }.toSet()
        val mine = File("/proc/self/status").readLines().firstOrNull { it.startsWith("Groups:") }
            ?.removePrefix("Groups:")?.trim()?.split(Regex("\\s+")).orEmpty()
        val missing = mine.filter { it.isNotEmpty() && it !in known }
        if (missing.isEmpty()) return
        val separator = if (file.readText().endsWith("\n")) "" else "\n"
        file.appendText(separator + missing.joinToString("") { "android_$it:x:$it:\n" })
    }

    /** Follows the phone's time zone unless one was chosen inside Ubuntu. */
    fun syncTimeZone() {
        val zone = TimeZone.getDefault().id
        val link = File(rootfs, "etc/localtime")
        val record = File(rootfs, "etc/lunix-timezone")
        val current = runCatching { Os.readlink(link.path) }.getOrNull()
        if (current == null && link.exists()) return
        val ours = record.exists() && current?.endsWith("/" + record.readText()) == true
        if (current != null && !ours && !current.endsWith("UTC")) return
        if (current != null) Os.remove(link.path)
        Os.symlink("/usr/share/zoneinfo/$zone", link.path)
        File(rootfs, "etc/timezone").writeText("$zone\n")
        record.writeText(zone)
    }

    fun writeWelcome(enabled: Boolean, greeting: String) {
        val script = File(rootfs, "etc/profile.d/zz-lunix-welcome.sh")
        if (!enabled) { script.delete(); return }
        File(rootfs, "etc/lunix-greeting").writeText(greeting.trim() + "\n")
        script.parentFile?.mkdirs()
        script.writeText(WELCOME)
    }

    /** Blocking. */
    fun uninstall() = remove(base)

    /** Blocking. Disk usage of the distribution. */
    fun usage(): String {
        if (!base.exists()) return "no space"
        val du = ProcessBuilder("/system/bin/du", "-sk", base.path).start()
        val kb = du.inputStream.bufferedReader().readText().substringBefore('\t').trim().toLongOrNull()
        return kb?.let { "${it / 1024} MB" } ?: "an unknown amount"
    }

    fun configureNetwork(root: File = rootfs) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val servers = manager.getLinkProperties(manager.activeNetwork)?.dnsServers
            ?.mapNotNull { it.hostAddress?.substringBefore('%') }
            .orEmpty().ifEmpty { listOf("1.1.1.1", "8.8.8.8") }
        val resolv = File(root, "etc/resolv.conf")
        resolv.delete()
        resolv.writeText(servers.joinToString("") { "nameserver $it\n" })
        File(root, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
    }

    // rm does not follow symlinks, unlike File.deleteRecursively().
    private fun remove(dir: File) {
        if (!dir.exists()) return
        ProcessBuilder("/system/bin/chmod", "-R", "u+rwX", dir.path).start().waitFor()
        check(ProcessBuilder("/system/bin/rm", "-rf", dir.path).start().waitFor() == 0) { "Cannot clean ${dir.name}" }
    }
}
