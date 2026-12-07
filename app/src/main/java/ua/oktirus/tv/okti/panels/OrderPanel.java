package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ua.oktirus.tv.okti.R;
import ua.oktirus.tv.okti.apps.AppManager;
import ua.oktirus.tv.okti.model.AppItem;
import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;
import ua.oktirus.tv.okti.views.GlyphIconView;
import ua.oktirus.tv.okti.views.OutlinedGlyphButton;

import java.util.List;

/** D-pad accessible reorder panel for pinned favorite apps (move up, move down, unpin). */
public class OrderPanel extends FrameLayout {
    public interface OnOrderChangedListener {
        void onOrderChanged();
        void onCloseRequested();
        void onBackToLibraryRequested();
    }

    private final AppManager appManager;
    private final SideSheetContainer sheet;
    private final LinearLayout listHost;
    private final TextView backToLibrary;
    private OnOrderChangedListener listener;

    public OrderPanel(Context context, AppManager appManager) {
        super(context);
        this.appManager = appManager;
        ActiveTheme theme = ActiveTheme.current();

        sheet = new SideSheetContainer(context, false, theme.strings().appTitle, theme.strings().orderTitle);
        sheet.setOnCloseListener(() -> {
            if (listener != null) listener.onCloseRequested();
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFocusableInTouchMode(false);
        listHost = new LinearLayout(context);
        listHost.setOrientation(LinearLayout.VERTICAL);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(listHost, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        backToLibrary = new TextView(context);
        backToLibrary.setId(View.generateViewId());
        backToLibrary.setText(R.string.order_back_to_library);
        backToLibrary.setTextColor(theme.palette().gold);
        backToLibrary.setTextSize(13);
        backToLibrary.setTypeface(theme.getUiBold());
        backToLibrary.setPadding(0, ActiveTheme.dp(context, 18), 0, ActiveTheme.dp(context, 24));
        backToLibrary.setFocusable(true);
        backToLibrary.setFocusableInTouchMode(true);
        backToLibrary.setNextFocusLeftId(backToLibrary.getId());
        backToLibrary.setNextFocusRightId(backToLibrary.getId());
        backToLibrary.setNextFocusDownId(backToLibrary.getId());
        backToLibrary.setOnClickListener(v -> {
            if (listener != null) listener.onBackToLibraryRequested();
        });
        backToLibrary.setOnFocusChangeListener((v, focused) ->
                backToLibrary.setTextColor(focused ? theme.palette().accent : theme.palette().gold));
        content.addView(backToLibrary);
        scroll.addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        sheet.setBodyView(scroll);
        addView(sheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        rebuild(null);
    }

    public void setListener(OnOrderChangedListener listener) {
        this.listener = listener;
    }

    public void rebuild(String focusPackage) {
        rebuild(focusPackage, 0);
    }

    private void rebuild(String focusPackage, int moveDirection) {
        listHost.removeAllViews();
        Context ctx = getContext();
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        List<AppItem> pinned = appManager.getPinnedApps();

        if (pinned.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Список обраного порожній. Закріпіть застосунки в «Усі застосунки».");
            empty.setTypeface(theme.getUi());
            empty.setTextColor(pal.mutedLight);
            empty.setTextSize(14);
            listHost.addView(empty);
            View closeBtn = sheet.getCloseButton();
            closeBtn.setNextFocusDownId(backToLibrary.getId());
            backToLibrary.setNextFocusUpId(closeBtn.getId());
            if (focusPackage != null) backToLibrary.requestFocus();
            return;
        }

        View toFocus = null;
        java.util.List<View> rowFirstButtons = new java.util.ArrayList<>();
        for (int i = 0; i < pinned.size(); i++) {
            final int rowIndex = i;
            AppItem app = pinned.get(i);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = ActiveTheme.dp(ctx, 10);
            row.setPadding(pad, pad, pad, pad);
            GradientDrawable bg = ActiveTheme.createRoundedBorder(
                    pal.cardBg, Color.argb(60, Color.red(pal.paper), Color.green(pal.paper), Color.blue(pal.paper)),
                    ActiveTheme.dp(ctx, 10), ActiveTheme.dp(ctx, 1));
            row.setBackground(bg);

            TextView title = new TextView(ctx);
            title.setText((i + 1) + ". " + app.getName());
            title.setTypeface(theme.getUiBold());
            title.setTextColor(pal.paper);
            title.setTextSize(14);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(title, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            OutlinedGlyphButton upBtn = new OutlinedGlyphButton(ctx);
            upBtn.configure(GlyphIconView.Glyph.ARROW_UP, null);
            upBtn.setContentDescription("Вгору");
            boolean canUp = i > 0;
            upBtn.setEnabled(canUp);
            upBtn.setFocusable(canUp);
            upBtn.setFocusableInTouchMode(canUp);
            upBtn.setAlpha(canUp ? 1f : 0.35f);
            upBtn.setOnClickListener(v -> {
                if (appManager.moveFavorite(app.getPackageName(), -1)) {
                    rebuild(app.getPackageName(), -1);
                    if (listener != null) listener.onOrderChanged();
                }
            });
            row.addView(upBtn);

            OutlinedGlyphButton downBtn = new OutlinedGlyphButton(ctx);
            downBtn.configure(GlyphIconView.Glyph.ARROW_DOWN, null);
            downBtn.setContentDescription("Вниз");
            boolean canDown = i < pinned.size() - 1;
            downBtn.setEnabled(canDown);
            downBtn.setFocusable(canDown);
            downBtn.setFocusableInTouchMode(canDown);
            downBtn.setAlpha(canDown ? 1f : 0.35f);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = ActiveTheme.dp(ctx, 6);
            downBtn.setOnClickListener(v -> {
                if (appManager.moveFavorite(app.getPackageName(), 1)) {
                    rebuild(app.getPackageName(), 1);
                    if (listener != null) listener.onOrderChanged();
                }
            });
            row.addView(downBtn, dlp);

            OutlinedGlyphButton delBtn = new OutlinedGlyphButton(ctx);
            delBtn.configure(GlyphIconView.Glyph.CLOSE, null);
            delBtn.setContentDescription("Прибрати з обраного");
            LinearLayout.LayoutParams rmlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            rmlp.leftMargin = ActiveTheme.dp(ctx, 6);
            delBtn.setOnClickListener(v -> {
                String neighborPkg = "";
                if (pinned.size() > 1) {
                    neighborPkg = pinned.get(rowIndex < pinned.size() - 1 ? rowIndex + 1 : rowIndex - 1).getPackageName();
                }
                appManager.togglePin(app.getPackageName());
                rebuild(neighborPkg);
                if (listener != null) listener.onOrderChanged();
            });
            row.addView(delBtn, rmlp);

            java.util.List<View> rowButtons = new java.util.ArrayList<>(3);
            if (canUp) rowButtons.add(upBtn);
            if (canDown) rowButtons.add(downBtn);
            rowButtons.add(delBtn);
            for (View b : rowButtons) {
                if (b.getId() == View.NO_ID) b.setId(View.generateViewId());
            }
            for (int bIdx = 0; bIdx < rowButtons.size(); bIdx++) {
                View b = rowButtons.get(bIdx);
                b.setNextFocusLeftId(bIdx == 0 ? b.getId() : rowButtons.get(bIdx - 1).getId());
                b.setNextFocusRightId(bIdx == rowButtons.size() - 1 ? b.getId() : rowButtons.get(bIdx + 1).getId());
            }
            rowFirstButtons.add(rowButtons.get(0));

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (i > 0) rowLp.topMargin = ActiveTheme.dp(ctx, 8);
            listHost.addView(row, rowLp);

            if (app.getPackageName().equals(focusPackage)) {
                if (moveDirection > 0 && canDown) toFocus = downBtn;
                else if (canUp) toFocus = upBtn;
                else toFocus = canDown ? downBtn : delBtn;
            }
        }
        View closeBtn = sheet.getCloseButton();
        if (closeBtn.getId() == View.NO_ID) closeBtn.setId(View.generateViewId());
        if (!rowFirstButtons.isEmpty()) {
            closeBtn.setNextFocusDownId(rowFirstButtons.get(0).getId());
            View firstRow = listHost.getChildAt(0);
            java.util.ArrayList<View> firstRowFocusables = new java.util.ArrayList<>();
            firstRow.addFocusables(firstRowFocusables, View.FOCUS_FORWARD);
            for (View v : firstRowFocusables) {
                if (v.isFocusable() && v.isEnabled()) v.setNextFocusUpId(closeBtn.getId());
            }
            View lastRow = listHost.getChildAt(listHost.getChildCount() - 1);
            backToLibrary.setNextFocusUpId(rowFirstButtons.get(rowFirstButtons.size() - 1).getId());
            java.util.ArrayList<View> lastRowFocusables = new java.util.ArrayList<>();
            lastRow.addFocusables(lastRowFocusables, View.FOCUS_FORWARD);
            for (View v : lastRowFocusables) {
                if (v.isFocusable() && v.isEnabled()) v.setNextFocusDownId(backToLibrary.getId());
            }
        }
        if (toFocus != null) {
            toFocus.requestFocus();
        } else if (focusPackage != null) {
            focusInitial();
        }
    }

    public void focusInitial() {
        for (int i = 0; i < listHost.getChildCount(); i++) {
            java.util.ArrayList<View> focusables = new java.util.ArrayList<>();
            listHost.getChildAt(i).addFocusables(focusables, View.FOCUS_FORWARD);
            for (View f : focusables) {
                if (f.isFocusable() && f.isEnabled() && f.requestFocus()) return;
            }
        }
        backToLibrary.requestFocus();
    }
}
