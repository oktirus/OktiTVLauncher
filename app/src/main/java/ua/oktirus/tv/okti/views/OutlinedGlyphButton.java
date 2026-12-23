package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

/**
 * 1:1 recreation of the original outlined / borderless / pill glyph button
 * used for top-right header icons (borderless) and hero scene selector (pill).
 */
public class OutlinedGlyphButton extends LinearLayout {
    private final GlyphIconView iconView;
    private final TextView labelView;
    private final TextView badgeView;
    private final RectF borderRect = new RectF();
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean isPill = false;
    private boolean isBorderless = false;
    private boolean badgeVisible = false;
    private float cornerRadius;
    private int iconColor;

    public OutlinedGlyphButton(Context context) {
        this(context, null);
    }

    public OutlinedGlyphButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        setWillNotDraw(false);

        String style = theme.descriptor().glyphStyle;
        boolean naruto = "naruto".equals(style);
        boolean hogwarts = "hogwarts".equals(style);

        cornerRadius = ActiveTheme.dp(context, naruto ? 4 : (hogwarts ? 8 : 12));

        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(ActiveTheme.dp(context, naruto ? 1.0f : 1.2f));
        bgPaint.setStyle(Paint.Style.FILL);

        int padH = ActiveTheme.dp(context, naruto ? 10 : 12);
        int padV = ActiveTheme.dp(context, naruto ? 6 : 7);
        setPadding(padH, padV, padH, padV);

        iconView = new GlyphIconView(context);
        iconColor = pal.paper;
        iconView.setIconColor(iconColor);
        int iconSize = ActiveTheme.dp(context, 16);
        addView(iconView, new LayoutParams(iconSize, iconSize));

        labelView = new TextView(context);
        labelView.setTypeface(hogwarts ? theme.getUiBold() : theme.getUi());
        labelView.setTextColor(pal.paper);
        labelView.setTextSize(naruto || hogwarts ? 11f : 11.5f);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(ActiveTheme.dp(context, 8), 0, 0, 0);
        addView(labelView, lp);
        labelView.setVisibility(GONE);

        badgeView = new TextView(context);
        badgeView.setTypeface(theme.getUiBold());
        badgeView.setTextColor(pal.ink);
        badgeView.setTextSize(10);
        badgeView.setPadding(ActiveTheme.dp(context, 6), ActiveTheme.dp(context, 2),
                ActiveTheme.dp(context, 6), ActiveTheme.dp(context, 2));
        badgeView.setBackground(ActiveTheme.createRoundedBorder(pal.gold, pal.gold, ActiveTheme.dp(context, 8), 0));
        badgeView.setVisibility(GONE);
        LayoutParams blp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(ActiveTheme.dp(context, 6), 0, 0, 0);
        addView(badgeView, blp);
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        iconView.setIconColor(gainFocus ? ActiveTheme.current().palette().gold : iconColor);
        invalidate();
    }

    public void setPill(boolean pill) {
        this.isPill = pill;
        invalidate();
    }

    public void setBorderless(boolean borderless) {
        this.isBorderless = borderless;
        if (borderless) {
            boolean naruto = "naruto".equals(ActiveTheme.current().descriptor().glyphStyle);
            int p = ActiveTheme.dp(getContext(), naruto ? 6 : 7);
            setPadding(p, p, p, p);
        }
        invalidate();
    }

    public void setGlyph(GlyphIconView.Glyph glyph) {
        iconView.setGlyph(glyph);
    }

    /** Icon color while the button is not focused. */
    public void setIconColor(int color) {
        iconColor = color;
        if (!isFocused()) iconView.setIconColor(color);
    }

    public void setText(String text) {
        if (text != null && !text.isEmpty()) {
            labelView.setText(text);
            labelView.setVisibility(VISIBLE);
        } else {
            labelView.setVisibility(GONE);
        }
    }

    public void setIconSize(int sizeDp) {
        int px = ActiveTheme.dp(getContext(), sizeDp);
        iconView.setLayoutParams(new LayoutParams(px, px));
    }

    public void configure(GlyphIconView.Glyph glyph, String label) {
        setGlyph(glyph);
        setText(label);
    }

    public void setBadgeText(String text) {
        if (text != null && !text.isEmpty()) {
            badgeView.setText(text);
            badgeView.setVisibility(VISIBLE);
            badgeVisible = true;
        } else {
            badgeView.setVisibility(GONE);
            badgeVisible = false;
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean focused = isFocused();
        if (isBorderless && !focused && !badgeVisible) {
            super.onDraw(canvas);
            return;
        }

        ThemePalette pal = ActiveTheme.current().palette();
        float stroke = borderPaint.getStrokeWidth();
        borderRect.set(stroke, stroke, getWidth() - stroke, getHeight() - stroke);
        float r = isPill ? (getHeight() / 2f) : cornerRadius;

        // Pills lie on the bright side of the wallpaper, so their labels need a denser backing.
        int normalBg = Color.argb(isPill ? 176 : 122, Color.red(pal.panelEnd), Color.green(pal.panelEnd), Color.blue(pal.panelEnd));
        int focusedBg = Color.argb(196, Color.red(pal.buttonFocus), Color.green(pal.buttonFocus), Color.blue(pal.buttonFocus));
        int normalBorder = Color.argb(95, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent));
        int focusedBorder = pal.accent;

        bgPaint.setColor(focused ? focusedBg : normalBg);
        canvas.drawRoundRect(borderRect, r, r, bgPaint);

        borderPaint.setColor(focused ? focusedBorder : normalBorder);
        canvas.drawRoundRect(borderRect, r, r, borderPaint);

        super.onDraw(canvas);
    }
}
