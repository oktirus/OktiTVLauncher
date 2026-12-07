package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import ua.oktirus.tv.okti.model.Scene;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Unified animated background view powered by ThemeAssetProvider & monotonic uptimeMillis().
 * Supports finite 1.6s scene crossfade independent of decorative loop, clamped parallax,
 * customizable theme scrims, and unified atmospheric particle modes.
 */
public class ThemeBackgroundView extends View {
    private static final class Particle {
        float x, y, size, speed;
        double phase;
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dstRect = new RectF();
    private final Path shapePath = new Path();
    private final List<Particle> particles = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService decodeExecutor = Executors.newSingleThreadExecutor();

    private Scene currentScene;
    private Bitmap currentBitmap;
    private Bitmap nextBitmap;
    private boolean isCrossfading = false;
    private long crossfadeStartTime = 0;
    private long loadGeneration = 0;
    private boolean disposed = false;

    private boolean isMotionEnabled = true;
    private boolean isDecorPaused = false;
    private boolean isPaused = false;

    private long animationStartTime = 0;
    private long decorElapsedMs = 0;
    private long lastFrameTime = 0;

    private LinearGradient leftScrim;
    private LinearGradient bottomScrim;
    private int lastW = 0;
    private int lastH = 0;

    private final Runnable frameRunnable = new Runnable() {
        @Override
        public void run() {
            if (!needsFrameLoop()) return;
            invalidate();
            postOnAnimation(this);
        }
    };

    public ThemeBackgroundView(Context context) {
        this(context, null);
    }

    public ThemeBackgroundView(Context context, AttributeSet attrs) {
        super(context, attrs);
        initParticles();
    }

    private void initParticles() {
        particles.clear();
        Random rnd = new Random(2026);
        for (int i = 0; i < 26; i++) {
            Particle p = new Particle();
            p.x = rnd.nextFloat() * 1920f;
            p.y = rnd.nextFloat() * 1080f;
            p.size = 2.6f + rnd.nextFloat() * 4.4f;
            p.speed = 14f + rnd.nextFloat() * 28f;
            p.phase = rnd.nextDouble() * Math.PI * 2.0;
            particles.add(p);
        }
    }

    public void setScene(Scene scene) {
        if (disposed || scene == null) return;
        if (currentScene != null && currentScene.getId().equals(scene.getId()) && currentBitmap != null) {
            return;
        }
        currentScene = scene;
        final long gen = ++loadGeneration;
        final String assetPath = scene.getImageAsset();
        if (assetPath == null || assetPath.isEmpty()) {
            invalidate();
            return;
        }
        if (disposed || decodeExecutor.isShutdown()) return;
        final ua.oktirus.tv.okti.theme.ThemeAssetProvider provider = ActiveTheme.current().assets();
        final int targetW = Math.max(getWidth(), 1280);
        final int targetH = Math.max(getHeight(), 720);
        try {
            decodeExecutor.execute(() -> {
                Bitmap decoded = decodeSceneBitmap(provider, assetPath, targetW, targetH);
                mainHandler.post(() -> {
                    if (disposed || gen != loadGeneration) {
                        if (decoded != null && !decoded.isRecycled()) decoded.recycle();
                        return;
                    }
                    applyNewSceneBitmap(decoded);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    private Bitmap decodeSceneBitmap(ua.oktirus.tv.okti.theme.ThemeAssetProvider provider, String assetPath, int targetW, int targetH) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = provider.openStream(assetPath)) {
                BitmapFactory.decodeStream(is, null, bounds);
            }
            int inSample = 1;
            while (bounds.outWidth / (inSample * 2) >= targetW && bounds.outHeight / (inSample * 2) >= targetH) {
                inSample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = inSample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            try (InputStream is = provider.openStream(assetPath)) {
                return BitmapFactory.decodeStream(is, null, opts);
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void applyNewSceneBitmap(Bitmap bmp) {
        if (bmp == null) return;
        if (currentBitmap == null || !isMotionEnabled) {
            if (currentBitmap != null && currentBitmap != bmp) currentBitmap.recycle();
            if (nextBitmap != null && nextBitmap != bmp) nextBitmap.recycle();
            currentBitmap = bmp;
            nextBitmap = null;
            isCrossfading = false;
            checkAnimationState();
            invalidate();
            return;
        }
        if (nextBitmap != null && nextBitmap != currentBitmap && nextBitmap != bmp) {
            nextBitmap.recycle();
        }
        nextBitmap = bmp;
        isCrossfading = true;
        crossfadeStartTime = SystemClock.uptimeMillis();
        checkAnimationState();
        invalidate();
    }

    public void setMotionEnabled(boolean enabled) {
        this.isMotionEnabled = enabled;
        if (!enabled && isCrossfading) {
            if (nextBitmap != null) {
                if (currentBitmap != null && currentBitmap != nextBitmap) currentBitmap.recycle();
                currentBitmap = nextBitmap;
                nextBitmap = null;
            }
            isCrossfading = false;
        }
        checkAnimationState();
        invalidate();
    }

    public void setDecorPaused(boolean paused) {
        this.isDecorPaused = paused;
        checkAnimationState();
    }

    public void pause() {
        isPaused = true;
        removeCallbacks(frameRunnable);
    }

    public void resume() {
        isPaused = false;
        lastFrameTime = SystemClock.uptimeMillis();
        checkAnimationState();
    }

    private boolean canRenderDecor() {
        return !disposed && !isPaused && !isDecorPaused && isMotionEnabled && isAttachedToWindow() && getVisibility() == VISIBLE;
    }

    private boolean needsFrameLoop() {
        if (disposed || isPaused || !isAttachedToWindow() || getVisibility() != VISIBLE) return false;
        return isCrossfading || canRenderDecor();
    }

    private void checkAnimationState() {
        removeCallbacks(frameRunnable);
        if (needsFrameLoop()) {
            postOnAnimation(frameRunnable);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        checkAnimationState();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(frameRunnable);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) {
            removeCallbacks(frameRunnable);
        } else {
            checkAnimationState();
        }
    }

    public void clearCache() {
        loadGeneration++;
        isCrossfading = false;
        checkAnimationState();
        if (nextBitmap != null && nextBitmap != currentBitmap) {
            nextBitmap.recycle();
        }
        nextBitmap = null;
    }

    public void release() {
        disposed = true;
        loadGeneration++;
        removeCallbacks(frameRunnable);
        mainHandler.removeCallbacksAndMessages(null);
        decodeExecutor.shutdownNow();
        if (nextBitmap != null && nextBitmap != currentBitmap) nextBitmap.recycle();
        nextBitmap = null;
        if (currentBitmap != null) currentBitmap.recycle();
        currentBitmap = null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        ThemePalette pal = ActiveTheme.current().palette();
        long now = SystemClock.uptimeMillis();
        if (animationStartTime == 0) animationStartTime = now;
        if (isMotionEnabled && !isDecorPaused) decorElapsedMs = now - animationStartTime;
        float dt = lastFrameTime > 0 ? (now - lastFrameTime) / 1000f : 0.016f;
        if (dt > 0.05f) dt = 0.05f;
        lastFrameTime = now;

        // 1. Wallpaper layer with finite 1.6s crossfade
        if (isCrossfading && nextBitmap != null) {
            float progress = (now - crossfadeStartTime) / 1600f;
            if (progress >= 1.0f) {
                if (currentBitmap != null && currentBitmap != nextBitmap) currentBitmap.recycle();
                currentBitmap = nextBitmap;
                nextBitmap = null;
                isCrossfading = false;
                if (!canRenderDecor()) removeCallbacks(frameRunnable);
                drawScaledBitmap(canvas, currentBitmap, w, h, 255, decorElapsedMs);
            } else {
                drawScaledBitmap(canvas, currentBitmap, w, h, 255, decorElapsedMs);
                drawScaledBitmap(canvas, nextBitmap, w, h, (int) (progress * 255), decorElapsedMs);
            }
        } else if (currentBitmap != null) {
            drawScaledBitmap(canvas, currentBitmap, w, h, 255, decorElapsedMs);
        } else {
            canvas.drawColor(pal.bg);
        }

        // 2. Theme readability scrims
        boolean konoha = "naruto".equals(ActiveTheme.current().descriptor().id);
        float bottomTop = h * (konoha ? 0.35f : 0.38f);
        if (w != lastW || h != lastH || leftScrim == null) {
            lastW = w;
            lastH = h;
            leftScrim = new LinearGradient(
                    0, 0, w, 0,
                    pal.scrimLeft,
                    new float[]{0.0f, konoha ? 0.31f : 0.32f, konoha ? 0.64f : 0.62f}, Shader.TileMode.CLAMP
            );
            bottomScrim = new LinearGradient(
                    0, h, 0, bottomTop,
                    pal.scrimBottom,
                    new float[]{0.0f, konoha ? 0.37f : 0.36f, 1.0f}, Shader.TileMode.CLAMP
            );
        }
        paint.reset();
        paint.setShader(leftScrim);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(bottomScrim);
        canvas.drawRect(0, bottomTop, w, h, paint);
        paint.setShader(null);

        // 3. Atmospheric particles
        if (isMotionEnabled && currentScene != null && !"none".equals(currentScene.getParticles())) {
            String pMode = currentScene.getParticles();
            int[] pColors = currentScene.getPalette();
            int c1 = pColors != null && pColors.length > 0 ? pColors[0] : pal.accent;
            int c2 = pColors != null && pColors.length > 1 ? pColors[1] : pal.gold;
            paint.setStyle(Paint.Style.FILL);
            double t = decorElapsedMs / 1000.0;

            for (int i = 0; i < particles.size(); i++) {
                Particle p = particles.get(i);
                if (!isDecorPaused) {
                    if ("candle".equals(pMode) || "ember".equals(pMode)) {
                        p.y -= dt * (8f + p.speed * 0.6f);
                        p.x += (float) Math.sin(t * 0.7 + p.phase) * dt * 10f;
                    } else if ("rain".equals(pMode)) {
                        p.x -= p.speed * dt * 2f;
                        p.y += dt * (180f + p.speed * 4f);
                    } else if ("snow".equals(pMode)) {
                        p.x -= p.speed * dt * 1.1f;
                        p.y += dt * (22f + p.speed * 0.6f);
                    } else {
                        p.x -= p.speed * dt * 0.9f;
                        p.y += (float) (Math.sin(t * 0.85 + p.phase) * dt * 12f + dt * 4f);
                    }
                    if (p.x < -20) {
                        p.x = w + 20;
                        p.y = (float) ((p.phase * 0.111 % 1.0) * h);
                    } else if (p.x > w + 20) {
                        p.x = -20;
                    }
                    if (p.y > h + 20) p.y = -20;
                    if (p.y < -20) {
                        p.y = h + 20;
                        p.x = (float) (((p.phase * 0.173) % 1.0) * w);
                    }
                }

                paint.setColor((i % 2 == 0) ? c1 : c2);
                double pulse = 0.25 + Math.sin(t * 1.5 + p.phase) * 0.14;
                paint.setAlpha((int) (Math.max(0.08, Math.min(0.62, pulse)) * 255));

                canvas.save();
                canvas.translate(p.x, p.y);
                if ("rain".equals(pMode)) {
                    canvas.rotate(-10f);
                    canvas.drawRect(0, 0, 1.5f, 10f + p.size, paint);
                } else if ("leaf".equals(pMode) || "petal".equals(pMode) || "owl_feather".equals(pMode)) {
                    float deg = (float) ((Math.sin(t * 1.2 + p.phase) * 38.0) % 360.0);
                    canvas.rotate(deg);
                    shapePath.reset();
                    shapePath.moveTo(-p.size * 1.4f, 0);
                    shapePath.quadTo(0, -p.size * 0.7f, p.size * 1.4f, 0);
                    shapePath.quadTo(0, p.size * 0.7f, -p.size * 1.4f, 0);
                    canvas.drawPath(shapePath, paint);
                } else if ("candle".equals(pMode)) {
                    int baseAlpha = paint.getAlpha();
                    paint.setAlpha(baseAlpha / 3);
                    canvas.drawCircle(0, 0, p.size * 1.45f, paint);
                    paint.setAlpha(baseAlpha);
                    canvas.drawCircle(0, 0, p.size * 0.55f, paint);
                } else {
                    canvas.drawCircle(0, 0, "snow".equals(pMode) ? p.size * 0.85f : p.size * 0.55f, paint);
                }
                canvas.restore();
            }
        }
    }

    private void drawScaledBitmap(Canvas canvas, Bitmap bmp, int w, int h, int alpha, long elapsedMs) {
        if (bmp == null || bmp.isRecycled()) return;
        paint.reset();
        paint.setAlpha(alpha);
        paint.setFilterBitmap(true);

        float scale = Math.max((float) w / bmp.getWidth(), (float) h / bmp.getHeight()) * 1.035f;
        float scaledW = bmp.getWidth() * scale;
        float scaledH = bmp.getHeight() * scale;
        float extra = (scaledW - w) / 2f;
        float parallaxX = isMotionEnabled ? (float) (Math.sin(elapsedMs / 8000.0) * extra * 0.5f) : 0f;
        float left = (w - scaledW) / 2f + parallaxX;
        float top = (h - scaledH) / 2f;

        dstRect.set(left, top, left + scaledW, top + scaledH);
        canvas.drawBitmap(bmp, null, dstRect, paint);
    }
}
