package ua.oktirus.tv.okti.store;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import ua.oktirus.tv.okti.updates.GitHubHttpHelper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Validated catalog entry from themes-index.json hosted in oktirus/OktiTVThemes. */
public final class ThemeCatalogEntry {
    public static final String REPOSITORY = "oktirus/OktiTVThemes";
    public static final long MAX_ZIP_BYTES = 80L * 1024 * 1024;
    public static final int CURRENT_CORE_VERSION = 10;

    public final String id;
    public final String name;
    public final String subtitle;
    public final int version;
    public final int minCoreVersion;
    public final long bytes;
    public final String sha256;
    public final String zipUrl;
    public final String previewUrl;
    public final boolean enabled;

    public ThemeCatalogEntry(String id, String name, String subtitle, int version, int minCoreVersion,
                             long bytes, String sha256, String zipUrl, String previewUrl) {
        this(id, name, subtitle, version, minCoreVersion, bytes, sha256, zipUrl, previewUrl, true);
    }

    public ThemeCatalogEntry(String id, String name, String subtitle, int version, int minCoreVersion,
                             long bytes, String sha256, String zipUrl, String previewUrl, boolean enabled) {
        this.id = id;
        this.name = name;
        this.subtitle = subtitle;
        this.version = version;
        this.minCoreVersion = minCoreVersion;
        this.bytes = bytes;
        this.sha256 = sha256;
        this.zipUrl = zipUrl;
        this.previewUrl = previewUrl;
        this.enabled = enabled;
    }

    public static List<ThemeCatalogEntry> parseCatalog(JSONObject root) throws IOException, JSONException {
        if (root.optInt("schemaVersion", 0) != 1) {
            throw new IOException("Непідтримувана версія каталогу тем.");
        }
        JSONArray arr = root.getJSONArray("themes");
        List<ThemeCatalogEntry> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String id = o.getString("id").trim();
            if (!id.matches("[a-z0-9_-]{2,40}") || "builtin".equals(id)) continue;
            int version = o.optInt("version", 1);
            int minCore = o.optInt("minCoreVersion", 1);
            long bytes = o.getLong("bytes");
            String hash = o.getString("sha256").toLowerCase(Locale.ROOT);
            String zipUrl = o.getString("zipUrl").trim();
            String previewUrl = o.optString("previewUrl", "").trim();
            if (version <= 0 || bytes <= 0 || bytes > MAX_ZIP_BYTES || !hash.matches("[0-9a-f]{64}")) {
                continue;
            }
            validateGitHubUrl(zipUrl);
            if (!previewUrl.isEmpty()) validateGitHubUrl(previewUrl);
            boolean enabled = o.optBoolean("enabled", true);
            out.add(new ThemeCatalogEntry(
                    id,
                    o.optString("name", id),
                    o.optString("subtitle", ""),
                    version,
                    minCore,
                    bytes,
                    hash,
                    zipUrl,
                    previewUrl,
                    enabled
            ));
        }
        return out;
    }

    public static void validateGitHubUrl(String rawUrl) throws IOException {
        GitHubHttpHelper.validateGitHubUrl(rawUrl);
    }
}
