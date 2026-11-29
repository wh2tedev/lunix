package org.lunix

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val REPO = "https://github.com/wh2tedev/lunix"

private val Links = listOf(
    "Source code" to REPO, "Report a problem" to "$REPO/issues", "Releases" to "$REPO/releases",
)
private val Components = listOf(
    "PRoot (Termux fork), GPL-2.0" to "https://github.com/termux/proot",
    "talloc, LGPL-3.0" to "https://talloc.samba.org",
    "libandroid-shmem, BSD-3-Clause" to "https://github.com/termux/libandroid-shmem",
    "Termux terminal emulator and view, Apache-2.0" to "https://github.com/termux/termux-app",
    "Jetpack Compose and AndroidX, Apache-2.0" to "https://developer.android.com/jetpack",
    "Ubuntu, downloaded from Canonical" to "https://ubuntu.com/legal",
    "Debian, downloaded from the official container artifacts" to "https://www.debian.org/legal/",
)

@Composable
fun AboutScreen(onIntro: () -> Unit) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    val license = remember { context.assets.open("LICENSE.txt").bufferedReader().use { it.readText() } }
    var showLicense by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).animateContentSize()) {
        Text("Lunix", fontSize = 40.sp)
        Text("Version $version")
        Text("Ubuntu and Debian userspace on Android without root. It is not a virtual machine: Linux programs run on the Android kernel.")

        OutlinedButton(onClick = onIntro) { Text("Show the introduction") }

        UpdateSection()

        Title("Credits")
        Text("Created by wh2tedev.\nThanks to the PRoot, Termux, Ubuntu and Android open source communities.")
        Title("Project")
        Links.forEach { Link(it.first, it.second) }
        Title("Open source components")
        Components.forEach { Link(it.first, it.second) }

        Title("Privacy")
        Text("No ads, analytics or accounts. Lunix downloads Ubuntu from cdimage.ubuntu.com and Debian from GitHub. Update checks contact GitHub only when you ask or turn on automatic checks. Programs you run, such as APT, make their own connections. Phone storage is shared only if you enable it. Backups are not encrypted.")
        Title("License and legal")
        Text("Copyright © 2026 wh2tedev. Free software under the GNU General Public License version 3, with no warranty.\nUbuntu is a trademark of Canonical; Debian is a trademark of Software in the Public Interest. Lunix is not affiliated with or endorsed by Canonical, Termux or Google.")
        OutlinedButton(onClick = { showLicense = !showLicense }) { Text(if (showLicense) "Hide license" else "Read the GPL-3.0") }
        if (showLicense) Text(license, fontSize = 11.sp)
    }
}

@Composable
private fun Title(text: String) {
    Text(text, Modifier.padding(top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Link(label: String, url: String) {
    val handler = LocalUriHandler.current
    TextButton(onClick = { runCatching { handler.openUri(url) } }) { Text(label) }
}
