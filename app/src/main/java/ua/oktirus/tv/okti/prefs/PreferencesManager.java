package ua.oktirus.tv.okti.prefs;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;

import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.HighlightSound;
import ua.oktirus.tv.okti.model.MusicTrack;
import ua.oktirus.tv.okti.model.Scene;
import ua.oktirus.tv.okti.model.Technique;
import ua.oktirus.tv.okti.theme.ThemeManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Global + per-theme SharedPreferences manager for Okti TV.
 * Global settings (pins, audio/motion/rotation/idle/resources, activeThemeId) persist across themes;
 * theme-specific choices (scene, technique, music, highlightSound, runner bests) are stored per themeId.
 */
public class PreferencesManager {
    public static final String PREF_NAME = "okti_tv_preferences_v1";

    public static final String KEY_ACTIVE_THEME = "active_theme_id";
    public static final String KEY_AUDIO = "audio";
    public static final String KEY_AMBIENCE = "ambience";
    public static final String KEY_VOLUME = "volume";
    public static final String KEY_MUSIC_VOLUME = "musicVolume";
    public static final String KEY_MUSIC_ROTATION = "musicRotation";
    public static final String KEY_SHOW_RESOURCES = "showResources";
    public static final String KEY_MOTION = "motion";
    public static final String KEY_ROTATION = "rotation";
    public static final String KEY_IDLE = "idle";
    public static final String KEY_PINS = "pins";
    public static final String KEY_STORE_HINT_SEEN = "store_hint_seen";
    public static final String KEY_DISABLED_THEMES = "store_disabled_themes";

    private final SharedPreferences prefs;

    public PreferencesManager(Context context) {
        this.prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public PreferencesManager(SharedPreferences sharedPreferences) {
        this.prefs = sharedPreferences;
    }

    public String getActiveThemeId() {
        String id = prefs.getString(KEY_ACTIVE_THEME, ThemeManager.BUILTIN_THEME_ID);
        return (id == null || id.trim().isEmpty()) ? ThemeManager.BUILTIN_THEME_ID : id.trim();
    }

    public void setActiveThemeId(String themeId) {
        String clean = (themeId == null || themeId.trim().isEmpty())
                ? ThemeManager.BUILTIN_THEME_ID : themeId.trim();
        prefs.edit().putString(KEY_ACTIVE_THEME, clean).apply();
    }

    public boolean isStoreHintSeen() {
        return prefs.getBoolean(KEY_STORE_HINT_SEEN, false);
    }

    public void setStoreHintSeen(boolean seen) {
        prefs.edit().putBoolean(KEY_STORE_HINT_SEEN, seen).apply();
    }

    public Set<String> getDisabledThemeIds() {
        Set<String> stored = prefs.getStringSet(KEY_DISABLED_THEMES, null);
        if (stored == null || stored.isEmpty()) return Collections.emptySet();
        Set<String> copy = new LinkedHashSet<>();
        for (String id : stored) {
            if (id != null && !id.isEmpty() && !ThemeManager.BUILTIN_THEME_ID.equals(id)) {
                copy.add(id);
            }
        }
        return copy;
    }

    public void setDisabledThemeIds(Set<String> disabledIds) {
        if (disabledIds == null || disabledIds.isEmpty()) {
            prefs.edit().remove(KEY_DISABLED_THEMES).apply();
            return;
        }
        Set<String> clean = new LinkedHashSet<>();
        for (String id : disabledIds) {
            if (id != null && !id.isEmpty() && !ThemeManager.BUILTIN_THEME_ID.equals(id)) {
                clean.add(id);
            }
        }
        if (clean.isEmpty()) prefs.edit().remove(KEY_DISABLED_THEMES).apply();
        else prefs.edit().putStringSet(KEY_DISABLED_THEMES, clean).apply();
    }

    private String themeKey(String suffix) {
        return "theme." + getActiveThemeId() + "." + suffix;
    }

    public String getScene() {
        String def = CatalogData.getDefaultSceneId();
        String val = prefs.getString(themeKey("scene"), def);
        if (val != null) {
            for (Scene sc : CatalogData.getScenes()) {
                if (sc.getId().equals(val)) return val;
            }
        }
        return def;
    }

    public void setScene(String scene) {
        prefs.edit().putString(themeKey("scene"), scene).apply();
    }

    public boolean isAudioEnabled() {
        return prefs.getBoolean(KEY_AUDIO, true);
    }

    public void setAudioEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUDIO, enabled).apply();
    }

    public boolean isAmbienceEnabled() {
        return prefs.getBoolean(KEY_AMBIENCE, true);
    }

    public void setAmbienceEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AMBIENCE, enabled).apply();
    }

    public float getVolume() {
        return prefs.getFloat(KEY_VOLUME, 0.45f);
    }

    public void setVolume(float volume) {
        float clamped = Math.max(0f, Math.min(1f, volume));
        prefs.edit().putFloat(KEY_VOLUME, clamped).apply();
    }

    public float getMusicVolume() {
        return prefs.getFloat(KEY_MUSIC_VOLUME, 0.22f);
    }

    public void setMusicVolume(float volume) {
        float clamped = Math.max(0f, Math.min(1f, volume));
        prefs.edit().putFloat(KEY_MUSIC_VOLUME, clamped).apply();
    }

    public String getMusicTrack() {
        String def = CatalogData.getDefaultMusicId();
        List<MusicTrack> tracks = CatalogData.getMusicTracks();
        if (tracks.isEmpty()) return "";
        String val = prefs.getString(themeKey("music"), def);
        if (val != null) {
            for (MusicTrack mt : tracks) {
                if (mt.getId().equals(val)) return val;
            }
        }
        return def.isEmpty() ? tracks.get(0).getId() : def;
    }

    public void setMusicTrack(String trackId) {
        prefs.edit().putString(themeKey("music"), trackId).apply();
    }

    public boolean isMusicRotationEnabled() {
        return prefs.getBoolean(KEY_MUSIC_ROTATION, false);
    }

    public void setMusicRotationEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_MUSIC_ROTATION, enabled).apply();
    }

    public boolean shouldShowResources() {
        return prefs.getBoolean(KEY_SHOW_RESOURCES, false);
    }

    public void setShowResources(boolean show) {
        prefs.edit().putBoolean(KEY_SHOW_RESOURCES, show).apply();
    }

    public String getTechnique() {
        String def = CatalogData.getDefaultTechniqueId();
        String val = prefs.getString(themeKey("technique"), def);
        if (val != null) {
            for (Technique t : CatalogData.getTechniques()) {
                if (t.getId().equals(val)) return val;
            }
        }
        return def;
    }

    public void setTechnique(String technique) {
        prefs.edit().putString(themeKey("technique"), technique).apply();
    }

    public String getHighlightSound() {
        String def = CatalogData.getDefaultHighlightSoundId();
        List<HighlightSound> sounds = CatalogData.getHighlightSounds();
        if (sounds.isEmpty()) return "";
        String val = prefs.getString(themeKey("highlightSound"), def);
        if (val != null) {
            for (HighlightSound hs : sounds) {
                if (hs.getId().equals(val)) return val;
            }
        }
        return def.isEmpty() ? sounds.get(0).getId() : def;
    }

    public void setHighlightSound(String sound) {
        prefs.edit().putString(themeKey("highlightSound"), sound).apply();
    }

    public boolean isMotionEnabled() {
        return prefs.getBoolean(KEY_MOTION, true);
    }

    public void setMotionEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_MOTION, enabled).apply();
    }

    public int getRotationSeconds() {
        int r = prefs.getInt(KEY_ROTATION, 60);
        if (r != 0 && r != 60 && r != 180 && r != 600) r = 0;
        return r;
    }

    public void setRotationSeconds(int seconds) {
        prefs.edit().putInt(KEY_ROTATION, seconds).apply();
    }

    public int getIdleSeconds() {
        int i = prefs.getInt(KEY_IDLE, 900);
        if (i != 0 && i != 300 && i != 900) i = 0;
        return i;
    }

    public void setIdleSeconds(int seconds) {
        prefs.edit().putInt(KEY_IDLE, seconds).apply();
    }

    public List<String> getPins() {
        String raw = prefs.getString(KEY_PINS, null);
        if (raw == null) return null;
        try {
            JSONArray arr = new JSONArray(raw);
            List<String> list = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                list.add(arr.getString(i));
            }
            return list;
        } catch (JSONException e) {
            return Collections.emptyList();
        }
    }

    public void setPins(List<String> pins) {
        if (pins == null) {
            prefs.edit().remove(KEY_PINS).apply();
            return;
        }
        JSONArray arr = new JSONArray();
        for (String p : pins) {
            arr.put(p);
        }
        prefs.edit().putString(KEY_PINS, arr.toString()).apply();
    }

    public int getRunnerBest(String hero) {
        String safe = (hero == null || hero.isEmpty()) ? "default" : hero;
        return prefs.getInt(themeKey("runner_best." + safe), 0);
    }

    public void setRunnerBest(String hero, int score) {
        String safe = (hero == null || hero.isEmpty()) ? "default" : hero;
        String key = themeKey("runner_best." + safe);
        int current = prefs.getInt(key, 0);
        if (score > current) {
            prefs.edit().putInt(key, score).apply();
        }
    }

    public String getRunnerHero(String fallbackHero) {
        String val = prefs.getString(themeKey("runner_last_hero"), fallbackHero);
        return (val == null || val.isEmpty()) ? fallbackHero : val;
    }

    public void setRunnerHero(String hero) {
        prefs.edit().putString(themeKey("runner_last_hero"), hero).apply();
    }
}
