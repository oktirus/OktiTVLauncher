package ua.oktirus.tv.okti;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowChoreographer;

import ua.oktirus.tv.okti.effects.FocusEffectDriver;
import ua.oktirus.tv.okti.effects.FocusEffectRegistry;
import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.panels.ThemeStorePanel;
import ua.oktirus.tv.okti.store.ThemeCatalogEntry;
import ua.oktirus.tv.okti.store.ThemeInstaller;
import ua.oktirus.tv.okti.theme.ThemeDescriptor;
import ua.oktirus.tv.okti.theme.ThemeManager;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** Software Skia rendering of Okti TV across Builtin, Theme Store, Unified Runner, and all 3 packed ZIP themes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w1280dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class OktiUiRenderTest {

    @Test
    public void midnightGarlandLightsFollowFocusDirection() {
        Context context = RuntimeEnvironment.getApplication();
        FocusEffectDriver driver = FocusEffectRegistry.create(context, "builtin", null);
        String effect = "midnight_garland";
        Bitmap frame = Bitmap.createBitmap(440, 220, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        try {
            assertTrue(driver.isElevatedAboveDock(effect));
            assertTrue(driver.isEffectIdle(effect, 2000L));

            float duration = FocusEffectDriver.TRAIL_DURATION_SECONDS;
            driver.drawTrail(canvas, effect, 80f, 150f, 360f, 150f, 44f, duration * 0.81f, 0.1);
            assertTrue(glowAlpha(frame, 80, 220) > glowAlpha(frame, 220, 360));

            frame.eraseColor(Color.TRANSPARENT);
            driver.drawTrail(canvas, effect, 80f, 150f, 360f, 150f, 44f, duration * 0.43f, 0.26);
            assertTrue(glowAlpha(frame, 80, 220) < glowAlpha(frame, 220, 360));

            frame.eraseColor(Color.TRANSPARENT);
            driver.drawTrail(canvas, effect, 360f, 150f, 80f, 150f, 44f, duration * 0.81f, 0.1);
            assertTrue(glowAlpha(frame, 80, 220) < glowAlpha(frame, 220, 360));

            frame.eraseColor(Color.TRANSPARENT);
            driver.drawUnderlay(canvas, effect, 170f, 150f, 44f);
            assertTrue(Color.alpha(frame.getPixel(170, 99)) > 0);
            assertEquals(0, Color.alpha(frame.getPixel(170, 150)));
            driver.drawEffect(canvas, effect, 170f, 150f, 44f, 0L, 0f, false);
            assertTrue(Color.alpha(frame.getPixel(210, 107)) > 0);
        } finally {
            frame.recycle();
            driver.release();
        }
    }

    private static long glowAlpha(Bitmap frame, int left, int right) {
        long sum = 0;
        for (int y = 70; y < 150; y++) {
            for (int x = left; x < right; x++) {
                sum += Color.alpha(frame.getPixel(x, y));
            }
        }
        return sum;
    }

    @Test
    public void christmasStarRetargetsFromItsCurrentArcPosition() {
        FocusEffectDriver driver = FocusEffectRegistry.create(
                RuntimeEnvironment.getApplication(), "builtin", null);
        String effect = "christmas_star";
        Bitmap frame = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        try {
            assertTrue(driver.isElevatedAboveDock(effect));
            assertTrue(driver.allowsLongDockHop(effect));
            driver.drawEffect(canvas, effect, 80f, 150f, 40f, 0L, 0f, true);
            assertEquals(255, Color.alpha(frame.getPixel(111, 111)));

            driver.hopMascotTo(effect, 260f, 150f, 40f, 100L);
            frame.eraseColor(Color.TRANSPARENT);
            driver.drawEffect(canvas, effect, 260f, 150f, 40f, 297L, 0f, true);
            assertEquals(255, Color.alpha(frame.getPixel(201, 85)));
            assertEquals(0, Color.alpha(frame.getPixel(291, 111)));

            driver.hopMascotTo(effect, 330f, 150f, 40f, 297L);
            frame.eraseColor(Color.TRANSPARENT);
            driver.drawEffect(canvas, effect, 330f, 150f, 40f, 297L, 0f, true);
            assertEquals(255, Color.alpha(frame.getPixel(201, 85)));

            frame.eraseColor(Color.TRANSPARENT);
            driver.drawEffect(canvas, effect, 330f, 150f, 40f, 720L, 0f, true);
            assertEquals(255, Color.alpha(frame.getPixel(361, 111)));
            assertEquals(0, Color.alpha(frame.getPixel(201, 85)));

            driver.resetMascotState();
            frame.eraseColor(Color.TRANSPARENT);
            driver.drawEffect(canvas, effect, 80f, 150f, 40f, 800L, 1f, false);
            assertEquals(255, Color.alpha(frame.getPixel(111, 111)));
            assertEquals(0, Color.alpha(frame.getPixel(361, 111)));
        } finally {
            driver.release();
            frame.recycle();
        }
    }

    @Test
    public void festivePropsCrossTheDockAndFinishTheirArrivalAnimation() {
        FocusEffectDriver driver = FocusEffectRegistry.create(
                RuntimeEnvironment.getApplication(), "builtin", null);
        Bitmap rest = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        Bitmap frame = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        try {
            for (String id : new String[]{"midnight_express", "midnight_snow_globe", "midnight_party_popper"}) {
                driver.resetMascotState();
                rest.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(new Canvas(rest), id, 80f, 150f, 40f, 0L, 0f, true);
                assertTrue(id, driver.isElevatedAboveDock(id));
                assertTrue(id, glowAlpha(rest, 70, 170) > 0L);

                driver.hopMascotTo(id, 320f, 150f, 40f, 100L);
                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, id, 320f, 150f, 40f, 310L, 0f, true);
                assertTrue(id, glowAlpha(frame, 170, 265) > 0L);
                assertEquals(id, 0L, glowAlpha(frame, 305, 415));
                assertFalse(id, driver.isEffectIdle(id, 310L));

                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, id, 320f, 150f, 40f, 650L, 0f, true);
                assertTrue(id, glowAlpha(frame, 305, 415) > 0L);
                assertTrue(id, driver.isEffectIdle(id, 1900L));

                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, id, 80f, 150f, 40f, 1900L, 0f, false);
                assertTrue(id, rest.sameAs(frame));
            }
        } finally {
            driver.release();
            rest.recycle();
            frame.recycle();
        }
    }

    private static void flushExecutor(Object owner, String fieldName, String execField) throws Exception {
        Field f1 = owner.getClass().getDeclaredField(fieldName);
        f1.setAccessible(true);
        Object target = f1.get(owner);
        if (target == null) return;
        Field f2 = target.getClass().getDeclaredField(execField);
        f2.setAccessible(true);
        ExecutorService exec = (ExecutorService) f2.get(target);
        if (exec != null && !exec.isShutdown()) {
            Future<?> barrier = exec.submit(() -> {});
            barrier.get(5, TimeUnit.SECONDS);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
    }

    private static void flushFocusEffect(MainActivity activity, View root, int w, int h) throws Exception {
        // First measure/layout/draw pass triggers lazy async decode of mascot/aura bitmaps
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
        root.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        );
        root.layout(0, 0, w, h);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
        Bitmap warmup = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(warmup));
        warmup.recycle();

        Field focusField = MainActivity.class.getDeclaredField("focusOverlay");
        focusField.setAccessible(true);
        Object focusOverlay = focusField.get(activity);
        if (focusOverlay == null) return;
        Field driverField = focusOverlay.getClass().getDeclaredField("driver");
        driverField.setAccessible(true);
        Object driver = driverField.get(focusOverlay);
        if (driver == null) return;
        try {
            Field rendererField = driver.getClass().getDeclaredField("renderer");
            rendererField.setAccessible(true);
            Object renderer = rendererField.get(driver);
            if (renderer != null) {
                Field execField = renderer.getClass().getDeclaredField("decodeExecutor");
                execField.setAccessible(true);
                ExecutorService exec = (ExecutorService) execField.get(renderer);
                if (exec != null && !exec.isShutdown()) {
                    Future<?> barrier = exec.submit(() -> {});
                    barrier.get(5, TimeUnit.SECONDS);
                }
            }
        } catch (NoSuchFieldException ignored) {}
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
    }

    private void saveViewPng(View view, int w, int h, String fileName) throws Exception {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
        view.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        );
        view.layout(0, 0, w, h);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        view.draw(canvas);

        File outDir = new File("build/reports/native-ui");
        assertTrue(outDir.isDirectory() || outDir.mkdirs());
        try (FileOutputStream fos = new FileOutputStream(new File(outDir, fileName))) {
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, fos));
        }
        bmp.recycle();
    }

    @Test
    public void rendersBuiltinHomeSettingsThemeStoreAndRunner() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            assertNotNull(root);

            flushExecutor(activity, "appManager", "executor");
            flushExecutor(activity, "dockView", "iconExecutor");
            flushExecutor(activity, "backgroundView", "decodeExecutor");
            saveViewPng(root, 1280, 720, "okti-home-1280x720.png");

            // Open Settings
            ArrayList<View> found = new ArrayList<>();
            root.findViewsWithText(found, "Налаштування", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            assertFalse(found.isEmpty());
            found.get(0).performClick();
            saveViewPng(root, 1280, 720, "okti-settings-1280x720.png");

            // Open Theme Store directly & populate sample catalog entries to verify store UI
            java.lang.reflect.Method openStore = MainActivity.class.getDeclaredMethod("openThemeStorePanel");
            openStore.setAccessible(true);
            openStore.invoke(activity);
            Field storeField = MainActivity.class.getDeclaredField("themeStorePanel");
            storeField.setAccessible(true);
            ThemeStorePanel storePanel = (ThemeStorePanel) storeField.get(activity);
            assertNotNull(storePanel);
            storePanel.setCatalogForTesting(List.of(
                    new ThemeCatalogEntry("naruto", "Наруто · Коноха", "18 сцен, 10 технік чакри та біг лісом", 1, 1,
                            14_720_000L, "1dc4d2533de50000000000000000000000000000000000000000000000000000",
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-naruto-v1.zip", ""),
                    new ThemeCatalogEntry("ghibli", "Долина Ghibli", "8 краєвидів, 6 духів та 3-геройний забіг", 1, 1,
                            7_980_000L, "538b2cdb16070000000000000000000000000000000000000000000000000000",
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-ghibli-v1.zip", ""),
                    new ThemeCatalogEntry("hogwarts", "Гоґвортс · Кінохроніки", "35mm сцени замку, 6 заклять і політ", 1, 1,
                            6_980_000L, "d924c9e3cb3f0000000000000000000000000000000000000000000000000000",
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-hogwarts-v1.zip", "")
            ));
            flushExecutor(activity, "themeStorePanel", "diskExecutor");
            saveViewPng(root, 1280, 720, "okti-theme-store-1280x720.png");

            activity.onBackPressed();

            // Open Unified Runner Game
            found.clear();
            root.findViewsWithText(found, "Мінігра", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            if (found.isEmpty()) {
                root.findViewsWithText(found, "Okti Runner", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            }
            assertFalse("Game button must be present", found.isEmpty());
            found.get(0).performClick();
            saveViewPng(root, 1280, 720, "okti-runner-builtin-1280x720.png");
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void installsAndRendersAllPackedThemeZips() throws Exception {
        String packedDirPath = System.getProperty("okti.packedThemesDir", "");
        if (packedDirPath.isEmpty()) return;
        File packedDir = new File(packedDirPath);
        if (!packedDir.isDirectory()) return;

        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();

        String[][] packs = {
                {"naruto", "theme-naruto-v1.zip"},
                {"ghibli", "theme-ghibli-v1.zip"},
                {"hogwarts", "theme-hogwarts-v1.zip"},
                {"midnight", "theme-midnight-v2.zip"}
        };
        for (String[] pair : packs) {
            File zip = new File(packedDir, pair[1]);
            assertTrue("Missing packed theme zip: " + zip, zip.isFile());
            ThemeDescriptor installed = ThemeInstaller.installFromZipFile(app, zip, ThemeInstaller.sha256(zip));
            assertEquals(pair[0], installed.id);

            ThemeManager.loadAndActivate(app, pair[0]);
            ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
            try {
                MainActivity activity = controller.get();
                View root = activity.findViewById(android.R.id.content);
                flushExecutor(activity, "appManager", "executor");
                flushExecutor(activity, "dockView", "iconExecutor");
                flushExecutor(activity, "backgroundView", "decodeExecutor");
                flushFocusEffect(activity, root, 1280, 720);
                saveViewPng(root, 1280, 720, "okti-theme-" + pair[0] + "-home-1280x720.png");

                // Also verify aura technique rendering BEHIND borderless dock icon + per-technique scale
                String auraId = switch (pair[0]) {
                    case "naruto" -> "rasengan";
                    case "ghibli" -> "calcifer";
                    case "hogwarts" -> "patronus";
                    default -> installed.defaultTechniqueId;
                };
                java.lang.reflect.Method applyTech = MainActivity.class.getDeclaredMethod(
                        "applyTechnique", ua.oktirus.tv.okti.model.Technique.class);
                applyTech.setAccessible(true);
                applyTech.invoke(activity, CatalogData.findTechnique(auraId));
                flushFocusEffect(activity, root, 1280, 720);
                saveViewPng(root, 1280, 720, "okti-theme-" + pair[0] + "-" + auraId + "-1280x720.png");

                if ("naruto".equals(pair[0])) {
                    java.lang.reflect.Method openSettings = MainActivity.class.getDeclaredMethod("openSettingsPanel");
                    openSettings.setAccessible(true);
                    openSettings.invoke(activity);
                    saveViewPng(root, 1280, 720, "okti-theme-naruto-settings-1280x720.png");
                    activity.onBackPressed();
                }

                // Open Unified Runner for this theme and flush its bitmap loader
                java.lang.reflect.Method openRunner = MainActivity.class.getDeclaredMethod("openRunnerGame");
                openRunner.setAccessible(true);
                openRunner.invoke(activity);
                flushExecutor(activity, "runnerView", "decodeExecutor");
                saveViewPng(root, 1280, 720, "okti-theme-" + pair[0] + "-runner-1280x720.png");
            } finally {
                controller.pause().stop().destroy();
            }
        }
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
    }

    @Test
    public void verifiesAll22TechniqueScalesAndZOrderParity() {
        Context app = RuntimeEnvironment.getApplication();
        FocusEffectDriver naruto = FocusEffectRegistry.create(app, "naruto", null);
        FocusEffectDriver ghibli = FocusEffectRegistry.create(app, "ghibli", null);
        FocusEffectDriver hogwarts = FocusEffectRegistry.create(app, "hogwarts", null);
        try {
            assertTrue(naruto.isElevatedAboveDock("gamabunta"));
            assertFalse(naruto.isElevatedAboveDock("rasengan"));
            assertEquals(1.00f, naruto.getTechniqueScale("gamabunta"), 0.001f);
            assertEquals(1.40f, naruto.getTechniqueScale("summoning"), 0.001f);
            assertEquals(1.40f, naruto.getTechniqueScale("hiraishin"), 0.001f);
            assertEquals(1.38f, naruto.getTechniqueScale("sharingan"), 0.001f);
            assertEquals(1.36f, naruto.getTechniqueScale("rasengan"), 0.001f);
            assertEquals(1.36f, naruto.getTechniqueScale("amaterasu"), 0.001f);
            assertEquals(1.34f, naruto.getTechniqueScale("kurama"), 0.001f);
            assertEquals(1.34f, naruto.getTechniqueScale("fireball"), 0.001f);
            assertEquals(1.32f, naruto.getTechniqueScale("chidori"), 0.001f);
            assertEquals(1.32f, naruto.getTechniqueScale("rasenshuriken"), 0.001f);

            assertTrue(ghibli.isElevatedAboveDock("soot_sprites"));
            assertFalse(ghibli.isElevatedAboveDock("calcifer"));
            assertEquals(1.00f, ghibli.getTechniqueScale("soot_sprites"), 0.001f);
            assertEquals(1.36f, ghibli.getTechniqueScale("calcifer"), 0.001f);
            assertEquals(1.36f, ghibli.getTechniqueScale("kodama"), 0.001f);
            assertEquals(1.32f, ghibli.getTechniqueScale("wind_petal"), 0.001f);
            assertEquals(1.32f, ghibli.getTechniqueScale("aetherium"), 0.001f);
            assertEquals(1.32f, ghibli.getTechniqueScale("paper_birds"), 0.001f);

            assertTrue(hogwarts.isElevatedAboveDock("golden_snitch"));
            assertFalse(hogwarts.isElevatedAboveDock("patronus"));
            assertEquals(1.06f, hogwarts.getTechniqueScale("golden_snitch"), 0.001f);
            assertEquals(1.38f, hogwarts.getTechniqueScale("time_turner"), 0.001f);
            assertEquals(1.36f, hogwarts.getTechniqueScale("patronus"), 0.001f);
            assertEquals(1.32f, hogwarts.getTechniqueScale("lumos"), 0.001f);
            assertEquals(1.32f, hogwarts.getTechniqueScale("phoenix_flame"), 0.001f);
            assertEquals(1.32f, hogwarts.getTechniqueScale("owl_post"), 0.001f);
        } finally {
            naruto.release();
            ghibli.release();
            hogwarts.release();
        }
    }

    @Test
    @Config(qualifiers = "w1366dp-h768dp-land-mdpi")
    public void rendersMatched1366ForCompareFrames() throws Exception {
        String packedDirPath = System.getProperty("okti.packedThemesDir", "");
        if (packedDirPath.isEmpty()) return;
        File packedDir = new File(packedDirPath);
        if (!packedDir.isDirectory()) return;

        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();

        String[][] packs = {
                {"naruto", "theme-naruto-v1.zip"},
                {"ghibli", "theme-ghibli-v1.zip"},
                {"hogwarts", "theme-hogwarts-v1.zip"}
        };
        for (String[] pair : packs) {
            File zip = new File(packedDir, pair[1]);
            if (!zip.isFile()) continue;
            ThemeInstaller.installFromZipFile(app, zip, ThemeInstaller.sha256(zip));
            ThemeManager.loadAndActivate(app, pair[0]);
            ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
            try {
                MainActivity activity = controller.get();
                View root = activity.findViewById(android.R.id.content);
                flushExecutor(activity, "appManager", "executor");
                flushExecutor(activity, "dockView", "iconExecutor");
                flushExecutor(activity, "backgroundView", "decodeExecutor");
                flushFocusEffect(activity, root, 1366, 768);
                saveViewPng(root, 1366, 768, "okti-" + pair[0] + "-home-1366.png");
            } finally {
                controller.pause().stop().destroy();
            }
        }
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
    }

    @Test
    @Config(qualifiers = "w800dp-h450dp-land-mdpi")
    public void rendersHomeCleanlyOnCompactViewport() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            flushExecutor(activity, "appManager", "executor");
            flushExecutor(activity, "dockView", "iconExecutor");
            flushExecutor(activity, "backgroundView", "decodeExecutor");
            saveViewPng(root, 800, 450, "okti-home-compact-800x450.png");
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
