package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** A warm eight-pointed star with a tapered comet tail. */
final class ChristmasStarRenderer {
    static final String ID = "christmas_star";
    private static final float ANCHOR = 1.16f;
    private static final int RAYS = 8;
    private final OrbitFlight flight = new OrbitFlight(5400, 1.58f, 1.20f);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path silhouette = new Path();
    private final Path facets = new Path();
    private final Path ribs = new Path();
    private final RadialGradient halo = new RadialGradient(0f, 0f, 1f,
            new int[]{0xd9fff0bc, 0x65ffd58b, 0x19ffb452, 0x00ffb452},
            new float[]{0f, 0.28f, 0.68f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient crystal = new RadialGradient(0f, 0f, 1f,
            new int[]{0xfffffff8, 0xffffe9ab, 0xffedaa61},
            new float[]{0.09f, 0.52f, 1f}, Shader.TileMode.CLAMP);

    ChristmasStarRenderer() {
        for (int i = 0; i < RAYS; i++) {
            double a = (i - 2) * Math.PI / 4;
            float length = i % 4 == 0 ? 1.30f : i % 2 == 0 ? 1.06f : 0.73f;
            float tx = (float) Math.cos(a) * length, ty = (float) Math.sin(a) * length;
            float vx = (float) Math.cos(a - Math.PI / 8) * 0.27f;
            float vy = (float) Math.sin(a - Math.PI / 8) * 0.27f;
            if (i == 0) silhouette.moveTo(vx, vy);
            else silhouette.lineTo(vx, vy);
            silhouette.lineTo(tx, ty);
            facets.moveTo(0f, 0f);
            facets.lineTo(vx, vy);
            facets.lineTo(tx, ty);
            facets.close();
            ribs.moveTo(0f, 0f);
            ribs.lineTo(tx * 0.94f, ty * 0.94f);
        }
        silhouette.close();
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void hopTo(float cx, float cy, float radius, long now) {
        flight.launch(cx, cy, radius, now);
    }

    void reset() {
        flight.reset();
    }

    void draw(Canvas canvas, float cx, float cy, float radius, long now, boolean motion) {
        if (!motion) {
            drawStar(canvas, cx, cy - radius * ANCHOR, radius * 0.50f, 0f);
            return;
        }
        flight.advance(cx, cy, radius, now, canvas.getWidth(), 0.60f);
        float size = flight.radius() * (0.45f + 0.08f * flight.depth());
        drawWake(canvas, size, now);
        drawStar(canvas, flight.x(), flight.y(), size, flight.bank() * 0.75f);
    }

    void drawUnderlay(Canvas canvas, float cx, float cy, float radius) {
        drawFocusGlow(canvas, cx, cy, radius);
    }

    private void drawFocusGlow(Canvas canvas, float cx, float cy, float radius) {
        drawGlow(canvas, cx, cy - radius * 0.48f, radius * 1.76f, radius * 1.31f, 120);
    }

    void drawPreview(Canvas canvas, RectF bounds) {
        float r = Math.min(bounds.width() * 0.21f, bounds.height() * 0.29f);
        float x = bounds.centerX(), y = bounds.centerY() + r * 0.45f;
        drawFocusGlow(canvas, x, y, r);
        drawStar(canvas, x, y - r * 1.06f, r * 0.58f, 0f);
    }

    private void drawWake(Canvas canvas, float size, long now) {
        if (flight.trailCount() == 0) return;
        float lastX = flight.trailX(0), lastY = flight.trailY(0);
        float glow = 0.68f + 0.32f * flight.transfer();
        for (int i = 1; i <= flight.trailCount(); i++) {
            boolean tip = i == flight.trailCount();
            float fraction = tip ? 1f : flight.trailOpacity(i, now);
            float x = tip ? flight.x() : flight.trailX(i);
            float y = tip ? flight.y() : flight.trailY(i);
            float energy = glow * fraction * fraction;
            paint.setColor(0xffffae55);
            paint.setAlpha(Math.round(78f * energy));
            paint.setStrokeWidth(size * (0.18f + 0.52f * fraction));
            canvas.drawLine(lastX, lastY, x, y, paint);
            paint.setColor(0xffffefbb);
            paint.setAlpha(Math.round(226f * energy));
            paint.setStrokeWidth(size * (0.035f + 0.14f * fraction));
            canvas.drawLine(lastX, lastY, x, y, paint);
            if (!tip && fraction > 0f) {
                long stamp = flight.trailTime(i);
                float lateral = (float) Math.sin(stamp % 271L * 0.37f);
                float drift = lateral * size * (1f - fraction) * 1.48f;
                float spark = size * (0.05f + 0.09f * fraction) * (0.60f + 0.40f * Math.abs(lateral));
                float px = x - drift * 0.56f, py = y + drift;
                int alpha = Math.round(225f * glow * fraction);
                if ((stamp / 18L) % 3L == 0L) {
                    drawGlow(canvas, px, py, spark * 3.2f, spark * 3.2f, alpha / 2);
                    drawSpark(canvas, px, py, spark, alpha);
                } else {
                    paint.setColor(0xffffd37e);
                    paint.setAlpha(alpha);
                    canvas.drawCircle(px, py, spark * 0.58f, paint);
                }
            }
            lastX = x;
            lastY = y;
        }
    }

    private void drawSpark(Canvas canvas, float x, float y, float r, int alpha) {
        paint.setColor(0xfffff1c8);
        paint.setAlpha(alpha);
        canvas.drawOval(x - r * 1.6f, y - r * 0.27f, x + r * 1.6f, y + r * 0.27f, paint);
        canvas.drawOval(x - r * 0.27f, y - r * 1.4f, x + r * 0.27f, y + r * 1.4f, paint);
    }

    private void drawStar(Canvas canvas, float cx, float cy, float radius, float bank) {
        if (radius <= 0f) return;
        drawGlow(canvas, cx, cy, radius * 2.38f, radius * 2.34f, 195);
        int saved = canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(bank);
        canvas.scale(radius, radius);
        paint.setColor(0xffffffff);
        paint.setShader(crystal);
        canvas.drawPath(silhouette, paint);
        paint.setShader(null);
        paint.setColor(0x4dcc7d31);
        canvas.drawPath(facets, paint);
        paint.setStrokeWidth(0.020f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xbffff2c8);
        canvas.drawPath(ribs, paint);
        canvas.drawPath(silhouette, paint);
        paint.setStyle(Paint.Style.FILL);
        drawGlow(canvas, 0f, 0f, 0.56f, 0.56f, 250);
        drawSpark(canvas, 0f, 0f, 0.23f, 255);
        paint.setColor(0xfffffff5);
        canvas.drawCircle(0f, 0f, 0.10f, paint);
        canvas.restoreToCount(saved);
    }

    private void drawGlow(Canvas canvas, float cx, float cy, float width, float height, int alpha) {
        int saved = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(width, height);
        paint.setColor(0xffffffff);
        paint.setShader(halo);
        paint.setAlpha(alpha);
        canvas.drawCircle(0f, 0f, 1f, paint);
        paint.setShader(null);
        canvas.restoreToCount(saved);
    }
}
