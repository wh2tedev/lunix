package org.lunix

import androidx.compose.runtime.mutableStateListOf
import com.termux.terminal.TerminalSession

const val MAX_SESSIONS = 6

class LinuxSession(val terminal: TerminalSession, val distro: Distro, val number: Int) {
    val title get() = "${distro.shortName} $number"
}

/** Process-wide, so sessions survive activity recreation. Main thread only. */
object Sessions {
    val list = mutableStateListOf<LinuxSession>()

    fun nextNumber(distro: Distro): Int {
        val used = list.filter { it.distro == distro }.map { it.number }.toSet()
        return generateSequence(1) { it + 1 }.first { it !in used }
    }

    fun close(session: LinuxSession) {
        if (!list.remove(session)) return
        // A session with no emulator has no process; finishing it would signal PID 0.
        if (session.terminal.emulator != null) session.terminal.finishIfRunning()
    }
}
