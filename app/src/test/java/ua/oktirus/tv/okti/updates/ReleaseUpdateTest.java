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
}
