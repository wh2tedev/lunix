package org.lunix.pointer;

/**
 * Touchpad-style pointer engine modelled on libinput: tap to click, tap-and-drag,
 * two-finger scroll with momentum, and multi-finger taps. It has no Android dependencies.
 *
 * Feed it the full set of touching fingers after every touch event, and call tick() while
 * wantsTick() is true. Times are in milliseconds, distances in pixels.
 */
public final class PointerEngine {
    public interface Sink {
        void move(float dx, float dy);
        void button(int button, boolean pressed);
        /** Positive scrolls toward older content, like a wheel notch up. */
        void scroll(int notches);
        void keyboard();
    }

    public static final int LEFT = 0, MIDDLE = 1, RIGHT = 2;

    public float density = 1f;
    public float speed = 1f;
    public float scrollStepPx = 48f;
    public boolean natural = true;
    public boolean accelerate = true;

    private static final long TAP_MS = 200, MULTI_TAP_MS = 300, DRAG_WINDOW_MS = 300;
    private static final float SLOP_DP = 10f, FLING_MIN_DP_PER_S = 150f, STOP_DP_PER_S = 20f;
    private static final double FLING_TAU_MS = 325.0;

    private enum S { IDLE, ONE_DOWN, MOVING, TAP_WAIT, TAP_PENDING, DRAGGING, MULTI, MOMENTUM }

    private final Sink sink;
    private S s = S.IDLE;
    private int prevN;
    private long firstT, downT, lastTapT, lastT, lastTick;
    private float sx, sy, lx, ly, speedEma;
    private int maxN, lastMultiN;
    private float cx0, cy0, sp0, lcy, scrollAcc, vel;
    private boolean multiMoved, scrolling;

    public PointerEngine(Sink sink) { this.sink = sink; }

    /** Pointer speed multiplier for a finger speed in dp per second (adaptive profile). */
    public static float factor(float dpPerSecond) {
        float t = Math.max(0f, Math.min(1f, (dpPerSecond - 40f) / (1600f - 40f)));
        t = t * t * (3f - 2f * t);
        return 0.75f + (3.2f - 0.75f) * t;
    }

    public boolean wantsTick() { return s == S.TAP_WAIT || s == S.TAP_PENDING || s == S.MOMENTUM; }

    public void cancel() {
        if (s == S.DRAGGING) sink.button(LEFT, false);
        s = S.IDLE;
        prevN = 0;
    }

    public void frame(long t, int n, float[] xs, float[] ys) {
        if (n <= 0) { allUp(t); return; }
        float cx = 0, cy = 0;
        for (int i = 0; i < n; i++) { cx += xs[i]; cy += ys[i]; }
        cx /= n; cy /= n;
        float sp = 0;
        for (int i = 0; i < n; i++) sp += (float) Math.hypot(xs[i] - cx, ys[i] - cy);
        sp /= n;
        if (prevN == 0) firstDown(t, cx, cy);
        prevN = n;
        if (n >= 2 && s != S.MULTI) enterMulti(n, cx, cy, sp);
        if (s == S.MULTI) multiUpdate(t, n, cx, cy, sp); else singleUpdate(t, cx, cy);
        lastT = t;
    }

    public void tick(long t) {
        switch (s) {
            case TAP_WAIT:
                if (t - lastTapT > DRAG_WINDOW_MS) s = S.IDLE;
                break;
            case TAP_PENDING:
                if (t - downT > TAP_MS) { sink.button(LEFT, true); s = S.DRAGGING; }
                break;
            case MOMENTUM: {
                long dt = t - lastTick;
                if (dt <= 0) break;
                lastTick = t;
                vel *= (float) Math.exp(-dt / FLING_TAU_MS);
                if (Math.abs(vel) < STOP_DP_PER_S / 1000f * density) { s = S.IDLE; break; }
                push(vel * dt);
                break;
            }
            default:
                break;
        }
    }

    private void firstDown(long t, float cx, float cy) {
        if (s == S.MOMENTUM) s = S.IDLE;
        firstT = t; downT = t; lastT = t;
        sx = lx = cx; sy = ly = cy;
        speedEma = 0;
        s = (s == S.TAP_WAIT && t - lastTapT <= DRAG_WINDOW_MS) ? S.TAP_PENDING : S.ONE_DOWN;
    }

    private void singleUpdate(long t, float cx, float cy) {
        float slop = SLOP_DP * density;
        switch (s) {
            case ONE_DOWN:
                if (Math.hypot(cx - sx, cy - sy) > slop) {
                    s = S.MOVING;
                    motion(cx - sx, cy - sy, t - downT);
                    lx = cx; ly = cy;
                }
                break;
            case TAP_PENDING:
                if (Math.hypot(cx - sx, cy - sy) > slop) {
                    sink.button(LEFT, true);
                    s = S.DRAGGING;
                    motion(cx - sx, cy - sy, t - downT);
                    lx = cx; ly = cy;
                }
                break;
            case MOVING:
            case DRAGGING:
                motion(cx - lx, cy - ly, t - lastT);
                lx = cx; ly = cy;
                break;
            default:
                break;
        }
    }

    private void motion(float dx, float dy, long dt) {
        if (dx == 0 && dy == 0) return;
        float v = (float) Math.hypot(dx, dy) / density / Math.max(1, dt) * 1000f;
        speedEma = speedEma == 0 ? v : 0.5f * v + 0.5f * speedEma;
        float f = accelerate ? factor(speedEma) : 1f;
        sink.move(dx * f * speed, dy * f * speed);
    }

    private void enterMulti(int n, float cx, float cy, float sp) {
        if (s == S.DRAGGING) sink.button(LEFT, false);
        multiMoved = s == S.MOVING;
        s = S.MULTI;
        maxN = n; lastMultiN = n;
        cx0 = cx; cy0 = cy; sp0 = sp; lcy = cy;
        scrollAcc = 0; vel = 0; scrolling = false;
    }

    private void multiUpdate(long t, int n, float cx, float cy, float sp) {
        if (n != lastMultiN) {
            lastMultiN = n;
            if (n > maxN) maxN = n;
            cx0 = cx; cy0 = cy; sp0 = sp; lcy = cy;
            return;
        }
        float slop = SLOP_DP * density;
        if (n == 2 && maxN == 2) {
            if (!scrolling && Math.hypot(cx - cx0, cy - cy0) > slop) { scrolling = true; multiMoved = true; }
            else if (!scrolling && Math.abs(sp - sp0) > slop) multiMoved = true;
            if (scrolling) {
                float dy = cy - lcy;
                vel = 0.6f * (dy / Math.max(1, t - lastT)) + 0.4f * vel;
                push(dy);
            }
            lcy = cy;
        } else if (Math.hypot(cx - cx0, cy - cy0) > slop) {
            multiMoved = true;
        }
    }

    private void push(float dy) {
        scrollAcc += natural ? dy : -dy;
        while (scrollAcc >= scrollStepPx) { sink.scroll(1); scrollAcc -= scrollStepPx; }
        while (scrollAcc <= -scrollStepPx) { sink.scroll(-1); scrollAcc += scrollStepPx; }
    }

    private void allUp(long t) {
        prevN = 0;
        switch (s) {
            case ONE_DOWN:
            case TAP_PENDING:
                if (t - downT <= TAP_MS) { click(LEFT); lastTapT = t; s = S.TAP_WAIT; } else s = S.IDLE;
                break;
            case DRAGGING:
                sink.button(LEFT, false);
                s = S.IDLE;
                break;
            case MULTI:
                if (!multiMoved && t - firstT <= MULTI_TAP_MS) {
                    if (maxN == 2) click(RIGHT); else if (maxN == 3) click(MIDDLE); else sink.keyboard();
                    s = S.IDLE;
                } else if (scrolling && t - lastT < 80 && Math.abs(vel) >= FLING_MIN_DP_PER_S / 1000f * density) {
                    s = S.MOMENTUM;
                    lastTick = t;
                } else s = S.IDLE;
                break;
            case MOVING:
                s = S.IDLE;
                break;
            default:
                break;
        }
    }

    private void click(int button) { sink.button(button, true); sink.button(button, false); }
}
