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
import ua.oktirus.tv.okti.effects.HogwartsSpellRenderer;
import ua.oktirus.tv.okti.game.RunnerPhysics;
import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.panels.ThemeStorePanel;
import ua.oktirus.tv.okti.store.ThemeCatalogEntry;
import ua.oktirus.tv.okti.store.ThemeInstaller;
import ua.oktirus.tv.okti.theme.ThemeDescriptor;
import ua.oktirus.tv.okti.theme.ThemeManager;
import ua.oktirus.tv.okti.theme.ThemeParser;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeFalse;

/** Software Skia rendering of Core and, when supplied, external theme packs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w1280dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class OktiUiRenderTest {

    @Test
    public void midnightGarlandRetargetsInFlightAndSettlesWithReducedMotionSupport() {
        Context context = RuntimeEnvironment.getApplication();
        FocusEffectDriver driver = FocusEffectRegistry.create(context, "builtin", null);
        String effect = "midnight_garland";
        Bitmap frame = Bitmap.createBitmap(440, 340, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        try {
            assertTrue(driver.isElevatedAboveDock(effect));
            assertTrue(driver.allowsLongDockHop(effect));
            assertTrue(driver.isEffectIdle(effect, 2000L));

            driver.drawEffect(canvas, effect, 80f, 240f, 44f, 0L, 0f, true);
            driver.hopMascotTo(effect, 360f, 240f, 44f, 100L);
            assertFalse(driver.isEffectIdle(effect, 305L));

            long midflight = 425L;
            driver.drawEffect(canvas, effect, 360f, 240f, 44f, midflight, 0f, true);
            assertEquals(0L, glowAlpha(frame, 0, 440));
            driver.drawUnderlay(canvas, effect, 360f, 240f, 44f);
            assertTrue(glowAlpha(frame, 170, 280) > 0);
            assertEquals(0L, glowAlpha(frame, 325, 440));
            assertTrue(glowAlpha(frame, 170, 280, 145) > 0);
            assertEquals(0, brightBulbPixels(frame));

            Bitmap airborne = frame.copy(Bitmap.Config.ARGB_8888, false);
            try {
                driver.hopMascotTo(effect, 115f, 240f, 44f, midflight);
                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, effect, 115f, 240f, 44f, midflight, 0f, true);
                driver.drawUnderlay(canvas, effect, 115f, 240f, 44f);
                assertTrue(airborne.sameAs(frame));
            } finally {
                airborne.recycle();
            }

            frame.eraseColor(Color.TRANSPARENT);
            assertTrue(driver.isEffectIdle(effect, 1600L));
            driver.drawEffect(canvas, effect, 115f, 240f, 44f, 1600L, 0f, true);
            assertEquals(0L, glowAlpha(frame, 0, 440));
            driver.drawUnderlay(canvas, effect, 115f, 240f, 44f);
            Bitmap settled = frame.copy(Bitmap.Config.ARGB_8888, false);
            try {
                assertTrue(glowAlpha(frame, 45, 170) > 0);
                assertEquals(0L, glowAlpha(frame, 210, 440));
                assertEquals(0, Color.alpha(frame.getPixel(115, 240)));
                assertTrue(brightBulbPixels(frame) > 0);
                driver.hopMascotTo(effect, 395f, 240f, 44f, 1700L);
                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, effect, 395f, 240f, 44f, 2350L, 0f, true);
                driver.drawUnderlay(canvas, effect, 395f, 240f, 44f);
                assertTrue(glowAlpha(frame, 330, 440) > 0);
                assertEquals(0, brightBulbPixels(frame));
                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, effect, 395f, 240f, 44f, 2510L, 0f, true);
                driver.drawUnderlay(canvas, effect, 395f, 240f, 44f);
                assertTrue(brightBulbPixels(frame) > 0);
                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, effect, 115f, 240f, 44f, 2520L, 1f, false);
                driver.drawUnderlay(canvas, effect, 115f, 240f, 44f);
                assertTrue(settled.sameAs(frame));
            } finally {
                settled.recycle();
            }
        } finally {
            frame.recycle();
            driver.release();
        }
    }

    private static int brightBulbPixels(Bitmap frame) {
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y++) {
            for (int x = 0; x < frame.getWidth(); x++) {
                int pixel = frame.getPixel(x, y);
                if (Color.alpha(pixel) > 100 && Color.red(pixel) > 245 && Color.green(pixel) > 180) count++;
            }
        }
        return count;
    }

    private static long glowAlpha(Bitmap frame, int left, int right) {
        return glowAlpha(frame, left, right, frame.getHeight());
    }

    private static long glowAlpha(Bitmap frame, int left, int right, int bottom) {
        long sum = 0;
        for (int y = 0; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                sum += Color.alpha(frame.getPixel(x, y));
            }
        }
        return sum;
    }

    @Test
    public void christmasStarStaysInFrontOfTheIconAndRetargetsFromItsCurrentArcPosition() {
        FocusEffectDriver driver = FocusEffectRegistry.create(
                RuntimeEnvironment.getApplication(), "builtin", null);
        String effect = "christmas_star";
        Bitmap frame = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        Bitmap midflight = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        try {
            assertTrue(driver.isElevatedAboveDock(effect));
            assertTrue(driver.allowsLongDockHop(effect));
            assertFalse(driver.hasAnimatedUnderlay(effect));
            driver.drawUnderlay(canvas, effect, 80f, 150f, 40f);
            assertTrue(Color.alpha(frame.getPixel(80, 89)) < 255);
            driver.drawEffect(canvas, effect, 80f, 150f, 40f, 0L, 0f, true);
            assertEquals(255, Color.alpha(frame.getPixel(80, 89)));

            driver.hopMascotTo(effect, 260f, 150f, 40f, 100L);
            frame.eraseColor(Color.TRANSPARENT);
            driver.drawEffect(canvas, effect, 260f, 150f, 40f, 529L, 0f, true);
            driver.drawUnderlay(canvas, effect, 260f, 150f, 40f);
            assertTrue(glowAlpha(frame, 150, 300) > 0L);
            new Canvas(midflight).drawBitmap(frame, 0f, 0f, null);

            driver.hopMascotTo(effect, 330f, 150f, 40f, 529L);
            frame.eraseColor(Color.TRANSPARENT);
            driver.drawEffect(canvas, effect, 330f, 150f, 40f, 529L, 0f, true);
            driver.drawUnderlay(canvas, effect, 260f, 150f, 40f);
            assertTrue(midflight.sameAs(frame));

            frame.eraseColor(Color.TRANSPARENT);
            driver.drawEffect(canvas, effect, 330f, 150f, 40f, 2700L, 0f, true);
            assertTrue(glowAlpha(frame, 315, 440) > 0L);
            driver.drawUnderlay(canvas, effect, 330f, 150f, 40f);
            assertTrue(glowAlpha(frame, 315, 440) > 0L);
            assertEquals(0L, glowAlpha(frame, 60, 150));
            assertFalse(driver.isEffectIdle(effect, 2700L));

            driver.resetMascotState();
            frame.eraseColor(Color.TRANSPARENT);
            driver.drawEffect(canvas, effect, 80f, 150f, 40f, 800L, 1f, false);
            driver.drawUnderlay(canvas, effect, 80f, 150f, 40f);
            assertEquals(255, Color.alpha(frame.getPixel(80, 104)));
            assertEquals(0, Color.alpha(frame.getPixel(330, 104)));
        } finally {
            driver.release();
            frame.recycle();
            midflight.recycle();
        }
    }

    @Test
    public void festivePropsCrossTheDockAndKeepTheirOwnIdleBehavior() {
        FocusEffectDriver driver = FocusEffectRegistry.create(
                RuntimeEnvironment.getApplication(), "builtin", null);
        Bitmap rest = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        Bitmap frame = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        try {
            for (String id : new String[]{"midnight_express", "christmas_pavuk"}) {
                driver.resetMascotState();
                rest.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(new Canvas(rest), id, 80f, 150f, 40f, 0L, 0f, false);
                assertTrue(id, driver.isElevatedAboveDock(id));
                assertTrue(id, glowAlpha(rest, 70, 170) > 0L);

                driver.drawEffect(canvas, id, 80f, 150f, 40f, 0L, 0f, true);
                driver.hopMascotTo(id, 320f, 150f, 40f, 100L);
                frame.eraseColor(Color.TRANSPARENT);
                long midflight = "midnight_express".equals(id) ? 380L : 250L;
                driver.drawEffect(canvas, id, 320f, 150f, 40f, midflight, 0f, true);
                assertTrue(id, glowAlpha(frame, 170, 265) > 0L);
                assertEquals(id, 0L, glowAlpha(frame, 305, 415));
                assertFalse(id, driver.isEffectIdle(id, midflight));

                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, id, 320f, 150f, 40f, 1150L, 0f, true);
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

    @Test
    public void blizzardTravelsBehindTheDockAndIsStableWithReducedMotion() {
        FocusEffectDriver driver = FocusEffectRegistry.create(
                RuntimeEnvironment.getApplication(), "builtin", null);
        Bitmap resting = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        Bitmap moving = Bitmap.createBitmap(440, 240, Bitmap.Config.ARGB_8888);
        String id = "christmas_blizzard";
        try {
            assertFalse(driver.isElevatedAboveDock(id));
            assertTrue(driver.usesFocusTrail(id));
            driver.drawEffect(new Canvas(resting), id, 320f, 150f, 40f, 100L, 0.9f, false);
            driver.drawEffect(new Canvas(moving), id, 320f, 150f, 40f, 810L, 0f, false);
            assertTrue(resting.sameAs(moving));
            moving.eraseColor(Color.TRANSPARENT);
            driver.drawTrail(new Canvas(moving), id, 80f, 150f, 320f, 150f, 40f, 0.30f, 1.0);
            assertTrue(glowAlpha(moving, 145, 250) > 0);
            assertEquals(0, glowAlpha(moving, 340, 439));
        } finally {
            driver.release();
            resting.recycle();
            moving.recycle();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return (T) field.get(owner);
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
        flushDriver(driverField.get(focusOverlay));
    }

    private static void flushDriver(Object driver) throws Exception {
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
            assertTechniquePickerRoutes(activity, root);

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
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-hogwarts-v1.zip", ""),
                    new ThemeCatalogEntry("future", "Наступна тема", "", 1, ThemeCatalogEntry.CURRENT_CORE_VERSION + 1,
                            1_000L, "0".repeat(64),
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-future-v1.zip", "")
            ));
            flushExecutor(activity, "themeStorePanel", "diskExecutor");
            assertEquals(1, countText(storePanel, "Спочатку онови Okti TV"));
            assertEquals(1, countText(storePanel, "Оновити Okti TV"));
            assertEquals(3, countText(storePanel, "Завантажити"));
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
        File packedDir = requirePackedThemesDir();

        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        java.util.Map<String, List<List<String>>> menus = new java.util.HashMap<>();

        for (String themeId : List.of("naruto", "ghibli", "hogwarts", "midnight")) {
            File zip = requireCurrentPack(packedDir, themeId);
            ThemeDescriptor installed = ThemeInstaller.installFromZipFile(app, zip, ThemeInstaller.sha256(zip));
            assertEquals(themeId, installed.id);
            if ("midnight".equals(themeId) && installed.version >= 12) {
                assertChristmasRunnerPoses(installed);
            }

            ThemeManager.loadAndActivate(app, themeId);
            ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
            try {
                MainActivity activity = controller.get();
                View root = activity.findViewById(android.R.id.content);
                flushExecutor(activity, "appManager", "executor");
                flushExecutor(activity, "dockView", "iconExecutor");
                flushExecutor(activity, "backgroundView", "decodeExecutor");
                flushFocusEffect(activity, root, 1280, 720);
                saveViewPng(root, 1280, 720, "okti-theme-" + themeId + "-home-1280x720.png");

                // Also verify aura technique rendering BEHIND borderless dock icon + per-technique scale
                String auraId = switch (themeId) {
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
                saveViewPng(root, 1280, 720, "okti-theme-" + themeId + "-" + auraId + "-1280x720.png");

                assertTechniquePickerRoutes(activity, root);

                java.lang.reflect.Method openSettings = MainActivity.class.getDeclaredMethod("openSettingsPanel");
                openSettings.setAccessible(true);
                openSettings.invoke(activity);
                saveViewPng(root, 1280, 720, "okti-theme-" + themeId + "-settings-1280x720.png");
                menus.put(themeId, settingsMenu(field(activity, "settingsPanel")));
                activity.onBackPressed();
                assertHomeCopy(activity, root, 960, 540);

                // Open Unified Runner for this theme and flush its bitmap loader
                java.lang.reflect.Method openRunner = MainActivity.class.getDeclaredMethod("openRunnerGame");
                openRunner.setAccessible(true);
                openRunner.invoke(activity);
                flushExecutor(activity, "runnerView", "decodeExecutor");
                saveViewPng(root, 1280, 720, "okti-theme-" + themeId + "-runner-1280x720.png");
            } finally {
                controller.pause().stop().destroy();
            }
        }
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);

        List<List<String>> naruto = menus.get("naruto"), christmas = menus.get("midnight");
        assertEquals("Settings groups", christmas.get(0), naruto.get(0));
        for (int i = 1; i < christmas.size(); i++) {
            // Naruto may append its own rows, but the shared ones keep their places.
            assertEquals(christmas.get(0).get(i - 1), christmas.get(i), naruto.get(i).subList(0, christmas.get(i).size()));
        }
    }

    /** No wallpaper or effect moves the title or the dock heading, and the quote stands midway between them. */
    private static void assertHomeCopy(MainActivity activity, View root, int w, int h) throws Exception {
        var applyScene = MainActivity.class.getDeclaredMethod("applyScene", ua.oktirus.tv.okti.model.Scene.class);
        var applyEffect = MainActivity.class.getDeclaredMethod("applyTechnique", ua.oktirus.tv.okti.model.Technique.class);
        applyScene.setAccessible(true);
        applyEffect.setAccessible(true);
        Set<List<Integer>> places = new HashSet<>();
        for (var scene : CatalogData.getScenes()) {
            applyScene.invoke(activity, scene);
            places.add(titleAndHeadingTops(activity, root, w, h, scene.getId()));
        }
        for (var effect : CatalogData.getTechniques()) {
            applyEffect.invoke(activity, effect);
            places.add(titleAndHeadingTops(activity, root, w, h, effect.getId()));
        }
        assertEquals("Title and dock heading tops " + places, 1, places.size());
    }

    private static List<Integer> titleAndHeadingTops(MainActivity activity, View root, int w, int h, String id)
            throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        View author = field(activity, "heroAuthorView");
        ArrayList<View> heading = new ArrayList<>();
        root.findViewsWithText(heading, ua.oktirus.tv.okti.theme.ActiveTheme.current().strings().dockTitle,
                View.FIND_VIEWS_WITH_TEXT);
        android.graphics.Rect title = boundsIn(root, field(activity, "heroTitleView"));
        android.graphics.Rect quote = boundsIn(root, field(activity, "heroQuoteView"));
        if (author.getVisibility() == View.VISIBLE) quote.union(boundsIn(root, author));
        android.graphics.Rect dockTitle = boundsIn(root, (View) heading.get(0).getParent());
        assertEquals(id + ": the quote belongs under the title", title.left, quote.left);
        assertTrue(id + ": the quote overlaps the title " + title + quote, quote.top >= title.bottom);
        assertEquals(id + ": space around the quote", quote.top - title.bottom, dockTitle.top - quote.bottom, 1);
        assertEquals(id + ": space above the apps", boundsIn(root, field(activity, "dockView")).top, dockTitle.bottom);
        return List.of(title.top, dockTitle.top);
    }

    private static android.graphics.Rect boundsIn(View root, View view) {
        android.graphics.Rect bounds = new android.graphics.Rect(0, 0, view.getWidth(), view.getHeight());
        ((android.view.ViewGroup) root).offsetDescendantRectToMyCoords(view, bounds);
        return bounds;
    }

    /** Group names, then the row names of every group. Leaves the main page open. */
    private static List<List<String>> settingsMenu(ua.oktirus.tv.okti.panels.SettingsPanel settings) throws Exception {
        android.widget.LinearLayout main = field(settings, "mainMenu");
        List<List<String>> menu = new ArrayList<>(List.of(rowTitles(main)));
        for (int i = 0; i < main.getChildCount(); i++) {
            main.getChildAt(i).performClick();
            menu.add(rowTitles(field(settings, "activePage")));
            assertTrue(settings.goBackToMainMenu());
        }
        return menu;
    }

    private static List<String> rowTitles(android.view.ViewGroup page) {
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < page.getChildCount(); i++) {
            View title = page.getChildAt(i);
            while (title instanceof android.view.ViewGroup row) title = row.getChildAt(0);
            if (title.getVisibility() == View.VISIBLE) titles.add(((android.widget.TextView) title).getText().toString());
        }
        return titles;
    }

    private static File requirePackedThemesDir() {
        String path = System.getProperty("okti.packedThemesDir", "");
        assumeFalse("External theme verification was not requested", path.isEmpty());
        File dir = new File(path);
        assertTrue("Theme packs directory is missing: " + path, dir.isDirectory());
        return dir;
    }

    private static void assertChristmasRunnerPoses(ThemeDescriptor theme) {
        var config = theme.runnerConfig;
        assertEquals(List.of("snowman", "grinch"), config.heroes.stream().map(hero -> hero.id).toList());
        assertEquals("snowman", config.findHero("locomotive").id);
        for (var hero : config.heroes) {
            assertEquals("grid_4x2", hero.spriteFormat);
            assertTrue(hero.animatedJump);
            var run = new RunnerPhysics(config, hero.id, () -> 0.1);
            assertEquals(5, RunnerPhysics.poseFor(run).frame);
            run.start();
            assertEquals(0, RunnerPhysics.poseFor(run).frame);
            run.crouch();
            assertEquals("slide", RunnerPhysics.poseFor(run).mode);
            run.step(0.22);
            assertEquals(1, RunnerPhysics.poseFor(run).frame);
            assertTrue(run.jump());
            assertEquals(4, RunnerPhysics.poseFor(run).frame);
            run.step(0.22);
            assertEquals(6, RunnerPhysics.poseFor(run).frame);
            run.step(0.20);
            run.step(0.17);
            assertEquals(7, RunnerPhysics.poseFor(run).frame);
            run.step(0.25);
            assertEquals("run", RunnerPhysics.poseFor(run).mode);
        }
    }

    private static File requireCurrentPack(File packedDir, String id) throws Exception {
        Path source = Paths.get(System.getProperty("okti.themeSourcesDir"), id);
        Path manifest = source.resolve("theme.json");
        ThemeDescriptor descriptor;
        try (var input = Files.newInputStream(manifest)) {
            descriptor = ThemeParser.parse(input);
        }
        assertEquals(id, descriptor.id);
        File file = new File(packedDir, "theme-" + id + "-v" + descriptor.version + ".zip");
        assertTrue("Missing packed theme zip: " + file, file.isFile());
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry manifestEntry = zip.getEntry("theme.json");
            assertNotNull(file + " is missing theme.json", manifestEntry);
            try (var input = zip.getInputStream(manifestEntry)) {
                String actual = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                String expectedManifest = new String(Files.readAllBytes(manifest), StandardCharsets.UTF_8);
                assertTrue(file + " has a stale theme.json",
                        expectedManifest.replace("\r\n", "\n").equals(actual.replace("\r\n", "\n")));
            }
            ZipEntry preview = zip.getEntry("preview.webp");
            assertTrue(file + " is missing preview.webp", preview != null && preview.getSize() > 0);

            Path assets = source.resolve("assets");
            boolean selfContained = Files.isDirectory(assets);
            Path trackedAssets = selfContained ? assets : source.resolve("icons");
            Set<String> expected = new HashSet<>(Set.of("theme.json", "preview.webp"));
            if (Files.isDirectory(trackedAssets)) {
                try (var paths = Files.walk(trackedAssets)) {
                    for (Path path : paths.filter(Files::isRegularFile).collect(Collectors.toList())) {
                        String relative = trackedAssets.relativize(path).toString().replace('\\', '/');
                        if ("fonts/NunitoSans.ttf".equals(relative)) continue;
                        String name = selfContained ? relative : "icons/" + relative;
                        expected.add(name);
                        ZipEntry entry = zip.getEntry(name);
                        assertNotNull(file + " is missing " + name, entry);
                        try (var input = zip.getInputStream(entry)) {
                            assertTrue(file + " has stale " + name,
                                    Arrays.equals(Files.readAllBytes(path), input.readAllBytes()));
                        }
                    }
                }
            }
            if (selfContained) {
                assertEquals(file + " has a stale entry list", expected,
                        zip.stream().filter(e -> !e.isDirectory()).map(ZipEntry::getName).collect(Collectors.toSet()));
            }
        }
        return file;
    }

    private static long countText(View root, String text) {
        ArrayList<View> matching = new ArrayList<>();
        root.findViewsWithText(matching, text, View.FIND_VIEWS_WITH_TEXT);
        return matching.stream().filter(v -> v instanceof android.widget.TextView tv && text.contentEquals(tv.getText())).count();
    }

    private static void assertTechniquePickerRoutes(MainActivity activity, View root) throws Exception {
        var prefs = (ua.oktirus.tv.okti.prefs.PreferencesManager) field(activity, "prefs");
        String initial = CatalogData.getTechniques().get(0).getId();
        String next = CatalogData.getTechniques().get(1).getId();
        prefs.setTechnique(initial);
        View opener = field(activity, "effectShortcutButton");
        View home = field(activity, "homeShell");
        View panelContainer = field(activity, "panelContainer");
        ua.oktirus.tv.okti.views.DockView dock = field(activity, "dockView");
        Field inventoryLoaded = MainActivity.class.getDeclaredField("initialInventoryLoaded");
        inventoryLoaded.setAccessible(true);
        inventoryLoaded.setBoolean(activity, false);
        assertTrue(opener.requestFocus());
        assertTrue(opener.performClick());
        var onAppsReady = MainActivity.class.getDeclaredMethod("onAppsInventoryReady");
        onAppsReady.setAccessible(true);
        onAppsReady.invoke(activity);
        activity.onBackPressed();
        flushFocusEffect(activity, root, 1280, 720);
        assertEquals(View.GONE, panelContainer.getVisibility());
        assertSame(opener, home.findFocus());
        assertEquals(initial, prefs.getTechnique());
        View first = dock.getFirstPreferredFocusTarget();

        assertTrue(opener.performClick());
        ua.oktirus.tv.okti.panels.EffectsPanel effects = field(activity, "effectsPanel");
        View selection = effects.findFocus();
        assertNotNull(selection);
        View nextCard = effects.findViewById(selection.getNextFocusRightId());
        assertNotSame(selection, nextCard);
        assertNotNull(nextCard);
        assertTrue(nextCard.requestFocus(View.FOCUS_RIGHT));
        assertTrue(nextCard.performClick());
        flushFocusEffect(activity, root, 1280, 720);
        assertEquals(next, prefs.getTechnique());
        assertEquals(View.GONE, panelContainer.getVisibility());
        assertSame(first, dock.findFocus());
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
            assertTrue(hogwarts.isElevatedAboveDock("owl_post"));
            assertFalse(hogwarts.isElevatedAboveDock("patronus"));
            assertEquals(1.06f, hogwarts.getTechniqueScale("golden_snitch"), 0.001f);
            assertEquals(1.38f, hogwarts.getTechniqueScale("time_turner"), 0.001f);
            assertEquals(1.36f, hogwarts.getTechniqueScale("patronus"), 0.001f);
            assertEquals(1.34f, hogwarts.getTechniqueScale("avada_kedavra"), 0.001f);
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
    public void appCaptionsFitTheirDockCards() {
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        android.graphics.Paint caption = new android.graphics.Paint();
        caption.setTypeface(ua.oktirus.tv.okti.theme.ActiveTheme.current().getUi());
        caption.setTextSize(10f);
        List<String> texts = new ArrayList<>(List.of(CatalogData.matchDescription("some.app", "Some app")));
        for (CatalogData.AppDefinition app : CatalogData.KNOWN_APPS) texts.add(app.description);
        // Seven cards on a 960 dp wide TV leave 97 dp for a caption.
        for (String text : texts) assertTrue(text + ": " + caption.measureText(text), caption.measureText(text) <= 97f);
    }

    @Test
    public void hogwartsSpellsRenderDistinctMotionAndSafeStaticPreviews() throws Exception {
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        FocusEffectDriver driver = FocusEffectRegistry.create(RuntimeEnvironment.getApplication(), "hogwarts", null);
        Bitmap frame = Bitmap.createBitmap(300, 220, Bitmap.Config.ARGB_8888);
        Bitmap idle = Bitmap.createBitmap(300, 220, Bitmap.Config.ARGB_8888);
        Bitmap empty = Bitmap.createBitmap(300, 220, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        android.graphics.RectF preview = new android.graphics.RectF(24f, 24f, 276f, 196f);
        try {
            for (String spell : List.of("patronus", "avada_kedavra", "lumos", "time_turner", "owl_post")) {
                int saves = canvas.getSaveCount();
                long time = 17_000_001_250L;
                // The first frame must not wait for its pictures. They come from the app's own assets.
                driver.drawStaticPreview(canvas, spell, preview);
                driver.drawEffect(canvas, spell, 150f, 125f, 55f, time, 0.81f, true);
                driver.drawTrail(canvas, spell, 32f, 140f, 270f, 140f, 0.27f, 1.25);
                flushDriver(driver);
                HogwartsSpellRenderer renderer = field(driver, "renderer");
                if (!"owl_post".equals(spell)) {
                    for (String plate : HogwartsSpellRenderer.platesFor(spell)) {
                        assertNotNull(plate, renderer.getBitmap(plate));
                    }
                }
                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, spell, 150f, 125f, 0f, time, 0.9f, true);
                driver.drawEffect(canvas, spell, 150f, 125f, -5f, time, 0f, false);
                driver.drawTrail(canvas, spell, 32f, 140f, 270f, 140f, 0f, 1.25);
                assertTrue(spell, frame.sameAs(empty));

                idle.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(new Canvas(idle), spell, 150f, 125f, 55f, time, 0f, true);
                assertFalse(spell, idle.sameAs(empty));
                driver.drawEffect(canvas, spell, 150f, 125f, 55f, time, 0.81f, true);
                boolean owl = "owl_post".equals(spell);
                // This standalone renderer has no theme atlas. Owl Post uses its quiet legacy cue.
                assertEquals(spell, owl, frame.sameAs(idle));

                frame.eraseColor(Color.TRANSPARENT);
                driver.drawTrail(canvas, spell, 32f, 140f, 270f, 140f, 0.27f, 1.25);
                assertEquals("Separate trail " + spell, !owl, driver.usesFocusTrail(spell));
                assertEquals("Trail pixels " + spell, owl, frame.sameAs(empty));
                if ("avada_kedavra".equals(spell)) {
                    Bitmap aliasFrame = Bitmap.createBitmap(300, 220, Bitmap.Config.ARGB_8888);
                    try {
                        driver.drawTrail(new Canvas(aliasFrame), "phoenix_flame", 32f, 140f, 270f, 140f, 0.27f, 1.25);
                        assertTrue("Saved Phoenix Flame selection uses the new effect", frame.sameAs(aliasFrame));
                    } finally {
                        aliasFrame.recycle();
                    }
                }

                frame.eraseColor(Color.TRANSPARENT);
                driver.drawStaticPreview(canvas, spell, preview);
                assertFalse(spell, frame.sameAs(empty));
                for (int x = (int) preview.left; x < preview.right; x++) {
                    assertEquals(spell, 0, Color.alpha(frame.getPixel(x, (int) preview.top)));
                    assertEquals(spell, 0, Color.alpha(frame.getPixel(x, (int) preview.bottom - 1)));
                }
                assertEquals(spell, saves, canvas.getSaveCount());

                driver.clearCache();
                driver.preloadEffect(spell);
                flushDriver(driver);
                frame.eraseColor(Color.TRANSPARENT);
                driver.drawEffect(canvas, spell, 150f, 125f, 55f, time, 0f, true);
                assertTrue("Rebuilt cache matches " + spell, frame.sameAs(idle));
            }
        } finally {
            driver.release();
            frame.recycle();
            idle.recycle();
            empty.recycle();
        }
    }

    @Test
    @Config(qualifiers = "w1366dp-h768dp-land-mdpi")
    public void rendersMatched1366ForCompareFrames() throws Exception {
        File packedDir = requirePackedThemesDir();

        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();

        for (String themeId : List.of("naruto", "ghibli", "hogwarts")) {
            File zip = requireCurrentPack(packedDir, themeId);
            ThemeInstaller.installFromZipFile(app, zip, ThemeInstaller.sha256(zip));
            ThemeManager.loadAndActivate(app, themeId);
            ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
            try {
                MainActivity activity = controller.get();
                View root = activity.findViewById(android.R.id.content);
                flushExecutor(activity, "appManager", "executor");
                flushExecutor(activity, "dockView", "iconExecutor");
                flushExecutor(activity, "backgroundView", "decodeExecutor");
                flushFocusEffect(activity, root, 1366, 768);
                saveViewPng(root, 1366, 768, "okti-" + themeId + "-home-1366.png");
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
            assertHomeCopy(activity, root, 640, 360);
        } finally {
            controller.pause().stop().destroy();
        }
    }
}
