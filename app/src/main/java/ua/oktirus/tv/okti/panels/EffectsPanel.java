package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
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

import java.util.ArrayList;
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
    private final boolean konoha;
    private final List<View> previewViews = new ArrayList<>();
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
        konoha = "naruto".equals(theme.descriptor().id);

        sheet = new SideSheetContainer(context, true,
                konoha ? "Архів Конохи" : theme.strings().appTitle,
                konoha ? "Техніки навігації" : theme.strings().effectsTitle);
        sheet.setOnCloseListener(() -> {
            if (listener != null) listener.onCloseRequested();
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        int focusInset = ActiveTheme.dp(context, 5);
        scroll.setPadding(0, focusInset, 0, focusInset);
        scroll.setClipToPadding(false);
        gridHost = new LinearLayout(context);
        gridHost.setOrientation(LinearLayout.VERTICAL);
        gridHost.setPadding(ActiveTheme.dp(context, 6), focusInset, ActiveTheme.dp(context, 6),
                ActiveTheme.dp(context, 18));
        if (konoha) {
            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            TextView hint = caption(context,
                    "Обери техніку навігації. Вона огортатиме застосунок цільною чакрою. Усі десять прев’ю нижче статичні, без фонового навантаження.",
                    0xffafc1b7, 12, 0);
            hint.setGravity(Gravity.START);
            hint.setPadding(0, 0, 0, ActiveTheme.dp(context, 16));
            content.addView(hint);
            content.addView(gridHost);
            TextView controls = caption(context,
                    "↑↓←→ — порівняти  •  OK — застосувати  •  Вибір зберігається",
                    0xff8aa2ad, 11, 20);
            controls.setGravity(Gravity.START);
            content.addView(controls);
            scroll.addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        } else {
            scroll.addView(gridHost, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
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

        int gap = ActiveTheme.dp(ctx, 12);
        int sheetWidth = SideSheetContainer.widthPx(ctx, true);
        int padding = ActiveTheme.dp(ctx, AdaptiveGridHelper.isCompactViewport(ctx) ? 56 : 80);
        int cols = AdaptiveGridHelper.computeColumnCount(sheetWidth - padding,
                ActiveTheme.dp(ctx, 180), gap, 1, 3);
        int rows = (list.size() + cols - 1) / cols;
        View[][] grid = new View[rows][cols];

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            if (konoha) row.setClipChildren(false);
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
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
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
        int accent = konoha ? konohaTechniqueColor(tech) : tech.getAccentColor();

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        card.setDefaultFocusHighlightEnabled(false);
        card.setSelected(active);
        int pad = ActiveTheme.dp(ctx, 14);
        card.setPadding(pad, 0, pad, pad);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(ActiveTheme.dp(ctx, 5));
        card.setBackground(cardBg);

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
        card.addView(preview, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ActiveTheme.dp(ctx, 135)));

        TextView title = caption(ctx, tech.getName(), accent, 18, 4);
        title.setTypeface(theme.getUiBold());
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView subtitle = caption(ctx, tech.getSubtitle(), konoha ? 0xffdfcfaf : pal.paper, 11, 2);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(subtitle);

        TextView desc = caption(ctx, tech.getDescription(), konoha ? 0xffb8c8bf : pal.mutedLight, 12, 5);
        if (konoha) desc.setMaxLines(2);
        else desc.setLines(2);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(desc, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        View divider = new View(ctx);
        divider.setBackgroundColor((pal.gold & 0x00ffffff) | 0x33000000);
        LinearLayout.LayoutParams rule = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ActiveTheme.dp(ctx, 1));
        rule.topMargin = ActiveTheme.dp(ctx, 8);
        card.addView(divider, rule);

        String selectLabel = konoha ? "Обрати техніку" : "Обрати ефект";
        card.addView(caption(ctx, active ? "Обрано" : selectLabel,
                active ? accent : konoha ? 0xffddc897 : pal.mutedLight, 12, konoha ? 9 : 8));

        card.setOnClickListener(v -> {
            prefs.setTechnique(tech.getId());
            if (listener != null) listener.onEffectSelected(tech);
        });
        card.setOnFocusChangeListener((v, focused) ->
                styleCard(cardBg, pal, accent, active, focused));
        styleCard(cardBg, pal, accent, active, false);
        return card;
    }

    private TextView caption(Context ctx, String text, int color, int size, int top) {
        TextView view = new TextView(ctx);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(ActiveTheme.current().getUi());
        view.setPadding(0, ActiveTheme.dp(ctx, top), 0, 0);
        return view;
    }

    private void styleCard(GradientDrawable bg, ThemePalette pal, int accent,
                           boolean active, boolean focused) {
        if (konoha) {
            bg.setColor(focused || active ? 0xff193d48 : 0x7708232d);
            int border = focused ? accent : active ? (accent & 0x00ffffff) | 0x99000000 : 0x4491a696;
            bg.setStroke(ActiveTheme.dp(getContext(), focused ? 2 : 1), border);
            return;
        }
        bg.setColor(focused || active ? pal.cardActive : pal.cardBg);
        int border = focused ? accent : active ? (accent & 0x00ffffff) | 0x99000000
                : (pal.paper & 0x00ffffff) | 0x38000000;
        bg.setStroke(ActiveTheme.dp(getContext(), focused ? 2 : 1), border);
    }

    private static int konohaTechniqueColor(Technique technique) {
        return switch (technique.getId()) {
            case "rasengan" -> 0xff64d2ff;
            case "chidori" -> 0xff70b8ff;
            case "sharingan" -> 0xffff5252;
            case "kurama" -> 0xffff6f43;
            case "summoning" -> 0xffe0d4b8;
            case "hiraishin" -> 0xffffd700;
            case "fireball" -> 0xffff8a3d;
            case "amaterasu" -> 0xffb388ff;
            case "rasenshuriken" -> 0xff4dd0e1;
            case "gamabunta" -> ActiveTheme.current().palette().accent;
            default -> technique.getAccentColor();
        };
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
