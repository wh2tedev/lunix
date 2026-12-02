package org.lunix

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.ListPopupWindow
import com.termux.terminal.TerminalEmulator
import com.termux.view.TerminalView
import org.lunix.pointer.PointerEngine
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Touchpad-style pointer over the terminal. PointerEngine turns touches into mouse actions;
 * this view applies them: terminal mouse reporting when a program asks for it, otherwise
 * text selection, paste and a context menu, as a desktop terminal would.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class CursorLayer(context: Context, private val terminal: TerminalView) : View(context) {
    private class Sel(val x1: Int, val y1: Int, val x2: Int, val y2: Int)

    private val prefs = Prefs(context)
    private val density = resources.displayMetrics.density
    private val image = prefs.cursorBitmap()
    private val size = prefs.get(CursorSize)
    private var cx = 40 * density
    private var cy = 40 * density
    private var leftDown = false
    private var lastButtons = 0

    private var selection: Sel? = null
    private var anchor: IntArray? = null
    private var selecting = false
    private var primary = ""
    private var clickCount = 0
    private var lastClickTime = 0L
    private var lastClickX = 0f
    private var lastClickY = 0f

    private val arrow = Path().apply {
        moveTo(0f, 0f); lineTo(0f, 18f); lineTo(4.5f, 14f); lineTo(8f, 21f)
        lineTo(11f, 19.5f); lineTo(7.5f, 13f); lineTo(13f, 13f); close()
        transform(Matrix().apply { setScale(density * size, density * size) })
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlight = Paint().apply { color = Color.argb(90, 120, 170, 255) }

    private val engine = PointerEngine(object : PointerEngine.Sink {
        override fun move(dx: Float, dy: Float) = moveBy(dx, dy)
        override fun button(button: Int, pressed: Boolean) = this@CursorLayer.press(button, pressed)
        override fun scroll(notches: Int) = wheel(notches)
        override fun keyboard() = toggleKeyboard(terminal)
    }).also {
        it.density = density
        it.speed = prefs.get(PointerSpeed)
        it.natural = !prefs.get(InvertScroll)
        it.accelerate = prefs.get(PointerAccel)
    }

    private val xs = FloatArray(10)
    private val ys = FloatArray(10)
    private var ticking = false
    private val frameCallback = Choreographer.FrameCallback {
        ticking = false
        engine.tick(SystemClock.uptimeMillis())
        scheduleTick()
    }

    private fun scheduleTick() {
        if (!engine.wantsTick() || ticking) return
        ticking = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        engine.cancel()
        super.onDetachedFromWindow()
    }

    private fun lineHeight() = terminal.mRenderer.fontLineSpacing.toFloat()

    // ----- terminal geometry -----

    private val topRowField = runCatching {
        TerminalView::class.java.getDeclaredField("mTopRow").apply { isAccessible = true }
    }.getOrNull()

    /** Scrollback offset of the terminal view: 0 at the bottom, negative when scrolled up. */
    private fun topRow(): Int = runCatching { topRowField?.getInt(terminal) ?: 0 }.getOrDefault(0)

    /** Column and absolute row (negative in scrollback) under a point. */
    private fun cell(x: Float, y: Float): IntArray? {
        val emulator = terminal.mEmulator ?: return null
        val col = (x / terminal.mRenderer.fontWidth).toInt().coerceIn(0, emulator.mColumns - 1)
        val row = (y / terminal.mRenderer.fontLineSpacing).toInt().coerceIn(0, emulator.mRows - 1)
        return intArrayOf(col, row + topRow())
    }

    // ----- drawing -----

    override fun onDraw(canvas: Canvas) {
        drawSelection(canvas)
        canvas.save()
        canvas.translate(cx, cy)
        val picture = image
        if (picture != null) {
            val scale = 28 * density * size / maxOf(picture.width, picture.height)
            val w = picture.width * scale
            val h = picture.height * scale
            val left = -w * prefs.get(HotspotX)
            val top = -h * prefs.get(HotspotY)
            paint.style = Paint.Style.FILL; paint.color = Color.WHITE
            canvas.drawBitmap(picture, null, RectF(left, top, left + w, top + h), paint)
        } else {
            paint.style = Paint.Style.FILL; paint.color = Color.WHITE
            canvas.drawPath(arrow, paint)
            paint.style = Paint.Style.STROKE; paint.color = Color.BLACK; paint.strokeWidth = density
            canvas.drawPath(arrow, paint)
        }
        canvas.restore()
    }

    private fun drawSelection(canvas: Canvas) {
        val s = selection ?: return
        val emulator = terminal.mEmulator ?: return
        val top = topRow()
        val w = terminal.mRenderer.fontWidth
        val h = terminal.mRenderer.fontLineSpacing.toFloat()
        for (r in 0 until emulator.mRows) {
            val y = r + top
            if (y < s.y1 || y > s.y2) continue
            val from = if (y == s.y1) s.x1 else 0
            val to = if (y == s.y2) s.x2 else emulator.mColumns - 1
            canvas.drawRect(from * w, r * h, (to + 1) * w, (r + 1) * h, highlight)
        }
    }

    // ----- touch input -----

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.isFromSource(InputDevice.SOURCE_MOUSE)) return mouse(e)
        if (e.actionMasked == MotionEvent.ACTION_CANCEL) {
            engine.cancel()
            return true
        }
        val skip = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
        var n = 0
        if (e.actionMasked != MotionEvent.ACTION_UP) {
            for (i in 0 until minOf(e.pointerCount, xs.size)) {
                if (i == skip) continue
                xs[n] = e.getX(i)
                ys[n] = e.getY(i)
                n++
            }
        }
        // One wheel notch moves three lines, so content follows the fingers.
        engine.scrollStepPx = 3f * lineHeight()
        engine.frame(e.eventTime, n, xs, ys)
        scheduleTick()
        return true
    }

    // ----- physical mouse: absolute position, three buttons, wheel -----

    private fun mouse(e: MotionEvent): Boolean {
        place(e.x, e.y)
        val state = if (e.actionMasked == MotionEvent.ACTION_CANCEL) 0 else e.buttonState
        val changed = state xor lastButtons
        listOf(MotionEvent.BUTTON_PRIMARY to 0, MotionEvent.BUTTON_TERTIARY to 1, MotionEvent.BUTTON_SECONDARY to 2)
            .forEach { (mask, id) -> if (changed and mask != 0) press(id, state and mask != 0) }
        lastButtons = state
        return true
    }

    override fun onHoverEvent(e: MotionEvent): Boolean { place(e.x, e.y); return true }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean = terminal.onGenericMotionEvent(e)

    // ----- actions -----

    private fun moveBy(dx: Float, dy: Float) = place(cx + dx, cy + dy)

    private fun place(x: Float, y: Float) {
        cx = x.coerceIn(0f, maxOf(0f, width - 1f))
        cy = y.coerceIn(0f, maxOf(0f, height - 1f))
        if (leftDown) {
            val emulator = terminal.mEmulator
            if (emulator != null && emulator.isMouseTrackingActive) report(TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, true)
            else if (selecting) extendSelection()
        }
        invalidate()
    }

    private fun report(button: Int, pressed: Boolean) {
        val emulator = terminal.mEmulator ?: return
        val column = ((cx / terminal.mRenderer.fontWidth).toInt() + 1).coerceIn(1, emulator.mColumns)
        val row = ((cy / terminal.mRenderer.fontLineSpacing).toInt() + 1).coerceIn(1, emulator.mRows)
        emulator.sendMouseEvent(button, column, row, pressed)
    }

    /** Buttons: 0 left, 1 middle, 2 right. */
    private fun press(button: Int, pressed: Boolean) {
        val emulator = terminal.mEmulator ?: return
        if (button == 0) leftDown = pressed
        if (emulator.isMouseTrackingActive) {
            report(button, pressed)
            return
        }
        when (button) {
            0 -> if (pressed) startSelection() else finishSelection()
            1 -> if (pressed && primary.isNotEmpty()) emulator.paste(primary)
            2 -> if (pressed) showMenu()
        }
    }

    private fun wheel(notches: Int) {
        repeat(abs(notches)) {
            val properties = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
            val coords = MotionEvent.PointerCoords().apply {
                x = cx; y = cy
                setAxisValue(MotionEvent.AXIS_VSCROLL, if (notches > 0) 1f else -1f)
            }
            val now = SystemClock.uptimeMillis()
            val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(properties),
                arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
            terminal.onGenericMotionEvent(event)
            event.recycle()
        }
        invalidate()
    }

    // ----- selection: drag, double click for a word, triple click for a line -----

    private fun startSelection() {
        val now = SystemClock.uptimeMillis()
        val near = hypot(cx - lastClickX, cy - lastClickY) < 8 * density
        clickCount = if (now - lastClickTime < 400 && near) clickCount % 3 + 1 else 1
        lastClickTime = now; lastClickX = cx; lastClickY = cy
        anchor = cell(cx, cy) ?: return
        selecting = true
        selection = null
        extendSelection()
    }

    private fun extendSelection() {
        val a = anchor ?: return
        val h = cell(cx, cy) ?: return
        selection = compute(a, h, clickCount)
        invalidate()
    }

    private fun finishSelection() {
        selecting = false
        anchor = null
        selection?.let { primary = textOf(it) }
    }

    private fun compute(a: IntArray, h: IntArray, mode: Int): Sel? {
        val emulator = terminal.mEmulator ?: return null
        return when (mode) {
            1 -> if (a[0] == h[0] && a[1] == h[1]) null else
                if (a[1] < h[1] || (a[1] == h[1] && a[0] <= h[0])) Sel(a[0], a[1], h[0], h[1]) else Sel(h[0], h[1], a[0], a[1])
            2 -> {
                val wa = word(a)
                val wh = word(h)
                if (h[1] > a[1] || (h[1] == a[1] && h[0] >= a[0])) Sel(wa[0], a[1], wh[1], h[1]) else Sel(wh[0], h[1], wa[1], a[1])
            }
            else -> Sel(0, minOf(a[1], h[1]), emulator.mColumns - 1, maxOf(a[1], h[1]))
        }
    }

    private fun wordChar(c: Char) = c.isLetterOrDigit() || c in "-,./?%&#:_=+@~"

    /** Start and end column of the word at a cell. Wide characters are treated as one column. */
    private fun word(c: IntArray): IntArray {
        val emulator = terminal.mEmulator ?: return intArrayOf(c[0], c[0])
        val text = emulator.screen.getSelectedText(0, c[1], emulator.mColumns - 1, c[1])
        val i = c[0]
        if (i >= text.length || !wordChar(text[i])) return intArrayOf(i, i)
        var start = i
        var end = i
        while (start > 0 && wordChar(text[start - 1])) start--
        while (end < text.length - 1 && wordChar(text[end + 1])) end++
        return intArrayOf(start, end)
    }

    private fun textOf(s: Sel): String = terminal.mEmulator?.screen?.getSelectedText(s.x1, s.y1, s.x2, s.y2).orEmpty()

    /** Called when the program prints. A selection no longer matches the screen then. */
    fun outputArrived() {
        if (!selecting && selection != null) {
            selection = null
            invalidate()
        }
    }

    // ----- context menu -----

    private fun showMenu() {
        val emulator = terminal.mEmulator ?: return
        val items = buildList {
            if (selection != null) add("Copy")
            add("Paste")
            add("Select all")
        }
        val popup = ListPopupWindow(context)
        popup.anchorView = this
        popup.setAdapter(ArrayAdapter(context, android.R.layout.simple_list_item_1, items))
        popup.width = (200 * density).toInt()
        popup.horizontalOffset = (cx - 4 * density).toInt()
        popup.verticalOffset = (cy - height).toInt()
        popup.isModal = true
        popup.setOnItemClickListener { _, _, position, _ ->
            popup.dismiss()
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            when (items[position]) {
                "Copy" -> selection?.let { clipboard.setPrimaryClip(ClipData.newPlainText("Lunix", textOf(it))) }
                "Paste" -> clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.let { emulator.paste(it) }
                else -> {
                    val top = topRow()
                    selection = Sel(0, top, emulator.mColumns - 1, top + emulator.mRows - 1)
                    primary = selection?.let { textOf(it) }.orEmpty()
                    invalidate()
                }
            }
        }
        popup.show()
    }
}
