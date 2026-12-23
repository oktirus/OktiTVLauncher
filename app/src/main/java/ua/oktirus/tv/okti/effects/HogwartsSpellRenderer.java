package ua.oktirus.tv.okti.effects;

import ua.oktirus.tv.okti.theme.ActiveTheme;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;


import java.io.InputStream;
import java.util.*;

/**
 * Hardware-accelerated Harry Potter Cinema Focus Spell Renderer.
 * Supports 6 cohesive Hogwarts focus spells:
 *  - golden_snitch: Darting Golden Snitch companion (chroma-keyed idle + flight sprites with shared scale,
 *    natural arc tilt, squash-and-stretch, grounded shadow, and stardust trail)
 *  - patronus: Expecto Patronum film-accurate ethereal silver-blue mist swirl, ragged light corona & filament veil
 *  - lumos: Lumos Maxima Prisoner-of-Azkaban blue-white anamorphic wand lens flare & sparks
 *  - avada_kedavra: Avada Kedavra Killing Curse emerald plasma lightning arcs, toxic green smoke & spark burst
 *  - time_turner: Rotating engraved gold astrolabe rings & sand-glass pulse
 *  - owl_post: Perched snowy owl with articulated flight
 *
 * Strictly uses relative monotonic double time, modulo angle wrap before float,
 * reusable hot-path Paint/Path objects, Paint alpha reset after shadows,
 * bounded lazy bitmap cache, reusable clearCache() vs terminal release(), and static gallery previews.
 */
public class HogwartsSpellRenderer {
    private static final double TAU = Math.PI * 2.0;

    public interface OnBitmapLoadedListener {
        void onBitmapLoaded(String name);
    }

    public static class SnitchState {
        static final int TRAIL_CAP = 22;
        public PointF currentPos = new PointF(0, 0);
        public PointF fromPos = new PointF(0, 0);
        public PointF toPos = new PointF(0, 0);
        public float ctrl1X = 0f, ctrl1Y = 0f;
        public float ctrl2X = 0f, ctrl2Y = 0f;
        public long startTime = 0;
        public long duration = 310;
        public int direction = 1;
        public boolean isJumping = false;
        public long landTime = 0;
        public long hoverEpochMs = 0;
        public int hopIndex = 0;
        public final float[] trailX = new float[TRAIL_CAP];
        public final float[] trailY = new float[TRAIL_CAP];
        public final long[] trailMs = new long[TRAIL_CAP];
        public int trailHead = 0;
        public int trailCount = 0;

        public void clearTrail() {
            trailHead = 0;
            trailCount = 0;
        }

        void pushTrail(float x, float y, long nowMs) {
            if (trailCount > 0) {
                int lastIdx = (trailHead - 1 + TRAIL_CAP) % TRAIL_CAP;
                float d2 = (x - trailX[lastIdx]) * (x - trailX[lastIdx])
                        + (y - trailY[lastIdx]) * (y - trailY[lastIdx]);
                if (d2 < 9f && (nowMs - trailMs[lastIdx]) < 24L) return;
            }
            trailX[trailHead] = x;
            trailY[trailHead] = y;
            trailMs[trailHead] = nowMs;
            trailHead = (trailHead + 1) % TRAIL_CAP;
            if (trailCount < TRAIL_CAP) trailCount++;
        }
    }

    private final Context context;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final Map<String, Long> requestTokens = new HashMap<>();
    private long cacheGeneration = 0;
    private long nextRequestToken = 0;
    private boolean isDisposed = false;

    private final java.util.concurrent.ThreadPoolExecutor decodeExecutor = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.LinkedBlockingQueue<>());
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final List<OnBitmapLoadedListener> loadListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tempPath = new Path();
    private final RectF dstRect = new RectF();
    private final RectF tempOval = new RectF();
    private final float density;
    private final SnitchState defaultSnitchState = new SnitchState();
    private final HogwartsOwl owl = new HogwartsOwl();
    private final Set<String> unavailableOwlPlates = new HashSet<>();
    private final Map<String, Long> owlDecodeRetryAt = new HashMap<>();
    private Bitmap samplePreviewIcon;

    // Articulated 3-part photorealistic Golden Snitch rig segmented once from golden_snitch-idle
    private Bitmap snitchRigSource;
    private Bitmap snitchSphereBmp;
    private Bitmap snitchLeftWingBmp;
    private Bitmap snitchRightWingBmp;
    private final RadialGradient snitchGoldGlowGrad;
    private final RadialGradient snitchSparkGrad;
    private final RadialGradient patronusCoreGrad;
    private final RadialGradient patronusMoteGrad;
    private final RadialGradient avadaCoreGrad;
    private final RadialGradient avadaSparkGrad;
    private Bitmap patronusMistTex;
    private Bitmap patronusCoronaTex;
    private Bitmap avadaSmokeTex;
    private Bitmap patronusFilament;
    private Bitmap avadaFilament;
    private Bitmap lumosBeam;
    private Bitmap brassRing;
    private Bitmap hourglass;
    private final Paint filmPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final int GIMBAL_MESH = 8;
    private final float[] gimbalVertices = new float[2 * (GIMBAL_MESH + 1) * (GIMBAL_MESH + 1)];
    private final RadialGradient iceLight = new RadialGradient(0f, 0f, 1f,
            new int[]{0xFFFFFFFF, 0xEBE0F7FF, 0x697ABFFF, 0x23598AE3, 0x00598AE3},
            new float[]{0f, 0.10f, 0.25f, 0.48f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient candleLight = new RadialGradient(0f, 0f, 1f,
            new int[]{0xFFFFF3D5, 0x96E9BC77, 0x32C49258, 0x00C49258},
            new float[]{0f, 0.28f, 0.62f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient lumosLensGhost = new RadialGradient(0f, 0f, 1f,
            new int[]{0x00144EFF, 0x003477FF, 0x565EA0FF, 0x4C7AE3EC, 0x40F4C88E, 0x00F4C88E},
            new float[]{0f, 0.67f, 0.75f, 0.82f, 0.88f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient lumosOrbGlow = new RadialGradient(0f, 0f, 1f,
            new int[]{0xFFFFFFFF, 0xFAFFF6DC, 0xBEFFE19E, 0x628BD5FF, 0x1E4C9BFF, 0x004C9BFF},
            new float[]{0f, 0.16f, 0.34f, 0.56f, 0.78f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient lumosHaloGrad = new RadialGradient(0f, 0f, 1f,
            new int[]{0xA6FFF6DC, 0x66FFE4AA, 0x3D8AD2FF, 0x143878C8, 0x00183A68},
            new float[]{0f, 0.32f, 0.58f, 0.80f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient lumosShockGrad = new RadialGradient(0f, 0f, 1f,
            new int[]{0x00FFFFFF, 0x00FFEEC2, 0xAAFFF5DA, 0x7094DBFF, 0x0094DBFF},
            new float[]{0f, 0.72f, 0.86f, 0.94f, 1f}, Shader.TileMode.CLAMP);
    private final float[] boltX = new float[20];
    private final float[] boltY = new float[20];
    private static final int FILAMENT_COLUMNS = 36;
    private final PathMeasure filamentMeasure = new PathMeasure();
    private final float[] filamentPosition = new float[2];
    private final float[] filamentTangent = new float[2];
    private final float[] filamentVertices = new float[(FILAMENT_COLUMNS + 1) * 4];

    // Exact measured pixel-normalized geometry of effect-golden_snitch-idle.webp (384x384)
    private static final float SNITCH_SPHERE_CX = 205.5f / 384f;
    private static final float SNITCH_SPHERE_CY = 279.0f / 384f;
    private static final float SNITCH_SPHERE_R = 55.0f / 384f;
    private static final float SNITCH_SOCKET_LX = 166.0f / 384f;
    private static final float SNITCH_SOCKET_LY = 244.0f / 384f;
    private static final float SNITCH_SOCKET_RX = 245.0f / 384f;
    private static final float SNITCH_SOCKET_RY = 244.0f / 384f;
    private static final float[] SNITCH_TEASE_X = {0f, -0.30f, 0.12f, -0.52f};
    private static final float[] SNITCH_TEASE_Y = {0f, -0.20f, 0.12f, -0.04f};

    public HogwartsSpellRenderer(Context context) {
        this.context = context.getApplicationContext();
        float d = context.getResources().getDisplayMetrics().density;
        this.density = d > 0 ? d : 1.0f;
        this.snitchGoldGlowGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0x48FFE8A0, 0x1EE8B94B, 0x00E8B94B},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
        this.snitchSparkGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0xFFFFF8DC, 0x99F5C95D, 0x00F5C95D},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        // Film-accurate Prisoner of Azkaban / Order of the Phoenix Expecto Patronum diffusion
        this.patronusCoreGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0xB0FFFFFF, 0x7AE0F6FF, 0x485EB4FF, 0x1A255CC4, 0x00102858},
                new float[]{0f, 0.28f, 0.56f, 0.80f, 1f}, Shader.TileMode.CLAMP);
        this.patronusMoteGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0xFFFFFFFF, 0xB8BCEEFF, 0x0058A8FF},
                new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
        // Film-accurate Deathly Hallows Avada Kedavra toxic emerald atmospheric glow
        this.avadaCoreGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0xA8E8FFE0, 0x6E32F062, 0x3A108F44, 0x16063D24, 0x00031C12},
                new float[]{0f, 0.30f, 0.58f, 0.82f, 1f}, Shader.TileMode.CLAMP);
        this.avadaSparkGrad = new RadialGradient(0f, 0f, 1f,
                new int[]{0xFFF8FFF4, 0xCC42FF6E, 0x0010A044},
                new float[]{0f, 0.44f, 1f}, Shader.TileMode.CLAMP);
    }

    private float dp(float px) {
        return Math.max(1.0f, px * (density / 1.5f));
    }

    public void addOnBitmapLoadedListener(OnBitmapLoadedListener listener) {
        if (listener != null) loadListeners.add(listener);
    }

    public void removeOnBitmapLoadedListener(OnBitmapLoadedListener listener) {
        loadListeners.remove(listener);
    }

    public static Set<String> platesFor(String spellId) {
        if ("golden_snitch".equals(spellId)) {
            return Collections.singleton("golden_snitch-idle");
        }
        if ("owl_post".equals(spellId)) return HogwartsOwl.PLATES;
        return Collections.emptySet();
    }

    public synchronized Bitmap ensureBitmap(String name) {
        Bitmap bmp = bitmaps.get(name);
        if (bmp != null && !bmp.isRecycled()) return bmp;
        if (isDisposed || unavailableOwlPlates.contains(name)) return null;
        Long retryAt = owlDecodeRetryAt.get(name);
        if (retryAt != null && SystemClock.uptimeMillis() < retryAt) return null;

        if (!requestTokens.containsKey(name)) {
            ActiveTheme theme = ActiveTheme.currentOrNull();
            if (theme == null) return null;
            final long token = ++nextRequestToken;
            requestTokens.put(name, token);
            final long gen = cacheGeneration;
            final ua.oktirus.tv.okti.theme.ThemeAssetProvider provider = theme.assets();

            try {
                decodeExecutor.execute(() -> {
                    synchronized (HogwartsSpellRenderer.this) {
                        Long activeToken = requestTokens.get(name);
                        if (isDisposed || gen != cacheGeneration || activeToken == null || activeToken != token) {
                            return;
                        }
                    }
                    Bitmap bitmap = null;
                    Bitmap wing = null;
                    boolean retry = false;
                    String path = "effects/effect-" + name + ".webp";
                    try (InputStream in = provider.openStream(path)) {
                        bitmap = BitmapFactory.decodeStream(in);
                        if (HogwartsOwl.PLATE.equals(name) && HogwartsOwl.isAtlas(name, bitmap)) {
                            wing = HogwartsOwl.extractWing(bitmap);
                        }
                    } catch (Exception | OutOfMemoryError failure) {
                        if (wing != null) wing.recycle();
                        if (bitmap != null) bitmap.recycle();
                        wing = bitmap = null;
                        retry = HogwartsOwl.PLATES.contains(name) && provider.exists(path);
                    }
                    final Bitmap decoded = bitmap;
                    final Bitmap decodedWing = wing;
                    final boolean temporaryFailure = retry;
                    mainHandler.post(() -> commitDecodedBitmap(name, token, gen, decoded, decodedWing, temporaryFailure));
                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                requestTokens.remove(name);
            }
        }
        return null;
    }

    private void commitDecodedBitmap(String name, long token, long gen, Bitmap loaded, Bitmap wing,
                                     boolean temporaryFailure) {
        boolean shouldRecycle = false;
        boolean notify = false;

        synchronized (this) {
            Long activeToken = requestTokens.get(name);
            if (!isDisposed && gen == cacheGeneration && activeToken != null && activeToken == token) {
                requestTokens.remove(name);
                owlDecodeRetryAt.remove(name);
                if (HogwartsOwl.PLATES.contains(name) && !HogwartsOwl.isAtlas(name, loaded)) {
                    if (temporaryFailure) {
                        owlDecodeRetryAt.put(name, SystemClock.uptimeMillis() + 5000L);
                    } else {
                        unavailableOwlPlates.add(name);
                    }
                    shouldRecycle = true;
                } else if (loaded != null && !loaded.isRecycled()) {
                    Bitmap existing = bitmaps.get(name);
                    if (existing != null && !existing.isRecycled()) {
                        shouldRecycle = true;
                    } else {
                        bitmaps.put(name, loaded);
                        if (wing != null) owl.installWing(wing);
                        notify = true;
                    }
                }
            } else {
                shouldRecycle = true;
                if (activeToken != null && activeToken == token) requestTokens.remove(name);
            }
        }

        if (shouldRecycle && loaded != null && !loaded.isRecycled()) loaded.recycle();
        if (shouldRecycle && wing != null && !wing.isRecycled()) wing.recycle();
        if (notify) {
            for (OnBitmapLoadedListener listener : loadListeners) {
                try { listener.onBitmapLoaded(name); } catch (Exception ignored) {}
            }
        }
    }

    public synchronized Bitmap getBitmap(String name) {
        Bitmap bmp = bitmaps.get(name);
        return (bmp != null && !bmp.isRecycled()) ? bmp : null;
    }

    private synchronized void recycleSnitchRig() {
        if (snitchSphereBmp != null && !snitchSphereBmp.isRecycled()) snitchSphereBmp.recycle();
        if (snitchLeftWingBmp != null && !snitchLeftWingBmp.isRecycled()) snitchLeftWingBmp.recycle();
        if (snitchRightWingBmp != null && !snitchRightWingBmp.isRecycled()) snitchRightWingBmp.recycle();
        snitchSphereBmp = null;
        snitchLeftWingBmp = null;
        snitchRightWingBmp = null;
        snitchRigSource = null;
    }

    private synchronized void recycleProceduralTextures() {
        if (patronusMistTex != null && !patronusMistTex.isRecycled()) patronusMistTex.recycle();
        if (patronusCoronaTex != null && !patronusCoronaTex.isRecycled()) patronusCoronaTex.recycle();
        if (avadaSmokeTex != null && !avadaSmokeTex.isRecycled()) avadaSmokeTex.recycle();
        if (patronusFilament != null) patronusFilament.recycle();
        if (avadaFilament != null) avadaFilament.recycle();
        patronusMistTex = null;
        patronusCoronaTex = null;
        avadaSmokeTex = null;
        patronusFilament = null;
        avadaFilament = null;
        if (lumosBeam != null) lumosBeam.recycle();
        if (brassRing != null) brassRing.recycle();
        if (hourglass != null) hourglass.recycle();
        lumosBeam = null;
        brassRing = null;
        hourglass = null;
    }

    private synchronized void ensureLumosBeam() {
        if (lumosBeam != null || isDisposed) return;
        // 360-degree volumetric god-rays radiating from the floating Lumos Maxima spell orb.
        int size = 256;
        float half = (size - 1) * 0.5f;
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) {
            float dy = (y - half) / half;
            for (int x = 0; x < size; x++) {
                float dx = (x - half) / half;
                float dist = (float) Math.hypot(dx, dy);
                if (dist >= 1f) continue;
                double ang = Math.atan2(dy, dx);
                // Asymmetric volumetric shafts: soft clusters plus delicate thin rays.
                float broad = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 4.0 + 0.35), 2.4);
                float mid = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 8.0 - 0.85), 3.6);
                float fine = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 16.0 + 1.4), 6.0);
                float grain = 0.72f + 0.38f * valueNoise2D((float) Math.cos(ang) * 3.5f + 4f,
                        (float) Math.sin(ang) * 3.5f + dist * 2.5f + 4f, 89);
                float falloff = (float) Math.pow(1f - dist, 1.85);
                float coreBoost = (float) Math.exp(-dist * dist * 9.0) * 0.85f;
                float intensity = Math.min(1f, falloff * (0.14f + 0.44f * broad + 0.34f * mid + 0.32f * fine) * grain + coreBoost);
                int alpha = Math.max(0, Math.min(255, Math.round(255f * intensity)));
                // Warm pearl-white core blending smoothly to pale celestial sky-blue outward.
                float cool = Math.min(1f, Math.max(0f, dist * 1.15f - 0.12f));
                int rr = Math.round(255f - cool * 78f);
                int gg = Math.round(248f - cool * 22f);
                int bb = Math.round(224f + cool * 31f);
                pixels[y * size + x] = (alpha << 24) | (rr << 16) | (gg << 8) | bb;
            }
        }
        lumosBeam = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }

    private synchronized void ensureTimeTurnerTextures() {
        if (isDisposed) return;
        if (brassRing == null) brassRing = createBrassRing();
        if (hourglass == null) hourglass = createHourglass();
    }

    private static Bitmap createBrassRing() {
        int size = 192;
        float center = size * 0.5f;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint metal = new Paint(Paint.ANTI_ALIAS_FLAG);
        metal.setStyle(Paint.Style.STROKE);
        metal.setColor(0xFF4E2814);
        metal.setStrokeWidth(12f);
        canvas.drawCircle(center, center, 84f, metal);
        metal.setShader(new SweepGradient(center, center,
                new int[]{0xFF66371B, 0xFFC48C3E, 0xFFFFEFAC, 0xFF9A5E28,
                        0xFF553316, 0xFFE6B765, 0xFFFFEABB, 0xFF66371B},
                new float[]{0f, 0.11f, 0.22f, 0.32f, 0.52f, 0.74f, 0.85f, 1f}));
        metal.setStrokeWidth(9f);
        canvas.drawCircle(center, center, 85f, metal);
        metal.setStrokeWidth(2f);
        canvas.drawCircle(center, center, 79.8f, metal);
        canvas.drawCircle(center, center, 89f, metal);
        metal.setShader(null);
        metal.setStrokeWidth(1f);
        for (int i = 0; i < 72; i++) {
            double angle = i * TAU / 72;
            float x = (float) Math.cos(angle);
            float y = (float) Math.sin(angle);
            float inner = i % 6 == 0 ? 81.3f : 83.8f;
            metal.setColor(0xAC532A17);
            canvas.drawLine(center + x * inner, center + y * inner, center + x * 87f, center + y * 87f, metal);
            metal.setColor(0xA8FFE8B0);
            canvas.drawLine(center + x * inner - y, center + y * inner + x,
                    center + x * 87f - y, center + y * 87f + x, metal);
        }
        metal.setStyle(Paint.Style.FILL);
        metal.setColor(0xFFCD994D);
        canvas.drawCircle(center - 84f, center, 4.2f, metal);
        canvas.drawCircle(center + 84f, center, 4.2f, metal);
        return bitmap;
    }

    private static Bitmap createHourglass() {
        Bitmap bitmap = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path bulbs = new Path();
        bulbs.moveTo(12f, 12f);
        bulbs.cubicTo(9f, 32f, 21f, 40f, 29f, 47f);
        bulbs.cubicTo(21f, 54f, 9f, 65f, 12f, 84f);
        bulbs.lineTo(52f, 84f);
        bulbs.cubicTo(55f, 65f, 43f, 54f, 35f, 47f);
        bulbs.cubicTo(43f, 40f, 55f, 32f, 52f, 12f);
        bulbs.close();
        glass.setShader(new LinearGradient(12f, 0f, 52f, 0f,
                new int[]{0xC9ACD9ED, 0x6D9C6942, 0x42172234, 0x8DD7B28B, 0xD3EDF4E7},
                null, Shader.TileMode.CLAMP));
        canvas.drawPath(bulbs, glass);
        glass.setShader(null);
        glass.setStyle(Paint.Style.STROKE);
        glass.setColor(0xC6FFE1B4);
        glass.setStrokeWidth(1.2f);
        canvas.drawPath(bulbs, glass);
        glass.setStyle(Paint.Style.FILL);
        glass.setColor(0xDDF2BE6E);
        canvas.drawOval(16f, 75f, 48f, 86f, glass);
        glass.setShader(new LinearGradient(8f, 0f, 56f, 0f,
                new int[]{0xFF653615, 0xFFFFDD8F, 0xFFAD6D32, 0xFFFFEABC, 0xFF673717},
                null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(8f, 5f, 56f, 14f, 3f, 3f, glass);
        canvas.drawRoundRect(8f, 83f, 56f, 92f, 3f, 3f, glass);
        return bitmap;
    }

    /** Deterministic smooth 2D value noise for organic film-grade mist, corona, and smoke textures. */
    private static float hash2(int ix, int iy, int seed) {
        int h = ix * 374761393 + iy * 668265263 + seed * 1442695041;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }

    private static float valueNoise2D(float x, float y, int seed) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        float fx = x - ix;
        float fy = y - iy;
        float u = fx * fx * (3f - 2f * fx);
        float v = fy * fy * (3f - 2f * fy);
        float a = hash2(ix, iy, seed);
        float b = hash2(ix + 1, iy, seed);
        float c = hash2(ix, iy + 1, seed);
        float d = hash2(ix + 1, iy + 1, seed);
        return (a + (b - a) * u) + ((c + (d - c) * u) - (a + (b - a) * u)) * v;
    }

    private static float fbm2D(float x, float y, int seed) {
        float sum = 0f;
        float amp = 0.54f;
        float freq = 1f;
        for (int o = 0; o < 4; o++) {
            sum += amp * valueNoise2D(x * freq, y * freq, seed + o * 31);
            freq *= 2.04f;
            amp *= 0.50f;
        }
        return sum;
    }

    private synchronized void ensurePatronusTextures() {
        if (isDisposed) return;
        if (patronusMistTex != null && !patronusMistTex.isRecycled()
                && patronusCoronaTex != null && !patronusCoronaTex.isRecycled()) {
            return;
        }
        final int sz = 256;
        final float half = sz * 0.5f;
        int[] mistPx = new int[sz * sz];
        int[] coronaPx = new int[sz * sz];

        for (int y = 0; y < sz; y++) {
            float ny = (y - half) / half;
            int row = y * sz;
            for (int x = 0; x < sz; x++) {
                float nx = (x - half) / half;
                float dist = (float) Math.hypot(nx, ny);
                if (dist >= 1.0f) continue;
                float ang = (float) Math.atan2(ny, nx);

                // 1. Swirled ethereal silvery-blue mist filaments (Order of the Phoenix reference)
                float swirl = ang + (1.0f - dist) * 2.85f;
                float sx = (float) Math.cos(swirl) * dist * 3.1f + 4.3f;
                float sy = (float) Math.sin(swirl) * dist * 3.1f + 2.7f;
                float warpX = fbm2D(sx + 1.7f, sy - 0.9f, 11) * 1.35f;
                float warpY = fbm2D(sx - 1.2f, sy + 2.1f, 23) * 1.35f;
                float n = fbm2D(sx + warpX, sy + warpY, 37);
                // Carve silky smoke wisps concentrated around the icon rim (0.30..0.94 R)
                float wisp = Math.max(0f, 1.0f - Math.abs(n * 2.0f - 1.02f) * 2.35f);
                float cloud = Math.max(0f, (n - 0.34f) * 1.55f);
                float ringEnv = smoothstep(0.16f, 0.48f, dist) * (1.0f - smoothstep(0.56f, 0.98f, dist));
                float mistIntensity = Math.min(1f, (wisp * 0.72f + cloud * 0.52f) * ringEnv * 1.35f);
                if (mistIntensity > 0.01f) {
                    int a = Math.min(245, Math.round(mistIntensity * 225f));
                    // Hot silver-white ridge fading into pearlescent ice blue
                    float core = Math.min(1f, wisp * 1.15f);
                    int rCol = Math.min(255, Math.round(118 + core * 137));
                    int gCol = Math.min(255, Math.round(196 + core * 59));
                    int bCol = 255;
                    mistPx[row + x] = (a << 24) | (rCol << 16) | (gCol << 8) | bCol;
                }

                // 2. Ragged radiant Patronus shield corona rays (tunnel shield reference)
                float rayCoord = (ang / (float) TAU + 0.5f) * 26.0f;
                float rayNoise = valueNoise2D(rayCoord, dist * 2.4f, 71) * 0.65f
                        + valueNoise2D(rayCoord * 2.3f + 3.1f, dist * 4.0f, 97) * 0.35f;
                float rayReach = 0.56f + rayNoise * 0.42f;
                float rayMask = (1.0f - smoothstep(rayReach * 0.45f, rayReach, dist))
                        * smoothstep(0.18f, 0.44f, dist);
                float spike = (float) Math.pow(Math.max(0f, rayNoise - 0.28f) / 0.72f, 1.65);
                float cVal = Math.min(1f, rayMask * (0.28f + spike * 0.92f));
                if (cVal > 0.01f) {
                    int a = Math.min(230, Math.round(cVal * 205f));
                    float hot = Math.min(1f, spike * 0.9f + (1f - dist) * 0.35f);
                    int rCol = Math.min(255, Math.round(86 + hot * 169));
                    int gCol = Math.min(255, Math.round(176 + hot * 79));
                    int bCol = 255;
                    coronaPx[row + x] = (a << 24) | (rCol << 16) | (gCol << 8) | bCol;
                }
            }
        }
        patronusMistTex = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        patronusMistTex.setPixels(mistPx, 0, sz, 0, 0, sz, sz);
        patronusCoronaTex = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        patronusCoronaTex.setPixels(coronaPx, 0, sz, 0, 0, sz, sz);
    }

    private synchronized void ensureAvadaSmokeTexture() {
        if (isDisposed) return;
        if (avadaSmokeTex != null && !avadaSmokeTex.isRecycled()) return;
        final int sz = 256;
        final float half = sz * 0.5f;
        int[] px = new int[sz * sz];

        for (int y = 0; y < sz; y++) {
            float ny = (y - half) / half;
            int row = y * sz;
            for (int x = 0; x < sz; x++) {
                float nx = (x - half) / half;
                float dist = (float) Math.hypot(nx, ny);
                if (dist >= 1.0f) continue;
                float ang = (float) Math.atan2(ny, nx);
                // Turbulent toxic emerald smoke tendrils (Deathly Hallows duel reference)
                float swirl = ang - (1.0f - dist) * 2.4f;
                float sx = (float) Math.cos(swirl) * dist * 3.6f + 6.1f;
                float sy = (float) Math.sin(swirl) * dist * 3.6f + 3.4f;
                float wx = fbm2D(sx + 2.4f, sy, 131) * 1.45f;
                float wy = fbm2D(sx, sy + 2.4f, 149) * 1.45f;
                float n = fbm2D(sx + wx, sy + wy, 173);
                float ridge = Math.max(0f, 1.0f - Math.abs(n * 2.0f - 1.0f) * 2.5f);
                float env = smoothstep(0.18f, 0.46f, dist) * (1.0f - smoothstep(0.52f, 0.98f, dist));
                float val = Math.min(1f, (ridge * 0.78f + Math.max(0f, n - 0.38f) * 0.75f) * env * 1.35f);
                if (val > 0.01f) {
                    int a = Math.min(235, Math.round(val * 215f));
                    float hot = Math.min(1f, ridge * ridge * 1.25f);
                    int rCol = Math.min(255, Math.round(14 + hot * 175));
                    int gCol = Math.min(255, Math.round(148 + hot * 107));
                    int bCol = Math.min(255, Math.round(64 + hot * 116));
                    px[row + x] = (a << 24) | (rCol << 16) | (gCol << 8) | bCol;
                }
            }
        }
        avadaSmokeTex = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        avadaSmokeTex.setPixels(px, 0, sz, 0, 0, sz, sz);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - edge0) / Math.max(0.0001f, edge1 - edge0)));
        return t * t * (3f - 2f * t);
    }

    private synchronized void ensureFilament(boolean green) {
        if (isDisposed) return;
        if (green) {
            if (avadaFilament == null) avadaFilament = createFilament(true);
        } else if (patronusFilament == null) {
            patronusFilament = createFilament(false);
        }
    }

    private static Bitmap createFilament(boolean green) {
        int width = 192;
        int height = 64;
        int[] pixels = new int[width * height];
        int seed = green ? 271 : 83;
        for (int x = 0; x < width; x++) {
            float u = x / (float) (width - 1);
            float taper = smoothstep(0f, 0.17f, u) * (1f - smoothstep(0.73f, 1f, u));
            float exposure = valueNoise2D(u * 8.7f, 5.2f, seed);
            float drift = 0.12f * (valueNoise2D(u * 15f, 1.3f, seed + 3) - 0.5f);
            float radius = green ? 0.072f + exposure * 0.14f : 0.18f + exposure * 0.19f;
            for (int y = 0; y < height; y++) {
                float v = 2f * y / (height - 1) - 1f;
                float distance = Math.abs(v - drift);
                float grain = valueNoise2D(u * 26f, v * 8f, seed + 5);
                float light = 1f - smoothstep(0f, radius, distance);
                float spill = (1f - smoothstep(0.04f, 0.97f, Math.abs(v)))
                        * (0.13f + grain * 0.28f);
                float core = light * (green ? 0.36f + 0.63f * exposure : 0.11f + 0.45f * exposure);
                float hot = smoothstep(0.04f, 0.79f, core);
                int alpha = (int) (255f * taper * Math.min(1f, core + spill));
                pixels[y * width + x] = Color.argb(alpha,
                        (int) mix(green ? 62f : 143f, 247f, hot),
                        (int) mix(194f, 255f, hot),
                        (int) mix(green ? 140f : 239f, 250f, hot));
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }

    /** Bend a feathered light profile along the original path, with varying width and tapered ends. */
    private void drawFilament(Canvas canvas, Bitmap texture, float halfWidth, int alpha, float phase) {
        if (texture == null || alpha <= 0) return;
        filamentMeasure.setPath(tempPath, false);
        float length = filamentMeasure.getLength();
        if (length < 1f) return;
        int bottom = (FILAMENT_COLUMNS + 1) * 2;
        for (int i = 0; i <= FILAMENT_COLUMNS; i++) {
            float u = i / (float) FILAMENT_COLUMNS;
            filamentMeasure.getPosTan(u * length, filamentPosition, filamentTangent);
            float width = halfWidth * (0.70f + 0.30f * (float) Math.sin(u * 10.3 + phase));
            float nx = -filamentTangent[1] * width;
            float ny = filamentTangent[0] * width;
            int j = i * 2;
            filamentVertices[j] = filamentPosition[0] + nx;
            filamentVertices[j + 1] = filamentPosition[1] + ny;
            filamentVertices[bottom + j] = filamentPosition[0] - nx;
            filamentVertices[bottom + j + 1] = filamentPosition[1] - ny;
        }
        filmPaint.setAlpha(alpha);
        canvas.drawBitmapMesh(texture, FILAMENT_COLUMNS, 1, filamentVertices, 0, null, 0, filmPaint);
        filmPaint.setAlpha(255);
    }

    /**
     * Segments the photorealistic 3D golden_snitch-idle sprite once into 3 clean layers
     * (engraved golden sphere, left filigree wing, right filigree wing) so the real metallic
     * wings articulate physically around their exact ball-joint sockets with multi-exposure
     * film shutter motion blur — zero cartoon vector shapes or grey stickers!
     */
    private synchronized void ensureSnitchRig(Bitmap idleBmp) {
        if (isDisposed || idleBmp == null || idleBmp.isRecycled() || idleBmp == snitchRigSource) return;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                && idleBmp.getConfig() == Bitmap.Config.HARDWARE) {
            return;
        }
        recycleSnitchRig();
        snitchRigSource = idleBmp;

        int w = idleBmp.getWidth();
        int h = idleBmp.getHeight();
        if (w < 16 || h < 16) return;

        int[] src = new int[w * h];
        idleBmp.getPixels(src, 0, w, 0, 0, w, h);

        int[] spherePx = new int[w * h];
        int[] leftPx = new int[w * h];
        int[] rightPx = new int[w * h];

        float cx = w * SNITCH_SPHERE_CX;
        float cy = h * SNITCH_SPHERE_CY;
        float rad = w * SNITCH_SPHERE_R;
        float innerEdge = rad - 2.2f;
        float outerEdge = rad + 1.8f;

        for (int y = 0; y < h; y++) {
            float dy = y - cy;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = src[row + x];
                int a = (c >>> 24) & 0xFF;
                if (a == 0) continue;

                float dx = x - cx;
                float dist = (float) Math.hypot(dx, dy);

                // Sphere mask (feathered smoothly at the outer rim of the engraved gold ball)
                if (dist <= outerEdge) {
                    float sMask = dist <= rad ? 1f : Math.max(0f, (outerEdge - dist) / (outerEdge - rad));
                    int sa = Math.round(a * sMask);
                    if (sa > 0) spherePx[row + x] = (sa << 24) | (c & 0x00FFFFFF);
                }

                // Wing mask (tucks 2.2px behind sphere socket so rotation never reveals a seam gap)
                if (dist >= innerEdge) {
                    float wMask = dist >= rad ? 1f : Math.max(0f, (dist - innerEdge) / (rad - innerEdge));
                    int wa = Math.round(a * wMask);
                    if (wa > 0) {
                        int outC = (wa << 24) | (c & 0x00FFFFFF);
                        if (x < cx) leftPx[row + x] = outC;
                        else rightPx[row + x] = outC;
                    }
                }
            }
        }

        snitchSphereBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        snitchSphereBmp.setPixels(spherePx, 0, w, 0, 0, w, h);
        snitchLeftWingBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        snitchLeftWingBmp.setPixels(leftPx, 0, w, 0, 0, w, h);
        snitchRightWingBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        snitchRightWingBmp.setPixels(rightPx, 0, w, 0, 0, w, h);
    }

    public synchronized void trimMemory(Set<String> keep) {
        if (!keep.contains(HogwartsOwl.PLATE)) owl.releaseWing();
        cacheGeneration++;
        requestTokens.clear();
        decodeExecutor.getQueue().clear();
        if (!keep.contains("golden_snitch-idle")) {
            recycleSnitchRig();
        }
        recycleProceduralTextures();
        Iterator<Map.Entry<String, Bitmap>> it = bitmaps.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Bitmap> entry = it.next();
            if (!keep.contains(entry.getKey())) {
                Bitmap bmp = entry.getValue();
                if (bmp != null && !bmp.isRecycled()) bmp.recycle();
                it.remove();
            }
        }
    }

    public synchronized void clearCache() {
        owl.releaseWing();
        cacheGeneration++;
        unavailableOwlPlates.clear();
        owlDecodeRetryAt.clear();
        requestTokens.clear();
        decodeExecutor.getQueue().clear();
        recycleSnitchRig();
        recycleProceduralTextures();
        for (Bitmap bmp : bitmaps.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        bitmaps.clear();
        if (samplePreviewIcon != null && !samplePreviewIcon.isRecycled()) {
            samplePreviewIcon.recycle();
            samplePreviewIcon = null;
        }
    }

    public synchronized void release() {
        owl.releaseWing();
        isDisposed = true;
        cacheGeneration++;
        requestTokens.clear();
        loadListeners.clear();
        recycleSnitchRig();
        recycleProceduralTextures();
        for (Bitmap bmp : bitmaps.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        bitmaps.clear();
        if (samplePreviewIcon != null && !samplePreviewIcon.isRecycled()) {
            samplePreviewIcon.recycle();
            samplePreviewIcon = null;
        }
        mainHandler.removeCallbacksAndMessages(null);
        decodeExecutor.shutdownNow();
    }

    public void hopSnitchTo(SnitchState state, float cx, float cy, float r, long now) {
        float toX = cx + r * 0.64f;
        float toY = cy - r * 0.44f;
        float fx = state.currentPos.x;
        float fy = state.currentPos.y;
        if (fx == 0f && fy == 0f) {
            fx = toX;
            fy = toY;
        }
        state.fromPos.set(fx, fy);
        state.toPos.set(toX, toY);
        state.startTime = now;
        state.landTime = 0L;
        double dist = Math.hypot(toX - fx, toY - fy);
        // Film-accurate blinding Quidditch zip: instant insect-like propulsion (210..340ms)
        state.duration = (long) Math.min(340, Math.max(210, 175.0 + dist * 0.28));
        if (Math.abs(toX - fx) > 4f) {
            state.direction = toX >= fx ? 1 : -1;
        }
        // Tight evasive movie flight: sharp high-arc swoop alternating with sudden low-feint S-dart
        float dx = toX - fx;
        float lift = Math.max(r * 0.68f, Math.min(r * 1.55f, (float) dist * 0.28f));
        boolean sCurve = (state.hopIndex % 2 == 1);
        state.hopIndex++;
        if (sCurve) {
            state.ctrl1X = fx + dx * 0.25f;
            state.ctrl1Y = fy + lift * 0.44f;
            state.ctrl2X = fx + dx * 0.78f;
            state.ctrl2Y = toY - lift * 1.08f;
        } else {
            state.ctrl1X = fx + dx * 0.20f;
            state.ctrl1Y = Math.min(fy, toY) - lift * 1.12f;
            state.ctrl2X = fx + dx * 0.84f;
            state.ctrl2Y = Math.min(fy, toY) - lift * 0.54f;
        }
        state.isJumping = true;
    }

    public void drawTechnique(Canvas canvas, String id, float cx, float cy, float r,
                              long timeMs, float burstLife, boolean isPreview) {
        drawTechnique(canvas, id, cx, cy, r, timeMs, burstLife, isPreview, defaultSnitchState);
    }

    public void drawTechnique(Canvas canvas, String id, float cx, float cy, float r,
                              long timeMs, float burstLife, boolean isPreview, SnitchState snitchState) {
        double t = timeMs / 1000.0;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setFilterBitmap(true);
        paint.setAlpha(255);

        if ("golden_snitch".equals(id)) {
            drawGoldenSnitch(canvas, cx, cy, r, timeMs, isPreview, snitchState);
        } else if ("patronus".equals(id)) {
            drawPatronus(canvas, cx, cy, r, t, burstLife, isPreview);
        } else if ("lumos".equals(id)) {
            drawLumos(canvas, cx, cy, r, t, burstLife, isPreview);
        } else if ("avada_kedavra".equals(id) || "phoenix_flame".equals(id)) {
            drawAvadaKedavra(canvas, cx, cy, r, t, burstLife, isPreview);
        } else if ("time_turner".equals(id)) {
            drawTimeTurner(canvas, cx, cy, r, t, burstLife, isPreview);
        } else if ("owl_post".equals(id)) {
            drawOwl(canvas, cx, cy, r, timeMs, isPreview);
        } else {
            drawLumos(canvas, cx, cy, r, t, burstLife, isPreview);
        }
    }

    public void drawSnitchSelectionRing(Canvas canvas, float cx, float cy, float r) {
        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0x88E6B84C);
        strokePaint.setStrokeWidth(dp(2.0f));
        canvas.drawCircle(cx, cy, r * 0.96f, strokePaint);
    }

    private void drawGoldenSnitch(Canvas canvas, float cx, float cy, float r,
                                  long timeMs, boolean isPreview, SnitchState state) {
        double t = timeMs / 1000.0;
        float perchX = cx + r * (isPreview ? 0.54f : 0.64f);
        float perchY = cy - r * (isPreview ? 0.36f : 0.44f);
        float drawX = perchX;
        float drawY = perchY;
        float tiltDeg = 0f;
        float bankYaw = 0f; // -1..+1 horizontal 3D perspective yaw when banking into a dart
        int dir = state.direction != 0 ? state.direction : 1;
        boolean flying = false;
        boolean dartBurst = false;
        float speedNorm = 0f;
        float brakeBurst = 0f;

        if (!isPreview) {
            if (state.isJumping) {
                float rawP = state.duration > 0
                        ? Math.min(1f, Math.max(0f, (float) (timeMs - state.startTime) / state.duration))
                        : 1f;
                float dirSign = state.direction >= 0 ? 1f : -1f;

                if (rawP < 0.08f) {
                    // Instant insect-like anticipation twitch before explosive launch
                    float rp = rawP / 0.08f;
                    float recoil = (float) Math.sin(rp * Math.PI);
                    drawX = state.fromPos.x - dirSign * dp(6f) * recoil;
                    drawY = state.fromPos.y - dp(3f) * recoil;
                    tiltDeg = -dirSign * 10f * recoil;
                    bankYaw = -dirSign * 0.25f * recoil;
                    speedNorm = 0.35f;
                } else if (rawP < 0.88f) {
                    // Blinding cubic-Bezier Quidditch dart with authentic tangent banking
                    float fp = (rawP - 0.08f) / 0.80f;
                    float u = fp < 0.5f
                            ? 4f * fp * fp * fp
                            : 1f - (float) Math.pow(-2f * fp + 2f, 3) * 0.5f;
                    float inv = 1f - u;
                    float overshotToX = state.toPos.x + dirSign * dp(9f);
                    float overshotToY = state.toPos.y - dp(3f);
                    drawX = inv * inv * inv * state.fromPos.x
                            + 3f * inv * inv * u * state.ctrl1X
                            + 3f * inv * u * u * state.ctrl2X
                            + u * u * u * overshotToX;
                    drawY = inv * inv * inv * state.fromPos.y
                            + 3f * inv * inv * u * state.ctrl1Y
                            + 3f * inv * u * u * state.ctrl2Y
                            + u * u * u * overshotToY;
                    float vx = 3f * inv * inv * (state.ctrl1X - state.fromPos.x)
                            + 6f * inv * u * (state.ctrl2X - state.ctrl1X)
                            + 3f * u * u * (overshotToX - state.ctrl2X);
                    float vy = 3f * inv * inv * (state.ctrl1Y - state.fromPos.y)
                            + 6f * inv * u * (state.ctrl2Y - state.ctrl1Y)
                            + 3f * u * u * (overshotToY - state.ctrl2Y);
                    if (Math.abs(vx) > 6f) dir = vx >= 0f ? 1 : -1;
                    float localAngle = (float) Math.toDegrees(Math.atan2(vy, Math.max(30f, Math.abs(vx))));
                    tiltDeg = Math.max(-28f, Math.min(28f, dir * localAngle * 0.65f));
                    speedNorm = Math.min(1f, (float) Math.sin(fp * Math.PI) * 1.25f);
                    bankYaw = dir * speedNorm * 0.55f;
                } else {
                    // Dead-on-a-dime mid-air hummingbird brake!
                    float bp = (rawP - 0.88f) / 0.12f;
                    float easeOut = 1f - (1f - bp) * (1f - bp) * (1f - bp);
                    float overshotX = state.toPos.x + dirSign * dp(9f);
                    float overshotY = state.toPos.y - dp(3f);
                    drawX = overshotX + (state.toPos.x - overshotX) * easeOut;
                    drawY = overshotY + (state.toPos.y - overshotY) * easeOut;
                    float snap = (float) Math.sin(bp * Math.PI);
                    tiltDeg = -dirSign * 16f * snap;
                    bankYaw = -dirSign * 0.25f * snap;
                    speedNorm = (1f - bp) * 0.5f;
                    brakeBurst = snap;
                }
                flying = true;
                state.currentPos.set(drawX, drawY);
                state.pushTrail(drawX, drawY, timeMs);
                if (rawP >= 1f) {
                    state.isJumping = false;
                    state.landTime = timeMs;
                    state.hoverEpochMs = timeMs;
                    state.currentPos.set(perchX, perchY);
                }
            } else {
                // Hypnotic motionless hummingbird levitation + sudden furtive movie micro-darts!
                // Measure beat relative to hoverEpochMs so landing never teleports to another waypoint.
                if (state.hoverEpochMs == 0L || timeMs < state.hoverEpochMs) {
                    state.hoverEpochMs = timeMs;
                }
                double hoverT = (timeMs - state.hoverEpochMs) / 1000.0;
                double beatDur = 1.65;
                double beatPos = hoverT / beatDur;
                int idx = ((int) Math.floor(beatPos)) & 3;
                int nextIdx = (idx + 1) & 3;
                double frac = beatPos - Math.floor(beatPos);

                float wxCur = SNITCH_TEASE_X[idx] * r;
                float wyCur = SNITCH_TEASE_Y[idx] * r;
                float wxNext = SNITCH_TEASE_X[nextIdx] * r;
                float wyNext = SNITCH_TEASE_Y[nextIdx] * r;

                float baseOffX, baseOffY;
                if (frac < 0.82) {
                    // Almost dead-still levitation (micro-mm organic float, razor-sharp sphere)
                    baseOffX = wxCur + (float) (Math.sin(t * 2.7) * dp(0.9f));
                    baseOffY = wyCur + (float) (Math.sin(t * 3.4) * dp(1.8f) + Math.sin(t * 31.0) * dp(0.45f));
                    tiltDeg = (float) (Math.sin(t * 2.1) * 2.4);
                    bankYaw = (float) (Math.sin(t * 1.45) * 0.14);
                } else {
                    // Instantaneous 290ms dart-and-stop maneuver!
                    double dpFrac = (frac - 0.82) / 0.18;
                    double easeOut = 1.0 - Math.pow(1.0 - dpFrac, 5.0);
                    baseOffX = wxCur + (wxNext - wxCur) * (float) easeOut;
                    baseOffY = wyCur + (wyNext - wyCur) * (float) easeOut
                            - (float) (Math.sin(dpFrac * Math.PI) * dp(5.5f));
                    float ddx = wxNext - wxCur;
                    float dartSign = ddx >= 0f ? 1f : -1f;
                    if (Math.abs(ddx) > 4f) dir = ddx >= 0f ? 1 : -1;
                    float dartVel = (float) Math.sin(dpFrac * Math.PI);
                    tiltDeg = dartSign * (float) ((dpFrac < 0.72 ? 16.0 : -11.0) * dartVel);
                    bankYaw = dartSign * dartVel * 0.42f;
                    dartBurst = dpFrac > 0.06 && dpFrac < 0.82;
                    speedNorm = dartVel * 0.68f;
                }

                drawX = perchX + baseOffX;
                drawY = perchY + baseOffY;
                state.currentPos.set(drawX, drawY);
                if (dartBurst || (state.landTime > 0 && timeMs - state.landTime < 220)) {
                    state.pushTrail(drawX, drawY, timeMs);
                }
                if (state.landTime > 0 && timeMs - state.landTime < 220) {
                    float lp = (float) (timeMs - state.landTime) / 220f;
                    brakeBurst = (1f - lp) * (1f - lp);
                }
            }
        } else {
            dir = 1;
        }

        // Ensure 3-part photorealistic articulated rig is ready and snapshot refs safely under lock
        Bitmap idleBmp = ensureBitmap("golden_snitch-idle");
        if (idleBmp != null && !idleBmp.isRecycled()) {
            ensureSnitchRig(idleBmp);
        }
        final Bitmap sphereRef, leftWingRef, rightWingRef;
        synchronized (this) {
            sphereRef = snitchSphereBmp;
            leftWingRef = snitchLeftWingBmp;
            rightWingRef = snitchRightWingBmp;
        }
        float spriteSize = r * (isPreview ? 1.16f : 1.24f);

        // 1. Film-realistic persistence-of-vision glint wake + faint shutter ghost of sphere during fast zips
        if (!isPreview && state.trailCount >= 2) {
            drawSnitchFilmWake(canvas, state, timeMs, spriteSize, sphereRef);
        }

        // 2. Soft ambient shadow on icon surface below
        shadowPaint.reset();
        shadowPaint.setAntiAlias(true);
        shadowPaint.setStyle(Paint.Style.FILL);
        float heightLift = Math.max(0f, perchY - drawY);
        float shadowFactor = Math.max(0.32f, 1f - heightLift / (r * 2.4f));
        shadowPaint.setColor(Color.argb((int) (38 * shadowFactor), 8, 6, 14));
        float shadowW = r * 0.28f * shadowFactor;
        float shadowH = r * 0.085f * shadowFactor;
        tempOval.set(drawX - shadowW, cy + r * 0.42f - shadowH, drawX + shadowW, cy + r * 0.42f + shadowH);
        canvas.drawOval(tempOval, shadowPaint);

        // 3. Delicate sunlit gold micro-sparks peeling off wing wash (subtle, film-grade — zero clutter!)
        if (!isPreview) {
            int sparkCount = (flying || dartBurst) ? 6 : 3;
            for (int i = 0; i < sparkCount; i++) {
                double age = (t * (flying ? 3.0 : 1.35) + i * (1.0 / sparkCount)) % 1.0;
                float spread = (float) Math.sin(i * 3.1 + t * 1.8) * r * (flying ? 0.30f : 0.22f);
                float sx = drawX - dir * (float) (age * r * (flying ? 0.52f : 0.10f)) + spread * (float) age;
                float sy = drawY + (float) (age * r * 0.38f);
                int alpha = (int) ((1.0 - age) * (1.0 - age) * (flying ? 185 : 120));
                if (alpha > 6) {
                    float rad = dp((i % 2 == 0 ? 3.2f : 2.1f) * (1f - (float) age * 0.45f));
                    canvas.save();
                    canvas.translate(sx, sy);
                    canvas.scale(rad, rad);
                    fillPaint.reset();
                    fillPaint.setAntiAlias(true);
                    fillPaint.setShader(snitchSparkGrad);
                    fillPaint.setAlpha(alpha);
                    canvas.drawCircle(0f, 0f, 1f, fillPaint);
                    fillPaint.setShader(null);
                    canvas.restore();
                }
            }
            if (brakeBurst > 0.08f) {
                for (int i = 0; i < 6; i++) {
                    double ang = i * (TAU / 6.0) + 0.4;
                    float distB = r * (0.18f + (1f - brakeBurst) * 0.36f);
                    float bx = drawX + (float) Math.cos(ang) * distB;
                    float by = drawY + (float) Math.sin(ang) * distB;
                    float rad = dp(2.8f * brakeBurst + 0.8f);
                    canvas.save();
                    canvas.translate(bx, by);
                    canvas.scale(rad, rad);
                    fillPaint.reset();
                    fillPaint.setAntiAlias(true);
                    fillPaint.setShader(snitchSparkGrad);
                    fillPaint.setAlpha((int) (brakeBurst * 190));
                    canvas.drawCircle(0f, 0f, 1f, fillPaint);
                    fillPaint.setShader(null);
                    canvas.restore();
                }
            }
        }

        // 4. Photorealistic 3-part articulated Golden Snitch centered EXACTLY on the engraved gold sphere!
        canvas.save();
        canvas.translate(drawX, drawY);
        canvas.rotate(tiltDeg);

        // Soft feathered warm golden atmospheric halo behind sphere (RadialGradient, zero hard edge!)
        if (!isPreview) {
            float glowR = spriteSize * (0.28f + speedNorm * 0.12f);
            canvas.save();
            canvas.scale(glowR, glowR);
            fillPaint.reset();
            fillPaint.setAntiAlias(true);
            fillPaint.setShader(snitchGoldGlowGrad);
            fillPaint.setAlpha(190);
            canvas.drawCircle(0f, 0f, 1f, fillPaint);
            fillPaint.setShader(null);
            canvas.restore();
        }

        if (sphereRef != null && !sphereRef.isRecycled()
                && leftWingRef != null && !leftWingRef.isRecycled()
                && rightWingRef != null && !rightWingRef.isRecycled()) {
            // Map the 384x384 sprite box so the engraved gold sphere sits exactly at (0, 0)
            float left = -SNITCH_SPHERE_CX * spriteSize;
            float top = -SNITCH_SPHERE_CY * spriteSize;
            float right = left + spriteSize;
            float bottom = top + spriteSize;

            float sockLX = left + SNITCH_SOCKET_LX * spriteSize;
            float sockLY = top + SNITCH_SOCKET_LY * spriteSize;
            float sockRX = left + SNITCH_SOCKET_RX * spriteSize;
            float sockRY = top + SNITCH_SOCKET_RY * spriteSize;

            if (isPreview) {
                // Static crisp preview for EffectsPanel gallery
                paint.reset();
                paint.setAntiAlias(true);
                paint.setFilterBitmap(true);
                paint.setAlpha(255);
                dstRect.set(left, top, right, bottom);
                canvas.drawBitmap(leftWingRef, null, dstRect, paint);
                canvas.drawBitmap(rightWingRef, null, dstRect, paint);
                canvas.drawBitmap(sphereRef, null, dstRect, paint);
            } else {
                // REAL CINEMA 180-DEGREE SHUTTER MOTION BLUR ON BOTH ARTICULATED FILIGREE WINGS!
                // 7 real angularly-swept exposure samples of the ACTUAL metallic wing bitmaps
                // orbiting their ball-joint sockets at ~35 Hz hummingbird cadence (zero vector bananas!)
                float leftPerspX = Math.max(0.58f, 1f - Math.max(0f, bankYaw) * 0.34f);
                float rightPerspX = Math.max(0.58f, 1f - Math.max(0f, -bankYaw) * 0.34f);
                // During rapid flight, sweep wings slightly further back along slipstream
                float flightSweepBias = speedNorm * 14f;
                drawMotionBlurredWing(canvas, leftWingRef, left, top, right, bottom,
                        sockLX, sockLY, -1f, leftPerspX, flightSweepBias, t, speedNorm);
                drawMotionBlurredWing(canvas, rightWingRef, left, top, right, bottom,
                        sockRX, sockRY, +1f, rightPerspX, flightSweepBias, t + 0.004, speedNorm);

                // Razor-sharp 3D engraved golden sphere composited cleanly ON TOP of both sockets
                paint.reset();
                paint.setAntiAlias(true);
                paint.setFilterBitmap(true);
                paint.setAlpha(255);
                dstRect.set(left, top, right, bottom);
                canvas.drawBitmap(sphereRef, null, dstRect, paint);
            }
        } else if (idleBmp != null && !idleBmp.isRecycled()) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setFilterBitmap(true);
            paint.setAlpha(255);
            dstRect.set(-spriteSize * 0.5f, -spriteSize * 0.5f, spriteSize * 0.5f, spriteSize * 0.5f);
            canvas.drawBitmap(idleBmp, null, dstRect, paint);
        } else {
            drawSnitchFallback(canvas, spriteSize * 0.32f);
        }

        // Subtle 35mm anamorphic gold-white specular catch-light on the engraved sphere
        if (!isPreview) {
            float glintWave = (float) Math.pow(Math.max(0.0, Math.sin(t * 4.4) * Math.sin(t * 1.65 + 0.7)), 4.0);
            float gStrength = Math.max(glintWave, Math.max(speedNorm * 0.62f, brakeBurst * 0.75f));
            if (gStrength > 0.14f) {
                float gx = -spriteSize * 0.03f + bankYaw * spriteSize * 0.04f;
                float gy = -spriteSize * 0.04f;
                float hLen = dp(11.5f) * gStrength; // classic horizontal anamorphic lens streak
                float vLen = dp(4.5f) * gStrength;
                strokePaint.reset();
                strokePaint.setAntiAlias(true);
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setStrokeCap(Paint.Cap.ROUND);
                strokePaint.setStrokeWidth(dp(1.3f));
                strokePaint.setColor(Color.argb((int) (200 * gStrength), 255, 248, 214));
                canvas.drawLine(gx - hLen, gy, gx + hLen, gy, strokePaint);
                canvas.drawLine(gx, gy - vLen, gx, gy + vLen, strokePaint);
                fillPaint.reset();
                fillPaint.setAntiAlias(true);
                fillPaint.setColor(Color.argb((int) (220 * gStrength), 255, 253, 240));
                canvas.drawCircle(gx, gy, dp(1.8f * gStrength), fillPaint);
            }
        }
        canvas.restore();
    }

    /**
     * Simulates genuine 35mm 180-degree shutter motion blur on an articulated metallic filigree wing:
     * renders 7 angularly-swept exposure samples of the real wing bitmap around its exact ball-joint
     * socket with harmonic turnaround dwell weighting + a rapid 34 Hz phase shimmer wave.
     */
    private void drawMotionBlurredWing(Canvas canvas, Bitmap wingBmp,
                                       float left, float top, float right, float bottom,
                                       float pivotX, float pivotY, float sideSign,
                                       float perspScaleX, float flightBiasDeg,
                                       double t, float speedNorm) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setFilterBitmap(true);
        dstRect.set(left, top, right, bottom);

        // Hummingbird beat phase (34 Hz optical shimmer across the stroke envelope)
        double beatPhase = (t * 34.0 * TAU) % TAU;
        float liveBeat = (float) Math.sin(beatPhase); // -1 (upstroke apex) .. +1 (downstroke apex)

        // 7 exposure samples spanning -20 deg (up-apex) to +52 deg (down-power-stroke)
        // SideSign = -1 for left wing (downstroke is counter-clockwise = negative rotation),
        //            +1 for right wing (downstroke is clockwise = positive rotation).
        final int samples = 7;
        for (int i = 0; i < samples; i++) {
            float u = i / (float) (samples - 1); // 0..1 across stroke arc
            float sampleBeat = u * 2f - 1f;       // -1..+1
            // Up-apex = -18 deg outward, Down-stroke = +54 deg downward
            float strokeDeg = -18f + u * (72f + speedNorm * 14f) + flightBiasDeg;
            float rotDeg = sideSign * strokeDeg;

            // 3D figure-8 wing twist foreshortening as wing slices horizontally through mid-stroke
            float midStroke = 1f - Math.abs(sampleBeat);
            float twistScaleY = 1f - midStroke * 0.22f;

            // Harmonic turnaround dwell (wings dwell slightly longer at top/bottom reversals)
            // + live 34 Hz strobe pulse highlighting whichever phase the wing currently sweeps through
            float dwell = 0.22f + 0.30f * (sampleBeat * sampleBeat);
            float phaseProximity = 1f - Math.min(1f, Math.abs(sampleBeat - liveBeat) * 0.95f);
            float sampleAlpha = dwell * 0.45f + phaseProximity * phaseProximity * 0.42f;
            int a = Math.max(16, Math.min(168, Math.round(sampleAlpha * 255f)));

            canvas.save();
            canvas.translate(pivotX, pivotY);
            canvas.rotate(rotDeg);
            canvas.scale(perspScaleX, twistScaleY);
            canvas.translate(-pivotX, -pivotY);
            paint.setAlpha(a);
            canvas.drawBitmap(wingBmp, null, dstRect, paint);
            canvas.restore();
        }
        paint.setAlpha(255);
    }

    /**
     * Renders a film-realistic persistence-of-vision golden shimmer wake + 2 subtle shutter-streak
     * ghosts of the golden sphere when darting at high speed (no thick cartoon ribbon!).
     */
    private void drawSnitchFilmWake(Canvas canvas, SnitchState state, long nowMs, float spriteSize, Bitmap sphereRef) {
        final long maxAgeMs = 210L;
        int startIdx = (state.trailHead - state.trailCount + SnitchState.TRAIL_CAP) % SnitchState.TRAIL_CAP;

        // 1. Hair-thin translucent sunlit golden shimmer filament
        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);

        float prevX = 0f, prevY = 0f;
        boolean hasPrev = false;
        for (int i = 0; i < state.trailCount; i++) {
            int idx = (startIdx + i) % SnitchState.TRAIL_CAP;
            long age = nowMs - state.trailMs[idx];
            if (age < 0L || age > maxAgeMs) {
                hasPrev = false;
                continue;
            }
            float x = state.trailX[idx];
            float y = state.trailY[idx];
            if (hasPrev) {
                float life = 1f - (age / (float) maxAgeMs);
                float taper = life * life * life;
                strokePaint.setColor(0xFFE8B84A);
                strokePaint.setAlpha((int) (taper * 64f));
                strokePaint.setStrokeWidth(dp(5.5f * taper + 0.8f));
                canvas.drawLine(prevX, prevY, x, y, strokePaint);

                strokePaint.setColor(0xFFFFF6D6);
                strokePaint.setAlpha((int) (taper * 125f));
                strokePaint.setStrokeWidth(dp(1.4f * taper + 0.4f));
                canvas.drawLine(prevX, prevY, x, y, strokePaint);
            }
            prevX = x;
            prevY = y;
            hasPrev = true;
        }

        // 2. Subtle 35mm motion-blur afterimage ghosts of the engraved gold sphere when zipping fast
        if (state.isJumping && sphereRef != null && !sphereRef.isRecycled()) {
            float left = -SNITCH_SPHERE_CX * spriteSize;
            float top = -SNITCH_SPHERE_CY * spriteSize;
            dstRect.set(left, top, left + spriteSize, top + spriteSize);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setFilterBitmap(true);
            int drawnGhosts = 0;
            for (int back = 2; back <= 5 && back <= state.trailCount && drawnGhosts < 2; back += 2) {
                int idx = (state.trailHead - back + SnitchState.TRAIL_CAP) % SnitchState.TRAIL_CAP;
                long age = nowMs - state.trailMs[idx];
                if (age < 12L || age > 95L) continue;
                float gAlpha = (1f - age / 95f) * (drawnGhosts == 0 ? 78f : 38f);
                canvas.save();
                canvas.translate(state.trailX[idx], state.trailY[idx]);
                paint.setAlpha((int) gAlpha);
                canvas.drawBitmap(sphereRef, null, dstRect, paint);
                canvas.restore();
                drawnGhosts++;
            }
            paint.setAlpha(255);
        }
    }

    private void drawSnitchFallback(Canvas canvas, float rad) {
        fillPaint.reset();
        fillPaint.setAntiAlias(true);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(0xFFF2C85B);
        canvas.drawCircle(0, 0, rad * 0.58f, fillPaint);

        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(1.6f));
        strokePaint.setColor(0xFF231811);
        canvas.drawCircle(0, 0, rad * 0.58f, strokePaint);

        // Delicate ivory wings
        fillPaint.setColor(0xFFF6ECD4);
        tempPath.reset();
        tempPath.moveTo(-rad * 0.35f, -rad * 0.1f);
        tempPath.quadTo(-rad * 1.45f, -rad * 1.1f, -rad * 1.55f, -rad * 0.35f);
        tempPath.quadTo(-rad * 1.0f, 0f, -rad * 0.35f, rad * 0.15f);
        tempPath.close();
        canvas.drawPath(tempPath, fillPaint);
        canvas.drawPath(tempPath, strokePaint);
    }

    /**
     * Film-accurate Expecto Patronum (Prisoner of Azkaban & Order of the Phoenix references):
     * layered vapor, diffuse light, and soft filaments around the shield.
     */
    private synchronized void drawPatronus(Canvas canvas, float cx, float cy, float r, double t,
                                           float burstLife, boolean isPreview) {
        if (r <= 0f || isDisposed) return;
        ensurePatronusTextures();
        ensureFilament(false);
        Bitmap mistRef = patronusMistTex;
        Bitmap coronaRef = patronusCoronaTex;

        double phase = isPreview ? 1.35 : t;
        float breathe = 1.0f + (float) Math.sin(phase * 2.1) * 0.035f + burstLife * 0.14f;
        float rr = r * 1.18f * breathe * (isPreview ? 0.94f : 1f);

        // 1. Deep pearlescent silver-blue volumetric light diffusion (no hard edge)
        canvas.save();
        canvas.translate(cx, cy);
        float glowR = rr * (isPreview ? 1.11f : 1.22f + burstLife * 0.14f);
        canvas.scale(glowR, glowR);
        fillPaint.reset();
        fillPaint.setAntiAlias(true);
        fillPaint.setShader(patronusCoreGrad);
        fillPaint.setAlpha(isPreview ? 195 : Math.min(235, (int) (172 + burstLife * 44)));
        canvas.drawCircle(0f, 0f, 1f, fillPaint);
        fillPaint.setShader(null);
        canvas.restore();

        // 2. Ragged asymmetric light corona rays (Order of the Phoenix tunnel shield reference)
        if (coronaRef != null && !coronaRef.isRecycled()) {
            float cSize = rr * (isPreview ? 1.10f : 1.28f + burstLife * 0.14f);
            float cRot = (float) ((phase * 9.0) % 360.0);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setFilterBitmap(true);
            paint.setAlpha(isPreview ? 190 : Math.min(240, (int) (160 + burstLife * 68 + Math.sin(phase * 3.7) * 18)));
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(cRot);
            dstRect.set(-cSize, -cSize, cSize, cSize);
            canvas.drawBitmap(coronaRef, null, dstRect, paint);
            canvas.restore();
        }

        // 3. Dual counter-rotating ethereal mist veils (Luna / DA Patronus vapor reference)
        if (mistRef != null && !mistRef.isRecycled()) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setFilterBitmap(true);

            // Outer slower swirling mist veil
            float m1 = rr * (isPreview ? 1.07f : 1.16f);
            float rot1 = (float) ((phase * 21.0) % 360.0);
            paint.setAlpha(isPreview ? 180 : 168);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(rot1);
            dstRect.set(-m1, -m1, m1, m1);
            canvas.drawBitmap(mistRef, null, dstRect, paint);
            canvas.restore();

            // Inner brighter counter-swirling vapor veil
            float m2 = rr * 1.02f;
            float rot2 = (float) ((-phase * 15.0 + 48.0) % 360.0);
            paint.setAlpha(isPreview ? 205 : Math.min(235, (int) (182 + burstLife * 38)));
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(rot2);
            canvas.scale(-1f, 1f);
            dstRect.set(-m2, -m2, m2, m2);
            canvas.drawBitmap(mistRef, null, dstRect, paint);
            canvas.restore();
            paint.setAlpha(255);
        }

        // 4. Silky organic Patronus light filaments curling around the icon rim
        for (int i = 0; i < 4; i++) {
            double baseAng = (phase * (0.95 + i * 0.14) * (i % 2 == 0 ? 1.0 : -1.0) + i * (TAU / 4.0)) % TAU;
            float r0 = rr * (0.70f + (i % 2) * 0.08f);
            float r1 = rr * (0.96f + 0.09f * (float) Math.sin(phase * 2.2 + i * 1.7));
            float r2 = rr * (1.10f + 0.08f * (float) Math.cos(phase * 1.8 + i * 2.3));
            double a1 = baseAng + 0.65;
            double a2 = baseAng + 1.38;
            double a3 = baseAng + 1.95;

            tempPath.reset();
            tempPath.moveTo(cx + (float) Math.cos(baseAng) * r0, cy + (float) Math.sin(baseAng) * r0);
            tempPath.cubicTo(
                    cx + (float) Math.cos(a1) * r1, cy + (float) Math.sin(a1) * r1,
                    cx + (float) Math.cos(a2) * r2, cy + (float) Math.sin(a2) * r2,
                    cx + (float) Math.cos(a3) * (r0 * 1.06f), cy + (float) Math.sin(a3) * (r0 * 1.06f));

            drawFilament(canvas, patronusFilament, rr * (0.066f + (i % 2) * 0.025f),
                    i % 2 == 0 ? 174 : 133, (float) baseAng);
        }

        // 5. Expanding protective Patronus shockwave on focus arrival / launch burst
        if (!isPreview && burstLife > 0.02f) {
            float waveProg = 1f - burstLife;
            float waveR = rr * (0.68f + waveProg * 0.64f);
            int wAlpha = (int) (burstLife * burstLife * 190f);
            drawFilmStamp(canvas, coronaRef, cx, cy, waveR * 2.5f, waveR * 2.3f,
                    (float) ((phase * 16.0) % 360.0), wAlpha);
        }

        // 6. Soft drifting silvery-white mist motes (radial feathered, never hard circles)
        int motes = isPreview ? 7 : 10;
        for (int i = 0; i < motes; i++) {
            double drift = isPreview ? ((i * 0.14) % 1.0) : ((phase * 0.42 + i * 0.13) % 1.0);
            double ang = (phase * 0.72 + i * (TAU / motes) + Math.sin(phase * 1.4 + i) * 0.25) % TAU;
            float dist = rr * (0.76f + (float) drift * 0.34f);
            float mx = cx + (float) Math.cos(ang) * dist;
            float my = cy + (float) Math.sin(ang) * dist - (float) (drift * dp(10f));
            float mRad = dp((i % 3 == 0 ? 4.4f : 2.9f) * (1f - (float) drift * 0.45f));
            int mAlpha = (int) (Math.sin(drift * Math.PI) * (isPreview ? 200 : 220));
            if (mAlpha > 8 && mRad > 0.5f) {
                canvas.save();
                canvas.translate(mx, my);
                canvas.scale(mRad, mRad);
                fillPaint.reset();
                fillPaint.setAntiAlias(true);
                fillPaint.setShader(patronusMoteGrad);
                fillPaint.setAlpha(mAlpha);
                canvas.drawCircle(0f, 0f, 1f, fillPaint);
                fillPaint.setShader(null);
                canvas.restore();
            }
        }
    }

    /**
     * Lumos Maxima: blazing floating spell-orb above the icon crown casting a 360-degree
     * warm-ivory-to-ice halo, volumetric god-rays, crisp diffraction spikes and floating dust.
     */
    private synchronized void drawLumos(Canvas canvas, float cx, float cy, float r,
                                        double t, float burstLife, boolean isPreview) {
        if (r <= 0f || isDisposed) return;
        ensureLumosBeam();
        double phase = (isPreview ? 0.65 : t) % TAU;
        float burst = isPreview ? 0f : Math.min(1f, Math.max(0f, burstLife));
        float breath = 1f + (float) Math.sin(phase * 2.1) * 0.045f + burst * 0.16f;
        float rr = r * (isPreview ? 0.90f : 1.0f);

        // 1. Balanced 360-degree warm pearl-to-ice cavern bounce halo behind the whole icon.
        drawFilmGlow(canvas, lumosHaloGrad, cx, cy, rr * 1.18f * breath, rr * 1.16f * breath,
                Math.min(255, (isPreview ? 190 : 198) + Math.round(burst * 48f)));

        // 2. Two softly counter-rotating volumetric god-ray bursts behind the icon.
        float rayRot = (float) Math.toDegrees(phase * 0.14);
        drawFilmStamp(canvas, lumosBeam, cx, cy, rr * 2.28f * breath, rr * 2.28f * breath,
                rayRot, isPreview ? 158 : 166);
        drawFilmStamp(canvas, lumosBeam, cx, cy, rr * 1.88f * breath, rr * 1.88f * breath,
                -rayRot * 1.4f + 22f, isPreview ? 102 : 112);

        // 3. Calm floating Lumos Maxima spell-orb above the icon's top edge.
        float swayX = isPreview ? 0f : (float) Math.sin(phase * 0.95) * rr * 0.14f;
        float swayY = isPreview ? 0f : (float) Math.sin(phase * 1.90) * rr * 0.035f;
        float orbX = cx + swayX;
        float orbY = cy - rr * 0.72f + swayY;

        // Faint mirrored optical lens ring on the opposite side of the frame (35mm cinema cue).
        drawFilmGlow(canvas, lumosLensGhost, cx - swayX * 1.8f, cy + rr * 0.34f,
                rr * 0.24f, rr * 0.24f, 64 + Math.round(burst * 52f));

        // Ray burst radiating directly from the orb itself.
        drawFilmStamp(canvas, lumosBeam, orbX, orbY, rr * 1.56f * breath, rr * 1.56f * breath,
                rayRot * 1.9f + 11f, Math.min(255, 148 + Math.round(burst * 60f)));

        // 4. Expanding "Maxima!" flash ring on focus burst.
        if (burst > 0.02f) {
            float shock = rr * (0.42f + (1f - burst) * 1.05f);
            drawFilmGlow(canvas, lumosShockGrad, orbX, orbY, shock, shock, Math.round(burst * 210f));
        }

        // 5. Incandescent orb core + crisp 8-point optical star spikes + thin anamorphic streak.
        drawLumosOrb(canvas, orbX, orbY, rr * (0.94f + burst * 0.24f),
                isPreview ? 0.2f : (float) phase, Math.min(255, 232 + Math.round(burst * 23f)));

        // 6. Delicate drifting warm-gold and pale-ice cavern dust motes throughout the light field.
        int motes = isPreview ? 10 : 14;
        for (int i = 0; i < motes; i++) {
            float drift = isPreview ? ((i * 0.137f) % 1.0f) : (float) ((phase / TAU * 0.75 + i * 0.618) % 1.0);
            float ang = i * 2.39996f + (float) Math.sin(phase * 0.8 + i) * 0.18f;
            float dist = rr * (0.44f + 0.72f * (float) Math.sqrt(drift));
            float mx = cx + (float) Math.cos(ang) * dist;
            float my = cy + (float) Math.sin(ang) * dist * 0.88f - rr * 0.16f * drift;
            float mr = rr * (i % 3 == 0 ? 0.068f : 0.044f) * (1f - drift * 0.35f);
            int mAlpha = Math.round((float) Math.sin(drift * Math.PI) * (isPreview ? 165f : 190f + burst * 45f));
            drawFilmGlow(canvas, (i & 1) == 0 ? candleLight : iceLight, mx, my, mr, mr, Math.min(255, mAlpha));
        }
    }

    private void drawLumosOrb(Canvas canvas, float x, float y, float r, float phase, int alpha) {
        if (r <= 0f || alpha <= 0) return;
        float flare = 1f + 0.08f * (float) Math.sin(phase * 3.1f);
        // Wide pearl-gold-to-ice orb bloom.
        drawFilmGlow(canvas, lumosOrbGlow, x, y, r * 0.56f * flare, r * 0.56f * flare, alpha);
        // Sleek horizontal anamorphic streak (thin and refined, never a heavy smudge).
        drawFilmGlow(canvas, iceLight, x, y, r * 1.24f * flare, r * 0.048f, Math.round(alpha * 0.72f));
        drawFilmGlow(canvas, candleLight, x, y, r * 0.72f * flare, r * 0.022f, Math.round(alpha * 0.88f));
        // Primary 4-point optical diffraction star spikes (horizontal + vertical).
        drawLumosSpike(canvas, x, y, r * 0.74f * flare, r * 0.026f, 0f, alpha);
        drawLumosSpike(canvas, x, y, r * 0.52f * flare, r * 0.024f, 90f, Math.round(alpha * 0.90f));
        // Subtle diagonal 45-degree diffraction star spikes.
        drawLumosSpike(canvas, x, y, r * 0.36f * flare, r * 0.017f, 45f, Math.round(alpha * 0.58f));
        drawLumosSpike(canvas, x, y, r * 0.36f * flare, r * 0.017f, -45f, Math.round(alpha * 0.58f));
        // Crisp incandescent white core.
        filmPaint.setShader(null);
        filmPaint.setStyle(Paint.Style.FILL);
        filmPaint.setColor((Math.round(alpha * 0.86f) << 24) | 0xFFF5DA);
        canvas.drawCircle(x, y, r * 0.088f, filmPaint);
        filmPaint.setColor((alpha << 24) | 0xFFFFFF);
        canvas.drawCircle(x, y, r * 0.056f, filmPaint);
        filmPaint.setAlpha(255);
    }

    private void drawLumosSpike(Canvas canvas, float x, float y, float halfLen, float halfThick,
                                float angleDeg, int alpha) {
        if (alpha <= 4 || halfLen <= 0.5f) return;
        tempPath.reset();
        tempPath.moveTo(-halfLen, 0f);
        tempPath.lineTo(0f, -halfThick);
        tempPath.lineTo(halfLen, 0f);
        tempPath.lineTo(0f, halfThick);
        tempPath.close();
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.rotate(angleDeg);
        filmPaint.setShader(null);
        filmPaint.setStyle(Paint.Style.FILL);
        filmPaint.setColor((alpha << 24) | 0xFFFBF0);
        canvas.drawPath(tempPath, filmPaint);
        canvas.restoreToCount(save);
    }

    private void drawFilmGlow(Canvas canvas, RadialGradient shader, float x, float y,
                              float rx, float ry, int alpha) {
        if (rx <= 0f || ry <= 0f || alpha <= 0) return;
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(rx, ry);
        filmPaint.setShader(shader);
        filmPaint.setAlpha(alpha);
        canvas.drawCircle(0f, 0f, 1f, filmPaint);
        canvas.restoreToCount(save);
        filmPaint.setShader(null);
        filmPaint.setAlpha(255);
    }

    private void drawFilmStamp(Canvas canvas, Bitmap bitmap, float x, float y,
                               float width, float height, float rotation, int alpha) {
        if (alpha <= 0) return;
        int save = canvas.save();
        canvas.rotate(rotation, x, y);
        dstRect.set(x - width * 0.5f, y - height * 0.5f, x + width * 0.5f, y + height * 0.5f);
        filmPaint.setAlpha(alpha);
        canvas.drawBitmap(bitmap, null, dstRect, filmPaint);
        canvas.restoreToCount(save);
        filmPaint.setAlpha(255);
    }

    /**
     * Emerald smoke, tapered plasma forks and brief pools of white-green light.
     */
    private synchronized void drawAvadaKedavra(Canvas canvas, float cx, float cy, float r, double t,
                                               float burstLife, boolean isPreview) {
        if (r <= 0f || isDisposed) return;
        ensureAvadaSmokeTexture();
        ensureFilament(true);
        Bitmap smokeRef = avadaSmokeTex;

        double phase = isPreview ? 1.2 : t;
        float crackle = (float) ((phase * 7.7) % 4096.0);
        float pulse = 1.0f + (float) Math.sin(phase * 5.2) * 0.03f + burstLife * 0.16f;
        float rr = r * 1.14f * pulse * (isPreview ? 0.90f : 1f);

        // 1. Ominous saturated emerald atmospheric spill behind icon
        canvas.save();
        canvas.translate(cx, cy);
        float glowR = rr * (isPreview ? 1.11f : 1.22f + burstLife * 0.18f);
        canvas.scale(glowR, glowR);
        fillPaint.reset();
        fillPaint.setAntiAlias(true);
        fillPaint.setShader(avadaCoreGrad);
        fillPaint.setAlpha(isPreview ? 215 : Math.min(255, (int) (195 + burstLife * 60)));
        canvas.drawCircle(0f, 0f, 1f, fillPaint);
        fillPaint.setShader(null);
        canvas.restore();

        // 2. Dual counter-swirling toxic emerald smoke plumes
        if (smokeRef != null && !smokeRef.isRecycled()) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setFilterBitmap(true);

            float s1 = rr * 1.18f;
            paint.setAlpha(isPreview ? 195 : 190);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate((float) ((-phase * 26.0) % 360.0));
            dstRect.set(-s1, -s1, s1, s1);
            canvas.drawBitmap(smokeRef, null, dstRect, paint);
            canvas.restore();

            float s2 = rr * 1.00f;
            paint.setAlpha(isPreview ? 185 : Math.min(240, (int) (175 + burstLife * 55)));
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate((float) ((phase * 19.0 + 73.0) % 360.0));
            canvas.scale(-1f, 1f);
            dstRect.set(-s2, -s2, s2, s2);
            canvas.drawBitmap(smokeRef, null, dstRect, paint);
            canvas.restore();
            paint.setAlpha(255);
        }

        // Stagger the ends and depths so the moving forks retain gaps around the perimeter.
        for (int aIdx = 0; aIdx < 4; aIdx++) {
            double startAng = (phase * 0.74 + aIdx * (TAU / 4.0)
                    + (valueNoise2D(aIdx, crackle * 0.43f, 211) - 0.5f) * 0.66) % TAU;
            double span = 1.07 + valueNoise2D(aIdx + 7, crackle * 0.51f, 223) * 0.50;
            int segs = 13;
            for (int s = 0; s <= segs; s++) {
                float u = s / (float) segs;
                double ang = startAng + u * span;
                float edgeTaper = (float) Math.sin(u * Math.PI);
                float jitter = (valueNoise2D(aIdx * 18f + s * 0.65f, crackle, 239) - 0.5f) * 0.23f;
                float fine = (hash2(aIdx * 19 + s, 8, 251) - 0.5f) * 0.052f;
                float rad = rr * (0.82f + 0.085f * (float) Math.sin(u * 5f + aIdx * 2f)
                        + (jitter + fine + burstLife * 0.08f) * edgeTaper);
                boltX[s] = cx + (float) Math.cos(ang) * rad;
                boltY[s] = cy + (float) Math.sin(ang) * rad;
            }
            float energy = 0.77f + valueNoise2D(aIdx, crackle * 0.52f, 216) * 0.23f;
            drawEmeraldBoltPolyline(canvas, segs + 1, 1.0f + burstLife * 0.35f, energy);

            if (aIdx != 2) {
                int mid = 7;
                double outAng = startAng + 0.55 * span + 0.30 * Math.sin(crackle * 0.6 + aIdx);
                float bx = boltX[mid];
                float by = boltY[mid];
                boltX[0] = bx;
                boltY[0] = by;
                float reach = isPreview
                        ? rr * (0.14f + hash2(aIdx + 3, 11, 263) * 0.12f)
                        : rr * (0.21f + valueNoise2D(aIdx + 3, crackle, 263) * 0.19f + burstLife * 0.16f);
                for (int k = 1; k <= 3; k++) {
                    float f = k / 3f;
                    double jAng = outAng + (valueNoise2D(aIdx * 11 + k, crackle, 271) - 0.5f) * 0.94;
                    boltX[k] = bx + (float) Math.cos(jAng) * reach * f;
                    boltY[k] = by + (float) Math.sin(jAng) * reach * f;
                }
                drawEmeraldBoltPolyline(canvas, 4, 0.67f, 0.62f * energy);
            }
        }

        // 4. Violent impact sparks & falling emerald embers (Deathly Hallows spell sparks reference)
        int sparkCount = isPreview ? 8 : (burstLife > 0.05f ? 14 : 9);
        for (int i = 0; i < sparkCount; i++) {
            double life = isPreview ? ((i * 0.13 + 0.22) % 1.0) : ((phase * 1.55 + i * 0.17) % 1.0);
            double ang = (i * (TAU / sparkCount) + hash2(i, 3, 281) * 0.7 + phase * 0.35) % TAU;
            float dist = rr * (0.76f + (float) life * (0.36f + burstLife * 0.28f));
            float sx = cx + (float) Math.cos(ang) * dist;
            float sy = cy + (float) Math.sin(ang) * dist + (float) (life * life * dp(16f));
            float sRad = dp((i % 3 == 0 ? 4.2f : 2.6f) * (1f - (float) life * 0.45f));
            int alpha = (int) ((1.0 - life) * (1.0 - life * 0.35) * (isPreview ? 215 : 235));
            if (alpha > 10 && sRad > 0.5f) {
                canvas.save();
                canvas.translate(sx, sy);
                canvas.scale(sRad, sRad);
                fillPaint.reset();
                fillPaint.setAntiAlias(true);
                fillPaint.setShader(avadaSparkGrad);
                fillPaint.setAlpha(alpha);
                canvas.drawCircle(0f, 0f, 1f, fillPaint);
                fillPaint.setShader(null);
                canvas.restore();
            }
        }
    }

    /** Draws a plasma fork from boltX/boltY[0..count-1]. */
    private void drawEmeraldBoltPolyline(Canvas canvas, int count, float widthScale, float alphaScale) {
        if (count < 2) return;
        tempPath.reset();
        tempPath.moveTo(boltX[0], boltY[0]);
        for (int i = 1; i < count; i++) {
            tempPath.lineTo(boltX[i], boltY[i]);
        }
        drawFilament(canvas, avadaFilament, dp(11f * widthScale), (int) (255f * alphaScale), count);
    }

    private synchronized void drawTimeTurner(Canvas canvas, float cx, float cy, float r,
                                             double t, float burstLife, boolean isPreview) {
        if (r <= 0f || isDisposed) return;
        ensureTimeTurnerTextures();
        double phase = isPreview ? 0.55 : t;
        float burst = isPreview ? 0f : Math.min(1f, Math.max(0f, burstLife));
        float y = cy - r * (isPreview ? 0.44f : 0.55f);
        float x = cx + r * (isPreview ? 0.42f : 0.62f);
        float size = r * 0.59f;
        drawFilmGlow(canvas, candleLight, x, y, size * 1.7f, size * 1.28f, 112 + (int) (burst * 89f));
        if (burst > 0.02f) {
            drawTimeTurnerRig(canvas, x - r * 0.05f, y + r * 0.02f, size * 1.17f,
                    phase - 0.19, (int) (burst * 90f));
        }
        drawTimeTurnerRig(canvas, x, y, size, phase, 255);
        for (int i = 0; i < 14; i++) {
            float age = (float) ((phase * 0.78 + i * 0.38197) % 1.0);
            float spread = hash2(i, 23, 23) - 0.5f;
            float px = x + spread * size * (0.065f + age * (0.19f + burst * 0.63f));
            float py = y + size * (age * (0.36f + burst * 0.71f) - 0.13f);
            drawFilmGlow(canvas, candleLight, px, py, size * 0.044f, size * 0.057f, (int) (207 * (1f - age)));
        }
        double glint = (phase * 0.92) % TAU;
        drawFilmGlow(canvas, candleLight, x + size * 0.82f * (float) Math.cos(glint),
                y + size * 0.72f * (float) Math.sin(glint), size * 0.24f, size * 0.075f, 215);
    }

    private void drawTimeTurnerRig(Canvas canvas, float x, float y, float r, double t, int alpha) {
        double axis = (t * 0.70) % TAU;
        drawGimbal(canvas, x, y, r, 0.28 + 0.20 * Math.sin(axis), -0.21, axis, alpha);
        drawGimbal(canvas, x, y, r * 0.79f, (t * 1.84 + 0.58) % TAU, axis + 0.30, -axis, alpha);
        drawGimbal(canvas, x, y, r * 0.58f, (t * -1.26 + 0.95) % TAU, -axis + 1.13, axis * 2.0, alpha);
        drawFilmStamp(canvas, hourglass, x, y, r * 0.50f, r * 0.69f,
                (float) (Math.sin(axis) * 13.0), alpha);
    }

    private void drawGimbal(Canvas canvas, float cx, float cy, float r,
                            double pitch, double yaw, double roll, int alpha) {
        float sinPitch = (float) Math.sin(pitch);
        float cosPitch = (float) Math.cos(pitch);
        float sinYaw = (float) Math.sin(yaw);
        float cosYaw = (float) Math.cos(yaw);
        float sinRoll = (float) Math.sin(roll);
        float cosRoll = (float) Math.cos(roll);
        int vertex = 0;
        for (int row = 0; row <= GIMBAL_MESH; row++) {
            float v = row * 2f / GIMBAL_MESH - 1f;
            for (int col = 0; col <= GIMBAL_MESH; col++) {
                float u = col * 2f / GIMBAL_MESH - 1f;
                float rotatedX = u * cosRoll - v * sinRoll;
                float rotatedY = u * sinRoll + v * cosRoll;
                float depth = rotatedY * sinPitch;
                float z = depth * cosYaw - rotatedX * sinYaw;
                float perspective = r / (1f - z * 0.17f);
                gimbalVertices[vertex++] = cx + (rotatedX * cosYaw + depth * sinYaw) * perspective;
                gimbalVertices[vertex++] = cy + rotatedY * cosPitch * perspective;
            }
        }
        filmPaint.setAlpha(alpha);
        canvas.drawBitmapMesh(brassRing, GIMBAL_MESH, GIMBAL_MESH, gimbalVertices, 0, null, 0, filmPaint);
        filmPaint.setAlpha(255);
    }

    public void drawTrail(Canvas canvas, String spellId, float ax, float ay, float bx, float by, float life, double t) {
        if (life <= 0f || "golden_snitch".equals(spellId) || "owl_post".equals(spellId)) return;
        float len = (float) Math.hypot(bx - ax, by - ay);
        if (len < 2f) return;
        float normLife = Math.min(1f, life / 0.45f);

        if ("patronus".equals(spellId)) {
            drawPatronusTrail(canvas, ax, ay, bx, by, len, normLife, t);
            return;
        }
        if ("avada_kedavra".equals(spellId) || "phoenix_flame".equals(spellId)) {
            drawAvadaTrail(canvas, ax, ay, bx, by, len, normLife, t);
            return;
        }

        normLife = Math.min(1f, life / FocusEffectDriver.TRAIL_DURATION_SECONDS);
        switch (spellId == null ? "" : spellId) {
            case "time_turner" -> drawTimeTurnerTrail(canvas, ax, ay, bx, by, len, normLife, t);
            default -> drawLumosTrail(canvas, ax, ay, bx, by, len, normLife);
        }
    }

    private synchronized void drawLumosTrail(Canvas canvas, float ax, float ay, float bx, float by,
                                             float len, float life) {
        if (isDisposed) return;
        ensureLumosBeam();
        float progress = travelProgress(life);
        float r = Math.min(dp(54f), len * 0.40f);
        float lift = r * 1.15f;
        float startY = ay - r * 0.72f;
        float endY = by - r * 0.72f;
        float x = mix(ax, bx, progress);
        float y = flightY(startY, endY, lift, progress);

        // Luminous pearl-gold-to-ice comet ribbon following the flying Lumos Maxima orb.
        for (int i = 14; i >= 1; i--) {
            float p = progress - i * 0.036f;
            if (p < 0f) continue;
            float wake = 1f - i / 15f;
            float px = mix(ax, bx, p);
            float py = flightY(startY, endY, lift, p);
            drawFilmGlow(canvas, lumosOrbGlow, px, py,
                    r * (0.14f + 0.24f * wake), r * (0.14f + 0.24f * wake),
                    Math.round(145f * life * wake));
            if (i % 2 == 0) {
                float drift = (hash2(i, 6, 19) - 0.5f) * (1f - wake) * 0.85f;
                drawFilmGlow(canvas, (i % 4 == 0) ? candleLight : iceLight,
                        px, py + r * drift, r * 0.068f * wake, r * 0.068f * wake,
                        Math.round(170f * life * wake));
            }
        }
        // Subtle departing god-ray shimmer + expanding ring at arrival.
        drawFilmStamp(canvas, lumosBeam, x, y, r * 1.55f, r * 1.55f,
                progress * 90f, Math.round(140f * life));
        if (life < 0.72f) {
            float shock = r * (0.36f + (0.72f - life) * 1.1f);
            drawFilmGlow(canvas, lumosShockGrad, bx, endY, shock, shock, Math.round(165f * life));
        }
        drawLumosOrb(canvas, x, y, r * (0.74f + 0.30f * life), progress * 6f, Math.round(255f * life));
    }

    private synchronized void drawTimeTurnerTrail(Canvas canvas, float ax, float ay, float bx, float by,
                                                   float len, float life, double t) {
        if (isDisposed) return;
        ensureTimeTurnerTextures();
        float progress = travelProgress(life);
        float r = Math.min(dp(35f), len * 0.34f);
        float startY = ay - r * 1.18f;
        float endY = by - r * 1.18f;
        float lift = r * 1.20f;
        for (int i = 16; i >= 0; i--) {
            float p = progress - i * 0.033f;
            if (p < 0f) continue;
            float x = mix(ax, bx, p);
            float y = flightY(startY, endY, lift, p);
            float fade = (1f - i / 17f) * life;
            double phase = (i * 1.78 - t * 3.2) % TAU;
            float spread = (float) Math.sin(phase) * r * (0.17f + i * 0.032f);
            drawFilmGlow(canvas, candleLight, x, y + spread, r * 0.16f, r * 0.078f, (int) (220 * fade));
            drawFilmGlow(canvas, iceLight, x, y - spread * 0.85f, r * 0.094f, r * 0.075f, (int) (96 * fade));
            if (i % 4 == 0) {
                drawFilmGlow(canvas, candleLight, x, y, r * 1.13f, r * 0.76f, (int) (83 * fade));
                drawGimbal(canvas, x, y, r * (0.80f + i * 0.036f),
                        phase, 0.41, phase * 0.66, (int) (99 * fade));
            }
        }
        float x = mix(ax, bx, progress);
        float y = flightY(startY, endY, lift, progress);
        drawTimeTurnerRig(canvas, x, y, r, t + progress * 2.2, (int) (255 * life));
    }

    private static float travelProgress(float life) {
        // Finish the flight before the trail exposure fades.
        float progress = Math.min(1f, (1f - life) * 1.72f);
        return progress * progress * (3f - 2f * progress);
    }

    private static float mix(float from, float to, float fraction) {
        return from + (to - from) * fraction;
    }

    private static float flightY(float from, float to, float lift, float fraction) {
        return mix(from, to, fraction) - lift * 4f * fraction * (1f - fraction);
    }

    /** Multi-strand silvery-blue Patronus vapor stream arcing between focused dock icons. */
    private synchronized void drawPatronusTrail(Canvas canvas, float ax, float ay, float bx, float by,
                                                float len, float normLife, double t) {
        if (isDisposed) return;
        ensureFilament(false);
        float nx = -(by - ay) / len;
        float ny = (bx - ax) / len;
        float fade = normLife * normLife;
        float lift = -dp(20f) * (0.4f + 0.6f * normLife);

        // Broad wake has the same feathered edges as the shield.
        tempPath.reset();
        tempPath.moveTo(ax, ay);
        tempPath.quadTo((ax + bx) * 0.5f, (ay + by) * 0.5f + lift, bx, by);
        drawFilament(canvas, patronusFilament, dp(20f * normLife + 8f), (int) (fade * 167f), 1.3f);

        // 3 intertwined translucent silver vapor filaments
        for (int s = 0; s < 3; s++) {
            float amp = dp(9f + s * 5.2f) * (1.15f - normLife * 0.40f);
            double ph = t * 9.0 + s * 2.1;
            tempPath.reset();
            int steps = 10;
            for (int i = 0; i <= steps; i++) {
                float u = i / (float) steps;
                float env = (float) Math.sin(u * Math.PI);
                float baseX = ax + (bx - ax) * u;
                float baseY = ay + (by - ay) * u + lift * 0.55f * env;
                float wave = (float) Math.sin(u * Math.PI * (2.5 + s * 0.7) + ph) * amp * env;
                float px = baseX + nx * wave;
                float py = baseY + ny * wave;
                if (i == 0) tempPath.moveTo(px, py);
                else tempPath.lineTo(px, py);
            }
            drawFilament(canvas, patronusFilament, dp(6.7f - s * 0.9f),
                    (int) (fade * (210f - s * 35f)), (float) (ph % TAU));
        }

        // Trailing silvery motes peeling off the vapor stream
        for (int i = 0; i < 8; i++) {
            float u = (i + 0.5f) / 8f;
            float spread = (hash2(i, 9, 307) - 0.5f) * dp(30f) * (1.25f - normLife * 0.6f);
            float mx = ax + (bx - ax) * u + nx * spread;
            float my = ay + (by - ay) * u + ny * spread + lift * 0.45f * (float) Math.sin(u * Math.PI);
            float rad = dp(3.4f * normLife + 1.1f);
            canvas.save();
            canvas.translate(mx, my);
            canvas.scale(rad, rad);
            fillPaint.reset();
            fillPaint.setAntiAlias(true);
            fillPaint.setShader(patronusMoteGrad);
            fillPaint.setAlpha((int) (fade * 225f));
            canvas.drawCircle(0f, 0f, 1f, fillPaint);
            fillPaint.setShader(null);
            canvas.restore();
        }
    }

    /** The brightest part of the strike falls away quickly, leaving a dimmer wake. */
    private synchronized void drawAvadaTrail(Canvas canvas, float ax, float ay, float bx, float by,
                                             float len, float normLife, double t) {
        if (isDisposed) return;
        ensureFilament(true);
        float nx = -(by - ay) / len;
        float ny = (bx - ax) / len;
        float crackle = (float) ((t * 11.3) % 4096.0);
        float alpha = (float) Math.pow(normLife, 0.65);

        tempPath.reset();
        tempPath.moveTo(ax, ay);
        tempPath.quadTo((ax + bx) * 0.5f + nx * dp(12f), (ay + by) * 0.5f + ny * dp(12f), bx, by);
        drawFilament(canvas, avadaFilament, dp(24f * normLife + 6f), (int) (alpha * 68f), 2.4f);

        // 2. Primary jagged Killing Curse bolt (11 segments, 3-pass plasma core)
        final int segs = 11;
        float jitterAmp = Math.min(dp(24f), len * 0.13f);
        for (int i = 0; i <= segs; i++) {
            float u = i / (float) segs;
            float env = (float) Math.sin(u * Math.PI);
            float jitter = valueNoise2D(i * 0.76f, crackle, 331) - 0.5f;
            float fine = (hash2(i, 7, 337) - 0.5f) * 0.24f;
            float off = (jitter + fine) * 2f * jitterAmp * env;
            boltX[i] = ax + (bx - ax) * u + nx * off;
            boltY[i] = ay + (by - ay) * u + ny * off;
        }
        drawEmeraldBoltPolyline(canvas, segs + 1, 1.18f * normLife + 0.35f, alpha);
        float hit = normLife * normLife;
        drawFilmGlow(canvas, avadaCoreGrad, bx, by, dp(40f + 22f * (1f - normLife)),
                dp(36f + 18f * (1f - normLife)), (int) (227f * hit));

        // 3. Secondary erratic forked plasma filament arching boldly above/below main strike (DH duel ref)
        final int subSegs = 7;
        for (int i = 0; i <= subSegs; i++) {
            float u = 0.08f + (i / (float) subSegs) * 0.84f;
            float env = (float) Math.sin((i / (float) subSegs) * Math.PI);
            float arch = dp(27f) * env * (float) Math.cos(crackle * 0.52f);
            float off = arch + (valueNoise2D(i + 21, crackle, 349) - 0.5f) * dp(18f) * env;
            boltX[i] = ax + (bx - ax) * u + nx * off;
            boltY[i] = ay + (by - ay) * u + ny * off;
        }
        drawEmeraldBoltPolyline(canvas, subSegs + 1, 0.72f * normLife + 0.22f, alpha * 0.59f);

        // 4. Shower of bright white-emerald sparks shedding downward from the bolt
        float fall = (1f - normLife) * dp(26f);
        for (int i = 0; i < 8; i++) {
            float u = 0.08f + (i / 8f) * 0.84f;
            float sx = ax + (bx - ax) * u + (hash2(i, 5, 367) - 0.5f) * dp(18f);
            float sy = ay + (by - ay) * u + (hash2(i, 8, 379) - 0.2f) * dp(18f) + fall * (0.5f + hash2(i, 2, 389));
            float rad = dp((i % 2 == 0 ? 3.8f : 2.3f) * normLife + 0.8f);
            canvas.save();
            canvas.translate(sx, sy);
            canvas.scale(rad, rad);
            fillPaint.reset();
            fillPaint.setAntiAlias(true);
            fillPaint.setShader(avadaSparkGrad);
            fillPaint.setAlpha((int) (alpha * 235f));
            canvas.drawCircle(0f, 0f, 1f, fillPaint);
            fillPaint.setShader(null);
            canvas.restore();
        }
    }

    public void drawStaticPreview(Canvas canvas, String spellId, int width, int height) {
        canvas.drawColor(Color.TRANSPARENT);
        float cx = width * 0.5f;
        float cy = height * 0.52f;
        float r = Math.min(width, height) * 0.30f;

        if ("golden_snitch".equals(spellId)) {
            drawSnitchSelectionRing(canvas, cx, cy, r * 1.15f);
        } else if (!"owl_post".equals(spellId)) {
            drawTechnique(canvas, spellId, cx, cy, r * 1.28f, 1600L, 0f, true);
        }

        // Sample Hogwarts prop icon in center of preview
        Bitmap sample = getSamplePreviewIcon();
        float iconSize = r * 1.48f;
        if (sample != null && !sample.isRecycled()) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setFilterBitmap(true);
            paint.setAlpha(255);
            dstRect.set(cx - iconSize * 0.5f, cy - iconSize * 0.5f, cx + iconSize * 0.5f, cy + iconSize * 0.5f);
            canvas.drawBitmap(sample, null, dstRect, paint);
        } else {
            fillPaint.reset();
            fillPaint.setAntiAlias(true);
            fillPaint.setColor(0xFF2A1F30);
            tempOval.set(cx - r * 0.65f, cy - r * 0.65f, cx + r * 0.65f, cy + r * 0.65f);
            canvas.drawRoundRect(tempOval, dp(10f), dp(10f), fillPaint);
        }

        if ("golden_snitch".equals(spellId)) {
            drawTechnique(canvas, spellId, cx, cy, r * 1.15f, 1600L, 0f, true);
        } else if ("owl_post".equals(spellId)) {
            drawOwl(canvas, cx, cy - r * 0.62f, r * 1.13f, 0L, true);
        }
    }

    private synchronized void drawOwl(Canvas canvas, float cx, float cy, float r, long now, boolean still) {
        if (r <= 0f || isDisposed) return;
        Bitmap atlas = ensureBitmap(HogwartsOwl.PLATE);
        Bitmap poses = still || atlas == null ? null : ensureBitmap(HogwartsOwl.POSES);
        owl.draw(canvas, atlas, poses, cx, cy, r, now, still);
        if (atlas == null) {
            drawFilmGlow(canvas, candleLight, cx, cy, r * 0.42f, r * 0.15f, 121);
        }
    }

    void hopOwlTo(float cx, float cy, float r, long now) {
        owl.hopTo(cx, cy, r, now);
    }

    void resetOwl() {
        owl.reset();
    }

    private synchronized Bitmap getSamplePreviewIcon() {
        if (samplePreviewIcon != null && !samplePreviewIcon.isRecycled()) return samplePreviewIcon;
        if (isDisposed) return null;
        try (InputStream is = ActiveTheme.current().assets().openStream("icons/icon-lampa.webp")) {
            samplePreviewIcon = BitmapFactory.decodeStream(is);
        } catch (Exception ignored) {}
        return samplePreviewIcon;
    }
}
