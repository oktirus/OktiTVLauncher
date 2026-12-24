package ua.oktirus.tv.okti.updates;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;

import static org.junit.Assert.*;

public class ReleaseUpdateTest {
    private static final String VALID_SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private JSONObject sampleRelease(String repo, String apkName, long size) throws Exception {
        JSONArray assets = new JSONArray();
        assets.put(new JSONObject()
                .put("name", "update.json")
                .put("size", 256)
                .put("browser_download_url", "https://github.com/" + repo + "/releases/download/v1.0.0/update.json"));
        assets.put(new JSONObject()
                .put("name", apkName)
                .put("size", size)
                .put("browser_download_url", "https://github.com/" + repo + "/releases/download/v1.0.0/" + apkName));
        return new JSONObject()
                .put("draft", false)
                .put("prerelease", false)
                .put("assets", assets);
    }

    private JSONObject sampleManifest(String appId, String apkName, long size) throws Exception {
        return new JSONObject()
                .put("schemaVersion", 1)
                .put("applicationId", appId)
                .put("versionCode", 2)
                .put("versionName", "0.2.0")
                .put("bytes", size)
                .put("sha256", VALID_SHA)
                .put("apkName", apkName)
                .put("notes", "Test release");
    }

    @Test
    public void systemErrorTextsNeverReachTheScreen() {
        String fallback = "Не вдалося.";
        assertEquals("Операцію скасовано.",
                GitHubHttpHelper.userMessage(new IOException("Операцію скасовано."), fallback));
        assertEquals("Немає зв’язку з GitHub. Перевірте інтернет.", GitHubHttpHelper.userMessage(
                new java.net.UnknownHostException("Unable to resolve host \"raw.githubusercontent.com\""), fallback));
        assertEquals(fallback, GitHubHttpHelper.userMessage(new org.json.JSONException("No value for themes"), fallback));
        assertEquals(fallback, GitHubHttpHelper.userMessage(new IOException(), fallback));
    }

    @Test
    public void acceptsValidOktiRelease() throws Exception {
        JSONObject release = sampleRelease("oktirus/OktiTVLauncher", "OktiTV-0.2.0.apk", 1_500_000L);
        JSONObject manifest = sampleManifest("ua.oktirus.tv.okti", "OktiTV-0.2.0.apk", 1_500_000L);
        ReleaseUpdate parsed = ReleaseUpdate.parse(release, manifest);
        assertEquals(2L, parsed.versionCode);
        assertEquals("0.2.0", parsed.versionName);
    }

    @Test
    public void rejectsForeignRepositoryOrApplicationId() throws Exception {
        JSONObject badRepo = sampleRelease("oktirus/NarutoLauncher", "OktiTV-0.2.0.apk", 1_500_000L);
        JSONObject manifest = sampleManifest("ua.oktirus.tv.okti", "OktiTV-0.2.0.apk", 1_500_000L);
        assertThrows(IOException.class, () -> ReleaseUpdate.parse(badRepo, manifest));

        JSONObject goodRepo = sampleRelease("oktirus/OktiTVLauncher", "OktiTV-0.2.0.apk", 1_500_000L);
        JSONObject badApp = sampleManifest("ua.konoha.tv.nativeparity", "OktiTV-0.2.0.apk", 1_500_000L);
        assertThrows(IOException.class, () -> ReleaseUpdate.parse(goodRepo, badApp));
    }

    @Test
    public void preservesEncodingOfReleaseTagWhenResolvingApk() throws Exception {
        JSONObject manifest = sampleManifest("ua.oktirus.tv.okti", "OktiTV-1.4.1-debug.apk", 716_334L);
        String base = "https://github.com/oktirus/OktiTVLauncher/releases/download/v1.4.1%23candidate/";
        assertEquals(base + "OktiTV-1.4.1-debug.apk", ReleaseUpdate.parse(manifest, base + "update.json").apkUrl);
    }

    @Test
    public void installCancellationAndCommitHaveOneHandoffPoint() throws Exception {
        UpdateInstaller.Installation interrupted = new UpdateInstaller.Installation();
        assertTrue(interrupted.cancel());
        assertThrows(IOException.class, interrupted::beginCommit);

        UpdateInstaller.Installation handedOff = new UpdateInstaller.Installation();
        handedOff.beginCommit();
        assertFalse(handedOff.cancel());
        handedOff.checkCancelled();
    }

    @Test
    public void latestUsesDirectReleaseDownloadAndPinsRedirectedTagWithoutApiHost() throws Exception {
        JSONObject manifest = sampleManifest("ua.oktirus.tv.okti", "OktiTV-1.4.1-debug.apk", 716_334L);
        java.util.List<String> visited = new java.util.ArrayList<>();
        GitHubReleaseClient client = new GitHubReleaseClient(url -> {
            String raw = url.toString();
            visited.add(raw);
            assertNotEquals("Must not hit rate-limited api.github.com", "api.github.com", url.getHost());
            return new java.net.HttpURLConnection(url) {
                @Override public void disconnect() {}
                @Override public boolean usingProxy() { return false; }
                @Override public void connect() {}
                @Override public int getResponseCode() {
                    if (raw.contains("/releases/latest/download/")) return 302;
                    if (raw.contains("/releases/download/v1.4.1/")) return 302;
                    return 200;
                }
                @Override public String getHeaderField(String name) {
                    if (!"Location".equalsIgnoreCase(name)) return null;
                    if (raw.contains("/releases/latest/download/")) {
                        return "https://github.com/oktirus/OktiTVLauncher/releases/download/v1.4.1/update.json";
                    }
                    if (raw.contains("/releases/download/v1.4.1/")) {
                        return "https://release-assets.githubusercontent.com/github-production-release-asset/1/update.json";
                    }
                    return null;
                }
                @Override public java.io.InputStream getInputStream() {
                    return new java.io.ByteArrayInputStream(
                            manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            };
        });

        ReleaseUpdate update = client.latest();
        assertEquals(2L, update.versionCode);
        assertEquals("https://github.com/oktirus/OktiTVLauncher/releases/download/v1.4.1/OktiTV-1.4.1-debug.apk",
                update.apkUrl);
        assertEquals(3, visited.size());
        assertEquals(ReleaseUpdate.LATEST_MANIFEST_URL, visited.get(0));

        assertThrows(IOException.class, () -> ReleaseUpdate.parse(
                manifest, "https://github.com/oktirus/OtherRepo/releases/download/v1.4.1/update.json"));
        assertThrows(IOException.class, () -> ReleaseUpdate.parse(
                manifest, "https://github.com/oktirus/OktiTVLauncher/releases/download/v1/../../evil/update.json"));
        JSONObject traversalApk = sampleManifest("ua.oktirus.tv.okti", "..evil.apk", 716_334L);
        assertThrows(IOException.class, () -> ReleaseUpdate.parse(
                traversalApk, ReleaseUpdate.LATEST_MANIFEST_URL));
    }
}
