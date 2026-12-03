package ua.oktirus.tv.okti.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import ua.oktirus.tv.okti.theme.ActiveTheme;
import ua.oktirus.tv.okti.theme.ThemePalette;

/** D-pad friendly horizontal slider styled with the active theme palette. */
public class OktiSeekBar extends View {
    public interface OnProgressChangedListener {
        void onProgressChanged(OktiSeekBar seekBar, int progress);
    }

    private int max = 100;
    private int progress = 50;
    private final int step = 5;
    private OnProgressChangedListener listener;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF fillRect = new RectF();

    public OktiSeekBar(Context context) {
        super(context);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        focusPaint.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        invalidate();
    }

    public void setMax(int max) {
        this.max = Math.max(1, max);
        invalidate();
    }

    public void setProgress(int value) {
        this.progress = Math.max(0, Math.min(max, value));
        invalidate();
    }

    public int getProgress() {
        return progress;
    }

    public void setOnProgressChangedListener(OnProgressChangedListener listener) {
        this.listener = listener;
    }

    private void updateProgress(int next) {
        int clamped = Math.max(0, Math.min(max, next));
        if (clamped != progress) {
            progress = clamped;
            invalidate();
            if (listener != null) listener.onProgressChanged(this, progress);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredW = ActiveTheme.dp(getContext(), 220);
        int desiredH = ActiveTheme.dp(getContext(), 36);
        setMeasuredDimension(resolveSize(desiredW, widthMeasureSpec), resolveSize(desiredH, heightMeasureSpec));
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            updateProgress(progress - step);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            updateProgress(progress + step);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
            float pad = ActiveTheme.dp(getContext(), 12);
            float usable = Math.max(1f, getWidth() - pad * 2f);
            float ratio = Math.max(0f, Math.min(1f, (event.getX() - pad) / usable));
            updateProgress(Math.round(ratio * max));
            return true;
        }
        if (event.getAction() == MotionEvent.ACTION_UP) {
            performClick();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        ThemePalette pal = ActiveTheme.current().palette();
        float pad = ActiveTheme.dp(getContext(), 12);
        float cy = h / 2f;
        float trackH = ActiveTheme.dp(getContext(), 6);
        float radius = trackH / 2f;

        trackRect.set(pad, cy - radius, w - pad, cy + radius);
        trackPaint.setColor(Color.argb(90, Color.red(pal.muted), Color.green(pal.muted), Color.blue(pal.muted)));
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint);

        float ratio = (float) progress / max;
        float thumbX = pad + (w - pad * 2f) * ratio;

        boolean focused = isFocused();
        fillRect.set(pad, cy - radius, thumbX, cy + radius);
        fillPaint.setColor(focused ? pal.gold : pal.accent);
        canvas.drawRoundRect(fillRect, radius, radius, fillPaint);

        float thumbR = ActiveTheme.dp(getContext(), focused ? 9 : 7.5f);
        thumbPaint.setColor(pal.paper);
        canvas.drawCircle(thumbX, cy, thumbR, thumbPaint);

        if (focused) {
            focusPaint.setColor(pal.gold);
            focusPaint.setStrokeWidth(ActiveTheme.dp(getContext(), 2));
            canvas.drawCircle(thumbX, cy, thumbR + ActiveTheme.dp(getContext(), 3), focusPaint);
        }
    }
}
