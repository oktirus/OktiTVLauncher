package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListPopupWindow;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import ua.oktirus.tv.okti.audio.AudioController;
import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.HighlightSound;
import ua.oktirus.tv.okti.model.MusicTrack;
import ua.oktirus.tv.okti.model.Technique;
import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;
import ua.oktirus.tv.okti.views.OktiSeekBar;
import ua.oktirus.tv.okti.views.OktiSwitch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Grouped TV-friendly Settings panel (cherry-picked from Ghibli v1.1.1)
 * with dedicated "Оформлення та теми" group, Theme Store entry point,
 * music crossfade rotation, and optional CPU/RAM monitor toggle.
 */
public class SettingsPanel extends FrameLayout {
    public interface OnSettingsActionListener {
        void onThemeStoreRequested();
        void onEffectsRequested(View opener);
        void onAmbientRequested();
        void onMotionChanged(boolean enabled);
        void onRotationChanged(int seconds);
        void onIdleChanged(int seconds);
        void onSystemSettingsRequested(String target);
        void onHomeScreenRequested();
        void onHomeRedirectRequested();
        void onUpdatesRequested();
        void onRefreshAppsRequested();
        void onResourcesChanged(boolean enabled);
        void onCloseRequested();
        default void onAboutRequested() {}
    }

    private final PreferencesManager prefs;
    private final AudioController audioController;
    private final SideSheetContainer sheetContainer;
    private final ScrollView scrollView;
    private final LinearLayout mainMenu;
    private final boolean konoha;
    private final String mainTitle;
    private LinearLayout audioPage;
    private LinearLayout activePage;
    private View openedGroupButton;
    private View themeStoreRow;

    private TextView effectsValueText;
    private TextView audioGroupValueText;
    private TextView homeScreenValueText;
    private TextView homeRedirectValueText;
    private TextView updateValueText;
    private TextView musicCountdown;
    private TextView techniquePreviewLabel;
    private Spinner musicSpinner;
    private List<MusicTrack> musicTracks = List.of();
    private ListPopupWindow musicPicker;
    private final Runnable musicCountdownTick = this::refreshMusicCountdown;

    private OnSettingsActionListener listener;

    public SettingsPanel(Context context, PreferencesManager prefs, AudioController audioController) {
        super(context);
        this.prefs = prefs;
        this.audioController = audioController;
        ActiveTheme theme = ActiveTheme.current();
        konoha = "naruto".equals(theme.descriptor().id);
        mainTitle = konoha ? "Шлях ніндзя" : theme.strings().settingsTitle;

        sheetContainer = new SideSheetContainer(context, false,
                konoha ? "Архів Конохи" : theme.strings().appTitle, mainTitle);
        sheetContainer.setOnCloseListener(() -> {
            if (!goBackToMainMenu() && listener != null) {
                listener.onCloseRequested();
            }
        });

        scrollView = new ScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setFocusable(false);
        scrollView.setFocusableInTouchMode(false);

        mainMenu = createPage();
        buildSettingsGroups(context);
        showPage(mainMenu, mainTitle);

        sheetContainer.setBodyView(scrollView);
        addView(sheetContainer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public void setListener(OnSettingsActionListener listener) {
        this.listener = listener;
    }

    /** Refreshes dynamic subtitles and returns cleanly to the main settings list before showing. */
    public void refreshState() {
        if (effectsValueText != null) effectsValueText.setText(findTechniqueName(prefs.getTechnique()));
        if (techniquePreviewLabel != null) techniquePreviewLabel.setText(findTechniqueName(prefs.getTechnique()));
        if (audioGroupValueText != null) audioGroupValueText.setText(prefs.isAudioEnabled() ? "Увімкнено" : "Вимкнено");
        syncMusicSpinner();
        if (activePage != mainMenu) {
            removeCallbacks(musicCountdownTick);
            showPage(mainMenu, mainTitle);
        }
    }

    public boolean goBackToMainMenu() {
        if (activePage != mainMenu) {
            removeCallbacks(musicCountdownTick);
            showPage(mainMenu, mainTitle);
            if (openedGroupButton != null) openedGroupButton.requestFocus();
            return true;
        }
        return false;
    }

    public void focusInitial() {
        if (activePage != null && activePage.getChildCount() > 0) {
            activePage.getChildAt(0).requestFocus();
        } else {
            sheetContainer.getCloseButton().requestFocus();
        }
    }

    public void focusThemeStoreRow() {
        if (themeStoreRow == null || !themeStoreRow.requestFocus()) focusInitial();
    }

    public void updateHomeStatus(boolean isDefault, boolean redirectEnabled) {
        if (homeScreenValueText != null) {
            homeScreenValueText.setText(isDefault ? "Обрано" : "Не обрано");
        }
        if (homeRedirectValueText != null) {
            homeRedirectValueText.setText(redirectEnabled ? "Дозволено" : "Вимкнено");
        }
    }

    public void updateAvailableVersion(String versionName) {
        if (updateValueText != null) {
            updateValueText.setText(versionName != null && !versionName.isEmpty() ? "Доступна " + versionName : "Перевірити");
        }
    }

    private LinearLayout createPage() {
        LinearLayout page = new LinearLayout(getContext());
        page.setOrientation(LinearLayout.VERTICAL);
        return page;
    }

    private void showPage(LinearLayout page, String title) {
        activePage = page;
        sheetContainer.setTitle(title);
        scrollView.removeAllViews();
        scrollView.addView(page, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        scrollView.scrollTo(0, 0);
        wirePageFocus(page);
    }

    private void wirePageFocus(LinearLayout page) {
        View closeBtn = sheetContainer.getCloseButton();
        if (closeBtn.getId() == View.NO_ID) closeBtn.setId(View.generateViewId());

        java.util.ArrayList<View> focusables = new java.util.ArrayList<>();
        page.addFocusables(focusables, View.FOCUS_FORWARD);
        focusables.removeIf(v -> v == page || v.getVisibility() != View.VISIBLE || !v.isFocusable() || !v.isEnabled());

        if (focusables.isEmpty()) {
            closeBtn.setNextFocusDownId(closeBtn.getId());
            return;
        }

        for (View v : focusables) {
            if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
        }
        for (int i = 0; i < focusables.size(); i++) {
            View cur = focusables.get(i);
            cur.setNextFocusUpId(i == 0 ? closeBtn.getId() : focusables.get(i - 1).getId());
            cur.setNextFocusDownId(i == focusables.size() - 1 ? cur.getId() : focusables.get(i + 1).getId());
            if (!(cur instanceof OktiSeekBar)) {
                cur.setNextFocusLeftId(cur.getId());
                cur.setNextFocusRightId(cur.getId());
            }
        }
        closeBtn.setNextFocusDownId(focusables.get(0).getId());
    }

    private void addGroup(String title, String subtitle, LinearLayout page) {
        addGroupWithRef(title, subtitle, null, page);
    }

    private void addGroupWithRef(String title, String subtitle, java.util.function.Consumer<TextView> refOut, LinearLayout page) {
        View row = createLinkRowWithRef(title, subtitle, refOut, v -> {
            openedGroupButton = v;
            showPage(page, title);
            if (page == audioPage) syncMusicSpinner();
            if (page.getChildCount() > 0) page.getChildAt(0).requestFocus();
            refreshMusicCountdown();
        });
        mainMenu.addView(row);
    }

    private void buildSettingsGroups(Context context) {
        ActiveTheme theme = ActiveTheme.current();

        // 1. Themes & Appearance
        LinearLayout appearance = createPage();
        addGroup(konoha ? "Вигляд" : "Оформлення та теми", theme.descriptor().name, appearance);

        themeStoreRow = createLinkRow("Магазин тем", theme.descriptor().name, v -> {
            if (listener != null) listener.onThemeStoreRequested();
        });
        if (!konoha) appearance.addView(themeStoreRow);
        appearance.addView(createLinkRowWithRef(konoha ? "Техніка навігації" : "Ефекти фокусу",
                findTechniqueName(prefs.getTechnique()),
                ref -> effectsValueText = ref, v -> {
            if (listener != null) listener.onEffectsRequested(v);
        }));

        OktiSwitch motionSwitch = new OktiSwitch(context);
        appearance.addView(createSwitchRow(konoha ? "Живий світ" : "Живий фон",
                konoha ? "Листя, паралакс, сліди чакри та рухомі печатки." : "Паралакс, частинки та рухомі ефекти фокусу.",
                motionSwitch, prefs.isMotionEnabled(), (sw, checked) -> {
                    prefs.setMotionEnabled(checked);
                    audioController.playUiSound();
                    if (listener != null) listener.onMotionChanged(checked);
                }));

        Spinner rotSpinner = createStyledSpinner(context);
        setupRotationSpinner(rotSpinner);
        appearance.addView(createSpinnerRow("Зміна сцен", "Автоматична ротація шпалер активної теми.", rotSpinner));

        Spinner idleSpinner = createStyledSpinner(context);
        setupIdleSpinner(idleSpinner);
        appearance.addView(createSpinnerRow("Режим спокою", "Автоматичний перехід у режим годинника й цитат.", idleSpinner));

        View ambientRow = createLinkRow(konoha ? "Тиха мить" : "Увімкнути режим спокою", konoha ? "Увійти" : "Зараз", v -> {
            if (listener != null) listener.onAmbientRequested();
        });
        appearance.addView(konoha ? themeStoreRow : ambientRow);

        // 2. Audio & Music
        LinearLayout audio = createPage();
        audioPage = audio;
        addGroupWithRef("Звук і музика", prefs.isAudioEnabled() ? "Увімкнено" : "Вимкнено",
                ref -> audioGroupValueText = ref, audio);

        OktiSwitch audioSwitch = new OktiSwitch(context);
        audio.addView(createSwitchRow(konoha ? "Звуки технік" : "Звуки інтерфейсу",
                konoha ? "Чакра, печатки та ефекти мінігри." : "Фокус, підтвердження запуску та мінігра.",
                audioSwitch, prefs.isAudioEnabled(), (sw, checked) -> {
                    prefs.setAudioEnabled(checked);
                    if (audioGroupValueText != null) audioGroupValueText.setText(checked ? "Увімкнено" : "Вимкнено");
                    if (!checked) audioController.stopTechniquePreview();
                    audioController.updateMusic();
                    syncMusicSpinner();
                    refreshMusicCountdown();
                    audioController.playUiSound();
                }));

        if (!CatalogData.getHighlightSounds().isEmpty()) {
            Spinner soundSpinner = createStyledSpinner(context);
            setupHighlightSoundSpinner(soundSpinner);
            View highlightRow = createSpinnerRow("Звук виділення", "Звук переміщення фокусу між картками.", soundSpinner);
            audio.addView(highlightRow, konoha ? 0 : audio.getChildCount());
        }

        OktiSeekBar fxBar = new OktiSeekBar(context);
        audio.addView(createSliderRow("Гучність ефектів", "Гучність інтерфейсу всередині Okti TV.",
                fxBar, (int) (prefs.getVolume() * 100), (sb, val) -> prefs.setVolume(val / 100f)));

        OktiSwitch musicSwitch = new OktiSwitch(context);
        audio.addView(createSwitchRow(konoha ? "Музика Naruto" : "Фонова музика",
                konoha ? "Офіційні прев’ю Naruto OST." : "Атмосферні треки активної теми.",
                musicSwitch, prefs.isAmbienceEnabled(), (sw, checked) -> {
                    prefs.setAmbienceEnabled(checked);
                    audioController.updateMusic();
                    syncMusicSpinner();
                    refreshMusicCountdown();
                }));

        if (!CatalogData.getMusicTracks().isEmpty()) {
            Spinner musicSpinner = new Spinner(context, Spinner.MODE_DIALOG) {
                @Override public boolean performClick() {
                    showMusicPicker();
                    return true;
                }

                @Override protected void onDetachedFromWindow() {
                    if (musicPicker != null) musicPicker.dismiss();
                    super.onDetachedFromWindow();
                }
            };
            styleSpinner(musicSpinner);
            setupMusicSpinner(musicSpinner);
            audio.addView(createSpinnerRow(konoha ? "Початковий трек" : "Мелодія",
                    konoha ? "Naruto OST · MUSASHI PROJECT" : "Обраний трек активної теми.", musicSpinner));

            OktiSwitch rotMusicSwitch = new OktiSwitch(context);
            audio.addView(createSwitchRow(konoha ? "Автоматично змінювати музику" : "Чергування мелодій",
                    "Плавний перехід між треками.",
                    rotMusicSwitch, prefs.isMusicRotationEnabled(), (sw, checked) -> {
                        prefs.setMusicRotationEnabled(checked);
                        audioController.updateMusic();
                        refreshMusicCountdown();
                    }));

            musicCountdown = new TextView(context);
            musicCountdown.setTypeface(theme.getUi());
            musicCountdown.setTextColor(theme.palette().muted);
            musicCountdown.setTextSize(11);
            musicCountdown.setVisibility(GONE);
            audio.addView(musicCountdown);
        }

        OktiSeekBar musicBar = new OktiSeekBar(context);
        audio.addView(createSliderRow("Гучність музики", "Окремий рівень фонової музики.",
                musicBar, (int) (prefs.getMusicVolume() * 100), (sb, val) -> {
                    prefs.setMusicVolume(val / 100f);
                    audioController.updateMusic();
                }));

        if (konoha) {
            audio.addView(createLinkRow("Прослухати звук виділення", "Прослухати", v -> {
                if (!audioSwitch.isChecked()) audioSwitch.toggle();
                audioController.stopTechniquePreview();
                audioController.playFocusSound();
            }));
            audio.addView(createLinkRowWithRef("Прослухати техніку", findTechniqueName(prefs.getTechnique()),
                    ref -> techniquePreviewLabel = ref, v -> {
                        if (!audioSwitch.isChecked()) audioSwitch.toggle();
                        audioController.playTechniquePreview(prefs.getTechnique());
                    }));
        }

        // 3. TV & HOME
        LinearLayout tv = createPage();
        addGroup(konoha ? "Домашній екран" : "Телевізор і HOME", "Домашній екран та застосунки", tv);

        View homeRow = createLinkRowWithRef(konoha ? "Основний лаунчер" : "Домашній екран",
                "Перевірка…", ref -> homeScreenValueText = ref, v -> {
            if (listener != null) listener.onHomeScreenRequested();
        });
        tv.addView(homeRow);

        View redirectRow = createLinkRowWithRef("Okti TV після Home", "Вимкнено", ref -> homeRedirectValueText = ref, v -> {
            if (listener != null) listener.onHomeRedirectRequested();
        });
        tv.addView(redirectRow);

        LinearLayout androidSettings = konoha ? createPage() : tv;
        View refreshApps = createLinkRow(konoha ? "Оновити архів застосунків" : "Оновити список застосунків",
                "Пересканувати", v -> {
            if (listener != null) listener.onRefreshAppsRequested();
        });
        View wifi = createLinkRow(konoha ? "Налаштування мережі та Wi-Fi" : "Wi-Fi телевізора", "Відкрити", v -> {
            if (listener != null) listener.onSystemSettingsRequested("wifi");
        });
        View device = createLinkRow(konoha ? "Налаштування Android TV" : "Системні налаштування", "Відкрити", v -> {
            if (listener != null) listener.onSystemSettingsRequested("system");
        });
        if (konoha) {
            addGroup("Система", "Android TV і мережа", androidSettings);
            androidSettings.addView(device);
            androidSettings.addView(wifi);
            androidSettings.addView(refreshApps);
        } else {
            tv.addView(refreshApps);
            tv.addView(wifi);
            tv.addView(device);
        }

        // 4. System & Updates
        LinearLayout sys = createPage();
        addGroup(konoha ? "Про Коноху та ресурси" : "Система й оновлення", "CPU, RAM, диск і версія Okti TV", sys);

        OktiSwitch resSwitch = new OktiSwitch(context);
        sys.addView(createSwitchRow(konoha ? "Показувати ресурси" : "Монітор ресурсів",
                "CPU лаунчера, зайнята RAM телевізора та вільне місце.",
                resSwitch, prefs.shouldShowResources(), (sw, checked) -> {
                    prefs.setShowResources(checked);
                    if (listener != null) listener.onResourcesChanged(checked);
                }));

        View updRow = createLinkRowWithRef("Оновлення Okti TV", "Перевірити", ref -> updateValueText = ref, v -> {
            if (listener != null) listener.onUpdatesRequested();
        });
        sys.addView(updRow, konoha ? 0 : sys.getChildCount());
        if (konoha) {
            sys.addView(createLinkRow("Про застосунок", "Довідка", v -> {
                if (listener != null) listener.onAboutRequested();
            }));
            mainMenu.addView(ambientRow);
        }
    }

    private View createLinkRow(String title, String value, OnClickListener click) {
        return createLinkRowWithRef(title, value, null, click);
    }

    private View createLinkRowWithRef(String title, String value, java.util.function.Consumer<TextView> refOut, OnClickListener click) {
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        int padH = ActiveTheme.dp(ctx, 14);
        int padV = ActiveTheme.dp(ctx, 12);
        row.setPadding(padH, padV, padH, padV);
        GradientDrawable rowBg = ActiveTheme.createRoundedBorder(
                pal.cardBg, pal.accent, ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1));
        row.setBackground(rowBg);
        styleRow(rowBg, false);

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTypeface(theme.getUiBold());
        t.setTextColor(pal.paper);
        t.setTextSize(15);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(t, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(ctx);
        v.setText(value != null ? value : "");
        v.setTypeface(theme.getUi());
        v.setTextColor(pal.gold);
        v.setTextSize(13);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        if (refOut != null) refOut.accept(v);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        vlp.leftMargin = ActiveTheme.dp(ctx, 10);
        row.addView(v, vlp);

        row.setOnClickListener(click);
        row.setOnFocusChangeListener((view, hasFocus) -> styleRow(rowBg, hasFocus));

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = ActiveTheme.dp(ctx, 8);
        row.setLayoutParams(rlp);
        return row;
    }

    private View createSwitchRow(String title, String desc, OktiSwitch sw, boolean initial,
                                 OktiSwitch.OnCheckedChangeListener onChange) {
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = ActiveTheme.dp(ctx, 10);
        int padV = ActiveTheme.dp(ctx, 10);
        row.setPadding(padH, padV, padH, padV);
        GradientDrawable rowBg = ActiveTheme.createRoundedBorder(
                Color.TRANSPARENT, Color.TRANSPARENT, ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1));
        row.setBackground(rowBg);
        styleControlRow(rowBg, false);

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTypeface(theme.getUiBold());
        t.setTextColor(pal.paper);
        t.setTextSize(14);
        texts.addView(t);

        TextView d = new TextView(ctx);
        d.setText(desc);
        d.setTypeface(theme.getUi());
        d.setTextColor(pal.muted);
        d.setTextSize(11);
        texts.addView(d);

        row.addView(texts, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        sw.setChecked(initial);
        sw.setOnCheckedChangeListener(onChange);
        sw.setOnFocusChangeListener((v, hasFocus) -> {
            styleControlRow(rowBg, hasFocus);
            v.invalidate();
        });
        row.addView(sw);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = ActiveTheme.dp(ctx, 4);
        row.setLayoutParams(rlp);
        return row;
    }

    private View createSliderRow(String title, String desc, OktiSeekBar bar, int initial,
                                 OktiSeekBar.OnProgressChangedListener onChange) {
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = ActiveTheme.dp(ctx, 10);
        int padV = ActiveTheme.dp(ctx, 10);
        row.setPadding(padH, padV, padH, padV);
        GradientDrawable rowBg = ActiveTheme.createRoundedBorder(
                Color.TRANSPARENT, Color.TRANSPARENT, ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1));
        row.setBackground(rowBg);
        styleControlRow(rowBg, false);

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTypeface(theme.getUiBold());
        t.setTextColor(pal.paper);
        t.setTextSize(14);
        texts.addView(t);

        TextView d = new TextView(ctx);
        d.setText(desc);
        d.setTypeface(theme.getUi());
        d.setTextColor(pal.muted);
        d.setTextSize(11);
        texts.addView(d);
        row.addView(texts, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout control = new LinearLayout(ctx);
        control.setOrientation(LinearLayout.HORIZONTAL);
        control.setGravity(Gravity.CENTER_VERTICAL);

        TextView valView = new TextView(ctx);
        valView.setText(initial + "%");
        valView.setTypeface(theme.getUiBold());
        valView.setTextColor(pal.accent);
        valView.setTextSize(12);
        valView.setPadding(ActiveTheme.dp(ctx, 9), 0, 0, 0);
        valView.setMinWidth(ActiveTheme.dp(ctx, 36));

        bar.setProgress(initial);
        bar.setOnProgressChangedListener((sb, val) -> {
            valView.setText(val + "%");
            onChange.onProgressChanged(sb, val);
        });
        bar.setOnFocusChangeListener((v, hasFocus) -> {
            styleControlRow(rowBg, hasFocus);
            v.invalidate();
        });
        control.addView(bar, new LinearLayout.LayoutParams(ActiveTheme.dp(ctx, 125), ActiveTheme.dp(ctx, 32)));
        control.addView(valView);
        row.addView(control);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = ActiveTheme.dp(ctx, 4);
        row.setLayoutParams(rlp);
        return row;
    }

    private View createSpinnerRow(String title, String desc, Spinner spinner) {
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = ActiveTheme.dp(ctx, 10);
        int padV = ActiveTheme.dp(ctx, 8);
        row.setPadding(padH, padV, padH, padV);
        GradientDrawable rowBg = ActiveTheme.createRoundedBorder(
                Color.TRANSPARENT, Color.TRANSPARENT, ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1));
        row.setBackground(rowBg);
        styleControlRow(rowBg, false);

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTypeface(theme.getUiBold());
        t.setTextColor(pal.paper);
        t.setTextSize(14);
        texts.addView(t);

        TextView d = new TextView(ctx);
        d.setText(desc);
        d.setTypeface(theme.getUi());
        d.setTextColor(pal.muted);
        d.setTextSize(11);
        texts.addView(d);

        row.addView(texts, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        spinner.setOnFocusChangeListener((v, hasFocus) -> styleControlRow(rowBg, hasFocus));
        row.addView(spinner, new LinearLayout.LayoutParams(ActiveTheme.dp(ctx, 196), ActiveTheme.dp(ctx, 38)));

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = ActiveTheme.dp(ctx, 4);
        row.setLayoutParams(rlp);
        return row;
    }

    private Spinner createStyledSpinner(Context ctx) {
        Spinner sp = new Spinner(ctx, Spinner.MODE_DROPDOWN);
        styleSpinner(sp);
        return sp;
    }

    private void styleSpinner(Spinner sp) {
        Context ctx = sp.getContext();
        sp.setFocusable(true);
        sp.setFocusableInTouchMode(true);
        ThemePalette pal = ActiveTheme.current().palette();
        sp.setBackground(ActiveTheme.createRoundedBorder(
                pal.panelEnd, Color.argb(120, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)),
                ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1)));
    }

    private ArrayAdapter<String> createAdapter(List<String> labels) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        return new ArrayAdapter<>(getContext(), android.R.layout.simple_spinner_item, labels) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(pal.paper);
                tv.setTypeface(theme.getUiBold());
                tv.setTextSize(13);
                int pad = ActiveTheme.dp(getContext(), 8);
                tv.setPadding(pad, pad, pad, pad);
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                android.graphics.drawable.StateListDrawable sld = new android.graphics.drawable.StateListDrawable();
                GradientDrawable hi = ActiveTheme.createRoundedBorder(
                        pal.buttonFocus, pal.gold, ActiveTheme.dp(getContext(), 6), ActiveTheme.dp(getContext(), 2));
                GradientDrawable norm = new GradientDrawable();
                norm.setColor(pal.panelStart);
                sld.addState(new int[]{android.R.attr.state_focused}, hi);
                sld.addState(new int[]{android.R.attr.state_selected}, hi);
                sld.addState(new int[]{android.R.attr.state_pressed}, hi);
                sld.addState(new int[]{android.R.attr.state_activated}, hi);
                sld.addState(new int[]{}, norm);
                tv.setBackground(sld);
                tv.setTextColor(pal.paper);
                tv.setTypeface(theme.getUiBold());
                tv.setTextSize(14);
                int pad = ActiveTheme.dp(getContext(), 12);
                tv.setPadding(pad, pad, pad, pad);
                return tv;
            }
        };
    }

    private void setupRotationSpinner(Spinner sp) {
        int[] values = {0, 60, 180, 600};
        List<String> labels = List.of("Вимкнено", "Щохвилини", "Кожні 3 хвилини", "Кожні 10 хвилин");
        sp.setAdapter(createAdapter(labels));
        int cur = prefs.getRotationSeconds();
        for (int i = 0; i < values.length; i++) if (values[i] == cur) sp.setSelection(i, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (prefs.getRotationSeconds() != values[pos]) {
                    prefs.setRotationSeconds(values[pos]);
                    if (listener != null) listener.onRotationChanged(values[pos]);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void setupIdleSpinner(Spinner sp) {
        int[] values = {0, 300, 900};
        List<String> labels = List.of("Вимкнено", "Через 5 хвилин", "Через 15 хвилин");
        sp.setAdapter(createAdapter(labels));
        int cur = prefs.getIdleSeconds();
        for (int i = 0; i < values.length; i++) if (values[i] == cur) sp.setSelection(i, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (prefs.getIdleSeconds() != values[pos]) {
                    prefs.setIdleSeconds(values[pos]);
                    if (listener != null) listener.onIdleChanged(values[pos]);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void setupHighlightSoundSpinner(Spinner sp) {
        List<HighlightSound> sounds = CatalogData.getHighlightSounds();
        List<String> labels = new ArrayList<>();
        for (HighlightSound hs : sounds) labels.add(hs.getTitle());
        sp.setAdapter(createAdapter(labels));
        String cur = prefs.getHighlightSound();
        for (int i = 0; i < sounds.size(); i++) if (sounds.get(i).getId().equals(cur)) sp.setSelection(i, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                String chosen = sounds.get(pos).getId();
                if (!chosen.equals(prefs.getHighlightSound())) {
                    prefs.setHighlightSound(chosen);
                    audioController.playFocusSound();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void setupMusicSpinner(Spinner sp) {
        musicSpinner = sp;
        musicTracks = CatalogData.getMusicTracks();
        List<String> labels = new ArrayList<>();
        for (MusicTrack mt : musicTracks) labels.add(mt.getTitle());
        ArrayAdapter<String> styled = createAdapter(labels);
        sp.setAdapter(styled);
        musicPicker = new ListPopupWindow(sp.getContext());
        musicPicker.setAdapter(new ArrayAdapter<String>(sp.getContext(), android.R.layout.simple_spinner_item, labels) {
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                return styled.getDropDownView(position, convertView, parent);
            }
        });
        musicPicker.setAnchorView(sp);
        musicPicker.setModal(true);
        musicPicker.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(ActiveTheme.current().palette().panelStart));
        musicPicker.setOnItemClickListener((parent, view, position, id) -> {
            musicPicker.dismiss();
            audioController.selectMusicTrack(musicTracks.get(position).getId());
            refreshMusicCountdown();
        });
        syncMusicSpinner();
    }

    private void showMusicPicker() {
        if (musicTracks.isEmpty() || musicPicker.isShowing()) return;
        syncMusicSpinner();
        int maxWidth = getResources().getDisplayMetrics().widthPixels - ActiveTheme.dp(getContext(), 32);
        musicPicker.setWidth(Math.min(maxWidth, ActiveTheme.dp(getContext(), 340)));
        musicPicker.setDropDownGravity(Gravity.END);
        musicPicker.show();
        musicPicker.setSelection(musicSpinner.getSelectedItemPosition());
    }

    private void syncMusicSpinner() {
        if (musicSpinner == null || musicTracks.isEmpty()) return;
        String cur = audioController.displayedMusicTrack();
        for (int i = 0; i < musicTracks.size(); i++) {
            if (musicTracks.get(i).getId().equals(cur)) {
                if (musicSpinner.getSelectedItemPosition() != i) {
                    musicSpinner.setSelection(i, false);
                }
                return;
            }
        }
    }

    private void refreshMusicCountdown() {
        removeCallbacks(musicCountdownTick);
        if (musicCountdown == null || activePage != audioPage) return;
        syncMusicSpinner();
        if (prefs.isAudioEnabled() && prefs.isAmbienceEnabled() && prefs.isMusicRotationEnabled()
                && musicTracks.size() > 1) {
            postDelayed(musicCountdownTick, 1000L);
        }
        long ms = audioController.millisecondsUntilNextTrack();
        if (ms < 0) {
            musicCountdown.setVisibility(GONE);
            return;
        }
        long sec = (ms + 999L) / 1000L;
        musicCountdown.setText(String.format(Locale.ROOT, "Наступний трек через %d:%02d", sec / 60, sec % 60));
        musicCountdown.setVisibility(VISIBLE);
    }

    private void styleRow(GradientDrawable gd, boolean focused) {
        ThemePalette pal = ActiveTheme.current().palette();
        int bg = focused ? pal.buttonFocus : pal.cardBg;
        int border = focused ? pal.accent : Color.argb(68, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent));
        gd.setColor(bg);
        gd.setStroke(ActiveTheme.dp(getContext(), focused ? 2.0f : 1.0f), border);
    }

    private void styleControlRow(GradientDrawable gd, boolean focused) {
        ThemePalette pal = ActiveTheme.current().palette();
        int bg = focused ? pal.buttonFocus : Color.TRANSPARENT;
        int border = focused ? pal.accent : Color.TRANSPARENT;
        gd.setColor(bg);
        gd.setStroke(ActiveTheme.dp(getContext(), focused ? 2.0f : 1.0f), border);
    }

    private String findTechniqueName(String id) {
        Technique t = CatalogData.findTechnique(id);
        return t != null ? t.getName() : "";
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(musicCountdownTick);
    }
}
