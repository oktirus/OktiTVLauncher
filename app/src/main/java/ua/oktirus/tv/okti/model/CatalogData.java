package ua.oktirus.tv.okti.model;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemeDescriptor;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runtime catalog facade backed by the active ThemeDescriptor,
 * plus shared KNOWN_APPS recognition rules across all themes.
 */
public final class CatalogData {
    private CatalogData() {}

    public static int parseColor(String hex) {
        if (hex == null || !hex.startsWith("#")) return 0xFFFFFFFF;
        String clean = hex.substring(1);
        try {
            if (clean.length() == 6) {
                return 0xFF000000 | (int) Long.parseLong(clean, 16);
            } else if (clean.length() == 8) {
                return (int) Long.parseLong(clean, 16);
            }
        } catch (NumberFormatException ignored) {}
        return 0xFFFFFFFF;
    }

    private static ThemeDescriptor currentDescriptor() {
        ActiveTheme theme = ActiveTheme.currentOrNull();
        return theme != null ? theme.descriptor() : null;
    }

    public static String getDefaultSceneId() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.defaultSceneId : "midnight_aurora";
    }

    public static String getDefaultTechniqueId() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.defaultTechniqueId : "halo_ring";
    }

    public static String getDefaultMusicId() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.defaultMusicId : "";
    }

    public static String getDefaultHighlightSoundId() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.defaultHighlightSoundId : "soft_bell";
    }

    public static List<Scene> getScenes() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.scenes : Collections.emptyList();
    }

    public static Map<String, Quote> getQuotes() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.quotes : Collections.emptyMap();
    }

    public static Quote findQuoteForScene(String sceneId) {
        Map<String, Quote> map = getQuotes();
        if (map.isEmpty()) return null;
        if (sceneId != null && map.containsKey(sceneId)) return map.get(sceneId);
        return map.values().iterator().next();
    }

    public static List<Technique> getTechniques() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.techniques : Collections.emptyList();
    }

    public static List<MusicTrack> getMusicTracks() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.musicTracks : Collections.emptyList();
    }

    public static List<HighlightSound> getHighlightSounds() {
        ThemeDescriptor d = currentDescriptor();
        return d != null ? d.highlightSounds : Collections.emptyList();
    }

    public static Scene findScene(String id) {
        List<Scene> scenes = getScenes();
        if (id != null) {
            for (Scene sc : scenes) {
                if (id.equals(sc.getId())) return sc;
            }
        }
        return scenes.isEmpty() ? null : scenes.get(0);
    }

    public static Technique findTechnique(String id) {
        List<Technique> list = getTechniques();
        if (id != null) {
            for (Technique t : list) {
                if (id.equals(t.getId())) return t;
            }
        }
        return list.isEmpty() ? null : list.get(0);
    }

    public static class AppDefinition {
        public final String pkg;
        public final String name;
        public final String kind;
        public final String description;
        public final List<String> aliases;

        public AppDefinition(String pkg, String name, String kind, String description, String... aliases) {
            this.pkg = pkg;
            this.name = name;
            this.kind = kind;
            this.description = description;
            this.aliases = Arrays.asList(aliases);
        }
    }

    public static final List<AppDefinition> KNOWN_APPS = Arrays.asList(
            new AppDefinition("preview.uakino", "UAKino", "uakino", "Кіно українською"),
            new AppDefinition("preview.lampa", "Lampa", "lampa", "Кіно на цей вечір"),
            new AppDefinition("preview.kodi", "Kodi", "kodi", "Медіатека"),
            new AppDefinition("preview.smarttube", "SmartTube", "smarttube", "Відео без поспіху"),
            new AppDefinition("preview.netflix", "Netflix", "netflix", "Ще одна серія"),
            new AppDefinition("preview.spotify", "Spotify", "spotify", "Музика та подкасти"),
            new AppDefinition("preview.crunchyroll", "Crunchyroll", "crunchyroll", "Світ аніме"),
            new AppDefinition("preview.vlc", "VLC", "vlc", "Відеоплеєр"),
            new AppDefinition("preview.plex", "Plex", "plex", "Домашнє кіно"),
            new AppDefinition("preview.youtube", "YouTube", "youtube", "Відео та трансляції", "com.google.android.youtube.tv"),
            new AppDefinition("preview.tvbro", "TV Bro", "tvbro", "Браузер для телевізора", "com.phlox.tvwebbrowser", "browser"),
            new AppDefinition("preview.kyivstar", "Київстар ТБ", "kyivstar", "Телебачення та кіно", "kyivstar", "київстар", "ua.kyivstar.tv"),
            new AppDefinition("preview.megogo", "MEGOGO", "megogo", "Кіно, канали та спорт"),
            new AppDefinition("preview.sweettv", "SWEET.TV", "sweettv", "Канали та кіно українською", "sweet.tv", "sweet tv", "tv.sweet"),
            new AppDefinition("preview.primevideo", "Prime Video", "primevideo", "Фільми та серіали", "prime video", "com.amazon.amazonvideo.livingroom"),
            new AppDefinition("preview.disneyplus", "Disney+", "disneyplus", "Історії та анімація", "disney", "com.disney.disneyplus"),
            new AppDefinition("preview.jellyfin", "Jellyfin", "jellyfin", "Особиста медіатека"),
            new AppDefinition("preview.sendfiles", "Send Files to TV", "sendfiles", "Передавання файлів", "send files", "com.yablio.sendfilestotv"),
            new AppDefinition("preview.xplore", "X-plore", "xplore", "Файловий менеджер", "x-plore", "com.lonelycatgames.xplore", "com.android.documentsui", "файли", "files", "documents", "document"),
            new AppDefinition("preview.livetv", "Live TV", "livetv", "Ефірне телебачення", "live tv", "com.google.android.tv", "com.android.tv", "телебачення"),
            new AppDefinition("preview.settings", "Settings", "settings", "Параметри телевізора", "com.android.tv.settings", "com.android.settings", "налаштування"),
            new AppDefinition("preview.playstore", "Play Store", "playstore", "Магазин застосунків", "com.android.vending", "play store", "google play"),
            new AppDefinition("preview.playgames", "Play Games", "playgames", "Ігри та досягнення", "com.google.android.play.games", "play games")
    );

    public static String matchKind(String pkg, String label) {
        String query = ((label != null ? label : "") + " " + (pkg != null ? pkg : "")).toLowerCase(Locale.ROOT);
        for (int i = KNOWN_APPS.size() - 1; i >= 0; i--) {
            AppDefinition def = KNOWN_APPS.get(i);
            if (query.contains(def.kind.toLowerCase(Locale.ROOT))) return def.kind;
            for (String alias : def.aliases) {
                if (query.contains(alias.toLowerCase(Locale.ROOT))) return def.kind;
            }
        }
        return "";
    }

    public static String matchDescription(String pkg, String label) {
        String query = ((label != null ? label : "") + " " + (pkg != null ? pkg : "")).toLowerCase(Locale.ROOT);
        for (int i = KNOWN_APPS.size() - 1; i >= 0; i--) {
            AppDefinition def = KNOWN_APPS.get(i);
            if (query.contains(def.kind.toLowerCase(Locale.ROOT))) return def.description;
            for (String alias : def.aliases) {
                if (query.contains(alias.toLowerCase(Locale.ROOT))) return def.description;
            }
        }
        return "Встановлений застосунок";
    }
}
