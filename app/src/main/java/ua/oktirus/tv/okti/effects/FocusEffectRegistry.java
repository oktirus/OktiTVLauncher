package ua.oktirus.tv.okti.effects;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;

/**
 * Factory mapping theme.json meta.effectDriver to the active FocusEffectDriver implementation.
 * Supports: "builtin", "naruto", "ghibli", "hogwarts", "sprite_aura".
 * Preserves 1:1 per-technique scales, trails, burst flares, mascot hop tracking, and plate preloading.
 */
public final class FocusEffectRegistry {
    private FocusEffectRegistry() {}

    public static FocusEffectDriver create(Context context, String driverId, Runnable onBitmapLoaded) {
        if ("naruto".equals(driverId)) return new NarutoAdapter(context, onBitmapLoaded);
        if ("ghibli".equals(driverId)) return new GhibliAdapter(context, onBitmapLoaded);
        if ("hogwarts".equals(driverId)) return new HogwartsAdapter(context, onBitmapLoaded);
        if ("sprite_aura".equals(driverId)) return new SpriteAuraEffectDriver(onBitmapLoaded);
        return new BuiltinEffectDriver();
    }

    private static final class NarutoAdapter implements FocusEffectDriver {
        private final NarutoTechniqueRenderer renderer;
        private final NarutoTechniqueRenderer.FrogState frog = new NarutoTechniqueRenderer.FrogState();
        private final NarutoTechniqueRenderer.OnBitmapLoadedListener listener;
        private final java.util.List<Runnable> extraListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

        NarutoAdapter(Context ctx, Runnable onLoaded) {
            this.renderer = new NarutoTechniqueRenderer(ctx);
            this.listener = name -> {
                if (onLoaded != null) onLoaded.run();
                for (Runnable r : extraListeners) r.run();
            };
            this.renderer.addOnBitmapLoadedListener(this.listener);
        }

        @Override public void addBitmapLoadedListener(Runnable r) { if (r != null) extraListeners.add(r); }
        @Override public void removeBitmapLoadedListener(Runnable r) { extraListeners.remove(r); }

        @Override
        public boolean isEffectIdle(String effectId, long nowMs) {
            if (!"gamabunta".equals(effectId)) return false;
            if (frog.isJumping) return false;
            return frog.landTime == 0L || (nowMs - frog.landTime) >= 900L;
        }

        @Override
        public float getTechniqueScale(String id) {
            if ("gamabunta".equals(id)) return 1.0f;
            switch (id != null ? id : "") {
                case "summoning":
                case "hiraishin":
                    return 1.40f;
                case "sharingan":
                    return 1.38f;
                case "rasengan":
                case "amaterasu":
                    return 1.36f;
                case "kurama":
                case "fireball":
                    return 1.34f;
                case "chidori":
                case "rasenshuriken":
                    return 1.32f;
                default:
                    return 1.34f;
            }
        }

        @Override
        public boolean isElevatedAboveDock(String effectId) {
            return "gamabunta".equals(effectId);
        }

        @Override
        public void drawEffect(Canvas canvas, String effectId, RectF b, double elapsedSec, boolean motionEnabled) {
            float r = Math.min(b.width(), b.height()) * 0.45f * getTechniqueScale(effectId);
            drawEffect(canvas, effectId, b.centerX(), b.centerY(), r,
                    motionEnabled ? (long) (elapsedSec * 1000.0) : 0L, 0f, motionEnabled);
        }

        @Override
        public void drawEffect(Canvas canvas, String effectId, float cx, float cy, float r,
                               long timeMs, float burstLife, boolean motionEnabled) {
            renderer.drawTechnique(canvas, effectId, cx, cy, r, timeMs, burstLife, !motionEnabled, frog);
        }

        @Override
        public void drawUnderlay(Canvas canvas, String effectId, float cx, float cy, float r) {
            if ("gamabunta".equals(effectId)) {
                renderer.drawGamabuntaLandingSeal(canvas, cx, cy, r);
            }
        }

        @Override
        public void drawTrail(Canvas canvas, String effectId, float ax, float ay, float bx, float by,
                              float life, double timeSec) {
            renderer.drawTrail(canvas, effectId, ax, ay, bx, by, life, timeSec);
        }

        @Override
        public void hopMascotTo(String effectId, float targetCx, float targetCy, float targetR, long nowMs) {
            if ("gamabunta".equals(effectId)) {
                renderer.hopGamabuntaTo(frog, targetCx, targetCy, targetR, nowMs);
            }
        }

        @Override
        public void resetMascotState() {
            frog.isJumping = false;
            frog.landTime = 0L;
        }

        @Override
        public void preloadEffect(String effectId) {
            for (String plate : NarutoTechniqueRenderer.platesFor(effectId)) {
                renderer.ensureBitmap(plate);
            }
        }

        @Override
        public void trimMemoryKeep(String effectId) {
            renderer.trimMemory(NarutoTechniqueRenderer.platesFor(effectId));
        }

        @Override
        public void drawStaticPreview(Canvas canvas, String effectId, RectF b) {
            canvas.save();
            canvas.translate(b.left, b.top);
            renderer.drawStaticPreview(canvas, effectId, Math.max(1, (int) b.width()), Math.max(1, (int) b.height()));
            canvas.restore();
        }

        @Override public void onFocusMoved(String effectId, RectF from, RectF to) {}
        @Override public void clearCache() { renderer.clearCache(); }
        @Override public void release() {
            extraListeners.clear();
            renderer.removeOnBitmapLoadedListener(listener);
            renderer.release();
        }
    }

    private static final class GhibliAdapter implements FocusEffectDriver {
        private final GhibliSpiritRenderer renderer;
        private final GhibliSpiritRenderer.SootState soot = new GhibliSpiritRenderer.SootState();
        private final GhibliSpiritRenderer.OnBitmapLoadedListener listener;
        private final java.util.List<Runnable> extraListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

        GhibliAdapter(Context ctx, Runnable onLoaded) {
            this.renderer = new GhibliSpiritRenderer(ctx);
            this.listener = name -> {
                if (onLoaded != null) onLoaded.run();
                for (Runnable r : extraListeners) r.run();
            };
            this.renderer.addOnBitmapLoadedListener(this.listener);
        }

        @Override public void addBitmapLoadedListener(Runnable r) { if (r != null) extraListeners.add(r); }
        @Override public void removeBitmapLoadedListener(Runnable r) { extraListeners.remove(r); }

        @Override
        public float getTechniqueScale(String id) {
            if ("soot_sprites".equals(id)) return 1.0f;
            if ("calcifer".equals(id) || "kodama".equals(id)) return 1.36f;
            return 1.32f;
        }

        @Override
        public boolean isElevatedAboveDock(String effectId) {
            return "soot_sprites".equals(effectId);
        }

        @Override
        public void drawEffect(Canvas canvas, String effectId, RectF b, double elapsedSec, boolean motionEnabled) {
            float r = Math.min(b.width(), b.height()) * 0.45f * getTechniqueScale(effectId);
            drawEffect(canvas, effectId, b.centerX(), b.centerY(), r,
                    motionEnabled ? (long) (elapsedSec * 1000.0) : 0L, 0f, motionEnabled);
        }

        @Override
        public void drawEffect(Canvas canvas, String effectId, float cx, float cy, float r,
                               long timeMs, float burstLife, boolean motionEnabled) {
            renderer.drawTechnique(canvas, effectId, cx, cy, r, timeMs, burstLife, !motionEnabled, soot);
        }

        @Override
        public void drawUnderlay(Canvas canvas, String effectId, float cx, float cy, float r) {
            if ("soot_sprites".equals(effectId)) {
                renderer.drawSootSelectionRing(canvas, cx, cy, r);
            }
        }

        @Override
        public void drawTrail(Canvas canvas, String effectId, float ax, float ay, float bx, float by,
                              float life, double timeSec) {
            renderer.drawTrail(canvas, effectId, ax, ay, bx, by, life, timeSec);
        }

        @Override
        public void hopMascotTo(String effectId, float targetCx, float targetCy, float targetR, long nowMs) {
            if ("soot_sprites".equals(effectId)) {
                renderer.hopSootTo(soot, targetCx, targetCy, targetR, nowMs);
            }
        }

        @Override
        public void resetMascotState() {
            soot.isJumping = false;
            soot.landTime = 0L;
        }

        @Override
        public void preloadEffect(String effectId) {
            for (String plate : GhibliSpiritRenderer.platesFor(effectId)) {
                renderer.ensureBitmap(plate);
            }
        }

        @Override
        public void trimMemoryKeep(String effectId) {
            renderer.trimMemory(GhibliSpiritRenderer.platesFor(effectId));
        }

        @Override
        public void drawStaticPreview(Canvas canvas, String effectId, RectF b) {
            canvas.save();
            canvas.translate(b.left, b.top);
            renderer.drawStaticPreview(canvas, effectId, Math.max(1, (int) b.width()), Math.max(1, (int) b.height()));
            canvas.restore();
        }

        @Override public void onFocusMoved(String effectId, RectF from, RectF to) {}
        @Override public void clearCache() { renderer.clearCache(); }
        @Override public void release() {
            extraListeners.clear();
            renderer.removeOnBitmapLoadedListener(listener);
            renderer.release();
        }
    }

    private static final class HogwartsAdapter implements FocusEffectDriver {
        private final HogwartsSpellRenderer renderer;
        private final HogwartsSpellRenderer.SnitchState snitch = new HogwartsSpellRenderer.SnitchState();
        private final HogwartsSpellRenderer.OnBitmapLoadedListener listener;
        private final java.util.List<Runnable> extraListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

        HogwartsAdapter(Context ctx, Runnable onLoaded) {
            this.renderer = new HogwartsSpellRenderer(ctx);
            this.listener = name -> {
                if (onLoaded != null) onLoaded.run();
                for (Runnable r : extraListeners) r.run();
            };
            this.renderer.addOnBitmapLoadedListener(this.listener);
        }

        @Override public void addBitmapLoadedListener(Runnable r) { if (r != null) extraListeners.add(r); }
        @Override public void removeBitmapLoadedListener(Runnable r) { extraListeners.remove(r); }

        @Override
        public float getTechniqueScale(String id) {
            if ("golden_snitch".equals(id)) return 1.06f;
            if ("time_turner".equals(id)) return 1.38f;
            if ("patronus".equals(id)) return 1.36f;
            if ("avada_kedavra".equals(id)) return 1.34f;
            return 1.32f;
        }

        @Override
        public boolean isElevatedAboveDock(String effectId) {
            return "golden_snitch".equals(effectId);
        }

        @Override public boolean allowsLongDockHop(String effectId) { return "owl_post".equals(effectId); }

        @Override public boolean tracksIconPerch(String effectId) { return "owl_post".equals(effectId); }

        @Override public void setFlightCeiling(float y) { renderer.setOwlFlightCeiling(y); }

        @Override public boolean usesFocusTrail(String effectId) { return !"owl_post".equals(effectId); }

        @Override
        public void drawEffect(Canvas canvas, String effectId, RectF b, double elapsedSec, boolean motionEnabled) {
            float r = Math.min(b.width(), b.height()) * 0.45f * getTechniqueScale(effectId);
            float y = tracksIconPerch(effectId) ? b.centerY() - 0.72f * r : b.centerY();
            drawEffect(canvas, effectId, b.centerX(), y, r,
                    motionEnabled ? (long) (elapsedSec * 1000.0) : 0L, 0f, motionEnabled);
        }

        @Override
        public void drawEffect(Canvas canvas, String effectId, float cx, float cy, float r,
                               long timeMs, float burstLife, boolean motionEnabled) {
            renderer.drawTechnique(canvas, effectId, cx, cy, r, timeMs, burstLife, !motionEnabled, snitch);
        }

        @Override
        public void drawUnderlay(Canvas canvas, String effectId, float cx, float cy, float r) {
            if ("golden_snitch".equals(effectId)) {
                renderer.drawSnitchSelectionRing(canvas, cx, cy, r);
            }
        }

        @Override
        public void drawTrail(Canvas canvas, String effectId, float ax, float ay, float bx, float by,
                              float life, double timeSec) {
            renderer.drawTrail(canvas, effectId, ax, ay, bx, by, life, timeSec);
        }

        @Override
        public void hopMascotTo(String effectId, float targetCx, float targetCy, float targetR, long nowMs) {
            if ("golden_snitch".equals(effectId)) {
                renderer.hopSnitchTo(snitch, targetCx, targetCy, targetR, nowMs);
            } else if ("owl_post".equals(effectId)) {
                renderer.hopOwlTo(targetCx, targetCy, targetR, nowMs);
            }
        }

        @Override
        public void resetMascotState() {
            snitch.isJumping = false;
            snitch.landTime = 0L;
            snitch.hoverEpochMs = 0L;
            snitch.clearTrail();
            renderer.resetOwl();
        }

        @Override
        public void preloadEffect(String effectId) {
            for (String plate : HogwartsSpellRenderer.platesFor(effectId)) {
                renderer.ensureBitmap(plate);
            }
        }

        @Override
        public void trimMemoryKeep(String effectId) {
            renderer.trimMemory(HogwartsSpellRenderer.platesFor(effectId));
        }

        @Override
        public void drawStaticPreview(Canvas canvas, String effectId, RectF b) {
            canvas.save();
            canvas.translate(b.left, b.top);
            renderer.drawStaticPreview(canvas, effectId, Math.max(1, (int) b.width()), Math.max(1, (int) b.height()));
            canvas.restore();
        }

        @Override public void onFocusMoved(String effectId, RectF from, RectF to) {}
        @Override public void clearCache() { renderer.clearCache(); }
        @Override public void release() {
            extraListeners.clear();
            renderer.removeOnBitmapLoadedListener(listener);
            renderer.release();
        }
    }
}
