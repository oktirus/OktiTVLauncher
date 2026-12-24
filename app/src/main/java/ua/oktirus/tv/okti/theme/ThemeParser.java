package ua.oktirus.tv.okti.theme;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import ua.oktirus.tv.okti.game.RunnerConfig;
import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.HighlightSound;
import ua.oktirus.tv.okti.model.MusicTrack;
import ua.oktirus.tv.okti.model.Quote;
import ua.oktirus.tv.okti.model.Scene;
import ua.oktirus.tv.okti.model.Technique;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Strict parser and validator for theme.json (schemaVersion = 1). */
public final class ThemeParser {
    public static final int SUPPORTED_SCHEMA_VERSION = 1;
    private static final int MAX_MANIFEST_BYTES = 512 * 1024;

    private ThemeParser() {}

    public static ThemeDescriptor parse(InputStream input) throws IOException, JSONException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = input.read(buf)) != -1) {
            if (out.size() + n > MAX_MANIFEST_BYTES) {
                throw new IOException("theme.json exceeds max allowed size");
            }
            out.write(buf, 0, n);
        }
        return parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
    }

    public static ThemeDescriptor parse(String jsonText) throws IOException, JSONException {
        JSONObject root = new JSONObject(jsonText);
        int schema = root.optInt("schemaVersion", 0);
        if (schema != SUPPORTED_SCHEMA_VERSION) {
            throw new IOException("Unsupported theme schemaVersion: " + schema);
        }

        JSONObject meta = root.getJSONObject("meta");
        String id = meta.getString("id").trim();
        if (!id.matches("[a-z0-9_-]{2,40}")) {
            throw new IOException("Invalid theme id: " + id);
        }
        int version = meta.optInt("version", 1);
        int minCoreVersion = meta.optInt("minCoreVersion", 1);
        String name = nonEmpty(meta.optString("name", id), id);
        String subtitle = meta.optString("subtitle", "");
        String effectDriver = nonEmpty(meta.optString("effectDriver", "builtin"), "builtin");
        String glyphStyle = nonEmpty(meta.optString("glyphStyle", "minimal"), "minimal");
        String brandLogoAsset = optSafePath(meta.optString("brandLogoAsset", ""));

        ThemePalette palette = parsePalette(root.optJSONObject("palette"));
        ThemeStrings strings = parseStrings(root.optJSONObject("strings"));

        JSONObject typo = root.optJSONObject("typography");
        String uiReg = optSafePath(typo != null ? typo.optString("uiRegular", "fonts/NunitoSans.ttf") : "fonts/NunitoSans.ttf");
        String uiBold = optSafePath(typo != null ? typo.optString("uiBold", uiReg) : uiReg);
        String dispReg = optSafePath(typo != null ? typo.optString("displayRegular", uiReg) : uiReg);
        String dispBold = optSafePath(typo != null ? typo.optString("displayBold", dispReg) : dispReg);
        String dispItalicBold = optSafePath(typo != null ? typo.optString("displayItalicBold", dispBold) : dispBold);

        List<Scene> scenes = parseScenes(root.getJSONArray("scenes"));
        if (scenes.isEmpty()) {
            throw new IOException("Theme must define at least one scene");
        }
        Map<String, Quote> quotes = parseQuotes(root.optJSONObject("quotes"));
        List<Technique> techniques = parseTechniques(root.getJSONArray("techniques"));
        if (techniques.isEmpty()) {
            throw new IOException("Theme must define at least one focus effect");
        }
        List<MusicTrack> musicTracks = parseMusicTracks(root.optJSONArray("musicTracks"));
        List<HighlightSound> highlightSounds = parseHighlightSounds(root.optJSONArray("highlightSounds"));

        JSONObject defaults = root.optJSONObject("defaults");
        String defScene = defaults != null ? defaults.optString("sceneId", scenes.get(0).getId()) : scenes.get(0).getId();
        String defTech = defaults != null ? defaults.optString("techniqueId", techniques.get(0).getId()) : techniques.get(0).getId();
        if (!containsSceneId(scenes, defScene)) {
            throw new IOException("Default sceneId not found in scenes: " + defScene);
        }
        if (!containsTechniqueId(techniques, defTech)) {
            throw new IOException("Default techniqueId not found in techniques: " + defTech);
        }
        String firstTrack = musicTracks.isEmpty() ? "" : musicTracks.get(0).getId();
        String wantedTrack = defaults != null ? defaults.optString("musicId", firstTrack) : firstTrack;
        // The published Naruto v1 names a melody it does not have. Its music must still play.
        String defMusic = musicTracks.stream().anyMatch(track -> track.getId().equals(wantedTrack))
                ? wantedTrack : firstTrack;
        String defSound = defaults != null ? defaults.optString("highlightSoundId", highlightSounds.isEmpty() ? "" : highlightSounds.get(0).getId())
                : (highlightSounds.isEmpty() ? "" : highlightSounds.get(0).getId());
        String defHero = defaults != null ? defaults.optString("runnerHeroId", "spark") : "spark";

        JSONObject audio = root.optJSONObject("audio");
        String uiConfirm = optSafePath(audio != null ? audio.optString("uiConfirm", "") : "");
        String uiFocusFallback = optSafePath(audio != null ? audio.optString("uiFocusFallback", "") : "");
        RunnerConfig runnerConfig = RunnerConfig.parse(root.optJSONObject("runner"));

        return new ThemeDescriptor(
                id, version, minCoreVersion, name, subtitle, effectDriver, glyphStyle, brandLogoAsset,
                palette, strings,
                uiReg, uiBold, dispReg, dispBold, dispItalicBold,
                defScene, defTech, defMusic, defaults != null && defaults.optBoolean("shuffleMusicOnStart"),
                defSound, defHero,
                uiConfirm, uiFocusFallback,
                scenes, quotes, techniques, musicTracks, highlightSounds, runnerConfig
        );
    }

    private static ThemePalette parsePalette(JSONObject p) {
        ThemePalette def = ThemePalette.defaultBuiltin();
        if (p == null) return def;
        return new ThemePalette(
                color(p, "bg", def.bg),
                color(p, "ink", def.ink),
                color(p, "paper", def.paper),
                color(p, "accent", def.accent),
                color(p, "accentSecondary", def.accentSecondary),
                color(p, "gold", def.gold),
                color(p, "muted", def.muted),
                color(p, "mutedLight", def.mutedLight),
                color(p, "panelStart", def.panelStart),
                color(p, "panelEnd", def.panelEnd),
                color(p, "cardBg", def.cardBg),
                color(p, "cardActive", def.cardActive),
                color(p, "cardBorder", def.cardBorder),
                color(p, "buttonBg", def.buttonBg),
                color(p, "buttonFocus", def.buttonFocus),
                color(p, "translucentBg", def.translucentBg),
                colorArray(p.optJSONArray("scrimLeft"), def.scrimLeft),
                colorArray(p.optJSONArray("scrimBottom"), def.scrimBottom)
        );
    }

    private static ThemeStrings parseStrings(JSONObject s) {
        ThemeStrings def = ThemeStrings.defaults();
        if (s == null) return def;
        return new ThemeStrings(
                nonEmpty(s.optString("appTitle", def.appTitle), def.appTitle),
                nonEmpty(s.optString("libraryTitle", def.libraryTitle), def.libraryTitle),
                nonEmpty(s.optString("librarySubtitle", def.librarySubtitle), def.librarySubtitle),
                nonEmpty(s.optString("scenesTitle", def.scenesTitle), def.scenesTitle),
                nonEmpty(s.optString("scenesSubtitle", def.scenesSubtitle), def.scenesSubtitle),
                nonEmpty(s.optString("effectsTitle", def.effectsTitle), def.effectsTitle),
                nonEmpty(s.optString("effectsSubtitle", def.effectsSubtitle), def.effectsSubtitle),
                nonEmpty(s.optString("settingsTitle", def.settingsTitle), def.settingsTitle),
                nonEmpty(s.optString("orderTitle", def.orderTitle), def.orderTitle),
                nonEmpty(s.optString("gameTitle", def.gameTitle), def.gameTitle),
                nonEmpty(s.optString("archiveLabel", def.archiveLabel), def.archiveLabel),
                s.optString("storePromoHint", def.storePromoHint),
                s.optString("brandSubtitle", def.brandSubtitle),
                nonEmpty(s.optString("dockTitle", def.dockTitle), def.dockTitle),
                nonEmpty(s.optString("archiveSubtitle", def.archiveSubtitle), def.archiveSubtitle),
                nonEmpty(s.optString("footerSignature", def.footerSignature), def.footerSignature)
        );
    }

    private static List<Scene> parseScenes(JSONArray arr) throws IOException, JSONException {
        List<Scene> list = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String id = o.getString("id").trim();
            int[] pal = colorArray(o.optJSONArray("palette"), new int[]{0xFFFFFFFF, 0xFFF2C576});
            list.add(new Scene(
                    id,
                    o.optString("title", id),
                    o.optString("subtitle", ""),
                    o.optString("badge", ""),
                    o.optString("accentHex", "#5bc0eb"),
                    o.optBoolean("darkText", false),
                    o.optString("heroTitle", o.optString("title", id)),
                    o.optString("heroDesc", ""),
                    optSafePath(o.optString("image", "")),
                    optSafePath(o.optString("thumb", "")),
                    o.optString("particles", "dust"),
                    pal
            ));
        }
        return list;
    }

    private static Map<String, Quote> parseQuotes(JSONObject obj) {
        Map<String, Quote> map = new HashMap<>();
        if (obj == null) return map;
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject q = obj.optJSONObject(key);
            if (q != null) {
                map.put(key, new Quote(
                        q.optString("id", key),
                        q.optString("author", ""),
                        q.optString("text", "")
                ));
            }
        }
        return map;
    }

    private static List<Technique> parseTechniques(JSONArray arr) throws JSONException {
        List<Technique> list = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String id = o.getString("id").trim();
            list.add(new Technique(
                    id,
                    o.optString("name", id),
                    o.optString("subtitle", ""),
                    CatalogData.parseColor(o.optString("accentHex", "#5bc0eb")),
                    o.optString("mode", id),
                    o.optString("description", "")
            ));
        }
        return list;
    }

    private static List<MusicTrack> parseMusicTracks(JSONArray arr) throws IOException, JSONException {
        List<MusicTrack> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            list.add(new MusicTrack(
                    o.getString("id").trim(),
                    o.optString("title", ""),
                    optSafePath(o.getString("asset"))
            ));
        }
        return list;
    }

    private static List<HighlightSound> parseHighlightSounds(JSONArray arr) throws IOException, JSONException {
        List<HighlightSound> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            list.add(new HighlightSound(
                    o.getString("id").trim(),
                    o.optString("title", ""),
                    optSafePath(o.getString("asset"))
            ));
        }
        return list;
    }

    private static int color(JSONObject obj, String key, int fallback) {
        String raw = obj.optString(key, "");
        return raw.startsWith("#") ? CatalogData.parseColor(raw) : fallback;
    }

    private static int[] colorArray(JSONArray arr, int[] fallback) {
        if (arr == null || arr.length() == 0) return fallback;
        int[] out = new int[arr.length()];
        for (int i = 0; i < arr.length(); i++) {
            out[i] = CatalogData.parseColor(arr.optString(i, "#ffffff"));
        }
        return out;
    }

    private static String optSafePath(String path) throws IOException {
        if (path == null || path.trim().isEmpty()) return "";
        return ThemeAssetProvider.sanitizeRelativePath(path);
    }

    private static String nonEmpty(String val, String fallback) {
        return val != null && !val.trim().isEmpty() ? val.trim() : fallback;
    }

    private static boolean containsSceneId(List<Scene> scenes, String id) {
        for (Scene scene : scenes) {
            if (scene.getId().equals(id)) return true;
        }
        return false;
    }

    private static boolean containsTechniqueId(List<Technique> techniques, String id) {
        for (Technique technique : techniques) {
            if (technique.getId().equals(id)) return true;
        }
        return false;
    }
}
