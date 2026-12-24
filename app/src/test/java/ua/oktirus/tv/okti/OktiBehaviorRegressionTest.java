package ua.oktirus.tv.okti;

import android.content.Context;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowChoreographer;

import ua.oktirus.tv.okti.audio.AudioController;
import ua.oktirus.tv.okti.game.RunnerConfig;
import ua.oktirus.tv.okti.game.RunnerPhysics;
import ua.oktirus.tv.okti.game.ThemeRunnerView;
import ua.oktirus.tv.okti.model.AppItem;
import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.panels.AmbientOverlay;
import ua.oktirus.tv.okti.panels.AppContextMenuPanel;
import ua.oktirus.tv.okti.panels.LibraryPanel;
import ua.oktirus.tv.okti.panels.OrderPanel;
import ua.oktirus.tv.okti.panels.PickerGrid;
import ua.oktirus.tv.okti.panels.SettingsPanel;
import ua.oktirus.tv.okti.panels.SideSheetContainer;
import ua.oktirus.tv.okti.panels.ThemeStorePanel;
import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.store.ThemeStoreClient;
import ua.oktirus.tv.okti.theme.ThemeManager;
import ua.oktirus.tv.okti.theme.ThemeParser;
import ua.oktirus.tv.okti.updates.UpdateController;
import ua.oktirus.tv.okti.views.DockView;
import ua.oktirus.tv.okti.views.LauncherResourceMonitor;
import ua.oktirus.tv.okti.views.OktiSeekBar;
import ua.oktirus.tv.okti.views.OktiSwitch;
import ua.oktirus.tv.okti.views.OutlinedGlyphButton;

import android.os.Handler;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.*;

/**
 * Targeted regression guards for every TV focus, spatial nav, panel trap, Store, Order, and Runner bug.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w1280dp-h720dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class OktiBehaviorRegressionTest {

    @Test
    public void dockScrollsThroughEveryFavoriteAndStopsAtItsEdges() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            DockView dock = getField(activity, "dockView");
            ArrayList<AppItem> favorites = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                favorites.add(new AppItem("test.app" + i, "App " + i, "", "", null));
            }
            dock.setApps(favorites);
            dock.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.AT_MOST));
            dock.layout(0, 0, 800, dock.getMeasuredHeight());
            View last = dock.getCardForPackage("test.app9");
            android.widget.HorizontalScrollView scroll = (android.widget.HorizontalScrollView) last.getParent().getParent();
            dock.setMotionEnabled(false);
            assertFalse(scroll.isSmoothScrollingEnabled());
            assertTrue(scroll.canScrollHorizontally(1));
            assertTrue(dock.getFirstPreferredFocusTarget().requestFocus());
            for (int i = 1; i < 10; i++) {
                assertTrue(dock.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
                assertSame(dock.getCardForPackage("test.app" + i), dock.findFocus());
            }
            assertTrue(scroll.getScrollX() > 0);
            View emblem = ((ViewGroup) last).getChildAt(0);
            assertEquals(1.05f, emblem.getScaleX(), 0.001f);
            assertTrue(emblem.getTranslationY() < 0f);
            // Neither edge leaves the row: the library is reached with UP only.
            assertTrue(dock.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
            assertSame(last, dock.findFocus());
            assertEquals("DOWN stays on the card", last.getId(), last.getNextFocusDownId());
            dock.setApps(java.util.Collections.emptyList());
            assertNull(dock.getFirstPreferredFocusTarget());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void libraryPinUnpinAndMenuReturnToSameLibraryOutsideNaruto() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            ua.oktirus.tv.okti.apps.AppManager manager = getField(activity, "appManager");
            flushExec(manager, "executor");
            AppItem item = manager.getAllApps().get(0);
            Method openLibrary = MainActivity.class.getDeclaredMethod("openLibraryPanel");
            openLibrary.setAccessible(true);
            Method openMenu = MainActivity.class.getDeclaredMethod("openAppContextMenu", AppItem.class);
            openMenu.setAccessible(true);
            openLibrary.invoke(activity);
            LibraryPanel library = getField(activity, "libraryPanel");
            ViewGroup container = getField(activity, "panelContainer");
            boolean initiallyPinned = item.isPinned();
            for (int i = 0; i < 2; i++) {
                openMenu.invoke(activity, item);
                AppContextMenuPanel menu = getField(activity, "contextMenuPanel");
                AppContextMenuPanel.OnContextActionListener listener = getField(menu, "listener");
                listener.onTogglePin(item);
                assertSame("Pin/unpin must return to the existing library", library, container.getChildAt(0));
                assertNotNull(library.findFocus());
                assertEquals(item.getPackageName(), library.findFocus().getTag());
                assertEquals(i == 0 ? !initiallyPinned : initiallyPinned, item.isPinned());
            }
            openMenu.invoke(activity, item);
            activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU));
            assertSame("Menu must return to library instead of opening Settings", library, container.getChildAt(0));
            openMenu.invoke(activity, item);
            activity.onBackPressed();
            assertSame("Back must also return to library", library, container.getChildAt(0));
            activity.onBackPressed();
            openMenu.invoke(activity, item);
            activity.onBackPressed();
            assertEquals("A menu opened from Home must not reopen library", View.GONE, container.getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static <T> T getField(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        T val = (T) f.get(owner);
        return val;
    }

    private static void flushExec(Object owner, String fieldName) throws Exception {
        ExecutorService exec = getField(owner, fieldName);
        if (exec != null && !exec.isShutdown()) {
            exec.submit(() -> {}).get(5, TimeUnit.SECONDS);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40));
    }

    @Test
    public void topButtonsAndSettingsControlsPreserveNativeFocusState() {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);

        OutlinedGlyphButton btn = new OutlinedGlyphButton(app);
        OktiSwitch sw = new OktiSwitch(app);
        OktiSeekBar bar = new OktiSeekBar(app);

        // Even if external callers attach a listener, native focus must still work without overwriting internal state
        AtomicBoolean customCalled = new AtomicBoolean(false);
        btn.setOnFocusChangeListener((v, hasFocus) -> customCalled.set(true));
        sw.setOnFocusChangeListener((v, hasFocus) -> customCalled.set(true));
        bar.setOnFocusChangeListener((v, hasFocus) -> customCalled.set(true));

        assertTrue(btn.isFocusable());
        assertTrue(sw.isFocusable());
        assertTrue(bar.isFocusable());
        assertNotNull(btn.getOnFocusChangeListener());
        assertNotNull(sw.getOnFocusChangeListener());
        assertNotNull(bar.getOnFocusChangeListener());
    }

    @Test
    public void dockWiresUpNavigationForAllCardsAndPanelsTrapHomeFocusAndMenuTogglesSettings() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            flushExec(getField(activity, "appManager"), "executor");
            flushExec(getField(activity, "dockView"), "iconExecutor");

            DockView dock = getField(activity, "dockView");
            LinearLayout container = getField(dock, "container");
            assertTrue("Dock must have multiple cards", container.getChildCount() >= 2);
            for (int i = 0; i < container.getChildCount(); i++) {
                View card = container.getChildAt(i);
                assertNotEquals("Card " + i + " must have deterministic nextFocusUpId",
                        View.NO_ID, card.getNextFocusUpId());
                assertNotEquals("Card " + i + " must have deterministic nextFocusLeftId",
                        View.NO_ID, card.getNextFocusLeftId());
                assertNotEquals("Card " + i + " must have deterministic nextFocusRightId",
                        View.NO_ID, card.getNextFocusRightId());
            }

            LinearLayout homeShell = getField(activity, "homeShell");
            View panelContainer = getField(activity, "panelContainer");
            assertEquals(View.GONE, panelContainer.getVisibility());
            assertNotEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS, homeShell.getDescendantFocusability());

            // KEYCODE_MENU opens Settings and blocks homeShell focus behind the side sheet
            assertTrue(activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU)));
            assertEquals(View.VISIBLE, panelContainer.getVisibility());
            assertEquals("Home shell must block focus while side sheet is open",
                    ViewGroup.FOCUS_BLOCK_DESCENDANTS, homeShell.getDescendantFocusability());

            // Second KEYCODE_MENU closes Settings and restores homeShell focusability
            assertTrue(activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU)));
            assertEquals(View.GONE, panelContainer.getVisibility());
            assertEquals(ViewGroup.FOCUS_AFTER_DESCENDANTS, homeShell.getDescendantFocusability());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void themeStoreFocusesRealControlWhenBuiltinIsActive() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            Method openStore = MainActivity.class.getDeclaredMethod("openThemeStorePanel");
            openStore.setAccessible(true);
            openStore.invoke(activity);
            ThemeStorePanel store = getField(activity, "themeStorePanel");
            flushExec(store, "diskExecutor");
            root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1280, 720);
            store.focusInitial();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40));

            View focused = store.findFocus();
            assertNotNull("Theme Store must always place focus on a real control even on Builtin theme", focused);
            assertTrue(focused.isFocusable());
            assertTrue(focused.isEnabled());

            // Also verify vertical navigation targets primary chip (index 0) and never jumps to Delete
            store.setCatalogForTesting(java.util.List.of(
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("demo1", "Demo 1", "Sub", 1, 1, 1024,
                            "0000000000000000000000000000000000000000000000000000000000000000",
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/d1.zip", ""),
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("demo2", "Demo 2", "Sub", 1, 1, 1024,
                            "0000000000000000000000000000000000000000000000000000000000000000",
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/d2.zip", "")
            ));
            LinearLayout listHost = getField(store, "listHost");
            assertTrue(listHost.getChildCount() >= 3);
            java.util.ArrayList<View> row1Btns = new java.util.ArrayList<>();
            java.util.ArrayList<View> row2Btns = new java.util.ArrayList<>();
            listHost.getChildAt(1).addFocusables(row1Btns, View.FOCUS_FORWARD);
            listHost.getChildAt(2).addFocusables(row2Btns, View.FOCUS_FORWARD);
            assertEquals("DPAD_DOWN must target next row's primary action chip",
                    row2Btns.get(0).getId(), row1Btns.get(0).getNextFocusDownId());

            activity.onBackPressed();
            Method openSettings = MainActivity.class.getDeclaredMethod("openSettingsPanel");
            openSettings.setAccessible(true);
            openSettings.invoke(activity);
            SettingsPanel settings = getField(activity, "settingsPanel");
            LinearLayout menu = getField(settings, "mainMenu");
            menu.getChildAt(0).performClick();
            View storeOpener = getField(settings, "themeStoreRow");
            assertTrue(storeOpener.performClick());
            activity.onBackPressed();
            ViewGroup panel = getField(activity, "panelContainer");
            assertSame(settings, panel.getChildAt(0));
            assertSame(storeOpener, settings.findFocus());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void orderPanelDisablesFocusOnUnavailableArrows() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            flushExec(getField(activity, "appManager"), "executor");
            Method openOrder = MainActivity.class.getDeclaredMethod("openOrderPanel");
            openOrder.setAccessible(true);
            openOrder.invoke(activity);
            OrderPanel orderPanel = getField(activity, "orderPanel");
            LinearLayout listHost = getField(orderPanel, "listHost");
            assertTrue(listHost.getChildCount() >= 2);

            LinearLayout firstRow = (LinearLayout) listHost.getChildAt(0);
            View firstUpBtn = firstRow.getChildAt(1);
            assertFalse("First row UP arrow must be disabled", firstUpBtn.isEnabled());
            assertFalse("First row UP arrow must NOT be focusable", firstUpBtn.isFocusable());

            LinearLayout lastRow = (LinearLayout) listHost.getChildAt(listHost.getChildCount() - 1);
            View lastDownBtn = lastRow.getChildAt(2);
            assertFalse("Last row DOWN arrow must be disabled", lastDownBtn.isEnabled());
            assertFalse("Last row DOWN arrow must NOT be focusable", lastDownBtn.isFocusable());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void runnerBlocksHeroSwitchWhileRunningAndIgnoresKeyRepeat() {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        PreferencesManager prefs = new PreferencesManager(app);
        RunnerConfig cfg = RunnerConfig.defaultBuiltin();
        ThemeRunnerView runnerView = new ThemeRunnerView(app, prefs, cfg);
        try {
            String initialHero = runnerView.getPhysics().hero;
            runnerView.startGame();
            assertEquals("running", runnerView.getPhysics().status);

            // Pressing LEFT/RIGHT while running must NOT switch hero mid-run
            runnerView.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
            assertEquals(initialHero, runnerView.getPhysics().hero);

            // Key repeat DOWN must be absorbed without triggering repeat crouch sounds
            KeyEvent repeatDown = new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 2);
            assertTrue(runnerView.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, repeatDown));
        } finally {
            runnerView.release();
        }
    }

    @Test
    public void contextMenuClosesOnBackdropAndTrapsEdges() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        AppContextMenuPanel menu = new AppContextMenuPanel(app);
        AtomicBoolean closed = new AtomicBoolean(false);
        menu.setListener(new AppContextMenuPanel.OnContextActionListener() {
            @Override public void onOpenApp(AppItem appItem) {}
            @Override public void onTogglePin(AppItem appItem) {}
            @Override public void onOpenOrder() {}
            @Override public void onCloseRequested() { closed.set(true); }
        });
        menu.bind(new AppItem("demo", "Demo", "Desc", "com.demo", null));

        menu.performClick();
        assertTrue("Clicking scrim backdrop must close context menu", closed.get());
        assertFalse("Context menu backdrop scrim must NEVER steal TV D-pad focus", menu.isFocusable());

        SideSheetContainer sheet = new SideSheetContainer(app, true, "Test", "Sheet");
        assertFalse("SideSheetContainer scrim must NEVER steal TV D-pad focus", sheet.isFocusable());
        assertFalse("SideSheetContainer inner sheet must NEVER steal TV D-pad focus", sheet.getChildAt(0).isFocusable());

        LinearLayout actionsBox = getField(menu, "actionsBox");
        assertEquals(4, actionsBox.getChildCount());
        View first = actionsBox.getChildAt(0);
        View last = actionsBox.getChildAt(3);
        assertEquals(first.getId(), first.getNextFocusUpId());
        assertEquals(first.getId(), first.getNextFocusLeftId());
        assertEquals(first.getId(), first.getNextFocusRightId());
        assertEquals(last.getId(), last.getNextFocusDownId());
    }

    @Test
    public void settingsPanelWiresCloseButtonNavigationAndMonitorSurvivesLateActivation() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        PreferencesManager prefs = new PreferencesManager(app);
        AudioController audio = new AudioController(app, prefs);
        try {
            SettingsPanel settings = new SettingsPanel(app, prefs, audio);
            SideSheetContainer sheet = getField(settings, "sheetContainer");
            LinearLayout mainMenu = getField(settings, "mainMenu");
            assertTrue(mainMenu.getChildCount() > 0);
            View firstRow = mainMenu.getChildAt(0);
            assertEquals(sheet.getCloseButton().getId(), firstRow.getNextFocusUpId());
            assertEquals(firstRow.getId(), sheet.getCloseButton().getNextFocusDownId());
        } finally {
            audio.release();
        }

        LauncherResourceMonitor monitor = new LauncherResourceMonitor(new TextView(app), new Handler(Looper.getMainLooper()));
        monitor.close();
        monitor.setActive(true); // Must not throw RejectedExecutionException after close()
        Method formatMemory = LauncherResourceMonitor.class.getDeclaredMethod("formatMemory", long.class, long.class);
        formatMemory.setAccessible(true);
        assertEquals("1.5/3.0 ГіБ", formatMemory.invoke(null, 3L << 30, 1536L << 20));
        assertEquals("256/768 МіБ", formatMemory.invoke(null, 768L << 20, 512L << 20));

        Method fmt = UpdateController.class.getDeclaredMethod("formatMiB", long.class);
        fmt.setAccessible(true);
        assertEquals("0.6 МіБ", fmt.invoke(null, 640_254L));
    }

    @Test
    public void themeParserRejectsUnknownDefaultSceneIdFailFast() {
        String badJson = "{"
                + "\"schemaVersion\":1,"
                + "\"meta\":{\"id\":\"badtheme\",\"name\":\"Bad\"},"
                + "\"scenes\":[{\"id\":\"s1\",\"title\":\"S1\",\"image\":\"scenes/s1.webp\",\"thumb\":\"scenes/t1.webp\"}],"
                + "\"techniques\":[{\"id\":\"t1\",\"name\":\"T1\",\"description\":\"D\",\"accentHex\":\"#ffffff\"}],"
                + "\"defaults\":{\"sceneId\":\"missing_scene\",\"techniqueId\":\"t1\"}"
                + "}";
        try {
            ThemeParser.parse(new ByteArrayInputStream(badJson.getBytes(StandardCharsets.UTF_8)));
            fail("Expected IOException for unknown default sceneId");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("missing_scene"));
        } catch (Exception e) {
            fail("Unexpected exception type: " + e);
        }
    }

    @Test
    public void unknownDefaultMelodyFallsBackToTheFirstOne() throws Exception {
        String manifest = """
                {"schemaVersion":1,"meta":{"id":"melody_test","name":"Melody test"},
                 "scenes":[{"id":"s","title":"Scene","image":"scenes/s.webp","thumb":"scenes/t.webp"}],
                 "techniques":[{"id":"t","name":"Effect","accentHex":"#ffffff"}],
                 "musicTracks":[{"id":"a","title":"A","asset":"audio/a.ogg"}],
                 "defaults":{"musicId":"konoha"}}
                """;
        assertEquals("a", ThemeParser.parse(
                new ByteArrayInputStream(manifest.getBytes(StandardCharsets.UTF_8))).defaultMusicId);
    }

    @Test
    public void ambientModeBackKeyHidesOverlayAndVolumeKeysDoNotDismissAmbient() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            Method enterAmbient = MainActivity.class.getDeclaredMethod("enterAmbientMode");
            enterAmbient.setAccessible(true);
            enterAmbient.invoke(activity);

            AmbientOverlay ambient = getField(activity, "ambientOverlay");
            View homeShell = getField(activity, "homeShell");
            assertEquals(View.VISIBLE, ambient.getVisibility());
            assertEquals(View.INVISIBLE, homeShell.getVisibility());

            // Volume keys must NOT dismiss Ambient mode
            assertFalse(ambient.onKeyDown(KeyEvent.KEYCODE_VOLUME_UP,
                    new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)));
            assertEquals(View.VISIBLE, ambient.getVisibility());

            // Pressing BACK must hide AmbientOverlay AND restore homeShell (never duplicate clocks!)
            activity.onBackPressed();
            assertEquals("BACK must hide AmbientOverlay", View.GONE, ambient.getVisibility());
            assertEquals(View.VISIBLE, homeShell.getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void settingsSubpagesWireNestedControlsAndOrderUnpinPreservesFocus() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        PreferencesManager prefs = new PreferencesManager(app);
        AudioController audio = new AudioController(app, prefs);
        try {
            SettingsPanel settings = new SettingsPanel(app, prefs, audio);
            SideSheetContainer sheet = getField(settings, "sheetContainer");
            LinearLayout mainMenu = getField(settings, "mainMenu");
            // Open a subpage containing OktiSwitch / OktiSeekBar nested inside non-focusable rows
            boolean checkedSubpage = false;
            for (int i = 0; i < mainMenu.getChildCount(); i++) {
                View row = mainMenu.getChildAt(i);
                if (row.isFocusable() && row.isClickable()) {
                    row.performClick();
                    LinearLayout activePage = getField(settings, "activePage");
                    if (activePage != mainMenu) {
                        assertNotEquals("Close button must wire DOWN to first nested focusable on subpage",
                                sheet.getCloseButton().getId(), sheet.getCloseButton().getNextFocusDownId());
                        checkedSubpage = true;
                        break;
                    }
                }
            }
            assertTrue("Expected at least one settings subpage to open", checkedSubpage);
        } finally {
            audio.release();
        }

        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            flushExec(getField(activity, "appManager"), "executor");
            Method openOrder = MainActivity.class.getDeclaredMethod("openOrderPanel");
            openOrder.setAccessible(true);
            openOrder.invoke(activity);
            OrderPanel orderPanel = getField(activity, "orderPanel");
            root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1280, 720);
            LinearLayout listHost = getField(orderPanel, "listHost");
            int beforeCount = listHost.getChildCount();
            assertTrue(beforeCount >= 2);
            LinearLayout firstRow = (LinearLayout) listHost.getChildAt(0);
            View delBtn = firstRow.getChildAt(3);
            delBtn.performClick();
            assertEquals(beforeCount - 1, listHost.getChildCount());
            assertNotNull("OrderPanel must keep focus on neighbor after unpinning an item", orderPanel.findFocus());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void runnerPersistsBestScoreOnEarlyExitAndEmptyPickerGridTrapsCloseButton() {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        PreferencesManager prefs = new PreferencesManager(app);
        RunnerConfig cfg = RunnerConfig.defaultBuiltin();
        ThemeRunnerView runnerView = new ThemeRunnerView(app, prefs, cfg);
        try {
            runnerView.startGame();
            runnerView.getPhysics().distance = 2500.0;
            String heroBefore = runnerView.getPhysics().hero;
            // Touch/direct selectHero must also be blocked while running
            if (cfg.heroes.size() > 1) {
                String other = cfg.heroes.get(0).id.equals(heroBefore) ? cfg.heroes.get(1).id : cfg.heroes.get(0).id;
                runnerView.selectHero(other);
                assertEquals("selectHero must not switch hero mid-run", heroBefore, runnerView.getPhysics().hero);
            }
            int expectedScore = runnerView.getPhysics().getScore();
            assertTrue(expectedScore > 0);
            runnerView.onPauseLifecycle();
            assertTrue("Best score must persist when pausing/exiting mid-run",
                    prefs.getRunnerBest(heroBefore) >= expectedScore);
        } finally {
            runnerView.release();
        }

        View closeBtn = new View(app);
        closeBtn.setId(View.generateViewId());
        closeBtn.setNextFocusDownId(999999);
        PickerGrid.wireGridFocus(new View[0][0], closeBtn);
        assertEquals("Empty PickerGrid must reset closeButton DOWN onto itself",
                closeBtn.getId(), closeBtn.getNextFocusDownId());
    }

    private static View focused(MainActivity activity) {
        return activity.findViewById(android.R.id.content).findFocus();
    }

    /** Presses a D-pad key the way the window does: explicit next-focus ids first. */
    private static View press(MainActivity activity, int direction) {
        View focused = focused(activity);
        View next = focused.focusSearch(direction);
        if (next != null) next.requestFocus(direction);
        return focused(activity);
    }

    @Test
    public void upFromAnyCardWalksTheMenuFromTheLibraryAndDownReturnsToThatCard() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            flushExec(getField(activity, "appManager"), "executor");
            DockView dock = getField(activity, "dockView");
            ArrayList<AppItem> favorites = new ArrayList<>();
            for (int i = 0; i < 9; i++) favorites.add(new AppItem("test.app" + i, "App " + i, "", "", null));
            dock.setApps(favorites);
            Method wire = MainActivity.class.getDeclaredMethod("wireSpatialNavigation");
            wire.setAccessible(true);
            wire.invoke(activity);
            root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1280, 720);

            View library = getField(activity, "libraryButton");
            View effects = getField(activity, "effectShortcutButton");
            View scenes = getField(activity, "sceneChoiceBtn");
            View settings = getField(activity, "settingsButton");
            for (int i : new int[]{0, 4, 8}) {
                View card = dock.getCardForPackage("test.app" + i);
                assertTrue(card.requestFocus());
                assertSame("DOWN must not leave the row", card, press(activity, View.FOCUS_DOWN));
                for (View expected : new View[]{library, effects, scenes, settings}) {
                    assertSame(expected, press(activity, View.FOCUS_UP));
                }
                for (View expected : new View[]{scenes, effects, library, card}) {
                    assertSame(expected, press(activity, View.FOCUS_DOWN));
                }
            }

            // Wallpapers above the effect, the library under it, all at the right edge.
            assertTrue(scenes.getBottom() <= effects.getTop() && effects.getBottom() <= library.getTop());
            android.graphics.Rect menu = new android.graphics.Rect();
            for (View item : new View[]{scenes, effects, library}) {
                menu.set(0, 0, item.getWidth(), item.getHeight());
                ((ViewGroup) root).offsetDescendantRectToMyCoords(item, menu);
                assertTrue(menu.left > 640);
                assertEquals(1280 - 40, menu.right);
            }

            // Closing a panel returns to the item that opened it.
            for (View item : new View[]{scenes, effects, library}) {
                assertTrue(item.requestFocus());
                item.performClick();
                assertEquals(View.VISIBLE, ((View) getField(activity, "panelContainer")).getVisibility());
                activity.onBackPressed();
                // A pending layout pass holds posted work back until its frame.
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
                assertSame(item, focused(activity));
            }
            activity.onBackPressed();
            assertSame("Back on Home keeps the focus", library, focused(activity));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void homeWithoutFavoritesStartsOnTheLibrary() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        new PreferencesManager(app).setPins(new ArrayList<>());
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            flushExec(getField(activity, "appManager"), "executor");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(((DockView) getField(activity, "dockView")).getFirstPreferredFocusTarget());
            assertSame(getField(activity, "libraryButton"), focused(activity));
            assertNull("The effect belongs to cards only", getField(getField(activity, "focusOverlay"), "targetView"));

            DockView dock = getField(activity, "dockView");
            int width = View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY);
            dock.measure(width, View.MeasureSpec.UNSPECIFIED);
            int emptyHeight = dock.getMeasuredHeight();
            dock.setApps(java.util.List.of(new AppItem("test.app", "App", "", "", null)));
            dock.measure(width, View.MeasureSpec.UNSPECIFIED);
            assertEquals("Home must not jump when the apps arrive", dock.getMeasuredHeight(), emptyHeight);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void wallpaperRotationWaitsWhileAPanelIsOpen() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            PreferencesManager prefs = getField(activity, "prefs");
            prefs.setRotationSeconds(60);
            Method rotate = MainActivity.class.getDeclaredMethod("rotateToNextScene");
            rotate.setAccessible(true);
            String scene = prefs.getScene();
            ((View) getField(activity, "libraryButton")).performClick();
            rotate.invoke(activity);
            assertEquals(scene, prefs.getScene());
            activity.onBackPressed();
            rotate.invoke(activity);
            assertNotEquals(scene, prefs.getScene());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void wallpaperRotationInIdleModeBringsTheNewQuote() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            PreferencesManager prefs = getField(activity, "prefs");
            prefs.setRotationSeconds(60);
            String first = prefs.getScene();
            for (String step : new String[]{"enterAmbientMode", "rotateToNextScene"}) {
                Method method = MainActivity.class.getDeclaredMethod(step);
                method.setAccessible(true);
                method.invoke(activity);
                TextView quote = getField(getField(activity, "ambientOverlay"), "quoteView");
                assertEquals(step, "«" + CatalogData.getQuotes().get(prefs.getScene()).getText() + "»",
                        quote.getText().toString());
            }
            assertNotEquals(first, prefs.getScene());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void closingTheGameOrSettingsReturnsToTheButtonThatOpenedThem() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            flushExec(getField(activity, "appManager"), "executor");
            View panels = getField(activity, "panelContainer");
            for (String name : new String[]{"gameButton", "settingsButton"}) {
                View button = getField(activity, name);
                assertTrue(button.requestFocus());
                button.performClick();
                assertEquals(name, View.VISIBLE, panels.getVisibility());
                activity.onBackPressed();
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40));
                assertEquals(name, View.GONE, panels.getVisibility());
                assertSame(name, button, ((View) getField(activity, "homeShell")).findFocus());
            }
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void libraryFiltersAndCardMenuWorkOutsideNaruto() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            ua.oktirus.tv.okti.apps.AppManager manager = getField(activity, "appManager");
            flushExec(manager, "executor");
            ((View) getField(activity, "libraryButton")).performClick();
            LibraryPanel library = getField(activity, "libraryPanel");
            assertEquals("Library starts on the first app",
                    manager.getAllApps().get(0).getPackageName(), library.findFocus().getTag());
            AppItem youtube = manager.getAllApps().stream().filter(a -> a.getName().equals("YouTube")).findFirst().get();
            ((android.widget.EditText) getField(library, "searchInput")).setText("youtu");
            assertNotNull(library.findViewWithTag(youtube.getPackageName()));
            for (AppItem other : manager.getAllApps()) {
                assertEquals(other.getName(), other.getName().toLowerCase(java.util.Locale.ROOT).contains("youtu"),
                        library.findViewWithTag(other.getPackageName()) != null);
            }
            ((android.widget.EditText) getField(library, "searchInput")).setText("");
            ((View) getField(library, "filterButton")).performClick();
            for (AppItem other : manager.getAllApps()) {
                assertEquals(other.getName(), other.isPinned(), library.findViewWithTag(other.getPackageName()) != null);
            }

            AppContextMenuPanel menu = new AppContextMenuPanel(activity);
            AppItem pinned = new AppItem("test.app", "App", "", "", null);
            pinned.setPinned(true);
            menu.bind(pinned, 1, 3);
            ViewGroup actions = getField(menu, "actionsBox");
            java.util.List<String> labels = new ArrayList<>();
            for (int i = 0; i < actions.getChildCount(); i++) {
                labels.add(((android.widget.TextView) actions.getChildAt(i)).getText().toString());
            }
            assertEquals(java.util.List.of("Відкрити", "Перемістити ліворуч", "Перемістити праворуч", "Прибрати з обраного",
                    "Змінити порядок обраного", "Налаштування застосунку", "Закрити меню"), labels);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void inventoryReloadKeepsLibraryFocus() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            flushExec(getField(activity, "appManager"), "executor");
            flushExec(getField(activity, "dockView"), "iconExecutor");

            Method openLib = MainActivity.class.getDeclaredMethod("openLibraryPanel");
            openLib.setAccessible(true);
            openLib.invoke(activity);
            LibraryPanel lib = getField(activity, "libraryPanel");
            root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1280, 720);
            lib.focusInitial();
            assertNotNull(lib.findFocus());

            // Background inventory reload while LibraryPanel is open must preserve focus inside LibraryPanel
            Method onReady = MainActivity.class.getDeclaredMethod("onAppsInventoryReady");
            onReady.setAccessible(true);
            onReady.invoke(activity);
            assertNotNull("LibraryPanel must keep focus after background app inventory reload", lib.findFocus());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void runnerConfigClampsInvalidDimensionsAndTinyStageDrawsSafely() throws Exception {
        org.json.JSONObject badRunner = new org.json.JSONObject("{"
                + "\"heroes\":[{\"id\":\"h1\",\"name\":\"H1\",\"width\":0,\"height\":-5,\"cadence\":0,\"drawW\":-10,\"drawH\":0}],"
                + "\"obstacles\":{\"low\":{\"width\":0,\"height\":-10,\"padPx\":-3}}"
                + "}");
        RunnerConfig parsed = RunnerConfig.parse(badRunner);
        assertTrue(parsed.heroes.get(0).width >= 12.0);
        assertTrue(parsed.heroes.get(0).height >= 12.0);
        assertTrue(parsed.heroes.get(0).cadence >= 0.5);
        assertTrue(parsed.heroes.get(0).drawW >= 16f);
        assertTrue(parsed.lowObstacle.width >= 12.0);
        assertTrue(parsed.lowObstacle.height >= 12.0);
        assertTrue(parsed.lowObstacle.padPx >= 0f);

        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ThemeRunnerView rv = new ThemeRunnerView(app, new PreferencesManager(app), parsed);
        try {
            rv.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(40, View.MeasureSpec.EXACTLY));
            rv.layout(0, 0, 100, 40);
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(100, 40, android.graphics.Bitmap.Config.ARGB_8888);
            try {
                rv.draw(new android.graphics.Canvas(bmp));
            } finally {
                bmp.recycle();
            }
        } finally {
            rv.release();
        }
    }

    @Test
    public void runnerEnvironmentRendersAllFourWorldsWithoutCanvasLeaks() throws Exception {
        RunnerConfig cfg = RunnerConfig.defaultBuiltin();
        String[] worlds = {"naruto", "ghibli", "hogwarts", "builtin"};
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(1280, 540, android.graphics.Bitmap.Config.ARGB_8888);
        try {
            android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);
            for (String w : worlds) {
                Class<?> envCls = Class.forName("ua.oktirus.tv.okti.game.RunnerEnvironmentRenderer");
                java.lang.reflect.Constructor<?> ctor = envCls.getDeclaredConstructor(String.class, RunnerConfig.class);
                ctor.setAccessible(true);
                Object env = ctor.newInstance(w, cfg);

                RunnerPhysics p = new RunnerPhysics(cfg, cfg.heroes.get(0).id, () -> 0.25);
                p.start();
                p.jump();
                p.step(0.18);
                p.crouch();
                for (int i = 0; i < 10; i++) p.step(0.05);
                p.crouch();
                p.distance = 1200.0;
                p.spawn();
                p.speed = 620.0;

                Method update = envCls.getDeclaredMethod("update", double.class, RunnerPhysics.class);
                Method drawBg = envCls.getDeclaredMethod("drawBackdropAndAtmosphere",
                        android.graphics.Canvas.class, android.graphics.Bitmap.class, RunnerPhysics.class, double.class);
                Method drawGnd = envCls.getDeclaredMethod("drawGround",
                        android.graphics.Canvas.class, android.graphics.Bitmap.class, RunnerPhysics.class, double.class);
                Method drawShd = envCls.getDeclaredMethod("drawObstacleShadow",
                        android.graphics.Canvas.class, RunnerPhysics.Obstacle.class);
                Method drawObs = envCls.getDeclaredMethod("drawEnhancedFallbackObstacle",
                        android.graphics.Canvas.class, RunnerPhysics.Obstacle.class, RunnerConfig.ObstacleDef.class, double.class);
                Method drawFg = envCls.getDeclaredMethod("drawForegroundAndEffects",
                        android.graphics.Canvas.class, RunnerPhysics.class, double.class);
                Method rel = envCls.getDeclaredMethod("release");
                update.setAccessible(true);
                drawBg.setAccessible(true);
                drawGnd.setAccessible(true);
                drawShd.setAccessible(true);
                drawObs.setAccessible(true);
                drawFg.setAccessible(true);
                rel.setAccessible(true);

                try {
                    int beforeSave = canvas.getSaveCount();
                    update.invoke(env, 0.032, p);
                    drawBg.invoke(env, canvas, null, p, 3.5);
                    drawGnd.invoke(env, canvas, null, p, 3.5);
                    for (RunnerPhysics.Obstacle o : p.obstacles) {
                        drawShd.invoke(env, canvas, o);
                        drawObs.invoke(env, canvas, o, cfg.obstacleForSlot(o.slot), 3.5);
                    }
                    drawFg.invoke(env, canvas, p, 3.5);
                    assertEquals("Canvas save/restore mismatch in runner world " + w, beforeSave, canvas.getSaveCount());
                } finally {
                    rel.invoke(env);
                }
            }
        } finally {
            bmp.recycle();
        }
    }

    @Test
    public void goldenSnitchFlightTrailAndHoverMicroDartsRenderCleanly() {
        java.util.Set<String> snitchPlates = ua.oktirus.tv.okti.effects.HogwartsSpellRenderer.platesFor("golden_snitch");
        assertTrue("golden_snitch must request golden_snitch-idle plate", snitchPlates.contains("golden_snitch-idle"));
        assertFalse("golden_snitch must not preload unused golden_snitch-jump plate", snitchPlates.contains("golden_snitch-jump"));

        Context app = RuntimeEnvironment.getApplication();
        ua.oktirus.tv.okti.effects.HogwartsSpellRenderer renderer =
                new ua.oktirus.tv.okti.effects.HogwartsSpellRenderer(app);
        ua.oktirus.tv.okti.effects.HogwartsSpellRenderer.SnitchState state =
                new ua.oktirus.tv.okti.effects.HogwartsSpellRenderer.SnitchState();
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(640, 320, android.graphics.Bitmap.Config.ARGB_8888);
        try {
            android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);
            // Initial hover & furtive micro-dart cycle
            renderer.drawTechnique(canvas, "golden_snitch", 140f, 180f, 52f, 200L, 0f, false, state);
            float hoverStartX = state.currentPos.x;
            renderer.drawTechnique(canvas, "golden_snitch", 140f, 180f, 52f, 1580L, 0f, false, state);
            assertNotEquals("Snitch should perform furtive hover micro-darts", hoverStartX, state.currentPos.x, 1.5f);

            // Trigger Quidditch S-curve zip to another dock card; finish at timestamp where global t/1.65 != 0
            renderer.hopSnitchTo(state, 460f, 180f, 52f, 1600L);
            assertTrue(state.isJumping);
            for (long ms = 1620L; ms <= 2050L; ms += 24L) {
                renderer.drawTechnique(canvas, "golden_snitch", 460f, 180f, 52f, ms, 0f, false, state);
            }
            assertFalse("Snitch zip must finish cleanly within duration", state.isJumping);
            assertTrue("Snitch zip must populate film-wake trail buffer", state.trailCount >= 2);

            // Verify zero post-landing teleport on the very next hover frame (hoverEpochMs anchors waypoint 0)
            float landedX = state.currentPos.x;
            float landedY = state.currentPos.y;
            renderer.drawTechnique(canvas, "golden_snitch", 460f, 180f, 52f, 2066L, 0f, false, state);
            assertTrue("Snitch must not teleport horizontally right after landing (deltaX=" + Math.abs(state.currentPos.x - landedX) + ")",
                    Math.abs(state.currentPos.x - landedX) < 5f);
            assertTrue("Snitch must not teleport vertically right after landing (deltaY=" + Math.abs(state.currentPos.y - landedY) + ")",
                    Math.abs(state.currentPos.y - landedY) < 5f);
        } finally {
            bmp.recycle();
            renderer.release();
        }
    }

    @Test
    public void runnerKeepsScoreWithOriginalHeroWhenChangingAfterACompletedRun() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        org.json.JSONObject twoHeroJson = new org.json.JSONObject("{"
                + "\"heroes\":["
                + "{\"id\":\"hero_a\",\"name\":\"Hero A\"},"
                + "{\"id\":\"hero_b\",\"name\":\"Hero B\"}"
                + "]}");
        RunnerConfig cfg = RunnerConfig.parse(twoHeroJson);
        PreferencesManager prefs = new PreferencesManager(app);
        ThemeRunnerView rv = new ThemeRunnerView(app, prefs, cfg);
        try {
            RunnerPhysics runner = getField(rv, "runner");
            String initialHero = runner.hero;
            String otherHero = "hero_a".equals(initialHero) ? "hero_b" : "hero_a";
            int otherBest = prefs.getRunnerBest(otherHero);
            runner.start();
            assertEquals("running", runner.status);
            rv.cycleHero(1);
            assertEquals("cycleHero must be ignored while runner is actively running", initialHero, runner.hero);
            runner.status = "paused";
            runner.distance = 1980;
            int completedScore = runner.getScore();
            rv.cycleHero(1);
            rv.selectHero(otherHero);
            assertEquals(initialHero, runner.hero);
            assertEquals(completedScore, runner.getScore());
            runner.status = "over";
            rv.cycleHero(1);
            assertEquals(otherHero, runner.hero);
            assertEquals("ready", runner.status);
            assertEquals(0, runner.getScore());
            assertTrue(prefs.getRunnerBest(initialHero) >= completedScore);
            assertEquals(otherBest, prefs.getRunnerBest(otherHero));
        } finally {
            rv.release();
        }
    }

    @Test
    public void resizingAcrossScreenClassesIsHandledByLauncher() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        android.content.pm.ActivityInfo info = app.getPackageManager().getActivityInfo(
                new android.content.ComponentName(app, MainActivity.class), 0);
        int required = android.content.pm.ActivityInfo.CONFIG_SCREEN_LAYOUT
                | android.content.pm.ActivityInfo.CONFIG_SCREEN_SIZE
                | android.content.pm.ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE;
        assertEquals(required, info.configChanges & required);
    }

    @Test
    public void resizeRestoresDockAfterTemporaryTopBarFocus() throws Exception {
        ShadowChoreographer.setPaused(true);
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        android.os.Bundle saved = new android.os.Bundle();
        // Not the first card, so a fallback to the start of the row would fail.
        String chosen = ua.oktirus.tv.okti.model.CatalogData.KNOWN_APPS.get(1).pkg;
        new PreferencesManager(app).setPins(java.util.List.of(
                ua.oktirus.tv.okti.model.CatalogData.KNOWN_APPS.get(0).pkg, chosen));
        saved.putString("okti.resizedDockPackage", chosen);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class)
                .create(saved).start().resume().visible();
        try {
            MainActivity activity = controller.get();
            View game = getField(activity, "gameButton");
            assertTrue(game.requestFocusFromTouch());
            flushExec(getField(activity, "appManager"), "executor");
            DockView dock = getField(activity, "dockView");
            // The card posts its overlay target after the inventory has rebuilt the row.
            flushExec(dock, "iconExecutor");
            assertSame(dock.getCardForPackage(chosen), dock.findFocus());
            assertSame(dock.getCardForPackage(chosen), getField(getField(activity, "focusOverlay"), "targetView"));
            assertNull(getField(activity, "resizedDockPackage"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void choosingAWallpaperReturnsHomeInEveryTheme() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            ((View) getField(activity, "sceneChoiceBtn")).performClick();
            View panels = getField(activity, "panelContainer");
            assertEquals(View.VISIBLE, panels.getVisibility());
            ua.oktirus.tv.okti.panels.ScenesPanel.OnSceneSelectedListener listener =
                    getField(getField(activity, "scenesPanel"), "listener");
            listener.onSceneSelected(ua.oktirus.tv.okti.model.CatalogData.getScenes().get(0));
            assertEquals(View.GONE, panels.getVisibility());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void owlKeepsTheHomeLabelsWhereOtherEffectsPutThem() throws Exception {
        ShadowChoreographer.setPaused(true);
        ThemeManager.loadAndActivate(RuntimeEnvironment.getApplication(), ThemeManager.BUILTIN_THEME_ID);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        try {
            MainActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            View title = getField(activity, "heroTitleView");
            ArrayList<View> found = new ArrayList<>();
            root.findViewsWithText(found, ua.oktirus.tv.okti.theme.ActiveTheme.current().strings().dockTitle, View.FIND_VIEWS_WITH_TEXT);
            View heading = found.get(0);
            Method apply = MainActivity.class.getDeclaredMethod("applyTechnique", ua.oktirus.tv.okti.model.Technique.class);
            apply.setAccessible(true);
            java.util.List<android.graphics.Rect> layouts = new ArrayList<>();
            for (String effect : new String[]{"patronus", "owl_post"}) {
                apply.invoke(activity, new ua.oktirus.tv.okti.model.Technique(effect, effect, "", 0xffffffff, "", ""));
                root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, 1280, 720);
                for (View label : new View[]{title, heading}) {
                    android.graphics.Rect bounds = new android.graphics.Rect(0, 0, label.getWidth(), label.getHeight());
                    ((ViewGroup) root).offsetDescendantRectToMyCoords(label, bounds);
                    layouts.add(bounds);
                }
            }
            assertEquals("Title", layouts.get(0), layouts.get(2));
            View topBar = ((ViewGroup) getField(activity, "homeShell")).getChildAt(0);
            assertEquals("Title starts right under the brand", topBar.getBottom(), layouts.get(0).top);
            assertEquals("Dock heading", layouts.get(1), layouts.get(3));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void owlFocusStopsImmediatelyWhenLeavingTheDock() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        ua.oktirus.tv.okti.views.FocusOverlayView overlay = new ua.oktirus.tv.okti.views.FocusOverlayView(app);
        try {
            overlay.setDriver(ua.oktirus.tv.okti.effects.FocusEffectRegistry.create(app, "hogwarts", null));
            overlay.setEffectId("owl_post");
            overlay.setTargetBounds(new android.graphics.RectF(100, 100, 220, 220));
            assertEquals(1f, (float) getField(overlay, "currentAlpha"), 0f);
            overlay.triggerBurst();
            overlay.clearTarget();
            assertEquals(0f, (float) getField(overlay, "currentAlpha"), 0f);
            assertEquals(0f, (float) getField(overlay, "burstLife"), 0f);
        } finally {
            overlay.release();
        }
    }

    @Test
    public void owlPerchUsesBothToesOnNarrowCrests() throws Exception {
        Method top = ua.oktirus.tv.okti.views.FocusOverlayView.class.getDeclaredMethod(
                "findArtworkTop", android.graphics.Bitmap.class);
        top.setAccessible(true);
        android.graphics.Bitmap icon = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888);
        try {
            for (int y = 10; y <= 35; y++) icon.setPixel(128, y, 0xffffffff);
            icon.setPixel(124, 14, 0xffffffff);
            icon.setPixel(124, 16, 0xffffffff);
            icon.setPixel(132, 16, 0xffffffff);
            assertEquals(16f / 256f + 0.008f, (float) top.invoke(null, icon), 0.001f);
            icon.eraseColor(0xffffffff);
            assertEquals(0.008f, (float) top.invoke(null, icon), 0.001f);
        } finally {
            icon.recycle();
        }
    }

    @Test
    public void focusOverlayFlushesUnderlayWhenAnimatedEffectSettlesOrMotionDisables() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);

        final boolean[] idle = {false};
        ua.oktirus.tv.okti.effects.FocusEffectDriver animatedUnderlayDriver =
                new ua.oktirus.tv.okti.effects.FocusEffectDriver() {
                    @Override public void drawEffect(android.graphics.Canvas c, String id, android.graphics.RectF b, double s, boolean m) {}
                    @Override public void drawStaticPreview(android.graphics.Canvas c, String id, android.graphics.RectF b) {}
                    @Override public boolean isElevatedAboveDock(String id) { return true; }
                    @Override public boolean hasAnimatedUnderlay(String id) { return true; }
                    @Override public boolean isEffectIdle(String id, long nowMs) { return idle[0]; }
                    @Override public void onFocusMoved(String id, android.graphics.RectF f, android.graphics.RectF t) {}
                    @Override public void clearCache() {}
                    @Override public void release() {}
                };

        ua.oktirus.tv.okti.views.FocusOverlayView overlay = new ua.oktirus.tv.okti.views.FocusOverlayView(app);
        try {
            overlay.setDriver(animatedUnderlayDriver);
            overlay.createUnderlayView(app);
            overlay.setEffectId("midnight_garland");
            overlay.setTargetBounds(new android.graphics.RectF(100f, 100f, 200f, 200f));

            Field lastAnim = ua.oktirus.tv.okti.views.FocusOverlayView.class.getDeclaredField("lastUnderlayAnimated");
            lastAnim.setAccessible(true);
            Field lastMotion = ua.oktirus.tv.okti.views.FocusOverlayView.class.getDeclaredField("lastUnderlayMotion");
            lastMotion.setAccessible(true);

            assertTrue("Underlay must be tracked as animated while effect is active", (Boolean) lastAnim.get(overlay));
            // Transition to idle: next invalidateUnderlay() must flush once and clear lastUnderlayAnimated
            idle[0] = true;
            Method invUnderlay = ua.oktirus.tv.okti.views.FocusOverlayView.class.getDeclaredMethod("invalidateUnderlay");
            invUnderlay.setAccessible(true);
            invUnderlay.invoke(overlay);
            assertFalse("Underlay must flush final settled frame when effect becomes idle", (Boolean) lastAnim.get(overlay));

            // Toggling motion off must also flush underlay state immediately
            overlay.setMotionEnabled(false);
            assertFalse("Underlay must record reduced-motion transition", (Boolean) lastMotion.get(overlay));
        } finally {
            overlay.release();
        }
    }

    @Test
    public void settingsPanelSyncsMusicSpinnerWhileAudioPageRemainsOpen() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        java.io.File directory = ThemeManager.getThemeDir(app, "music_test");
        assertTrue(directory.mkdirs());
        java.nio.file.Files.write(new java.io.File(directory, "theme.json").toPath(), """
                {"schemaVersion":1,"meta":{"id":"music_test","name":"Music test"},
                 "scenes":[{"id":"s","title":"Scene","image":"scenes/s.webp","thumb":"scenes/t.webp"}],
                 "techniques":[{"id":"t","name":"Effect","accentHex":"#ffffff"}],
                 "musicTracks":[{"id":"a","title":"A","asset":"audio/a.ogg"},
                                {"id":"b","title":"B","asset":"audio/b.ogg"}],
                 "defaults":{"musicId":"a"}}
                """.getBytes(StandardCharsets.UTF_8));
        assertEquals("music_test", ThemeManager.loadAndActivate(app, "music_test").descriptor().id);
        PreferencesManager prefs = new PreferencesManager(app);
        prefs.setAudioEnabled(true);
        prefs.setAmbienceEnabled(true);
        prefs.setMusicRotationEnabled(true);
        java.util.concurrent.atomic.AtomicReference<String> current = new java.util.concurrent.atomic.AtomicReference<>("a");
        java.util.concurrent.atomic.AtomicReference<String> manual = new java.util.concurrent.atomic.AtomicReference<>();
        AudioController audio = new AudioController(app, prefs) {
            @Override public synchronized String displayedMusicTrack() { return current.get(); }
            @Override public synchronized void selectMusicTrack(String trackId) {
                manual.set(trackId);
                current.set(trackId);
            }
        };
        ActivityController<android.app.Activity> controller =
                Robolectric.buildActivity(android.app.Activity.class).setup().visible();
        try {
            SettingsPanel settings = new SettingsPanel(controller.get(), prefs, audio);
            controller.get().setContentView(settings);
            var mainMenu = (LinearLayout) getField(settings, "mainMenu");
            var audioPage = (LinearLayout) getField(settings, "audioPage");
            for (int i = 0; i < mainMenu.getChildCount() && getField(settings, "activePage") != audioPage; i++) {
                View row = mainMenu.getChildAt(i);
                ArrayList<View> matches = new ArrayList<>();
                row.findViewsWithText(matches, "Звук і музика", View.FIND_VIEWS_WITH_TEXT);
                if (!matches.isEmpty()) row.performClick();
            }
            assertSame(audioPage, getField(settings, "activePage"));
            android.widget.Spinner spinner = getField(settings, "musicSpinner");
            assertEquals(0, spinner.getSelectedItemPosition());
            assertTrue(spinner.performClick());
            android.widget.ListPopupWindow picker = getField(settings, "musicPicker");
            assertTrue(picker.isShowing());
            current.set("b");
            assertEquals(0, spinner.getSelectedItemPosition());
            assertTrue(picker.getListView().performItemClick(null, 0, 0));
            assertEquals("a", manual.get());
            manual.set(null);
            current.set("b");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100));
            assertEquals(1, spinner.getSelectedItemPosition());
            assertNull(manual.get());
        } finally {
            controller.pause().stop().destroy();
            audio.release();
            ThemeManager.deleteTheme(app, "music_test");
        }
    }

    @Test
    public void themeStoreShowsCatalogPicturesAUkrainianErrorAndASafeDeleteDialog() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        byte[] picture;
        try (java.io.InputStream in = app.getAssets().open("builtin/scenes/thumb-midnight_aurora.webp")) {
            picture = in.readAllBytes();
        }
        java.util.function.Supplier<ThemeStoreClient> clients = () -> new ThemeStoreClient(url -> {
            if (url.getPath().endsWith(".json")) {
                throw new java.net.UnknownHostException("Unable to resolve host \"" + url.getHost() + "\"");
            }
            return new java.net.HttpURLConnection(url) {
                @Override public void disconnect() {}
                @Override public boolean usingProxy() { return false; }
                @Override public void connect() {}
                @Override public int getResponseCode() { return 200; }
                @Override public java.io.InputStream getInputStream() { return new ByteArrayInputStream(picture); }
            };
        });
        ActivityController<android.app.Activity> controller =
                Robolectric.buildActivity(android.app.Activity.class).setup().visible();
        var create = ThemeStorePanel.class.getDeclaredConstructor(Context.class, java.util.function.Supplier.class);
        create.setAccessible(true);
        ThemeStorePanel store = create.newInstance(controller.get(), clients);
        try {
            store.setCatalogForTesting(java.util.List.of(new ua.oktirus.tv.okti.store.ThemeCatalogEntry(
                    "naruto", "Наруто", "", 1, 1, 1024, "0".repeat(64),
                    "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-naruto-v1.zip",
                    "https://github.com/oktirus/OktiTVThemes/releases/download/v1/preview-naruto-v1.webp")));
            flushExec(store, "diskExecutor");
            flushExec(store, "previewExecutor");
            LinearLayout rows = getField(store, "listHost");
            assertEquals(2, rows.getChildCount());
            var preview = (android.widget.ImageView) ((ViewGroup) rows.getChildAt(1)).getChildAt(0);
            assertNotNull("A theme that is not installed shows its catalog picture", preview.getDrawable());

            store.refreshCatalog();
            flushExec(store, "networkExecutor");
            assertEquals("Немає зв’язку з GitHub. Перевірте інтернет. "
                            + "Доступні локально встановлені теми та «Імпорт .zip».",
                    ((TextView) getField(store, "statusBanner")).getText().toString());

            Method confirm = ThemeStorePanel.class.getDeclaredMethod("confirmDelete",
                    String.class, String.class, long.class, boolean.class);
            confirm.setAccessible(true);
            confirm.invoke(store, "naruto", "Наруто", 1024L, false);
            android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).isFocused());
            dialog.dismiss();
        } finally {
            store.release();
            controller.pause().stop().destroy();
        }
    }

    @Test
    public void themeStoreHidesDisabledRemoteAndInactiveInstalledThemesAndRestoresWhenReenabled() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ThemeManager.loadAndActivate(app, ThemeManager.BUILTIN_THEME_ID);
        PreferencesManager prefs = new PreferencesManager(app);
        prefs.setDisabledThemeIds(null);

        java.io.File ghibliZip = new java.io.File(app.getCacheDir(), "ghibli-vis-test.zip");
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(ghibliZip))) {
            zos.putNextEntry(new java.util.zip.ZipEntry("theme.json"));
            String manifest = "{\"schemaVersion\":1,\"meta\":{\"id\":\"ghibli\",\"version\":1,\"minCoreVersion\":1,\"name\":\"Долина Ghibli\"},"
                    + "\"scenes\":[{\"id\":\"s1\",\"title\":\"S1\",\"image\":\"scenes/s1.webp\",\"thumb\":\"scenes/s1.webp\"}],"
                    + "\"techniques\":[{\"id\":\"t1\",\"name\":\"T1\",\"accentHex\":\"#ffffff\",\"mode\":\"t1\"}]}";
            zos.write(manifest.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new java.util.zip.ZipEntry("scenes/s1.webp"));
            zos.write("fake".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        ua.oktirus.tv.okti.store.ThemeInstaller.installFromZipFile(app, ghibliZip, null);

        ThemeStorePanel store = new ThemeStorePanel(app);
        try {
            String sha = "0".repeat(64);
            store.setCatalogForTesting(java.util.List.of(
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("naruto", "Наруто · Коноха", "Sub", 1, 1, 1024, sha,
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-naruto-v1.zip", "", true),
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("ghibli", "Долина Ghibli", "Sub", 1, 1, 1024, sha,
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-ghibli-v1.zip", "", false),
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("hogwarts", "Гоґвортс · Кінохроніки", "Sub", 1, 1, 1024, sha,
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-hogwarts-v1.zip", "", false),
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("midnight", "Українське Різдво", "Sub", 13, 5, 1024, sha,
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v2/theme-midnight-v13.zip", "", true)
            ));
            LinearLayout listHost = getField(store, "listHost");
            // Only builtin + naruto + midnight = 3 rows (ghibli installed & hogwarts remote are hidden!)
            assertEquals("Only builtin, naruto and midnight must be shown", 3, listHost.getChildCount());
            assertTrue(prefs.getDisabledThemeIds().contains("ghibli"));
            assertTrue(prefs.getDisabledThemeIds().contains("hogwarts"));
            assertFalse(prefs.getDisabledThemeIds().contains("naruto"));

            // Re-enabling ghibli immediately restores it to the list
            store.setCatalogForTesting(java.util.List.of(
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("naruto", "Наруто · Коноха", "Sub", 1, 1, 1024, sha,
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-naruto-v1.zip", "", true),
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("ghibli", "Долина Ghibli", "Sub", 1, 1, 1024, sha,
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-ghibli-v1.zip", "", true),
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("hogwarts", "Гоґвортс · Кінохроніки", "Sub", 1, 1, 1024, sha,
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v1/theme-hogwarts-v1.zip", "", false),
                    new ua.oktirus.tv.okti.store.ThemeCatalogEntry("midnight", "Українське Різдво", "Sub", 13, 5, 1024, sha,
                            "https://github.com/oktirus/OktiTVThemes/releases/download/v2/theme-midnight-v13.zip", "", true)
            ));
            assertEquals("Re-enabling ghibli must show 4 rows", 4, listHost.getChildCount());
            assertFalse(prefs.getDisabledThemeIds().contains("ghibli"));
        } finally {
            store.release();
            ThemeManager.deleteTheme(app, "ghibli");
            prefs.setDisabledThemeIds(null);
        }
    }
}
