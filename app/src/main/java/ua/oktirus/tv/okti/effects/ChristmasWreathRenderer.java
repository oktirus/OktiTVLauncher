package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.io.IOException;
import java.io.InputStream;
import java.util.Random;

import ua.oktirus.tv.okti.theme.ActiveTheme;

/** Evergreen branches and a strand of miniature bulbs, behind the selected emblem. */
final class ChristmasWreathRenderer {
    private static final double TURN = 2.0 * Math.PI;
    private static final int[] GREENS = {0xff143127, 0xff2b4d30, 0xff487347, 0xff70975c, 0xffa3b477};
    private static final int[] BULBS = {0xffffd485, 0xffff6150, 0xffffbd62, 0xffd4ffe0, 0xffa1ddff};
    private static final int LAMP_COUNT = 24;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint texturePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF textureBounds = new RectF(-1.58f, -1.61f, 1.58f, 1.61f);
    private Bitmap texture;
    private boolean textureChecked;
    private final Path[] foliage = new Path[GREENS.length];
    private final Path wire = new Path();
    private final Path coneScales = new Path();
    private final float[] lampX = new float[LAMP_COUNT];
    private final float[] lampY = new float[LAMP_COUNT];
    private final RadialGradient[] glow = new RadialGradient[BULBS.length];

    ChristmasWreathRenderer() {
        for (int i = 0; i < foliage.length; i++) foliage[i] = new Path();
        for (int i = 0; i < glow.length; i++) {
            int rgb = BULBS[i] & 0xffffff;
            glow[i] = new RadialGradient(0f, 0f, 1f, new int[]{0xee000000 | rgb, 0x49000000 | rgb, rgb},
                    new float[]{0f, 0.36f, 1f}, Shader.TileMode.CLAMP);
        }

        Random random = new Random(20261207L);
        for (int layer = 0; layer < 3; layer++) {
            for (int i = 0; i < 32; i++) {
                double angle = TURN * (i + (layer + random.nextFloat()) / 3) / 32;
                float ux = (float) Math.cos(angle), uy = (float) Math.sin(angle);
                float radius = 0.92f + 0.125f * layer;
                float spread = 0.15f + random.nextFloat() * 0.20f;
                float reach = (layer == 0 ? -0.15f : 0.25f) + random.nextFloat() * 0.24f;
                float x = radius * ux, y = radius * uy;
                addSprig(x, y, reach * ux - spread * uy, reach * uy + spread * ux, layer, random);
            }
        }
        for (int i = 0; i <= 144; i++) {
            double a = TURN * i / 144;
            float radius = 1.13f + 0.15f * (float) Math.sin(9 * a + 0.6);
            float x = radius * (float) Math.cos(a), y = radius * (float) Math.sin(a);
            if (i == 0) wire.moveTo(x, y);
            else wire.lineTo(x, y);
        }
        wire.close();
        for (int i = 0; i < LAMP_COUNT; i++) {
            double a = TURN * (i + random.nextFloat() * 0.32f) / LAMP_COUNT;
            float radius = 1.13f + 0.15f * (float) Math.sin(9 * a + 0.6);
            lampX[i] = radius * (float) Math.cos(a);
            lampY[i] = radius * (float) Math.sin(a);
        }
        for (int row = 0; row < 4; row++) {
            float y = -0.067f + row * 0.046f;
            float span = 0.075f - 0.010f * Math.abs(1 - row);
            coneScales.moveTo(-span, y);
            coneScales.quadTo(0f, y + 0.043f, span, y);
        }
    }

    private void addSprig(float x, float y, float dx, float dy, int layer, Random random) {
        needle(foliage[0], x, y, x + dx, y + dy, 0.047f);
        needle(foliage[1], x, y, x + dx, y + dy, 0.018f);
        for (int i = 0; i < 9; i++) {
            float t = i / 9f;
            float bx = x + t * dx, by = y + t * dy;
            for (int side = -1; side <= 1; side += 2) {
                float reach = (0.40f + 0.20f * random.nextFloat()) * (1f - 0.61f * t);
                float ex = bx + dx * 0.22f - side * dy * reach;
                float ey = by + dy * 0.22f + side * dx * reach;
                int shade = Math.min(GREENS.length - 1, layer + random.nextInt(3));
                needle(foliage[shade], bx, by, ex, ey, 0.012f + 0.006f * random.nextFloat());
            }
        }
    }

    private static void needle(Path path, float x, float y, float endX, float endY, float width) {
        float length = (float) Math.hypot(endX - x, endY - y);
        float nx = (y - endY) * width / length, ny = (endX - x) * width / length;
        path.moveTo(x + nx, y + ny);
        path.quadTo(endX + nx * 0.55f, endY + ny * 0.55f, endX, endY);
        path.quadTo(endX - nx * 0.40f, endY - ny * 0.40f, x - nx, y - ny);
        path.close();
    }

    boolean hasTexture() {
        if (!textureChecked) {
            textureChecked = true;
            ActiveTheme theme = ActiveTheme.currentOrNull();
            if (theme != null && theme.assets().exists("effects/christmas-wreath.webp")) {
                try (InputStream input = theme.assets().openStream("effects/christmas-wreath.webp")) {
                    texture = BitmapFactory.decodeStream(input);
                } catch (IOException ignored) {
                    // Earlier packs and unreadable textures use the built-in wreath.
                }
            }
        }
        return texture != null;
    }

    void clearTexture() {
        texture = null;
        textureChecked = false;
    }

    void draw(Canvas canvas, float cx, float cy, float radius, float ignition, long timeMs, boolean motion) {
        if (radius <= 0f) return;
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(radius, radius * 0.93f);

        if (hasTexture()) {
            canvas.drawBitmap(texture, null, textureBounds, texturePaint);
            drawLights(canvas, ignition, timeMs, motion, true);
            canvas.restoreToCount(save);
            return;
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.16f);
        color(0xff163024, 1f);
        canvas.drawCircle(0f, 0f, 1.04f, paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < foliage.length; i++) {
            if (i == 3) drawWire(canvas, 1f);
            color(GREENS[i], 1f);
            canvas.drawPath(foliage[i], paint);
        }
        drawCone(canvas, -0.87f, -0.73f, -31f, 1f);
        drawCone(canvas, 0.70f, 0.94f, 42f, 1f);
        drawBerries(canvas, 0.59f, -0.94f, 1f);
        drawBerries(canvas, -1.04f, 0.38f, 1f);
        drawBerries(canvas, 0.26f, 1.12f, 1f);
        drawLights(canvas, ignition, timeMs, false, false);
        canvas.restoreToCount(save);
    }

    private void drawLights(Canvas canvas, float ignition, long timeMs, boolean motion, boolean photographic) {
        if (ignition <= 0f) return;
        float turn = (timeMs % 6000L) * (float) (TURN / 6000.0);
        for (int i = 0; i < LAMP_COUNT; i++) {
            // Light travels up both sides from the point that touches down first.
            int fromBottom = Math.abs(i - LAMP_COUNT / 4);
            int steps = Math.min(fromBottom, LAMP_COUNT - fromBottom);
            float delay = 0.80f * steps / (LAMP_COUNT / 2);
            float charge = Math.min(1f, Math.max(0f, (ignition - delay) * 5f));
            if (charge <= 0f) continue;
            float swell = 0.5f + 0.5f * (float) Math.sin(turn * (2 + i % 3) - i * 0.58f);
            float twinkle = motion ? 0.28f + 0.72f * swell * swell : 0.85f;
            // A bright ignition front leads into the softer continuous twinkle.
            float brightness = charge * (1f - ignition * (1f - twinkle));
            drawLamp(canvas, i, brightness, photographic);
        }
    }

    private void drawWire(Canvas canvas, float reveal) {
        paint.setStrokeWidth(0.026f);
        paint.setStyle(Paint.Style.STROKE);
        color(0xff62523b, reveal * 0.73f);
        canvas.drawPath(wire, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawCone(Canvas canvas, float x, float y, float angle, float reveal) {
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.rotate(angle);
        color(0xff6c4428, reveal);
        canvas.drawOval(-0.094f, -0.12f, 0.094f, 0.13f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.019f);
        color(0xffbf9362, reveal);
        canvas.drawPath(coneScales, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restoreToCount(save);
    }

    private void drawBerries(Canvas canvas, float x, float y, float reveal) {
        for (int i = 0; i < 3; i++) {
            float bx = x + (i - 1) * 0.064f, by = y + (i == 1 ? 0.047f : 0f);
            color(0xffa82235, reveal);
            canvas.drawCircle(bx, by, 0.049f, paint);
            color(0xffef876d, reveal);
            canvas.drawCircle(bx - 0.013f, by - 0.016f, 0.016f, paint);
        }
    }

    private void drawLamp(Canvas canvas, int index, float charge, boolean photographic) {
        int color = photographic && index % 3 != 0 ? 0 : index % BULBS.length;
        float x = lampX[index], y = lampY[index];
        if (photographic) {
            color(0xff4a4838, charge);
            canvas.drawOval(x - 0.027f, y - 0.023f, x + 0.027f, y + 0.026f, paint);
        }
        paint.setColor(0xffffffff);
        paint.setAlpha(Math.round(208f * charge));
        paint.setShader(glow[color]);
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(0.15f, 0.15f);
        canvas.drawCircle(0f, 0f, 1f, paint);
        canvas.restoreToCount(save);
        paint.setShader(null);
        color(BULBS[color], charge);
        canvas.drawCircle(x, y, photographic ? 0.026f : 0.035f, paint);
        color(0xfffff5d0, charge * 0.93f);
        canvas.drawCircle(x - 0.006f, y - 0.007f, photographic ? 0.013f : 0.017f, paint);
    }

    private void color(int color, float opacity) {
        paint.setColor(color);
        paint.setAlpha(Math.round(255f * opacity));
    }
}
