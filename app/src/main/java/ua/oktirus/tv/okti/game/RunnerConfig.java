package ua.oktirus.tv.okti.game;

import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONObject;

import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.theme.ThemeAssetProvider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 100% data-driven configuration for the unified Okti TV mini-game (UnifiedRunner).
 * Supports Naruto (2 heroes), Studio Ghibli (3 heroes), Hogwarts Cinema (3 heroes),
 * builtin fallback, and any future theme pack without writing theme-specific Java game classes.
 */
public final class RunnerConfig {
    public static final class HeroDef {
        public final String id;
        public final String name;
        public final String shortName;
        public final String motto;
        public final double width;
        public final double height;
        public final double cadence;
        public final String hopStyle;      // "none", "steps", "sine"
        public final double hopAmplitude;
        public final float shadowWidth;
        public final String spriteFormat;  // "grid_4x2", "strip_5x1", "pair_2", "procedural"
        public final boolean animatedJump;
        public final String motionAsset;
        public final String slideAsset;
        public final String idleAsset;
        public final String jumpAsset;
        public final float drawW;
        public final float drawH;
        public final float slideDrawW;
        public final float slideDrawH;
        public final float baselineRatio;
        public final int primaryColor;
        public final int accentColor;

        public HeroDef(String id, String name, String shortName, String motto,
                       double width, double height, double cadence, String hopStyle, double hopAmplitude,
                       float shadowWidth, String spriteFormat, boolean animatedJump,
                       String motionAsset, String slideAsset, String idleAsset, String jumpAsset,
                       float drawW, float drawH, float slideDrawW, float slideDrawH, float baselineRatio,
                       int primaryColor, int accentColor) {
            this.id = id;
            this.name = name;
            this.shortName = shortName;
            this.motto = motto;
            this.width = width;
            this.height = height;
            this.cadence = cadence;
            this.hopStyle = hopStyle;
            this.hopAmplitude = hopAmplitude;
            this.shadowWidth = shadowWidth;
            this.spriteFormat = spriteFormat;
            this.animatedJump = animatedJump && "grid_4x2".equals(spriteFormat);
            this.motionAsset = motionAsset;
            this.slideAsset = slideAsset;
            this.idleAsset = idleAsset;
            this.jumpAsset = jumpAsset;
            this.drawW = drawW;
            this.drawH = drawH;
            this.slideDrawW = slideDrawW;
            this.slideDrawH = slideDrawH;
            this.baselineRatio = baselineRatio;
            this.primaryColor = primaryColor;
            this.accentColor = accentColor;
        }
    }

    public static final class ObstacleDef {
        public final String slot;          // "low", "tall", "aerial"
        public final String kind;
        public final double width;
        public final double height;
        public final List<String> frames;
        public final float spinDegPerSec;
        public final float padPx;
        public final String fallbackShape; // "log", "stake", "shuriken", "cauldron", "tower", "bludger", "rock"
        public final int primaryColor;
        public final int secondaryColor;

        public ObstacleDef(String slot, String kind, double width, double height,
                           List<String> frames, float spinDegPerSec, float padPx,
                           String fallbackShape, int primaryColor, int secondaryColor) {
            this.slot = slot;
            this.kind = kind;
            this.width = width;
            this.height = height;
            this.frames = Collections.unmodifiableList(frames);
            this.spinDegPerSec = spinDegPerSec;
            this.padPx = padPx;
            this.fallbackShape = fallbackShape;
            this.primaryColor = primaryColor;
            this.secondaryColor = secondaryColor;
        }
    }

    public final String title;
    public final String readyTitle;
    public final String readyDesc;
    public final String readyCta;
    public final String pauseTitle;
    public final String overTitle;
    public final String footerHint;

    public final String backdropAsset;
    public final float backdropScrollFactor;
    public final String groundAsset;
    public final int stageBgColor;
    public final int roadColor;
    public final int roadTrimColor;
    public final int roadDashColor;
    public final int dustColor;

    public final List<HeroDef> heroes;
    public final ObstacleDef lowObstacle;
    public final ObstacleDef tallObstacle;
    public final ObstacleDef aerialObstacle;

    public RunnerConfig(String title, String readyTitle, String readyDesc, String readyCta,
                        String pauseTitle, String overTitle, String footerHint,
                        String backdropAsset, float backdropScrollFactor, String groundAsset,
                        int stageBgColor, int roadColor, int roadTrimColor, int roadDashColor, int dustColor,
                        List<HeroDef> heroes, ObstacleDef lowObstacle, ObstacleDef tallObstacle, ObstacleDef aerialObstacle) {
        this.title = title;
        this.readyTitle = readyTitle;
        this.readyDesc = readyDesc;
        this.readyCta = readyCta;
        this.pauseTitle = pauseTitle;
        this.overTitle = overTitle;
        this.footerHint = footerHint;
        this.backdropAsset = backdropAsset;
        this.backdropScrollFactor = backdropScrollFactor;
        this.groundAsset = groundAsset;
        this.stageBgColor = stageBgColor;
        this.roadColor = roadColor;
        this.roadTrimColor = roadTrimColor;
        this.roadDashColor = roadDashColor;
        this.dustColor = dustColor;
        this.heroes = Collections.unmodifiableList(heroes);
        this.lowObstacle = lowObstacle;
        this.tallObstacle = tallObstacle;
        this.aerialObstacle = aerialObstacle;
    }

    public HeroDef findHero(String heroId) {
        if (heroId != null) {
            for (HeroDef h : heroes) {
                if (heroId.equals(h.id)) return h;
            }
        }
        return heroes.get(0);
    }

    public ObstacleDef obstacleForSlot(String slot) {
        if ("aerial".equals(slot)) return aerialObstacle;
        if ("tall".equals(slot)) return tallObstacle;
        return lowObstacle;
    }

    public static RunnerConfig defaultBuiltin() {
        List<HeroDef> heroes = List.of(
                new HeroDef("spark", "Іскра Okti", "Іскра", "Легкий політ крізь нічний горизонт.",
                        54.0, 72.0, 10.0, "sine", 5.5, 36f, "procedural", false,
                        "", "", "", "", 116f, 116f, 116f, 70f, 0.96f,
                        Color.parseColor("#5bc0eb"), Color.parseColor("#f2c576")),
                new HeroDef("comet", "Комета", "Комета", "Швидший за тінь між зірками.",
                        58.0, 68.0, 11.2, "sine", 7.0, 38f, "procedural", false,
                        "", "", "", "", 116f, 116f, 116f, 70f, 0.96f,
                        Color.parseColor("#f2c576"), Color.parseColor("#ff9d47"))
        );
        ObstacleDef low = new ObstacleDef("low", "rock", 62.0, 48.0, Collections.emptyList(), 0f, 6f,
                "log", Color.parseColor("#243b59"), Color.parseColor("#5bc0eb"));
        ObstacleDef tall = new ObstacleDef("tall", "pillar", 42.0, 74.0, Collections.emptyList(), 0f, 6f,
                "stake", Color.parseColor("#1d334f"), Color.parseColor("#f2c576"));
        ObstacleDef aerial = new ObstacleDef("aerial", "orb", 42.0, 36.0, Collections.emptyList(), 360f, 8f,
                "shuriken", Color.parseColor("#5bc0eb"), Color.parseColor("#eef4fa"));
        return new RunnerConfig(
                "Okti Runner",
                "Горизонт кличе.",
                "Перестрибуй перешкоди на шляху.\nПригинайся під летючими перешкодами.",
                "OK · Рушай",
                "Пауза",
                "Забіг завершено",
                "↑ / OK — стрибок  •  ↓ — підкат  •  ←/→ — герой  •  Back — вихід",
                "", 0.35f, "",
                Color.parseColor("#0b1320"),
                Color.parseColor("#16263d"),
                Color.parseColor("#5bc0eb"),
                Color.parseColor("#2a4263"),
                Color.parseColor("#8acde8"),
                heroes, low, tall, aerial
        );
    }

    public static RunnerConfig parse(JSONObject obj) throws IOException {
        if (obj == null) return defaultBuiltin();
        RunnerConfig def = defaultBuiltin();

        List<HeroDef> heroes = new ArrayList<>();
        JSONArray heroArr = obj.optJSONArray("heroes");
        if (heroArr != null) {
            for (int i = 0; i < heroArr.length(); i++) {
                JSONObject h = heroArr.optJSONObject(i);
                if (h == null) continue;
                String id = h.optString("id", "hero_" + i).trim();
                String name = h.optString("name", id);
                heroes.add(new HeroDef(
                        id,
                        name,
                        h.optString("shortName", name),
                        h.optString("motto", ""),
                        Math.max(12.0, h.optDouble("width", 56.0)),
                        Math.max(12.0, h.optDouble("height", 76.0)),
                        Math.max(0.5, h.optDouble("cadence", 10.0)),
                        h.optString("hopStyle", "sine"),
                        Math.max(0.0, h.optDouble("hopAmplitude", 5.0)),
                        Math.max(4f, (float) h.optDouble("shadowWidth", 38.0)),
                        h.optString("spriteFormat", "grid_4x2"),
                        h.optBoolean("animatedJump", false),
                        safePath(h.optString("motionAsset", "")),
                        safePath(h.optString("slideAsset", "")),
                        safePath(h.optString("idleAsset", "")),
                        safePath(h.optString("jumpAsset", "")),
                        Math.max(16f, (float) h.optDouble("drawW", 120.0)),
                        Math.max(16f, (float) h.optDouble("drawH", 120.0)),
                        Math.max(16f, (float) h.optDouble("slideDrawW", 136.0)),
                        Math.max(16f, (float) h.optDouble("slideDrawH", 136.0)),
                        Math.max(0.1f, Math.min(1.5f, (float) h.optDouble("baselineRatio", 249.0 / 256.0))),
                        parseColor(h.optString("primaryColor", ""), Color.parseColor("#5bc0eb")),
                        parseColor(h.optString("accentColor", ""), Color.parseColor("#f2c576"))
                ));
            }
        }
        if (heroes.isEmpty()) heroes = new ArrayList<>(def.heroes);

        JSONObject obsObj = obj.optJSONObject("obstacles");
        ObstacleDef low = parseObstacle(obsObj != null ? obsObj.optJSONObject("low") : null, def.lowObstacle);
        ObstacleDef tall = parseObstacle(obsObj != null ? obsObj.optJSONObject("tall") : null, def.tallObstacle);
        ObstacleDef aerial = parseObstacle(obsObj != null ? obsObj.optJSONObject("aerial") : null, def.aerialObstacle);

        return new RunnerConfig(
                obj.optString("title", def.title),
                obj.optString("readyTitle", def.readyTitle),
                obj.optString("readyDesc", def.readyDesc),
                obj.optString("readyCta", def.readyCta),
                obj.optString("pauseTitle", def.pauseTitle),
                obj.optString("overTitle", def.overTitle),
                obj.optString("footerHint", def.footerHint),
                safePath(obj.optString("backdropAsset", "")),
                (float) obj.optDouble("backdropScrollFactor", 0.35),
                safePath(obj.optString("groundAsset", "")),
                parseColor(obj.optString("stageBgColor", ""), def.stageBgColor),
                parseColor(obj.optString("roadColor", ""), def.roadColor),
                parseColor(obj.optString("roadTrimColor", ""), def.roadTrimColor),
                parseColor(obj.optString("roadDashColor", ""), def.roadDashColor),
                parseColor(obj.optString("dustColor", ""), def.dustColor),
                heroes, low, tall, aerial
        );
    }

    private static ObstacleDef parseObstacle(JSONObject o, ObstacleDef fallback) throws IOException {
        if (o == null) return fallback;
        List<String> frames = new ArrayList<>();
        JSONArray fArr = o.optJSONArray("frames");
        if (fArr != null) {
            for (int i = 0; i < fArr.length(); i++) {
                String p = safePath(fArr.optString(i, ""));
                if (!p.isEmpty()) frames.add(p);
            }
        }
        return new ObstacleDef(
                fallback.slot,
                o.optString("kind", fallback.kind),
                Math.max(12.0, o.optDouble("width", fallback.width)),
                Math.max(12.0, o.optDouble("height", fallback.height)),
                frames,
                (float) o.optDouble("spinDegPerSec", fallback.spinDegPerSec),
                Math.max(0f, (float) o.optDouble("padPx", fallback.padPx)),
                o.optString("fallbackShape", fallback.fallbackShape),
                parseColor(o.optString("primaryColor", ""), fallback.primaryColor),
                parseColor(o.optString("secondaryColor", ""), fallback.secondaryColor)
        );
    }

    private static String safePath(String raw) throws IOException {
        if (raw == null || raw.trim().isEmpty()) return "";
        return ThemeAssetProvider.sanitizeRelativePath(raw);
    }

    private static int parseColor(String hex, int fallback) {
        return (hex != null && hex.startsWith("#")) ? CatalogData.parseColor(hex) : fallback;
    }
}
