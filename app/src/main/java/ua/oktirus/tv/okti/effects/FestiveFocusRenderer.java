package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** Dock-sized Christmas props, drawn in normalized coordinates without frame allocations. */
final class FestiveFocusRenderer {
    static final String TRAIN = "midnight_express";
    static final String GLOBE = "midnight_snow_globe";
    static final String POPPER = "midnight_party_popper";
    private static final float GOLDEN_ANGLE = 2.3999632f;
    private static final int GOLD = 0xffffc875;
    private static final int[] CONFETTI = {0xffff5576, 0xff73e4b4, 0xff7cdbff, GOLD, 0xffffe8ba};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF outline = new RectF();
    private final RadialGradient amber = glow(0xffffb651);
    private final RadialGradient icy = glow(0xff7fcbff);

    private boolean positioned;
    private long startTime, landingTime;
    private float startX, startY, startSize, targetX, targetY, targetSize, lift;
    private float x, y, size, travel, direction = 1f;

    static boolean supports(String id) {
        return TRAIN.equals(id) || GLOBE.equals(id) || POPPER.equals(id);
    }

    private static RadialGradient glow(int color) {
        int rgb = color & 0x00ffffff;
        return new RadialGradient(0f, 0f, 1f,
                new int[]{0xcc000000 | rgb, 0x44000000 | rgb, rgb},
                new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
    }

    void reset() {
        positioned = false;
        landingTime = 0L;
        direction = 1f;
        travel = 0f;
    }

    void hopTo(String id, float cx, float cy, float radius, long now) {
        if (!positioned) return;
        sample(now);
        startX = x;
        startY = y;
        startSize = size;
        anchor(id, cx, cy, radius);
        direction = targetX < startX ? -1f : 1f;
        travel = (float) Math.hypot(targetX - startX, targetY - startY);
        lift = radius * (TRAIN.equals(id) ? 0.17f : GLOBE.equals(id) ? 0.36f : 0.53f);
        startTime = now;
        landingTime = now + 265L + Math.min(160L, Math.round(travel / radius * 29f));
    }

    private void anchor(String id, float cx, float cy, float radius) {
        targetX = cx + radius * (TRAIN.equals(id) ? 0.40f : 0.76f);
        targetY = cy - radius * 0.96f;
        targetSize = radius * (TRAIN.equals(id) ? 0.47f : 0.36f);
    }

    boolean isIdle(String id, long now) {
        return landingTime == 0L || now >= landingTime + settleDuration(id);
    }

    private static long settleDuration(String id) {
        return GLOBE.equals(id) ? 1200L : POPPER.equals(id) ? 540L : 280L;
    }

    private float sample(long now) {
        float progress = now >= landingTime ? 1f : Math.max(0f,
                (now - startTime) / (float) (landingTime - startTime));
        float t = progress * progress * (3f - 2f * progress);
        x = startX + (targetX - startX) * t;
        y = startY + (targetY - startY) * t - lift * 4f * t * (1f - t);
        size = startSize + (targetSize - startSize) * t;
        return t;
    }

    void draw(Canvas canvas, String id, float cx, float cy, float radius, long now, boolean motion) {
        anchor(id, cx, cy, radius);
        if (!motion) {
            drawProp(canvas, id, targetX, targetY, targetSize, 1f, 1f, 0f, 0f);
            return;
        }
        positioned = true;
        float t = sample(now);
        float activity = landingTime == 0L || now < landingTime ? 0f
                : Math.max(0f, 1f - (now - landingTime) / (float) settleDuration(id));
        drawProp(canvas, id, x, y, size, direction, t, travel / Math.max(1f, size), activity);
    }

    void drawUnderlay(Canvas canvas, String id, float cx, float cy, float radius) {
        boolean globe = GLOBE.equals(id);
        drawGlow(canvas, cx + radius * 0.26f, cy - radius * 0.72f,
                radius * 1.42f, radius * 0.90f, globe ? icy : amber, 115);
        float half = radius * 1.15f;
        outline.set(cx - half, cy - half, cx + half, cy + half);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(radius * 0.075f);
        paint.setColor(globe ? 0x458cd4ff : 0x45ffc264);
        canvas.drawRoundRect(outline, radius * 0.24f, radius * 0.24f, paint);
        paint.setStrokeWidth(radius * 0.020f);
        paint.setColor(globe ? 0xe6d4f4ff : 0xdfffda9b);
        canvas.drawRoundRect(outline, radius * 0.24f, radius * 0.24f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    void drawPreview(Canvas canvas, String id, RectF bounds) {
        float radius = Math.min(bounds.width() * 0.21f, bounds.height() * 0.29f);
        float cx = bounds.centerX() - radius * 0.28f;
        float cy = bounds.centerY() + radius * 0.27f;
        drawUnderlay(canvas, id, cx, cy, radius);
        drawProp(canvas, id, cx + radius * 0.68f, cy - radius * 0.91f, radius * 0.67f,
                1f, 1f, 0f, POPPER.equals(id) ? 0.64f : GLOBE.equals(id) ? 0.28f : 0f);
    }

    private void drawProp(Canvas canvas, String id, float cx, float cy, float s,
                          float facing, float progress, float distance, float activity) {
        if (s <= 0f) return;
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(s, s);
        if (TRAIN.equals(id)) {
            canvas.scale(facing, 1f);
            drawTrain(canvas, progress, distance, activity);
        } else if (GLOBE.equals(id)) {
            drawGlobe(canvas, facing, progress, activity);
        } else {
            drawPopper(canvas, facing, progress, activity);
        }
        canvas.restoreToCount(save);
    }

    private void drawTrain(Canvas canvas, float progress, float distance, float arrival) {
        float steam = (progress < 1f) ? 0.68f : arrival * 0.62f;
        for (int i = 0; i < 3; i++) {
            float offset = (progress * 3.3f + i / 3f) % 1f;
            paint.setColor(0xffd3edff);
            paint.setAlpha(Math.round(140 * steam * (1f - offset)));
            canvas.drawCircle(0.52f - 1.52f * offset, -0.65f - offset * 0.36f,
                    0.105f + 0.22f * offset, paint);
        }
        drawGlow(canvas, 0.92f, -0.12f, 0.83f, 0.49f, amber, 156);
        round(canvas, -1.07f, 0.24f, 1.05f, 0.40f, 0.07f, 0xff261c26);
        round(canvas, -0.96f, -0.48f, -0.25f, 0.30f, 0.08f, 0xff155952);
        round(canvas, -1.06f, -0.58f, -0.18f, -0.43f, 0.052f, 0xffb72e44);
        round(canvas, -0.80f, -0.35f, -0.43f, 0.03f, 0.04f, GOLD);
        round(canvas, -0.74f, -0.29f, -0.49f, -0.03f, 0.025f,
                progress < 1f ? 0xffe7a24b : 0xfffff1b2);
        round(canvas, -0.30f, -0.30f, 0.97f, 0.26f, 0.18f, 0xffb8273f);
        round(canvas, -0.22f, -0.26f, 0.82f, -0.13f, 0.06f, 0xffe45458);
        round(canvas, 0.40f, -0.55f, 0.62f, -0.23f, 0.055f, 0xffc4863f);
        round(canvas, 0.34f, -0.64f, 0.69f, -0.54f, 0.046f, GOLD);
        circle(canvas, 0.92f, -0.10f, 0.11f, 0xffffead0);
        round(canvas, -0.31f, 0.16f, 0.87f, 0.22f, 0.022f, GOLD);
        for (int i = 0; i < 3; i++) {
            float wheelX = -0.69f + i * 0.64f;
            circle(canvas, wheelX, 0.46f, 0.217f, 0xff371e25);
            circle(canvas, wheelX, 0.46f, 0.170f, 0xffb45347);
            int save = canvas.save();
            canvas.rotate(progress * distance * 221f, wheelX, 0.46f);
            round(canvas, wheelX - 0.135f, 0.43f, wheelX + 0.135f, 0.49f, 0.024f, GOLD);
            round(canvas, wheelX - 0.029f, 0.33f, wheelX + 0.029f, 0.59f, 0.024f, GOLD);
            canvas.restoreToCount(save);
            circle(canvas, wheelX, 0.46f, 0.056f, 0xffffe5ac);
        }
    }

    private void drawGlobe(Canvas canvas, float facing, float progress, float settling) {
        float stir = progress < 1f ? 0.95f : settling;
        canvas.rotate(facing * 37f * 4f * progress * (1f - progress));
        drawGlow(canvas, 0f, -0.09f, 1.58f, 1.49f, icy, 123);
        circle(canvas, 0f, -0.06f, 0.98f, 0xffabd7ec);
        circle(canvas, 0f, -0.06f, 0.91f, 0xff274c66);
        drawGlow(canvas, -0.15f, -0.31f, 0.79f, 0.69f, icy, 124);
        paint.setColor(0xffc1e1eb);
        canvas.drawOval(-0.78f, 0.30f, 0.78f, 0.78f, paint);
        round(canvas, -0.36f, -0.07f, 0.36f, 0.52f, 0.06f, 0xff8a4f44);
        shape.reset();
        shape.moveTo(-0.49f, -0.01f);
        shape.lineTo(-0.04f, -0.46f);
        shape.lineTo(0.49f, -0.01f);
        shape.lineTo(0.35f, 0.07f);
        shape.lineTo(-0.37f, 0.06f);
        shape.close();
        paint.setColor(0xffe9f6ff);
        canvas.drawPath(shape, paint);
        drawGlow(canvas, 0.03f, 0.26f, 0.38f, 0.40f, amber, 166);
        round(canvas, -0.16f, 0.15f, 0.21f, 0.39f, 0.028f, 0xffffda83);
        round(canvas, 0.01f, 0.15f, 0.054f, 0.39f, 0.010f, 0xffac5d3b);
        for (int i = 0; i < 21; i++) {
            float phase = (1f - stir) * (1.9f + (i % 4) * 0.63f);
            double theta = i * GOLDEN_ANGLE + phase;
            float orbit = 0.25f + (i % 6) * 0.101f;
            float sx = (float) Math.cos(theta) * orbit;
            float sy = (float) Math.sin(theta) * orbit * 0.72f * stir + (1f - stir) * 0.57f;
            circle(canvas, sx, sy, 0.023f + (i % 3) * 0.009f, 0xeafff9ed);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(0.087f);
        paint.setColor(0xc8effdff);
        canvas.drawArc(-0.81f, -0.87f, 0.81f, 0.75f, 194f, 58f, false, paint);
        paint.setStyle(Paint.Style.FILL);
        round(canvas, -0.77f, 0.70f, 0.77f, 1.01f, 0.10f, 0xff78253f);
        round(canvas, -0.72f, 0.73f, 0.72f, 0.79f, 0.022f, GOLD);
    }

    private void drawPopper(Canvas canvas, float facing, float progress, float burst) {
        if (progress < 1f) {
            // A curled golden ribbon unwinds toward the destination.
            shape.reset();
            for (int i = 0; i <= 24; i++) {
                float u = i / 24f;
                float dx = -facing * u * (0.6f + 3.2f * progress);
                float dy = (float) Math.sin(u * 15f + progress * 9f) * u * 0.40f;
                if (i == 0) shape.moveTo(dx, dy);
                else shape.lineTo(dx, dy);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.115f);
            paint.setColor(GOLD);
            canvas.drawPath(shape, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        if (burst > 0f) {
            float t = 1f - burst;
            for (int i = 0; i < 25; i++) {
                double theta = -Math.PI * (0.12 + (i % 11) * 0.076);
                float flight = (0.34f + (i % 5) * 0.29f) * (0.4f + 2.35f * t);
                float px = (float) Math.cos(theta) * flight;
                float py = (float) Math.sin(theta) * flight + t * t * 1.32f;
                int save = canvas.save();
                canvas.rotate(i * 43f + 220f * t, px, py);
                paint.setColor(CONFETTI[i % CONFETTI.length]);
                paint.setAlpha(Math.round(242f * burst));
                canvas.drawRoundRect(px - 0.045f, py - 0.105f, px + 0.045f, py + 0.105f,
                        0.024f, 0.024f, paint);
                canvas.restoreToCount(save);
            }
        }
        drawGlow(canvas, 0.10f, -0.24f, 1.45f, 1.29f, amber, Math.round(94f + 65f * burst));
        canvas.rotate(-24f * facing);
        shape.reset();
        shape.moveTo(-0.50f, -0.49f);
        shape.lineTo(0.52f, -0.49f);
        shape.lineTo(0.16f, 0.75f);
        shape.quadTo(0.01f, 0.89f, -0.17f, 0.75f);
        shape.close();
        paint.setColor(0xffbd3152);
        canvas.drawPath(shape, paint);
        paint.setColor(GOLD);
        canvas.drawOval(-0.52f, -0.67f, 0.54f, -0.35f, paint);
        paint.setColor(0xff67293e);
        canvas.drawOval(-0.39f, -0.61f, 0.41f, -0.42f, paint);
        round(canvas, -0.30f, 0.12f, 0.31f, 0.27f, 0.035f, GOLD);
        round(canvas, -0.21f, 0.44f, 0.22f, 0.52f, 0.027f, 0xffffe7a8);
    }

    private void circle(Canvas canvas, float cx, float cy, float radius, int color) {
        paint.setColor(color);
        canvas.drawCircle(cx, cy, radius, paint);
    }

    private void round(Canvas canvas, float l, float t, float r, float b, float corner, int color) {
        paint.setColor(color);
        canvas.drawRoundRect(l, t, r, b, corner, corner, paint);
    }

    private void drawGlow(Canvas canvas, float cx, float cy, float rx, float ry,
                          RadialGradient shader, int alpha) {
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(rx, ry);
        paint.setColor(0xffffffff);
        paint.setAlpha(alpha);
        paint.setShader(shader);
        canvas.drawCircle(0f, 0f, 1f, paint);
        paint.setShader(null);
        canvas.restoreToCount(save);
    }
}
