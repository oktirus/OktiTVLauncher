package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

/**
 * 1:1 recreation of the original HeroTitleView across Naruto, Ghibli, Hogwarts, and Builtin themes.
 * Renders the giant two-line display headline:
 * - Line 1 in paper color
 * - Line 2 (<em>) in accent/gold, using Philosopher Bold Italic for Hogwarts or gently tilted Caveat Bold for Naruto/Ghibli.
 */
public class HeroTitleView extends View {
    private final Paint line1Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line2Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds1 = new Rect();
    private final Rect bounds2 = new Rect();

    private String line1 = "";
    private String line2 = "";
    private boolean compact = false;
    private float topInset;

    public HeroTitleView(Context context) {
        this(context, null);
    }

    public HeroTitleView(Context context, AttributeSet attrs) {
        super(context, attrs);
        applyThemeTypography();
    }

    private void applyThemeTypography() {
        ActiveTheme theme = ActiveTheme.current();
        ThemePalette pal = theme.palette();
        String style = theme.descriptor().glyphStyle;
        boolean hogwarts = "hogwarts".equals(style);

        int shadow = Color.argb(hogwarts ? 204 : 128, Color.red(pal.bg), Color.green(pal.bg), Color.blue(pal.bg));

        line1Paint.setTypeface(theme.getDisplayBold());
        line1Paint.setFakeBoldText(false);
        line1Paint.setLetterSpacing(hogwarts ? 0.03f : -0.02f);
        line1Paint.setColor(pal.paper);
        line1Paint.setShadowLayer(hogwarts ? 20f : 14f, 0f, hogwarts ? 4f : 3f, shadow);

        line2Paint.setTypeface(hogwarts ? theme.getDisplayItalicBold() : theme.getDisplayBold());
        line2Paint.setFakeBoldText(false);
        line2Paint.setLetterSpacing(hogwarts ? 0.02f : -0.02f);
        line2Paint.setColor(hogwarts ? pal.gold : pal.accent);
        line2Paint.setShadowLayer(hogwarts ? 20f : 14f, 0f, hogwarts ? 4f : 3f, shadow);
    }

    public void setCompact(boolean compact) {
        this.compact = compact;
        requestLayout();
        invalidate();
    }

    public void setTitle(String htmlTitle) {
        if (htmlTitle == null || htmlTitle.isEmpty()) {
            line1 = "";
            line2 = "";
        } else {
            String clean = htmlTitle.replace("<br/>", "<br>").replace("</em>", "");
            if (clean.contains("<br>")) {
                String[] parts = clean.split("<br>", 2);
                line1 = parts[0].replace("<em>", "").trim();
                line2 = parts[1].replace("<em>", "").trim();
            } else if (clean.contains("<em>")) {
                String[] parts = clean.split("<em>", 2);
                line1 = parts[0].trim();
                line2 = parts[1].trim();
            } else {
                line1 = clean.trim();
                line2 = "";
            }
        }
        applyThemeTypography();
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        String style = ActiveTheme.current().descriptor().glyphStyle;
        float baseDp;
        if ("naruto".equals(style)) baseDp = compact ? 52f : 66f;
        else if ("ghibli".equals(style)) baseDp = compact ? 50f : 66f;
        // These faces run almost twice as wide as Caveat, so they are set smaller with looser lines.
        else if ("hogwarts".equals(style)) baseDp = compact ? 48f : 52f;
        else baseDp = compact ? 44f : 56f;

        float textSize = ActiveTheme.dp(getContext(), baseDp);
        float lineHeight = line2.isEmpty() ? 1.15f : ("hogwarts".equals(style) ? 1.12f : 1.09f) + lineStep(style);
        int height = (int) (textSize * lineHeight);
        // Never taller than the text: Home puts the spare height around the quote.
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            height = Math.min(height, MeasureSpec.getSize(heightMeasureSpec));
        }
        textSize = Math.min(textSize, height / lineHeight);

        line1Paint.setTextSize(textSize);
        line2Paint.setTextSize("hogwarts".equals(style) ? textSize * 0.98f : textSize);
        topInset = 0f;

        line1Paint.getTextBounds(line1, 0, line1.length(), bounds1);
        if (!line2.isEmpty()) {
            line2Paint.getTextBounds(line2, 0, line2.length(), bounds2);
        } else {
            bounds2.setEmpty();
        }

        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            // Leave the wallpaper its side of the screen even under the longest title.
            int available = Math.min(MeasureSpec.getSize(widthMeasureSpec) - ActiveTheme.dp(getContext(), 12),
                    ActiveTheme.dp(getContext(), 400));
            int required = Math.max(bounds1.right, bounds2.right);
            if (available > 0 && required > available) {
                float full = textSize;
                textSize *= (float) available / required;
                topInset = (full - textSize) * lineHeight / 2f;
                line1Paint.setTextSize(textSize);
                line2Paint.setTextSize("hogwarts".equals(style) ? textSize * 0.98f : textSize);
            }
        }
        int extraW = ActiveTheme.dp(getContext(), "hogwarts".equals(style) ? 44 : 32);
        int width = (int) (Math.max(bounds1.width(), bounds2.width()) + extraW);
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), height);
    }

    /** Distance between the two baselines in text sizes. */
    private float lineStep(String style) {
        if (compact || "naruto".equals(style) || "ghibli".equals(style)) return 0.86f;
        return "hogwarts".equals(style) ? 1f : 1.08f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        String style = ActiveTheme.current().descriptor().glyphStyle;
        boolean hogwarts = "hogwarts".equals(style);
        float textSize = line1Paint.getTextSize();
        float y1 = topInset + textSize * 0.88f;

        canvas.drawText(line1, ActiveTheme.dp(getContext(), hogwarts ? 2 : 4), y1, line1Paint);

        if (!line2.isEmpty()) {
            float y2 = y1 + textSize * lineStep(style);
            if (hogwarts) {
                canvas.drawText(line2, ActiveTheme.dp(getContext(), 6), y2, line2Paint);
            } else {
                float tilt = "naruto".equals(style) ? -4f : ("ghibli".equals(style) ? -3.5f : -2f);
                canvas.save();
                canvas.rotate(tilt, ActiveTheme.dp(getContext(), 4), y2);
                canvas.drawText(line2, ActiveTheme.dp(getContext(), 10), y2, line2Paint);
                canvas.restore();
            }
        }
    }
}
