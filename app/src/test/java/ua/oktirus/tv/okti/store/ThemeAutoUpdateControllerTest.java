package ua.oktirus.tv.okti.store;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.theme.ThemeManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ThemeAutoUpdateControllerTest {
    private Activity activity;
    private Context context;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).create().resume().get();
        context = activity.getApplicationContext();
        ThemeManager.loadAndActivate(context, ThemeManager.BUILTIN_THEME_ID);
    }

    private static final class DirectExecutor extends AbstractExecutorService {
        private volatile boolean shutdown;
        @Override public void shutdown() { shutdown = true; }
        @Override public List<Runnable> shutdownNow() { shutdown = true; return List.of(); }
        @Override public boolean isShutdown() { return shutdown; }
        @Override public boolean isTerminated() { return shutdown; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
        @Override public void execute(Runnable command) {
            if (!shutdown) command.run();
        }
    }

    private static final class FakeConnection extends HttpURLConnection {
        private final int status;
        private final byte[] body;

        FakeConnection(URL url, int status, byte[] body) {
            super(url);
            this.status = status;
            this.body = body;
        }

        @Override public int getResponseCode() { return status; }
        @Override public long getContentLengthLong() { return body.length; }
        @Override public InputStream getInputStream() throws IOException {
            if (status >= 400) throw new IOException("HTTP " + status);
            return new ByteArrayInputStream(body);
        }
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() {}
    }

    private File createPackZip(String id, int version, int minCore) throws IOException {
        File f = File.createTempFile(id + "-v" + version + "-", ".zip", context.getCacheDir());
        String json = "{\n"
                + "  \"schemaVersion\": 1,\n"
                + "  \"meta\": {\"id\":\"" + id + "\",\"version\":" + version + ",\"minCoreVersion\":" + minCore
                + ",\"name\":\"Theme " + id + " v" + version + "\"},\n"
                + "  \"scenes\": [{\"id\":\"s1\",\"title\":\"Scene 1\",\"image\":\"scenes/s1.jpg\",\"thumb\":\"scenes/s1.jpg\"}],\n"
                + "  \"techniques\": [{\"id\":\"t1\",\"name\":\"Eff 1\",\"accentHex\":\"#5bc0eb\",\"mode\":\"t1\"}]\n"
                + "}";
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(f))) {
            zos.putNextEntry(new ZipEntry("theme.json"));
            zos.write(json.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("scenes/s1.jpg"));
            zos.write(("img-" + id + "-v" + version).getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return f;
    }

    private String catalogJson(String... entries) {
        return "{\"schemaVersion\":1,\"themes\":[" + String.join(",", entries) + "]}";
    }

    private String catalogEntry(String id, int version, int minCore, File zip, String url, boolean enabled) throws IOException {
        String sha = ThemeInstaller.sha256(zip);
        return String.format(
                "{\"id\":\"%s\",\"name\":\"Theme %s v%d\",\"subtitle\":\"Sub\",\"version\":%d,\"minCoreVersion\":%d,"
                        + "\"bytes\":%d,\"sha256\":\"%s\",\"zipUrl\":\"%s\",\"enabled\":%s}",
                id, id, version, version, minCore, zip.length(), sha, url, enabled);
    }

    private ThemeStoreClient.ConnectionFactory mapFactory(Map<String, byte[]> responses, AtomicInteger hits) {
        return url -> {
            hits.incrementAndGet();
            byte[] data = responses.get(url.toString());
            if (data == null) return new FakeConnection(url, 404, new byte[0]);
            return new FakeConnection(url, 200, data);
        };
    }

    private void drainMain() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void autoUpdateSkipsPackReplacedByNewerManualImportDuringDownload() throws Exception {
        File v1 = createPackZip("naruto", 1, 1);
        File v2 = createPackZip("naruto", 2, 1);
        File v3 = createPackZip("naruto", 3, 1);
        ThemeInstaller.installFromZipFile(context, v1, null);
        String url = "https://github.com/oktirus/OktiTVThemes/releases/download/v3/theme-naruto-v2.zip";
        byte[] pack = Files.readAllBytes(v2.toPath());
        byte[] catalog = catalogJson(catalogEntry("naruto", 2, 1, v2, url, true)).getBytes(StandardCharsets.UTF_8);
        AtomicBoolean imported = new AtomicBoolean();
        ThemeAutoUpdateController ctrl = new ThemeAutoUpdateController(activity, () -> true, () -> false,
                new ThemeAutoUpdateController.Listener() {
                    @Override public void onActiveThemeUpdated(String id) { fail("Unexpected active update"); }
                    @Override public void onPackUpdated(String id) { fail("Older upgrade must be skipped"); }
                },
                () -> new ThemeStoreClient(request -> {
                    if (url.equals(request.toString())) {
                        try {
                            ThemeInstaller.installFromZipFile(context, v3, null);
                        } catch (org.json.JSONException error) {
                            throw new IOException(error);
                        }
                        imported.set(true);
                        return new FakeConnection(request, 200, pack);
                    }
                    return new FakeConnection(request, 200, catalog);
                }), new DirectExecutor(), () -> 1234L, () -> 5678L);
        try {
            ctrl.checkAutomatically();
            drainMain();
            assertTrue(imported.get());
            assertEquals(3, ThemeManager.loadAndActivate(context, "naruto").descriptor().version);
        } finally {
            ctrl.close();
            ThemeManager.deleteTheme(context, "naruto");
        }
    }

    @Test
    public void autoUpdatesActiveThemeAndAppliesWhenHomeIsIdle() throws Exception {
        File v1 = createPackZip("naruto", 1, 1);
        ThemeInstaller.installFromZipFile(context, v1, null);
        ThemeManager.loadAndActivate(context, "naruto");
        assertEquals(1, ThemeManager.ensureInitialized(context).descriptor().version);

        File v2 = createPackZip("naruto", 2, 1);
        String zipUrl = "https://github.com/oktirus/OktiTVThemes/releases/download/v3/theme-naruto-v2.zip";
        Map<String, byte[]> responses = new LinkedHashMap<>();
        responses.put(ThemeStoreClient.CATALOG_URL,
                catalogJson(catalogEntry("naruto", 2, 1, v2, zipUrl, true)).getBytes(StandardCharsets.UTF_8));
        responses.put(zipUrl, Files.readAllBytes(v2.toPath()));

        List<String> activeReloads = new ArrayList<>();
        List<String> packUpdates = new ArrayList<>();
        AtomicInteger hits = new AtomicInteger();
        ThemeAutoUpdateController ctrl = new ThemeAutoUpdateController(
                activity, () -> true, () -> false,
                new ThemeAutoUpdateController.Listener() {
                    @Override public void onActiveThemeUpdated(String themeId) { activeReloads.add(themeId); }
                    @Override public void onPackUpdated(String themeId) { packUpdates.add(themeId); }
                },
                () -> new ThemeStoreClient(mapFactory(responses, hits)),
                new DirectExecutor(),
                () -> 1_000_000L, () -> 1_000_000L);

        ctrl.checkAutomatically();
        drainMain();

        assertEquals(List.of("naruto"), packUpdates);
        assertEquals(List.of("naruto"), activeReloads);
        assertTrue(ThemeManager.isActivePackChanged());
        assertEquals(2, ThemeManager.ensureInitialized(context).descriptor().version);
        assertEquals(2, hits.get()); // 1 catalog + 1 zip
        ctrl.close();
    }

    @Test
    public void defersActiveThemeReloadUntilHomeBecomesAvailable() throws Exception {
        File v1 = createPackZip("midnight", 1, 1);
        ThemeInstaller.installFromZipFile(context, v1, null);
        ThemeManager.loadAndActivate(context, "midnight");

        File v2 = createPackZip("midnight", 2, 1);
        String zipUrl = "https://github.com/oktirus/OktiTVThemes/releases/download/v3/theme-midnight-v2.zip";
        Map<String, byte[]> responses = new LinkedHashMap<>();
        responses.put(ThemeStoreClient.CATALOG_URL,
                catalogJson(catalogEntry("midnight", 2, 1, v2, zipUrl, true)).getBytes(StandardCharsets.UTF_8));
        responses.put(zipUrl, Files.readAllBytes(v2.toPath()));

        AtomicBoolean homeIdle = new AtomicBoolean(false);
        List<String> activeReloads = new ArrayList<>();
        ThemeAutoUpdateController ctrl = new ThemeAutoUpdateController(
                activity, homeIdle::get, () -> false,
                new ThemeAutoUpdateController.Listener() {
                    @Override public void onActiveThemeUpdated(String themeId) { activeReloads.add(themeId); }
                    @Override public void onPackUpdated(String themeId) {}
                },
                () -> new ThemeStoreClient(mapFactory(responses, new AtomicInteger())),
                new DirectExecutor(),
                () -> 2_000_000L, () -> 2_000_000L);

        ctrl.checkAutomatically();
        drainMain();

        // Updated on disk, but reload is deferred because user is busy in a panel/game
        assertTrue(ThemeManager.isActivePackChanged());
        assertTrue(activeReloads.isEmpty());

        homeIdle.set(true);
        ctrl.onHomeAvailable();
        drainMain();

        assertEquals(List.of("midnight"), activeReloads);
        assertEquals(2, ThemeManager.ensureInitialized(context).descriptor().version);
        ctrl.close();
    }

    @Test
    public void silentlyUpdatesInactiveInstalledThemeWithoutReloadingActiveTheme() throws Exception {
        File activePack = createPackZip("midnight", 1, 1);
        File otherV1 = createPackZip("naruto", 1, 1);
        ThemeInstaller.installFromZipFile(context, activePack, null);
        ThemeInstaller.installFromZipFile(context, otherV1, null);
        ThemeManager.loadAndActivate(context, "midnight");

        File otherV2 = createPackZip("naruto", 2, 1);
        String zipUrl = "https://github.com/oktirus/OktiTVThemes/releases/download/v3/theme-naruto-v2.zip";
        Map<String, byte[]> responses = new LinkedHashMap<>();
        responses.put(ThemeStoreClient.CATALOG_URL, catalogJson(
                catalogEntry("midnight", 1, 1, activePack,
                        "https://github.com/oktirus/OktiTVThemes/releases/download/v2/theme-midnight-v1.zip", true),
                catalogEntry("naruto", 2, 1, otherV2, zipUrl, true)
        ).getBytes(StandardCharsets.UTF_8));
        responses.put(zipUrl, Files.readAllBytes(otherV2.toPath()));

        List<String> activeReloads = new ArrayList<>();
        List<String> packUpdates = new ArrayList<>();
        ThemeAutoUpdateController ctrl = new ThemeAutoUpdateController(
                activity, () -> true, () -> false,
                new ThemeAutoUpdateController.Listener() {
                    @Override public void onActiveThemeUpdated(String themeId) { activeReloads.add(themeId); }
                    @Override public void onPackUpdated(String themeId) { packUpdates.add(themeId); }
                },
                () -> new ThemeStoreClient(mapFactory(responses, new AtomicInteger())),
                new DirectExecutor(),
                () -> 3_000_000L, () -> 3_000_000L);

        ctrl.checkAutomatically();
        drainMain();

        assertEquals(List.of("naruto"), packUpdates);
        assertTrue(activeReloads.isEmpty());
        assertFalse(ThemeManager.isActivePackChanged());
        assertEquals(2, ThemeManager.loadAndActivate(context, "naruto").descriptor().version);
        ctrl.close();
    }

    @Test
    public void skipsDisabledIncompatibleOrUpToDateThemesAndSyncsDisabledPrefs() throws Exception {
        File narutoV1 = createPackZip("naruto", 1, 1);
        File ghibliV1 = createPackZip("ghibli", 1, 1);
        File futureV1 = createPackZip("midnight", 1, 1);
        ThemeInstaller.installFromZipFile(context, narutoV1, null);
        ThemeInstaller.installFromZipFile(context, ghibliV1, null);
        ThemeInstaller.installFromZipFile(context, futureV1, null);
        ThemeManager.loadAndActivate(context, "naruto");

        File ghibliV2 = createPackZip("ghibli", 2, 1);
        File futureV2 = createPackZip("midnight", 2, ThemeCatalogEntry.CURRENT_CORE_VERSION + 1);
        Map<String, byte[]> responses = new LinkedHashMap<>();
        responses.put(ThemeStoreClient.CATALOG_URL, catalogJson(
                catalogEntry("naruto", 1, 1, narutoV1,
                        "https://github.com/oktirus/OktiTVThemes/releases/download/v2/naruto.zip", true),
                catalogEntry("ghibli", 2, 1, ghibliV2,
                        "https://github.com/oktirus/OktiTVThemes/releases/download/v2/ghibli.zip", false),
                catalogEntry("midnight", 2, ThemeCatalogEntry.CURRENT_CORE_VERSION + 1, futureV2,
                        "https://github.com/oktirus/OktiTVThemes/releases/download/v2/midnight.zip", true)
        ).getBytes(StandardCharsets.UTF_8));

        AtomicInteger hits = new AtomicInteger();
        List<String> packUpdates = new ArrayList<>();
        ThemeAutoUpdateController ctrl = new ThemeAutoUpdateController(
                activity, () -> true, () -> false,
                new ThemeAutoUpdateController.Listener() {
                    @Override public void onActiveThemeUpdated(String themeId) { fail("Unexpected reload"); }
                    @Override public void onPackUpdated(String themeId) { packUpdates.add(themeId); }
                },
                () -> new ThemeStoreClient(mapFactory(responses, hits)),
                new DirectExecutor(),
                () -> 4_000_000L, () -> 4_000_000L);

        ctrl.checkAutomatically();
        drainMain();

        assertEquals(1, hits.get()); // catalog only, zero zip downloads
        assertTrue(packUpdates.isEmpty());
        assertTrue(new PreferencesManager(context).getDisabledThemeIds().contains("ghibli"));
        ctrl.close();
    }

    @Test
    public void throttlesChecksAndRetriesAfterFailureInterval() throws Exception {
        AtomicLong wall = new AtomicLong(10_000_000L);
        AtomicLong elapsed = new AtomicLong(10_000_000L);
        AtomicBoolean failCatalog = new AtomicBoolean(true);
        AtomicInteger hits = new AtomicInteger();

        ThemeStoreClient.ConnectionFactory factory = url -> {
            hits.incrementAndGet();
            if (failCatalog.get()) return new FakeConnection(url, 503, new byte[0]);
            return new FakeConnection(url, 200, "{\"schemaVersion\":1,\"themes\":[]}".getBytes(StandardCharsets.UTF_8));
        };

        ThemeAutoUpdateController ctrl = new ThemeAutoUpdateController(
                activity, () -> true, () -> false,
                new ThemeAutoUpdateController.Listener() {
                    @Override public void onActiveThemeUpdated(String themeId) {}
                    @Override public void onPackUpdated(String themeId) {}
                },
                () -> new ThemeStoreClient(factory),
                new DirectExecutor(),
                wall::get, elapsed::get);

        // 1. First attempt fails -> sets 5 min retry backoff
        ctrl.checkAutomatically();
        drainMain();
        assertEquals(1, hits.get());

        // 2. Immediately retried before 5 min -> skipped
        ctrl.checkAutomatically();
        drainMain();
        assertEquals(1, hits.get());

        // 3. After 5 min -> retries and succeeds -> sets 30 min interval
        failCatalog.set(false);
        elapsed.addAndGet(ThemeAutoUpdateController.RETRY_INTERVAL_MS);
        ctrl.checkAutomatically();
        drainMain();
        assertEquals(2, hits.get());

        // 4. Before 30 min -> skipped
        wall.addAndGet(ThemeAutoUpdateController.CHECK_INTERVAL_MS - 1_000L);
        ctrl.checkAutomatically();
        drainMain();
        assertEquals(2, hits.get());

        // 5. After 30 min -> runs again
        wall.addAndGet(1_000L);
        ctrl.checkAutomatically();
        drainMain();
        assertEquals(3, hits.get());
        ctrl.close();
    }

    @Test
    public void skipsWhenManualStoreIsBusy() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        ThemeAutoUpdateController ctrl = new ThemeAutoUpdateController(
                activity, () -> true, () -> true,
                new ThemeAutoUpdateController.Listener() {
                    @Override public void onActiveThemeUpdated(String themeId) {}
                    @Override public void onPackUpdated(String themeId) {}
                },
                () -> new ThemeStoreClient(mapFactory(Map.of(), hits)),
                new DirectExecutor(),
                () -> 5_000_000L, () -> 5_000_000L);

        ctrl.checkAutomatically();
        drainMain();
        assertEquals(0, hits.get());
        ctrl.close();
    }
}
