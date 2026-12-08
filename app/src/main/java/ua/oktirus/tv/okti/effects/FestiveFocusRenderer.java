package ua.oktirus.tv.okti.effects;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.io.IOException;
import java.io.InputStream;

import ua.oktirus.tv.okti.theme.ActiveTheme;

/** Dock-sized Christmas props, drawn in normalized coordinates without frame allocations. */
final class FestiveFocusRenderer {
    static final String SLEIGH = "midnight_express";
    static final String PAVUK = "christmas_pavuk";
    private static final int GOLD = 0xffffc875;
    private static final float SLEIGH_HEIGHT = 1.31f;
    private static final float SLEIGH_SCALE = 0.68f;
    private final SleighFlight sleigh = new SleighFlight(SLEIGH_HEIGHT);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF sleighBounds = new RectF(-1.33f, -1.247f, 1.33f, 1.247f);
    private final Paint sleighPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap sleighTexture;
    private boolean sleighTextureChecked;
    private final RadialGradient amber = glow(0xffffb651);
    private final RadialGradient icy = glow(0xff7fcbff);
    private final LinearGradient lacquer = new LinearGradient(0f, -0.14f, 0f, 0.62f,
            new int[]{0xffff7760, 0xffb92940, 0xff591c33}, null, Shader.TileMode.CLAMP);

    private boolean positioned;
    private long startTime, landingTime;
    private float startX, startY, startSize, targetX, targetY, targetSize, lift;
    private float x, y, size, travel, direction = 1f;

    static boolean supports(String id) {
        return SLEIGH.equals(id) || PAVUK.equals(id);
    }

    void preloadSleigh() {
        if (sleighTextureChecked) return;
        sleighTextureChecked = true;
        ActiveTheme theme = ActiveTheme.currentOrNull();
        if (theme == null || !theme.assets().exists("effects/christmas-mykolai.webp")) return;
        try (InputStream stream = theme.assets().openStream("effects/christmas-mykolai.webp")) {
            sleighTexture = BitmapFactory.decodeStream(stream);
        } catch (IOException ignored) {
            // The drawing remains available for older or incomplete packs.
        }
    }

    void clearTexture() {
        sleighTextureChecked = false;
        sleighTexture = null;
    }

    private static RadialGradient glow(int color) {
        int rgb = color & 0x00ffffff;
        return new RadialGradient(0f, 0f, 1f,
                new int[]{0xcc000000 | rgb, 0x44000000 | rgb, rgb},
                new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
    }

    void reset() {
        sleigh.reset();
        positioned = false;
        landingTime = 0L;
        direction = 1f;
        travel = 0f;
    }

    void hopTo(String id, float cx, float cy, float radius, long now) {
        if (SLEIGH.equals(id)) {
            sleigh.launch(cx, cy, radius, now);
            return;
        }
        if (!positioned || radius <= 0f) return;
        sample(now);
        startX = x;
        startY = y;
        startSize = size;
        anchor(cx, cy, radius);
        direction = targetX < startX ? -1f : 1f;
        travel = (float) Math.hypot(targetX - startX, targetY - startY);
        lift = radius * 0.53f;
        startTime = now;
        landingTime = now + 265L + Math.min(160L, Math.round(travel / radius * 29f));
    }

    private void anchor(float cx, float cy, float radius) {
        targetX = cx + radius * 0.76f;
        targetY = cy - radius * 0.96f;
        targetSize = radius * 0.36f;
    }

    boolean isIdle(String id, long now) {
        if (SLEIGH.equals(id)) return !sleigh.isFlying(now) && sleigh.sinceLanding(now) >= 320L;
        return landingTime == 0L || now >= landingTime + 780L;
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
        if (SLEIGH.equals(id)) {
            drawFlyingSleigh(canvas, cx, cy, radius, now, motion);
            return;
        }
        anchor(cx, cy, radius);
        if (!motion) {
            drawPavukAt(canvas, targetX, targetY, targetSize, 1f, 1f, 0f);
            return;
        }
        positioned = true;
        float t = sample(now);
        float activity = landingTime == 0L || now < landingTime ? 0f
                : Math.max(0f, 1f - (now - landingTime) / 780f);
        drawPavukAt(canvas, x, y, size, direction, t, activity);
    }

    void drawUnderlay(Canvas canvas, String id, float cx, float cy, float radius) {
        drawGlow(canvas, cx + radius * 0.26f, cy - radius * 0.72f,
                radius * 1.42f, radius * 0.9f, amber, 115);
        drawGlow(canvas, cx, cy + radius * 0.84f, radius * 1.28f, radius * 0.36f, amber, 80);
    }

    void drawPreview(Canvas canvas, String id, RectF bounds) {
        float r = Math.min(bounds.width() * 0.21f, bounds.height() * 0.29f);
        float cx = bounds.centerX(), cy = bounds.centerY() + r * 0.45f;
        drawUnderlay(canvas, id, cx, cy, r);
        if (SLEIGH.equals(id)) drawSleigh(canvas, cx, cy - r * 1.14f, r * SLEIGH_SCALE);
        else drawPavukAt(canvas, cx + r * 0.68f, cy - r * 0.91f, r * 0.67f, 1f, 1f, 0f);
    }

    private void drawPavukAt(Canvas canvas, float cx, float cy, float s,
                             float facing, float progress, float activity) {
        if (s <= 0f) return;
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(s, s);
        drawPavuk(canvas, facing, progress, activity);
        canvas.restoreToCount(save);
    }

    private void drawPavuk(Canvas canvas, float facing, float progress, float settling) {
        float momentum = (1f - progress) * 0.8f + settling * 0.7f;
        float rotation = facing * (progress * 6.28f + 0.74f + settling * 2.4f);
        canvas.rotate(facing * 16f * progress * (1f - progress)
                + settling * 11f * (float) Math.sin(settling * 18f));
        drawGlow(canvas, 0f, 0.08f, 1.44f, 1.39f, amber, 135);
        paint.setColor(0xffe4b474);
        paint.setStrokeWidth(0.022f);
        canvas.drawLine(0f, -1.19f, 0f, -0.81f, paint);
        drawStrawDiamond(canvas, 0f, -0.23f, 0.61f, rotation);
        for (int i = 0; i < 3; i++) {
            float x = (i - 1) * 0.59f;
            float hang = i == 1 ? 0.96f : 0.70f;
            float drift = momentum * 0.12f * (float) Math.sin(rotation + i * 2f);
            paint.setColor(0xffc69861);
            paint.setStrokeWidth(0.021f);
            canvas.drawLine(x * 0.87f, i == 1 ? 0.35f : 0.02f, x + drift, hang - 0.26f, paint);
            drawStrawDiamond(canvas, x + drift, hang, 0.26f, rotation + i * 0.53f);
            circle(canvas, x + drift, hang + 0.28f, 0.047f + momentum * 0.023f, 0xffffdf94);
        }
    }

    private void drawStrawDiamond(Canvas canvas, float x, float y, float size, float angle) {
        for (int i = 0; i < 4; i++) {
            double phase = angle + i * Math.PI / 2;
            float a = x + size * (float) Math.cos(phase);
            float b = x + size * (float) Math.cos(phase + Math.PI / 2);
            float front = (float) Math.sin(phase);
            float level = y + size * 0.29f * front;
            paint.setColor(front >= 0f ? 0xffffdc93 : 0xffab7144);
            paint.setStrokeWidth(0.032f);
            canvas.drawLine(x, y - size, a, level, paint);
            canvas.drawLine(a, level, x, y + size, paint);
            canvas.drawLine(a, level, b, y + size * 0.29f * (float) Math.cos(phase), paint);
        }
        circle(canvas, x, y - size, 0.038f, GOLD);
        circle(canvas, x, y + size, 0.045f, GOLD);
    }

    private void drawFlyingSleigh(Canvas canvas, float cx, float cy, float r, long now, boolean motion) {
        if (!motion) {
            drawSleigh(canvas, cx, cy - r * SLEIGH_HEIGHT, r * SLEIGH_SCALE);
            return;
        }
        boolean flying = sleigh.isFlying(now);
        sleigh.attach(cx, cy, r);
        float t = sleigh.progress(now);
        float x = sleigh.x(t), y = sleigh.y(t), size = sleigh.radius(t) * SLEIGH_SCALE;
        if (flying) {
            float tail = Math.max(0f, t - 0.21f);
            for (int i = 1; i <= 12; i++) {
                float u = i / 12f;
                float time = tail + u * (t - tail);
                float drift = size * (1f - u) * (float) Math.sin(i * 2.4f);
                float sx = sleigh.x(time), sy = sleigh.y(time) + size * 0.46f;
                circle(canvas, sx + drift * 0.38f, sy + drift, size * (0.024f + 0.047f * u),
                        (Math.round(210f * u) << 24) | (i % 4 == 0 ? 0xffca76 : 0xd9f5ff));
            }
        } else if (sleigh.sinceLanding(now) < 320L) {
            float arrive = sleigh.sinceLanding(now) / 320f;
            drawGlow(canvas, x, y + size * 0.64f, size * (1.0f + arrive * 1.5f),
                    size * 0.39f, icy, Math.round(186f * (1f - arrive)));
        }
        drawSleigh(canvas, x, y, size);
    }

    private void drawSleigh(Canvas canvas, float x, float y, float size) {
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(size, size);
        preloadSleigh();
        if (sleighTexture != null) {
            canvas.drawBitmap(sleighTexture, null, sleighBounds, sleighPaint);
            canvas.restoreToCount(save);
            return;
        }
        drawGlow(canvas, 0f, 0.08f, 1.86f, 1.12f, amber, 92);

        drawRunner(canvas, -0.09f, 0xff9e642e);
        drawRunner(canvas, 0.10f, GOLD);
        gift(canvas, -1.12f, -0.29f, -0.62f, 0.20f, 0xff317e75);
        gift(canvas, -0.99f, -0.56f, -0.59f, -0.25f, 0xffb83c53);
        gift(canvas, -0.72f, -0.15f, -0.35f, 0.23f, 0xff476381);

        // Mitre, fur beard and cloak are distinct even at dock size.
        round(canvas, -0.35f, -0.37f, 0.40f, 0.30f, 0.18f, 0xff314a72);
        round(canvas, -0.25f, -0.35f, 0.19f, 0.29f, 0.12f, 0xff6680a9);
        circle(canvas, 0.07f, -0.56f, 0.20f, 0xfff4c392);
        shape.rewind();
        shape.moveTo(-0.12f, -0.55f);
        shape.quadTo(-0.20f, -0.28f, 0.03f, -0.18f);
        shape.quadTo(0.31f, -0.30f, 0.25f, -0.52f);
        shape.quadTo(0.12f, -0.46f, -0.12f, -0.55f);
        paint.setColor(0xfff9eee1);
        canvas.drawPath(shape, paint);
        circle(canvas, 0.16f, -0.58f, 0.024f, 0xff4c333d);
        shape.rewind();
        shape.moveTo(-0.16f, -0.65f);
        shape.lineTo(-0.11f, -0.89f);
        shape.lineTo(0.05f, -1.00f);
        shape.lineTo(0.24f, -0.87f);
        shape.lineTo(0.26f, -0.65f);
        shape.close();
        paint.setColor(0xffad3c4f);
        canvas.drawPath(shape, paint);
        round(canvas, -0.17f, -0.69f, 0.27f, -0.62f, 0.025f, GOLD);
        round(canvas, 0.02f, -0.91f, 0.09f, -0.73f, 0.018f, GOLD);
        round(canvas, -0.025f, -0.85f, 0.135f, -0.80f, 0.014f, GOLD);

        shape.rewind();
        shape.moveTo(-1.28f, -0.22f);
        shape.quadTo(-1.06f, -0.35f, -0.68f, 0.06f);
        shape.cubicTo(-0.13f, 0.30f, 0.60f, 0.15f, 0.83f, -0.06f);
        shape.quadTo(1.03f, -0.22f, 1.18f, -0.22f);
        shape.cubicTo(1.12f, 0.14f, 0.81f, 0.54f, 0.32f, 0.57f);
        shape.lineTo(-0.70f, 0.57f);
        shape.quadTo(-1.05f, 0.55f, -1.28f, -0.22f);
        shape.close();
        paint.setColor(0xffffffff);
        paint.setShader(lacquer);
        canvas.drawPath(shape, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.049f);
        paint.setColor(0xffffdc96);
        canvas.drawPath(shape, paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 6; i++) {
            circle(canvas, -0.78f + i * 0.27f, 0.37f, 0.029f, 0xffffd27d);
        }
        drawGlow(canvas, 0.92f, -0.09f, 0.36f, 0.32f, amber, 153);
        circle(canvas, 0.92f, -0.09f, 0.055f, 0xffffe9b6);
        canvas.restoreToCount(save);
    }

    private void gift(Canvas canvas, float l, float t, float r, float b, int color) {
        round(canvas, l, t, r, b, 0.052f, color);
        float x = (l + r) * 0.5f;
        round(canvas, x - 0.028f, t, x + 0.028f, b, 0.01f, GOLD);
        round(canvas, l - 0.018f, t, r + 0.018f, t + 0.067f, 0.015f, GOLD);
    }

    private void drawRunner(Canvas canvas, float offset, int color) {
        shape.rewind();
        shape.moveTo(-1.32f, 0.51f + offset);
        shape.quadTo(-1.24f, 0.78f + offset, -0.80f, 0.78f + offset);
        shape.lineTo(0.91f, 0.78f + offset);
        shape.cubicTo(1.55f, 0.74f + offset, 1.57f, 0.25f + offset, 1.28f, 0.28f + offset);
        shape.quadTo(1.14f, 0.31f + offset, 1.23f, 0.46f + offset);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(0.072f);
        paint.setColor(color);
        canvas.drawPath(shape, paint);
        canvas.drawLine(-0.59f, 0.42f, -0.47f, 0.78f + offset, paint);
        canvas.drawLine(0.46f, 0.43f, 0.58f, 0.78f + offset, paint);
        paint.setStyle(Paint.Style.FILL);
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
