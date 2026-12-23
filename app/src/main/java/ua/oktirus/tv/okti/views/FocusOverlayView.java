package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import ua.oktirus.tv.okti.effects.BuiltinEffectDriver;
import ua.oktirus.tv.okti.effects.FocusEffectDriver;
import ua.oktirus.tv.okti.effects.FocusEffectRegistry;
import ua.oktirus.tv.okti.theme.ActiveTheme;

import java.util.ArrayList;
import java.util.List;

/**
 * 1:1 Home focus effect overlay combining the exact runtime mechanics of ChakraFocusView,
 * SpiritFocusView, and SpellFocusView:
 * - Centered strictly on the focused dock emblem (ImageView)
 * - Per-technique radius scaling + smooth 0.35f center/radius lerp & 0.25f alpha fade
 * - Motion trails between cards (up to 6 active trails, 0.45s life)
 * - Focus arrival & app launch burst flares (burstLife)
 * - Layout-safe nearby mascot hop tracking (Gamabunta, Soot Sprites, Golden Snitch)
 * - Dynamic Z-elevation (20f above homeShell for mascots, 5f behind homeShell for auras)
 */
public class FocusOverlayView extends View {
    private static final class Trail {
        float ax, ay, bx, by;
        float radius, life;
        String technique;
    }

    private FocusEffectDriver driver;
    private View underlayView;
    private String effectId = "halo_ring";
    private float lastUnderlayCx = -1f;
    private float lastUnderlayCy = -1f;
    private float lastUnderlayR = -1f;
    private boolean lastUnderlayVisible = false;
    private boolean lastUnderlayAnimated = false;
    private boolean lastUnderlayMotion = true;
    private String lastUnderlayEffectId = null;
    private View targetView = null;
    private ViewGroup targetGroup;
    private View lastDrawnMascotTarget = null;
    private float lastMascotTargetX = -1f;
    private float lastMascotTargetY = -1f;

    private final int[] targetLoc = new int[2];
    private final int[] overlayLoc = new int[2];
    private final float[] perchPoint = new float[2];
    private Drawable perchDrawable;
    private float perchTopFraction;
    private final List<Trail> activeTrails = new ArrayList<>();

    private float currentCx = -1f;
    private float currentCy = -1f;
    private float currentR = 0f;
    private float targetCx = -1f;
    private float targetCy = -1f;
    private float targetR = 0f;
    private float currentAlpha = 0f;
    private float burstLife = 0f;

    private boolean motionEnabled = true;
    private boolean paused = false;
    private boolean disposed = false;
    private long startTimeMs = 0L;
    private long lastFrameTimeMs = 0L;
    private long settleUntilMs = 0L;

    private final Runnable frameLoop = new Runnable() {
        @Override
        public void run() {
            if (!canRenderFrames() || !needsAnimation()) return;
            invalidate();
            postOnAnimation(this);
        }
    };

    public FocusOverlayView(Context context) {
        this(context, null);
    }

    public FocusOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClickable(false);
        setFocusable(false);
        String driverId = ActiveTheme.current().descriptor().effectDriver;
        this.driver = FocusEffectRegistry.create(context, driverId, this::postInvalidate);
    }

    /**
     * Creates a lightweight passive underlay View (elevation 5f, strictly BEHIND homeShell's 10f)
     * that renders selection rings & summoning seals BEHIND dock icons while elevated mascots
     * (Golden Snitch, Soot Sprites, Gamabunta) fly IN FRONT at elevation 20f.
     */
    public View createUnderlayView(Context context) {
        if (underlayView == null) {
            underlayView = new View(context) {
                @Override
                protected void onDraw(Canvas canvas) {
                    super.onDraw(canvas);
                    if (disposed || driver == null || !driver.isElevatedAboveDock(effectId)) return;
                    if (currentAlpha > 0.02f && currentCx > 0f && currentCy > 0f && currentR > 0f) {
                        driver.drawUnderlay(canvas, effectId, currentCx, currentCy, currentR);
                    }
                }
            };
            underlayView.setClickable(false);
            underlayView.setFocusable(false);
            underlayView.setElevation(5f);
        }
        return underlayView;
    }

    private void invalidateUnderlay() {
        if (underlayView == null) return;
        boolean vis = !disposed && driver != null && driver.isElevatedAboveDock(effectId)
                && currentAlpha > 0.02f && currentCx > 0f && currentCy > 0f && currentR > 0f;
        long now = startTimeMs > 0L ? (SystemClock.uptimeMillis() - startTimeMs) : 0L;
        boolean animated = vis && motionEnabled && driver.hasAnimatedUnderlay(effectId)
                && !driver.isEffectIdle(effectId, now);
        if (!animated && !lastUnderlayAnimated && vis == lastUnderlayVisible
                && motionEnabled == lastUnderlayMotion
                && (!vis || (Math.abs(currentCx - lastUnderlayCx) < 0.25f
                && Math.abs(currentCy - lastUnderlayCy) < 0.25f
                && Math.abs(currentR - lastUnderlayR) < 0.25f
                && effectId.equals(lastUnderlayEffectId)))) {
            return;
        }
        lastUnderlayVisible = vis;
        lastUnderlayAnimated = animated;
        lastUnderlayMotion = motionEnabled;
        lastUnderlayCx = currentCx;
        lastUnderlayCy = currentCy;
        lastUnderlayR = currentR;
        lastUnderlayEffectId = effectId;
        underlayView.invalidate();
    }

    public void setDriver(FocusEffectDriver newDriver) {
        if (driver != null && driver != newDriver) driver.release();
        driver = newDriver != null ? newDriver : new BuiltinEffectDriver();
        resetMascotTracking();
        updateElevationForEffect();
        driver.preloadEffect(effectId);
        invalidateUnderlay();
        invalidate();
    }

    public FocusEffectDriver getDriver() {
        return driver;
    }

    /** Defines a shared surface for cards distributed across separate rows. */
    public void setTargetGroup(ViewGroup group) {
        targetGroup = group;
    }

    public void setEffectId(String effectId) {
        String next = effectId != null ? effectId : "halo_ring";
        if (!next.equals(this.effectId)) {
            resetMascotTracking();
            activeTrails.clear();
        }
        this.effectId = next;
        settleUntilMs = SystemClock.uptimeMillis() + 320L;
        updateElevationForEffect();
        if (driver != null) driver.preloadEffect(this.effectId);
        syncLoop();
        invalidateUnderlay();
        invalidate();
    }

    public void trimMemoryToCurrentEffect() {
        if (driver != null) driver.trimMemoryKeep(effectId);
    }

    private void updateElevationForEffect() {
        boolean elevated = driver != null && driver.isElevatedAboveDock(effectId);
        setElevation(elevated ? 20f : 5f);
    }

    public void setMotionEnabled(boolean enabled) {
        this.motionEnabled = enabled;
        if (!enabled) {
            activeTrails.clear();
            burstLife = 0f;
            resetMascotTracking();
        }
        syncLoop();
        invalidateUnderlay();
        invalidate();
    }

    public void triggerBurst() {
        this.burstLife = motionEnabled ? 1.0f : 0f;
        syncLoop();
        invalidate();
    }

    /** Tracks the icon emblem inside a dock card (1:1 with ChakraFocusView/SpiritFocusView/SpellFocusView). */
    public void setTargetView(View cardView) {
        if (this.targetView == cardView) return;
        View previousCard = this.targetView;
        this.targetView = cardView;
        this.burstLife = motionEnabled && cardView != null ? 1.0f : 0f;
        this.settleUntilMs = SystemClock.uptimeMillis() + 320L;

        if (cardView != null) {
            View emblem = findEmblemView(cardView);
            if (emblem.getWidth() > 0 && emblem.getHeight() > 0) {
                emblem.getLocationInWindow(targetLoc);
                getLocationInWindow(overlayLoc);
                float left = targetLoc[0] - overlayLoc[0];
                float top = targetLoc[1] - overlayLoc[1];
                float scaledW = emblem.getWidth() * emblem.getScaleX();
                float scaledH = emblem.getHeight() * emblem.getScaleY();
                float newTargetX = left + scaledW / 2f;
                float newTargetY = top + scaledH / 2f;
                float baseR = Math.min(emblem.getWidth(), emblem.getHeight()) * 0.45f;
                float scale = driver != null ? driver.getTechniqueScale(effectId) : 1.0f;
                float newTargetR = baseR * scale;

                if (previousCard != null && currentCx > 0f && currentCy > 0f && motionEnabled) {
                    // Elevated effects snap to the measured icon. Keep successive trail
                    // endpoints accurate even if another D-pad event arrives before onDraw.
                    boolean anchored = driver != null && driver.isElevatedAboveDock(effectId);
                    float fromX = anchored ? targetCx : currentCx;
                    float fromY = anchored ? targetCy : currentCy;
                    float dist = (float) Math.hypot(newTargetX - fromX, newTargetY - fromY);
                    if (dist > 10f && driver != null && driver.usesFocusTrail(effectId)) {
                        Trail t = new Trail();
                        t.ax = fromX;
                        t.ay = fromY;
                        t.bx = newTargetX;
                        t.by = newTargetY;
                        t.radius = newTargetR;
                        t.life = FocusEffectDriver.TRAIL_DURATION_SECONDS;
                        t.technique = effectId;
                        activeTrails.add(t);
                        if (activeTrails.size() > 6) activeTrails.remove(0);
                    }
                } else {
                    currentCx = newTargetX;
                    currentCy = newTargetY;
                    currentR = newTargetR;
                }

                targetCx = newTargetX;
                targetCy = newTargetY;
                targetR = newTargetR;
            }
        }

        syncLoop();
        invalidateUnderlay();
        invalidate();
    }

    /** Explicit bounds setter kept for unit tests and non-view callers. */
    public void setTargetBounds(RectF bounds) {
        if (bounds == null || bounds.isEmpty()) {
            clearTarget();
            return;
        }
        this.targetView = null;
        float baseR = Math.min(bounds.width(), bounds.height()) * 0.45f;
        float scale = driver != null ? driver.getTechniqueScale(effectId) : 1.0f;
        targetCx = bounds.centerX();
        targetCy = bounds.centerY();
        targetR = baseR * scale;
        if (driver != null && driver.tracksIconPerch(effectId)) targetCy -= 0.72f * targetR;
        currentCx = targetCx;
        currentCy = targetCy;
        currentR = targetR;
        currentAlpha = 1.0f;
        syncLoop();
        invalidateUnderlay();
        invalidate();
    }

    public void clearTarget() {
        targetView = null;
        resetMascotTracking();
        activeTrails.clear();
        // A reset owl has no flight state. Drawing the old target during the fade
        // would make it appear seated on the destination after focus has left.
        if (!motionEnabled || (driver != null && driver.tracksIconPerch(effectId))) {
            currentAlpha = 0f;
            burstLife = 0f;
        }
        syncLoop();
        invalidateUnderlay();
        invalidate();
    }

    private void resetMascotTracking() {
        lastDrawnMascotTarget = null;
        perchDrawable = null;
        if (driver != null) driver.resetMascotState();
    }

    private void trackMascotTarget(long nowMs) {
        View previous = lastDrawnMascotTarget;
        if (previous != targetView) {
            float dx = Math.abs(targetCx - lastMascotTargetX);
            float dy = Math.abs(targetCy - lastMascotTargetY);
            boolean sameDock = previous != null && targetView != null
                    && previous.isAttachedToWindow()
                    && (previous.getParent() == targetView.getParent()
                    || (isInTargetGroup(previous) && isInTargetGroup(targetView)));
            boolean nearby = sameDock && ("golden_snitch".equals(effectId)
                    || (driver != null && driver.allowsLongDockHop(effectId))
                    || (dx <= 1.5f * Math.max(previous.getWidth(), targetView.getWidth())
                    && dy <= 1.5f * Math.max(previous.getHeight(), targetView.getHeight())));
            if (nearby && (dx > 10f || dy > 10f) && driver != null) {
                driver.hopMascotTo(effectId, targetCx, targetCy, targetR, nowMs);
            } else {
                resetMascotTracking();
            }
        }
        lastDrawnMascotTarget = targetView;
        lastMascotTargetX = targetCx;
        lastMascotTargetY = targetCy;
    }

    private boolean isInTargetGroup(View view) {
        if (targetGroup == null) return false;
        for (android.view.ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (parent == targetGroup) return true;
        }
        return false;
    }

    private static View findEmblemView(View root) {
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child instanceof ImageView) return child;
            }
            if (vg.getChildCount() > 0) return vg.getChildAt(0);
        }
        return root;
    }

    private float perchY(View emblem, float top) {
        float fallback = targetCy - targetR * 0.72f;
        if (!(emblem instanceof ImageView image)) return fallback;
        Drawable drawable = image.getDrawable();
        if (!(drawable instanceof BitmapDrawable icon) || icon.getBounds().isEmpty()) return fallback;
        if (drawable != perchDrawable) {
            perchDrawable = drawable;
            perchTopFraction = findArtworkTop(icon.getBitmap());
        }
        if (perchTopFraction < 0f) return fallback;
        perchPoint[0] = icon.getBounds().centerX();
        perchPoint[1] = icon.getBounds().top + perchTopFraction * icon.getBounds().height();
        image.getImageMatrix().mapPoints(perchPoint);
        return top + (image.getPaddingTop() + perchPoint[1]) * image.getScaleY();
    }

    private static float findArtworkTop(Bitmap icon) {
        if (icon == null || icon.isRecycled() || icon.getConfig() == Bitmap.Config.HARDWARE) return -1f;
        int width = icon.getWidth();
        int height = icon.getHeight();
        int step = width / 44;
        for (int y = 0; y < height / 2; y++) {
            int opaque = 0;
            for (int dx = -2; dx <= 2; dx++) {
                if ((icon.getPixel(width / 2 + dx * step, y) >>> 24) >= 176) opaque++;
            }
            // Reject tiny detached highlights and let both talons make contact.
            // A pointed crest can be several pixels above the first three-column support.
            if (opaque == 0) continue;
            if (opaque < 3 && ((icon.getPixel(width / 2, y) >>> 24) < 176
                    || (icon.getPixel(width / 2, y + height / 20) >>> 24) < 176)) continue;
            // On a narrow crest the tip belongs between the talons. Probe both inner
            // toes, limiting penetration so a tall spike never reaches the breast.
            int toe = Math.round(width * 0.016f);
            int limit = Math.min(height - 1, y + Math.round(height * 0.026f));
            int contact = y;
            while (contact < limit && ((icon.getPixel(width / 2 - toe, contact) >>> 24) < 176
                    || (icon.getPixel(width / 2 + toe, contact) >>> 24) < 176)) contact++;
            return (contact + height * 0.008f) / height;
        }
        return -1f;
    }

    public void pause() {
        paused = true;
        resetMascotTracking();
        removeCallbacks(frameLoop);
    }

    public void resume() {
        paused = false;
        syncLoop();
        invalidate();
    }

    public void clearCache() {
        if (driver != null) driver.clearCache();
    }

    public void release() {
        disposed = true;
        paused = true;
        activeTrails.clear();
        resetMascotTracking();
        removeCallbacks(frameLoop);
        if (driver != null) driver.release();
    }

    private boolean canRenderFrames() {
        return !disposed && !paused && isAttachedToWindow()
                && getWindowVisibility() == VISIBLE && isShown();
    }

    private boolean hasVisibleTarget() {
        return targetView != null && targetView.isAttachedToWindow() && targetView.isShown();
    }

    private boolean needsAnimation() {
        if (!motionEnabled) return false;
        if (!activeTrails.isEmpty() || burstLife > 0.01f) return true;
        if (!hasVisibleTarget()) return currentAlpha > 0.02f;
        long uptime = SystemClock.uptimeMillis();
        if (uptime < settleUntilMs) return true;
        if (currentAlpha < 0.99f) return true;
        if (Math.abs(targetCx - currentCx) > 0.5f || Math.abs(targetCy - currentCy) > 0.5f || Math.abs(targetR - currentR) > 0.5f) {
            return true;
        }
        long now = startTimeMs > 0L ? (uptime - startTimeMs) : 0L;
        return driver == null || !driver.isEffectIdle(effectId, now);
    }

    private void syncLoop() {
        removeCallbacks(frameLoop);
        if (canRenderFrames() && needsAnimation()) {
            if (startTimeMs == 0L) startTimeMs = SystemClock.uptimeMillis();
            postOnAnimation(frameLoop);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        disposed = false;
        syncLoop();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(frameLoop);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) syncLoop();
        else removeCallbacks(frameLoop);
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) syncLoop();
        else removeCallbacks(frameLoop);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        long uptime = SystemClock.uptimeMillis();
        if (startTimeMs == 0L) startTimeMs = uptime;
        long now = motionEnabled ? uptime - startTimeMs : 0L;
        float dt = lastFrameTimeMs > 0L ? (uptime - lastFrameTimeMs) / 1000f : 0.016f;
        if (dt > 0.05f) dt = 0.05f;
        lastFrameTimeMs = uptime;

        if (burstLife > 0f) {
            burstLife -= dt * 2f;
            if (burstLife < 0f) burstLife = 0f;
        }

        if (driver != null && motionEnabled && !activeTrails.isEmpty()) {
            double timeSec = now / 1000.0;
            for (int i = activeTrails.size() - 1; i >= 0; i--) {
                Trail tr = activeTrails.get(i);
                tr.life -= dt;
                if (tr.life <= 0f) {
                    activeTrails.remove(i);
                } else {
                    driver.drawTrail(canvas, tr.technique, tr.ax, tr.ay, tr.bx, tr.by,
                            tr.radius, tr.life, timeSec);
                }
            }
        }

        boolean visibleTarget = hasVisibleTarget();
        boolean mascotActive = driver != null
                && (driver.isElevatedAboveDock(effectId) || driver.tracksIconPerch(effectId));
        boolean measuredTarget = false;

        if (visibleTarget) {
            View emblem = findEmblemView(targetView);
            if (emblem.getWidth() > 0 && emblem.getHeight() > 0) {
                emblem.getLocationInWindow(targetLoc);
                getLocationInWindow(overlayLoc);
                float left = targetLoc[0] - overlayLoc[0];
                float top = targetLoc[1] - overlayLoc[1];
                float scaledW = emblem.getWidth() * emblem.getScaleX();
                float scaledH = emblem.getHeight() * emblem.getScaleY();
                targetCx = left + scaledW / 2f;
                targetCy = top + scaledH / 2f;
                float baseR = Math.min(emblem.getWidth(), emblem.getHeight()) * 0.45f;
                float scale = driver != null ? driver.getTechniqueScale(effectId) : 1.0f;
                targetR = baseR * scale;
                if (driver != null && driver.tracksIconPerch(effectId)) targetCy = perchY(emblem, top);
                measuredTarget = true;
            }
        }

        if (mascotActive && motionEnabled && driver != null) {
            if (measuredTarget) trackMascotTarget(now);
            else resetMascotTracking();
        }

        if (targetCx > 0f && targetCy > 0f) {
            if (currentCx < 0f || mascotActive || !motionEnabled) {
                currentCx = targetCx;
                currentCy = targetCy;
                currentR = targetR;
            } else {
                currentCx += (targetCx - currentCx) * 0.35f;
                currentCy += (targetCy - currentCy) * 0.35f;
                currentR += (targetR - currentR) * 0.35f;
            }

            float targetAlphaVal = (visibleTarget || (targetView == null && currentAlpha > 0.5f)) ? 1.0f : 0.0f;
            if (motionEnabled && targetView != null) {
                currentAlpha += (targetAlphaVal - currentAlpha) * 0.25f;
            } else if (motionEnabled && !visibleTarget) {
                currentAlpha += (0.0f - currentAlpha) * 0.25f;
            } else {
                currentAlpha = targetAlphaVal;
            }

            if (currentAlpha > 0.02f && driver != null) {
                driver.drawEffect(canvas, effectId, currentCx, currentCy, currentR, now, burstLife, motionEnabled);
            }
        }
        invalidateUnderlay();
    }
}
