package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** Colored glass bulbs along a hanging wire, with a gold lamp at the selected icon. */
final class MidnightGarlandRenderer {
    static final String ID = "midnight_garland";
    private static final int GOLD = 0xffffbd56;
    private static final int[] GLASS = {0xffff5d61, 0xff62f1b4, 0xff70caff, GOLD};
    private static final float WIRE_HEIGHT = 1.16f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wire = new Path();
    private final Path glass = makeGlassOutline();
    private final RectF outline = new RectF();
    private final RadialGradient[] glows = makeGlows();

    private static Path makeGlassOutline() {
        Path shape = new Path();
        shape.moveTo(-0.28f, 0.12f);
        shape.cubicTo(-0.34f, 0.40f, -0.69f, 0.54f, -0.60f, 1.13f);
        shape.cubicTo(-0.52f, 1.76f, 0.52f, 1.76f, 0.60f, 1.13f);
        shape.cubicTo(0.69f, 0.54f, 0.34f, 0.40f, 0.28f, 0.12f);
        shape.close();
        return shape;
    }

    private static RadialGradient[] makeGlows() {
        RadialGradient[] result = new RadialGradient[GLASS.length];
        for (int i = 0; i < GLASS.length; i++) {
            int rgb = GLASS[i] & 0x00ffffff;
            result[i] = new RadialGradient(0f, 0f, 1f,
                    new int[]{0xc0000000 | rgb, 0x34000000 | rgb, rgb},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
        }
        return result;
    }

    void drawUnderlay(Canvas canvas, float cx, float cy, float radius) {
        float half = radius / 0.9f + radius * 0.04f;
        outline.set(cx - half, cy - half, cx + half, cy + half);
        float corner = radius * 0.22f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(radius * 0.12f);
        paint.setColor(0x33ff9d40);
        canvas.drawRoundRect(outline, corner, corner, paint);
        paint.setStrokeWidth(radius * 0.026f);
        paint.setColor(0xeaffcf86);
        canvas.drawRoundRect(outline, corner, corner, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    void drawRestingLamp(Canvas canvas, float cx, float cy, float radius, float arrival) {
        float mountX = cx + radius * 0.92f;
        float mountY = cy - radius * WIRE_HEIGHT;
        float sway = 24f * arrival * (float) Math.sin((1f - arrival) * Math.PI * 3.8);
        wire.reset();
        wire.moveTo(mountX - radius * 0.34f, mountY - radius * 0.07f);
        wire.quadTo(mountX - radius * 0.13f, mountY + radius * 0.08f, mountX, mountY);
        drawWire(canvas, radius, 1f);
        drawBulb(canvas, mountX, mountY, radius * 0.205f, sway, GLASS.length - 1,
                0.78f + 0.22f * arrival, 1f);
    }

    void drawTrail(Canvas canvas, float ax, float ay, float bx, float by, float radius,
                   float progress, float opacity) {
        float length = (float) Math.hypot(bx - ax, by - ay);
        if (length < radius * 0.28f || opacity <= 0f) return;
        float startY = ay - radius * WIRE_HEIGHT;
        float endY = by - radius * WIRE_HEIGHT;
        float sag = Math.min(radius * 0.25f, length * 0.16f);
        wire.reset();
        wire.moveTo(ax, startY);
        wire.quadTo((ax + bx) * 0.5f, (startY + endY) * 0.5f + sag * 2f, bx, endY);
        drawWire(canvas, radius, opacity);

        int bulbs = Math.max(3, Math.min(18, Math.round(length / (radius * 0.41f))));
        float lightFront = progress * 1.42f - 0.03f;
        for (int i = 0; i < bulbs; i++) {
            float u = (i + 0.5f) / bulbs;
            float x = ax + (bx - ax) * u;
            float y = startY + (endY - startY) * u + 4f * sag * u * (1f - u);
            float pulse = Math.max(0f, 1f - Math.abs(lightFront - u) * 3.4f);
            float sway = (i % 2 == 0 ? 13f : -13f) * (0.35f + pulse * 0.65f);
            drawBulb(canvas, x, y, radius * 0.146f, sway, i % GLASS.length,
                    0.16f + pulse * 0.84f, opacity);
        }
    }

    void drawPreview(Canvas canvas, RectF bounds) {
        float radius = Math.min(bounds.width() * 0.12f, bounds.height() * 0.32f);
        if (radius <= 0f) return;
        float cx = bounds.centerX() + radius * 0.88f;
        float cy = bounds.centerY() + radius * 0.18f;
        drawUnderlay(canvas, cx, cy, radius);
        drawTrail(canvas, bounds.left + radius * 0.65f, cy, cx, cy, radius, 0.46f, 1f);
        drawRestingLamp(canvas, cx, cy, radius, 0f);
    }

    private void drawWire(Canvas canvas, float radius, float opacity) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(radius * 0.036f);
        paint.setColor(0xff111b1a);
        paint.setAlpha(Math.round(222f * opacity));
        canvas.drawPath(wire, paint);
        paint.setStrokeWidth(radius * 0.013f);
        paint.setColor(0xffdac28b);
        paint.setAlpha(Math.round(175f * opacity));
        canvas.drawPath(wire, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawBulb(Canvas canvas, float x, float y, float size, float angle,
                          int color, float light, float opacity) {
        int saved = canvas.save();
        canvas.translate(x, y);
        canvas.rotate(angle);
        canvas.scale(size, size);

        int glowSpace = canvas.save();
        canvas.translate(0f, 0.89f);
        canvas.scale(2.45f, 2.7f);
        paint.setColor(0xffffffff);
        paint.setShader(glows[color]);
        paint.setAlpha(Math.round(208f * light * opacity));
        canvas.drawCircle(0f, 0f, 1f, paint);
        paint.setShader(null);
        canvas.restoreToCount(glowSpace);

        paint.setColor(GLASS[color]);
        paint.setAlpha(Math.round((118f + 137f * light) * opacity));
        canvas.drawPath(glass, paint);
        paint.setColor(0xfffff4cc);
        paint.setAlpha(Math.round(240f * light * opacity));
        canvas.drawOval(-0.23f, 0.55f, 0.23f, 1.36f, paint);
        paint.setColor(0xfffffff5);
        paint.setAlpha(Math.round(179f * light * opacity));
        canvas.drawOval(-0.39f, 0.58f, -0.26f, 1.03f, paint);
        paint.setColor(0xff514a30);
        paint.setAlpha(Math.round(255f * opacity));
        canvas.drawRoundRect(-0.36f, -0.13f, 0.36f, 0.29f, 0.11f, 0.11f, paint);
        paint.setColor(0xffd2b879);
        paint.setAlpha(Math.round(225f * opacity));
        canvas.drawRoundRect(-0.28f, 0.06f, 0.28f, 0.13f, 0.03f, 0.03f, paint);
        canvas.restoreToCount(saved);
    }
}
