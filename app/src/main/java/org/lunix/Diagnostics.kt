package org.lunix

import android.system.Os
import android.system.OsConstants
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Processes visible in /proc with this app's UID: Lunix itself and everything Ubuntu runs. */
private fun processes(): List<File> = File("/proc").listFiles().orEmpty().filter { dir ->
    dir.name.all { it.isDigit() } && runCatching { Os.stat(dir.path).st_uid == android.os.Process.myUid() }.getOrDefault(false)
}

private fun cpuTicks(): Long = processes().sumOf { dir ->
    runCatching {
        val fields = File(dir, "stat").readText().substringAfterLast(") ").split(' ')
        fields[11].toLong() + fields[12].toLong()
    }.getOrDefault(0L)
}

private fun residentKb(): Long = processes().sumOf { dir ->
    runCatching {
        File(dir, "status").readLines().first { it.startsWith("VmRSS:") }.filter { it.isDigit() }.toLong()
    }.getOrDefault(0L)
}

@Composable
fun Diagnostics() {
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf("Not measured yet") }
    Text(report)
    OutlinedButton(onClick = {
        report = "Measuring for 3 seconds"
        scope.launch {
            report = withContext(Dispatchers.IO) {
                val before = cpuTicks()
                delay(3000)
                val percent = (cpuTicks() - before).coerceAtLeast(0) * 100.0 / (Os.sysconf(OsConstants._SC_CLK_TCK) * 3)
                "Processes: ${processes().size}\nResident memory: ${residentKb() / 1024} MB (shared pages counted twice or more)\n" +
                    "CPU: ${"%.1f".format(percent)}% of one core"
            }
        }
    }) { Text("Measure") }
}
