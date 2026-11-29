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
        val freeMb = base.usableSpace shr 20
        check(freeMb >= 600) { "Not enough space: $freeMb MB free, at least 600 MB needed" }
        val staging = File(base, "rootfs.partial")
        val archive = File(base, distro.archive)
        remove(staging)
        File(base, "links.ok").delete()

        // Written by scripts/pin-rootfs.sh after checking the published rootfs.
        val expected = context.assets.open("${distro.id}.sha256").bufferedReader().use { it.readText().trim() }

        if (!archive.exists() || sha256(archive) != expected) {
            download(archive, progress)
            progress("Verifying SHA-256 of ${distro.archive}")
            if (sha256(archive) != expected) { archive.delete(); error("Checksum mismatch. Try again.") }
        }

        progress("Extracting ${distro.archive}")
        check(staging.mkdirs()) { "Cannot create staging directory" }
        val builder = ProcessBuilder(
            runtime.proot, "--link2symlink", "-0", "/system/bin/tar",
            "-xzvf", archive.path, "-C", staging.path,
        ).redirectErrorStream(true)
        builder.environment().putAll(runtime.hostEnv)
        val process = builder.start()
        val tail = ArrayDeque<String>()
        var count = 0
        var last = 0L
        process.inputStream.bufferedReader().forEachLine { line ->
            count++
            tail.addLast(line)
            if (tail.size > 8) tail.removeFirst()
            val now = System.currentTimeMillis()
            if (now - last > 80) { last = now; progress("Extracting file $count\n$line") }
        }
        val code = process.waitFor()
        check(code == 0) { "Extraction failed ($code): ${tail.joinToString("\n")}" }

        progress("Configuring DNS and hosts")
        configureNetwork(staging)
        progress("Configuring APT")
        File(staging, "etc/apt/apt.conf.d/99lunix").writeText("APT::Sandbox::User \"root\";\n")
        check(staging.renameTo(rootfs)) { "Cannot activate installation" }
        progress("Repairing file links")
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
        val size = connection.contentLengthLong.let { if (it > 0) it + total else -1L }
        fun mb(bytes: Long) = "%.1f".format(bytes / 1048576.0)
        var shown = -1L
        connection.inputStream.use { input ->
            FileOutputStream(target, resumed).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    total += n
                    val step = total / 262144
                    if (step != shown) {
                        shown = step
                        val amount = if (size > 0) "${mb(total)} of ${mb(size)} MB (${total * 100 / size}%)" else "${mb(total)} MB"
                        progress("Downloading ${distro.archive}\nfrom ${connection.url.host}\n$amount")
                    }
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
