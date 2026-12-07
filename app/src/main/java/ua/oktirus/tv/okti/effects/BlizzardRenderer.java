package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** Backlit atmospheric powder and three depths of snow behind the app artwork. */
final class BlizzardRenderer {
    static final String ID = "christmas_blizzard";
    private static final float TAU = (float) (Math.PI * 2);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RadialGradient powder = new RadialGradient(0f, 0f, 1f,
            new int[]{0x9ae3f7ff, 0x579bc6e1, 0x227da9c9, 0x007da9c9},
            new float[]{0f, 0.36f, 0.70f, 1f}, Shader.TileMode.CLAMP);

    BlizzardRenderer() {
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void draw(Canvas canvas, float x, float y, float radius, double seconds, float gust) {
        float phase = (float) (seconds % 36.0) * TAU / 36f;
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(radius, radius);
        canvas.rotate(-19f);
        drawMist(canvas, -0.24f, 0.18f, 1.92f, 1.20f, Math.round(139f + 55f * gust));
        drawMist(canvas, 0.42f, -0.31f, 1.40f, 0.58f, 97);
        for (int band = 0; band < 3; band++) {
            float orbit = 1.26f + band * 0.19f;
            float angle = phase * (band * 3 + 9) + band * 1.96f;
            for (int i = 0; i < 7; i++) {
                float a = angle + i * TAU / 7f;
                float spread = 0.89f + (i * 3 % 7) * 0.036f;
                float puffX = orbit * spread * (float) Math.cos(a);
                float puffY = orbit * spread * (0.47f + band * 0.08f) * (float) Math.sin(a) - 0.3f + band * 0.19f;
                float light = 0.63f + 0.37f * (float) Math.cos(a + 0.92f);
                drawMist(canvas, puffX, puffY, 0.66f + band * 0.10f, 0.17f + band * 0.10f,
                        Math.round((70f + 40f * gust) * light));
            }
            particles(canvas, phase, band, gust);
        }
        canvas.restoreToCount(save);
    }

    private void particles(Canvas canvas, float phase, int band, float gust) {
        int count = 48 - band * 12;
        for (int i = 0; i < count; i++) {
            float angle = phase * (8 + band * 4 + i % 4) + i * 2.3999632f + band * 1.19f;
            float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            float spread = (i * 41 % 29) / 29f;
            float orbit = 0.85f + spread * 0.85f + band * 0.15f;
            float flakeX = orbit * cos + 0.09f * (float) Math.sin(phase * 9 + i * 0.83f);
            float flakeY = orbit * sin * (0.40f + band * 0.105f) - 0.29f + 0.26f * band;
            float light = 0.59f + 0.41f * (float) Math.cos(angle - 1.05f);
            float size = (0.008f + spread * 0.019f) * (1f + band * 0.55f);
            if (band == 2 && i % 5 == 0) drawMist(canvas, flakeX, flakeY, size * 3f, size * 2f, 135);
            paint.setColor(band == 0 ? 0xffb9deff : 0xfff5fcff);
            paint.setAlpha(Math.round((114 + 58 * band) * light));
            canvas.drawCircle(flakeX, flakeY, size, paint);
            if (band == 2 && i % 7 == 0) snowflake(canvas, flakeX, flakeY, size * 2.1f, angle);
            else if (i % 3 != 0) {
                float tail = (0.064f + spread * 0.20f) * (0.49f + band * 0.30f + gust * 0.25f);
                paint.setAlpha(Math.round((59f + 48f * band) * light));
                paint.setStrokeWidth(size * 0.8f);
                canvas.drawLine(flakeX, flakeY, flakeX + tail * (sin - 0.42f),
                        flakeY - tail * (0.55f * cos + 0.12f), paint);
            }
        }
    }

    void drawTrail(Canvas canvas, float ax, float ay, float bx, float by, float radius, float life) {
        float remaining = Math.min(1f, life / FocusEffectDriver.TRAIL_DURATION_SECONDS);
        float t = 1f - remaining;
        float progress = t * (2f - t);
        float x = ax + (bx - ax) * progress, y = ay + (by - ay) * progress;
        float heading = (float) Math.toDegrees(Math.atan2(by - ay, bx - ax));
        float span = Math.min((float) Math.hypot(bx - ax, by - ay), 4.8f * radius);
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.rotate(heading);
        for (int i = 0; i < 7; i++) {
            float u = i / 7f;
            float height = (float) Math.sin(i * 2.3999632f + 7f * t) * radius * (0.07f + u * 0.44f);
            drawMist(canvas, -span * u * (0.5f + 0.5f * progress), height,
                    radius * (0.71f + 0.85f * u), radius * (0.36f + u * 0.59f),
                    Math.round(remaining * (138f - u * 76f)));
        }
        for (int i = 0; i < 39; i++) {
            float u = (i + 0.5f) / 39f;
            float px = -span * u + radius * (0.32f - (i % 5) * 0.13f);
            float py = radius * (0.21f + 0.94f * u) * (float) Math.sin(i * 2.3999632 + t * 9.0);
            paint.setColor(i % 2 == 0 ? 0xffe6faff : 0xff8bcbf3);
            paint.setAlpha(Math.round(228f * remaining * (1f - u)));
            paint.setStrokeWidth(radius * (0.018f + (i % 4) * 0.009f));
            canvas.drawLine(px, py, px - radius * (0.14f + u * 0.33f), py + radius * 0.035f, paint);
        }
        canvas.restoreToCount(save);
    }

    private void snowflake(Canvas canvas, float x, float y, float radius, float angle) {
        paint.setStrokeWidth(0.014f);
        for (int i = 0; i < 3; i++) {
            float dx = radius * (float) Math.cos(angle + i * Math.PI / 3);
            float dy = radius * (float) Math.sin(angle + i * Math.PI / 3);
            canvas.drawLine(x - dx, y - dy, x + dx, y + dy, paint);
        }
    }

    private void drawMist(Canvas canvas, float x, float y, float width, float height, int alpha) {
        if (width <= 0f || height <= 0f) return;
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(width, height);
        paint.setColor(0xffffffff);
        paint.setAlpha(alpha);
        paint.setShader(powder);
        canvas.drawCircle(0f, 0f, 1f, paint);
        paint.setShader(null);
        canvas.restoreToCount(save);
    }
}
