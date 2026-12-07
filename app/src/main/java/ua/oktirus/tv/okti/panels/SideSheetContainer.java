package ua.oktirus.tv.okti.panels;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;
import ua.oktirus.tv.okti.views.GlyphIconView;
import ua.oktirus.tv.okti.views.OutlinedGlyphButton;

/**
 * 1:1 recreation of the original modal SideSheetContainer (normal 680dp / wide 1050dp)
 * with translucent backdrop scrim, gradient panel surface, 2dp accent/gold left rim line,
 * 34sp display title, and compact 40dp close button.
 */
public class SideSheetContainer extends FrameLayout {
    public interface OnCloseListener {
        void onClose();
    }

    private final TextView eyebrowView;
    private final TextView titleView;
    private final FrameLayout bodyContainer;
    private final OutlinedGlyphButton closeButton;
    private OnCloseListener closeListener;

    static int widthPx(Context context, boolean wide) {
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        boolean konoha = "naruto".equals(ActiveTheme.current().descriptor().id);
        float screenFraction = wide ? (konoha ? 0.95f : 0.90f) : (konoha ? 0.94f : 0.62f);
        return Math.min(ActiveTheme.dp(context, wide ? 1050 : 680), (int) (screenWidth * screenFraction));
    }

    public SideSheetContainer(Context context, boolean wide, String eyebrow, String title) {
        super(context);
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        boolean compact = AdaptiveGridHelper.isCompactViewport(context);
        boolean konoha = "naruto".equals(theme.descriptor().id);

        // Translucent scrim over Home (clickable for pointer dismiss, NEVER focusable on TV D-pad!)
        setBackgroundColor(konoha ? 0x99071c27
                : Color.argb(176, Color.red(pal.bg), Color.green(pal.bg), Color.blue(pal.bg)));
        setClickable(true);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setOnClickListener(v -> {
            if (closeListener != null) closeListener.onClose();
        });

        LinearLayout sheet = new LinearLayout(context) {
            private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                rimPaint.setColor(Color.argb(145, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
            }
            @Override
            protected void dispatchDraw(Canvas canvas) {
                super.dispatchDraw(canvas);
                float rimW = ActiveTheme.dp(getContext(), 2);
                canvas.drawRect(0f, 0f, rimW, getHeight(), rimPaint);
            }
        };
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(theme.createPanelBackground());
        sheet.setClickable(true);
        sheet.setFocusable(false);
        sheet.setFocusableInTouchMode(false);
        int padH = ActiveTheme.dp(context, compact ? 22 : konoha ? 36 : 34);
        int padV = ActiveTheme.dp(context, compact ? 18 : konoha ? 32 : 26);
        sheet.setPadding(padH, padV, padH, konoha ? ActiveTheme.dp(context, 24) : padV);

        int sheetW = widthPx(context, wide);
        LayoutParams slp = new LayoutParams(sheetW, LayoutParams.MATCH_PARENT);
        slp.gravity = Gravity.END;
        addView(sheet, slp);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);

        eyebrowView = new TextView(context);
        eyebrowView.setText(eyebrow == null ? "" : konoha ? eyebrow : eyebrow.toUpperCase(java.util.Locale.getDefault()));
        eyebrowView.setTypeface(konoha ? theme.getUi() : theme.getUiBold());
        eyebrowView.setTextColor(konoha ? 0xffafc1b7 : pal.accent);
        eyebrowView.setTextSize(TypedValue.COMPLEX_UNIT_SP, konoha ? 11f : 10.5f);
        eyebrowView.setLetterSpacing(konoha ? 0f : 0.16f);
        titles.addView(eyebrowView);

        titleView = new TextView(context);
        titleView.setText(title != null ? title : "");
        titleView.setTypeface(theme.getDisplayBold());
        titleView.setTextColor(pal.paper);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 26 : 34);
        titles.addView(titleView);

        header.addView(titles, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        closeButton = new OutlinedGlyphButton(context);
        closeButton.setId(View.generateViewId());
        closeButton.setGlyph(GlyphIconView.Glyph.CLOSE);
        closeButton.setIconSize(konoha ? 16 : 18);
        closeButton.setGravity(Gravity.CENTER);
        closeButton.setPadding(0, 0, 0, 0);
        closeButton.setContentDescription("Закрити");
        closeButton.setNextFocusLeftId(closeButton.getId());
        closeButton.setNextFocusRightId(closeButton.getId());
        closeButton.setNextFocusUpId(closeButton.getId());
        closeButton.setOnClickListener(v -> {
            if (closeListener != null) closeListener.onClose();
        });
        int closeSize = ActiveTheme.dp(context, konoha ? 38 : 40);
        header.addView(closeButton, new LinearLayout.LayoutParams(closeSize, closeSize));

        sheet.addView(header, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        if (!konoha) {
            View divider = new View(context);
            divider.setBackgroundColor(Color.argb(65, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ActiveTheme.dp(context, 1));
            dlp.topMargin = ActiveTheme.dp(context, 14);
            dlp.bottomMargin = ActiveTheme.dp(context, 14);
            sheet.addView(divider, dlp);
        }

        bodyContainer = new FrameLayout(context);
        sheet.addView(bodyContainer, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
    }

    public void setTitle(String title) {
        titleView.setText(title != null ? title : "");
    }

    public void setBodyView(View view) {
        bodyContainer.removeAllViews();
        if (view != null) {
            bodyContainer.addView(view, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    public void setOnCloseListener(OnCloseListener listener) {
        this.closeListener = listener;
    }

    public View getCloseButton() {
        return closeButton;
    }
}
