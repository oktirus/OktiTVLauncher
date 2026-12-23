package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import ua.oktirus.tv.okti.theme.ActiveTheme;

/**
 * Vector icon glyphs adapting automatically to the active theme's glyphStyle
 * ("naruto", "ghibli", "hogwarts", "minimal") to preserve 1:1 visual parity with original launchers.
 */
public class GlyphIconView extends View {
    public enum Glyph {
        GAME,
        SETTINGS,
        SCENES,
        EFFECTS,
        LIBRARY,
        CLOSE,
        EMBLEM,
        ARROW_UP,
        ARROW_DOWN,
        SEAL,
        STORE
    }

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Glyph glyph = Glyph.GAME;
    private int iconColor;

    public GlyphIconView(Context context) {
        this(context, null);
    }

    public GlyphIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        this.iconColor = ActiveTheme.current().palette().paper;
        init();
    }

    private void init() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1.8f);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setColor(iconColor);

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(iconColor);

        textPaint.setTypeface(Typeface.SERIF);
        textPaint.setColor(iconColor);
        textPaint.setTextSize(14f);
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setGlyph(Glyph glyph) {
        this.glyph = glyph != null ? glyph : Glyph.GAME;
        invalidate();
    }

    public void setIconColor(int color) {
        this.iconColor = color;
        strokePaint.setColor(color);
        fillPaint.setColor(color);
        textPaint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        String style = ActiveTheme.current().descriptor().glyphStyle;
        if (style == null) style = "minimal";

        canvas.save();
        float scale = Math.min(w, h) / 24f;
        canvas.translate((w - 24f * scale) / 2f, (h - 24f * scale) / 2f);
        canvas.scale(scale, scale);
        strokePaint.setStrokeWidth(1.8f);

        switch (glyph) {
            case GAME:
                if ("hogwarts".equals(style)) drawWingedSnitch(canvas);
                else drawGamepad(canvas);
                break;

            case SETTINGS:
                if ("naruto".equals(style)) drawScroll(canvas);
                else if ("ghibli".equals(style)) drawLantern(canvas);
                else if ("hogwarts".equals(style)) drawGrimoire(canvas);
                else drawSliders(canvas);
                break;

            case SCENES:
                if ("hogwarts".equals(style)) drawChapters(canvas);
                else drawWallpapers(canvas);
                break;

            case EFFECTS:
                if ("naruto".equals(style)) drawShuriken(canvas);
                else if ("ghibli".equals(style)) drawSpiritSpark(canvas);
                else if ("hogwarts".equals(style)) drawWandStar(canvas);
                else drawWandStar(canvas);
                break;

            case LIBRARY:
                for (int i = 0; i < 4; i++) {
                    float x = i % 2 == 0 ? 3.5f : 13.5f, y = i < 2 ? 3.5f : 13.5f;
                    canvas.drawRoundRect(x, y, x + 7f, y + 7f, 1.8f, 1.8f, strokePaint);
                }
                break;

            case CLOSE:
                canvas.drawLine(5.5f, 5.5f, 18.5f, 18.5f, strokePaint);
                canvas.drawLine(5.5f, 18.5f, 18.5f, 5.5f, strokePaint);
                break;

            case ARROW_UP:
                canvas.drawLine(12, 19, 12, 5, strokePaint);
                path.reset();
                path.moveTo(6, 11);
                path.lineTo(12, 5);
                path.lineTo(18, 11);
                canvas.drawPath(path, strokePaint);
                break;

            case ARROW_DOWN:
                canvas.drawLine(12, 5, 12, 19, strokePaint);
                path.reset();
                path.moveTo(6, 13);
                path.lineTo(12, 19);
                path.lineTo(18, 13);
                canvas.drawPath(path, strokePaint);
                break;

            case SEAL:
                if ("naruto".equals(style)) drawNarutoSeal(canvas);
                else if ("ghibli".equals(style)) drawCamphorLeaf(canvas);
                else if ("hogwarts".equals(style)) drawWaxSeal(canvas);
                else drawMinimalEmblem(canvas);
                break;

            case EMBLEM:
                if ("naruto".equals(style)) drawLeafHeadband(canvas);
                else if ("ghibli".equals(style)) drawCamphorLeaf(canvas);
                else if ("hogwarts".equals(style)) drawHogwartsCrest(canvas);
                else drawMinimalEmblem(canvas);
                break;

            case STORE:
                path.reset();
                path.addRoundRect(4, 7, 20, 20, 2.5f, 2.5f, Path.Direction.CW);
                canvas.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(8, 7);
                path.quadTo(12, 1.5f, 16, 7);
                canvas.drawPath(path, strokePaint);
                canvas.drawCircle(12, 13.5f, 2f, fillPaint);
                break;
        }

        canvas.restore();
    }

    private void drawGamepad(Canvas canvas) {
        path.reset();
        path.moveTo(7, 7);
        path.lineTo(17, 7);
        path.quadTo(20, 7, 21, 11);
        path.lineTo(22, 18);
        path.quadTo(22, 21, 19, 20);
        path.lineTo(15, 17);
        path.lineTo(9, 17);
        path.lineTo(5, 20);
        path.quadTo(2, 21, 2, 18);
        path.lineTo(3, 11);
        path.quadTo(4, 7, 7, 7);
        path.close();
        canvas.drawPath(path, strokePaint);
        canvas.drawLine(7, 10, 7, 14, strokePaint);
        canvas.drawLine(5, 12, 9, 12, strokePaint);
        canvas.drawCircle(17, 11, 1.2f, fillPaint);
        canvas.drawCircle(19, 13, 1.2f, fillPaint);
    }

    private void drawWingedSnitch(Canvas canvas) {
        canvas.drawCircle(12, 13, 3.6f, strokePaint);
        path.reset();
        path.moveTo(8.8f, 11.8f);
        path.quadTo(4.2f, 9.2f, 2.0f, 6.2f);
        path.quadTo(4.5f, 11.8f, 8.2f, 13.6f);
        path.moveTo(15.2f, 11.8f);
        path.quadTo(19.8f, 9.2f, 22.0f, 6.2f);
        path.quadTo(19.5f, 11.8f, 15.8f, 13.6f);
        canvas.drawPath(path, strokePaint);
        canvas.drawCircle(12, 13, 1.1f, fillPaint);
    }

    private void drawScroll(Canvas canvas) {
        path.reset();
        path.addRect(5, 4, 19, 20, Path.Direction.CW);
        canvas.drawPath(path, strokePaint);
        path.reset();
        path.addRoundRect(2, 2, 6, 22, 1f, 1f, Path.Direction.CW);
        path.addRoundRect(18, 2, 22, 22, 1f, 1f, Path.Direction.CW);
        canvas.drawPath(path, strokePaint);
        canvas.drawLine(9, 8, 15, 8, strokePaint);
        canvas.drawLine(9, 12, 15, 12, strokePaint);
        canvas.drawLine(9, 16, 13, 16, strokePaint);
    }

    private void drawLantern(Canvas canvas) {
        canvas.drawLine(12, 2, 12, 5, strokePaint);
        canvas.drawLine(8, 5, 16, 5, strokePaint);
        path.reset();
        path.addRoundRect(5.5f, 5f, 18.5f, 19f, 5.5f, 5.5f, Path.Direction.CW);
        canvas.drawPath(path, strokePaint);
        canvas.drawLine(7, 10, 17, 10, strokePaint);
        canvas.drawLine(7, 14, 17, 14, strokePaint);
        canvas.drawLine(9, 19, 15, 19, strokePaint);
        canvas.drawLine(12, 19, 12, 22, strokePaint);
    }

    private void drawGrimoire(Canvas canvas) {
        path.reset();
        path.moveTo(12, 6.5f);
        path.quadTo(7.5f, 4.5f, 3, 6.0f);
        path.lineTo(3, 18.5f);
        path.quadTo(7.5f, 17.0f, 12, 19.0f);
        path.quadTo(16.5f, 17.0f, 21, 18.5f);
        path.lineTo(21, 6.0f);
        path.quadTo(16.5f, 4.5f, 12, 6.5f);
        canvas.drawPath(path, strokePaint);
        canvas.drawLine(12, 6.5f, 12, 19.0f, strokePaint);
        canvas.drawLine(6, 10, 9.5f, 10.6f, strokePaint);
        canvas.drawLine(6, 13.5f, 9.5f, 14.1f, strokePaint);
        canvas.drawLine(18, 10, 14.5f, 10.6f, strokePaint);
        canvas.drawLine(18, 13.5f, 14.5f, 14.1f, strokePaint);
    }

    private void drawSliders(Canvas canvas) {
        canvas.drawLine(4, 7, 20, 7, strokePaint);
        canvas.drawLine(4, 12, 20, 12, strokePaint);
        canvas.drawLine(4, 17, 20, 17, strokePaint);
        canvas.drawCircle(9, 7, 2f, fillPaint);
        canvas.drawCircle(15, 12, 2f, fillPaint);
        canvas.drawCircle(11, 17, 2f, fillPaint);
    }

    private void drawWallpapers(Canvas canvas) {
        path.reset();
        path.moveTo(3, 16);
        path.lineTo(3, 3);
        path.lineTo(19, 3);
        canvas.drawPath(path, strokePaint);
        path.reset();
        path.addRoundRect(7, 7, 21, 21, 2f, 2f, Path.Direction.CW);
        canvas.drawPath(path, strokePaint);
        canvas.drawCircle(16.5f, 11.5f, 1.5f, strokePaint);
        path.reset();
        path.moveTo(7, 18);
        path.lineTo(11, 14);
        path.lineTo(15, 18);
        path.lineTo(17, 16);
        path.lineTo(21, 20);
        canvas.drawPath(path, strokePaint);
    }

    private void drawChapters(Canvas canvas) {
        path.reset();
        path.moveTo(3, 16);
        path.lineTo(3, 3.5f);
        path.lineTo(18.5f, 3.5f);
        canvas.drawPath(path, strokePaint);
        path.reset();
        path.addRoundRect(6.5f, 6.5f, 21f, 20.5f, 1.5f, 1.5f, Path.Direction.CW);
        canvas.drawPath(path, strokePaint);
        canvas.drawCircle(16.8f, 10.5f, 1.4f, fillPaint);
        path.reset();
        path.moveTo(7.5f, 18.5f);
        path.lineTo(10.5f, 13.5f);
        path.lineTo(12.2f, 15.8f);
        path.lineTo(14.5f, 12.2f);
        path.lineTo(16.8f, 16.2f);
        path.lineTo(20f, 18.5f);
        canvas.drawPath(path, strokePaint);
    }

    private void drawShuriken(Canvas canvas) {
        path.reset();
        path.moveTo(12, 2);
        path.lineTo(15, 9);
        path.lineTo(22, 12);
        path.lineTo(15, 15);
        path.lineTo(12, 22);
        path.lineTo(9, 15);
        path.lineTo(2, 12);
        path.lineTo(9, 9);
        path.close();
        canvas.drawPath(path, strokePaint);
        canvas.drawCircle(12, 12, 2f, strokePaint);
    }

    private void drawSpiritSpark(Canvas canvas) {
        path.reset();
        path.moveTo(12, 2.5f);
        path.lineTo(14.6f, 8.8f);
        path.lineTo(21.5f, 10.5f);
        path.lineTo(16.2f, 14.8f);
        path.lineTo(17.8f, 21.5f);
        path.lineTo(12, 17.8f);
        path.lineTo(6.2f, 21.5f);
        path.lineTo(7.8f, 14.8f);
        path.lineTo(2.5f, 10.5f);
        path.lineTo(9.4f, 8.8f);
        path.close();
        canvas.drawPath(path, strokePaint);
        canvas.drawCircle(12, 12.2f, 1.8f, fillPaint);
    }

    private void drawWandStar(Canvas canvas) {
        path.reset();
        path.moveTo(12, 2.2f);
        path.quadTo(13.2f, 10.8f, 21.8f, 12f);
        path.quadTo(13.2f, 13.2f, 12, 21.8f);
        path.quadTo(10.8f, 13.2f, 2.2f, 12f);
        path.quadTo(10.8f, 10.8f, 12, 2.2f);
        path.close();
        canvas.drawPath(path, strokePaint);
        canvas.drawCircle(18.5f, 5.5f, 1.1f, fillPaint);
        canvas.drawCircle(5.5f, 18.5f, 0.9f, fillPaint);
    }

    private void drawNarutoSeal(Canvas canvas) {
        path.reset();
        path.addRect(2, 2, 22, 22, Path.Direction.CW);
        canvas.drawPath(path, strokePaint);
        canvas.drawText("忍", 12f, 17f, textPaint);
    }

    private void drawLeafHeadband(Canvas canvas) {
        path.reset();
        path.moveTo(3, 8);
        path.lineTo(21, 8);
        path.quadTo(23, 12, 21, 16);
        path.lineTo(3, 16);
        path.quadTo(1, 12, 3, 8);
        path.close();
        canvas.drawPath(path, strokePaint);
        canvas.drawCircle(12, 12, 2.5f, strokePaint);
        canvas.drawLine(12, 9.5f, 15, 8f, strokePaint);
    }

    private void drawCamphorLeaf(Canvas canvas) {
        path.reset();
        path.moveTo(12, 3);
        path.quadTo(20, 8, 18.5f, 16);
        path.quadTo(15.5f, 20.5f, 12, 20.5f);
        path.quadTo(8.5f, 20.5f, 5.5f, 16);
        path.quadTo(4, 8, 12, 3);
        path.close();
        canvas.drawPath(path, strokePaint);
        canvas.drawLine(12, 6, 12, 22, strokePaint);
        canvas.drawLine(12, 11, 15.5f, 8.5f, strokePaint);
        canvas.drawLine(12, 14.5f, 8.5f, 12f, strokePaint);
    }

    private void drawWaxSeal(Canvas canvas) {
        canvas.drawCircle(12, 12, 8.8f, strokePaint);
        path.reset();
        path.moveTo(12, 6.2f);
        path.lineTo(14.0f, 10.2f);
        path.lineTo(17.8f, 12f);
        path.lineTo(14.0f, 13.8f);
        path.lineTo(12, 17.8f);
        path.lineTo(10.0f, 13.8f);
        path.lineTo(6.2f, 12f);
        path.lineTo(10.0f, 10.2f);
        path.close();
        canvas.drawPath(path, fillPaint);
    }

    private void drawHogwartsCrest(Canvas canvas) {
        path.reset();
        path.moveTo(12, 2.5f);
        path.lineTo(19.5f, 5.2f);
        path.lineTo(19.5f, 12.2f);
        path.quadTo(19.5f, 18.5f, 12, 21.8f);
        path.quadTo(4.5f, 18.5f, 4.5f, 12.2f);
        path.lineTo(4.5f, 5.2f);
        path.close();
        canvas.drawPath(path, strokePaint);
        path.reset();
        path.moveTo(12, 7.0f);
        path.lineTo(13.5f, 10.7f);
        path.lineTo(17.0f, 12.0f);
        path.lineTo(13.5f, 13.3f);
        path.lineTo(12, 17.0f);
        path.lineTo(10.5f, 13.3f);
        path.lineTo(7.0f, 12.0f);
        path.lineTo(10.5f, 10.7f);
        path.close();
        canvas.drawPath(path, fillPaint);
    }

    private void drawMinimalEmblem(Canvas canvas) {
        canvas.drawCircle(12, 12, 8.5f, strokePaint);
        path.reset();
        path.moveTo(12, 6.5f);
        path.lineTo(14.0f, 10.5f);
        path.lineTo(17.5f, 12f);
        path.lineTo(14.0f, 13.5f);
        path.lineTo(12, 17.5f);
        path.lineTo(10.0f, 13.5f);
        path.lineTo(6.5f, 12f);
        path.lineTo(10.0f, 10.5f);
        path.close();
        canvas.drawPath(path, fillPaint);
    }
}
