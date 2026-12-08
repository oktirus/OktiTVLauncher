package ua.oktirus.tv.okti.theme;

import android.content.Context;
import android.util.Log;

import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.store.ThemeCatalogEntry;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Manages the active theme lifecycle, installed external theme directories,
 * and safe fallback to the bundled builtin theme.
 */
public final class ThemeManager {
    public static final String BUILTIN_THEME_ID = "builtin";
    private static final String TAG = "OktiThemeManager";
    private static boolean activePackChanged;

    private ThemeManager() {}

    public static final class InstalledThemeSummary {
        public final String id;
        public final String name;
        public final String subtitle;
        public final int version;
        public final boolean builtin;
        public final long sizeBytes;

        public InstalledThemeSummary(String id, String name, String subtitle, int version,
                                     boolean builtin, long sizeBytes) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.version = version;
            this.builtin = builtin;
            this.sizeBytes = sizeBytes;
        }
    }

    public static File getThemesRootDir(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "themes");
    }

    public static File getThemeDir(Context context, String themeId) {
        return new File(getThemesRootDir(context), themeId);
    }

    public static synchronized ActiveTheme ensureInitialized(Context context) {
        ActiveTheme existing = ActiveTheme.currentOrNull();
        if (existing != null && !activePackChanged) return existing;
        PreferencesManager prefs = new PreferencesManager(context.getApplicationContext());
        return loadAndActivate(context, prefs.getActiveThemeId());
    }

    public static synchronized void onPackInstalled(String themeId) {
        ActiveTheme active = ActiveTheme.currentOrNull();
        if (active != null && themeId.equals(active.descriptor().id)) {
            activePackChanged = true;
        }
    }

    public static synchronized boolean isActivePackChanged() {
        return activePackChanged;
    }

    public static synchronized ActiveTheme loadAndActivate(Context context, String requestedThemeId) {
        Context appCtx = context.getApplicationContext();
        String targetId = (requestedThemeId == null || requestedThemeId.trim().isEmpty())
                ? BUILTIN_THEME_ID : requestedThemeId.trim();

        ActiveTheme loaded = null;
        if (!BUILTIN_THEME_ID.equals(targetId)) {
            loaded = tryLoadExternal(appCtx, targetId);
        }
        if (loaded == null) {
            loaded = loadBuiltin(appCtx);
            targetId = BUILTIN_THEME_ID;
        }

        ActiveTheme.setCurrent(loaded);
        activePackChanged = false;
        new PreferencesManager(appCtx).setActiveThemeId(targetId);
        return loaded;
    }

    public static synchronized boolean deleteTheme(Context context, String themeId) {
        if (themeId == null || BUILTIN_THEME_ID.equals(themeId)) return false;
        Context appCtx = context.getApplicationContext();
        PreferencesManager prefs = new PreferencesManager(appCtx);
        if (themeId.equals(prefs.getActiveThemeId())) {
            loadAndActivate(appCtx, BUILTIN_THEME_ID);
        }
        File dir = getThemeDir(appCtx, themeId);
        return !dir.exists() || deleteRecursively(dir);
    }

    public static List<InstalledThemeSummary> listInstalledThemes(Context context) {
        Context appCtx = context.getApplicationContext();
        List<InstalledThemeSummary> out = new ArrayList<>();
        ActiveTheme builtin = loadBuiltin(appCtx);
        ThemeDescriptor bd = builtin.descriptor();
        out.add(new InstalledThemeSummary(bd.id, bd.name, bd.subtitle, bd.version, true, 0L));

        File root = getThemesRootDir(appCtx);
        File[] children = root.listFiles();
        if (children != null) {
            Arrays.sort(children, Comparator.comparing(File::getName));
            for (File dir : children) {
                if (!dir.isDirectory()) continue;
                String name = dir.getName();
                if (name.startsWith("_") || name.endsWith(".staging") || name.endsWith(".old")) continue;
                File manifest = new File(dir, "theme.json");
                if (!manifest.isFile()) continue;
                try (InputStream is = new FileInputStream(manifest)) {
                    ThemeDescriptor d = ThemeParser.parse(is);
                    out.add(new InstalledThemeSummary(
                            d.id, d.name, d.subtitle, d.version, false, directorySize(dir)));
                } catch (Exception error) {
                    Log.w(TAG, "Skipping invalid theme directory " + name + ": " + error.getMessage());
                }
            }
        }
        return out;
    }

    static ActiveTheme tryLoadExternal(Context appCtx, String themeId) {
        if (!themeId.matches("[a-z0-9_-]{2,40}")) return null;
        File dir = getThemeDir(appCtx, themeId);
        File manifest = new File(dir, "theme.json");
        if (!manifest.isFile()) return null;
        try (InputStream is = new FileInputStream(manifest)) {
            ThemeDescriptor descriptor = ThemeParser.parse(is);
            if (descriptor.minCoreVersion > ThemeCatalogEntry.CURRENT_CORE_VERSION) {
                Log.w(TAG, "Theme '" + themeId + "' requires newer Okti TV core (" + descriptor.minCoreVersion + ")");
                return null;
            }
            return new ActiveTheme(descriptor, ThemeAssetProvider.forDirectory(appCtx, dir));
        } catch (Exception error) {
            Log.w(TAG, "Failed to load theme '" + themeId + "', falling back to builtin", error);
            return null;
        }
    }

    static ActiveTheme loadBuiltin(Context appCtx) {
        ThemeAssetProvider provider = ThemeAssetProvider.forBundled(appCtx, BUILTIN_THEME_ID);
        try (InputStream is = provider.openStream("theme.json")) {
            ThemeDescriptor descriptor = ThemeParser.parse(is);
            return new ActiveTheme(descriptor, provider);
        } catch (Exception error) {
            throw new IllegalStateException("Bundled builtin/theme.json is missing or invalid", error);
        }
    }

    private static boolean deleteRecursively(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File child : kids) {
                    deleteRecursively(child);
                }
            }
        }
        return f.delete();
    }

    private static long directorySize(File dir) {
        long total = 0L;
        File[] kids = dir.listFiles();
        if (kids != null) {
            for (File child : kids) {
                total += child.isDirectory() ? directorySize(child) : child.length();
            }
        }
        return total;
    }
}
