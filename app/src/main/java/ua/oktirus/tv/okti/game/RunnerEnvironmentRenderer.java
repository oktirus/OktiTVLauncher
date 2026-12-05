package ua.oktirus.tv.okti.game;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Multi-layered, painterly atmospheric environment, terrain, particle, and foreground parallax
 * renderer for ThemeRunnerView across all worlds (Naruto, Ghibli, Hogwarts, Builtin).
 * Pre-renders organic terrain texture tiles once and performs zero allocations in onDraw().
 */
final class RunnerEnvironmentRenderer {

    enum EnvStyle {
        NARUTO,
        GHIBLI,
        HOGWARTS,
        BUILTIN
    }

    private static final int MAX_PARTICLES = 44;
    private static final float[] SHAFT_MULTS = {1.85f, 1.25f, 0.72f};
    private static final float[] SHAFT_ALPHAS = {0.28f, 0.42f, 0.55f};

    private static final class Particle {
        boolean active;
        float x, y, vx, vy, size, life, maxLife, rot, vrot;
        int color;
        int kind; // 0 = feathered dust puff, 1 = glowing spark/mote, 2 = tumbling leaf/petal
    }

    private final EnvStyle style;
    private final RunnerConfig config;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Particle[] particles = new Particle[MAX_PARTICLES];
    private int nextParticle = 0;

    // Pre-rendered seamless painterly ground tile (used for Builtin, recycled in release())
    private Bitmap proceduralGroundTile;
    // Seamless anime strips extracted directly from konoha-forest.webp pixels (100% style-identical!)
    private Bitmap narutoRoadStrip;
    private Bitmap narutoFgStrip;
    private Bitmap narutoStripSource;

    // Cached shaders (built once for logical 1280x540 world space)
    private final LinearGradient narutoSunbeamGrad;
    private final LinearGradient narutoMistGrad;
    private final LinearGradient ghibliHazeGrad;
    private final LinearGradient hogwartsMistGrad;
    private final LinearGradient hogwartsMoonShaftGrad;
    private final LinearGradient hogwartsBottomFadeGrad;
    private final LinearGradient builtinSkyGrad;
    private final LinearGradient builtinMistGrad;
    private final LinearGradient auroraCyanGrad;
    private final LinearGradient auroraGoldGrad;
    private final LinearGradient topVignetteGrad;
    private final LinearGradient bottomVignetteGrad;
    private final RadialGradient warmTorchGrad;
    private final RadialGradient moonHaloGrad;
    private final RadialGradient coolFogPuffGrad;
    private final RadialGradient warmFogPuffGrad;
    private final RadialGradient dustPuffGrad;
    private final RadialGradient sparkHaloGrad;
    private final RadialGradient heroGlowCyanGrad;
    private final RadialGradient heroGlowGoldGrad;

    private double footstepAccum = 0.0;
    private double prevY = 0.0;
    private boolean prevDuck = false;

    RunnerEnvironmentRenderer(String themeId, RunnerConfig config) {
        this.config = config;
        this.style = resolveStyle(themeId);
        for (int i = 0; i < MAX_PARTICLES; i++) {
            particles[i] = new Particle();
        }

        float ground = (float) RunnerPhysics.GROUND;
        float h = (float) RunnerPhysics.H;

        narutoSunbeamGrad = new LinearGradient(0f, 0f, 160f, ground,
                new int[]{0x38FFE8B0, 0x1CFFD989, 0x00FFD989},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        narutoMistGrad = new LinearGradient(0f, ground - 110f, 0f, ground - 10f,
                new int[]{0x00DCE7CF, 0x26E1ECCD, 0x00ECDCB6},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);

        ghibliHazeGrad = new LinearGradient(0f, ground - 125f, 0f, ground + 12f,
                new int[]{0x00FFF6D8, 0x1CFFF3CB, 0x30F7EBBE},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);

        hogwartsMistGrad = new LinearGradient(0f, ground - 140f, 0f, ground + 24f,
                new int[]{0x008BB4D0, 0x1E9AC2DC, 0x340E1F2E},
                new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP);
        hogwartsMoonShaftGrad = new LinearGradient(0f, 0f, -135f, ground,
                new int[]{0x26CDE8FF, 0x129CC6EA, 0x009CC6EA},
                new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP);
        hogwartsBottomFadeGrad = new LinearGradient(0f, ground, 0f, h,
                new int[]{0x280A141E, 0x6A09121C, 0xB8060D14},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);

        builtinSkyGrad = new LinearGradient(0f, 0f, 0f, ground,
                new int[]{0xFF050B16, 0xFF0A182B, 0xFF132A45, 0xFF1D3B5B},
                new float[]{0f, 0.38f, 0.78f, 1f}, Shader.TileMode.CLAMP);
        builtinMistGrad = new LinearGradient(0f, ground - 135f, 0f, ground + 6f,
                new int[]{0x004A8DB8, 0x1C5BA5CF, 0x4224496D},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
        auroraCyanGrad = new LinearGradient(0f, 75f, 0f, 225f,
                new int[]{0x005BC0EB, 0x445BC0EB, 0x2648E2C2, 0x0048E2C2},
                new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        auroraGoldGrad = new LinearGradient(0f, 115f, 0f, 255f,
                new int[]{0x00F2C576, 0x2AF2C576, 0x1863C7E8, 0x0063C7E8},
                new float[]{0f, 0.38f, 0.74f, 1f}, Shader.TileMode.CLAMP);

        topVignetteGrad = new LinearGradient(0f, 0f, 0f, 58f,
                0x44000000, 0x00000000, Shader.TileMode.CLAMP);
        bottomVignetteGrad = new LinearGradient(0f, h - 46f, 0f, h,
                0x00000000, 0x62000000, Shader.TileMode.CLAMP);

        warmTorchGrad = new RadialGradient(0f, 0f, 56f,
                new int[]{0x74FFC259, 0x34FF9638, 0x00FF9638},
                new float[]{0f, 0.44f, 1f}, Shader.TileMode.CLAMP);
        moonHaloGrad = new RadialGradient(0f, 0f, 120f,
                new int[]{0x48E2F3FF, 0x1C87C8F5, 0x0087C8F5},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
        coolFogPuffGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0x32A8CEE6, 0x1889B4D0, 0x0089B4D0},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
        warmFogPuffGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0x2CF3E7C8, 0x14E5D8B3, 0x00E5D8B3},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
        dustPuffGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0xC8F5E5C6, 0x64D8C19A, 0x00D8C19A},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        sparkHaloGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0xFFEBF8FF, 0x808AD4FF, 0x008AD4FF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        heroGlowCyanGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0x886FD5FF, 0x365BC0EB, 0x005BC0EB},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        heroGlowGoldGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0x88FFD98A, 0x38F2A949, 0x00F2A949},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);

        if (style == EnvStyle.BUILTIN) {
            proceduralGroundTile = buildBuiltinCliffTrailTile();
        }
    }

    static EnvStyle resolveStyle(String themeId) {
        if ("naruto".equals(themeId)) return EnvStyle.NARUTO;
        if ("ghibli".equals(themeId)) return EnvStyle.GHIBLI;
        if ("hogwarts".equals(themeId)) return EnvStyle.HOGWARTS;
        return EnvStyle.BUILTIN;
    }

    void release() {
        if (proceduralGroundTile != null && !proceduralGroundTile.isRecycled()) {
            proceduralGroundTile.recycle();
        }
        proceduralGroundTile = null;
        if (narutoRoadStrip != null && !narutoRoadStrip.isRecycled()) {
            narutoRoadStrip.recycle();
        }
        narutoRoadStrip = null;
        if (narutoFgStrip != null && !narutoFgStrip.isRecycled()) {
            narutoFgStrip.recycle();
        }
        narutoFgStrip = null;
        narutoStripSource = null;
    }

    void resetParticles() {
        for (Particle p : particles) p.active = false;
        footstepAccum = 0.0;
        prevY = 0.0;
        prevDuck = false;
    }

    static final class NarutoStrips {
        final Bitmap source;
        final Bitmap road;
        final Bitmap fg;

        NarutoStrips(Bitmap source, Bitmap road, Bitmap fg) {
            this.source = source;
            this.road = road;
            this.fg = fg;
        }

        void recycleOutputs() {
            if (road != null && !road.isRecycled()) road.recycle();
            if (fg != null && !fg.isRecycled()) fg.recycle();
        }
    }

    boolean needsNarutoStrips() {
        return style == EnvStyle.NARUTO;
    }

    /** Safe off-UI-thread pre-builder invoked on ThemeRunnerView.decodeExecutor when bg finishes decoding. */
    static NarutoStrips buildNarutoStripsOffThread(Bitmap bg) {
        if (bg == null || bg.isRecycled() || bg.getWidth() < 4 || bg.getHeight() < 4) return null;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                && bg.getConfig() == Bitmap.Config.HARDWARE) {
            return null;
        }
        Bitmap road = buildSeamlessAnimeStrip(bg, 408f / 540f, 502f / 540f, 1280, 94, 10, 12);
        Bitmap fg = buildSeamlessAnimeStrip(bg, 480f / 540f, 1.0f, 1280, 60, 16, 0);
        return new NarutoStrips(bg, road, fg);
    }

    void commitNarutoStrips(NarutoStrips strips) {
        if (strips == null) return;
        if (narutoRoadStrip != null && narutoRoadStrip != strips.road && !narutoRoadStrip.isRecycled()) {
            narutoRoadStrip.recycle();
        }
        if (narutoFgStrip != null && narutoFgStrip != strips.fg && !narutoFgStrip.isRecycled()) {
            narutoFgStrip.recycle();
        }
        narutoStripSource = strips.source;
        narutoRoadStrip = strips.road;
        narutoFgStrip = strips.fg;
    }

    /**
     * Fallback sync builder only if strips were not pre-built off-thread (e.g. direct unit test draw).
     */
    private void ensureNarutoStrips(Bitmap bg) {
        if (bg == null || bg.isRecycled() || bg == narutoStripSource) return;
        NarutoStrips built = buildNarutoStripsOffThread(bg);
        if (built != null) commitNarutoStrips(built);
    }

    private static Bitmap buildSeamlessAnimeStrip(Bitmap src, float y0Frac, float y1Frac,
                                                  int outW, int outH, int topFeatherPx, int bottomFeatherPx) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        int sy0 = Math.max(0, Math.min(sh - 2, Math.round(sh * y0Frac)));
        int sy1 = Math.max(sy0 + 2, Math.min(sh, Math.round(sh * y1Frac)));

        // Scale the cropped band to outW x outH first
        Bitmap raw = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(raw);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, new android.graphics.Rect(0, sy0, sw, sy1), new RectF(0f, 0f, outW, outH), p);

        int[] px = new int[outW * outH];
        raw.getPixels(px, 0, outW, 0, 0, outW, outH);
        raw.recycle();

        // Shift by outW/2 and cosine-blend a 180px window across the wrap seam so left & right match seamlessly
        int seamW = 180;
        int half = outW / 2;
        int[] out = new int[outW * outH];
        for (int y = 0; y < outH; y++) {
            float rowAlpha = 1f;
            if (topFeatherPx > 0 && y < topFeatherPx) {
                rowAlpha *= y / (float) topFeatherPx;
            }
            if (bottomFeatherPx > 0 && y >= outH - bottomFeatherPx) {
                rowAlpha *= (outH - 1 - y) / (float) bottomFeatherPx;
            }
            int rowOff = y * outW;
            for (int x = 0; x < outW; x++) {
                int srcX = (x + half) % outW;
                int cA = px[rowOff + srcX];
                int r = (cA >> 16) & 0xFF;
                int g = (cA >> 8) & 0xFF;
                int b = cA & 0xFF;

                // Smooth blend near the center seam (where original x=0 meets x=outW-1)
                int distFromSeam = Math.abs(x - half);
                if (distFromSeam < seamW / 2) {
                    float t = (x - (half - seamW / 2)) / (float) seamW; // 0..1 across seam
                    float blend = 0.5f - 0.5f * (float) Math.cos(t * Math.PI);
                    int altX = (srcX + half) % outW;
                    int cB = px[rowOff + altX];
                    // Cross-fade into seamless interior patch around the wrap boundary
                    float wB = (float) Math.sin(blend * Math.PI) * 0.88f;
                    float wA = 1f - wB;
                    r = Math.round(r * wA + ((cB >> 16) & 0xFF) * wB);
                    g = Math.round(g * wA + ((cB >> 8) & 0xFF) * wB);
                    b = Math.round(b * wA + (cB & 0xFF) * wB);
                }
                int a = Math.max(0, Math.min(255, Math.round(255f * rowAlpha)));
                out[rowOff + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        Bitmap tile = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        tile.setPixels(out, 0, outW, 0, 0, outW, outH);
        return tile;
    }

    /**
     * Pre-renders a rich seamless 1280x110 midnight basalt cliff-edge & crystal-speckled trail for Builtin.
     */
    private static Bitmap buildBuiltinCliffTrailTile() {
        int tw = 1280;
        int th = 110; // top 10px above GROUND, 100px below
        Bitmap bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path pt = new Path();
        float seamY = 10f;

        p.setShader(new LinearGradient(0f, seamY, 0f, th,
                new int[]{0xFF1D3554, 0xFF13253D, 0xFF0A1525, 0xFF060D18},
                new float[]{0f, 0.28f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0f, seamY, tw, th, p);
        p.setShader(null);

        // Layered rocky cliff strata waves
        int[] strata = {0x440D1B2E, 0x3828496E, 0x55070F1B};
        float[] sy = {seamY + 24f, seamY + 50f, seamY + 74f};
        for (int s = 0; s < 3; s++) {
            p.setColor(strata[s]);
            pt.reset();
            pt.moveTo(0f, th);
            for (int x = 0; x <= tw; x += 20) {
                double a = (x / (double) tw) * Math.PI * 2.0;
                float dy = (float) (Math.sin(a * (4 + s) + s) * 6.0 + Math.cos(a * 9 - s) * 2.5);
                pt.lineTo(x, sy[s] + dy);
            }
            pt.lineTo(tw, th);
            pt.close();
            c.drawPath(pt, p);
        }

        // Irregular basalt rocks & subtle glowing cyan crystal veins
        long seed = 91827L;
        for (int i = 0; i < 28; i++) {
            seed = nextRand(seed);
            float cx = (seed & 0xFFFF) / 65535f * tw;
            seed = nextRand(seed);
            float cy = seamY + 18f + ((seed & 0xFFFF) / 65535f) * (th - seamY - 26f);
            float rw = 9f + ((seed >> 8) & 0x7F) / 127f * 16f;
            float rh = 5f + ((seed >> 16) & 0x7F) / 127f * 8f;
            for (int wrapOff = -tw; wrapOff <= tw; wrapOff += tw) {
                float sx = cx + wrapOff;
                if (sx < -32 || sx > tw + 32) continue;
                p.setColor(i % 4 == 0 ? 0xFF223E60 : 0xFF152942);
                buildIrregularStone(pt, sx, cy, rw, rh, seed);
                c.drawPath(pt, p);
                if (i % 5 == 0) {
                    p.setColor(0x665BC0EB);
                    buildIrregularStone(pt, sx - rw * 0.15f, cy - rh * 0.2f, rw * 0.42f, rh * 0.36f, seed ^ 0x33);
                    c.drawPath(pt, p);
                }
            }
        }

        // Soft aurora reflection rim along top trail edge
        p.setShader(new LinearGradient(0f, seamY - 2f, 0f, seamY + 14f,
                new int[]{0x005BC0EB, 0xCC6ED4F7, 0x44F2C576, 0x001D3554},
                new float[]{0f, 0.25f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0f, seamY - 2f, tw, seamY + 14f, p);
        p.setShader(null);

        return bmp;
    }

    private static void buildIrregularStone(Path pt, float cx, float cy, float rx, float ry, long seed) {
        pt.reset();
        int verts = 7;
        for (int k = 0; k < verts; k++) {
            double ang = (k / (double) verts) * Math.PI * 2.0;
            float jitter = 0.78f + (((seed >> (k * 4)) & 0xF) / 15f) * 0.38f;
            float vx = cx + (float) Math.cos(ang) * rx * jitter;
            float vy = cy + (float) Math.sin(ang) * ry * jitter;
            if (k == 0) pt.moveTo(vx, vy);
            else pt.lineTo(vx, vy);
        }
        pt.close();
    }

    private static long nextRand(long s) {
        s ^= (s << 13);
        s ^= (s >>> 7);
        s ^= (s << 17);
        return s & 0x7FFFFFFFL;
    }

    void update(double dt, RunnerPhysics runner) {
        double clampedDt = Math.min(Math.max(dt, 0.0), 0.06);
        boolean running = "running".equals(runner.status);
        float worldSpeed = running ? (float) runner.speed : 0f;

        if (running) {
            RunnerPhysics.Rect box = runner.box();
            float footX = (float) (box.x + box.w * 0.34);
            float groundY = (float) RunnerPhysics.GROUND;

            if (prevY <= 0.5 && runner.y > 0.5) {
                emitBurst(footX + 8f, groundY - 2f, 6, 1.0f);
            }
            if (prevY > 1.5 && runner.y <= 0.5) {
                emitBurst(footX + 10f, groundY - 1f, 8, 1.35f);
            }
            if (!prevDuck && runner.duck > 0.0 && runner.y <= 1.0) {
                emitBurst(footX + 16f, groundY - 3f, 5, 0.9f);
            }

            if (runner.y <= 1.0) {
                footstepAccum += clampedDt * (runner.speed / 360.0);
                double interval = runner.duck > 0.0 ? 0.055 : 0.115;
                while (footstepAccum >= interval) {
                    footstepAccum -= interval;
                    emitFootstep(footX, groundY, runner.duck > 0.0);
                }
            }
            prevY = runner.y;
            prevDuck = runner.duck > 0.0;
        }

        for (Particle p : particles) {
            if (!p.active) continue;
            p.life += (float) clampedDt;
            if (p.life >= p.maxLife) {
                p.active = false;
                continue;
            }
            p.x += (p.vx - worldSpeed * (p.kind == 0 ? 0.42f : 0.28f)) * (float) clampedDt;
            p.y += p.vy * (float) clampedDt;
            if (p.kind == 0) {
                p.vy -= 14f * (float) clampedDt;
                p.size += 12f * (float) clampedDt;
            } else if (p.kind == 2) {
                p.vy += 28f * (float) clampedDt;
                p.rot += p.vrot * (float) clampedDt;
            }
        }
    }

    private void emitFootstep(float x, float groundY, boolean sliding) {
        int kind = (style == EnvStyle.HOGWARTS || style == EnvStyle.BUILTIN) ? 1 : 0;
        int col = kind == 1 ? config.dustColor : mixColor(config.dustColor, 0xFFF3E4C6, 0.3f);
        float vx = sliding ? -120f : -55f;
        float vy = sliding ? -38f : -26f;
        spawnParticle(x, groundY - 3f, vx, vy, sliding ? 7.5f : 6.0f, sliding ? 0.36f : 0.46f, col, kind);
        if (style == EnvStyle.NARUTO && (nextParticle % 3 == 0)) {
            spawnParticle(x + 4f, groundY - 5f, -40f, -58f, 4.5f, 0.66f, 0xFFD9873B, 2);
        } else if (style == EnvStyle.GHIBLI && (nextParticle % 3 == 0)) {
            spawnParticle(x + 4f, groundY - 5f, -35f, -48f, 3.8f, 0.62f, 0xFFA2D674, 2);
        }
    }

    private void emitBurst(float cx, float groundY, int count, float power) {
        int kind = (style == EnvStyle.HOGWARTS || style == EnvStyle.BUILTIN) ? 1 : 0;
        for (int i = 0; i < count; i++) {
            float t = (i / (float) Math.max(1, count - 1)) * 2f - 1f;
            float vx = t * 92f * power - 25f;
            float vy = -(26f + (1f - Math.abs(t)) * 52f) * power;
            int col = (i % 3 == 0 && style == EnvStyle.HOGWARTS) ? 0xFFF2C864 : config.dustColor;
            spawnParticle(cx + t * 12f, groundY - 2f, vx, vy, 6.5f * power, 0.44f + (i % 3) * 0.08f, col, kind);
        }
    }

    private void spawnParticle(float x, float y, float vx, float vy, float size, float maxLife, int color, int kind) {
        Particle p = particles[nextParticle];
        nextParticle = (nextParticle + 1) % MAX_PARTICLES;
        p.active = true;
        p.x = x;
        p.y = y;
        p.vx = vx;
        p.vy = vy;
        p.size = size;
        p.life = 0f;
        p.maxLife = maxLife;
        p.rot = (nextParticle * 37) % 360;
        p.vrot = (nextParticle % 2 == 0 ? 180f : -160f);
        p.color = color;
        p.kind = kind;
    }

    void drawBackdropAndAtmosphere(Canvas canvas, Bitmap bg, RunnerPhysics runner, double animTime) {
        float w = (float) RunnerPhysics.W;
        float h = (float) RunnerPhysics.H;
        float ground = (float) RunnerPhysics.GROUND;
        double dist = runner.distance;

        paint.reset();
        paint.setAntiAlias(true);
        paint.setFilterBitmap(true);

        switch (style) {
            case NARUTO:
                drawNarutoBackdrop(canvas, bg, w, ground, dist, animTime);
                break;
            case GHIBLI:
                drawGhibliBackdrop(canvas, bg, w, ground, dist, animTime);
                break;
            case HOGWARTS:
                drawHogwartsBackdrop(canvas, bg, w, h, ground, dist, animTime);
                break;
            case BUILTIN:
            default:
                drawBuiltinBackdrop(canvas, bg, w, h, ground, dist, animTime);
                break;
        }
    }

    private void drawNarutoBackdrop(Canvas canvas, Bitmap bg, float w, float ground, double dist, double t) {
        float h = (float) RunnerPhysics.H;
        if (bg != null && !bg.isRecycled()) {
            ensureNarutoStrips(bg);
            // Draw konoha-forest.webp at its TRUE 1280x540 aspect ratio (zero squashing, zero fake soil!)
            float swayX = (float) (Math.sin(t * 0.22 + dist * 0.00022) * 14.0);
            float swayY = (float) (Math.sin(t * 0.52) * 1.8);
            rect.set(-18f + swayX, -4f + swayY, w + 18f + swayX, h + 4f + swayY);
            canvas.drawBitmap(bg, null, rect, paint);
        } else {
            paint.setColor(config.stageBgColor);
            canvas.drawRect(0f, 0f, w, h, paint);
        }

        // Soft volumetric golden sunbeams enhancing the anime canopy light
        paint.setShader(narutoSunbeamGrad);
        for (int i = 0; i < 4; i++) {
            float baseX = wrap((float) (170.0 + i * 310.0 - dist * 0.05 - t * 5.0), w + 260f) - 130f;
            float pulse = 0.65f + 0.35f * (float) Math.sin(t * (0.85 + i * 0.22) + i * 1.4);
            drawFeatheredLightShaft(canvas, baseX, 46f + (i % 2) * 18f, 155f, ground, 95f * pulse);
        }
        paint.setShader(null);
        paint.setAlpha(255);

        // Soft warm valley mist above the distant forest treeline
        paint.setShader(narutoMistGrad);
        canvas.drawRect(0f, ground - 110f, w, ground - 12f, paint);
        paint.setShader(null);

        for (int i = 0; i < 4; i++) {
            float mx = wrap((float) (i * 340.0 - dist * 0.14 - t * 8.0), w + 320f) - 160f;
            float my = ground - 52f - (i % 3) * 20f + (float) Math.sin(t * 0.7 + i) * 4f;
            drawFeatheredFogPuff(canvas, mx, my, 145f, 30f, warmFogPuffGrad);
        }
    }

    private void drawGhibliBackdrop(Canvas canvas, Bitmap bg, float w, float ground, double dist, double t) {
        if (bg != null && !bg.isRecycled()) {
            // Preserve true wide panoramic aspect ratio (exact ValleyRunnerView proportion)
            float bgH = ground + 22f;
            float bgW = Math.max(w, bgH * ((float) bg.getWidth() / Math.max(1f, (float) bg.getHeight())));
            float scroll = wrap((float) (dist * 0.22), bgW);
            rect.set(-scroll, 0f, bgW - scroll, bgH);
            canvas.drawBitmap(bg, null, rect, paint);
            rect.set(bgW - scroll - 1.5f, 0f, bgW * 2f - scroll - 1.5f, bgH);
            canvas.drawBitmap(bg, null, rect, paint);
        } else {
            paint.setColor(0xFF5C9BC4);
            canvas.drawRect(0f, 0f, w, ground + 20f, paint);
        }

        // Warm sunlit valley breeze haze near meadow horizon
        paint.setShader(ghibliHazeGrad);
        canvas.drawRect(0f, ground - 125f, w, ground + 12f, paint);
        paint.setShader(null);

        // Delicate translucent wind breeze ribbons in upper sky
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        for (int i = 0; i < 4; i++) {
            float wx = wrap((float) (i * 360.0 - dist * 0.14 - t * 26.0), w + 280f) - 140f;
            float wy = 72f + i * 52f + (float) Math.sin(t * 1.1 + i * 1.7) * 9f;
            paint.setColor(0x2AFFFFFF);
            path.reset();
            path.moveTo(wx, wy);
            path.quadTo(wx + 55f, wy - 10f, wx + 115f, wy);
            path.quadTo(wx + 150f, wy + 7f, wx + 190f, wy - 3f);
            canvas.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);

        // Drifting dandelion spores & sunlit wildflower petals across the alpine valley
        for (int k = 0; k < 14; k++) {
            double speedFactor = 0.34 + (k % 3) * 0.14;
            float px = wrap((float) (k * 139.0 - dist * speedFactor - t * (20.0 + k * 2.6)), w);
            float py = (float) (52.0 + (k * 43) % 300 + Math.sin(t * (1.5 + (k % 3) * 0.4) + k * 1.9) * 14.0);
            paint.setColor(k % 4 == 0 ? 0xFFFFF4C8 : (k % 4 == 1 ? 0xFFFFD8DF : 0xFFFFFFFF));
            paint.setAlpha(138 + (k % 3) * 32);
            float rad = 2.0f + (k % 3) * 1.05f;
            canvas.drawCircle(px, py, rad, paint);
        }
        paint.setAlpha(255);
    }

    private void drawHogwartsBackdrop(Canvas canvas, Bitmap bg, float w, float h, float ground, double dist, double t) {
        if (bg != null && !bg.isRecycled()) {
            // Preserve 35mm photographic Hogwarts castle + viaduct + painted stone parapet
            float bgH = h;
            float bgW = Math.max(w, bgH * ((float) bg.getWidth() / Math.max(1f, (float) bg.getHeight())));
            float scroll = wrap((float) (dist * 0.28), bgW);
            rect.set(-scroll, 0f, bgW - scroll, bgH);
            canvas.drawBitmap(bg, null, rect, paint);
            rect.set(bgW - scroll - 1.5f, 0f, bgW * 2f - scroll - 1.5f, bgH);
            canvas.drawBitmap(bg, null, rect, paint);
        } else {
            paint.setShader(builtinSkyGrad);
            canvas.drawRect(0f, 0f, w, h, paint);
            paint.setShader(null);
        }

        // Feathered volumetric moonlight shafts (zero sharp edges!)
        paint.setShader(hogwartsMoonShaftGrad);
        for (int i = 0; i < 3; i++) {
            float sx = wrap((float) (310.0 + i * 420.0 - dist * 0.08 - t * 5.0), w + 260f) - 90f;
            float pulse = 0.65f + 0.35f * (float) Math.sin(t * (0.7 + i * 0.25) + i * 2.0);
            drawFeatheredLightShaft(canvas, sx, 68f, -135f, ground, 115f * pulse);
        }
        paint.setShader(null);
        paint.setAlpha(255);

        // Twinkling stars high above the castle spires
        for (int i = 0; i < 18; i++) {
            float sx = wrap((float) (i * 83.0 - dist * 0.05), w);
            float sy = 16f + (i * 29) % 140;
            float tw = 0.4f + 0.6f * (float) Math.sin(t * (1.8 + (i % 4) * 0.5) + i * 1.7);
            paint.setColor(i % 4 == 0 ? 0xFFFFEAB5 : 0xFFD9EEFF);
            paint.setAlpha((int) (155 * tw));
            canvas.drawCircle(sx, sy, 1.3f + (i % 2) * 0.8f, paint);
        }
        paint.setAlpha(255);

        // Distant gliding owl silhouettes across the moonlit clouds
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.1f);
        paint.setColor(0x70142230);
        for (int i = 0; i < 2; i++) {
            float ox = wrap((float) (340.0 + i * 620.0 - dist * 0.19 - t * (32.0 + i * 11.0)), w + 120f) - 60f;
            float oy = 96f + i * 62f + (float) Math.sin(t * 2.0 + i * 3.1) * 10f;
            float wing = (float) Math.sin(t * 7.5 + i * 2.2) * 6.5f;
            path.reset();
            path.moveTo(ox - 13f, oy + wing);
            path.quadTo(ox - 6f, oy - 5f, ox, oy);
            path.quadTo(ox + 6f, oy - 5f, ox + 13f, oy + wing);
            canvas.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);

        // Soft volumetric night fog drifting over the viaduct (feathered RadialGradient, zero hard ovals!)
        paint.setShader(hogwartsMistGrad);
        canvas.drawRect(0f, ground - 140f, w, ground + 24f, paint);
        paint.setShader(null);
        for (int i = 0; i < 6; i++) {
            float mx = wrap((float) (i * 265.0 - dist * 0.44 - t * 14.0), w + 340f) - 170f;
            float my = ground - 30f - (i % 3) * 28f;
            drawFeatheredFogPuff(canvas, mx, my, 175f, 38f, coolFogPuffGrad);
        }
    }

    private void drawBuiltinBackdrop(Canvas canvas, Bitmap bg, float w, float h, float ground, double dist, double t) {
        if (bg != null && !bg.isRecycled()) {
            float scroll = wrap((float) (dist * Math.max(0.15f, config.backdropScrollFactor)), w);
            rect.set(-scroll, 0f, w - scroll, h);
            canvas.drawBitmap(bg, null, rect, paint);
            rect.set(w - scroll, 0f, w * 2f - scroll, h);
            canvas.drawBitmap(bg, null, rect, paint);
            return;
        }

        // Rich aurora night sky
        paint.setShader(builtinSkyGrad);
        canvas.drawRect(0f, 0f, w, ground + 6f, paint);
        paint.setShader(null);

        // Twinkling starfield
        for (int i = 0; i < 42; i++) {
            float sx = wrap((float) (i * 37.0 + (i % 5) * 19.0 - dist * 0.04), w);
            float sy = 14f + (i * 37) % 245;
            float tw = 0.35f + 0.65f * (float) Math.sin(t * (1.6 + (i % 5) * 0.45) + i * 2.1);
            paint.setColor(i % 5 == 0 ? 0xFFF7D58A : (i % 3 == 0 ? 0xFF9ADDF7 : 0xFFEAF4FF));
            paint.setAlpha((int) (215 * tw));
            canvas.drawCircle(sx, sy, 1.15f + (i % 3) * 0.6f, paint);
        }
        paint.setAlpha(255);

        // Luminous crescent moon drawn cleanly as an arc Path (zero dark disc artifact!)
        float moonX = 1042f;
        float moonY = 90f;
        canvas.save();
        canvas.translate(moonX, moonY);
        paint.setShader(moonHaloGrad);
        canvas.drawCircle(0f, 0f, 120f, paint);
        paint.setShader(null);
        paint.setColor(0xFFEAF5FF);
        path.reset();
        rect.set(-25f, -25f, 25f, 25f);
        path.arcTo(rect, 55f, 250f, true);
        path.quadTo(-6f, 0f, (float) (25.0 * Math.cos(Math.toRadians(55.0))), (float) (25.0 * Math.sin(Math.toRadians(55.0))));
        path.close();
        canvas.drawPath(path, paint);
        canvas.restore();

        // Soft feathered Aurora Borealis curtains (vertical gradient fade at top & bottom!)
        drawFeatheredAuroraCurtain(canvas, w, 108f, 92f, auroraCyanGrad, dist * 0.05, t * 0.75, 0.0);
        drawFeatheredAuroraCurtain(canvas, w, 145f, 82f, auroraGoldGrad, dist * 0.08, t * 1.05, 2.2);

        // Far mountain range (0.14x parallax) with faint moonlit ridgeline
        paint.setColor(0xFF10233B);
        float farSpan = 420f;
        float farScroll = wrap((float) (dist * 0.14), farSpan);
        path.reset();
        path.moveTo(-farSpan, ground);
        for (int i = -1; i <= 5; i++) {
            float x0 = i * farSpan - farScroll;
            path.lineTo(x0 + 85f, 286f);
            path.lineTo(x0 + 165f, 218f);
            path.lineTo(x0 + 250f, 282f);
            path.lineTo(x0 + 345f, 246f);
            path.lineTo(x0 + farSpan, 314f);
        }
        path.lineTo(w + farSpan, ground);
        path.close();
        canvas.drawPath(path, paint);

        // Subtle moonlit edge on far peaks
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0x3888C9EB);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);

        // Closer dark-navy pine ridge (0.36x parallax)
        paint.setColor(0xFF0A1728);
        float nearSpan = 320f;
        float nearScroll = wrap((float) (dist * 0.36), nearSpan);
        path.reset();
        path.moveTo(-nearSpan, ground);
        for (int i = -1; i <= 6; i++) {
            float x0 = i * nearSpan - nearScroll;
            path.lineTo(x0 + 55f, 352f);
            path.lineTo(x0 + 125f, 324f);
            path.lineTo(x0 + 210f, 360f);
            path.lineTo(x0 + 275f, 338f);
            path.lineTo(x0 + nearSpan, 366f);
        }
        path.lineTo(w + nearSpan, ground);
        path.close();
        canvas.drawPath(path, paint);

        // Stylized pine silhouettes along closer ridge
        for (int i = 0; i < 14; i++) {
            float px = wrap((float) (i * 112.0 - dist * 0.36), w + 120f) - 60f;
            float py = ground - 40f - (i % 3) * 14f;
            float ph = 32f + (i % 3) * 12f;
            path.reset();
            path.moveTo(px, py - ph);
            path.lineTo(px - ph * 0.30f, py + 24f);
            path.lineTo(px + ph * 0.30f, py + 24f);
            path.close();
            canvas.drawPath(path, paint);
        }

        // Smooth horizon mist dissolving naturally into the ridge (zero sharp line!)
        paint.setShader(builtinMistGrad);
        canvas.drawRect(0f, ground - 135f, w, ground + 6f, paint);
        paint.setShader(null);
    }

    private void drawFeatheredLightShaft(Canvas canvas, float topX, float width, float skewX, float ground, float maxAlpha) {
        // 3 nested concentric passes simulate soft volumetric edge falloff without BlurMaskFilter
        for (int k = 0; k < 3; k++) {
            float hw = width * 0.5f * SHAFT_MULTS[k];
            float botHw = hw * 1.65f;
            paint.setAlpha((int) (maxAlpha * SHAFT_ALPHAS[k]));
            path.reset();
            path.moveTo(topX - hw, 0f);
            path.lineTo(topX + hw, 0f);
            path.lineTo(topX + skewX + botHw, ground);
            path.lineTo(topX + skewX - botHw, ground);
            path.close();
            canvas.drawPath(path, paint);
        }
        paint.setAlpha(255);
    }

    private void drawFeatheredFogPuff(Canvas canvas, float cx, float cy, float rx, float ry, RadialGradient grad) {
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(rx, ry);
        paint.setShader(grad);
        canvas.drawCircle(0f, 0f, 1f, paint);
        paint.setShader(null);
        canvas.restore();
    }

    private void drawFeatheredAuroraCurtain(Canvas canvas, float w, float baseY, float height,
                                            LinearGradient grad, double scroll, double t, double phaseOffset) {
        paint.setShader(grad);
        paint.setStyle(Paint.Style.FILL);
        path.reset();
        int steps = 20;
        float stepW = w / steps;
        for (int i = 0; i <= steps; i++) {
            float x = i * stepW;
            float y = baseY + (float) Math.sin((x + scroll) * 0.0062 + t + phaseOffset) * 20f
                    + (float) Math.cos((x - scroll * 0.4) * 0.011 - t * 0.7) * 8f;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        for (int i = steps; i >= 0; i--) {
            float x = i * stepW;
            float y = baseY + height + (float) Math.sin((x + scroll) * 0.0062 + t + phaseOffset + 0.5) * 16f;
            path.lineTo(x, y);
        }
        path.close();
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    void drawGround(Canvas canvas, Bitmap groundBmp, RunnerPhysics runner, double animTime) {
        float w = (float) RunnerPhysics.W;
        float h = (float) RunnerPhysics.H;
        float ground = (float) RunnerPhysics.GROUND;
        double dist = runner.distance;

        paint.reset();
        paint.setAntiAlias(true);
        paint.setFilterBitmap(true);

        if (groundBmp != null && !groundBmp.isRecycled()) {
            // Ghibli hand-painted cutout meadow strip preserved with exact ValleyRunnerView offset
            float gTop = (style == EnvStyle.GHIBLI) ? ground - 44f : ground - 16f;
            float scroll = wrap((float) dist, w);
            rect.set(-scroll, gTop, w - scroll, h);
            canvas.drawBitmap(groundBmp, null, rect, paint);
            rect.set(w - scroll - 1.5f, gTop, w * 2f - scroll - 1.5f, h);
            canvas.drawBitmap(groundBmp, null, rect, paint);
            if (style == EnvStyle.GHIBLI) {
                drawWindGrassTufts(canvas, w, ground, dist, animTime, 0xBB4F8C3C, 0xBB84BE54);
            }
            return;
        }

        if (style == EnvStyle.NARUTO) {
            if (narutoRoadStrip != null && !narutoRoadStrip.isRecycled()) {
                // Scroll the real hand-painted Konoha dirt road from konoha-forest.webp at 1.0x speed!
                float scroll = wrap((float) dist, w);
                float roadTop = 408f;
                float roadBot = 502f;
                rect.set(-scroll, roadTop, w - scroll, roadBot);
                canvas.drawBitmap(narutoRoadStrip, null, rect, paint);
                rect.set(w - scroll - 1.5f, roadTop, w * 2f - scroll - 1.5f, roadBot);
                canvas.drawBitmap(narutoRoadStrip, null, rect, paint);
            }
            return;
        }

        if (style == EnvStyle.HOGWARTS) {
            drawHogwartsViaductOverlay(canvas, w, h, ground, dist, animTime);
            return;
        }

        if (proceduralGroundTile != null && !proceduralGroundTile.isRecycled()) {
            float scroll = wrap((float) dist, w);
            float gTop = ground - 10f;
            rect.set(-scroll, gTop, w - scroll, h);
            canvas.drawBitmap(proceduralGroundTile, null, rect, paint);
            rect.set(w - scroll - 1.5f, gTop, w * 2f - scroll - 1.5f, h);
            canvas.drawBitmap(proceduralGroundTile, null, rect, paint);
            return;
        }

        paint.setColor(config.roadColor);
        canvas.drawRect(0f, ground, w, h, paint);
    }

    /**
     * Preserves the real 35mm photographic stone parapet in hogwarts-skyline.webp while adding
     * crisp 1.0x speed wrought-iron rail parallax, warm flickering castle torches, and golden flight rim.
     */
    private void drawHogwartsViaductOverlay(Canvas canvas, float w, float h, float ground, double dist, double t) {
        // Gentle depth fade so the photographic parapet stays rich and grounded
        paint.setShader(hogwartsBottomFadeGrad);
        canvas.drawRect(0f, ground, w, h, paint);
        paint.setShader(null);

        // Fast-scrolling Gothic wrought-iron rail & flickering medieval torch sconces (1.0x speed)
        float span = 220f;
        float scroll = wrap((float) dist, span);
        paint.setColor(0xC00B141D);
        canvas.drawRect(0f, ground + 3f, w, ground + 6.5f, paint);

        for (int i = -1; i <= 7; i++) {
            float bx = i * span - scroll;
            // Delicate iron balusters
            paint.setColor(0xA60B151F);
            for (int pIdx = 0; pIdx < 4; pIdx++) {
                float px = bx + pIdx * (span / 4f);
                canvas.drawRect(px - 1.4f, ground + 5f, px + 1.4f, ground + 26f, paint);
            }
            // Gothic stone post + warm flickering medieval torch sconce
            paint.setColor(0xD8152330);
            canvas.drawRoundRect(bx - 7f, ground - 2f, bx + 7f, ground + 28f, 2f, 2f, paint);
            paint.setColor(0x559AC2DB);
            canvas.drawRect(bx - 6f, ground - 2f, bx + 6f, ground + 0.5f, paint);

            if ((i & 1) == 0) {
                float tx = bx;
                float ty = ground - 11f;
                float flicker = 0.85f + 0.15f * (float) Math.sin(t * 9.5 + i * 2.3);
                canvas.save();
                canvas.translate(tx, ty);
                canvas.scale(flicker, flicker);
                paint.setShader(warmTorchGrad);
                canvas.drawCircle(0f, 0f, 56f, paint);
                paint.setShader(null);
                canvas.restore();

                paint.setColor(0xFF28201B);
                canvas.drawRect(tx - 2.2f, ground - 9f, tx + 2.2f, ground + 1f, paint);
                paint.setColor(0xFFFFDC7A);
                canvas.drawCircle(tx, ty, 3.4f * flicker, paint);
            }
        }

        // Subtle shimmering golden broom-flight line at GROUND
        paint.setColor(0x5CE6B655);
        canvas.drawRect(0f, ground, w, ground + 2.2f, paint);
    }

    private void drawWindGrassTufts(Canvas canvas, float w, float ground, double dist, double t, int darkCol, int lightCol) {
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 16; i++) {
            float gx = wrap((float) (i * 88.0 - dist * 1.0), w + 90f) - 45f;
            float sway = (float) Math.sin(t * 3.4 + i * 1.1) * 4.2f;
            paint.setColor(i % 2 == 0 ? darkCol : lightCol);
            float bh = 11f + (i % 3) * 4.5f;
            path.reset();
            path.moveTo(gx - 2.6f, ground + 4f);
            path.quadTo(gx + sway * 0.5f, ground - bh * 0.5f, gx + sway + 2.5f, ground - bh);
            path.lineTo(gx + 2.6f, ground + 4f);
            path.close();
            canvas.drawPath(path, paint);
        }
    }

    void drawObstacleShadow(Canvas canvas, RunnerPhysics.Obstacle o) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        float cx = (float) (o.x + o.w * 0.5);
        float ground = (float) RunnerPhysics.GROUND;
        if ("aerial".equals(o.slot)) {
            paint.setColor(0x36000000);
            float hw = (float) (o.w * 0.44);
            rect.set(cx - hw, ground - 3f, cx + hw, ground + 5f);
            canvas.drawOval(rect, paint);
        } else {
            paint.setColor(0x66000000);
            float hw = (float) (o.w * 0.56);
            rect.set(cx - hw, ground - 4f, cx + hw, ground + 8f);
            canvas.drawOval(rect, paint);
        }
    }

    void drawEnhancedFallbackObstacle(Canvas canvas, RunnerPhysics.Obstacle o, RunnerConfig.ObstacleDef def, double elapsed) {
        paint.reset();
        paint.setAntiAlias(true);
        float ox = (float) o.x;
        float oy = (float) o.y;
        float ow = (float) o.w;
        float oh = (float) o.h;

        if ("shuriken".equals(def.fallbackShape)) {
            float cx = ox + ow * 0.5f;
            float cy = oy + oh * 0.5f;
            float rOuter = Math.min(ow, oh) * 0.56f;
            float rInner = rOuter * 0.34f;
            canvas.save();
            canvas.translate(cx, cy);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.2f);
            paint.setColor(style == EnvStyle.BUILTIN ? 0x555BC0EB : 0x55E8F2F4);
            canvas.drawCircle(0f, 0f, rOuter * 0.85f, paint);

            canvas.rotate((float) ((elapsed * Math.max(360f, def.spinDegPerSec)) % 360.0));
            // 4-blade Naruto cel-shaded steel shuriken with crisp dark ink outline
            for (int b = 0; b < 4; b++) {
                canvas.save();
                canvas.rotate(b * 90f);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(style == EnvStyle.BUILTIN ? 0xFF9ADDF7 : 0xFFD9E3E6);
                path.reset();
                path.moveTo(0f, 0f);
                path.lineTo(rOuter, 0f);
                path.lineTo(rInner, -rInner);
                path.close();
                canvas.drawPath(path, paint);

                paint.setColor(style == EnvStyle.BUILTIN ? 0xFF3E8CB3 : 0xFF4B5C63);
                path.reset();
                path.moveTo(0f, 0f);
                path.lineTo(rOuter, 0f);
                path.lineTo(rInner, rInner * 0.72f);
                path.close();
                canvas.drawPath(path, paint);

                if (style == EnvStyle.NARUTO) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(2.1f);
                    paint.setColor(0xFF1B1512);
                    path.reset();
                    path.moveTo(rInner, -rInner);
                    path.lineTo(rOuter, 0f);
                    path.lineTo(rInner, rInner * 0.72f);
                    canvas.drawPath(path, paint);
                }
                canvas.restore();
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(style == EnvStyle.NARUTO ? 0xFF364348 : def.secondaryColor);
            canvas.drawCircle(0f, 0f, rOuter * 0.26f, paint);
            paint.setColor(style == EnvStyle.BUILTIN ? 0xFFF2C576 : 0xFF1B1512);
            canvas.drawCircle(0f, 0f, rOuter * 0.13f, paint);
            canvas.restore();
            return;
        }

        if ("stake".equals(def.fallbackShape)) {
            if (style == EnvStyle.BUILTIN) {
                paint.setColor(0xFF1B3350);
                path.reset();
                path.moveTo(ox + ow * 0.5f, oy);
                path.lineTo(ox + ow - 3f, oy + 18f);
                path.lineTo(ox + ow - 5f, oy + oh);
                path.lineTo(ox + 5f, oy + oh);
                path.lineTo(ox + 3f, oy + 18f);
                path.close();
                canvas.drawPath(path, paint);
                paint.setColor(0xFF2B4D75);
                path.reset();
                path.moveTo(ox + ow * 0.5f, oy);
                path.lineTo(ox + ow * 0.5f, oy + oh);
                path.lineTo(ox + 5f, oy + oh);
                path.lineTo(ox + 3f, oy + 18f);
                path.close();
                canvas.drawPath(path, paint);
                paint.setColor(0xFFE6C273);
                canvas.drawRoundRect(ox + 11f, oy + 26f, ox + ow - 11f, oy + 31f, 2f, 2f, paint);
                canvas.drawRoundRect(ox + 13f, oy + 42f, ox + ow - 13f, oy + 46f, 2f, 2f, paint);
                canvas.drawCircle(ox + ow * 0.5f, oy + 17f, 4f, paint);
                return;
            }
            // Naruto TV-anime cel-shaded mokujin training post (crisp dark ink outlines + 2-tone cel planes)
            float px = ox + 5f;
            float pw = ow - 10f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFA07442);
            canvas.drawRoundRect(px, oy + 4f, px + pw, oy + oh, 5f, 5f, paint);
            // Crisp cel shadow side (right half)
            paint.setColor(0xFF6B4824);
            canvas.drawRoundRect(px + pw * 0.54f, oy + 5f, px + pw, oy + oh, 4f, 4f, paint);
            // Warm sunset top cut
            paint.setColor(0xFFE6C88C);
            rect.set(px + 1f, oy, px + pw - 1f, oy + 10f);
            canvas.drawOval(rect, paint);
            // Inked vertical grain scratches
            paint.setColor(0xFF3E2814);
            canvas.drawRect(px + 6f, oy + 12f, px + 7.6f, oy + oh - 5f, paint);
            canvas.drawRect(px + 13f, oy + 28f, px + 14.6f, oy + oh - 10f, paint);
            // Ink outline around pillar body
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.3f);
            paint.setColor(0xFF1F1610);
            canvas.drawRoundRect(px, oy + 4f, px + pw, oy + oh, 5f, 5f, paint);
            canvas.drawOval(rect, paint);
            // Wrapped straw rope bands with crisp cel shadow + ink outline
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFE8CD90);
            canvas.drawRoundRect(ox + 1f, oy + 16f, ox + ow - 1f, oy + 26f, 4f, 4f, paint);
            canvas.drawRoundRect(ox + 1f, oy + 48f, ox + ow - 1f, oy + 58f, 4f, 4f, paint);
            paint.setColor(0xFFAD8A4A);
            canvas.drawRoundRect(ox + ow * 0.55f, oy + 16f, ox + ow - 1f, oy + 26f, 3f, 3f, paint);
            canvas.drawRoundRect(ox + ow * 0.55f, oy + 48f, ox + ow - 1f, oy + 58f, 3f, 3f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.0f);
            paint.setColor(0xFF1F1610);
            canvas.drawRoundRect(ox + 1f, oy + 16f, ox + ow - 1f, oy + 26f, 4f, 4f, paint);
            canvas.drawRoundRect(ox + 1f, oy + 48f, ox + ow - 1f, oy + 58f, 4f, 4f, paint);
            for (int r = 0; r < 3; r++) {
                float rx = ox + 8f + r * 9f;
                canvas.drawLine(rx, oy + 16.5f, rx + 4f, oy + 25.5f, paint);
                canvas.drawLine(rx, oy + 48.5f, rx + 4f, oy + 57.5f, paint);
            }
            // Classic red shinobi bullseye target
            paint.setStrokeWidth(2.4f);
            paint.setColor(0xFFC83F2D);
            canvas.drawCircle(ox + ow * 0.5f, oy + 37f, 6.5f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(ox + ow * 0.5f, oy + 37f, 2.4f, paint);
            return;
        }

        if (style == EnvStyle.BUILTIN) {
            paint.setColor(0xFF1D3654);
            path.reset();
            path.moveTo(ox + 4f, oy + oh);
            path.lineTo(ox + 10f, oy + 14f);
            path.lineTo(ox + ow * 0.45f, oy + 2f);
            path.lineTo(ox + ow - 8f, oy + 12f);
            path.lineTo(ox + ow - 2f, oy + oh);
            path.close();
            canvas.drawPath(path, paint);
            paint.setColor(0xFF335B85);
            path.reset();
            path.moveTo(ox + 10f, oy + 14f);
            path.lineTo(ox + ow * 0.45f, oy + 2f);
            path.lineTo(ox + ow * 0.52f, oy + oh);
            path.lineTo(ox + 4f, oy + oh);
            path.close();
            canvas.drawPath(path, paint);
            paint.setColor(0xAA6FD0F7);
            path.reset();
            path.moveTo(ox + ow * 0.45f, oy + 2f);
            path.lineTo(ox + ow * 0.62f, oy + 18f);
            path.lineTo(ox + ow * 0.36f, oy + 22f);
            path.close();
            canvas.drawPath(path, paint);
            return;
        }

        // Naruto TV-anime cel-shaded mossy Konoha cedar log (crisp dark ink outlines + flat 2-tone cel planes)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF7D5330);
        canvas.drawRoundRect(ox, oy + 5f, ox + ow - 6f, oy + oh, 11f, 11f, paint);
        // Flat lower cel shadow band
        paint.setColor(0xFF4F3119);
        canvas.drawRoundRect(ox + 1f, oy + oh * 0.54f, ox + ow - 6f, oy + oh, 9f, 9f, paint);
        // Warm golden sunset top rim plane
        paint.setColor(0xFFB5804B);
        canvas.drawRoundRect(ox + 4f, oy + 6.5f, ox + ow - 16f, oy + 13.5f, 4f, 4f, paint);
        // Clean inked bark grooves
        paint.setColor(0xFF2E1B0E);
        canvas.drawRect(ox + 7f, oy + 19f, ox + ow - 20f, oy + 21.5f, paint);
        canvas.drawRect(ox + 12f, oy + 31f, ox + ow - 22f, oy + 33.5f, paint);
        // Ink outline on log cylinder
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.3f);
        paint.setColor(0xFF1F1610);
        canvas.drawRoundRect(ox, oy + 5f, ox + ow - 6f, oy + oh, 11f, 11f, paint);
        // Cut wood face with crisp anime growth rings + ink outline
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFE0BE82);
        rect.set(ox + ow - 18f, oy + 5.5f, ox + ow, oy + oh - 0.5f);
        canvas.drawOval(rect, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setColor(0xFF1F1610);
        canvas.drawOval(rect, paint);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0xFF8C6335);
        rect.set(ox + ow - 14f, oy + 12f, ox + ow - 4f, oy + oh - 7f);
        canvas.drawOval(rect, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(ox + ow - 9f, oy + oh * 0.52f, 2.2f, paint);
        // Cel-shaded anime moss tuft with dark outline
        paint.setColor(0xFF4C6F34);
        rect.set(ox + 6f, oy + 1f, ox + 30f, oy + 13f);
        canvas.drawOval(rect, paint);
        paint.setColor(0xFF7FA34A);
        rect.set(ox + 10f, oy + 1f, ox + 25f, oy + 8.5f);
        canvas.drawOval(rect, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setColor(0xFF1F1610);
        rect.set(ox + 6f, oy + 1f, ox + 30f, oy + 13f);
        canvas.drawOval(rect, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    void drawBuiltinHero(Canvas canvas, RunnerPhysics runner, RunnerConfig.HeroDef def,
                         RunnerPhysics.Rect box, float hy, double animTime) {
        paint.reset();
        paint.setAntiAlias(true);
        float cx = (float) (box.x + box.w * 0.5);
        float cy = hy + (float) (box.h * 0.5);
        float rx = (float) (box.w * 0.44);
        float ry = (float) (box.h * 0.44);
        boolean warm = "comet".equals(def.id);

        // Soft feathered radial aura halo (zero hard outer ring!)
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(rx * 1.95f, ry * 1.85f);
        paint.setShader(warm ? heroGlowGoldGrad : heroGlowCyanGrad);
        canvas.drawCircle(0f, 0f, 1f, paint);
        paint.setShader(null);
        canvas.restore();

        // Multi-layered tapering starlight comet wake
        float wave = (float) Math.sin(animTime * 12.0) * 6.5f;
        paint.setColor(Color.argb(95, Color.red(def.primaryColor), Color.green(def.primaryColor), Color.blue(def.primaryColor)));
        path.reset();
        path.moveTo(cx - rx * 0.2f, cy - ry * 0.55f);
        path.quadTo(cx - rx * 1.55f, cy - ry * 0.35f + wave, cx - rx * 2.85f, cy + wave * 0.65f);
        path.quadTo(cx - rx * 1.45f, cy + ry * 0.55f + wave * 0.5f, cx - rx * 0.15f, cy + ry * 0.55f);
        path.close();
        canvas.drawPath(path, paint);

        paint.setColor(Color.argb(140, Color.red(def.accentColor), Color.green(def.accentColor), Color.blue(def.accentColor)));
        path.reset();
        path.moveTo(cx - rx * 0.2f, cy - ry * 0.28f);
        path.quadTo(cx - rx * 1.2f, cy - ry * 0.12f + wave * 0.7f, cx - rx * 2.1f, cy + wave * 0.5f);
        path.quadTo(cx - rx * 1.1f, cy + ry * 0.25f + wave * 0.4f, cx - rx * 0.2f, cy + ry * 0.28f);
        path.close();
        canvas.drawPath(path, paint);

        // Luminous spirit core
        paint.setColor(def.primaryColor);
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry);
        canvas.drawOval(rect, paint);

        paint.setColor(0xDDFFFFFF);
        rect.set(cx - rx * 0.58f, cy - ry * 0.68f, cx + rx * 0.58f, cy + ry * 0.36f);
        canvas.drawOval(rect, paint);

        // Expressive bright eyes looking forward
        paint.setColor(0xFF0A1422);
        canvas.drawCircle(cx + rx * 0.28f, cy - ry * 0.10f, 3.8f, paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(cx + rx * 0.33f, cy - ry * 0.16f, 1.5f, paint);
    }

    void drawForegroundAndEffects(Canvas canvas, RunnerPhysics runner, double animTime) {
        float w = (float) RunnerPhysics.W;
        float h = (float) RunnerPhysics.H;
        double dist = runner.distance;

        paint.reset();
        paint.setAntiAlias(true);

        // 1. Dynamic particles (soft feathered dust puffs, glowing sparks, tumbling leaves)
        for (Particle p : particles) {
            if (!p.active) continue;
            float frac = Math.min(1f, p.life / Math.max(0.01f, p.maxLife));
            float inv = 1f - frac;
            int alpha = (int) (inv * inv * 220f);
            if (alpha <= 2) continue;
            if (p.kind == 2) {
                paint.setColor(p.color);
                paint.setAlpha(alpha);
                canvas.save();
                canvas.translate(p.x, p.y);
                canvas.rotate(p.rot);
                rect.set(-p.size, -p.size * 0.45f, p.size, p.size * 0.45f);
                canvas.drawOval(rect, paint);
                canvas.restore();
            } else {
                canvas.save();
                canvas.translate(p.x, p.y);
                canvas.scale(p.size, p.size);
                paint.setShader(p.kind == 1 ? sparkHaloGrad : dustPuffGrad);
                paint.setAlpha(alpha);
                canvas.drawCircle(0f, 0f, 1f, paint);
                paint.setShader(null);
                canvas.restore();
            }
        }
        paint.setAlpha(255);

        // 2. Ambient foreground drifting elements per world
        drawAmbientForegroundParticles(canvas, w, dist, animTime);

        // 3. Subtle speed wind lines when accelerating above 440
        if ("running".equals(runner.status) && runner.speed > 440.0) {
            float intensity = Math.min(1f, (float) ((runner.speed - 440.0) / 280.0));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha((int) (50 * intensity));
            for (int i = 0; i < 6; i++) {
                float sx = wrap((float) (i * 235.0 - dist * 1.65), w + 180f) - 90f;
                float sy = 64f + (i * 59) % 330;
                float len = 48f + (i % 3) * 32f * intensity;
                canvas.drawLine(sx, sy, sx + len, sy, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
        }

        // 4. Fast foreground depth silhouettes skimming bottom edge (1.38x speed)
        drawForegroundEdgeSilhouettes(canvas, w, h, dist, animTime);

        // 5. Subtle cinematic top/bottom vignette
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(255);
        paint.setShader(topVignetteGrad);
        canvas.drawRect(0f, 0f, w, 58f, paint);
        paint.setShader(bottomVignetteGrad);
        canvas.drawRect(0f, h - 46f, w, h, paint);
        paint.setShader(null);
    }

    private void drawAmbientForegroundParticles(Canvas canvas, float w, double dist, double t) {
        if (style == EnvStyle.NARUTO) {
            for (int i = 0; i < 10; i++) {
                float lx = wrap((float) (i * 157.0 - dist * (0.55 + (i % 3) * 0.14) - t * (34.0 + i * 3.5)), w + 60f) - 30f;
                float ly = (float) (55.0 + ((i * 53 + t * (16.0 + (i % 3) * 5.0)) % 360.0) + Math.sin(t * 2.2 + i) * 14.0);
                canvas.save();
                canvas.translate(lx, ly);
                canvas.rotate((float) ((t * (65.0 + i * 11.0) + i * 47) % 360.0));
                paint.setColor(i % 3 == 0 ? 0xCCD87A32 : (i % 3 == 1 ? 0xCC71A347 : 0xCCE8B852));
                rect.set(-6.5f, -3.0f, 6.5f, 3.0f);
                canvas.drawOval(rect, paint);
                canvas.restore();
            }
            for (int i = 0; i < 10; i++) {
                float mx = wrap((float) (i * 133.0 - dist * 0.24 - t * 12.0), w);
                float my = (float) (80.0 + (i * 41) % 310 + Math.sin(t * 1.4 + i * 2.3) * 12.0);
                float a = 0.45f + 0.55f * (float) Math.sin(t * 2.4 + i * 1.5);
                paint.setColor(Color.argb((int) (145 * a), 255, 236, 168));
                canvas.drawCircle(mx, my, 2.0f + (i % 2) * 1.2f, paint);
            }
        } else if (style == EnvStyle.HOGWARTS) {
            for (int i = 0; i < 14; i++) {
                float mx = wrap((float) (i * 107.0 - dist * (0.35 + (i % 3) * 0.12) - t * 18.0), w);
                float my = (float) (60.0 + (i * 47) % 350 + Math.sin(t * 1.8 + i * 1.7) * 15.0);
                float a = 0.45f + 0.55f * (float) Math.sin(t * 3.1 + i * 1.3);
                boolean warm = (i % 3 != 0);
                paint.setColor(warm
                        ? Color.argb((int) (175 * a), 255, 210, 110)
                        : Color.argb((int) (165 * a), 130, 214, 255));
                canvas.drawCircle(mx, my, 2.0f + (i % 3) * 0.9f, paint);
            }
        } else if (style == EnvStyle.BUILTIN) {
            for (int i = 0; i < 12; i++) {
                float mx = wrap((float) (i * 119.0 - dist * 0.38 - t * 20.0), w);
                float my = (float) (70.0 + (i * 43) % 340 + Math.sin(t * 1.9 + i) * 12.0);
                float a = 0.45f + 0.55f * (float) Math.sin(t * 2.8 + i);
                paint.setColor(i % 2 == 0
                        ? Color.argb((int) (160 * a), 110, 212, 248)
                        : Color.argb((int) (150 * a), 245, 206, 126));
                canvas.drawCircle(mx, my, 2.2f + (i % 2) * 1.0f, paint);
            }
        }
    }

    private void drawForegroundEdgeSilhouettes(Canvas canvas, float w, float h, double dist, double t) {
        if (style == EnvStyle.NARUTO) {
            if (narutoFgStrip != null && !narutoFgStrip.isRecycled()) {
                // Real hand-painted mossy boulders & dark-green Konoha bushes from konoha-forest.webp at 1.32x parallax!
                paint.reset();
                paint.setAntiAlias(true);
                paint.setFilterBitmap(true);
                float scroll = wrap((float) (dist * 1.32), w);
                float fgTop = 480f;
                rect.set(-scroll, fgTop, w - scroll, h);
                canvas.drawBitmap(narutoFgStrip, null, rect, paint);
                rect.set(w - scroll - 1.5f, fgTop, w * 2f - scroll - 1.5f, h);
                canvas.drawBitmap(narutoFgStrip, null, rect, paint);
            }
            return;
        }
        if (style == EnvStyle.HOGWARTS) {
            // Soft feathered night mist skimming bottom parapet (zero sharp ovals!)
            for (int i = 0; i < 4; i++) {
                float x = wrap((float) (i * 360.0 - dist * 1.34 - t * 20.0), w + 320f) - 160f;
                drawFeatheredFogPuff(canvas, x, h - 6f, 165f, 28f, coolFogPuffGrad);
            }
            return;
        }
        int col = (style == EnvStyle.GHIBLI) ? 0xCC254322 : 0xCC060E19;
        paint.setColor(col);
        for (int i = 0; i < 11; i++) {
            float fx = wrap((float) (i * 142.0 - dist * 1.38), w + 140f) - 70f;
            float sway = (float) Math.sin(t * 3.1 + i * 1.3) * 4.5f;
            for (int b = -1; b <= 1; b++) {
                float bx = fx + b * 12f;
                float bh = 18f + ((i + b + 3) % 3) * 9f;
                path.reset();
                path.moveTo(bx - 5f, h + 2f);
                path.quadTo(bx + sway * 0.5f, h - bh * 0.55f, bx + b * 7f + sway, h - bh);
                path.lineTo(bx + 5f, h + 2f);
                path.close();
                canvas.drawPath(path, paint);
            }
        }
    }

    private static float wrap(float v, float span) {
        if (span <= 0.001f) return 0f;
        float m = v % span;
        return m < 0f ? m + span : m;
    }

    private static int mixColor(int a, int b, float t) {
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }
}
