package org.lunix

import android.content.Context
import android.system.Os
import java.io.File

class Runtime(context: Context) {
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

    fun shellArgs(rootfs: File, distro: Distro): List<String> = listOf(
        proot, "--kill-on-exit", "--link2symlink", "-0", "-r", rootfs.path,
        "-b", "/dev", "-b", "/proc", "-b", "/sys", "-w", "/root",
        "/usr/bin/env", "-i", "HOME=/root", "TERM=xterm-256color", "LANG=C.UTF-8",
        "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
    ) + distro.shell
}
