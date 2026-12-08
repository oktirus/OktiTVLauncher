package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;

/** The whole wreath hops between dock cards and lights up after touching down. */
final class MidnightGarlandRenderer {
    static final String ID = "midnight_garland";
    private static final long LANDING_MS = 480L;
    private static final float IGNITION_MS = 350f;

    private final ChristmasWreathRenderer wreath = new ChristmasWreathRenderer();
    private boolean anchored;
    private long startMs, flightMs, frameMs;
    private float originX, originY, originRadius, originAngle, originTilt, originLight;
    private float targetX, targetY, targetRadius, targetAngle, lift;
    private float x, y, radius, angle, tilt = 1f, light = 1f;
    private boolean motion;

    void reset() {
        anchored = false;
        flightMs = 0L;
    }

    boolean isIdle(long nowMs) {
        return flightMs == 0L || nowMs - startMs >= flightMs + LANDING_MS;
    }

    void hopTo(float cx, float cy, float r, long nowMs) {
        if (r <= 0f) return;
        if (!anchored) {
            anchor(cx, cy, r);
            return;
        }
        if (flightMs != 0L) sample(nowMs);
        float distance = (float) Math.hypot(cx - x, cy - y);
        if (distance < 1f) return;
        originX = x;
        originY = y;
        originRadius = radius;
        originAngle = angle % 360f;
        originTilt = tilt;
        originLight = light;
        targetX = cx;
        targetY = cy;
        targetRadius = r;
        targetAngle = originAngle + (cx >= x ? 360f : -360f);
        // Finish upright even when a quick second key press catches the wreath mid-spin.
        targetAngle = Math.round(targetAngle / 360f) * 360f;
        lift = Math.min(r * 1.78f, r * 0.85f + distance * 0.23f);
        flightMs = 460L + Math.round(Math.min(190f, distance / r * 31f));
        startMs = nowMs;
    }

    void updatePose(float cx, float cy, float r, long timeMs, boolean motionEnabled) {
        motion = motionEnabled;
        frameMs = timeMs;
        if (!motion || !anchored || isIdle(timeMs)) {
            anchor(cx, cy, r);
            return;
        }
        // Reconcile the landing point with a dock that may still be scrolling.
        targetX = cx;
        targetY = cy;
        targetRadius = r;
        sample(timeMs);
    }

    private void anchor(float cx, float cy, float r) {
        anchored = true;
        flightMs = 0L;
        x = cx;
        y = cy;
        radius = r;
        angle = 0f;
        tilt = 1f;
        light = 1f;
    }

    private void sample(long timeMs) {
        long elapsed = timeMs - startMs;
        float u = clamp(elapsed / (float) flightMs);
        float travel = smooth(u);
        float arch = 4f * u * (1f - u);
        x = mix(originX, targetX, travel);
        y = mix(originY, targetY, travel) - lift * arch;
        radius = mix(originRadius, targetRadius, travel);
        angle = mix(originAngle, targetAngle, travel);
        tilt = mix(originTilt, 1f, travel) - 0.20f * arch * arch;
        light = originLight * (1f - smooth(clamp(u / 0.14f)));

        if (u == 1f) {
            float landing = elapsed - flightMs;
            float spring = clamp(landing / 200f);
            tilt -= 0.10f * (float) Math.sin(Math.PI * spring) * (1f - spring);
            light = clamp(landing / IGNITION_MS);
        }
    }

    void drawUnderlay(Canvas canvas, float cx, float cy, float r) {
        if (!anchored || flightMs == 0L) {
            wreath.draw(canvas, cx, cy, r, 1f, frameMs, motion);
            return;
        }
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(1f, tilt);
        canvas.rotate(angle);
        wreath.draw(canvas, 0f, 0f, radius, light, frameMs, motion);
        canvas.restoreToCount(save);
    }

    boolean hasAnimatedLights() {
        return wreath.hasTexture();
    }

    void clearTexture() {
        wreath.clearTexture();
    }

    void drawPreview(Canvas canvas, float x, float y, float r) {
        wreath.draw(canvas, x, y, r, 1f, 0L, false);
    }

    private static float clamp(float u) { return Math.max(0f, Math.min(1f, u)); }
    private static float smooth(float u) { return u * u * (3f - 2f * u); }
    private static float mix(float a, float b, float u) { return a + (b - a) * u; }
}
