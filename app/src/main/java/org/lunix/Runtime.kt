package org.lunix

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import java.io.File

class Runtime(private val context: Context) {
    private val libs = context.applicationInfo.nativeLibraryDir
    private val links = File(context.filesDir, "lib").apply { mkdirs() }
    private val tmp = File(context.cacheDir, "proot").apply { mkdirs() }
    val proot = "$libs/libproot.so"

    init {
        // Android only packages *.so names; recreate the versioned name PRoot links against.
        val talloc = File(links, "libtalloc.so.2")
        talloc.delete()
        Os.symlink("$libs/libtalloc.so", talloc.path)
    }

    val hostEnv: Map<String, String> = mapOf(
        "PROOT_LOADER" to "$libs/libproot_loader.so",
        "PROOT_TMP_DIR" to tmp.path,
        "LD_LIBRARY_PATH" to "${links.path}:$libs",
    )

    /** Android blocks /proc/stat. This placeholder lets tools start; its CPU counters are all zero. */
    private fun procStatBind(): List<String> {
        if (runCatching { File("/proc/stat").bufferedReader().use { it.readLine() } }.isSuccess) return emptyList()
        val zeros = " 0".repeat(10)
        val cpus = Os.sysconf(OsConstants._SC_NPROCESSORS_CONF).toInt()
        val boot = (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 1000
        val file = File(context.filesDir, "proc-stat")
        file.writeText("cpu $zeros\n" + (0 until cpus).joinToString("") { "cpu$it$zeros\n" } + "btime $boot\n")
        return listOf("-b", "${file.path}:/proc/stat")
    }

    private fun storageBind(): List<String> =
        if (Prefs(context).get(ShareStorage) && Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager())
            listOf("-b", "${Environment.getExternalStorageDirectory().path}:/sdcard")
        else emptyList()

    fun shellArgs(rootfs: File, distro: Distro): List<String> = listOf(
        proot, "--kill-on-exit", "--link2symlink", "-0", "-r", rootfs.path,
        "-b", "/dev", "-b", "/proc", "-b", "/sys", "-w", "/root",
    ) + procStatBind() + storageBind() + listOf(
        "/usr/bin/env", "-i", "HOME=/root", "TERM=xterm-256color", "LANG=C.UTF-8",
        "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
    ) + debconf(rootfs) + distro.shell

    // Without dialog or whiptail, go straight to plain text instead of warning on each fallback.
    private fun debconf(rootfs: File): List<String> =
        if (listOf("dialog", "whiptail").any { File(rootfs, "usr/bin/$it").exists() }) emptyList()
        else listOf("DEBIAN_FRONTEND=teletype")
}
