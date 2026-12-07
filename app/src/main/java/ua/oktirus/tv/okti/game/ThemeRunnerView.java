package ua.oktirus.tv.okti.game;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Unified data-driven Canvas runner view for all themes (Naruto, Ghibli, Hogwarts, Builtin, future packs).
 * Identical physics, controls, and adaptive HUD; visuals driven 100% by RunnerConfig + ThemeAssetProvider.
 */
public class ThemeRunnerView extends View {
    private final PreferencesManager prefs;
    private final RunnerConfig config;
    private final RunnerPhysics runner;
    private final RunnerEnvironmentRenderer envRenderer;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService decodeExecutor = Executors.newSingleThreadExecutor();
    private final Map<String, Bitmap> bitmaps = new HashMap<>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Rect srcRect = new Rect();
    private final RectF dstRect = new RectF();
    private final RectF stageRect = new RectF();
    private final RectF pauseBtn = new RectF();
    private final RectF exitBtn = new RectF();
    private final RectF jumpBtn = new RectF();
    private final RectF slideBtn = new RectF();
    private final List<RectF> heroTabs = new ArrayList<>();

    private Runnable onExitListener;
    private Consumer<RunnerCue> cueCallback;
    private Runnable stopSoundsCallback;

    private boolean disposed = false;
    private boolean pausedLifecycle = false;
    private long lastFrameMs = 0;
    private double ambientTime = 0.0;
    private int lastCleared = 0;
    private long loadGen = 0;
    private float scoreLeft, bestLeft, scoreTop;

    private boolean shouldRunLoop() {
        if (disposed || pausedLifecycle || !isAttachedToWindow()) return false;
        if ("running".equals(runner.status)) return true;
        return !"paused".equals(runner.status) && prefs.isMotionEnabled();
    }

    private void ensureLoopRunning() {
        if (!shouldRunLoop()) return;
        lastFrameMs = SystemClock.uptimeMillis();
        removeCallbacks(frameLoop);
        postOnAnimation(frameLoop);
    }

    private final Runnable frameLoop = new Runnable() {
        @Override
        public void run() {
            if (!shouldRunLoop()) return;
            long now = SystemClock.uptimeMillis();
            double dt = lastFrameMs > 0 ? Math.min(0.1, Math.max(0.0, (now - lastFrameMs) / 1000.0)) : 0.016;
            lastFrameMs = now;
            ambientTime += dt;
            if ("running".equals(runner.status)) {
                String prevStatus = runner.status;
                runner.step(dt);
                if (runner.cleared > lastCleared) {
                    lastCleared = runner.cleared;
                    playCue(RunnerCue.POINT);
                }
                if ("over".equals(runner.status) && !"over".equals(prevStatus)) {
                    prefs.setRunnerBest(runner.hero, runner.getScore());
                    playCue(RunnerCue.HIT);
                }
            }
            envRenderer.update(dt, runner);
            invalidate();
            if (shouldRunLoop()) {
                postOnAnimation(this);
            }
        }
    };

    public ThemeRunnerView(Context context, PreferencesManager prefs, RunnerConfig config) {
        super(context);
        this.prefs = prefs;
        this.config = config != null ? config : RunnerConfig.defaultBuiltin();
        String initialHero = prefs.getRunnerHero(this.config.heroes.get(0).id);
        this.runner = new RunnerPhysics(this.config, initialHero, null);
        this.envRenderer = new RunnerEnvironmentRenderer(ActiveTheme.current().descriptor().id, this.config);

        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);

        framePaint.setStyle(Paint.Style.STROKE);
        framePaint.setStrokeWidth(ActiveTheme.dp(context, 1.5f));
        framePaint.setColor(ActiveTheme.current().palette().accent);

        loadStaticBitmaps();
        loadHeroBitmaps(runner.hero);
    }

    public void setOnExitListener(Runnable listener) {
        this.onExitListener = listener;
    }

    public void setSoundCallbacks(Consumer<RunnerCue> onCue, Runnable onStop) {
        this.cueCallback = onCue;
        this.stopSoundsCallback = onStop;
    }

    private void playCue(RunnerCue cue) {
        if (cueCallback != null) cueCallback.accept(cue);
    }

    public RunnerPhysics getPhysics() {
        return runner;
    }

    private void loadStaticBitmaps() {
        if (!config.backdropAsset.isEmpty()) loadBitmapAsync("bg", config.backdropAsset);
        if (!config.groundAsset.isEmpty()) loadBitmapAsync("ground", config.groundAsset);
        loadObstacleBitmaps(config.lowObstacle);
        loadObstacleBitmaps(config.tallObstacle);
        loadObstacleBitmaps(config.aerialObstacle);
    }

    private void loadObstacleBitmaps(RunnerConfig.ObstacleDef def) {
        for (int i = 0; i < def.frames.size(); i++) {
            loadBitmapAsync("obs-" + def.slot + "-" + i, def.frames.get(i));
        }
    }

    private void loadHeroBitmaps(String heroId) {
        RunnerConfig.HeroDef h = config.findHero(heroId);
        if (!h.motionAsset.isEmpty()) loadBitmapAsync("hero-" + h.id + "-motion", h.motionAsset);
        if (!h.slideAsset.isEmpty()) loadBitmapAsync("hero-" + h.id + "-slide", h.slideAsset);
        if (!h.idleAsset.isEmpty()) loadBitmapAsync("hero-" + h.id + "-idle", h.idleAsset);
        if (!h.jumpAsset.isEmpty()) loadBitmapAsync("hero-" + h.id + "-jump", h.jumpAsset);
    }

    private void loadBitmapAsync(String key, String assetPath) {
        if (disposed || decodeExecutor.isShutdown() || bitmaps.containsKey(key) || assetPath == null || assetPath.isEmpty()) return;
        final long gen = loadGen;
        final ua.oktirus.tv.okti.theme.ThemeAssetProvider provider = ActiveTheme.current().assets();
        try {
            decodeExecutor.execute(() -> {
                Bitmap bmp = null;
                try (InputStream is = provider.openStream(assetPath)) {
                    bmp = BitmapFactory.decodeStream(is);
                } catch (Exception ignored) {}
                final Bitmap decoded = bmp;
                final RunnerEnvironmentRenderer.NarutoStrips strips =
                        ("bg".equals(key) && decoded != null && envRenderer.needsNarutoStrips())
                                ? RunnerEnvironmentRenderer.buildNarutoStripsOffThread(decoded)
                                : null;
                mainHandler.post(() -> {
                    if (disposed || gen != loadGen) {
                        if (strips != null) strips.recycleOutputs();
                        if (decoded != null && !decoded.isRecycled()) decoded.recycle();
                        return;
                    }
                    if (decoded != null) {
                        Bitmap prev = bitmaps.put(key, decoded);
                        if (prev != null && prev != decoded && !prev.isRecycled()) prev.recycle();
                        if (strips != null) envRenderer.commitNarutoStrips(strips);
                        invalidate();
                    }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    public void startGame() {
        lastCleared = 0;
        runner.start();
        envRenderer.resetParticles();
        lastFrameMs = SystemClock.uptimeMillis();
        playCue(RunnerCue.START);
        ensureLoopRunning();
        invalidate();
    }

    public void togglePause() {
        if ("running".equals(runner.status)) {
            runner.status = "paused";
            removeCallbacks(frameLoop);
        } else if ("paused".equals(runner.status)) {
            runner.status = "running";
            ensureLoopRunning();
        } else {
            startGame();
            return;
        }
        invalidate();
    }

    public void selectHero(String heroId) {
        if (heroId == null || !canChangeHero()) return;
        String next = config.findHero(heroId).id;
        if (next.equals(runner.hero)) return;
        persistBestIfScored();
        runner.setHero(next);
        resetForSelectedHero();
    }

    public void cycleHero(int delta) {
        if (!canChangeHero() || delta % config.heroes.size() == 0) return;
        persistBestIfScored();
        runner.cycleHero(delta);
        resetForSelectedHero();
    }

    private boolean canChangeHero() {
        return "ready".equals(runner.status) || "over".equals(runner.status);
    }

    private void resetForSelectedHero() {
        if (stopSoundsCallback != null) stopSoundsCallback.run();
        runner.reset();
        lastCleared = 0;
        envRenderer.resetParticles();
        prefs.setRunnerHero(runner.hero);
        loadHeroBitmaps(runner.hero);
        playCue(RunnerCue.HERO);
        invalidate();
    }

    private void persistBestIfScored() {
        int score = runner.getScore();
        if (score > 0) {
            prefs.setRunnerBest(runner.hero, score);
        }
    }

    public void onPauseLifecycle() {
        pausedLifecycle = true;
        removeCallbacks(frameLoop);
        persistBestIfScored();
        if ("running".equals(runner.status)) runner.status = "paused";
        if (stopSoundsCallback != null) stopSoundsCallback.run();
    }

    public void onResumeLifecycle() {
        pausedLifecycle = false;
        lastFrameMs = SystemClock.uptimeMillis();
        ensureLoopRunning();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ensureLoopRunning();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frameLoop);
        super.onDetachedFromWindow();
    }

    public void release() {
        disposed = true;
        loadGen++;
        persistBestIfScored();
        removeCallbacks(frameLoop);
        mainHandler.removeCallbacksAndMessages(null);
        decodeExecutor.shutdownNow();
        if (stopSoundsCallback != null) stopSoundsCallback.run();
        for (Bitmap bmp : bitmaps.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        bitmaps.clear();
        envRenderer.release();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutHud(w, h);
    }

    private void layoutHud(int w, int h) {
        if (w <= 0 || h <= 0) return;
        Context ctx = getContext();
        float inset = ActiveTheme.dp(ctx, 24);
        float gap = ActiveTheme.dp(ctx, 8);
        float right = w - inset;
        float tabY = ActiveTheme.dp(ctx, 52);
        float tabBottom = tabY + ActiveTheme.dp(ctx, 28);
        pauseBtn.set(right - ActiveTheme.dp(ctx, 88), tabY, right, tabBottom);

        heroTabs.clear();
        int n = Math.max(1, config.heroes.size());
        float availTabW = Math.max(0f, pauseBtn.left - inset - (n + 1) * gap);
        float idealTabW = ActiveTheme.dp(ctx, 94);
        float idealTotal = n * idealTabW;
        float tabScale = idealTotal > 0f ? Math.min(1f, availTabW / idealTotal) : 1f;
        float tabW = idealTabW * tabScale;
        float curX = inset;
        for (int i = 0; i < config.heroes.size(); i++) {
            heroTabs.add(new RectF(curX, tabY, curX + tabW, tabBottom));
            curX += tabW + gap;
        }

        float closeSize = ActiveTheme.dp(ctx, 36);
        exitBtn.set(right - closeSize, ActiveTheme.dp(ctx, 8), right, ActiveTheme.dp(ctx, 8) + closeSize);

        float scoreWidth = ActiveTheme.dp(ctx, 78);
        bestLeft = pauseBtn.left - gap - scoreWidth;
        scoreLeft = bestLeft - scoreWidth;
        float tabsRight = heroTabs.isEmpty() ? inset : heroTabs.get(heroTabs.size() - 1).right;
        scoreTop = tabY;
        if (scoreLeft < tabsRight + gap) {
            scoreLeft = inset;
            bestLeft = scoreLeft + scoreWidth;
            scoreTop = tabBottom + gap;
        }
        float headerBottom = Math.max(tabBottom, scoreTop + ActiveTheme.dp(ctx, 31));

        float footBottom = h - ActiveTheme.dp(ctx, 12);
        float footTop = footBottom - ActiveTheme.dp(ctx, 28);
        float actionWidth = ActiveTheme.dp(ctx, 86);
        jumpBtn.set(right - actionWidth, footTop, right, footBottom);
        slideBtn.set(jumpBtn.left - gap - actionWidth, footTop, jumpBtn.left - gap, footBottom);

        float top = headerBottom + gap;
        float availH = Math.max(0f, footTop - gap - top);
        float stageWidth = Math.max(0f, Math.min(w - 2 * inset, availH * (float) (RunnerPhysics.W / RunnerPhysics.H)));
        float stageHeight = stageWidth * (float) (RunnerPhysics.H / RunnerPhysics.W);
        float stageLeft = (w - stageWidth) / 2f;
        float stageTop = top + (availH - stageHeight) / 2f;
        stageRect.set(stageLeft, stageTop, stageLeft + stageWidth, stageTop + stageHeight);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.getRepeatCount() == 0 && onExitListener != null) onExitListener.run();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.getRepeatCount() == 0) togglePause();
            return true;
        }
        if (event.getRepeatCount() > 0) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    || keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    || keyCode == KeyEvent.KEYCODE_P) {
                return true;
            }
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            cycleHero(-1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            cycleHero(1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_P) {
            togglePause();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_SPACE) {
            if (!"running".equals(runner.status)) {
                if ("paused".equals(runner.status)) togglePause();
                else startGame();
            } else if (runner.jump()) {
                playCue(RunnerCue.JUMP);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if ("running".equals(runner.status)) {
                boolean wasDucking = runner.duck > 0.0;
                runner.crouch();
                if (!wasDucking) playCue(RunnerCue.SLIDE);
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            performClick();
            return true;
        }
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            float x = event.getX(), y = event.getY();
            if (exitBtn.contains(x, y)) {
                if (onExitListener != null) onExitListener.run();
                return true;
            }
            if (pauseBtn.contains(x, y)) {
                togglePause();
                return true;
            }
            for (int i = 0; i < heroTabs.size() && i < config.heroes.size(); i++) {
                if (heroTabs.get(i).contains(x, y)) {
                    selectHero(config.heroes.get(i).id);
                    return true;
                }
            }
            if (slideBtn.contains(x, y)) {
                if ("running".equals(runner.status)) {
                    boolean wasDucking = runner.duck > 0.0;
                    runner.crouch();
                    if (!wasDucking) playCue(RunnerCue.SLIDE);
                }
                return true;
            }
            if (jumpBtn.contains(x, y) || stageRect.contains(x, y)) {
                if (!"running".equals(runner.status)) {
                    if ("paused".equals(runner.status)) togglePause();
                    else startGame();
                } else if (runner.jump()) {
                    playCue(RunnerCue.JUMP);
                }
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (stageRect.isEmpty()) layoutHud(w, h);

        ThemePalette pal = ActiveTheme.current().palette();
        canvas.drawColor(pal.bg);

        drawHeader(canvas);
        drawStage(canvas);
        drawFooter(canvas);
    }

    private void drawHeader(Canvas canvas) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        Context ctx = getContext();

        paint.reset();
        paint.setAntiAlias(true);
        paint.setTypeface(theme.getDisplayBold());
        paint.setColor(pal.paper);
        paint.setTextSize(ActiveTheme.dp(ctx, 32));
        canvas.drawText(config.title, ActiveTheme.dp(ctx, 24), ActiveTheme.dp(ctx, 40), paint);

        for (int i = 0; i < heroTabs.size() && i < config.heroes.size(); i++) {
            RunnerConfig.HeroDef h = config.heroes.get(i);
            drawHeroTab(canvas, heroTabs.get(i), h.shortName, h.id.equals(runner.hero));
        }

        paint.reset();
        paint.setAntiAlias(true);
        paint.setTypeface(theme.getUiBold());
        paint.setTextSize(ActiveTheme.dp(ctx, 11));
        paint.setColor(pal.muted);
        float labelBaseline = scoreTop + ActiveTheme.dp(ctx, 10);
        canvas.drawText("Відстань", scoreLeft, labelBaseline, paint);
        canvas.drawText("Рекорд", bestLeft, labelBaseline, paint);

        paint.setTextSize(ActiveTheme.dp(ctx, 18));
        paint.setColor(pal.paper);
        int score = runner.getScore();
        int best = Math.max(score, prefs.getRunnerBest(runner.hero));
        float valueBaseline = scoreTop + ActiveTheme.dp(ctx, 28);
        canvas.drawText(String.format(Locale.ROOT, "%05d", score), scoreLeft, valueBaseline, paint);
        canvas.drawText(String.format(Locale.ROOT, "%05d", best), bestLeft, valueBaseline, paint);

        String pauseLabel = "running".equals(runner.status) ? "Пауза"
                : ("paused".equals(runner.status) ? "Продовжити" : "Старт");
        drawPill(canvas, pauseBtn, pauseLabel, false);

        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(pal.paper);
        paint.setStrokeWidth(2f);
        paint.setStyle(Paint.Style.STROKE);
        float cx = exitBtn.centerX();
        float cy = exitBtn.centerY();
        float s = ActiveTheme.dp(ctx, 6);
        canvas.drawLine(cx - s, cy - s, cx + s, cy + s, paint);
        canvas.drawLine(cx - s, cy + s, cx + s, cy - s, paint);
    }

    private void drawHeroTab(Canvas canvas, RectF rect, String label, boolean active) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        float r = ActiveTheme.dp(getContext(), 10);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(active ? pal.accent : pal.buttonBg);
        canvas.drawRoundRect(rect, r, r, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(active ? pal.paper : Color.argb(90, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
        canvas.drawRoundRect(rect, r, r, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(active ? pal.ink : pal.paper);
        paint.setTypeface(theme.getUiBold());
        paint.setTextSize(ActiveTheme.dp(getContext(), 12));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label, rect.centerX(), rect.top + rect.height() * 0.68f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawPill(Canvas canvas, RectF rect, String label, boolean active) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        float r = ActiveTheme.dp(getContext(), 10);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(active ? pal.buttonFocus : pal.buttonBg);
        canvas.drawRoundRect(rect, r, r, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        paint.setColor(active ? pal.accent : Color.argb(90, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
        canvas.drawRoundRect(rect, r, r, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pal.paper);
        paint.setTypeface(theme.getUi());
        paint.setTextSize(ActiveTheme.dp(getContext(), 11));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label, rect.centerX(), rect.top + rect.height() * 0.66f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawStage(Canvas canvas) {
        if (stageRect.width() <= 1f || stageRect.height() <= 1f) return;
        float radius = ActiveTheme.dp(getContext(), 10);
        clipPath.reset();
        clipPath.addRoundRect(stageRect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);

        canvas.translate(stageRect.left, stageRect.top);
        canvas.scale(stageRect.width() / (float) RunnerPhysics.W, stageRect.height() / (float) RunnerPhysics.H);

        // 1. Living multi-layered backdrop + atmospheric depth (sunbeams, mist, aurora, parallax silhouettes)
        envRenderer.drawBackdropAndAtmosphere(canvas, bitmaps.get("bg"), runner, ambientTime);

        // 2. Organic layered ground / viaduct parapet / hand-painted meadow strip (zero flat cardboard)
        envRenderer.drawGround(canvas, bitmaps.get("ground"), runner, ambientTime);

        // 3. Obstacles with grounded contact shadows
        for (RunnerPhysics.Obstacle o : runner.obstacles) {
            drawObstacle(canvas, o);
        }

        // 4. Hero shadow + sprite
        drawHero(canvas);

        // 5. Dynamic particles (footstep puffs, jump/landing bursts, slide trails), ambient weather, foreground parallax & vignette
        envRenderer.drawForegroundAndEffects(canvas, runner, ambientTime);

        // 6. State overlay (ready / paused / over)
        if (!"running".equals(runner.status)) {
            drawStageOverlay(canvas);
        }

        canvas.restore();
        canvas.drawRoundRect(stageRect, radius, radius, framePaint);
    }

    private void drawObstacle(Canvas canvas, RunnerPhysics.Obstacle o) {
        envRenderer.drawObstacleShadow(canvas, o);
        RunnerConfig.ObstacleDef def = config.obstacleForSlot(o.slot);
        int frameIdx = def.frames.size() > 1 ? ((int) Math.floor(runner.elapsed * 6.0) % def.frames.size()) : 0;
        Bitmap bmp = def.frames.isEmpty() ? null : bitmaps.get("obs-" + o.slot + "-" + frameIdx);

        if (bmp != null && !bmp.isRecycled()) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setFilterBitmap(true);
            dstRect.set((float) o.x - def.padPx, (float) o.y - def.padPx,
                    (float) (o.x + o.w + def.padPx), (float) (o.y + o.h + ("aerial".equals(o.slot) ? def.padPx : 4f)));
            if (Math.abs(def.spinDegPerSec) > 0.1f) {
                canvas.save();
                float deg = (float) ((runner.elapsed * def.spinDegPerSec) % 360.0);
                canvas.rotate(deg, dstRect.centerX(), dstRect.centerY());
                canvas.drawBitmap(bmp, null, dstRect, paint);
                canvas.restore();
            } else {
                canvas.drawBitmap(bmp, null, dstRect, paint);
            }
            return;
        }

        // Detailed multi-layered procedural obstacle (bark-textured cedar log, mokujin stake, beveled shuriken, crystal obelisk)
        envRenderer.drawEnhancedFallbackObstacle(canvas, o, def, runner.elapsed);
    }

    private void drawHero(Canvas canvas) {
        RunnerConfig.HeroDef def = runner.getHeroDef();
        RunnerPhysics.Rect box = runner.box();
        RunnerPhysics.Pose pose = RunnerPhysics.poseFor(runner);
        float hy = (float) (box.y + pose.hop);

        paint.reset();
        paint.setAntiAlias(true);
        float shadowScale = Math.max(0.35f, 1f - (float) (runner.y / 260.0));
        paint.setColor(Color.argb((int) (88 * shadowScale), 0, 0, 0));
        float cx = (float) (box.x + box.w * 0.5);
        float sw = def.shadowWidth * shadowScale;
        dstRect.set(cx - sw, (float) RunnerPhysics.GROUND - 5f, cx + sw, (float) RunnerPhysics.GROUND + 8f);
        canvas.drawOval(dstRect, paint);

        boolean isSlide = "slide".equals(pose.mode);
        if ("pair_2".equals(def.spriteFormat)) {
            boolean fast = "running".equals(runner.status) && (runner.y > 1.0 || runner.duck > 0.0 || (pose.frame % 2 == 1));
            Bitmap bmp = bitmaps.get("hero-" + def.id + (fast ? "-jump" : "-idle"));
            if (bmp == null) bmp = bitmaps.get("hero-" + def.id + "-idle");
            if (bmp != null && !bmp.isRecycled()) {
                float pad = runner.duck > 0.0 ? 8f : 16f;
                dstRect.set((float) box.x - pad, hy - pad, (float) (box.x + box.w + pad), (float) (hy + box.h + 8f));
                paint.setFilterBitmap(true);
                paint.setAlpha(255);
                canvas.drawBitmap(bmp, null, dstRect, paint);
                return;
            }
        } else if ("grid_4x2".equals(def.spriteFormat) || "strip_5x1".equals(def.spriteFormat)
                || "strip_6x1".equals(def.spriteFormat)) {
            Bitmap sheet = bitmaps.get("hero-" + def.id + (isSlide ? "-slide" : "-motion"));
            if (sheet != null && !sheet.isRecycled()) {
                if ("grid_4x2".equals(def.spriteFormat)) {
                    int cols = isSlide ? 2 : 4;
                    int rows = 2;
                    int cellW = sheet.getWidth() / cols;
                    int cellH = sheet.getHeight() / rows;
                    int col = pose.frame % cols;
                    int row = Math.min(rows - 1, pose.frame / cols);
                    srcRect.set(col * cellW, row * cellH, (col + 1) * cellW, (row + 1) * cellH);
                } else {
                    int motionCols = "strip_6x1".equals(def.spriteFormat) ? 6 : 5;
                    int cols = isSlide ? 2 : motionCols;
                    int idx = isSlide
                            ? (pose.frame >= 2 ? 1 : 0)
                            : Math.min(cols - 1, Math.max(0, (motionCols == 5 && pose.frame == 5) ? 0 : pose.frame));
                    int fw = sheet.getWidth() / cols;
                    srcRect.set(idx * fw, 0, (idx + 1) * fw, sheet.getHeight());
                }
                float dw = isSlide ? def.slideDrawW : def.drawW;
                float dh = isSlide ? def.slideDrawH : def.drawH;
                float drawY = (float) (RunnerPhysics.GROUND - runner.y + pose.hop);
                float baseOffset = dh * def.baselineRatio;
                dstRect.set(cx - dw * 0.5f, drawY - baseOffset, cx + dw * 0.5f, drawY + (dh - baseOffset));
                paint.reset();
                paint.setAntiAlias(true);
                paint.setFilterBitmap(true);
                canvas.drawBitmap(sheet, srcRect, dstRect, paint);
                return;
            }
        }

        // Stylized procedural hero (builtin aurora spirit/comet or while sprites load)
        envRenderer.drawBuiltinHero(canvas, runner, def, box, hy, ambientTime);
    }

    private void drawStageOverlay(Canvas canvas) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        // Soft veil so scenic background and hero remain vibrant around the centered plaque
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(Color.argb(74, Color.red(pal.bg), Color.green(pal.bg), Color.blue(pal.bg)));
        canvas.drawRect(0f, 0f, (float) RunnerPhysics.W, (float) RunnerPhysics.H, paint);

        float cardW = 580f;
        float cardH = 292f;
        float cardX = ((float) RunnerPhysics.W - cardW) / 2f;
        float cardY = 122f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(188, Color.red(pal.panelEnd), Color.green(pal.panelEnd), Color.blue(pal.panelEnd)));
        canvas.drawRoundRect(cardX, cardY, cardX + cardW, cardY + cardH, 22f, 22f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(Color.argb(155, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
        canvas.drawRoundRect(cardX, cardY, cardX + cardW, cardY + cardH, 22f, 22f, paint);
        paint.setStyle(Paint.Style.FILL);

        RunnerConfig.HeroDef hero = runner.getHeroDef();
        String sub, title, desc, cta;
        if ("over".equals(runner.status)) {
            sub = hero.name;
            title = config.overTitle;
            desc = "Пройдено: " + runner.getScore() + " м · Рекорд: " + prefs.getRunnerBest(runner.hero) + " м";
            cta = "OK · Спробувати ще";
        } else if ("paused".equals(runner.status)) {
            sub = hero.name;
            title = config.pauseTitle;
            desc = "Натисніть OK або P, щоб продовжити подорож.";
            cta = "OK · Продовжити";
        } else {
            sub = hero.name + (hero.motto.isEmpty() ? "" : " · " + hero.motto);
            title = config.readyTitle;
            desc = config.readyDesc;
            cta = config.readyCta;
        }

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(theme.getUi());
        paint.setColor(pal.gold);
        paint.setTextSize(17f);
        canvas.drawText(sub, (float) RunnerPhysics.W / 2f, 166f, paint);

        paint.setTypeface(theme.getDisplayBold());
        paint.setColor(pal.paper);
        paint.setTextSize(64f);
        paint.setShadowLayer(16f, 0, 3f, 0x99000000);
        canvas.drawText(title, (float) RunnerPhysics.W / 2f, 236f, paint);

        paint.clearShadowLayer();
        paint.setTypeface(theme.getUi());
        paint.setColor(pal.mutedLight);
        paint.setTextSize(15f);
        String[] lines = desc.split("\n");
        for (int i = 0; i < lines.length; i++) {
            canvas.drawText(lines[i], (float) RunnerPhysics.W / 2f, 282f + i * 24f, paint);
        }

        float btnW = 216f, btnH = 46f;
        float bx = ((float) RunnerPhysics.W - btnW) / 2f, by = 342f;
        paint.setColor(pal.accent);
        canvas.drawRoundRect(bx, by, bx + btnW, by + btnH, 14f, 14f, paint);
        paint.setColor(pal.ink);
        paint.setTypeface(theme.getUiBold());
        paint.setTextSize(16f);
        canvas.drawText(cta, (float) RunnerPhysics.W / 2f, by + 29f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawFooter(Canvas canvas) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        paint.reset();
        paint.setAntiAlias(true);
        paint.setTypeface(theme.getUi());
        paint.setColor(pal.muted);
        paint.setTextSize(ActiveTheme.dp(getContext(), 11));
        canvas.drawText(config.footerHint, ActiveTheme.dp(getContext(), 24), jumpBtn.centerY() + ActiveTheme.dp(getContext(), 4), paint);

        drawPill(canvas, slideBtn, "Присісти", false);
        drawPill(canvas, jumpBtn, "Стрибок", false);
    }
}
