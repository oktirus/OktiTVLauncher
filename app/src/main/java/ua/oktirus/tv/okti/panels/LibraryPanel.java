package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ua.oktirus.tv.okti.R;
import ua.oktirus.tv.okti.apps.AppManager;
import ua.oktirus.tv.okti.model.AppItem;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;
import ua.oktirus.tv.okti.views.FocusOverlayView;
import ua.oktirus.tv.okti.views.TVKeyHelper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Full launchable apps library panel with pin/unpin (long-press OK) and launch (OK). */
public class LibraryPanel extends FrameLayout {
    public interface OnLibraryActionListener {
        void onAppLaunched(AppItem app);
        void onAppContextMenu(AppItem app);
        void onOrderRequested();
        void onCloseRequested();
        default void onFocusSound() {}
    }

    private final AppManager appManager;
    private final SideSheetContainer sheet;
    private final LinearLayout gridHost;
    private final TextView orderButton;
    private final EditText searchInput;
    private final TextView filterButton;
    private final TextView countView;
    private final FocusOverlayView focusOverlay;
    private final boolean konoha;
    private boolean pinnedOnly;
    private final Map<String, Bitmap> iconCache = new HashMap<>();
    private final android.os.Handler iconHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService iconExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
    private long iconGen = 0L;
    private volatile boolean disposed = false;
    private OnLibraryActionListener listener;

    public LibraryPanel(Context context, AppManager appManager) {
        super(context);
        this.appManager = appManager;
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        konoha = "naruto".equals(theme.descriptor().id);

        sheet = new SideSheetContainer(context, true,
                konoha ? "Архів Конохи" : theme.strings().appTitle, theme.strings().libraryTitle);
        sheet.setOnCloseListener(() -> {
            if (listener != null) listener.onCloseRequested();
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout toolbar = new LinearLayout(context);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        orderButton = createToolbarButton(context, "Порядок обраного");
        orderButton.setOnClickListener(v -> {
            if (listener != null) listener.onOrderRequested();
        });
        if (konoha) {
            searchInput = new EditText(context);
            searchInput.setId(View.generateViewId());
            searchInput.setHint(R.string.library_search_hint);
            searchInput.setSingleLine(true);
            searchInput.setTextSize(14);
            searchInput.setTypeface(theme.getUi());
            searchInput.setHintTextColor(0xff8aa2ad);
            searchInput.setTextColor(Color.WHITE);
            searchInput.setBackground(ActiveTheme.createRoundedBorder(0xff153340, 0x33dbbd7d,
                    ActiveTheme.dp(context, 4), ActiveTheme.dp(context, 1)));
            searchInput.setPadding(ActiveTheme.dp(context, 16), ActiveTheme.dp(context, 12),
                    ActiveTheme.dp(context, 16), ActiveTheme.dp(context, 12));
            LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            searchParams.bottomMargin = ActiveTheme.dp(context, 16);
            content.addView(searchInput, searchParams);
            countView = new TextView(context);
            countView.setTextColor(0xffbac8bc);
            countView.setTextSize(12);
            countView.setTypeface(theme.getUi());
            toolbar.addView(countView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            filterButton = createToolbarButton(context, "Лише обране");
            filterButton.setOnClickListener(v -> {
                pinnedOnly = !pinnedOnly;
                filterButton.setSelected(pinnedOnly);
                styleToolbarButton(filterButton, filterButton.hasFocus());
                rebuild();
            });
            toolbar.addView(filterButton, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, ActiveTheme.dp(context, 48)));
            LinearLayout.LayoutParams orderParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, ActiveTheme.dp(context, 32));
            orderParams.leftMargin = ActiveTheme.dp(context, 10);
            toolbar.addView(orderButton, orderParams);
            toolbar.setPadding(0, 0, 0, ActiveTheme.dp(context, 16));
            content.addView(toolbar);

            TextView hint = new TextView(context);
            hint.setText(R.string.library_remote_hint);
            hint.setTextColor(pal.mutedLight);
            hint.setTypeface(theme.getUi());
            hint.setTextSize(11);
            hint.setPadding(0, 0, 0, ActiveTheme.dp(context, 10));
            content.addView(hint);
        } else {
            searchInput = null;
            filterButton = null;
            countView = null;
            toolbar.addView(orderButton, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, ActiveTheme.dp(context, 32)));
            content.addView(toolbar);
        }
        gridHost = new LinearLayout(context);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        gridHost.setClipChildren(false);
        gridHost.setClipToPadding(false);
        gridHost.setPadding(ActiveTheme.dp(context, 6), ActiveTheme.dp(context, 6),
                ActiveTheme.dp(context, 6), ActiveTheme.dp(context, 6));
        content.addView(gridHost, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        scroll.addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        if (konoha) {
            FrameLayout body = new FrameLayout(context);
            focusOverlay = new FocusOverlayView(context);
            focusOverlay.setTargetGroup(gridHost);
            body.addView(focusOverlay.createUnderlayView(context),
                    new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            body.addView(focusOverlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            scroll.setElevation(10f);
            body.addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> focusOverlay.invalidate());
            sheet.setBodyView(body);
        } else {
            focusOverlay = null;
            sheet.setBodyView(scroll);
        }
        addView(sheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        rebuild();
        if (searchInput != null) searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { rebuild(); }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private TextView createToolbarButton(Context context, String label) {
        TextView button = new TextView(context);
        button.setId(View.generateViewId());
        button.setText(konoha ? label.toUpperCase(Locale.ROOT) : label);
        button.setTypeface(ActiveTheme.current().getUiBold());
        button.setTextSize(11);
        button.setGravity(Gravity.CENTER);
        button.setPadding(ActiveTheme.dp(context, 12), 0, ActiveTheme.dp(context, 12), 0);
        button.setFocusable(true);
        button.setFocusableInTouchMode(true);
        styleToolbarButton(button, false);
        button.setOnFocusChangeListener((v, focused) -> styleToolbarButton(button, focused));
        return button;
    }

    private void styleToolbarButton(TextView button, boolean focused) {
        ThemePalette pal = ActiveTheme.current().palette();
        int bg = focused ? pal.buttonFocus : button.isSelected() ? pal.paper : pal.buttonBg;
        button.setTextColor(button.isSelected() && !focused ? pal.bg : pal.paper);
        button.setBackground(ActiveTheme.createRoundedBorder(bg, focused ? pal.accent : pal.muted,
                ActiveTheme.dp(getContext(), 3), ActiveTheme.dp(getContext(), focused ? 2 : 1)));
    }

    public void setListener(OnLibraryActionListener listener) {
        this.listener = listener;
    }

    public void rebuild() {
        iconGen++;
        if (focusOverlay != null) focusOverlay.clearTarget();
        gridHost.removeAllViews();
        Context ctx = getContext();
        List<AppItem> apps = appManager.getAllApps();
        if (searchInput != null) {
            String query = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            List<AppItem> filtered = new ArrayList<>();
            for (AppItem app : apps) {
                if (pinnedOnly && !app.isPinned()) continue;
                if (app.getName().toLowerCase(Locale.ROOT).contains(query)) filtered.add(app);
            }
            apps = filtered;
            countView.setText(getContext().getString(R.string.library_application_count, apps.size()));
        }

        int cols = !konoha && AdaptiveGridHelper.isCompactViewport(ctx) ? 3 : 4;
        int gap = ActiveTheme.dp(ctx, 12);
        int rows = (apps.size() + cols - 1) / cols;
        View[][] grid = new View[rows][cols];

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (r > 0) rlp.topMargin = gap;

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx >= apps.size()) {
                    View spacer = new View(ctx);
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1f);
                    if (c > 0) slp.leftMargin = gap;
                    row.addView(spacer, slp);
                    continue;
                }
                AppItem app = apps.get(idx);
                View card = buildCard(ctx, app);
                card.setId(View.generateViewId());
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                        konoha ? LayoutParams.WRAP_CONTENT : ActiveTheme.dp(ctx, 118), 1f);
                if (c > 0) clp.leftMargin = gap;
                row.addView(card, clp);
                grid[r][c] = card;
            }
            gridHost.addView(row, rlp);
        }
        PickerGrid.wireGridFocus(grid, orderButton);
        View close = sheet.getCloseButton();
        close.setNextFocusDownId(orderButton.getId());
        orderButton.setNextFocusUpId(close.getId());
        orderButton.setNextFocusLeftId(orderButton.getId());
        orderButton.setNextFocusRightId(close.getId());
        if (searchInput != null) {
            close.setNextFocusDownId(searchInput.getId());
            searchInput.setNextFocusUpId(close.getId());
            searchInput.setNextFocusDownId(filterButton.getId());
            filterButton.setNextFocusUpId(searchInput.getId());
            filterButton.setNextFocusRightId(orderButton.getId());
            filterButton.setNextFocusLeftId(filterButton.getId());
            filterButton.setNextFocusDownId(apps.isEmpty() ? filterButton.getId() : orderButton.getNextFocusDownId());
            orderButton.setNextFocusUpId(searchInput.getId());
            orderButton.setNextFocusLeftId(filterButton.getId());
            if (apps.isEmpty()) addCaption(gridHost, "Не знайдено жодного застосунку.", 0xffb9c8b8, 28);
        }
    }

    private View buildCard(Context ctx, AppItem app) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        LinearLayout card = new LinearLayout(ctx);
        card.setTag(app.getPackageName());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 8));
        GradientDrawable cardBg = ActiveTheme.createRoundedBorder(
                pal.cardBg, pal.accent, ActiveTheme.dp(ctx, konoha ? 4 : 10), ActiveTheme.dp(ctx, 1));
        card.setBackground(cardBg);
        styleCard(cardBg, app.isPinned(), false);

        int iconSize = ActiveTheme.dp(ctx, konoha ? 80 : 44);
        FrameLayout iconSlot = new FrameLayout(ctx);
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconSlot.addView(iv, new LayoutParams(iconSize, iconSize));
        bindLibraryIconAsync(ctx, iconSlot, iv, app, iconSize);
        card.addView(iconSlot, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView name = new TextView(ctx);
        name.setText((!konoha && app.isPinned() ? "★ " : "") + app.getName());
        name.setTypeface(theme.getUiBold());
        name.setTextSize(konoha ? 13 : 12);
        name.setTextColor(!konoha && app.isPinned() ? pal.gold : pal.paper);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nlp.topMargin = ActiveTheme.dp(ctx, 6);
        card.addView(name, nlp);

        if (konoha) {
            addCaption(card, app.getDescription(), pal.mutedLight, 0);
            addCaption(card, app.isPinned() ? "★ В обраному" : "", pal.gold, 4);
            card.setDefaultFocusHighlightEnabled(false);
        }
        card.setOnFocusChangeListener((v, hasFocus) -> {
            styleCard(cardBg, app.isPinned(), hasFocus);
            if (focusOverlay != null) {
                v.setScaleX(hasFocus ? 1.05f : 1f);
                v.setScaleY(hasFocus ? 1.05f : 1f);
                if (hasFocus) {
                    if (listener != null) listener.onFocusSound();
                    focusOverlay.setTargetView(v);
                } else {
                    // Let another card receive focus first so card-to-card animation can continue.
                    v.post(() -> {
                        View next = findFocus();
                        if (next == null || !(next.getTag() instanceof String)) focusOverlay.clearTarget();
                    });
                }
            }
        });
        TVKeyHelper.attach(card, new TVKeyHelper.OnTVCardClickListener() {
            @Override public void onClick(View v) {
                if (listener != null) listener.onAppLaunched(app);
            }
            @Override public void onLongClick(View v) {
                if (listener != null) listener.onAppContextMenu(app);
            }
        });
        return card;
    }

    private void addCaption(LinearLayout card, String text, int color, int top) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextColor(color);
        label.setTextSize(10);
        label.setTypeface(ActiveTheme.current().getUi());
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, ActiveTheme.dp(getContext(), top), 0, 0);
        card.addView(label, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void styleCard(GradientDrawable gd, boolean pinned, boolean focused) {
        ThemePalette pal = ActiveTheme.current().palette();
        if (konoha) {
            gd.setColor(focused ? 0x14153340 : Color.TRANSPARENT);
            gd.setStroke(ActiveTheme.dp(getContext(), focused ? 2 : 0), focused ? pal.gold : Color.TRANSPARENT);
            return;
        }
        int bg = focused ? pal.cardActive : pal.cardBg;
        int border = focused ? pal.gold : (pinned ? pal.accent : Color.argb(60, Color.red(pal.paper), Color.green(pal.paper), Color.blue(pal.paper)));
        gd.setColor(bg);
        gd.setStroke(ActiveTheme.dp(getContext(), focused ? 2.2f : 1.0f), border);
    }

    private void bindLibraryIconAsync(Context ctx, FrameLayout slot, ImageView iv, AppItem app, int iconSize) {
        String path = "icons/icon-" + app.getKind() + ".webp";
        Runnable applyFallback = () -> {
            if (app.getIconDrawable() != null) {
                iv.setImageDrawable(app.getIconDrawable());
            } else {
                ActiveTheme theme = ActiveTheme.current();
                ThemePalette pal = theme.palette();
                TextView mono = new TextView(ctx);
                mono.setText(app.getName() != null && !app.getName().isEmpty() ? app.getName().substring(0, 1).toUpperCase(java.util.Locale.getDefault()) : "?");
                mono.setGravity(Gravity.CENTER);
                mono.setTypeface(theme.getDisplayBold());
                mono.setTextSize(18);
                mono.setTextColor(pal.gold);
                mono.setBackground(ActiveTheme.createRoundedBorder(pal.buttonBg, pal.accent, ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1)));
                slot.removeAllViews();
                slot.addView(mono, new LayoutParams(iconSize, iconSize));
            }
        };
        if (path.endsWith("icon-.webp")) {
            applyFallback.run();
            return;
        }
        if (iconCache.containsKey(path)) {
            Bitmap cached = iconCache.get(path);
            if (cached != null && !cached.isRecycled()) iv.setImageBitmap(cached);
            else applyFallback.run();
            return;
        }
        if (disposed || iconExecutor.isShutdown()) return;
        final long gen = iconGen;
        final ua.oktirus.tv.okti.theme.ThemeAssetProvider provider = ActiveTheme.current().assets();
        try {
            iconExecutor.execute(() -> {
                Bitmap decoded = null;
                if (!disposed && gen == iconGen && provider.exists(path)) {
                    try (InputStream is = provider.openStream(path)) {
                        decoded = BitmapFactory.decodeStream(is);
                    } catch (Exception ignored) {}
                }
                final Bitmap result = decoded;
                iconHandler.post(() -> {
                    if (disposed || gen != iconGen) {
                        if (result != null && !result.isRecycled()) result.recycle();
                        return;
                    }
                    Bitmap existing = iconCache.get(path);
                    if (existing != null && !existing.isRecycled()) {
                        if (result != null && result != existing && !result.isRecycled()) result.recycle();
                        iv.setImageBitmap(existing);
                        return;
                    }
                    iconCache.put(path, result);
                    if (result != null && !result.isRecycled()) iv.setImageBitmap(result);
                    else applyFallback.run();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    public void focusInitial() {
        if (searchInput != null) {
            searchInput.requestFocus();
        } else if (gridHost.getChildCount() > 0 && gridHost.getChildAt(0) instanceof LinearLayout row && row.getChildCount() > 0) {
            row.getChildAt(0).requestFocus();
        } else {
            orderButton.requestFocus();
        }
    }

    public boolean focusPackage(String packageName) {
        View card = packageName == null ? null : gridHost.findViewWithTag(packageName);
        return card != null && card.requestFocus();
    }

    public void configureEffect(String effectId, boolean motion) {
        if (focusOverlay == null) return;
        focusOverlay.setEffectId(effectId);
        focusOverlay.setMotionEnabled(motion);
        focusOverlay.trimMemoryToCurrentEffect();
    }

    public void pauseEffects() {
        if (focusOverlay != null) focusOverlay.pause();
    }

    public void resumeEffects() {
        if (focusOverlay != null) focusOverlay.resume();
    }

    public void clearEffectCache() {
        if (focusOverlay != null) focusOverlay.clearCache();
    }

    public void clearCache() {
        iconGen++;
        iconHandler.removeCallbacksAndMessages(null);
        gridHost.removeAllViews();
        for (Bitmap bmp : iconCache.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        iconCache.clear();
    }

    public void release() {
        disposed = true;
        if (focusOverlay != null) focusOverlay.release();
        iconExecutor.shutdownNow();
        clearCache();
    }
}
