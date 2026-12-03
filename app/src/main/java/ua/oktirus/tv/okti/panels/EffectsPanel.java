package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ua.oktirus.tv.okti.effects.FocusEffectDriver;
import ua.oktirus.tv.okti.model.CatalogData;
import ua.oktirus.tv.okti.model.Technique;
import ua.oktirus.tv.okti.prefs.PreferencesManager;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

import java.util.List;

/** Static-preview focus-effect gallery (never runs continuous 60fps loops inside the picker). */
public class EffectsPanel extends FrameLayout {
    public interface OnEffectSelectedListener {
        void onEffectSelected(Technique technique);
        void onCloseRequested();
    }

    private final PreferencesManager prefs;
    private final FocusEffectDriver driver;
    private final SideSheetContainer sheet;
    private final LinearLayout gridHost;
    private final java.util.List<View> previewViews = new java.util.ArrayList<>();
    private final Runnable onPlateLoaded = () -> post(() -> {
        for (View pv : previewViews) pv.invalidate();
    });
    private OnEffectSelectedListener listener;
    private View preferredFocusView;

    public EffectsPanel(Context context, PreferencesManager prefs, FocusEffectDriver driver) {
        super(context);
        this.prefs = prefs;
        this.driver = driver;
        if (this.driver != null) this.driver.addBitmapLoadedListener(onPlateLoaded);
        ActiveTheme theme = ActiveTheme.current();

        sheet = new SideSheetContainer(context, true, theme.strings().appTitle, theme.strings().effectsTitle);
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

    public void setListener(OnEffectSelectedListener listener) {
        this.listener = listener;
    }

    public void rebuild() {
        rebuild(null);
    }

    public void rebuild(String focusEffectId) {
        gridHost.removeAllViews();
        previewViews.clear();
        preferredFocusView = null;
        Context ctx = getContext();
        List<Technique> list = CatalogData.getTechniques();
        String activeId = prefs.getTechnique();
        String wantedFocus = focusEffectId != null ? focusEffectId : activeId;

        int cols = AdaptiveGridHelper.isCompactViewport(ctx) ? 2 : 3;
        int gap = ActiveTheme.dp(ctx, 14);
        int rows = (list.size() + cols - 1) / cols;
        View[][] grid = new View[rows][cols];

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (r > 0) rlp.topMargin = gap;

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx >= list.size()) {
                    View spacer = new View(ctx);
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1f);
                    if (c > 0) slp.leftMargin = gap;
                    row.addView(spacer, slp);
                    continue;
                }
                Technique tech = list.get(idx);
                boolean isActive = tech.getId().equals(activeId);
                View card = buildCard(ctx, tech, isActive);
                card.setId(View.generateViewId());
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ActiveTheme.dp(ctx, 162), 1f);
                if (c > 0) clp.leftMargin = gap;
                row.addView(card, clp);
                grid[r][c] = card;
                if (tech.getId().equals(wantedFocus)) {
                    preferredFocusView = card;
                }
            }
            gridHost.addView(row, rlp);
        }
        PickerGrid.wireGridFocus(grid, sheet.getCloseButton());
        if (focusEffectId != null && preferredFocusView != null) {
            preferredFocusView.requestFocus();
        }
    }

    private View buildCard(Context ctx, Technique tech, boolean active) {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        int pad = ActiveTheme.dp(ctx, 10);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable cardBg = ActiveTheme.createRoundedBorder(
                pal.cardBg, pal.accent, ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1));
        card.setBackground(cardBg);
        styleCard(cardBg, active, false);

        View preview = new View(ctx) {
            private final RectF bounds = new RectF();
            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                bounds.set(0, 0, getWidth(), getHeight());
                if (driver != null) driver.drawStaticPreview(canvas, tech.getId(), bounds);
            }
        };
        previewViews.add(preview);
        card.addView(preview, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ActiveTheme.dp(ctx, 76)));

        TextView title = new TextView(ctx);
        title.setText(tech.getName());
        title.setTypeface(theme.getUiBold());
        title.setTextSize(14);
        title.setTextColor(active ? pal.gold : pal.paper);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title);

        TextView desc = new TextView(ctx);
        desc.setText(tech.getDescription());
        desc.setTypeface(theme.getUi());
        desc.setTextSize(11);
        desc.setTextColor(pal.mutedLight);
        desc.setMaxLines(2);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(desc);

        card.setOnClickListener(v -> {
            prefs.setTechnique(tech.getId());
            if (listener != null) listener.onEffectSelected(tech);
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

    public void focusInitial() {
        if (preferredFocusView != null && preferredFocusView.requestFocus()) return;
        if (gridHost.getChildCount() > 0 && gridHost.getChildAt(0) instanceof LinearLayout row && row.getChildCount() > 0) {
            row.getChildAt(0).requestFocus();
        } else {
            sheet.getCloseButton().requestFocus();
        }
    }

    public void release() {
        if (driver != null) driver.removeBitmapLoadedListener(onPlateLoaded);
        previewViews.clear();
        gridHost.removeAllViews();
        preferredFocusView = null;
    }
}
