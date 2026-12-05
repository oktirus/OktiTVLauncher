package ua.oktirus.tv.okti.effects;

import ua.oktirus.tv.okti.theme.ActiveTheme;

import android.content.Context;
import android.graphics.*;


import java.io.InputStream;
import java.util.*;

/**
 * Hardware-accelerated Harry Potter Cinema Focus Spell Renderer.
 * Supports 6 cohesive Hogwarts focus spells:
 *  - golden_snitch: Darting Golden Snitch companion (chroma-keyed idle + flight sprites with shared scale,
 *    natural arc tilt, squash-and-stretch, grounded shadow, and stardust trail)
 *  - patronus: Expecto Patronum silvery-blue protective mist rings & starlight shield
 *  - lumos: Lumos Maxima Prisoner-of-Azkaban blue-white anamorphic wand lens flare & sparks
 *  - phoenix_flame: Fawkes crimson-gold flame wreath & ruby embers
 *  - time_turner: Rotating engraved gold astrolabe rings & sand-glass pulse
 *  - owl_post: Orbiting snowy-owl feathers & golden seal glints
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
    private Bitmap samplePreviewIcon;

    // Articulated 3-part photorealistic Golden Snitch rig segmented once from golden_snitch-idle
    private Bitmap snitchRigSource;
    private Bitmap snitchSphereBmp;
    private Bitmap snitchLeftWingBmp;
    private Bitmap snitchRightWingBmp;
    private final RadialGradient snitchGoldGlowGrad;
    private final RadialGradient snitchSparkGrad;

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
        return Collections.emptySet();
    }

    public synchronized Bitmap ensureBitmap(String name) {
        Bitmap bmp = bitmaps.get(name);
        if (bmp != null && !bmp.isRecycled()) return bmp;
        if (isDisposed) return null;

        if (!requestTokens.containsKey(name)) {
            final long token = ++nextRequestToken;
            requestTokens.put(name, token);
            final long gen = cacheGeneration;
            final ua.oktirus.tv.okti.theme.ThemeAssetProvider provider = ActiveTheme.current().assets();

            try {
                decodeExecutor.execute(() -> {
                    synchronized (HogwartsSpellRenderer.this) {
                        Long activeToken = requestTokens.get(name);
                        if (isDisposed || gen != cacheGeneration || activeToken == null || activeToken != token) {
                            return;
                        }
                    }
                    Bitmap loaded = decodePlateFromAssets(provider, name);
                    mainHandler.post(() -> commitDecodedBitmap(name, token, gen, loaded));
                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                requestTokens.remove(name);
            }
        }
        return null;
    }

    private Bitmap decodePlateFromAssets(ua.oktirus.tv.okti.theme.ThemeAssetProvider provider, String name) {
        try (InputStream is = provider.openStream("effects/effect-" + name + ".webp")) {
            return BitmapFactory.decodeStream(is);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void commitDecodedBitmap(String name, long token, long gen, Bitmap loaded) {
        boolean shouldRecycle = false;
        boolean notify = false;

        synchronized (this) {
            Long activeToken = requestTokens.get(name);
            if (!isDisposed && gen == cacheGeneration && activeToken != null && activeToken == token) {
                requestTokens.remove(name);
                if (loaded != null && !loaded.isRecycled()) {
                    Bitmap existing = bitmaps.get(name);
                    if (existing != null && !existing.isRecycled()) {
                        shouldRecycle = true;
                    } else {
                        bitmaps.put(name, loaded);
                        notify = true;
                    }
                }
            } else {
                shouldRecycle = true;
                if (activeToken != null && activeToken == token) requestTokens.remove(name);
            }
        }

        if (shouldRecycle && loaded != null && !loaded.isRecycled()) loaded.recycle();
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
        cacheGeneration++;
        requestTokens.clear();
        decodeExecutor.getQueue().clear();
        if (!keep.contains("golden_snitch-idle")) {
            recycleSnitchRig();
        }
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
        cacheGeneration++;
        requestTokens.clear();
        decodeExecutor.getQueue().clear();
        recycleSnitchRig();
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
        isDisposed = true;
        cacheGeneration++;
        requestTokens.clear();
        loadListeners.clear();
        recycleSnitchRig();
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
        } else if ("phoenix_flame".equals(id)) {
            drawPhoenixFlame(canvas, cx, cy, r, t, burstLife, isPreview);
        } else if ("time_turner".equals(id)) {
            drawTimeTurner(canvas, cx, cy, r, t, burstLife, isPreview);
        } else if ("owl_post".equals(id)) {
            drawOwlPost(canvas, cx, cy, r, t, burstLife, isPreview);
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

    private void drawPatronus(Canvas canvas, float cx, float cy, float r, double t, float burstLife, boolean isPreview) {
        double phase = isPreview ? 1.1 : t;
        float pulse = 1.0f + (float) Math.sin(phase * 2.4) * 0.04f + burstLife * 0.14f;
        float rr = r * 1.02f * pulse;

        // Soft layered silver-blue mist rings (multi-pass strokes, hardware-safe)
        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0x268CD8FF);
        strokePaint.setStrokeWidth(dp(14f));
        canvas.drawCircle(cx, cy, rr * 0.88f, strokePaint);

        strokePaint.setColor(0x55BCE8FF);
        strokePaint.setStrokeWidth(dp(5f));
        canvas.drawCircle(cx, cy, rr * 0.92f, strokePaint);

        strokePaint.setColor(0xD8F4FFFF);
        strokePaint.setStrokeWidth(dp(2f));
        canvas.drawCircle(cx, cy, rr * 0.94f, strokePaint);

        // Swirling protective arcs
        for (int i = 0; i < 3; i++) {
            float startDeg = (float) (((phase * (52.0 + i * 18.0) * (i % 2 == 0 ? 1 : -1)) + i * 120.0) % 360.0);
            float arcR = rr * (0.78f + i * 0.12f);
            tempOval.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR);
            strokePaint.setColor(i == 0 ? 0xCCF0FBFF : 0x8896D6FF);
            strokePaint.setStrokeWidth(dp(2.6f - i * 0.4f));
            canvas.drawArc(tempOval, startDeg, 95f, false, strokePaint);
        }

        // Orbiting silver Patronus motes
        fillPaint.reset();
        fillPaint.setAntiAlias(true);
        fillPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 10; i++) {
            double ang = (phase * 1.45 + i * (TAU / 10.0)) % TAU;
            float dist = rr * (0.86f + 0.16f * (float) Math.sin(phase * 2.0 + i));
            float px = cx + (float) Math.cos(ang) * dist;
            float py = cy + (float) Math.sin(ang) * dist;
            fillPaint.setColor(i % 2 == 0 ? Color.WHITE : 0xFF9CD8FF);
            fillPaint.setAlpha(210);
            canvas.drawCircle(px, py, dp(2.0f + (i % 3) * 0.8f), fillPaint);
        }
    }

    private void drawLumos(Canvas canvas, float cx, float cy, float r, double t, float burstLife, boolean isPreview) {
        double phase = isPreview ? 0.8 : t;
        float pulse = 1.0f + (float) Math.sin(phase * 3.0) * 0.045f + burstLife * 0.15f;
        float rr = r * 1.02f * pulse;

        // Cinematic blue-white Lumos Maxima lens flare aura (Prisoner of Azkaban style)
        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0x2E7FD4FF);
        strokePaint.setStrokeWidth(dp(18f));
        canvas.drawCircle(cx, cy, rr * 0.84f, strokePaint);

        strokePaint.setColor(0x77C4ECFF);
        strokePaint.setStrokeWidth(dp(6f));
        canvas.drawCircle(cx, cy, rr * 0.90f, strokePaint);

        strokePaint.setColor(0xF0F5FBFF);
        strokePaint.setStrokeWidth(dp(2.2f));
        canvas.drawCircle(cx, cy, rr * 0.92f, strokePaint);

        // Anamorphic starburst rays
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            double ang = ((phase * 0.35) + i * (TAU / 8.0)) % TAU;
            float inner = rr * 0.94f;
            float outer = rr * (i % 2 == 0 ? 1.20f : 1.08f);
            strokePaint.setColor(i % 2 == 0 ? 0xDDF2FBFF : 0x886BC5FF);
            strokePaint.setStrokeWidth(dp(i % 2 == 0 ? 2.2f : 1.4f));
            canvas.drawLine(
                    cx + (float) Math.cos(ang) * inner, cy + (float) Math.sin(ang) * inner,
                    cx + (float) Math.cos(ang) * outer, cy + (float) Math.sin(ang) * outer,
                    strokePaint);
        }

        // Rising warm sparks
        fillPaint.reset();
        fillPaint.setAntiAlias(true);
        fillPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 8; i++) {
            double drift = (phase * 0.55 + i * 0.19) % 1.0;
            double ang = i * (TAU / 8.0) + Math.sin(phase + i) * 0.25;
            float px = cx + (float) Math.cos(ang) * (rr * 0.95f);
            float py = cy + (float) Math.sin(ang) * (rr * 0.95f) - (float) (drift * dp(18f));
            fillPaint.setColor(0xFFFFF4CC);
            fillPaint.setAlpha((int) ((1.0 - drift) * 220));
            canvas.drawCircle(px, py, dp(2.2f), fillPaint);
        }
    }

    private void drawPhoenixFlame(Canvas canvas, float cx, float cy, float r, double t, float burstLife, boolean isPreview) {
        double phase = isPreview ? 1.4 : t;
        float rr = r * (1.02f + burstLife * 0.14f);

        // Ruby-amber glowing outer ring
        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0x33D94E34);
        strokePaint.setStrokeWidth(dp(15f));
        canvas.drawCircle(cx, cy, rr * 0.88f, strokePaint);

        strokePaint.setColor(0x99F07842);
        strokePaint.setStrokeWidth(dp(4f));
        canvas.drawCircle(cx, cy, rr * 0.92f, strokePaint);

        // Stylized hand-drawn flame tongues around perimeter
        fillPaint.reset();
        fillPaint.setAntiAlias(true);
        fillPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 12; i++) {
            double ang = ((phase * 0.8) + i * (TAU / 12.0)) % TAU;
            float sway = (float) Math.sin(phase * 4.5 + i * 1.7) * 0.14f;
            float baseR = rr * 0.88f;
            float tipR = rr * (1.14f + 0.10f * (float) Math.sin(phase * 3.8 + i * 2.1));
            float bx1 = cx + (float) Math.cos(ang - 0.16) * baseR;
            float by1 = cy + (float) Math.sin(ang - 0.16) * baseR;
            float bx2 = cx + (float) Math.cos(ang + 0.16) * baseR;
            float by2 = cy + (float) Math.sin(ang + 0.16) * baseR;
            float tx = cx + (float) Math.cos(ang + sway) * tipR;
            float ty = cy + (float) Math.sin(ang + sway) * tipR;
            tempPath.reset();
            tempPath.moveTo(bx1, by1);
            tempPath.quadTo(tx, ty, bx2, by2);
            tempPath.close();
            fillPaint.setColor(i % 2 == 0 ? 0xCCDE4F34 : 0xDDF2B64C);
            canvas.drawPath(tempPath, fillPaint);
        }
    }

    private void drawTimeTurner(Canvas canvas, float cx, float cy, float r, double t, float burstLife, boolean isPreview) {
        double phase = isPreview ? 0.6 : t;
        float rr = r * (1.04f + burstLife * 0.12f);

        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);

        // Outer antique engraved gold ring
        strokePaint.setColor(0x55E6B84C);
        strokePaint.setStrokeWidth(dp(8f));
        canvas.drawCircle(cx, cy, rr * 0.96f, strokePaint);

        strokePaint.setColor(0xFFF2CC6B);
        strokePaint.setStrokeWidth(dp(2.2f));
        canvas.drawCircle(cx, cy, rr * 0.96f, strokePaint);

        // Rotating engraved tick marks on outer astrolabe ring
        canvas.save();
        canvas.translate(cx, cy);
        float outerRot = (float) ((phase * 24.0) % 360.0);
        canvas.rotate(outerRot);
        strokePaint.setColor(0xFFF6ECD4);
        strokePaint.setStrokeWidth(dp(1.4f));
        for (int i = 0; i < 24; i++) {
            double ang = i * (TAU / 24.0);
            float inR = rr * (i % 3 == 0 ? 0.87f : 0.91f);
            float outR = rr * 0.98f;
            canvas.drawLine((float) Math.cos(ang) * inR, (float) Math.sin(ang) * inR,
                    (float) Math.cos(ang) * outR, (float) Math.sin(ang) * outR, strokePaint);
        }
        canvas.restore();

        // Counter-rotating tilted elliptical inner gimbal ring
        canvas.save();
        canvas.translate(cx, cy);
        float innerRot = (float) ((-phase * 38.0) % 360.0);
        canvas.rotate(innerRot);
        strokePaint.setColor(0xCCF3D895);
        strokePaint.setStrokeWidth(dp(2.0f));
        tempOval.set(-rr * 0.92f, -rr * 0.72f, rr * 0.92f, rr * 0.72f);
        canvas.drawOval(tempOval, strokePaint);
        canvas.restore();
    }

    private void drawOwlPost(Canvas canvas, float cx, float cy, float r, double t, float burstLife, boolean isPreview) {
        double phase = isPreview ? 0.9 : t;
        float rr = r * (1.02f + burstLife * 0.12f);

        // Soft parchment-gold halo ring
        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0x55F6ECD4);
        strokePaint.setStrokeWidth(dp(3.0f));
        canvas.drawCircle(cx, cy, rr * 0.92f, strokePaint);

        // 5 orbiting snowy-owl feathers
        fillPaint.reset();
        fillPaint.setAntiAlias(true);
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStrokeWidth(dp(1.3f));
        strokePaint.setColor(0xFF3A281C);

        for (int i = 0; i < 5; i++) {
            double ang = (phase * 1.15 + i * (TAU / 5.0)) % TAU;
            float fx = cx + (float) Math.cos(ang) * (rr * 0.96f);
            float fy = cy + (float) Math.sin(ang) * (rr * 0.96f);
            float rotDeg = (float) ((Math.toDegrees(ang) + 90.0 + Math.sin(phase * 2.5 + i) * 14.0) % 360.0);

            canvas.save();
            canvas.translate(fx, fy);
            canvas.rotate(rotDeg);
            float fw = dp(11f);
            float fh = dp(4.5f);
            tempPath.reset();
            tempPath.moveTo(-fw, 0);
            tempPath.quadTo(0, -fh, fw, 0);
            tempPath.quadTo(0, fh, -fw, 0);
            tempPath.close();
            fillPaint.setColor(i % 2 == 0 ? 0xFFFBF4E4 : 0xFFE8DBC2);
            canvas.drawPath(tempPath, fillPaint);
            canvas.drawPath(tempPath, strokePaint);
            canvas.drawLine(-fw * 0.8f, 0, fw * 0.9f, 0, strokePaint);
            canvas.restore();
        }
    }

    public void drawTrail(Canvas canvas, String spellId, float ax, float ay, float bx, float by, float life, double t) {
        if (life <= 0f || "golden_snitch".equals(spellId)) return;
        float progress = 1f - (life / 0.45f);
        int color = "patronus".equals(spellId) ? 0xFF9CD8FF
                : "lumos".equals(spellId) ? 0xFF6BC5FF
                : "phoenix_flame".equals(spellId) ? 0xFFF07855
                : "owl_post".equals(spellId) ? 0xFFF6ECD4
                : 0xFFE6B655;

        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(color);
        strokePaint.setAlpha((int) (Math.min(1f, life * 2.0f) * 130));
        strokePaint.setStrokeWidth(dp(3.0f));
        float midX = (ax + bx) * 0.5f;
        float midY = Math.min(ay, by) - dp(24f) * (1f - progress * 0.5f);
        tempPath.reset();
        tempPath.moveTo(ax, ay);
        tempPath.quadTo(midX, midY, bx, by);
        canvas.drawPath(tempPath, strokePaint);
    }

    public void drawStaticPreview(Canvas canvas, String spellId, int width, int height) {
        canvas.drawColor(Color.TRANSPARENT);
        float cx = width * 0.5f;
        float cy = height * 0.52f;
        float r = Math.min(width, height) * 0.30f;

        if ("golden_snitch".equals(spellId)) {
            drawSnitchSelectionRing(canvas, cx, cy, r * 1.15f);
        } else {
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
        }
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
