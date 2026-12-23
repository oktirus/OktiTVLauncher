package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

/**
 * 1:1 recreation of the original focus-effect shortcut pill in the Favorites dock heading:
 * Colored dot + active effect name + themed spark/shuriken/star icon.
 */
public class EffectShortcutButton extends LinearLayout {
    private final View dotView;
    private final TextView nameView;
    private final GlyphIconView iconView;
    private final RectF borderRect = new RectF();
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean konoha;

    private int dotColor;

    public EffectShortcutButton(Context context) {
        this(context, null);
    }

    public EffectShortcutButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        konoha = "naruto".equals(theme.descriptor().id);
        this.dotColor = pal.accent;

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        setWillNotDraw(false);

        int padH = ActiveTheme.dp(context, konoha ? 6 : 10);
        int padV = ActiveTheme.dp(context, konoha ? 4 : 5);
        setPadding(padH, padV, padH, padV);

        bgPaint.setStyle(Paint.Style.FILL);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(ActiveTheme.dp(context, konoha ? 1f : 1.2f));
        borderPaint.setColor(pal.accent);

        dotView = new View(context) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void onDraw(Canvas canvas) {
                p.setColor(dotColor);
                canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f, p);
            }
        };
        int dotSize = ActiveTheme.dp(context, konoha ? 6 : 7);
        addView(dotView, new LayoutParams(dotSize, dotSize));

        nameView = new TextView(context);
        boolean hogwarts = "hogwarts".equals(theme.descriptor().glyphStyle);
        nameView.setTypeface(hogwarts ? theme.getUiMedium() : theme.getUi());
        nameView.setTextColor(konoha ? 0xffd9d7bf : hogwarts ? pal.paper : pal.mutedLight);
        if (hogwarts) nameView.setShadowLayer(4f, 0f, 1f, 0xcc000000);
        nameView.setTextSize(konoha ? 11f : 11.5f);
        LayoutParams nLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int gap = ActiveTheme.dp(context, konoha ? 6 : 7);
        nLp.setMargins(gap, 0, gap, 0);
        addView(nameView, nLp);

        iconView = new GlyphIconView(context);
        iconView.setGlyph(GlyphIconView.Glyph.EFFECTS);
        iconView.setIconColor(pal.accent);
        int sSize = ActiveTheme.dp(context, konoha ? 16 : 15);
        addView(iconView, new LayoutParams(sSize, sSize));
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        invalidate();
    }

    public void setTechnique(String name, int color) {
        nameView.setText(name);
        this.dotColor = color;
        iconView.setIconColor(color);
        if (!konoha) borderPaint.setColor(color);
        dotView.invalidate();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        ThemePalette pal = ActiveTheme.current().palette();
        float s = borderPaint.getStrokeWidth();
        borderRect.set(s, s, getWidth() - s, getHeight() - s);
        float r = konoha ? ActiveTheme.dp(getContext(), 4) : getHeight() / 2f;
        if (konoha) {
            if (isFocused()) canvas.drawRoundRect(borderRect, r, r, borderPaint);
        } else if (isFocused()) {
            bgPaint.setColor(Color.argb(184, Color.red(pal.buttonFocus), Color.green(pal.buttonFocus), Color.blue(pal.buttonFocus)));
            canvas.drawRoundRect(borderRect, r, r, bgPaint);
            canvas.drawRoundRect(borderRect, r, r, borderPaint);
        } else {
            bgPaint.setColor(Color.argb(85, Color.red(pal.panelEnd), Color.green(pal.panelEnd), Color.blue(pal.panelEnd)));
            canvas.drawRoundRect(borderRect, r, r, bgPaint);
        }
        super.onDraw(canvas);
    }
}
