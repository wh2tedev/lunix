package org.lunix

import android.content.Context
import android.net.ConnectivityManager
import android.system.Os
import java.io.File
import java.net.URL
import java.security.MessageDigest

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

        progress("Downloading ${distro.name}")
        val digest = MessageDigest.getInstance("SHA-256")
        val connection = URL(distro.baseUrl + distro.archive).openConnection()
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        connection.getInputStream().use { input ->
            archive.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                    output.write(buffer, 0, n)
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != expected) { archive.delete(); error("Checksum mismatch. Try again.") }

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
