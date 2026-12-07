package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ua.oktirus.tv.okti.model.AppItem;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

/** Long-press context menu for app cards (open, pin/unpin, reorder favorites). */
public class AppContextMenuPanel extends FrameLayout {
    public interface OnContextActionListener {
        void onOpenApp(AppItem app);
        void onTogglePin(AppItem app);
        void onOpenOrder();
        void onCloseRequested();
        default void onMove(AppItem app, int direction) {}
        default void onAppInfo(AppItem app) {}
    }

    private final LinearLayout actionsBox;
    private final TextView titleView;
    private final TextView subtitleView;
    private OnContextActionListener listener;
    private View firstAction;

    public AppContextMenuPanel(Context context) {
        super(context);
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        setBackgroundColor(Color.argb(180, Color.red(pal.bg), Color.green(pal.bg), Color.blue(pal.bg)));
        setClickable(true);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setOnClickListener(v -> {
            if (listener != null) listener.onCloseRequested();
        });

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setFocusable(false);
        card.setFocusableInTouchMode(false);
        card.setBackground(theme.createPanelBackground());
        int pad = ActiveTheme.dp(context, 24);
        card.setPadding(pad, pad, pad, pad);

        titleView = new TextView(context);
        titleView.setTypeface(theme.getDisplayBold());
        titleView.setTextColor(pal.paper);
        titleView.setTextSize(22);
        card.addView(titleView);

        subtitleView = new TextView(context);
        subtitleView.setTypeface(theme.getUi());
        subtitleView.setTextColor(pal.mutedLight);
        subtitleView.setTextSize(13);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = ActiveTheme.dp(context, 16);
        card.addView(subtitleView, slp);

        actionsBox = new LinearLayout(context);
        actionsBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(actionsBox, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(context);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(card, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        int maxWidth = context.getResources().getDisplayMetrics().widthPixels - ActiveTheme.dp(context, 32);
        LayoutParams lp = new LayoutParams(Math.min(maxWidth, ActiveTheme.dp(context, 380)), LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        lp.topMargin = lp.bottomMargin = ActiveTheme.dp(context, 16);
        addView(scroll, lp);
    }

    public void setListener(OnContextActionListener listener) {
        this.listener = listener;
    }

    public void bind(AppItem app) {
        bind(app, -1, 0);
    }

    public void bind(AppItem app, int dockPosition, int dockSize) {
        actionsBox.removeAllViews();
        if (app == null) return;
        boolean konoha = "naruto".equals(ActiveTheme.current().descriptor().id);
        titleView.setText(app.getName());
        subtitleView.setText(konoha && dockPosition >= 0
                ? "★ Головний екран (позиція " + (dockPosition + 1) + " з " + dockSize + ")"
                : app.getDescription());

        firstAction = addAction("Відкрити", v -> {
            if (listener != null) listener.onOpenApp(app);
        });
        if (konoha && dockPosition > 0) addAction("Перемістити ліворуч", v -> {
            if (listener != null) listener.onMove(app, -1);
        });
        if (konoha && dockPosition >= 0 && dockPosition + 1 < dockSize) addAction("Перемістити праворуч", v -> {
            if (listener != null) listener.onMove(app, 1);
        });
        addAction(app.isPinned() ? "Прибрати з обраного" : "Додати до обраного", v -> {
            if (listener != null) listener.onTogglePin(app);
        });
        if (!konoha || app.isPinned()) addAction("Змінити порядок обраного", v -> {
            if (listener != null) listener.onOpenOrder();
        });
        if (konoha) addAction("Налаштування застосунку", v -> {
            if (listener != null) listener.onAppInfo(app);
        });
        addAction(konoha ? "Закрити меню" : "Скасувати", v -> {
            if (listener != null) listener.onCloseRequested();
        });
        for (int i = 0; i < actionsBox.getChildCount(); i++) {
            View button = actionsBox.getChildAt(i);
            button.setId(View.generateViewId());
            button.setNextFocusLeftId(button.getId());
            button.setNextFocusRightId(button.getId());
        }
        for (int i = 0; i < actionsBox.getChildCount(); i++) {
            View button = actionsBox.getChildAt(i);
            button.setNextFocusUpId(actionsBox.getChildAt(Math.max(0, i - 1)).getId());
            button.setNextFocusDownId(actionsBox.getChildAt(Math.min(actionsBox.getChildCount() - 1, i + 1)).getId());
        }
    }

    private View addAction(String label, OnClickListener onClick) {
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTypeface(theme.getUiBold());
        btn.setTextSize(15);
        btn.setTextColor(pal.paper);
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setClickable(true);
        btn.setPadding(ActiveTheme.dp(ctx, 14), ActiveTheme.dp(ctx, 11), ActiveTheme.dp(ctx, 14), ActiveTheme.dp(ctx, 11));
        styleButton(btn, false);
        btn.setOnClickListener(onClick);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            styleButton(btn, hasFocus);
            btn.setTextColor(hasFocus ? pal.gold : pal.paper);
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = ActiveTheme.dp(ctx, 8);
        actionsBox.addView(btn, lp);
        return btn;
    }

    private void styleButton(View btn, boolean focused) {
        ThemePalette pal = ActiveTheme.current().palette();
        int bg = focused ? pal.buttonFocus : pal.buttonBg;
        int border = focused ? pal.gold : Color.argb(60, Color.red(pal.paper), Color.green(pal.paper), Color.blue(pal.paper));
        GradientDrawable gd = ActiveTheme.createRoundedBorder(
                bg, border, ActiveTheme.dp(getContext(), 8), ActiveTheme.dp(getContext(), focused ? 2f : 1f));
        btn.setBackground(gd);
    }

    public void focusInitial() {
        if (firstAction != null) firstAction.requestFocus();
    }
}
