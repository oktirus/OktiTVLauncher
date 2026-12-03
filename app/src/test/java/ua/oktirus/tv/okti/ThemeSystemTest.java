package ua.oktirus.tv.okti;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemeAssetProvider;
import ua.oktirus.tv.okti.theme.ThemeManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ThemeSystemTest {
    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(context, ThemeManager.BUILTIN_THEME_ID);
    }

    @Test
    public void builtinThemeLoadsAllCoreAssetsAndSharedFont() throws Exception {
        ActiveTheme theme = ThemeManager.ensureInitialized(context);
        assertEquals("builtin", theme.descriptor().id);
        assertEquals("Okti · Базова", theme.descriptor().name);
        assertEquals(2, CatalogData.getScenes().size());
        assertEquals(2, CatalogData.getTechniques().size());

        ThemeAssetProvider assets = theme.assets();
        assertTrue(assets.exists("theme.json"));
        assertTrue(assets.exists("scenes/scene-midnight_aurora.jpg"));
        assertTrue(assets.exists("scenes/thumb-midnight_aurora.webp"));
        assertTrue(assets.exists("audio/ui-focus.wav"));
        assertTrue("Shared Core font must be reachable through ThemeAssetProvider",
                assets.exists("fonts/NunitoSans.ttf"));
    }

    @Test
    public void sanitizeRelativePathRejectsTraversal() {
        assertThrows(IOException.class, () -> ThemeAssetProvider.sanitizeRelativePath("../secret.txt"));
        assertThrows(IOException.class, () -> ThemeAssetProvider.sanitizeRelativePath("scenes/../../etc/passwd"));
        assertThrows(IOException.class, () -> ThemeAssetProvider.sanitizeRelativePath(""));
        assertThrows(IOException.class, () -> ThemeAssetProvider.sanitizeRelativePath(null));
    }

    @Test
    public void externalThemeLoadsIsolatesPreferencesAndFallsBackOnDelete() throws Exception {
        File extDir = ThemeManager.getThemeDir(context, "custom_world");
        assertTrue(extDir.mkdirs() || extDir.isDirectory());

        String extJson = "{\n"
                + "  \"schemaVersion\": 1,\n"
                + "  \"meta\": { \"id\": \"custom_world\", \"version\": 2, \"name\": \"Тестовий світ\", \"subtitle\": \"Зовнішній пак\" },\n"
                + "  \"palette\": { \"bg\": \"#101010\", \"accent\": \"#ff6600\" },\n"
                + "  \"defaults\": { \"sceneId\": \"s1\", \"techniqueId\": \"t1\" },\n"
                + "  \"scenes\": [ { \"id\": \"s1\", \"title\": \"Сцена 1\", \"image\": \"scenes/s1.jpg\", \"thumb\": \"scenes/t1.webp\" } ],\n"
                + "  \"techniques\": [ { \"id\": \"t1\", \"name\": \"Ефект 1\", \"accentHex\": \"#ff6600\", \"mode\": \"t1\" } ]\n"
                + "}";
        try (FileOutputStream fos = new FileOutputStream(new File(extDir, "theme.json"))) {
            fos.write(extJson.getBytes(StandardCharsets.UTF_8));
        }

        PreferencesManager prefs = new PreferencesManager(context);
        prefs.setPins(Arrays.asList("com.example.one", "com.example.two"));
        prefs.setScene("warm_horizon");
        prefs.setRunnerBest("spark", 420);

        ActiveTheme loaded = ThemeManager.loadAndActivate(context, "custom_world");
        assertEquals("custom_world", loaded.descriptor().id);
        assertEquals("Тестовий світ", loaded.descriptor().name);
        assertTrue("External theme still resolves shared Core font", loaded.assets().exists("fonts/NunitoSans.ttf"));

        // Global pins persist across theme switch
        List<String> pins = prefs.getPins();
        assertNotNull(pins);
        assertEquals(2, pins.size());

        // Per-theme settings are isolated
        assertEquals("s1", prefs.getScene());
        assertEquals(0, prefs.getRunnerBest("spark"));
        prefs.setRunnerBest("hero_x", 999);
        assertEquals(999, prefs.getRunnerBest("hero_x"));

        // Deleting active external theme safely falls back to builtin
        assertTrue(ThemeManager.deleteTheme(context, "custom_world"));
        assertFalse(extDir.exists());
        assertEquals(ThemeManager.BUILTIN_THEME_ID, ActiveTheme.current().descriptor().id);
        assertEquals("warm_horizon", prefs.getScene());
        assertEquals(420, prefs.getRunnerBest("spark"));
    }

    @Test
    public void builtinThemeCannotBeDeleted() {
        assertFalse(ThemeManager.deleteTheme(context, ThemeManager.BUILTIN_THEME_ID));
    }
}
