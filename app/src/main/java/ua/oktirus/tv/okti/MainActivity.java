package ua.oktirus.tv.okti;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import ua.oktirus.tv.okti.apps.AppManager;
import ua.oktirus.tv.okti.apps.HomeScreenSetup;
import ua.oktirus.tv.okti.audio.AudioController;
import ua.oktirus.tv.okti.game.ThemeRunnerView;
import ua.oktirus.tv.okti.model.AppItem;
import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.Quote;
import ua.oktirus.tv.okti.model.Scene;
import ua.oktirus.tv.okti.model.Technique;
import ua.oktirus.tv.okti.panels.AdaptiveGridHelper;
import ua.oktirus.tv.okti.panels.AmbientOverlay;
import ua.oktirus.tv.okti.panels.AppContextMenuPanel;
import ua.oktirus.tv.okti.panels.EffectsPanel;
import ua.oktirus.tv.okti.panels.LibraryPanel;
import ua.oktirus.tv.okti.panels.OrderPanel;
import ua.oktirus.tv.okti.panels.ScenesPanel;
import ua.oktirus.tv.okti.panels.SettingsPanel;
import ua.oktirus.tv.okti.panels.ThemeStorePanel;
import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.store.ThemeAutoUpdateController;
import ua.oktirus.tv.okti.store.ThemeInstaller;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemeDescriptor;
import ua.oktirus.tv.okti.theme.ThemeManager;
import ua.oktirus.tv.okti.theme.ThemePalette;
import ua.oktirus.tv.okti.updates.UpdateController;
import ua.oktirus.tv.okti.views.DockView;
import ua.oktirus.tv.okti.views.EffectShortcutButton;
import ua.oktirus.tv.okti.views.FocusOverlayView;
import ua.oktirus.tv.okti.views.GlyphIconView;
import ua.oktirus.tv.okti.views.HeroTitleView;
import ua.oktirus.tv.okti.views.LauncherResourceMonitor;
import ua.oktirus.tv.okti.views.OutlinedGlyphButton;
import ua.oktirus.tv.okti.views.ThemeBackgroundView;
import ua.oktirus.tv.okti.views.ToastOverlay;
import ua.oktirus.tv.okti.views.TVKeyHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Okti TV — Modular native Android TV launcher coordinator.
 * Reproduces the 1:1 visual layout of NarutoLauncher, StudioGhibliLauncher, and HogwartsCinemaLauncher
 * while loading all themes dynamically via ThemeManager and supporting live theme switching.
 */
public class MainActivity extends Activity {
    private PreferencesManager prefs;
    private AppManager appManager;
    private AudioController audioController;
    private HomeScreenSetup homeSetup;
    private UpdateController updateController;
    private ThemeAutoUpdateController themeAutoUpdateController;
    private boolean resumed;
    private LauncherResourceMonitor resourceMonitor;

    private FrameLayout rootContainer;
    private ThemeBackgroundView backgroundView;
    private LinearLayout homeShell;
    private FocusOverlayView focusOverlay;
    private FrameLayout panelContainer;
    private AmbientOverlay ambientOverlay;
    private ToastOverlay toastOverlay;

    private static final int REQUEST_IMPORT_THEME_ZIP = 702;

    private Bitmap brandLogoBitmap;
    private ImageView brandLogoView;
    private View homeBrandButton;
    private android.view.ViewTreeObserver.OnGlobalFocusChangeListener globalFocusListener;
    private TextView updateNoticeView;
    private TextView clockView;
    private TextView dateView;
    private TextView resourceLabel;
    private OutlinedGlyphButton gameButton;
    private OutlinedGlyphButton settingsButton;
    private HeroTitleView heroTitleView;
    private LinearLayout wideQuote;
    private TextView heroQuoteView;
    private TextView heroAuthorView;
    private OutlinedGlyphButton sceneChoiceBtn;
    private EffectShortcutButton effectShortcutButton;
    private DockView dockView;
    private boolean compactHome;
    private boolean pendingHomeResize;
    private boolean resizingHome;
    private String resizedDockPackage;
    private static final String RESIZED_DOCK_PACKAGE = "okti.resizedDockPackage";

    private ScenesPanel scenesPanel;
    private EffectsPanel effectsPanel;
    private LibraryPanel libraryPanel;
    private OrderPanel orderPanel;
    private SettingsPanel settingsPanel;
    private volatile ThemeStorePanel themeStorePanel;
    private AppContextMenuPanel contextMenuPanel;
    private ThemeRunnerView runnerView;
    private final ExecutorService importExecutor = Executors.newSingleThreadExecutor();

    private String lastFocusedPackageId;
    private View homePanelOpener;
    private View settingsEffectsOpener;
    private String libraryContextPackage;
    private String pendingAvailableUpdate;
    private boolean coldHomePendingFocus = true;
    private boolean initialInventoryLoaded = false;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Locale ukLocale = new Locale("uk", "UA");
    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", ukLocale);
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, d MMMM", ukLocale);
    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            Date now = new Date();
            if (clockView != null) clockView.setText(clockFmt.format(now));
            if (dateView != null) dateView.setText(dateFmt.format(now));
            mainHandler.postDelayed(this, 15_000);
        }
    };
    private final Runnable sceneRotationRunnable = this::rotateToNextScene;
    private final Runnable idleAmbientRunnable = this::enterAmbientAfterIdle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyImmersiveFullscreen();

        ThemeManager.ensureInitialized(this);
        prefs = new PreferencesManager(this);
        appManager = new AppManager(this, prefs);
        audioController = new AudioController(this, prefs);
        homeSetup = new HomeScreenSetup(this, savedInstanceState);
        if (savedInstanceState != null) resizedDockPackage = savedInstanceState.getString(RESIZED_DOCK_PACKAGE);

        buildRootLayout();
        bindInitialState();

        updateController = new UpdateController(
                this,
                () -> hasWindowFocus() && !isAnyPanelVisible()
                        && !audioController.isLaunching()
                        && !homeSetup.isPromptShowing()
                        && (ambientOverlay == null || ambientOverlay.getVisibility() != View.VISIBLE),
                version -> {
                    pendingAvailableUpdate = version;
                    if (updateNoticeView != null) {
                        updateNoticeView.setText(version != null ? getString(R.string.update_available_label, version) : null);
                        updateNoticeView.setVisibility(version != null ? View.VISIBLE : View.GONE);
                    }
                    if (settingsPanel != null) settingsPanel.updateAvailableVersion(version);
                }
        );
        updateController.restoreAvailability();

        themeAutoUpdateController = new ThemeAutoUpdateController(
                this,
                () -> resumed && hasWindowFocus() && !isAnyPanelVisible()
                        && !audioController.isLaunching()
                        && !homeSetup.isPromptShowing()
                        && (updateController == null || !updateController.isShowing())
                        && (ambientOverlay == null || ambientOverlay.getVisibility() != View.VISIBLE),
                () -> {
                    ThemeStorePanel store = themeStorePanel;
                    return store != null && store.isBusy();
                },
                new ThemeAutoUpdateController.Listener() {
                    @Override public void onActiveThemeUpdated(String themeId) {
                        switchThemeAndRecreate(themeId);
                    }
                    @Override public void onPackUpdated(String themeId) {
                        ThemeStorePanel store = themeStorePanel;
                        if (store != null) store.onInstalledPackChanged(themeId);
                    }
                }
        );

        appManager.reloadAppsAsync(this::onAppsInventoryReady);

    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        // All themes choose card dimensions at construction. Hogwarts also swaps
        // the hero hierarchy. Rebuild only after returning from a panel or a game.
        pendingHomeResize = compactHome != AdaptiveGridHelper.isCompactViewport(this);
        resizeHomeIfReady();
    }

    private void resizeHomeIfReady() {
        if (!pendingHomeResize || resizingHome || isFinishing() || isDestroyed()
                || isAnyPanelVisible() || ambientOverlay.getVisibility() == View.VISIBLE) return;
        resizingHome = true;
        recreate();
    }

    private void buildRootLayout() {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        boolean compact = AdaptiveGridHelper.isCompactViewport(this);
        compactHome = compact;

        rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(pal.bg);
        rootContainer.setClipChildren(false);
        setContentView(rootContainer);

        // 1. Animated scene wallpaper + readability scrims
        backgroundView = new ThemeBackgroundView(this);
        backgroundView.setMotionEnabled(prefs.isMotionEnabled());
        rootContainer.addView(backgroundView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2. Focus effect overlay + passive underlay (underlay stays at 5f strictly behind dock icons;
        //    overlay dynamically elevates to 20f above homeShell for mascots)
        focusOverlay = new FocusOverlayView(this);
        focusOverlay.setMotionEnabled(prefs.isMotionEnabled());
        rootContainer.addView(focusOverlay.createUnderlayView(this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootContainer.addView(focusOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 3. Main Home shell (elevation 10f so aura glows stay behind icons while mascots at 20f hop on top)
        homeShell = new LinearLayout(this);
        homeShell.setOrientation(LinearLayout.VERTICAL);
        homeShell.setClipChildren(false);
        homeShell.setClipToPadding(false);
        homeShell.setElevation(10f);
        int padH = dp(compact ? 24 : 40);
        int padTop = dp(!compact ? 20 : "hogwarts".equals(theme.descriptor().glyphStyle) ? 6 : 12);
        int padBottom = dp(compact ? 6 : 8);
        homeShell.setPadding(padH, padTop, padH, padBottom);

        homeShell.addView(createTopBar(compact));
        homeShell.addView(createHeroSection(compact), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));
        homeShell.addView(createAppSection(compact));
        homeShell.addView(createFooter(compact));

        rootContainer.addView(homeShell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 4. Overlays (panels, ambient, toast)
        panelContainer = new FrameLayout(this);
        panelContainer.setVisibility(View.GONE);
        panelContainer.setElevation(50f);
        rootContainer.addView(panelContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ambientOverlay = new AmbientOverlay(this);
        ambientOverlay.setElevation(60f);
        ambientOverlay.setOnDismissListener(this::exitAmbientMode);
        rootContainer.addView(ambientOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        toastOverlay = new ToastOverlay(this);
        toastOverlay.setElevation(65f);
        rootContainer.addView(toastOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Track focus globally (1:1 with originals) without overwriting individual button listeners
        globalFocusListener = (oldFocus, newFocus) -> {
            if (newFocus == null || newFocus == rootContainer) return;
            resetIdleTimer();
            if (isAnyPanelVisible() || (ambientOverlay != null && ambientOverlay.getVisibility() == View.VISIBLE)) {
                focusOverlay.clearTarget();
                return;
            }
            if (!isDescendantOf(newFocus, dockView)) {
                focusOverlay.clearTarget();
            }
        };
        rootContainer.getViewTreeObserver().addOnGlobalFocusChangeListener(globalFocusListener);
    }

    private static boolean isDescendantOf(View view, View ancestor) {
        if (view == null || ancestor == null) return false;
        android.view.ViewParent p = view.getParent();
        while (p != null) {
            if (p == ancestor) return true;
            p = p.getParent();
        }
        return view == ancestor;
    }

    @SuppressWarnings("deprecation")
    private void applyImmersiveFullscreen() {
        if (getWindow() == null) return;
        View decor = getWindow().getDecorView();
        if (decor != null) {
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            );
        }
    }

    private LinearLayout createTopBar(boolean compact) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        ThemeDescriptor desc = theme.descriptor();
        String style = desc.glyphStyle;

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(compact ? 50 : 64)));

        // Left: Brand header (raster logo for Naruto, engraved crest + 2-line wordmark for Ghibli/Hogwarts/Builtin)
        boolean loadedLogo = false;
        if (desc.brandLogoAsset != null && !desc.brandLogoAsset.isEmpty() && theme.assets().exists(desc.brandLogoAsset)) {
            try (InputStream is = theme.assets().openStream(desc.brandLogoAsset)) {
                brandLogoBitmap = BitmapFactory.decodeStream(is);
                if (brandLogoBitmap != null) {
                    FrameLayout brandBtn = new FrameLayout(this);
                    if (isNarutoTheme()) {
                        homeBrandButton = brandBtn;
                        brandBtn.setId(View.generateViewId());
                        brandBtn.setContentDescription("На головний екран");
                        brandBtn.setFocusable(true);
                        brandBtn.setFocusableInTouchMode(true);
                        brandBtn.setOnFocusChangeListener((v, focused) -> v.animate()
                                .scaleX(focused ? 1.05f : 1f).scaleY(focused ? 1.05f : 1f).setDuration(150).start());
                        brandBtn.setOnClickListener(v -> {
                            audioController.playUiSound();
                            restoreHomeFocus();
                        });
                    }
                    ImageView logo = new ImageView(this);
                    logo.setScaleType(ImageView.ScaleType.FIT_START);
                    logo.setImageBitmap(brandLogoBitmap);
                    brandLogoView = logo;
                    brandBtn.addView(logo, new FrameLayout.LayoutParams(
                            dp(compact ? 116 : 150), dp(compact ? 42 : 54), Gravity.CENTER_VERTICAL));
                    bar.addView(brandBtn);
                    loadedLogo = true;
                }
            } catch (Exception ignored) {}
        }

        if (!loadedLogo) {
            LinearLayout brandHeader = new LinearLayout(this);
            brandHeader.setOrientation(LinearLayout.HORIZONTAL);
            brandHeader.setGravity(Gravity.CENTER_VERTICAL);

            if ("hogwarts".equals(style)) {
                GlyphIconView crest = new GlyphIconView(this);
                crest.setGlyph(GlyphIconView.Glyph.EMBLEM);
                crest.setIconColor(pal.accent);
                LinearLayout.LayoutParams crestLp = new LinearLayout.LayoutParams(dp(compact ? 24 : 28), dp(compact ? 24 : 28));
                crestLp.setMarginEnd(dp(10));
                brandHeader.addView(crest, crestLp);
            } else {
                brandHeader.setPadding(dp(6), dp(4), dp(12), dp(4));
                FrameLayout badge = new FrameLayout(this);
                int bSize = dp(compact ? 32 : 40);
                GradientDrawable badgeBg = new GradientDrawable();
                badgeBg.setShape(GradientDrawable.OVAL);
                badgeBg.setColor(Color.argb(204, Color.red(pal.cardBg), Color.green(pal.cardBg), Color.blue(pal.cardBg)));
                badgeBg.setStroke(dp(1), Color.argb(170, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
                badge.setBackground(badgeBg);

                GlyphIconView emblem = new GlyphIconView(this);
                emblem.setGlyph(GlyphIconView.Glyph.EMBLEM);
                emblem.setIconColor(pal.accent);
                int iSize = dp(compact ? 18 : 22);
                badge.addView(emblem, new FrameLayout.LayoutParams(iSize, iSize, Gravity.CENTER));
                brandHeader.addView(badge, new LinearLayout.LayoutParams(bSize, bSize));
            }

            LinearLayout titleStack = new LinearLayout(this);
            titleStack.setOrientation(LinearLayout.VERTICAL);
            if (!"hogwarts".equals(style)) {
                titleStack.setPadding(dp(10), 0, 0, 0);
            }

            TextView brandTitle = new TextView(this);
            brandTitle.setText(theme.strings().appTitle);
            brandTitle.setTextColor(pal.paper);
            brandTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, "hogwarts".equals(style) ? (compact ? 19 : 24) : (compact ? 17 : 19));
            brandTitle.setLetterSpacing("hogwarts".equals(style) ? 0.04f : 0f);
            brandTitle.setTypeface(theme.getDisplayBold());
            brandTitle.setShadowLayer("hogwarts".equals(style) ? 12f : 8f, 0f, 2f, 0xaa000000);
            titleStack.addView(brandTitle);

            String sub = theme.strings().brandSubtitle;
            if (sub != null && !sub.isEmpty()) {
                TextView brandSub = new TextView(this);
                brandSub.setText(sub);
                brandSub.setTextColor(pal.gold);
                brandSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 8 : 9);
                brandSub.setLetterSpacing("hogwarts".equals(style) ? 0.24f : 0.12f);
                brandSub.setTypeface(theme.getUiBold());
                titleStack.addView(brandSub);
            }

            brandHeader.addView(titleStack);
            bar.addView(brandHeader);
        }

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1.0f));

        // Right: updateNotice + vertical clock/date + ONLY 2 borderless icon buttons (Game, Settings)
        LinearLayout topStatus = new LinearLayout(this);
        topStatus.setOrientation(LinearLayout.HORIZONTAL);
        topStatus.setGravity(Gravity.CENTER_VERTICAL);

        updateNoticeView = new TextView(this);
        updateNoticeView.setTextColor(pal.paper);
        updateNoticeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        updateNoticeView.setTypeface(theme.getUiBold());
        updateNoticeView.setSingleLine(true);
        updateNoticeView.setEllipsize(TextUtils.TruncateAt.END);
        updateNoticeView.setMaxWidth(dp(180));
        updateNoticeView.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable noticeBg = new GradientDrawable();
        noticeBg.setColor(Color.argb(235, Color.red(pal.panelEnd), Color.green(pal.panelEnd), Color.blue(pal.panelEnd)));
        noticeBg.setCornerRadius(dp(12));
        noticeBg.setStroke(dp(1), pal.accent);
        updateNoticeView.setBackground(noticeBg);
        updateNoticeView.setVisibility(View.GONE);
        LinearLayout.LayoutParams noticeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noticeLp.setMarginEnd(dp(12));
        topStatus.addView(updateNoticeView, noticeLp);

        LinearLayout clockLayout = new LinearLayout(this);
        clockLayout.setOrientation(LinearLayout.VERTICAL);
        clockLayout.setGravity(Gravity.END);
        clockLayout.setPadding(0, 0, dp(12), 0);

        clockView = new TextView(this);
        clockView.setTextColor(pal.paper);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact && "hogwarts".equals(style) ? 20 : 18);
        clockView.setTypeface("hogwarts".equals(style) ? theme.getDisplayBold() : theme.getUiBold());
        clockView.setShadowLayer(6f, 0f, 1f, 0x99000000);
        clockLayout.addView(clockView);

        dateView = new TextView(this);
        dateView.setTextColor("hogwarts".equals(style) ? pal.paper : pal.mutedLight);
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        dateView.setTypeface("hogwarts".equals(style) ? theme.getUiMedium() : theme.getUi());
        dateView.setShadowLayer(4f, 0f, 1f, 0x99000000);
        clockLayout.addView(dateView);

        topStatus.addView(clockLayout);

        gameButton = new OutlinedGlyphButton(this);
        gameButton.setBorderless(true);
        gameButton.setGlyph(GlyphIconView.Glyph.GAME);
        gameButton.setIconSize(compact && "hogwarts".equals(style) ? 20 : 18);
        gameButton.setContentDescription(theme.strings().gameTitle);
        gameButton.setOnClickListener(v -> {
            audioController.playUiSound();
            openRunnerGame();
        });
        topStatus.addView(gameButton);

        settingsButton = new OutlinedGlyphButton(this);
        settingsButton.setBorderless(true);
        settingsButton.setGlyph(GlyphIconView.Glyph.SETTINGS);
        settingsButton.setIconSize(19);
        settingsButton.setContentDescription(theme.strings().settingsTitle);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(6), 0, 0, 0);
        settingsButton.setLayoutParams(slp);
        settingsButton.setOnClickListener(v -> {
            audioController.playUiSound();
            openSettingsPanel();
        });
        topStatus.addView(settingsButton);

        bar.addView(topStatus);
        return bar;
    }

    private LinearLayout createHeroSection(boolean compact) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        String style = theme.descriptor().glyphStyle;
        boolean hogwarts = "hogwarts".equals(style);
        boolean split = compact && hogwarts;
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(split ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        hero.setGravity(split ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM);
        hero.setPadding(0, 0, 0, dp(compact ? 4 : 8));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        hero.addView(copy, split
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.39f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        heroTitleView = new HeroTitleView(this);
        heroTitleView.setCompact(compact);
        copy.addView(heroTitleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        wideQuote = null;
        LinearLayout quoteColumn = copy;
        if (hogwarts && !compact) {
            wideQuote = new LinearLayout(this);
            wideQuote.setOrientation(LinearLayout.VERTICAL);
            copy.addView(wideQuote, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            quoteColumn = wideQuote;
        }
        if (split) {
            quoteColumn = new LinearLayout(this);
            quoteColumn.setOrientation(LinearLayout.VERTICAL);
            quoteColumn.setPadding(dp(12), 0, 0, 0);
            hero.addView(quoteColumn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.61f));
        }
        boolean naruto = "naruto".equals(style);

        heroQuoteView = new TextView(this);
        heroQuoteView.setTextColor(naruto ? Color.parseColor("#d9d7bf") : pal.paper);
        heroQuoteView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 11.5f : 13f);
        heroQuoteView.setTypeface(hogwarts ? theme.getUiMedium() : theme.getUi());
        if (hogwarts) {
            heroQuoteView.setMaxWidth(dp(compact ? 435 : 380));
            heroQuoteView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 10.5f : 11.5f);
        }
        heroQuoteView.setShadowLayer(8f, 0f, 2f, 0xaa000000);
        heroQuoteView.setPadding(0, dp(4), 0, 0);
        quoteColumn.addView(heroQuoteView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        heroAuthorView = new TextView(this);
        heroAuthorView.setTextColor(naruto ? Color.parseColor("#b9cac1") : pal.gold);
        heroAuthorView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 10.5f : 12f);
        heroAuthorView.setTypeface(theme.getUiBold());
        heroAuthorView.setShadowLayer(6f, 0f, 1f, 0x99000000);
        heroAuthorView.setPadding(0, dp(split ? 1 : 2), 0, dp(split ? 2 : compact ? 6 : 10));
        quoteColumn.addView(heroAuthorView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sceneChoiceBtn = new OutlinedGlyphButton(this);
        int pillH = dp(split ? 7 : 10), pillV = dp(split ? 3 : 6);
        sceneChoiceBtn.setPadding(pillH, pillV, pillH, pillV);
        sceneChoiceBtn.setPill(true);
        sceneChoiceBtn.setGlyph(GlyphIconView.Glyph.SCENES);
        sceneChoiceBtn.setContentDescription(theme.strings().scenesTitle);
        sceneChoiceBtn.setOnClickListener(v -> {
            audioController.playUiSound();
            openScenesPanel();
        });
        copy.addView(sceneChoiceBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return hero;
    }

    private LinearLayout createAppSection(boolean compact) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        String style = theme.descriptor().glyphStyle;

        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setClipChildren(false);
        section.setClipToPadding(false);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        int labelStart = sceneChoiceBtn.getPaddingStart() + dp(16) + dp(8);

        // Exact 1:1 original seal alignment per world
        if ("naruto".equals(style)) {
            heading.setPaddingRelative(dp(9), 0, 0, dp(4));
            int sealW = dp(18);
            int sealH = dp(20);

            TextView sealBadge = new TextView(this);
            sealBadge.setText("忍");
            sealBadge.setTextColor(pal.accent);
            sealBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sealBadge.setTypeface(Typeface.SERIF);
            sealBadge.setGravity(Gravity.CENTER);
            sealBadge.setRotation(-6f);
            GradientDrawable sealBg = new GradientDrawable();
            sealBg.setColor(Color.TRANSPARENT);
            sealBg.setStroke(dp(1), Color.argb(95, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
            sealBg.setCornerRadius(dp(3));
            sealBadge.setBackground(sealBg);
            LinearLayout.LayoutParams sealLp = new LinearLayout.LayoutParams(sealW, sealH);
            sealLp.setMarginEnd(labelStart - heading.getPaddingStart() - sealW);
            heading.addView(sealBadge, sealLp);
        } else if ("ghibli".equals(style)) {
            heading.setPaddingRelative(dp(9), 0, 0, dp(4));
            int sealSize = dp(18);

            FrameLayout sealWrap = new FrameLayout(this);
            GradientDrawable sealBg = new GradientDrawable();
            sealBg.setColor(Color.argb(90, Color.red(pal.cardBg), Color.green(pal.cardBg), Color.blue(pal.cardBg)));
            sealBg.setStroke(dp(1), Color.argb(110, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
            sealBg.setCornerRadius(dp(6));
            sealWrap.setBackground(sealBg);

            GlyphIconView sealIcon = new GlyphIconView(this);
            sealIcon.setGlyph(GlyphIconView.Glyph.SEAL);
            sealIcon.setIconColor(pal.accent);
            sealWrap.addView(sealIcon, new FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER));
            LinearLayout.LayoutParams sealLp = new LinearLayout.LayoutParams(sealSize, sealSize);
            sealLp.setMarginEnd(labelStart - heading.getPaddingStart() - sealSize);
            heading.addView(sealWrap, sealLp);
        } else if (compact && "hogwarts".equals(style)) {
            heading.setPaddingRelative(dp(4), dp(4), 0, dp(4));
            int sealSize = dp(18);
            GlyphIconView sealIcon = new GlyphIconView(this);
            sealIcon.setGlyph(GlyphIconView.Glyph.SEAL);
            sealIcon.setIconColor(pal.accent);
            LinearLayout.LayoutParams sealLp = new LinearLayout.LayoutParams(sealSize, sealSize);
            sealLp.setMarginEnd(dp(8));
            heading.addView(sealIcon, sealLp);
        } else {
            heading.setPaddingRelative(dp(9), 0, 0, dp(4));
            int sealSize = dp(18);
            GlyphIconView sealIcon = new GlyphIconView(this);
            sealIcon.setGlyph(GlyphIconView.Glyph.SEAL);
            sealIcon.setIconColor(pal.accent);
            LinearLayout.LayoutParams sealLp = new LinearLayout.LayoutParams(sealSize, sealSize);
            sealLp.setMarginEnd(labelStart - heading.getPaddingStart() - sealSize);
            heading.addView(sealIcon, sealLp);
        }

        TextView dockHeading = new TextView(this);
        dockHeading.setText(theme.strings().dockTitle);
        dockHeading.setTypeface(theme.getUiBold());
        dockHeading.setTextColor(pal.paper);
        dockHeading.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 13 : 15);
        dockHeading.setShadowLayer(6f, 0f, 1f, 0x99000000);
        heading.addView(dockHeading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        effectShortcutButton = new EffectShortcutButton(this);
        effectShortcutButton.setOnClickListener(v -> {
            audioController.playUiSound();
            openEffectsPanel();
        });
        heading.addView(effectShortcutButton);

        section.addView(heading);

        // Borderless App Dock
        dockView = new DockView(this);
        dockView.setMotionEnabled(prefs.isMotionEnabled());
        dockView.setOnFocusedIconReady(focusOverlay::invalidate);
        // The pinned library sits outside the scrolling row but shares its flight path.
        focusOverlay.setTargetGroup(dockView);
        dockView.setListener(new DockView.OnDockInteractionListener() {
            @Override
            public void onAppSelected(AppItem app) {
                resetIdleTimer();
                if (focusOverlay != null) focusOverlay.triggerBurst();
                launchAppWithTechnique(app);
            }

            @Override
            public void onAppLongPressed(AppItem app) {
                resetIdleTimer();
                audioController.playUiSound();
                openAppContextMenu(app);
            }

            @Override
            public void onArchiveSelected() {
                resetIdleTimer();
                audioController.playUiSound();
                openLibraryPanel();
            }

            @Override
            public void onCardFocused(View cardView, String packageId, boolean userInitiated) {
                lastFocusedPackageId = packageId;
                resetIdleTimer();
                if (userInitiated) audioController.playFocusSound();
                updateFocusOverlayForView(cardView);
            }
        });
        section.addView(dockView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return section;
    }

    private LinearLayout createFooter(boolean compact) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        boolean hogwarts = "hogwarts".equals(theme.descriptor().glyphStyle);
        footer.setPadding(0, dp(!compact ? 14 : hogwarts ? 2 : 6), 0, dp(compact ? 2 : 4));

        TextView guide = new TextView(this);
        String library = theme.strings().archiveLabel.toLowerCase(java.util.Locale.ROOT);
        guide.setText("↔ обрати  |  ↓ " + library + "  |  OK відкрити  |  "
                + (hogwarts ? "Затиснути OK — дії  |  " : "") + "☰ налаштування");
        guide.setTextColor(hogwarts ? pal.paper : pal.muted);
        guide.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 9 : 10);
        guide.setTypeface(hogwarts ? theme.getUiMedium() : theme.getUi());
        if (hogwarts) guide.setShadowLayer(4f, 0f, 1f, 0xcc000000);
        footer.addView(guide, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        resourceLabel = new TextView(this);
        resourceLabel.setTextColor(pal.paper);
        resourceLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 9 : 10);
        resourceLabel.setTypeface(theme.getUi());
        resourceLabel.setSingleLine(true);
        resourceLabel.setPaddingRelative(dp(8), 0, dp(12), 0);
        resourceLabel.setVisibility(View.GONE);
        footer.addView(resourceLabel);
        resourceMonitor = new LauncherResourceMonitor(resourceLabel, mainHandler);

        TextView signature = new TextView(this);
        signature.setText(theme.strings().footerSignature);
        signature.setTextColor(pal.accent);
        signature.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 9 : 10);
        signature.setTypeface(isNarutoTheme() ? theme.getUi() : theme.getUiBold());
        footer.addView(signature);

        return footer;
    }

    private void wireSpatialNavigation() {
        View firstCard = dockView != null ? dockView.getFirstPreferredFocusTarget() : null;
        View archiveCard = dockView != null ? dockView.getArchiveCard() : null;
        if (sceneChoiceBtn != null && sceneChoiceBtn.getId() == View.NO_ID) sceneChoiceBtn.setId(View.generateViewId());
        if (gameButton != null && gameButton.getId() == View.NO_ID) gameButton.setId(View.generateViewId());
        if (settingsButton != null && settingsButton.getId() == View.NO_ID) settingsButton.setId(View.generateViewId());
        if (effectShortcutButton != null && effectShortcutButton.getId() == View.NO_ID) effectShortcutButton.setId(View.generateViewId());
        if (firstCard != null && firstCard.getId() == View.NO_ID) firstCard.setId(View.generateViewId());
        if (archiveCard != null && archiveCard.getId() == View.NO_ID) archiveCard.setId(View.generateViewId());

        if (sceneChoiceBtn != null) {
            sceneChoiceBtn.setNextFocusLeftId(sceneChoiceBtn.getId());
            if (firstCard != null) {
                sceneChoiceBtn.setNextFocusDownId(firstCard.getId());
            }
            if (gameButton != null) {
                sceneChoiceBtn.setNextFocusUpId(gameButton.getId());
                gameButton.setNextFocusLeftId(sceneChoiceBtn.getId());
            }
            if (effectShortcutButton != null) {
                sceneChoiceBtn.setNextFocusRightId(effectShortcutButton.getId());
                effectShortcutButton.setNextFocusLeftId(sceneChoiceBtn.getId());
                effectShortcutButton.setNextFocusRightId(effectShortcutButton.getId());
                View rightDownTarget = archiveCard != null ? archiveCard : firstCard;
                if (rightDownTarget != null) effectShortcutButton.setNextFocusDownId(rightDownTarget.getId());
                if (settingsButton != null) effectShortcutButton.setNextFocusUpId(settingsButton.getId());
            }
        }
        if (dockView != null && sceneChoiceBtn != null && effectShortcutButton != null) {
            dockView.wireUpNavigation(sceneChoiceBtn.getId(), effectShortcutButton.getId());
        }
        if (gameButton != null && settingsButton != null) {
            gameButton.setNextFocusUpId(gameButton.getId());
            gameButton.setNextFocusRightId(settingsButton.getId());
            settingsButton.setNextFocusLeftId(gameButton.getId());
            settingsButton.setNextFocusRightId(settingsButton.getId());
            settingsButton.setNextFocusUpId(settingsButton.getId());
            if (effectShortcutButton != null) {
                gameButton.setNextFocusDownId(effectShortcutButton.getId());
                settingsButton.setNextFocusDownId(effectShortcutButton.getId());
            }
        }
        if (homeBrandButton != null && sceneChoiceBtn != null && gameButton != null) {
            sceneChoiceBtn.setNextFocusUpId(homeBrandButton.getId());
            homeBrandButton.setNextFocusDownId(sceneChoiceBtn.getId());
            homeBrandButton.setNextFocusRightId(gameButton.getId());
            gameButton.setNextFocusLeftId(homeBrandButton.getId());
            effectShortcutButton.setNextFocusUpId(gameButton.getId());
        }
    }

    private void bindInitialState() {
        applyScene(CatalogData.findScene(prefs.getScene()));
        applyTechnique(CatalogData.findTechnique(prefs.getTechnique()));
        dockView.setApps(appManager.getDockApps());
        wireSpatialNavigation();
        if (resourceMonitor != null) resourceMonitor.setActive(prefs.shouldShowResources());

        if (ThemeManager.BUILTIN_THEME_ID.equals(prefs.getActiveThemeId()) && !prefs.isStoreHintSeen()) {
            prefs.setStoreHintSeen(true);
            String hint = ActiveTheme.current().strings().storePromoHint;
            if (hint != null && !hint.isEmpty()) toastOverlay.show(hint);
        }
    }

    private void onAppsInventoryReady() {
        if (isFinishing() || isDestroyed()) return;
        boolean firstRealLoad = !initialInventoryLoaded;
        initialInventoryLoaded = true;
        if (firstRealLoad && !hasHomeControlFocus()) {
            coldHomePendingFocus = true;
            lastFocusedPackageId = null;
        }
        dockView.setApps(appManager.getDockApps());
        wireSpatialNavigation();
        View openPanel = (isAnyPanelVisible() && panelContainer.getChildCount() > 0)
                ? panelContainer.getChildAt(0) : null;
        if (libraryPanel != null) {
            View focused = libraryPanel.findFocus();
            String focusedPackage = focused != null && focused.getTag() instanceof String id ? id : null;
            libraryPanel.rebuild();
            if (openPanel == libraryPanel && !libraryPanel.focusPackage(focusedPackage)) libraryPanel.focusInitial();
        }
        if (orderPanel != null) {
            orderPanel.rebuild(null);
            if (openPanel == orderPanel) orderPanel.focusInitial();
        }

        if (!isAnyPanelVisible() && ambientOverlay.getVisibility() != View.VISIBLE) {
            dockView.post(() -> {
                if (resizedDockPackage != null || !hasHomeControlFocus()) restoreHomeFocus();
            });
        }
    }

    private boolean hasHomeControlFocus() {
        View focused = getCurrentFocus();
        return !coldHomePendingFocus && isDescendantOf(focused, homeShell) && !isDescendantOf(focused, dockView);
    }

    private void restoreHomeFocus() {
        if (isAnyPanelVisible() || ambientOverlay.getVisibility() == View.VISIBLE) return;
        View target = null;
        // A default top-bar focus may arrive before the real inventory. Consume the
        // saved package only once its card can be resolved against that inventory.
        if (resizedDockPackage != null) {
            if (!initialInventoryLoaded) return;
            target = dockView.getCardForPackage(resizedDockPackage);
            resizedDockPackage = null;
        } else if (!coldHomePendingFocus && lastFocusedPackageId != null) {
            target = dockView.getCardForPackage(lastFocusedPackageId);
        }
        if (target == null) {
            target = dockView.getFirstPreferredFocusTarget();
        }
        if (target != null) {
            if (coldHomePendingFocus) target.requestFocusFromTouch();
            if (target.requestFocus()) {
                coldHomePendingFocus = false;
                updateFocusOverlayForView(target);
            }
        }
    }

    private void updateFocusOverlayForView(View target) {
        if (target == null || isAnyPanelVisible() || ambientOverlay.getVisibility() == View.VISIBLE) {
            focusOverlay.clearTarget();
            return;
        }
        target.post(() -> {
            if (!target.hasFocus() || isAnyPanelVisible() || ambientOverlay.getVisibility() == View.VISIBLE) return;
            focusOverlay.setTargetView(target);
        });
    }

    private void applyScene(Scene scene) {
        if (scene == null) return;
        backgroundView.setScene(scene);
        heroTitleView.setTitle(scene.getHeroTitle());
        if (sceneChoiceBtn != null) sceneChoiceBtn.setText(scene.getTitle());

        Quote quote = CatalogData.findQuoteForScene(scene.getId());
        if (quote != null && quote.getText() != null && !quote.getText().isEmpty()) {
            heroQuoteView.setText("«" + quote.getText() + "»");
            heroQuoteView.setVisibility(View.VISIBLE);
            if (quote.getAuthor() != null && !quote.getAuthor().isEmpty()) {
                boolean hogwarts = "hogwarts".equals(ActiveTheme.current().descriptor().glyphStyle);
                heroAuthorView.setText(hogwarts ? "— " + quote.getAuthor() : quote.getAuthor());
                heroAuthorView.setVisibility(View.VISIBLE);
            } else {
                heroAuthorView.setVisibility(View.GONE);
            }
        } else {
            String desc = scene.getHeroDesc() != null ? scene.getHeroDesc().replace("<br/>", "\n").replace("<br>", "\n") : "";
            heroQuoteView.setText(desc);
            heroQuoteView.setVisibility(desc.isEmpty() ? View.GONE : View.VISIBLE);
            heroAuthorView.setVisibility(View.GONE);
        }
    }

    private void applyTechnique(Technique tech) {
        if (tech == null) return;
        focusOverlay.setEffectId(tech.getId());
        if (!isEffectsPanelOpen()) {
            focusOverlay.trimMemoryToCurrentEffect();
        }
        syncFocusOverlayZOrder(tech.getId());
        boolean owl = "owl_post".equals(tech.getId());
        dockView.setPerchedOwl(owl);
        LinearLayout.LayoutParams dock = (LinearLayout.LayoutParams) dockView.getLayoutParams();
        int clearance = owl && "hogwarts".equals(ActiveTheme.current().descriptor().glyphStyle)
                ? dp(compactHome ? 44 : 70) : 0;
        if (wideQuote != null) arrangeOwlQuote(owl);
        if (dock.topMargin != clearance) {
            dock.topMargin = clearance;
            dockView.setLayoutParams(dock);
        }
        effectShortcutButton.setTechnique(tech.getName(), tech.getAccentColor());
    }

    // Move only the quote, preserving focus and the existing scene button when switching spells.
    private void arrangeOwlQuote(boolean besideTitle) {
        LinearLayout copy = (LinearLayout) heroTitleView.getParent();
        LinearLayout hero = (LinearLayout) copy.getParent();
        if ((wideQuote.getParent() == hero) == besideTitle) return;
        ((LinearLayout) wideQuote.getParent()).removeView(wideQuote);
        hero.setOrientation(besideTitle ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        hero.setGravity(besideTitle ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM);
        int wrap = ViewGroup.LayoutParams.WRAP_CONTENT;
        int fill = ViewGroup.LayoutParams.MATCH_PARENT;
        if (besideTitle) {
            copy.setLayoutParams(new LinearLayout.LayoutParams(0, fill, 0.46f));
            hero.addView(wideQuote, new LinearLayout.LayoutParams(0, wrap, 0.54f));
        } else {
            copy.setLayoutParams(new LinearLayout.LayoutParams(fill, fill));
            copy.addView(wideQuote, 1, new LinearLayout.LayoutParams(wrap, wrap));
        }
    }

    private boolean isEffectsPanelOpen() {
        return isAnyPanelVisible() && effectsPanel != null
                && panelContainer.getChildCount() > 0 && panelContainer.getChildAt(0) == effectsPanel;
    }

    private void syncFocusOverlayZOrder(String effectId) {
        if (rootContainer == null || focusOverlay == null || homeShell == null) return;
        boolean above = focusOverlay.getDriver() != null && focusOverlay.getDriver().isElevatedAboveDock(effectId);
        int focusIdx = rootContainer.indexOfChild(focusOverlay);
        int shellIdx = rootContainer.indexOfChild(homeShell);
        if (focusIdx < 0 || shellIdx < 0) return;
        if (above && focusIdx < shellIdx) {
            rootContainer.removeView(focusOverlay);
            rootContainer.addView(focusOverlay, rootContainer.indexOfChild(homeShell) + 1);
        } else if (!above && focusIdx > shellIdx) {
            rootContainer.removeView(focusOverlay);
            rootContainer.addView(focusOverlay, rootContainer.indexOfChild(homeShell));
        }
    }

    private void rotateToNextScene() {
        mainHandler.removeCallbacks(sceneRotationRunnable);
        int rot = prefs.getRotationSeconds();
        if (rot <= 0) return;
        List<Scene> scenes = CatalogData.getScenes();
        if (scenes.size() > 1 && (!isNarutoTheme()
                || (!isAnyPanelVisible() && ambientOverlay.getVisibility() != View.VISIBLE))) {
            String cur = prefs.getScene();
            int idx = 0;
            for (int i = 0; i < scenes.size(); i++) {
                if (scenes.get(i).getId().equals(cur)) { idx = i; break; }
            }
            Scene next = scenes.get((idx + 1) % scenes.size());
            prefs.setScene(next.getId());
            applyScene(next);
        }
        mainHandler.postDelayed(sceneRotationRunnable, rot * 1000L);
    }

    private void scheduleSceneRotation() {
        mainHandler.removeCallbacks(sceneRotationRunnable);
        int rot = prefs.getRotationSeconds();
        if (rot > 0 && CatalogData.getScenes().size() > 1) {
            mainHandler.postDelayed(sceneRotationRunnable, rot * 1000L);
        }
    }

    private void resetIdleTimer() {
        mainHandler.removeCallbacks(idleAmbientRunnable);
        int idle = prefs.getIdleSeconds();
        if (idle > 0 && ambientOverlay.getVisibility() != View.VISIBLE) {
            mainHandler.postDelayed(idleAmbientRunnable, idle * 1000L);
        }
    }

    private void enterAmbientMode() {
        closeAllPanels();
        homeShell.setVisibility(View.INVISIBLE);
        focusOverlay.clearTarget();
        ambientOverlay.showForScene(CatalogData.findScene(prefs.getScene()));
    }

    private boolean isNarutoTheme() {
        return "naruto".equals(ActiveTheme.current().descriptor().id);
    }

    private void enterAmbientAfterIdle() {
        if (isAnyPanelVisible() || homeSetup.isPromptShowing() || updateController.isShowing()) {
            resetIdleTimer();
        } else {
            enterAmbientMode();
        }
    }

    private void exitAmbientMode() {
        if (ambientOverlay != null) ambientOverlay.hideQuietly();
        homeShell.setVisibility(View.VISIBLE);
        resetIdleTimer();
        resizeHomeIfReady();
        dockView.post(this::restoreHomeFocus);
        if (themeAutoUpdateController != null) themeAutoUpdateController.onHomeAvailable();
    }

    private boolean isAnyPanelVisible() {
        return panelContainer != null && panelContainer.getVisibility() == View.VISIBLE;
    }

    private boolean isPanelOpen(View panel) {
        return panel != null && isAnyPanelVisible()
                && panelContainer.getChildCount() > 0 && panelContainer.getChildAt(0) == panel;
    }

    private void showPanel(View panel) {
        if (panel != themeStorePanel && isPanelOpen(themeStorePanel)) {
            themeStorePanel.cancelActiveOperation();
        }
        if (panel != effectsPanel) settingsEffectsOpener = null;
        if (!isAnyPanelVisible()) {
            homePanelOpener = homeShell.findFocus();
        }
        panelContainer.removeAllViews();
        panelContainer.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panelContainer.setVisibility(View.VISIBLE);
        if (homeShell != null) homeShell.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        focusOverlay.clearTarget();
        backgroundView.setDecorPaused(true);
    }

    private void closeAllPanels() {
        closeAllPanels(true);
    }

    private void closeAllPanels(boolean offerUpdate) {
        libraryContextPackage = null;
        boolean wasEffectsOpen = isEffectsPanelOpen();
        View opener = wasEffectsOpen ? homePanelOpener : null;
        homePanelOpener = null;
        settingsEffectsOpener = null;
        boolean wasStoreOpen = isPanelOpen(themeStorePanel);
        if (wasStoreOpen) {
            themeStorePanel.cancelActiveOperation();
        }
        if (audioController != null) {
            audioController.stopTechniquePreview();
            audioController.stopRunnerSounds();
        }
        if (runnerView != null) {
            runnerView.release();
            runnerView = null;
        }
        panelContainer.removeAllViews();
        panelContainer.setVisibility(View.GONE);
        if (homeShell != null) homeShell.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (wasEffectsOpen && focusOverlay != null) {
            focusOverlay.trimMemoryToCurrentEffect();
        }
        backgroundView.setDecorPaused(false);
        dockView.post(() -> {
            if (isAnyPanelVisible() || ambientOverlay.getVisibility() == View.VISIBLE) return;
            resizeHomeIfReady();
            if (resizingHome) return;
            if (opener != null && opener.isAttachedToWindow() && opener.requestFocus()) {
                coldHomePendingFocus = false;
                return;
            }
            restoreHomeFocus();
        });
        if (offerUpdate && updateController != null) updateController.onHomeAvailable();
        if (themeAutoUpdateController != null) themeAutoUpdateController.onHomeAvailable();
    }

    private void openRunnerGame() {
        closeAllPanels();
        audioController.prepareRunnerSounds();
        runnerView = new ThemeRunnerView(this, prefs, ActiveTheme.current().descriptor().runnerConfig);
        runnerView.setSoundCallbacks(audioController::playRunnerSound, audioController::stopRunnerSounds);
        runnerView.setOnExitListener(this::closeAllPanels);
        showPanel(runnerView);
        runnerView.requestFocus();
    }

    private void openThemeStorePanel() {
        if (toastOverlay != null) toastOverlay.clear();
        if (themeAutoUpdateController != null) themeAutoUpdateController.cancel();
        if (themeStorePanel == null) {
            themeStorePanel = new ThemeStorePanel(this);
            themeStorePanel.setListener(new ThemeStorePanel.OnThemeStoreListener() {
                @Override public void onThemeActivated(String themeId) {
                    switchThemeAndRecreate(themeId);
                }
                @Override public void onThemeDeleted(String themeId, boolean wasActive) {
                    toastOverlay.show("Тему видалено");
                    if (wasActive) switchThemeAndRecreate(ThemeManager.BUILTIN_THEME_ID);
                }
                @Override public void onImportZipRequested() { launchZipImportPicker(); }
                @Override public void onCoreUpdateRequested() { updateController.checkManually(); }
                @Override public void onToastMessage(String message) { toastOverlay.show(message); }
                @Override public void onCloseRequested() { dismissThemeStorePanel(); }
            });
        } else {
            themeStorePanel.rebuild();
        }
        showPanel(themeStorePanel);
        themeStorePanel.refreshCatalogSilently();
        themeStorePanel.focusInitial();
    }

    private void dismissThemeStorePanel() {
        if (settingsPanel == null) {
            closeAllPanels();
            return;
        }
        showPanel(settingsPanel);
        settingsPanel.focusThemeStoreRow();
    }

    private void launchZipImportPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        try {
            startActivityForResult(intent, REQUEST_IMPORT_THEME_ZIP);
        } catch (ActivityNotFoundException | SecurityException e) {
            toastOverlay.show("Файловий менеджер недоступний на цьому TV.");
        }
    }

    private static final long MAX_IMPORT_ZIP_BYTES = 80L * 1024L * 1024L;

    private void importThemeZipFromUri(Uri uri) {
        if (uri == null) return;
        toastOverlay.show("Імпорт паку теми…");
        importExecutor.execute(() -> {
            File tmp = new File(getCacheDir(), "import-theme-" + System.nanoTime() + ".zip");
            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(tmp)) {
                if (in == null) throw new java.io.IOException("Не вдалося прочитати файл.");
                byte[] buf = new byte[32768];
                long copied = 0L;
                int n;
                while ((n = in.read(buf)) != -1) {
                    copied += n;
                    if (copied > MAX_IMPORT_ZIP_BYTES) {
                        throw new java.io.IOException("Архів перевищує ліміт 80 МБ.");
                    }
                    out.write(buf, 0, n);
                }
            } catch (Exception e) {
                tmp.delete();
                mainHandler.post(() -> toastOverlay.show("Помилка читання .zip: " + e.getMessage()));
                return;
            }
            try {
                ThemeDescriptor installed = ThemeInstaller.installFromZipFile(this, tmp, null);
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (installed.id.equals(ActiveTheme.current().descriptor().id)) {
                        switchThemeAndRecreate(installed.id);
                        return;
                    }
                    if (themeStorePanel != null) themeStorePanel.onInstalledPackChanged(installed.id);
                    toastOverlay.show("Імпортовано тему «" + installed.name + "»");
                });
            } catch (Exception e) {
                mainHandler.post(() -> toastOverlay.show("Некоректний пак теми: " + e.getMessage()));
            } finally {
                tmp.delete();
            }
        });
    }

    private void openScenesPanel() {
        if (scenesPanel == null) {
            scenesPanel = new ScenesPanel(this, prefs);
            scenesPanel.setListener(new ScenesPanel.OnSceneSelectedListener() {
                @Override public void onSceneSelected(Scene scene) {
                    applyScene(scene);
                    closeAllPanels();
                    scheduleSceneRotation();
                    audioController.playUiSound();
                }
                @Override public void onCloseRequested() { closeAllPanels(); }
            });
        } else {
            scenesPanel.rebuild(prefs.getScene());
        }
        showPanel(scenesPanel);
        scenesPanel.focusInitial();
    }

    private void openEffectsPanel() {
        openEffectsPanel(null);
    }

    private void openEffectsPanel(View settingsOpener) {
        settingsEffectsOpener = settingsOpener;
        if (effectsPanel == null) {
            effectsPanel = new EffectsPanel(this, prefs, focusOverlay.getDriver());
            effectsPanel.setListener(new EffectsPanel.OnEffectSelectedListener() {
                @Override public void onEffectSelected(Technique technique) {
                    applyTechnique(technique);
                    homePanelOpener = null;
                    lastFocusedPackageId = null;
                    coldHomePendingFocus = true;
                    closeAllPanels(false);
                    restoreHomeFocus();
                    focusOverlay.triggerBurst();
                    audioController.playTechniqueSelectionSound(technique.getId());
                }
                @Override public void onCloseRequested() { dismissEffectsPanel(); }
            });
        } else {
            effectsPanel.rebuild(prefs.getTechnique());
        }
        showPanel(effectsPanel);
        effectsPanel.focusInitial();
    }

    private void dismissEffectsPanel() {
        View opener = settingsEffectsOpener;
        if (opener == null) {
            closeAllPanels();
            return;
        }
        audioController.stopTechniquePreview();
        showPanel(settingsPanel);
        focusOverlay.trimMemoryToCurrentEffect();
        if (!opener.requestFocus()) settingsPanel.focusInitial();
    }

    private void openLibraryPanel() {
        openLibraryPanel(null);
    }

    private void launchAppWithTechnique(AppItem app) {
        String techniqueId = prefs.getTechnique();
        Technique technique = CatalogData.findTechnique(techniqueId);
        if (audioController.launchWithTechnique(techniqueId, () -> {
            toastOverlay.clear();
            appManager.launchApp(app.getPackageName());
        }) && audioController.isLaunching()) {
            toastOverlay.show(getString(R.string.app_launch_waiting, technique == null ? app.getName() : technique.getName()),
                    AudioController.LAUNCH_TIMEOUT_MS);
        }
    }

    private void openLibraryPanel(String focusedPackage) {
        libraryContextPackage = null;
        if (libraryPanel == null) {
            libraryPanel = new LibraryPanel(this, appManager);
            libraryPanel.setListener(new LibraryPanel.OnLibraryActionListener() {
                @Override public void onAppLaunched(AppItem app) {
                    launchAppWithTechnique(app);
                }
                @Override public void onAppContextMenu(AppItem app) { openAppContextMenu(app); }
                @Override public void onOrderRequested() { openOrderPanel(); }
                @Override public void onFocusSound() { audioController.playFocusSound(); }
                @Override public void onCloseRequested() { closeAllPanels(); }
            });
        } else {
            libraryPanel.rebuild();
        }
        libraryPanel.configureEffect(prefs.getTechnique(), prefs.isMotionEnabled());
        showPanel(libraryPanel);
        if (!libraryPanel.focusPackage(focusedPackage)) libraryPanel.focusInitial();
    }

    private void openOrderPanel() {
        libraryContextPackage = null;
        if (orderPanel == null) {
            orderPanel = new OrderPanel(this, appManager);
            orderPanel.setListener(new OrderPanel.OnOrderChangedListener() {
                @Override public void onOrderChanged() {
                    dockView.setApps(appManager.getDockApps());
                    wireSpatialNavigation();
                    if (libraryPanel != null) libraryPanel.rebuild();
                }
                @Override public void onCloseRequested() { closeAllPanels(); }
                @Override public void onBackToLibraryRequested() { openLibraryPanel(); }
            });
        } else {
            orderPanel.rebuild(null);
        }
        showPanel(orderPanel);
        orderPanel.focusInitial();
    }

    private void openAppContextMenu(AppItem app) {
        boolean fromLibrary = isPanelOpen(libraryPanel);
        libraryContextPackage = fromLibrary ? app.getPackageName() : null;
        if (contextMenuPanel == null) {
            contextMenuPanel = new AppContextMenuPanel(this);
            contextMenuPanel.setListener(new AppContextMenuPanel.OnContextActionListener() {
                @Override public void onOpenApp(AppItem item) {
                    closeAppContextMenu();
                    launchAppWithTechnique(item);
                }
                @Override public void onTogglePin(AppItem item) {
                    boolean pinned = appManager.togglePin(item.getPackageName());
                    dockView.setApps(appManager.getDockApps());
                    wireSpatialNavigation();
                    int message = R.string.app_unpinned;
                    if (pinned) {
                        message = dockView.getCardForPackage(item.getPackageName()) != null
                                ? R.string.app_pinned_to_home : R.string.app_pinned_to_archive;
                    }
                    toastOverlay.show(getString(message));
                    closeAppContextMenu();
                }
                @Override public void onOpenOrder() { openOrderPanel(); }
                @Override public void onCloseRequested() { closeAppContextMenu(); }
                @Override public void onMove(AppItem item, int direction) {
                    if (appManager.moveFavorite(item.getPackageName(), direction)) {
                        dockView.setApps(appManager.getDockApps());
                        wireSpatialNavigation();
                        lastFocusedPackageId = item.getPackageName();
                        audioController.playUiSound();
                    }
                    closeAppContextMenu();
                }
                @Override public void onAppInfo(AppItem item) {
                    closeAppContextMenu();
                    Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    intent.setData(android.net.Uri.fromParts("package", item.getPackageName(), null));
                    try {
                        startActivity(intent);
                    } catch (android.content.ActivityNotFoundException | SecurityException e) {
                        toastOverlay.show("Не вдалося відкрити налаштування");
                    }
                }
            });
        }
        List<AppItem> apps = appManager.getDockApps();
        int position = -1;
        if (!fromLibrary) {
            for (int i = 0; i < apps.size(); i++) {
                if (app.getPackageName().equals(apps.get(i).getPackageName())) {
                    position = i;
                    break;
                }
            }
        }
        contextMenuPanel.bind(app, position, apps.size());
        showPanel(contextMenuPanel);
        contextMenuPanel.focusInitial();
    }

    private void closeAppContextMenu() {
        if (libraryContextPackage != null) openLibraryPanel(libraryContextPackage);
        else closeAllPanels();
    }

    private void openSettingsPanel() {
        libraryContextPackage = null;
        if (settingsPanel == null) {
            settingsPanel = new SettingsPanel(this, prefs, audioController);
            settingsPanel.setListener(new SettingsPanel.OnSettingsActionListener() {
                @Override public void onThemeStoreRequested() { openThemeStorePanel(); }
                @Override public void onEffectsRequested(View opener) { openEffectsPanel(opener); }
                @Override public void onAmbientRequested() { enterAmbientMode(); }
                @Override public void onMotionChanged(boolean enabled) {
                    backgroundView.setMotionEnabled(enabled);
                    focusOverlay.setMotionEnabled(enabled);
                    dockView.setMotionEnabled(enabled);
                }
                @Override public void onRotationChanged(int seconds) { scheduleSceneRotation(); }
                @Override public void onIdleChanged(int seconds) { resetIdleTimer(); }
                @Override public void onSystemSettingsRequested(String target) { appManager.openSettings(target); }
                @Override public void onHomeScreenRequested() { homeSetup.openSelection(); }
                @Override public void onUpdatesRequested() { updateController.checkManually(); }
                @Override public void onAboutRequested() {
                    new android.app.AlertDialog.Builder(MainActivity.this)
                            .setTitle("Коноха · Воля вогню")
                            .setMessage("Фанатська тема Okti TV від Oktirus. Шпалери Конохи, техніки навігації "
                                    + "та «Ліс Конохи» з Наруто й Гамабунтою.\n\n"
                                    + "Музика Naruto OST · MUSASHI PROJECT. Права на Naruto належать їхнім власникам.")
                            .setPositiveButton("Зрозуміло", null)
                            .show();
                }
                @Override public void onRefreshAppsRequested() {
                    appManager.reloadAppsAsync(MainActivity.this::onAppsInventoryReady);
                    toastOverlay.show("Список застосунків оновлено");
                }
                @Override public void onResourcesChanged(boolean enabled) {
                    if (resourceMonitor != null) resourceMonitor.setActive(enabled);
                }
                @Override public void onCloseRequested() { closeAllPanels(); }
            });
        }
        settingsPanel.refreshState();
        settingsPanel.updateHomeStatus(homeSetup.isDefaultHome());
        settingsPanel.updateAvailableVersion(pendingAvailableUpdate);
        showPanel(settingsPanel);
        settingsPanel.focusInitial();
    }

    /** Cleanly pauses audio/loops, activates themeId, and recreates Activity (bitmaps recycle safely in onDestroy). */
    public void switchThemeAndRecreate(String themeId) {
        if (audioController != null) {
            audioController.stopTechniquePreview();
            audioController.stopMusic();
        }
        if (backgroundView != null) backgroundView.pause();
        if (focusOverlay != null) focusOverlay.pause();
        ThemeManager.loadAndActivate(this, themeId);
        recreate();
    }

    private void releaseRuntimeResources() {
        mainHandler.removeCallbacksAndMessages(null);
        if (rootContainer != null && globalFocusListener != null) {
            rootContainer.getViewTreeObserver().removeOnGlobalFocusChangeListener(globalFocusListener);
            globalFocusListener = null;
        }
        if (brandLogoView != null) {
            brandLogoView.setImageDrawable(null);
            brandLogoView = null;
        }
        if (brandLogoBitmap != null && !brandLogoBitmap.isRecycled()) {
            brandLogoBitmap.recycle();
            brandLogoBitmap = null;
        }
        if (resourceMonitor != null) resourceMonitor.close();
        if (toastOverlay != null) toastOverlay.clear();
        if (backgroundView != null) backgroundView.release();
        if (focusOverlay != null) focusOverlay.release();
        if (dockView != null) dockView.release();
        if (scenesPanel != null) scenesPanel.release();
        if (effectsPanel != null) effectsPanel.release();
        if (libraryPanel != null) libraryPanel.release();
        if (themeStorePanel != null) themeStorePanel.release();
        if (runnerView != null) { runnerView.release(); runnerView = null; }
        importExecutor.shutdownNow();
        if (audioController != null) audioController.release();
        if (appManager != null) appManager.release();
        if (updateController != null) updateController.close();
        if (themeAutoUpdateController != null) themeAutoUpdateController.close();
        if (homeSetup != null) homeSetup.close();
    }

    private int dp(int value) {
        return ActiveTheme.dp(this, value);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)) {
            updateController.cancel();
            audioController.cancelPendingLaunch();
            toastOverlay.clear();
            homePanelOpener = null;
            resizedDockPackage = null;
            lastFocusedPackageId = null;
            coldHomePendingFocus = true;
            closeAllPanels();
            if (ambientOverlay.getVisibility() == View.VISIBLE) exitAmbientMode();
            restoreHomeFocus();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (homeSetup != null) homeSetup.onResume();
        if (updateController != null) updateController.onResume();
        if (themeAutoUpdateController != null) {
            themeAutoUpdateController.checkAutomatically();
        }
        if (backgroundView != null) backgroundView.resume();
        if (focusOverlay != null) focusOverlay.resume();
        if (libraryPanel != null) libraryPanel.resumeEffects();
        if (runnerView != null) runnerView.onResumeLifecycle();
        if (ambientOverlay != null && ambientOverlay.getVisibility() == View.VISIBLE) ambientOverlay.resume();
        if (audioController != null) audioController.resumeMusic();
        if (resourceMonitor != null && prefs.shouldShowResources()) resourceMonitor.setActive(true);
        mainHandler.removeCallbacks(clockTick);
        mainHandler.post(clockTick);
        scheduleSceneRotation();
        resetIdleTimer();
        if (!isAnyPanelVisible() && (ambientOverlay == null || ambientOverlay.getVisibility() != View.VISIBLE)) {
            View cur = getCurrentFocus();
            if (cur == null || !isDescendantOf(cur, homeShell)) {
                dockView.post(this::restoreHomeFocus);
            }
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (updateController != null) updateController.onPause();
        super.onPause();
        mainHandler.removeCallbacks(clockTick);
        mainHandler.removeCallbacks(sceneRotationRunnable);
        mainHandler.removeCallbacks(idleAmbientRunnable);
        if (backgroundView != null) backgroundView.pause();
        if (focusOverlay != null) focusOverlay.pause();
        if (libraryPanel != null) libraryPanel.pauseEffects();
        if (runnerView != null) runnerView.onPauseLifecycle();
        if (ambientOverlay != null) ambientOverlay.pause();
        if (audioController != null) {
            if (audioController.cancelPendingLaunch()) toastOverlay.clear();
            audioController.pauseMusic();
        }
        if (resourceMonitor != null) resourceMonitor.setActive(false);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) TVKeyHelper.cancelPendingPress(getCurrentFocus());
        if (hasFocus) {
            if (themeAutoUpdateController != null) themeAutoUpdateController.onHomeAvailable();
            applyImmersiveFullscreen();
            if (homeSetup != null) {
                homeSetup.onWindowFocus();
                homeSetup.showFirstRunPrompt();
            }
            if (updateController != null) updateController.onHomeAvailable();
            if (!isAnyPanelVisible() && (ambientOverlay == null || ambientOverlay.getVisibility() != View.VISIBLE)) {
                View cur = getCurrentFocus();
                if (cur == null || !isDescendantOf(cur, homeShell)) {
                    dockView.post(this::restoreHomeFocus);
                }
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_IMPORT_THEME_ZIP && resultCode == RESULT_OK && data != null) {
            importThemeZipFromUri(data.getData());
            return;
        }
        if (homeSetup != null) homeSetup.onActivityResult(requestCode);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (resizingHome) outState.putString(RESIZED_DOCK_PACKAGE, lastFocusedPackageId);
        if (homeSetup != null) homeSetup.saveState(outState);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            if (backgroundView != null) backgroundView.clearCache();
            if (focusOverlay != null) focusOverlay.clearCache();
            if (scenesPanel != null && !isAnyPanelVisible()) scenesPanel.clearCache();
            if (libraryPanel != null) {
                libraryPanel.clearEffectCache();
                if (!isAnyPanelVisible()) libraryPanel.clearCache();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (audioController != null && audioController.cancelPendingLaunch()) {
            toastOverlay.clear();
            updateController.onHomeAvailable();
            if (themeAutoUpdateController != null) themeAutoUpdateController.onHomeAvailable();
            return;
        }
        if (ambientOverlay != null && ambientOverlay.getVisibility() == View.VISIBLE) {
            exitAmbientMode();
            return;
        }
        if (isAnyPanelVisible()) {
            if (isEffectsPanelOpen()) {
                dismissEffectsPanel();
                return;
            }
            if (isPanelOpen(contextMenuPanel)) {
                closeAppContextMenu();
                return;
            }
            if (isPanelOpen(themeStorePanel)) {
                dismissThemeStorePanel();
                return;
            }
            if (isPanelOpen(settingsPanel) && settingsPanel.goBackToMainMenu()) {
                return;
            }
            closeAllPanels();
            return;
        }
        if (homeBrandButton != null) homeBrandButton.requestFocus();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                resetIdleTimer();
                onBackPressed();
            }
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            resetIdleTimer();
            if (keyCode == KeyEvent.KEYCODE_MENU) {
                if (event.getRepeatCount() != 0) return true;
                if (isPanelOpen(contextMenuPanel)) {
                    closeAppContextMenu();
                    return true;
                }
                if (ambientOverlay != null && ambientOverlay.getVisibility() == View.VISIBLE) {
                    exitAmbientMode();
                    return true;
                }
                if (isPanelOpen(runnerView)) {
                    return super.dispatchKeyEvent(event);
                }
                if (isPanelOpen(settingsPanel)) {
                    closeAllPanels();
                } else {
                    audioController.playUiSound();
                    openSettingsPanel();
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {
        releaseRuntimeResources();
        super.onDestroy();
    }
}
