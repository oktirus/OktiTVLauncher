package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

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
    private MidnightGarlandRenderer garland;
    private ChristmasStarRenderer christmasStar;
    private FestiveFocusRenderer festive;

    public BuiltinEffectDriver() {
        strokePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.STROKE);
        sparkPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void drawEffect(Canvas canvas, String effectId, RectF targetBounds, double elapsedSec, boolean motionEnabled) {
        if (targetBounds == null || targetBounds.isEmpty()) return;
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
            garland().drawUnderlay(canvas, cx, cy, radius);
            garland().drawRestingLamp(canvas, cx, cy, radius, 0f);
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
        if (FestiveFocusRenderer.supports(effectId)) {
            festive().draw(canvas, effectId, cx, cy, r, timeMs, motionEnabled);
            return;
        }
        if (ChristmasStarRenderer.ID.equals(effectId)) {
            christmasStar().draw(canvas, cx, cy, r, timeMs, motionEnabled);
            return;
        }
        if (MidnightGarlandRenderer.ID.equals(effectId)) {
            garland().drawRestingLamp(canvas, cx, cy, r, motionEnabled ? burstLife : 0f);
            return;
        }
        float half = Math.max(1f, r / 0.45f * 0.5f);
        drawBoundsRect.set(cx - half, cy - half, cx + half, cy + half);
        drawEffect(canvas, effectId, drawBoundsRect, timeMs / 1000.0, motionEnabled);
    }

    @Override
    public void drawStaticPreview(Canvas canvas, String effectId, RectF previewBounds) {
        if (previewBounds == null || previewBounds.isEmpty()) return;
        if (FestiveFocusRenderer.supports(effectId)) {
            festive().drawPreview(canvas, effectId, previewBounds);
            return;
        }
        if (ChristmasStarRenderer.ID.equals(effectId)) {
            christmasStar().drawPreview(canvas, previewBounds);
            return;
        }
        if (MidnightGarlandRenderer.ID.equals(effectId)) {
            garland().drawPreview(canvas, previewBounds);
            return;
        }
        float insetX = previewBounds.width() * 0.24f;
        float insetY = previewBounds.height() * 0.24f;
        previewRect.set(
                previewBounds.left + insetX,
                previewBounds.top + insetY,
                previewBounds.right - insetX,
                previewBounds.bottom - insetY
        );
        drawEffect(canvas, effectId, previewRect, 0.9, false);
    }

    @Override
    public boolean isElevatedAboveDock(String effectId) {
        return MidnightGarlandRenderer.ID.equals(effectId) || ChristmasStarRenderer.ID.equals(effectId)
                || FestiveFocusRenderer.supports(effectId);
    }

    @Override
    public boolean allowsLongDockHop(String effectId) {
        return ChristmasStarRenderer.ID.equals(effectId) || FestiveFocusRenderer.supports(effectId);
    }

    @Override
    public void hopMascotTo(String effectId, float cx, float cy, float radius, long nowMs) {
        if (radius <= 0f) return;
        if (FestiveFocusRenderer.supports(effectId)) {
            festive().hopTo(effectId, cx, cy, radius, nowMs);
        } else if (ChristmasStarRenderer.ID.equals(effectId)) {
            christmasStar().hopTo(cx, cy, radius, nowMs);
        }
    }

    @Override
    public void resetMascotState() {
        if (christmasStar != null) christmasStar.reset();
        if (festive != null) festive.reset();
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
    public void drawTrail(Canvas canvas, String effectId, float ax, float ay, float bx, float by,
                          float radius, float life, double timeSec) {
        if (MidnightGarlandRenderer.ID.equals(effectId) && radius > 0f && life > 0f) {
            float progress = 1f - life / TRAIL_DURATION_SECONDS;
            float opacity = Math.min(1f, life / 0.14f);
            garland().drawTrail(canvas, ax, ay, bx, by, radius, progress, opacity);
        }
    }

    @Override
    public boolean isEffectIdle(String effectId, long nowMs) {
        if (FestiveFocusRenderer.supports(effectId)) return festive().isIdle(effectId, nowMs);
        return MidnightGarlandRenderer.ID.equals(effectId);
    }

    @Override
    public void preloadEffect(String effectId) {
        if (MidnightGarlandRenderer.ID.equals(effectId)) garland();
        else if (ChristmasStarRenderer.ID.equals(effectId)) christmasStar();
        else if (FestiveFocusRenderer.supports(effectId)) festive();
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
    public void clearCache() {}

    @Override
    public void release() {}
}
