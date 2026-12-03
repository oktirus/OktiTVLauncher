package ua.oktirus.tv.okti.effects;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;

import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.Technique;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemeAssetProvider;

import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Generic data-driven focus effect driver ("sprite_aura") for future theme packs
 * without needing a Core APK code update. Draws pulsing accent rings plus optional
 * effects/effect-<id>.webp sprite plate decoded asynchronously off the UI thread.
 */
public final class SpriteAuraEffectDriver implements FocusEffectDriver {
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF ringRect = new RectF();
    private final RectF spriteRect = new RectF();
    private final RectF previewInnerRect = new RectF();
    private final RectF drawBoundsRect = new RectF();
    private final Map<String, Bitmap> plates = new HashMap<>();
    private final Set<String> loadingPlates = new HashSet<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService decodeExecutor = Executors.newSingleThreadExecutor();
    private final Runnable onBitmapLoaded;
    private final List<Runnable> extraListeners = new CopyOnWriteArrayList<>();
    private volatile boolean disposed = false;

    public SpriteAuraEffectDriver() {
        this(null);
    }

    public SpriteAuraEffectDriver(Runnable onBitmapLoaded) {
        this.onBitmapLoaded = onBitmapLoaded;
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    @Override
    public void addBitmapLoadedListener(Runnable listener) {
        if (listener != null) extraListeners.add(listener);
    }

    @Override
    public void removeBitmapLoadedListener(Runnable listener) {
        extraListeners.remove(listener);
    }

    @Override
    public void preloadEffect(String effectId) {
        if (effectId != null && !effectId.isEmpty()) requestPlateAsync(effectId);
    }

    private Bitmap getPlateOrRequestAsync(String effectId) {
        if (effectId == null || effectId.isEmpty()) return null;
        if (plates.containsKey(effectId)) return plates.get(effectId);
        requestPlateAsync(effectId);
        return null;
    }

    private void requestPlateAsync(String effectId) {
        if (disposed || plates.containsKey(effectId) || !loadingPlates.add(effectId)) return;
        final ThemeAssetProvider assets = ActiveTheme.current().assets();
        final String path = "effects/effect-" + effectId + ".webp";
        decodeExecutor.execute(() -> {
            Bitmap decoded = null;
            if (!disposed && assets.exists(path)) {
                try (InputStream is = assets.openStream(path)) {
                    decoded = BitmapFactory.decodeStream(is);
                } catch (Exception ignored) {}
            }
            final Bitmap result = decoded;
            mainHandler.post(() -> {
                loadingPlates.remove(effectId);
                if (disposed) {
                    if (result != null && !result.isRecycled()) result.recycle();
                    return;
                }
                Bitmap existing = plates.get(effectId);
                if (existing != null && !existing.isRecycled()) {
                    if (result != null && result != existing && !result.isRecycled()) result.recycle();
                    return;
                }
                plates.put(effectId, result);
                if (result != null) {
                    if (onBitmapLoaded != null) onBitmapLoaded.run();
                    for (Runnable listener : extraListeners) listener.run();
                }
            });
        });
    }

    @Override
    public void drawEffect(Canvas canvas, String effectId, float cx, float cy, float r,
                           long timeMs, float burstLife, boolean motionEnabled) {
        float half = Math.max(1f, r / 0.45f * 0.5f);
        drawBoundsRect.set(cx - half, cy - half, cx + half, cy + half);
        drawEffect(canvas, effectId, drawBoundsRect, timeMs / 1000.0, motionEnabled);
    }

    @Override
    public void drawEffect(Canvas canvas, String effectId, RectF targetBounds, double elapsedSec, boolean motionEnabled) {
        if (targetBounds == null || targetBounds.isEmpty()) return;
        Technique tech = CatalogData.findTechnique(effectId);
        int color = tech != null ? tech.getAccentColor() : ActiveTheme.current().palette().accent;
        double pulse = motionEnabled ? (0.5 + 0.5 * Math.sin(elapsedSec * 2.8)) : 0.7;
        float radius = Math.min(targetBounds.width(), targetBounds.height()) * 0.16f;

        for (int layer = 3; layer >= 1; layer--) {
            float expand = 2f + layer * 4f;
            ringRect.set(targetBounds.left - expand, targetBounds.top - expand,
                    targetBounds.right + expand, targetBounds.bottom + expand);
            strokePaint.setColor(color);
            strokePaint.setStrokeWidth(3f + layer * 2f);
            strokePaint.setAlpha((int) ((28 + pulse * 26) / layer));
            canvas.drawRoundRect(ringRect, radius + expand * 0.4f, radius + expand * 0.4f, strokePaint);
        }

        Bitmap plate = getPlateOrRequestAsync(effectId);
        if (plate != null && !plate.isRecycled()) {
            float size = Math.min(targetBounds.width(), targetBounds.height()) * 0.46f;
            float bob = motionEnabled ? (float) (Math.sin(elapsedSec * 2.4) * 4.0) : 0f;
            float cx = targetBounds.right - size * 0.35f;
            float cy = targetBounds.top + size * 0.25f + bob;
            spriteRect.set(cx - size * 0.5f, cy - size * 0.5f, cx + size * 0.5f, cy + size * 0.5f);
            bitmapPaint.setAlpha(235);
            canvas.drawBitmap(plate, null, spriteRect, bitmapPaint);
        }
    }

    @Override
    public void drawStaticPreview(Canvas canvas, String effectId, RectF previewBounds) {
        if (previewBounds == null || previewBounds.isEmpty()) return;
        float ix = previewBounds.width() * 0.22f;
        float iy = previewBounds.height() * 0.22f;
        previewInnerRect.set(
                previewBounds.left + ix, previewBounds.top + iy,
                previewBounds.right - ix, previewBounds.bottom - iy);
        drawEffect(canvas, effectId, previewInnerRect, 1.0, false);
    }

    @Override
    public void onFocusMoved(String effectId, RectF fromBounds, RectF toBounds) {}

    @Override
    public void clearCache() {
        for (Bitmap bmp : plates.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        plates.clear();
        loadingPlates.clear();
    }

    @Override
    public void release() {
        disposed = true;
        extraListeners.clear();
        mainHandler.removeCallbacksAndMessages(null);
        decodeExecutor.shutdownNow();
        clearCache();
    }
}
