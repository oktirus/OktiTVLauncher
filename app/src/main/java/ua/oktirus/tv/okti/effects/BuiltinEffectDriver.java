package ua.oktirus.tv.okti.effects;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.IOException;
import java.io.InputStream;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

/**
 * Lightweight Canvas effects shared by the built-in theme and standalone theme packs.
 */
public final class BuiltinEffectDriver implements FocusEffectDriver {
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ringRect = new RectF();
    private final RectF previewRect = new RectF();
    private final RectF drawBoundsRect = new RectF();
    private final Paint previewPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap previewEmblem;
    private boolean previewLoaded;
    private MidnightGarlandRenderer garland;
    private ChristmasStarRenderer christmasStar;
    private FestiveFocusRenderer festive;
    private BlizzardRenderer blizzard;

    public BuiltinEffectDriver() {
        strokePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.STROKE);
        sparkPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void drawEffect(Canvas canvas, String effectId, RectF targetBounds, double elapsedSec, boolean motionEnabled) {
        if (targetBounds == null || targetBounds.isEmpty()) return;
        if (BlizzardRenderer.ID.equals(effectId)) {
            blizzard().draw(canvas, targetBounds.centerX(), targetBounds.centerY(),
                    Math.min(targetBounds.width(), targetBounds.height()) * 0.45f,
                    motionEnabled ? elapsedSec : 0.0, 0f);
            return;
        }
        if (FestiveFocusRenderer.supports(effectId)) {
            float cx = targetBounds.centerX();
            float cy = targetBounds.centerY();
            float radius = Math.min(targetBounds.width(), targetBounds.height()) * 0.45f;
            festive().drawUnderlay(canvas, effectId, cx, cy, radius);
            festive().draw(canvas, effectId, cx, cy, radius, 0L, false);
            return;
        }
        if (ChristmasStarRenderer.ID.equals(effectId)) {
            float cx = targetBounds.centerX();
            float cy = targetBounds.centerY();
            float radius = Math.min(targetBounds.width(), targetBounds.height()) * 0.45f;
            christmasStar().drawUnderlay(canvas, cx, cy, radius);
            christmasStar().draw(canvas, cx, cy, radius, 0L, false);
            return;
        }
        if (MidnightGarlandRenderer.ID.equals(effectId)) {
            float cx = targetBounds.centerX();
            float cy = targetBounds.centerY();
            float radius = Math.min(targetBounds.width(), targetBounds.height()) * 0.45f;
            garland().drawPreview(canvas, cx, cy, radius);
            return;
        }
        ThemePalette pal = ActiveTheme.current().palette();
        boolean amber = "amber_pulse".equals(effectId);
        int mainColor = amber ? pal.gold : pal.accent;
        int secondaryColor = amber ? Color.parseColor("#ff9d47") : pal.gold;

        double pulse = motionEnabled ? (0.5 + 0.5 * Math.sin(elapsedSec * 2.6)) : 0.65;
        float radius = Math.min(targetBounds.width(), targetBounds.height()) * 0.16f;

        // Soft multi-stroke outer glow (HW-accelerated safe without shadowBlur)
        for (int layer = 3; layer >= 1; layer--) {
            float expand = 2f + layer * 4.5f;
            ringRect.set(targetBounds.left - expand, targetBounds.top - expand,
                    targetBounds.right + expand, targetBounds.bottom + expand);
            glowPaint.setColor(mainColor);
            glowPaint.setStrokeWidth(3.5f + layer * 2.5f);
            int alpha = (int) ((26 + pulse * 24) / layer);
            glowPaint.setAlpha(Math.max(8, Math.min(255, alpha)));
            canvas.drawRoundRect(ringRect, radius + expand * 0.5f, radius + expand * 0.5f, glowPaint);
        }

        // Crisp inner contour
        ringRect.set(targetBounds.left - 2f, targetBounds.top - 2f,
                targetBounds.right + 2f, targetBounds.bottom + 2f);
        strokePaint.setColor(mainColor);
        strokePaint.setStrokeWidth(3.0f);
        strokePaint.setAlpha((int) (200 + pulse * 55));
        canvas.drawRoundRect(ringRect, radius, radius, strokePaint);

        // Orbiting light motes
        float cx = targetBounds.centerX();
        float cy = targetBounds.centerY();
        float rx = targetBounds.width() * 0.56f;
        float ry = targetBounds.height() * 0.56f;
        int count = amber ? 8 : 4;
        double baseAngle = motionEnabled ? (elapsedSec * (amber ? 1.1 : 0.75)) : 0.4;
        for (int i = 0; i < count; i++) {
            double ang = (baseAngle + i * (Math.PI * 2.0 / count)) % (Math.PI * 2.0);
            float px = cx + (float) (Math.cos(ang) * rx);
            float py = cy + (float) (Math.sin(ang) * ry);
            float dotR = amber ? (2.2f + (float) (pulse * 1.4)) : 2.5f;
            sparkPaint.setColor(i % 2 == 0 ? mainColor : secondaryColor);
            sparkPaint.setAlpha((int) (130 + 100 * Math.abs(Math.sin(ang + baseAngle))));
            canvas.drawCircle(px, py, dotR, sparkPaint);
        }
    }

    @Override
    public void drawEffect(Canvas canvas, String effectId, float cx, float cy, float r,
                           long timeMs, float burstLife, boolean motionEnabled) {
        if (BlizzardRenderer.ID.equals(effectId)) {
            blizzard().draw(canvas, cx, cy, r, motionEnabled ? timeMs / 1000.0 : 0.0,
                    motionEnabled ? burstLife : 0f);
            return;
        }
        if (FestiveFocusRenderer.supports(effectId)) {
            festive().draw(canvas, effectId, cx, cy, r, timeMs, motionEnabled);
            return;
        }
        if (ChristmasStarRenderer.ID.equals(effectId)) {
            christmasStar().draw(canvas, cx, cy, r, timeMs, motionEnabled);
            return;
        }
        if (MidnightGarlandRenderer.ID.equals(effectId)) {
            garland().updatePose(cx, cy, r, timeMs, motionEnabled);
            return;
        }
        float half = Math.max(1f, r / 0.45f * 0.5f);
        drawBoundsRect.set(cx - half, cy - half, cx + half, cy + half);
        drawEffect(canvas, effectId, drawBoundsRect, timeMs / 1000.0, motionEnabled);
    }

    @Override
    public void drawStaticPreview(Canvas canvas, String effectId, RectF previewBounds) {
        if (previewBounds == null || previewBounds.isEmpty()) return;
        float radius = Math.min(previewBounds.width() * 0.21f, previewBounds.height() * 0.29f);
        float cx = previewBounds.centerX();
        float cy = previewBounds.centerY() + radius * 0.45f;
        boolean showBlizzard = BlizzardRenderer.ID.equals(effectId);
        boolean showWreath = MidnightGarlandRenderer.ID.equals(effectId);
        if (showBlizzard) blizzard().draw(canvas, cx, cy, radius, 0.0, 0f);
        if (showWreath) garland().drawPreview(canvas, cx, cy, radius);
        ActiveTheme theme = ActiveTheme.currentOrNull();
        if (theme != null && "midnight".equals(theme.descriptor().id)) {
            drawPreviewEmblem(canvas, cx, cy, radius * 0.80f);
        }
        if (showBlizzard || showWreath) return;
        if (FestiveFocusRenderer.supports(effectId)) {
            festive().drawPreview(canvas, effectId, previewBounds);
            return;
        }
        if (ChristmasStarRenderer.ID.equals(effectId)) {
            christmasStar().drawPreview(canvas, previewBounds);
            return;
        }
        previewRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
        drawEffect(canvas, effectId, previewRect, 0.9, false);
    }

    private void drawPreviewEmblem(Canvas canvas, float cx, float cy, float radius) {
        if (!previewLoaded) {
            previewLoaded = true;
            try (InputStream asset = ActiveTheme.current().assets().openStream("icons/icon-smarttube.webp")) {
                previewEmblem = BitmapFactory.decodeStream(asset);
            } catch (IOException ignored) {
                // An external pack with no sample prop can still show the effect.
            }
        }
        if (previewEmblem != null) {
            previewRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
            canvas.drawBitmap(previewEmblem, null, previewRect, previewPaint);
        }
    }

    @Override
    public boolean isElevatedAboveDock(String effectId) {
        return MidnightGarlandRenderer.ID.equals(effectId) || ChristmasStarRenderer.ID.equals(effectId)
                || FestiveFocusRenderer.supports(effectId);
    }

    @Override
    public boolean allowsLongDockHop(String effectId) {
        return MidnightGarlandRenderer.ID.equals(effectId) || ChristmasStarRenderer.ID.equals(effectId)
                || FestiveFocusRenderer.supports(effectId);
    }

    @Override
    public void hopMascotTo(String effectId, float cx, float cy, float radius, long nowMs) {
        if (radius <= 0f) return;
        if (FestiveFocusRenderer.supports(effectId)) {
            festive().hopTo(effectId, cx, cy, radius, nowMs);
        } else if (ChristmasStarRenderer.ID.equals(effectId)) {
            christmasStar().hopTo(cx, cy, radius, nowMs);
        } else if (MidnightGarlandRenderer.ID.equals(effectId)) {
            garland().hopTo(cx, cy, radius, nowMs);
        }
    }

    @Override
    public void resetMascotState() {
        if (christmasStar != null) christmasStar.reset();
        if (festive != null) festive.reset();
        if (garland != null) garland.reset();
    }

    @Override
    public void drawUnderlay(Canvas canvas, String effectId, float cx, float cy, float r) {
        if (FestiveFocusRenderer.supports(effectId)) {
            festive().drawUnderlay(canvas, effectId, cx, cy, r);
        } else if (ChristmasStarRenderer.ID.equals(effectId)) {
            christmasStar().drawUnderlay(canvas, cx, cy, r);
        } else if (MidnightGarlandRenderer.ID.equals(effectId)) {
            garland().drawUnderlay(canvas, cx, cy, r);
        }
    }

    @Override
    public boolean usesFocusTrail(String effectId) {
        return BlizzardRenderer.ID.equals(effectId);
    }

    @Override
    public boolean hasAnimatedUnderlay(String effectId) {
        return MidnightGarlandRenderer.ID.equals(effectId);
    }

    @Override
    public void drawTrail(Canvas canvas, String effectId, float ax, float ay, float bx, float by,
                          float radius, float life, double timeSec) {
        if (BlizzardRenderer.ID.equals(effectId)) {
            blizzard().drawTrail(canvas, ax, ay, bx, by, radius, life);
        }
    }

    @Override
    public boolean isEffectIdle(String effectId, long nowMs) {
        if (FestiveFocusRenderer.supports(effectId)) return festive().isIdle(effectId, nowMs);
        if (ChristmasStarRenderer.ID.equals(effectId)) return false;
        return MidnightGarlandRenderer.ID.equals(effectId)
                && garland().isIdle(nowMs) && !garland().hasAnimatedLights();
    }

    @Override
    public void preloadEffect(String effectId) {
        if (MidnightGarlandRenderer.ID.equals(effectId)) garland();
        else if (ChristmasStarRenderer.ID.equals(effectId)) christmasStar();
        else if (FestiveFocusRenderer.SLEIGH.equals(effectId)) festive().preloadSleigh();
        else if (FestiveFocusRenderer.supports(effectId)) festive();
        else if (BlizzardRenderer.ID.equals(effectId)) blizzard();
    }

    private BlizzardRenderer blizzard() {
        if (blizzard == null) blizzard = new BlizzardRenderer();
        return blizzard;
    }

    private FestiveFocusRenderer festive() {
        if (festive == null) festive = new FestiveFocusRenderer();
        return festive;
    }

    private ChristmasStarRenderer christmasStar() {
        if (christmasStar == null) christmasStar = new ChristmasStarRenderer();
        return christmasStar;
    }

    private MidnightGarlandRenderer garland() {
        if (garland == null) garland = new MidnightGarlandRenderer();
        return garland;
    }

    @Override
    public void onFocusMoved(String effectId, RectF fromBounds, RectF toBounds) {}

    @Override
    public void clearCache() {
        // The render thread may still reference this bitmap from the last display list.
        previewEmblem = null;
        previewLoaded = false;
        if (garland != null) garland.clearTexture();
        if (festive != null) festive.clearTexture();
    }

    @Override
    public void release() {
        clearCache();
    }
}
