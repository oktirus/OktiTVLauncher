package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ua.oktirus.tv.okti.apps.AppManager;
import ua.oktirus.tv.okti.model.AppItem;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;
import ua.oktirus.tv.okti.views.TVKeyHelper;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Full launchable apps library panel with pin/unpin (long-press OK) and launch (OK). */
public class LibraryPanel extends FrameLayout {
    public interface OnLibraryActionListener {
        void onAppLaunched(AppItem app);
        void onAppContextMenu(AppItem app);
        void onOrderRequested();
        void onCloseRequested();
    }

    private final AppManager appManager;
    private final SideSheetContainer sheet;
    private final LinearLayout gridHost;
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

        sheet = new SideSheetContainer(context, true, theme.strings().appTitle, theme.strings().libraryTitle);
        sheet.setOnCloseListener(() -> {
            if (listener != null) listener.onCloseRequested();
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        gridHost = new LinearLayout(context);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(gridHost, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        sheet.setBodyView(scroll);
        addView(sheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        rebuild();
    }

    public void setListener(OnLibraryActionListener listener) {
        this.listener = listener;
    }

    public void rebuild() {
        iconGen++;
        gridHost.removeAllViews();
        Context ctx = getContext();
        List<AppItem> apps = appManager.getAllApps();

        int cols = AdaptiveGridHelper.isCompactViewport(ctx) ? 3 : 4;
        int gap = ActiveTheme.dp(ctx, 12);
        int rows = (apps.size() + cols - 1) / cols;
        View[][] grid = new View[rows][cols];

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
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
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ActiveTheme.dp(ctx, 118), 1f);
                if (c > 0) clp.leftMargin = gap;
                row.addView(card, clp);
                grid[r][c] = card;
            }
            gridHost.addView(row, rlp);
        }
        PickerGrid.wireGridFocus(grid, sheet.getCloseButton());
    }

    private View buildCard(Context ctx, AppItem app) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 8), ActiveTheme.dp(ctx, 8));
        GradientDrawable cardBg = ActiveTheme.createRoundedBorder(
                pal.cardBg, pal.accent, ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1));
        card.setBackground(cardBg);
        styleCard(cardBg, app.isPinned(), false);

        int iconSize = ActiveTheme.dp(ctx, 44);
        FrameLayout iconSlot = new FrameLayout(ctx);
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconSlot.addView(iv, new LayoutParams(iconSize, iconSize));
        bindLibraryIconAsync(ctx, iconSlot, iv, app, iconSize);
        card.addView(iconSlot, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView name = new TextView(ctx);
        name.setText((app.isPinned() ? "★ " : "") + app.getName());
        name.setTypeface(theme.getUiBold());
        name.setTextSize(12);
        name.setTextColor(app.isPinned() ? pal.gold : pal.paper);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nlp.topMargin = ActiveTheme.dp(ctx, 6);
        card.addView(name, nlp);

        card.setOnFocusChangeListener((v, hasFocus) -> styleCard(cardBg, app.isPinned(), hasFocus));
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

    private void styleCard(GradientDrawable gd, boolean pinned, boolean focused) {
        ThemePalette pal = ActiveTheme.current().palette();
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
        if (gridHost.getChildCount() > 0 && gridHost.getChildAt(0) instanceof LinearLayout row && row.getChildCount() > 0) {
            row.getChildAt(0).requestFocus();
        } else {
            sheet.getCloseButton().requestFocus();
        }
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
        iconExecutor.shutdownNow();
        clearCache();
    }
}
