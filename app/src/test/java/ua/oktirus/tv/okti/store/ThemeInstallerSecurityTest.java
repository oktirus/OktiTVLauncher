package ua.oktirus.tv.okti.store;

import android.content.Context;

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
    public void rejectsBuiltinOverwrite() throws Exception {
        File zip = createZip("builtin_spoof.zip", new String[][]{
                {"theme.json", minimalThemeJson("builtin", 99)},
                {"scenes/s1.jpg", "fakejpg"}
        });
        assertThrows(IOException.class, () -> ThemeInstaller.installFromZipFile(context, zip, null));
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

        ActiveTheme upgraded = ThemeManager.loadAndActivate(context, "demo_pack");
        assertEquals("Test demo_pack v2", upgraded.descriptor().name);

        // Deleting active theme safely falls back to builtin
        assertTrue(ThemeManager.deleteTheme(context, "demo_pack"));
        assertEquals("builtin", ActiveTheme.current().descriptor().id);
    }
}
