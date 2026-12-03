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

import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.Scene;
import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Static-preview scene picker panel powered by ActiveTheme + ThemeAssetProvider. */
public class ScenesPanel extends FrameLayout {
    public interface OnSceneSelectedListener {
        void onSceneSelected(Scene scene);
        void onCloseRequested();
    }

    private final PreferencesManager prefs;
    private final SideSheetContainer sheet;
    private final LinearLayout gridHost;
    private final Map<String, Bitmap> thumbCache = new HashMap<>();
    private final android.os.Handler thumbHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService thumbExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
    private long thumbGen = 0L;
    private volatile boolean disposed = false;
    private OnSceneSelectedListener listener;
    private View preferredFocusView;

    public ScenesPanel(Context context, PreferencesManager prefs) {
        super(context);
        this.prefs = prefs;
        ActiveTheme theme = ActiveTheme.current();

        sheet = new SideSheetContainer(context, true, theme.strings().appTitle, theme.strings().scenesTitle);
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

    public void setListener(OnSceneSelectedListener listener) {
        this.listener = listener;
    }

    public void rebuild() {
        rebuild(null);
    }

    public void rebuild(String focusSceneId) {
        thumbGen++;
        gridHost.removeAllViews();
        preferredFocusView = null;
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        List<Scene> scenes = CatalogData.getScenes();
        String activeId = prefs.getScene();
        String wantedFocus = focusSceneId != null ? focusSceneId : activeId;

        int cols = AdaptiveGridHelper.isCompactViewport(ctx) ? 2 : 3;
        int gap = ActiveTheme.dp(ctx, 14);
        int rows = (scenes.size() + cols - 1) / cols;
        View[][] grid = new View[rows][cols];

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (r > 0) rlp.topMargin = gap;

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx >= scenes.size()) {
                    View spacer = new View(ctx);
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1f);
                    if (c > 0) slp.leftMargin = gap;
                    row.addView(spacer, slp);
                    continue;
                }
                Scene sc = scenes.get(idx);
                boolean isActive = sc.getId().equals(activeId);
                View card = buildCard(ctx, sc, isActive, pal);
                card.setId(View.generateViewId());
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ActiveTheme.dp(ctx, 156), 1f);
                if (c > 0) clp.leftMargin = gap;
                row.addView(card, clp);
                grid[r][c] = card;
                if (sc.getId().equals(wantedFocus)) {
                    preferredFocusView = card;
                }
            }
            gridHost.addView(row, rlp);
        }
        PickerGrid.wireGridFocus(grid, sheet.getCloseButton());
        if (focusSceneId != null && preferredFocusView != null) {
            preferredFocusView.requestFocus();
        }
    }

    private View buildCard(Context ctx, Scene scene, boolean active, ThemePalette pal) {
        ActiveTheme theme = ActiveTheme.current();
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        int pad = ActiveTheme.dp(ctx, 8);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable cardBg = ActiveTheme.createRoundedBorder(
                pal.cardBg, pal.accent, ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1));
        card.setBackground(cardBg);
        styleCard(cardBg, active, false);

        ImageView thumb = new ImageView(ctx);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundColor(pal.ink);
        bindThumbAsync(thumb, scene.getThumbAsset());
        card.addView(thumb, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ActiveTheme.dp(ctx, 92)));

        TextView title = new TextView(ctx);
        title.setText(scene.getTitle());
        title.setTypeface(theme.getUiBold());
        title.setTextSize(14);
        title.setTextColor(active ? pal.gold : pal.paper);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = ActiveTheme.dp(ctx, 6);
        card.addView(title, tlp);

        TextView sub = new TextView(ctx);
        sub.setText(scene.getSubtitle());
        sub.setTypeface(theme.getUi());
        sub.setTextSize(11);
        sub.setTextColor(pal.mutedLight);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(sub);

        card.setOnClickListener(v -> {
            prefs.setScene(scene.getId());
            if (listener != null) listener.onSceneSelected(scene);
        });
        card.setOnFocusChangeListener((v, hasFocus) -> styleCard(cardBg, active, hasFocus));
        return card;
    }

    private void styleCard(GradientDrawable gd, boolean active, boolean focused) {
        ThemePalette pal = ActiveTheme.current().palette();
        int bg = focused ? pal.cardActive : (active ? pal.buttonFocus : pal.cardBg);
        int border = focused ? pal.gold : (active ? pal.accent : Color.argb(60, Color.red(pal.paper), Color.green(pal.paper), Color.blue(pal.paper)));
        gd.setColor(bg);
        gd.setStroke(ActiveTheme.dp(getContext(), focused ? 2.2f : 1.0f), border);
    }

    private void bindThumbAsync(ImageView target, String path) {
        if (path == null || path.isEmpty()) return;
        if (thumbCache.containsKey(path)) {
            Bitmap cached = thumbCache.get(path);
            if (cached != null && !cached.isRecycled()) target.setImageBitmap(cached);
            return;
        }
        if (disposed || thumbExecutor.isShutdown()) return;
        final long gen = thumbGen;
        final ua.oktirus.tv.okti.theme.ThemeAssetProvider provider = ActiveTheme.current().assets();
        try {
            thumbExecutor.execute(() -> {
                Bitmap decoded = null;
                if (!disposed && gen == thumbGen) {
                    try (InputStream is = provider.openStream(path)) {
                        decoded = BitmapFactory.decodeStream(is);
                    } catch (Exception ignored) {}
                }
                final Bitmap result = decoded;
                thumbHandler.post(() -> {
                    if (disposed || gen != thumbGen) {
                        if (result != null && !result.isRecycled()) result.recycle();
                        return;
                    }
                    Bitmap existing = thumbCache.get(path);
                    if (existing != null && !existing.isRecycled()) {
                        if (result != null && result != existing && !result.isRecycled()) result.recycle();
                        target.setImageBitmap(existing);
                        return;
                    }
                    thumbCache.put(path, result);
                    if (result != null && !result.isRecycled()) {
                        target.setImageBitmap(result);
                    }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    public void focusInitial() {
        if (preferredFocusView != null && preferredFocusView.requestFocus()) return;
        if (gridHost.getChildCount() > 0 && gridHost.getChildAt(0) instanceof LinearLayout row && row.getChildCount() > 0) {
            row.getChildAt(0).requestFocus();
        } else {
            sheet.getCloseButton().requestFocus();
        }
    }

    public void clearCache() {
        thumbGen++;
        thumbHandler.removeCallbacksAndMessages(null);
        gridHost.removeAllViews();
        preferredFocusView = null;
        for (Bitmap bmp : thumbCache.values()) {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
        thumbCache.clear();
    }

    public void release() {
        disposed = true;
        thumbExecutor.shutdownNow();
        clearCache();
    }
}
