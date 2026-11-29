package org.lunix

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.termux.terminal.TerminalEmulator
import com.termux.view.TerminalView
import kotlin.math.abs
import kotlin.math.hypot

/** Trackpad-style cursor drawn over the terminal. It reports xterm mouse events. */
@SuppressLint("ViewConstructor")
class CursorLayer(context: Context, private val terminal: TerminalView) : View(context) {
    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val prefs = Prefs(context)
    private val image = prefs.cursorBitmap()
    private val size = prefs.get(CursorSize)
    private val speed = prefs.get(CursorSpeed)
    private val holdDelay = prefs.get(HoldDelay).toLong()
    private val scrollStep = prefs.get(ScrollStep) * density
    private val inverted = prefs.get(InvertScroll)
    private val haptics = prefs.get(Haptics)
    private var cx = 40 * density
    private var cy = 40 * density
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var scrollRest = 0f
    private var moved = false
    private var twoFingers = false
    private var dragging = false
    private var threeFingers = false
    private val arrow = Path().apply {
        moveTo(0f, 0f); lineTo(0f, 18f); lineTo(4.5f, 14f); lineTo(8f, 21f)
        lineTo(11f, 19.5f); lineTo(7.5f, 13f); lineTo(13f, 13f); close()
        transform(Matrix().apply { setScale(density * size, density * size) })
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val hold = Runnable {
        dragging = true
        if (haptics) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        send(TerminalEmulator.MOUSE_LEFT_BUTTON, true)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.translate(cx, cy)
        image?.let {
            val scale = 28 * density * size / maxOf(it.width, it.height)
            val w = it.width * scale
            val h = it.height * scale
            val left = -w * prefs.get(HotspotX)
            val top = -h * prefs.get(HotspotY)
            paint.style = Paint.Style.FILL; paint.color = Color.WHITE
            canvas.drawBitmap(it, null, RectF(left, top, left + w, top + h), paint)
            return
        }
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        canvas.drawPath(arrow, paint)
        paint.style = Paint.Style.STROKE; paint.color = Color.BLACK; paint.strokeWidth = density
        canvas.drawPath(arrow, paint)
    }

    private fun send(button: Int, pressed: Boolean) {
        val emulator = terminal.mEmulator ?: return
        if (!emulator.isMouseTrackingActive) return
        val column = (cx / terminal.mRenderer.fontWidth).toInt() + 1
        val row = (cy / terminal.mRenderer.fontLineSpacing).toInt() + 1
        emulator.sendMouseEvent(button, column.coerceIn(1, emulator.mColumns), row.coerceIn(1, emulator.mRows), pressed)
    }

    private fun click(button: Int) { send(button, true); send(button, false) }

    private fun moveCursor(x: Float, y: Float) {
        cx = x.coerceIn(0f, width - 1f)
        cy = y.coerceIn(0f, height - 1f)
        invalidate()
        if (dragging) send(TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, true)
    }

    private fun showKeyboard() {
        // Editors enable mouse tracking, yet still need the keyboard after a tap.
        if (terminal.mEmulator?.isMouseTrackingActive == true && !prefs.get(TapKeyboard)) return
        terminal.requestFocus()
        context.getSystemService(InputMethodManager::class.java).showSoftInput(terminal, 0)
    }

    /** Reuses TerminalView scrolling: scrollback, alternate screen and mouse wheel. */
    private fun scroll(up: Boolean) {
        val properties = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val coords = MotionEvent.PointerCoords().apply {
            x = cx; y = cy
            setAxisValue(MotionEvent.AXIS_VSCROLL, if (up) 1f else -1f)
        }
        val now = android.os.SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(properties),
            arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        terminal.onGenericMotionEvent(event)
        event.recycle()
    }

    private fun centroidY(e: MotionEvent) = (0 until e.pointerCount).map { e.getY(it) }.average().toFloat()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.isFromSource(InputDevice.SOURCE_MOUSE)) return mouse(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y
                moved = false; twoFingers = false; threeFingers = false; dragging = false; scrollRest = 0f
                postDelayed(hold, holdDelay)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                removeCallbacks(hold)
                release()
                twoFingers = true
                if (e.pointerCount == 3) threeFingers = true
                lastY = centroidY(e); downY = lastY
            }
            MotionEvent.ACTION_MOVE -> if (twoFingers) {
                if (e.pointerCount < 2) return true
                val y = centroidY(e)
                if (abs(y - downY) > slop) moved = true
                if (moved) scrollRest += y - lastY
                lastY = y
                val step = scrollStep
                while (abs(scrollRest) >= step) {
                    // Content follows the fingers.
                    scroll((scrollRest > 0) != inverted)
                    scrollRest -= if (scrollRest > 0) step else -step
                }
            } else {
                if (!moved && hypot(e.x - downX, e.y - downY) > slop) {
                    moved = true
                    removeCallbacks(hold)
                }
                if (moved) moveCursor(cx + (e.x - lastX) * speed, cy + (e.y - lastY) * speed)
                lastX = e.x; lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(hold)
                val quick = e.eventTime - e.downTime < holdDelay
                if (dragging) release()
                else if (!moved && quick) {
                    if (threeFingers) selectText()
                    else if (twoFingers) click(2) else { click(TerminalEmulator.MOUSE_LEFT_BUTTON); showKeyboard() }
                }
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(hold); release() }
        }
        return true
    }

    /** Steps aside so TerminalView's own selection handles and Copy/Paste menu can be used. */
    private fun selectText() {
        visibility = GONE
        Toast.makeText(context, "Long-press to select text. Tap to return to the cursor.", Toast.LENGTH_LONG).show()
    }

    private fun release() {
        if (dragging) send(TerminalEmulator.MOUSE_LEFT_BUTTON, false)
        dragging = false
    }

    // Physical mouse: absolute position, left and right buttons.
    private var button = 0
    private fun mouse(e: MotionEvent): Boolean {
        moveCursor(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                button = if (e.buttonState and MotionEvent.BUTTON_SECONDARY != 0) 2 else 0
                send(button, true)
                dragging = button == 0
                showKeyboard()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { send(button, false); dragging = false }
        }
        return true
    }

    override fun onHoverEvent(e: MotionEvent): Boolean { moveCursor(e.x, e.y); return true }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean = terminal.onGenericMotionEvent(e)
}
