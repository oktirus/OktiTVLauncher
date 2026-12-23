package ua.oktirus.tv.okti.effects;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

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
    private static final int FLIGHT_STEPS = 35, LOOK_STEPS = 15;
    private static final int LOOK_ROW = FLIGHT_STEPS + 1, PREEN_ROW = LOOK_ROW + LOOK_STEPS + 1;
    private static final float FOOT = 241f / 256f;
    // Keep the feet anchored and the same scale for preview, rest and flight.
    static final float PERCH_SIZE = 0.76f * 1.44f;
    private static final float ORBIT_OFFSET = 0.32f;
    private static final Rect REST = new Rect(0, 0, 256, 256);
    private static final Rect BLINK = new Rect(512, 256, 768, 512);
    private static final Rect WING = new Rect(272, 331, 496, 438);
    private static final Rect WHOLE_TILE = new Rect(0, 0, TILE, TILE);
    private static final long BEAT_MS = 575L, UPBEAT_MS = 170L;
    // Frontal flight, sampled every 1/12 tile from the crown down: the face keeps its shape,
    // the breast is foreshortened towards the viewer and the feet draw up into the feathers.
    private static final int BANK_COLS = 4, BANK_ROWS = 12;
    private static final float[] BANK_Y = {-0.739f, -0.656f, -0.572f, -0.489f, -0.406f, -0.335f, -0.285f,
            -0.247f, -0.210f, -0.172f, -0.137f, -0.108f, -0.079f};
    private static final float[] BANK_X = {1f, 1f, 1f, 1f, 1.01f, 1.04f, 1.06f, 1.04f, 0.98f, 0.88f, 0.74f, 0.62f, 0.55f};

    // Geometry remains independent of Canvas so reversals can be sampled at exact times.
    static final class Motion {
        private final OrbitFlight path = new OrbitFlight(9000, 0f, 0f);
        private long turnAt, riseAt, liftAt, departureAt;
        private float startHeading, direction, startSteer, steer, initialOpen, initialLift;
        // lean is the signed share of the side-flight pose, roll the signed bank through a turn.
        float heading, open, lift, lean, roll, flare, crouch, y, x, tuck;
        private float initialFlare;
        boolean flying;

        void reset() {
            path.reset();
            flying = false;
            heading = direction = startSteer = steer = 1f;
            open = lift = lean = roll = flare = crouch = tuck = initialOpen = initialLift = initialFlare = 0f;
        }

        void launch(float cx, float cy, float radius, long now) {
            boolean reroute = path.isTransferring(now);
            // launch samples the outgoing curve at key time before changing its endpoint.
            // Use that same sample for both facing and wing span, even after a missed frame.
            long hold = reroute ? Math.max(0L, departureAt + 150L - now) : 150L;
            path.launch(cx, cy + radius * ORBIT_OFFSET, radius, now, 1080L, 700L, 0f, hold, 0.11f);
            if (reroute) samplePose(path.progress(), now);
            initialFlare = reroute ? flare : 0f;
            float nextDirection = cx < path.x() ? -1f : 1f;
            if (!reroute) {
                departureAt = riseAt = liftAt = now;
                initialOpen = initialLift = 0f;
                heading = nextDirection;
            } else if (path.progress() > 0.68f) {
                // A turn during braking reopens from the current span, never from rest.
                riseAt = now - 20L;
                liftAt = now - 150L;
                initialOpen = open;
                initialLift = lift;
            }
            if (!reroute || direction != nextDirection) {
                turnAt = now;
                startHeading = heading;
                direction = nextDirection;
                // A second reversal mid-turn swings the bank over instead of snapping it.
                startSteer = reroute ? steer : nextDirection;
            }
        }

        void advance(float cx, float cy, float radius, long now, int width) {
            path.advance(cx, cy + radius * ORBIT_OFFSET, radius, now, width, 0f);
            float t = path.progress();
            flying = t < 1f;
            x = path.x();
            y = path.y();
            if (!flying) {
                open = lift = lean = roll = tuck = flare = crouch = 0f;
                return;
            }
            samplePose(t, now);
            y -= lift * radius * PERCH_SIZE * 0.28f;
        }

        private void samplePose(float t, long now) {
            heading = startHeading + (direction - startHeading) * ease(0f, 370f, now - turnAt);
            // The wings rise while the feet still push; the body leaves on the first downstroke.
            float settle = 1f - ease(0.68f, 0.97f, t);
            open = settle * (initialOpen + (1f - initialOpen) * ease(20f, 200f, now - riseAt));
            lift = settle * (initialLift + (1f - initialLift) * ease(150f, 430f, now - liftAt));
            float side = ease(0f, 0.95f, Math.abs(heading));
            lean = Math.copySign(open * side * ease(150f, 325f, now - departureAt), heading);
            tuck = open * (1f - side);
            steer = startSteer + (direction - startSteer) * ease(0f, 160f, now - turnAt);
            roll = tuck * steer;
            flare = initialFlare * (1f - ease(0f, 0.18f, t)) + ease(0.56f, 0.82f, t) * open;
            crouch = 0.065f * gesture(now - departureAt, 0f, 235f, 100f)
                    - 0.03f * gesture(now - departureAt, 170f, 350f, 80f)
                    + 0.055f * gesture(t, 0.89f, 1f, 0.045f);
        }
    }

    private final Motion motion = new Motion();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF dest = new RectF();
    private final Paint copy = new Paint();
    private final float[] bankMesh = new float[(BANK_COLS + 1) * (BANK_ROWS + 1) * 2];
    // The far wing sits in the shade of the body; steps are too small to read as a switch.
    private final LightingColorFilter[] shade = {null, new LightingColorFilter(0xfff1f3f6, 0),
            new LightingColorFilter(0xffe3e7ec, 0), new LightingColorFilter(0xffd5dbe3, 0)};
    private final Wing leftWing = new Wing(-1f);
    private final Wing rightWing = new Wing(1f);
    private boolean positioned;
    private long perchedSince, departurePoseTime;
    private int landings;
    // Perched art keeps the side it landed on, so touchdown never mirrors the breast markings.
    private float facing = 1f;
    private Bitmap wingTexture, bankTile;
    private Canvas bankCanvas;

    HogwartsOwl() {
        copy.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC));
    }

    static Bitmap extractWing(Bitmap atlas) {
        Bitmap wing = Bitmap.createBitmap(WING.width(), WING.height(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(wing);
        canvas.drawBitmap(atlas, WING, new Rect(0, 0, WING.width(), WING.height()), null);
        // Feather the straight cut at the root so the wing grows out of the shoulder.
        Paint feather = new Paint();
        feather.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        feather.setShader(new LinearGradient(0f, 0f, WING.width() * 0.13f, 0f, 0, 0xff000000, Shader.TileMode.CLAMP));
        canvas.drawPaint(feather);
        return wing;
    }

    void installWing(Bitmap texture) {
        releaseWing();
        wingTexture = texture;
        bankTile = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888);
        bankCanvas = new Canvas(bankTile);
    }

    void releaseWing() {
        if (wingTexture != null) wingTexture.recycle();
        if (bankTile != null) bankTile.recycle();
        wingTexture = bankTile = null;
        bankCanvas = null;
    }

    void reset() {
        positioned = false;
        landings = 0;
        facing = 1f;
        motion.reset();
    }

    void hopTo(float x, float y, float radius, long now) {
        if (!positioned || radius <= 0f) return;
        if (!motion.path.isTransferring(now)) {
            departurePoseTime = motion.flying ? 0L : Math.max(0L, now - perchedSince);
        }
        motion.launch(x, y, radius, now);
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
            perchedSince = now;
        }
        boolean airborne = motion.flying;
        motion.advance(cx, cy, radius, now, canvas.getWidth());
        if (airborne && !motion.flying) {
            perchedSince = now;
            facing = motion.direction;
            landings++;
        }
        if (!isAtlas(PLATE, atlas)) return;
        float size = radius * PERCH_SIZE;
        float x = motion.x, y = motion.y;
        if (motion.flying) {
            // The first downstroke starts at push-off, after the wings have been raised.
            double beat = Math.floorMod(now - motion.departureAt - UPBEAT_MS, BEAT_MS) * (2.0 * Math.PI / BEAT_MS);
            // Each downstroke carries the body up a little and it sinks on the recovery.
            y -= size * 0.03f * motion.lift * Wing.stroke(beat - 0.6);
            leftWing.pose(motion, beat);
            rightWing.pose(motion, beat);
            float left = 2f - size * leftWing.minX;
            float right = canvas.getWidth() - 2f - size * rightWing.maxX;
            x += ease(0f, 0.32f, motion.open) * (keepWithin(x, left, right, size * 0.09f) - x);
        }
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(size, size);
        if (motion.lift < 0.25f) {
            paint.setColor(0xff181119);
            paint.setAlpha(Math.round(81f * (1f - 4f * motion.lift)));
            canvas.drawOval(-0.16f, -0.018f, 0.16f, 0.024f, paint);
            if (!motion.flying) {
                paint.setAlpha(85);
                canvas.drawOval(-0.125f, -0.013f, -0.006f, 0.012f, paint);
                canvas.drawOval(0.006f, -0.013f, 0.125f, 0.012f, paint);
            }
            paint.setColor(0xffffffff);
        }
        if (motion.flying) {
            drawTravel(canvas, atlas, poses, now);
        } else {
            long rested = now - perchedSince;
            canvas.scale(facing, 1f);
            drawIdle(canvas, atlas, poses, rested, 1f);
            // Dissolve the softer flight tile into the full resolution perch.
            if (landings > 0 && rested < 140L && poses != null) {
                drawTile(canvas, poses, 0, false, Math.round(255f * (1f - rested / 140f)));
            }
        }
        paint.setAlpha(255);
        canvas.restoreToCount(save);
    }

    private void drawTravel(Canvas canvas, Bitmap atlas, Bitmap poses, long now) {
        Wing near = motion.heading >= 0f ? leftWing : rightWing;
        Wing far = near == leftWing ? rightWing : leftWing;
        float side = Math.abs(motion.lean);
        drawWing(canvas, far, 1f, shade[Math.round((shade.length - 1) * side)]);
        // Both wings belong behind a frontal bird. The near one moves over the flank as it turns side on.
        float over = ease(0.15f, 0.6f, side);
        if (over < 1f) drawWing(canvas, near, 1f, null);
        int save = canvas.save();
        long sinceDeparture = now - motion.departureAt;
        canvas.scale(1f, 1f - motion.crouch);
        int frame = Math.round(FLIGHT_STEPS * side);
        if (sinceDeparture < 182L) {
            // Finish the idle gesture first, then change sides while the wings sweep up. The face is
            // painted off centre, so lean both sides from the feet until their eyes coincide.
            float swap = poses == null ? 0f : ease(125f, 182f, sinceDeparture);
            float lean = 0.032f * (Math.copySign(1f, motion.heading) - facing);
            int perch = canvas.save();
            canvas.skew(-lean * swap, 0f);
            canvas.scale(facing, 1f);
            drawIdle(canvas, atlas, poses, departurePoseTime, 1f - ease(0f, 125f, sinceDeparture));
            canvas.restoreToCount(perch);
            if (swap > 0f) {
                canvas.skew(lean * (1f - swap), 0f);
                drawTile(canvas, poses, frame, motion.heading < 0f, Math.round(255f * swap));
            }
        } else if (poses != null) {
            canvas.rotate(8f * motion.roll, 0f, -0.37f);
            if (motion.tuck > 0f && bankTile != null) drawBank(canvas, poses, frame);
            else drawPose(canvas, poses, frame, motion.heading < 0f);
        } else {
            canvas.rotate(motion.heading * motion.open * 12f, 0f, -0.37f);
            drawBody(canvas, atlas, REST, 255);
        }
        canvas.restoreToCount(save);
        if (over > 0f) drawWing(canvas, near, over, null);
    }

    // Bend the whole pose through one mesh. Separate strips leave hairline seams across the breast.
    private void drawBank(Canvas canvas, Bitmap poses, int frame) {
        int left = frame % COLUMNS * TILE;
        int top = frame / COLUMNS * TILE;
        source.set(left, top, left + TILE, top + TILE);
        bankCanvas.drawBitmap(poses, source, WHOLE_TILE, copy);
        float amount = motion.tuck;
        float flip = motion.heading < 0f ? -1f : 1f;
        int index = 0;
        for (int row = 0; row <= BANK_ROWS; row++) {
            float flat = row / (float) BANK_ROWS - FOOT;
            float y = flat + (BANK_Y[row] - flat) * amount;
            float width = flip * (1f + (BANK_X[row] - 1f) * amount);
            for (int col = 0; col <= BANK_COLS; col++) {
                bankMesh[index++] = (col / (float) BANK_COLS - 0.5f) * width;
                bankMesh[index++] = y;
            }
        }
        paint.setAlpha(255);
        canvas.drawBitmapMesh(bankTile, BANK_COLS, BANK_ROWS, bankMesh, 0, null, 0, paint);
    }

    private void drawIdle(Canvas canvas, Bitmap atlas, Bitmap poses, long elapsed, float gestureWeight) {
        long slot = elapsed / 7600L;
        int seed = (int) (perchedSince ^ (slot * 0x9e3779b9L));
        seed = (seed ^ (seed >>> 16)) * 0x45d9f3b;
        seed ^= seed >>> 16;
        // Shuffle each group of gestures. Replaying the departure time gives the same pose.
        int action = (int) ((slot + landings + ((perchedSince + slot / 3 * 7) % 5)) % 3);
        float seconds = (elapsed % 7600L) * 0.001f;
        float t = seconds - 1.25f - (seed & 255) * 0.003f;
        float side = (seed & 256) == 0 ? 1f : -1f;
        float breath = gestureWeight * 0.011f * (float) Math.sin(elapsed % 3700L * (2.0 * Math.PI / 3700.0));
        float look = action == 1 ? 0f : gesture(t, 0f, 2.5f + ((seed >>> 9) & 7) * 0.12f, 0.57f);
        float tilt = action == 2 ? gesture(t, 0.22f, 2.1f, 0.48f) : 0f;
        look *= gestureWeight * (1f - 0.17f * gesture(t, 1.05f, 1.81f, 0.33f) - 0.59f * tilt);
        float groom = action == 1 ? gestureWeight * gesture(t, 0.16f, 3.68f, 0.56f) : 0f;
        int preen = (poses != null && action == 1) ? preenFrame(t, seed, gestureWeight) : 0;
        float comb = gesture(t, 0.72f, 1.56f, 0.28f) + 0.80f * gesture(t, 2.04f, 2.86f, 0.26f);
        float shake = action == 1 ? gestureWeight * gesture(t, 3.68f, 4.33f, 0.22f)
                * (float) Math.sin(21f * (t - 3.68f)) : 0f;
        float blinkTime = 0.39f + ((seed >>> 13) & 63) * 0.006f;
        float blink = Math.max(lid(seconds - blinkTime), lid(seconds - 6.85f));
        if ((seed & 0x80000) == 0) blink = Math.max(blink, lid(seconds - blinkTime - 0.29f));
        int save = canvas.save();
        canvas.scale(1f, 1f + breath - 0.018f * groom);
        canvas.skew(0.034f * groom - 0.008f * shake - side * 0.021f * look, 0f);
        if (preen > 0) {
            // Draw genuine opaque preen keyframes without alpha-crossfading between poses.
            float activePull = (preen >= 12 && preen <= 17) ? gestureWeight * 0.35f * comb : 0f;
            drawArticulated(canvas, poses, PREEN_ROW, preen, 0f, activePull, false);
        } else if (poses != null && look > 0f) {
            // Keep the full-resolution chest and talons. Overlap at the neck to avoid seams.
            int body = canvas.save();
            canvas.clipRect(-0.5f, 49f / TILE - FOOT, 0.5f, 1f - FOOT);
            drawBody(canvas, atlas, REST, 255);
            canvas.restoreToCount(body);
            canvas.clipRect(-0.5f, -FOOT, 0.5f, 53f / TILE - FOOT);
            int head = canvas.save();
            if (side < 0f) canvas.scale(-1f, 1f, 2f / TILE, 0f);
            drawArticulated(canvas, poses, LOOK_ROW, look * LOOK_STEPS, tilt * gestureWeight, 0f, true);
            canvas.restoreToCount(head);
            if (look < 0.1f) drawBody(canvas, atlas, REST, Math.round(255f * (1f - ease(0f, 0.1f, look))));
        } else {
            drawBody(canvas, atlas, REST, 255);
            if (blink > 0f) {
                // Sweep the eyelids across opaque irises instead of fading the eyes.
                canvas.clipRect(-0.13f, 42f / 256f - FOOT, 0.17f, (42f + 30f * blink * gestureWeight) / 256f - FOOT);
                drawBody(canvas, atlas, BLINK, 255);
            }
        }
        paint.setAlpha(255);
        canvas.restoreToCount(save);
    }

    /** Maps grooming time onto all 20 real preen keyframes (~19-21 FPS entry/exit, zero alpha-blend). */
    private static final int[] PREEN_SEQ = {
            1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 13, 14, 15,         // 0..13 smooth entry (~0.048 s/frame)
            16, 17, 14, 15, 16,                                     // 14..18 first combing stroke
            17, 13, 11, 18, 19, 19, 19, 18, 11,                     // 19..27 head-lifted groom check
            12, 13, 14, 15, 16, 17, 13, 10,                         // 28..35 second combing stroke
            9, 8, 7, 6, 5, 4, 3, 2, 1                               // 36..44 smooth return to REST
    };
    private static final float[] PREEN_DT = {
            0.048f, 0.048f, 0.048f, 0.048f, 0.048f, 0.048f, 0.048f, 0.048f, 0.048f, 0.052f, 0.056f, 0.058f, 0.062f, 0.095f,
            0.145f, 0.095f, 0.095f, 0.095f, 0.145f,
            0.075f, 0.070f, 0.075f, 0.080f, 0.120f, 0.120f, 0.100f, 0.075f, 0.075f,
            0.062f, 0.065f, 0.068f, 0.095f, 0.140f, 0.085f, 0.070f, 0.065f,
            0.052f, 0.050f, 0.050f, 0.050f, 0.050f, 0.050f, 0.050f, 0.050f, 0.050f
    };

    static int preenFrame(float t, int seed, float gestureWeight) {
        float u = t - 0.16f;
        if (u < 0f || gestureWeight <= 0.05f) return 0;
        float cursor = 0f;
        int frame = 0;
        boolean altTrim = (seed & 4096) != 0;
        for (int i = 0; i < PREEN_SEQ.length; i++) {
            // Slight timing variation between grooming cycles without breaking frame order.
            float step = PREEN_DT[i] * (altTrim && i >= 28 && i <= 35 ? 0.85f : 1f);
            if (u < cursor + step) {
                frame = PREEN_SEQ[i];
                break;
            }
            cursor += step;
        }
        if (frame == 0) return 0;
        if (gestureWeight < 0.999f) {
            int retract = frame <= 10 ? frame : 10;
            return Math.round(retract * gestureWeight);
        }
        return frame;
    }

    private static float lid(float t) {
        return ease(0f, 0.073f, t) * (1f - ease(0.103f, 0.218f, t));
    }

    // Reuse the flight mesh while perched. The bill pulls down, the shoulder fans out,
    // and the last rows stay fixed on the icon.
    private void drawArticulated(Canvas canvas, Bitmap poses, int first, float pose, float tilt, float pull, boolean blend) {
        if (bankTile == null || (pull <= 0f && tilt <= 0f)) {
            if (blend) drawBetween(canvas, poses, first, pose);
            else drawPose(canvas, poses, first + Math.round(pose), false);
            return;
        }
        bankTile.eraseColor(0);
        int save = bankCanvas.save();
        bankCanvas.scale(TILE, TILE);
        bankCanvas.translate(0.5f, FOOT);
        if (blend) drawBetween(bankCanvas, poses, first, pose);
        else drawPose(bankCanvas, poses, first + Math.round(pose), false);
        bankCanvas.restoreToCount(save);
        int index = 0;
        for (int row = 0; row <= BANK_ROWS; row++) {
            float v = row / (float) BANK_ROWS;
            float head = 1f - ease(0.32f, 0.51f, v);
            // Stop rotation above the collar so the head never overhangs the neck.
            float angle = tilt * 0.12f * (1f - ease(0.20f, 0.333f, v));
            float feather = gesture(v, 0.31f, 0.86f, 0.22f);
            for (int col = 0; col <= BANK_COLS; col++) {
                float x = col / (float) BANK_COLS - 0.5f;
                float wing = feather * ease(0f, 0.25f, x);
                bankMesh[index++] = x - angle * (v - 0.26f) + pull * (0.038f * wing - 0.016f * head);
                bankMesh[index++] = v - FOOT + angle * x + pull * (0.045f * head + 0.022f * wing);
            }
        }
        canvas.drawBitmapMesh(bankTile, BANK_COLS, BANK_ROWS, bankMesh, 0, null, 0, paint);
    }

    private void drawBetween(Canvas canvas, Bitmap poses, int first, float phase) {
        int lower = (int) phase;
        int alpha = Math.round(255f * (phase - lower));
        drawTile(canvas, poses, first + lower, false, 255);
        if (alpha > 0) drawTile(canvas, poses, first + lower + 1, false, alpha);
        paint.setAlpha(255);
    }

    private void drawPose(Canvas canvas, Bitmap poses, int frame, boolean flip) {
        drawTile(canvas, poses, frame, flip, 255);
    }

    private void drawTile(Canvas canvas, Bitmap poses, int frame, boolean flip, int alpha) {
        int left = frame % COLUMNS * TILE;
        int top = frame / COLUMNS * TILE;
        source.set(left, top, left + TILE, top + TILE);
        int save = canvas.save();
        if (flip) canvas.scale(-1f, 1f);
        drawBody(canvas, poses, source, alpha);
        canvas.restoreToCount(save);
    }

    private void drawBody(Canvas canvas, Bitmap bitmap, Rect rect, int alpha) {
        dest.set(-0.5f, -FOOT, 0.5f, 1f - FOOT);
        paint.setAlpha(alpha);
        canvas.drawBitmap(bitmap, rect, dest, paint);
    }

    private void drawWing(Canvas canvas, Wing wing, float alpha, LightingColorFilter tint) {
        if (wingTexture == null || motion.open <= 0.001f) return;
        paint.setAlpha(Math.round(255f * alpha * ease(0f, 0.3f, motion.open)));
        paint.setColorFilter(tint);
        canvas.drawBitmapMesh(wingTexture, Wing.COLS, Wing.ROWS, wing.mesh, 0, null, 0, paint);
        paint.setColorFilter(null);
    }

    static final class Wing {
        static final int COLS = 10, ROWS = 3;
        final float side;
        final float[] mesh = new float[(COLS + 1) * (ROWS + 1) * 2];
        float minX, maxX;

        Wing(float side) {
            this.side = side;
        }

        /** Wing travel from -1 raised to 1 lowered. The power stroke is quicker than the recovery. */
        static float stroke(double beat) {
            double phase = beat / (2.0 * Math.PI);
            phase -= Math.floor(phase);
            double turn = phase < 0.42 ? phase / 0.84 : 0.5 + (phase - 0.42) / 1.16;
            return (float) -Math.cos(2.0 * Math.PI * turn);
        }

        void pose(Motion m, double beat) {
            float depth = side * m.lean;
            float open = m.open;
            float wrist = stroke(beat);
            float tip = stroke(beat - 0.6);
            float recovery = Math.max(0f, tip - wrist) * open;
            // Side on, the far wing is foreshortened behind the head and shows mostly when raised.
            float reach = 0.74f + (depth < 0f ? -0.17f * depth : (-0.33f - 0.08f * wrist) * depth);
            float spread = reach * (0.45f + 0.55f * open) * (1f - 0.3f * recovery);
            float chordSize = 0.17f + 0.21f * open;
            float shoulderX = side * (0.14f + (depth < 0f ? 0.085f : -0.10f) * depth);
            float shoulderY = -0.48f - 0.026f * depth + 0.10f * m.tuck;
            // Elbow leads the flexible outer primaries, and most of the stroke drives downwards.
            float beating = easeBelow(5f + 29f * wrist - 14f * m.flare, -25f, 6f);
            float angle = 74f * (1f - open) + open * (beating + 10f * side * m.roll);
            double a = Math.toRadians(angle);
            float sin = (float) Math.sin(a);
            float cos = (float) Math.cos(a);
            minX = maxX = shoulderX;
            int index = 0;
            for (int row = 0; row <= ROWS; row++) {
                float v = row / (float) ROWS;
                for (int col = 0; col <= COLS; col++) {
                    float u = col / (float) COLS;
                    float along = (u - 0.09f) * spread;
                    float chord = (v - 0.34f) * chordSize;
                    float bend = (tip - wrist) * 0.2f * u * u * open;
                    float x = shoulderX + side * (along * cos - chord * sin);
                    float y = shoulderY + along * sin + chord * cos + bend;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    mesh[index++] = x;
                    mesh[index++] = y;
                }
            }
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
