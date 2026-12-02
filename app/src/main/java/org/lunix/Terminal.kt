package org.lunix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

class TerminalClient(private val context: Context, private val onExit: (TerminalSession) -> Unit) :
    TerminalViewClient, TerminalSessionClient {
    var view: TerminalView? = null
    private var control = false
    var stickyControl = false
    var onNext: () -> Unit = {}
    var onOutput: () -> Unit = {}
    private var function = false

    private fun volume(keyCode: Int, down: Boolean): Boolean {
        if (!Prefs(context).get(VolumeKeys)) return false
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> control = down
            KeyEvent.KEYCODE_VOLUME_UP -> function = down
            else -> return false
        }
        return true
    }
    private val clipboard get() = context.getSystemService(ClipboardManager::class.java)

    override fun onTextChanged(s: TerminalSession) {
        view?.onScreenUpdated()
        onOutput()
    }
    override fun onTitleChanged(s: TerminalSession) {}
    override fun onSessionFinished(s: TerminalSession) = onExit(s)
    override fun onCopyTextToClipboard(s: TerminalSession, text: String) {
        clipboard.setPrimaryClip(ClipData.newPlainText("Lunix", text))
    }
    override fun onPasteTextFromClipboard(s: TerminalSession) {
        clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.let { s.emulator?.paste(it.toString()) }
    }
    override fun onBell(s: TerminalSession) {}
    override fun onColorsChanged(s: TerminalSession) {}
    override fun onTerminalCursorStateChange(state: Boolean) {}
    override fun getTerminalCursorStyle(): Int? = null

    override fun onScale(scale: Float) = 1f
    override fun onSingleTapUp(e: MotionEvent) {
        restoreCursor()
        view?.let { it.requestFocus(); context.getSystemService(InputMethodManager::class.java).showSoftInput(it, 0) }
    }
    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = true
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) { if (!copyMode) restoreCursor() }

    private fun restoreCursor() {
        val parent = view?.parent as? ViewGroup ?: return
        for (i in 0 until parent.childCount) parent.getChildAt(i).visibility = View.VISIBLE
    }
    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession) = volume(keyCode, true)
    override fun onKeyUp(keyCode: Int, e: KeyEvent) = volume(keyCode, false)
    override fun onLongPress(event: MotionEvent) = false
    override fun readControlKey() = control || stickyControl
    override fun readAltKey() = false
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean {
        if (!function) return false
        if (Character.toLowerCase(codePoint) == 'n'.code) { onNext(); return true }
        val sequence = when (Character.toLowerCase(codePoint)) {
            'e'.code -> "\u001b"
            't'.code -> "\t"
            'w'.code -> "\u001b[A"
            's'.code -> "\u001b[B"
            'd'.code -> "\u001b[C"
            'a'.code -> "\u001b[D"
            else -> return false
        }
        session.write(sequence)
        return true
    }
    override fun onEmulatorSet() {}

    override fun logError(tag: String?, message: String?) {}
    override fun logWarn(tag: String?, message: String?) {}
    override fun logInfo(tag: String?, message: String?) {}
    override fun logDebug(tag: String?, message: String?) {}
    override fun logVerbose(tag: String?, message: String?) {}
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
    override fun logStackTrace(tag: String?, e: Exception?) {}
}
