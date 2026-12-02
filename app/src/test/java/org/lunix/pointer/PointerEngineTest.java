package org.lunix.pointer;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PointerEngineTest {
    private final List<String> log = new ArrayList<>();
    private float moved;
    private final PointerEngine engine = new PointerEngine(new PointerEngine.Sink() {
        public void move(float dx, float dy) { moved += (float) Math.hypot(dx, dy); log.add("move"); }
        public void button(int b, boolean down) { log.add("LMR".charAt(b) + (down ? "+" : "-")); }
        public void scroll(int n) { log.add("scroll" + n); }
        public void keyboard() { log.add("kbd"); }
    });

    private void touch(long t, float... xy) {
        int n = xy.length / 2;
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) { xs[i] = xy[2 * i]; ys[i] = xy[2 * i + 1]; }
        engine.frame(t, n, xs, ys);
    }
    private void up(long t) { engine.frame(t, 0, new float[0], new float[0]); }
    private String clicks() {
        StringBuilder b = new StringBuilder();
        for (String e : log) if (!e.equals("move") && !e.startsWith("scroll")) b.append(e);
        return b.toString();
    }
    private int scrolled() {
        int total = 0;
        for (String e : log) if (e.startsWith("scroll")) total += Integer.parseInt(e.substring(6));
        return total;
    }

    @Test public void tapClicksLeft() { touch(0, 100, 100); up(100); assertEquals("L+L-", clicks()); }
    @Test public void slowHoldDoesNotClick() { touch(0, 100, 100); up(400); assertEquals("", clicks()); }
    @Test public void movementBeyondSlopMovesWithoutClick() {
        touch(0, 100, 100); touch(16, 140, 100); up(32);
        assertTrue(moved > 0); assertEquals("", clicks());
    }
    @Test public void doubleTapIsTwoClicks() {
        touch(0, 100, 100); up(80); touch(160, 100, 100); up(230);
        assertEquals("L+L-L+L-", clicks());
    }
    @Test public void tapThenDragHoldsLeftButton() {
        touch(0, 100, 100); up(80); touch(200, 100, 100); touch(216, 150, 100); touch(232, 200, 100); up(250);
        assertEquals("L+L-L+L-", clicks());
        assertTrue(log.indexOf("L+") < log.lastIndexOf("L+"));
        int press = log.lastIndexOf("L+"), release = log.lastIndexOf("L-");
        assertTrue(log.subList(press, release).contains("move"));
    }
    @Test public void tapThenHoldStartsDragWithoutMoving() {
        touch(0, 100, 100); up(80); touch(150, 100, 100);
        engine.tick(300);
        assertEquals("L+L-", clicks());
        engine.tick(400);
        assertEquals("L+L-L+", clicks());
        up(600);
        assertEquals("L+L-L+L-", clicks());
    }
    @Test public void tapWaitEndsAfterTimeout() {
        touch(0, 100, 100); up(80);
        assertTrue(engine.wantsTick());
        engine.tick(500);
        assertFalse(engine.wantsTick());
    }
    @Test public void twoFingerTapIsRightClick() { touch(0, 100, 100, 200, 100); up(100); assertEquals("R+R-", clicks()); }
    @Test public void threeFingerTapIsMiddleClick() { touch(0, 100, 100, 200, 100, 300, 100); up(100); assertEquals("M+M-", clicks()); }
    @Test public void fourFingerTapTogglesKeyboard() {
        touch(0, 100, 100, 200, 100, 300, 100, 400, 100); up(100);
        assertEquals("kbd", log.get(log.size() - 1));
    }
    @Test public void threeFingerSwipeDoesNothing() {
        touch(0, 100, 100, 200, 100, 300, 100); touch(50, 100, 300, 200, 300, 300, 300); up(100);
        assertEquals(0, log.size());
    }
    @Test public void twoFingerScrollFollowsFingersWhenNatural() {
        engine.scrollStepPx = 40;
        touch(0, 100, 100, 200, 100); touch(50, 100, 150, 200, 150); touch(100, 100, 250, 200, 250); up(500);
        assertEquals(3, scrolled());
        assertEquals("", clicks());
    }
    @Test public void invertedScrollReversesDirection() {
        engine.scrollStepPx = 40; engine.natural = false;
        touch(0, 100, 100, 200, 100); touch(50, 100, 150, 200, 150); touch(100, 100, 250, 200, 250); up(500);
        assertEquals(-3, scrolled());
    }
    @Test public void fastSwipeContinuesWithMomentumThenStops() {
        engine.scrollStepPx = 40;
        long t = 0;
        float y = 100;
        touch(t, 100, y, 200, y);
        for (int i = 0; i < 8; i++) { t += 16; y += 24; touch(t, 100, y, 200, y); }
        up(t + 10);
        int before = scrolled();
        assertTrue(engine.wantsTick());
        long now = t + 10;
        int guard = 0;
        while (engine.wantsTick() && guard++ < 2000) { now += 16; engine.tick(now); }
        assertTrue(scrolled() > before);
        assertFalse(engine.wantsTick());
    }
    @Test public void pausedFingersDoNotFling() {
        engine.scrollStepPx = 40;
        touch(0, 100, 100, 200, 100); touch(16, 100, 160, 200, 160); touch(32, 100, 220, 200, 220);
        up(500);
        assertFalse(engine.wantsTick());
    }
    @Test public void accelerationGrowsWithSpeedWithinBounds() {
        float last = 0;
        for (float v = 0; v <= 3000; v += 50) {
            float f = PointerEngine.factor(v);
            assertTrue(f >= last - 1e-6f);
            assertTrue(f >= 0.75f - 1e-6f && f <= 3.2f + 1e-6f);
            last = f;
        }
        assertTrue(PointerEngine.factor(2000) > 2 * PointerEngine.factor(10));
    }
    @Test public void flatProfileMovesOneToOne() {
        engine.accelerate = false;
        touch(0, 100, 100); touch(16, 200, 100); up(32);
        assertEquals(100f, moved, 0.01f);
    }
    @Test public void cancelReleasesDraggedButton() {
        touch(0, 100, 100); up(80); touch(150, 100, 100); touch(166, 160, 100);
        engine.cancel();
        assertEquals("L+L-L+L-", clicks());
    }
}
