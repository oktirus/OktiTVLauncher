package ua.oktirus.tv.okti.effects;

/** Continuous ellipse with a velocity-matched transfer when D-pad focus changes. */
final class OrbitFlight {
    private static final double TWO_PI = 2.0 * Math.PI;
    private static final int TRAIL_CAPACITY = 24;
    private static final int TRAIL_INTERVAL_MS = 18;

    private final int periodMs;
    private final float width, height;
    private final float[] trailX = new float[TRAIL_CAPACITY];
    private final float[] trailY = new float[TRAIL_CAPACITY];
    private final long[] trailTime = new long[TRAIL_CAPACITY];
    private int trailHead, trailCount;

    private boolean positioned;
    private long epoch, start, duration, holdMs, travelMs;
    private float targetX, targetY, targetRadius;
    private float fromX, fromY, fromRadius, fromVx, fromVy, fromVr, lift;
    private float centerX, centerY, centerVx, centerVy, radiusVelocity;
    private float x, y, radius, depth, bank, transfer;
    private float progress = 1f;

    OrbitFlight(int periodMs, float width, float height) {
        this.periodMs = periodMs;
        this.width = width;
        this.height = height;
    }

    void launch(float cx, float cy, float r, long now) {
        launch(cx, cy, r, now, 520L, 400L, 0.95f);
    }

    void launch(float cx, float cy, float r, long now, long baseMs, long extraMs, float liftRatio) {
        launch(cx, cy, r, now, baseMs, extraMs, liftRatio, 0L, 0f);
    }

    void launch(float cx, float cy, float r, long now, long baseMs, long extraMs, float liftRatio,
                long takeoffMs, float landingFraction) {
        if (!positioned || r <= 0f) return;
        sample(now);
        fromX = centerX;
        fromY = centerY;
        fromRadius = radius;
        fromVx = centerVx;
        fromVy = centerVy;
        fromVr = radiusVelocity;
        float distance = (float) Math.hypot(cx - fromX, cy - fromY);
        start = now;
        duration = baseMs + Math.min(extraMs, Math.round(65f * distance / r));
        holdMs = takeoffMs;
        travelMs = Math.max(1L, duration - holdMs - Math.round(duration * landingFraction));
        lift = Math.min(r * liftRatio, distance * 0.24f);
        setTarget(cx, cy, r);
    }

    void advance(float cx, float cy, float r, long now, float viewportWidth, float clearance) {
        if (!positioned) {
            positioned = true;
            epoch = now;
        }
        setTarget(cx, cy, r);
        sample(now);
        // Compress the curve at the edge so the figure stays in view around the end cards.
        float margin = Math.min(radius * clearance, viewportWidth * 0.25f);
        if (margin > 0f) {
            if (x < 2f * margin) {
                x = margin + margin * margin / (3f * margin - x);
            } else if (x > viewportWidth - 2f * margin) {
                x = viewportWidth - margin - margin * margin / (3f * margin - viewportWidth + x);
            }
        }
        if (trailCount == 0 || now - trailTime[index(trailCount - 1)] >= TRAIL_INTERVAL_MS) {
            int i = index(trailCount);
            trailX[i] = x;
            trailY[i] = y;
            trailTime[i] = now;
            if (trailCount == TRAIL_CAPACITY) trailHead = index(1);
            else trailCount++;
        }
    }

    private void setTarget(float cx, float cy, float r) {
        targetX = cx;
        targetY = cy;
        targetRadius = r;
    }

    private void sample(long now) {
        centerX = targetX;
        centerY = targetY;
        radius = targetRadius;
        progress = 1f;
        centerVx = centerVy = radiusVelocity = transfer = 0f;
        if (duration > 0L && now - start < duration) {
            progress = Math.max(0f, (now - start) / (float) duration);
            // Allow a perched mascot to push off and settle without sliding its feet.
            float t = Math.min(1f, Math.max(0f, (now - start - holdMs) / (float) travelMs));
            float eased = t * t * (3f - 2f * t);
            float tangent = t * (1f - t) * (1f - t) * travelMs;
            float easedVelocity = 6f * t * (1f - t) / travelMs;
            float tangentVelocity = (1f - t) * (1f - 3f * t);
            float arch = 4f * t * (1f - t);
            centerX = fromX + (targetX - fromX) * eased + fromVx * tangent;
            centerY = fromY + (targetY - fromY) * eased + fromVy * tangent - lift * arch * arch;
            radius = fromRadius + (targetRadius - fromRadius) * eased + fromVr * tangent;
            centerVx = (targetX - fromX) * easedVelocity + fromVx * tangentVelocity;
            centerVy = (targetY - fromY) * easedVelocity + fromVy * tangentVelocity
                    - 8f * lift * arch * (1f - 2f * t) / travelMs;
            radiusVelocity = (targetRadius - fromRadius) * easedVelocity + fromVr * tangentVelocity;
            // Velocity is in pixels/ms; ramp the trail with speed above idle orbital motion.
            transfer = Math.min(1f, 210f * (float) Math.hypot(centerVx, centerVy) / Math.max(1f, radius));
        }

        double phase = TWO_PI * ((now - epoch) % periodMs) / periodMs;
        float sin = (float) Math.sin(phase);
        float cos = (float) Math.cos(phase);
        float omega = (float) (TWO_PI / periodMs);
        float offsetY = -0.32f - height * cos;
        x = centerX + width * radius * sin;
        y = centerY + radius * offsetY;
        depth = 0.5f - 0.5f * cos;
        float vx = centerVx + width * (radius * omega * cos + radiusVelocity * sin);
        float vy = centerVy + radius * omega * height * sin + radiusVelocity * offsetY;
        bank = (float) Math.toDegrees(Math.atan2(vy, Math.abs(vx) + radius * 0.002f)) * 0.28f;
    }

    void reset() {
        positioned = false;
        duration = 0L;
        progress = 1f;
        trailHead = trailCount = 0;
    }

    float x() { return x; }
    float y() { return y; }
    float radius() { return radius; }
    float depth() { return depth; }
    float bank() { return bank; }
    float transfer() { return transfer; }
    float progress() { return progress; }

    boolean isTransferring(long now) { return duration > 0L && now - start < duration; }

    int trailCount() { return trailCount; }
    float trailX(int i) { return trailX[index(i)]; }
    float trailY(int i) { return trailY[index(i)]; }
    long trailTime(int i) { return trailTime[index(i)]; }

    float trailOpacity(int i, long now) {
        return Math.max(0f, 1f - (now - trailTime[index(i)]) / 410f);
    }

    private int index(int i) {
        return (trailHead + i) % TRAIL_CAPACITY;
    }
}
