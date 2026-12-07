package ua.oktirus.tv.okti.effects;

/** A short glide with velocity-matched retargeting and a soft stop above the next icon. */
final class SleighFlight {
    private final float anchorHeight;
    private boolean positioned;
    private float targetX, targetY, targetRadius;
    private float fromX, fromY, fromRadius, vx, vy, vr, lift;
    private long start, duration;

    SleighFlight(float anchorHeight) {
        this.anchorHeight = anchorHeight;
    }

    void attach(float cx, float cy, float radius) {
        targetX = cx;
        targetY = cy - radius * anchorHeight;
        targetRadius = radius;
        positioned = true;
    }

    void launch(float cx, float cy, float radius, long now) {
        if (!positioned || radius <= 0f) return;
        float t = progress(now);
        float x = x(t), y = y(t), r = radius(t);
        if (t < 1f) {
            float d = 6f * t * (1f - t) / duration;
            float v = (1f - t) * (1f - 3f * t);
            vx = (targetX - fromX) * d + vx * v;
            vy = (targetY - fromY) * d + vy * v - 8f * lift * arch(t) * (1f - 2f * t) / duration;
            vr = (targetRadius - fromRadius) * d + vr * v;
        } else {
            vx = vy = vr = 0f;
        }
        fromX = x;
        fromY = y;
        fromRadius = r;
        attach(cx, cy, radius);
        float distance = (float) Math.hypot(targetX - x, targetY - y);
        start = now;
        duration = 430L + Math.min(260L, Math.round(distance * 37f / radius));
        lift = Math.min(radius * 0.46f, distance * 0.13f);
    }

    void reset() {
        positioned = false;
        duration = 0L;
    }

    boolean isFlying(long now) {
        return duration > 0L && now - start < duration;
    }

    long sinceLanding(long now) {
        return duration == 0L ? Long.MAX_VALUE : Math.max(0L, now - start - duration);
    }

    float progress(long now) {
        return duration == 0L ? 1f : Math.max(0f, Math.min(1f, (now - start) / (float) duration));
    }

    float x(float t) { return interpolate(fromX, targetX, vx, t); }
    float y(float t) {
        float arc = arch(t);
        return interpolate(fromY, targetY, vy, t) - lift * arc * arc;
    }
    float radius(float t) { return interpolate(fromRadius, targetRadius, vr, t); }

    private float interpolate(float from, float to, float velocity, float t) {
        return from + (to - from) * t * t * (3f - 2f * t)
                + velocity * duration * t * (1f - t) * (1f - t);
    }

    private static float arch(float t) {
        return 4f * t * (1f - t);
    }
}
