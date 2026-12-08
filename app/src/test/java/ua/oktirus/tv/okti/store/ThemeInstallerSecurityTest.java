package ua.oktirus.tv.okti.store;

import android.content.Context;
import android.content.ContextWrapper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemeDescriptor;
import ua.oktirus.tv.okti.theme.ThemeManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ThemeInstallerSecurityTest {
    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(context, ThemeManager.BUILTIN_THEME_ID);
    }

    private File createZip(String fileName, String[][] entries) throws IOException {
        File f = new File(context.getCacheDir(), fileName);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(f))) {
            for (String[] pair : entries) {
                zos.putNextEntry(new ZipEntry(pair[0]));
                zos.write(pair[1].getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return f;
    }

    private String minimalThemeJson(String id, int version) {
        return "{\n"
                + "  \"schemaVersion\": 1,\n"
                + "  \"meta\": {\"id\":\"" + id + "\",\"version\":" + version + ",\"minCoreVersion\":1,\"name\":\"Test " + id + " v" + version + "\"},\n"
                + "  \"scenes\": [{\"id\":\"s1\",\"title\":\"Scene 1\",\"image\":\"scenes/s1.jpg\",\"thumb\":\"scenes/s1.jpg\"}],\n"
                + "  \"techniques\": [{\"id\":\"t1\",\"name\":\"Eff 1\",\"accentHex\":\"#5bc0eb\",\"mode\":\"t1\"}]\n"
                + "}";
    }

    @Test
    public void rejectsZipSlipTraversal() throws Exception {
        File evil = createZip("evil.zip", new String[][]{
                {"../pwned.txt", "evil"},
                {"theme.json", minimalThemeJson("evil_theme", 1)}
        });
        assertThrows(IOException.class, () -> ThemeInstaller.installFromZipFile(context, evil, null));
        assertFalse(new File(ThemeManager.getThemesRootDir(context), "pwned.txt").exists());
    }

    @Test
    public void rejectsSha256Mismatch() throws Exception {
        File zip = createZip("sha_mismatch.zip", new String[][]{
                {"theme.json", minimalThemeJson("sha_test", 1)},
                {"scenes/s1.jpg", "fakejpg"}
        });
        assertThrows(IOException.class, () -> ThemeInstaller.installFromZipFile(
                context, zip, "0000000000000000000000000000000000000000000000000000000000000000"));
        assertFalse(ThemeManager.getThemeDir(context, "sha_test").exists());
    }

    @Test
    public void catalogInstallationRequiresMatchingPackMetadata() throws Exception {
        File zip = createZip("catalog.zip", new String[][]{
                {"theme.json", minimalThemeJson("demo_pack", 2)}, {"scenes/s1.jpg", "asset"}
        });
        String hash = ThemeInstaller.sha256(zip);
        for (ThemeCatalogEntry mismatch : new ThemeCatalogEntry[] {
                new ThemeCatalogEntry("other_pack", "", "", 2, 1, zip.length(), hash, "", ""),
                new ThemeCatalogEntry("demo_pack", "", "", 3, 1, zip.length(), hash, "", ""),
                new ThemeCatalogEntry("demo_pack", "", "", 2, 2, zip.length(), hash, "", "")
        }) {
            assertThrows(IOException.class, () -> ThemeInstaller.installCatalogPack(
                    context, zip, mismatch, new ThemeInstaller.Installation()));
            assertFalse(ThemeManager.getThemeDir(context, "demo_pack").exists());
        }
        ThemeCatalogEntry match = new ThemeCatalogEntry("demo_pack", "", "", 2, 1, zip.length(), hash, "", "");
        assertEquals("demo_pack", ThemeInstaller.installCatalogPack(
                context, zip, match, new ThemeInstaller.Installation()).id);
    }

    @Test
    public void rejectsBuiltinOverwrite() throws Exception {
        File zip = createZip("builtin_spoof.zip", new String[][]{
                {"theme.json", minimalThemeJson("builtin", 99)},
                {"scenes/s1.jpg", "fakejpg"}
        });
        assertThrows(IOException.class, () -> ThemeInstaller.installFromZipFile(context, zip, null));
    }

    @Test
    public void rollsBackStagedUpgradeWhenCancelledBeforeCommit() throws Exception {
        String id = "cancelled_upgrade";
        File oldZip = createZip("old.zip", new String[][]{
                {"theme.json", minimalThemeJson(id, 1)}, {"scenes/s1.jpg", "old asset"}
        });
        ThemeInstaller.installFromZipFile(context, oldZip, null);
        File updateZip = createZip("update.zip", new String[][]{
                {"theme.json", minimalThemeJson(id, 2)}, {"scenes/s1.jpg", "new asset"}
        });
        ThemeInstaller.Installation installation = new ThemeInstaller.Installation();
        File root = ThemeManager.getThemesRootDir(context);
        Context cancellingContext = new ContextWrapper(context) {
            @Override public Context getApplicationContext() { return this; }
            @Override public File getFilesDir() {
                File[] staging = root.listFiles(f -> f.getName().endsWith(".staging"));
                if (staging != null && staging.length > 0) assertTrue(installation.cancel());
                return super.getFilesDir();
            }
        };

        assertThrows(IOException.class,
                () -> ThemeInstaller.installFromZipFile(cancellingContext, updateZip, null, installation));
        assertEquals(0, root.listFiles(f -> f.getName().endsWith(".staging")).length);
        assertEquals(1, ThemeManager.loadAndActivate(context, id).descriptor().version);
    }

    @Test
    public void installsUpgradesActivatesAndDeletesThemeAtomically() throws Exception {
        File v1 = createZip("demo_v1.zip", new String[][]{
                {"theme.json", minimalThemeJson("demo_pack", 1)},
                {"scenes/s1.jpg", "fakejpg_v1"}
        });
        String sha1 = ThemeInstaller.sha256(v1);
        ThemeDescriptor d1 = ThemeInstaller.installFromZipFile(context, v1, sha1);
        assertEquals("demo_pack", d1.id);
        assertEquals(1, d1.version);

        ActiveTheme active = ThemeManager.loadAndActivate(context, "demo_pack");
        assertEquals("Test demo_pack v1", active.descriptor().name);

        // Atomic upgrade to v2
        File v2 = createZip("demo_v2.zip", new String[][]{
                {"theme.json", minimalThemeJson("demo_pack", 2)},
                {"scenes/s1.jpg", "fakejpg_v2"}
        });
        ThemeDescriptor d2 = ThemeInstaller.installFromZipFile(context, v2, ThemeInstaller.sha256(v2));
        assertEquals(2, d2.version);

        assertTrue(ThemeManager.isActivePackChanged());
        ActiveTheme upgraded = ThemeManager.ensureInitialized(context);
        assertEquals("Test demo_pack v2", upgraded.descriptor().name);
        assertFalse(ThemeManager.isActivePackChanged());

        // Deleting active theme safely falls back to builtin
        assertTrue(ThemeManager.deleteTheme(context, "demo_pack"));
        assertEquals("builtin", ActiveTheme.current().descriptor().id);
    }

    @Test
    public void themeStoreFetchCatalogUsesDirectRawOrReleaseDownloadWithoutApiHost() throws Exception {
        String catalogJson = "{\"schemaVersion\":1,\"themes\":["
                + "{\"id\":\"midnight\",\"name\":\"Українське Різдво\",\"subtitle\":\"Тест\","
                + "\"version\":13,\"minCoreVersion\":5,\"enabled\":true,\"bytes\":1024,"
                + "\"sha256\":\"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\","
                + "\"zipUrl\":\"https://github.com/oktirus/OktiTVThemes/releases/download/v2/theme-midnight-v13.zip\"},"
                + "{\"id\":\"ghibli\",\"name\":\"Долина Ghibli\",\"subtitle\":\"Тест\","
                + "\"version\":1,\"minCoreVersion\":1,\"enabled\":false,\"bytes\":1024,"
                + "\"sha256\":\"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\","
                + "\"zipUrl\":\"https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-ghibli-v1.zip\"}"
                + "]}";
        // 1. Direct raw.githubusercontent.com main/themes-index.json (HTTP 200 in 1 hop)
        java.util.List<String> rawVisited = new java.util.ArrayList<>();
        ThemeStoreClient rawClient = new ThemeStoreClient(url -> {
            rawVisited.add(url.toString());
            assertNotEquals("Theme Store must not hit rate-limited api.github.com", "api.github.com", url.getHost());
            return new java.net.HttpURLConnection(url) {
                @Override public void disconnect() {}
                @Override public boolean usingProxy() { return false; }
                @Override public void connect() {}
                @Override public int getResponseCode() { return 200; }
                @Override public java.io.InputStream getInputStream() {
                    return new java.io.ByteArrayInputStream(catalogJson.getBytes(StandardCharsets.UTF_8));
                }
            };
        });
        ThemeStoreClient.Catalog rawCatalog = rawClient.fetchCatalog();
        java.util.List<ThemeCatalogEntry> rawEntries = rawCatalog.entries;
        assertEquals(2, rawEntries.size());
        assertEquals("midnight", rawEntries.get(0).id);
        assertTrue(rawEntries.get(0).enabled);
        assertEquals("ghibli", rawEntries.get(1).id);
        assertFalse(rawEntries.get(1).enabled);
        assertEquals(java.util.Set.of("ghibli"), rawCatalog.disabledIds(java.util.Set.of("midnight")));
        assertEquals(1, rawVisited.size());
        assertEquals(ThemeStoreClient.CATALOG_URL, rawVisited.get(0));

        // 2. When raw URL returns 404, falls back cleanly to releases/latest/download/themes-index.json
        java.util.List<String> fallbackVisited = new java.util.ArrayList<>();
        ThemeStoreClient fallbackClient = new ThemeStoreClient(url -> {
            String raw = url.toString();
            fallbackVisited.add(raw);
            assertNotEquals("Theme Store must not hit rate-limited api.github.com", "api.github.com", url.getHost());
            return new java.net.HttpURLConnection(url) {
                @Override public void disconnect() {}
                @Override public boolean usingProxy() { return false; }
                @Override public void connect() {}
                @Override public int getResponseCode() {
                    if (raw.contains("raw.githubusercontent.com")) return 404;
                    return raw.contains("release-assets.githubusercontent.com") ? 200 : 302;
                }
                @Override public String getHeaderField(String name) {
                    if (!"Location".equalsIgnoreCase(name)) return null;
                    if (raw.contains("/releases/latest/download/")) {
                        return "https://github.com/oktirus/OktiTVThemes/releases/download/v2/themes-index.json";
                    }
                    return "https://release-assets.githubusercontent.com/github-production-release-asset/2/themes-index.json";
                }
                @Override public java.io.InputStream getInputStream() {
                    return new java.io.ByteArrayInputStream(catalogJson.getBytes(StandardCharsets.UTF_8));
                }
            };
        });

        ThemeStoreClient.Catalog fallbackCatalog = fallbackClient.fetchCatalog();
        java.util.List<ThemeCatalogEntry> entries = fallbackCatalog.entries;
        assertEquals(2, entries.size());
        assertEquals(java.util.Set.of("ghibli", "hogwarts", "midnight"),
                fallbackCatalog.disabledIds(java.util.Set.of("hogwarts", "midnight")));
        assertEquals(4, fallbackVisited.size());
        assertEquals(ThemeStoreClient.CATALOG_URL, fallbackVisited.get(0));
        assertEquals(ThemeStoreClient.RELEASE_CATALOG_URL, fallbackVisited.get(1));
    }
}
