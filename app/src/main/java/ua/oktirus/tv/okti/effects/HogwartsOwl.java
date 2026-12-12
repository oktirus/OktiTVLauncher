package ua.oktirus.tv.okti.effects;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Foot-registered poses baked from the original owl and articulated raster wings. */
final class HogwartsOwl {
    static final String PLATE = "owl_post-rig";
    static final String POSES = "owl_post-poses";
    static final Set<String> PLATES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(PLATE, POSES)));
    private static final int TILE = 144, COLUMNS = 9, ROWS = 8;
    private static final int FLIGHT_STEPS = 35, LOOK_STEPS = 15, PREEN_STEPS = 19;
    private static final int LOOK_ROW = FLIGHT_STEPS + 1, PREEN_ROW = LOOK_ROW + LOOK_STEPS + 1;
    private static final float FOOT = 241f / 256f;
    private static final float PERCH_SIZE = 0.76f;
    private static final float ORBIT_OFFSET = 0.32f;
    private static final float BODY_TOP = -0.86f;
    private static final Rect REST = new Rect(0, 0, 256, 256);
    private static final Rect BLINK = new Rect(512, 256, 768, 512);
    private static final Rect WING = new Rect(272, 331, 496, 438);

    private final OrbitFlight flight = new OrbitFlight(9000, 0f, 0f);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF dest = new RectF();
    private final Wing leftWing = new Wing(-1f);
    private final Wing rightWing = new Wing(1f);
    private boolean positioned, traveling;
    private long perchedSince, lastFrame, departureAt, departurePoseTime, strokeEpoch;
    private float poseAtLaunch, deployment, heading, desiredHeading, targetX, size;
    private float flare, crouch;
    private float flightCeiling = Float.NEGATIVE_INFINITY;

    void reset() {
        positioned = traveling = false;
        deployment = poseAtLaunch = flare = crouch = 0f;
        heading = desiredHeading = 1f;
        flight.reset();
    }

    void setFlightCeiling(float y) {
        flightCeiling = y;
    }

    void hopTo(float x, float y, float radius, long now) {
        if (!positioned || radius <= 0f) return;
        if (Math.abs(x - targetX) > 0.5f) desiredHeading = x < targetX ? -1f : 1f;
        boolean inFlight = flight.isTransferring(now);
        if (!inFlight) {
            departureAt = strokeEpoch = now;
            departurePoseTime = traveling ? 0L : Math.max(0L, now - perchedSince);
            heading = desiredHeading;
        }
        poseAtLaunch = inFlight ? deployment : 0f;
        flight.launch(x, y + radius * ORBIT_OFFSET, radius, now, 1080L, 700L, 0.36f);
    }

    static boolean isAtlas(String name, Bitmap atlas) {
        if (atlas == null || atlas.isRecycled()) return false;
        if (PLATE.equals(name)) return atlas.getWidth() == 768 && atlas.getHeight() == 512;
        return POSES.equals(name) && atlas.getWidth() == TILE * COLUMNS && atlas.getHeight() == TILE * ROWS;
    }

    void draw(Canvas canvas, Bitmap atlas, Bitmap poses, float cx, float cy, float radius, long now, boolean still) {
        if (radius <= 0f) return;
        if (still) {
            if (isAtlas(PLATE, atlas)) {
                int save = canvas.save();
                canvas.translate(cx, cy);
                canvas.scale(radius * PERCH_SIZE, radius * PERCH_SIZE);
                drawBody(canvas, atlas, REST, 255);
                canvas.restoreToCount(save);
            }
            return;
        }
        if (!positioned) {
            positioned = true;
            perchedSince = lastFrame = now;
            size = radius * PERCH_SIZE;
        }
        targetX = cx;
        flight.advance(cx, cy + radius * ORBIT_OFFSET, radius, now, canvas.getWidth(), 0f);
        float progress = flight.progress();
        long dt = Math.max(0L, now - lastFrame);
        lastFrame = now;
        if (progress < 1f) {
            updateFlightPose(progress, dt, now);
        } else {
            if (traveling) perchedSince = now;
            traveling = false;
            deployment = flare = crouch = 0f;
            size += (radius * PERCH_SIZE - size) * (1f - (float) Math.exp(-dt / 100f));
        }
        if (!isAtlas(PLATE, atlas)) return;

        float x = flight.x(), y = flight.y();
        if (traveling) {
            // Actual rotated wing bounds, with a smooth correction that vanishes at the perch.
            float edgeBlend = ease(0f, 0.33f, deployment);
            float left = 2f - size * Math.min(leftWing.outerEdge(), rightWing.x);
            float right = canvas.getWidth() - 2f - size * Math.max(rightWing.outerEdge(), leftWing.x);
            x += edgeBlend * (keepWithin(x, left, right, size * 0.09f) - x);
            if (Float.isFinite(flightCeiling)) {
                float top = Math.min(BODY_TOP, Math.min(leftWing.top(), rightWing.top()));
                float clearY = easeBelow(y, flightCeiling - top * size, size * 0.045f);
                // Respect a perch even if a very compact layout offers no overhead clearance.
                float contact = ease(0f, 0.09f, progress) * (1f - ease(0.91f, 1f, progress));
                y += contact * (clearY - y);
            }
        }
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(size, size);
        if (traveling) {
            drawTravel(canvas, atlas, poses, now);
        } else {
            drawIdle(canvas, atlas, poses, now - perchedSince, 1f);
        }
        canvas.restoreToCount(save);
    }

    private void updateFlightPose(float progress, long dt, long now) {
        traveling = true;
        heading += (desiredHeading - heading) * (1f - (float) Math.exp(-dt / 145f));
        float opening = ease(0.06f, 0.33f, progress);
        deployment = (poseAtLaunch + (1f - poseAtLaunch) * opening) * (1f - ease(0.69f, 1f, progress));
        float braking = ease(0.62f, 0.87f, progress);
        flare += (braking - flare) * (1f - (float) Math.exp(-dt / 95f));
        crouch = 0.041f * Math.max(gesture(progress, 0f, 0.17f, 0.065f),
                gesture(progress, 0.83f, 1f, 0.055f));

        double beat = ((now - strokeEpoch) % 555L) * (2.0 * Math.PI / 555.0);
        float stroke = (float) Math.sin(beat);
        float angle = -5f + stroke * (32f - flare * 11f) - flare * 18f;
        leftWing.pose(deployment, heading, angle);
        rightWing.pose(deployment, heading, angle);
    }

    private void drawTravel(Canvas canvas, Bitmap atlas, Bitmap poses, long now) {
        drawWing(canvas, atlas, leftWing, Math.round(242.5f + 12.5f * heading));
        drawWing(canvas, atlas, rightWing, Math.round(242.5f - 12.5f * heading));

        int save = canvas.save();
        canvas.scale(1f, 1f - crouch);
        float prep = ease(0f, 110f, now - departureAt);
        if (prep < 1f) {
            drawIdle(canvas, atlas, poses, departurePoseTime, 1f - prep);
        } else if (poses != null) {
            // A turn passes through the same single frontal silhouette before mirroring.
            float side = ease(0.02f, 0.97f, Math.abs(heading));
            int frame = Math.round(FLIGHT_STEPS * deployment * side);
            if (frame == 0) drawBody(canvas, atlas, REST, 255);
            else drawPose(canvas, poses, frame, heading < 0f);
        } else {
            // Older theme packs can still animate their original owl and both wings.
            canvas.rotate(heading * deployment * 12f, 0f, -0.37f);
            drawBody(canvas, atlas, REST, 255);
        }
        canvas.restoreToCount(save);
    }

    private void drawIdle(Canvas canvas, Bitmap atlas, Bitmap poses, long elapsed, float gestureWeight) {
        float seconds = (elapsed % 13_600L) / 1000f;
        float breath = gestureWeight * 0.007f * (float) Math.sin(elapsed % 3400L * (2.0 * Math.PI / 3400.0));
        float look = gesture(seconds, 1.45f, 3.43f, 0.44f) * gestureWeight;
        float preen = gesture(seconds, 4.4f, 7.1f, 0.55f) * gestureWeight;
        float lookBack = gesture(seconds, 8.5f, 10.9f, 0.46f) * gestureWeight;
        float blink = gestureWeight * Math.max(gesture(seconds, 0.63f, 0.81f, 0.06f),
                gesture(seconds, 11.86f, 12.05f, 0.06f));
        int save = canvas.save();
        // Subtle breathing around the foot anchor, with no whole-body fade.
        canvas.scale(1f, 1f + breath);
        int poseFrame = preen > 0f ? Math.round(PREEN_STEPS * preen)
                : Math.round(LOOK_STEPS * Math.max(look, lookBack));
        if (poseFrame > 0 && poses != null) {
            int base = preen > 0f ? PREEN_ROW : LOOK_ROW;
            drawPose(canvas, poses, base + poseFrame, lookBack > 0f);
        } else {
            drawBody(canvas, atlas, REST, 255);
            if (blink > 0f) {
                canvas.clipRect(-0.15f, 42f / 256f - FOOT, 0.17f, 78f / 256f - FOOT);
                drawBody(canvas, atlas, BLINK, Math.round(255f * blink));
            }
        }
        canvas.restoreToCount(save);
    }

    private void drawPose(Canvas canvas, Bitmap poses, int frame, boolean flip) {
        int left = frame % COLUMNS * TILE;
        int top = frame / COLUMNS * TILE;
        source.set(left, top, left + TILE, top + TILE);
        int save = canvas.save();
        if (flip) canvas.scale(-1f, 1f);
        drawBody(canvas, poses, source, 255);
        canvas.restoreToCount(save);
    }

    private void drawBody(Canvas canvas, Bitmap bitmap, Rect rect, int alpha) {
        dest.set(-0.5f, -FOOT, 0.5f, 1f - FOOT);
        paint.setAlpha(alpha);
        canvas.drawBitmap(bitmap, rect, dest, paint);
    }

    private void drawWing(Canvas canvas, Bitmap atlas, Wing wing, int alpha) {
        if (wing.width <= 0.001f) return;
        int save = canvas.save();
        canvas.translate(wing.x, wing.y);
        canvas.scale(wing.side, 1f);
        canvas.rotate(wing.angle);
        dest.set(-0.13f * wing.width, wing.upper, 0.87f * wing.width, wing.lower);
        paint.setAlpha(alpha);
        canvas.drawBitmap(atlas, WING, dest, paint);
        canvas.restoreToCount(save);
    }

    private static final class Wing {
        final float side;
        float x, y, angle, width, upper, lower;

        Wing(float side) {
            this.side = side;
        }

        void pose(float open, float turn, float stroke) {
            float depth = side * turn;
            x = side * (0.16f - 0.025f * open) - 0.09f * turn;
            y = -0.46f - 0.018f * depth;
            width = open * (0.78f - 0.12f * depth);
            upper = -0.12f * open;
            lower = 0.27f * open;
            angle = -64f * (1f - open) + (stroke + 8f * depth) * open;
        }

        float top() {
            if (width <= 0.001f) return 0f;
            double a = Math.toRadians(angle);
            float sin = (float) Math.sin(a);
            float cos = (float) Math.cos(a);
            return y + Math.min(-0.13f * width * sin, 0.87f * width * sin) + Math.min(upper * cos, lower * cos);
        }

        float outerEdge() {
            double radians = Math.toRadians(angle);
            float sin = (float) Math.sin(radians);
            float cos = (float) Math.cos(radians);
            return x + side * (0.87f * width * cos + Math.max(-upper * sin, -lower * sin));
        }
    }

    static float keepWithin(float value, float left, float right, float knee) {
        if (left >= right) return (left + right) * 0.5f;
        return -easeBelow(-easeBelow(value, left, knee), -right, knee);
    }

    static float easeBelow(float value, float bound, float knee) {
        float delta = value - bound;
        if (delta >= knee) return value;
        if (delta <= -knee) return bound;
        float ramp = delta + knee;
        return bound + ramp * ramp / (4f * knee);
    }

    private static float gesture(float t, float start, float end, float easeTime) {
        return ease(start, start + easeTime, t) * (1f - ease(end - easeTime, end, t));
    }

    private static float ease(float from, float to, float t) {
        float u = Math.max(0f, Math.min(1f, (t - from) / (to - from)));
        return u * u * (3f - 2f * u);
    }
}
