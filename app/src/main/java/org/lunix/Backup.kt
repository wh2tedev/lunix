package org.lunix

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Backups are tar.gz archives of the root filesystem. PRoot link targets are absolute,
 * so a backup restores only into an app with the same package name.
 */
class Backup(private val context: Context, private val distro: Distro) {
    private val base = File(context.filesDir, "distros/${distro.id}")
    private val rootfs = File(base, "rootfs")
    private val old = File(base, "rootfs.old")
    private val staging = File(base, "restore.tmp")
    private val log = File(context.cacheDir, "backup.log")

    /** Puts the previous system back if a restore was interrupted mid-swap. */
    fun recover() {
        if (!rootfs.exists() && old.exists()) old.renameTo(rootfs)
    }

    /** Blocking. */
    fun export(target: Uri) {
        // PRoot can leave the /sdcard mount point unreadable. Phone files are never included:
        // the bind exists only inside PRoot, not for this host tar.
        val mount = File(rootfs, "sdcard")
        if (mount.isDirectory) ProcessBuilder("/system/bin/chmod", "u+rwx", mount.path).start().waitFor()
        val tar = ProcessBuilder("/system/bin/tar", "-czf", "-", "-C", base.path, "rootfs").redirectError(log).start()
        context.contentResolver.openOutputStream(target, "wt")!!.use { tar.inputStream.copyTo(it) }
        check(tar.waitFor() == 0) { "Backup failed: ${log.readText().takeLast(300)}" }
    }

    /** Blocking. The current system is replaced only after the archive extracts completely. */
    fun restore(source: Uri) {
        remove(staging)
        check(staging.mkdirs()) { "Cannot create staging directory" }
        try {
            val tar = ProcessBuilder("/system/bin/tar", "-xzf", "-", "-C", staging.path)
                .redirectErrorStream(true).redirectOutput(log).start()
            context.contentResolver.openInputStream(source)!!.use { input -> tar.outputStream.use { input.copyTo(it) } }
            check(tar.waitFor() == 0) { "Restore failed: ${log.readText().takeLast(300)}" }
            val restored = File(staging, "rootfs")
            val release = File(restored, "etc/os-release")
            check(release.exists() && release.readLines().any { it == "ID=${distro.osId}" }) {
                "This file is not a ${distro.shortName} backup. Select the matching distribution first."
            }
            remove(old)
            if (rootfs.exists()) check(rootfs.renameTo(old)) { "Cannot move the current system" }
            if (!restored.renameTo(rootfs)) { recover(); error("Cannot activate the backup") }
            File(base, "links.ok").delete()
            remove(old)
        } finally {
            remove(staging)
        }
    }

    private fun remove(dir: File) {
        if (!dir.exists()) return
        ProcessBuilder("/system/bin/chmod", "-R", "u+rwX", dir.path).start().waitFor()
        ProcessBuilder("/system/bin/rm", "-rf", dir.path).start().waitFor()
    }
}
