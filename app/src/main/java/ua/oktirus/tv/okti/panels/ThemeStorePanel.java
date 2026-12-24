package ua.oktirus.tv.okti.panels;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ua.oktirus.tv.okti.R;
import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.store.ThemeCatalogEntry;
import ua.oktirus.tv.okti.store.ThemeInstaller;
import ua.oktirus.tv.okti.store.ThemeStoreClient;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemeDescriptor;
import ua.oktirus.tv.okti.theme.ThemeManager;
import ua.oktirus.tv.okti.theme.ThemePalette;
import ua.oktirus.tv.okti.updates.GitHubHttpHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Full TV D-pad Theme Store panel inside Settings:
 * browse GitHub catalog, download/update .zip packs with progress & cancel,
 * apply installed themes, delete themes with safe fallback, and import offline .zip packs.
 */
public class ThemeStorePanel extends FrameLayout {
    public interface OnThemeStoreListener {
        void onThemeActivated(String themeId);
        void onThemeDeleted(String themeId, boolean wasActive);
        void onImportZipRequested();
        void onCoreUpdateRequested();
        void onToastMessage(String message);
        void onCloseRequested();
    }

    private final SideSheetContainer sheet;
    private final TextView summaryText;
    private final TextView statusBanner;
    private final LinearLayout listHost;
    private final View refreshBtn;
    private final View importBtn;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService diskExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService previewExecutor = Executors.newSingleThreadExecutor();
    private final Supplier<ThemeStoreClient> clients;
    private final ThemeStoreClient previewClient;
    private final PreferencesManager prefs;
    private final Map<String, Bitmap> previewCache = new HashMap<>();
    private final List<ThemeManager.InstalledThemeSummary> cachedInstalled = new ArrayList<>();
    private final Set<String> disabledThemeIds = new LinkedHashSet<>();
    private volatile long scanGen;

    private OnThemeStoreListener listener;
    private List<ThemeCatalogEntry> remoteCatalog = new ArrayList<>();
    private ThemeStoreClient activeClient;
    private ThemeInstaller.Installation activeInstallation;
    private volatile String busyThemeId;
    private int busyPercent;
    private TextView activeCancelChip;
    private volatile boolean disposed;

    public ThemeStorePanel(Context context) {
        this(context, ThemeStoreClient::new);
    }

    ThemeStorePanel(Context context, Supplier<ThemeStoreClient> clients) {
        super(context);
        this.clients = clients;
        this.previewClient = clients.get();
        this.prefs = new PreferencesManager(context);
        this.disabledThemeIds.addAll(prefs.getDisabledThemeIds());
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        sheet = new SideSheetContainer(context, true, theme.strings().appTitle, "Магазин тем");
        sheet.setOnCloseListener(() -> {
            cancelActiveOperation();
            if (listener != null) listener.onCloseRequested();
        });

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);

        // Top action bar: summary + Refresh catalog + Import .zip
        LinearLayout topBar = new LinearLayout(context);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        summaryText = new TextView(context);
        summaryText.setTypeface(theme.getUi());
        summaryText.setTextColor(pal.mutedLight);
        summaryText.setTextSize(13);
        topBar.addView(summaryText, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        refreshBtn = makeActionChip("Оновити каталог", false, v -> refreshCatalog());
        refreshBtn.setId(View.generateViewId());
        topBar.addView(refreshBtn);

        importBtn = makeActionChip("Імпорт .zip", false, v -> {
            if (listener != null) listener.onImportZipRequested();
        });
        importBtn.setId(View.generateViewId());
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        ilp.leftMargin = ActiveTheme.dp(context, 10);
        topBar.addView(importBtn, ilp);

        View closeBtn = sheet.getCloseButton();
        if (closeBtn.getId() == View.NO_ID) closeBtn.setId(View.generateViewId());
        refreshBtn.setNextFocusLeftId(refreshBtn.getId());
        refreshBtn.setNextFocusRightId(importBtn.getId());
        refreshBtn.setNextFocusUpId(closeBtn.getId());
        importBtn.setNextFocusLeftId(refreshBtn.getId());
        importBtn.setNextFocusRightId(importBtn.getId());
        importBtn.setNextFocusUpId(closeBtn.getId());
        closeBtn.setNextFocusDownId(refreshBtn.getId());

        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tblp.bottomMargin = ActiveTheme.dp(context, 10);
        container.addView(topBar, tblp);

        statusBanner = new TextView(context);
        statusBanner.setTypeface(theme.getUiBold());
        statusBanner.setTextColor(pal.gold);
        statusBanner.setTextSize(13);
        statusBanner.setVisibility(GONE);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sblp.bottomMargin = ActiveTheme.dp(context, 10);
        container.addView(statusBanner, sblp);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        listHost = new LinearLayout(context);
        listHost.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listHost, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        container.addView(scroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        sheet.setBodyView(container);
        addView(sheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Seed builtin immediately so UI renders without blocking, then scan external themes asynchronously
        ThemeDescriptor activeDesc = theme.descriptor();
        cachedInstalled.add(new ThemeManager.InstalledThemeSummary(
                activeDesc.id, activeDesc.name, activeDesc.subtitle, activeDesc.version,
                ThemeManager.BUILTIN_THEME_ID.equals(activeDesc.id), 0L));
        renderRows(cachedInstalled);
        rebuild();
    }

    public void setListener(OnThemeStoreListener listener) {
        this.listener = listener;
    }

    public void setCatalogForTesting(List<ThemeCatalogEntry> entries) {
        cancelActiveOperation();
        applyCatalog(new ThemeStoreClient.Catalog(entries, false));
        cachedInstalled.clear();
        cachedInstalled.addAll(ThemeManager.listInstalledThemes(getContext()));
        renderRows(cachedInstalled);
    }

    private void applyCatalog(ThemeStoreClient.Catalog catalog) {
        remoteCatalog = catalog.entries;
        disabledThemeIds.clear();
        disabledThemeIds.addAll(catalog.disabledIds(prefs.getDisabledThemeIds()));
        prefs.setDisabledThemeIds(disabledThemeIds);
    }

    public boolean isBusy() {
        return busyThemeId != null;
    }

    public void refreshCatalog() {
        refreshCatalog(false);
    }

    public void refreshCatalogSilently() {
        Set<String> savedDisabledIds = prefs.getDisabledThemeIds();
        if (!disabledThemeIds.equals(savedDisabledIds)) {
            disabledThemeIds.clear();
            disabledThemeIds.addAll(savedDisabledIds);
            renderRows(cachedInstalled);
        }
        refreshCatalog(true);
    }

    private void refreshCatalog(boolean silent) {
        if (disposed || busyThemeId != null) return;
        cancelActiveOperation();
        if (!silent) showStatus("Завантаження каталогу тем з GitHub…");
        ThemeStoreClient client = clients.get();
        activeClient = client;
        networkExecutor.execute(() -> {
            try {
                ThemeStoreClient.Catalog catalog = client.fetchCatalog();
                mainHandler.post(() -> {
                    if (!isCurrentOperation(client)) return;
                    activeClient = null;
                    applyCatalog(catalog);
                    hideStatus();
                    rebuild();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (!isCurrentOperation(client)) return;
                    activeClient = null;
                    if (!silent) {
                        showStatus(GitHubHttpHelper.userMessage(e, "Не вдалося завантажити каталог.")
                                + " Доступні локально встановлені теми та «Імпорт .zip».");
                    }
                });
            }
        });
    }

    public void rebuild() {
        if (disposed || diskExecutor.isShutdown()) return;
        final long gen = ++scanGen;
        final Context appCtx = getContext().getApplicationContext();
        try {
            diskExecutor.execute(() -> {
                List<ThemeManager.InstalledThemeSummary> scanned = ThemeManager.listInstalledThemes(appCtx);
                mainHandler.post(() -> {
                    if (disposed || gen != scanGen) return;
                    View prevFocus = findFocus();
                    boolean cancelWasFocused = prevFocus != null && prevFocus == activeCancelChip;
                    boolean shouldRefocus = prevFocus == null || isDescendantOf(prevFocus, listHost);
                    cachedInstalled.clear();
                    cachedInstalled.addAll(scanned);
                    renderRows(cachedInstalled);
                    if (cancelWasFocused && activeCancelChip != null) activeCancelChip.requestFocus();
                    else if (shouldRefocus) focusInitial();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    public void onInstalledPackChanged(String id) {
        // A row can still be displaying the old bitmap while the disk scan runs.
        previewCache.remove(id);
        rebuild();
    }

    private void renderRows(List<ThemeManager.InstalledThemeSummary> installed) {
        activeCancelChip = null;
        listHost.removeAllViews();
        String activeId = ActiveTheme.current().descriptor().id;

        Map<String, ThemeManager.InstalledThemeSummary> installedMap = new LinkedHashMap<>();
        for (ThemeManager.InstalledThemeSummary s : installed) {
            installedMap.put(s.id, s);
        }
        Map<String, ThemeCatalogEntry> remoteMap = new LinkedHashMap<>();
        for (ThemeCatalogEntry e : remoteCatalog) {
            remoteMap.put(e.id, e);
        }

        // 1. All visible installed themes first (remotely disabled inactive themes are hidden)
        long installedBytes = 0L;
        for (ThemeManager.InstalledThemeSummary s : installed) {
            installedBytes += s.sizeBytes;
            ThemeCatalogEntry remote = remoteMap.get(s.id);
            boolean isActive = s.id.equals(activeId);
            boolean disabled = !s.builtin && disabledThemeIds.contains(s.id);
            if (disabled && !isActive) continue;
            boolean hasUpdate = !disabled && remote != null && remote.version > s.version;
            listHost.addView(buildThemeRow(s.id, s.name, s.subtitle, s.version,
                    s.builtin ? 0L : s.sizeBytes, true, s.builtin, isActive, hasUpdate, remote));
        }

        summaryText.setText(String.format(Locale.ROOT,
                "Встановлено тем: %d  •  Зайнято на TV: %.1f МБ",
                installed.size(), installedBytes / (1024.0 * 1024.0)));

        // 2. Available enabled remote themes not yet installed
        for (ThemeCatalogEntry remote : remoteCatalog) {
            if (disabledThemeIds.contains(remote.id) || installedMap.containsKey(remote.id)) continue;
            listHost.addView(buildThemeRow(remote.id, remote.name, remote.subtitle, remote.version,
                    remote.bytes, false, false, false, false, remote));
        }

        wireStoreFocus();
    }

    private void wireStoreFocus() {
        List<List<View>> rows = new ArrayList<>();
        for (int i = 0; i < listHost.getChildCount(); i++) {
            ArrayList<View> rowBtns = new ArrayList<>();
            listHost.getChildAt(i).addFocusables(rowBtns, View.FOCUS_FORWARD);
            rowBtns.removeIf(v -> !v.isFocusable() || !v.isEnabled());
            if (rowBtns.isEmpty()) continue;
            for (View b : rowBtns) {
                if (b.getId() == View.NO_ID) b.setId(View.generateViewId());
            }
            for (int bIdx = 0; bIdx < rowBtns.size(); bIdx++) {
                View b = rowBtns.get(bIdx);
                b.setNextFocusLeftId(bIdx == 0 ? b.getId() : rowBtns.get(bIdx - 1).getId());
                b.setNextFocusRightId(bIdx == rowBtns.size() - 1 ? b.getId() : rowBtns.get(bIdx + 1).getId());
            }
            rows.add(rowBtns);
        }

        // Wire vertical navigation deterministically through each row's primary action (index 0: Apply/Download),
        // so pressing DOWN/UP never accidentally lands on a destructive "Видалити" button!
        for (int r = 0; r < rows.size(); r++) {
            List<View> rowBtns = rows.get(r);
            int upTargetId = (r == 0) ? refreshBtn.getId() : rows.get(r - 1).get(0).getId();
            int downTargetId = (r == rows.size() - 1) ? -1 : rows.get(r + 1).get(0).getId();
            for (View b : rowBtns) {
                b.setNextFocusUpId(upTargetId);
                b.setNextFocusDownId(downTargetId != -1 ? downTargetId : b.getId());
            }
        }

        if (!rows.isEmpty()) {
            int firstPrimaryId = rows.get(0).get(0).getId();
            refreshBtn.setNextFocusDownId(firstPrimaryId);
            importBtn.setNextFocusDownId(firstPrimaryId);
        } else {
            refreshBtn.setNextFocusDownId(refreshBtn.getId());
            importBtn.setNextFocusDownId(importBtn.getId());
        }
    }

    private View buildThemeRow(String id, String name, String subtitle, int version, long bytes,
                               boolean installed, boolean builtin, boolean active, boolean hasUpdate,
                               ThemeCatalogEntry remote) {
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        boolean requiresNewCore = remote != null && (!installed || hasUpdate) && !supportsCore(remote);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = ActiveTheme.dp(ctx, 12);
        row.setPadding(pad, pad, pad, pad);
        int border = active ? pal.gold : Color.argb(60, Color.red(pal.paper), Color.green(pal.paper), Color.blue(pal.paper));
        row.setBackground(ActiveTheme.createRoundedBorder(
                active ? pal.cardActive : pal.cardBg, border, ActiveTheme.dp(ctx, 12), ActiveTheme.dp(ctx, active ? 2.0f : 1.0f)));

        // Preview thumbnail (async decode off UI thread)
        ImageView preview = new ImageView(ctx);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setBackgroundColor(pal.ink);
        bindPreviewAsync(preview, id, builtin, installed ? null : remote);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ActiveTheme.dp(ctx, 124), ActiveTheme.dp(ctx, 70));
        plp.rightMargin = ActiveTheme.dp(ctx, 14);
        row.addView(preview, plp);

        // Info column
        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);

        String badge = active
                ? (hasUpdate && !requiresNewCore ? " · АКТИВНА · ОНОВЛЕННЯ" : " · АКТИВНА")
                : (hasUpdate && !requiresNewCore ? " · ОНОВЛЕННЯ" : (installed ? " · ВСТАНОВЛЕНА" : ""));
        TextView titleTv = new TextView(ctx);
        titleTv.setText(name + badge);
        titleTv.setTypeface(theme.getUiBold());
        titleTv.setTextColor(active ? pal.gold : pal.paper);
        titleTv.setTextSize(15);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(titleTv);

        TextView subTv = new TextView(ctx);
        subTv.setText(subtitle != null ? subtitle : "");
        subTv.setTypeface(theme.getUi());
        subTv.setTextColor(pal.mutedLight);
        subTv.setTextSize(12);
        subTv.setMaxLines(2);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(subTv);

        TextView metaTv = new TextView(ctx);
        String sizeStr = builtin ? "Вбудована у Core" : String.format(Locale.ROOT, "%.1f МБ", bytes / (1024.0 * 1024.0));
        metaTv.setText("v" + version + "  •  " + sizeStr);
        metaTv.setTypeface(theme.getUi());
        metaTv.setTextColor(pal.muted);
        metaTv.setTextSize(11);
        info.addView(metaTv);
        if (requiresNewCore) {
            TextView compatibility = new TextView(ctx);
            compatibility.setText(R.string.theme_requires_newer_core);
            compatibility.setTypeface(theme.getUi());
            compatibility.setTextColor(pal.mutedLight);
            compatibility.setTextSize(12);
            info.addView(compatibility);
        }

        row.addView(info, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        // Action buttons
        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        if (id.equals(busyThemeId)) {
            TextView cancelChip = (TextView) makeActionChip("Скасувати (" + busyPercent + "%)", true, v -> {
                if (activeInstallation != null && !activeInstallation.cancel()) return;
                cancelActiveOperation();
                renderRows(cachedInstalled);
                focusInitial();
            });
            activeCancelChip = cancelChip;
            actions.addView(cancelChip);
        } else {
            if (installed && !active) {
                actions.addView(makeActionChip("Застосувати", true, v -> {
                    if (listener != null) listener.onThemeActivated(id);
                }));
            }
            if (requiresNewCore) {
                View updateCore = makeActionChip(ctx.getString(R.string.theme_core_update), !installed || active, v -> {
                    if (listener != null) listener.onCoreUpdateRequested();
                });
                LinearLayout.LayoutParams updateParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                if (installed && !active) updateParams.leftMargin = ActiveTheme.dp(ctx, 8);
                actions.addView(updateCore, updateParams);
            } else if (!installed && remote != null) {
                actions.addView(makeActionChip("Завантажити", true, v -> downloadAndInstall(remote)));
            } else if (hasUpdate) {
                View upd = makeActionChip("Оновити", false, v -> downloadAndInstall(remote));
                LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                ulp.leftMargin = ActiveTheme.dp(ctx, 8);
                actions.addView(upd, ulp);
            }
            if (installed && !builtin) {
                View del = makeActionChip("Видалити", false, v -> confirmDelete(id, name, bytes, active));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                dlp.leftMargin = ActiveTheme.dp(ctx, 8);
                actions.addView(del, dlp);
            }
        }
        row.addView(actions);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = ActiveTheme.dp(ctx, 10);
        row.setLayoutParams(rlp);
        return row;
    }

    private View makeActionChip(String label, boolean primary, OnClickListener onClick) {
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTypeface(theme.getUiBold());
        btn.setTextSize(12);
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setClickable(true);
        btn.setPadding(ActiveTheme.dp(ctx, 12), ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 12), ActiveTheme.dp(ctx, 8));
        GradientDrawable chipBg = ActiveTheme.createRoundedBorder(
                pal.buttonBg, pal.accent, ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 1));
        btn.setBackground(chipBg);
        styleChip(btn, chipBg, primary, false);
        btn.setOnClickListener(onClick);
        btn.setOnFocusChangeListener((v, hasFocus) -> styleChip(btn, chipBg, primary, hasFocus));
        return btn;
    }

    private void styleChip(TextView btn, GradientDrawable gd, boolean primary, boolean focused) {
        ThemePalette pal = ActiveTheme.current().palette();
        int bg = focused ? pal.paper : (primary ? pal.accent : pal.buttonBg);
        int fg = (focused || primary) ? pal.ink : pal.paper;
        int border = focused ? pal.gold : (primary ? pal.accent : Color.argb(90, Color.red(pal.paper), Color.green(pal.paper), Color.blue(pal.paper)));
        btn.setTextColor(fg);
        gd.setColor(bg);
        gd.setStroke(ActiveTheme.dp(getContext(), focused ? 2.5f : 1.0f), border);
        btn.setScaleX(focused ? 1.04f : 1.0f);
        btn.setScaleY(focused ? 1.04f : 1.0f);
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

    private void downloadAndInstall(ThemeCatalogEntry entry) {
        if (disposed || busyThemeId != null || !entry.enabled) return;
        if (!supportsCore(entry)) {
            if (listener != null) listener.onToastMessage(getContext().getString(R.string.theme_requires_newer_core));
            return;
        }
        cancelActiveOperation();
        busyThemeId = entry.id;
        busyPercent = 0;
        showStatus("Завантаження «" + entry.name + "»: 0%");
        renderRows(cachedInstalled);
        if (activeCancelChip != null) activeCancelChip.requestFocus();

        ThemeStoreClient client = clients.get();
        ThemeInstaller.Installation installation = new ThemeInstaller.Installation();
        activeClient = client;
        activeInstallation = installation;
        networkExecutor.execute(() -> {
            File dlDir = new File(getContext().getCacheDir(), "theme-downloads");
            File zip = null;
            try {
                zip = client.downloadThemeZip(entry, dlDir, pct -> mainHandler.post(() -> {
                    if (!isCurrentOperation(client)) return;
                    busyPercent = pct;
                    showStatus("Завантаження «" + entry.name + "»: " + pct + "%");
                    if (activeCancelChip != null) {
                        activeCancelChip.setText("Скасувати (" + pct + "%)");
                    }
                }));
                mainHandler.post(() -> {
                    if (isCurrentOperation(client)) showStatus("Перевірка та розпакування «" + entry.name + "»…");
                });
                ThemeDescriptor installed = ThemeInstaller.installCatalogPack(getContext(), zip, entry, installation);
                mainHandler.post(() -> {
                    if (disposed) return;
                    boolean active = installed.id.equals(ActiveTheme.current().descriptor().id);
                    if (!isCurrentOperation(client)) {
                        onInstalledPackChanged(installed.id);
                        if (active && listener != null) listener.onThemeActivated(installed.id);
                        return;
                    }
                    busyThemeId = null;
                    activeClient = null;
                    activeInstallation = null;
                    hideStatus();
                    onInstalledPackChanged(installed.id);
                    if (listener != null) {
                        if (active) listener.onThemeActivated(installed.id);
                        else listener.onToastMessage("Тему «" + installed.name + "» встановлено.");
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (!isCurrentOperation(client)) return;
                    busyThemeId = null;
                    activeClient = null;
                    activeInstallation = null;
                    showStatus(GitHubHttpHelper.userMessage(e, "Помилка встановлення теми."));
                    rebuild();
                });
            } finally {
                if (zip != null) zip.delete();
            }
        });
    }

    private static boolean supportsCore(ThemeCatalogEntry entry) {
        return entry.minCoreVersion <= ThemeCatalogEntry.CURRENT_CORE_VERSION;
    }

    private void confirmDelete(String id, String name, long bytes, boolean active) {
        String freed = String.format(Locale.ROOT, "%.1f МБ", bytes / (1024.0 * 1024.0));
        String extra = active ? "\n\nЦя тема зараз активна — лаунчер перемкнеться на базову тему." : "";
        AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setTitle("Видалити тему «" + name + "»?")
                .setMessage("Звільниться " + freed + " у пам’яті телевізора." + extra)
                .setPositiveButton("Видалити", (d, w) -> {
                    ThemeManager.deleteTheme(getContext(), id);
                    onInstalledPackChanged(id);
                    if (listener != null) listener.onThemeDeleted(id, active);
                })
                .setNegativeButton("Скасувати", null)
                .show();
        // One accidental OK must not delete a theme.
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }

    /** Shows the installed theme's own picture, or the catalog one when {@code remote} is given. */
    private void bindPreviewAsync(ImageView target, String id, boolean builtin, ThemeCatalogEntry remote) {
        Bitmap cached = previewCache.get(id);
        if (cached != null) {
            target.setImageBitmap(cached);
            return;
        }
        if (disposed || diskExecutor.isShutdown() || (remote != null && remote.previewUrl.isEmpty())) return;
        final long gen = scanGen;
        final Context appCtx = getContext().getApplicationContext();
        try {
            (remote == null ? diskExecutor : previewExecutor).execute(() -> {
                Bitmap bmp = null;
                if (!disposed && gen == scanGen) {
                    try {
                        if (remote != null) {
                            byte[] image = previewClient.downloadPreview(remote);
                            bmp = BitmapFactory.decodeByteArray(image, 0, image.length);
                        } else if (builtin) {
                            try (java.io.InputStream is = appCtx.getAssets().open("builtin/scenes/thumb-midnight_aurora.webp")) {
                                bmp = BitmapFactory.decodeStream(is);
                            }
                        } else {
                            File f = new File(ThemeManager.getThemeDir(appCtx, id), "preview.webp");
                            if (f.isFile()) bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                        }
                    } catch (Exception | OutOfMemoryError ignored) {}
                }
                final Bitmap result = bmp;
                mainHandler.post(() -> {
                    if (disposed || gen != scanGen) {
                        if (result != null && !result.isRecycled()) result.recycle();
                        return;
                    }
                    Bitmap existing = previewCache.get(id);
                    if (existing != null && !existing.isRecycled()) {
                        if (result != null && result != existing && !result.isRecycled()) result.recycle();
                        target.setImageBitmap(existing);
                        return;
                    }
                    if (result != null) {
                        previewCache.put(id, result);
                        target.setImageBitmap(result);
                    }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    private void showStatus(String msg) {
        statusBanner.setText(msg);
        statusBanner.setVisibility(VISIBLE);
    }

    private void hideStatus() {
        statusBanner.setVisibility(GONE);
    }

    private boolean isCurrentOperation(ThemeStoreClient client) {
        return !disposed && activeClient == client;
    }

    public void cancelActiveOperation() {
        if (activeInstallation != null) {
            activeInstallation.cancel();
            activeInstallation = null;
        }
        if (activeClient != null) {
            activeClient.cancel();
            activeClient = null;
        }
        busyThemeId = null;
        hideStatus();
    }

    public void focusInitial() {
        for (int i = 0; i < listHost.getChildCount(); i++) {
            View row = listHost.getChildAt(i);
            ArrayList<View> focusables = new ArrayList<>();
            row.addFocusables(focusables, View.FOCUS_FORWARD);
            for (View f : focusables) {
                if (f.isFocusable() && f.isEnabled() && f.requestFocus()) return;
            }
        }
        if (refreshBtn != null && refreshBtn.requestFocus()) return;
        sheet.getCloseButton().requestFocus();
    }

    public void release() {
        disposed = true;
        cancelActiveOperation();
        activeCancelChip = null;
        mainHandler.removeCallbacksAndMessages(null);
        previewClient.cancel();
        networkExecutor.shutdownNow();
        diskExecutor.shutdownNow();
        previewExecutor.shutdownNow();
        for (Bitmap bmp : previewCache.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        previewCache.clear();
    }
}
