package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** Eight-pointed stained-glass zvizda with a retargetable flight above the dock. */
final class ChristmasStarRenderer {
    static final String ID = "christmas_star";
    private static final int RAYS = 8;
    private static final float ANCHOR_X = 0.78f;
    private static final float ANCHOR_Y = -0.98f;
    private static final float STAR_SIZE = 0.34f;
    private static final int BRASS = 0xffffc575;
    private static final int[] SUNLIT = {0xffffd668, 0xfffa7272, 0xff7cdff3, 0xff79e8af};
    private static final int[] SHADED = {0xffb76623, 0xffa82746, 0xff1d749b, 0xff238967};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path silhouette = new Path();
    private final Path[] faces = new Path[RAYS * 2];
    private final Path ribs = new Path();
    private final Path rosette = new Path();
    private final RectF contour = new RectF();
    private final RadialGradient candle = new RadialGradient(0f, 0f, 1f,
            new int[]{0xefffd197, 0x64ffa434, 0x00ffa434},
            new float[]{0f, 0.40f, 1f}, Shader.TileMode.CLAMP);

    private boolean placed;
    private long launchedAt, landsAt, settledAt;
    private float fromX, fromY, fromSize, fromAngle;
    private float targetX, targetY, targetSize, lift, endAngle;
    private float x, y, size, angle;

    ChristmasStarRenderer() {
        for (int i = 0; i < RAYS; i++) {
            double a = (i - 2) * Math.PI / 4;
            float tip = (i % 2 == 0) ? 1f : 0.85f;
            float tx = (float) Math.cos(a) * tip;
            float ty = (float) Math.sin(a) * tip;
            float valleyX = (float) Math.cos(a - Math.PI / 8) * 0.49f;
            float valleyY = (float) Math.sin(a - Math.PI / 8) * 0.49f;
            float nextX = (float) Math.cos(a + Math.PI / 8) * 0.49f;
            float nextY = (float) Math.sin(a + Math.PI / 8) * 0.49f;
            if (i == 0) silhouette.moveTo(valleyX, valleyY);
            else silhouette.lineTo(valleyX, valleyY);
            silhouette.lineTo(tx, ty);
            ribs.moveTo(valleyX, valleyY);
            ribs.lineTo(0f, 0f);
            ribs.lineTo(tx, ty);
            faces[i * 2] = triangle(valleyX, valleyY, tx, ty);
            faces[i * 2 + 1] = triangle(tx, ty, nextX, nextY);
            float rx = (float) Math.cos(a) * 0.27f;
            float ry = (float) Math.sin(a) * 0.27f;
            if (i == 0) rosette.moveTo(rx, ry);
            else rosette.lineTo(rx, ry);
            rosette.lineTo(nextX * 0.25f, nextY * 0.25f);
        }
        silhouette.close();
        rosette.close();
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    private static Path triangle(float ax, float ay, float bx, float by) {
        Path face = new Path();
        face.moveTo(0f, 0f);
        face.lineTo(ax, ay);
        face.lineTo(bx, by);
        face.close();
        return face;
    }

    void hopTo(float cx, float cy, float radius, long now) {
        if (!placed) return;
        sample(now);
        fromX = x;
        fromY = y;
        fromSize = size;
        // Opposite facets repeat, so a half turn ends at the same visible orientation.
        fromAngle = (float) Math.IEEEremainder(angle, 180.0);
        setAnchor(cx, cy, radius);
        float distance = (float) Math.hypot(targetX - fromX, targetY - fromY);
        lift = Math.min(radius * 0.65f, radius * 0.23f + distance * 0.10f);
        endAngle = targetX < fromX ? -180f : 180f;
        launchedAt = now;
        landsAt = now + 300L + Math.min(105L, Math.round(distance / radius * 21f));
        settledAt = landsAt;
    }

    void reset() {
        placed = false;
        landsAt = 0L;
    }

    void draw(Canvas canvas, float cx, float cy, float radius, long now, boolean motion) {
        if (!motion) {
            drawStar(canvas, cx + radius * ANCHOR_X, cy + radius * ANCHOR_Y, radius * STAR_SIZE, 0f);
            return;
        }
        setAnchor(cx, cy, radius);
        if (!placed) {
            placed = true;
            settledAt = now;
        }
        sample(now);
        if (now < landsAt) drawWake(canvas, flightProgress(now));
        else if (landsAt != 0L && now - landsAt < 260L) drawLandingSparks(canvas, (now - landsAt) / 260f);
        drawStar(canvas, x, y, size, angle);
    }

    private void setAnchor(float cx, float cy, float radius) {
        targetX = cx + radius * ANCHOR_X;
        targetY = cy + radius * ANCHOR_Y;
        targetSize = radius * STAR_SIZE;
    }

    private void sample(long now) {
        if (now < landsAt) {
            float progress = flightProgress(now);
            float eased = smoothstep(progress);
            x = lerp(fromX, targetX, eased);
            y = routeY(eased);
            size = lerp(fromSize, targetSize, eased) * (1f + 0.11f * parabola(progress));
            angle = lerp(fromAngle, endAngle, eased);
        } else {
            double t = ((now - settledAt) % 2600L) * Math.PI * 2.0 / 2600.0;
            x = targetX;
            y = targetY - targetSize * 0.09f * (1f - (float) Math.cos(t));
            size = targetSize;
            angle = (float) Math.sin(t) * 6f;
        }
    }

    private float flightProgress(long now) {
        return Math.max(0f, (now - launchedAt) / (float) (landsAt - launchedAt));
    }

    private float routeY(float eased) {
        return lerp(fromY, targetY, eased) - lift * parabola(eased);
    }

    private static float smoothstep(float t) {
        return t * t * (3f - 2f * t);
    }

    private static float parabola(float t) {
        return 4f * t * (1f - t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private void drawWake(Canvas canvas, float progress) {
        float opacity = Math.min(1f, (1f - progress) * 5f);
        for (int i = 0; i < 10; i++) {
            float t = progress - (i + 1) * 0.042f;
            if (t <= 0f) break;
            float eased = smoothstep(t);
            float px = lerp(fromX, targetX, eased);
            float py = routeY(eased) + size * ((i % 3) - 1) * 0.22f;
            drawSpark(canvas, px, py, size * (0.085f - i * 0.005f),
                    Math.round(220f * opacity * (1f - i / 11f)));
        }
    }

    private void drawLandingSparks(Canvas canvas, float progress) {
        for (int i = 0; i < 6; i++) {
            double ray = i * Math.PI / 3.0 + 0.23;
            float distance = size * (0.84f + progress * 0.90f);
            drawSpark(canvas, x + (float) Math.cos(ray) * distance,
                    y + (float) Math.sin(ray) * distance, size * (0.058f - progress * 0.032f),
                    Math.round(195f * (1f - progress)));
        }
    }

    private void drawSpark(Canvas canvas, float sx, float sy, float radius, int alpha) {
        paint.setColor(0xffffb755);
        paint.setAlpha(alpha / 4);
        canvas.drawCircle(sx, sy, radius * 2.5f, paint);
        paint.setColor(0xffffe9b3);
        paint.setAlpha(alpha);
        canvas.drawCircle(sx, sy, radius, paint);
    }

    void drawUnderlay(Canvas canvas, float cx, float cy, float radius) {
        drawGlow(canvas, cx + radius * 0.32f, cy - radius * 0.69f,
                radius * 1.57f, radius * 1.17f, 150);
        float half = radius * 1.16f;
        contour.set(cx - half, cy - half, cx + half, cy + half);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(radius * 0.06f);
        paint.setColor(0x55ffb352);
        canvas.drawRoundRect(contour, radius * 0.23f, radius * 0.23f, paint);
        paint.setStrokeWidth(radius * 0.021f);
        paint.setColor(0xdbffd6a0);
        canvas.drawRoundRect(contour, radius * 0.23f, radius * 0.23f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    void drawPreview(Canvas canvas, RectF bounds) {
        float radius = Math.min(bounds.width() * 0.21f, bounds.height() * 0.32f);
        float cx = bounds.centerX() - radius * 0.14f;
        float cy = bounds.centerY() + radius * 0.31f;
        drawUnderlay(canvas, cx, cy, radius);
        drawStar(canvas, cx + radius * ANCHOR_X, cy + radius * ANCHOR_Y, radius * 0.64f, -8f);
    }

    private void drawStar(Canvas canvas, float cx, float cy, float radius, float turn) {
        drawGlow(canvas, cx, cy, radius * 1.85f, radius * 1.85f, 117);
        int saved = canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(turn);
        canvas.scale(radius, radius);

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xff51272b);
        paint.setStrokeWidth(0.108f);
        canvas.drawPath(silhouette, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(BRASS);
        canvas.drawPath(silhouette, paint);
        for (int i = 0; i < RAYS; i++) {
            int color = i % SUNLIT.length;
            paint.setColor(SUNLIT[color]);
            canvas.drawPath(faces[i * 2], paint);
            paint.setColor(SHADED[color]);
            canvas.drawPath(faces[i * 2 + 1], paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.037f);
        paint.setColor(BRASS);
        canvas.drawPath(silhouette, paint);
        paint.setStrokeWidth(0.022f);
        paint.setColor(0xbaffd4a0);
        canvas.drawPath(ribs, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff63273e);
        canvas.drawCircle(0f, 0f, 0.302f, paint);
        paint.setColor(BRASS);
        canvas.drawPath(rosette, paint);
        paint.setColor(0xfffff3bd);
        canvas.drawCircle(0f, 0f, 0.082f, paint);
        canvas.restoreToCount(saved);
    }

    private void drawGlow(Canvas canvas, float cx, float cy, float width, float height, int alpha) {
        int saved = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(width, height);
        paint.setColor(0xffffffff);
        paint.setShader(candle);
        paint.setAlpha(alpha);
        canvas.drawCircle(0f, 0f, 1f, paint);
        paint.setShader(null);
        canvas.restoreToCount(saved);
    }
}
