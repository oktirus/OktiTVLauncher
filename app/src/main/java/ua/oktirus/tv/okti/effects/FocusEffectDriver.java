package ua.oktirus.tv.okti.effects;

import android.graphics.Canvas;
import android.graphics.RectF;

/**
 * Contract for modular focus-effect drivers (builtin, naruto, ghibli, hogwarts, sprite_aura).
 * All drawing must reuse Paint/Path/Rect objects and respect relative monotonic double time.
 */
public interface FocusEffectDriver {
    float TRAIL_DURATION_SECONDS = 0.45f;

    void drawEffect(Canvas canvas, String effectId, RectF targetBounds, double elapsedSec, boolean motionEnabled);
    void drawStaticPreview(Canvas canvas, String effectId, RectF previewBounds);
    void onFocusMoved(String effectId, RectF fromBounds, RectF toBounds);
    void clearCache();
    void release();

    /** Returns true when this effect renders a mascot/object ABOVE the dock icon rather than an aura behind it. */
    default boolean isElevatedAboveDock(String effectId) {
        return false;
    }

    /** Whether a mascot may travel past intervening cards in the same dock. */
    default boolean allowsLongDockHop(String effectId) { return false; }

    /** Whether the mascot anchors to the artwork's top edge instead of the icon center. */
    default boolean tracksIconPerch(String effectId) { return false; }

    /** Minimum screen-space Y of flight artwork in logical overlay coordinates. */
    default void setFlightCeiling(float y) {}

    /** Whether the overlay should enqueue its independent, decaying focus-to-focus trail. */
    default boolean usesFocusTrail(String effectId) { return true; }

    /** Per-effect radius multiplier relative to emblem base radius (min(w, h) * 0.45f). */
    default float getTechniqueScale(String effectId) {
        return 1.0f;
    }

    /** High-fidelity Home draw hook passing lerped center, scaled radius, relative ms clock, and burst pulse. */
    default void drawEffect(Canvas canvas, String effectId, float cx, float cy, float r,
                            long timeMs, float burstLife, boolean motionEnabled) {
        float half = Math.max(1f, r / 0.45f * 0.5f);
        RectF bounds = new RectF(cx - half, cy - half, cx + half, cy + half);
        drawEffect(canvas, effectId, bounds, timeMs / 1000.0, motionEnabled);
    }

    /** Draws selection ring / summoning seal strictly BEHIND the dock icon for elevated mascots. */
    default void drawUnderlay(Canvas canvas, String effectId, float cx, float cy, float r) {}

    /** Whether the underlay changes while the overlay's effect is animating. */
    default boolean hasAnimatedUnderlay(String effectId) { return false; }

    /** Draws a motion trail between two dock icon centers when focus moves rapidly across cards. */
    default void drawTrail(Canvas canvas, String effectId, float ax, float ay, float bx, float by,
                           float life, double timeSec) {}

    /** Provides the icon radius for trails whose artwork follows the dock layout. */
    default void drawTrail(Canvas canvas, String effectId, float ax, float ay, float bx, float by,
                           float radius, float life, double timeSec) {
        drawTrail(canvas, effectId, ax, ay, bx, by, life, timeSec);
    }

    /** Triggers a layout-safe mascot hop from its current resting position to the new adjacent card. */
    default void hopMascotTo(String effectId, float targetCx, float targetCy, float targetR, long nowMs) {}

    /** Resets mascot hop tracking on pause, technique change, or non-adjacent jump. */
    default void resetMascotState() {}

    /** Eagerly schedules async decode for the active effect's raster plates. */
    default void preloadEffect(String effectId) {}

    /** Releases cached raster plates for techniques other than effectId. */
    default void trimMemoryKeep(String effectId) {}

    /** Registers/unregisters an additional UI callback when async plates finish decoding (e.g. EffectsPanel). */
    default void addBitmapLoadedListener(Runnable listener) {}
    default void removeBitmapLoadedListener(Runnable listener) {}

    /** Returns true when this effect is completely stationary at timeMs and needs no continuous 60 FPS redraw. */
    default boolean isEffectIdle(String effectId, long nowMs) {
        return false;
    }
}
